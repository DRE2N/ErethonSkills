package de.erethon.spellbook.spells.assassin.sharpshooter;

import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import de.erethon.spellbook.traits.assassin.sharpshooter.SharpshooterBasicAttack;
import net.kyori.adventure.text.Component;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * A beam the caster steers slowly. Where it ends it leaves a black hole that draws enemies in. Every shot of the caster
 * or an ally into the hole hits everyone it holds. In the end it collapses.
 */
@Controls({Control.PULL, Control.LAUNCH})
public class SingularityCannon extends SharpshooterBaseSpell {

    private static final NamespacedKey SLOW_KEY = new NamespacedKey("spellbook", "singularity_cannon");
    private static final int DAMAGE_INTERVAL = 5;

    private final int chargeTicks = Math.max(1, data.getInt("chargeTicks", 20));
    private final int beamTicks = Math.max(DAMAGE_INTERVAL, data.getInt("beamTicks", 50));
    private final int holeTicks = Math.max(10, data.getInt("holeTicks", 90));
    private final double beamRange = data.getDouble("beamRange", 40);
    private final double beamWidth = data.getDouble("beamWidth", 1.5);
    private final double turnDegrees = data.getDouble("turnDegreesPerTick", 3);
    private final double movementSlow = Math.clamp(data.getDouble("movementSlow", 0.7), 0, 1);
    private final double holeRadius = data.getDouble("holeRadius", 6);
    private final double holePull = data.getDouble("holePull", 0.26);
    /** Shares of the full damage. The beam deals its share if it stays on the target all the time. */
    private final double beamShare = data.getDouble("beamShare", 0.6);
    private final double shotShare = data.getDouble("shotShare", 0.2);
    private final double collapseShare = data.getDouble("collapseShare", 0.4);
    private final Set<UUID> bosses = new HashSet<>();

    private Vector aim;
    private Vector end;
    private ItemDisplay core;
    private ItemDisplay glow;
    private ItemDisplay twist;
    private ItemDisplay source;
    private ItemDisplay sourceShell;
    private GravityWell hole;
    private Telegraph ground;
    private int holeAge;

    public SingularityCannon(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        tickInterval = 0;
        keepAliveTicks = chargeTicks + beamTicks + holeTicks + 5;
    }

    @Override
    protected int castTicks() {
        return chargeTicks;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        aim = caster.getEyeLocation().getDirection();
        slowCaster(true);
        Location muzzle = front();
        source = trackVfx(SkillModel.spawn(look, muzzle, SharpshooterBasicAttack.THEME, "void", 0.05f));
        sourceShell = trackVfx(SkillModel.spawn(look, muzzle, SharpshooterBasicAttack.THEME, "shell", 0.1f));
        SkillSound.play(caster, "sharpshooter/charge", 1.8f, 22f / (chargeTicks + 2f));
        return true;
    }

    private Location front() {
        return caster.getEyeLocation().add(aim.clone().multiply(1.6)).add(0, -0.25, 0);
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (currentTicks <= chargeTicks) {
            aim = turn(aim, caster.getEyeLocation().getDirection(), Math.toRadians(turnDegrees * 2));
            showCharge();
        } else if (currentTicks <= chargeTicks + beamTicks) {
            beam();
            if (currentTicks == chargeTicks + beamTicks) openHole();
        } else if (hole != null) {
            tickHole();
        }
    }

    /** Follows the view, but not faster than the limit. */
    static Vector turn(Vector from, Vector to, double limit) {
        double angle = from.angle(to);
        if (!(angle > limit)) return to.clone().normalize();
        Vector axis = from.getCrossProduct(to);
        if (axis.lengthSquared() < 1.0E-8) axis = new Vector(0, 1, 0);
        return from.clone().rotateAroundAxis(axis.normalize(), limit).normalize();
    }

    private void showCharge() {
        Location muzzle = front();
        float share = currentTicks / (float) chargeTicks;
        SkillVfx.move(source, muzzle);
        SkillVfx.move(sourceShell, muzzle);
        if (currentTicks % 4 == 1) {
            SkillModel.pose(source, new Vector3f(), new Vector3f(0.15f + 0.55f * share), new Quaternionf(), 4);
            SkillModel.pose(sourceShell, new Vector3f(), new Vector3f(0.3f + 0.9f * share),
                    new Quaternionf().rotateXYZ(currentTicks * 0.3f, currentTicks * 0.2f, 0), 4);
            // Rings that close on the source.
            SkillModel.ring(look, muzzle, aim, SharpshooterBasicAttack.THEME, 3.2f, 0.5f, 7);
        }
    }

