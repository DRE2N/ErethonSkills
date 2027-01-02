package de.erethon.spellbook.spells.vfx;

import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Something a creature seems to wear. Only the equipment others are told about changes, never what it really wears. The
 * wearer does not see it, as it would sit in front of their own eyes, and neither do players without the resource pack.
 */
public final class WornModel {

    /** The server tells everybody about the real equipment whenever something about it changes. */
    private static final int AGAIN_TICKS = 5;

    private final LivingEntity wearer;
    private final EquipmentSlot slot;
    private final ItemStack model;
    private final Set<UUID> told = new HashSet<>();
    private ItemStack real;
    private int age;
    private boolean removed;

    public WornModel(@NotNull LivingEntity wearer, @NotNull EquipmentSlot slot, @NotNull ItemStack model) {
        this.wearer = wearer;
        this.slot = slot;
        this.model = model;
        real = real();
        tick();
    }

    private ItemStack real() {
        return wearer.getEquipment() == null ? ItemStack.empty() : wearer.getEquipment().getItem(slot).clone();
    }

    /** Call it in every tick, so that those who come closer see it as well. */
    public void tick() {
        if (removed) return;
        ItemStack now = real();
        boolean again = !now.equals(real) || age++ % AGAIN_TICKS == 0;
        real = now;
        Set<UUID> near = new HashSet<>();
        for (Player viewer : wearer.getTrackedBy()) {
            if (viewer == wearer || PlainParticles.wantedBy(viewer)) continue;
            near.add(viewer.getUniqueId());
            if (!told.contains(viewer.getUniqueId()) || again) viewer.sendEquipmentChange(wearer, Map.of(slot, model));
        }
        // Whoever comes back is told about the real equipment first.
        told.clear();
        told.addAll(near);
    }

    /** Shows what the creature really wears. Players who do not see it right now get that anyway when they do. */
    public void remove() {
        if (removed) return;
        removed = true;
        for (Player viewer : wearer.getTrackedBy()) {
            if (told.contains(viewer.getUniqueId())) viewer.sendEquipmentChange(wearer, Map.of(slot, real()));
        }
    }
}
