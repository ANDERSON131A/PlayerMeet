package one.ancraft.bridge.paper;

import java.io.*;
import java.math.BigInteger;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.*;
import static one.ancraft.bridge.paper.Wire.*;

/** Bounded reverse pagination. A cursor advances only after the complete range was accepted. */
final class HistoryRecovery {
    static final int PAGE=100, MAX=500;
    static final class Failure extends IOException {private static final long serialVersionUID=1L;Failure(String reason){super(reason);}}
    record Batch(String cursor,List<Map<String,Object>> messages){}
    private final DiscordRest rest;
    private final String guild,channel;
    private final Path file;
    HistoryRecovery(DiscordRest rest,String guild,String channel,Path file){this.rest=rest;this.guild=guild;this.channel=channel;this.file=file;}
    static int compare(String a,String b){return new BigInteger(a).compareTo(new BigInteger(b));}
    private static boolean cursorValid(String value){return value.equals("0")||id(value);}
    String load()throws IOException{
        if(Files.notExists(file))return null;
        if(Files.size(file)>256)throw new IOException("Invalid history cursor size");
        String[] fields=Files.readString(file).strip().split("\\|",-1);
        if(fields.length!=5||!fields[0].equals("v1")||!fields[1].equals(guild)||!fields[2].equals(channel)||!cursorValid(fields[3])||!checksum(String.join("|",Arrays.copyOf(fields,4))).equals(fields[4]))throw new IOException("Invalid or wrong-scope history cursor");
        return fields[3];
    }
    private static String checksum(String data){
        try{return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(data.getBytes(java.nio.charset.StandardCharsets.UTF_8)));}
        catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    void save(String cursor)throws IOException{
        if(!cursorValid(cursor))throw new IOException("Invalid history cursor");
        Path parent=file.toAbsolutePath().getParent(),tmp=Files.createTempFile(parent,".history-",".tmp");
        try{
            String data="v1|"+guild+"|"+channel+"|"+cursor;Files.writeString(tmp,data+"|"+checksum(data)+"\n");
            try(var ch=FileChannel.open(tmp,StandardOpenOption.WRITE)){ch.force(true);}
            Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            try(var ch=FileChannel.open(parent,StandardOpenOption.READ)){ch.force(true);}catch(IOException|UnsupportedOperationException ignored){}
        }finally{Files.deleteIfExists(tmp);}
    }
    Batch fetch(String cursor)throws IOException,InterruptedException{
        // REST message objects lack guild_id, so verify the configured channel first.
        var metadata=rest.get("channels/"+channel);
        if(metadata.code()!=200||!str(metadata.object(),"id").equals(channel)||!str(metadata.object(),"guild_id").equals(guild))throw new Failure("History channel unavailable or wrong guild");
        var messages=new ArrayList<Map<String,Object>>();
        String before=null,high=null;
        Set<String> seen=new HashSet<>();
        for(int page=0;page<=MAX/PAGE;page++){
            var reply=rest.get("channels/"+channel+"/messages?limit="+(cursor==null?1:PAGE)+(before==null?"":"&before="+before));
            if(reply.code()!=200||!(reply.body() instanceof List<?>))throw new Failure("History HTTP "+reply.code());
            List<Object> values=arr(reply.body());
            if(values.size()>(cursor==null?1:PAGE))throw new Failure("Invalid page size");
            var sorted=new ArrayList<Map<String,Object>>();
            for(Object value:values){
                var m=new LinkedHashMap<>(obj(value));String mid=str(m,"id");
                if(!id(mid)||!str(m,"channel_id").equals(channel)||!str(m,"guild_id").isBlank()&&!str(m,"guild_id").equals(guild)||before!=null&&compare(mid,before)>=0||!seen.add(mid))throw new Failure("Invalid history page");
                m.put("guild_id",guild);sorted.add(m);
            }
            sorted.sort((a,b)->compare(str(b,"id"),str(a,"id")));
            if(high==null&&!sorted.isEmpty())high=str(sorted.getFirst(),"id");
            if(cursor==null)return new Batch(high==null?"0":high,List.of());
            boolean crossed=false;
            for(var m:sorted){
                if(compare(str(m,"id"),cursor)<=0){crossed=true;break;}
                if(messages.size()>=MAX)throw new Failure("History gap exceeds "+MAX+" messages");
                messages.add(m);
            }
            if(crossed||sorted.size()<PAGE){Collections.reverse(messages);return new Batch(high==null||compare(high,cursor)<0?cursor:high,List.copyOf(messages));}
            before=str(sorted.getLast(),"id");
        }
        throw new Failure("History range incomplete");
    }
}
