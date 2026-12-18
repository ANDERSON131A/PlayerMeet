package one.ancraft.bridge.sitl;
import java.util.*;
import java.util.concurrent.*;
import one.ancraft.bridge.core.*;
import static one.ancraft.bridge.core.Model.*;
import static one.ancraft.bridge.core.Ports.*;
import static one.ancraft.bridge.sitl.World.*;

public final class AsyncMutationTest {
    static void check(boolean b){if(!b)throw new AssertionError();}
    record Pending(String action,String endpoint,Ref ref,Content content,String op,CompletableFuture<Result> future){}
    static final class Controlled implements AsyncTransport{
        final World.VirtualTransport remote;final List<Pending> pending=new ArrayList<>();
        Controlled(World.VirtualTransport remote){this.remote=remote;}
        public Capabilities capabilities(String ep){return remote.capabilities(ep);}
        public Optional<Message> tail(String ep){return remote.tail(ep);}
        public Optional<Message> lookup(Ref ref){return remote.lookup(ref);}
        public Result create(String ep,Content c,String op){return remote.create(ep,c,op);}
        public Result edit(Ref ref,Content c,String op){return remote.edit(ref,c,op);}
        public Result delete(Ref ref,String op){return remote.delete(ref,op);}
        public Optional<Result> reconcile(String op){return remote.reconcile(op);}
        public CompletableFuture<Result> mutate(String a,String ep,Ref ref,Content c,String op){var f=new CompletableFuture<Result>();pending.add(new Pending(a,ep,ref,c,op,f));return f;}
        void finish(String ep){var p=pending.stream().filter(x->x.endpoint.equals(ep)&&!x.future.isDone()).findFirst().orElseThrow();Result r=switch(p.action){case "create"->create(ep,p.content,p.op);case "edit"->edit(p.ref,p.content,p.op);case "delete"->delete(p.ref,p.op);default->throw new AssertionError();};p.future.complete(r);}
    }
    static final class Disk implements Checkpoint{byte[] bytes;public void save(State s){bytes=StateCodec.encode(s);}State read(){return StateCodec.decode(bytes);}}
    public static void main(String[] args){
        String other="beta/other";
        World w=new World(create(),Rule.of("other",A,other,Set.of("actor.joined"),Mode.CREATE));
        var async=new Controlled(w.transport);var disk=new Disk();var config=w.core.configuration();
        w.core=new Engine(w.clock,async,w.data,w.auth,config,new State(),4096,disk);
        w.emit("one");w.emit("two");w.core.accept(Event.text("other",A,"actor.joined","","other"));w.core.pump();
        check(w.core.inFlight()==2&&async.pending.size()==2&&w.msgs().isEmpty());
        async.finish(other);w.core.pump();check(w.messages(other).size()==1&&w.core.inFlight()==1&&w.msgs().isEmpty());
        async.finish(B);w.core.pump();check(w.msgs().size()==1&&w.core.inFlight()==1&&async.pending.size()==3);
        async.finish(B);w.core.pump();check(w.msgs().size()==2&&w.core.pending()==0);
        System.out.println("PASS A01 independent destination completion while first held; FIFO on same destination");
        w.emit("crash");check(w.core.inFlight()==1);w.core.accept(Event.text("other2",A,"actor.joined","","other2"));w.core.pump();async.finish(other);w.core.pump();
        // Remote side effect occurs but no completion delivered or committed locally.
        async.finish(B);w.transport.completed.clear();
        var recovered=new Engine(w.clock,w.transport,w.data,w.auth,config,disk.read(),4096,disk);recovered.pump();
        check(w.msgs().size()==3&&recovered.uncertain().size()==1);
        recovered.accept(Event.text("later",A,"actor.death","","later"));recovered.pump();check(w.msgs().size()==3);
        System.out.println("PASS A02 write-ahead uncertainty survives unrelated checkpoint, restart does not resend unknown create");
        World a=new World(adaptive());var transport=new Controlled(a.transport);a.core=new Engine(a.clock,transport,a.data,a.auth,a.core.configuration());a.emit("first");a.core.disconnect(B);transport.finish(B);a.core.pump();a.core.reconnect(B);a.emit("second");transport.finish(B);a.core.pump();check(a.msgs().size()==2);
        System.out.println("PASS A03 in-flight completion after disconnect does not reopen previous adaptive block");
        System.out.println("RESULT: 3 asynchronous mutation groups passed");
    }
}
