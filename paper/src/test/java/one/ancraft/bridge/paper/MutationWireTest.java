package one.ancraft.bridge.paper;
import com.sun.net.httpserver.HttpServer;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import one.ancraft.bridge.core.*;
import static one.ancraft.bridge.core.Model.*;
import static one.ancraft.bridge.paper.Wire.*;

public final class MutationWireTest {
    static void check(boolean b,String msg){if(!b)throw new AssertionError(msg);}
    public static void main(String[] args)throws Exception{
        String slow=AdapterTest.CHAT,fast=AdapterTest.TARGET,bot=AdapterTest.BOT;
        var root=Files.createTempDirectory("playermeet-mutation-test");
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        var handlers=Executors.newFixedThreadPool(4);server.setExecutor(handlers);
        var entered=new CountDownLatch(1);var release=new CountDownLatch(1);var fastDone=new CountDownLatch(1);var slowCount=new AtomicInteger();
        server.createContext("/api/v10/",e->{try{
            String path=e.getRequestURI().getPath();
            if(path.endsWith("/users/@me")){AdapterTest.respond(e,200,map("id",bot));return;}
            String channel=path.split("/")[4];int n=channel.equals(slow)?slowCount.incrementAndGet():1;
            if(channel.equals(slow)&&n==1){entered.countDown();if(!release.await(8,TimeUnit.SECONDS))throw new IOException("test deadline");}
            var body=obj(Json.parse(new String(e.getRequestBody().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8)));
            AdapterTest.respond(e,200,map("id",channel.equals(slow)?Long.toString(777777777777777770L+n):"888888888888888888","channel_id",channel,"author",map("id",bot,"username","PlayerMeet","bot",true),"content",str(body,"content")));
            if(channel.equals(fast))fastDone.countDown();
        }catch(Exception ex){try{e.close();}catch(Exception ignored){}}});
        server.start();
        try{
            var properties=root.resolve("bridge.properties");Files.writeString(properties,"discord.token=test-token\ndiscord.webhook.enabled=false\ndiscord.guild="+AdapterTest.GUILD+"\ndiscord.chat="+slow+"\ndiscord.events="+fast+"\n");
            Settings config=Settings.load(properties,InputStream.nullInputStream());
            var transport=new DiscordTransport(new DiscordRest("test-token",URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/api/v10/")),config,c->{});
            transport.initialize();
            try(var async=new AsyncMutations(transport)){
                var rules=List.of(Rule.of("slow",Settings.MC,Settings.ep(slow),Set.of("chat.received"),Mode.CREATE),Rule.of("fast",Settings.MC,Settings.ep(fast),Set.of("actor.death"),Mode.CREATE));
                var core=new Engine(System::currentTimeMillis,async,k->new Snapshot(List.of(),true),(a,b,c)->true,new Configuration(rules,List.of()));
                core.accept(Event.text("slow1",Settings.MC,"chat.received","a","one"));core.accept(Event.text("slow2",Settings.MC,"chat.received","a","two"));core.pump();
                check(entered.await(3,TimeUnit.SECONDS),"slow request never entered");
                core.accept(Event.text("fast1",Settings.MC,"actor.death","","fast"));core.pump();
                check(fastDone.await(3,TimeUnit.SECONDS),"fast destination blocked");
                check(slowCount.get()==1,"same endpoint violated FIFO");
                long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);
                while(core.pending()!=2&&System.nanoTime()<deadline){core.pump();Thread.sleep(5);}
                check(core.pending()==2&&core.inFlight()==1,"fast result not committed while slow request held");
                release.countDown();deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
                while(core.pending()!=0&&System.nanoTime()<deadline){core.pump();Thread.sleep(5);}
                check(core.pending()==0&&slowCount.get()==2,"slow endpoint failed to drain");
                System.out.println("PASS W01 actual concurrent HTTP: fast destination confirmed before held slow response; per-destination FIFO");
            }
        }finally{release.countDown();server.stop(0);handlers.shutdownNow();try(var paths=Files.walk(root)){for(var p:paths.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
        System.out.println("RESULT: 1 concurrent HTTP group passed");
    }
}
