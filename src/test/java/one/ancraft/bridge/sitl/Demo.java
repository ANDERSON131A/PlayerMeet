package one.ancraft.bridge.sitl;
import java.util.*;
import static one.ancraft.bridge.core.Model.*;
public final class Demo {
    public static void main(String[] args){
        World w=new World(List.of(World.adaptive()),List.of(World.panel()));
        w.human("H1: today is busy");w.emit("E1","Steve joined");w.emit("E2","Alex died");
        w.human("H2: what happened?");w.emit("E3","Luna joined");
        w.data.values.put("economy",new Snapshot(List.of(new Rank("Alice",20),new Rank("Bob",10)),true));w.command();
        w.data.values.put("economy",new Snapshot(List.of(new Rank("Alice",20),new Rank("Bob",50)),true));
        w.advance(60000);w.restart(0);
        w.transport.messages.forEach((ep,messages)->{
            System.out.println(ep);
            messages.forEach(m->System.out.println("  "+m.ref().id()+" v"+m.version()+": "+m.content().visible()));
        });
        System.out.println("Operations: "+w.core.trace().size());
    }
}
