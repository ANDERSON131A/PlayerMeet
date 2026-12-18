package one.ancraft.bridge.core;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.util.*;
import static one.ancraft.bridge.core.Model.*;
import static one.ancraft.bridge.core.State.*;

/** Explicit versioned wire format, never Java object deserialization. Pure bytes in/out. */
public final class StateCodec {
    private StateCodec(){}
    public static final int MAX_BYTES=64*1024*1024;
    private static final int MAGIC=0x504d5354, VERSION=2, MAX_ITEMS=100_000, MAX_TEXT=1_048_576;
    @FunctionalInterface private interface Write<T>{void write(T value)throws IOException;}
    @FunctionalInterface private interface Read<T>{T read()throws IOException;}
    public static byte[] encode(State state){
        try{
            var bytes=new ByteArrayOutputStream();try(var out=new DataOutputStream(bytes)){new Encoder(out).state(state);}
            byte[] payload=bytes.toByteArray();if(payload.length>MAX_BYTES)throw new IOException("checkpoint too large");return payload;
        }catch(IOException e){throw new IllegalStateException("Cannot encode checkpoint",e);}
    }
    public static State decode(byte[] bytes){
        if(bytes.length>MAX_BYTES)throw new IllegalArgumentException("checkpoint too large");
        try(var in=new DataInputStream(new ByteArrayInputStream(bytes))){
            State state=new Decoder(in).state();if(in.read()!=-1)throw new IOException("trailing data");return state;
        }catch(IOException|RuntimeException e){throw new IllegalArgumentException("Invalid checkpoint",e);}
    }
    private record Encoder(DataOutputStream out){
        void text(String v)throws IOException{byte[] b=v.getBytes(StandardCharsets.UTF_8);if(b.length>MAX_TEXT)throw new IOException("text too large");out.writeInt(b.length);out.write(b);}
        <T> void list(Collection<T> c,Write<T> w)throws IOException{if(c.size()>MAX_ITEMS)throw new IOException("collection too large");out.writeInt(c.size());for(T v:c)w.write(v);}
        <K,V> void map(Map<K,V> m,Write<K> k,Write<V> v)throws IOException{list(m.entrySet(),e->{k.write(e.getKey());v.write(e.getValue());});}
        <T> void nullable(T v,Write<T> w)throws IOException{out.writeBoolean(v!=null);if(v!=null)w.write(v);}
        void strings(Collection<String> v)throws IOException{list(v,this::text);}
        void ref(Ref r)throws IOException{text(r.endpoint());text(r.id());}
        void part(Part p)throws IOException{text(p.kind().name());text(p.label());text(p.target());}
        void profile(Profile p)throws IOException{text(p.actor());text(p.label());text(p.avatar());text(p.realmLabel());text(p.realmAvatar());}
        void content(Content c)throws IOException{text(c.label());text(c.avatar());text(c.actor());list(c.parts(),this::part);text(c.format().name());strings(c.entries());out.writeBoolean(c.stale());}
        void event(Event e)throws IOException{text(e.id());text(e.source());text(e.kind());text(e.actor());text(e.scope());list(e.parts(),this::part);strings(e.trace());out.writeBoolean(e.own());}
        void rule(Rule r)throws IOException{text(r.id());text(r.source());text(r.destination());strings(r.kinds());text(r.mode().name());text(r.format().name());out.writeBoolean(r.enabled());text(r.group());out.writeLong(r.ttl());out.writeInt(r.maxEntries());out.writeLong(r.maxAge());out.writeLong(r.debounce());text(r.overflow().name());text(r.missing().name());out.writeBoolean(r.daily());text(r.timezone().getId());strings(r.namePriority());strings(r.avatarPriority());text(r.template());}
        void managed(Managed m)throws IOException{ref(m.ref);text(m.key);content(m.content);out.writeLong(m.created);out.writeLong(m.generation);out.writeBoolean(m.active);}
        void intent(Intent i)throws IOException{text(i.op);text(i.endpoint);text(i.action);text(i.key);nullable(i.ref,this::ref);nullable(i.content,this::content);nullable(i.event,this::event);nullable(i.rule,this::rule);out.writeLong(i.ttl);out.writeLong(i.due);out.writeLong(i.generation);out.writeLong(i.boundary);out.writeInt(i.attempts);out.writeBoolean(i.uncertain);out.writeBoolean(i.adaptive);}
        void job(Job j)throws IOException{text(j.key());out.writeLong(j.due());text(j.kind());text(j.endpoint());nullable(j.ref(),this::ref);out.writeLong(j.generation());}
        void state(State s)throws IOException{
            out.writeInt(MAGIC);out.writeInt(VERSION);out.writeLong(s.sequence);
            list(s.seen,this::strings);map(s.profiles,this::text,this::profile);map(s.links,this::text,this::text);map(s.lastPing,this::text,out::writeLong);
            map(s.managed,this::ref,this::managed);map(s.fixed,this::text,this::ref);map(s.tails,this::text,this::ref);map(s.boundaries,this::text,out::writeLong);
            list(s.queue,this::intent);map(s.jobs,this::text,this::job);strings(s.stopped);strings(s.offline);strings(s.blocked);
            // Diagnostic trace is session-local, not required for replay and may contain identifiers.
        }
    }
    private static final class Decoder{
        final DataInputStream in;int version;Decoder(DataInputStream in){this.in=in;}
        int count(int limit)throws IOException{int n=in.readInt();if(n<0||n>limit)throw new IOException("invalid length");return n;}
        String text()throws IOException{int n=count(MAX_TEXT);byte[] b=in.readNBytes(n);if(b.length!=n)throw new EOFException();return new String(b,StandardCharsets.UTF_8);}
        <T> List<T> list(Read<T> r)throws IOException{int n=count(MAX_ITEMS);List<T> l=new ArrayList<>(n);for(int i=0;i<n;i++)l.add(r.read());return l;}
        <K,V> void map(Map<K,V> m,Read<K> k,Read<V> v)throws IOException{int n=count(MAX_ITEMS);for(int i=0;i<n;i++){K key=k.read();V value=v.read();if(m.put(key,value)!=null)throw new IOException("duplicate key");}}
        <T> T nullable(Read<T> r)throws IOException{return in.readBoolean()?r.read():null;}
        List<String> strings()throws IOException{return list(this::text);}
        Ref ref()throws IOException{return new Ref(text(),text());}
        Part part()throws IOException{return new Part(Kind.valueOf(text()),text(),text());}
        Profile profile()throws IOException{return new Profile(text(),text(),text(),text(),text());}
        Content content()throws IOException{return new Content(text(),text(),text(),list(this::part),Format.valueOf(text()),strings(),in.readBoolean());}
        Event event()throws IOException{return new Event(text(),text(),text(),text(),text(),list(this::part),Set.copyOf(strings()),in.readBoolean());}
        Rule rule()throws IOException{return new Rule(text(),text(),text(),Set.copyOf(strings()),Mode.valueOf(text()),Format.valueOf(text()),in.readBoolean(),text(),in.readLong(),in.readInt(),in.readLong(),in.readLong(),Overflow.valueOf(text()),Missing.valueOf(text()),in.readBoolean(),ZoneId.of(text()),strings(),strings(),version>=2?text():"{message}");}
        Managed managed()throws IOException{var m=new Managed(ref(),text(),content(),in.readLong(),in.readLong());m.active=in.readBoolean();return m;}
        Intent intent()throws IOException{String op=text(),ep=text(),action=text();if(!Set.of("plan","create","edit","delete").contains(action))throw new IOException("invalid action");var i=new Intent(op,ep,action,0);i.key=text();i.ref=nullable(this::ref);i.content=nullable(this::content);i.event=nullable(this::event);i.rule=nullable(this::rule);i.ttl=in.readLong();i.due=in.readLong();i.generation=in.readLong();i.boundary=in.readLong();i.attempts=in.readInt();i.uncertain=in.readBoolean();i.adaptive=in.readBoolean();if(i.ttl<0||i.attempts<0||action.equals("plan")&&(i.rule==null||i.event==null)||Set.of("create","edit").contains(action)&&i.content==null||Set.of("edit","delete").contains(action)&&(i.ref==null||!i.ref.endpoint().equals(ep)))throw new IOException("invalid intent");return i;}
        Job job()throws IOException{return new Job(text(),in.readLong(),text(),text(),nullable(this::ref),in.readLong());}
        State state()throws IOException{
            if(in.readInt()!=MAGIC)throw new IOException("unsupported checkpoint magic");version=in.readInt();if(version<1||version>VERSION)throw new IOException("unsupported checkpoint format");
            var s=new State();s.sequence=in.readLong();if(s.sequence<0)throw new IOException("invalid sequence");
            s.seen.addAll(list(this::strings));map(s.profiles,this::text,this::profile);map(s.links,this::text,this::text);map(s.lastPing,this::text,in::readLong);
            map(s.managed,this::ref,this::managed);map(s.fixed,this::text,this::ref);map(s.tails,this::text,this::ref);map(s.boundaries,this::text,in::readLong);
            s.queue.addAll(list(this::intent));map(s.jobs,this::text,this::job);s.stopped.addAll(strings());s.offline.addAll(strings());s.blocked.addAll(strings());
            for(var e:s.managed.entrySet())if(!e.getKey().equals(e.getValue().ref))throw new IOException("invalid managed ref");
            for(var e:s.fixed.values())if(!s.managed.containsKey(e))throw new IOException("missing fixed ref");
            Set<String> ops=new HashSet<>();for(Intent i:s.queue)if(!ops.add(i.op))throw new IOException("duplicate operation");
            return s;
        }
    }
}
