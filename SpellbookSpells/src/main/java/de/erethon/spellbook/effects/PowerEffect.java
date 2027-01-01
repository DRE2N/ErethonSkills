package de.erethon.spellbook.effects;

import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellEffect;
import org.bukkit.entity.LivingEntity;

public class PowerEffect extends SpellEffect {

    private final double damageShare = data.getDouble("damageShare", 0.02);
    private final double mostExtraDamage = data.getDouble("mostExtraDamage", 0.3);

    public PowerEffect(EffectData data, LivingEntity caster, LivingEntity target, int duration, int stacks) {
        super(data, caster, target, duration, stacks);
    }

    @Override
    public double damageDealtFactor() {
        return 1 + Math.min(mostExtraDamage, stacks * damageShare);
    }
}
