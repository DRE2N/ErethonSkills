package de.erethon.spellbook.spells.paladin.inquisitor;

import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.api.SpellEffect;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/** A hooked sweep that takes one good effect and stops a cast. Stopping one at the right moment gives full Judgement. */
@Controls({Control.STUN, Control.INTERRUPT})
public class PurgingStrike extends InquisitorBaseSpell {

    private final double range = data.getDouble("range", 4.5);
    private final EffectData stun = Spellbook.getEffectData("Stun");

    public PurgingStrike(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
    }

    @Override
    protected boolean onPrecast() {
        if (!super.onPrecast()) return false;
        target = aimed(range, 35);
        return target != null || lookForTarget((int) Math.ceil(range)) && Spellbook.canAttack(caster, target);
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        Vector way = middle(target).subtract(middle(caster)).toVector();
        if (way.lengthSquared() < 0.01) way = caster.getLocation().getDirection();
        way.normalize();
        caster.swingMainHand();
        SkillModel.cut(look, middle(caster).add(way.clone().multiply(1.6)), way, THEME, "sweep", 4.2f, -25, 7);
        SkillSound.play(caster, "inquisitor/purge", 1f, 1f);
        if (!spearHit(target, 1)) return true;
        showHit(target, way, 1.2f);

        boolean stopped = breakCasts(target);
        if (stopped) {
            judge(target, MOST_JUDGEMENT);
            SkillModel.pop(look, middle(target), THEME, "shell", 0.6f, 3f, 8);
            SkillModel.ring(look, middle(target), way, THEME, 0.4f, 4f, 9);
            SkillSound.play(target, "inquisitor/silenced", 1.1f, 1f);
        } else {
            judge(target, 1);
        }
        if (!BossControl.apply(caster, target, stopped ? 60 : 35) && stun != null) {
            target.addEffect(caster, stun, target instanceof Player ? 4 : 12, 1);
        }
        for (SpellEffect effect : target.getEffects()) {
            if (effect.data == null || !effect.data.isPositive()) continue;
            target.removeEffect(effect.data);
            SkillModel.scatter(look, middle(target), new Vector(0, 1, 0), THEME, "star", 8, 2, 0.6, 0.4f, 12);
            break;
        }
        triggerTraits(target);
        return true;
    }
}
