package de.erethon.spellbook.spells.warrior.vanguard;

import de.erethon.spellbook.spells.warrior.HeldBlade;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import org.joml.Vector3f;
import org.bukkit.entity.ItemDisplay;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.Combo;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.spells.Recastable;
import de.erethon.spellbook.spells.vfx.HeldWeapon;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.util.Vector;

import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import org.joml.Quaternionf;

/**
 * The first press lifts the axe, the second lets it fall, but not before its first step. On the way up it passes three steps that can be heard and seen, and
 * each makes the blow heavier. Right on the last one it is heaviest. A dodge does not end the lift. Missing health and all
 * Momentum make the blow heavier as well. A kill gives part of the Momentum back and the blow goes on through the ground to
 * the next enemy.
 */
public class ExecutionersSwing extends VanguardBaseSpell implements Recastable {

    private static final int STEPS = 3;
    private static final double AXE_SIZE = 1.28;
    /** Where the rings sit on the shaft, and where all of them meet at the blade. As a share of its length. */
    private static final double[] RINGS = {0.24, 0.44, 0.64};
    private static final double BLADE = 0.82;
    private static final int LOCK_TICKS = 3;
    private static final int FALL_TICKS = 2;
    private static final int CRACK_TICKS_PER_BLOCK = 1;
    private static final int MOST_PASSES = 3;
    private static final int CRACK_COOLS = 28;
    private static final NamespacedKey LIFTED_KEY = new NamespacedKey("spellbook", "executioners_swing");

    private final double range = data.getDouble("range", 4);
    private final int windup = Math.max(4, data.getInt("channelTicks", 14));
    private final int stepTicks = Math.max(2, data.getInt("stepTicks", 6));
    private final int trueTicks = Math.max(1, data.getInt("trueTicks", 5));
    private final int holdTicks = Math.max(0, data.getInt("holdTicks", 40));
    private final double firstShare = data.getDouble("firstShare", 0.4);
    private final double trueCharge = data.getDouble("trueCharge", 1.3);
    private final double liftedSlow = Math.clamp(data.getDouble("liftedSlow", 0.35), 0, 0.9);
    private final double passRange = data.getDouble("passRange", 8);
    private final double passShare = data.getDouble("passShare", 0.6);
    private final double missingHealthMultiplier = data.getDouble("missingHealthMultiplier", 2);
    private final double momentumDamagePerStack = data.getDouble("momentumDamagePerStack", 0.15);
    private final int momentumPerStack = Math.max(1, data.getInt("momentumPerStack", 10));
    private final double playerMissingHealthMultiplier = data.getDouble("playerMissingHealthMultiplier", 0.8);
    private final double playerMomentumPerStack = data.getDouble("playerMomentumPerStack", 0.05);
    private final double playerMomentumMost = data.getDouble("playerMomentumMost", 0.4);
    private final double mostDamage = data.getDouble("mostDamage", 3);
    private final double mostPlayerDamage = data.getDouble("mostPlayerDamage", 1.8);
    private final int momentumOnKill = data.getInt("momentumOnKill", 50);

    private HeldBlade axe;
    private final ItemDisplay[] rings = new ItemDisplay[STEPS];
    private Telegraph warning;
    private boolean lifted;
    /** How long the axe is already up. An axe out of the ground starts on the first step. */
    private int charge;
    private int fallsAt = -1;
    private double share;
    private boolean exact;
    /** Pressed before the first step. The axe falls as soon as it is reached. */
    private boolean early;

    public ExecutionersSwing(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = STEPS * stepTicks + trueTicks + holdTicks + 100;
    }

    /* A stun ends the lift, but a dodge does not, and other skills do not wait for it. */

    @Override
    public boolean isCasting() {
        return lifted && !isInterrupted() && !shouldRemove();
    }

