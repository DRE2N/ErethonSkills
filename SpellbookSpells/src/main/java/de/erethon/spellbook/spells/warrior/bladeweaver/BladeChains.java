package de.erethon.spellbook.spells.warrior.bladeweaver;

import de.erethon.spellbook.spells.vfx.SkillVfx;
import de.erethon.spellbook.spells.vfx.HeldWeapon;
import org.joml.Vector3f;
import org.joml.Quaternionf;
import org.bukkit.entity.ItemDisplay;
import de.erethon.spellbook.combat.Combo;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.spells.Recastable;
import de.erethon.spellbook.spells.vfx.SkillChain;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.traits.warrior.bladeweaver.BladeweaverBasicAttack;
import de.erethon.spellbook.utils.Facing;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Chains shoot out in a cone, bite and pull tight. Pressed again, they drag everyone to where the caster looks by then: in
 * front of them, to a side or up. Otherwise they pull by themselves. Enemies who crash into each other are off balance.
 * Cast after Blade Step, or in demon form, the demon's blade falls on the place they are dragged to.
 */
@Controls({Control.PULL, Control.SLOW, Control.LAUNCH})
public class BladeChains extends BladeweaverBaseSpell implements Recastable {

    private static final int FLIGHT_TICKS = 4;
    /** Creatures do not press again. */
    private static final int CREATURE_HOLD_TICKS = 4;
    /** Looking up this far throws them up. */
    private static final double UP_PITCH = -35;
    private static final int PULL_TICKS = 9;
    /** How much further than the chains reach somebody may have come until they bite. */
    private static final double BITE_TOLERANCE = 2;
    /** How much wider than the body the ring is that the chain draws tight around it. */
    private static final float LOOSE = 3.2f, TIGHT = 2.1f;
    private static final float LINKS_LENGTH = 2.2f;
    private final double chainRange = data.getDouble("chainRange", 12.0);
    private final double chainAngle = data.getDouble("chainAngle", 60.0);
    private final int maxTargets = data.getInt("maxTargets", 6);
    private final double pullSpeed = data.getDouble("pullSpeed", 1.1);
    private final double playerPullMultiplier = data.getDouble("playerPullMultiplier", 0.6);
    private final int slowTicks = data.getInt("slowTicks", 30);
    private final double bladeRadius = data.getDouble("bladeRadius", 3.5);
    private final int bladeDelay = Math.max(6, data.getInt("bladeDelay", 14));
    private final double bladeLaunch = data.getDouble("bladeLaunch", 0.6);
    private final int holdTicks = caster instanceof Player ? Math.max(1, data.getInt("holdTicks", 16)) : CREATURE_HOLD_TICKS;
    private final double sideReach = data.getDouble("sideReach", 5.5);
    private final double throwHeight = data.getDouble("throwHeight", 0.8);
    private final EffectData slow = Spellbook.getEffectData("Slow");

    private final List<Chain> chains = new ArrayList<>();
    private Location goal;
    private Vector cast;
    private int pulledAt = -1;
    private boolean up;
    private Telegraph bladeArea;
    private boolean blade;

    public BladeChains(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = FLIGHT_TICKS + holdTicks + Math.max(PULL_TICKS, bladeDelay) + 2;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        Location eye = caster.getEyeLocation();
        Vector direction = eye.getDirection();
        cast = facing();

        targets(eye, direction).forEach(target -> chains.add(new Chain(target, null)));
        if (chains.isEmpty()) {
            // They still fly, so that a miss can be seen.
            for (int angle : new int[]{-14, 0, 14}) {
                Vector way = direction.clone().rotateAroundY(Math.toRadians(angle));
                RayTraceResult wall = eye.getWorld().rayTraceBlocks(eye, way, chainRange, FluidCollisionMode.NEVER, true);
                chains.add(new Chain(null, wall == null ? eye.toVector().add(way.multiply(chainRange)) : wall.getHitPosition()));
            }
        }
        caster.swingMainHand();
        SkillSound.play(caster, "bladeweaver/chains", 1f, 1f);
        SkillModel.ring(look, eye.clone().add(direction), direction, theme(), 0.4f, 2.4f, 7);

        BladeweaverBasicAttack trait = BladeweaverBasicAttack.of(caster);
        boolean stepped = trait != null && trait.useFollowUp();
        blade = stepped || isInDemonForm();
        return true;
    }

    private boolean holdsAnyone() {
        return chains.stream().anyMatch(chain -> chain.holds);
    }

    @Override
    public boolean recast() {
        if (pulledAt >= 0) return false;
        if (currentTicks < FLIGHT_TICKS) return true;
        if (!holdsAnyone()) return false;
        Combo.note(caster, getClass());
        pull();
        return true;
    }

