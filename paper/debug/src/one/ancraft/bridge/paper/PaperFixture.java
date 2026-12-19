package one.ancraft.bridge.paper;

import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.lang.reflect.*;
import java.nio.file.Path;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.plugin.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.milkbowl.vault.economy.Economy;

final class PaperFixture {
    static final class SimPlayer implements Player {
        final UUID id;final String name;final Set<String> permissions=new HashSet<>();
        final List<Component> messages=new ArrayList<>();double balance;
        SimPlayer(String name,double balance,boolean admin){this.name=name;this.balance=balance;id=UUID.nameUUIDFromBytes(name.getBytes(java.nio.charset.StandardCharsets.UTF_8));permissions.addAll(Set.of("ancraftbridge.chat","ancraftbridge.link"));if(admin)permissions.add("ancraftbridge.admin");}
        public UUID getUniqueId(){return id;}
        public String getName(){return name;}
        java.net.URL skin;
        public com.destroystokyo.paper.profile.PlayerProfile getPlayerProfile(){
            Bukkit.fixtureAssertMain();return ()->()->skin;
        }
        String display; public Component displayName(){Bukkit.fixtureAssertMain();return Component.text(display==null?name:display);}
        public boolean hasPermission(String permission){return permissions.contains(permission);}
        boolean visible=true,vanished;
        public boolean isVisibleByDefault(){Bukkit.fixtureAssertMain();return visible;}
        public List<org.bukkit.metadata.MetadataValue> getMetadata(String key){
            Bukkit.fixtureAssertMain();
            return key.equals("vanished")?List.of(()->false,()->vanished):List.of();
        }
        public void sendMessage(String message){sendMessage(Component.text(message));}
        public void sendMessage(Component c){Bukkit.fixtureAssertMain();messages.add(c);}
        String last(){return messages.isEmpty()?"":PlainTextComponentSerializer.plainText().serialize(messages.getLast());}
        void clear(){messages.clear();}
    }
    static final class SimScheduler implements BukkitScheduler {
        record Task(Plugin plugin,Runnable runnable,long repeat,long due) implements BukkitTask {}
        private final List<Task> tasks=new ArrayList<>();long tick;
        public synchronized BukkitTask runTask(Plugin p,Runnable r){Task t=new Task(p,r,0,tick+1);tasks.add(t);return t;}
        public synchronized BukkitTask runTaskLater(Plugin p,Runnable r,long delay){Task t=new Task(p,r,0,tick+delay);tasks.add(t);return t;}
        public synchronized BukkitTask runTaskTimer(Plugin p,Runnable r,long delay,long period){Task t=new Task(p,r,period,tick+delay);tasks.add(t);return t;}
        public synchronized void cancelTasks(Plugin p){tasks.removeIf(t->t.plugin()==p);}
        int pending(){synchronized(this){return tasks.size();}}
        void advance(int ticks){
            Bukkit.fixtureAssertMain();
            for(int i=0;i<ticks;i++){
                List<Task> ready;
                synchronized(this){tick++;ready=tasks.stream().filter(t->t.due()<=tick).toList();tasks.removeAll(ready);for(Task t:ready)if(t.repeat()>0)tasks.add(new Task(t.plugin(),t.runnable(),t.repeat(),tick+t.repeat()));}
                for(Task t:ready)t.runnable().run();
            }
        }
    }
    static final class SimPlugins implements PluginManager {
        final List<Listener> listeners=new CopyOnWriteArrayList<>();
        final Plugin vault=()->true;
        boolean hasVault=true;
        public void registerEvents(Listener l,Plugin p){listeners.add(l);}
        public Plugin getPlugin(String n){return n.equals("Vault")&&hasVault?vault:null;}
        void fire(Object event){
            for(Listener listener:listeners)for(Method method:listener.getClass().getMethods()){
                EventHandler h=method.getAnnotation(EventHandler.class);
                if(h==null||method.getParameterCount()!=1||!method.getParameterTypes()[0].isInstance(event))continue;
                if(h.ignoreCancelled())try{if(Boolean.TRUE.equals(event.getClass().getMethod("isCancelled").invoke(event)))continue;}catch(NoSuchMethodException ignored){}catch(ReflectiveOperationException e){throw new AssertionError(e);}
                try{method.invoke(listener,event);}catch(ReflectiveOperationException e){throw new AssertionError("listener failed",e);}
            }
        }
    }
    final SimPlayer alice=new SimPlayer("Alice",1200,true),bob=new SimPlayer("Bob",850,false),hidden=new SimPlayer("Hidden",10,false);
    final SimScheduler scheduler=new SimScheduler();
    final SimPlugins plugins=new SimPlugins();
    final Map<String,SimPlayer> players=Map.of("alice",alice,"bob",bob,"hidden",hidden);
    final Set<UUID> withoutAccount=new HashSet<>();
    final Economy economy=new Economy(){
        public boolean hasAccount(OfflinePlayer p){Bukkit.fixtureAssertMain();return p instanceof SimPlayer&&!withoutAccount.contains(p.getUniqueId());}
        public double getBalance(OfflinePlayer p){Bukkit.fixtureAssertMain();return ((SimPlayer)p).balance;}
    };
    PaperFixture(Path root){
        hidden.permissions.remove("ancraftbridge.chat");
        JavaPlugin.fixtureDataFolder(root.toFile());
        ServicesManager services=new ServicesManager(){
            public <T> RegisteredServiceProvider<T> getRegistration(Class<T> c){return c.isInstance(economy)?new RegisteredServiceProvider<>(c.cast(economy)):null;}
        };
        Bukkit.fixtureInstall(plugins,scheduler,services,List.of(alice,bob,hidden),new OfflinePlayer[]{alice,bob,hidden});
    }
    SimPlayer player(String name){SimPlayer p=players.get(name.toLowerCase(Locale.ROOT));if(p==null)throw new IllegalArgumentException("unknown player "+name);return p;}
    void command(BridgePlugin plugin,String player,String line){String text=line.strip();
        String label="bridge";
        if(text.startsWith("/")){
            String[] parts=text.substring(1).split(" +",2);
            label=parts[0];text=parts.length==1?"":parts[1];
            if(!Set.of("bridge","playermeet","discord").contains(label))throw new IllegalArgumentException("Unknown plugin label");
        }
        plugin.onCommand(player(player),new Command(){},label,text.isEmpty()?new String[0]:text.split(" +"));}
    void chat(String player,String text,boolean cancelled){
        chat(player,text,cancelled,cancelled,players.values());
    }
    void chat(String player,String text,boolean cancelled,boolean finalCancelled,Collection<SimPlayer> viewers){
        var sender=player(player);
        var message=Component.text(text);
        // Older upgrade candidates listen during the first phase. A sync plugin can still narrow or cancel.
        plugins.fire(new io.papermc.paper.event.player.AsyncChatEvent(sender,message,cancelled));
        var event=new io.papermc.paper.event.player.ChatEvent(sender,message,finalCancelled,Set.copyOf(viewers));
        if(Bukkit.isPrimaryThread())plugins.fire(event);
        else scheduler.runTask(null,()->plugins.fire(event));
    }
}
