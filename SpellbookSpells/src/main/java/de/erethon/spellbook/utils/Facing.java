package de.erethon.spellbook.utils;

import de.erethon.spellbook.combat.SkillField;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

/** From which side someone attacks. */
public final class Facing {

    private Facing() {
    }

    /** @param degrees how far beside the back still counts, up to 90 */
    public static boolean isBehind(Location attacker, LivingEntity target, double degrees) {
        return isBehind(target.getLocation().getDirection().setY(0),
                attacker.toVector().subtract(target.getLocation().toVector()).setY(0), degrees);
    }

    /** From behind, or against someone an ally holds in a gravity field: they cannot guard their back. */
    public static boolean isExposed(LivingEntity attacker, LivingEntity target, double degrees) {
        if (isBehind(attacker.getLocation(), target, degrees)) return true;
        SkillField gravity = SkillField.around(SkillField.Kind.GRAVITY, attacker, target.getLocation().add(0, target.getHeight() / 2, 0));
        if (gravity == null) return false;
        gravity.combine(attacker, target);
        return true;
    }

    static boolean isBehind(Vector facing, Vector way, double degrees) {
        return facing.lengthSquared() > 0.01 && way.lengthSquared() > 0.01
                && facing.clone().normalize().dot(way.clone().normalize()) < -Math.cos(Math.toRadians(degrees));
    }
}
