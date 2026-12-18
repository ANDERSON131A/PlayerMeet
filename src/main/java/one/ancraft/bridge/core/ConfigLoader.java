package one.ancraft.bridge.core;
import java.time.*;
import java.util.*;
import static one.ancraft.bridge.core.Model.*;
import static one.ancraft.bridge.core.Json.*;

/** Parses and validates the JSON strategy file. No platform credentials belong here. */
public final class ConfigLoader {
    private ConfigLoader(){}
    private static void fields(Map<String,Object> m,String allowed){Set<String> keys=new HashSet<>(m.keySet());keys.removeAll(List.of(allowed.split(" ")));if(!keys.isEmpty())throw new IllegalArgumentException("Unknown fields "+keys);}
    private static String str(Map<String,Object> m,String k,String fallback){Object o=m.getOrDefault(k,fallback);if(!(o instanceof String s))throw new IllegalArgumentException(k);return s;}
    private static boolean bool(Map<String,Object> m,String k,boolean fallback){Object o=m.getOrDefault(k,fallback);if(!(o instanceof Boolean b))throw new IllegalArgumentException(k);return b;}
    private static int num(Map<String,Object> m,String k,int fallback){Object o=m.get(k);if(o==null)return fallback;try{return ((java.math.BigDecimal)o).intValueExact();}catch(RuntimeException e){throw new IllegalArgumentException(k,e);}}
    private static long duration(Map<String,Object> m,String k,long fallback){if(!m.containsKey(k))return fallback;try{return Duration.parse(str(m,k,"")).toMillis();}catch(RuntimeException e){throw new IllegalArgumentException(k,e);}}
    private static <E extends Enum<E>> E en(Class<E> type,String name){return Enum.valueOf(type,name.toUpperCase(Locale.ROOT).replace('-','_'));}
    private static List<String> strings(Object o){return array(o).stream().map(v->{if(!(v instanceof String s))throw new IllegalArgumentException("Expected string");return s;}).toList();}
    private static Map<String,Object> map(Map<String,Object> m,String k){return object(m.getOrDefault(k,Map.of()));}
    private static List<String> priority(Map<String,Object> m,String key,List<String> def){
        var values=m.containsKey(key)?strings(m.get(key)):def;
        return values.stream().map(s->switch(s){case "linked.globalLabel"->"linked.label";case "linked.globalAvatar"->"linked.avatar";default->s;}).toList();
    }
    public static Configuration load(String json){
        var root=object(parse(json));fields(root,"schemaVersion identity routes panels");
        if(num(root,"schemaVersion",0)!=1)throw new IllegalArgumentException("schemaVersion");
        var identity=map(root,"identity");fields(identity,"namePriority avatarPriority linkUniqueness");
        if(!str(identity,"linkUniqueness","one-per-realm").equals("one-per-realm"))throw new IllegalArgumentException("unsupported link uniqueness");
        List<String> names=priority(identity,"namePriority",List.of("linked.realmLabel","linked.label","origin.label"));
        List<String> avatars=priority(identity,"avatarPriority",List.of("linked.realmAvatar","linked.avatar","origin.avatar"));
        List<Rule> rules=new ArrayList<>();List<Panel> panels=new ArrayList<>();
        for(Object item:array(root.getOrDefault("routes",List.of()))){
            var r=object(item);fields(r,"id enabled source destination kind types format lifecycle logicalKey maxEntries overflow rollover scope ttl aggregation attachments mentions missingPolicy template identity");
            var a=map(r,"aggregation");fields(a,"groupKey boundaries maxEntries debounce maxAge unknownTailPolicy");
            var roll=map(r,"rollover");fields(roll,"period timezone");
            if(!str(r,"scope","public").equals("public"))throw new IllegalArgumentException("only public routes");
            if(!str(r,"attachments","filename-link").equals("filename-link")||!str(r,"mentions","draft").equals("draft"))throw new IllegalArgumentException("unsupported interaction policy");
            if(!str(a,"unknownTailPolicy","defer").equals("defer"))throw new IllegalArgumentException("unsupported tail policy");
            if(a.containsKey("boundaries")&&!new HashSet<>(strings(a.get("boundaries"))).equals(Set.of("human","foreign-system","incompatible")))throw new IllegalArgumentException("unsupported boundaries");
            String period=str(roll,"period","");if(!period.isEmpty()&&!period.equals("daily"))throw new IllegalArgumentException("rollover period");
            String id=str(r,"id","");
            if(r.containsKey("logicalKey")&&!str(r,"logicalKey",id).equals(id))throw new IllegalArgumentException("logicalKey must match rule id");
            String missing=str(r,"missingPolicy","stop-and-warn");if(!Set.of("stop-and-warn","recreate").contains(missing))throw new IllegalArgumentException("missingPolicy");
            var localIdentity=map(r,"identity");fields(localIdentity,"namePriority avatarPriority");
            rules.add(new Rule(id,str(r,"source",""),str(r,"destination",""),new HashSet<>(r.containsKey("types")?strings(r.get("types")):List.of(str(r,"kind",""))),
                en(Mode.class,str(r,"lifecycle","create")),en(Format.class,str(r,"format","plain")),bool(r,"enabled",true),str(a,"groupKey",id),duration(r,"ttl",0),num(a,"maxEntries",num(r,"maxEntries",15)),duration(a,"maxAge",0),duration(a,"debounce",0),en(Overflow.class,str(r,"overflow","rollover")),missing.equals("recreate")?Missing.RECREATE:Missing.STOP,period.equals("daily"),ZoneId.of(str(roll,"timezone","UTC")),priority(localIdentity,"namePriority",names),priority(localIdentity,"avatarPriority",avatars),str(r,"template","{message}")));
        }
        for(Object item:array(root.getOrDefault("panels",List.of()))){
            var p=object(item);fields(p,"id enabled command provider destination lifecycle logicalKey format limit refreshInterval missingPolicy stalePolicy style title");
            if(!bool(p,"enabled",true))continue;
            String id=str(p,"id","");
            if(!str(p,"lifecycle","replace-fixed").equals("replace-fixed")||!str(p,"logicalKey",id).equals(id)||!str(p,"stalePolicy","retain-mark-stale").equals("retain-mark-stale"))throw new IllegalArgumentException("unsupported panel policy");
            String missing=str(p,"missingPolicy","stop-and-warn");if(!Set.of("stop-and-warn","recreate").contains(missing))throw new IllegalArgumentException("missingPolicy");
            panels.add(new Panel(id,str(p,"command",""),str(p,"provider",""),str(p,"destination",""),duration(p,"refreshInterval",60000),num(p,"limit",10),en(Format.class,str(p,"format","plain")),missing.equals("recreate")?Missing.RECREATE:Missing.STOP,en(PanelStyle.class,str(p,"style","rank")),str(p,"title","")));
        }
        return new Configuration(rules,panels);
    }
}
