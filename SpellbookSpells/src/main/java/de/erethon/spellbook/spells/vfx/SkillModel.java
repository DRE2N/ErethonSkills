package de.erethon.spellbook.spells.vfx;

import io.papermc.paper.datacomponent.DataComponentTypes;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.concurrent.ThreadLocalRandom;

/**
 * 3D models of the skills. Every shape exists in the colours of every discipline and looks along +X.
 * Movement is left to the client: the server only names the end of a motion and how long it takes.
 */
public final class SkillModel {

    private static final int RING_FRAMES = 4;
    private static final float GONE = 0.001f;

    private SkillModel() {
    }

    public static ItemStack item(String theme, String shape) {
        ItemStack item = new ItemStack(Material.PAPER);
        item.setData(DataComponentTypes.ITEM_MODEL, new NamespacedKey("erethon", "skill/" + theme + "/" + shape));
        return item;
    }

    /** For effects that belong to no skill. */
    public static ItemDisplay spawn(Location location, String theme, String shape, Vector3f size, Quaternionf rotation) {
        return spawn(SkillLook.EVERYONE, location, theme, shape, size, rotation);
    }

    public static ItemDisplay spawn(SkillLook look, Location location, String theme, String shape, Vector3f size, Quaternionf rotation) {
        Location spawn = location.clone();
        spawn.setRotation(0, 0);
        return SkillDisplays.spawn(look, spawn, display -> {
            display.setItemStack(item(theme, shape));
            display.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            display.setPersistent(false);
            display.setBrightness(new Display.Brightness(15, 15));
            display.setViewRange(2f);
            display.setTeleportDuration(1);
            display.setTransformation(new Transformation(new Vector3f(), new Quaternionf(rotation),
                    new Vector3f(size), new Quaternionf()));
        });
    }

    public static ItemDisplay spawn(SkillLook look, Location location, String theme, String shape, float size) {
        return spawn(look, location, theme, shape, new Vector3f(size), new Quaternionf());
    }

    /** Lets the client move the display to this pose. It only shows if the display is at least a tick old. */
    public static void pose(ItemDisplay display, Vector3f offset, Vector3f size, Quaternionf rotation, int ticks) {
        if (!display.isValid()) return;
        display.setInterpolationDelay(0);
        display.setInterpolationDuration(ticks);
        display.setTransformation(new Transformation(offset, new Quaternionf(rotation),
                new Vector3f(Math.max(GONE, size.x), Math.max(GONE, size.y), Math.max(GONE, size.z)), new Quaternionf()));
    }

    /** A ray between two points. It stays until it is removed. */
    public static ItemDisplay beam(SkillLook look, Location from, Vector to, String theme, String shape, float width) {
        Vector span = to.clone().subtract(from.toVector());
        return spawn(look, from.clone().add(span.clone().multiply(0.5)), theme, shape,
                new Vector3f((float) Math.max(0.01, span.length()), width, width), SkillVfx.projectileRotation(span));
    }

    public static void stretch(ItemDisplay beam, Vector from, Vector to, float width) {
        if (!beam.isValid()) return;
        Vector span = to.clone().subtract(from);
        SkillVfx.move(beam, from.clone().add(span.clone().multiply(0.5)).toLocation(beam.getWorld()));
        pose(beam, new Vector3f(), new Vector3f((float) span.length(), width, width), SkillVfx.projectileRotation(span), 1);
    }

    /** A ray that is there at once and thins out to nothing. */
    public static void flash(SkillLook look, Location from, Vector to, String theme, String shape, float width, int ticks) {
        ItemDisplay beam = beam(look, from, to, theme, shape, width);
        Quaternionf rotation = beam.getTransformation().getLeftRotation();
        float length = beam.getTransformation().getScale().x;
        later(1, () -> pose(beam, new Vector3f(), new Vector3f(length, GONE, GONE), rotation, ticks));
        later(ticks + 1, beam::remove);
    }

    /** A ring across the axis that opens and breaks apart. */
    public static void ring(SkillLook look, Location center, Vector axis, String theme, float from, float to, int ticks) {
        Quaternionf rotation = SkillVfx.projectileRotation(axis)
                .rotateX((float) (ThreadLocalRandom.current().nextDouble() * Math.PI / 2));
        ItemDisplay ring = SkillVfx.extra(spawn(look, center, theme, "ring_0", new Vector3f(from), rotation));
        later(1, () -> pose(ring, new Vector3f(), new Vector3f(to), rotation, ticks));
        for (int frame = 1; frame < RING_FRAMES; frame++) {
            ItemStack item = item(theme, "ring_" + frame);
            later(1 + ticks * frame / RING_FRAMES, () -> {
                if (ring.isValid()) ring.setItemStack(item);
            });
        }
        later(ticks + 1, ring::remove);
    }

