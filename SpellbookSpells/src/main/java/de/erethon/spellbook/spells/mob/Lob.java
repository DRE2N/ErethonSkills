package de.erethon.spellbook.spells.mob;

import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.spells.vfx.ModelProp;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

/**
 * Throws something in a high arc. It bursts where it lands and can leave a cloud behind.
 *
 * <p>{@code thrown} has the {@code model} and the {@code trail}. {@code cloud} has the {@code model}, the {@code radius},
 * the {@code ticks} it stays and the {@code effects} for whoever stands in it, which it gives {@code every} so many ticks.
 */
public class Lob extends Strike {

    static final int SHORTEST_FLIGHT = 10;
    static final int LONGEST_FLIGHT = 20;
    private static final double TICKS_PER_BLOCK = 1.4;
    private static final double HEIGHT_PER_BLOCK = 0.28;
    private static final double LOWEST_ARC = 0.8;
    private static final double HIGHEST_ARC = 3.5;
    /** So much room it leaves below a ceiling. */
    private static final double CEILING_GAP = 0.7;

    private final ConfigurationSection cloud = data.getConfigurationSection("cloud");
    private int flight;
    private Location from;
    private Location position;
    private double peak;
    private ModelProp model;
    private int landedAt = -1;
    private Telegraph cloudArea;

    public Lob(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = -1;
    }

    @Override
    protected boolean onPrecast() {
        if (!super.onPrecast()) return false;
        if (target != null) flight = flight(target.getLocation().distance(caster.getLocation()));
        return true;
    }

    @Override
    protected int warningTicks() {
        return castTicks + flight;
    }

    static int flight(double distance) {
        return (int) Math.clamp(Math.round(distance * TICKS_PER_BLOCK), SHORTEST_FLIGHT, LONGEST_FLIGHT);
    }

    /**
     * How high it is above the straight way.
     *
     * @param share of the way
     * @param peak  the height in the middle
     */
    static double arc(double share, double peak) {
        return 4 * peak * share * (1 - share);
    }

    /** It only leaves the hand. The rest happens where it lands. */
    @Override
    protected void act() {
        from = hand();
        position = from.clone();
        peak = peak();
        model = ModelProp.show(data.getString("thrown.model", ""), from, size);
    }

    /** Caves can be low. */
    private double peak() {
        double wanted = Math.clamp(from.distance(place) * HEIGHT_PER_BLOCK, LOWEST_ARC, HIGHEST_ARC);
        Location middle = from.clone().add(place).multiply(0.5);
        RayTraceResult ceiling = middle.getWorld().rayTraceBlocks(middle, new Vector(0, 1, 0), wanted + CEILING_GAP, FluidCollisionMode.NEVER, true);
        return ceiling == null ? wanted : Math.max(0, ceiling.getHitPosition().getY() - middle.getY() - CEILING_GAP);
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (currentTicks <= castTicks) return;
        if (model != null) model.tick();
        if (landedAt < 0) fly();
        else linger(currentTicks - landedAt);
    }

    private void fly() {
        double share = Math.min(1, (double) (currentTicks - castTicks) / flight);
        Location next = from.clone().add(place.clone().subtract(from).multiply(share)).add(0, arc(share, peak), 0);
        next.setRotation(from.getYaw(), 0);
        Vector way = next.toVector().subtract(position.toVector());
        RayTraceResult hit = share == 1 || way.isZero() ? null : position.getWorld().rayTraceBlocks(position, way, way.length(), FluidCollisionMode.NEVER, true);
        position = hit == null ? next : hit.getHitPosition().toLocation(next.getWorld());
        if (model != null) model.move(position);
        burst(position, 0.24, 0.12, data.getStringList("thrown.trail"));
        if (share == 1 || hit != null) land();
    }

    private void land() {
        landedAt = currentTicks;
        // If it hit a wall, there is nothing left of the danger that was shown.
        if (position.distance(place) > 1) telegraph.close();
        if (model != null) model.end();
        model = null;
        place = floor(position);
        super.act();
        if (cloud == null) {
            endSpell();
            return;
        }
        model = ModelProp.show(cloud.getString("model", ""), place, size);
        if (model != null) model.begin("rise");
        cloudArea = telegraphCircle(place, cloud.getDouble("radius", 1.5) * size).style(style).lasting(cloud.getInt("ticks", 80)).show();
    }

    private void linger(int age) {
        int every = Math.max(1, cloud.getInt("every", 20));
        double wide = cloud.getDouble("radius", 1.5) * size;
        if (age % 3 == 0) burst(place.clone().add(0, 0.6, 0), wide, 0.35, data.getStringList("thrown.trail"));
        if (age % every == every / 2) {
            for (LivingEntity victim : enemies(place, wide, 1.8)) addEffects(victim, cloud.getConfigurationSection("effects"));
        }
        if (age >= cloud.getInt("ticks", 80)) endSpell();
    }

    @Override
    protected void cleanup() {
        if (model != null) model.end();
        if (cloudArea != null) cloudArea.close();
        super.cleanup();
    }
}
