package de.erethon.spellbook.spells.assassin.shadow;

import org.bukkit.Bukkit;
import org.bukkit.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Moments in which a Shadow strikes as if from behind, wherever they stand: out of the cloak, or after a jump through an enemy. */
public final class Unseen {

    /** @param enemy the only one it counts for, or null for everybody */
    private record Moment(@Nullable UUID enemy, int until) {
    }

    private static final Map<UUID, Moment> MOMENTS = new HashMap<>();

    private Unseen() {
    }

    static void grant(LivingEntity caster, @Nullable LivingEntity enemy, int ticks) {
        int now = Bukkit.getCurrentTick();
        MOMENTS.values().removeIf(moment -> moment.until < now);
        MOMENTS.put(caster.getUniqueId(), new Moment(enemy == null ? null : enemy.getUniqueId(), now + ticks));
    }

    public static boolean isFrom(LivingEntity caster, LivingEntity enemy) {
        Moment moment = MOMENTS.get(caster.getUniqueId());
        return moment != null && moment.until >= Bukkit.getCurrentTick() && (moment.enemy == null || moment.enemy.equals(enemy.getUniqueId()));
    }

    /** Only the first blow is unseen. It still counts for everything that asks in this tick. */
    public static void spend(LivingEntity caster) {
        MOMENTS.computeIfPresent(caster.getUniqueId(), (id, moment) -> new Moment(moment.enemy, Math.min(moment.until, Bukkit.getCurrentTick())));
    }
}
