package de.erethon.spellbook.aoe.telegraph;

import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.VisualSettings.WarningColor;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;

/**
 * An area drawn onto the ground. Purely visual: it shows where something happens, the spell decides what.
 * The caster sees it in the colours of its style, enemies in their warning colour, which is red by default, and allies
 * as a faint outline unless it is {@link #shared}.
 * <p>
 * Without a charge an area appears at once and stays until it is closed or {@link #lasting(long)} runs out.
 * With {@link #charge(int)} it fills up and bursts when the time is over, so the charge should end with the hit.
 */
public final class Telegraph implements AutoCloseable {

    /** The shader fades for eight ticks, the rest is for slow connections. */
    private static final int FADE_TICKS = 11;
    private static final int BURST_TICKS = 10;
    private static final int MIN_STRIKE_TICKS = 10;
    /** After that many ticks the start of an endless area no longer matters. */
    private static final int SETTLED_TICKS = 100;
    private static final double MIN_HEIGHT = 5;
    private static final double FAINT = 0.3;

    private final int shape;
    private final int seed = ThreadLocalRandom.current().nextInt(256);
    private Location center;
    private double sizeA;
    private final double sizeB;
    private final double halfAngle;
    private double yaw;
    private double height = MIN_HEIGHT;
    private double inner;

    private @Nullable LivingEntity caster;
    private TelegraphStyle style = TelegraphStyle.PLAIN;
    private TelegraphVolume volume = TelegraphVolume.NONE;
    private @Nullable Color color;
    private int flags;
    private int charge;
    private int active = -1;
    private boolean aura;
    private boolean alliesOnly;
    private boolean shared;
    private @Nullable Predicate<Player> viewers;
    private @Nullable LivingEntity followed;
    private Vector offset = new Vector();

    private long start = -1;
    private long end = -1;
    private boolean settled;
    private int version;

    private Telegraph(int shape, Location center, double sizeA, double sizeB, double halfAngle, @Nullable Vector direction) {
        this.shape = shape;
        this.center = center.clone();
        this.sizeA = sizeA;
        this.sizeB = sizeB;
        this.halfAngle = halfAngle;
        this.yaw = yawOf(direction);
    }

    /* Shapes */

    public static Telegraph circle(@NotNull Location center, double radius) {
        return new Telegraph(TelegraphData.CIRCLE, center, radius, 0, Math.PI, null);
    }

    /** @param angle full opening in degrees */
    public static Telegraph cone(@NotNull Location origin, double radius, double angle, @NotNull Vector direction) {
        return new Telegraph(TelegraphData.CONE, origin, radius, 0, Math.toRadians(angle) / 2, direction);
    }

    /** @param length size along the direction, which is south when there is none */
    public static Telegraph rectangle(@NotNull Location center, double width, double length, @Nullable Vector direction) {
        return new Telegraph(TelegraphData.RECTANGLE, center, width / 2, length / 2, 0, direction);
    }

    /** A rectangle that starts at a point and fills away from it, for charges, thrusts and shots. */
    public static Telegraph lane(@NotNull Location from, @NotNull Vector direction, double length, double width) {
        Vector flat = direction.clone().setY(0);
        if (flat.lengthSquared() == 0) {
            flat = new Vector(0, 0, 1);
        }
        flat.normalize();
        Telegraph telegraph = rectangle(from.clone().add(flat.clone().multiply(length / 2)), width, length, flat);
        telegraph.flags |= TelegraphData.DIRECTIONAL;
        return telegraph;
    }

    /* Settings, to be made before show() */

    public Telegraph by(@Nullable LivingEntity caster) {
        this.caster = caster;
        return this;
    }

    public Telegraph style(@NotNull TelegraphStyle style) {
        if (style == TelegraphStyle.DOOM && shape != TelegraphData.CIRCLE) throw new IllegalArgumentException("Only circles can be drawn as " + style);
        this.style = style;
        return this;
    }

    /** Adds light that stands above the area. */
    public Telegraph volume(@NotNull TelegraphVolume volume) {
        this.volume = volume;
        return this;
    }

    /** Replaces the colours of the style. Enemies still see their warning colour. */
    public Telegraph color(@Nullable Color color) {
        this.color = color;
        return this;
    }

