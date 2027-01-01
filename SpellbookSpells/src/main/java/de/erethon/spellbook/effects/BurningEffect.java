package de.erethon.spellbook.effects;

import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellEffect;
import de.erethon.spellbook.combat.CombatSourceContext;
import org.bukkit.EntityEffect;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;

public class BurningEffect extends SpellEffect {

    private int tick = 0;

    public BurningEffect(EffectData data, LivingEntity caster, LivingEntity target, int duration, int stacks) {
        super(data, caster, target, duration, stacks);
    }

    @Override
    public void onApply() {
        if (!target.isVisualFire()) {
            target.setVisualFire(true);
        }
    }

    @Override
    public void onRemove() {
        target.setVisualFire(false);
    }

    @Override
    public void onTick() {
        tick++;
        if (tick >= 20) {
            tick = 0;
            double stackFactor = 1 + Math.max(0, getStacks() - 1) * data.getDouble("extraPerStack", 0);
            CombatSourceContext.runEffect(this, () ->
                    target.damage(Spellbook.getScaledValue(data, caster, target, Attribute.ADVANTAGE_PHYSICAL, stackFactor),
                            caster, PDamageType.PHYSICAL));
        }
    }
}
