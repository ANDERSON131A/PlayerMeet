package one.ancraft.bridge.paper;

import java.io.*;
import java.nio.*;
import java.nio.channels.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.*;
import java.util.*;
import one.ancraft.bridge.core.*;
import static java.nio.file.StandardOpenOption.*;

/** Single-writer, checksummed checkpoint. No silent fallback to an empty state. */
final class FileCheckpoint implements one.ancraft.bridge.core.Ports.Checkpoint, AutoCloseable {
    private static final int MAGIC=0x504d434b, VERSION=1, HEADER=4+4+32+4+32;
    private final Path file;
    private final byte[] scope;
    private final FileChannel lockChannel;
    private final FileLock lock;
    private byte[] lastDigest;
    FileCheckpoint(Path file,String scope)throws IOException{
        this.file=file;this.scope=hash(scope.getBytes(StandardCharsets.UTF_8));
        Files.createDirectories(file.toAbsolutePath().getParent());
        lockChannel=FileChannel.open(file.resolveSibling(file.getFileName()+".lock"),CREATE,WRITE);
        try{lock=lockChannel.tryLock();if(lock==null)throw new IOException("Checkpoint already open");}
        catch(IOException|RuntimeException e){lockChannel.close();throw new IOException("Checkpoint lock unavailable",e);}
    }
    static String scope(Settings c){return String.join("\n",c.guild(),c.chat(),c.events(),c.alerts(),c.ranks(),c.webhook().isBlank()?"":java.net.URI.create(c.webhook()).getPath().split("/")[c.webhook().contains("/v10/")?4:3]);}
    private static byte[] hash(byte[] bytes){try{return MessageDigest.getInstance("SHA-256").digest(bytes);}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
    State load()throws IOException{
        if(Files.notExists(file))return new State();
        long size=Files.size(file);if(size<HEADER||size>StateCodec.MAX_BYTES+HEADER)throw new IOException("Invalid checkpoint size");
        byte[] raw=Files.readAllBytes(file);
        if(raw.length!=size)throw new IOException("Checkpoint changed while reading");
        ByteBuffer b=ByteBuffer.wrap(raw);
        if(b.getInt()!=MAGIC||b.getInt()!=VERSION)throw new IOException("Unsupported checkpoint version");
        byte[] storedScope=new byte[32];b.get(storedScope);
        if(!MessageDigest.isEqual(storedScope,scope))throw new IOException("Checkpoint scope changed: stop and migrate existing data");
        int len=b.getInt();byte[] sum=new byte[32];b.get(sum);
        if(len!=b.remaining())throw new IOException("Checkpoint length mismatch");
        byte[] payload=new byte[len];b.get(payload);
        if(!MessageDigest.isEqual(sum,hash(payload)))throw new IOException("Checkpoint checksum mismatch");
        try{State decoded=StateCodec.decode(payload);lastDigest=sum;return decoded;}catch(IllegalArgumentException e){throw new IOException("Invalid checkpoint data",e);}
    }
    @Override public void save(State state){
        if(!lock.isValid())throw new IllegalStateException("Checkpoint closed");
        byte[] payload=StateCodec.encode(state);
        byte[] digest=hash(payload);if(lastDigest!=null&&MessageDigest.isEqual(digest,lastDigest))return;
        ByteBuffer data=ByteBuffer.allocate(HEADER+payload.length).putInt(MAGIC).putInt(VERSION).put(scope).putInt(payload.length).put(digest).put(payload);data.flip();
        Path dir=file.toAbsolutePath().getParent(),tmp=null;
        try{
            try{tmp=Files.createTempFile(dir,".playermeet-state-",".tmp",PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));}
            catch(UnsupportedOperationException ex){tmp=Files.createTempFile(dir,".playermeet-state-",".tmp");}
            try(FileChannel ch=FileChannel.open(tmp,WRITE)){while(data.hasRemaining())ch.write(data);ch.force(true);}
            // Never downgrade to a non-atomic replacement.
            Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);lastDigest=digest;
            // Directory sync support depends on the platform/filesystem.
            try(FileChannel ch=FileChannel.open(dir,READ)){ch.force(true);}catch(IOException|UnsupportedOperationException ignored){}
        }catch(IOException e){throw new UncheckedIOException("Checkpoint save failed; delivery paused",e);}
        finally{if(tmp!=null)try{Files.deleteIfExists(tmp);}catch(IOException ignored){}}
    }
    @Override public void close()throws IOException{try{lock.release();}finally{lockChannel.close();}}
}
