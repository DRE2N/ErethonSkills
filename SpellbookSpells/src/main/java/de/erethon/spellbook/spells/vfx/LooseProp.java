package de.erethon.spellbook.spells.vfx;

import de.erethon.spellbook.Spellbook;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** Models of traits and counters, which have no running skill that ticks them. */
public final class LooseProp {

    private LooseProp() {
    }

    /**
     * @param ticks  it goes away after this time at the latest
     * @param frame called every tick to move it. It goes away as soon as this returns false.
     */
    public static @NotNull SkillProp show(@NotNull SkillLook look, @NotNull String id, @NotNull Location place, double size, int ticks,
                                          @Nullable Predicate<SkillProp> frame) {
        SkillProp prop = SkillProp.show(look, id, place, size, null);
        new BukkitRunnable() {
            private int age;

            @Override
            public void run() {
                if (++age <= ticks && (frame == null || frame.test(prop)) && prop.tick()) return;
                prop.end();
                cancel();
            }
        }.runTaskTimer(Spellbook.getInstance().getImplementer(), 1, 1);
        return prop;
    }

    /**
     * @param way   it looks this way from the start
     * @param holds it goes away as soon as this is no longer true
     * @param frame moves it, once in each tick
     */
    public static @NotNull SkillProp show(@NotNull SkillLook look, @NotNull String id, @NotNull Location place, double size, @NotNull Vector way, int ticks,
                                          @NotNull BooleanSupplier holds, @NotNull Consumer<SkillProp> frame) {
        SkillProp prop = show(look, id, place, size, ticks, model -> {
            if (!holds.getAsBoolean()) return false;
            frame.accept(model);
            return true;
        });
        prop.turn(way);
        return prop;
    }

    /** It stays where it is and looks this way. */
    public static @NotNull SkillProp show(@NotNull SkillLook look, @NotNull String id, @NotNull Location place, double size, @NotNull Vector way, int ticks) {
        return show(look, id, place, size, way, ticks, () -> true, prop -> {
        });
    }

    /** @return whether somebody is still there to carry a model in this world */
    public static boolean carries(@NotNull LivingEntity bearer, @NotNull Location place) {
        return bearer.isValid() && !bearer.isDead() && bearer.getWorld() == place.getWorld();
    }
}
