package one.ancraft.bridge.core;
import java.util.*;
import java.util.regex.*;
import static one.ancraft.bridge.core.Model.*;
/** Single-pass literal formatting. User values never become template syntax or actions. */
public final class Template {
    private static final Pattern TOKEN=Pattern.compile("\\{([^{}]+)\\}");
    private static final Set<String> KEYS=Set.of("message","actor","event","source");
    private Template(){}
    public static void validate(String text){
        Objects.requireNonNull(text);if(text.length()>512)throw new IllegalArgumentException("Template too long");
        Matcher m=TOKEN.matcher(text);int count=0,from=0;
        while(m.find()){
            if(text.substring(from,m.start()).matches("(?s).*[{}].*")||!KEYS.contains(m.group(1)))throw new IllegalArgumentException("Invalid template placeholder");
            if(m.group(1).equals("message"))count++;
            from=m.end();
        }
        if(count!=1||text.substring(from).matches("(?s).*[{}].*"))throw new IllegalArgumentException("Template must contain exactly one {message}");
    }
    public static List<Part> render(String text,List<Part> message,String actor,String event,String source){
        var result=new ArrayList<Part>();Matcher m=TOKEN.matcher(text);int from=0;
        while(m.find()){
            if(from<m.start())result.add(Part.text(text.substring(from,m.start())));
            switch(m.group(1)){
                case "message"->result.addAll(message);
                case "actor"->result.add(Part.text(actor));
                case "event"->result.add(Part.text(event));
                case "source"->result.add(Part.text(source));
                default->throw new IllegalArgumentException("Invalid template");
            }from=m.end();
        }
        if(from<text.length())result.add(Part.text(text.substring(from)));
        return List.copyOf(result);
    }
}