    /** Full height of the area around its centre. Low areas are still drawn over a few steps of a slope. */
    public Telegraph height(double height) {
        this.height = Math.max(MIN_HEIGHT, height);
        return this;
    }

    public Telegraph inner(double radius) {
        this.inner = radius;
        return this;
    }

    /** Fills the area until it bursts after that many ticks. */
    public Telegraph charge(int ticks) {
        this.charge = Math.clamp(ticks, 1, TelegraphData.MAX_TICKS - BURST_TICKS);
        if (active < 0) {
            active = BURST_TICKS;
        }
        return this;
    }

    /** Ticks the area stays, after its charge if it has one. Negative: until it is closed. */
    public Telegraph lasting(long ticks) {
        this.active = ticks < 0 || ticks > 1_000_000 ? -1 : (int) ticks;
        return this;
    }

    /** A single blow that runs through the area and is gone. */
    public Telegraph strike(int ticks) {
        flags |= TelegraphData.STRIKE;
        charge = 0;
        active = Math.max(MIN_STRIKE_TICKS, ticks);
        return this;
    }

    /** Shows the remaining time along the edge. */
    public Telegraph timer() {
        flags |= TelegraphData.TIMER;
        return this;
    }

    /** The charge runs from the edge to the middle. */
    public Telegraph gather() {
        flags |= TelegraphData.GATHER;
        return this;
    }

    /** Belongs to a creature and threatens nobody, so enemies see its real colours. */
    public Telegraph aura() {
        aura = true;
        return this;
    }

    /** Enemies do not see it at all. Nothing about it is sent to them. */
    public Telegraph alliesOnly() {
        alliesOnly = true;
        return this;
    }

    /**
     * Nobody else sees it, not even the caster. Nothing about it is sent to them. The condition is asked again in every
     * tick. With several of them all have to agree.
     */
    public Telegraph onlyFor(@NotNull Predicate<? super Player> viewers) {
        this.viewers = this.viewers == null ? viewers::test : this.viewers.and(viewers::test);
        return this;
    }

    /** Allies of the caster see it as clearly as the caster. Otherwise they only get a faint outline. */
    public Telegraph shared(boolean shared) {
        this.shared = shared;
        return this;
    }

    /** Stays under that creature until the charge is over or the creature is gone. */
    public Telegraph follow(@NotNull LivingEntity entity) {
        return follow(entity, new Vector());
    }

    public Telegraph follow(@NotNull LivingEntity entity, @NotNull Vector offset) {
        this.followed = entity;
        this.offset = offset.clone();
        return this;
    }

    public Telegraph show() {
        if (start >= 0) {
            return this;
        }
        start = now();
        center = settle(center);
        Spellbook.getInstance().getTelegraphManager().add(this);
        return this;
    }

    /* Changes while it is shown */

    public void radius(double radius) {
        if (Math.abs(radius - sizeA) > 0.01) {
            sizeA = radius;
            version++;
        }
    }

    public void face(@NotNull Vector direction) {
        double turned = yawOf(direction);
        if (turned != yaw) {
            yaw = turned;
            version++;
        }
    }

    public void move(@NotNull Location center) {
        this.center = settle(center);
    }

    /** Fades the area out. A blow that already landed finishes on its own. */
    @Override
    public void close() {
        if (start < 0 || end >= 0) {
            return;
        }
        boolean strike = (flags & TelegraphData.STRIKE) != 0;
        boolean burst = charge > 0 && active == BURST_TICKS && now() - start >= charge - 1;
        if (!strike && !burst) {
            end();
        }
    }

    /** @return true once it was closed or its time ran out */
    public boolean isOver() {
        return start >= 0 && (end >= 0 || active >= 0 && now() - start > charge + active);
    }

    /* Manager */

    /** @return false when it can be forgotten */
    boolean tick() {
        long age = now() - start;
        if (age < 0 || end >= 0 && now() - end > FADE_TICKS) {
            return false;
        }
        boolean endless = isEndless();
        if (active >= 0) {
            long over = age - charge - active;
            if (!endless && over > FADE_TICKS) {
                return false;
            }
            if (endless && over >= 0 && end < 0) {
                end();
            }
        }
        if (endless && !settled && age > charge + SETTLED_TICKS) {
            settled = true;
            version++;
        }
        if (followed != null && end < 0) {
            follow(age);
        }
        return true;
    }

