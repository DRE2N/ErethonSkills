package de.erethon.spellbook.effects;

import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.ControlEffect;
import de.erethon.spellbook.api.SpellEffect;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.LivingEntity;
import org.bukkit.inventory.EquipmentSlotGroup;

import java.util.Locale;
import java.util.Map;

/**
 * Takes {@code strength} of the speed, and {@code jump} of the height of a jump if that is set. Effects with different
 * ids add up, so that a slow does not replace something that holds a creature.
 *
 * @author Fyreum
 */
public class SlowEffect extends SpellEffect implements ControlEffect {

    private final NamespacedKey key;
    private final Map<Attribute, Double> losses;

    public SlowEffect(EffectData data, LivingEntity caster, LivingEntity target, int duration, int stacks) {
        super(data, caster, target, duration, stacks);
        key = new NamespacedKey("spellbook", data.getId().toLowerCase(Locale.ROOT));
        losses = Map.of(Attribute.MOVEMENT_SPEED, Math.abs(data.getDouble("strength", 0.2)), Attribute.JUMP_STRENGTH, Math.abs(data.getDouble("jump", 0)));
    }

    @Override
    public void onApply() {
        onRemove();
        losses.forEach((attribute, loss) -> {
            AttributeInstance instance = target.getAttribute(attribute);
            if (instance == null || loss == 0) return;
            instance.addTransientModifier(new AttributeModifier(key, -loss, AttributeModifier.Operation.MULTIPLY_SCALAR_1, EquipmentSlotGroup.ANY));
        });
    }

    @Override
    public void onRemove() {
        for (Attribute attribute : losses.keySet()) {
            AttributeInstance instance = target.getAttribute(attribute);
            if (instance != null) instance.removeModifier(key);
        }
    }
}