    private void beam() {
        int age = currentTicks - chargeTicks;
        aim = turn(aim, caster.getEyeLocation().getDirection(), Math.toRadians(turnDegrees));
        Location from = front();
        RayTraceResult block = from.getWorld().rayTraceBlocks(from, aim, beamRange, FluidCollisionMode.NEVER, true);
        end = block == null ? from.toVector().add(aim.clone().multiply(beamRange)) : block.getHitPosition();
        float beat = (float) (1 + 0.12 * Math.sin(age * 1.7));
        float width = (float) beamWidth * Math.min(1f, age / 3f) * beat;
        if (core == null) {
            core = trackVfx(SkillModel.beam(look, from, end, SharpshooterBasicAttack.THEME, "beam", 0.05f));
            glow = trackVfx(SkillModel.beam(look, from, end, SharpshooterBasicAttack.THEME, "beam_glow", 0.05f));
            twist = trackVfx(SkillModel.beam(look, from, end, SharpshooterBasicAttack.THEME, "beam_twist", 0.05f));
            SkillSound.play(caster.getEyeLocation(), "sharpshooter/pierce", 3f, 0.7f);
            SkillModel.ring(look, from, aim, SharpshooterBasicAttack.THEME, 0.5f, 5f, 10);
        }
        SkillVfx.move(source, from);
        SkillVfx.move(sourceShell, from);
        SkillModel.stretch(core, from.toVector(), end, width);
        SkillModel.stretch(glow, from.toVector(), end, width * 2.6f);
        stretchTwist(from.toVector(), width * 1.5f, age);
        Location impact = end.toLocation(from.getWorld());
        if (age % 28 == 1) SkillSound.play(caster, "sharpshooter/beam_loop", 2f, 1f);
        if (age % 3 == 0) {
            Vector back = block == null || block.getHitBlockFace() == null ? aim.clone().multiply(-1) : block.getHitBlockFace().getDirection();
            SkillModel.ring(look, impact, back, SharpshooterBasicAttack.THEME, 0.5f, 3f, 7);
            SkillModel.scatter(look, impact, back, SharpshooterBasicAttack.THEME, "shard", 5, 2.6, 0.9, 0.7f, 8);
        }
        if (age % DAMAGE_INTERVAL == 0) {
            double share = beamShare * DAMAGE_INTERVAL / beamTicks;
            for (LivingEntity target : inBeam(from, end)) {
                if (damage(target, share)) control(target, 6);
            }
        }
    }

    private void stretchTwist(Vector from, float width, int age) {
        Vector span = end.clone().subtract(from);
        SkillVfx.move(twist, from.clone().add(span.clone().multiply(0.5)).toLocation(caster.getWorld()));
        SkillModel.pose(twist, new Vector3f(), new Vector3f((float) span.length(), width, width),
                SkillVfx.projectileRotation(span).rotateX(age * 0.5f), 1);
    }

    private List<LivingEntity> inBeam(Location from, Vector to) {
        Vector span = to.clone().subtract(from.toVector());
        double length = Math.max(0.1, span.length());
        Vector direction = span.multiply(1 / length);
        return from.getWorld().getNearbyEntities(BoundingBox.of(from.toVector(), to).expand(beamWidth + 1),
                        entity -> entity instanceof LivingEntity living && Spellbook.canAttack(caster, living)
                                && living.getBoundingBox().expand(beamWidth / 2).rayTrace(from.toVector(), direction, length) != null)
                .stream().map(LivingEntity.class::cast).toList();
    }

    private void openHole() {
        slowCaster(false);
        SkillSound.stop(caster.getLocation(), "sharpshooter/beam_loop");
        Location from = front();
        for (ItemDisplay display : List.of(core, glow, twist, source, sourceShell)) display.remove();
        SkillModel.flash(look, from, end, SharpshooterBasicAttack.THEME, "beam", (float) beamWidth * 1.6f, 6);
        Location center = end.clone().subtract(aim.clone().multiply(0.8)).toLocation(caster.getWorld());
        RayTraceResult floor = center.getWorld().rayTraceBlocks(center, new Vector(0, -1, 0), 8, FluidCollisionMode.NEVER, true);
        double floorY = floor == null ? center.getY() - 2 : floor.getHitPosition().getY();
        // Low enough to be reached on foot and high enough to be seen as a whole.
        center.setY(floorY + 2.2);
        hole = new GravityWell(look, caster, center, holeRadius, 1.9f, this::shot);
        Location below = center.clone();
        below.setY(floorY);
        ground = telegraphCircle(below, holeRadius).gather().lasting(holeTicks).timer().show();
        SkillSound.play(center, "sharpshooter/hole", 2.4f, 1f);
        SkillModel.ring(look, center, new Vector(0, 1, 0), SharpshooterBasicAttack.THEME, (float) holeRadius * 2.6f, 1.5f, 10);
    }

