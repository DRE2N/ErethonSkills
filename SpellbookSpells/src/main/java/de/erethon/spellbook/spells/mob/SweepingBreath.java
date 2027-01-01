package de.erethon.spellbook.spells.mob;

import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphStyle;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.spells.vfx.PlainParticles;
import de.erethon.spellbook.spells.vfx.SkillLook;
import de.erethon.spellbook.spells.vfx.SkillModel;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Breathes fire while its head turns from its right to its left. Everybody burns at most once.
 *
 * <p>It lasts from {@code castTicks} until {@code endTicks}. The head turns {@code swing} degrees to each side, and the
 * fire is {@code flame} degrees wide to each side of it. {@code hand} is the mouth.
 */
public class SweepingBreath extends MobSpell {

    private static final double HEIGHT = 2.5;
    /** So many models leave the mouth in every tick. */
    private static final int FLAMES = 3;
    private static final int FLIGHT_TICKS = 7;

    private final int aimTicks = data.getInt("aimTicks", castTicks / 2);
    private final int endTicks = data.getInt("endTicks", castTicks + 16);
    private final double reach = data.getDouble("radius", 5) * size;
    private final double swing = data.getDouble("swing", 27);
    private final double flame = data.getDouble("flame", 14);
    private final Set<UUID> burnt = new HashSet<>();
    private Telegraph telegraph;

    public SweepingBreath(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = endTicks;
    }

    @Override
    public boolean isActing() {
        return !interrupted && !shouldRemove();
    }

    @Override
    public boolean onCast() {
        telegraph = telegraphCone(mouth(), reach, 2 * (swing + flame), facing()).style(TelegraphStyle.FIRE).charge(castTicks).show();
        return super.onCast();
    }

    /** On the ground below it. */
    private Location mouth() {
        Location mouth = hand();
        mouth.setY(caster.getLocation().getY());
        return mouth;
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (currentTicks < aimTicks) {
            telegraph.face(facing());
            telegraph.move(mouth());
        }
        if (currentTicks < castTicks) return;
        double head = headAt(currentTicks, castTicks, endTicks, swing);
        Vector ahead = facing();
        // Turning by a negative angle goes from the front to the right.
        if (currentTicks % 2 == 0) flames(hand(), ahead.clone().rotateAroundY(-Math.toRadians(head)));
        Location mouth = mouth();
        for (LivingEntity victim : enemies(mouth, reach, HEIGHT)) {
            Vector there = victim.getLocation().toVector().subtract(mouth.toVector());
            double forward = there.getX() * ahead.getX() + there.getZ() * ahead.getZ(), right = there.getZ() * ahead.getX() - there.getX() * ahead.getZ();
            if (burns(head, forward, right, reach, flame) && caster.hasLineOfSight(victim) && burnt.add(victim.getUniqueId())) strike(victim);
        }
    }

    /** @return where the head points in that tick, in degrees to its right */
    static double headAt(int tick, int from, int until, double swing) {
        return swing - 2 * swing * Math.clamp((tick - from) / (double) (until - from), 0, 1);
    }

    /**
     * @param head    where it points, in degrees to its right
     * @param forward how far somebody stands in front of its mouth
     * @param right   how far they stand to its right
     */
    static boolean burns(double head, double forward, double right, double reach, double flame) {
        return Math.hypot(forward, right) <= reach && Math.abs(Math.toDegrees(Math.atan2(right, forward)) - head) <= flame;
    }

    /** They fly as far as the fire burns. */
    private void flames(Location from, Vector way) {
        SkillLook painted = SkillLook.painted(caster);
        for (int i = 0; i < FLAMES; i++) {
            SkillModel.fly(painted, from, spread(way).multiply(reach * (0.75 + Math.abs(random(0.25)))), "bladeweaver", "flame",
                    (float) (0.3 * size), (float) (1.1 * size), FLIGHT_TICKS);
        }
        PlainParticles.show(caster, from, viewer -> {
            double speed = 0.09 * reach;
            for (int i = 0; i < 9; i++) {
                Vector spread = spread(way);
                viewer.spawnParticle(Particle.FLAME, from, 0, spread.getX(), spread.getY(), spread.getZ(), speed * (0.6 + Math.abs(random(0.4))));
            }
            viewer.spawnParticle(Particle.SMOKE, from, 0, way.getX(), way.getY() + 0.1, way.getZ(), speed * 0.7);
            if (currentTicks % 3 == 0) viewer.spawnParticle(Particle.LAVA, from, 1);
        });
    }

    private static Vector spread(Vector way) {
        return new Vector(random(0.22), random(0.12) - 0.1, random(0.22)).add(way);
    }

    private static double random(double most) {
        return ThreadLocalRandom.current().nextDouble(-most, most);
    }

    @Override
    protected void cleanup() {
        if (telegraph != null) telegraph.close();
        super.cleanup();
    }
}
