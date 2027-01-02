package de.erethon.spellbook.spells.assassin.sharpshooter;

import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphStyle;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.spells.Recastable;
import de.erethon.spellbook.spells.vfx.HeldWeapon;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillProp;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import de.erethon.spellbook.traits.assassin.sharpshooter.SharpshooterBasicAttack;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * A beam the caster steers slowly. Where it ends it leaves a black hole that draws enemies in. Every shot of the caster
 * or an ally into the hole hits everyone it holds. In the end it collapses. Pressing the key again ends the beam and opens
 * the hole, and once more lets it collapse. Whoever stuns the caster does the first for them.
 */
@Controls({Control.PULL, Control.LAUNCH})
public class SingularityCannon extends SharpshooterBaseSpell implements Recastable {

    private static final NamespacedKey SLOW_KEY = new NamespacedKey("spellbook", "singularity_cannon");
    private static final int DAMAGE_INTERVAL = 5;
    private static final int COLLAPSE_TICKS = 9;
    private static final int FOLD_TICKS = 18;
    /** Pieces of the ray and how long each is at size 2, as they are built. */
    private static final int RAY_PIECES = 20;
    private static final double PIECE_LENGTH = 2;
    /** The light of the ray surges at the same pace, see TelegraphVolume.FOCUS. */
    private static final double KNOT_PACE = 2.5;
    private static final int KNOT_GAP = 6;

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
    private final int shortestBeam = Math.clamp(data.getInt("shortestBeamTicks", 10), 1, beamTicks);
    private final int shortestHole = data.getInt("shortestHoleTicks", 15);
    private final double collapsePull = data.getDouble("collapsePull", 2);
    private final Set<UUID> bosses = new HashSet<>();

    private Vector aim;
    private Vector end;
    private SkillProp focus;
    private SkillProp ray;
    private SkillProp body;
    private final List<Knot> knots = new ArrayList<>();
    private int shownPieces = RAY_PIECES;
    /** Where the ray eats into the world. It grows until the hole opens there. */
    private ItemDisplay bite;
    private Telegraph light;
    private GravityWell hole;
    private Telegraph ground;
    private int holeAge;
    private int beamEnd = chargeTicks + beamTicks;
    private int holeEnd = holeTicks;
    private int foldedAt;

    private record Knot(SkillProp model, int start) {
    }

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
    public boolean isCasting() {
        return hole == null && !isInterrupted() && !shouldRemove();
    }