    @Override
    protected boolean onPrecast() {
        return super.onPrecast() && (caster instanceof Player || aimed(range, 30) != null);
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        if (pullAxe()) charge = stepTicks;
        lifted = true;
        slowDown(true);
        axe = trackVfx(new HeldBlade(look, shoulder(), HeldWeapon.of(caster), THEME, "axe", AXE_SIZE, shaft(-0.1), -Math.PI / 2));
        caster.swingMainHand();
        SkillSound.play(caster, "vanguard/lift", 1f, 1.1f);
        if (charge > 0) showStep(1);
        LivingEntity enemy = caster instanceof Player ? null : aimed(range, 30);
        if (enemy != null) warning = telegraphCircle(enemy.getLocation(), 1.4).charge(windup).gather().follow(enemy).show();
        return true;
    }

    private int steps() {
        return Math.min(STEPS, charge / stepTicks);
    }

    /** At the right shoulder, so that the axe stands beside the view and not in it. */
    private Location shoulder() {
        Vector way = facing();
        Location at = caster.getLocation().add(-way.getZ() * 0.75, caster.getHeight() * 0.7, way.getX() * 0.75).add(way.multiply(1.1));
        at.setRotation(0, 0);
        return at;
    }

    /** @param ahead how far the axe leans from straight up to the front, in radians */
    private Vector shaft(double ahead) {
        return facing().multiply(Math.sin(ahead)).setY(Math.cos(ahead));
    }

    private void lean(double ahead, double size, int ticks) {
        // Past straight up the blade would turn around, as its back becomes its front.
        axe.pose(new Vector(), size, shaft(ahead), ahead < 0 ? -Math.PI / 2 : Math.PI / 2, ticks);
    }

    /** A ring for every step. In the window of the strongest blow they are one at the blade, and they fall apart after it. */
    private void showRings(Location grip, double ahead, double size) {
        int full = charge - STEPS * stepTicks;
        boolean exact = full >= 0 && full <= trueTicks;
        Vector shaft = shaft(ahead);
        Quaternionf rotation = SkillVfx.projectileRotation(shaft);
        for (int i = 0; i < STEPS; i++) {
            if (rings[i] == null) continue;
            // All of them are white for exactly as long as the window is open.
            if (full == 0 || full == trueTicks + 1) rings[i].setItemStack(SkillModel.item(THEME, "lock_" + (exact ? STEPS - 1 : i)));
            SkillVfx.move(rings[i], grip);
            double at = (exact ? BLADE : RINGS[i]) * HeldBlade.TIP * size;
            // It slams around the shaft from outside.
            int age = Math.max(0, charge - (i + 1) * stepTicks);
            double wide = exact ? 1.5 - 0.18 * i + 0.12 * (charge % 2) : full > trueTicks ? 0.5 : age < LOCK_TICKS ? 1.5 - 0.25 * age : 0.8;
            SkillModel.pose(rings[i], shaft.clone().multiply(at).toVector3f(), new Vector3f(exact ? 1.6f : 1.1f, (float) wide, (float) wide), rotation, 1);
        }
    }

    private void dropRings() {
        for (int i = 0; i < STEPS; i++) {
            if (rings[i] != null) rings[i].remove();
            rings[i] = null;
        }
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (fallsAt >= 0) {
            if (!lifted) return;
            if (currentTicks >= fallsAt) strike();
            else lean(0.7, exact ? 2.4 : 2, 1);
            return;
        }
        if (!lifted) return;
        if (!caster.isValid() || caster.isDead()) {
            endSpell();
            return;
        }
        int before = steps();
        charge++;
        if (steps() > before) showStep(steps());
        double done = Math.min(1, charge / (double) (STEPS * stepTicks));
        double size = AXE_SIZE + 0.16 * steps() + 0.16 * done;
        // A short jolt on every step.
        double jolt = charge % stepTicks < 2 && charge <= STEPS * stepTicks + 1 ? 0.12 : 0;
        Location grip = shoulder().add(0, 0.15 * done + jolt, 0);
        double ahead = -0.1 - 0.5 * done;
        axe.move(grip);
        lean(ahead, size, 1);
        showRings(grip, ahead, size);
        if (!(caster instanceof Player)) {
            if (currentTicks >= windup) release(1, false);
        } else if (early && steps() > 0) {
            letFall();
        } else if (charge >= STEPS * stepTicks + trueTicks + holdTicks) {
            release(1, false);
        } else if (charge == STEPS * stepTicks + trueTicks + 1) {
            SkillSound.playTo(caster, "vanguard/draw", 0.5f, 0.7f);
        }
    }

