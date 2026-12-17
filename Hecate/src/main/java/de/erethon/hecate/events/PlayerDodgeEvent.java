package de.erethon.hecate.events;

import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;
import org.jetbrains.annotations.NotNull;

/** Called after a player dodged in combat mode. */
public class PlayerDodgeEvent extends PlayerEvent {

    private static final HandlerList handlers = new HandlerList();

    public PlayerDodgeEvent(@NotNull Player player) {
        super(player);
    }

    public static HandlerList getHandlerList() {
        return handlers;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return handlers;
    }
}
