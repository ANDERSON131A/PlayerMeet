package one.ancraft.bridge.core;
import java.util.*;

/** Small strict dependency-free JSON parser for configuration and fixtures. */
public final class Json {
    private final String s;private int p;
    private Json(String s){this.s=s;}
    public static Object parse(String text){var j=new Json(text);Object value=j.value(0);j.ws();if(j.p!=j.s.length())throw j.bad();return value;}
    private IllegalArgumentException bad(){return new IllegalArgumentException("Invalid JSON at offset "+p);}
    private void ws(){while(p<s.length()&&" \t\r\n".indexOf(s.charAt(p))>=0)p++;}
    private boolean eat(char c){ws();if(p<s.length()&&s.charAt(p)==c){p++;return true;}return false;}
    private void need(char c){if(!eat(c))throw bad();}
    private Object value(int depth){
        if(depth>128)throw bad();ws();if(p>=s.length())throw bad();
        char c=s.charAt(p);
        if(c=='"')return string();
        if(c=='{'){
            p++;var map=new LinkedHashMap<String,Object>();if(eat('}'))return map;
            do{ws();String key=string();need(':');if(map.containsKey(key))throw bad();map.put(key,value(depth+1));}while(eat(','));need('}');return map;
        }
        if(c=='['){p++;var list=new ArrayList<Object>();if(eat(']'))return list;
            do{list.add(value(depth+1));}while(eat(','));need(']');return list;}
        for(String literal:List.of("true","false","null"))if(s.startsWith(literal,p)){p+=literal.length();return literal.equals("null")?null:Boolean.valueOf(literal);}
        var m=java.util.regex.Pattern.compile("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?").matcher(s);m.region(p,s.length());
        if(!m.lookingAt())throw bad();p=m.end();try{return new java.math.BigDecimal(m.group());}catch(NumberFormatException e){throw bad();}
    }
    private String string(){
        need('"');var out=new StringBuilder();
        while(p<s.length()){
            char c=s.charAt(p++);if(c=='"')return out.toString();if(c<32)throw bad();
            if(c!='\\'){out.append(c);continue;}
            if(p>=s.length())throw bad();char e=s.charAt(p++);
            switch(e){
                case '"','\\','/'->out.append(e);case 'b'->out.append('\b');case 'f'->out.append('\f');case 'n'->out.append('\n');case 'r'->out.append('\r');case 't'->out.append('\t');
                case 'u'->{if(p+4>s.length())throw bad();try{out.append((char)Integer.parseInt(s.substring(p,p+4),16));}catch(NumberFormatException ex){throw bad();}p+=4;}
                default->throw bad();
            }
        }
        throw bad();
    }
    @SuppressWarnings("unchecked") public static Map<String,Object> object(Object o){if(!(o instanceof Map<?,?>))throw new IllegalArgumentException("Expected object");return (Map<String,Object>)o;}
    @SuppressWarnings("unchecked") public static List<Object> array(Object o){if(!(o instanceof List<?>))throw new IllegalArgumentException("Expected array");return (List<Object>)o;}
}
