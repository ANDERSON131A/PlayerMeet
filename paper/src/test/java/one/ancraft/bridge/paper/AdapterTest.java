package one.ancraft.bridge.paper;
import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import one.ancraft.bridge.core.*;
import static one.ancraft.bridge.core.Model.*;
import static one.ancraft.bridge.paper.Wire.*;

public final class AdapterTest {
    static final String BOT="111111111111111111", GUILD="222222222222222222", CHAT="333333333333333333", TARGET="444444444444444444", MSG="555555555555555555";
    static int passed;
    static void check(boolean b){if(!b)throw new AssertionError();}
    static void eq(Object x,Object y){if(!Objects.equals(x,y))throw new AssertionError("expected "+y+" got "+x);}
    static void pass(String s){passed++;System.out.println("PASS "+s);}
    static void respond(com.sun.net.httpserver.HttpExchange e,int code,Object body)throws IOException{
        byte[] data=body==null?new byte[0]:json(body).getBytes(StandardCharsets.UTF_8);
        e.sendResponseHeaders(code,code==204?-1:data.length);if(data.length>0)e.getResponseBody().write(data);e.close();
    }
    public static void main(String[] args)throws Exception{
        var temp=Files.createTempDirectory("bridge-adapter-test");
        try{
            var properties=temp.resolve("bridge.properties");
            Files.writeString(properties,"discord.token=test-token\ndiscord.webhook.enabled=false\ndiscord.guild="+GUILD+"\ndiscord.chat="+CHAT+"\ndiscord.events=666666666666666666\ndiscord.alerts=777777777777777777\ndiscord.rankings=888888888888888888\ndiscord.panel-admins="+TARGET+"\n");
            Settings config=Settings.load(properties,InputStream.nullInputStream());check(config.ready());eq(config.configuration().rules().size(),6);eq(config.configuration().panels().size(),1);pass("configuration maps neutral core routes");
            Path file=temp.resolve("state.bin");
            try(var storage=new FileCheckpoint(file,"scope")){
                storage.save(new State());check(Files.size(file)>76);
                try(var unexpected=new FileCheckpoint(file,"scope")){throw new AssertionError("second writer accepted");}catch(IOException expected){}
            }
            try(var storage=new FileCheckpoint(file,"scope")){eq(storage.load().pending(),0);}
            try(var storage=new FileCheckpoint(file,"different")){try{storage.load();throw new AssertionError("wrong scope accepted");}catch(IOException expected){}}
            byte[] damaged=Files.readAllBytes(file);damaged[damaged.length-1]^=1;Files.write(file,damaged);
            try(var storage=new FileCheckpoint(file,"scope")){try{storage.load();throw new AssertionError("damaged state accepted");}catch(IOException expected){}}
            pass("checkpoint atomic file reopen, exclusive writer, scope and checksum rejection");
            Path policies=temp.resolve("policies.json");
            String route="{\"schemaVersion\":1,\"routes\":[{\"id\":\"custom\",\"source\":\"mc:chat\",\"destination\":\"dc:"+CHAT+"\",\"kind\":\"actor.death\",\"lifecycle\":\"append-fixed\",\"format\":\"codeblock\",\"missingPolicy\":\"recreate\"}]}";
            Files.writeString(policies,route);Settings custom=Settings.load(properties,InputStream.nullInputStream());eq(custom.configuration().rules().size(),1);eq(custom.configuration().rules().getFirst().missing(),Missing.RECREATE);
            Files.writeString(policies,route.replace("dc:"+CHAT,"dc:999999999999999999"));try{Settings.load(properties,InputStream.nullInputStream());throw new AssertionError("unconfigured channel accepted");}catch(IllegalArgumentException expected){}Files.copy(Path.of("paper/examples/policies.json"),policies,StandardCopyOption.REPLACE_EXISTING);Settings sample=Settings.load(properties,InputStream.nullInputStream());eq(sample.configuration().rules().size(),5);eq(sample.configuration().panels().size(),1);Files.delete(policies);
            pass("custom configured route and destination allowlist; distributable sample loads");
            var c=new Content("安德森","https://cdn.discordapp.com/avatar.png","mc:actor",List.of(Part.text("@everyone "),new Part(Kind.MENTION,"@小明",dc(TARGET)),Part.text(" house")),Format.PLAIN,List.of(),false);
            var body=DiscordTransport.payload(c,true,false);eq(str(body,"username"),"安德森");eq(str(body,"avatar_url"),c.avatar());check(str(body,"content").contains("＠everyone <@"+TARGET+">"));eq(arr(obj(body.get("allowed_mentions")).get("users")),List.of(TARGET));pass("webhook identity and exact allowed mentions");
            eq(Json.parse(json(map("escaped","中文\n\"\\","list",List.of(1,true)))),Json.parse("{\"escaped\":\"中文\\n\\\"\\\\\",\"list\":[1,true]}"));pass("wire JSON escaping");
            var links=new LinkRegistry(temp.resolve("links.properties"));String code=links.issue("mc:uuid",1000,5000);eq(links.consume(code,2000).orElseThrow(),"mc:uuid");check(links.consume(code,2000).isEmpty());check(links.put("mc:uuid",dc(TARGET)));check(!links.put("mc:other",dc(TARGET)));eq(new LinkRegistry(temp.resolve("links.properties")).links().get("mc:uuid"),dc(TARGET));pass("link code single use and persistent identity");
            String expired=links.issue("mc:x",1000,100);check(links.consume(expired,1100).isEmpty());pass("expired link code");
            AtomicLong virtual=new AtomicLong(1000);RateLimiter buckets=new RateLimiter(virtual::get);
            var h=java.net.http.HttpHeaders.of(Map.of("X-RateLimit-Bucket",List.of("same"),"X-RateLimit-Remaining",List.of("0"),"X-RateLimit-Reset-After",List.of("2")),(a,b)->true);
            URI a=URI.create("https://discord.com/api/v10/channels/"+CHAT+"/messages/"+MSG),b=URI.create("https://discord.com/api/v10/channels/"+CHAT+"/messages/"+TARGET),other=URI.create("https://discord.com/api/v10/channels/"+TARGET+"/messages/"+MSG);
            buckets.after("PATCH",a,true,200,h,Map.of());eq(buckets.before("PATCH",b,true),2000L);eq(buckets.before("PATCH",other,true),0L);virtual.addAndGet(2000);eq(buckets.before("PATCH",b,true),0L);
            pass("learned bucket header: normalize message IDs, isolate major channel, expire cooldown");
            AtomicReference<Map<String,Object>> latest=new AtomicReference<>();AtomicInteger posts=new AtomicInteger(), edits=new AtomicInteger(), deletes=new AtomicInteger();AtomicBoolean rate=new AtomicBoolean(),globalRate=new AtomicBoolean();AtomicReference<Throwable> error=new AtomicReference<>();
            HttpServer server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
            server.createContext("/api/v10/",e->{try{
                String path=e.getRequestURI().getPath(),method=e.getRequestMethod();eq(e.getRequestHeaders().getFirst("Authorization"),"Bot test-token");
                if(path.endsWith("/users/@me")){respond(e,200,map("id",BOT));return;}
                if(path.endsWith("/messages")&&method.equals("POST")){
                    posts.incrementAndGet();var payload=obj(Json.parse(new String(e.getRequestBody().readAllBytes(),StandardCharsets.UTF_8)));
                    if(rate.getAndSet(false)){respond(e,429,map("retry_after",0.25));return;}
                    if(globalRate.getAndSet(false)){respond(e,429,map("retry_after",30,"global",true));return;}
                    var m=map("id",MSG,"channel_id",CHAT,"author",map("id",BOT,"username","PlayerMeet","bot",true),"content",str(payload,"content"),"nonce",str(payload,"nonce"));
                    latest.set(m);respond(e,200,m);return;
                }
                if(path.endsWith("/messages")&&method.equals("GET")){respond(e,200,latest.get()==null?List.of():List.of(latest.get()));return;}
                if(path.endsWith("/"+MSG)&&method.equals("PATCH")){edits.incrementAndGet();var p=obj(Json.parse(new String(e.getRequestBody().readAllBytes(),StandardCharsets.UTF_8)));latest.get().put("content",str(p,"content"));respond(e,200,latest.get());return;}
                if(path.endsWith("/"+MSG)&&method.equals("GET")){respond(e,latest.get()==null?404:200,latest.get());return;}
                if(path.endsWith("/"+MSG)&&method.equals("DELETE")){deletes.incrementAndGet();latest.set(null);respond(e,204,null);return;}
                respond(e,404,map("message","unknown"));
            }catch(Throwable t){error.set(t);try{respond(e,500,map("message","test failed"));}catch(Exception ignored){}}});
            server.start();
            try{
                var time=new AtomicLong(System.currentTimeMillis());var rest=new DiscordRest("test-token",URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/api/v10/"),uri->uri,time::get);
                List<Content> game=new ArrayList<>();var transport=new DiscordTransport(rest,config,game::add);transport.initialize();eq(transport.ownId(),BOT);
                Result create=transport.create(Settings.ep(CHAT),c,"op-1");eq(create.status(),Status.CONFIRMED);eq(create.ref().id(),MSG);eq(posts.get(),1);eq(transport.create(Settings.ep(CHAT),c,"op-1"),create);eq(posts.get(),1);pass("actual HTTP create + idempotent operation");
                Result edit=transport.edit(create.ref(),new Content("System","","",List.of(Part.text("updated")),Format.PLAIN,List.of(),false),"op-2");eq(edit.status(),Status.CONFIRMED);eq(edits.get(),1);eq(transport.lookup(create.ref()).orElseThrow().content().visible(),"updated");pass("actual HTTP edit and lookup");
                eq(transport.delete(create.ref(),"op-3").status(),Status.CONFIRMED);eq(deletes.get(),1);check(transport.lookup(create.ref()).isEmpty());pass("actual HTTP delete");
                rate.set(true);Result limit=transport.create(Settings.ep(CHAT),c,"op-4");eq(limit.status(),Status.RATE_LIMITED);check(limit.retryAt()>System.currentTimeMillis());pass("HTTP 429 retry mapping");
                int limitedPosts=posts.get();eq(rest.request("POST","channels/"+CHAT+"/messages",map("content","test"),true).code(),429);eq(posts.get(),limitedPosts);time.addAndGet(1000);pass("route cooldown suppresses HTTP until virtual deadline");
                eq(transport.create(Settings.MC,c,"local-1").status(),Status.CONFIRMED);eq(game.size(),1);eq(game.getFirst(),c);pass("Minecraft sink receives semantic content");
                // Run the unchanged production core against the real HTTP transport.
                var transport2=new DiscordTransport(rest,config,game::add);transport2.initialize();
                var rule=Rule.of("activity",Settings.MC,Settings.ep(CHAT),Set.of("actor.death"),Mode.APPEND_ADAPTIVE);
                var core=new Engine(System::currentTimeMillis,transport2,key->new Snapshot(List.of(),false),(actor,action,d)->true,new Configuration(List.of(rule),List.of()));
                int editsBefore=edits.get(), postsBefore=posts.get();
                core.accept(Event.text("e1",Settings.MC,"actor.death","","Steve died"));core.pump();
                core.accept(Event.text("e2",Settings.MC,"actor.death","","Alex died"));core.pump();
                eq(posts.get(),postsBefore+1);eq(edits.get(),editsBefore+1);check(str(latest.get(),"content").contains("Steve died\nAlex died"));eq(core.pending(),0);
                pass("integrated core + actual HTTP adaptive aggregation");
                globalRate.set(true);int beforeGlobal=posts.get();
                var limited=rest.request("POST","channels/"+CHAT+"/messages",map("content","one"),true);
                eq(limited.code(),429);eq(rest.request("POST","channels/"+CHAT+"/messages",map("content","two"),true).code(),429);
                eq(posts.get(),beforeGlobal+1);pass("authenticated global cooldown prevents a second HTTP request");
                check(error.get()==null);
            }finally{server.stop(0);}
        }finally{try(var files=Files.walk(temp)){for(Path p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
        System.out.println("RESULT: "+passed+" adapter tests passed");
    }
}
