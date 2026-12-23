package de.erethon.hecate.events;

import de.erethon.spellbook.api.SpellData;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;
import org.jetbrains.annotations.NotNull;

/** Called after a player cast a skill from their combat hotbar, the ultimate included. */
public class PlayerCastSkillEvent extends PlayerEvent {

    private static final HandlerList handlers = new HandlerList();

    private final SpellData spell;
    private final int slot;
    private final boolean ultimate;

    public PlayerCastSkillEvent(@NotNull Player player, @NotNull SpellData spell, int slot, boolean ultimate) {
        super(player);
        this.spell = spell;
        this.slot = slot;
        this.ultimate = ultimate;
    }

    public @NotNull SpellData getSpell() {
        return spell;
    }

    /** The hotbar slot the skill was cast from, starting at 0. */
    public int getSlot() {
        return slot;
    }

    public boolean isUltimate() {
        return ultimate;
    }

    public static HandlerList getHandlerList() {
        return handlers;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return handlers;
    }
}
