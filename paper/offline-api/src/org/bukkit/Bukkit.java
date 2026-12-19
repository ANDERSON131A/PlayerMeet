package org.bukkit;
import org.bukkit.plugin.*; import org.bukkit.scheduler.*; import org.bukkit.entity.Player; import java.util.*;
public final class Bukkit {
    private static PluginManager plugins; private static BukkitScheduler scheduler; private static ServicesManager services;
    private static List<Player> players=List.of(); private static OfflinePlayer[] offline=new OfflinePlayer[0]; private static Thread main;
    public static void fixtureInstall(PluginManager p,BukkitScheduler s,ServicesManager ss,List<Player> ps,OfflinePlayer[] os){plugins=p;scheduler=s;services=ss;players=List.copyOf(ps);offline=os.clone();main=Thread.currentThread();}
    public static boolean isPrimaryThread(){return Thread.currentThread()==main;}
    public static void fixtureAssertMain(){if(Thread.currentThread()!=main)throw new AssertionError("Bukkit API called off server thread");}
    public static PluginManager getPluginManager(){return plugins;}
    public static BukkitScheduler getScheduler(){return scheduler;}
    public static ServicesManager getServicesManager(){fixtureAssertMain();return services;}
    public static Collection<? extends Player> getOnlinePlayers(){fixtureAssertMain();return players;}
    public static int fixtureMaxPlayers=91;
    public static int getMaxPlayers(){fixtureAssertMain();return fixtureMaxPlayers;}
    public static OfflinePlayer[] getOfflinePlayers(){fixtureAssertMain();return offline.clone();}
    public static Player getPlayer(UUID id){fixtureAssertMain();return players.stream().filter(p->p.getUniqueId().equals(id)).findFirst().orElse(null);}
}
