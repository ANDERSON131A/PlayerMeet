package one.ancraft.bridge.sitl;
import java.nio.file.*;
import java.util.*;
import one.ancraft.bridge.core.*;
import static one.ancraft.bridge.core.Model.*;
import static one.ancraft.bridge.sitl.World.*;

public final class CustomizationTest {
    static int count;
    static void check(boolean b){if(!b)throw new AssertionError();}
    static void pass(String s){count++;System.out.println("PASS "+s);}
    public static void main(String[] args)throws Exception{
        Part attachment=new Part(Kind.ATTACHMENT,"house.png","https://example.com/house.png");
        Part mention=new Part(Kind.MENTION,"@Alice","alice");
        var parts=Template.render("[{actor}] {message} ({event})",List.of(Part.text("{source}"),attachment,mention),"小明","chat.received","origin");
        check(parts.contains(attachment)&&parts.contains(mention)&&parts.contains(Part.text("{source}")));
        for(String invalid:List.of("{actor}","{message}{message}","{message}{unknown}","{{message}}")){
            try{Template.validate(invalid);throw new AssertionError();}catch(IllegalArgumentException expected){}
        }
        pass("C01 single-pass semantic templates preserve mentions/attachments and reject invalid keys");
        var rule=Rule.of("legacy",A,B,Set.of("actor.death"),Mode.CREATE);
        World old=new World(rule);old.clock.advance(1000);
        State decoded=StateCodec.decode(Files.readAllBytes(Path.of("src/test/resources/checkpoint-v1.bin")));
        check(decoded.pending()==1);
        old.core=new Engine(old.clock,old.transport,old.data,old.auth,old.core.configuration(),decoded,4096);
        old.core.reconnect(B);old.core.pump();check(old.msgs().size()==1&&old.msgs().getFirst().content().visible().contains("v0.3 queued event"));
        pass("C02 genuine v0.3 checkpoint upgrades and sends queued event");
        World w=new World(create().withTemplate("before: {message}"));
        w.core.disconnect(B);w.emit("e","payload");
        var bytes=StateCodec.encode(w.core.snapshot());w.core=new Engine(w.clock,w.transport,w.data,w.auth,w.core.configuration(),StateCodec.decode(bytes),4096);
        w.core.reconnect(B);w.core.pump();check(w.msgs().getFirst().content().visible().equals("before: payload"));
        pass("C03 v2 checkpoint retains template for queued event");
        World agg=new World(adaptive());agg.emit("one");agg.core.reload(new Configuration(List.of(adaptive().withTemplate("new {message}")),List.of()));agg.emit("two");
        check(agg.msgs().size()==2&&agg.msgs().getLast().content().visible().equals("new two"));pass("C04 changed route cuts prior adaptive block");
        Panel panel=new Panel("wealth","topmoney","economy","beta/rank",60000,10,Format.CODEBLOCK,Missing.STOP,PanelStyle.METRICS,"Server metrics");
        World p=new World(List.of(),List.of(panel));p.data.values.put("economy",new Snapshot(List.of(new Rank("Z",99),new Rank("A",1)),true));p.command();
        var msg=p.messages("beta/rank").getFirst();check(msg.content().visible().contains("Server metrics\nA: 1.0\nZ: 99.0"));
        Panel next=new Panel("wealth","topmoney","economy","beta/rank",10000,10,Format.CODEBLOCK,Missing.STOP,PanelStyle.RANK,"New rank");
        p.core.reload(new Configuration(List.of(),List.of(next)));p.core.pump();check(p.messages("beta/rank").getFirst().ref().equals(msg.ref())&&p.messages("beta/rank").getFirst().content().visible().contains("1. Z: 99.0"));
        check(p.core.stopPanel("wealth"));p.restart(60000);check(p.core.panels().getFirst().stopped());check(p.core.refreshPanel("wealth","admin"));p.core.pump();check(p.core.panels().getFirst().scheduled());
        pass("C05 metric style, reload same ID, persistent stop and refresh");
        SnapshotRegistry registry=new SnapshotRegistry(p.clock,1000);
        registry.configure(Set.of("custom.test"));Snapshot data=new Snapshot(List.of(new Rank("A",1)),true);
        check(!registry.publish("unknown",data)&&registry.publish("custom.test",data)&&registry.snapshot("custom.test").equals(data));
        check(!registry.publish("custom.test",new Snapshot(List.of(new Rank("A",Double.NaN)),true)));p.clock.advance(1001);
        try{registry.snapshot("custom.test");throw new AssertionError();}catch(Ports.ProviderException expected){}
        check(registry.withdraw("custom.test"));registry.configure(Set.of());check(!registry.publish("custom.test",data));
        pass("C06 allowlist, invalid numeric data, stale snapshot, withdrawal and revocation");
        System.out.println("RESULT: "+count+" customization groups passed");
    }
}
