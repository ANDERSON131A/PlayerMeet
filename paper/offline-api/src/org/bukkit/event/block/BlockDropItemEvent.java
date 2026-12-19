package org.bukkit.event.block;
import java.util.List;
import org.bukkit.block.BlockState;
import org.bukkit.entity.*;
public record BlockDropItemEvent(Player getPlayer,BlockState getBlockState,List<Item> getItems,boolean isCancelled){}
