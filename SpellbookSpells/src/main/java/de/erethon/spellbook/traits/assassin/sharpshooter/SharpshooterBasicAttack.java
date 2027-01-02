package de.erethon.spellbook.traits.assassin.sharpshooter;

import de.erethon.spellbook.spells.vfx.FlatSign;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.spells.vfx.SkillLook;
import de.erethon.spellbook.combat.SkillField;
import de.erethon.papyrus.PDamageType;
import de.erethon.papyrus.combat.CombatContext;
import de.erethon.papyrus.combat.CombatSource;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellTrait;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.HealingContext;
import de.erethon.spellbook.combat.ShotCatcher;
import de.erethon.spellbook.spells.assassin.sharpshooter.ShotCharge;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import de.erethon.spellbook.utils.SpellListeners;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.Consumable;
import io.papermc.paper.datacomponent.item.UseEffects;
import io.papermc.paper.datacomponent.item.consumable.ItemUseAnimation;
import io.papermc.paper.event.player.PlayerStopUsingItemEvent;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import net.minecraft.network.protocol.game.ClientboundPlayerAbilitiesPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Abilities;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Left click fires a quick shot at once. Holding right click aims: the shot gets stronger, letting go fires it.
 * It never fires on its own. Letting go in the very moment it is full makes the next quick shot ready at once.
 * Aiming in the air slows the fall for a moment. Hits give Focus, headshots also heal.
 */
public class SharpshooterBasicAttack extends SpellTrait implements Listener {

    private final SkillLook look = SkillLook.of(caster, getClass());

    public static final String THEME = "sharpshooter";
    private static final NamespacedKey GLIDE_KEY = new NamespacedKey("spellbook", "sharpshooter_glide");
    /** A click this shortly before the weapon is ready still counts. */
    private static final int EARLY_CLICK_TICKS = 5;
    /** The client lets go of the weapon when a skill key is pressed and takes it up again by itself. */
    private static final int REGRIP_TICKS = 8;
    private static final float AIM_USE_SECONDS = 3600;
    /** The shot rings at these parts of the charge, higher each time. */
    private static final double[] TONES = {0.35, 0.7};
    private static final int NEXT_AFTER_PERFECT = 3;
    private static final int BOLT_TICKS = 2;
    /** Nobody moves further than this, in blocks, while a shot is on its way to the server. */
    public static final double MOST_LAG = 2;

    private final int quickShotInterval = Math.max(1, data.getInt("quickShotInterval", 10));
    private final ShotCharge charge = new ShotCharge(data.getInt("aimTicks", 20),
            data.getDouble("quickShotPower", 0.5), data.getDouble("fullShotPower", 1.75));
    private final double attackRaySize = data.getDouble("attackRaySize", 0.2);
    private final double attackRange = data.getDouble("attackRange", 32.0);
    private final double headshotRangeFromEye = data.getDouble("headshotRangeFromEye", 0.5);
    private final double headshotMultiplier = data.getDouble("headshotMultiplier", 1.5);
    private final double headshotHealing = data.getDouble("headshotHealing", 5);
    private final double headshotHealingPowerCoefficient = data.getDouble("headshotHealingPowerCoefficient", 0.12);
    private final double playerCombatHealingMultiplier = data.getDouble("playerCombatHealingMultiplier", 0.65);
    private final double glideGravity = Math.clamp(data.getDouble("glideGravity", 0.2), 0, 1);
    private final int glideTicks = data.getInt("glideTicks", 30);
    private final int focusPerSecond = data.getInt("focusPerSecond", 1);
    private final int focusPerBodyshot = data.getInt("focusPerBodyshot", 10);
    private final int focusPerHeadshot = data.getInt("focusPerHeadshot", 25);

    private final int perfectTicks = data.getInt("perfectTicks", 5);

