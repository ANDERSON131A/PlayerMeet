package one.ancraft.bridge.paper;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import one.ancraft.bridge.core.*;
import static one.ancraft.bridge.core.Model.*;
import static one.ancraft.bridge.core.Ports.*;

/** Real subprocess dies immediately after recording an external side effect. */
public final class CheckpointProcessTest {
    static final Configuration CONFIG=new Configuration(List.of(Rule.of("chat","source","destination",Set.of("actor.death"),Mode.CREATE)),List.of());
    static final class Remote implements Transport {
        final Path log;final boolean kill; Remote(Path log,boolean kill){this.log=log;this.kill=kill;}
        public Capabilities capabilities(String ep){return Capabilities.full();}
        public Optional<Message> tail(String ep){return Optional.empty();}
        public Optional<Message> lookup(Ref ref){return Optional.empty();}
        public Result create(String ep,Content c,String operation){
            try{Files.writeString(log,operation+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);try(var ch=java.nio.channels.FileChannel.open(log,StandardOpenOption.WRITE)){ch.force(true);}}
            catch(IOException e){throw new UncheckedIOException(e);}
            if(kill)Runtime.getRuntime().halt(77);
            return Result.ok(new Ref(ep,operation));
        }
        public Result edit(Ref ref,Content c,String operation){throw new AssertionError();}
        public Result delete(Ref ref,String operation){throw new AssertionError();}
        public Optional<Result> reconcile(String operation){return Optional.empty();}
    }
    static Engine engine(FileCheckpoint storage,Remote remote)throws IOException{return new Engine(()->1000L,remote,key->new Snapshot(List.of(),false),(a,b,c)->true,CONFIG,storage.load(),4096,storage);}
    static void require(boolean b,String message){if(!b)throw new AssertionError(message);}
    public static void main(String[] args)throws Exception{
        if(args.length==2&&args[0].equals("child")){
            Path dir=Path.of(args[1]);try(var storage=new FileCheckpoint(dir.resolve("runtime.bin"),"scope")){
                Engine e=engine(storage,new Remote(dir.resolve("external.log"),true));e.accept(Event.text("death","source","actor.death","","death"));e.pump();throw new AssertionError("halt did not run");
            }
        }
        Path dir=Files.createTempDirectory("playermeet-crash-test");
        try{
            var child=new ProcessBuilder(Path.of(System.getProperty("java.home"),"bin","java").toString(),"-cp",System.getProperty("java.class.path"),CheckpointProcessTest.class.getName(),"child",dir.toString()).inheritIO().start();
            if(!child.waitFor(15,TimeUnit.SECONDS)){child.destroyForcibly();throw new AssertionError("child timed out");}
            require(child.exitValue()==77,"unexpected child exit "+child.exitValue());
            Path log=dir.resolve("external.log");require(Files.readAllLines(log).size()==1,"external create count");
            try(var store=new FileCheckpoint(dir.resolve("runtime.bin"),"scope")){
                Engine e=engine(store,new Remote(log,false));e.pump();
                require(e.uncertain().size()==1&&e.pending()==1,"unknown create not retained");
                require(Files.readAllLines(log).size()==1,"remote create duplicated");
                String op=e.uncertain().getFirst().operation();require(e.abandonUncertain(op),"could not abandon");e.pump();
            }
            try(var store=new FileCheckpoint(dir.resolve("runtime.bin"),"scope")){require(engine(store,new Remote(log,false)).pending()==0,"abandon not durable");}
            System.out.println("PASS C01 real JVM halt(77) after external side effect: checkpoint recovered, no duplicate, lock released");
            Path bench=dir.resolve("bench.bin");long start=System.nanoTime();try(var store=new FileCheckpoint(bench,"scope")){Engine e=engine(store,new Remote(dir.resolve("bench.log"),false));for(int i=0;i<200;i++){e.accept(Event.text("b"+i,"source","actor.death","","test"));e.pump();}require(e.pending()==0,"benchmark queue");}
            long elapsed=TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start);
            require(Files.readAllLines(dir.resolve("bench.log")).size()==200,"benchmark count");
            System.out.println("PASS C02 200 actual atomic checkpoint deliveries: elapsed_ms="+elapsed+" checkpoint_bytes="+Files.size(bench));
            System.out.println("RESULT: 2 subprocess/filesystem groups passed");
        }finally{try(var files=Files.walk(dir)){for(Path p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
    }
}
