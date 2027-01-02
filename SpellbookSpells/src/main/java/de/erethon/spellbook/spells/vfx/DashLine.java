package de.erethon.spellbook.spells.vfx;

import org.bukkit.World;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3f;

/**
 * The line of light that somebody draws behind them while they dash: wide where they are and pointed where they came from.
 * It works in the colours of every theme.
 */
public final class DashLine {

    private final ItemDisplay line;
    private final float width;
    private Vector tail;
    private Vector head;

    /** @param width of the line at its head, in blocks */
    public DashLine(@NotNull SkillLook look, @NotNull World world, @NotNull Vector from, @NotNull Vector way, @NotNull String theme, float width) {
        this(look, world, from, way, theme, "streak", width);
    }

    /** The same with another shape along +X, pointed at its start. */
    public DashLine(@NotNull SkillLook look, @NotNull World world, @NotNull Vector from, @NotNull Vector way, @NotNull String theme,
                    @NotNull String shape, float width) {
        this.width = width;
        tail = from.clone();
        head = from.clone().add(way.clone().normalize().multiply(0.2));
        line = SkillModel.beam(look, tail.toLocation(world), head, theme, shape, width);
    }

    /** Draws it on to where the head is now. Call it in every tick. */
    public void draw(@NotNull Vector head) {
        draw(tail, head);
    }

    /** The same for a line that does not reach all the way back. */
    public void draw(@NotNull Vector tail, @NotNull Vector head) {
        if (head.distanceSquared(tail) < 0.01) return;
        this.tail = tail.clone();
        this.head = head.clone();
        SkillModel.stretch(line, tail, head, width);
    }

    /** The tail catches up with the head, and it is gone. */
    public void fade(int ticks) {
        if (!line.isValid()) return;
        Vector span = head.clone().subtract(tail);
        Vector3f toHead = span.clone().multiply(0.5).toVector3f();
        SkillDisplays.later(1, () -> SkillModel.pose(line, toHead, new Vector3f(0.05f, width * 0.15f, width * 0.15f),
                SkillVfx.projectileRotation(span), ticks));
        SkillDisplays.later(ticks + 1, line::remove);
    }

    /** So that the skill can take it away if it ends early. */
    public @NotNull ItemDisplay display() {
        return line;
    }
}
