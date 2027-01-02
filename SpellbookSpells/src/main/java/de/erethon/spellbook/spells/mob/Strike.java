package de.erethon.spellbook.spells.mob;

import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphStyle;
import de.erethon.spellbook.api.SpellData;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

import java.util.Collection;
import java.util.List;
import java.util.Locale;

/**
 * Shows an area on the ground and hits everybody in it once.
 *
 * <p>{@code area} is one of {@code target}, {@code self} or {@code ahead} for a circle with a {@code radius},
 * {@code lane} with a {@code length} and a {@code width}, or {@code cone} with a {@code radius} and an {@code angle}. It
 * follows the target for {@code aimTicks}. {@code leap} moves the mob there before and {@code hop} takes it back
 * afterwards. {@code pull} is how close it pulls whoever it hits, and {@code trail} flies from its hand to the place.
 */
public class Strike extends MobSpell {

    private enum Area { TARGET, SELF, AHEAD, LANE, CONE }

    /** So close to its middle, somebody stands in front of it whatever the angle. */
    private static final double TOUCHING = 0.8;
    private static final double PULL = 0.32;
    private static final double STRONGEST_PULL = 0.7;
    private static final double PULL_UP = 0.18;
    /** A leap may end so far from where it should and still hit. */
    private static final double SCATTER = 1;

    protected final double radius = data.getDouble("radius", 1.5) * size;
    private final Area area = Area.valueOf(data.getString("area", "target").toUpperCase(Locale.ROOT));
    protected final TelegraphStyle style = TelegraphStyle.valueOf(data.getString("style", "PLAIN").toUpperCase(Locale.ROOT));
    private final int aimTicks = data.getInt("aimTicks", castTicks / 2);
    private final double length = data.getDouble("length", 3) * size;
    private final double width = data.getDouble("width", 1.5) * size;
    private final double angle = data.getDouble("angle", 90);
    private final double ahead = data.getDouble("ahead", 2) * size;
    private final double height = data.getDouble("height", 2);
    private final ConfigurationSection leap = data.getConfigurationSection("leap");
    private final ConfigurationSection hop = data.getConfigurationSection("hop");
    private final ConfigurationSection trail = data.getConfigurationSection("trail");

    /** The middle of a circle, or where the others begin. */
    protected Location place;
    protected Telegraph telegraph;
    private Vector way = new Vector();

    public Strike(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = castTicks + (hop == null ? 0 : hop.getInt("ticks", 5));
    }

    @Override
    protected boolean onPrecast() {
        target = aimed(range, 60);
        return super.onPrecast() && (target != null || area != Area.TARGET);
    }

    @Override
    public boolean onCast() {
        place = place();
        telegraph = switch (area) {
            case LANE -> telegraphLane(place, facing(), length, width);
            case CONE -> telegraphCone(place, radius, angle, facing());
            default -> telegraphCircle(place, radius);
        };
        telegraph.style(style).charge(warningTicks()).show();
        return super.onCast();
    }

    /** How long the area is shown before it is dangerous. */
    protected int warningTicks() {
        return castTicks;
    }

    private Location place() {
        return switch (area) {
            case TARGET -> target == null || !target.isValid() || target.getWorld() != caster.getWorld() ? place : floor(target.getLocation());
            case AHEAD -> caster.getLocation().add(facing().multiply(ahead));
            default -> caster.getLocation();
        };
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (currentTicks <= castTicks) {
            // Whatever comes out of the mob moves with it, but only turns as long as it aims.
            if (currentTicks < aimTicks || area == Area.LANE || area == Area.CONE) aim();
            if (leap != null) leap();
            if (trail != null) trail();
            if (currentTicks == castTicks) act();
        } else if (hop != null && currentTicks == castTicks + hop.getInt("ticks", 5)) {
            caster.setVelocity(new Vector(0, caster.getVelocity().getY(), 0));
        }
    }

    private void aim() {
        place = place();
        if (area == Area.LANE || area == Area.CONE) telegraph.face(facing());
        // The middle of a lane is halfway along it.
        telegraph.move(area == Area.LANE ? place.clone().add(facing().multiply(length / 2)) : place);
    }