    @Override
    public Recast recastState() {
        if (pulledAt >= 0) return Recast.OVER;
        if (currentTicks < FLIGHT_TICKS) return Recast.SOON;
        return holdsAnyone() ? Recast.READY : Recast.OVER;
    }

    /** Everyone goes to where the caster looks now. */
    private void pull() {
        pulledAt = currentTicks;
        keepAliveTicks = pulledAt + Math.max(PULL_TICKS, blade ? bladeDelay : 0) + 2;
        Vector ahead = facing();
        up = caster.getLocation().getPitch() <= UP_PITCH;
        // Further to the side than to the feet, or they would hardly move.
        double side = up ? 0 : Math.clamp(ahead.angle(cast) / Math.toRadians(70), 0, 1);
        goal = ground(caster.getLocation().add(ahead.multiply(2.6 + Math.max(0, sideReach - 2.6) * side)));
        caster.swingMainHand();
        SkillSound.play(caster, "bladeweaver/yank", 1f, up ? 1.2f : 1f);
        if (up) chains.forEach(Chain::throwUp);
        if (!blade) return;
        bladeArea = telegraphCircle(goal, bladeRadius).gather().charge(bladeDelay).show();
        DemonBlade.fall(look, goal, 5.5f, bladeDelay, HeldWeapon.of(caster), theme());
        SkillSound.play(goal, "bladeweaver/call", 1.2f, 1f);
    }

    /** Two of them that meet on the way knock each other off balance. */
    private void crash() {
        for (int i = 0; i < chains.size(); i++) {
            for (int j = i + 1; j < chains.size(); j++) {
                Chain one = chains.get(i), other = chains.get(j);
                if (!one.moved || !other.moved || one.crashed && other.crashed
                        || !one.target.getBoundingBox().expand(0.25).overlaps(other.target.getBoundingBox())) continue;
                one.crash();
                other.crash();
            }
        }
    }

    private List<LivingEntity> targets(Location eye, Vector direction) {
        double half = Math.toRadians(chainAngle / 2);
        return eye.getWorld().getNearbyLivingEntities(eye, chainRange, entity -> entity != caster
                        && Spellbook.canAttack(caster, entity)
                        && caster.hasLineOfSight(entity)
                        && Facing.lookingPast(eye.toVector(), direction, entity.getBoundingBox(), entity.getWidth()) <= half)
                .stream().sorted(Comparator.comparingDouble(entity -> entity.getLocation().distanceSquared(eye)))
                .limit(maxTargets).toList();
    }

    private Location ground(Location at) {
        RayTraceResult floor = at.getWorld().rayTraceBlocks(at.clone().add(0, 1, 0), new Vector(0, -1, 0), 5, FluidCollisionMode.NEVER, true);
        Location ground = floor == null ? at.clone() : floor.getHitPosition().toLocation(at.getWorld());
        ground.setRotation(0, 0);
        return ground;
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (currentTicks == FLIGHT_TICKS) {
            chains.forEach(Chain::bite);
            // The blade comes even if nobody is caught, as in the demon form it is a blow of its own.
            if (blade && !holdsAnyone()) pull();
        } else if (pulledAt < 0 && currentTicks >= FLIGHT_TICKS + holdTicks && holdsAnyone()) {
            pull();
        } else if (pulledAt < 0 && currentTicks > FLIGHT_TICKS + 3 && !holdsAnyone()) {
            endSpell();
            return;
        }
        if (pulledAt >= 0 && currentTicks >= pulledAt + PULL_TICKS) {
            chains.forEach(Chain::end);
            chains.clear();
        }
        chains.forEach(Chain::tick);
        if (pulledAt >= 0) crash();
        if (blade && pulledAt >= 0 && currentTicks >= pulledAt + bladeDelay) {
            blade = false;
            bladeFalls();
        }
    }

    private void bladeFalls() {
        DemonBlade.impact(look, goal, (float) bladeRadius, theme());
        inStyle(Telegraph.cracks(goal, bladeRadius, 2, 30)).show();
        for (LivingEntity target : enemies(goal, bladeRadius, 3)) {
            if (!hit(target, 1, "bladeDamage")) continue;
            showHit(target, new Vector(0, 1, 0), 1.4f, Impact.HEAVY);
            launch(target, new Vector(), bladeLaunch, 40);
        }
    }

    private class Chain {

        private final LivingEntity target;
        private final Vector end;
        private final SkillChain links = new SkillChain(look, caster.getWorld(), theme(), LINKS_LENGTH, BladeChains.this::trackVfx);
        /** Around the body of whoever is held. */
        private ItemDisplay fetter;
        private ItemDisplay glow;
        private boolean holds;
        private boolean moved;
        private boolean ended;
        private boolean crashed;