    private int focusTicks;
    private int readyAt;
    private int lastClick = -1;
    private boolean fireWhenReady;
    private int aimTicks = -1;
    private int regripUntil = -1;
    private int airTicks;
    private float zoom = 1;
    private ItemDisplay reticle;
    private ItemDisplay laser;
    /** A ring that closes around the tip of the seeker, and a star once the shot is full. */
    private ItemDisplay glow;
    private static final float[] RING_SIZES = {0.26f, 0.19f, 0.13f};
    private static final float STAR_SIZE = 0.26f;
    private boolean glowsFull;

    public SharpshooterBasicAttack(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    /** The client needs these components before the first right click: it aims like a bow and keeps walking. */
    public static void makeAimable(ItemStack weapon) {
        TraitData data = Bukkit.getServer().getSpellbookAPI().getLibrary().getTraitByID("SharpshooterBasicAttack");
        double speed = data == null ? 0.65 : data.getDouble("aimMovementSpeed", 0.65);
        weapon.setData(DataComponentTypes.CONSUMABLE, Consumable.consumable().consumeSeconds(AIM_USE_SECONDS)
                .animation(ItemUseAnimation.BOW).hasConsumeParticles(false).build());
        weapon.setData(DataComponentTypes.USE_EFFECTS, UseEffects.useEffects()
                .speedMultiplier((float) Math.clamp(speed, 0, 1)).canSprint(false).interactVibrations(false).build());
    }

    public static SharpshooterBasicAttack of(LivingEntity caster) {
        for (SpellTrait trait : caster.getActiveTraits()) {
            if (trait instanceof SharpshooterBasicAttack attack) return attack;
        }
        return null;
    }

    /** Hands the current charge to a skill, from 0 to 1. Aiming goes on from the start. */
    public double takeCharge() {
        if (aimTicks < 0) return 0;
        double share = charge.share(aimTicks);
        aimTicks = 0;
        return share;
    }

    /** Aiming can slow the fall once more, as if the caster had just left the ground. */
    public void refreshGlide() {
        airTicks = 0;
    }

    /* Input */

    @EventHandler
    private void onInteract(PlayerInteractEvent event) {
        if (event.getPlayer() != caster || event.getHand() != EquipmentSlot.HAND || !isFighting()) return;
        if (event.getAction().isRightClick()) {
            startAiming();
        } else if (event.getAction().isLeftClick()) {
            click();
        }
    }

    @EventHandler
    private void onInteractEntity(PlayerInteractEntityEvent event) {
        if (event.getPlayer() == caster && event.getHand() == EquipmentSlot.HAND && isFighting()) startAiming();
    }

    /** Clicking a creature within reach is an attack instead of a click into the air. The seeker always shoots. */
    @EventHandler(ignoreCancelled = true)
    private void onMelee(PrePlayerAttackEntityEvent event) {
        if (event.getPlayer() != caster || !isFighting()) return;
        event.setCancelled(true);
        click();
    }

    @EventHandler
    private void onStopUsing(PlayerStopUsingItemEvent event) {
        if (event.getPlayer() != caster || aimTicks < 0) return;
        int ticks = aimTicks;
        stopAiming();
        if (isFighting()) fire(ticks);
    }

    /** Every skill key interrupts the client. If right click is still held, a new use follows at once. */
    @EventHandler
    private void onSkillKey(PlayerItemHeldEvent event) {
        if (event.getPlayer() == caster && aimTicks >= 0) regripUntil = Bukkit.getCurrentTick() + REGRIP_TICKS;
    }

    private void click() {
        if (lastClick == Bukkit.getCurrentTick()) return;
        lastClick = Bukkit.getCurrentTick();
        int wait = readyAt - lastClick;
        if (wait <= 0) {
            fire(0);
        } else if (wait <= EARLY_CLICK_TICKS) {
            fireWhenReady = true;
        }
    }

    private boolean isFighting() {
        return caster.getPersistentDataContainer().has(Spellbook.PERSISTENT_CASTING_KEY);
    }

    /* Aiming */

    private void startAiming() {
        regripUntil = -1;
        if (aimTicks >= 0) return;
        aimTicks = 0;
    }

    private void stopAiming() {
        aimTicks = -1;
        regripUntil = -1;
        setGlide(false);
        if (reticle != null) reticle.remove();
        if (laser != null) laser.remove();
        reticle = null;
        laser = null;
        if (glow != null) glow.remove();
        glow = null;
        setZoom(1);
    }

    @Override
    protected void onTick() {
        if (!isFighting()) {
            if (aimTicks >= 0) stopAiming();
            return;
        }
        if (++focusTicks >= 20) {
            focusTicks = 0;
            caster.addEnergy(focusPerSecond);
        }
        airTicks = caster.isOnGround() ? 0 : airTicks + (aimTicks >= 0 ? 1 : 0);
        int now = Bukkit.getCurrentTick();
        if (fireWhenReady && now >= readyAt) {
            fireWhenReady = false;
            fire(0);
        }
        if (aimTicks < 0) return;
        if (regripUntil >= 0 && now > regripUntil || regripUntil < 0 && aimTicks > 2 && !isHoldingAim()) {
            // The button was let go while a skill key was pressed, or the weapon is gone. Nobody asked for a shot.
            if (caster instanceof Player player) player.clearActiveItem();
            if (aimTicks >= 0) stopAiming();
            return;
        }
        aimTicks++;
        setGlide(!caster.isOnGround() && airTicks <= glideTicks);
        for (int i = 0; i < TONES.length; i++) {
            if (aimTicks == (int) Math.round(TONES[i] * charge.fullTicks())) SkillSound.playTo(caster, "sharpshooter/ready", 0.35f, 0.6f + 0.15f * i);
        }
        if (aimTicks == charge.fullTicks()) SkillSound.playTo(caster, "sharpshooter/ready", 0.8f, 1f);
        if (aimTicks % 3 == 0) setZoom(1 - 0.24f * (float) charge.share(aimTicks));
        showAim();
        showCharge();
    }

    private boolean isHoldingAim() {
        return caster instanceof Player player && player.isHandRaised();
    }

    private void setGlide(boolean gliding) {
        AttributeInstance gravity = caster.getAttribute(Attribute.GRAVITY);
        if (gravity == null) return;
        boolean active = gravity.getModifier(GLIDE_KEY) != null;
        if (gliding && !active) {
            gravity.addTransientModifier(new AttributeModifier(GLIDE_KEY, glideGravity - 1,
                    AttributeModifier.Operation.MULTIPLY_SCALAR_1));
            caster.setFallDistance(0);
        } else if (!gliding && active) {
            gravity.removeModifier(GLIDE_KEY);
        }
    }

    /** Only the shooter sees the mark they aim at. Everyone else sees where the shot will go. */
    private void showAim() {
        if (!(caster instanceof Player player)) return;
        Location eye = caster.getEyeLocation();
        Vector direction = eye.getDirection();
        RayTraceResult hit = trace(eye, direction);
        double distance = hit == null ? attackRange : hit.getHitPosition().distance(eye.toVector());
        Vector end = eye.toVector().add(direction.clone().multiply(Math.max(0.5, distance - 0.15)));
        boolean full = charge.isFull(aimTicks);
        float size = (float) ((0.045 + 0.07 * (1 - charge.share(aimTicks))) * Math.max(3, distance));
        Quaternionf rotation = SkillVfx.projectileRotation(direction).rotateX((float) Math.toRadians(90 * charge.share(aimTicks)));
        if (reticle == null) {
            reticle = SkillModel.spawn(look, end.toLocation(eye.getWorld()), THEME, "reticle", new Vector3f(size), rotation);
            SkillVfx.showOnlyTo(reticle, player);
            laser = SkillModel.beam(look, seekerTip(), end, THEME, "beam", 0.03f);
            SkillVfx.hideFrom(laser, player);
        }
        if (aimTicks == charge.fullTicks()) reticle.setItemStack(SkillModel.item(THEME, "reticle_full"));
        if (aimTicks < charge.fullTicks() && aimTicks <= 1) reticle.setItemStack(SkillModel.item(THEME, "reticle"));
        SkillVfx.move(reticle, end.toLocation(eye.getWorld()));
        SkillModel.pose(reticle, new Vector3f(), new Vector3f(size), rotation, 1);
        SkillModel.stretch(laser, seekerTip().toVector(), end, full ? 0.09f : 0.03f);
    }

    private void showCharge() {
        Location tip = seekerTip();
        boolean full = charge.isFull(aimTicks);
        if (glow == null || !glow.isValid() || glowsFull != full) {
            if (glow != null) glow.remove();
            glow = SkillModel.spawn(look, tip, THEME, full ? "star" : "ring_0", RING_SIZES[0]);
            if (full) glow.setBillboard(Display.Billboard.CENTER);
            glowsFull = full;
        }
        // It closes in steps, together with the tones.
        int step = 0;
        for (double tone : TONES) if (aimTicks >= Math.round(tone * charge.fullTicks())) step++;
        Quaternionf turn = full ? new Quaternionf().rotateZ(aimTicks * 0.05f) : SkillVfx.projectileRotation(caster.getEyeLocation().getDirection());
        SkillVfx.move(glow, tip);
        SkillModel.pose(glow, new Vector3f(), new Vector3f(full ? STAR_SIZE : RING_SIZES[Math.min(step, RING_SIZES.length - 1)]), turn, 2);
    }

    /** The field of view follows the ratio of movement speed and this walking speed, which does nothing else. */
    private void setZoom(float factor) {
        if (factor == zoom || !(caster instanceof CraftPlayer player)) return;
        zoom = factor;
        ServerPlayer handle = player.getHandle();
        Abilities real = handle.getAbilities();
        if (factor == 1) {
            handle.connection.send(new ClientboundPlayerAbilitiesPacket(real));
            return;
        }
        Abilities shown = new Abilities();
        shown.invulnerable = real.invulnerable;
        shown.flying = real.flying;
        shown.mayfly = real.mayfly;
        shown.instabuild = real.instabuild;
        shown.setFlyingSpeed(real.getFlyingSpeed());
        shown.setWalkingSpeed(real.getWalkingSpeed() / (2 * factor - 1));
        handle.connection.send(new ClientboundPlayerAbilitiesPacket(shown));
    }

    /* Shooting */

    private Location seekerTip() {
        return seekerTip(caster);
    }

    /** Where the right hand holds the seeker. */
    public static Location seekerTip(LivingEntity shooter) {
        Location eye = shooter.getEyeLocation();
        Vector forward = eye.getDirection();
        double yaw = Math.toRadians(eye.getYaw());
        Vector right = new Vector(-Math.cos(yaw), 0, -Math.sin(yaw));
        return eye.add(forward.multiply(0.9)).add(right.multiply(0.32)).add(0, -0.22, 0);
    }

    private RayTraceResult trace(Location eye, Vector direction) {
        RayTraceResult block = eye.getWorld().rayTraceBlocks(eye, direction, attackRange, FluidCollisionMode.NEVER, true);
        double reach = block == null ? attackRange : block.getHitPosition().distance(eye.toVector());
        Vector from = eye.toVector();
        BoundingBox around = BoundingBox.of(from, from.clone().add(direction.clone().multiply(reach))).expand(attackRaySize + MOST_LAG);
        RayTraceResult nearest = null;
        for (Entity entity : eye.getWorld().getNearbyEntities(around, entity -> entity instanceof LivingEntity living && Spellbook.canAttack(caster, living))) {
            RayTraceResult hit = seenBody(caster, (LivingEntity) entity).expand(attackRaySize).rayTrace(from, direction, Math.max(0.1, reach));
            if (hit == null || nearest != null && hit.getHitPosition().distanceSquared(from) >= nearest.getHitPosition().distanceSquared(from)) continue;
            nearest = new RayTraceResult(hit.getHitPosition(), entity);
        }
        return nearest != null ? nearest : block;
    }

    /** How far somebody has moved since the shooter saw them where they aimed. */
    private static Vector lag(LivingEntity shooter, LivingEntity target) {
        return Spellbook.getInstance().getPositionHistory().seenBy(shooter, target).toVector().subtract(target.getLocation().toVector());
    }

    /** The body of a target where the shooter saw it. */
    public static BoundingBox seenBody(LivingEntity shooter, LivingEntity target) {
        return target.getBoundingBox().shift(lag(shooter, target));
    }

    private void fire(int ticks) {
        int now = Bukkit.getCurrentTick();
        if (now < readyAt) {
            // Letting go right after a quick shot must not be lost.
            if (readyAt - now <= EARLY_CLICK_TICKS) fireWhenReady = true;
            return;
        }
        boolean perfect = charge.isFull(ticks) && ticks <= charge.fullTicks() + perfectTicks;
        readyAt = now + (perfect ? NEXT_AFTER_PERFECT : quickShotInterval);
        fireWhenReady = false;
        double share = charge.share(ticks);
        boolean full = charge.isFull(ticks);
        Location eye = caster.getEyeLocation();
        Vector direction = eye.getDirection();
        RayTraceResult hit = trace(eye, direction);
        double length = hit == null ? attackRange : hit.getHitPosition().distance(eye.toVector());
        ShotCatcher.Hit caught = ShotCatcher.first(caster, eye, direction, length);
        if (caught != null) length = caught.distance();
        Location end = eye.clone().add(direction.clone().multiply(length));
        showShot(end, direction, share, full);
        if (perfect) {
            SkillSound.playTo(caster, "impact/link", 0.9f, 1.3f);
            SkillModel.ring(look, seekerTip(), direction, THEME, 1.6f, 0.2f, 6);
        }
        if (caught != null) {
            caught.catcher().caught(caster, share);
        } else if (hit != null && hit.getHitEntity() instanceof LivingEntity target) {
            SkillField.Crossing fire = SkillField.crossed(SkillField.Kind.FIRE, caster, eye, direction, length);
            if (strike(target, eye, direction, end, ticks) && fire != null) setAlight(caster, target, fire, end);
        }
    }

    /** The shot went through the fire of an ally. */
    public static void setAlight(LivingEntity shooter, LivingEntity target, SkillField.Crossing fire, Location end) {
        SkillModel.flash(SkillLook.EVERYONE, fire.place(), end.toVector(), "hierophant", "beam_twist", 0.6f, 8);
        SkillSound.play(target, "hierophant/hit", 0.8f, 1.2f);
        fire.field().combine(shooter, target);
    }

    /** @return whether the target lost health */
    private boolean strike(LivingEntity target, Location eye, Vector direction, Location end, int ticks) {
        boolean headshot = isHeadshot(caster, target, eye, direction, headshotRangeFromEye, attackRange + 1);
        double share = charge.share(ticks);
        double damage = Spellbook.getVariedAttributeBasedDamage(data, caster, target, true, Attribute.ADVANTAGE_MAGICAL)
                * charge.power(ticks) * (headshot ? headshotMultiplier : 1);
        double before = target.getHealth() + target.getAbsorptionAmount();
        // Quick shots come faster than the hurt cooldown of a creature.
        target.setNoDamageTicks(0);
        try (CombatContext.Scope ignored = CombatContext.enter(CombatSource.trait(this))) {
            target.damage(damage, caster, PDamageType.MAGIC);
        }
        if (target.getHealth() + target.getAbsorptionAmount() >= before) return false;
        // A shot to the body does not hold a player, or they could never get away.
        boolean heavy = charge.isFull(ticks) && (headshot || !(target instanceof Player));
        (heavy ? Impact.HEAVY : share >= 0.5 ? Impact.MEDIUM : Impact.LIGHT).land(caster, target, direction, null);
        BossControl.apply(caster, target, 4 + 11 * share + (headshot ? 5 : 0));
        double worth = 0.5 + 0.5 * share;
        caster.addEnergy((int) Math.round((headshot ? focusPerHeadshot : focusPerBodyshot) * worth));
        if (headshot) {
            heal(worth);
            showHeadshot(caster, target, end, direction, 1 + (float) share);
        } else {
            SkillSound.playTo(caster, "sharpshooter/hit", 0.5f, 0.95f + 0.2f * (float) share);
            SkillModel.scatter(look, end, direction.clone().multiply(-1), THEME, "shard", 3 + (int) (4 * share), 1.1, 0.9, 0.35f, 7);
        }
        return true;
    }

    private void heal(double worth) {
        double power = Math.clamp(caster.getAttribute(Attribute.STAT_HEALINGPOWER).getValue(), 0, 80);
        double amount = Spellbook.byHealth(caster, headshotHealing + headshotHealingPowerCoefficient * power) * worth;
        caster.heal(HealingContext.isPlayerCombat(caster) ? amount * playerCombatHealingMultiplier : amount);
    }

    public static boolean isHeadshot(LivingEntity shooter, LivingEntity target, Location from, Vector direction, double size, double length) {
        Vector head = target.getEyeLocation().toVector().add(lag(shooter, target));
        return BoundingBox.of(head, size, size, size).rayTrace(from.toVector(), direction, length) != null;
    }

    public static void showHeadshot(LivingEntity shooter, LivingEntity target, Location at, Vector direction, float scale) {
        SkillSound.playTo(shooter, "sharpshooter/headshot", 1f, 1f);
        SkillLook look = SkillLook.of(shooter, SharpshooterBasicAttack.class);
        ItemDisplay star = SkillModel.spawn(look, at, THEME, "star", 0.4f);
        star.setBillboard(Display.Billboard.CENTER);
        Bukkit.getScheduler().runTaskLater(Spellbook.getInstance().getImplementer(), () -> SkillModel.pose(star,
                new Vector3f(), new Vector3f(2.6f * scale), new Quaternionf().rotateZ(0.8f), 3), 1);
        Bukkit.getScheduler().runTaskLater(Spellbook.getInstance().getImplementer(), star::remove, 6);
        SkillModel.ring(look, at, direction, THEME, 0.2f, 1.7f * scale, 8);
        SkillModel.scatter(look, at, direction, THEME, "shard", 9, 2.2 * scale, 0.6, 0.5f, 10);
    }

    /** A light shot is a bolt that flies. A full one is a wide ray at once, with a flash at the tip. */
    private void showBolt(Location tip, Location end, double share, boolean full) {
        Vector way = end.toVector().subtract(tip.toVector());
        if (way.lengthSquared() < 0.25) return;
        if (!full) {
            float size = 1.1f + 0.7f * (float) share;
            SkillModel.fly(look, tip, way, THEME, "bolt", size, size, BOLT_TICKS);
            return;
        }
        SkillModel.flash(look, tip, end.toVector(), THEME, "beam_glow", 1.3f, 8);
        SkillModel.ring(look, tip.clone().add(way.clone().normalize().multiply(0.8)), way, THEME, 0.2f, 1.2f, 5);
        FlatSign.flare(look, tip, THEME, "flare", 0.6f, 3);
    }

    private void showShot(Location end, Vector direction, double share, boolean full) {
        Location tip = seekerTip();
        float width = 0.12f + 0.3f * (float) share;
        SkillModel.flash(look, tip, end.toVector(), THEME, "beam", width, full ? 7 : 4);
        showBolt(tip, end, share, full);
        SkillSound.play(caster.getEyeLocation(), full ? "sharpshooter/full" : "sharpshooter/light",
                full ? 1.6f : 0.9f, full ? 1f : 1.04f - 0.1f * (float) share);
        if (!full) return;
        // Air that the shot pushes aside on its way.
        double length = end.distance(tip);
        for (double distance = 3; distance < length - 1; distance += 6) {
            SkillModel.ring(look, tip.clone().add(end.toVector().subtract(tip.toVector()).multiply(distance / length)),
                    direction, THEME, 0.2f, 1.3f, 8);
        }
        SkillModel.ring(look, end, direction, THEME, 0.2f, 1.6f, 7);
        caster.swingMainHand();
    }

    @Override
    protected void onAdd() {
        super.onAdd();
        SpellListeners.register(this);
        if (caster instanceof Player player) player.setMaxEnergy(100);
    }

    @Override
    protected void onRemove() {
        super.onRemove();
        SpellListeners.unregister(this);
        stopAiming();
    }
}
