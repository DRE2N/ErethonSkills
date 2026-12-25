package de.erethon.spellbook.events;

import de.erethon.spellbook.api.SpellbookSpell;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;
import org.jetbrains.annotations.NotNull;

/** Called after a player successfully cast a dash or step. */
public class MovementSkillEvent extends PlayerEvent {

    private static final HandlerList handlers = new HandlerList();
    private final SpellbookSpell spell;

    public MovementSkillEvent(@NotNull Player player, @NotNull SpellbookSpell spell) {
        super(player);
        this.spell = spell;
    }

    public @NotNull SpellbookSpell getSpell() {
        return spell;
    }

    public static HandlerList getHandlerList() {
        return handlers;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return handlers;
    }
}
