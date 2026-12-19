package one.ancraft.bridge.paper;
import one.ancraft.bridge.core.Model.Snapshot;
/** Other trusted server plugins may publish only explicitly configured custom.* data providers. */
public interface PlayerMeetApi {
    /** Main thread only, explicitly configured custom.* hook and a publicly listed player. True means queued, not delivered. */
    boolean publishEvent(String event,java.util.UUID player,String value,int amount);
    boolean publishSnapshot(String provider,Snapshot snapshot);
    boolean withdrawSnapshot(String provider);
}
