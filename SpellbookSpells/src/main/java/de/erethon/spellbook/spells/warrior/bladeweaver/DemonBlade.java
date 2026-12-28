package de.erethon.spellbook.spells.warrior.bladeweaver;

import de.erethon.spellbook.spells.vfx.SkillLook;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** The sword of the demon, which falls from the sky and stays in the ground for a moment. */
final class DemonBlade {

    private static final int STUCK_TICKS = 14;

    private DemonBlade() {
    }

    /** @param fallTicks when it hits the ground */
    static void fall(SkillLook look, Location ground, float size, int fallTicks, double yaw) {
        String theme = BladeweaverBaseSpell.THEME;
        // The tip points down.
        Quaternionf rotation = new Quaternionf().rotateY((float) -yaw).rotateZ((float) -Math.PI / 2);
        float rise = size * 0.36f;
        Location middle = ground.clone().add(0, rise, 0);
        ItemDisplay blade = SkillModel.spawn(look, middle, theme, "greatsword", new Vector3f(0.01f), rotation);
        ItemDisplay gate = SkillModel.spawn(look, ground.clone().add(0, size * 1.35, 0), theme, "portal", new Vector3f(0.1f), rotation);
        SkillModel.pose(blade, new Vector3f(0, size, 0), new Vector3f(0.01f), rotation, 0);
        later(1, () -> {
            SkillModel.pose(blade, new Vector3f(0, size, 0), new Vector3f(size, size * 1.3f, size * 1.3f), rotation, Math.max(1, fallTicks - 4));
            SkillModel.pose(gate, new Vector3f(), new Vector3f(size * 0.9f), new Quaternionf(rotation).rotateX(1.4f), Math.max(1, fallTicks - 4));
        });
        later(Math.max(2, fallTicks - 3), () -> SkillModel.pose(blade, new Vector3f(), new Vector3f(size, size * 1.3f, size * 1.3f), rotation, 3));
        later(fallTicks + 2, () -> SkillModel.pose(gate, new Vector3f(), new Vector3f(0.01f), new Quaternionf(rotation).rotateX(3f), 6));
        later(fallTicks + STUCK_TICKS, () -> SkillModel.pose(blade, new Vector3f(0, -size * 0.6f, 0), new Vector3f(size, 0.01f, 0.01f), rotation, 7));
        later(fallTicks + STUCK_TICKS + 8, () -> {
            blade.remove();
            gate.remove();
        });
    }

    static void impact(SkillLook look, Location ground, float radius) {
        String theme = BladeweaverBaseSpell.THEME;
        Location low = ground.clone().add(0, 0.25, 0);
        SkillSound.play(ground, "bladeweaver/impact", 1.6f, 1.15f - 0.04f * radius);
        SkillModel.ring(look, low, new Vector(0, 1, 0), theme, 0.6f, radius * 2.4f, 11);
        SkillModel.ring(look, low.clone().add(0, 0.7, 0), new Vector(0, 1, 0), theme, 0.4f, radius * 1.6f, 8);
        SkillModel.scatter(look, low, new Vector(0, 1, 0), theme, "shard", 18, radius, 0.9, 0.9f, 12);
        ItemDisplay flare = SkillModel.spawn(look, low.clone().add(0, 0.6, 0), theme, "flare", radius * 1.5f);
        flare.setBillboard(Display.Billboard.CENTER);
        later(1, () -> SkillModel.pose(flare, new Vector3f(), new Vector3f(0.01f), new Quaternionf(), 7));
        later(8, flare::remove);
    }

    private static void later(int ticks, Runnable action) {
        Bukkit.getScheduler().runTaskLater(Spellbook.getInstance().getImplementer(), action, ticks);
    }
}
