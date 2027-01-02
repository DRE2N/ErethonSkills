package de.erethon.spellbook.effects;

import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellEffect;
import de.erethon.spellbook.combat.Footing;
import org.bukkit.entity.LivingEntity;

/** Each stack holds against one stun, fear, silence, interrupt, pull, launch or knockback. See {@link Footing}. */
public class StabilityEffect extends SpellEffect {

    public StabilityEffect(EffectData data, LivingEntity caster, LivingEntity target, int duration, int stacks) {
        super(data, caster, target, duration, stacks);
    }

    @Override
    public boolean onAddEffect(SpellEffect effect, boolean isNew) {
        // Slows are too common to cost a stack. Resistance is the answer to them.
        boolean control = effect.data.isHardControl() || effect instanceof SilenceEffect;
        if (control && Footing.withstands(effect.getCaster(), target)) return false;
        return super.onAddEffect(effect, isNew);
    }

}
