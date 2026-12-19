package org.bukkit.entity;
import java.util.List;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.metadata.MetadataValue;
import net.kyori.adventure.text.Component;
public interface Player extends OfflinePlayer,CommandSender,net.kyori.adventure.audience.Audience {
    void sendMessage(Component c);
    Component displayName();
    com.destroystokyo.paper.profile.PlayerProfile getPlayerProfile();
    boolean isVisibleByDefault();
    List<MetadataValue> getMetadata(String key);
}
