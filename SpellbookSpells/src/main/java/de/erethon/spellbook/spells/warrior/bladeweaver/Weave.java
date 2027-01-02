package de.erethon.spellbook.spells.warrior.bladeweaver;

import java.util.concurrent.ThreadLocalRandom;
import de.erethon.spellbook.spells.warrior.HeldBlade;
import de.erethon.spellbook.spells.vfx.WornModel;
import de.erethon.spellbook.spells.vfx.Portal;
import org.joml.Vector3f;
import org.joml.Quaternionf;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.entity.ItemDisplay;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.spells.Recastable;
import de.erethon.spellbook.spells.vfx.HeldWeapon;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import de.erethon.spellbook.utils.SafeLanding;
import de.erethon.spellbook.utils.SpellbookCommonMessages;
import de.erethon.spellbook.utils.SpellbookFeedback;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.List;

/**
 * Turns the caster into the sword demon: larger, faster and with every skill at its strongest. They grow horns and burn in
 * black fire, and all their skills turn dark. Their attacks burn, the third one cuts twice at everyone in front, and with
 * every attack the fire rises and the slam gets stronger. Pressing the key again ends it at once with
 * a leap to the aimed place and that slam. If the time runs out, the slam comes down where the caster stands.
 */
@Controls(Control.LAUNCH)
public class Weave extends BladeweaverBaseSpell implements Recastable {

    private static final NamespacedKey KEY = new NamespacedKey("spellbook", "bladeweaver_weave");
    /** Sooner than this the key was pressed twice by accident. */
    private static final int EARLIEST_SLAM = 15;
    private static final int SWING_TICKS = 5;
    /** From the attack until both burning cuts have crossed. */
    private static final int CROSS_DELAY = 4;
    private static final int PLUNGE_TICKS = 4;
    /** When the fire is at its highest and the horns break through. */
    private static final int HORNS_TICK = 4;
    /** The shader makes the fire higher with the size of the area. Has to match darkfireVolume. */
    private static final double FIRE_RADIUS = 1.65, FIRE_GROWTH = 0.65;
    private static final double REACH = 3.6, CROSS_REACH = 5.4;
    private static final int PRINT_INTERVAL = 6, PRINT_TICKS = 14;
    private static final int STUCK_TICKS = 10;
    private static final int CRACKS = 5;
    private static final double CRACK_WIDTH = 1.3;
    private static final double BLADE_SIZE = 1.5;
    private static final Vector DOWN = new Vector(0, -1, 0);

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
    private final double slamCore = data.getDouble("slamCore", 2.5);
    private final double slamEdge = Math.clamp(data.getDouble("slamEdge", 0.5), 0, 1);
    private final double slamGrowth = Math.clamp(data.getDouble("slamGrowth", 0.06), 0, 0.2);
    private final int slamGrowthAttacks = Math.max(1, data.getInt("slamGrowthAttacks", 8));
    private final double crossDamage = data.getDouble("crossDamage", 0.6);
    private final double crossRange = data.getDouble("crossRange", 5);
    private final double crossAngle = data.getDouble("crossAngle", 120);

    private boolean transformed;
    private int slamAt = -1;
    /** Share of the time that was left when the slam began. */
    private double leftAtSlam;
    private Location slamPlace;
    private Telegraph slamArea;
    private Telegraph sigil;
    private WornModel horns;
    private HeldBlade blade;
    private Location lastPrint;
    private ItemStack weapon;
    private World world;
    private int swungAt = -SWING_TICKS;
    private int attacks;
    private int crossAt = -1;
    private double crossStrength;

    public Weave(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = transformDuration + slamDelay + 5;
        energyBuildUpFromUse = 0; // Ultimate doesn't build energy
    }

