package one.ancraft.bridge.paper;

import java.lang.reflect.*;
import java.util.*;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.Plugin;
import static one.ancraft.bridge.core.Model.*;

/** Main-thread batched snapshot. Vault has no general account enumeration API: mark partial. */
final class VaultSnapshot {
    private final int batch;private final Consumer<Optional<Snapshot>> result;private final one.ancraft.bridge.core.Ports.Clock clock;
    private OfflinePlayer[] players=new OfflinePlayer[0];private int cursor;private Object provider;
    private Class<?> serviceType;
    private Method balance,hasAccount;private long nextScan;
    private final PriorityQueue<Rank> rows=new PriorityQueue<>(Comparator.comparingDouble(Rank::value).thenComparing(Rank::actor,Comparator.reverseOrder()));
    VaultSnapshot(int batch,Consumer<Optional<Snapshot>> result,one.ancraft.bridge.core.Ports.Clock clock){this.batch=batch;this.result=result;this.clock=clock;}
    private boolean begin(){
        try{
            Plugin vault=Bukkit.getPluginManager().getPlugin("Vault");
            if(vault==null||!vault.isEnabled())return false;
            Class<?> economy=Class.forName("net.milkbowl.vault.economy.Economy",true,vault.getClass().getClassLoader());
            var registration=Bukkit.getServicesManager().getRegistration(economy);
            if(registration==null)return false;
            Object nextProvider=registration.getProvider();
            Method nextBalance=economy.getMethod("getBalance",OfflinePlayer.class);
            Method nextHasAccount=economy.getMethod("hasAccount",OfflinePlayer.class);
            OfflinePlayer[] nextPlayers=Bukkit.getOfflinePlayers();
            serviceType=economy;provider=nextProvider;balance=nextBalance;hasAccount=nextHasAccount;players=nextPlayers;
            cursor=0;rows.clear();return true;
        }catch(ReflectiveOperationException|RuntimeException e){return false;}
    }
    private boolean stillRegistered(){
        Plugin vault=Bukkit.getPluginManager().getPlugin("Vault");
        if(vault==null||!vault.isEnabled())return false;
        var registration=Bukkit.getServicesManager().getRegistration(serviceType);
        return registration!=null&&registration.getProvider()==provider;
    }
    private void finish(long now,Optional<Snapshot> snapshot){
        provider=null;serviceType=null;balance=null;hasAccount=null;players=new OfflinePlayer[0];rows.clear();
        nextScan=now+(snapshot.isPresent()?60000:30000);
        result.accept(snapshot);
    }
    void tick(){
        long now=clock.now();
        if(now<nextScan)return;
        // A failed scan is not an empty economy. Never mix providers across batches.
        boolean available=provider==null?begin():stillRegistered();
        if(!available){finish(now,Optional.empty());return;}
        int end=Math.min(players.length,cursor+batch);
        // Soft budget: never interrupt a provider mid-call, but yield before the next row.
        long budget=System.nanoTime()+2_000_000L;int initial=cursor;
        while(cursor<end&&(cursor==initial||System.nanoTime()<budget)){
            OfflinePlayer p=players[cursor++];
            try{
                if(Boolean.TRUE.equals(hasAccount.invoke(provider,p))){
                    double b=((Number)balance.invoke(provider,p)).doubleValue();
                    if(!Double.isFinite(b)){finish(now,Optional.empty());return;}
                    String name=p.getName();
                    rows.add(new Rank(name==null?p.getUniqueId().toString():name,b));
                    if(rows.size()>100)rows.poll();
                }
            }catch(ReflectiveOperationException|RuntimeException e){finish(now,Optional.empty());return;}
        }
        if(cursor>=players.length){
            // Bukkit-known accounts are not necessarily every provider-defined account.
            finish(now,Optional.of(new Snapshot(List.copyOf(rows),false)));
        }
    }
}
