package de.erethon.spellbook.spells.assassin.shadow;

import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.spells.vfx.SkillLook;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** A flat shadow of a body. It stands for a moment where somebody vanishes or appears, and then it tears. */
final class Silhouette {

    /** As high as a player. The picture is half as wide as it is high. */
    private static final float HEIGHT = 1.9f;
    private static final int TEAR_TICKS = 3;

    private Silhouette() {
    }

    /** It is drawn out along a dash. */
    static void stretch(SkillLook look, Location feet, Vector way, int ticks) {
        Quaternionf turn = SkillVfx.projectileRotation(way);
        ItemDisplay shadow = spawn(look, feet, new Vector3f(HEIGHT), turn);
        Vector3f end = way.clone().normalize().multiply(1.6).toVector3f();
        later(1, () -> SkillModel.pose(shadow, end, new Vector3f(HEIGHT * 2.4f, HEIGHT * 0.85f, 1), turn, ticks));
        later(ticks / 2 + 1, () -> tear(shadow));
        later(ticks + 1, shadow::remove);
    }

    /** It opens like a door to somebody who looks along the way, and tears when the body is there. */
    static void unfold(SkillLook look, Location feet, Vector way, int ticks) {
        Quaternionf turn = facing(way);
        ItemDisplay shadow = spawn(look, feet, new Vector3f(0.05f, HEIGHT, 1), turn);
        later(1, () -> SkillModel.pose(shadow, new Vector3f(), new Vector3f(HEIGHT * 1.1f, HEIGHT * 1.1f, 1), turn, ticks));
        later(ticks + 1, () -> {
            tear(shadow);
            SkillModel.pose(shadow, new Vector3f(0, 0.3f, 0), new Vector3f(HEIGHT * 1.3f, HEIGHT * 1.2f, 1), turn, TEAR_TICKS);
        });
        later(ticks + 1 + TEAR_TICKS, shadow::remove);
    }

    /** Two of them part to both sides, so that nobody knows which way the body went. */
    static void split(SkillLook look, Location feet, Vector way, int ticks) {
        Quaternionf turn = facing(way);
        for (int side : new int[]{-1, 1}) {
            ItemDisplay shadow = spawn(look, feet, new Vector3f(HEIGHT), turn);
            Vector3f end = turn.transform(new Vector3f(side * 0.9f, 0, 0));
            later(1, () -> SkillModel.pose(shadow, end, new Vector3f(HEIGHT * 0.9f, HEIGHT, 1), turn, ticks));
            later(ticks - 2, () -> tear(shadow));
            later(ticks + 1, shadow::remove);
        }
    }

    /** A torn outline that turns to whoever looks at it. It stays until it is removed. */
    static ItemDisplay outline(SkillLook look, Location feet, Vector3f size) {
        ItemDisplay shadow = SkillModel.spawn(look, chest(feet), ShadowBaseSpell.THEME, "silhouette_1", size, new Quaternionf());
        shadow.setBillboard(Display.Billboard.VERTICAL);
        return shadow;
    }

    static ItemDisplay outline(SkillLook look, Location feet) {
        return outline(look, feet, new Vector3f(HEIGHT * 1.05f));
    }

    /** A thin shimmer of somebody hidden, for one viewer who stands close. */
    static void glimmer(SkillLook look, Location feet, Player viewer, int ticks) {
        ItemDisplay shadow = outline(look, feet, new Vector3f(HEIGHT * 0.5f, HEIGHT, 1));
        SkillVfx.showOnlyTo(shadow, viewer);
        later(1, () -> SkillModel.pose(shadow, new Vector3f(), new Vector3f(0.05f, HEIGHT, 1), new Quaternionf(), ticks));
        later(ticks + 1, shadow::remove);
    }

    static Location chest(Location feet) {
        return feet.clone().add(0, HEIGHT / 2, 0);
    }

    private static ItemDisplay spawn(SkillLook look, Location feet, Vector3f size, Quaternionf turn) {
        return SkillModel.spawn(look, chest(feet), ShadowBaseSpell.THEME, "silhouette_0", size, turn);
    }

    private static void tear(ItemDisplay shadow) {
        if (shadow.isValid()) shadow.setItemStack(SkillModel.item(ShadowBaseSpell.THEME, "silhouette_1"));
    }

    private static Quaternionf facing(Vector way) {
        Vector flat = way.clone().setY(0);
        if (flat.lengthSquared() < 0.01) flat = new Vector(0, 0, 1);
        return SkillVfx.projectileRotation(flat.rotateAroundY(Math.PI / 2));
    }

    private static void later(int ticks, Runnable action) {
        Bukkit.getScheduler().runTaskLater(Spellbook.getInstance().getImplementer(), action, ticks);
    }
}
