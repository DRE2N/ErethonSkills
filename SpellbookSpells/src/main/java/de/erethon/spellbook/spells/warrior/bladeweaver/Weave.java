package de.erethon.spellbook.spells.warrior.bladeweaver;

import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.spells.Recastable;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import de.erethon.spellbook.utils.SafeLanding;
import de.erethon.spellbook.utils.SpellbookCommonMessages;
import de.erethon.spellbook.utils.SpellbookFeedback;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;

/**
 * Turns the caster into the sword demon: larger, faster, with two blades that hover behind the shoulders and every
 * skill at its strongest. Pressing the key again ends it at once with a leap to the aimed place and a slam.
 * If the time runs out, the slam comes down where the caster stands.
 */
@Controls(Control.LAUNCH)
public class Weave extends BladeweaverBaseSpell implements Recastable {

    private static final NamespacedKey KEY = new NamespacedKey("spellbook", "bladeweaver_weave");
    /** Sooner than this the key was pressed twice by accident. */
    private static final int EARLIEST_SLAM = 15;
    private static final int SWING_TICKS = 5;

    private final int transformDuration = data.getInt("transformDuration", 200);
    private final double damageBonus = Math.clamp(data.getDouble("damageBonus", 0.25), 0, 0.35);
    private final double speedBonus = Math.clamp(data.getDouble("speedBonus", 0.12), 0, 0.2);
    private final double resistanceBonus = Math.clamp(data.getDouble("resistanceBonus", 0.15), 0, 0.2);
    private final double sizeBonus = Math.clamp(data.getDouble("sizeBonus", 0.2), 0, 0.5);
    private final int energyRequired = data.getInt("energyRequired", 100);
    private final double slamRange = data.getDouble("slamRange", 14);
    private final double slamRadius = data.getDouble("slamRadius", 5);
    private final int slamDelay = Math.max(6, data.getInt("slamDelay", 12));
    private final double slamLaunch = data.getDouble("slamLaunch", 0.75);

    private boolean transformed;
    private int slamAt = -1;
    private Location slamPlace;
    private Telegraph slamArea;
    private Telegraph sigil;
    private ItemDisplay head;
    private ItemDisplay leftBlade;
    private ItemDisplay rightBlade;
    private int swing = SWING_TICKS;

    public Weave(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = transformDuration + slamDelay + 5;
        energyBuildUpFromUse = 0; // Ultimate doesn't build energy
    }

    @Override
    protected boolean onPrecast() {
        if (isInDemonForm()) return false;
        if (caster.getEnergy() < energyRequired) {
            SpellbookFeedback.send(caster, SpellbookCommonMessages.NO_ENERGY);
            return false;
        }
        return super.onPrecast();
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        caster.setEnergy(0);
        transformed = true;
        caster.getTags().add(DEMON_FORM_TAG);
        modify(Attribute.ADVANTAGE_PHYSICAL, damageBonus);
        modify(Attribute.MOVEMENT_SPEED, speedBonus);
        modify(Attribute.RESISTANCE_PHYSICAL, resistanceBonus);
        modify(Attribute.RESISTANCE_MAGICAL, resistanceBonus);
        modify(Attribute.SCALE, sizeBonus);

        Location middle = caster.getLocation().add(0, 1.2, 0);
        SkillSound.play(caster, "bladeweaver/demon", 1.8f, 1f);
        SkillModel.ring(look, middle, new Vector(0, 1, 0), THEME, 0.6f, 8f, 12);
        SkillModel.ring(look, middle, new Vector(1, 0.4, 0), THEME, 0.4f, 5f, 10);
        SkillModel.ring(look, middle, new Vector(0, 0.4, 1), THEME, 0.4f, 5f, 10);
        SkillModel.pop(look, middle, THEME, "shell", 0.8f, 5f, 8);
        SkillModel.scatter(look, middle, new Vector(0, 1, 0), THEME, "shard", 24, 4, 1.2, 1f, 14);
        sigil = telegraphCircle(caster.getLocation(), 1.65).volume(TelegraphVolume.LOOM).aura().follow(caster)
                .lasting(transformDuration).timer().show();
        head = trackVfx(SkillModel.spawn(look, place(0, 0, 0), THEME, "demon", new Vector3f(0.05f), facing()));
        leftBlade = trackVfx(SkillModel.spawn(look, place(-1.1, 0, 0), THEME, "greatsword", new Vector3f(0.05f), facing()));
        rightBlade = trackVfx(SkillModel.spawn(look, place(1.1, 0, 0), THEME, "greatsword", new Vector3f(0.05f), facing()));
        // It would sit in front of their own eyes.
        if (caster instanceof Player player) player.hideEntity(Spellbook.getInstance().getImplementer(), head);
        return true;
    }

