package de.erethon.hecate.events;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/** A player with every mastery unlocked earned further mastery points through XP. */
public class MasteryOverflowEvent extends Event {

    private static final HandlerList handlers = new HandlerList();
    private final Player player;
    private final int points;

    public MasteryOverflowEvent(@NotNull Player player, int points) {
        this.player = player;
        this.points = points;
    }

    public @NotNull Player getPlayer() {
        return player;
    }

    /** Points earned with this XP gain, usually one. */
    public int getPoints() {
        return points;
    }

    public static HandlerList getHandlerList() {
        return handlers;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return handlers;
    }
}
