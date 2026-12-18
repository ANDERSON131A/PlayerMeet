package one.ancraft.bridge.sitl;
import java.util.*;
import one.ancraft.bridge.core.*;
import static one.ancraft.bridge.core.Model.*;
import static one.ancraft.bridge.sitl.World.*;

/** 24 virtual hours; not a real-time JVM or server endurance benchmark. */
public final class SoakTest {
    static void check(boolean value,String msg){if(!value)throw new AssertionError(msg);}
    public static void main(String[] args){
        long started=System.nanoTime();
        Rule history=opts(Rule.of("history",A,"beta/history",Set.of("actor.death"),Mode.APPEND_FIXED),Format.CODEBLOCK,0,25,0,0,Overflow.ROLLING_WINDOW,Missing.RECREATE);
        Rule alert=opts(Rule.of("alert",A,"beta/alerts",Set.of("actor.death"),Mode.CREATE),Format.PLAIN,60000,15,0,0,Overflow.ROLLOVER,Missing.STOP);
        World w=new World(List.of(chat(),history,alert),List.of(panel()));
        w.data.values.put("economy",new Snapshot(List.of(new Rank("Alice",0)),true));w.command();
        Ref panelRef=w.messages("beta/rank").getFirst().ref();
        Ref historyRef=null;
        int highPending=0,highJobs=0,checkpoints=0,maxCheckpoint=0;
        for(int minute=0;minute<1440;minute++){
            if(minute%120==0)w.core.disconnect(B);
            if(minute%120==2)w.core.reconnect(B);
            if(minute%10==0)w.human("human-"+minute);
            w.data.values.put("economy",new Snapshot(List.of(new Rank("Alice",minute)),true));
            w.chat("chat-"+minute,"alice","chat-"+minute);
            w.chat("chat-"+minute,"alice","chat-"+minute); // retransmission
            w.emit("death-"+minute);
            if(historyRef==null)historyRef=w.messages("beta/history").getFirst().ref();
            highPending=Math.max(highPending,w.core.pending());highJobs=Math.max(highJobs,w.core.counts().jobs());
            if(minute%60==59){
                byte[] bytes=StateCodec.encode(w.core.snapshot());maxCheckpoint=Math.max(maxCheckpoint,bytes.length);
                w.core=new Engine(w.clock,w.transport,w.data,w.auth,w.core.configuration(),StateCodec.decode(bytes),w.maxQueue);checkpoints++;
            }
            w.advance(60000);
            if(minute%360==359)System.out.println("SAMPLE virtualHour="+(minute+1)/60+" "+w.core.counts()+" panel="+panelRef.id()+" history="+historyRef.id());
        }
        w.core.reconnect(B);w.core.pump();w.advance(60000);
        check(w.core.pending()==0,"queue not drained");
        check(w.msgs().stream().filter(m->m.owner().equals("core")).count()==1440,"duplicate or missing chat");
        check(w.messages("beta/history").size()==1&&w.messages("beta/history").getFirst().ref().equals(historyRef),"history reference changed");
        check(w.messages("beta/rank").size()==1&&w.messages("beta/rank").getFirst().ref().equals(panelRef),"panel reference changed");
        check(w.messages("beta/alerts").isEmpty(),"TTL leaked");
        check(w.core.uncertain().isEmpty(),"unexpected uncertain mutation");
        check(highPending<=2&&highJobs<=3,"unexpected backlog");
        System.out.println("PASS S01 24 virtual hours, 4320 input calls, 12 disconnect/reconnect cycles, "+checkpoints+" codec restarts; chat=1440, one history, one panel, zero alerts");
        System.out.println("MEASURE highPending="+highPending+" highJobs="+highJobs+" maxCheckpointBytes="+maxCheckpoint+" elapsedMs="+(System.nanoTime()-started)/1000000);
        System.out.println("RESULT: 1 virtual soak group passed");
    }
}
