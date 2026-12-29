package de.erethon.spellbook.effects;

import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellEffect;
import de.erethon.spellbook.combat.CombatSourceContext;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;

import java.util.List;

/** Every stack hurts on its own, so more wounds bleed faster. */
public class BleedingEffect extends SpellEffect {

    private int tick = 0;

    public BleedingEffect(EffectData data, LivingEntity caster, LivingEntity target, int duration, int stacks) {
        super(data, caster, target, duration, stacks);
    }

    /** @return the damage that the oldest wounds would still do, at most this many of them */
    public double remainingDamage(int wounds) {
        int ticks = stackDurations.stream().sorted().limit(wounds).mapToInt(Integer::intValue).sum();
        return Spellbook.getScaledValue(data, caster, target, Attribute.ADVANTAGE_PHYSICAL) * ticks / 20;
    }

    /** Closes the oldest wounds, at most this many of them. */
    public void close(int wounds) {
        List<Integer> left = stackDurations.stream().sorted().skip(wounds).toList();
        stackDurations.clear();
        stackDurations.addAll(left);
        stacks = left.size();
        ticksLeft = left.isEmpty() ? 0 : left.getLast();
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
