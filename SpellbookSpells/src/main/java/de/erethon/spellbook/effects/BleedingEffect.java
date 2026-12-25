package de.erethon.spellbook.effects;

import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellEffect;
import de.erethon.spellbook.combat.CombatSourceContext;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;

/** Every stack hurts on its own, so more wounds bleed faster. */
public class BleedingEffect extends SpellEffect {

    private int tick = 0;

    public BleedingEffect(EffectData data, LivingEntity caster, LivingEntity target, int duration, int stacks) {
        super(data, caster, target, duration, stacks);
    }

    @Override
    public void onTick() {
        tick++;
        if (tick >= 20) {
            tick = 0;
            CombatSourceContext.runEffect(this, () ->
                    target.damage(Spellbook.getScaledValue(data, caster, target, Attribute.ADVANTAGE_PHYSICAL, getStacks()),
                            caster, PDamageType.PHYSICAL));
        }
    }
}
