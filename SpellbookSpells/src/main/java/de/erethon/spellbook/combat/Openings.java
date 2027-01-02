package de.erethon.spellbook.combat;

import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.spells.vfx.SkillLook;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Map;

/**
 * Moments in which an enemy is open: in the air, or thrown off balance. Every discipline can make them and use them, also
 * those of allies. In the air, hits hold both sides up. Off balance, the next finisher hits harder. Neither of them
 * takes control of anybody, so a player who is open can still answer.
 */
public final class Openings {

    private static final int OFF_BALANCE_TICKS = 40;
    /** Nobody lands earlier than this, but the client still says that they stand. */
    private static final int LIFT_OFF_TICKS = 5;
    private static final int LONGEST_FLIGHT = 80;
    /** After they landed, players cannot be held up again for this long. */
    private static final int PLAYER_REST_TICKS = 80;
    private static final int CUE_TICKS = 8;
    private static final double HOLD_SPEED = 0.3, HOLD_LOSS = 0.025, PLAYER_HOLD_SPEED = 0.24;
    private static final double SLAM_SPEED = -1.1;
    private static final String THEME = "swordstorm";

    private static final class Flight {
        private int since;
        private int holds;
        private LivingEntity slammedBy;
        private Impact slam;
    }

    private final Map<LivingEntity, Flight> flights = new HashMap<>();
    private final Map<LivingEntity, Integer> offBalance = new HashMap<>();
    private final Map<LivingEntity, Integer> restUntil = new HashMap<>();
    private int now;

    Openings() {
    }

    /** Call it when a skill threw somebody up, after the push. Bosses never fly. */
    public void launched(@NotNull LivingEntity caster, @NotNull LivingEntity target) {
        if (target.isDead() || BossControl.apply(caster, target, 0)) return;
        Flight flight = new Flight();
        flight.since = now;
        flights.put(target, flight);
    }

    public boolean isAirborne(@NotNull LivingEntity target) {
        return flights.containsKey(target);
    }

    /** How often somebody was already held up in this flight. */
    public int holds(@NotNull LivingEntity target) {
        Flight flight = flights.get(target);
        return flight == null ? 0 : flight.holds;
    }

    /**
     * Keeps an enemy in the air, and a caster who is up there as well. Each time holds a little less. {@link Impact} calls
     * it for every hit.
     *
     * @return whether the target is in the air and stays there. Other pushes would tear the two apart
     */
    boolean hold(LivingEntity caster, LivingEntity target) {
        Flight flight = flights.get(target);
        if (flight == null || flight.slam != null) return false;
        boolean player = target instanceof Player;
        int most = player ? CombatFeel.current().airHoldsPlayers() : CombatFeel.current().airHolds();
        if (flight.holds >= most || player && restUntil.getOrDefault(target, 0) > now) return true;
        flight.holds++;
        double speed = player ? PLAYER_HOLD_SPEED : HOLD_SPEED - HOLD_LOSS * flight.holds;
        Vector velocity = target.getVelocity();
        // What already rises fast, such as somebody who was launched a moment ago, is not slowed down.
        if (velocity.getY() < speed) Spellbook.push(caster, target, velocity.multiply(0.4).setY(speed));
        if (!caster.isOnGround() && caster.getLocation().distanceSquared(target.getLocation()) < 25 && caster.getVelocity().getY() < speed) {
            caster.setVelocity(caster.getVelocity().multiply(0.4).setY(speed));
        }
        if (caster instanceof Player) SkillSound.playTo(caster, "impact/hit", 0.5f, 1 + 0.08f * flight.holds);
        return true;
    }

    /**
     * Strikes somebody out of the air. They hit the ground with an impact and are off balance. Does nothing to
     * whoever stands.
     */
    public boolean slam(@NotNull LivingEntity caster, @NotNull LivingEntity target, @NotNull Impact strength) {
        Flight flight = flights.get(target);
        if (flight == null || flight.slam != null || target.isDead()) return false;
        flight.slam = strength;
        flight.slammedBy = caster;
        Spellbook.push(caster, target, new Vector(0, target instanceof Player ? SLAM_SPEED * 0.6 : SLAM_SPEED, 0));
        return true;
    }

    /** Opens an enemy for the next finisher of anybody. Bosses are never off balance, their break bar stands for it. */
    public void throwOff(@NotNull LivingEntity caster, @NotNull LivingEntity target) {
        if (target.isDead() || BossControl.apply(caster, target, 0)) return;
        boolean fresh = offBalance.put(target, now + OFF_BALANCE_TICKS) == null;
        if (!fresh) return;
        SkillSound.play(target, "impact/opening", 0.8f, 1);
        show(caster, target);
    }

    public boolean isOffBalance(@NotNull LivingEntity target) {
        return offBalance.containsKey(target);
    }

    /**
     * For skills that end a combo. Call it before the damage.
     *
     * @return what the damage is multiplied with. More than 1 if the target was open, and then no longer is
     */
    public double finish(@NotNull LivingEntity caster, @NotNull LivingEntity target) {
        if (offBalance.remove(target) == null) {
            if (!isAirborne(target)) BossControl.apply(caster, target, 15);
            return 1;
        }
        SkillSound.play(target, "impact/finisher", 1, 1);
        CombatFeel feel = CombatFeel.current();
        return 1 + (target instanceof Player ? feel.finisherBonusPlayers() : feel.finisherBonus());
    }

    void tick() {
        now++;
        offBalance.entrySet().removeIf(entry -> {
            LivingEntity target = entry.getKey();
            if (entry.getValue() <= now || !target.isValid() || target.isDead()) return true;
            if ((entry.getValue() - now) % CUE_TICKS == 0) show(target, target);
            return false;
        });
        flights.entrySet().removeIf(entry -> isOver(entry.getKey(), entry.getValue()));
        restUntil.values().removeIf(until -> until <= now);
    }

    private boolean isOver(LivingEntity target, Flight flight) {
        if (!target.isValid() || target.isDead()) return true;
        int age = now - flight.since;
        boolean landed = age >= LIFT_OFF_TICKS && target.isOnGround() || target.isInWater();
        if (!landed && age < LONGEST_FLIGHT) return false;
        if (target instanceof Player && flight.holds > 0) restUntil.put(target, now + PLAYER_REST_TICKS);
        if (landed && flight.slam != null) crash(target, flight);
        return true;
    }

    private void crash(LivingEntity target, Flight flight) {
        LivingEntity caster = flight.slammedBy;
        SkillLook look = new SkillLook(caster, false);
        Location ground = target.getLocation().add(0, 0.15, 0);
        SkillModel.scatter(look, ground, new Vector(0, 1, 0), "vanguard", "rock_0", 6, 1.4, 0.8, 0.4f, 10);
        SkillModel.ring(look, ground, new Vector(0, 1, 0), "vanguard", 0.5f, 4, 8);
        SkillSound.play(target, "vanguard/crush", 0.9f, 1);
        flight.slam.land(caster, target, new Vector(0, -1, 0), null);
        throwOff(caster, target);
    }

    /** A ring that breaks around the middle of the body. Everybody sees it, as allies can use the opening. */
    private static void show(LivingEntity caster, LivingEntity target) {
        Location middle = target.getLocation().add(0, target.getHeight() * 0.6, 0);
        float size = (float) Math.max(1, target.getWidth()) * 1.5f;
        SkillModel.ring(new SkillLook(caster, true), middle, new Vector(0, 1, 0), THEME, size, size * 1.15f, CUE_TICKS);
    }

    void forget(LivingEntity entity) {
        flights.remove(entity);
        offBalance.remove(entity);
        restUntil.remove(entity);
    }
}
