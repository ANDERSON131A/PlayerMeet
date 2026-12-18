package one.ancraft.bridge.paper;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;
import one.ancraft.bridge.core.Json;
import static one.ancraft.bridge.paper.Wire.*;

/** Single shard, uncompressed Discord Gateway v10. No platform calls on socket threads. */
final class Gateway implements GatewayLink {
    private final URI initialGateway;private final LongUnaryOperator retryDelayMs;
    private final String token;private final BiConsumer<String,Map<String,Object>> events;private final Consumer<String> status;
    private final ScheduledExecutorService loop=Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"ancraft-gateway");t.setDaemon(true);return t;});
    private final HttpClient client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private WebSocket socket;private ScheduledFuture<?> heartbeat;private boolean closed,ack=true,connecting;private int attempt;private long generation;
    private String session="",resumeUrl="";private Long sequence;
    Gateway(String token,BiConsumer<String,Map<String,Object>> events,Consumer<String> status){
        this(token,events,status,URI.create("wss://gateway.discord.gg/"),seconds->seconds*1000);
    }
    Gateway(String token,BiConsumer<String,Map<String,Object>> events,Consumer<String> status,URI gateway,LongUnaryOperator retryDelayMs){
        this.token=token;this.events=events;this.status=status;initialGateway=gateway;this.retryDelayMs=retryDelayMs;
    }
    public void start(){loop.execute(this::connect);}
    private void connect(){
        if(closed||connecting)return;
        connecting=true;long g=++generation;
        String base=initialGateway.toString();
        if(!resumeUrl.isBlank())try{
            URI candidate=URI.create(resumeUrl);String host=candidate.getHost();
            boolean discordHost="wss".equals(candidate.getScheme())&&host!=null&&(host.equals("gateway.discord.gg")||host.endsWith(".discord.gg"));
            boolean sameFixtureHost=initialGateway.getScheme().equals("ws")&&candidate.getScheme().equals("ws")&&Objects.equals(initialGateway.getHost(),host)&&initialGateway.getPort()==candidate.getPort();
            if((discordHost||sameFixtureHost)&&candidate.getUserInfo()==null)base=resumeUrl;
        }catch(IllegalArgumentException ignored){}
        String url=base+(base.contains("?")?"&":"?")+"v=10&encoding=json";
        client.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(10)).buildAsync(URI.create(url),new Socket(g)).whenComplete((ws,error)->{
            if(error!=null)submit(()->{if(g==generation){connecting=false;reconnect("connect failed",true);}});
        });
    }
    private void submit(Runnable r){try{loop.execute(r);}catch(RejectedExecutionException ignored){}}
    private final class Socket implements WebSocket.Listener{
        final long g;final StringBuilder text=new StringBuilder();Socket(long g){this.g=g;}
        public void onOpen(WebSocket ws){submit(()->{if(closed||g!=generation){ws.abort();return;}socket=ws;connecting=false;ws.request(1);});}
        public CompletionStage<?> onText(WebSocket ws,CharSequence data,boolean last){
            text.append(data);if(text.length()>4_000_000){ws.abort();submit(()->reconnect("oversize frame",true));return null;}
            if(last){String frame=text.toString();text.setLength(0);submit(()->{
                if(g==generation&&!closed)try{receive(obj(Json.parse(frame)));if(g==generation&&!closed)ws.request(1);}catch(RuntimeException e){reconnect("bad gateway frame",true);}
            });}else ws.request(1);
            return null;
        }
        public CompletionStage<?> onClose(WebSocket ws,int code,String reason){
            submit(()->{if(g!=generation||closed)return;if(Set.of(4004,4010,4011,4012,4013,4014).contains(code)){status.accept("fatal gateway close "+code+"; verify token/intents");closed=true;stopSocket();return;}reconnect("gateway closed "+code,!Set.of(4007,4009).contains(code));});return null;
        }
        public void onError(WebSocket ws,Throwable error){submit(()->{if(g==generation&&!closed)reconnect("gateway error",true);});}
    }
    private void send(int op,Object data){
        if(socket!=null){long g=generation;socket.sendText(json(map("op",op,"d",data)),true).exceptionally(e->{submit(()->{if(g==generation)reconnect("gateway send failed",true);});return null;});}
    }
    private void receive(Map<String,Object> p){
        int op=(int)lng(p,"op");var d=obj(p.get("d"));
        if(p.get("s") instanceof Number n)sequence=n.longValue();
        switch(op){
            case 10->{
                long interval=lng(d,"heartbeat_interval");if(interval<1000)throw new IllegalArgumentException("heartbeat");
                ack=true;if(heartbeat!=null)heartbeat.cancel(false);
                heartbeat=loop.scheduleAtFixedRate(()->{if(!ack){reconnect("heartbeat ACK missed",true);return;}ack=false;send(1,sequence);},ThreadLocalRandom.current().nextLong(interval),interval,TimeUnit.MILLISECONDS);
                if(!session.isBlank()&&sequence!=null)send(6,map("token",token,"session_id",session,"seq",sequence));
                else send(2,map("token",token,"intents",1|512|32768,"properties",map("os","java","browser","ancraft","device","ancraft")));
            }
            case 11->ack=true;
            case 1->send(1,sequence);
            case 7->reconnect("gateway requested reconnect",true);
            case 9->reconnect("invalid gateway session",Boolean.TRUE.equals(p.get("d")));
            case 0->{
                String event=str(p,"t");
                if(event.equals("READY")){session=str(d,"session_id");resumeUrl=str(d,"resume_gateway_url");attempt=0;status.accept("ready");}
                if(event.equals("RESUMED")){attempt=0;status.accept("resumed");}
                events.accept(event,d);
            }
            default->{}
        }
    }
    private void stopSocket(){if(heartbeat!=null)heartbeat.cancel(false);heartbeat=null;if(socket!=null){socket.abort();socket=null;}connecting=false;}
    private void reconnect(String reason,boolean resume){
        if(closed)return;generation++;stopSocket();if(!resume){session="";resumeUrl="";sequence=null;}
        status.accept("offline: "+reason);long delay=Math.min(60,5L<<Math.min(attempt++,3));loop.schedule(this::connect,retryDelayMs.applyAsLong(delay),TimeUnit.MILLISECONDS);
    }
    @Override public void close(){submit(()->{closed=true;generation++;stopSocket();});loop.shutdown();}
}
