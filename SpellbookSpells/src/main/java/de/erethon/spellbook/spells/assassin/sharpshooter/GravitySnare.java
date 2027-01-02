package de.erethon.spellbook.spells.assassin.sharpshooter;

import de.erethon.spellbook.spells.vfx.SkillProp;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.spells.vfx.SkillLook;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.spells.Recastable;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.traits.assassin.sharpshooter.SharpshooterBasicAttack;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * A clamp that opens a gravity field where it hits, or in the middle of its way if the key is pressed again. The pull grows
 * until the core is ripe. A shot into it bursts the field: everyone inside is hurt and thrown together. A full shot hurts
 * twice as much, and throws everyone high into the air once the core is ripe. Without a shot it only collapses.
 */
@Controls({Control.PULL, Control.SLOW, Control.LAUNCH})
public class GravitySnare extends SharpshooterBaseSpell implements Recastable {

    private static final int OPENING_TICKS = 6;
    private static final int LONGEST_FLIGHT = 60;
    private static final int THROW_TICKS = 8;
    private static final double THROW_SPEED = 1.3;
    /** The pull at the start and what comes on top until the end, as shares of the usual one. */
    private static final double FIRST_PULL = 0.5, MORE_PULL = 1;
    private static final double FULL_SHOT = 0.9;
    private static final int TONE_TICKS = 10;

    private final double projectileSpeed = data.getDouble("projectileSpeed", 1.4);
    private final double snareRadius = data.getDouble("snareRadius", 4.5);
    private final int snareTicks = (int) Math.round(data.getDouble("snareDuration", 3.5) * 20);
    private final double pullStrength = data.getDouble("pullStrength", 0.2);
    private final double burstMultiplier = data.getDouble("burstMultiplier", 1.5);
    private final double fullBurstMultiplier = data.getDouble("fullBurstMultiplier", 2 * burstMultiplier);
    private final double burstYank = data.getDouble("burstYank", 0.7);
    private final EffectData slow = Spellbook.getEffectData("Slow");
    private final Set<UUID> caught = new HashSet<>();
    private final Set<UUID> bosses = new HashSet<>();

    private Vector direction;
    private Location position;
    private SkillProp clamp;
    private GravityWell well;
    private Telegraph ground;
    private final double ripeShare = data.getDouble("ripeShare", 0.5);
    private final double ripeLift = data.getDouble("ripeLift", 0.8);
    private final double collapseMultiplier = data.getDouble("collapseMultiplier", 0.5);
    private int openTicks;
    private int flight;
    private double speed = projectileSpeed;
    private int longest = LONGEST_FLIGHT;
    private boolean ripe;

    public GravitySnare(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        tickInterval = 0;
        keepAliveTicks = LONGEST_FLIGHT + snareTicks + 4 * THROW_TICKS + 10;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        direction = caster.getEyeLocation().getDirection();
        position = SharpshooterBasicAttack.seekerTip(caster);
        clamp = model("snare_core", position, 0.6);
        clamp.turn(direction);
        SkillModel.ring(look, position, direction, SharpshooterBasicAttack.THEME, 0.2f, 1.4f, 7);
        SkillSound.play(caster, "sharpshooter/hook", 0.8f, 0.7f);
        return true;
    }

    @Override
    public boolean recast() {
        if (position == null || well != null || shouldRemove()) return false;
        open(position);
        return true;
    }

    @Override
    public Recast recastState() {
        return position == null || well != null || shouldRemove() ? Recast.OVER : Recast.READY;
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (well == null) {
            fly();
            return;
        }
        openTicks++;
        well.tick();
        if (openTicks >= snareTicks) {
            collapse();
            return;
        }
        if (openTicks < OPENING_TICKS) return;
        for (LivingEntity target : well.targets()) {
            if (caught.add(target.getUniqueId())) enter(target);
        }
        double age = openTicks / (double) snareTicks;
        if (!ripe && age >= ripeShare) ripen();
        if (openTicks % TONE_TICKS == 0) {
            SkillSound.play(well.center(), "sharpshooter/ready", 0.5f, 0.5f + 0.5f * (float) age);
        }
        if (openTicks % 2 == 0) well.pull(pullStrength * (FIRST_PULL + MORE_PULL * age), target -> !bosses.contains(target.getUniqueId()));
    }

