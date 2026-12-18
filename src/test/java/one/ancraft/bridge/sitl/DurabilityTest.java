package one.ancraft.bridge.sitl;
import java.util.*;
import one.ancraft.bridge.core.*;
import static one.ancraft.bridge.core.Model.*;
import static one.ancraft.bridge.sitl.World.*;

/** Actual codec roundtrip at each checkpoint, with injected post-remote/pre-local failures. */
public final class DurabilityTest {
    static int passed;
    static void require(boolean v){if(!v)throw new AssertionError();}
    static void eq(Object a,Object b){if(!Objects.equals(a,b))throw new AssertionError("expected "+b+" got "+a);}
    static void pass(String title){System.out.println("PASS "+title);passed++;}
    static final class Disk implements Ports.Checkpoint {
        byte[] image;int calls,failAt=-1;
        public void save(State state){calls++;if(calls==failAt)throw new IllegalStateException("simulated disk failure");image=StateCodec.encode(state);}
        State load(){return image==null?new State():StateCodec.decode(image);}
    }
    static void start(World w,Disk d){w.core=new Engine(w.clock,w.transport,w.data,w.auth,w.core.configuration(),d.load(),w.maxQueue,d);}
    static Rule ttl(){return opts(create(),Format.PLAIN,60000,15,0,0,Overflow.ROLLOVER,Missing.STOP);}
    static Rule fixed(){return opts(Rule.of("history",A,"beta/history",Set.of("actor.death"),Mode.APPEND_FIXED),Format.CODEBLOCK,0,15,0,0,Overflow.ROLLING_WINDOW,Missing.RECREATE);}
    static void fail(Runnable r){try{r.run();throw new AssertionError("expected failure");}catch(IllegalStateException expected){}}
    public static void main(String[] args){
        {
            World w=new World(ttl(),fixed());Disk d=new Disk();start(w,d);w.emit("一","測試死亡");Ref old=w.messages("beta/history").getFirst().ref();w.clock.advance(61000);start(w,d);w.core.pump();eq(w.msgs().size(),0);w.emit("二");eq(w.messages("beta/history").size(),1);eq(w.messages("beta/history").getFirst().ref(),old);require(w.messages("beta/history").getFirst().content().visible().contains("測試死亡"));pass("D01 byte checkpoint restart: expired TTL deleted, permanent history same ID");
        }
        {
            World w=new World(List.of(chat()),List.of(panel()));Disk d=new Disk();start(w,d);w.data.values.put("economy",new Snapshot(List.of(new Rank("Alice",20)),true));w.command();Ref old=w.messages("beta/rank").getFirst().ref();w.core.identity().profile(new Profile("a","Alice","","",""));w.core.identity().profile(new Profile("b","小明","","",""));w.core.identity().link("a","b",true);w.core.disconnect(B);w.chat("offline","a","hello");w.clock.advance(60000);w.data.values.put("economy",new Snapshot(List.of(new Rank("Bob",30)),true));start(w,d);w.core.reconnect(B);w.core.pump();eq(w.msgs().getFirst().content().label(),"小明");eq(w.messages("beta/rank").getFirst().ref(),old);require(w.messages("beta/rank").getFirst().content().visible().contains("Bob"));w.chat("offline","a","hello");eq(w.msgs().size(),1);pass("D02 queued event, linked profile, dedup and panel survive new engine");
        }
        {
            World w=new World(create());Disk d=new Disk();start(w,d);w.core.accept(Event.text("e",A,"actor.death","","msg"));d.failAt=d.calls+1;fail(w.core::pump);eq(w.msgs().size(),0);start(w,d);w.core.pump();eq(w.msgs().size(),1);pass("D03 checkpoint failure before send: no remote mutation");
        }
        {
            World w=new World(create());Disk d=new Disk();start(w,d);w.core.accept(Event.text("e",A,"actor.death","","msg"));d.failAt=d.calls+2;fail(w.core::pump);eq(w.msgs().size(),1);w.transport.completed.clear();start(w,d);w.core.pump();eq(w.msgs().size(),1);eq(w.core.uncertain().size(),1);w.emit("later");eq(w.msgs().size(),1);String op=w.core.uncertain().getFirst().operation();require(w.core.abandonUncertain(op));w.core.pump();eq(w.msgs().size(),2);start(w,d);w.core.pump();eq(w.msgs().size(),2);pass("D04 post-remote save failure: no duplicate, operator abandonment resumes queue");
        }
        {
            World w=new World(create());Disk d=new Disk();start(w,d);w.core.accept(Event.text("e",A,"actor.death","","msg"));d.failAt=d.calls+2;fail(w.core::pump);start(w,d);w.core.pump();eq(w.msgs().size(),1);eq(w.core.pending(),0);pass("D05 post-remote save failure: reconcilable operation confirms without resend");
        }
        {
            World w=new World(ttl());Disk d=new Disk();start(w,d);w.emit("ttl");w.clock.advance(60000);d.failAt=d.calls+3;fail(w.core::pump);eq(w.msgs().size(),0);w.transport.completed.clear();start(w,d);w.core.pump();eq(w.core.pending(),0);eq(w.msgs().size(),0);pass("D06 delete replay after crash treats 404 as confirmed");
        }
        {
            byte[] data=StateCodec.encode(new State());byte[] garbage=data.clone();garbage[0]^=7;
            for(byte[] invalid:List.of(garbage,Arrays.copyOf(data,data.length-1),Arrays.copyOf(data,data.length+1))){
                try{StateCodec.decode(invalid);throw new AssertionError("corrupt state accepted");}catch(IllegalArgumentException expected){}
            }pass("D07 version/truncation/trailing data rejected");
        }
        {
            World w=new World(create());for(int i=0;i<35000;i++)w.emit("e"+i);
            var c=w.core.counts();require(c.trace()<=4096&&c.dedup()<=32768&&c.managed()<=1&&c.pending()==0);eq(w.msgs().size(),35000);pass("D08 real 35000 events: bounded core refs/dedup/trace; "+c);
        }
        {
            World w=new World(ttl());for(int i=0;i<8200;i++)w.emit("t"+i);
            eq(w.core.counts().jobs(),8192);eq(w.msgs().size(),8192);w.clock.advance(60000);w.core.pump();w.clock.advance(1000);w.core.pump();eq(w.msgs().size(),0);pass("D09 TTL capacity and eventual deletion");
        }
        {
            World w=new World(adaptive());Disk d=new Disk();start(w,d);w.emit("one");
            w.core.accept(Event.text("two",A,"actor.death","","two"));d.failAt=d.calls+2;fail(w.core::pump);
            eq(w.msgs().size(),1);require(w.msgs().getFirst().content().visible().contains("two"));
            w.transport.completed.clear();w.human(B,"human","human",false);start(w,d);w.core.pump();
            eq(w.msgs().size(),2);eq(w.core.uncertain().size(),1);pass("D10 adaptive edit crash with subsequent human boundary does not duplicate event");
        }
        {
            World w=new World(adaptive(),fixed());Disk d=new Disk();start(w,d);w.transport.unavailableTail.add(B);w.emit("one");
            eq(w.msgs().size(),0);eq(w.messages("beta/history").size(),1);eq(w.core.pending(),1);
            w.transport.unavailableTail.clear();w.advance(2000);eq(w.msgs().size(),1);eq(w.core.pending(),0);
            pass("D11 failed endpoint inspection defers only that endpoint");
        }
        System.out.println("RESULT: "+passed+" durability groups passed");
    }
}
