package de.erethon.spellbook.spells.assassin.sharpshooter;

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
import de.erethon.spellbook.spells.vfx.SkillVfx;
import de.erethon.spellbook.traits.assassin.sharpshooter.SharpshooterBasicAttack;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * An orb that opens a gravity field where it hits, or in the middle of its way if the key is pressed again.
 * A shot into the field bursts it: everyone inside is hurt and thrown together. A full shot hurts twice as much.
 */
@Controls({Control.PULL, Control.SLOW, Control.LAUNCH})
public class GravitySnare extends SharpshooterBaseSpell implements Recastable {

    private static final int OPENING_TICKS = 6;
    private static final int LONGEST_FLIGHT = 60;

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
    private ItemDisplay orb;
    private ItemDisplay shell;
    private GravityWell well;
    private Telegraph ground;
    private int openTicks;

    public GravitySnare(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        tickInterval = 0;
        keepAliveTicks = LONGEST_FLIGHT + snareTicks + 10;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        direction = caster.getEyeLocation().getDirection();
        position = SharpshooterBasicAttack.muzzle(caster);
        orb = trackVfx(SkillModel.spawn(look, position, SharpshooterBasicAttack.THEME, "orb", 0.55f));
        shell = trackVfx(SkillModel.spawn(look, position, SharpshooterBasicAttack.THEME, "shell", 0.85f));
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
            finish();
            return;
        }
        if (openTicks < OPENING_TICKS) return;
        for (LivingEntity target : well.targets()) {
            if (caught.add(target.getUniqueId())) enter(target);
        }
        if (openTicks % 2 == 0) well.pull(pullStrength, target -> !bosses.contains(target.getUniqueId()));
    }

    private void fly() {
        RayTraceResult block = position.getWorld().rayTraceBlocks(position, direction, projectileSpeed, FluidCollisionMode.NEVER, true);
        RayTraceResult creature = position.getWorld().rayTraceEntities(position, direction, projectileSpeed, 0.6,
                entity -> entity instanceof LivingEntity living && Spellbook.canAttack(caster, living));
        if (creature != null || block != null) {
            Vector point = (creature != null ? creature : block).getHitPosition();
            // Away from the surface, or the ball would stick in the wall.
            open(point.subtract(direction.clone().multiply(0.6)).toLocation(position.getWorld()));
            return;
        }
        position.add(direction.clone().multiply(projectileSpeed));
        SkillVfx.move(orb, position);
        SkillVfx.move(shell, position);
        if (currentTicks % 4 == 1) {
            Quaternionf turn = new Quaternionf().rotateXYZ(currentTicks * 0.2f, currentTicks * 0.3f, 0);
            SkillModel.pose(shell, new Vector3f(), new Vector3f(0.95f), turn, 4);
            SkillModel.ring(look, position, direction, SharpshooterBasicAttack.THEME, 0.5f, 0.9f, 7);
        }
        if (currentTicks * projectileSpeed >= range || currentTicks >= LONGEST_FLIGHT) open(position);
    }

    private void open(Location at) {
        orb.remove();
        shell.remove();
        Location center = at.clone();
        RayTraceResult floor = at.getWorld().rayTraceBlocks(at, new Vector(0, -1, 0), 4, FluidCollisionMode.NEVER, true);
        double ground = floor == null ? at.getY() - 1.2 : floor.getHitPosition().getY();
        center.setY(Math.max(at.getY(), ground + 1.2));
        well = new GravityWell(look, caster, center, snareRadius, 0.9f, this::burst);
        Location below = center.clone();
        below.setY(ground);
        this.ground = telegraphCircle(below, snareRadius).gather().charge(OPENING_TICKS).lasting(snareTicks).timer().show();
        SkillSound.play(center, "sharpshooter/snare", 1.4f, 1f);
        SkillModel.ring(look, center, new Vector(0, 1, 0), SharpshooterBasicAttack.THEME, (float) snareRadius * 2.2f, 0.8f, 9);
    }

    private void enter(LivingEntity target) {
        boolean confirmed = damage(target, 1);
        if (BossControl.apply(caster, target, confirmed ? 30 : 0)) {
            bosses.add(target.getUniqueId());
            return;
        }
        target.addEffect(caster, slow, Math.max(10, snareTicks - openTicks), target instanceof Player ? 1 : 2);
    }

    private void burst(LivingEntity shooter, double charge) {
        if (openTicks >= snareTicks) return;
        Location center = well.center();
        for (LivingEntity target : well.targets()) {
            if (!damage(target, burstMultiplier + (fullBurstMultiplier - burstMultiplier) * charge)) continue;
            if (BossControl.apply(caster, target, 20 + 20 * charge)) continue;
            Vector way = center.toVector().subtract(target.getLocation().toVector()).setY(0);
            double distance = way.length();
            if (distance > 0.3) way.multiply(Math.min(burstYank, distance * 0.35) / distance);
            Spellbook.push(caster, target, way.setY(0.42));
        }
        SkillSound.play(center, "sharpshooter/burst", 1.8f, 1.08f - 0.16f * (float) charge);
        showBurst(look, center, (float) snareRadius * (0.85f + 0.35f * (float) charge));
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
