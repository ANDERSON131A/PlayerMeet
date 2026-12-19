package one.ancraft.bridge.core;
import java.util.Optional;
import static one.ancraft.bridge.core.Model.*;

public final class Ports {
    private Ports(){}
    /** Time in epoch milliseconds. All external I/O is injected. */
    public interface Clock { long now(); }
    public interface Transport {
        /** Selected events may move a rolling window when another message is newer. */
        default boolean bringForward(Rule rule,Event event){return false;}
        Capabilities capabilities(String endpoint);
        Optional<Message> tail(String endpoint);
        Optional<Message> lookup(Ref ref);
        Result create(String endpoint,Content content,String operation);
        Result edit(Ref ref,Content content,String operation);
        Result delete(Ref ref,String operation);
        Optional<Result> reconcile(String operation);
        default int renderedSize(Content content) { return content.visible().length(); }
    }
    /** Optional non-blocking mutation port. Engine owns serialization and durable state; transport owns I/O. */
    public interface AsyncTransport extends Transport {
        java.util.concurrent.CompletableFuture<Result> mutate(String action,String endpoint,Ref ref,Content content,String operation);
    }
    /** Atomic durable state replacement. Throw on failure; never partially publish. */
    @FunctionalInterface public interface Checkpoint { void save(State state); }
    public interface Provider { Snapshot snapshot(String key) throws ProviderException; }
    public interface Authorization { boolean allow(String actor,String action,String target); }
    public static final class ProviderException extends Exception {
        private static final long serialVersionUID=1L;
        public ProviderException(String reason){super(reason);}
    }
}
