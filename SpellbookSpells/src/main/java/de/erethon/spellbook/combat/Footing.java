package de.erethon.spellbook.combat;

import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellEffect;
import de.erethon.spellbook.effects.StabilityEffect;
import de.erethon.spellbook.spells.vfx.FlatSign;
import de.erethon.spellbook.spells.vfx.SkillLook;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.utils.SpellbookCommonMessages;
import de.erethon.spellbook.utils.SpellbookFeedback;
import org.bukkit.Bukkit;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BiPredicate;

/**
 * What keeps somebody standing when an enemy wants to move or hold them: a dodge, Stability, and for players that they
 * were already thrown around long enough.
 */
public final class Footing {

    /** Weaker pushes are only the weight of a hit. Stability swallows them without losing a stack. */
    private static final double NUDGE = 0.35;
    /** One skill often pulls in every tick or pushes and stuns at once. That costs one stack, up to this long. */
    private static final int SAME_SKILL_GAP = 10, SAME_SKILL_TICKS = 40;

    /** How long one player was moved by enemies. It knows nothing of the server, only ticks. */
    static final class Tossed {
        private static final int FIRST = 8, GAP = 10, FORGOTTEN = 60, ENOUGH = 40, RELIEF = 60;
        static final double WEAKENED = 0.5;

        private int moved;
        private int last = -FORGOTTEN;
        private int relievedUntil;

        /** @return how much of the push arrives */
        double share(int now) {
            if (now < relievedUntil) return WEAKENED;
            int since = now - last;
            if (since >= FORGOTTEN) moved = 0;
            moved += since < GAP ? since : FIRST;
            last = now;
            if (moved >= ENOUGH) {
                relievedUntil = now + RELIEF;
                moved = 0;
            }
            return 1;
        }
    }

    private record Held(UUID caster, int since, int last) {
    }

    private static final Map<LivingEntity, Held> HELD = new WeakHashMap<>();
    private static final Map<LivingEntity, Tossed> TOSSED = new WeakHashMap<>();
    private static BiPredicate<LivingEntity, Boolean> dodging = (target, avoided) -> false;

    private Footing() {
    }

    /** @param dodging asked with the target and whether the dodge just avoided something that should be shown */
    public static void dodgedBy(@NotNull BiPredicate<LivingEntity, Boolean> dodging) {
        Footing.dodging = dodging;
    }

    public static boolean isDodging(@NotNull LivingEntity target) {
        return dodging.test(target, false);
    }

    /** @return what is left of the push, or null if the target stays where it is */
    public static @Nullable Vector arriving(@Nullable LivingEntity caster, @NotNull LivingEntity target, @NotNull Vector velocity) {
        if (caster == null || caster == target || Spellbook.isAlly(caster, target)) return velocity;
        double strength = velocity.length();
        if (dodging.test(target, strength >= NUDGE)) return null;
        if (strength < NUDGE) return stability(target) == null ? velocity : null;
        if (withstands(caster, target)) return null;
        if (!(target instanceof Player)) return velocity;
        double share = TOSSED.computeIfAbsent(target, known -> new Tossed()).share(Bukkit.getCurrentTick());
        return share == 1 ? velocity : velocity.clone().multiply(share);
    }

    /**
     * Whether Stability holds against a control of that caster. It costs one stack for each skill.
     */
    public static boolean withstands(@Nullable LivingEntity caster, @NotNull LivingEntity target) {
        if (caster == target) return false;
        int now = Bukkit.getCurrentTick();
        UUID from = caster == null ? null : caster.getUniqueId();
        Held held = HELD.get(target);
        if (held != null && from != null && from.equals(held.caster) && now - held.last <= SAME_SKILL_GAP && now - held.since <= SAME_SKILL_TICKS) {
            HELD.put(target, new Held(from, held.since, now));
            return true;
        }
        StabilityEffect stability = stability(target);
        if (stability == null) return false;
        stability.setStacks(stability.getStacks() - 1);
        HELD.put(target, new Held(from, now, now));
        show(caster, target);
        return true;
    }

    private static @Nullable StabilityEffect stability(LivingEntity target) {
        for (SpellEffect effect : target.getEffects()) {
            if (effect instanceof StabilityEffect stability && stability.getStacks() > 0) return stability;
        }
        return null;
    }

    /** Both sides have to see why nothing happened. */
    private static void show(@Nullable LivingEntity caster, LivingEntity target) {
        SkillLook look = SkillLook.painted(target);
        FlatSign.flare(look, target.getLocation().add(0, target.getHeight() * 0.55, 0), "guardian", "shield", 1.5f, 6);
        SkillModel.ring(look, target.getLocation().add(0, 0.1, 0), new Vector(0, 1, 0), "guardian", 2.2f, 0.8f, 6);
        SkillSound.play(target, "guardian/block", 0.8f, 0.8f);
        if (caster != null) SpellbookFeedback.send(caster, SpellbookCommonMessages.TARGET_STEADY);
    }
}