    private void follow(long age) {
        if (charge > 0 && age >= charge) {
            followed = null;
        } else if (followed.isDead() || !followed.isValid() || followed.getWorld() != center.getWorld()) {
            // An interrupted charge never lands. Anything else stays where the creature left it.
            if (charge > 0 || followed.getWorld() != center.getWorld()) {
                end();
            }
            followed = null;
        } else {
            Location here = followed.getLocation().add(offset);
            center = followed.isOnGround() && offset.isZero() ? here : settle(here);
        }
    }

    private void end() {
        end = now();
        version++;
    }

    private long now() {
        return center.getWorld().getGameTime();
    }

    private boolean isEndless() {
        return active < 0 || charge + active > TelegraphData.MAX_TICKS;
    }

    boolean isVisibleTo(Player viewer) {
        if (viewers != null && !viewers.test(viewer)) {
            return false;
        }
        if (viewer == caster || viewer == followed) {
            return true;
        }
        boolean enemy = caster != null && Spellbook.canAttack(caster, viewer);
        if (enemy && alliesOnly) {
            return false;
        }
        // An area under a hidden creature would give it away.
        return followed == null || viewer.canSee(followed) && !(enemy && isHidden(followed));
    }

    /** Props such as banner holders are invisible too, but their area is meant to be seen. */
    private static boolean isHidden(LivingEntity entity) {
        return entity.hasPotionEffect(PotionEffectType.INVISIBILITY) || entity instanceof Player && entity.isInvisible();
    }

    boolean isDangerTo(Player viewer) {
        return !aura && caster != null && Spellbook.canAttack(caster, viewer);
    }

    /** Whether it is about to hit that player where they stand right now. */
    boolean threatens(Player player) {
        return charge > 0 && end < 0 && now() - start < charge && isDangerTo(player) && covers(player.getLocation());
    }

    boolean covers(Location place) {
        double x = place.getX() - center.getX(), z = place.getZ() - center.getZ();
        if (place.getWorld() != center.getWorld() || Math.abs(place.getY() - center.getY()) > height / 2) return false;
        double cos = Math.cos(yaw), sin = Math.sin(yaw), aside = x * cos + z * sin, ahead = z * cos - x * sin;
        if (shape == TelegraphData.RECTANGLE) return Math.abs(aside) <= sizeA && Math.abs(ahead) <= sizeB;
        double far = Math.hypot(x, z);
        return far <= sizeA && far >= inner && (shape == TelegraphData.CIRCLE || Math.abs(Math.atan2(aside, ahead)) <= halfAngle);
    }

    /** Areas without a caster belong to the world and may hurt, so they do not count. */
    boolean isOfAlly(Player viewer) {
        return Spellbook.isAlly(caster, viewer);
    }

    /** Skills of allies stay in the background, unless they are meant for them. */
    boolean isFaintFor(Player viewer) {
        return !shared && viewer != followed && isOfAlly(viewer);
    }

    int[] encodeFaint(int block, WarningColor warning) {
        int kept = flags & (TelegraphData.DIRECTIONAL | TelegraphData.GATHER);
        return TelegraphData.encode(block, shape, TelegraphStyle.PLAIN.ordinal(), kept,
                settled ? -1 : start, charge, isEndless() ? -1 : charge + active, sizeA, sizeB, height, inner, yaw, halfAngle,
                faint(primary(false, warning)), faint(secondary(false, warning)), end, seed);
    }

    /** The shader adds the colours to the ground as light, so darker ones are weaker. */
    static int faint(int color) {
        int faint = 0;
        for (int shift = 0; shift <= 16; shift += 8) {
            faint |= (int) ((color >> shift & 255) * FAINT) << shift;
        }
        return faint;
    }

    int[] encode(int block, boolean danger, WarningColor warning) {
        return TelegraphData.encode(block, shape | TelegraphData.volumeShape(volume), style.ordinal(),
                flags | TelegraphData.volumeFlags(volume) | (danger ? TelegraphData.DANGER : 0),
                settled ? -1 : start, charge, isEndless() ? -1 : charge + active, sizeA, sizeB, height, inner, yaw, halfAngle,
                primary(danger, warning), secondary(danger, warning), end, seed);
    }

    int primary(boolean danger, WarningColor warning) {
        return danger && !style.isUnmistakable() ? warning.primary() : color != null ? color.asRGB() : style.primary();
    }

