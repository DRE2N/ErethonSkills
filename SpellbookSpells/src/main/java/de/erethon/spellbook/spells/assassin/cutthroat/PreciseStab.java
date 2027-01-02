package de.erethon.spellbook.spells.assassin.cutthroat;

import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.Combo;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.spells.vfx.FlatSign;
import de.erethon.spellbook.spells.vfx.HeldWeapon;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillProp;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.traits.DisciplineTrait;
import de.erethon.spellbook.traits.assassin.cutthroat.GhostlyRiposte;
import de.erethon.spellbook.traits.assassin.cutthroat.MarkedPrey;
import de.erethon.spellbook.traits.assassin.cutthroat.SmokeStep;
import de.erethon.spellbook.utils.Facing;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

/**
 * A quick step and stab. It opens one Wound. From behind it opens two and throws the enemy off balance. Right after a Blade
 * Dash it is a lunge that reaches much further.
 */
public class PreciseStab extends CutthroatBaseSpell {

    private static final int LUNGE_WINDOW = 20;
    private static final int LONGEST_LUNGE = 7;
    private static final double STEP = 0.9;
    private static final double LUNGE = 1.9;
    private static final double ARM = 2.6;
    private static final int BLADE_STAYS = 5;

    private final int reach = data.getInt("range", 4);
    private final int delay = Math.max(1, data.getInt("strikeDelay", 2));
    private final double lungeMultiplier = Math.max(1, data.getDouble("lungeMultiplier", 2));
    private final double rearDegrees = data.getDouble("rearDegrees", 70);
    private final double rearMultiplier = data.getDouble("rearMultiplier", 1.3);
    private final int woundTicks = data.getInt("woundDuration", 7) * 20;
    private GhostlyRiposte riposte;
    private boolean lunge;
    private boolean struck;

    public PreciseStab(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = LONGEST_LUNGE + delay + 2;
    }

    @Override
    protected int castTicks() {
        if (struck) return 0;
        return lunge ? Math.max(delay, currentTicks + 1) : delay;
    }

    @Override
    protected boolean onPrecast() {
        GhostlyRiposte ready = DisciplineTrait.find(caster, GhostlyRiposte.class);
        if (ready != null) {
            LivingEntity far = aimed(ready.range(), 25);
            if (ready.isMarked(far)) {
                riposte = ready;
                target = far;
                energyCost = 0;
                return super.onPrecast();
            }
        }
        if (Combo.follows(caster, BladeDash.class, LUNGE_WINDOW)) {
            target = aimed(reach * lungeMultiplier, 30);
            lunge = target != null;
        } else {
            target = aimedStep(reach, 25);
        }
        return super.onPrecast();
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        BladeDash.halt(caster);
        caster.swingMainHand();
        SkillSound.play(caster, "cutthroat/stab", 0.9f, lunge ? 0.9f : 1f);
        if (lunge) {
            linked(BladeDash.class, LUNGE_WINDOW);
            highSteps(true);
            SkillModel.ring(look, middle(caster), towards(target), THEME, 0.3f, 1.8f, 7);
            rush(target, 1.3, LUNGE);
        } else if (target == null) {
            if (caster.isOnGround()) dash(forward(), 0.5);
        } else if (riposte == null) {
            rush(target, 1.3, STEP);
        }
        return true;
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (struck) return;
        if (!lunge) {
            if (currentTicks >= delay) stab();
            else if (target != null && riposte == null && isThere(target)) rush(target, 1.3, STEP);
            return;
        }
        if (!isThere(target)) {
            stab();
            return;
        }
        Location chest = middle(caster);
        SkillModel.flash(look, chest.clone().subtract(caster.getVelocity()), chest.toVector(), THEME, "beam_glow", 0.9f, 6);
        rush(target, 1.3, LUNGE);
        boolean arrived = towards(target).length() - target.getWidth() / 2 <= ARM;
        if (currentTicks >= delay && arrived || currentTicks >= LONGEST_LUNGE) stab();
    }

    private boolean isThere(LivingEntity enemy) {
        return enemy.isValid() && !enemy.isDead() && enemy.getWorld() == caster.getWorld();
    }

    private Vector towards(LivingEntity enemy) {
        return middle(enemy).subtract(caster.getEyeLocation()).toVector();
    }

    private boolean isInReach(LivingEntity enemy) {
        if (enemy == null || !isThere(enemy)) return false;
        double length = towards(enemy).length();
        return length > 0.1 && length <= reach + 1 + enemy.getWidth() / 2 && caster.hasLineOfSight(enemy);
    }

    private void stab() {
        struck = true;
        highSteps(false);
        if (riposte != null && riposte.isMarked(target)
                && caster.getLocation().distance(target.getLocation()) <= riposte.range() + 3 && caster.hasLineOfSight(target)) {
            riposte.strikeFromBehind();
        }
        // Somebody may have walked into the blade, or out of it.
        if (!isInReach(target)) target = aimed(reach, 30);
        if (target == null) {
            Vector way = caster.getEyeLocation().getDirection();
            thrust(caster.getEyeLocation().add(way.clone().multiply(1.9)).add(0, -0.3, 0), way, 1);
            missed();
            return;
        }
        if (lunge) caster.setVelocity(caster.getVelocity().multiply(0.3));
        Vector way = towards(target);
        boolean rear = riposte != null || Facing.isExposed(caster, target, rearDegrees) || SmokeStep.hides(caster, target)
                || BossControl.apply(caster, target, 0);
        MarkedPrey prey = DisciplineTrait.find(caster, MarkedPrey.class);
        thrust(middle(target), way, rear ? 1.4 : 1);
        double factor = (rear ? rearMultiplier : 1) * (prey == null ? 1 : prey.factor());
        if (!hit(target, factor, Attribute.ADVANTAGE_PHYSICAL, PDamageType.PHYSICAL)) return;
        if (prey != null) prey.mark(target);
        BossControl.apply(caster, target, rear ? 20 : 10);
        wound(target, woundTicks, rear ? 2 : 1);
        showHit(target, way, rear ? 1.6f : 1, rear ? Impact.MEDIUM : Impact.LIGHT);
        if (rear) {
            SkillModel.ring(look, middle(target), way, THEME, 0.2f, 2.4f, 7);
            // It comes out on the other side.
            Location out = middle(target).add(way.clone().normalize().multiply(target.getWidth() / 2 + 0.7));
            SkillModel.ring(look, out, way, THEME, 0.1f, 1.5f, 6);
            FlatSign.flare(look, out, THEME, "star", 1.6f, 4);
            SkillSound.play(target, "cutthroat/deep", 1f, 1.1f);
            openings().throwOff(caster, target);
        }
        triggerTraits(target);
    }

    /** The weapon of the caster goes in and is pulled out again with the end of the skill. */
    private void thrust(Location at, Vector way, double size) {
        SkillProp blade = model("cutthroat_dagger", at, size);
        blade.wield("blade", HeldWeapon.of(caster), 1);
        // The light of the stab is flat, only the weapon is a body.
        blade.hide("trail");
        blade.hide("spark");
        blade.turn(way);
        blade.pose("stab");
        Vector tip = way.clone().normalize().multiply(1.5 * size);
        SkillModel.flash(look, at.clone().subtract(tip), at.toVector().add(tip), THEME, "beam", 0.24f * (float) size, 4);
        keepAliveTicks = currentTicks + BLADE_STAYS;
    }
}