    private void showStep(int step) {
        boolean last = step == STEPS;
        for (int i = 0; i < step; i++) {
            // An axe out of the ground may skip a step.
            if (rings[i] == null) rings[i] = trackVfx(SkillModel.spawn(look, shoulder(), THEME, "lock_" + i, new Vector3f(0.05f), new Quaternionf()));
        }
        int momentum = caster.getEnergy() / momentumPerStack;
        Location at = shoulder().add(0, 1.1, 0);
        SkillModel.scatter(look, at, new Vector(0, 1, 0), THEME, momentum >= 5 ? "star" : "shard", 2 + step, 0.9, 0.8, 0.35f, 7);
        if (last) SkillModel.pop(look, at, THEME, "flare", 0.5f, 2.2f, trueTicks + 1);
        SkillSound.play(caster, "vanguard/full", 0.5f + 0.15f * step, 0.7f + 0.2f * step);
        if (last) SkillSound.playTo(caster, "vanguard/execute", 0.5f, 1.5f);
    }

    /* The blow */

    @Override
    public boolean recast() {
        if (!lifted) return false;
        // The same press twice is no blow.
        if (fallsAt >= 0 || currentTicks < 3) return true;
        if (steps() == 0) early = true;
        else letFall();
        return true;
    }

    private void letFall() {
        Combo.note(caster, getClass());
        boolean full = steps() == STEPS;
        double lifted = (charge - stepTicks) / (double) ((STEPS - 1) * stepTicks);
        release(full ? 1 : firstShare + (1 - firstShare) * lifted, full && charge <= STEPS * stepTicks + trueTicks);
    }

    @Override
    public Recast recastState() {
        return !lifted || fallsAt >= 0 || early ? Recast.OVER : currentTicks >= 3 ? Recast.READY : Recast.SOON;
    }

    private void release(double share, boolean exact) {
        this.share = share;
        this.exact = exact;
        fallsAt = currentTicks + FALL_TICKS;
        target = aimedStep(range, 35);
        caster.swingMainHand();
        Vector way = facing();
        dropRings();
        if (exact) SkillModel.pop(look, shoulder().add(0, 1.8, 0), THEME, "star", 0.8f, 2.2f, 5);
        lean(0.05, exact ? 2.4 : 2, 1);
        SkillSound.play(caster, "vanguard/swing", 1.1f, exact ? 0.7f : 0.9f);
        if (target == null) stride(way, 0.35);
    }

    private void strike() {
        lifted = false;
        slowDown(false);
        keepAliveTicks = currentTicks + 6;
        lean(2.1, exact ? 2.4 : 2, 2);
        after(5, axe::remove);
        Vector way = target == null ? facing() : target.getLocation().toVector().subtract(caster.getLocation().toVector()).setY(0);
        way = way.lengthSquared() < 1.0E-4 ? facing() : way.normalize();
        boolean reached = target != null && target.isValid() && !target.isDead() && target.getWorld() == caster.getWorld()
                && caster.getLocation().distance(target.getLocation()) <= range + 1.5 + target.getWidth() / 2 && caster.hasLineOfSight(target);
        int momentum = caster.getEnergy() / momentumPerStack;
        float heavy = (float) (0.7 + 0.3 * share + 0.06 * momentum + (exact ? 0.25 : 0));
        Location at = reached ? target.getLocation() : floor(caster.getLocation().add(way.clone().multiply(2.2)));
        crater(at, way, heavy);
        if (!reached) {
            // Nobody was there, so the Momentum stays.
            SkillSound.play(at, "vanguard/slam", 1f, 1f);
            return;
        }
        double missing = 1 - target.getHealth() / target.getMaxHealth();
        // Against players Momentum alone is not enough, they have to be hurt.
        double bonus = target instanceof Player
                ? Math.min(mostPlayerDamage, 1 + playerMissingHealthMultiplier * missing + Math.min(playerMomentumMost, playerMomentumPerStack * momentum))
                : Math.min(mostDamage, 1 + missingHealthMultiplier * missing + momentumDamagePerStack * momentum);
        double factor = bonus * share * (exact ? trueCharge : 1);
        double blow = factor * finisher(target);
        if (!axeHit(target, blow)) {
            return;
        }
        caster.setEnergy(0);
        BossControl.apply(caster, target, 35);
        boolean killed = target.isDead() || target.getHealth() <= 0;
        showHit(target, way, 1.2f * heavy, exact || killed ? Impact.HUGE : Impact.HEAVY);
        SkillSound.play(target, killed ? "vanguard/execute" : "vanguard/crush", 1.2f, exact ? 0.85f : 1f);
        triggerTraits(target);
        if (killed) {
            caster.addEnergy(momentumOnKill);
            Set<LivingEntity> passed = new HashSet<>();
            passed.add(target);
            pass(target.getLocation(), factor * passShare, passed);
        }
        if (killed) stay((int) Math.ceil(passRange) * CRACK_TICKS_PER_BLOCK * MOST_PASSES + 10);
    }

