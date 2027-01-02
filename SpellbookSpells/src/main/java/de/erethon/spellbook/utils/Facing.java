package de.erethon.spellbook.utils;

import de.erethon.spellbook.combat.SkillField;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

/** From which side someone attacks, and where they look. */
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

    /**
     * How far someone looks past a body, in radians. Large and close ones cover more of the view. Nobody looks past one
     * that is under their crosshair, even if its middle is far away, such as that of a long boss.
     */
    public static double lookingPast(Vector eye, Vector direction, BoundingBox body, double width) {
        Vector way = body.getCenter().subtract(eye);
        double past = way.angle(direction) - Math.atan2(width / 2, way.length());
        return past > 0 && (body.contains(eye) || body.rayTrace(eye, direction, way.length() + width + body.getMaxY() - body.getMinY()) != null) ? 0 : past;
    }

    /** @return the blocks to the closest part of a body */
    public static double distance(Vector eye, BoundingBox body) {
        return eye.distance(new Vector(Math.clamp(eye.getX(), body.getMinX(), body.getMaxX()),
                Math.clamp(eye.getY(), body.getMinY(), body.getMaxY()), Math.clamp(eye.getZ(), body.getMinZ(), body.getMaxZ())));
    }

    static boolean isBehind(Vector facing, Vector way, double degrees) {
        return facing.lengthSquared() > 0.01 && way.lengthSquared() > 0.01
                && facing.clone().normalize().dot(way.clone().normalize()) < -Math.cos(Math.toRadians(degrees));
    }
}
