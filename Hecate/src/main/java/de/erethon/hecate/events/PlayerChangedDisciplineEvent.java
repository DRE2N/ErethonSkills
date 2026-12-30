package de.erethon.hecate.events;

import de.erethon.hecate.classes.Traitline;
import de.erethon.hecate.data.HCharacter;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;
import org.jetbrains.annotations.NotNull;

/** Called after the selected character of a player got another discipline, which is already saved. */
public class PlayerChangedDisciplineEvent extends PlayerEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final HCharacter character;
    private final Traitline discipline;

    public PlayerChangedDisciplineEvent(@NotNull Player player, @NotNull HCharacter character, @NotNull Traitline discipline) {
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

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }
}
