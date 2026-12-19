package staging;

import org.bukkit.command.*;
import org.bukkit.event.*;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

/** Test-only: claim the discord alias and revoke default grants on a third synthetic player. */
public final class Conflict extends JavaPlugin implements Listener {
    @Override public void onEnable(){
        getServer().getPluginManager().registerEvents(this,this);
    }
    @EventHandler public void join(PlayerJoinEvent event){
        var player=event.getPlayer();
        if(!player.getName().equals("G2Limited"))return;
        var attachment=player.addAttachment(this);
        attachment.setPermission("ancraftbridge.chat",false);
        attachment.setPermission("ancraftbridge.link",false);
    }
    @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] args){
        sender.sendMessage("G2 conflict owner");
        return true;
    }
}
