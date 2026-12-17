package de.erethon.hecate.events;

import de.erethon.hecate.classes.HClass;
import de.erethon.hecate.data.HCharacter;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;
import org.jetbrains.annotations.NotNull;

/**
 * Called once per character, after its class was saved and the player left the lobby.
 * The player already stands at the starting location.
 */
public class PlayerSelectedClassEvent extends PlayerEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    private final HCharacter character;
    private final HClass hClass;

    public PlayerSelectedClassEvent(@NotNull Player player, @NotNull HCharacter character, @NotNull HClass hClass) {
        super(player);
        this.character = character;
        this.hClass = hClass;
    }

    public @NotNull HCharacter getCharacter() {
        return character;
    }

    public @NotNull HClass getHClass() {
        return hClass;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }
}
