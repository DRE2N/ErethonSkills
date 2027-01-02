package de.erethon.spellbook.combat;

import com.magmaguy.freeminecraftmodels.customentity.DynamicEntity;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.spells.vfx.SkillLook;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.craftbukkit.entity.CraftLivingEntity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;

/** What a body does when it is hit: it bends, flies, slides along the ground and hits walls. */
public final class Reactions {

    private static final int BEND_TICKS = 9;
    private static final int FLIGHT_TICKS = 14;
    /** Below this nobody would notice a wall. */
    private static final double WALL_SPEED = 0.35;
    private static final double SLIDE_SPEED = 0.18;
    private static final double SLIDE = 1.3;
    private static final int SLIDE_TICKS = 5;
    /** A creature as large as a player. */
    private static final double USUAL_VOLUME = 0.65;

    private static final class Bend {
        private Vector3f axis;
        private double most;
        private int age;
    }

    private static final class Flight {
        private LivingEntity caster;
        private Vector last;
        private Vector way;
        private double speed;
        private int age;
        private int slid;
    }

    private final HitStop hitStop;
    private final Openings openings;
    private final Map<LivingEntity, Bend> bends = new HashMap<>();
    private final Map<LivingEntity, Flight> flights = new HashMap<>();

    Reactions(HitStop hitStop, Openings openings) {
        this.hitStop = hitStop;
        this.openings = openings;
    }

    /** Bends the model of a creature away from a blow. Creatures without a model only have their usual jerk. */
    void bend(LivingEntity target, Vector way, double degrees) {
        Vector axis = new Vector(0, 1, 0).crossProduct(way);
        if (degrees <= 0 || axis.lengthSquared() < 1e-4 || DynamicEntity.getDynamicEntity(target) == null) return;
        Bend running = bends.get(target);
        // A small hit does not straighten somebody who was just struck hard.
        if (running != null && running.age < BEND_TICKS / 2 && running.most > degrees) return;
        Bend bend = new Bend();
        bend.axis = axis.normalize().toVector3f();
        bend.most = Math.toRadians(degrees);
        bends.put(target, bend);
    }

    /** Pushes along a blow. Skills that throw harder on their own keep their push. */
    void push(LivingEntity caster, LivingEntity target, Vector way, double speed, double lift) {
        Vector flat = way.clone().setY(0);
        if (speed > 0 && flat.lengthSquared() > 1e-4) {
            double share = share(target);
            flat.normalize().multiply(speed * share);
            boolean known = !(target instanceof Player) || ((CraftLivingEntity) target).getHandle().syncVelocity;
            Vector present = known ? target.getVelocity() : new Vector();
            if (present.lengthSquared() < flat.lengthSquared()
                    && !Spellbook.push(caster, target, flat.setY(Math.max(present.getY(), lift * share)))) return;
        }
        Flight flight = new Flight();
        flight.caster = caster;
        flights.put(target, flight);
    }

    /** How much of a push arrives. */
    private static double share(LivingEntity target) {
        AttributeInstance resistance = target.getAttribute(Attribute.KNOCKBACK_RESISTANCE);
        double held = resistance == null ? 0 : Math.clamp(resistance.getValue(), 0, 1);
        return (1 - held) * weightShare(target.getWidth() * target.getWidth() * target.getHeight());
    }

    static double weightShare(double volume) {
        return Math.clamp(Math.sqrt(USUAL_VOLUME / Math.max(volume, 0.01)), 0.25, 1.3);
    }

    /** From 0 to 1 within two ticks, then back with a small swing to the other side. */
    static double bent(int age) {
        if (age <= 2) return age / 2.0;
        double done = (age - 2.0) / (BEND_TICKS - 2);
        return done >= 1 ? 0 : Math.cos(done * Math.PI * 0.75) * (1 - done);
    }

    void tick() {
        bends.entrySet().removeIf(entry -> {
            DynamicEntity model = DynamicEntity.getDynamicEntity(entry.getKey());
            if (model == null) return true;
            Bend bend = entry.getValue();
            // It stays bent for as long as it is held.
            if (bend.age < 2 || !hitStop.isHeld(entry.getKey())) bend.age++;
            boolean over = bend.age >= BEND_TICKS || entry.getKey().isDead();
            model.setLean(over ? null : new Quaternionf().rotationAxis((float) (bend.most * bent(bend.age)), bend.axis));
            return over;
        });
        flights.entrySet().removeIf(entry -> !fly(entry.getKey(), entry.getValue()));
    }

    /** @return whether it still has to be watched */
    private boolean fly(LivingEntity target, Flight flight) {
        if (!target.isValid() || target.isDead()) return false;
        if (hitStop.isHeld(target)) return true;
        Vector here = target.getLocation().toVector();
        Vector moved = flight.last == null ? new Vector() : here.clone().subtract(flight.last).setY(0);
        double speed = moved.length();
        flight.last = here;
        if (speed > 4) return false;
        if (flight.speed > WALL_SPEED && speed < flight.speed * 0.4 && hitWall(target, flight)) return false;
        if (speed > 0.05) flight.way = moved.clone().normalize();
        flight.speed = speed;
        if (!(target instanceof Player) && target.isOnGround() && flight.age > 1 && flight.slid < SLIDE_TICKS && speed > SLIDE_SPEED) {
            flight.slid++;
            Vector velocity = target.getVelocity();
            target.setVelocity(velocity.setX(velocity.getX() * SLIDE).setZ(velocity.getZ() * SLIDE));
            SkillModel.scatter(SkillLook.painted(target), target.getLocation().add(0, 0.1, 0), moved.multiply(-1), "vanguard", "rock_0", 1, 0.6, 0.5, 0.2f, 6);
        }
        return ++flight.age < FLIGHT_TICKS;
    }

    private boolean hitWall(LivingEntity target, Flight flight) {
        if (flight.way == null) return false;
        Location middle = target.getLocation().add(0, target.getHeight() * 0.5, 0);
        RayTraceResult wall = target.getWorld().rayTraceBlocks(middle, flight.way, target.getWidth() / 2 + 0.6, FluidCollisionMode.NEVER, true);
        if (wall == null) return false;
        Location at = wall.getHitPosition().toLocation(target.getWorld());
        SkillLook look = new SkillLook(flight.caster, false);
        SkillModel.scatter(look, at, flight.way.clone().multiply(-1), "vanguard", "rock_1", 5, 1.3, 0.8, 0.35f, 9);
        SkillSound.play(target, "vanguard/rock", 0.6f, 1);
        bend(target, flight.way.clone().multiply(-1), Impact.MEDIUM.bend);
        hitStop.hold(target, target instanceof Player ? 0 : Impact.MEDIUM.stopTicks);
        openings.throwOff(flight.caster, target);
        return true;
    }

    void forget(LivingEntity entity) {
        bends.remove(entity);
        flights.remove(entity);
    }
}
