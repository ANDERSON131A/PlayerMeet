package org.bukkit.event.player;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
public record PlayerJoinEvent(Player getPlayer,Component joinMessage){}
