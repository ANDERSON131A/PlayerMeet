package one.ancraft.bridge.paper;
import java.util.*;
import one.ancraft.bridge.core.Json;

final class Wire {
    private Wire(){}
    static Map<String,Object> obj(Object value){return value instanceof Map<?,?>?Json.object(value):Map.of();}
    static List<Object> arr(Object value){return value instanceof List<?>?Json.array(value):List.of();}
    static String str(Map<String,Object> m,String k){Object o=m.get(k);return o==null?"":o.toString();}
    static long lng(Map<String,Object> m,String k){Object o=m.get(k);return o instanceof Number n?n.longValue():0;}
    static boolean bool(Map<String,Object> m,String k){return Boolean.TRUE.equals(m.get(k));}
    static Map<String,Object> map(Object... args){var m=new LinkedHashMap<String,Object>();for(int i=0;i<args.length;i+=2)m.put((String)args[i],args[i+1]);return m;}
    static String json(Object value){
        if(value==null)return "null";
        if(value instanceof Boolean||value instanceof Number)return value.toString();
        if(value instanceof Map<?,?> m){var ss=new ArrayList<String>();m.forEach((k,v)->ss.add(json(k.toString())+":"+json(v)));return "{"+String.join(",",ss)+"}";}
        if(value instanceof Iterable<?> a){var ss=new ArrayList<String>();a.forEach(v->ss.add(json(v)));return "["+String.join(",",ss)+"]";}
        String s=value.toString();StringBuilder out=new StringBuilder("\"");
        for(int i=0;i<s.length();i++){char c=s.charAt(i);switch(c){case '"'->out.append("\\\"");case '\\'->out.append("\\\\");case '\n'->out.append("\\n");case '\r'->out.append("\\r");case '\t'->out.append("\\t");default->{if(c<32)out.append(String.format("\\u%04x",(int)c));else out.append(c);}}}
        return out.append('"').toString();
    }
    static boolean id(String s){return s.matches("[0-9]{16,22}");}
    static String dc(String id){return "dc:"+id;}
}
