package de.erethon.spellbook.combat;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.ItemAttributeModifiers;
import io.papermc.paper.datacomponent.item.SwingAnimation;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.LivingEntity;
import org.bukkit.inventory.ItemStack;

/**
 * Slow weapons hit harder and quick ones softer, so that all of them do about the same damage over time. Only the speed of
 * the weapon itself counts. Orbs, Fury and the like make a fighter faster without making the hits weaker.
 */
public final class WeaponPace {

    /** Swings per second of a discipline without a change by the weapon. */
    private static final double USUAL = 2;
    private static final double SLOWEST = 0.8;
    /** Below this charge the client does not swing at all. Early hits are weaker, so waiting still pays off. */
    private static final float LEAST_CHARGE = 0.7f;
    /** The part of the charge that the swing is shown for. */
    private static final float SWING_SHARE = 0.9f;
    /** The one of the client for everything else. */
    private static final int SHORTEST_SWING = 6;

    private WeaponPace() {
    }

    /** @return what the damage of a full hit with the held weapon is multiplied with */
    public static double weight(LivingEntity caster) {
        AttributeInstance speed = caster.getAttribute(Attribute.ATTACK_SPEED);
        if (speed == null) return 1;
        double change = 0;
        for (AttributeModifier modifier : speed.getModifiers()) {
            if (isOfWeapon(modifier)) change += modifier.getAmount();
        }
        return weight(change);
    }

    /**
     * Clicks that come a little early count, but nobody can spam. The blow is the quick start of the animation and the rest
     * brings the weapon back up, so it ends when the next hit is a strong one.
     */
    public static void slowSwings(ItemStack weapon) {
        double change = 0;
        ItemAttributeModifiers modifiers = weapon.getData(DataComponentTypes.ATTRIBUTE_MODIFIERS);
        if (modifiers != null) {
            for (ItemAttributeModifiers.Entry entry : modifiers.modifiers()) {
                if (entry.attribute() == Attribute.ATTACK_SPEED && isOfWeapon(entry.modifier())) change += entry.modifier().getAmount();
            }
        }
        SwingAnimation swing = weapon.getData(DataComponentTypes.ATTACK_ANIMATION);
        weapon.setData(DataComponentTypes.MINIMUM_ATTACK_CHARGE, LEAST_CHARGE);
        weapon.setData(DataComponentTypes.ATTACK_ANIMATION, SwingAnimation.swingAnimation()
                .type(swing == null ? SwingAnimation.Animation.WHACK : swing.type()).duration(swingTicks(change)));
    }

    static int swingTicks(double change) {
        return Math.max(SHORTEST_SWING, (int) Math.ceil(20 / Math.max(SLOWEST, USUAL + change) * SWING_SHARE));
    }

    /** By the name that Hephaestus gives to the values of the item itself. */
    private static boolean isOfWeapon(AttributeModifier modifier) {
        return modifier.getKey().getNamespace().equals("hephaestus") && modifier.getKey().getKey().contains("/base-minecraft_attack_speed");
    }

    static double weight(double change) {
        return USUAL / Math.max(SLOWEST, USUAL + change);
    }
}
