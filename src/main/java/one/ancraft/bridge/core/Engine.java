package one.ancraft.bridge.core;

import java.time.Instant;
import java.util.*;
import static one.ancraft.bridge.core.Model.*;
import static one.ancraft.bridge.core.Ports.*;
import static one.ancraft.bridge.core.State.*;

/**
 * Cooperative deterministic runtime. Accept queues work; pump is called by host worker.
 * All calls on a given engine should be serialized by the host.
 */
public final class Engine {
    private final Clock clock;
    private final Transport transport;
    private final Provider provider;
    private final Authorization auth;
    private final State state;
    private final int maxQueue;
    private final Checkpoint checkpoint;
    private boolean dirty=true;
    private final Map<String,java.util.concurrent.CompletableFuture<Result>> inFlight=new HashMap<>();
    private static final int DEDUP_LIMIT=32768, TRACE_LIMIT=4096, MAX_TTL=8192;
    private Configuration configuration;
    private Map<String,Panel> panels;
    private final Identity identity;

    public Engine(Clock clock,Transport transport,Provider provider,Authorization auth,Configuration configuration){
        this(clock,transport,provider,auth,configuration,new State(),4096);
    }
    public Engine(Clock clock,Transport transport,Provider provider,Authorization auth,Configuration configuration,State state,int maxQueue){
        this(clock,transport,provider,auth,configuration,state,maxQueue,null);
    }
    public Engine(Clock clock,Transport transport,Provider provider,Authorization auth,Configuration configuration,State state,int maxQueue,Checkpoint checkpoint){
        this.checkpoint=checkpoint;
        this.clock=Objects.requireNonNull(clock);this.transport=Objects.requireNonNull(transport);this.provider=Objects.requireNonNull(provider);this.auth=Objects.requireNonNull(auth);
        this.state=Objects.requireNonNull(state);if(maxQueue<1)throw new IllegalArgumentException("queue");this.maxQueue=maxQueue;
        identity=new Identity(state,auth,clock);reload(configuration);
    }
    public Identity identity(){return identity;}
    public State snapshot(){
        State copy=state.snapshot();
        // Never allow subsequent unrelated checkpoint writes to erase an in-flight create's write-ahead proof marker.
        for(Intent intent:copy.queue)if(inFlight.containsKey(intent.op)&&needsProof(intent))intent.uncertain=true;
        return copy;
    }
    public int inFlight(){return inFlight.size();}
    public Configuration configuration(){return configuration;}
    public int pending(){return state.pending();}
    public List<Trace> trace(){return state.trace();}
    private void log(String code,String detail){state.trace.addLast(new Trace(clock.now(),code,detail));while(state.trace.size()>TRACE_LIMIT)state.trace.removeFirst();}
    private void prune(){
        while(state.seen.size()>DEDUP_LIMIT)state.seen.remove(state.seen.iterator().next());
        Set<Ref> retained=new HashSet<>(state.fixed.values());retained.addAll(state.tails.values());
        for(Job j:state.jobs.values())if(j.ref()!=null)retained.add(j.ref());
        for(Intent i:state.queue)if(i.ref!=null)retained.add(i.ref);
        state.managed.keySet().retainAll(retained);
    }
    private void persist(){
        if(!dirty)return;
        prune();
        if(checkpoint!=null)checkpoint.save(snapshot());
        dirty=false;
    }
    private boolean needsProof(Intent i){return i.action.equals("create")||i.adaptive&&i.action.equals("edit");}
    /** Mark non-replay-safe mutations as potentially sent in the durable image before the call. */
    private void beforeSend(Intent i){
        dirty=true;
        if(checkpoint==null||!needsProof(i)||i.uncertain){persist();return;}
        i.uncertain=true;
        try{persist();}finally{i.uncertain=false;dirty=true;}
    }
    public record Uncertain(String operation,String endpoint,String action){}
    public List<Uncertain> uncertain(){return state.queue.stream().filter(i->i.uncertain).map(i->new Uncertain(i.op,i.endpoint,i.action)).toList();}
    /** Operator has inspected the remote channel; abandoning may lose an unsent message. Never resends. */
    public boolean abandonUncertain(String operation){
        var selected=state.queue.stream().filter(i->i.uncertain&&i.op.equals(operation)).findFirst();
        if(selected.isEmpty())return false;
        Intent i=selected.get();state.queue.remove(i);state.blocked.remove(i.endpoint);log("uncertain-abandoned",i.op);dirty=true;persist();return true;
    }
    public void checkpoint(){dirty=true;persist();}
    public State.Counts counts(){return state.counts();}
    public void reload(Configuration c){
        Set<String> ruleIds=new HashSet<>(), commands=new HashSet<>();
        Map<String,Panel> next=new LinkedHashMap<>();
        for(Rule r:c.rules()){
            if(!ruleIds.add(r.id()))throw new IllegalArgumentException("Duplicate route");
            if(!r.enabled())continue;
            Capabilities cap=transport.capabilities(r.destination());
            if((r.mode()!=Mode.CREATE&&!cap.edit())||(r.ttl()>0&&!cap.delete())||(r.mode()==Mode.APPEND_ADAPTIVE&&!cap.inspect()))throw new IllegalArgumentException("Missing endpoint capability: "+r.id());
        }
        for(Panel p:c.panels()){
            if(next.put(p.id(),p)!=null||!commands.add(p.command())||!transport.capabilities(p.destination()).edit())throw new IllegalArgumentException("Invalid panel configuration");
        }
        Configuration previous=configuration;Map<String,Panel> previousPanels=panels;
        configuration=c;panels=next;dirty=true;
        if(previous!=null&&!previous.equals(c)){
            Set<String> changed=new HashSet<>();
            for(Rule old:previous.rules())if(!c.rules().contains(old))changed.add(old.destination());
            for(Rule rule:c.rules())if(!previous.rules().contains(rule))changed.add(rule.destination());
            for(String ep:changed){archive(state.tails.get(ep));boundary(ep);}
            for(Panel p:next.values()){
                String key="panel:"+p.id();Panel old=previousPanels.get(p.id());
                if(old!=null&&old.destination().equals(p.destination())&&!old.equals(p)&&state.jobs.containsKey(key)&&!state.stopped.contains(key))
                    state.jobs.put(key,new Job(key,clock.now(),"panel",p.destination(),null,0));
            }
        }
        state.jobs.entrySet().removeIf(e->e.getValue().kind().equals("panel")&&(!panels.containsKey(e.getKey().substring(6))||!panels.get(e.getKey().substring(6)).destination().equals(e.getValue().endpoint())));
        state.fixed.entrySet().removeIf(e->{String k=e.getKey();return k.startsWith("panel:")&&(!panels.containsKey(k.substring(6))||!panels.get(k.substring(6)).destination().equals(e.getValue().endpoint()))||k.startsWith("fixed:")&&c.rules().stream().noneMatch(r->k.equals("fixed:"+r.id()+":"+r.destination())||r.daily()&&k.startsWith("fixed:"+r.id()+":"+r.destination()+":"));});
        state.stopped.removeIf(k->k.startsWith("panel:")&&!panels.containsKey(k.substring(6)));
    }
    public void disconnect(String endpoint){
        dirty=true;state.offline.add(endpoint);state.tails.remove(endpoint);boundary(endpoint);
        state.managed.values().stream().filter(m->m.ref.endpoint().equals(endpoint)&&m.key.startsWith("adaptive:")).forEach(m->m.active=false);
    }
    public void reconnect(String endpoint){dirty=true;state.offline.remove(endpoint);sync(endpoint);}
    private void boundary(String endpoint){state.boundaries.merge(endpoint,1L,Long::sum);}
    /** Only new messages are observed here; edits never move a message to the tail. */
    public void observe(Message message){
        dirty=true;String ep=message.ref().endpoint();Ref old=state.tails.put(ep,message.ref());
        if(!Objects.equals(old,message.ref())){
            archive(old);
            if(!message.owner().equals("core"))boundary(ep);
        }
    }
    public void deleted(Ref ref){dirty=true;archive(ref);state.tails.remove(ref.endpoint(),ref);sync(ref.endpoint());}
    private void archive(Ref ref){
        Managed m=state.managed.get(ref);
        if(m!=null&&m.key.startsWith("adaptive:"))m.active=false;
    }
    private Optional<Message> sync(String ep){
        if(state.offline.contains(ep)||!transport.capabilities(ep).inspect())return Optional.empty();
        Optional<Message> tail=transport.tail(ep);
        Ref newRef=tail.map(Message::ref).orElse(null), old=state.tails.get(ep);
        if(!Objects.equals(old,newRef)){archive(old);if(newRef==null)state.tails.remove(ep);else state.tails.put(ep,newRef);}
        return tail;
    }
    private boolean enqueue(Intent i){
        if(state.queue.size()>=maxQueue){log("overflow",i.op);return false;}
        state.queue.add(i);return true;
    }
    public enum Intake { ACCEPTED,DUPLICATE,REJECTED,OBSERVED }
    public Intake accept(Event e){
        if(e.own())return Intake.OBSERVED;
        if(!e.scope().equals("public")){log("scope-denied",e.id());return Intake.REJECTED;}
        var fresh=new ArrayList<Rule>();
        for(Rule r:configuration.rules()){
            if(!r.enabled()||!r.source().equals(e.source())||!r.kinds().contains(e.kind())||e.trace().contains(r.destination()))continue;
            if(!state.seen.contains(List.of(e.source(),e.id(),r.id(),r.destination()))&&state.queue.stream().noneMatch(i->i.event!=null&&i.rule!=null&&i.event.source().equals(e.source())&&i.event.id().equals(e.id())&&i.rule.id().equals(r.id())&&i.endpoint.equals(r.destination()))&&auth.allow(e.actor(),"route",r.destination()))fresh.add(r);
        }
        long newTtl=fresh.stream().filter(r->r.ttl()>0).count();
        if(newTtl>0&&newTtl+state.jobs.values().stream().filter(j->j.kind().equals("ttl")).count()+state.queue.stream().filter(i->i.ttl>0||i.rule!=null&&i.rule.ttl()>0).count()>MAX_TTL){log("ttl-capacity",e.id());return Intake.REJECTED;}
        if(state.queue.size()+fresh.size()>maxQueue){log("overflow",e.id());return Intake.REJECTED;}
        for(Rule r:fresh){
            state.seen.add(List.of(e.source(),e.id(),r.id(),r.destination()));
            Intent i=new Intent(state.next(),r.destination(),"plan",clock.now()+r.debounce());i.rule=r;i.event=e;
            i.boundary=state.boundaries.getOrDefault(r.destination(),0L);enqueue(i);
        }
        if(!fresh.isEmpty()){dirty=true;persist();}
        return fresh.isEmpty()?Intake.DUPLICATE:Intake.ACCEPTED;
    }
    private Content content(Event e,Rule r){
        boolean chat=e.kind().equals("chat.received");
        var presentation=identity.resolve(e.actor(),r.namePriority(),r.avatarPriority());
        Capabilities cap=transport.capabilities(r.destination());
        String label=chat?presentation.label():"System", avatar=chat?presentation.avatar():"", actor=chat?identity.canonical(e.actor()):"";
        if(!cap.authorOverride()){label="Bridge";avatar="";}
        List<Part> parts=new ArrayList<>();
        for(Part p:e.parts()){
            if(p.kind()==Kind.MENTION&&(p.target().startsWith("broadcast:")||!auth.allow(e.actor(),"mention",p.target())))parts.add(Part.text(p.label()));
            else if(!cap.interactive()&&p.kind()!=Kind.TEXT)parts.add(Part.text(p.label()));
            else parts.add(p);
        }
        return new Content(label,avatar,actor,Template.render(r.template(),parts,presentation.label(),e.kind(),e.source()),r.format(),List.of(e.id()),false);
    }
    private boolean fits(String ep,Content c){return transport.renderedSize(c)<=transport.capabilities(ep).maxChars();}
    private Content clip(String ep,Content c){
        if(fits(ep,c))return c;
        String text=String.join("",c.parts().stream().map(Part::label).toList());
        int low=0,high=text.codePointCount(0,text.length());Content best=null;
        while(low<=high){
            int mid=low+(high-low)/2;int end=text.offsetByCodePoints(0,mid);
            Content cut=new Content(c.label(),c.avatar(),c.actor(),List.of(Part.text(text.substring(0,end)+"…")),c.format(),c.entries(),c.stale());
            if(fits(ep,cut)){best=cut;low=mid+1;}else high=mid-1;
        }
        return best;
    }
    private Content merge(Content a,Content b){
        var parts=new ArrayList<>(a.parts());parts.add(new Part(Kind.BREAK,"\n",""));parts.addAll(b.parts());
        var entries=new ArrayList<>(a.entries());entries.addAll(b.entries());
        return new Content(a.label(),a.avatar(),a.actor(),parts,a.format(),entries,a.stale());
    }
    private Content dropFirst(Content c){
        int cut=0;while(cut<c.parts().size()&&c.parts().get(cut).kind()!=Kind.BREAK)cut++;
        return new Content(c.label(),c.avatar(),c.actor(),c.parts().subList(Math.min(cut+1,c.parts().size()),c.parts().size()),c.format(),c.entries().subList(1,c.entries().size()),c.stale());
    }
    private boolean plan(Intent i){
        Rule r=i.rule;Content c=clip(i.endpoint,content(i.event,r));if(c==null){log("oversize",i.op);return false;}
        Managed target=null;String key="fixed:"+r.id()+":"+r.destination();
        if(r.daily()){
            String prefix=key+":";key=prefix+Instant.ofEpochMilli(clock.now()).atZone(r.timezone()).toLocalDate();
            String current=key;state.fixed.keySet().removeIf(k->k.startsWith(prefix)&&!k.equals(current));
        }
        if(r.mode()==Mode.APPEND_ADAPTIVE){
            key="adaptive:"+r.group()+":"+r.destination()+":"+i.boundary;
            var tail=sync(i.endpoint);
            if(tail.isPresent()){
                Message t=tail.get();Managed m=state.managed.get(t.ref());
                if(m!=null&&m.active&&m.key.equals(key)&&t.owner().equals("core")&&m.content.actor().equals(c.actor())&&m.content.label().equals(c.label())&&m.content.avatar().equals(c.avatar())&&m.content.format()==c.format()&&(r.maxAge()==0||clock.now()-m.created<r.maxAge()))target=m;
            }
        }else if(r.mode()==Mode.APPEND_FIXED){
            Ref ref=state.fixed.get(key);
            if(ref!=null){
                if(transport.lookup(ref).isEmpty()){
                    if(r.missing()==Missing.STOP){log("missing-stop",key);return false;}
                }else target=state.managed.get(ref);
            }
        }
        if(target!=null){
            Content merged=merge(target.content,c);
            if(r.mode()==Mode.APPEND_FIXED&&r.overflow()==Overflow.ROLLING_WINDOW)
                while(merged.entries().size()>1&&(merged.entries().size()>r.maxEntries()||!fits(i.endpoint,merged)))merged=dropFirst(merged);
            if(merged.entries().size()<=r.maxEntries()&&fits(i.endpoint,merged)){
                if(r.mode()==Mode.APPEND_FIXED&&r.overflow()==Overflow.ROLLING_WINDOW
                    &&transport.bringForward(r,i.event)&&!target.ref.equals(sync(i.endpoint).map(Message::ref).orElse(null))){
                    i.action="create";i.content=merged;i.ref=null;i.key=key;i.generation=state.sequence;i.ttl=r.ttl();return true;
                }
                i.action="edit";i.content=merged;i.ref=target.ref;i.key=key;i.generation=target.generation;i.adaptive=r.mode()==Mode.APPEND_ADAPTIVE;return true;
            }
            target.active=false;
        }
        i.action="create";i.content=c;i.ref=null;i.key=r.mode()==Mode.CREATE?"":key;i.ttl=r.ttl();i.generation=state.sequence;i.adaptive=r.mode()==Mode.APPEND_ADAPTIVE;return true;
    }
    public boolean command(String name,String actor){
        var selected=panels.values().stream().filter(p->p.command().equals(name)).findFirst();
        if(selected.isEmpty()||!auth.allow(actor,"panel",selected.get().id()))return false;
        Panel p=selected.get();String key="panel:"+p.id();
        dirty=true;state.stopped.remove(key);
        if(!state.offline.contains(p.destination())&&state.queue.stream().noneMatch(i->i.key.equals(key)))refresh(p);
        else state.jobs.put(key,new Job(key,clock.now()+p.interval(),"panel",p.destination(),null,0));
        persist();return true;
    }
    public record PanelState(String id,String command,String provider,String endpoint,Ref ref,boolean scheduled,boolean stopped,boolean stale){}
    public List<PanelState> panels(){return panels.values().stream().map(p->{String key="panel:"+p.id();Ref ref=state.fixed.get(key);Managed m=state.managed.get(ref);return new PanelState(p.id(),p.command(),p.provider(),p.destination(),ref,state.jobs.containsKey(key),state.stopped.contains(key),m!=null&&m.content.stale());}).toList();}
    public boolean stopPanel(String id){
        if(!panels.containsKey(id))return false;String key="panel:"+id;state.stopped.add(key);state.jobs.remove(key);dirty=true;persist();return true;
    }
    public boolean refreshPanel(String id,String actor){Panel p=panels.get(id);return p!=null&&command(p.command(),actor);}
    private void refresh(Panel p){
        String key="panel:"+p.id();Content c;Ref ref=state.fixed.get(key);Managed old=state.managed.get(ref);
        try{
            Snapshot snap=provider.snapshot(p.provider());
            Comparator<Rank> order=p.style()==PanelStyle.METRICS?Comparator.comparing(Rank::actor):Comparator.comparingDouble(Rank::value).reversed().thenComparing(Rank::actor);
            List<Rank> ranks=snap.records().stream().filter(x->Double.isFinite(x.value())).sorted(order).limit(p.limit()).toList();
            List<String> lines=new ArrayList<>();int rank=1;
            if(!p.title().isBlank())lines.add(p.title());
            for(Rank r:ranks)lines.add((p.style()==PanelStyle.RANK?rank++ + ". ":"")+r.actor()+": "+r.value());
            if(ranks.isEmpty())lines.add("No records");
            if(!snap.complete())lines.add("[Partial data]");
            c=new Content("System","","",List.of(Part.text(String.join("\n",lines))),p.format(),List.of(),false);
        }catch(ProviderException ex){
            log("provider-failed",key);
            if(old==null){schedulePanel(p);return;}
            Content prev=old.content;var parts=new ArrayList<>(prev.parts());if(!prev.stale())parts.add(Part.text("\n[Stale data]"));
            c=new Content(prev.label(),prev.avatar(),prev.actor(),parts,prev.format(),prev.entries(),true);
        }
        if(ref!=null&&transport.lookup(ref).isEmpty()){
            if(p.missing()==Missing.STOP){state.stopped.add(key);log("missing-stop",key);return;}
            ref=null;old=null;
        }
        c=clip(p.destination(),c);
        if(c!=null&&(old==null||!old.content.equals(c))){
            Intent i=new Intent(state.next(),p.destination(),ref==null?"create":"edit",clock.now());i.content=c;i.key=key;i.ref=ref;i.generation=old==null?state.sequence:old.generation;enqueue(i);
        }
        schedulePanel(p);
    }
    private void schedulePanel(Panel p){String key="panel:"+p.id();state.jobs.put(key,new Job(key,clock.now()+p.interval(),"panel",p.destination(),null,0));}
    private void jobs(){
        long now=clock.now();
        var due=state.jobs.values().stream().filter(j->j.due()<=now&&!state.offline.contains(j.endpoint())).sorted(Comparator.comparingLong(Job::due).thenComparing(Job::key)).toList();
        for(Job j:due){
            dirty=true;
            state.jobs.remove(j.key());
            if(j.kind().equals("ttl")){
                Managed m=state.managed.get(j.ref());
                if(m!=null&&m.active&&m.generation==j.generation()){
                    Intent i=new Intent(state.next(),j.endpoint(),"delete",now);i.ref=j.ref();i.generation=j.generation();
                    if(!enqueue(i))state.jobs.put(j.key(),new Job(j.key(),now+1000,j.kind(),j.endpoint(),j.ref(),j.generation()));
                }
            }else if(!state.stopped.contains(j.key())){
                Panel p=panels.get(j.key().substring(6));
                if(p!=null){if(state.queue.stream().anyMatch(i->i.key.equals(j.key())))schedulePanel(p);else try{refresh(p);}catch(RuntimeException ex){log("panel-deferred",j.key());schedulePanel(p);}}
            }
        }
    }
    private Result execute(Intent i){
        if(i.uncertain)return transport.reconcile(i.op).orElse(null);
        return switch(i.action){
            case "create"->transport.create(i.endpoint,i.content,i.op);
            case "edit"->transport.edit(i.ref,i.content,i.op);
            case "delete"->transport.delete(i.ref,i.op);
            default->throw new IllegalStateException(i.action);
        };
    }
    private Optional<Message> syncAfterMutation(String ep){try{return sync(ep);}catch(RuntimeException ex){log("tail-refresh-deferred",ep);return Optional.empty();}}
    private void confirm(Intent i,Result r){
        if(i.action.equals("delete")){Managed m=state.managed.get(i.ref);if(m!=null)m.active=false;syncAfterMutation(i.endpoint);return;}
        Ref ref=r.ref()==null?i.ref:r.ref();
        if(i.action.equals("create")){
            var managed=new Managed(ref,i.key,i.content,clock.now(),i.generation);
            if(i.adaptive&&(state.offline.contains(i.endpoint)||i.boundary!=state.boundaries.getOrDefault(i.endpoint,0L)))managed.active=false;
            state.managed.put(ref,managed);
            if(!i.key.isEmpty()&&!i.adaptive)state.fixed.put(i.key,ref);
            if(i.ttl>0){String key="ttl:"+i.op;state.jobs.put(key,new Job(key,clock.now()+i.ttl,"ttl",i.endpoint,ref,i.generation));}
            syncAfterMutation(i.endpoint);
        }else{
            Managed m=state.managed.get(ref);if(m!=null)m.content=i.content;
            if(i.adaptive&&syncAfterMutation(i.endpoint).filter(t->t.ref().equals(ref)).isEmpty())log("edit-race",i.op);
        }
    }
    public int pump(){
        persist();jobs();persist();int steps=0;
        while(steps<100000){
            Set<String> blocked=new HashSet<>(state.offline);blocked.addAll(state.blocked);Intent selected=null;
            for(Intent i:state.queue){
                var future=inFlight.get(i.op);
                // A finished mutation must commit even if the endpoint disconnected while it was in flight.
                if(future!=null){if(future.isDone()){selected=i;break;}blocked.add(i.endpoint);continue;}
                if(blocked.contains(i.endpoint))continue;
                if(i.due>clock.now()){blocked.add(i.endpoint);continue;}
                selected=i;break;
            }
            if(selected==null){persist();return steps;}
            final Intent i=selected;steps++;
            dirty=true;
            boolean prepared=true;
            var future=inFlight.get(i.op);
            if(future==null){
            try{
                if(i.action.equals("plan"))prepared=plan(i);
                // Adaptive edits can turn into creates during validation; persist the final op.
                if(prepared&&!i.uncertain&&i.adaptive&&i.action.equals("edit")){
                    var tail=sync(i.endpoint);Managed m=state.managed.get(i.ref);
                    if(tail.isEmpty()||!tail.get().ref().equals(i.ref)||m==null||!m.active){
                        prepared=plan(i);
                    }
                }
            }catch(RuntimeException ex){
                i.due=clock.now()+2000;log("inspection-deferred",i.op);dirty=true;persist();continue;
            }
            if(!prepared){state.queue.remove(i);persist();continue;}
            beforeSend(i);
            }
            Result result;
            try{
                if(future!=null){inFlight.remove(i.op);result=future.join();}
                else if(!i.uncertain&&transport instanceof AsyncTransport async){
                    var launched=Objects.requireNonNull(async.mutate(i.action,i.endpoint,i.ref,i.content,i.op));
                    inFlight.put(i.op,launched);
                    continue;
                }else result=execute(i);
            }catch(RuntimeException ex){
                if(needsProof(i)){i.uncertain=true;state.blocked.add(i.endpoint);}
                else{i.due=clock.now()+2000;}
                log("transport-deferred",i.op);dirty=true;persist();continue;
            }
            dirty=true;
            if(result==null||(i.uncertain&&result.status()==Status.UNKNOWN)){if(needsProof(i))i.uncertain=true;state.blocked.add(i.endpoint);log("uncertain",i.op);persist();continue;}
            Status s=result.status();log(s.name(),i.op+":"+i.action);
            if(s==Status.CONFIRMED||(i.action.equals("delete")&&s==Status.NOT_FOUND)){confirm(i,result);state.queue.remove(i);}
            else if(s==Status.TRANSIENT||s==Status.RATE_LIMITED||s==Status.UNKNOWN){
                i.attempts++;if(s==Status.UNKNOWN)i.uncertain=true;
                if(i.attempts>5&&!i.uncertain){log("retry-exhausted",i.op);state.queue.remove(i);}
                else i.due=Math.max(clock.now()+Math.min(60000,1000L<<Math.min(i.attempts,6)),result.retryAt());
            }else if(s==Status.NOT_FOUND&&i.action.equals("edit")&&i.rule!=null&&(i.adaptive||i.rule.missing()==Missing.RECREATE)){
                deleted(i.ref);state.fixed.remove(i.key);i.action="plan";i.ref=null;i.content=null;i.due=clock.now();
            }else state.queue.remove(i);
            persist();
        }
        throw new IllegalStateException("Pump work limit");
    }
    public void retryUncertain(String endpoint){state.blocked.remove(endpoint);dirty=true;persist();}
}
