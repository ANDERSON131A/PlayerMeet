package one.ancraft.bridge.core;
import java.util.*;
import static one.ancraft.bridge.core.Model.*;
import static one.ancraft.bridge.core.Ports.*;

public final class Identity {
    private final State state;
    private final Authorization authorization;
    private final Clock clock;
    Identity(State state,Authorization authorization,Clock clock){this.state=state;this.authorization=authorization;this.clock=clock;}
    public record Presentation(String label,String avatar){}
    public synchronized Optional<Profile> knownProfile(String actor){return Optional.ofNullable(state.profiles.get(actor));}
    public synchronized void profile(Profile p){state.profiles.put(p.actor(),p);while(state.profiles.size()>16384)state.profiles.remove(state.profiles.keySet().iterator().next());}
    /** Caller must prove control of both accounts before passing verified=true. */
    public synchronized boolean link(String origin,String linked,boolean verified){
        if(!verified||origin.isBlank()||linked.isBlank()||origin.equals(linked)||!authorization.allow(origin,"link",linked))return false;
        if(state.links.containsKey(linked)||state.links.containsValue(origin))return false;
        String existing=state.links.get(origin);
        if(existing!=null&&!existing.equals(linked))return false;
        if(state.links.entrySet().stream().anyMatch(e->e.getValue().equals(linked)&&!e.getKey().equals(origin)))return false;
        state.links.put(origin,linked);return true;
    }
    public synchronized boolean unlink(String origin){
        if(!authorization.allow(origin,"unlink",origin))return false;
        return state.links.remove(origin)!=null;
    }
    public synchronized String canonical(String actor){return state.links.entrySet().stream().filter(e->e.getValue().equals(actor)).map(Map.Entry::getKey).findFirst().orElse(actor);}
    public synchronized Presentation resolve(String actor,List<String> names,List<String> avatars){
        var origin=state.profiles.getOrDefault(actor,new Profile(actor,actor.isBlank()?"System":actor,"","",""));
        var linked=state.profiles.get(state.links.get(actor));
        return new Presentation(choose(names,origin,linked,origin.label()),choose(avatars,origin,linked,origin.avatar()));
    }
    private static String choose(List<String> order,Profile origin,Profile linked,String fallback){
        for(String key: order){
            String[] split=key.split("\\.",2);if(split.length!=2)continue;
            Profile p=split[0].equals("linked")?linked:split[0].equals("origin")?origin:null;
            if(p==null)continue;
            String val=switch(split[1]){case "label"->p.label();case "avatar"->p.avatar();case "realmLabel"->p.realmLabel();case "realmAvatar"->p.realmAvatar();default->"";};
            if(!val.isBlank())return val;
        }
        return fallback;
    }
    public synchronized Optional<Part> mention(String actor,String target,long expiresAt,boolean quickPing){
        if(clock.now()>=expiresAt||target.isBlank()||target.startsWith("broadcast:")||!authorization.allow(actor,"mention",target))return Optional.empty();
        if(quickPing){
            if(!authorization.allow(actor,"ping",target)||clock.now()-state.lastPing.getOrDefault(actor,Long.MIN_VALUE/2)<5000)return Optional.empty();
            state.lastPing.put(actor,clock.now());while(state.lastPing.size()>16384)state.lastPing.remove(state.lastPing.keySet().iterator().next());
        }
        String name=state.profiles.getOrDefault(target,new Profile(target,target,"","","")).label();
        return Optional.of(new Part(Kind.MENTION,"@"+name,target));
    }
}
