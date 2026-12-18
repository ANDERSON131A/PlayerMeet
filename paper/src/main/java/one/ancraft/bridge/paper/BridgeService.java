package one.ancraft.bridge.paper;
import java.io.*;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.*;
import java.util.regex.*;
import one.ancraft.bridge.core.*;
import static one.ancraft.bridge.core.Model.*;
import static one.ancraft.bridge.paper.Wire.*;

final class BridgeService implements AutoCloseable {
    private final Settings config;private final Consumer<String> log;private final DiscordRest rest;private final DiscordTransport transport;
    private final LinkRegistry links;private final Engine engine;private final FileCheckpoint checkpoint;private final GatewayLink gateway;
    private final one.ancraft.bridge.core.Ports.Clock clock;
    private final ScheduledExecutorService worker=Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"ancraft-core-worker");t.setDaemon(true);return t;});
    private final ExecutorService interactions=new ThreadPoolExecutor(2,2,0L,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<>(128),r->{Thread t=new Thread(r,"ancraft-interactions");t.setDaemon(true);return t;},new ThreadPoolExecutor.AbortPolicy());
    private final AtomicInteger waiting=new AtomicInteger();
    private final java.util.concurrent.atomic.AtomicBoolean needsResync=new java.util.concurrent.atomic.AtomicBoolean();
    private final java.util.concurrent.atomic.AtomicLong dropped=new java.util.concurrent.atomic.AtomicLong();
    private final Map<String,Long> profileUntil=new LinkedHashMap<>(), linkAttempts=new LinkedHashMap<>();
    private final Set<String> knownDiscordUsers=new LinkedHashSet<>();
    private volatile String status="starting";private volatile boolean closed;private volatile String health="initializing";
    private volatile Snapshot economy;
    BridgeService(Settings config,Path root,Consumer<Content> mc,Consumer<String> log)throws IOException{
        this(config,root,mc,log,new DiscordRest(config.token()),Gateway::new,System::currentTimeMillis);
    }
    BridgeService(Settings config,Path root,Consumer<Content> mc,Consumer<String> log,DiscordRest rest,GatewayLink.Factory gatewayFactory,one.ancraft.bridge.core.Ports.Clock clock)throws IOException{
        this.config=config;this.log=log;this.rest=rest;this.clock=clock;transport=new DiscordTransport(rest,config,mc,clock);links=new LinkRegistry(root.resolve("account-links.properties"));
        checkpoint=new FileCheckpoint(root.resolve("runtime-state.bin"),FileCheckpoint.scope(config));
        try{
            State recovered=checkpoint.load().withoutLinks();
            engine=new Engine(clock,transport,key->{Snapshot current=economy;if(current==null)throw new one.ancraft.bridge.core.Ports.ProviderException("economy not sampled");return current;},(actor,action,target)->!target.startsWith("private:")&&!target.startsWith("broadcast:"),config.configuration(),recovered,4096,checkpoint);
            for(var e:links.links().entrySet())engine.identity().link(e.getKey(),e.getValue(),true);
            for(String ep:config.endpoints())engine.disconnect(ep);
            engine.checkpoint();
            gateway=gatewayFactory.open(config.token(),this::gatewayEvent,this::gatewayStatus);
        }catch(IOException|RuntimeException e){checkpoint.close();throw e;}
    }
    void start(){
        worker.execute(()->initialize(0));
        worker.scheduleWithFixedDelay(this::pump,100,250,TimeUnit.MILLISECONDS);
    }
    private void initialize(int attempt){
        if(closed)return;
        try{transport.initialize();registerCommands();gateway.start();}
        catch(Exception e){if(closed)return;status="initialization failed; retrying";log.accept("Discord initialization failed: "+safe(e));try{worker.schedule(()->initialize(Math.min(attempt+1,4)),Math.min(60,5L<<attempt),TimeUnit.SECONDS);}catch(RejectedExecutionException ignored){}}
    }
    CompletableFuture<Void> flush(){
        var done=new CompletableFuture<Void>();
        if(closed){done.completeExceptionally(new IllegalStateException("closed"));return done;}
        try{worker.execute(()->{pump();done.complete(null);});}catch(RejectedExecutionException e){done.completeExceptionally(e);}
        return done;
    }
    one.ancraft.bridge.core.Ports.Clock clock(){return clock;}
    void economy(Snapshot snap){economy=snap;}
    String status(){return status+" | queued tasks="+waiting.get()+" | "+health+" dropped="+dropped.get();}
    private static String safe(Exception e){return e.getClass().getSimpleName();} // never include HTTP credentials
    private boolean submit(Runnable r){
        if(closed)return false;
        if(waiting.incrementAndGet()>4096){waiting.decrementAndGet();dropped.incrementAndGet();return false;}
        try{worker.execute(()->{try{r.run();engine.checkpoint();pump();}catch(RuntimeException e){log.accept("Bridge task failed: "+safe(e));}finally{waiting.decrementAndGet();}});return true;}catch(RejectedExecutionException e){waiting.decrementAndGet();return false;}
    }
    private long lastError;
    private void pump(){try{if(needsResync.getAndSet(false)){transport.invalidate();for(String ep:config.endpoints())engine.disconnect(ep);if(status.equals("ready")||status.equals("resumed"))for(String ep:config.endpoints())try{engine.reconnect(ep);}catch(RuntimeException ex){log.accept("Channel resync deferred");}}engine.pump();health="pending="+engine.pending()+" uncertain="+engine.uncertain().size();}catch(RuntimeException e){health="delivery deferred: "+safe(e);long now=clock.now();if(now-lastError>10000){log.accept("Core deferred: "+safe(e));lastError=now;}}}
    private void gatewayStatus(String next){status=next;if(!submit(()->{
        transport.invalidate();
        if(next.equals("ready")||next.equals("resumed")){for(String ep:config.endpoints())try{engine.reconnect(ep);engine.retryUncertain(ep);}catch(RuntimeException e){log.accept("Channel resync failed: "+ep);}}
        else for(String ep:config.endpoints())engine.disconnect(ep);
    }))needsResync.set(true);}
    private void registerCommands()throws Exception{
        String root="applications/"+transport.ownId()+"/guilds/"+config.guild()+"/commands";
        var link=rest.request("POST",root,map("name","link","description","Link your Minecraft account","type",1,"options",List.of(map("name","code","description","One-time code from /bridge link","type",3,"required",true))),true);
        if(link.code()/100!=2)log.accept("Register /link HTTP "+link.code());
        if(config.rank()&&!config.ranks().isBlank()){
            var top=rest.request("POST",root,map("name","topmoney","description","Create or refresh the live wealth panel","type",1),true);
            if(top.code()/100!=2)log.accept("Register /topmoney HTTP "+top.code());
        }
    }
    private void gatewayEvent(String type,Map<String,Object> d){
        if(type.equals("INTERACTION_CREATE")){interaction(d);return;}
        if(type.equals("MESSAGE_CREATE")){if(!submit(()->message(d)))needsResync.set(true);}
        else if(type.equals("MESSAGE_DELETE")){if(!submit(()->{String ch=str(d,"channel_id");if(config.endpoints().contains(Settings.ep(ch))){var ref=new Ref(Settings.ep(ch),str(d,"id"));transport.removed(ref);engine.deleted(ref);}}))needsResync.set(true);}
        else if(type.equals("MESSAGE_DELETE_BULK")){if(!submit(()->{String ch=str(d,"channel_id");if(config.endpoints().contains(Settings.ep(ch)))for(Object id:arr(d.get("ids"))){var ref=new Ref(Settings.ep(ch),id.toString());transport.removed(ref);engine.deleted(ref);}}))needsResync.set(true);}
    }
    private Profile profile(Map<String,Object> user,Map<String,Object> member){
        String id=str(user,"id"),u=str(user,"username"),global=str(user,"global_name"),nick=str(member,"nick");
        if(!id(id))throw new IllegalArgumentException("Invalid Discord user");
        knownDiscordUsers.add(id);while(knownDiscordUsers.size()>16384)knownDiscordUsers.remove(knownDiscordUsers.iterator().next());
        String av=str(user,"avatar"),gav=str(member,"avatar");
        String label=global.isBlank()?u:global;
        String avatar=av.isBlank()?"https://cdn.discordapp.com/embed/avatars/"+(new java.math.BigInteger(id).shiftRight(22).mod(java.math.BigInteger.valueOf(6)))+".png":"https://cdn.discordapp.com/avatars/"+id+"/"+av+".png?size=128";
        String realm=gav.isBlank()?"":"https://cdn.discordapp.com/guilds/"+config.guild()+"/users/"+id+"/avatars/"+gav+".png?size=128";
        return new Profile(dc(id),label,avatar,nick,realm);
    }
    private void message(Map<String,Object> d){
        String ch=str(d,"channel_id");if(!config.endpoints().contains(Settings.ep(ch)))return;
        var msg=transport.observed(d);if(transport.isTail(msg))engine.observe(msg);
        var author=obj(d.get("author"));if(!ch.equals(config.chat())||!config.toMc()||transport.mine(d)||bool(author,"bot")||!str(d,"webhook_id").isBlank()||!str(d,"guild_id").equals(config.guild()))return;
        String id=str(author,"id");if(!id(id))return;
        engine.identity().profile(profile(author,obj(d.get("member"))));
        List<Part> parts=new ArrayList<>();parts.add(new Part(Kind.ACTION,"[@] ",dc(id)));
        Map<String,String> mentions=new HashMap<>();
        for(Object item:arr(d.get("mentions"))){var u=obj(item);String uid=str(u,"id");if(id(uid)){String label=str(u,"global_name");mentions.put(uid,label.isBlank()?str(u,"username"):label);engine.identity().profile(profile(u,Map.of()));}}
        String content=str(d,"content");Matcher m=Pattern.compile("<@!?([0-9]{16,22})>").matcher(content);int from=0;
        while(m.find()){if(m.start()>from)parts.add(Part.text(content.substring(from,m.start())));String target=m.group(1);parts.add(mentions.containsKey(target)?new Part(Kind.MENTION,"@"+mentions.get(target),dc(target)):Part.text("@user"));from=m.end();}
        if(from<content.length())parts.add(Part.text(content.substring(from)));
        for(Object a:arr(d.get("attachments"))){var v=obj(a);String url=str(v,"url"),filename=str(v,"filename");if(!url.startsWith("https://cdn.discordapp.com/")&&!url.startsWith("https://media.discordapp.net/"))continue;try{parts.add(new Part(Kind.ATTACHMENT," ["+filename+"]",url));}catch(IllegalArgumentException ignored){}}
        engine.accept(new Event("discord:"+str(d,"id"),Settings.ep(ch),"chat.received",dc(id),"public",parts,Set.of(Settings.ep(ch)),false));
    }
    private static void bound(Map<String,Long> m){while(m.size()>16384)m.remove(m.keySet().iterator().next());}
    private void refreshProfile(String mc){
        String linked=links.links().get(mc);if(linked==null)return;long now=clock.now();if(profileUntil.getOrDefault(linked,0L)>now)return;
        try{var r=rest.get("guilds/"+config.guild()+"/members/"+linked.substring(3));if(r.code()==200){engine.identity().profile(profile(obj(r.object().get("user")),r.object()));profileUntil.put(linked,now+300000);}else profileUntil.put(linked,now+30000);}catch(Exception e){profileUntil.put(linked,now+30000);}finally{bound(profileUntil);}
    }
    boolean chat(String uuid,String name,String text,String target){
        return submit(()->{
            String actor="mc:"+uuid;engine.identity().profile(new Profile(actor,name,"https://mc-heads.net/avatar/"+uuid+"/128","",""));
            refreshProfile(actor);List<Part> parts=new ArrayList<>();
            if(target!=null&&id(target)){if(!knownDiscordUsers.contains(target)){log.accept("Mention target not observed in configured guild");return;}var mention=engine.identity().mention(actor,dc(target),clock.now()+30000,true);if(mention.isEmpty()){log.accept("Mention rate limited");return;}parts.add(mention.get());parts.add(Part.text(" "));}
            parts.add(Part.text(text));if(engine.accept(new Event(UUID.randomUUID().toString(),Settings.MC,"chat.received",actor,"public",parts,Set.of(Settings.MC),false))==Engine.Intake.REJECTED)dropped.incrementAndGet();
        });
    }
    void event(String kind,String text){submit(()->{if(engine.accept(Event.text(UUID.randomUUID().toString(),Settings.MC,kind,"",text))==Engine.Intake.REJECTED)dropped.incrementAndGet();});}
    void linkCode(String uuid,Consumer<String> response){if(!submit(()->response.accept("Discord /link code:"+links.issue("mc:"+uuid,clock.now(),config.linkTtl())+"（請勿分享給其他人）")))response.accept("Bridge busy");}
    void unlink(String uuid,Consumer<String> response){if(!submit(()->{try{String mc="mc:"+uuid;boolean done=links.unlink(mc);if(done)engine.identity().unlink(mc);response.accept(done?"已解除綁定":"尚未綁定");}catch(IOException e){response.accept("儲存失敗，未解除");}}))response.accept("Bridge busy");}
    private void interaction(Map<String,Object> d){
        if(!str(d,"guild_id").equals(config.guild()))return;
        String command=str(obj(d.get("data")),"name");if(!Set.of("link","topmoney").contains(command))return;
        String interactionId=str(d,"id"),token=str(d,"token");if(!id(interactionId)||!token.matches("[A-Za-z0-9._-]+"))return;
        try{interactions.execute(()->{
            try{
                var ack=rest.request("POST","interactions/"+interactionId+"/"+token+"/callback",map("type",5,"data",map("flags",64)),false);
                if(ack.code()/100!=2)return;
                if(!submit(()->{
                    String answer;
                    try{answer=handleCommand(command,d);}catch(Exception e){answer="Operation failed";}
                    final String result=answer;
                    try{interactions.execute(()->reply(token,result));}catch(RejectedExecutionException ignored){}
                }))reply(token,"Bridge busy; try again.");
            }catch(Exception e){log.accept("Interaction acknowledgement failed");}
        });}catch(RejectedExecutionException ignored){}
    }
    private void reply(String token,String text){
        try{rest.request("PATCH","webhooks/"+transport.ownId()+"/"+token+"/messages/@original",map("content",text,"allowed_mentions",map("parse",List.of())),false);}catch(Exception e){log.accept("Interaction reply failed");}
    }
    private String handleCommand(String command,Map<String,Object> d)throws IOException{
        var member=obj(d.get("member"));var user=obj(member.get("user"));String id=str(user,"id");if(!id(id))return "Invalid user";
        if(command.equals("topmoney")){if(!config.panelAdmins().contains(id))return "You are not authorized to create a public panel.";return engine.command("topmoney",dc(id))?"Panel requested.":"Panel disabled.";}
        long now=clock.now();if(now-linkAttempts.getOrDefault(id,0L)<3000)return "Wait before retrying.";linkAttempts.put(id,now);bound(linkAttempts);
        var options=arr(obj(d.get("data")).get("options"));String code=options.isEmpty()?"":str(obj(options.getFirst()),"value");
        if(!code.matches("[0-9]{8}"))return "Invalid or expired code.";
        var candidate=links.consume(code,now);if(candidate.isEmpty())return "Invalid or expired code.";
        String mc=candidate.get();if(!links.put(mc,dc(id)))return "An account is already linked. Unlink first.";
        if(!engine.identity().link(mc,dc(id),true)){links.unlink(mc);return "Link conflict";}
        engine.identity().profile(profile(user,member));return "Account linked.";
    }
    void recovery(String action,String operation,Consumer<String> reply){
        if(!submit(()->{
            if(action.equals("queue")){var c=engine.counts();var unknown=engine.uncertain();reply.accept(c+" | uncertain="+unknown.size()+" first="+unknown.stream().limit(20).toList());}
            else if(action.equals("retry")){engine.uncertain().stream().map(Engine.Uncertain::endpoint).distinct().forEach(engine::retryUncertain);reply.accept("Reconciliation requested; unknown creates will not be resent.");}
            else if(action.equals("abandon"))reply.accept(engine.abandonUncertain(operation)?"Abandoned; no resend. Inspect the channel for any existing message.":"Unknown operation.");
        }))reply.accept("Bridge busy");
    }
    private void releaseCheckpoint(){try{checkpoint.close();}catch(IOException e){log.accept("Checkpoint close failed");}}
    @Override public void close(){
        closed=true;gateway.close();worker.shutdownNow();interactions.shutdownNow();
        try{if(worker.awaitTermination(2,TimeUnit.SECONDS)){releaseCheckpoint();return;}}catch(InterruptedException ex){Thread.currentThread().interrupt();}
        // Do not release the writer lock while the previous worker can still write.
        Thread cleanup=new Thread(()->{try{while(!worker.awaitTermination(1,TimeUnit.SECONDS)){}releaseCheckpoint();}catch(InterruptedException ex){Thread.currentThread().interrupt();}},"playermeet-checkpoint-close");cleanup.setDaemon(true);cleanup.start();
    }
}
