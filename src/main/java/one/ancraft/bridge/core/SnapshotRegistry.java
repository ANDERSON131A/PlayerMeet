package one.ancraft.bridge.core;
import java.util.*;
import static one.ancraft.bridge.core.Model.*;
import static one.ancraft.bridge.core.Ports.*;
/** Thread-safe push provider. No arbitrary plugin callbacks execute on the engine worker. */
public final class SnapshotRegistry implements Provider {
    private record Entry(Snapshot snapshot,long sampled){}
    public record Health(String provider,boolean present,long ageMs,int rows,boolean complete){}
    private final Clock clock;private final long maxAge;private Set<String> allowed=Set.of();
    private final Map<String,Entry> entries=new HashMap<>();
    public SnapshotRegistry(Clock clock,long maxAge){this.clock=Objects.requireNonNull(clock);if(maxAge<1)throw new IllegalArgumentException("max age");this.maxAge=maxAge;}
    public synchronized void configure(Set<String> providers){
        if(providers.size()>32||providers.stream().anyMatch(p->p==null||p.isBlank()||p.length()>64))throw new IllegalArgumentException("provider keys");
        allowed=Set.copyOf(providers);entries.keySet().retainAll(allowed);
    }
    public synchronized boolean publish(String key,Snapshot snapshot){
        if(!allowed.contains(key)||snapshot==null||snapshot.records().size()>1000)return false;
        Set<String> labels=new HashSet<>();
        for(Rank row:snapshot.records()){
            if(row==null||row.actor()==null||row.actor().isBlank()||row.actor().length()>128||row.actor().chars().anyMatch(Character::isISOControl)||!Double.isFinite(row.value())||!labels.add(row.actor()))return false;
        }
        entries.put(key,new Entry(snapshot,clock.now()));return true;
    }
    public synchronized boolean withdraw(String key){return entries.remove(key)!=null;}
    @Override public synchronized Snapshot snapshot(String key)throws ProviderException{
        Entry e=entries.get(key);if(e==null||clock.now()-e.sampled()>maxAge)throw new ProviderException("provider missing or stale");return e.snapshot();
    }
    public synchronized List<Health> health(){
        long now=clock.now();return allowed.stream().sorted().map(k->{Entry e=entries.get(k);return new Health(k,e!=null,e==null?-1:Math.max(0,now-e.sampled()),e==null?0:e.snapshot().records().size(),e!=null&&e.snapshot().complete());}).toList();
    }
}
