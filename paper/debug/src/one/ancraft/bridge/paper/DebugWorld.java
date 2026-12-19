package one.ancraft.bridge.paper;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.*;
import java.util.regex.*;
import org.bukkit.event.player.*;
import org.bukkit.event.entity.PlayerDeathEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import static one.ancraft.bridge.paper.MockDiscord.*;
import static one.ancraft.bridge.paper.Wire.*;

final class DebugWorld implements AutoCloseable {
    private final Path root;
    final MockDiscord discord;
    final PaperFixture paper;
    private final AtomicLong clock=new AtomicLong(System.currentTimeMillis());
    private final long epoch=clock.get();
    private BridgePlugin plugin;
    private BridgeService service;
    private FakeGateway gateway;
    private boolean configured=true;
    record GatewayCallbacks(BiConsumer<String,Map<String,Object>> event,Consumer<String> status){}
    static final class FakeGateway implements GatewayLink {
        final GatewayCallbacks callbacks;volatile boolean active;
        FakeGateway(BiConsumer<String,Map<String,Object>> event,Consumer<String> status){callbacks=new GatewayCallbacks(event,status);}
        public void start(){active=true;callbacks.status.accept("ready");}
        void event(String event,Map<String,Object> data){if(!active)throw new IllegalStateException("fixture gateway not active");callbacks.event.accept(event,data);}
        void status(String status){callbacks.status.accept(status);}
        public void close(){active=false;}
    }
    DebugWorld()throws IOException{
        root=Files.createTempDirectory("ancraft-paper-fixture-");
        discord=new MockDiscord();paper=new PaperFixture(root);
        writeConfig(true);
    }
    void writeConfig(boolean configured)throws IOException{writeConfig(configured,false);}
    void writeConfig(boolean configured,boolean webhook)throws IOException{
        if(plugin!=null)throw new IllegalStateException("disable before editing config");
        this.configured=configured;
        Files.writeString(root.resolve("bridge.properties"),configured?
            "discord.token=fixture-token\ndiscord.webhook.enabled=false\ndiscord.guild="+GUILD+"\ndiscord.chat="+CHAT+"\ndiscord.events="+EVENTS+"\ndiscord.alerts="+ALERTS+"\ndiscord.rankings="+RANK+"\ndiscord.panel-admins="+USER+"\nevents.ttl-seconds=60\nrank.refresh-seconds=60\nrank.scan-per-tick=1\nidentity.link-seconds=30\n"+(webhook?"discord.chat-webhook=https://discord.com/api/webhooks/"+WEBHOOK+"/fixture-webhook\nchat.aggregate-same-author=true\n":""):
            "discord.guild=\ndiscord.chat=\n");
    }
    List<String> tabs(String player,String...args){return plugin.onTabComplete(paper.player(player),new org.bukkit.command.Command(){},"playermeet",args);}
    void templates(String text)throws IOException{Files.writeString(root.resolve("messages.yml"),text);}
    Settings settings()throws IOException{return Settings.load(root.resolve("config.yml"),InputStream.nullInputStream());}
    void yaml(String text)throws IOException{Files.deleteIfExists(root.resolve("bridge.properties"));Files.writeString(root.resolve("config.yml"),text);}
    void policy(String json)throws IOException{Files.writeString(root.resolve("policies.json"),json);}
    boolean publish(String key,one.ancraft.bridge.core.Model.Snapshot snapshot){return plugin.publishSnapshot(key,snapshot);}
    Path data(){return root;}
    BridgePlugin entry(){return plugin;}
    void legacyAuto()throws IOException{
        var file=root.resolve("bridge.properties");Files.writeString(file,Files.readString(file).replace("discord.webhook.enabled=false\n",""));
    }
    void fresh()throws IOException{configured=false;Files.deleteIfExists(root.resolve("bridge.properties"));}
    void enable()throws Exception{
        if(plugin!=null)throw new IllegalStateException("already enabled");
        plugin=new BridgePlugin((config,path,mc,logger)->{
            service=new BridgeService(config,path,mc,logger,new DiscordRest(config.token(),discord.base(),uri->{
                if("discord.com".equals(uri.getHost())&&uri.getPath().startsWith("/api/webhooks/"))return discord.base().resolve(uri.getPath().substring(5)+(uri.getRawQuery()==null?"":"?"+uri.getRawQuery()));
                if(!"127.0.0.1".equals(uri.getHost()))throw new IllegalArgumentException("fixture network isolation");return uri;
            },clock::get),(token,event,status)->{gateway=new FakeGateway(event,status);return gateway;},clock::get);
            return service;
        },c->new DiscordRest(c.token(),discord.base()));
        plugin.onEnable();
        if(configured){await(()->service!=null&&service.status().startsWith("ready"));flush();}
    }
    void disable(){
        if(plugin==null)return;
        plugin.onDisable();plugin=null;paper.plugins.listeners.clear();service=null;
    }
    void flush()throws Exception{
        if(service!=null){service.flush().get(10,TimeUnit.SECONDS);service.flush().get(10,TimeUnit.SECONDS);}
        paper.scheduler.advance(1);
    }
    void await(BooleanSupplier predicate)throws Exception{
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(10);
        while(!predicate.getAsBoolean()){
            if(System.nanoTime()>deadline)throw new AssertionError("fixture timed out waiting for async worker");
            if(service!=null)service.flush().get(10,TimeUnit.SECONDS);
            paper.scheduler.advance(1);Thread.sleep(10);
        }
    }
    void advance(long ms)throws Exception{if(ms<0)throw new IllegalArgumentException("cannot rewind clock");clock.addAndGet(ms);paper.scheduler.advance(1);flush();}
    void ticks(int count)throws Exception{if(count<0||count>10000)throw new IllegalArgumentException("tick range");paper.scheduler.advance(count);flush();}
    void command(String player,String args)throws Exception{if(plugin==null)throw new IllegalStateException("plugin disabled");paper.command(plugin,player,args);flush();}
    void chat(String player,String text,boolean cancelled)throws Exception{paper.chat(player,text,cancelled);flush();}
    void event(String type,String text)throws Exception{
        Component c=text.equals("NULL")?null:Component.text(text);
        switch(type){case "join"->paper.plugins.fire(new PlayerJoinEvent(paper.bob,c));case "quit"->paper.plugins.fire(new PlayerQuitEvent(paper.bob,c));case "death"->paper.plugins.fire(new PlayerDeathEvent(c));case "achievement"->paper.plugins.fire(new PlayerAdvancementDoneEvent(c));default->throw new IllegalArgumentException(type);}flush();
    }
    void missed(String text,boolean attachment){discord.human(text,attachment);}
    void replay(Map<String,Object> m)throws Exception{gateway.event("MESSAGE_CREATE",m);flush();}
    List<String> complete(String player,String prefix){return plugin.onTabComplete(paper.player(player),new org.bukkit.command.Command(){},"bridge",new String[]{"tag",prefix});}
    String cursor()throws IOException{return Files.exists(root.resolve("history.cursor"))?Files.readString(root.resolve("history.cursor")).strip():"";}
    void incoming(String text,boolean attachment)throws Exception{gateway.event("MESSAGE_CREATE",discord.human(text,attachment));flush();}
    void ownEcho()throws Exception{
        var msg=discord.snapshot(CHAT).getLast();gateway.event("MESSAGE_CREATE",msg);flush();
    }
    void disconnect()throws Exception{gateway.status("offline: fixture");flush();}
    void reconnect()throws Exception{gateway.status("resumed");flush();}
    String interaction(String name,String uid,String code)throws Exception{
        String token="fixture-"+discord.next();
        Map<String,Object> data=map("name",name,"options",code==null?List.of():List.of(map("name","code","value",code)));
        gateway.event("INTERACTION_CREATE",map("id",discord.next(),"guild_id",GUILD,"token",token,"data",data,"member",map("user",MockDiscord.user(uid,"小明"),"nick","小明")));
        await(()->discord.reply(token)!=null);flush();return discord.reply(token);
    }
    String linkCode(String player){
        var m=Pattern.compile("/link ([A-Z0-9]{5})\\b").matcher(paper.player(player).last());
        if(!m.find())throw new IllegalStateException("no link code in player's last message");return m.group(1);
    }
    List<Map<String,Object>> messages(String channel){return discord.snapshot(switch(channel){case "chat"->CHAT;case "events"->EVENTS;case "alerts"->ALERTS;case "rank"->RANK;default->channel;});}
    int scheduled(){return paper.scheduler.pending();}
    String status(){return service==null?"disabled/not configured":service.status();}
    String visible(Component c){return PlainTextComponentSerializer.plainText().serialize(c);}
    long elapsed(){return clock.get()-epoch;}
    private static String redact(String s){return s.replaceAll("(?i)/link [a-z0-9]{5}","/link [fixture-redacted]");}
    void snapshot(){
        System.out.println("=== SAMPLE t="+elapsed()+"ms status="+status()+" scheduler="+scheduled()+" ===");
        for(String name:List.of("chat","events","alerts","rank")){
            var ms=messages(name);System.out.println("DISCORD "+name+" count="+ms.size());
            for(var m:ms)System.out.println("  "+str(m,"id")+" "+str(obj(m.get("author")),"username")+": "+redact(str(m,"content")).replace("\n"," | "));
        }
        for(var p:List.of(paper.alice,paper.bob,paper.hidden)){
            System.out.println("PAPER "+p.name+" inbox="+p.messages.size());
            if(p.messages.isEmpty())continue;
            Component c=p.messages.getLast();System.out.println("  "+redact(visible(c)));
            for(var segment:c.fixtureSegments())if(segment.click()!=null)System.out.println("  CLICK "+redact(segment.text())+" => "+segment.click().fixtureAction()+" "+Wire.json(redact(segment.click().fixtureValue())));
        }
    }
    @Override public void close()throws IOException{
        disable();discord.close();try(var files=Files.walk(root)){for(Path p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}
    }
}