    /** From now on a full shot throws everyone up. */
    private void ripen() {
        ripe = true;
        clamp.pose("ripe");
        SkillSound.play(well.center(), "sharpshooter/ready", 1f, 1.1f);
        SkillModel.ring(look, well.center(), new Vector(0, 1, 0), SharpshooterBasicAttack.THEME, 0.8f, 3f, 8);
    }

    private void fly() {
        flight++;
        RayTraceResult block = position.getWorld().rayTraceBlocks(position, direction, speed, FluidCollisionMode.NEVER, true);
        // A field that was thrown carries its enemies along.
        RayTraceResult creature = openTicks > 0 ? null : position.getWorld().rayTraceEntities(position, direction, speed, 0.6,
                entity -> entity instanceof LivingEntity living && Spellbook.canAttack(caster, living));
        if (creature != null || block != null) {
            Vector point = (creature != null ? creature : block).getHitPosition();
            // Away from the surface, or the ball would stick in the wall.
            open(point.subtract(direction.clone().multiply(0.6)).toLocation(position.getWorld()));
            return;
        }
        position.add(direction.clone().multiply(speed));
        clamp.move(position);
        if (flight % 4 == 1) SkillModel.ring(look, position, direction, SharpshooterBasicAttack.THEME, 0.5f, 0.9f, 7);
        if (flight * speed >= range || flight >= longest) open(position);
    }

    /** The pressure of a Concussive Blast throws the field away, with everyone it holds. */
    void blast(Location from, Vector way, double reach, double degrees) {
        if (well == null || openTicks >= snareTicks) return;
        Vector there = well.center().toVector().subtract(from.toVector());
        if (there.length() > reach + 1 || there.length() > 1.5 && Math.toDegrees(there.angle(way)) > degrees + 10) return;
        for (LivingEntity target : well.targets()) {
            if (bosses.contains(target.getUniqueId())) continue;
            Spellbook.push(caster, target, way.clone().multiply(THROW_SPEED).setY(Math.max(0.2, way.getY())));
        }
        position = well.center().clone();
        well.close();
        well = null;
        ground.close();
        direction = way.clone();
        speed = THROW_SPEED;
        longest = THROW_TICKS;
        flight = 0;
        clamp.pose("fly");
    }

    private void open(Location at) {
        Location center = at.clone();
        RayTraceResult floor = at.getWorld().rayTraceBlocks(at, new Vector(0, -1, 0), 4, FluidCollisionMode.NEVER, true);
        double ground = floor == null ? at.getY() - 1.2 : floor.getHitPosition().getY();
        center.setY(Math.max(at.getY(), ground + 1.2));
        well = new GravityWell(look, caster, center, snareRadius, 0.9f, this::burst);
        well.slim();
        center.setRotation(0, 0);
        clamp.move(center);
        clamp.turn(new Vector(0, 0, 1));
        clamp.resize(1);
        clamp.play("open", OPENING_TICKS, ripe ? "ripe" : "hold");
        Location below = center.clone();
        below.setY(ground);
        this.ground = telegraphCircle(below, snareRadius).gather().charge(OPENING_TICKS).lasting(Math.max(OPENING_TICKS, snareTicks - openTicks)).timer().show();
        SkillSound.play(center, "sharpshooter/snare", 1.4f, 1f);
        SkillModel.ring(look, center, new Vector(0, 1, 0), SharpshooterBasicAttack.THEME, (float) snareRadius * 2.2f, 0.8f, 9);
    }