    /** The beam ends where it is and leaves its hole behind. */
    @Override
    public void interrupt() {
        Plugin plugin = Spellbook.getInstance().getImplementer();
        if (hole != null || end == null || !plugin.isEnabled()) {
            super.interrupt();
            return;
        }
        openHole();
        // When everything of the caster is ended, nobody ticks the hole again.
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!caster.getActiveSpells().contains(this)) cleanup();
        });
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        aim = caster.getEyeLocation().getDirection();
        slowCaster(true);
        // Its origin is the eye of the caster, and it lies beside their view.
        focus = model("singularity_focus", caster.getEyeLocation(), 2);
        focus.turn(aim);
        focus.wield("weapon", HeldWeapon.of(caster), 0.6);
        light = telegraphCone(source(), 6, 180, aim).style(TelegraphStyle.SHADOW).volume(TelegraphVolume.FOCUS)
                .charge(chargeTicks).lasting(beamTicks).aura().aim(source(), aim).show();
        SkillSound.play(caster, "sharpshooter/charge", 1.8f, 22f / (chargeTicks + 2f));
        return true;
    }

    @Override
    public boolean recast() {
        int beamed = currentTicks - chargeTicks;
        if (hole == null && beamed >= shortestBeam) {
            beamEnd = Math.min(beamEnd, currentTicks + 1);
        } else if (hole != null && holeAge >= shortestHole && !crushing()) {
            holeEnd = Math.min(holeEnd, holeAge + 1 + COLLAPSE_TICKS);
        }
        return true;
    }

    @Override
    public Recast recastState() {
        boolean ready = hole == null ? currentTicks - chargeTicks >= shortestBeam : holeAge >= shortestHole && !crushing();
        return ready ? Recast.READY : Recast.SOON;
    }

    private boolean crushing() {
        return holeAge >= holeEnd - COLLAPSE_TICKS;
    }

    /** Where the beam hurts from. */
    private Location front() {
        return caster.getEyeLocation().add(aim.clone().multiply(1.6)).add(0, -0.25, 0);
    }

    /** The dark sphere the ray is seen to come from. It is beside the view, so that the caster still sees what they hit. */
    private Location source() {
        Vector right = aim.getCrossProduct(new Vector(0, 1, 0));
        if (right.lengthSquared() < 1.0E-4) right = new Vector(1, 0, 0);
        right.normalize();
        Vector up = right.getCrossProduct(aim);
        return caster.getEyeLocation().add(aim.clone().multiply(3.75)).add(right.multiply(1.25)).add(up.multiply(-1));
    }

    private void moveFocus() {
        if (focus == null) return;
        if (foldedAt > 0 && currentTicks >= foldedAt) {
            focus.remove();
            focus = null;
            return;
        }
        focus.move(caster.getEyeLocation());
        focus.turn(aim);
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (currentTicks <= chargeTicks) {
            aim = turn(aim, caster.getEyeLocation().getDirection(), Math.toRadians(turnDegrees * 2));
            light.aim(source(), aim);
        } else if (hole == null) {
            if (currentTicks == chargeTicks + 1) {
                focus.play("fire", 8, "beam");
            }
            beam();
            if (currentTicks >= beamEnd) openHole();
        } else {
            if (focus != null) aim = turn(aim, caster.getEyeLocation().getDirection(), Math.toRadians(turnDegrees * 2));
            tickHole();
        }
        moveFocus();
    }

    /** Follows the view, but not faster than the limit. */
    static Vector turn(Vector from, Vector to, double limit) {
        double angle = from.angle(to);
        if (!(angle > limit)) return to.clone().normalize();
        Vector axis = from.getCrossProduct(to);
        if (axis.lengthSquared() < 1.0E-8) axis = new Vector(0, 1, 0);
        return from.clone().rotateAroundAxis(axis.normalize(), limit).normalize();
    }

    private void beam() {
        int age = currentTicks - chargeTicks;
        aim = turn(aim, caster.getEyeLocation().getDirection(), Math.toRadians(turnDegrees));
        Location from = front();
        RayTraceResult block = from.getWorld().rayTraceBlocks(from, aim, beamRange, FluidCollisionMode.NEVER, true);
        end = block == null ? from.toVector().add(aim.clone().multiply(beamRange)) : block.getHitPosition();
        showRay(age);
        if (age % 28 == 1) SkillSound.play(caster, "sharpshooter/beam_loop", 2f, 1f);
        if (age % DAMAGE_INTERVAL == 0) {
            double share = beamShare * DAMAGE_INTERVAL / beamTicks;
            for (LivingEntity target : inBeam(from, end)) {
                if (!damage(target, share)) continue;
                control(target, 6);
                impact(target, aim, Impact.LIGHT);
                SkillModel.ring(look, middle(target), aim, SharpshooterBasicAttack.THEME, 0.4f, 2f, 6);
            }
        }
    }

    private void showRay(int age) {
        Location from = source();
        Vector way = end.clone().subtract(from.toVector());
        // Right in front of a wall the sphere is already behind the end.
        if (way.dot(aim) < 0.5) way = aim.clone().multiply(0.5);
        double length = way.length();
        if (ray == null) {
            ray = model("singularity_ray", from, 2);
            bite = trackVfx(SkillModel.spawn(look, end.toLocation(from.getWorld()), SharpshooterBasicAttack.THEME, "void", 0.1f));
            SkillSound.play(caster.getEyeLocation(), "sharpshooter/pierce", 3f, 0.7f);
        }
        int pieces = Math.clamp((int) Math.ceil(length / PIECE_LENGTH), 1, RAY_PIECES);
        ray.resize(2 * length / (pieces * PIECE_LENGTH));
        ray.move(from);
        ray.turn(way);
        while (shownPieces > pieces) ray.hide("piece_" + shownPieces--);
        while (shownPieces < pieces) ray.show("piece_" + ++shownPieces);
        light.radius(length);
        light.aim(from, way);
        Location impact = from.clone().add(way);
        SkillVfx.move(bite, impact);
        if (age % 4 == 2) SkillModel.pose(bite, new Vector3f(), new Vector3f(0.4f + 1.5f * age / beamTicks), new Quaternionf(), 4);
        sendKnots(age, from, way.normalize(), length, impact);
    }

    /** Dark knots that run along the ray and are swallowed at its end. */
    private void sendKnots(int age, Location from, Vector way, double length, Location impact) {
        if (age % KNOT_GAP == 0) knots.add(new Knot(model("singularity_mote", from, 1.9), age));
        for (Iterator<Knot> all = knots.iterator(); all.hasNext(); ) {
            Knot knot = all.next();
            double run = (age - knot.start) * KNOT_PACE;
            if (run < length) {
                knot.model.move(from.clone().add(way.clone().multiply(run)));
                knot.model.turn(way);
                continue;
            }
            knot.model.remove();
            all.remove();
            SkillModel.ring(look, impact, way, SharpshooterBasicAttack.THEME, 0.5f, 3f, 7);
            SkillModel.scatter(look, impact, way.clone().multiply(-1), SharpshooterBasicAttack.THEME, "shard", 6, 2.6, 0.9, 0.7f, 8);
        }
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
        bite.remove();
        ray.end();
        for (Knot knot : knots) knot.model.remove();
        knots.clear();
        light.close();
        // Its pieces are torn along the ray into the hole.
        focus.play("fold", FOLD_TICKS, "gone");
        foldedAt = currentTicks + FOLD_TICKS;
        Location center = end.clone().subtract(aim.clone().multiply(0.8)).toLocation(caster.getWorld());
        RayTraceResult floor = center.getWorld().rayTraceBlocks(center, new Vector(0, -1, 0), 8, FluidCollisionMode.NEVER, true);
        double floorY = floor == null ? center.getY() - 2 : floor.getHitPosition().getY();
        // Low enough to be reached on foot and high enough to be seen as a whole.
        center.setY(floorY + 2.2);
        hole = new GravityWell(look, caster, center, holeRadius, 1.9f, this::shot);
        hole.bare();
        body = model("singularity", center, holeRadius / 3);
        Location below = center.clone();
        below.setY(floorY);
        ground = telegraphCircle(below, holeRadius).volume(TelegraphVolume.SINGULARITY).gather().lasting(holeTicks).timer().show();
        SkillSound.play(center, "sharpshooter/hole", 2.4f, 1f);
        SkillModel.ring(look, center, new Vector(0, 1, 0), SharpshooterBasicAttack.THEME, (float) holeRadius * 2.6f, 1.5f, 10);
    }

    private void tickHole() {
        holeAge++;
        hole.tick();
        boolean crushing = crushing();
        if (crushing || holeAge % 2 == 0) hole.pull(crushing ? holePull * collapsePull : holePull, target -> !bosses.contains(target.getUniqueId()));
        if (holeAge % 20 == 0) {
            SkillSound.play(hole.center(), "sharpshooter/hole", 1.4f, 0.8f);
            for (LivingEntity target : hole.targets()) control(target, 8);
        }
        // The sound draws in for as long before it bursts, and so does the body.
        if (holeAge == holeEnd - COLLAPSE_TICKS) {
            SkillSound.play(hole.center(), "sharpshooter/collapse", 3f, 1f);
            body.play("crush", COLLAPSE_TICKS + 1, "idle");
            hole.crush(COLLAPSE_TICKS);
            ground.close();
            ground = telegraphCircle(hole.center().clone().add(0, -2.2, 0), holeRadius).volume(TelegraphVolume.SINGULARITY).gather()
                    .charge(COLLAPSE_TICKS).show();
        }
        if (holeAge >= holeEnd) collapse();
    }

    private void shot(LivingEntity shooter, double charge) {
        Location center = hole.center();
        if (!crushing()) body.play("gulp", 8, "idle");
        SkillSound.play(center, "sharpshooter/burst", 1.4f, 1.3f - 0.3f * (float) charge);
        SkillModel.ring(look, center, new Vector(0, 1, 0), SharpshooterBasicAttack.THEME, 1.5f, (float) holeRadius * 1.6f, 9);
        for (LivingEntity target : hole.targets()) {
            if (damage(target, shotShare * (0.4 + 0.6 * charge))) {
                impact(target, center.toVector().subtract(target.getLocation().toVector()), Impact.MEDIUM);
            }
            SkillModel.flash(look, center, target.getLocation().add(0, target.getHeight() / 2, 0).toVector(),
                    SharpshooterBasicAttack.THEME, "beam", 0.35f, 6);
        }
    }

    private void collapse() {
        Location center = hole.center();
        for (LivingEntity target : hole.targets()) {
            if (!damage(target, collapseShare)) continue;
            control(target, 45);
            impact(target, target.getLocation().toVector().subtract(center.toVector()), Impact.HUGE);
        }
        SkillModel.scatter(look, center, null, SharpshooterBasicAttack.THEME, "shard", 24, holeRadius * 1.2, 1, 1f, 12);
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
        if (light != null) light.close();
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