    @Override
    public int energyNeeded() {
        return energyRequired;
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
        caster.setEnergy(caster.getMaxEnergy());
        transformed = true;
        weapon = HeldWeapon.of(caster);
        world = caster.getWorld();
        lastPrint = caster.getLocation();
        caster.getTags().add(DEMON_FORM_TAG);
        modify(Attribute.ADVANTAGE_PHYSICAL, damageBonus);
        modify(Attribute.MOVEMENT_SPEED, speedBonus);
        modify(Attribute.RESISTANCE_PHYSICAL, resistanceBonus);
        modify(Attribute.RESISTANCE_MAGICAL, resistanceBonus);
        modify(Attribute.SCALE, sizeBonus);

        Location middle = caster.getLocation().add(0, 1.2, 0);
        SkillSound.play(caster, "bladeweaver/demon", 1.8f, 1f);
        SkillModel.ring(look, middle, new Vector(0, 1, 0), theme(), 0.6f, 8f, 12);
        SkillModel.scatter(look, middle, new Vector(0, 1, 0), theme(), "shard", 24, 4, 1.2, 1f, 14);
        sigil = telegraphCircle(caster.getLocation(), FIRE_RADIUS).volume(TelegraphVolume.DARKFIRE).aura().follow(caster)
                .lasting(transformDuration).timer().show();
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

    /** Every attack leaves a burning trail, and every third one cuts twice and far. */
    @Override
    public double onAttack(LivingEntity target, double damage, PDamageType type) {
        if (!transformed || slamAt >= 0 || currentTicks - swungAt < SWING_TICKS) return damage;
        swungAt = currentTicks;
        attacks++;
        boolean both = attacks % 3 == 0, right = attacks % 3 == 1;
        double reach = both ? CROSS_REACH : REACH;
        if (both || right) trail(40, reach);
        if (both || !right) trail(140, reach);
        if (both) {
            crossAt = currentTicks + CROSS_DELAY;
            crossStrength = damage * crossDamage;
        }
        sigil.radius(FIRE_RADIUS + FIRE_GROWTH * Math.min(attacks, slamGrowthAttacks) / slamGrowthAttacks);
        return damage;
    }

    /** Fire behind a blade. See {@link TelegraphVolume#SWING} for the angle. */
    private void trail(double tilt, double reach) {
        telegraphCone(caster.getLocation(), reach, tilt, caster.getLocation().getDirection()).inner(caster.getHeight() * 0.6)
                .volume(TelegraphVolume.SWING).aura().follow(caster).onlyFor(SkillVfx::availableTo).strike(9).show();
    }

    /** How much stronger the slam has become by the attacks so far. */
    private double grown() {
        return slamGrowth * Math.min(attacks, slamGrowthAttacks);
    }

    private void cross() {
        Vector way = caster.getLocation().getDirection().setY(0);
        showCross();
        boolean struck = false;
        for (LivingEntity target : enemies(caster.getLocation(), crossRange, 3)) {
            Vector toward = target.getLocation().toVector().subtract(caster.getLocation().toVector()).setY(0);
            if (toward.length() > 1 && way.lengthSquared() > 0.01 && Math.toDegrees(toward.angle(way)) > crossAngle / 2) continue;
            CombatSourceContext.runSpell(this, () -> target.damage(crossStrength, caster, PDamageType.PHYSICAL));
            showHit(target, toward.setY(0.2), 1.4f, Impact.HEAVY);
            struck = true;
        }
        if (struck) SkillSound.play(caster, "bladeweaver/impact", 1f, 1.35f);
    }

    /** A large burning X in front of the caster, and embers as wide as the blow reaches. */
    private void showCross() {
        Vector way = facing();
        Location at = caster.getLocation().add(way.clone().multiply(1.9)).add(0, caster.getHeight() * 0.55, 0);
        for (float roll : new float[]{0.75f, (float) Math.PI - 0.75f}) SkillModel.cut(look, at, way, theme(), "slash", 5.2f, roll, 6);
        for (double degrees = -crossAngle / 2; degrees <= crossAngle / 2; degrees += crossAngle / 6) {
            SkillModel.scatter(look, at, way.clone().rotateAroundY(Math.toRadians(degrees)), theme(), "shard", 2, crossRange * 0.7, 0.15, 0.8f, 8);
        }
    }

    @Override
    protected void onTick() {
        if (transformed) {
            if (caster.getWorld() != world) {
                endSpell();
                return;
            }
            showBody();
        }
        super.onTick();
        if (!transformed) return;
        if (slamAt < 0 && currentTicks >= transformDuration) prepareSlam(ground(caster.getLocation()));
        showTimeLeft();
        if (slamAt >= 0) {
            // The caster hangs in the air for a moment and then comes down with the blade.
            if (currentTicks < slamAt - PLUNGE_TICKS) {
                caster.setVelocity(new Vector(0, Math.max(0, caster.getVelocity().getY() * 0.2), 0));
            } else if (currentTicks < slamAt && !caster.isOnGround()) {
                caster.setVelocity(new Vector(0, -1.6, 0));
            }
            if (currentTicks >= slamAt) slam();
            return;
        }
        if (currentTicks == crossAt) cross();
        if (currentTicks >= transformDuration - 60 && currentTicks % 20 == 0) {
            SkillSound.playTo(caster, "bladeweaver/ready", 0.8f, 0.7f);
        }
    }

    /** The demon gains no energy, so its bar counts down the time. What is left runs out during the slam. */
    private void showTimeLeft() {
        double left = slamAt < 0 ? 1 - (double) currentTicks / transformDuration : leftAtSlam * (slamAt - currentTicks) / slamDelay;
        caster.setEnergy((int) Math.ceil(caster.getMaxEnergy() * Math.clamp(left, 0, 1)));
    }

    /* The body of the demon */

    private void showBody() {
        if (currentTicks >= HORNS_TICK && horns == null) {
            horns = new WornModel(caster, EquipmentSlot.HEAD, SkillModel.item(theme(), "horns"));
            SkillModel.scatter(look, caster.getEyeLocation().add(0, 0.4, 0), new Vector(0, 1, 0), theme(), "shard", 6, 1.2, 1, 0.5f, 8);
        } else if (horns != null) {
            horns.tick();
        }
        // It burns more at the back.
        if (slamAt < 0) sigil.face(facing());
        if (currentTicks % PRINT_INTERVAL == 0 && slamAt < 0) print();
        if (slamAt < 0 || currentTicks < slamAt - PLUNGE_TICKS) return;
        if (blade == null) plunge();
        else blade.move(grip());
    }

    /** The ground burns where the demon has stepped. */
    private void print() {
        Location at = caster.getLocation();
        if (!caster.isOnGround() || at.getWorld() != lastPrint.getWorld() || at.distanceSquared(lastPrint) < 0.5) return;
        Vector way = at.toVector().subtract(lastPrint.toVector()).setY(0);
        lastPrint = at;
        if (way.lengthSquared() < 0.01) return;
        Vector side = new Vector(-way.getZ(), 0, way.getX()).normalize().multiply(currentTicks / PRINT_INTERVAL % 2 == 0 ? 0.2 : -0.2);
        Quaternionf rotation = SkillVfx.projectileRotation(way);
        ItemDisplay print = SkillModel.spawn(look, at.clone().add(side).add(0, 0.03, 0), theme(), "scorch", new Vector3f(0.8f), rotation);
        after(PRINT_TICKS, () -> SkillModel.pose(print, new Vector3f(), new Vector3f(0.01f), rotation, 6));
        SkillVfx.removeAfter(print, PRINT_TICKS + 7);
    }

    /** They come down with their own blade first. It lands with the slam. */
    private void plunge() {
        blade = trackVfx(new HeldBlade(look, grip(), weapon, theme(), "greatsword", BLADE_SIZE, DOWN, 0));
        telegraphCone(caster.getLocation(), slamRadius() * 0.9, 80, facing()).inner(caster.getHeight() * 0.6)
                .volume(TelegraphVolume.SWING).aura().follow(caster).onlyFor(SkillVfx::availableTo).strike(9).show();
        caster.swingMainHand();
    }

    private Location grip() {
        return caster.getLocation().add(facing()).add(0, caster.getHeight() * 0.75, 0);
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
        Portal.rift(look, caster.getLocation().add(0, caster.getHeight() * 0.58, 0), facing(), theme(), (float) caster.getHeight() * 1.5f, 7);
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
        leftAtSlam = Math.max(0, 1 - (double) currentTicks / transformDuration);
        keepAliveTicks = slamAt + 2;
        if (sigil != null) sigil.close();
        slamArea = telegraphCircle(ground, slamRadius()).volume(TelegraphVolume.HELLFIRE).charge(slamDelay).show();
        // Above the head of the caster, who falls out of it.
        double height = Math.max(5.5, caster.getLocation().getY() - ground.getY() + caster.getHeight() + 0.7);
        Portal.open(look, ground.clone().add(0, height, 0), DOWN, theme(), (float) slamRadius(), slamDelay + 2);
        SkillSound.play(ground, "bladeweaver/call", 1.8f, 0.75f);
    }

    private double slamRadius() {
        return slamRadius * (1 + grown() / 2);
    }

    private void slam() {
        double radius = slamRadius();
        DemonBlade.impact(look, slamPlace, (float) radius, theme());
        SkillModel.flash(look, slamPlace.clone().add(0, 5.5, 0), slamPlace.toVector(), theme(), "beam_glow", 2.4f, 7);
        crackGround(radius);
        new HeldBlade(look, slamPlace.clone().add(facing().multiply(0.9)).add(0, HeldBlade.TIP * BLADE_SIZE * 0.8, 0), weapon, theme(), "greatsword",
                BLADE_SIZE, DOWN, 0).removeAfter(STUCK_TICKS);
        for (LivingEntity target : enemies(slamPlace, radius, 4)) {
            if (!hit(target, (1 + grown()) * falloff(target, radius), "slamDamage")) continue;
            Vector out = target.getLocation().toVector().subtract(slamPlace.toVector()).setY(0);
            if (out.lengthSquared() > 0.01) out.normalize().multiply(0.25);
            showHit(target, new Vector(0, 1, 0), 1.8f, Impact.HUGE);
            launch(target, out, slamLaunch, 60);
        }
        exitDemonForm();
        endSpell();
    }

    /** Full damage close to the blade, less towards the edge. */
    private double falloff(LivingEntity target, double radius) {
        double away = target.getLocation().toVector().subtract(slamPlace.toVector()).setY(0).length() - target.getWidth() / 2;
        if (away <= slamCore || radius <= slamCore) return 1;
        return 1 - (1 - slamEdge) * Math.min(1, (away - slamCore) / (radius - slamCore));
    }

    /** A few wide cracks, as thin ones would get lost on an area this large. */
    private void crackGround(double radius) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        Vector way = facing();
        for (int i = 0; i < CRACKS; i++) {
            Vector out = way.clone().rotateAroundY(Math.PI * 2 * i / CRACKS + random.nextDouble(-0.2, 0.2));
            inStyle(Telegraph.crack(slamPlace, out, radius * random.nextDouble(0.8, 1), CRACK_WIDTH, 3, 50)).show();
        }
    }

    private void exitDemonForm() {
        if (!transformed) return;
        transformed = false;
        caster.setEnergy(0);
        caster.getTags().remove(DEMON_FORM_TAG);
        for (Attribute attribute : List.of(Attribute.ADVANTAGE_PHYSICAL, Attribute.MOVEMENT_SPEED,
                Attribute.RESISTANCE_PHYSICAL, Attribute.RESISTANCE_MAGICAL, Attribute.SCALE)) {
            modify(attribute, 0);
        }
        if (sigil != null) sigil.close();
        if (slamArea != null) slamArea.close();
        if (horns != null) horns.remove();
        SkillModel.scatter(look, caster.getLocation().add(0, 1.2, 0), null, DEMON_THEME, "shard", 14, 2.4, 1, 0.6f, 12);
        SkillSound.play(caster, "bladeweaver/demon_end", 1f, 1f);
    }

    @Override
    protected void cleanup() {
        exitDemonForm();
        super.cleanup();
    }
}
