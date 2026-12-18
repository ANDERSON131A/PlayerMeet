package one.ancraft.bridge.paper;

import java.text.Normalizer;
import java.util.*;

/** A bounded directory of observed guild chat identities, not a full guild member list. */
final class MentionDirectory {
    private static final int MAX=4096;
    record Entry(String id,String name,String alias,String username){}
    record Resolution(String id,String error){}
    private final Map<String,Entry> users=new LinkedHashMap<>(16,.75f,true);
    static String alias(String name){
        String n=Normalizer.normalize(name,Normalizer.Form.NFKC).strip().replaceAll("\\s+","_").replaceAll("[\\p{Cntrl}\\p{Cf}/@<>]","");
        return n.length()>64?n.substring(0,64):n;
    }
    private static String fold(String name){return alias(name).toLowerCase(Locale.ROOT);}
    synchronized void observe(String id,String label,String username){
        if(!Wire.id(id))return;String name=alias(label),user=alias(username);
        users.put(id,new Entry(id,name,fold(name),fold(user)));while(users.size()>MAX)users.remove(users.keySet().iterator().next());
    }
    synchronized Resolution resolve(String input){
        if(Wire.id(input))return users.containsKey(input)?new Resolution(input,""):new Resolution("","Unknown Discord user; wait until they speak or link.");
        String key=fold(input);
        List<Entry> candidates=users.values().stream().filter(e->!key.isBlank()&&(e.alias.equals(key)||e.username.equals(key))).limit(2).toList();
        return candidates.size()==1?new Resolution(candidates.getFirst().id,""):new Resolution("",candidates.isEmpty()?"Unknown Discord name.":"Ambiguous Discord name; use their Discord ID.");
    }
    synchronized List<String> complete(String prefix){
        String p=fold(prefix);var entries=new ArrayList<>(users.values());var out=new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        Map<String,Integer> count=new HashMap<>();for(Entry e:entries){count.merge(e.alias,1,Integer::sum);if(!e.username.equals(e.alias))count.merge(e.username,1,Integer::sum);}
        for(Entry e:entries){
            if(e.alias.startsWith(p)&&!e.name.isBlank()&&count.getOrDefault(e.alias,0)==1)out.add(e.name);
            if(e.id.startsWith(p)||e.alias.startsWith(p)||e.username.startsWith(p))out.add(e.id);
            if(out.size()>=100)break;
        }
        return out.stream().limit(30).toList();
    }
}