    private void modify(Attribute attribute, double amount) {
        AttributeInstance instance = caster.getAttribute(attribute);
        if (instance == null) return;
        instance.removeModifier(KEY);
        if (amount != 0) instance.addTransientModifier(new AttributeModifier(KEY, amount, AttributeModifier.Operation.ADD_SCALAR));
    }

    @Override
    public boolean recast() {
        if (!transformed) return false;
        if (currentTicks >= EARLIEST_SLAM && slamAt < 0) leap();
        return true;
    }

    @Override
    public Recast recastState() {
        if (!transformed || slamAt >= 0) return Recast.OVER;
        return currentTicks >= EARLIEST_SLAM ? Recast.READY : Recast.SOON;
    }

    /** Every attack is repeated by the demon's own blades. */
    @Override
    public double onAttack(LivingEntity target, double damage, de.erethon.papyrus.PDamageType type) {
        if (swing >= SWING_TICKS) swing = 0;
        return damage;
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (!transformed) return;
        if (slamAt < 0 && currentTicks >= transformDuration) prepareSlam(ground(caster.getLocation()));
        if (slamAt >= 0) {
            // The caster hangs in the air for a moment and then comes down with the blade.
            if (currentTicks < slamAt - 4) {
                caster.setVelocity(new Vector(0, Math.max(0, caster.getVelocity().getY() * 0.2), 0));
            } else if (currentTicks < slamAt && !caster.isOnGround()) {
                caster.setVelocity(new Vector(0, -1.6, 0));
            }
            if (currentTicks >= slamAt) {
                slam();
                return;
            }
        } else if (currentTicks >= transformDuration - 60 && currentTicks % 20 == 0) {
            SkillSound.playTo(caster, "bladeweaver/ready", 0.8f, 0.7f);
        }
        showBody();
    }

    /* The body of the demon */

    private Quaternionf facing() {
        return SkillVfx.projectileRotation(caster.getLocation().getDirection().setY(0));
    }

    private Location place(double right, double up, double back) {
        double yaw = Math.toRadians(caster.getLocation().getYaw());
        Vector forward = new Vector(-Math.sin(yaw), 0, Math.cos(yaw));
        Vector side = new Vector(-forward.getZ(), 0, forward.getX());
        return caster.getLocation().add(0, caster.getHeight() * 0.78 + up, 0)
                .add(side.multiply(right)).add(forward.multiply(-back));
    }

    private void showBody() {
        float open = Math.min(1f, currentTicks / 8f);
        double breath = Math.sin(currentTicks * 0.13) * 0.07;
        SkillVfx.move(head, place(0, 0.32 + breath * 0.4, 0));
        SkillModel.pose(head, new Vector3f(), new Vector3f(1.25f * open), facing(), 1);
        if (swing < SWING_TICKS) swing++;
        double strike = swing < SWING_TICKS ? Math.sin(swing / (double) SWING_TICKS * Math.PI) : 0;
        blade(leftBlade, -1, open, breath, strike);
        blade(rightBlade, 1, open, breath, strike);
        if (currentTicks % 6 == 0) {
            SkillModel.scatter(look, place(0, -0.6, 0.2), new Vector(0, 1, 0), THEME, "shard", 2, 1.6, 0.6, 0.4f, 10);
        }
    }

    private void blade(ItemDisplay blade, int side, float open, double breath, double strike) {
        SkillVfx.move(blade, place(side * (1.25 - 0.35 * strike), 0.45 + breath * side, 0.55 - 1.7 * strike));
        // At rest the tips point up and outwards. In a blow they come forward and down.
        Quaternionf rotation = facing().rotateY((float) (-side * (0.5 - 0.9 * strike))).rotateZ((float) (1.95 - 2.5 * strike));
        SkillModel.pose(blade, new Vector3f(), new Vector3f(2.3f * open), rotation, 1);
    }

    /* The end */