    private int secondary(boolean danger, WarningColor warning) {
        return danger && !style.isUnmistakable() ? warning.secondary() : color != null ? color.mixColors(Color.WHITE).asRGB() : style.secondary();
    }

    /** Points of the outline around the centre, for players the shader cannot reach. */
    Vector[] outline(double scale) {
        double a = sizeA * scale, b = sizeB * scale;
        Vector[] points;
        if (shape == TelegraphData.CIRCLE) {
            points = new Vector[Math.clamp((int) (a * 5), 10, 96)];
            for (int i = 0; i < points.length; i++) {
                double angle = 2 * Math.PI * i / points.length;
                points[i] = new Vector(Math.sin(angle) * a, 0, Math.cos(angle) * a);
            }
        } else if (shape == TelegraphData.RECTANGLE) {
            int perSide = Math.clamp((int) (Math.max(a, b) * 3), 3, 32);
            points = new Vector[perSide * 4];
            for (int i = 0; i < perSide; i++) {
                double t = 2.0 * i / perSide - 1;
                points[i * 4] = new Vector(a, 0, b * t);
                points[i * 4 + 1] = new Vector(-a, 0, -b * t);
                points[i * 4 + 2] = new Vector(-a * t, 0, b);
                points[i * 4 + 3] = new Vector(a * t, 0, -b);
            }
        } else {
            int side = Math.clamp((int) (a * 2), 3, 32), arc = Math.clamp((int) (a * halfAngle * 4), 4, 64);
            points = new Vector[side * 2 + arc + 1];
            for (int i = 0; i < side; i++) {
                double far = a * i / side;
                points[i * 2] = new Vector(Math.sin(halfAngle) * far, 0, Math.cos(halfAngle) * far);
                points[i * 2 + 1] = new Vector(-Math.sin(halfAngle) * far, 0, Math.cos(halfAngle) * far);
            }
            for (int i = 0; i <= arc; i++) {
                double angle = halfAngle * (2.0 * i / arc - 1);
                points[side * 2 + i] = new Vector(Math.sin(angle) * a, 0, Math.cos(angle) * a);
            }
        }
        double cos = Math.cos(yaw), sin = Math.sin(yaw);
        for (Vector point : points) {
            double x = point.getX(), z = point.getZ();
            point.setX(x * cos - z * sin).setZ(x * sin + z * cos);
        }
        return points;
    }

    /** How far the charge is, 1 when there is none. */
    double progress() {
        return charge == 0 ? 1 : Math.clamp((now() - start) / (double) charge, 0.0, 1.0);
    }

    /** Whether there is more left of it than its fading remains. */
    boolean isRunning() {
        return end < 0 && (active < 0 || now() - start <= charge + active);
    }

    /** Distance from the centre to the furthest point. */
    double reach() {
        return shape == TelegraphData.RECTANGLE ? Math.hypot(sizeA, sizeB) : sizeA;
    }

    Location center() {
        return center;
    }

    /** A copy of the spot that decides to which zone it belongs. A lane counts where it begins, as its middle may lie behind a wall. */
    Location origin() {
        Location origin = center.clone();
        return (flags & TelegraphData.DIRECTIONAL) == 0 ? origin : origin.add(Math.sin(yaw) * sizeB, 0, -Math.cos(yaw) * sizeB);
    }

    /** The creature the area moves with right now. */
    @Nullable LivingEntity followed() {
        return end < 0 ? followed : null;
    }

    Vector offset() {
        return offset;
    }

    /** Changes when the client needs new data. The position is not part of it. */
    int version() {
        return version;
    }

    private static double yawOf(@Nullable Vector direction) {
        return direction == null || direction.getX() == 0 && direction.getZ() == 0 ? 0
                : Math.atan2(-direction.getX(), direction.getZ());
    }

    /** The ground below a spot in the air, so that a jump does not lift the area. */
    private static Location settle(Location location) {
        Location settled = location.clone();
        if (!location.getBlock().isPassable()) {
            return settled;
        }
        RayTraceResult hit = location.getWorld().rayTraceBlocks(location.clone().add(0, 0.01, 0), new Vector(0, -1, 0), 3.5,
                FluidCollisionMode.NEVER, true);
        if (hit != null) {
            settled.setY(hit.getHitPosition().getY());
        }
        return settled;
    }
}
