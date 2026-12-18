package one.ancraft.bridge.paper;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
/** Transport boundary: default is a real Gateway; fixtures inject a local event source. */
interface GatewayLink extends AutoCloseable {
    void start();
    @Override void close();
    @FunctionalInterface interface Factory {
        GatewayLink open(String token,BiConsumer<String,Map<String,Object>> events,Consumer<String> status);
    }
}
