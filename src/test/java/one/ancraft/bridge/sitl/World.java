package one.ancraft.bridge.sitl;
import java.util.*;
import one.ancraft.bridge.core.*;
import static one.ancraft.bridge.core.Model.*;
import static one.ancraft.bridge.core.Ports.*;

public final class World {
    static final String A="alpha/community", B="beta/chat";
    public static final class VirtualClock implements Clock {
        long time;
        public long now(){return time;}
        void advance(long ms){if(ms<0)throw new IllegalArgumentException();time+=ms;}
    }
    public static final class Auth implements Authorization{
        final Set<List<String>> deny=new HashSet<>();
        public boolean allow(String a,String b,String c){return !deny.contains(List.of(a,b,c))&&!c.startsWith("private:");}
    }
    public static final class Data implements Provider{
        final Map<String,Snapshot> values=new HashMap<>();
        final Set<String> failures=new HashSet<>();
        public Snapshot snapshot(String key)throws ProviderException{
            if(failures.contains(key)||!values.containsKey(key))throw new ProviderException("unavailable");
            return values.get(key);
        }
    }
    record Fault(String action,Status status,boolean remote,long retryAt,boolean reconcilable){}
    public static final class VirtualTransport implements Transport{
        final Map<String,ArrayList<Message>> messages=new LinkedHashMap<>();
        final Map<String,Capabilities> caps=new HashMap<>();
        final Set<String> unavailableTail=new HashSet<>();
        final Map<String,Result> completed=new HashMap<>();
        final List<String> calls=new ArrayList<>();
        final List<Fault> faults=new ArrayList<>();
        java.util.function.BiConsumer<String,String> during;
        long seq;
        public Capabilities capabilities(String ep){return caps.getOrDefault(ep,Capabilities.full());}
        ArrayList<Message> list(String ep){return messages.computeIfAbsent(ep,k->new ArrayList<>());}
        public Optional<Message> tail(String ep){if(unavailableTail.contains(ep))throw new IllegalStateException("tail unavailable");return list(ep).isEmpty()?Optional.empty():Optional.of(list(ep).getLast());}
        public Optional<Message> lookup(Ref ref){return list(ref.endpoint()).stream().filter(m->m.ref().equals(ref)).findFirst();}
        void fault(String a,Status s,boolean commit,long retry,boolean reconciliation){faults.add(new Fault(a,s,commit,retry,reconciliation));}
        private Result op(String action,String ep,Ref ref,Content c,String id){
            calls.add(action+" "+ep+" "+id);
            if(completed.containsKey(id))return completed.get(id);
            Fault fault=faults.stream().filter(f->f.action().equals(action)).findFirst().orElse(null);
            if(fault!=null){faults.remove(fault);if(!fault.remote())return new Result(fault.status(),null,fault.retryAt());}
            if(during!=null)during.accept(action,ep);
            if(action.equals("create")){ref=new Ref(ep,"m-"+(++seq));list(ep).add(new Message(ref,c,"core",1));}
            else{
                Message m=lookup(ref).orElse(null);if(m==null)return Result.fail(Status.NOT_FOUND);if(!m.owner().equals("core"))return Result.fail(Status.FORBIDDEN);
                if(action.equals("delete"))list(ep).remove(m);else list(ep).set(list(ep).indexOf(m),new Message(ref,c,m.owner(),m.version()+1));
            }
            Result r=Result.ok(ref);if(fault==null||fault.reconcilable())completed.put(id,r);
            return fault==null?r:new Result(fault.status(),null,fault.retryAt());
        }
        public Result create(String ep,Content c,String id){return op("create",ep,null,c,id);}
        public Result edit(Ref ref,Content c,String id){return op("edit",ref.endpoint(),ref,c,id);}
        public Result delete(Ref ref,String id){return op("delete",ref.endpoint(),ref,null,id);}
        public Optional<Result> reconcile(String id){return Optional.ofNullable(completed.get(id));}
        Message external(String ep,String text,String owner){
            var m=new Message(new Ref(ep,"m-"+(++seq)),new Content(owner,"",owner,List.of(Part.text(text)),Format.PLAIN,List.of(),false),owner,1);list(ep).add(m);return m;
        }
        void remove(Ref ref){lookup(ref).ifPresent(m->list(ref.endpoint()).remove(m));}
    }
    final VirtualClock clock=new VirtualClock();
    final VirtualTransport transport=new VirtualTransport();
    final Data data=new Data();
    final Auth auth=new Auth();
    Engine core;
    final int maxQueue;
    World(List<Rule> rules,List<Panel> panels){this(rules,panels,4096);}
    World(List<Rule> rules,List<Panel> panels,int maxQueue){this.maxQueue=maxQueue;core=new Engine(clock,transport,data,auth,new Configuration(rules,panels),new State(),maxQueue);}
    World(Rule... rules){this(List.of(rules),List.of());}
    static Rule adaptive(){return Rule.of("activity",A,B,Set.of("actor.death","actor.joined","actor.left"),Mode.APPEND_ADAPTIVE);}
    static Rule create(){return Rule.of("activity",A,B,Set.of("actor.death"),Mode.CREATE);}
    static Rule chat(){return Rule.of("chat",A,B,Set.of("chat.received"),Mode.CREATE);}
    static Panel panel(){return new Panel("wealth","topmoney","economy", "beta/rank",60000,10,Format.CODEBLOCK,Missing.STOP);}
    static Rule opts(Rule r,Format format,long ttl,int max,long age,long debounce,Overflow over,Missing missing){
        return r.options(format,ttl,max,age,debounce,over,missing,false,java.time.ZoneId.of("UTC"));
    }
    void emit(String id){emit(id,id);}
    void emit(String id,String text){core.accept(Event.text(id,A,"actor.death","",text));core.pump();}
    void chat(String id,String actor,String text){core.accept(Event.text(id,A,"chat.received",actor,text));core.pump();}
    Message human(String text){return human(B,text,"human",true);}
    Message human(String ep,String text,String owner,boolean observed){var m=transport.external(ep,text,owner);if(observed)core.observe(m);return m;}
    void advance(long ms){clock.advance(ms);core.pump();}
    void restart(long ms){clock.advance(ms);core=new Engine(clock,transport,data,auth,core.configuration(),core.snapshot(),maxQueue);core.pump();}
    List<Message> messages(String ep){return List.copyOf(transport.list(ep));}
    List<Message> msgs(){return messages(B);}
    void command(){if(!core.command("topmoney","admin"))throw new AssertionError("command denied");core.pump();}
    void remove(Message m){transport.remove(m.ref());core.deleted(m.ref());}
}
