package one.ancraft.bridge.paper;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import one.ancraft.bridge.core.Json;
import static one.ancraft.bridge.paper.Wire.*;

/** Actual JDK WebSocket client against a minimal RFC6455 loopback server. */
public final class GatewayWireTest {
    static void require(boolean b,String message){if(!b)throw new AssertionError(message);}
    static final class Peer implements AutoCloseable{
        final Socket socket;final InputStream in;final OutputStream out;
        Peer(Socket s)throws Exception{
            socket=s;s.setSoTimeout(8000);in=s.getInputStream();out=s.getOutputStream();
            var header=new ByteArrayOutputStream();int c;
            while((c=in.read())!=-1){header.write(c);String h=header.toString(StandardCharsets.US_ASCII);if(h.endsWith("\r\n\r\n"))break;if(header.size()>16384)throw new IOException("header too big");}
            String key=Arrays.stream(header.toString(StandardCharsets.US_ASCII).split("\r\n")).filter(l->l.toLowerCase(Locale.ROOT).startsWith("sec-websocket-key:")).findFirst().orElseThrow().split(":",2)[1].strip();
            String digest=Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest((key+"258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes(StandardCharsets.US_ASCII)));
            out.write(("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: "+digest+"\r\n\r\n").getBytes(StandardCharsets.US_ASCII));out.flush();
        }
        void frame(int opcode,byte[] data)throws IOException{
            out.write(0x80|opcode);if(data.length<126)out.write(data.length);else{out.write(126);out.write(data.length>>8);out.write(data.length&255);}out.write(data);out.flush();
        }
        void send(Object data)throws IOException{frame(1,json(data).getBytes(StandardCharsets.UTF_8));}
        Map<String,Object> receive()throws IOException{
            int first=in.read(),second=in.read();if(first<0||second<0)throw new EOFException();
            int opcode=first&15,n=second&127;if(n==126)n=(in.read()<<8)|in.read();if(n==127)throw new IOException("large frame");byte[] mask=(second&128)!=0?in.readNBytes(4):null;byte[] content=in.readNBytes(n);if(content.length!=n)throw new EOFException();
            if(mask!=null)for(int i=0;i<content.length;i++)content[i]^=mask[i%4];
            if(opcode==8)throw new EOFException("close");if(opcode==9){frame(10,content);return receive();}return obj(Json.parse(new String(content,StandardCharsets.UTF_8)));
        }
        Map<String,Object> expect(int op)throws IOException{
            for(int i=0;i<20;i++){var m=receive();int actual=(int)lng(m,"op");if(actual==op)return m;if(actual==1)send(map("op",11,"d",null));else throw new IOException("unexpected opcode "+actual);}
            throw new IOException("missing opcode "+op);
        }
        public void close()throws IOException{socket.close();}
    }
    public static void main(String[] args)throws Exception{
        try(var server=new ServerSocket(0,10,InetAddress.getLoopbackAddress())){
            server.setSoTimeout(10000);
            URI uri=URI.create("ws://127.0.0.1:"+server.getLocalPort()+"/");
            List<String> events=new CopyOnWriteArrayList<>(),statuses=new CopyOnWriteArrayList<>();
            var pool=Executors.newSingleThreadExecutor();
            Future<?> serverTask=pool.submit(()->{try{
                try(Peer p=new Peer(server.accept())){
                    p.send(map("op",10,"d",map("heartbeat_interval",1000)));var identify=obj(p.expect(2).get("d"));
                    require(str(identify,"token").equals("fixture-token"),"identify token");require(lng(identify,"intents")==33281,"gateway intents");
                    System.out.println("PASS G01 actual WebSocket handshake + HELLO + IDENTIFY");
                    p.send(map("op",0,"t","READY","s",100,"d",map("session_id","fixture-session","resume_gateway_url",uri.toString())));
                    p.send(map("op",0,"t","MESSAGE_CREATE","s",101,"d",map("id","fixture-message")));
                    var heart=p.expect(1);require(heart.containsKey("d"),"heartbeat payload");p.send(map("op",11,"d",null));
                    System.out.println("PASS G02 heartbeat and ACK over WebSocket");
                    p.send(map("op",7,"d",null));
                }
                try(Peer p=new Peer(server.accept())){
                    p.send(map("op",10,"d",map("heartbeat_interval",1000)));var resume=obj(p.expect(6).get("d"));
                    require(str(resume,"session_id").equals("fixture-session")&&lng(resume,"seq")==101,"resume session and sequence");System.out.println("PASS G03 reconnect + RESUME");
                    p.send(map("op",0,"t","RESUMED","s",102,"d",map()));p.send(map("op",0,"t","MESSAGE_CREATE","s",103,"d",map("id","fixture-after-resume")));
                    p.expect(1);p.send(map("op",11,"d",null));
                    // Explicit fatal close (4014) should not reconnect.
                    p.frame(8,new byte[]{(byte)(4014>>8),(byte)4014});
                }
            }catch(Exception e){throw new CompletionException(e);}});
            try(Gateway g=new Gateway("fixture-token",(event,body)->events.add(event),statuses::add,uri,secs->50)){
                g.start();serverTask.get(25,TimeUnit.SECONDS);
                long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);
                while(statuses.stream().noneMatch(s->s.startsWith("fatal gateway close"))&&System.nanoTime()<deadline)Thread.sleep(10);
                require(events.equals(List.of("READY","MESSAGE_CREATE","RESUMED","MESSAGE_CREATE")),"dispatch order "+events);
                require(statuses.stream().anyMatch(s->s.equals("ready"))&&statuses.stream().anyMatch(s->s.equals("resumed")),"status transitions "+statuses);
                require(statuses.stream().anyMatch(s->s.startsWith("fatal gateway close 4014")),"fatal status "+statuses);
                System.out.println("PASS G04 ordered dispatch, resumed state and fatal close");
                System.out.println("RESULT: 4 Gateway wire tests passed");
            }finally{pool.shutdownNow();}
        }
    }
}
