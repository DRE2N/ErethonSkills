package de.erethon.spellbook.spells.warrior.bladeweaver;

import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.spells.vfx.SkillChain;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.traits.warrior.bladeweaver.BladeweaverBasicAttack;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Chains shoot out in a cone, hold for a moment and drag everyone they caught in front of the caster.
 * Cast after Blade Step, or in demon form, the demon's blade falls on the place they are dragged to.
 */
@Controls({Control.PULL, Control.SLOW})
public class BladeChains extends BladeweaverBaseSpell {

    private static final int FLIGHT_TICKS = 4;
    private static final int HOLD_TICKS = 4;
    private static final int PULL_TICKS = 9;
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
    private final EffectData slow = Spellbook.getEffectData("Slow");

    private final List<Chain> chains = new ArrayList<>();
    private Location goal;
    private Telegraph bladeArea;
    private boolean blade;

    public BladeChains(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = Math.max(FLIGHT_TICKS + HOLD_TICKS + PULL_TICKS, FLIGHT_TICKS + bladeDelay) + 2;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        Location eye = caster.getEyeLocation();
        Vector direction = eye.getDirection();
        Vector ahead = direction.clone().setY(0);
        if (ahead.lengthSquared() < 1.0E-4) ahead = new Vector(0, 0, 1);
        goal = ground(caster.getLocation().add(ahead.normalize().multiply(2.6)));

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
        SkillModel.ring(look, eye.clone().add(direction), direction, THEME, 0.4f, 2.4f, 7);

        BladeweaverBasicAttack trait = BladeweaverBasicAttack.of(caster);
        boolean stepped = trait != null && trait.useFollowUp();
        blade = stepped || isInDemonForm();
        if (blade) {
            bladeArea = telegraphCircle(goal, bladeRadius).volume(TelegraphVolume.SPIKES).charge(FLIGHT_TICKS + bladeDelay).show();
            DemonBlade.fall(look, goal, 5.5f, FLIGHT_TICKS + bladeDelay, Math.toRadians(caster.getLocation().getYaw()));
            SkillSound.play(goal, "bladeweaver/call", 1.2f, 1f);
        }
        return true;
    }

    private List<LivingEntity> targets(Location eye, Vector direction) {
        double half = Math.toRadians(chainAngle / 2);
        return eye.getWorld().getNearbyLivingEntities(eye, chainRange, entity -> entity != caster
                        && Spellbook.canAttack(caster, entity)
                        && !Spellbook.getInstance().getTeamManager().isInSameGroup(caster, entity) && caster.hasLineOfSight(entity)
                        && entity.getBoundingBox().getCenter().subtract(eye.toVector()).angle(direction) <= half)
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
        } else if (currentTicks == FLIGHT_TICKS + HOLD_TICKS && chains.stream().anyMatch(chain -> chain.holds)) {
            SkillSound.play(caster, "bladeweaver/yank", 1f, 1f);
            caster.swingMainHand();
        }
        if (currentTicks >= FLIGHT_TICKS + HOLD_TICKS + PULL_TICKS) {
            chains.forEach(Chain::end);
            chains.clear();
        }
        chains.forEach(Chain::tick);
        if (blade && currentTicks >= FLIGHT_TICKS + bladeDelay) {
            blade = false;
            bladeFalls();
        }
    }

    private void bladeFalls() {
        DemonBlade.impact(look, goal, (float) bladeRadius);
        for (LivingEntity target : enemies(goal, bladeRadius, 3)) {
            if (!hit(target, 1, "bladeDamage")) continue;
            showHit(target, new Vector(0, 1, 0), 1.4f);
            launch(target, new Vector(), bladeLaunch, 40);
        }
    }

    private class Chain {

        private final LivingEntity target;
        private final Vector end;
        private final SkillChain links = new SkillChain(look, caster.getWorld(), THEME, LINKS_LENGTH, BladeChains.this::trackVfx);
        private boolean holds;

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
            if (!hit(target, 1, "chainHitDamage")) return;
            showHit(target, goal().subtract(caster.getEyeLocation().toVector()), 0.9f);
            SkillSound.play(target, "bladeweaver/chain_hit", 1f, 1f);
            if (BossControl.apply(caster, target, 40)) return;
            holds = true;
            target.setVelocity(new Vector(0, 0.08, 0));
            target.addEffect(caster, slow, slowTicks, 1);
        }

        void tick() {
            Vector hand = caster.getLocation().add(0, caster.getHeight() * 0.6, 0).toVector();
            Vector span = goal().subtract(hand).multiply(Math.min(1, (currentTicks + 1) / (double) FLIGHT_TICKS));
            if (target != null && (!target.isValid() || target.getWorld() != caster.getWorld())) {
                end();
                return;
            }
            links.span(hand, hand.clone().add(span));
            if (holds && currentTicks >= FLIGHT_TICKS + HOLD_TICKS) pull();
        }

        private void pull() {
            Vector way = BladeChains.this.goal.toVector().subtract(target.getLocation().toVector());
            double distance = way.clone().setY(0).length();
            if (distance < 1.1) {
                target.setVelocity(new Vector(0, Math.min(0, target.getVelocity().getY()), 0));
                holds = false;
                return;
            }
            double speed = Math.min(distance * 0.5, pullSpeed)
                    * (target instanceof org.bukkit.entity.Player ? playerPullMultiplier : 1);
            target.setVelocity(way.normalize().multiply(speed).setY(Math.clamp(way.getY() * speed, -0.3, 0.5) + 0.1));
        }

        void end() {
            links.remove();
            holds = false;
        }
    }

    @Override
    protected void cleanup() {
        if (bladeArea != null) bladeArea.close();
        super.cleanup();
    }
}
