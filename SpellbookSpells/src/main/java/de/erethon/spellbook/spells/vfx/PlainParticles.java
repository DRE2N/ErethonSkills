package de.erethon.spellbook.spells.vfx;

import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

/**
 * Vanilla particles. Only those without the resource pack get them, such as everybody on Bedrock. All others see a
 * display or an area in their place, for example with {@link SkillLook#painted}.
 */
public final class PlainParticles {

    /** The client shows particles no farther than that, unless they are forced. */
    private static final double RANGE = 32;

    private PlainParticles() {
    }

    public static boolean wantedBy(@NotNull Player viewer) {
        return !SkillVfx.availableTo(viewer);
    }

    public static void show(@Nullable Entity source, @NotNull Location at, @NotNull Consumer<Player> draw) {
        show(source, at, RANGE, draw);
    }

    /**
     * @param source whose effect it is. Whoever cannot see it gets nothing, for example because they are in another instance
     * @param draw   sends the particles to one viewer. It is not called if there is none, so build them in there
     */
    public static void show(@Nullable Entity source, @NotNull Location at, double range, @NotNull Consumer<Player> draw) {
        double x = at.getX(), y = at.getY(), z = at.getZ();
        for (Player viewer : at.getWorld().getPlayers()) {
            double dx = viewer.getX() - x, dy = viewer.getY() - y, dz = viewer.getZ() - z;
            if (dx * dx + dy * dy + dz * dz > range * range || !wantedBy(viewer)) continue;
            if (source == null || source == viewer || Hidden.seesSkillsOf(source, viewer)) draw.accept(viewer);
        }
    }
}
