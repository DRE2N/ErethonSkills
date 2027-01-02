package de.erethon.spellbook.combat;

import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.LivingEntity;

/**
 * Slow weapons hit harder and quick ones softer, so that all of them do about the same damage over time. Only the speed of
 * the weapon itself counts. Orbs, Fury and the like make a fighter faster without making the hits weaker.
 */
public final class WeaponPace {

    /** Swings per second of a discipline without a change by the weapon. */
    private static final double USUAL = 2;
    private static final double SLOWEST = 0.8;

    private WeaponPace() {
    }

    /** @return what the damage of a full hit with the held weapon is multiplied with */
    public static double weight(LivingEntity caster) {
        AttributeInstance speed = caster.getAttribute(Attribute.ATTACK_SPEED);
        if (speed == null) return 1;
        double change = 0;
        for (AttributeModifier modifier : speed.getModifiers()) {
            // The name that Hephaestus gives to the values of the item itself
            if (modifier.getKey().getNamespace().equals("hephaestus") && modifier.getKey().getKey().contains("/base-minecraft_attack_speed")) {
                change += modifier.getAmount();
            }
        }
        return weight(change);
    }

    static double weight(double change) {
        return USUAL / Math.max(SLOWEST, USUAL + change);
    }
}
