package de.erethon.spellbook.spells.warrior;

import de.erethon.spellbook.spells.vfx.SkillProp;
import org.bukkit.Location;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;

/** A rope or chain between two places that may both move. Its model has pieces of one block, and only as many as needed are shown. */
public final class PropLine {

    private static final int PIECES = 16;

    private final SkillProp model;
    private int shown = PIECES;

    public PropLine(@NotNull SkillProp model) {
        this.model = model;
    }

    public void span(@NotNull Location end, @NotNull Location hand) {
        Vector way = end.toVector().subtract(hand.toVector());
        double length = Math.max(0.1, way.length());
        int needed = Math.clamp((int) Math.ceil(length), 1, PIECES);
        for (; shown > needed; shown--) model.hide("piece_" + shown);
        for (; shown < needed; shown++) model.show("piece_" + (shown + 1));
        model.resize(length / needed);
        model.move(end);
        if (way.lengthSquared() > 0.01) model.turn(way);
    }
}
