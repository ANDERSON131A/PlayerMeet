package one.ancraft.bridge.paper;
import java.util.*;
import java.io.IOException;
import java.util.function.Consumer;
import one.ancraft.bridge.core.*;
import static one.ancraft.bridge.core.Model.*;
import static one.ancraft.bridge.core.Ports.*;
import static one.ancraft.bridge.paper.Wire.*;

final class DiscordTransport implements Transport {
    PresenceCard presence;
    @Override public boolean bringForward(Rule rule,Event event){
        return rule.format()==Format.RICH&&rule.id().equals("presence")
            &&(event.kind().equals("actor.joined")||event.kind().equals("actor.left"));
    }
    private final DiscordRest rest;
    private final Settings config;
    private final Consumer<Content> minecraft;
    private final Clock clock;
    private final Map<Ref,Boolean> webhooks=Collections.synchronizedMap(new LinkedHashMap<>());
    private final Map<String,Result> operations=Collections.synchronizedMap(new LinkedHashMap<>());
    private final Map<String,String> nonceOps=Collections.synchronizedMap(new LinkedHashMap<>());
    private final String noncePrefix=UUID.randomUUID().toString().replace("-","").substring(0,12);
    private final Map<String,Message> tails=new HashMap<>();
    private final Set<String> tailKnown=new HashSet<>();
    private final Object tailLock=new Object();
    private volatile String ownId="",webhookId="",hookUrl="",hookState="off";
    private volatile long nextHook;
    private Consumer<String> warning=ignored->{};
    void warnings(Consumer<String> logger){warning=logger;}
    void maintainHook(){if(!ownId.isBlank()&&hookUrl.isBlank()&&clock.now()>=nextHook)ensureHook();}
    synchronized void retryHook(){
        if(!ownId.isEmpty()&&hookUrl.isBlank()){nextHook=0;ensureHook();}
    }
    private void hookStatus(String value){
        if(!value.equals(hookState)){
            if(value.contains("fallback")||value.contains("repair")||value.startsWith("off"))
                warning.accept("PlayerMeet Webhook · "+value);
            hookState=value;
        }
    }
    String hookStatus(){return hookState;}
    private synchronized void ensureHook(){
        if(!config.autoWebhook()||!config.toDc()||!hookUrl.isBlank()||clock.now()<nextHook)return;
        try{
            String path=BotSetup.webhook(rest,ownId,config.chat());
            webhookId=path.split("/")[1];hookUrl=path;hookStatus("managed");
        }catch(Exception ex){
            if(ex instanceof InterruptedException)Thread.currentThread().interrupt();
            String reason=ex instanceof BotSetup.HookFailure?ex.getMessage():ex.getClass().getSimpleName();
            hookStatus("bot fallback · "+reason+" · 30 秒後重試，或使用 /playermeet reload");nextHook=clock.now()+30000;
        }
    }
    private long localId;
    DiscordTransport(DiscordRest rest,Settings config,Consumer<Content> minecraft){this(rest,config,minecraft,System::currentTimeMillis);}
    DiscordTransport(DiscordRest rest,Settings config,Consumer<Content> minecraft,Clock clock){this.rest=rest;this.config=config;this.minecraft=minecraft;this.clock=clock;}
    void initialize()throws Exception{
        var me=rest.get("users/@me");if(me.code()!=200)throw new IOException("Bot authentication HTTP "+me.code());ownId=str(me.object(),"id");
        if(!id(ownId))throw new IOException("Invalid bot identity");
        hookUrl=config.webhook();ensureHook();
        if(!config.autoWebhook()&&hookUrl.isBlank()&&config.toDc())hookStatus("off (discord.webhook.enabled=false)");
        if(!config.webhook().isBlank()){hookState="manual";
            var wh=rest.request("GET",hookUrl,null,false);
            if(wh.code()!=200||!str(wh.object(),"channel_id").equals(config.chat()))throw new IOException("Webhook must belong to configured chat channel");
            webhookId=str(wh.object(),"id");
        }
    }
    private static <K,V> void putBounded(Map<K,V> map,K key,V value){synchronized(map){map.put(key,value);while(map.size()>16384)map.remove(map.keySet().iterator().next());}}
    String ownId(){return ownId;}
    boolean mine(Map<String,Object> m){String a=str(obj(m.get("author")),"id");return (!ownId.isEmpty()&&ownId.equals(a))||(!webhookId.isEmpty()&&webhookId.equals(str(m,"webhook_id")));}
    Message decode(Map<String,Object> m){
        String channel=str(m,"channel_id"),id=str(m,"id");var author=obj(m.get("author"));
        boolean own=mine(m);String owner=own?"core":bool(author,"bot")||!str(m,"webhook_id").isEmpty()?"foreign":"human";
        var ref=new Ref(Settings.ep(channel),id);
        if(own)putBounded(webhooks,ref,!str(m,"webhook_id").isEmpty());
        return new Message(ref,new Content(str(author,"username"),"","",List.of(Part.text(BridgeService.linkText(str(m,"content"))?"[link]":str(m,"content"))),Format.PLAIN,List.of(),false),owner,1);
    }
    Message observed(Map<String,Object> m){
        var message=decode(m);String ep=message.ref().endpoint();
        recordTail(ep,message);
        String op=nonceOps.get(str(m,"nonce"));if(op!=null&&mine(m))putBounded(operations,op,Result.ok(message.ref()));
        return message;
    }
    private void recordTail(String ep,Message message){synchronized(tailLock){
        Message old=tails.get(ep);
        if(old==null||compareSnowflake(message.ref().id(),old.ref().id())>=0){tails.put(ep,message);tailKnown.add(ep);}
    }}
    boolean isTail(Message m){synchronized(tailLock){return tails.get(m.ref().endpoint())!=null&&tails.get(m.ref().endpoint()).ref().equals(m.ref());}}
    void removed(Ref ref){synchronized(tailLock){if(tails.containsKey(ref.endpoint())&&tails.get(ref.endpoint()).ref().equals(ref)){tails.remove(ref.endpoint());tailKnown.remove(ref.endpoint());}}}
    void invalidate(){synchronized(tailLock){tails.clear();tailKnown.clear();}}
    private static int compareSnowflake(String a,String b){return new java.math.BigInteger(a).compareTo(new java.math.BigInteger(b));}
    @Override public Capabilities capabilities(String ep){return ep.equals(Settings.MC)?new Capabilities(false,false,false,true,true,8192):Capabilities.full();}
    @Override public Optional<Message> tail(String ep){
        if(ep.equals(Settings.MC))return Optional.empty();
        synchronized(tailLock){if(tailKnown.contains(ep))return Optional.ofNullable(tails.get(ep));}
        try{
            var r=rest.get("channels/"+channel(ep)+"/messages?limit=1");
            if(r.code()!=200)throw new IllegalStateException("Discord tail unavailable HTTP "+r.code());
            var values=arr(r.body());
            synchronized(tailLock){
                if(values.isEmpty()){tailKnown.add(ep);return Optional.ofNullable(tails.get(ep));}
                var m=decode(obj(values.getFirst()));recordTail(ep,m);return Optional.ofNullable(tails.get(ep));
            }
        }catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException("Discord tail interrupted");}catch(IOException e){throw new IllegalStateException("Discord tail unavailable");}
    }
    @Override public Optional<Message> lookup(Ref ref){
        if(ref.endpoint().equals(Settings.MC))return Optional.empty();
        try{
            var r=rest.get("channels/"+channel(ref.endpoint())+"/messages/"+ref.id());
            if(r.code()==404)return Optional.empty();if(r.code()!=200)throw new IllegalStateException("Discord lookup HTTP "+r.code());return Optional.of(decode(r.object()));
        }catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException("Discord lookup interrupted");}catch(IOException e){throw new IllegalStateException("Discord lookup unavailable");}
    }
    private static String channel(String ep){if(!ep.startsWith("dc:")||!id(ep.substring(3)))throw new IllegalArgumentException("Unknown Discord endpoint");return ep.substring(3);}
    private static String escape(String text){return text.replace("@","＠");}
    static Map<String,Object> payload(Content c,boolean override,boolean botPrefix){
        StringBuilder out=new StringBuilder();Set<String> mentions=new LinkedHashSet<>();
        if(botPrefix&&!c.actor().isEmpty())out.append("[").append(escape(c.label())).append("] ");
        for(Part p:c.parts()){
            if(p.kind()==Kind.MENTION&&p.target().startsWith("dc:")&&id(p.target().substring(3))&&c.format()!=Format.CODEBLOCK){
                String user=p.target().substring(3);out.append("<@").append(user).append(">");mentions.add(user);
            }else if((p.kind()==Kind.LINK||p.kind()==Kind.ATTACHMENT)&&!p.target().isBlank()&&c.format()!=Format.CODEBLOCK){
                out.append(escape(p.label())).append(" <").append(p.target()).append(">");
            }else out.append(escape(p.label()));
        }
        String text=out.toString();
        if(c.format()==Format.CODEBLOCK)text="```\n"+text.replace("```","ˋˋˋ")+"\n```";
        if(text.isBlank())text="(empty)";
        // Never break a mention or exceed the platform limit. Core estimates this same representation.
        var m=map("content",text,"allowed_mentions",map("parse",List.of(),"users",mentions.stream().limit(100).toList(),"replied_user",false));
        if(override){String label=c.label().replaceAll("[\\p{Cntrl}]","").strip();if(label.isEmpty())label="Minecraft";m.put("username",label.substring(0,Math.min(80,label.length())));if(c.avatar().startsWith("https://"))m.put("avatar_url",c.avatar());}
        return m;
    }
    @Override public int renderedSize(Content c){return str(payload(c,false,true),"content").length();}
    @Override public Result create(String ep,Content content,String operation){
        Result existing=operations.get(operation);if(existing!=null)return existing;
        if(ep.equals(Settings.MC)){minecraft.accept(content);Result ok=Result.ok(new Ref(ep,"local-"+(++localId)));putBounded(operations,operation,ok);return ok;}
        if(ep.equals(Settings.ep(config.chat()))&&!content.actor().isEmpty())ensureHook();
        boolean wh=!hookUrl.isBlank()&&ep.equals(Settings.ep(config.chat()))&&!content.actor().isEmpty();
        var body=payload(content,wh,!wh);
        boolean card=!wh&&presence!=null&&presence.render(content,body);
        if(card){
            Status status=presence.detach(channel(ep),ownId);
            if(status!=Status.CONFIRMED)return Result.fail(status);
        }
        if(!wh){String nonce=noncePrefix+operation.replace("op-","");if(nonce.length()>25)nonce=nonce.substring(0,25);putBounded(nonceOps,nonce,operation);body.put("nonce",nonce);body.put("enforce_nonce",true);}
        Result result=send("POST",wh?hookUrl+"?wait=true":"channels/"+channel(ep)+"/messages",body,!wh,operation,ep,null,wh);
        if(card&&result.status()==Status.CONFIRMED)presence.remember(channel(ep),result.ref().id());
        return result;
    }
    @Override public Result edit(Ref ref,Content content,String operation){
        Result existing=operations.get(operation);if(existing!=null)return existing;
        if(!webhooks.containsKey(ref)){
            var remote=lookup(ref);if(remote.isEmpty())return Result.fail(Status.NOT_FOUND);
            if(!remote.get().owner().equals("core"))return Result.fail(Status.FORBIDDEN);
        }
        boolean wh=webhooks.getOrDefault(ref,false);
        if(wh&&hookUrl.isBlank())return Result.fail(Status.FORBIDDEN);
        var body=payload(content,false,!wh);
        if(!wh&&presence!=null)presence.render(content,body);
        return send("PATCH",wh?hookUrl+"/messages/"+ref.id():"channels/"+channel(ref.endpoint())+"/messages/"+ref.id(),body,!wh,operation,ref.endpoint(),ref,wh);
    }
    @Override public Result delete(Ref ref,String operation){
        Result existing=operations.get(operation);if(existing!=null)return existing;
        if(!webhooks.containsKey(ref)){
            var remote=lookup(ref);if(remote.isEmpty())return Result.fail(Status.NOT_FOUND);
            if(!remote.get().owner().equals("core"))return Result.fail(Status.FORBIDDEN);
        }
        boolean wh=webhooks.getOrDefault(ref,false);
        if(wh&&hookUrl.isBlank())return Result.fail(Status.FORBIDDEN);
        return send("DELETE",wh?hookUrl+"/messages/"+ref.id():"channels/"+channel(ref.endpoint())+"/messages/"+ref.id(),null,!wh,operation,ref.endpoint(),ref,wh);
    }
    private Result send(String method,String path,Object body,boolean auth,String op,String ep,Ref ref,boolean wh){
        try{
            if(body!=null&&str(obj(body),"content").length()>2000)return Result.fail(Status.UNSUPPORTED);
            var r=rest.request(method,path,body,auth);
            if(r.code()>=200&&r.code()<300){
                if(method.equals("POST")){String id=str(r.object(),"id");if(!id(id))return Result.fail(Status.UNKNOWN);ref=new Ref(ep,id);putBounded(webhooks,ref,wh);var m=decode(r.object());recordTail(ep,m);}
                if(method.equals("DELETE"))removed(ref);
                Result ok=Result.ok(ref);putBounded(operations,op,ok);return ok;
            }
            if(wh&&r.code()>=400&&r.code()!=429&&r.code()!=404)warning.accept("PlayerMeet Webhook "+method+" HTTP "+r.code()+" code="+lng(r.object(),"code"));
            if(r.code()==429){Object sec=r.object().get("retry_after");long wait=sec instanceof Number n?(long)Math.ceil(n.doubleValue()*1000):1000;return new Result(Status.RATE_LIMITED,null,clock.now()+Math.max(1000,wait));}
            if(wh&&config.autoWebhook()&&(r.code()==401||r.code()==404&& (method.equals("POST")||lng(r.object(),"code")==10015))){
                hookUrl="";hookStatus("repair pending · execute HTTP "+r.code());nextHook=0;
                if(method.equals("POST"))return Result.fail(Status.TRANSIENT);
            }
            if(r.code()==404)return Result.fail(Status.NOT_FOUND);
            if(r.code()==401||r.code()==403)return Result.fail(Status.FORBIDDEN);
            if(r.code()>=500)return Result.fail(!method.equals("DELETE")?Status.UNKNOWN:Status.TRANSIENT);
            return Result.fail(Status.UNSUPPORTED);
        }catch(InterruptedException e){Thread.currentThread().interrupt();return Result.fail(Status.UNKNOWN);}catch(IOException e){return Result.fail(!method.equals("DELETE")?Status.UNKNOWN:Status.TRANSIENT);}
    }
    @Override public Optional<Result> reconcile(String operation){return Optional.ofNullable(operations.get(operation));}
}
