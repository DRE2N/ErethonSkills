package de.erethon.spellbook.effects;

import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellEffect;
import de.erethon.spellbook.combat.CombatSourceContext;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.LivingEntity;

/** Every stack takes a share of the full health, no matter how strong somebody is or what they wear. */
public class VenomEffect extends SpellEffect {

    private static final double SHARE = 0.01;

    private int tick = 0;

    public VenomEffect(EffectData data, LivingEntity caster, LivingEntity target, int duration, int stacks) {
        super(data, caster, target, duration, stacks);
    }

    @Override
    public void onTick() {
        tick++;
        if (tick >= 20) {
            tick = 0;
            AttributeInstance health = target.getAttribute(Attribute.MAX_HEALTH);
            if (health == null) return;
            CombatSourceContext.runEffect(this, () -> target.damage(health.getValue() * SHARE * getStacks(), caster, PDamageType.PURE));
        }
    }
}
