package de.erethon.spellbook.spells.warrior.bladeweaver;

import de.erethon.spellbook.spells.warrior.HeldBlade;
import de.erethon.spellbook.spells.vfx.Portal;
import org.jetbrains.annotations.Nullable;
import org.bukkit.inventory.ItemStack;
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

/** The weapon of the caster, many times larger: it falls out of a portal in the sky and stays in the ground for a moment. */
final class DemonBlade {

    private static final int STUCK_TICKS = 14;
    /** So long after the start of its fall the tip is in the ground. */
    private static final int DROP_TICKS = 3;
    private static final Vector DOWN = new Vector(0, -1, 0);

    private DemonBlade() {
    }

    /**
     * @param size      how long the blade is, in blocks
     * @param fallTicks when it hits the ground
     */
    static void fall(SkillLook look, Location ground, float size, int fallTicks, @Nullable ItemStack weapon, String theme) {
        double scale = size / HeldBlade.TIP, top = size + 1;
        Portal.open(look, ground.clone().add(0, top, 0), DOWN, theme, size * 0.65f, fallTicks + 1);
        later(Math.max(1, fallTicks - DROP_TICKS - 1), () -> {
            // It is small in the portal and grows on its way, as if it came from far away.
            HeldBlade blade = new HeldBlade(look, ground, weapon, theme, "greatsword", new Vector(0, top, 0), scale * 0.3, DOWN, 0);
            later(1, () -> blade.pose(new Vector(0, size * 0.85, 0), scale, DOWN, 0, DROP_TICKS));
            blade.removeAfter(DROP_TICKS + 1 + STUCK_TICKS);
        });
    }

    static void impact(SkillLook look, Location ground, float radius, String theme) {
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
