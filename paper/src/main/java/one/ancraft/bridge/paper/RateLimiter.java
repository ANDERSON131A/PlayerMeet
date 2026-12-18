package one.ancraft.bridge.paper;

import java.net.URI;
import java.net.http.HttpHeaders;
import java.util.*;
import java.util.function.LongSupplier;

/** Non-blocking, bounded cooldown cache. Never retains webhook/interaction tokens. */
final class RateLimiter {
    private record Route(String key,String major){}
    private static final int MAX=4096;
    private final LongSupplier clock;
    private final Map<String,String> buckets=lru();
    private final Map<String,Long> deadlines=lru();
    private long global,requests,suppressed,limited;
    RateLimiter(LongSupplier clock){this.clock=clock;}
    private static <V> Map<String,V> lru(){return new LinkedHashMap<>(16,.75f,true){
        @Override protected boolean removeEldestEntry(Map.Entry<String,V> e){return size()>MAX;}
    };}
    private static Route route(String method,URI uri){
        String[] parts=uri.getPath().split("/");
        String major="";
        for(int i=1;i<parts.length;i++){
            if(Set.of("channels","guilds","webhooks").contains(parts[i])&&i+1<parts.length&&parts[i+1].matches("[0-9]+")){
                major=parts[i]+":"+parts[i+1];
                if(parts[i].equals("webhooks")&&i+2<parts.length)parts[i+2]=":token";
            }
            if(parts[i].equals("interactions")&&i+2<parts.length)parts[i+2]=":token";
            if(parts[i].matches("[0-9]+"))parts[i]=":id";
        }
        return new Route(method+" "+String.join("/",parts)+" "+major,major);
    }
    synchronized long before(String method,URI uri,boolean auth){
        Route r=route(method,uri);long now=clock.getAsLong();
        long until=Math.max(deadlines.getOrDefault(r.key,0L),deadlines.getOrDefault(buckets.getOrDefault(r.key,""),0L));
        if(auth)until=Math.max(until,global);
        if(until>now){suppressed++;return until-now;}
        requests++;return 0;
    }
    private static double number(Object v){try{double n=Double.parseDouble(String.valueOf(v));return Double.isFinite(n)&&n>=0?n:0;}catch(NumberFormatException e){return 0;}}
    synchronized void after(String method,URI uri,boolean auth,int code,HttpHeaders headers,Map<String,Object> body){
        Route r=route(method,uri);long now=clock.getAsLong();
        String bucket=headers.firstValue("X-RateLimit-Bucket").orElse("");
        if(!bucket.isBlank()&&bucket.length()<=128)buckets.put(r.key,"bucket:"+bucket+" "+r.major);
        String key=buckets.getOrDefault(r.key,r.key);
        double seconds=number(headers.firstValue("X-RateLimit-Reset-After").orElse("0"));
        if(code==429){
            limited++;seconds=Math.max(seconds,Math.max(number(body.get("retry_after")),number(headers.firstValue("Retry-After").orElse("0"))));
            if(seconds==0)seconds=1;
        }
        if(code==429||headers.firstValue("X-RateLimit-Remaining").orElse("").equals("0")){
            long until=now+Math.max(1,Math.min(600000,(long)Math.ceil(seconds*1000)));
            deadlines.merge(key,until,Math::max);
            if(auth&&code==429&&(Boolean.TRUE.equals(body.get("global"))||headers.firstValue("X-RateLimit-Global").orElse("").equalsIgnoreCase("true")))global=Math.max(global,until);
        }
    }
    synchronized String metrics(){return "requests="+requests+", local429="+suppressed+", remote429="+limited+", routes="+buckets.size()+", cooldowns="+deadlines.size();}
}
