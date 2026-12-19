package one.ancraft.bridge.paper;
import java.util.Optional;
import java.util.concurrent.*;
import one.ancraft.bridge.core.Ports.AsyncTransport;
import static one.ancraft.bridge.core.Model.*;

/** Bounded mutation I/O pool. Core guarantees at most one outstanding mutation per destination. */
final class AsyncMutations implements AsyncTransport,AutoCloseable{
    private final DiscordTransport delegate;
    private final ThreadPoolExecutor pool=new ThreadPoolExecutor(4,4,0L,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<>(16),r->{var t=new Thread(r,"playermeet-mutation");t.setDaemon(true);return t;},new ThreadPoolExecutor.AbortPolicy());
    AsyncMutations(DiscordTransport delegate){this.delegate=delegate;}
    public Capabilities capabilities(String ep){return delegate.capabilities(ep);}
    public Optional<Message> tail(String ep){return delegate.tail(ep);}
    public Optional<Message> lookup(Ref ref){return delegate.lookup(ref);}
    public Result create(String ep,Content c,String op){return delegate.create(ep,c,op);}
    public Result edit(Ref ref,Content c,String op){return delegate.edit(ref,c,op);}
    public Result delete(Ref ref,String op){return delegate.delete(ref,op);}
    public Optional<Result> reconcile(String op){return delegate.reconcile(op);}
    public int renderedSize(Content c){return delegate.renderedSize(c);}
    public boolean bringForward(Rule rule,Event event){return delegate.bringForward(rule,event);}
    public CompletableFuture<Result> mutate(String action,String endpoint,Ref ref,Content content,String operation){
        if(endpoint.equals(Settings.MC))return CompletableFuture.completedFuture(create(endpoint,content,operation));
        try{return CompletableFuture.supplyAsync(()->switch(action){
            case "create"->create(endpoint,content,operation);
            case "edit"->edit(ref,content,operation);
            case "delete"->delete(ref,operation);
            default->throw new IllegalArgumentException("Unknown mutation");
        },pool);}catch(RejectedExecutionException e){return CompletableFuture.completedFuture(Result.fail(Status.TRANSIENT));}
    }
    public void close(){pool.shutdownNow();}
    boolean awaitTermination(long time,TimeUnit unit)throws InterruptedException{return pool.awaitTermination(time,unit);}
}