        Chain(LivingEntity target, Vector end) {
            this.target = target;
            this.end = end;
            tick();
        }

        private Vector goal() {
            return target == null ? end : target.getBoundingBox().getCenter();
        }

        void bite() {
            if (target == null || !target.isValid() || target.isDead()) return;
            double away = goal().distance(caster.getEyeLocation().toVector());
            if (away > chainRange + BITE_TOLERANCE + target.getWidth() / 2 || !caster.hasLineOfSight(target)) return;
            if (!hit(target, 1, "chainHitDamage")) return;
            showHit(target, goal().subtract(caster.getEyeLocation().toVector()), 0.9f);
            SkillSound.play(target, "bladeweaver/chain_hit", 1f, 1f);
            if (BossControl.apply(caster, target, 40)) return;
            holds = true;
            tighten();
            // A jerk towards the caster, as the chain pulls tight.
            Vector jerk = caster.getLocation().toVector().subtract(target.getLocation().toVector()).setY(0);
            if (jerk.lengthSquared() > 1) Spellbook.push(caster, target, jerk.normalize().multiply(0.25).setY(0.08));
            target.addEffect(caster, slow, slowTicks, 1);
        }

        private void tighten() {
            float wide = (float) Math.max(0.6, target.getWidth());
            fetter = trackVfx(SkillModel.spawn(look, middle(target), theme(), "ring_0", new Vector3f(wide * LOOSE), level()));
            after(1, () -> SkillModel.pose(fetter, new Vector3f(), new Vector3f(wide * TIGHT), level(), 3));
        }

        private Quaternionf level() {
            return SkillVfx.projectileRotation(new Vector(0, 1, 0));
        }

        void tick() {
            if (ended) return;
            Vector hand = caster.getLocation().add(0, caster.getHeight() * 0.6, 0).toVector();
            Vector span = goal().subtract(hand).multiply(Math.min(1, (currentTicks + 1) / (double) FLIGHT_TICKS));
            if (target != null && (!target.isValid() || target.getWorld() != caster.getWorld())) {
                end();
                return;
            }
            links.span(hand, hand.clone().add(span));
            if (fetter != null) {
                if (holds) SkillVfx.move(fetter, middle(target));
                else fetter.remove();
            }
            // Under tension the chain begins to glow.
            if (pulledAt >= 0 && holds) {
                if (glow == null) glow = trackVfx(SkillModel.beam(look, hand.toLocation(caster.getWorld()), hand.clone().add(span), theme(), "beam_glow", 0.9f));
                else SkillModel.stretch(glow, hand, hand.clone().add(span), 0.9f);
            }
            if (holds && pulledAt >= 0 && !up) pull();
        }

        void throwUp() {
            if (!holds || !target.isValid() || target.isDead()) return;
            Vector way = caster.getLocation().toVector().subtract(target.getLocation().toVector()).setY(0);
            double distance = way.length();
            launch(target, distance < 2.5 ? new Vector() : way.multiply(Math.min(0.6, (distance - 2) * 0.12) / distance), throwHeight, 0);
            SkillSound.play(target, "bladeweaver/launch", 0.8f, 1.1f);
        }

        void crash() {
            if (crashed) return;
            crashed = true;
            openings().throwOff(caster, target);
            SkillModel.scatter(look, middle(target), new Vector(0, 1, 0), theme(), "shard", 4, 1.2, 1, 0.5f, 7);
            SkillSound.play(target, "bladeweaver/hit", 0.9f, 0.8f);
        }

        private void pull() {
            Vector way = BladeChains.this.goal.toVector().subtract(target.getLocation().toVector());
            double distance = way.clone().setY(0).length();
            if (distance < 1.1) {
                Spellbook.push(caster, target, new Vector(0, Math.min(0, target.getVelocity().getY()), 0));
                holds = false;
                return;
            }
            moved = true;
            double speed = Math.min(distance * 0.5, pullSpeed)
                    * (target instanceof Player ? playerPullMultiplier : 1);
            Spellbook.push(caster, target, way.normalize().multiply(speed).setY(Math.clamp(way.getY() * speed, -0.3, 0.5) + 0.1));
        }

        void end() {
            if (ended) return;
            ended = true;
            links.remove();
            if (fetter != null) fetter.remove();
            if (glow != null) glow.remove();
            holds = false;
        }
    }

    @Override
    protected void cleanup() {
        if (bladeArea != null) bladeArea.close();
        super.cleanup();
    }
}
