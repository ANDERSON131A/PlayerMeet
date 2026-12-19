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
    private volatile Settings config;private final Consumer<String> log;private final DiscordRest rest;private final DiscordTransport transport;
    private final AsyncMutations mutations;private final LinkRegistry links;private Engine engine;private final FileCheckpoint checkpoint;private final GatewayLink gateway;
    private final one.ancraft.bridge.core.Ports.Clock clock;
    private final ScheduledExecutorService worker=Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"ancraft-core-worker");t.setDaemon(true);return t;});
    private final ExecutorService interactions=new ThreadPoolExecutor(2,2,0L,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<>(128),r->{Thread t=new Thread(r,"ancraft-interactions");t.setDaemon(true);return t;},new ThreadPoolExecutor.AbortPolicy());
    private final ExecutorService historyIO=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"playermeet-history-read");t.setDaemon(true);return t;});
    private final java.util.concurrent.atomic.AtomicBoolean historyRunning=new java.util.concurrent.atomic.AtomicBoolean();
    private final HistoryRecovery history;
    private String historyCursor;private boolean historyFault;
    private long nextHistory,historyRecovered,historyFailures;
    private volatile String historyStatus="not initialized";
    private final AtomicInteger waiting=new AtomicInteger();
    private final java.util.concurrent.atomic.AtomicBoolean needsResync=new java.util.concurrent.atomic.AtomicBoolean();
    private final java.util.concurrent.atomic.AtomicLong dropped=new java.util.concurrent.atomic.AtomicLong();
    private final Map<String,Long> profileUntil=new LinkedHashMap<>(), linkAttempts=new LinkedHashMap<>();
    private final MentionDirectory directory=new MentionDirectory();
    private volatile String status="starting";private volatile boolean closed;private volatile String health="initializing";
    private final SnapshotRegistry providers;

    private volatile List<String> panelIds=List.of();
    List<String> panelIds(){return panelIds;}
    private volatile Set<String> activeCommands=Set.of(),registeredCommands=Set.of();
    private boolean commandsPending=true;
    private long nextCommandSync;
    private final one.ancraft.bridge.core.Ports.Authorization authorization=(actor,action,target)->!target.startsWith("private:")&&!target.startsWith("broadcast:");
    BridgeService(Settings config,Path root,Consumer<Content> mc,Consumer<String> log)throws IOException{
        this(config,root,mc,log,new DiscordRest(config.token()),Gateway::new,System::currentTimeMillis);
    }
    BridgeService(Settings config,Path root,Consumer<Content> mc,Consumer<String> log,DiscordRest rest,GatewayLink.Factory gatewayFactory,one.ancraft.bridge.core.Ports.Clock clock)throws IOException{
        this.config=config;this.log=log;this.rest=rest;this.clock=clock;providers=new SnapshotRegistry(clock,180000);configureProviders(config.configuration());transport=new DiscordTransport(rest,config,mc,clock);transport.warnings(log);links=new LinkRegistry(root.resolve("account-links.properties"));mutations=new AsyncMutations(transport);
        transport.presence=new PresenceCard(root,rest,()->roster.names().stream().map(Listed::name).toList(),log,config.hooks());
        checkpoint=new FileCheckpoint(root.resolve("runtime-state.bin"),FileCheckpoint.scope(config));
        try{
            State recovered=checkpoint.load().withoutLinks();
            history=new HistoryRecovery(rest,config.guild(),config.chat(),root.resolve("history.cursor"));
            if(config.recoverHistory()&&config.toMc())try{historyCursor=history.load();}catch(IOException e){historyFault=true;historyStatus="invalid cursor; recovery paused, inspect history.cursor";}
            engine=new Engine(clock,mutations,providers,authorization,config.configuration(),recovered,4096,checkpoint);
            for(var e:links.links().entrySet())engine.identity().link(e.getKey(),e.getValue(),true);
            for(String ep:config.endpoints())engine.disconnect(ep);
            engine.checkpoint();
            gateway=gatewayFactory.open(config.token(),this::gatewayEvent,this::gatewayStatus);
        }catch(IOException|RuntimeException e){mutations.close();checkpoint.close();throw e;}
    }
    void start(){
        worker.execute(()->initialize(0));
        worker.scheduleWithFixedDelay(this::pump,100,250,TimeUnit.MILLISECONDS);
        worker.scheduleWithFixedDelay(transport::maintainHook,5,5,TimeUnit.SECONDS);
    }
    private void initialize(int attempt){
        if(closed)return;
        try{transport.initialize();syncCommands();
            if(config.recoverHistory()&&config.toMc()&&!historyFault&&historyCursor==null){
                try{var baseline=history.fetch(null);history.save(baseline.cursor());historyCursor=baseline.cursor();historyStatus="baseline ready";}
                catch(Exception e){historyFailures++;historyStatus="baseline unavailable";}
            }
            nextHistory=clock.now()+30000;gateway.start();}
        catch(Exception e){if(closed)return;status="initialization failed; retrying";log.accept("Discord initialization failed: "+safe(e));try{worker.schedule(()->initialize(Math.min(attempt+1,4)),Math.min(60,5L<<attempt),TimeUnit.SECONDS);}catch(RejectedExecutionException ignored){}}
    }
    CompletableFuture<Void> flush(){
        var done=new CompletableFuture<Void>();
        if(closed){done.completeExceptionally(new IllegalStateException("closed"));return done;}
        try{worker.execute(()->flushStep(done));}catch(RejectedExecutionException e){done.completeExceptionally(e);}
        return done;
    }
    private void flushStep(CompletableFuture<Void> done){
        if(closed){done.completeExceptionally(new IllegalStateException("closed"));return;}
        pump();if(engine.inFlight()==0&&pendingReplies.get()==0){done.complete(null);return;}
        try{worker.schedule(()->flushStep(done),10,TimeUnit.MILLISECONDS);}catch(RejectedExecutionException ex){done.completeExceptionally(ex);}
    }
    one.ancraft.bridge.core.Ports.Clock clock(){return clock;}
    void economy(Optional<Snapshot> snap){
        if(snap.isEmpty()||!providers.publish("economy",snap.get()))providers.withdraw("economy");
    }
    private final AtomicInteger pendingReplies=new AtomicInteger();
    record Listed(UUID uuid,String name){}
    private record Roster(List<Listed> names,int capacity){}
    private volatile Roster roster=new Roster(List.of(),0);
    private static final String LIST_FORMAT="**正在公開顯示的線上玩家有 〖`✔`〗⫸{count}/{max} 》**\n```\n{players}\n```";
    private boolean listLinked,windowLinked;
    private String listTrigger="", listFormat="",listEmpty="",listPlayer="",listSeparator="";
    private boolean listEmbed;
    private final Map<String,String> replies=new LinkedHashMap<>();
    private final Set<String> responded=new LinkedHashSet<>();
    void configureChat(Properties messages){
        replies.clear();listTrigger=messages.getProperty("list.trigger","list");
        listEmbed=Boolean.parseBoolean(messages.getProperty("list.embed","false"));
        listLinked=Boolean.parseBoolean(messages.getProperty("list.linked","true"));
        windowLinked=Boolean.parseBoolean(messages.getProperty("window.linked","true"));
        transport.presence.codeblock=Boolean.parseBoolean(messages.getProperty("window.codeblock","false"));
        transport.presence.plan=config.hooks();
        String legacy=messages.getProperty("list.format","線上 {count} 人　{players}");
        boolean classic=legacy.equals("線上 {count} 人　{players}")||legacy.equals(LIST_FORMAT)
            ||legacy.equals("**正在公開顯示的線上玩家有 〖`✔`〗⫸{count} 》**\n{players}");
        listFormat=classic?LIST_FORMAT:legacy;
        listEmpty=messages.getProperty("list.empty",classic?"**`〖⚠〗⫸`沒有可顯示的線上玩家**":listFormat);
        listPlayer=messages.getProperty("list.player",classic?"丨✅丨《{displayname}》丨":"{displayname}");
        listSeparator=messages.getProperty("list.separator",classic?"+丨 \r\n":"、");
        for(int n=1;n<=32;n++){
            String key="replies.r"+n+".",trigger=messages.getProperty(key+"trigger",""),text=messages.getProperty(key+"text","");
            if(!trigger.isBlank()&&!text.isBlank())replies.put(trigger,text);
        }
    }
    void players(List<Listed> names,int capacity){roster=new Roster(List.copyOf(names),capacity);online(names.size());}
    private static String literalName(String name){
        return name.replaceAll("\\R"," ").replace("@","＠").replace("`","｀");
    }
    private String renderList(){
        var snapshot=roster;
        var names=snapshot.names();
        String template=(names.isEmpty()?listEmpty:listFormat)
            .replace("{count}",Integer.toString(names.size())).replace("{max}",Integer.toString(snapshot.capacity()));
        boolean fenced=template.contains("```");
        var accounts=listLinked?links.links():Map.<String,String>of();
        var rows=new StringBuilder();
        int budget=(listEmbed?4096:1901)-template.replace("{players}","").length();
        String separator="";
        for(int n=0;n<names.size();n++){
            var player=names.get(n);
            String row=listPlayer.replace("{displayname}",literalName(player.name()));
            String account=accounts.get("mc:"+player.uuid());
            if(account!=null){
                String id=account.substring(3);
                // Discord does not resolve <@id> inside a fenced code block.
                String label=fenced?engine.identity().knownProfile(account)
                    .map(p->p.realmLabel().isBlank()?p.label():p.realmLabel()).filter(s->!s.isBlank()).orElse(id):id;
                row+="+丨"+(fenced?"@"+literalName(label):"<@"+id+">");
            }
            if(fenced&&rows.length()+separator.length()+row.length()+(n+1<names.size()?16:0)>budget){
                rows.append(n==0?"":"\n").append("…另 ").append(names.size()-n).append(" 人");
                break;
            }
            rows.append(separator).append(row);
            separator=account!=null&&listSeparator.equals("+丨 \r\n")?"\r\n":listSeparator;
        }
        return template.replace("{players}",rows.toString());
    }
    private static final Pattern PASTE=Pattern.compile("(?i)^/link[ \t]+([a-z0-9]{5})$");
    static boolean linkText(String input){return input.strip().matches("(?is)^/link(?:\\s.*)?$");}
    private boolean chatCommand(Map<String,Object> d,boolean live){
        String input=str(d,"content").strip(),mid=str(d,"id");
        boolean link=linkText(input);
        String answer=link?"":replies.get(input);
        boolean listing=!link&&!listTrigger.isBlank()&&listTrigger.equalsIgnoreCase(input);
        if(listing)answer=renderList();
        if(answer==null)return false;
        if(!live||!responded.add(mid))return true;
        while(responded.size()>4096)responded.remove(responded.iterator().next());
        if(link){
            Matcher match=PASTE.matcher(input);
            if(!match.matches())return true;
            try{answer=bind(obj(d.get("author")),obj(d.get("member")),match.group(1));}
            catch(IOException e){answer="綁定儲存失敗，請重新取得綁定碼。";}
            if(answer.equals("Wait before retrying."))return true;
        }
        boolean embed=listing&&listEmbed;
        int limit=embed?4096:1901;
        if(answer.length()>limit){
            int end=limit-1;
            if(Character.isHighSurrogate(answer.charAt(end-1)))end--;
            answer=answer.substring(0,end)+"…";
        }
        var payload=map("allowed_mentions",map("parse",List.of()),"nonce",mid,"enforce_nonce",true);
        if(embed)payload.put("embeds",List.of(map("color",0x6283a0,"description",answer)));
        else payload.put("content",answer);
        pendingReplies.incrementAndGet();
        try{interactions.execute(()->{
            try{var result=rest.request("POST","channels/"+config.chat()+"/messages",payload,true);
                if(result.code()/100==2)submit(()->{var m=transport.observed(result.object());if(transport.isTail(m))engine.observe(m);});
                else log.accept("Chat command response HTTP "+result.code());
            }catch(Exception ex){log.accept("Chat command response failed");}finally{pendingReplies.decrementAndGet();}
        });}catch(RejectedExecutionException ex){pendingReplies.decrementAndGet();dropped.incrementAndGet();}
        return true;
    }
    void online(int count){providers.publish("online",new Snapshot(List.of(new Rank("Online players",count)),true));}
    boolean publishCustom(String key,Snapshot snap){return !closed&&key!=null&&key.startsWith("custom.")&&providers.publish(key,snap);}
    boolean withdrawCustom(String key){return !closed&&key!=null&&key.startsWith("custom.")&&providers.withdraw(key);}
    private void configureProviders(Configuration c){
        Set<String> keys=new HashSet<>(Set.of("economy","online"));Set<String> commands=new HashSet<>();
        for(Panel p:c.panels()){keys.add(p.provider());commands.add(p.command());}providers.configure(keys);panelIds=c.panels().stream().map(Panel::id).sorted().toList();activeCommands=Set.copyOf(commands);
    }
    String status(){return status+" | webhook="+transport.hookStatus()+" | queued tasks="+waiting.get()+" | "+health+" dropped="+dropped.get()+" | history="+historyStatus;}
    private static String safe(Exception e){return e.getClass().getSimpleName();} // never include HTTP credentials
    private boolean submit(Runnable r){
        if(closed)return false;
        if(waiting.incrementAndGet()>4096){waiting.decrementAndGet();dropped.incrementAndGet();return false;}
        try{worker.execute(()->{try{r.run();engine.checkpoint();pump();}catch(RuntimeException e){log.accept("Bridge task failed: "+safe(e));}finally{waiting.decrementAndGet();}});return true;}catch(RejectedExecutionException e){waiting.decrementAndGet();return false;}
    }
    private long lastError;
    private void pump(){try{if(needsResync.getAndSet(false)){nextHistory=clock.now();transport.invalidate();for(String ep:config.endpoints())engine.disconnect(ep);if(status.equals("ready")||status.equals("resumed"))for(String ep:config.endpoints())try{engine.reconnect(ep);}catch(RuntimeException ex){log.accept("Channel resync deferred");}}engine.pump();if(clock.now()>=nextHistory&&onlineGateway())startHistory();if(commandsPending&&clock.now()>=nextCommandSync&&!transport.ownId().isBlank()&&(status.equals("ready")||status.equals("resumed")))syncCommands();health="pending="+engine.pending()+" uncertain="+engine.uncertain().size()+" inFlight="+engine.inFlight();}catch(RuntimeException e){health="delivery deferred: "+safe(e);long now=clock.now();if(now-lastError>10000){log.accept("Core deferred: "+safe(e));lastError=now;}}}
    private boolean onlineGateway(){return status.equals("ready")||status.equals("resumed");}
    private void gatewayStatus(String next){String previous=status;status=next;if(!submit(()->{
        transport.invalidate();
        if(next.equals("ready")||next.equals("resumed")){for(String ep:config.endpoints())try{engine.reconnect(ep);engine.retryUncertain(ep);}catch(RuntimeException e){log.accept("Channel resync failed: "+ep);}}
        else for(String ep:config.endpoints())engine.disconnect(ep);
        if(onlineGateway()&&!previous.equals("starting"))nextHistory=clock.now();
    }))needsResync.set(true);}
    private void startHistory(){
        if(historyFault){nextHistory=clock.now()+30000;return;}
        if(!config.recoverHistory()||!config.toMc()){historyStatus="disabled";nextHistory=clock.now()+30000;return;}
        if(closed||!historyRunning.compareAndSet(false,true))return;
        nextHistory=clock.now()+30000;String cursor=historyCursor;
        try{historyIO.execute(()->{
            HistoryRecovery.Batch batch=null;String failure=null;
            try{batch=history.fetch(cursor);}catch(Exception e){failure=e instanceof HistoryRecovery.Failure f?f.getMessage():safe(e);}
            final HistoryRecovery.Batch result=batch;final String error=failure;
            if(!submit(()->{
                try{
                    if(error!=null){historyFailures++;historyStatus="deferred: "+error;return;}
                    long accepted=0;
                    for(var m:result.messages()){
                        var intake=message(m,false);
                        if(intake==Engine.Intake.REJECTED)throw new IOException("History intake full");
                        if(intake==Engine.Intake.ACCEPTED)accepted++;
                    }
                    engine.checkpoint(); // durable before cursor advancement, so crash replay is deduplicated
                    if(!Objects.equals(historyCursor,result.cursor()))history.save(result.cursor());
                    historyCursor=result.cursor();historyRecovered+=accepted;
                    historyStatus="cursor="+historyCursor+" recovered="+historyRecovered+" failures="+historyFailures;
                }catch(IOException|RuntimeException e){historyFailures++;historyStatus="commit deferred: "+safe(e);}
                finally{historyRunning.set(false);}
            }))historyRunning.set(false);
        });}catch(RejectedExecutionException e){historyRunning.set(false);}
    }
    private static boolean ourCommand(Map<String,Object> command){
        String name=str(command,"name"),desc=str(command,"description");
        return desc.startsWith("PlayerMeet panel: ")||name.equals("link")&&(desc.equals("PlayerMeet: link Minecraft account")||desc.equals("Link your Minecraft account"))||name.equals("topmoney")&&desc.equals("Create or refresh the live wealth panel");
    }
    private static boolean linkOptionsCurrent(Map<String,Object> old,Map<String,Object> desired){
        var options=arr(old.get("options"));
        if(options.size()!=1)return false;
        var option=obj(options.getFirst());
        return str(option,"name").equals("code")&&lng(option,"type")==3&&bool(option,"required")
            &&str(option,"description").equals(str(obj(arr(desired.get("options")).getFirst()),"description"))
            &&!option.containsKey("choices")&&!option.containsKey("min_length")&&!option.containsKey("max_length");
    }
    private void syncCommands(){
        nextCommandSync=clock.now()+30000;commandsPending=true;
        try{
            String root="applications/"+transport.ownId()+"/guilds/"+config.guild()+"/commands";
            var listed=rest.get(root);if(listed.code()!=200||!(listed.body() instanceof List<?>)){log.accept("Command registry GET HTTP "+listed.code());return;}
            Map<String,Map<String,Object>> existing=new HashMap<>();
            for(Object item:arr(listed.body())){var m=obj(item);if(lng(m,"type")==1||!m.containsKey("type"))existing.put(str(m,"name"),m);}
            Map<String,Map<String,Object>> desired=new LinkedHashMap<>();
            desired.put("link",map("name","link","description","PlayerMeet: link Minecraft account","type",1,"options",List.of(map("name","code","description","五位英數綁定碼，不分大小寫","type",3,"required",true))));
            for(Panel p:engine.configuration().panels())desired.put(p.command(),map("name",p.command(),"description","PlayerMeet panel: "+p.id(),"type",1));
            Set<String> known=new HashSet<>();boolean success=true;
            for(var old:existing.values())if(ourCommand(old))known.add(str(old,"name"));
            for(var e:desired.entrySet()){
                var old=existing.get(e.getKey());
                if(old!=null&&!ourCommand(old)){success=false;log.accept("Slash command name conflict: "+e.getKey());continue;}
                if(old!=null&&str(old,"description").equals(str(e.getValue(),"description"))&&(!e.getKey().equals("link")||linkOptionsCurrent(old,e.getValue()))){known.add(e.getKey());continue;}
                var result=rest.request("POST",root,e.getValue(),true);
                if(result.code()/100==2)known.add(e.getKey());else{success=false;log.accept("Register /"+e.getKey()+" HTTP "+result.code());}
            }
            for(var old:existing.values())if(ourCommand(old)&&!desired.containsKey(str(old,"name"))&&id(str(old,"id"))){
                var result=rest.request("DELETE",root+"/"+str(old,"id"),null,true);
                if(result.code()/100==2||result.code()==404)known.remove(str(old,"name"));else success=false;
            }
            registeredCommands=Set.copyOf(known);commandsPending=!success;
        }catch(Exception e){log.accept("Command registration deferred: "+safe(e));}
    }
    private void gatewayEvent(String type,Map<String,Object> d){
        if(type.equals("INTERACTION_CREATE")){interaction(d);return;}
        if(type.equals("MESSAGE_CREATE")){if(!submit(()->{if(message(d,true)==Engine.Intake.REJECTED){dropped.incrementAndGet();nextHistory=clock.now();}}))needsResync.set(true);}
        else if(type.equals("MESSAGE_DELETE")){if(!submit(()->{String ch=str(d,"channel_id");if(config.endpoints().contains(Settings.ep(ch))){var ref=new Ref(Settings.ep(ch),str(d,"id"));transport.removed(ref);engine.deleted(ref);}}))needsResync.set(true);}
        else if(type.equals("MESSAGE_DELETE_BULK")){if(!submit(()->{String ch=str(d,"channel_id");if(config.endpoints().contains(Settings.ep(ch)))for(Object id:arr(d.get("ids"))){var ref=new Ref(Settings.ep(ch),id.toString());transport.removed(ref);engine.deleted(ref);}}))needsResync.set(true);}
    }
    private Profile profile(Map<String,Object> user,Map<String,Object> member){
        String id=str(user,"id"),u=str(user,"username"),global=str(user,"global_name"),nick=str(member,"nick");
        if(!id(id))throw new IllegalArgumentException("Invalid Discord user");

        String av=str(user,"avatar"),gav=str(member,"avatar");
        // REST history and mention objects may omit guild fields. Explicit null clears them.
        var previous=engine.identity().knownProfile(dc(id));
        if(!member.containsKey("nick"))nick=previous.map(Profile::realmLabel).orElse("");
        String label=global.isBlank()?u:global;directory.observe(id,nick.isBlank()?label:nick,u);
        String avatar=av.isBlank()?"https://cdn.discordapp.com/embed/avatars/"+(new java.math.BigInteger(id).shiftRight(22).mod(java.math.BigInteger.valueOf(6)))+".png":"https://cdn.discordapp.com/avatars/"+id+"/"+av+".png?size=128";
        String realm=gav.isBlank()?"":"https://cdn.discordapp.com/guilds/"+config.guild()+"/users/"+id+"/avatars/"+gav+".png?size=128";
        if(!member.containsKey("avatar"))realm=previous.map(Profile::realmAvatar).orElse("");
        if(!user.containsKey("avatar"))avatar=previous.map(Profile::avatar).orElse(avatar);
        return new Profile(dc(id),nick.isBlank()?label:nick,avatar,nick,realm);
    }
    private Engine.Intake message(Map<String,Object> d,boolean live){
        String ch=str(d,"channel_id");if(!config.endpoints().contains(Settings.ep(ch))||!id(str(d,"id"))||!str(d,"guild_id").equals(config.guild()))return Engine.Intake.OBSERVED;
        var msg=transport.observed(d);if(transport.isTail(msg))engine.observe(msg);
        var author=obj(d.get("author"));if(!ch.equals(config.chat())||(!config.toMc()&&!linkText(str(d,"content")))||transport.mine(d)||bool(author,"bot")||!str(d,"webhook_id").isBlank()||!str(d,"guild_id").equals(config.guild()))return Engine.Intake.OBSERVED;
        String id=str(author,"id");if(!id(id))return Engine.Intake.OBSERVED;
        engine.identity().profile(profile(author,obj(d.get("member"))));
        if(chatCommand(d,live))return Engine.Intake.OBSERVED;
        List<Part> parts=new ArrayList<>();parts.add(new Part(Kind.ACTION,"[@] ",dc(id)));
        Map<String,String> mentions=new HashMap<>();
        for(Object item:arr(d.get("mentions"))){
            var u=obj(item);String uid=str(u,"id");
            if(!id(uid))continue;
            Profile mentioned=profile(u,obj(u.get("member")));
            mentions.put(uid,mentioned.label());
            engine.identity().profile(mentioned);
        }
        String content=str(d,"content");Matcher m=Pattern.compile("<@!?([0-9]{16,22})>").matcher(content);int from=0;
        while(m.find()){if(m.start()>from)parts.add(Part.text(content.substring(from,m.start())));String target=m.group(1);parts.add(mentions.containsKey(target)?new Part(Kind.MENTION,"@"+mentions.get(target),dc(target)):Part.text("@user"));from=m.end();}
        if(from<content.length())parts.add(Part.text(content.substring(from)));
        for(Object a:arr(d.get("attachments"))){var v=obj(a);String url=str(v,"url"),filename=str(v,"filename");if(!url.startsWith("https://cdn.discordapp.com/")&&!url.startsWith("https://media.discordapp.net/"))continue;try{parts.add(new Part(Kind.ATTACHMENT," ["+filename+"]",url));}catch(IllegalArgumentException ignored){}}
        return engine.accept(new Event("discord:"+str(d,"id"),Settings.ep(ch),"chat.received",dc(id),"public",parts,Set.of(Settings.ep(ch)),false));
    }
    private static void bound(Map<String,Long> m){while(m.size()>16384)m.remove(m.keySet().iterator().next());}
    private void refreshProfile(String mc){
        String linked=links.links().get(mc);if(linked==null)return;long now=clock.now();if(profileUntil.getOrDefault(linked,0L)>now)return;
        try{var r=rest.get("guilds/"+config.guild()+"/members/"+linked.substring(3));if(r.code()==200){engine.identity().profile(profile(obj(r.object().get("user")),r.object()));profileUntil.put(linked,now+300000);}else profileUntil.put(linked,now+30000);}catch(Exception e){profileUntil.put(linked,now+30000);}finally{bound(profileUntil);}
    }
    List<String> completeMention(String prefix){return directory.complete(prefix);}
    boolean chat(String uuid,String name,String avatarKey,String text,String target,Consumer<String> feedback){
        return submit(()->{
            String actor="mc:"+uuid;engine.identity().profile(new Profile(actor,name,"https://mc-heads.net/avatar/"+avatarKey+"/128","",""));
            refreshProfile(actor);List<Part> parts=new ArrayList<>();
            if(target!=null){
                var resolved=directory.resolve(target);
                if(resolved.id().isEmpty()){if(feedback!=null)feedback.accept(resolved.error());return;}
                var mention=engine.identity().mention(actor,dc(resolved.id()),clock.now()+30000,true);
                if(mention.isEmpty()){if(feedback!=null)feedback.accept("標註過於頻繁，請稍後再試。");return;}
                parts.add(mention.get());parts.add(Part.text(" "));
            }
            parts.add(Part.text(text));
            var result=engine.accept(new Event(UUID.randomUUID().toString(),Settings.MC,"chat.received",actor,"public",parts,Set.of(Settings.MC),false));
            if(result==Engine.Intake.REJECTED){dropped.incrementAndGet();if(feedback!=null)feedback.accept("佇列已滿，訊息未送出。");}
            else if(feedback!=null)feedback.accept(result==Engine.Intake.ACCEPTED?"已加入跨平台訊息佇列":"沒有啟用的轉送規則");
        });
    }
    void event(String kind,String text){event(kind,text,null);}
    boolean hook(HookPlan.Hook hook,String text){
        return submit(()->{
            if(!config.hooks().hooks().contains(hook))return;
            String prefix=hook.window().equals("activity")?"ore:":"window:"+hook.window()+":";
            var event=Event.text(prefix+UUID.randomUUID(),Settings.MC,hook.kind(),"",text.replaceAll("\\R"," "));
            if(engine.accept(event)==Engine.Intake.REJECTED)dropped.incrementAndGet();
        });
    }
    void event(String kind,String text,UUID player){
        String prefix=switch(kind){case "actor.joined"->"join:";case "actor.left"->"quit:";case "actor.diamond"->"ore:";default->"";};
        submit(()->{
            String account=player!=null&&windowLinked?links.links().get("mc:"+player):null;
            String id=prefix+UUID.randomUUID()+(account==null?"":":"+account.substring(3));
            String line=prefix.isEmpty()?text:text.replaceAll("\\R"," ");
            if(engine.accept(Event.text(id,Settings.MC,kind,"",line))==Engine.Intake.REJECTED)dropped.incrementAndGet();
        });
    }
    void linkCode(String uuid,BiConsumer<String,Long> success,Consumer<String> error){
        if(!submit(()->{
            if(links.links().containsKey("mc:"+uuid)){error.accept("已綁定 Discord。如需更換，請先解除綁定。");return;}
            long ttl=config.linkTtl();
            try{success.accept(links.issue("mc:"+uuid,clock.now(),ttl),ttl/1000);}
            catch(IllegalStateException e){error.accept("綁定請求過多，請稍後再試");}
        }))error.accept("系統忙碌，請稍後再試");
    }
    void unlink(String uuid,Consumer<String> response){if(!submit(()->{try{String mc="mc:"+uuid;boolean done=links.unlink(mc);if(done)engine.identity().unlink(mc);response.accept(done?"已解除綁定":"尚未綁定");}catch(IOException e){response.accept("儲存失敗，未解除");}}))response.accept("Bridge busy");}
    private void interaction(Map<String,Object> d){
        if(!str(d,"guild_id").equals(config.guild()))return;
        String command=str(obj(d.get("data")),"name");if(!registeredCommands.contains(command)||(!command.equals("link")&&!activeCommands.contains(command)))return;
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
        pendingReplies.incrementAndGet();
        try{rest.request("PATCH","webhooks/"+transport.ownId()+"/"+token+"/messages/@original",map("content",text,"allowed_mentions",map("parse",List.of())),false);}catch(Exception e){log.accept("Interaction reply failed");}finally{pendingReplies.decrementAndGet();}
    }
    private static boolean guildManager(Map<String,Object> member){
        String bits=str(member,"permissions");
        return bits.matches("[0-9]{1,32}")&&new java.math.BigInteger(bits).and(java.math.BigInteger.valueOf(40)).signum()!=0;
    }
    private String handleCommand(String command,Map<String,Object> d)throws IOException{
        var member=obj(d.get("member"));var user=obj(member.get("user"));String id=str(user,"id");if(!id(id))return "Invalid user";
        if(!command.equals("link")){if(!config.panelAdmins().contains(id)&&!(config.panelAdmins().isEmpty()&&guildManager(member)))return "You are not authorized to create a public panel.";return engine.command(command,dc(id))?"Panel requested.":"Panel disabled."; }
        var options=arr(obj(d.get("data")).get("options"));
        String code=options.isEmpty()?"":str(obj(options.getFirst()),"value").strip();
        Matcher pasted=PASTE.matcher(code);
        return bind(user,member,pasted.matches()?pasted.group(1):code);
    }
    private String bind(Map<String,Object> user,Map<String,Object> member,String code)throws IOException{
        String id=str(user,"id");
        long now=clock.now();if(now-linkAttempts.getOrDefault(id,0L)<3000)return "Wait before retrying.";linkAttempts.put(id,now);bound(linkAttempts);
        var candidate=links.consume(code,now);if(candidate.isEmpty())return "Invalid or expired code.";
        String mc=candidate.get();if(!links.put(mc,dc(id)))return "An account is already linked. Unlink first.";
        if(!engine.identity().link(mc,dc(id),true)){links.unlink(mc);return "Link conflict";}
        engine.identity().profile(profile(user,member));return "Account linked.";
    }
    void reload(Settings raw,Properties messages,boolean legacy,BiConsumer<Boolean,String> reply){
        if(!submit(()->{
            if(engine.pending()!=0||engine.inFlight()!=0){reply.accept(false,"重載暫緩，請等待佇列清空或檢查 /playermeet queue");return;}
            try{
                Settings c=legacy?raw:raw.resolved(raw.guild().isBlank()?config.guild():raw.guild(),raw.chat().isBlank()?config.chat():raw.chat());
                if(!FileCheckpoint.scope(c).equals(FileCheckpoint.scope(config))){
                    reply.accept(false,"頻道或手動 Webhook 已變更。保留原設定，重啟前請還原原設定或先遷移狀態，勿刪除 runtime-state.bin。");return;
                }
                if(!c.token().equals(config.token())
                    ||!c.webhook().equals(config.webhook())||c.autoWebhook()!=config.autoWebhook()
                    ||c.rank()!=config.rank()||c.scan()!=config.scan()||c.recoverHistory()!=config.recoverHistory()
                    ||c.toDc()!=config.toDc()||c.toMc()!=config.toMc()){
                    reply.accept(false,"連線、同步開關或掃描設定有變更，請重啟。保留原設定");return;
                }
                Configuration next=c.configuration();
                Engine staged=new Engine(clock,mutations,providers,authorization,engine.configuration(),engine.snapshot(),4096,checkpoint);
                staged.reload(next);staged.checkpoint();engine=staged;config=c;configureProviders(next);configureChat(messages);transport.retryHook();
                commandsPending=true;nextCommandSync=clock.now();
                reply.accept(true,"已重載設定、文案與規則 · "+next.rules().size()+" 條路由 · "+next.panels().size()+" 個面板 · webhook="+transport.hookStatus());
            }catch(RuntimeException ex){reply.accept(false,"重載失敗，請檢查設定及資料檔");}
        }))reply.accept(false,"系統忙碌，請稍後重試");
    }
    void recovery(String action,String operation,Consumer<String> reply){
        if(!submit(()->{
            if(action.equals("metrics")){
                Map<String,Long> counts=engine.trace().stream().collect(java.util.stream.Collectors.groupingBy(State.Trace::code,TreeMap::new,java.util.stream.Collectors.counting()));
                reply.accept("Recent trace="+counts+" | "+engine.counts()+" | dropped="+dropped.get()+" | REST "+rest.metrics());
            }
            else if(action.equals("diagnose"))reply.accept("Gateway="+status+" routes="+engine.configuration().rules().size()+" panels="+engine.configuration().panels().size()+" slashSyncPending="+commandsPending+" | history="+historyStatus+" | providers="+providers.health());
            else if(action.equals("panel-list"))reply.accept("Panels: "+String.join("; ",engine.panels().stream().map(p->p.id()+" /"+p.command()+" provider="+p.provider()+" ref="+(p.ref()==null?"none":p.ref().id())+" "+(p.stopped()?"stopped":p.scheduled()?"scheduled":"idle")+(p.stale()?" stale":"")).toList()));
            else if(action.equals("panel-refresh"))reply.accept(engine.refreshPanel(operation,"operator")?"Panel requested.":"Unknown panel.");
            else if(action.equals("panel-stop"))reply.accept(engine.stopPanel(operation)?"Panel stopped; remote message retained.":"Unknown panel.");
            else if(action.equals("recover-history")){nextHistory=clock.now();reply.accept("History recovery requested: "+historyStatus);}
            else if(action.equals("queue")){var c=engine.counts();var unknown=engine.uncertain();reply.accept(c+" | uncertain="+unknown.size()+" first="+unknown.stream().limit(20).toList());}
            else if(action.equals("retry")){engine.uncertain().stream().map(Engine.Uncertain::endpoint).distinct().forEach(engine::retryUncertain);reply.accept("Reconciliation requested; unknown creates will not be resent.");}
            else if(action.equals("abandon"))reply.accept(engine.abandonUncertain(operation)?"Abandoned; no resend. Inspect the channel for any existing message.":"Unknown operation.");
        }))reply.accept("Bridge busy");
    }
    private void releaseCheckpoint(){try{checkpoint.close();}catch(IOException e){log.accept("Checkpoint close failed");}}
    @Override public void close(){
        closed=true;gateway.close();worker.shutdownNow();interactions.shutdownNow();historyIO.shutdownNow();mutations.close();
        try{if(worker.awaitTermination(1,TimeUnit.SECONDS)&&mutations.awaitTermination(1,TimeUnit.SECONDS)){releaseCheckpoint();return;}}catch(InterruptedException ex){Thread.currentThread().interrupt();}
        // Do not release the writer lock while the previous worker can still write.
        Thread cleanup=new Thread(()->{try{while(!worker.awaitTermination(1,TimeUnit.SECONDS)){}while(!mutations.awaitTermination(1,TimeUnit.SECONDS)){}releaseCheckpoint();}catch(InterruptedException ex){Thread.currentThread().interrupt();}},"playermeet-checkpoint-close");cleanup.setDaemon(true);cleanup.start();
    }
}
