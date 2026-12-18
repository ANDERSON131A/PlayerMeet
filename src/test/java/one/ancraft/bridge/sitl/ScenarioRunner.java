package one.ancraft.bridge.sitl;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import one.ancraft.bridge.core.*;
import static one.ancraft.bridge.core.Model.*;
import static one.ancraft.bridge.core.Json.*;

public final class ScenarioRunner {
    private static String str(Map<String,Object> m,String key,String fallback){return Objects.toString(m.getOrDefault(key,fallback));}
    private static long time(Object value){return Duration.parse(value.toString()).toMillis();}
    private static void equal(Object actual,Object expected){if(!Objects.equals(actual,expected))throw new AssertionError("Expected "+expected+" got "+actual);}
    private static int number(Object o){return ((Number)o).intValue();}
    public static void main(String[] args)throws Exception{
        Configuration config=ConfigLoader.load(Files.readString(Path.of("examples/policies.json")));
        var root=object(parse(Files.readString(Path.of(args.length>0?args[0]:"examples/scenarios.json"))));
        int passed=0;
        for(Object o:array(root.get("scenarios"))){
            var scenario=object(o);String name=str(scenario,"id","unnamed");
            var setup=object(scenario.getOrDefault("setup",Map.of()));
            var activeRoutes=array(setup.getOrDefault("activeRoutes",List.of()));var activePanels=array(setup.getOrDefault("activePanels",List.of()));
            List<Rule> routes=config.rules().stream().filter(r->activeRoutes.contains(r.id())).map(r->{
                var enabled=r.enabled(true);
                return setup.containsKey("debounce")?enabled.options(r.format(),r.ttl(),r.maxEntries(),r.maxAge(),time(setup.get("debounce")),r.overflow(),r.missing(),r.daily(),r.timezone()):enabled;
            }).toList();
            var panels=config.panels().stream().filter(p->activePanels.contains(p.id())).toList();
            World w=new World(routes,panels);
            Map<Ref,String> externalIds=new HashMap<>();
            Map<String,Ref> refs=new HashMap<>();Map<String,Long> versions=new HashMap<>();
            int step=0;
            try{
                for(Object item:array(scenario.get("steps"))){
                    step++;
                    var action=object(item);if(action.size()!=1)throw new IllegalArgumentException("one action per step");
                    var e=action.entrySet().iterator().next();Object v=e.getValue();
                    if(e.getKey().equals("advance")){w.advance(time(v));continue;}
                    var m=object(v);
                    switch(e.getKey()){
                        case "observe"->{var message=w.human(str(m,"endpoint",World.B),str(m,"text",""),str(m,"kind","human"),true);externalIds.put(message.ref(),str(m,"id","human"));}
                        case "emit"->{w.core.accept(Event.text(str(m,"eventId",""),str(m,"source",World.A),str(m,"type","actor.death"),str(m,"actor",""),str(m,"text","")));w.core.pump();}
                        case "command"->{if(!w.core.command(str(m,"name",""),str(m,"requester","admin")))throw new AssertionError("command denied");w.core.pump();}
                        case "setProvider"->{List<Rank> data=new ArrayList<>();for(Object row:array(m.get("records"))){var r=object(row);data.add(new Rank(str(r,"actor",""),((Number)r.get("balance")).doubleValue()));}w.data.values.put(str(m,"key",""),new Snapshot(data,Boolean.TRUE.equals(m.get("complete"))));}
                        case "restart"->w.restart(time(m.getOrDefault("offlineDuration","PT0S")));
                        case "injectFault"->w.transport.fault(str(m,"operation",""),switch(str(m,"outcome","")){case "UnknownOutcome"->Status.UNKNOWN;case "RateLimited"->Status.RATE_LIMITED;case "Forbidden"->Status.FORBIDDEN;case "TransientFailure"->Status.TRANSIENT;default->throw new IllegalArgumentException("Unknown fault");},Boolean.TRUE.equals(m.get("remoteCommit")),w.clock.now()+time(m.getOrDefault("retryAfter","PT0S")),Boolean.TRUE.equals(m.get("canReconcile")));
                        case "disconnect"->w.core.disconnect(str(m,"endpoint",World.B));
                        case "reconnect"->{w.core.reconnect(str(m,"endpoint",World.B));w.core.pump();}
                        case "assert"->{
                            var messages=w.messages(str(m,"endpoint",World.B));
                            if(m.containsKey("messageCount"))equal(messages.size(),number(m.get("messageCount")));
                            if(m.containsKey("pending"))equal(w.core.pending(),number(m.get("pending")));
                            if(m.containsKey("rows"))equal(messages.stream().map(x->x.content().entries().isEmpty()?List.of(externalIds.getOrDefault(x.ref(),x.content().visible())):x.content().entries()).toList(),m.get("rows"));
                            if(m.containsKey("systemCreates"))equal((int)messages.stream().filter(x->x.owner().equals("core")).count(),number(m.get("systemCreates")));
                            if(m.containsKey("rankOrder")){var expected=array(m.get("rankOrder"));String text=messages.getFirst().content().visible();for(int i=0;i<expected.size();i++)if(!text.contains((i+1)+". "+expected.get(i)+":"))throw new AssertionError("rank order: "+text);}
                            if(m.containsKey("captureRef")){String key=str(m,"captureRef","");refs.put(key,messages.getFirst().ref());versions.put(key,messages.getFirst().version());}
                            if(m.containsKey("sameRef")){String key=str(m,"sameRef","");equal(messages.getFirst().ref(),refs.get(key));if(Boolean.TRUE.equals(m.get("noAdditionalEdit")))equal(messages.getFirst().version(),versions.get(key));versions.put(key,messages.getFirst().version());}
                            if(Boolean.TRUE.equals(m.get("noDuplicate")))equal(messages.size(),(int)messages.stream().map(Message::ref).distinct().count());
                            Set<String> permitted=Set.of("endpoint","messageCount","pending","rows","systemCreates","rankOrder","captureRef","sameRef","noAdditionalEdit","noDuplicate");
                            if(!permitted.containsAll(m.keySet()))throw new IllegalArgumentException("unknown assertion");
                        }
                        default->throw new IllegalArgumentException("unknown command "+e.getKey());
                    }
                }
            }catch(Throwable failure){System.err.println("FAILED scenario "+name+" step "+step+" seed "+scenario.get("seed"));w.core.trace().forEach(System.err::println);throw failure;}
            System.out.println("PASS scenario "+name+" ("+step+" steps)");passed++;
        }
        System.out.println("RESULT: "+passed+" scenarios passed");
    }
}
