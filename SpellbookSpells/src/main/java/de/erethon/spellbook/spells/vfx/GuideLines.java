package de.erethon.spellbook.spells.vfx;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Straight lines that only one player sees, such as the edges of a building they are about to place. They are seen from
 * farther away than skills. Those without the resource pack get nothing, so they need particles instead.
 */
public final class GuideLines {

    private static final int MOVE_TICKS = 2;
    /** Skills are only seen from half as far. */
    private static final float VIEW_RANGE = 4;

    /** @param block gives the line its colour */
    public record Line(@NotNull Vector from, @NotNull Vector to, @NotNull Material block, float width) {
    }

    private record Key(UUID viewer, String name) {
    }

    private static final class Drawing {
        private final World world;
        private Map<Line, ItemDisplay> lines = new LinkedHashMap<>();
        private int version;

        private Drawing(World world) {
            this.world = world;
        }

        private void remove() {
            lines.values().forEach(ItemDisplay::remove);
        }
    }

    private static final Map<Key, Drawing> DRAWINGS = new HashMap<>();

    private GuideLines() {
    }

    /**
     * Draws the lines in the world of the viewer. Called again with the same name, it replaces what was there, and lines
     * that only moved glide to their new place.
     *
     * @param ticks how long they stay if they are not drawn again
     */
    public static void show(@NotNull Player viewer, @NotNull String name, @NotNull List<Line> lines, int ticks) {
        if (PlainParticles.wantedBy(viewer)) return;
        Key key = new Key(viewer.getUniqueId(), name);
        Drawing drawing = DRAWINGS.get(key);
        if (drawing == null || drawing.world != viewer.getWorld()) {
            if (drawing != null) drawing.remove();
            drawing = new Drawing(viewer.getWorld());
            DRAWINGS.put(key, drawing);
        }
        draw(viewer, drawing, lines);
        Drawing shown = drawing;
        int version = ++drawing.version;
        SkillDisplays.later(Math.max(1, ticks), () -> {
            if (shown.version != version) return;
            shown.remove();
            DRAWINGS.remove(key, shown);
        });
    }

    private static void draw(Player viewer, Drawing drawing, List<Line> lines) {
        Map<Line, ItemDisplay> before = drawing.lines;
        Map<Line, ItemDisplay> now = new LinkedHashMap<>();
        for (Line line : lines) {
            ItemDisplay same = before.remove(line);
            // A line that was named twice stays one
            if (same != null || !now.containsKey(line)) now.put(line, same);
        }
        Deque<ItemDisplay> free = new ArrayDeque<>(before.values());
        now.replaceAll((line, display) -> {
            if (display != null) return display;
            ItemDisplay moved = free.poll();
            if (moved == null) return spawn(viewer, drawing.world, line);
            place(moved, drawing.world, line);
            return moved;
        });
        free.forEach(ItemDisplay::remove);
        drawing.lines = now;
    }

    private static ItemDisplay spawn(Player viewer, World world, Line line) {
        ItemDisplay display = SkillDisplays.spawn(SkillLook.painted(null), middle(world, line), made -> {
            made.setItemStack(new ItemStack(line.block()));
            made.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            made.setPersistent(false);
            made.setBrightness(new Display.Brightness(15, 15));
            made.setViewRange(VIEW_RANGE);
            made.setTeleportDuration(MOVE_TICKS);
            made.setTransformation(new Transformation(new Vector3f(), rotation(line), size(line), new Quaternionf()));
        });
        SkillVfx.showOnlyTo(display, viewer);
        return display;
    }

    private static void place(ItemDisplay display, World world, Line line) {
        display.setItemStack(new ItemStack(line.block()));
        SkillVfx.move(display, middle(world, line));
        SkillModel.pose(display, new Vector3f(), size(line), rotation(line), MOVE_TICKS);
    }

    private static Location middle(World world, Line line) {
        return line.from().getMidpoint(line.to()).toLocation(world);
    }

    private static Quaternionf rotation(Line line) {
        return SkillVfx.projectileRotation(line.to().clone().subtract(line.from()));
    }

    private static Vector3f size(Line line) {
        // A little longer, so that corners are closed
        return new Vector3f((float) line.from().distance(line.to()) + line.width(), line.width(), line.width());
    }

    /** The twelve edges of a box. */
    public static @NotNull List<Line> box(@NotNull Vector min, @NotNull Vector max, @NotNull Material block, float width) {
        List<Line> edges = new ArrayList<>();
        for (int corner = 0; corner < 8; corner++) {
            Vector from = corner(min, max, corner);
            for (int axis = 1; axis < 8; axis <<= 1) {
                if ((corner & axis) == 0) edges.add(new Line(from, corner(min, max, corner | axis), block, width));
            }
        }
        return edges;
    }

    private static Vector corner(Vector min, Vector max, int corner) {
        return new Vector((corner & 1) == 0 ? min.getX() : max.getX(), (corner & 2) == 0 ? min.getY() : max.getY(), (corner & 4) == 0 ? min.getZ() : max.getZ());
    }
}
