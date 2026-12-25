package de.erethon.spellbook.utils;

import de.erethon.spellbook.Spellbook;
import org.bukkit.entity.LivingEntity;
import org.bukkit.scheduler.BukkitRunnable;

/** Takes the fall damage out of a jump that a skill caused. */
public final class SafeLanding {

    private static final int LONGEST_FLIGHT = 200;
    /** The creature still stands on the ground when the skill throws it into the air. */
    private static final int TAKE_OFF = 5;

    private SafeLanding() {
    }

    public static void grant(LivingEntity entity) {
        new BukkitRunnable() {
            private int age;

            @Override
            public void run() {
                if (!entity.isValid() || age++ > LONGEST_FLIGHT || age > TAKE_OFF && entity.isOnGround()) {
                    cancel();
                    return;
                }
                entity.setFallDistance(0);
            }
        }.runTaskTimer(Spellbook.getInstance().getImplementer(), 0L, 1L);
    }
}