    /** The blow runs on through the ground to the next enemy, and on again if they fall as well. */
    private void pass(Location from, double factor, Set<LivingEntity> passed) {
        LivingEntity next = enemies(from, passRange, 3).stream().filter(enemy -> !enemy.isDead() && !passed.contains(enemy))
                .min(Comparator.comparingDouble(enemy -> enemy.getLocation().distanceSquared(from))).orElse(null);
        if (next == null || passed.size() > MOST_PASSES) return;
        passed.add(next);
        Vector way = next.getLocation().toVector().subtract(from.toVector()).setY(0);
        int blocks = Math.max(1, (int) Math.ceil(way.length()));
        double climb = Math.abs(next.getLocation().getY() - from.getY());
        // High enough for the slope between them.
        if (way.lengthSquared() > 0.01) {
            inStyle(Telegraph.crack(floor(from), way, way.length(), 0.8, blocks * CRACK_TICKS_PER_BLOCK, CRACK_COOLS)).height(2 * climb + 2).show();
        }
        SkillSound.play(from, "vanguard/rock", 1f, 0.9f);
        after(blocks * CRACK_TICKS_PER_BLOCK + 1, () -> {
            if (!caster.isValid() || caster.getWorld() != next.getWorld() || !next.isValid() || next.isDead() || !axeHit(next, factor)) return;
            crater(next.getLocation(), way.clone().normalize(), 0.9f);
            showHit(next, way, 1.2f, Impact.HEAVY);
            SkillSound.play(next, "vanguard/crush", 1f, 1.1f);
            if (!next.isDead() && next.getHealth() > 0) return;
            caster.addEnergy(momentumOnKill / 2);
            pass(next.getLocation(), factor * passShare, passed);
        });
    }

    private void crater(Location at, Vector way, float size) {
        breakGround(at, 3, size);
        SkillModel.cut(look, at.clone().add(0, 1, 0), way, THEME, "sweep", 4.4f * size, (float) Math.PI / 2, 7);
        splitGround(floor(at.clone().subtract(way.clone().multiply(1.2))), way, 3.4 * size, 0.7 * size, 3, CRACK_COOLS);
        SkillModel.ring(look, at.clone().add(0, 0.2, 0), new Vector(0, 1, 0), THEME, 0.5f, 3.6f * size, 9);
    }

    private void slowDown(boolean slow) {
        AttributeInstance speed = caster.getAttribute(Attribute.MOVEMENT_SPEED);
        if (speed == null) return;
        speed.removeModifier(LIFTED_KEY);
        if (slow) speed.addTransientModifier(new AttributeModifier(LIFTED_KEY, -liftedSlow, AttributeModifier.Operation.MULTIPLY_SCALAR_1, EquipmentSlotGroup.ANY));
    }

    @Override
    protected void cleanup() {
        lifted = false;
        slowDown(false);
        if (warning != null) warning.close();
        super.cleanup();
    }
}
