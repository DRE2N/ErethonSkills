package de.erethon.spellbook.combat;

import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Small help for melee skills, so that a blow that looks right also lands. It never turns the view. */
public final class AimHelp {

    /** Friction on the ground stops a push after about this many times its speed. */
    private static final double GROUND_GLIDE = 2.2;
    private static final double AIR_GLIDE = 5;
    private static final double EDGE = 2.5;

    private AimHelp() {
    }

    /** How many blocks a caster may step towards this target. Without a target it is the most that is possible. */
    public static double step(@Nullable LivingEntity target) {
        return CombatFeel.current().aimStep() * (target instanceof Player ? 0.5 : 1);
    }

    /**
     * Carries the caster towards the target if they stand too far away. Sneaking players stay where they are.
     *
     * @param distance the distance between both bodies at which the skill hits well
     */
    public static void stepTo(@NotNull LivingEntity caster, @NotNull LivingEntity target, double distance) {
        if (!(caster instanceof Player player) || player.isSneaking() || player.isInsideVehicle() || player.isFlying() || player.isGliding()) return;
        Vector way = target.getLocation().toVector().subtract(player.getLocation().toVector()).setY(0);
        double gap = Math.min(step(target), way.length() - target.getWidth() / 2 - distance);
        if (gap < 0.2) return;
        way.normalize();
        boolean grounded = player.isOnGround();
        if (grounded && !hasFloor(player.getLocation().add(way.clone().multiply(gap)))) return;
        double speed = gap / (grounded ? GROUND_GLIDE : AIR_GLIDE);
        // Somebody who is already faster keeps their speed.
        double present = player.getVelocity().setY(0).dot(way);
        player.setVelocity(way.multiply(Math.max(speed, present)).setY(grounded ? 0 : player.getVelocity().getY()));
    }

    private static boolean hasFloor(Location at) {
        for (double down = 0; down <= EDGE; down++) {
            if (!at.clone().subtract(0, down + 0.1, 0).getBlock().isPassable()) return true;
        }
        return false;
    }

    /** Turns a level blow towards a target, as far as the help goes. */
    public static @NotNull Vector turn(@NotNull LivingEntity caster, @NotNull Vector blow, @NotNull LivingEntity target) {
        Vector to = target.getLocation().toVector().subtract(caster.getLocation().toVector());
        return turn(blow, to, CombatFeel.current().aimTurnDegrees() / (target instanceof Player ? 3 : 1));
    }

    /** @return the blow, turned around the vertical axis by at most this much. Its height and length stay */
    static Vector turn(Vector blow, Vector to, double degrees) {
        if (Math.hypot(blow.getX(), blow.getZ()) < 1e-4 || Math.hypot(to.getX(), to.getZ()) < 1e-4) return blow.clone();
        double angle = Math.atan2(to.getX(), to.getZ()) - Math.atan2(blow.getX(), blow.getZ());
        angle = Math.atan2(Math.sin(angle), Math.cos(angle));
        double most = Math.toRadians(degrees);
        return blow.clone().rotateAroundY(Math.clamp(angle, -most, most));
    }
}
