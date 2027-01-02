package de.erethon.spellbook.combat;

import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.spells.SpellbookBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillSound;
import org.bukkit.Bukkit;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * How hard a hit feels. It holds both sides for a moment, bends or throws the target and tells the caster what the hit did.
 * It never changes damage. What the hit looks like is up to the skill.
 */
public enum Impact {

    /** Quick and repeated hits. */
    LIGHT(0, 7, 0, 0, 0),
    /** The usual skill. */
    MEDIUM(1, 13, 0.15, 0.02, 0),
    /** Blows that were wound up, and the end of a series. */
    HEAVY(2, 21, 0.45, 0.16, 0.004),
    /** Ultimates and what a player worked towards for long. */
    HUGE(3, 30, 0.8, 0.3, 0.007);

    /** A caster who hits again and again is not held every time. */
    private static final int CASTER_GAP_TICKS = 6;
    /** Somebody who throws or casts from afar does not feel the blow in the own arm. */
    private static final double ARM_REACH = 6;
    private static final int SLOW_TICKS = 2;

    private static final Map<UUID, Integer> LAST_HELD = new HashMap<>();
    private static final Map<UUID, Integer> LAST_HEARD = new HashMap<>();

    final int stopTicks;
    final double bend;
    final double push;
    final double lift;
    final double nudge;

    Impact(int stopTicks, double bend, double push, double lift, double nudge) {
        this.stopTicks = stopTicks;
        this.bend = bend;
        this.push = push;
        this.lift = lift;
        this.nudge = nudge;
    }

    /** For skills that only say how large a hit looks. */
    public static @NotNull Impact ofSize(float size) {
        return size >= 1.5f ? HEAVY : size >= 1 ? MEDIUM : LIGHT;
    }

    /**
     * Call it after the damage, and only if the target lost health.
     *
     * @param way   the direction of the blow
     * @param skill the skill that waits together with its caster, or null for a weapon hit
     */
    public void land(@NotNull LivingEntity caster, @NotNull LivingEntity target, @NotNull Vector way, @Nullable SpellbookBaseSpell skill) {
        boolean dead = target.isDead() || target.getHealth() <= 0;
        boolean boss = BossControl.apply(caster, target, 0);
        boolean close = caster.getWorld() == target.getWorld()
                && caster.getLocation().distanceSquared(target.getLocation()) <= Math.pow(ARM_REACH + target.getWidth() / 2, 2);
        if (!dead) {
            Reactions reactions = Spellbook.getInstance().getReactions();
            // A blow from above still bends somebody away from whoever dealt it.
            Vector from = target.getLocation().toVector().subtract(caster.getLocation().toVector());
            reactions.bend(target, Math.hypot(way.getX(), way.getZ()) < 0.1 ? from : way, boss ? bend * 0.35 : bend);
            // A boss that stops in the middle of a leap would never arrive.
            if (!boss) {
                if (!Spellbook.getInstance().getOpenings().hold(caster, target)) reactions.push(caster, target, way, push, lift);
                if (holdsBody(target)) Spellbook.getInstance().getHitStop().hold(target, stopTicks);
            }
        }
        if (close && stopTicks > 0 && isFirst(LAST_HELD, caster, CASTER_GAP_TICKS)) {
            if (skill != null && CombatFeel.current().hitStop()) skill.pause(stopTicks);
            if (holdsBody(caster)) Spellbook.getInstance().getHitStop().hold(caster, stopTicks);
            if (caster instanceof Player player) {
                if (nudge > 0) Telegraph.nudge(player, way, nudge);
                if (this == HUGE) Spellbook.getInstance().getHitStop().slow(player, SLOW_TICKS);
            }
        }
        if (caster instanceof Player && CombatFeel.current().confirmSounds() && (dead || isFirst(LAST_HEARD, caster, 1))) {
            SkillSound.playTo(caster, dead ? "impact/kill" : ordinal() >= HEAVY.ordinal() ? "impact/strong" : "impact/hit",
                    dead ? 0.9f : this == LIGHT ? 0.45f : 0.65f, 1);
        }
    }

    /** Players move on their own client. Short stops would only make them stumble. */
    private boolean holdsBody(LivingEntity entity) {
        return !(entity instanceof Player) || ordinal() >= HEAVY.ordinal();
    }

    private static boolean isFirst(Map<UUID, Integer> last, LivingEntity caster, int gap) {
        int now = Bukkit.getCurrentTick();
        Integer before = last.get(caster.getUniqueId());
        if (before != null && now - before < gap) return false;
        last.put(caster.getUniqueId(), now);
        return true;
    }

    static void forget(UUID id) {
        LAST_HELD.remove(id);
        LAST_HEARD.remove(id);
    }
}
