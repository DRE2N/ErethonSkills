package de.erethon.spellbook.spells.assassin.sharpshooter;

import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.spells.MovementSkill;
import de.erethon.spellbook.spells.Recastable;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import de.erethon.spellbook.traits.assassin.sharpshooter.SharpshooterBasicAttack;
import de.erethon.spellbook.utils.SafeLanding;
import de.erethon.spellbook.utils.SpellbookCommonMessages;
import de.erethon.spellbook.utils.SpellbookFeedback;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.joml.Vector3f;

/**
 * One press shoots a hook and pulls the caster along as soon as it holds. Pressing again lets go and keeps the speed.
 * Looking to the side bends the way there.
 */
public class KineticLauncher extends SharpshooterBaseSpell implements MovementSkill, Recastable {

    private static final double HOOK_SPEED = 5;
    private static final int LONGEST_PULL = 45;
    private static final int STUCK_TICKS = 4;

    private final double pullSpeed = data.getDouble("pullSpeed", 1.5);
    private final double steering = data.getDouble("steering", 0.3);
    private final double arrivalDistance = data.getDouble("arrivalDistance", 1.9);
    private final double arrivalHop = data.getDouble("arrivalHop", 0.6);

    private Vector anchor;
    private Vector face;
    private ItemDisplay claw;
    private ItemDisplay tether;
    private ItemDisplay twist;
    private Vector velocity = new Vector();
    private Vector lastPosition;
    private int pullTicks = -1;
    private int stuckTicks;
    private boolean released;

    public KineticLauncher(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        tickInterval = 0;
        keepAliveTicks = LONGEST_PULL + 20;
    }

    @Override
    public boolean isActing() {
        return !released;
    }

    @Override
    protected boolean onPrecast() {
        if (!super.onPrecast()) return false;
        Location eye = caster.getEyeLocation();
        RayTraceResult hit = eye.getWorld().rayTraceBlocks(eye, eye.getDirection(), range, FluidCollisionMode.NEVER, true);
        if (hit == null) {
            SpellbookFeedback.send(caster, SpellbookCommonMessages.NO_TARGET_BLOCK);
            return false;
        }
        anchor = hit.getHitPosition();
        face = hit.getHitBlockFace() == null ? new Vector() : hit.getHitBlockFace().getDirection();
        return true;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        Location muzzle = SharpshooterBasicAttack.muzzle(caster);
        Vector way = anchor.clone().subtract(muzzle.toVector());
        claw = trackVfx(SkillModel.spawn(look, muzzle, SharpshooterBasicAttack.THEME, "claw", new Vector3f(0.75f),
                SkillVfx.projectileRotation(way)));
        tether = trackVfx(SkillModel.beam(look, muzzle, claw.getLocation().toVector().add(way.clone().normalize()),
                SharpshooterBasicAttack.THEME, "beam", 0.12f));
        twist = trackVfx(SkillModel.beam(look, muzzle, claw.getLocation().toVector().add(way.clone().normalize()),
                SharpshooterBasicAttack.THEME, "beam_twist", 0.3f));
        SkillModel.ring(look, muzzle, way, SharpshooterBasicAttack.THEME, 0.15f, 1.1f, 6);
        SkillSound.play(caster, "sharpshooter/hook", 1f, 1f);
        return true;
    }

    @Override
    public boolean recast() {
        if (released || shouldRemove()) return false;
        if (pullTicks < 0) return true; // The hook still flies.
        release(velocity.clone().multiply(1.05).add(new Vector(0, 0.22, 0)));
        return true;
    }

    @Override
    public Recast recastState() {
        if (released || shouldRemove()) return Recast.OVER;
        return pullTicks < 0 ? Recast.SOON : Recast.READY;
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (released) return;
        Vector hook = claw.getLocation().toVector();
        if (pullTicks < 0) {
            Vector way = anchor.clone().subtract(hook);
            if (way.length() <= HOOK_SPEED) {
                hook = anchor.clone();
                latch();
            } else {
                hook.add(way.normalize().multiply(HOOK_SPEED));
            }
            SkillVfx.move(claw, hook.toLocation(caster.getWorld()));
        } else {
            pull();
        }
        if (released) return;
        Vector hand = SharpshooterBasicAttack.muzzle(caster).toVector();
        SkillModel.stretch(tether, hand, hook, 0.12f);
        SkillModel.stretch(twist, hand, hook, 0.3f);
    }

    private void latch() {
        pullTicks = 0;
        lastPosition = caster.getLocation().toVector();
        Location at = anchor.toLocation(caster.getWorld());
        SkillSound.play(at, "sharpshooter/latch", 1.2f, 1f);
        SkillSound.play(caster, "sharpshooter/fling", 0.8f, 1f);
        SkillModel.ring(look, at, face, SharpshooterBasicAttack.THEME, 0.2f, 1.8f, 8);
        SkillModel.scatter(look, at, face, SharpshooterBasicAttack.THEME, "shard", 8, 1.6, 0.8, 0.4f, 9);
        SafeLanding.grant(caster);
    }

    private void pull() {
        Vector position = caster.getLocation().toVector();
        Vector way = anchor.clone().add(face.clone().multiply(0.6)).subtract(position.clone().add(new Vector(0, 0.9, 0)));
        stuckTicks = pullTicks > 3 && position.distanceSquared(lastPosition) < 0.02 ? stuckTicks + 1 : 0;
        lastPosition = position;
        if (way.length() <= arrivalDistance) {
            release(way.normalize().multiply(0.45).setY(0).add(new Vector(0, arrivalHop, 0)));
            return;
        }
        if (++pullTicks > LONGEST_PULL || stuckTicks >= STUCK_TICKS) {
            release(new Vector(0, 0.35, 0));
            return;
        }
        double speed = Math.min(pullSpeed, 0.6 + 0.18 * pullTicks);
        velocity = way.normalize().multiply(speed)
                .add(caster.getEyeLocation().getDirection().multiply(steering * speed)).add(new Vector(0, 0.05, 0));
        caster.setVelocity(velocity);
        if (pullTicks % 4 == 0) {
            SkillModel.ring(look, caster.getLocation().add(0, 1, 0), velocity, SharpshooterBasicAttack.THEME, 0.5f, 1.7f, 7);
        }
    }

    private void release(Vector speed) {
        released = true;
        caster.setVelocity(speed);
        SafeLanding.grant(caster);
        SkillSound.play(caster, "sharpshooter/fling", 1f, 1.25f);
        SkillModel.ring(look, caster.getLocation().add(0, 0.6, 0), speed, SharpshooterBasicAttack.THEME, 0.4f, 2.4f, 9);
        endSpell();
    }
}
