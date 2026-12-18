package one.ancraft.bridge.paper;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.io.*;
import java.security.SecureRandom;
import java.util.*;
import static one.ancraft.bridge.paper.Wire.*;
/** Binding persistence only; never stores credentials. Proof: player-created one-time code + authenticated user interaction. */
final class LinkRegistry{
    private final Path file;private final SecureRandom random=new SecureRandom();private final Map<String,String> links=new LinkedHashMap<>();
    private record Challenge(String actor,long expires){}
    private final Map<String,Challenge> codes=new HashMap<>();
    LinkRegistry(Path file)throws IOException{this.file=file;if(Files.exists(file)){var p=new Properties();try(var rd=Files.newBufferedReader(file)){p.load(rd);}for(String k:p.stringPropertyNames()){String v=p.getProperty(k);if(k.startsWith("mc:")&&v.startsWith("dc:")&&id(v.substring(3)))links.put(k,v);}}}
    Map<String,String> links(){return Map.copyOf(links);}
    String issue(String actor,long now,long ttl){
        codes.entrySet().removeIf(e->e.getValue().expires()<=now||e.getValue().actor().equals(actor));
        if(codes.size()>=1000)throw new IllegalStateException("Too many pending link requests");
        String code;do{code=String.format("%08d",random.nextInt(100_000_000));}while(codes.containsKey(code));
        codes.put(code,new Challenge(actor,now+ttl));return code;
    }
    Optional<String> consume(String code,long now){Challenge c=codes.remove(code);return c!=null&&c.expires()>now?Optional.of(c.actor()):Optional.empty();}
    boolean put(String mc,String dc)throws IOException{
        if(links.containsKey(mc)||links.containsValue(dc))return false;
        links.put(mc,dc);try{save();return true;}catch(IOException e){links.remove(mc);throw e;}
    }
    boolean unlink(String mc)throws IOException{String old=links.remove(mc);if(old==null)return false;try{save();return true;}catch(IOException e){links.put(mc,old);throw e;}}
    private void save()throws IOException{
        Properties p=new Properties();p.putAll(links);Path dir=file.toAbsolutePath().getParent(),tmp;
        try{tmp=Files.createTempFile(dir,".playermeet-links-",".tmp",java.nio.file.attribute.PosixFilePermissions.asFileAttribute(java.nio.file.attribute.PosixFilePermissions.fromString("rw-------")));}
        catch(UnsupportedOperationException e){tmp=Files.createTempFile(dir,".playermeet-links-",".tmp");}
        try{
            try(var w=Files.newBufferedWriter(tmp,StandardCharsets.UTF_8)){p.store(w,"Verified account links");}
            try(var ch=java.nio.channels.FileChannel.open(tmp,StandardOpenOption.WRITE)){ch.force(true);}
            Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
            try(var ch=java.nio.channels.FileChannel.open(dir,StandardOpenOption.READ)){ch.force(true);}catch(IOException|UnsupportedOperationException ignored){}
        }finally{try{Files.deleteIfExists(tmp);}catch(IOException ignored){}}
    }
}