    private void enter(LivingEntity target) {
        boolean confirmed = damage(target, 1);
        if (confirmed) impact(target, well.center().toVector().subtract(target.getLocation().toVector()), Impact.LIGHT);
        if (BossControl.apply(caster, target, confirmed ? 30 : 0)) {
            bosses.add(target.getUniqueId());
            return;
        }
        target.addEffect(caster, slow, Math.max(10, snareTicks - openTicks), target instanceof Player ? 1 : 2);
    }

    private void burst(LivingEntity shooter, double charge) {
        if (openTicks >= snareTicks) return;
        boolean high = ripe && charge >= FULL_SHOT;
        Location center = well.center();
        for (LivingEntity target : well.targets()) {
            if (!damage(target, burstMultiplier + (fullBurstMultiplier - burstMultiplier) * charge)) continue;
            if (BossControl.apply(caster, target, 20 + 20 * charge)) continue;
            Vector in = inwards(target, center);
            if (Spellbook.push(caster, target, in.clone().setY(high ? ripeLift : 0.42))) openings().launched(caster, target);
            impact(target, in, high ? Impact.HEAVY : Impact.MEDIUM);
        }
        SkillSound.play(center, "sharpshooter/burst", 1.8f, 1.08f - 0.16f * (float) charge);
        showBurst(look, center, (float) snareRadius * (0.7f + 0.25f * (float) charge));
        finish();
    }

    private Vector inwards(LivingEntity target, Location center) {
        Vector way = center.toVector().subtract(target.getLocation().toVector()).setY(0);
        double distance = way.length();
        if (distance > 0.3) way.multiply(Math.min(burstYank, distance * 0.35) / distance);
        return way;
    }

    /** Nobody shot it. It falls into itself and takes everyone along, but not as hard. */
    private void collapse() {
        Location center = well.center();
        for (LivingEntity target : well.targets()) {
            if (!damage(target, collapseMultiplier) || BossControl.apply(caster, target, 10)) continue;
            Vector in = inwards(target, center);
            Spellbook.push(caster, target, in.clone().setY(0.15));
            impact(target, in, Impact.LIGHT);
        }
        SkillSound.play(center, "sharpshooter/snare", 1.2f, 1.4f);
        SkillModel.ring(look, center, new Vector(0, 1, 0), SharpshooterBasicAttack.THEME, (float) snareRadius * 2, 0.5f, 7);
        finish();
    }

    static void showBurst(SkillLook look, Location center, float reach) {
        SkillModel.pop(look, center, SharpshooterBasicAttack.THEME, "shell", 0.6f, reach * 1.9f, 7);
        SkillModel.ring(look, center, new Vector(0, 1, 0), SharpshooterBasicAttack.THEME, 0.6f, reach * 2.3f, 11);
        SkillModel.ring(look, center, new Vector(1, 0.5, 0.2), SharpshooterBasicAttack.THEME, 0.4f, reach * 1.7f, 9);
        SkillModel.ring(look, center, new Vector(-0.3, 0.6, 1), SharpshooterBasicAttack.THEME, 0.4f, reach * 1.7f, 9);
        SkillModel.scatter(look, center, null, SharpshooterBasicAttack.THEME, "shard", 20, reach, 1, 0.9f, 11);
    }

    private boolean damage(LivingEntity target, double factor) {
        double damage = Spellbook.getVariedAttributeBasedDamage(data, caster, target, true, Attribute.ADVANTAGE_MAGICAL) * factor;
        double before = target.getHealth() + target.getAbsorptionAmount();
        CombatSourceContext.runSpell(this, () -> target.damage(damage, caster, PDamageType.MAGIC));
        return target.getHealth() + target.getAbsorptionAmount() < before;
    }

    private void finish() {
        openTicks = snareTicks;
        endSpell();
    }

    @Override
    protected void cleanup() {
        if (well != null) well.close();
        if (ground != null) ground.close();
        super.cleanup();
    }
}