    private void leap() {
        Location eye = caster.getEyeLocation();
        Vector direction = eye.getDirection();
        RayTraceResult hit = eye.getWorld().rayTraceBlocks(eye, direction, slamRange, FluidCollisionMode.NEVER, true);
        Location aimed = hit == null ? eye.clone().add(direction.multiply(slamRange))
                // A step back, so that a wall does not swallow the caster.
                : hit.getHitPosition().subtract(direction.multiply(0.6)).toLocation(eye.getWorld());
        Location ground = ground(aimed);
        Location above = ground.clone().add(0, 4.5, 0);
        above.setRotation(eye.getYaw(), eye.getPitch());
        Vector shift = above.toVector().subtract(caster.getLocation().toVector());
        if (caster.getWorld().hasCollisionsIn(caster.getBoundingBox().shift(shift))) {
            above = ground.clone().add(0, 0.05, 0);
            above.setRotation(eye.getYaw(), eye.getPitch());
            shift = above.toVector().subtract(caster.getLocation().toVector());
            if (caster.getWorld().hasCollisionsIn(caster.getBoundingBox().shift(shift))) {
                prepareSlam(ground(caster.getLocation()));
                return;
            }
        }
        for (Location gate : List.of(caster.getLocation().add(0, 1, 0), above.clone().add(0, 1, 0))) {
            SkillModel.pop(look, gate, THEME, "portal", 0.5f, 3.6f, 8);
        }
        SkillSound.play(caster, "bladeweaver/step", 1f, 0.7f);
        caster.teleport(above, PlayerTeleportEvent.TeleportCause.PLUGIN);
        SafeLanding.grant(caster);
        prepareSlam(ground);
    }

    /** The place below, or the place itself if there is only air. */
    private Location ground(Location at) {
        RayTraceResult floor = at.getWorld().rayTraceBlocks(at.clone().add(0, 0.2, 0), new Vector(0, -1, 0), 12, FluidCollisionMode.NEVER, true);
        Location ground = floor == null ? at.clone() : floor.getHitPosition().toLocation(at.getWorld());
        ground.setRotation(0, 0);
        return ground;
    }

    private void prepareSlam(Location ground) {
        slamPlace = ground;
        slamAt = currentTicks + slamDelay;
        keepAliveTicks = slamAt + 2;
        if (sigil != null) sigil.close();
        slamArea = telegraphCircle(ground, slamRadius).volume(TelegraphVolume.ERUPTION).charge(slamDelay).show();
        DemonBlade.fall(look, ground, 9f, slamDelay, Math.toRadians(caster.getLocation().getYaw()));
        SkillSound.play(ground, "bladeweaver/call", 1.8f, 0.75f);
    }

    private void slam() {
        DemonBlade.impact(look, slamPlace, (float) slamRadius);
        SkillModel.pop(look, slamPlace.clone().add(0, 0.5, 0), THEME, "shell", 1f, (float) slamRadius * 2, 8);
        for (LivingEntity target : enemies(slamPlace, slamRadius, 4)) {
            if (!hit(target, 1, "slamDamage")) continue;
            Vector out = target.getLocation().toVector().subtract(slamPlace.toVector()).setY(0);
            if (out.lengthSquared() > 0.01) out.normalize().multiply(0.25);
            showHit(target, new Vector(0, 1, 0), 1.8f);
            launch(target, out, slamLaunch, 60);
        }
        exitDemonForm();
        endSpell();
    }

    private void exitDemonForm() {
        if (!transformed) return;
        transformed = false;
        caster.getTags().remove(DEMON_FORM_TAG);
        for (Attribute attribute : List.of(Attribute.ADVANTAGE_PHYSICAL, Attribute.MOVEMENT_SPEED,
                Attribute.RESISTANCE_PHYSICAL, Attribute.RESISTANCE_MAGICAL, Attribute.SCALE)) {
            modify(attribute, 0);
        }
        if (sigil != null) sigil.close();
        if (slamArea != null) slamArea.close();
        for (ItemDisplay display : List.of(head, leftBlade, rightBlade)) display.remove();
        SkillModel.scatter(look, caster.getLocation().add(0, 1.2, 0), null, THEME, "shard", 14, 2.4, 1, 0.6f, 12);
        SkillSound.play(caster, "bladeweaver/demon_end", 1f, 1f);
    }

    @Override
    protected void cleanup() {
        exitDemonForm();
        super.cleanup();
    }
}
