package de.erethon.hecate.events;

import de.erethon.hecate.mastery.MasteryConfig;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/** A character at the highest level earned enough experience for crafting materials. */
public class MaterialPouchEvent extends Event {

    private static final HandlerList handlers = new HandlerList();
    private final Player player;
    private final MasteryConfig.Pouch pouch;
    private final int amount;

    public MaterialPouchEvent(@NotNull Player player, @NotNull MasteryConfig.Pouch pouch, int amount) {
        this.player = player;
        this.pouch = pouch;
        this.amount = amount;
    }

    public @NotNull Player getPlayer() {
        return player;
    }

    public @NotNull MasteryConfig.Pouch getPouch() {
        return pouch;
    }

    /** Pouches filled with this gain, usually one. */
    public int getAmount() {
        return amount;
    }

    public static HandlerList getHandlerList() {
        return handlers;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return handlers;
    }
}
