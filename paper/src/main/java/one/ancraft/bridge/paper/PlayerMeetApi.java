package one.ancraft.bridge.paper;
import one.ancraft.bridge.core.Model.Snapshot;
/** Other trusted server plugins may publish only explicitly configured custom.* data providers. */
public interface PlayerMeetApi {
    boolean publishSnapshot(String provider,Snapshot snapshot);
    boolean withdrawSnapshot(String provider);
}
