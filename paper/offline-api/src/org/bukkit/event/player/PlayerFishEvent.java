package org.bukkit.event.player;
public record PlayerFishEvent(org.bukkit.entity.Player getPlayer,State getState,Object getCaught,boolean isCancelled){
    public enum State { CAUGHT_FISH, CAUGHT_ENTITY }
}
