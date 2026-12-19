package staging;

import java.io.DataOutputStream;
import java.lang.reflect.Method;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;
import java.util.zip.GZIPOutputStream;
import net.milkbowl.vault.economy.Economy;
import one.ancraft.bridge.core.Model.Snapshot;
import one.ancraft.bridge.core.Ports.Clock;
import org.bukkit.Bukkit;
import org.bukkit.command.*;
import org.bukkit.plugin.java.JavaPlugin;

/** Disposable server only. Exercise the installed adapter without injecting any Discord credentials. */
public final class EconomyProbe extends JavaPlugin {
    private static final UUID A=UUID.fromString("00000000-0000-4000-8000-000000000001");
    private static final UUID B=UUID.fromString("00000000-0000-4000-8000-000000000002");
    private static final UUID C=UUID.fromString("00000000-0000-4000-8000-000000000003");
    private final Queue<Optional<Snapshot>> results=new ArrayDeque<>();
    private long now;
    private Object scanner;
    private Method tick;

    private static void check(boolean ok,String detail){
        if(!ok)throw new IllegalStateException(detail);
    }
    private static void offline(Path folder,UUID id,String name)throws Exception{
        try(var out=new DataOutputStream(new GZIPOutputStream(
                Files.newOutputStream(folder.resolve(id+".dat"),StandardOpenOption.CREATE_NEW)))){
            out.writeByte(10);out.writeUTF("");
            out.writeByte(3);out.writeUTF("DataVersion");out.writeInt(Bukkit.getUnsafe().getDataVersion());
            out.writeByte(10);out.writeUTF("bukkit");
            out.writeByte(8);out.writeUTF("lastKnownName");out.writeUTF(name);
            out.writeByte(0);out.writeByte(0);
        }
    }
    private void scan(double a,double b)throws Exception{
        tick.invoke(scanner);tick.invoke(scanner);
        check(results.isEmpty(),"published before completing the three batches");
        tick.invoke(scanner);
        Snapshot snapshot=results.remove().orElseThrow();
        getLogger().info("PM balances "+snapshot);
        check(!snapshot.complete()&&snapshot.records().size()==2,"expected two partial rows");
        Map<String,Double> values=new HashMap<>();
        snapshot.records().forEach(row->values.put(row.actor(),row.value()));
        check(values.equals(Map.of("PMAlpha",a,"PMBeta",b)),"unexpected balances "+values);
    }
    private void verify()throws Exception{
        check(Files.isRegularFile(Path.of(".pm-disposable"))&&Bukkit.getIp().equals("127.0.0.1"),"isolated server required");
        var services=Bukkit.getServicesManager();
        var registration=Objects.requireNonNull(services.getRegistration(Economy.class),"missing economy");
        var provider=registration.getProvider();
        getLogger().info("PM provider "+provider.getClass().getName());
        // On 26.1 getWorldFolder() points to dimensions/minecraft/overworld, not the save root.
        Path world=Bukkit.getWorldContainer().toPath().resolve("world");
        Path folder=world.resolve("players/data");
        if(!Files.isDirectory(folder))folder=world.resolve("playerdata");
        check(Files.isDirectory(folder),"player data folder missing: "+world);
        offline(folder,A,"PMAlpha");offline(folder,B,"PMBeta");offline(folder,C,"PMEmpty");
        check(Bukkit.getOfflinePlayers().length==3,"expected three known offline players");
        check(!provider.hasAccount(Bukkit.getOfflinePlayer(C)),"unexpected third account");
        var plugin=Objects.requireNonNull(Bukkit.getPluginManager().getPlugin("PlayerMeet"));
        Class<?> type=Class.forName("one.ancraft.bridge.paper.VaultSnapshot",true,plugin.getClass().getClassLoader());
        var ctor=type.getDeclaredConstructor(int.class,Consumer.class,Clock.class);
        ctor.setAccessible(true);
        scanner=ctor.newInstance(1,(Consumer<Optional<Snapshot>>)results::add,(Clock)()->now);
        tick=type.getDeclaredMethod("tick");tick.setAccessible(true);
        scan(125.5,125.5);
        check(provider.depositPlayer(Bukkit.getOfflinePlayer(B),100).transactionSuccess(),"deposit failed");
        now+=60000;scan(125.5,225.5);
        now+=60000;tick.invoke(scanner);
        services.unregister(Economy.class,provider);
        try{
            tick.invoke(scanner);
            check(results.remove().isEmpty(),"mid-scan loss not reported");
        }finally{
            services.register(Economy.class,provider,registration.getPlugin(),registration.getPriority());
        }
        now+=30000;scan(125.5,225.5);
        check(!provider.hasAccount(Bukkit.getOfflinePlayer(C)),"scan created an account");
        getLogger().info("PM_ECONOMY_PASS");
    }
    @Override public boolean onCommand(CommandSender sender,Command cmd,String label,String[] args){
        if(!(sender instanceof ConsoleCommandSender))return true;
        try{verify();}catch(Exception e){getLogger().log(java.util.logging.Level.SEVERE,"PM_ECONOMY_FAIL "+e,e);}
        return true;
    }
}
