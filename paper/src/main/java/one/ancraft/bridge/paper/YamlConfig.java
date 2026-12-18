package one.ancraft.bridge.paper;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import one.ancraft.bridge.core.Json;

/** Strict, dependency-free YAML configuration subset: maps, scalar/sequence values, JSON flow values.
 * Rejects anchors, tags, duplicate keys, tabs, and accidental type coercion of snowflakes. */
final class YamlConfig {
    private record Line(int indent,String text){}
    private final List<Line> lines=new ArrayList<>();private int pos;
    static Map<String,Object> read(Path p)throws IOException{
        if(Files.size(p)>1024*1024)throw new IOException("YAML too large");
        return parse(Files.readString(p));
    }
    static Map<String,Object> parse(String source){
        if(source.stripLeading().startsWith("{"))return Json.object(Json.parse(source));
        var reader=new YamlConfig();
        for(String raw:source.split("\\R",-1)){
            if(raw.indexOf('\t')>=0)throw new IllegalArgumentException("YAML tabs forbidden");
            String s=comment(raw).stripTrailing();if(s.isBlank())continue;
            int n=s.length()-s.stripLeading().length();if(n%2!=0)throw new IllegalArgumentException("YAML use two-space indentation");
            if(n>32)throw new IllegalArgumentException("YAML depth");
            reader.lines.add(new Line(n,s.substring(n)));
        }
        if(reader.lines.isEmpty())return Map.of();
        Object result=reader.block(0);
        if(reader.pos!=reader.lines.size()||!(result instanceof Map<?,?>))throw new IllegalArgumentException("YAML root must be a map");
        return Wire.obj(result);
    }
    private static String comment(String s){
        boolean single=false,dbl=false,escape=false;
        for(int i=0;i<s.length();i++){
            char c=s.charAt(i);
            if(escape){escape=false;continue;}
            if(dbl&&c=='\\'){escape=true;continue;}
            if(!dbl&&c=='\'')single=!single;
            else if(!single&&c=='"')dbl=!dbl;
            else if(!single&&!dbl&&c=='#'&&(i==0||Character.isWhitespace(s.charAt(i-1))))return s.substring(0,i);
        }return s;
    }
    private Object block(int indent){
        if(pos>=lines.size()||lines.get(pos).indent!=indent)throw new IllegalArgumentException("YAML indentation");
        if(lines.get(pos).text.startsWith("- ")){
            List<Object> values=new ArrayList<>();
            while(pos<lines.size()&&lines.get(pos).indent==indent&&lines.get(pos).text.startsWith("- ")){
                String item=lines.get(pos++).text.substring(2).strip();
                if(item.matches("[A-Za-z0-9_.-]+:.*")){
                    // Standard list-of-maps form, e.g. - id: chat
                    lines.add(pos,new Line(indent+2,item));values.add(block(indent+2));
                }else values.add(scalar(item));
            }return values;
        }
        Map<String,Object> out=new LinkedHashMap<>();
        while(pos<lines.size()&&lines.get(pos).indent==indent&&!lines.get(pos).text.startsWith("- ")){
            String text=lines.get(pos++).text;int k=text.indexOf(':');
            if(k<1)throw new IllegalArgumentException("YAML mapping");
            String key=text.substring(0,k);if(!key.matches("[A-Za-z0-9_.-]+")||out.containsKey(key))throw new IllegalArgumentException("YAML duplicate/invalid key");
            String raw=text.substring(k+1).strip();
            Object val=raw.isEmpty()&&pos<lines.size()&&lines.get(pos).indent>indent?block(indent+2):scalar(raw);
            out.put(key,val);
        }return out;
    }
    private static Object scalar(String text){
        if(text.isEmpty()||text.equals("null")||text.equals("~"))return "";
        if(text.startsWith("\"")||text.startsWith("[")||text.startsWith("{"))return Json.parse(text);
        if(text.startsWith("'")){if(text.length()<2||!text.endsWith("'"))throw new IllegalArgumentException("YAML quote");return text.substring(1,text.length()-1).replace("''","'");}
        if(text.startsWith("&")||text.startsWith("*")||text.startsWith("!")||text.startsWith("|")||text.startsWith(">"))throw new IllegalArgumentException("Unsupported YAML scalar; quote it");
        if(text.equals("true")||text.equals("false"))return Boolean.valueOf(text);
        if(text.matches("-?[0-9]{1,9}"))return Integer.valueOf(text);
        return text;
    }
    static Properties properties(Map<String,Object> map){
        Properties out=new Properties();flatten("",map,out);return out;
    }
    private static void flatten(String prefix,Map<String,Object> map,Properties out){
        for(var e:map.entrySet()){
            String key=prefix+e.getKey();Object v=e.getValue();
            if(v instanceof Map<?,?>)flatten(key+".",Wire.obj(v),out);
            else{
                String value=v instanceof List<?> list?String.join(",",list.stream().map(Object::toString).toList()):String.valueOf(v);
                if(out.putIfAbsent(key,value)!=null)throw new IllegalArgumentException("Duplicate flattened YAML key");
            }
        }
    }
}
