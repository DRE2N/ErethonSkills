package de.erethon.spellbook.spells.assassin.cutthroat;

import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.traits.DisciplineTrait;
import de.erethon.spellbook.traits.assassin.cutthroat.GhostlyRiposte;
import de.erethon.spellbook.traits.assassin.cutthroat.MarkedPrey;
import de.erethon.spellbook.utils.Facing;
import de.erethon.spellbook.utils.SpellbookCommonMessages;
import de.erethon.spellbook.utils.SpellbookFeedback;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

/** A quick step and stab. It opens one Wound, or two from behind. */
public class PreciseStab extends CutthroatBaseSpell {

    private final int reach = data.getInt("range", 4);
    private final int delay = Math.max(1, data.getInt("strikeDelay", 4));
    private final double rearDegrees = data.getDouble("rearDegrees", 70);
    private final double rearMultiplier = data.getDouble("rearMultiplier", 1.3);
    private final int woundTicks = data.getInt("woundDuration", 7) * 20;
    private GhostlyRiposte riposte;

    public PreciseStab(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = delay + 1;
    }

    @Override
    protected int castTicks() {
        return delay;
    }

    @Override
    protected boolean onPrecast() {
        GhostlyRiposte ready = DisciplineTrait.find(caster, GhostlyRiposte.class);
        if (ready != null) {
            LivingEntity far = aimed(ready.range(), 12);
            if (ready.isMarked(far)) {
                riposte = ready;
                target = far;
                return super.onPrecast();
            }
        }
        target = aimed(reach, 25);
        if (target == null) {
            SpellbookFeedback.send(caster, SpellbookCommonMessages.NO_TARGET);
            return false;
        }
        return super.onPrecast();
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        SkillSound.play(caster, "cutthroat/stab", 0.9f, 1f);
        Vector way = target.getLocation().toVector().subtract(caster.getLocation().toVector()).setY(0);
        double gap = way.length() - target.getWidth() / 2 - 1.3;
        if (riposte == null && gap > 0.3) {
            caster.setVelocity(way.normalize().multiply(Math.min(0.7, gap * 0.35)).setY(caster.getVelocity().getY()));
        }
        return true;
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (currentTicks == delay) stab();
    }

    private void stab() {
        if (!target.isValid() || target.isDead() || !caster.isValid() || caster.getWorld() != target.getWorld()) return;
        if (riposte != null && riposte.isMarked(target)
                && caster.getLocation().distance(target.getLocation()) <= riposte.range() + 3 && caster.hasLineOfSight(target)) {
            riposte.strikeFromBehind();
        }
        caster.swingMainHand();
        Vector way = middle(target).subtract(caster.getEyeLocation()).toVector();
        if (way.length() > reach + 1 + target.getWidth() / 2 || way.lengthSquared() < 0.01 || !caster.hasLineOfSight(target)) return;
        boolean rear = Facing.isExposed(caster, target, rearDegrees) || BossControl.apply(caster, target, 0);
        MarkedPrey prey = DisciplineTrait.find(caster, MarkedPrey.class);
        SkillModel.thrust(look, middle(target), way, THEME, "dagger", rear ? 2f : 1.4f, 5);
        double factor = (rear ? rearMultiplier : 1) * (prey == null ? 1 : prey.factor());
        if (!hit(target, factor, Attribute.ADVANTAGE_PHYSICAL, PDamageType.PHYSICAL)) return;
        if (prey != null) prey.mark(target);
        BossControl.apply(caster, target, rear ? 20 : 10);
        wound(target, woundTicks, rear ? 2 : 1);
        showHit(target, way, rear ? 1.6f : 1);
        if (rear) SkillSound.play(target, "cutthroat/deep", 0.9f, 1.1f);
        triggerTraits(target);
    }
}
