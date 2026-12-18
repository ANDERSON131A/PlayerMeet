package one.ancraft.bridge.paper;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import java.io.IOException;
import one.ancraft.bridge.core.Json;
import static one.ancraft.bridge.paper.Wire.*;

final class DiscordRest {
    record Reply(int code,Object body){Map<String,Object> object(){return obj(body);}}
    private final HttpClient client;
    private final String token;
    private final URI base;
    private final java.util.concurrent.atomic.AtomicLong globalUntil=new java.util.concurrent.atomic.AtomicLong();
    private final java.util.function.UnaryOperator<URI> route;
    DiscordRest(String token){this(token,URI.create("https://discord.com/api/v10/"));}
    DiscordRest(String token,URI base){this(token,base,java.util.function.UnaryOperator.identity());}
    DiscordRest(String token,URI base,java.util.function.UnaryOperator<URI> route){this.token=token;this.base=base;this.route=route;client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();}
    Reply request(String method,String path,Object body,boolean authenticated)throws IOException,InterruptedException{
        long now=System.currentTimeMillis(),until=globalUntil.get();
        if(authenticated&&until>now)return new Reply(429,map("retry_after",(until-now)/1000.0,"global",true));
        URI uri=path.startsWith("https://")?URI.create(path):base.resolve(path);
        if(authenticated&&!uri.getHost().equals(base.getHost()))throw new IllegalArgumentException("Refusing external credential destination");
        var builder=HttpRequest.newBuilder(route.apply(uri)).timeout(Duration.ofSeconds(10)).header("User-Agent","DiscordBot (https://ancraft.one, 0.3.0)");
        if(authenticated)builder.header("Authorization","Bot "+token);
        if(body!=null)builder.header("Content-Type","application/json");
        var resp=client.send(builder.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(json(body))).build(),HttpResponse.BodyHandlers.ofString());
        Object decoded=null;if(!resp.body().isBlank())try{decoded=Json.parse(resp.body());}catch(IllegalArgumentException ignored){}
        if(authenticated&&resp.statusCode()==429&&bool(obj(decoded),"global")){Object value=obj(decoded).get("retry_after");long delay=value instanceof Number n?Math.max(1000,Math.min(600000,(long)Math.ceil(n.doubleValue()*1000))):1000;globalUntil.accumulateAndGet(System.currentTimeMillis()+delay,Math::max);}
        return new Reply(resp.statusCode(),decoded);
    }
    Reply get(String path)throws IOException,InterruptedException{return request("GET",path,null,true);}
}
