package de.erethon.hecate.events;

import de.erethon.hecate.classes.Traitline;
import de.erethon.hecate.data.HCharacter;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;
import org.jetbrains.annotations.NotNull;

/** Called before a player changes the discipline, which can also change the class. The team can force a change without it. */
public class PlayerChangeDisciplineEvent extends PlayerEvent implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    private final HCharacter character;
    private final Traitline discipline;
    private boolean cancelled;

    public PlayerChangeDisciplineEvent(@NotNull Player player, @NotNull HCharacter character, @NotNull Traitline discipline) {
        super(player);
        this.character = character;
        this.discipline = discipline;
    }

    public @NotNull HCharacter getCharacter() {
        return character;
    }

    public @NotNull Traitline getDiscipline() {
        return discipline;
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    @Override
    public void setCancelled(boolean cancelled) {
        this.cancelled = cancelled;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }
}
