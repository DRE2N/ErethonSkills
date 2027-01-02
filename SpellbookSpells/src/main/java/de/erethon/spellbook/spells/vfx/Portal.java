package de.erethon.spellbook.spells.vfx;

import org.bukkit.Location;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** A flat round portal with a burning rim that turns for as long as it is open. Only for themes that have the shapes. */
public final class Portal {

    private static final int OPEN_TICKS = 4;
    private static final int SHUT_TICKS = 3;
    private static final int FLARE_TICKS = 4;
    private static final int RIFT_FRAMES = 3;
    private static final float SPIN = 0.16f;

    private final ItemDisplay plane;
    private ItemStack calm, hot;
    private String theme;
    private final float size;
    private Vector way;
    private int age;
    private int flare;
    private float turned;
    private float spin = SPIN;
    private boolean heated;
    private boolean bright;

    /** @param way where it looks. It can be seen from both sides */
    public Portal(@NotNull SkillLook look, @NotNull Location center, @NotNull Vector way, @NotNull String theme, float size) {
        this.size = size;
        this.way = way.clone();
        colour(theme);
        plane = SkillModel.spawn(look, center, theme, "gate", new Vector3f(size * 0.05f), rotation());
    }

    /** Turns it on. Call it in every tick, with the place and direction it has by then. */
    public void tick(@NotNull Location center, @NotNull Vector way) {
        this.way = way.clone();
        SkillVfx.move(plane, center);
        tick();
    }

    public void tick() {
        age++;
        turned += spin;
        if (flare > 0) flare--;
        boolean now = heated || flare > 1;
        if (now != bright) {
            bright = now;
            plane.setItemStack(now ? hot : calm);
        }
        float open = Math.min(1, age / (float) OPEN_TICKS);
        SkillModel.pose(plane, new Vector3f(), new Vector3f(size * open * (1 + 0.07f * flare)), rotation(), 1);
    }

    private Quaternionf rotation() {
        return SkillVfx.projectileRotation(way).rotateX(turned);
    }

    private void colour(String theme) {
        this.theme = theme;
        calm = SkillModel.item(theme, "gate");
        hot = SkillModel.item(theme, "gate_hot");
    }

    /** Changes its colours while it is open. */
    public void recolour(@NotNull String theme) {
        if (theme.equals(this.theme)) return;
        colour(theme);
        plane.setItemStack(bright ? hot : calm);
    }

    /** Something comes through: it lights up and widens for a moment. */
    public void flare() {
        flare = FLARE_TICKS;
    }

    /** Lets it glow white for as long as it is open. */
    public void heat() {
        heated = true;
    }

    /** Everything goes back in, so it turns the other way, and fast. */
    public void swallow() {
        spin = -SPIN * 3.5f;
        flare();
    }

    /** It snaps shut. Nothing may tick it afterwards. */
    public void close() {
        SkillModel.pose(plane, new Vector3f(), new Vector3f(0.01f), rotation().rotateX(Math.signum(spin) * 1.2f), SHUT_TICKS);
        SkillDisplays.later(SHUT_TICKS + 1, plane::remove);
    }

    /** So that the skill can take it away if it ends early. */
    public @NotNull ItemDisplay display() {
        return plane;
    }

    /** A portal that opens by itself, stays and snaps shut. */
    public static void open(@NotNull SkillLook look, @NotNull Location center, @NotNull Vector way, @NotNull String theme, float size, int ticks) {
        Portal portal = new Portal(look, center, way, theme, size);
        for (int i = 1; i < ticks; i++) SkillDisplays.later(i, portal::tick);
        SkillDisplays.later(ticks, portal::close);
    }

    /**
     * A portal as tall and narrow as a body. It is torn open from top to bottom and shuts like an eye.
     *
     * @param height in blocks. It is half as wide
     */
    public static void rift(@NotNull SkillLook look, @NotNull Location center, @NotNull Vector way, @NotNull String theme, float height, int ticks) {
        Quaternionf rotation = SkillVfx.projectileRotation(way);
        ItemDisplay plane = SkillModel.spawn(look, center, theme, "rift_0", new Vector3f(height, height * 0.8f, height * 0.04f), rotation);
        SkillDisplays.later(1, () -> SkillModel.pose(plane, new Vector3f(), new Vector3f(height), rotation, 2));
        for (int i = 3; i < ticks; i += 2) {
            ItemStack frame = SkillModel.item(theme, "rift_" + i / 2 % RIFT_FRAMES);
            SkillDisplays.later(i, () -> {
                if (plane.isValid()) plane.setItemStack(frame);
            });
        }
        SkillDisplays.later(ticks, () -> SkillModel.pose(plane, new Vector3f(), new Vector3f(height, height * 1.12f, 0.01f), rotation, SHUT_TICKS));
        SkillDisplays.later(ticks + SHUT_TICKS + 1, plane::remove);
    }
}
