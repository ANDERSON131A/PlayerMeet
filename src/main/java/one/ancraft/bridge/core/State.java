package one.ancraft.bridge.core;
import java.util.*;
import static one.ancraft.bridge.core.Model.*;

/** Mutable private runtime state. Snapshot is a detached copy for simulated restart. */
public final class State {
    long sequence;
    final Set<List<String>> seen=new LinkedHashSet<>();
    final Map<String,Profile> profiles=new LinkedHashMap<>(16,0.75f,true);
    final Map<String,String> links=new HashMap<>();
    final Map<String,Long> lastPing=new LinkedHashMap<>();
    final Map<Ref,Managed> managed=new HashMap<>();
    final Map<String,Ref> fixed=new HashMap<>();
    final Map<String,Ref> tails=new HashMap<>();
    final Map<String,Long> boundaries=new HashMap<>();
    final ArrayList<Intent> queue=new ArrayList<>();
    final Map<String,Job> jobs=new TreeMap<>();
    final Set<String> stopped=new HashSet<>(), offline=new HashSet<>(), blocked=new HashSet<>();
    final Deque<Trace> trace=new ArrayDeque<>();
    public record Trace(long time,String code,String detail) {}
    public List<Trace> trace(){return List.copyOf(trace);}
    public record Counts(int pending,int jobs,int managed,int dedup,int profiles,int trace,int blocked){}
    public Counts counts(){return new Counts(queue.size(),jobs.size(),managed.size(),seen.size(),profiles.size(),trace.size(),blocked.size());}
    /** External binding store remains authoritative where present. */
    public State withoutLinks(){State copy=snapshot();copy.links.clear();return copy;}
    public int pending(){return queue.size();}
    public int jobCount(){return jobs.size();}
    String next(){return "op-"+(++sequence);}
    static final class Managed {
        final Ref ref;final String key;final long created,generation;
        Content content; boolean active=true;
        Managed(Ref r,String k,Content c,long t,long g){ref=r;key=k;content=c;created=t;generation=g;}
        Managed copy(){var m=new Managed(ref,key,content,created,generation);m.active=active;return m;}
    }
    static final class Intent {
        String op,endpoint,action,key=""; Ref ref; Content content; Event event; Rule rule;
        long ttl,due,generation,boundary; int attempts; boolean uncertain,adaptive;
        Intent(String op,String e,String a,long due){this.op=op;endpoint=e;action=a;this.due=due;}
        Intent copy(){var i=new Intent(op,endpoint,action,due);i.key=key;i.ref=ref;i.content=content;i.event=event;i.rule=rule;i.ttl=ttl;i.generation=generation;i.boundary=boundary;i.attempts=attempts;i.uncertain=uncertain;i.adaptive=adaptive;return i;}
    }
    record Job(String key,long due,String kind,String endpoint,Ref ref,long generation){}
    public State snapshot(){
        var s=new State();s.sequence=sequence;s.seen.addAll(seen);s.profiles.putAll(profiles);s.links.putAll(links);s.lastPing.putAll(lastPing);
        managed.forEach((k,v)->s.managed.put(k,v.copy()));s.fixed.putAll(fixed);s.tails.putAll(tails);s.boundaries.putAll(boundaries);
        queue.forEach(i->s.queue.add(i.copy()));s.jobs.putAll(jobs);s.trace.addAll(trace);s.stopped.addAll(stopped);s.offline.addAll(offline);s.blocked.addAll(blocked);return s;
    }
}
