package one.ancraft.bridge.paper;

import java.io.*;
import java.nio.file.*;
import java.time.ZoneId;
import java.util.*;
import java.util.regex.*;
import static one.ancraft.bridge.core.Model.*;

/** Immutable, validated on load; no Bukkit objects escape the event thread. */
record HookPlan(Map<String,Window> windows,List<Hook> hooks,Map<String,String> labels){
    record Window(String style,int limit,Set<String> forward){}
    record Hook(String id,String event,Set<String> targets,Set<String> blocks,String format,String window,int batchTicks){
        String kind(){return id.equals("diamond")?"actor.diamond":"hook."+id;}
        boolean matches(String source,String target,String block){
            return event.equals(source)&&(targets.isEmpty()||targets.contains(target))&&(blocks.isEmpty()||blocks.contains(block));
        }
    }
    private static final Pattern SLOT=Pattern.compile("\\{([a-z]+)}");
    private static void require(boolean ok,String name){
        if(!ok)throw new IllegalArgumentException("Invalid hooks.yml: "+name);
    }
    private static Map<String,Object> section(Object value){
        require(value instanceof Map,"mapping");
        return Wire.obj(value);
    }
    private static Set<String> strings(Object value){
        require(value instanceof List,"list");
        var out=new LinkedHashSet<String>();
        for(Object item:Wire.arr(value)){
            require(item instanceof String s&&s.matches("[A-Za-z0-9_.-]{1,64}"),"list entry");
            out.add(item.toString());
        }
        return Set.copyOf(out);
    }
    static HookPlan load(Path path)throws IOException{
        if(Files.notExists(path))try(var in=Objects.requireNonNull(HookPlan.class.getResourceAsStream("/hooks.yml"))){
            Files.copy(in,path);
        }
        var root=YamlConfig.read(path);
        require(Set.of("windows","labels","hooks").containsAll(root.keySet()),"root");
        var windows=new LinkedHashMap<String,Window>();
        var hooks=new ArrayList<Hook>();
        var labels=new HashMap<String,String>();
        section(root.getOrDefault("labels",Map.of())).forEach((key,value)->{
            require(value instanceof String s&&s.length()<=80&&!s.isBlank(),key);
            labels.put(key,value.toString());
        });
        var sources=new HashSet<>(Set.of("player-join","player-quit"));
        var definitions=section(root.get("hooks"));
        require(definitions.size()<=64,"hook count");
        definitions.forEach((id,value)->{
            var m=section(value);
            String event=Wire.str(m,"event"),format=Wire.str(m,"format"),window=Wire.str(m,"window");
            require(id.matches("[a-z][a-z0-9_-]{0,31}")&&m.getOrDefault("enabled",true) instanceof Boolean,id);
            boolean custom=event.matches("custom\\.[a-z][a-z0-9_-]{0,31}");
            boolean kill=event.equals("entity-kill"),drop=event.equals("block-drop");
            require(custom||drop||kill||event.equals("fishing"),event);
            require(!id.equals("diamond")||drop,id);
            var keys=new HashSet<>(Set.of("event","format","window","enabled"));
            if(!custom)keys.add(kill?"entities":"materials");
            if(drop)keys.addAll(List.of("blocks","batch-ticks"));
            require(keys.containsAll(m.keySet()),id);
            var targets=custom?Set.<String>of():strings(m.get(kill?"entities":"materials"));
            require(custom||!targets.isEmpty(),id);
            var blocks=strings(m.getOrDefault("blocks",List.of()));
            var slots=Set.of("player","amount",custom?"value":kill?"entity":"item");
            require(!format.isBlank()&&format.length()<=400&&!format.matches("(?s).*\\R.*"),id);
            var matcher=SLOT.matcher(format);
            while(matcher.find())require(slots.contains(matcher.group(1)),id);
            require(!SLOT.matcher(format).replaceAll("").matches("(?s).*[{}].*"),id);
            sources.add(event);
            int batch=m.containsKey("batch-ticks")?Integer.parseInt(Wire.str(m,"batch-ticks")):0;
            require(batch>=0&&batch<=1200&&(batch==0||format.contains("{amount}")),id);
            if(!Boolean.FALSE.equals(m.get("enabled")))hooks.add(new Hook(id,event,targets,blocks,format,window,batch));
        });
        section(root.get("windows")).forEach((id,value)->{
            var m=section(value);
            require(id.matches("[a-z][a-z0-9_-]{0,31}")&&windows.size()<16,id);
            require(Set.of("style","max-entries","refresh","bring-forward").containsAll(m.keySet()),id);
            String style=Wire.str(m,"style");
            require(Set.of("embed","codeblock").contains(style)&&m.getOrDefault("refresh","edit").equals("edit"),id);
            int limit=m.containsKey("max-entries")?Integer.parseInt(Wire.str(m,"max-entries")):0;
            require(!m.containsKey("max-entries")||limit>=1&&limit<=100,id);
            var forward=strings(m.getOrDefault("bring-forward",id.equals("activity")?List.of("player-join","player-quit"):List.of()));
            require(sources.containsAll(forward),id);
            windows.put(id,new Window(style,limit,forward));
        });
        require(windows.containsKey("activity"),"activity");
        definitions.forEach((id,value)->require(windows.containsKey(Wire.str(section(value),"window")),id));
        return new HookPlan(Collections.unmodifiableMap(windows),List.copyOf(hooks),Map.copyOf(labels));
    }
    String render(Hook hook,String player,String target,long amount){
        return SLOT.matcher(hook.format()).replaceAll(m->Matcher.quoteReplacement(switch(m.group(1)){
            case "player"->player;
            case "amount"->Long.toString(amount);
            case "value"->target;
            default->labels.getOrDefault(target,target);
        }));
    }
    void routes(List<Rule> rules,String destination,int fallback,ZoneId zone){
        windows.forEach((id,w)->{
            boolean main=id.equals("activity");
            var kinds=new LinkedHashSet<String>();
            if(main)kinds.addAll(List.of("actor.joined","actor.left"));
            for(Hook h:hooks)if(h.window().equals(id))kinds.add(h.kind());
            if(kinds.isEmpty())return;
            String key=main?"presence":"window-"+id;
            rules.add(Rule.of(key,Settings.MC,destination,kinds,Mode.APPEND_FIXED)
                .options(Format.RICH,0,w.limit()==0?fallback:w.limit(),0,0,Overflow.ROLLING_WINDOW,Missing.RECREATE,false,zone));
        });
    }
    boolean forward(Rule r,Event e){
        if(r.format()!=Format.RICH)return false;
        if(e.kind().equals("actor.joined")||e.kind().equals("actor.left"))
            return windows.get("activity").forward().contains(e.kind().equals("actor.joined")?"player-join":"player-quit");
        return hooks.stream().anyMatch(h->h.kind().equals(e.kind())&&windows.get(h.window()).forward().contains(h.event()));
    }
}
