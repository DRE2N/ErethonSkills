package de.erethon.spellbook.combat;

import de.erethon.spellbook.Spellbook;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Something in the air that reacts to the shots of its owner and their allies. */
public interface ShotCatcher {

    List<ShotCatcher> ACTIVE = new ArrayList<>();

    LivingEntity owner();

    Location center();

    double radius();

    /** @param charge how far the shot was charged, from 0 to 1 */
    void caught(LivingEntity shooter, double charge);

    /** The catcher a shot meets first, and after how many blocks. */
    record Hit(ShotCatcher catcher, double distance) {
    }

    static @Nullable Hit first(LivingEntity shooter, Location origin, Vector direction, double length) {
        Hit first = null;
        for (ShotCatcher catcher : ACTIVE) {
            Location center = catcher.center();
            if (center.getWorld() != origin.getWorld() || Spellbook.canAttack(shooter, catcher.owner())) continue;
            double distance = meets(origin.toVector(), direction, length, center.toVector(), catcher.radius());
            if (distance >= 0 && (first == null || distance < first.distance())) first = new Hit(catcher, distance);
        }
        return first;
    }

    /**
     * @param direction of length one
     * @return the distance at which the line is closest to the point, or -1 if it passes outside the radius
     */
    static double meets(Vector origin, Vector direction, double length, Vector center, double radius) {
        double along = Math.clamp(center.clone().subtract(origin).dot(direction), 0, length);
        Vector closest = origin.clone().add(direction.clone().multiply(along));
        return closest.distanceSquared(center) <= radius * radius ? along : -1;
    }
}
