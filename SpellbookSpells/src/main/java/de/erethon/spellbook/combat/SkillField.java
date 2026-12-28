package de.erethon.spellbook.combat;

import de.erethon.spellbook.spells.vfx.SkillLook;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Something a skill leaves in the world that skills of allies can use: fire sets shots alight, light heals through a
 * whirl, gravity opens the back of enemies, a planted spear holds a chain. The skill that made it decides what happens.
 */
public final class SkillField {

    public enum Kind {FIRE, LIGHT, GRAVITY, SPEAR}

    private static final List<SkillField> ACTIVE = new ArrayList<>();
    /** Many hits in a row are shown as one combo. */
    private static final int CUE_PAUSE = 10;

    private final Kind kind;
    private final LivingEntity owner;
    private final String theme;
    private final double radius;
    private final Supplier<List<Location>> places;
    private final Consumer<LivingEntity> reaction;
    private int lastCue = -CUE_PAUSE;

    private SkillField(Kind kind, LivingEntity owner, String theme, double radius, Supplier<List<Location>> places,
                       Consumer<LivingEntity> reaction) {
        this.kind = kind;
        this.owner = owner;
        this.theme = theme;
        this.radius = radius;
        this.places = places;
        this.reaction = reaction;
    }

    /**
     * Has to be closed when the skill ends.
     *
     * @param radius   around each of the places
     * @param places   where it is right now, empty while it cannot be used
     * @param reaction gets the creature the combo is about
     */
    public static SkillField open(Kind kind, LivingEntity owner, String theme, double radius,
                                  Supplier<List<Location>> places, Consumer<LivingEntity> reaction) {
        SkillField field = new SkillField(kind, owner, theme, radius, places, reaction);
        ACTIVE.add(field);
        return field;
    }

    public void close() {
        ACTIVE.remove(this);
    }

    /** Where a line meets a field first, and after how many blocks. */
    public record Crossing(SkillField field, Location place, double distance) {
    }

    /** @param way of length one */
    public static @Nullable Crossing crossed(Kind kind, LivingEntity user, Location from, Vector way, double length) {
        Crossing first = null;
        for (SkillField field : ACTIVE) {
            if (!field.isFor(kind, user)) continue;
            for (Location place : field.places.get()) {
                if (place.getWorld() != from.getWorld()) continue;
                double distance = ShotCatcher.meets(from.toVector(), way, length, place.toVector(), field.radius);
                if (distance >= 0 && (first == null || distance < first.distance())) first = new Crossing(field, place, distance);
            }
        }
        return first;
    }

    public static @Nullable SkillField around(Kind kind, LivingEntity user, Location at) {
        for (SkillField field : ACTIVE) {
            if (!field.isFor(kind, user)) continue;
            for (Location place : field.places.get()) {
                if (place.getWorld() == at.getWorld() && place.distanceSquared(at) <= field.radius * field.radius) return field;
            }
        }
        return null;
    }

    private boolean isFor(Kind kind, LivingEntity user) {
        return this.kind == kind && owner.isValid() && !Spellbook.canAttack(user, owner);
    }

    /** Lets the field do its part and shows both players that they did this together. */
    public void combine(LivingEntity user, LivingEntity subject) {
        reaction.accept(subject);
        int now = Bukkit.getCurrentTick();
        if (now - lastCue < CUE_PAUSE) return;
        lastCue = now;
        Location at = subject.getLocation().add(0, subject.getHeight() * 0.6, 0);
        SkillModel.ring(SkillLook.EVERYONE, at, new Vector(0, 1, 0), theme, 0.4f, 3.2f, 9);
        SkillModel.scatter(SkillLook.EVERYONE, at, new Vector(0, 1, 0), theme, "shard", 7, 1.8, 0.9, 0.45f, 10);
        SkillSound.playTo(user, "combo/link", 0.8f, 1f);
        if (owner != user) SkillSound.playTo(owner, "combo/link", 0.8f, 1f);
    }
}