    /** From {@code from} until {@code until}, with {@code up} blocks per tick. It ends {@code stop} blocks before the target. */
    private void leap() {
        int from = leap.getInt("from"), until = leap.getInt("until", castTicks);
        if (currentTicks < from || currentTicks > until) return;
        if (currentTicks == from) {
            Location there = area == Area.TARGET || target == null ? place : target.getLocation();
            way = there.toVector().subtract(caster.getLocation().toVector()).setY(0);
            double far = Math.clamp(way.length() - leap.getDouble("stop") * size, 0, leap.getDouble("most", 20) * size);
            way = way.isZero() ? way : way.normalize().multiply(far / (until - from));
        }
        double up = currentTicks == from && leap.getDouble("up") > 0 ? leap.getDouble("up") : caster.getVelocity().getY();
        caster.setVelocity(currentTicks == until ? new Vector(0, up, 0) : way.clone().setY(up));
        caster.setFallDistance(0);
    }

    /** Leaves the hand at {@code from} and is there when it strikes. */
    private void trail() {
        int from = trail.getInt("from");
        if (currentTicks < from || currentTicks >= castTicks) return;
        Location hand = hand();
        double share = (currentTicks - from + 1.0) / (castTicks - from);
        burst(hand.add(place.toVector().subtract(hand.toVector()).multiply(share)), 0.3, 0.15, trail.getStringList("particles"));
    }

    /** The mob does what the area has warned of. */
    protected void act() {
        // A wall or a ledge can have stopped it.
        if (leap != null && area == Area.TARGET && caster.getLocation().toVector().subtract(place.toVector()).setY(0).length()
                > leap.getDouble("stop") * size + radius + SCATTER) return;
        Location middle = switch (area) {
            case LANE -> place.clone().add(facing().multiply(length * 0.75)).add(0, 0.7 * size, 0);
            case CONE -> place.clone().add(facing().multiply(radius / 2)).add(0, 0.7 * size, 0);
            default -> place.clone().add(0, 0.2, 0);
        };
        showHit(middle);
        for (LivingEntity victim : victims()) if (strike(victim)) onHit(victim);
        if (hop == null) return;
        caster.setVelocity(facing().multiply(-hop.getDouble("speed", 0.4)).setY(hop.getDouble("up", 0.3)));
    }

    protected void showHit(Location middle) {
        playAt(middle, data.getStringList("hitSounds"));
        burst(middle, area == Area.LANE ? width : radius, 0.1, data.getStringList("hitParticles"));
    }

    private Collection<LivingEntity> victims() {
        Collection<LivingEntity> around = enemies(place, area == Area.LANE ? length : radius, height);
        if (area != Area.LANE && area != Area.CONE) return around;
        Vector ahead = facing();
        return around.stream().filter(victim -> {
            Vector there = victim.getLocation().toVector().subtract(place.toVector());
            double forward = there.getX() * ahead.getX() + there.getZ() * ahead.getZ(), aside = there.getX() * ahead.getZ() - there.getZ() * ahead.getX();
            return (area == Area.LANE ? isInLane(forward, aside, victim.getWidth(), length, width) : isInCone(forward, aside, angle)) && caster.hasLineOfSight(victim);
        }).toList();
    }

    /**
     * @param forward how far somebody stands in front of the mob
     * @param aside   how far they stand beside its line
     * @param body    how wide they are
     */
    static boolean isInLane(double forward, double aside, double body, double length, double width) {
        return forward > 0 && forward <= length + body / 2 && Math.abs(aside) <= (width + body) / 2;
    }

    static boolean isInCone(double forward, double aside, double angle) {
        return Math.hypot(forward, aside) <= TOUCHING || Math.abs(Math.toDegrees(Math.atan2(aside, forward))) <= angle / 2;
    }

    protected void onHit(LivingEntity victim) {
        if (!data.contains("pull")) return;
        Vector there = caster.getLocation().toVector().subtract(victim.getLocation().toVector()).setY(0);
        double far = there.length() - data.getDouble("pull") * size;
        if (far > 0) Spellbook.push(caster, victim, there.normalize().multiply(Math.min(STRONGEST_PULL, far * PULL)).setY(PULL_UP));
    }

    @Override
    protected void cleanup() {
        if (telegraph != null) telegraph.close();
        super.cleanup();
    }
}