    private void tickHole() {
        holeAge++;
        hole.tick();
        if (holeAge % 2 == 0) hole.pull(holePull, target -> !bosses.contains(target.getUniqueId()));
        if (holeAge % 20 == 0) {
            SkillSound.play(hole.center(), "sharpshooter/hole", 1.4f, 0.8f);
            for (LivingEntity target : hole.targets()) control(target, 8);
        }
        // The sound draws in for nine ticks before it bursts.
        if (holeAge == holeTicks - 9) SkillSound.play(hole.center(), "sharpshooter/collapse", 3f, 1f);
        if (holeAge >= holeTicks) collapse();
    }

    private void shot(LivingEntity shooter, double charge) {
        Location center = hole.center();
        SkillSound.play(center, "sharpshooter/burst", 1.4f, 1.3f - 0.3f * (float) charge);
        SkillModel.ring(look, center, new Vector(0, 1, 0), SharpshooterBasicAttack.THEME, 1.5f, (float) holeRadius * 1.6f, 9);
        for (LivingEntity target : hole.targets()) {
            damage(target, shotShare * (0.4 + 0.6 * charge));
            SkillModel.flash(look, center, target.getLocation().add(0, target.getHeight() / 2, 0).toVector(),
                    SharpshooterBasicAttack.THEME, "beam", 0.35f, 6);
        }
    }

    private void collapse() {
        Location center = hole.center();
        for (LivingEntity target : hole.targets()) {
            if (!damage(target, collapseShare) || control(target, 45)) continue;
            Vector out = target.getLocation().toVector().subtract(center.toVector()).setY(0);
            if (out.lengthSquared() > 0.01) out.normalize().multiply(0.5);
            Spellbook.push(caster, target, out.setY(0.6));
        }
        GravitySnare.showBurst(look, center, (float) holeRadius * 1.25f);
        SkillModel.pop(look, center, SharpshooterBasicAttack.THEME, "orb", 2f, 0.05f, 5);
        ItemDisplay flare = SkillModel.spawn(look, center, SharpshooterBasicAttack.THEME, "flare", 10f);
        flare.setBillboard(Display.Billboard.CENTER);
        var plugin = Spellbook.getInstance().getImplementer();
        plugin.getServer().getScheduler().runTaskLater(plugin, () ->
                SkillModel.pose(flare, new Vector3f(), new Vector3f(0.01f), new Quaternionf(), 9), 2);
        plugin.getServer().getScheduler().runTaskLater(plugin, flare::remove, 12);
        telegraphCircle(center.clone().add(0, -2.2, 0), holeRadius).volume(TelegraphVolume.WAVE).strike(14).show();
        hole.close();
        hole = null;
        endSpell();
    }

    /** @return whether the target is a boss, which cannot be moved */
    private boolean control(LivingEntity target, double pressure) {
        boolean boss = BossControl.apply(caster, target, pressure);
        if (boss) bosses.add(target.getUniqueId());
        return boss;
    }

    private boolean damage(LivingEntity target, double share) {
        double damage = Spellbook.getVariedAttributeBasedDamage(data, caster, target, true, Attribute.ADVANTAGE_MAGICAL) * share;
        double before = target.getHealth() + target.getAbsorptionAmount();
        CombatSourceContext.runSpell(this, () -> target.damage(damage, caster, PDamageType.MAGIC));
        return target.getHealth() + target.getAbsorptionAmount() < before;
    }

    private void slowCaster(boolean slow) {
        AttributeInstance speed = caster.getAttribute(Attribute.MOVEMENT_SPEED);
        if (speed == null) return;
        speed.removeModifier(SLOW_KEY);
        if (slow) {
            speed.addTransientModifier(new AttributeModifier(SLOW_KEY, -movementSlow, AttributeModifier.Operation.MULTIPLY_SCALAR_1));
        }
    }

    @Override
    protected void cleanup() {
        slowCaster(false);
        SkillSound.stop(caster.getLocation(), "sharpshooter/beam_loop");
        if (hole != null) hole.close();
        if (ground != null) ground.close();
        super.cleanup();
    }

    @Override
    protected void addSpellPlaceholders() {
        addSeconds("beamSeconds", beamTicks);
        addSeconds("holeSeconds", holeTicks);
    }

    private void addSeconds(String name, int ticks) {
        spellAddedPlaceholders.add(Component.text(ticks / 20.0, VALUE_COLOR));
        placeholderNames.add(name);
    }
}
