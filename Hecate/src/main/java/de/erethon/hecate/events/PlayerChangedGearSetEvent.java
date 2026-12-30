package de.erethon.hecate.events;

import de.erethon.hecate.progression.GearSet;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;
import org.jetbrains.annotations.NotNull;

/** Called after a player has chosen other equipment for the discipline they use. */
public class PlayerChangedGearSetEvent extends PlayerEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final GearSet set;

    public PlayerChangedGearSetEvent(@NotNull Player player, @NotNull GearSet set) {
        super(player);
        this.set = set;
    }

    public @NotNull GearSet getSet() {
        return set;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }
}
