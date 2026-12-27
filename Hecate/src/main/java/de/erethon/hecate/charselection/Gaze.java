package de.erethon.hecate.charselection;

import org.bukkit.util.Vector;

import java.util.List;

/** Finds the pedestal a player looks at, so that nobody has to walk up to one. */
final class Gaze {

    private static final double MAX_ANGLE = Math.toRadians(11);
    /** Half the width of whoever stands on the pedestal, which counts more the closer the player is. */
    private static final double HALF_WIDTH = 0.7;
    private static final double BELOW = -0.6;
    private static final double ABOVE = 4;

    private Gaze() { }

    /** @return the index of the pedestal, or -1 */
    static int target(Vector eye, Vector direction, List<Vector> pedestals) {
        double flat = Math.hypot(direction.getX(), direction.getZ());
        if (flat < 1e-3) return -1;
        int best = -1;
        double bestAngle = Double.MAX_VALUE;
        for (int i = 0; i < pedestals.size(); i++) {
            double x = pedestals.get(i).getX() - eye.getX();
            double z = pedestals.get(i).getZ() - eye.getZ();
            double distance = Math.hypot(x, z);
            if (distance < 1e-3) continue;
            double cosine = (x * direction.getX() + z * direction.getZ()) / (distance * flat);
            double angle = Math.acos(Math.clamp(cosine, -1, 1));
            double height = eye.getY() + direction.getY() / flat * distance - pedestals.get(i).getY();
            if (angle > Math.max(MAX_ANGLE, Math.atan(HALF_WIDTH / distance)) || height < BELOW || height > ABOVE) continue;
            if (angle < bestAngle) {
                bestAngle = angle;
                best = i;
            }
        }
        return best;
    }
}
