package de.erethon.hecate.events;

import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;
import org.jetbrains.annotations.NotNull;

/** Called after a player dodged in combat mode. */
public class PlayerDodgeEvent extends PlayerEvent {

    private static final HandlerList handlers = new HandlerList();

    private final boolean skill;

    public PlayerDodgeEvent(@NotNull Player player, boolean skill) {
        super(player);
        this.skill = skill;
    }

    public static HandlerList getHandlerList() {
        return handlers;
    }

    /** Whether a skill that counts as a dodge did it, instead of the dodge itself. */
    public boolean isSkill() {
        return skill;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return handlers;
    }
}
