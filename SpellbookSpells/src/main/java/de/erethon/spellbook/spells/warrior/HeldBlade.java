package de.erethon.spellbook.spells.warrior;

import de.erethon.spellbook.spells.vfx.SkillLook;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import org.bukkit.Location;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The weapon of the caster as a part of an effect. Its grip sits at its place and its tip points along a direction. Without a
 * weapon it is a shape of the skill pack.
 */
public final class HeldBlade {

    /** How far the tip of a two-handed weapon is from the grip at size 1. */
    public static final double TIP = 1.5;
    /** The shapes of the pack are one block long and have their place in the middle. */
    private static final float SHAPE_LENGTH = 2, SHAPE_MIDDLE = 0.5f;

    private final ItemDisplay display;
    private final boolean own;

    /**
     * @param shape  what it looks like without a weapon
     * @param offset where the grip is, seen from the place
     * @param size   1 is as large as in the hand
     * @param roll   turns it around its length, in radians. At 0 the edges point to the sides, at a quarter turn up and down
     */
    public HeldBlade(@NotNull SkillLook look, @NotNull Location place, @Nullable ItemStack weapon, @NotNull String theme, @NotNull String shape,
                     @NotNull Vector offset, double size, @NotNull Vector way, double roll) {
        own = weapon != null;
        display = SkillModel.spawn(look, place.clone().add(own ? offset : shifted(offset, size, way)), theme, shape, scale(size), rotation(way, roll));
        if (own) {
            display.setItemStack(weapon);
            display.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.THIRDPERSON_RIGHTHAND);
        }
    }

    /** For a blade that moves together with its place. */
    public HeldBlade(@NotNull SkillLook look, @NotNull Location grip, @Nullable ItemStack weapon, @NotNull String theme, @NotNull String shape,
                     double size, @NotNull Vector way, double roll) {
        this(look, grip, weapon, theme, shape, new Vector(), size, way, roll);
    }

    /** Moves the place without turning it. */
    public void move(@NotNull Location place) {
        SkillVfx.move(display, place);
    }

    /** Lets the client move it there. It only shows if the blade is at least a tick old. */
    public void pose(@NotNull Vector offset, double size, @NotNull Vector way, double roll, int ticks) {
        SkillModel.pose(display, (own ? offset : shifted(offset, size, way)).toVector3f(), scale(size), rotation(way, roll), ticks);
    }

    /**
     * Puts the blade on a cut of the skill pack that turns around its place, at the edge that runs ahead.
     *
     * @param turn how the cut is turned
     * @param head where that edge is in the shape, in radians from +X to +Z
     * @param grip how far the grip is from the middle
     */
    public void ride(@NotNull Quaternionf turn, double head, double grip, double size, int ticks) {
        Vector way = Vector.fromJOML(turn.transform(new Vector3f((float) Math.cos(head), 0, (float) Math.sin(head))));
        pose(way.clone().multiply(grip), size, way, 0, ticks);
    }

    private Vector3f scale(double size) {
        return new Vector3f((float) size * (own ? 1 : SHAPE_LENGTH));
    }

    private static Vector shifted(Vector offset, double size, Vector way) {
        return offset.clone().add(way.clone().normalize().multiply(SHAPE_MIDDLE * size));
    }

    /** In the hand a weapon points up, the shapes look along +X. */
    private Quaternionf rotation(Vector way, double roll) {
        Quaternionf rotation = SkillVfx.projectileRotation(way).rotateX((float) roll);
        return own ? rotation.rotateZ((float) -Math.PI / 2) : rotation;
    }

    public @NotNull ItemDisplay display() {
        return display;
    }

    public boolean isShown() {
        return display.isValid();
    }

    public void remove() {
        display.remove();
    }

    public void removeAfter(int ticks) {
        SkillVfx.removeAfter(display, ticks);
    }
}
