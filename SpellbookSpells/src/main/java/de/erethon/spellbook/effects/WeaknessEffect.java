package de.erethon.spellbook.effects;

import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellCaster;
import de.erethon.spellbook.api.SpellEffect;
import org.bukkit.entity.LivingEntity;

public class WeaknessEffect extends SpellEffect {

    private final double outgoingDamageMultiplier = data.getDouble("outgoingDamageMultiplier",
            1.0 / data.getDouble("malusDamage", 1.5));
    private final double lowestOutgoingDamage = data.getDouble("lowestOutgoingDamage", 0.6);
    private final double incomingDamageMultiplier = data.getDouble("incomingDamageMultiplier", 1.05);

    public WeaknessEffect(EffectData data, LivingEntity caster, LivingEntity target, int duration, int stacks) {
        super(data, caster, target, duration, stacks);
    }

    @Override
    public double damageDealtFactor() {
        return Math.max(lowestOutgoingDamage, Math.pow(outgoingDamageMultiplier, stacks));
    }

    @Override
    public double damageTakenFactor() {
        return Math.pow(incomingDamageMultiplier, stacks);
    }

    @Override
    public double onDamage(LivingEntity damager, double damage, PDamageType type) {
        damage *= damageTakenFactor();
        return super.onDamage(damager, damage, type);
    }
}
