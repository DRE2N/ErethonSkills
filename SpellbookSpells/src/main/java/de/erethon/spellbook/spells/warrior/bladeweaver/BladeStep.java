package de.erethon.spellbook.spells.warrior.bladeweaver;

import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.spells.MovementSkill;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import de.erethon.spellbook.traits.warrior.bladeweaver.BladeweaverBasicAttack;
import io.papermc.paper.entity.TeleportFlag;
import org.bukkit.Input;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Goes through a portal in the direction the caster walks and cannot be hurt for a moment. Two charges.
 * For a while afterwards an attack becomes Blade Whirl and Blade Chains call the demon's blade.
 * In demon form the portal left behind bursts.
 */
@Controls(Control.LAUNCH)
public class BladeStep extends BladeweaverBaseSpell implements MovementSkill {

    private static final NamespacedKey FULL_AT_KEY = new NamespacedKey("spellbook", "bladeweaver_step_full_at");
    private static final NamespacedKey UNTOUCHABLE_KEY = new NamespacedKey("spellbook", "bladeweaver_bladestep_invincible");
    private static final int PORTAL_TICKS = 12;
    private static final double STRIDE = 0.4;

    private final double teleportDistance = data.getDouble("teleportDistance", 6);
    private final int invincibilityTicks = data.getInt("invincibilityTicks", 6);
    private final StepCharges charges = charges(caster, data);
    private final double demonRechargeMultiplier = Math.clamp(data.getDouble("demonRechargeMultiplier", 0.5), 0.1, 1);
    private final double afterimageDamageRadius = data.getDouble("afterimageDamageRadius", 3.0);
    private final int afterimageDelay = data.getInt("afterimageDelay", 12);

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
    protected boolean onPrecast() {
        return charges.available(fullAt(caster), System.currentTimeMillis()) > 0;
    }

    @Override
    public boolean onCast() {
        long now = System.currentTimeMillis();
        long fullAt = charges.spend(fullAt(caster), now);
        start = caster.getLocation();
        Vector direction = direction();
        Location end = destination(start, direction);
        if (!super.onCast()) return false;
        if (isInDemonForm()) fullAt -= (long) (charges.rechargeMillis() * (1 - demonRechargeMultiplier));
        setFullAt(caster, data, fullAt);
        setUntouchable(true);
        Vector momentum = direction.clone().multiply(0.35).setY(Math.max(0, caster.getVelocity().getY() * 0.3));
        caster.teleport(end, PlayerTeleportEvent.TeleportCause.PLUGIN, TeleportFlag.EntityState.RETAIN_PASSENGERS);
        caster.setVelocity(momentum);
        caster.setFallDistance(0);

        portal(start, direction);
        portal(end, direction);
        Location middle = start.clone().add(0, 1, 0);
        if (end.distanceSquared(start) > 1) {
            SkillModel.flash(look, middle, end.toVector().add(new Vector(0, 1, 0)), THEME, "beam_glow", 1.6f, 6);
            SkillModel.flash(look, middle, end.toVector().add(new Vector(0, 1, 0)), THEME, "beam_twist", 0.9f, 7);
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
        Vector forward = caster.getLocation().getDirection().setY(0);
        if (forward.lengthSquared() < 1.0E-4) forward = new Vector(0, 0, 1);
        forward.normalize();
        if (!(caster instanceof Player player)) return forward;
        Input input = player.getCurrentInput();
        Vector right = new Vector(-forward.getZ(), 0, forward.getX());
        Vector way = forward.clone().multiply((input.isForward() ? 1 : 0) - (input.isBackward() ? 1 : 0))
                .add(right.multiply((input.isRight() ? 1 : 0) - (input.isLeft() ? 1 : 0)));
        return way.lengthSquared() < 0.01 ? forward : way.normalize();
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
        Location center = feet.clone().add(0, 1.05, 0);
        Quaternionf rotation = SkillVfx.projectileRotation(direction);
        ItemDisplay portal = trackVfx(SkillModel.spawn(look, center, THEME, "portal", new Vector3f(0.4f, 0.1f, 0.1f), rotation));
        later(1, () -> SkillModel.pose(portal, new Vector3f(), new Vector3f(1.6f, 2.7f, 2f),
                new Quaternionf(rotation).rotateX(1.2f), 4));
        later(6, () -> SkillModel.pose(portal, new Vector3f(), new Vector3f(0.2f, 0.01f, 0.01f),
                new Quaternionf(rotation).rotateX(3.4f), PORTAL_TICKS - 6));
        SkillModel.scatter(look, center, null, THEME, "shard", 8, 1.6, 1, 0.45f, 9);
    }

    private void later(int ticks, Runnable action) {
        var plugin = Spellbook.getInstance().getImplementer();
        trackVfxTask(plugin.getServer().getScheduler().runTaskLater(plugin, action, ticks));
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (currentTicks == invincibilityTicks) setUntouchable(false);
        if (bursts && currentTicks >= afterimageDelay) {
            bursts = false;
            burst();
        }
    }

    private void burst() {
        Location center = start.clone().add(0, 1, 0);
        SkillModel.ring(look, center, new Vector(0, 1, 0), THEME, 0.6f, (float) afterimageDamageRadius * 2.4f, 9);
        SkillModel.scatter(look, center, null, THEME, "shard", 12, afterimageDamageRadius, 1, 0.7f, 10);
        SkillSound.play(center, "bladeweaver/finisher", 1f, 1.2f);
        for (LivingEntity target : enemies(start, afterimageDamageRadius, 2.5)) hit(target, 1, "afterimageDamage");
    }

    private void setUntouchable(boolean untouchable) {
        for (Attribute attribute : new Attribute[]{Attribute.RESISTANCE_PHYSICAL, Attribute.RESISTANCE_MAGICAL}) {
            AttributeInstance instance = caster.getAttribute(attribute);
            if (instance == null) continue;
            instance.removeModifier(UNTOUCHABLE_KEY);
            if (untouchable) {
                instance.addTransientModifier(new AttributeModifier(UNTOUCHABLE_KEY, 9999, AttributeModifier.Operation.ADD_NUMBER));
            }
        }
    }

    @Override
    protected void cleanup() {
        if (afterimage != null) afterimage.close();
        setUntouchable(false);
        super.cleanup();
    }
}
