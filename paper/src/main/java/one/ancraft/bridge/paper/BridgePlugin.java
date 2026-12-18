package one.ancraft.bridge.paper;

import java.util.*;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.plugin.java.JavaPlugin;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import static one.ancraft.bridge.core.Model.*;

public final class BridgePlugin extends JavaPlugin implements Listener, PlayerMeetApi {
    private volatile BridgeService service;
    @FunctionalInterface interface RuntimeFactory { BridgeService create(Settings config,java.nio.file.Path root,Consumer<Content> mc,Consumer<String> logger)throws java.io.IOException; }
    private final RuntimeFactory runtimeFactory;
    public BridgePlugin(){this(BridgeService::new);}
    BridgePlugin(RuntimeFactory runtimeFactory){this.runtimeFactory=Objects.requireNonNull(runtimeFactory);}
    @Override public void onEnable(){
        try{
            Settings config=Settings.load(getDataFolder().toPath().resolve("bridge.properties"),Objects.requireNonNull(getResource("bridge.properties")));
            if(!config.ready()){getLogger().warning("Configure bridge.properties: Discord token, guild and chat channel; restart server.");return;}
            BridgeService runtime=runtimeFactory.create(config,getDataFolder().toPath(),this::display,getLogger()::warning);
            service=runtime;
            Bukkit.getPluginManager().registerEvents(this,this);
            if(config.rank()){
                VaultSnapshot vault=new VaultSnapshot(config.scan(),runtime::economy,runtime.clock());
                Bukkit.getScheduler().runTaskTimer(this,vault::tick,20L,1L);
            }
            Bukkit.getScheduler().runTaskTimer(this,()->runtime.online(Bukkit.getOnlinePlayers().size()),1L,20L);
            runtime.start();getLogger().info("PlayerMeet core initialized; Discord connects asynchronously.");
        }catch(Exception e){BridgeService failed=service;service=null;if(failed!=null)failed.close();Bukkit.getScheduler().cancelTasks(this);getLogger().severe("Bridge configuration/startup error: "+e.getClass().getSimpleName()+". Verify configuration and runtime-state.bin checksum/scope/permissions; do not delete existing state. Token not logged.");}
    }
    @Override public void onDisable(){BridgeService s=service;service=null;if(s!=null)s.close();Bukkit.getScheduler().cancelTasks(this);}
    @Override public boolean publishSnapshot(String provider,Snapshot snapshot){BridgeService s=service;return s!=null&&s.publishCustom(provider,snapshot);}
    @Override public boolean withdrawSnapshot(String provider){BridgeService s=service;return s!=null&&s.withdrawCustom(provider);}
    private static String text(Component c){return c==null?"":PlainTextComponentSerializer.plainText().serialize(c);}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void chat(AsyncChatEvent e){
        BridgeService s=service;if(s==null)return;
        Player p=e.getPlayer();if(!p.hasPermission("ancraftbridge.chat"))return;
        s.chat(p.getUniqueId().toString(),p.getName(),text(e.message()),null);
    }
    @EventHandler(priority=EventPriority.MONITOR)
    public void join(PlayerJoinEvent e){BridgeService s=service;String msg=text(e.joinMessage());if(s!=null&&!msg.isBlank())s.event("actor.joined",msg);}
    @EventHandler(priority=EventPriority.MONITOR)
    public void quit(PlayerQuitEvent e){BridgeService s=service;String msg=text(e.quitMessage());if(s!=null&&!msg.isBlank())s.event("actor.left",msg);}
    @EventHandler(priority=EventPriority.MONITOR)
    public void death(PlayerDeathEvent e){BridgeService s=service;String msg=text(e.deathMessage());if(s!=null&&!msg.isBlank())s.event("actor.death",msg);}
    @EventHandler(priority=EventPriority.MONITOR)
    public void advancement(PlayerAdvancementDoneEvent e){BridgeService s=service;String msg=text(e.message());if(s!=null&&!msg.isBlank())s.event("actor.achievement",msg);}
    private void display(Content c){
        Bukkit.getScheduler().runTask(this,()->{
            if(service==null)return;
            Component component=Component.text("[DC] ",NamedTextColor.LIGHT_PURPLE);
            component=component.append(Component.text(c.label()+": ",NamedTextColor.AQUA));
            for(Part p:c.parts()){
                Component part=Component.text(p.label());
                if((p.kind()==Kind.ACTION||p.kind()==Kind.MENTION)&&p.target().startsWith("dc:")&&Wire.id(p.target().substring(3)))
                    part=part.color(NamedTextColor.AQUA).clickEvent(ClickEvent.suggestCommand("/bridge say "+p.target().substring(3)+" ")).hoverEvent(HoverEvent.showText(Component.text("點擊後輸入要發送的訊息")));
                else if((p.kind()==Kind.ATTACHMENT||p.kind()==Kind.LINK)&&p.target().startsWith("https://"))
                    part=part.color(NamedTextColor.BLUE).clickEvent(ClickEvent.openUrl(p.target())).hoverEvent(HoverEvent.showText(Component.text("開啟 "+p.label())));
                component=component.append(part);
            }
            for(Player p:Bukkit.getOnlinePlayers())if(p.hasPermission("ancraftbridge.chat"))p.sendMessage(component);
        });
    }
    private Consumer<String> feedback(UUID id){return message->Bukkit.getScheduler().runTask(this,()->{Player player=Bukkit.getPlayer(id);if(player!=null)player.sendMessage(Component.text(message));});}
    @Override public List<String> onTabComplete(CommandSender sender,Command command,String alias,String[] args){
        BridgeService s=service;if(s==null||!(sender instanceof Player)||!sender.hasPermission("ancraftbridge.chat"))return List.of();
        if(args.length==1)return List.of("say","tag").stream().filter(x->x.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
        if(args.length==2&&(args[0].equalsIgnoreCase("tag")||args[0].equalsIgnoreCase("say"))){
            var results=s.completeMention(args[1]);return args[0].equalsIgnoreCase("say")?results.stream().filter(Wire::id).toList():results;
        }
        return List.of();
    }
    @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] args){
        if(args.length==0){sender.sendMessage("/bridge link | unlink | say <Discord ID> <message> | tag <name> <message> | status | queue | retry | abandon <op-id> | reload | metrics | diagnose | recover-history | panel");return true;}
        BridgeService s=service;
        if(args[0].equalsIgnoreCase("status")){if(sender.hasPermission("ancraftbridge.admin"))sender.sendMessage(s==null?"Bridge not configured":s.status());else sender.sendMessage("Permission denied");return true;}
        if(s==null){sender.sendMessage("Bridge not configured");return true;}
        if(Set.of("queue","retry","abandon","reload","metrics","diagnose","recover-history","panel").contains(args[0].toLowerCase(Locale.ROOT))){
            if(!sender.hasPermission("ancraftbridge.admin")){sender.sendMessage("Permission denied");return true;}
            String action=args[0].toLowerCase(Locale.ROOT);
            if(action.equals("abandon")&&(args.length!=3||!args[1].matches("op-[0-9]+")||!args[2].equals("confirm"))){sender.sendMessage("/bridge abandon <op-id> confirm (inspect Discord first; never resends)");return true;}
            String operation=args.length>1?args[1]:"";
            if(action.equals("panel")){
                if(args.length==2&&args[1].equals("list"))action="panel-list";
                else if(args.length==3&&Set.of("refresh","stop").contains(args[1])){action="panel-"+args[1];operation=args[2];}
                else{sender.sendMessage("/playermeet panel list | refresh <id> | stop <id>");return true;}
            }
            s.recovery(action,operation,message->Bukkit.getScheduler().runTask(this,()->sender.sendMessage(message)));return true;
        }
        if(!(sender instanceof Player player)){sender.sendMessage("In-game player required");return true;}
        String id=player.getUniqueId().toString();
        switch(args[0].toLowerCase(Locale.ROOT)){
            case "link"->{if(player.hasPermission("ancraftbridge.link"))s.linkCode(id,feedback(player.getUniqueId()));else sender.sendMessage("Permission denied");}
            case "unlink"->{if(player.hasPermission("ancraftbridge.link"))s.unlink(id,feedback(player.getUniqueId()));else sender.sendMessage("Permission denied");}
            case "say","tag"->{
                if(!player.hasPermission("ancraftbridge.chat")){sender.sendMessage("Permission denied");break;}
                if(args.length<3||(args[0].equalsIgnoreCase("say")&&!Wire.id(args[1]))){sender.sendMessage("/bridge tag <Discord name or ID> <message>");break;}
                String message=String.join(" ",Arrays.copyOfRange(args,2,args.length));
                if(message.length()>500){sender.sendMessage("Message too long");break;}
                if(!s.chat(id,player.getName(),message,args[1],feedback(player.getUniqueId())))sender.sendMessage("Bridge busy");
            }
            default->sender.sendMessage("Unknown bridge subcommand");
        }
        return true;
    }
}
