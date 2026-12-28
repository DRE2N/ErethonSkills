package de.erethon.spellbook.spells.vfx;

import org.bukkit.World;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.util.Vector;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** A chain between two points that may both move. It is made of pieces of one length, or its links would be stretched. */
public final class SkillChain {

    private static final int MOST_PIECES = 6;

    private final SkillLook look;
    private final World world;
    private final String theme;
    private final float links;
    private final Consumer<ItemDisplay> tracker;
    private final List<ItemDisplay> pieces = new ArrayList<>();

    /**
     * @param links   how long and thick one piece is
     * @param tracker gets every new display, so that the skill can remove it if it ends early
     */
    public SkillChain(SkillLook look, World world, String theme, float links, Consumer<ItemDisplay> tracker) {
        this.look = look;
        this.world = world;
        this.theme = theme;
        this.links = links;
        this.tracker = tracker;
    }

    public void span(Vector from, Vector to) {
        Vector span = to.clone().subtract(from);
        int needed = (int) Math.clamp(Math.ceil(span.length() / links), 1, MOST_PIECES);
        while (pieces.size() > needed) pieces.removeLast().remove();
        Vector3f size = new Vector3f((float) span.length() / needed, links, links);
        for (int i = 0; i < needed; i++) {
            var middle = from.clone().add(span.clone().multiply((i + 0.5) / needed)).toLocation(world);
            if (i == pieces.size()) {
                ItemDisplay piece = SkillModel.spawn(look, middle, theme, "chain", size, SkillVfx.projectileRotation(span));
                tracker.accept(piece);
                pieces.add(piece);
            } else {
                SkillVfx.move(pieces.get(i), middle);
                SkillModel.pose(pieces.get(i), new Vector3f(), size, SkillVfx.projectileRotation(span), 1);
            }
        }
    }

    public void remove() {
        pieces.forEach(ItemDisplay::remove);
        pieces.clear();
    }
}
