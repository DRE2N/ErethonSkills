package de.erethon.spellbook.spells.warrior.bladeweaver;

import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.spells.vfx.Portal;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.spells.MovementSkill;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.traits.warrior.bladeweaver.BladeweaverBasicAttack;
import io.papermc.paper.entity.TeleportFlag;
import org.bukkit.Input;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

/**
 * Goes through a portal in the direction the caster walks, keeps the speed and cannot be hurt for a moment. Two charges.
 * With {@link BladeGate} open it leads to the enemy in the crosshair, if one of its blades is stuck in them.
 * For a while afterwards an attack becomes Blade Whirl and Blade Chains call the demon's blade.
 * In demon form the portal left behind bursts.
 */
@Controls(Control.LAUNCH)
public class BladeStep extends BladeweaverBaseSpell implements MovementSkill {

    private static final NamespacedKey FULL_AT_KEY = new NamespacedKey("spellbook", "bladeweaver_step_full_at");
    private static final int PORTAL_TICKS = 12;
    /** From the press until a portal begins to shut. */
    private static final int RIFT_TICKS = 7;
    private static final double STRIDE = 0.4;

    private final double teleportDistance = data.getDouble("teleportDistance", 6);
    private final int invincibilityTicks = data.getInt("invincibilityTicks", 6);
    private final StepCharges charges = charges(caster, data);
    private final double demonRechargeMultiplier = Math.clamp(data.getDouble("demonRechargeMultiplier", 0.5), 0.1, 1);
    private final double afterimageDamageRadius = data.getDouble("afterimageDamageRadius", 3.0);
    private final int afterimageDelay = data.getInt("afterimageDelay", 12);

    private final double exitSpeed = data.getDouble("exitSpeed", 0.62);
    private final double gateReach = data.getDouble("gateReach", 16);

    private Location start;
    private Telegraph afterimage;
    private boolean bursts;

    public BladeStep(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = Math.max(PORTAL_TICKS, Math.max(invincibilityTicks, afterimageDelay)) + 2;
    }

    private static StepCharges charges(LivingEntity caster, SpellData data) {
        return new StepCharges(data.getInt("charges", 2), caster.getCooldownMillis(data));
    }

    private static long fullAt(LivingEntity caster) {
        if (Spellbook.hasNoCooldowns(caster)) return 0;
        return caster.getPersistentDataContainer().getOrDefault(FULL_AT_KEY, PersistentDataType.LONG, 0L);
    }

    /** Brings the next charge closer. */
    public static void recharge(LivingEntity caster, SpellData step, long millis) {
        if (fullAt(caster) <= System.currentTimeMillis()) return;
        setFullAt(caster, step, fullAt(caster) - millis);
    }

    private static void setFullAt(LivingEntity caster, SpellData step, long fullAt) {
        long now = System.currentTimeMillis();
        caster.getPersistentDataContainer().set(FULL_AT_KEY, PersistentDataType.LONG, fullAt);
        // The casting bar only knows when a skill was last used. It has to be ready as long as there is a charge.
        long cooldown = caster.getCooldownMillis(step);
        caster.getUsedSpells().put(step, now - cooldown + charges(caster, step).untilNext(fullAt, now));
    }

    @Override
    public boolean isDodge() {
        return true;
    }

    /** Every charge was paid for, so the second step right after the first protects as well. */
    @Override
    public boolean isEarned() {
        return true;
    }

    /** Only players dodge. This protects creatures, and everyone for as long as the config says. */
    @Override
    public double onDamage(LivingEntity attacker, double damage, PDamageType type) {
        return start != null && currentTicks < invincibilityTicks ? 0 : super.onDamage(attacker, damage, type);
    }

    @Override
    protected boolean onPrecast() {
        return charges.available(fullAt(caster), System.currentTimeMillis()) > 0;
    }

    @Override
    public boolean onCast() {
        long now = System.currentTimeMillis();
        long fullAt = charges.spend(fullAt(caster), now);
        start = caster.getLocation();
        Vector direction = direction();
        Location end = besideMarked();
        if (end == null) {
            end = destination(start, direction);
        } else {
            direction = end.toVector().subtract(start.toVector()).setY(0);
            direction = direction.lengthSquared() < 0.01 ? facing() : direction.normalize();
        }
        if (!super.onCast()) return false;
        if (isInDemonForm()) fullAt -= (long) (charges.rechargeMillis() * (1 - demonRechargeMultiplier));
        setFullAt(caster, data, fullAt);
        Vector momentum = direction.clone().multiply(exitSpeed).setY(Math.max(0, caster.getVelocity().getY() * 0.3));
        caster.teleport(end, PlayerTeleportEvent.TeleportCause.PLUGIN, TeleportFlag.EntityState.RETAIN_PASSENGERS);
        caster.setVelocity(momentum);
        caster.setFallDistance(0);

        portal(start, direction);
        // Behind the caster, so that it closes at their back and not in their face.
        portal(end.clone().subtract(direction.clone().multiply(0.9)), direction);
        caster.swingMainHand();
        Location middle = start.clone().add(0, 1, 0);
        if (end.distanceSquared(start) > 1) {
            SkillModel.flash(look, middle, end.toVector().add(new Vector(0, 1, 0)), theme(), "beam_glow", 1.6f, 6);
        }
        SkillSound.play(start, "bladeweaver/step", 0.9f, 0.9f);
        SkillSound.play(end, "bladeweaver/step", 1f, 1.1f);

        BladeweaverBasicAttack trait = BladeweaverBasicAttack.of(caster);
        if (trait != null) trait.openFollowUp();
        if (isInDemonForm()) {
            bursts = true;
            afterimage = telegraphCircle(start, afterimageDamageRadius).volume(TelegraphVolume.SLASH).charge(afterimageDelay).show();
        }
        return true;
    }

