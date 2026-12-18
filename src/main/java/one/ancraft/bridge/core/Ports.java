package one.ancraft.bridge.core;
import java.util.Optional;
import static one.ancraft.bridge.core.Model.*;

public final class Ports {
    private Ports(){}
    /** Time in epoch milliseconds. All external I/O is injected. */
    public interface Clock { long now(); }
    public interface Transport {
        Capabilities capabilities(String endpoint);
        Optional<Message> tail(String endpoint);
        Optional<Message> lookup(Ref ref);
        Result create(String endpoint,Content content,String operation);
        Result edit(Ref ref,Content content,String operation);
        Result delete(Ref ref,String operation);
        Optional<Result> reconcile(String operation);
        default int renderedSize(Content content) { return content.visible().length(); }
    }
    public interface Provider { Snapshot snapshot(String key) throws ProviderException; }
    public interface Authorization { boolean allow(String actor,String action,String target); }
    public static final class ProviderException extends Exception {
        private static final long serialVersionUID=1L;
        public ProviderException(String reason){super(reason);}
    }
}
