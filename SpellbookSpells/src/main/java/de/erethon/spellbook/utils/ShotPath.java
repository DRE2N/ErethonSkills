package de.erethon.spellbook.utils;

import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.block.BlockFace;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;

/**
 * The way of a shot that runs on along the floor instead of ending where it meets it. Whoever aims at the body of a
 * nearby enemy looks slightly down, a straight ray would be over a few blocks behind that enemy.
 */
public final class ShotPath {

    /** Height above the floor at which a shot runs on. */
    private static final double FLOOR_CLEARANCE = 0.9;
    /** Shots that point further down than this end in the floor. */
    private static final double STEEPEST = -0.8;

    private final List<Vector> corners;
    private final boolean blocked;

    private ShotPath(List<Vector> corners, boolean blocked) {
        this.corners = List.copyOf(corners);
        this.blocked = blocked;
    }

    public static ShotPath trace(Location origin, Vector aim, double range) {
        List<Vector> corners = new ArrayList<>();
        Vector position = origin.toVector();
        Vector direction = aim.clone().normalize();
        corners.add(position.clone());
        double left = range;
        RayTraceResult hit = trace(origin, position, direction, left);
        if (hit != null && hit.getHitBlockFace() == BlockFace.UP && direction.getY() > STEEPEST) {
            Vector bend = bend(position, direction, hit.getHitPosition().getY() + FLOOR_CLEARANCE);
            corners.add(bend);
            left -= bend.distance(position);
            position = bend;
            direction = direction.clone().setY(0).normalize();
            hit = trace(origin, position, direction, left);
        }
        double length = hit == null ? left : Math.max(0, hit.getHitPosition().distance(position) - 0.05);
        corners.add(position.clone().add(direction.multiply(length)));
        return new ShotPath(corners, hit != null);
    }

    /** Where a falling shot reaches that height. It never climbs back up to it. */
    static Vector bend(Vector start, Vector direction, double height) {
        double drop = Math.max(0, start.getY() - height);
        return start.clone().add(direction.clone().multiply(drop / -direction.getY()));
    }

    private static RayTraceResult trace(Location origin, Vector from, Vector direction, double length) {
        if (length <= 0) return null;
        return origin.getWorld().rayTraceBlocks(from.toLocation(origin.getWorld()), direction, length,
                FluidCollisionMode.NEVER, true);
    }

    static ShotPath of(List<Vector> corners) {
        return new ShotPath(corners, false);
    }

    public double length() {
        double length = 0;
        for (int i = 1; i < corners.size(); i++) length += corners.get(i).distance(corners.get(i - 1));
        return length;
    }

    /** The point after that many blocks, the end of the path if it is shorter. */
    public Vector at(double distance) {
        double left = Math.max(0, distance);
        for (int i = 1; i < corners.size(); i++) {
            Vector from = corners.get(i - 1);
            Vector span = corners.get(i).clone().subtract(from);
            double length = span.length();
            if (left <= length && length > 0) return from.clone().add(span.multiply(left / length));
            left -= length;
        }
        return corners.getLast().clone();
    }

    /** Start, bends and end. */
    public List<Vector> corners() {
        return corners.stream().map(Vector::clone).toList();
    }

    /** Whether a block ended the shot before its range did. */
    public boolean isBlocked() {
        return blocked;
    }
}