    /** Where the caster walks, or where they look while they stand. */
    private Vector direction() {
        Vector forward = facing();
        if (!(caster instanceof Player player)) return forward;
        Input input = player.getCurrentInput();
        Vector right = new Vector(-forward.getZ(), 0, forward.getX());
        Vector way = forward.clone().multiply((input.isForward() ? 1 : 0) - (input.isBackward() ? 1 : 0))
                .add(right.multiply((input.isRight() ? 1 : 0) - (input.isLeft() ? 1 : 0)));
        return way.lengthSquared() < 0.01 ? forward : way.normalize();
    }

    /** @return a place in front of the enemy in the crosshair who carries a blade, or null. Whoever walks back wants to get away */
    private Location besideMarked() {
        BladeGate gate = BladeGate.of(caster);
        if (gate == null || caster instanceof Player player && player.getCurrentInput().isBackward()) return null;
        LivingEntity enemy = aimed(gateReach, 20);
        if (enemy == null || !gate.marks(enemy)) return null;
        Vector back = caster.getLocation().toVector().subtract(enemy.getLocation().toVector()).setY(0);
        back = back.lengthSquared() < 0.01 ? facing().multiply(-1) : back.normalize();
        for (int degrees : new int[]{0, 45, -45, 90, -90}) {
            Location at = enemy.getLocation().add(back.clone().rotateAroundY(Math.toRadians(degrees)).multiply(1.5 + enemy.getWidth() / 2));
            // Next to somebody in the air it is fine to come out in the air.
            if (!openings().isAirborne(enemy)) at = floor(at);
            at.setYaw(caster.getLocation().getYaw());
            at.setPitch(caster.getLocation().getPitch());
            if (fits(at)) return at;
        }
        return null;
    }

    /** Goes along the way as long as the body fits. Single steps are climbed. */
    private Location destination(Location from, Vector direction) {
        Location at = from.clone();
        BoundingBox body = caster.getBoundingBox().expand(-0.02);
        for (double gone = 0; gone < teleportDistance; gone += STRIDE) {
            Vector stride = direction.clone().multiply(Math.min(STRIDE, teleportDistance - gone));
            BoundingBox next = body.clone().shift(stride);
            if (from.getWorld().hasCollisionsIn(next)) {
                stride.setY(1.02);
                next = body.clone().shift(stride);
                if (from.getWorld().hasCollisionsIn(next)
                        || from.getWorld().hasCollisionsIn(body.clone().shift(0, 1.02, 0))) break;
            }
            body = next;
            at.add(stride);
        }
        return at;
    }

    private void portal(Location feet, Vector direction) {
        Location center = feet.clone().add(0, caster.getHeight() * 0.58, 0);
        Portal.rift(look, center, direction, theme(), (float) caster.getHeight() * 1.5f, RIFT_TICKS);
        SkillModel.scatter(look, center, null, theme(), "shard", 8, 1.6, 1, 0.45f, 9);
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (bursts && currentTicks >= afterimageDelay) {
            bursts = false;
            burst();
        }
    }

    private void burst() {
        Location center = start.clone().add(0, 1, 0);
        SkillModel.ring(look, center, new Vector(0, 1, 0), theme(), 0.6f, (float) afterimageDamageRadius * 2.4f, 9);
        SkillModel.scatter(look, center, null, theme(), "shard", 12, afterimageDamageRadius, 1, 0.7f, 10);
        SkillSound.play(center, "bladeweaver/finisher", 1f, 1.2f);
        for (LivingEntity target : enemies(start, afterimageDamageRadius, 2.5)) {
            if (hit(target, 1, "afterimageDamage")) impact(target, target.getLocation().subtract(start).toVector(), Impact.MEDIUM);
        }
    }

    @Override
    protected void cleanup() {
        if (afterimage != null) afterimage.close();
        super.cleanup();
    }
}
