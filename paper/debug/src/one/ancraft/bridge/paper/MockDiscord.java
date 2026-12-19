package one.ancraft.bridge.paper;
import com.sun.net.httpserver.*;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import static one.ancraft.bridge.paper.Wire.*;

final class MockDiscord implements AutoCloseable {
    static final String BOT="111111111111111111",GUILD="222222222222222222",CHAT="333333333333333333",USER="444444444444444444",EVENTS="666666666666666666",ALERTS="777777777777777777",RANK="888888888888888888",OTHER="999999999999999999",WEBHOOK="121212121212121212";
    private final HttpServer server;
    private final AtomicLong ids=new AtomicLong(100000000000000000L);
    private final Map<String,List<Map<String,Object>>> channels=new HashMap<>();
    private final Map<String,String> replies=new HashMap<>();
    private final List<String> operations=new ArrayList<>();
    private final Map<String,String> nonces=new HashMap<>();
    private final Map<String,Map<String,Object>> commands=new LinkedHashMap<>();
    boolean hookExists,hookDenied,multi,onlyApplication;int hookCreates;
    private boolean rateLimit,denyNext,historyDenied,failAfterCreate,failDelete;
    MockDiscord()throws IOException{
        server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/api/v10/",this::handle);server.start();
    }
    URI base(){return URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/api/v10/");}
    String next(){return Long.toString(ids.incrementAndGet());}
    private List<Map<String,Object>> list(String channel){return channels.computeIfAbsent(channel,k->new ArrayList<>());}
    synchronized List<Map<String,Object>> snapshot(String channel){return list(channel).stream().map(Map::copyOf).toList();}
    synchronized List<String> trace(){return List.copyOf(operations);}
    synchronized Set<String> commandNames(){return Set.copyOf(commands.keySet());}
    synchronized void staleLink(){commands.put("link",map("id",next(),"name","link","type",1,"description","PlayerMeet: link Minecraft account","options",List.of(map("name","code","description","8 digits","type",4,"required",true))));}
    synchronized boolean stringCode(){var opt=obj(arr(commands.get("link").get("options")).getFirst());return lng(opt,"type")==3&&bool(opt,"required");}
    synchronized void foreignCommand(String name){commands.put(name,map("id",next(),"name",name,"description","Foreign application command","type",1));}
    synchronized String reply(String token){return replies.get(token);}
    synchronized void rateLimit(){rateLimit=true;}
    synchronized void denyNext(){denyNext=true;}
    synchronized void failAfterCreate(){failAfterCreate=true;}
    synchronized void failDelete(){failDelete=true;}
    synchronized void historyDenied(boolean value){historyDenied=value;}
    static Map<String,Object> user(String id,String name){return map("id",id,"username",name,"global_name",name,"avatar","abc123","bot",false);}
    synchronized Map<String,Object> human(String text,boolean attachment){
        Map<String,Object> m=map("id",next(),"channel_id",CHAT,"guild_id",GUILD,"author",user(USER,"小明"),"member",map("nick","小明"),"content",text,"mentions",List.of(),"attachments",attachment?List.of(map("filename","house.png","url","https://cdn.discordapp.com/attachments/123/456/house.png?sig=fixture")):List.of());
        list(CHAT).add(m);return Map.copyOf(m);
    }
    synchronized void externalDelete(String channel,String id){list(channel).removeIf(m->str(m,"id").equals(id));}
    private synchronized void handle(HttpExchange e)throws IOException{
        try{
            String path=e.getRequestURI().getPath().substring("/api/v10/".length()),method=e.getRequestMethod();
            String raw=new String(e.getRequestBody().readAllBytes(),StandardCharsets.UTF_8);
            Map<String,Object> body=raw.isBlank()?Map.of():obj(one.ancraft.bridge.core.Json.parse(raw));
            boolean interaction=path.startsWith("interactions/")||path.startsWith("webhooks/");
            if(!interaction&&!"Bot fixture-token".equals(e.getRequestHeaders().getFirst("Authorization"))){response(e,401,map("message","bad fixture token"));return;}
            operations.add(method+" "+path.replaceAll("interactions/[0-9]+/[^/]+","interactions/[id]/[token]").replaceAll("webhooks/[0-9]+/[^/]+","webhooks/[id]/[token]"));
            if(path.equals("users/@me/guilds")){response(e,200,multi?List.of(map("id",GUILD),map("id",OTHER)):List.of(map("id",GUILD)));return;}
            if(path.equals("guilds/"+GUILD+"/channels")){response(e,200,List.of(map("id",CHAT,"type",0,"name","playermeet")));return;}
            if(path.equals("channels/"+CHAT+"/webhooks")){
                if(hookDenied){response(e,403,map("message","no permission"));return;}
                var mine=map("id",WEBHOOK,"name","PlayerMeet","type",1,"channel_id",CHAT,"token","fixture-webhook","user",map("id",BOT));
                if(onlyApplication){mine.remove("user");mine.put("application_id",BOT);}
                var foreign=map("id",OTHER,"name","PlayerMeet","type",1,"channel_id",CHAT,"token","foreign","user",map("id",OTHER));
                if(method.equals("GET")){response(e,200,hookExists?List.of(foreign,mine):List.of(foreign));return;}
                if(method.equals("POST")){hookCreates++;hookExists=true;response(e,200,mine);return;}
            }
            if(path.equals("users/@me")){response(e,200,map("id",BOT));return;}
            if(path.endsWith("/commands")){
                if(method.equals("GET")){response(e,200,List.copyOf(commands.values()));return;}
                if(method.equals("POST")){String name=str(body,"name");var m=new LinkedHashMap<>(body);var old=commands.get(name);m.put("id",old==null?next():str(old,"id"));commands.put(name,m);response(e,200,m);return;}
            }
            if(path.contains("/commands/")&&method.equals("DELETE")){String id=path.substring(path.lastIndexOf('/')+1);commands.values().removeIf(m->str(m,"id").equals(id));response(e,204,null);return;}
            if(path.startsWith("guilds/")&&path.contains("/members/")){String id=path.substring(path.lastIndexOf('/')+1);response(e,200,map("user",user(id,"小明"),"nick","小明","avatar","guildAvatar"));return;}
            if(path.startsWith("interactions/")&&path.endsWith("/callback")){response(e,204,null);return;}
            if(path.startsWith("webhooks/")&&path.endsWith("/messages/@original")){
                String token=path.split("/")[2];replies.put(token,str(body,"content"));response(e,200,map("id",next()));return;
            }
            if(path.startsWith("webhooks/"+WEBHOOK+"/fixture-webhook")){
                if(!hookExists&&hookCreates>0){response(e,404,map("code",10015));return;}
                if(!path.contains("/messages/")&&method.equals("GET")){response(e,200,map("id",WEBHOOK,"channel_id",CHAT));return;}
                if(!path.contains("/messages/")&&method.equals("POST")){
                    var m=map("id",next(),"channel_id",CHAT,"guild_id",GUILD,"webhook_id",WEBHOOK,
                        "author",map("id",WEBHOOK,"username",str(body,"username"),"avatar_url",str(body,"avatar_url"),"bot",true),
                        "content",str(body,"content"),"allowed_mentions",body.getOrDefault("allowed_mentions",Map.of()));
                    list(CHAT).add(m);response(e,200,m);return;
                }
                if(path.contains("/messages/")){
                    String id=path.substring(path.lastIndexOf('/')+1);var message=list(CHAT).stream().filter(x->str(x,"id").equals(id)&&str(x,"webhook_id").equals(WEBHOOK)).findFirst();
                    if(message.isEmpty()){response(e,404,map("message","missing"));return;}
                    if(method.equals("PATCH")){message.get().put("content",str(body,"content"));response(e,200,message.get());return;}
                    if(method.equals("DELETE")){list(CHAT).remove(message.get());response(e,204,null);return;}
                }
            }
            String[] parts=path.split("/");
            if(parts.length==2&&parts[0].equals("channels")&&method.equals("GET")){response(e,200,map("id",parts[1],"guild_id",GUILD,"type",0));return;}
            if(parts.length>=3&&parts[0].equals("channels")&&parts[2].equals("messages")){
                String channel=parts[1];List<Map<String,Object>> messages=list(channel);
                if(parts.length==3&&method.equals("GET")){
                    String query=e.getRequestURI().getRawQuery();int limit=1;String before=null;
                    if(query!=null)for(String arg:query.split("&")){if(arg.startsWith("limit="))limit=Integer.parseInt(arg.substring(6));if(arg.startsWith("before="))before=arg.substring(7);}
                    if(historyDenied&&limit>1){response(e,403,map("message","history disabled"));return;}
                    List<Map<String,Object>> page=new ArrayList<>();
                    for(int i=messages.size()-1;i>=0&&page.size()<limit;i--){var m=messages.get(i);if(before!=null&&HistoryRecovery.compare(str(m,"id"),before)>=0)continue;var copy=new LinkedHashMap<>(m);copy.remove("guild_id");page.add(copy);}
                    response(e,200,page);return;
                }
                if(parts.length==3&&method.equals("POST")){
                    if(rateLimit){rateLimit=false;response(e,429,map("retry_after",0.01));return;}
                    if(denyNext){denyNext=false;response(e,403,map("message","fixture denied"));return;}
                    String nonce=str(body,"nonce");if(!nonce.isBlank()&&nonces.containsKey(nonce)){String existing=nonces.get(nonce);var m=messages.stream().filter(x->str(x,"id").equals(existing)).findFirst();if(m.isPresent()){response(e,200,m.get());return;}}
                    var m=map("id",next(),"channel_id",channel,"guild_id",GUILD,"author",map("id",BOT,"username","PlayerMeet","bot",true),"content",str(body,"content"),"nonce",nonce,"allowed_mentions",body.getOrDefault("allowed_mentions",Map.of()));
                    if(body.containsKey("embeds"))m.put("embeds",body.get("embeds"));
                    messages.add(m);if(!nonce.isBlank())nonces.put(nonce,str(m,"id"));
                    if(failAfterCreate){failAfterCreate=false;response(e,503,map("message","lost acknowledgement"));return;}
                    response(e,200,m);return;
                }
                if(parts.length==4){
                    Map<String,Object> m=messages.stream().filter(x->str(x,"id").equals(parts[3])).findFirst().orElse(null);
                    if(m==null){response(e,404,map("message","missing"));return;}
                    if(method.equals("GET")){response(e,200,m);return;}
                    if(!str(obj(m.get("author")),"id").equals(BOT)){response(e,403,map("message","foreign owner"));return;}
                    if(method.equals("PATCH")){
                        for(String key:List.of("content","embeds"))if(body.containsKey(key))m.put(key,body.get(key));
                        response(e,200,m);return;
                    }
                    if(method.equals("DELETE")){
                        if(failDelete){failDelete=false;response(e,503,map("message","temporarily unavailable"));return;}
                        messages.remove(m);response(e,204,null);return;
                    }
                }
            }
            response(e,404,map("message","unknown fixture route"));
        }catch(RuntimeException ex){response(e,500,map("message","fixture exception"));}
    }
    private static void response(HttpExchange e,int code,Object data)throws IOException{
        byte[] out=data==null?new byte[0]:json(data).getBytes(StandardCharsets.UTF_8);
        e.sendResponseHeaders(code,code==204?-1:out.length);if(out.length>0)e.getResponseBody().write(out);e.close();
    }
    @Override public void close(){server.stop(0);}
}
