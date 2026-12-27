package de.erethon.spellbook.effects;

import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellCaster;
import de.erethon.spellbook.api.SpellEffect;
import org.bukkit.entity.LivingEntity;

public class PowerEffect extends SpellEffect {

    public PowerEffect(EffectData data, LivingEntity caster, LivingEntity target, int duration, int stacks) {
        super(data, caster, target, duration, stacks);
    }

    @Override
    public double damageDealtFactor() {
        return 1 + (stacks + 1) * data.getDouble("damageShare", 0.02);
    }

    @Override
    public double onAttack(LivingEntity target, double damage, PDamageType type) {
        damage *= damageDealtFactor();
        return super.onAttack(target, damage, type);
    }
}
