package io.papermc.paper.event.player;

import java.util.Set;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

public record ChatEvent(Player getPlayer, Component message, boolean isCancelled, Set<Audience> viewers) {}