    /** A model that changes its size and turns once, then goes. */
    public static void pop(SkillLook look, Location center, String theme, String shape, float from, float to, int ticks) {
        Quaternionf start = new Quaternionf().rotateY((float) (ThreadLocalRandom.current().nextDouble() * Math.PI * 2));
        ItemDisplay display = SkillVfx.extra(spawn(look, center, theme, shape, new Vector3f(from), start));
        later(1, () -> pose(display, new Vector3f(), new Vector3f(to), new Quaternionf(start).rotateY(2f), ticks));
        later(ticks + 1, display::remove);
    }

    /**
     * A level picture that turns around the middle while it opens, for what goes in all directions.
     *
     * @param turn how far it turns meanwhile in radians, at most half around
     */
    public static void whirl(SkillLook look, Location center, String theme, String shape, float from, float to, float turn, int ticks) {
        Quaternionf start = new Quaternionf().rotateY((float) (ThreadLocalRandom.current().nextDouble() * Math.PI * 2));
        ItemDisplay display = spawn(look, center, theme, shape, new Vector3f(from), start);
        later(1, () -> pose(display, new Vector3f(), new Vector3f(to), new Quaternionf(start).rotateY(turn), ticks));
        later(ticks + 1, display::remove);
    }

    /** A model that flies as far as its way is long, changes its size meanwhile and is gone at the end. */
    public static void fly(SkillLook look, Location from, Vector way, String theme, String shape, float size, float endSize, int ticks) {
        Quaternionf rotation = SkillVfx.projectileRotation(way);
        Vector3f end = way.toVector3f();
        ItemDisplay display = spawn(look, from, theme, shape, new Vector3f(size), rotation);
        later(1, () -> pose(display, end, new Vector3f(endSize), rotation, ticks));
        later(ticks + 1, display::remove);
    }

    /**
     * A cut that opens along its way and thins out.
     *
     * @param roll how far it is turned around its way, in radians. 0 is a level cut
     */
    public static void cut(SkillLook look, Location center, Vector direction, String theme, String shape, float size, float roll, int ticks) {
        Quaternionf start = SkillVfx.projectileRotation(direction).rotateX(roll);
        Vector3f way = direction.clone().normalize().multiply(size * 0.3).toVector3f();
        ItemDisplay display = spawn(look, center, theme, shape, new Vector3f(size * 0.55f), new Quaternionf(start).rotateY(0.7f));
        later(1, () -> pose(display, way, new Vector3f(size, 0.05f, size), new Quaternionf(start).rotateY(-0.7f), ticks));
        later(ticks + 1, display::remove);
    }

    /** A weapon that is pushed through a place and gone at the end. */
    public static void thrust(SkillLook look, Location center, Vector direction, String theme, String shape, float size, int ticks) {
        Vector way = direction.clone().normalize();
        Quaternionf rotation = SkillVfx.projectileRotation(way);
        ItemDisplay display = spawn(look, center.clone().subtract(way.clone().multiply(size * 0.5)), theme, shape, new Vector3f(size), rotation);
        later(1, () -> pose(display, way.clone().multiply(size * 0.8).toVector3f(), new Vector3f(size, 0.05f, 0.05f), rotation, ticks));
        later(ticks + 1, display::remove);
    }

    /**
     * Pieces that fly off and shrink.
     *
     * @param direction where they go, or null for every direction
     * @param spread    0 keeps them on the direction, 1 lets them go nearly anywhere
     */
    public static void scatter(SkillLook look, Location center, Vector direction, String theme, String shape, int count,
                               double distance, double spread, float size, int ticks) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < count; i++) {
            Vector way = new Vector(random.nextGaussian(), random.nextGaussian(), random.nextGaussian());
            if (way.lengthSquared() < 1.0E-4) way = new Vector(0, 1, 0);
            way.normalize();
            if (direction != null) way = way.multiply(spread).add(direction.clone().normalize()).normalize();
            Quaternionf rotation = SkillVfx.projectileRotation(way);
            float piece = size * (float) random.nextDouble(0.6, 1.3);
            Vector3f end = way.clone().multiply(distance * random.nextDouble(0.5, 1.2)).toVector3f();
            ItemDisplay display = SkillVfx.extra(spawn(look, center, theme, shape, new Vector3f(piece), rotation));
            later(1, () -> pose(display, end, new Vector3f(GONE), rotation, ticks));
            later(ticks + 1, display::remove);
        }
    }

    private static void later(int ticks, Runnable action) {
        SkillDisplays.later(ticks, action);
    }
}
