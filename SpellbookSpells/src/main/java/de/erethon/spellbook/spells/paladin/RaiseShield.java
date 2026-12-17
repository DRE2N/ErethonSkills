package de.erethon.spellbook.spells.paladin;

import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.SpellCaster;
import de.erethon.spellbook.api.SpellData;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.LivingEntity;
import org.bukkit.inventory.EquipmentSlotGroup;

import java.util.List;

public class RaiseShield extends PaladinBaseSpell {

    private final NamespacedKey key = new NamespacedKey("spellbook", "raiseshield");
    private final AttributeModifier modifier = new AttributeModifier(key, Spellbook.getScaledValue(data, caster, Attribute.RESISTANCE_MAGICAL), AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.ANY);

    private Telegraph shield;

    public RaiseShield(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = duration * 20;
    }

    @Override
    public boolean onCast() {
        caster.getAttribute(Attribute.RESISTANCE_MAGICAL).addTransientModifier(modifier);
        caster.getAttribute(Attribute.RESISTANCE_PHYSICAL).addTransientModifier(modifier);
        triggerTraits(0);
        caster.playSound(Sound.sound(org.bukkit.Sound.BLOCK_BEACON_ACTIVATE, Sound.Source.RECORD, 1, 2));
        shield = telegraphCircle(caster.getLocation(), 1.2).volume(TelegraphVolume.DOME).aura().follow(caster).lasting(keepAliveTicks).show();
        return super.onCast();
    }

    @Override
    protected void cleanup() {
        caster.getAttribute(Attribute.RESISTANCE_MAGICAL).removeModifier(modifier);
        caster.getAttribute(Attribute.RESISTANCE_PHYSICAL).removeModifier(modifier);
        triggerTraits(1);
        caster.playSound(Sound.sound(org.bukkit.Sound.BLOCK_BEACON_DEACTIVATE, Sound.Source.RECORD, 1, 2));
        if (shield != null) shield.close();
    }

    @Override
    public List<Component> getPlaceholders(SpellCaster c) {
        spellAddedPlaceholders.add(Component.text((int) Spellbook.getScaledValue(data, caster, Attribute.RESISTANCE_MAGICAL), ATTR_MAGIC_COLOR));
        placeholderNames.add("magic resistance");
        return super.getPlaceholders(c);
    }
}
