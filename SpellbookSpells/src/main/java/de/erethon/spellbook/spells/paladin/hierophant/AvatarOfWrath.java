package de.erethon.spellbook.spells.paladin.hierophant;

import org.joml.Vector3f;
import de.erethon.spellbook.spells.paladin.OwnWeapon;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import de.erethon.spellbook.spells.vfx.HeldWeapon;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.api.SpellbookSpell;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.spells.MovementSkill;
import de.erethon.spellbook.spells.Recastable;
import de.erethon.spellbook.spells.vfx.DashLine;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.utils.SafeLanding;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.HashSet;
import java.util.Set;

/**
 * Burning wings lift the caster up. They glide where they look, and pressing the key again dives at the aimed place.
 * The cast makes all other skills ready again. After the impact the wings stay for a while: every skill is kindled
 * for free and weapon hits cut through a group. Each of these hits lets their sun grow, which bursts in the end or when
 * the key is pressed once more.
 */
@Controls(Control.LAUNCH)
public class AvatarOfWrath extends HierophantBaseSpell implements Recastable, MovementSkill {

    private static final float WEAPON_LENGTH = 3.2f;
    private static final int PLANTED_TICKS = 12;

    /** The second press counts from here on, so that a double press does not waste the skill. */
    private static final int EARLIEST = 10;
    private static final int EARLIEST_BURST = 20;
    private enum State {FLIGHT, DIVE, FORM, DONE}

    private static final NamespacedKey KEY = new NamespacedKey("spellbook", "avatar_of_wrath");
    private static final int LONGEST_DIVE = 24;
    /** The caster hangs in the air for a moment before the dive. */
    private static final int DRAW = 2;
    /** How long the wings need to beat down, so they open that long before the impact. */
    private static final int BEAT = 4;
    private static final int AFTERGLOW = 12;
    /** What the wings do, see {@link TelegraphVolume#SERAPH}. */
    private static final int FLY = 0, FOLD = 1, SLAM = 2, CUT = 3;
    /** Whoever is closer sees them fainter, so it stays below the distance of a fight. */
    private static final double WING_RADIUS = 1.5;
    private static final double TRAIL = 5;

    private final double flightHeight = data.getDouble("flightHeight", 6);
    private final int flightTicks = data.getInt("flightTicks", 50);
    private final double glideSpeed = data.getDouble("glideSpeed", 0.42);
    private final double diveRange = data.getDouble("diveRange", 24);
    private final double diveSpeed = data.getDouble("diveSpeed", 1.9);
    private final double impactRadius = data.getDouble("impactRadius", 6);
    private final double magicDamageBonus = data.getDouble("magicDamageBonus", 0.25);
    private final double attackRangeBonus = data.getDouble("attackRangeBonus", 1);
    private final double cleaveDamage = data.getDouble("cleaveDamage", 0.15);
    private final double cleaveRange = data.getDouble("cleaveRange", 5);
    private final int mostWrath = Math.max(1, data.getInt("mostWrath", 6));
    private final double burstDamage = data.getDouble("burstDamage", 0.3);
    private final double burstDamagePerWrath = data.getDouble("burstDamagePerWrath", 0.09);
    /** From the sign on the ground until the sun bursts. */
    private final int burstTicks = Math.max(BEAT + 1, data.getInt("burstTicks", 9));
    private final Set<Attribute> changed = new HashSet<>();
    private State state = State.FLIGHT;
    private World world;
    private double floorY;
    private int since;
    private int lastCleave = -10;
    private Location goal;
    private Telegraph marker;
    private Telegraph wings;
    private Vector wingsWay = new Vector();
    /** The own weapon during the dive, or null if the caster holds none. */
    private OwnWeapon weapon;
    private DashLine trail;
    private boolean braked;
    private int wrath;
    private int releasedAt = -1;
    private Telegraph warning;

    public AvatarOfWrath(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = flightTicks + LONGEST_DIVE + duration * 20;
    }

    /** Whether the caster has landed and carries the wings. */
    static boolean isIn(LivingEntity caster) {
        for (SpellbookSpell spell : caster.getActiveSpells()) {
            if (spell instanceof AvatarOfWrath avatar && avatar.state == State.FORM) return true;
        }
        return false;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        // Every other skill is ready again, so that the free kindled casts can be used.
        caster.getUsedSpells().keySet().removeIf(used -> !used.equals(data));
        floorY = caster.getLocation().getY();
        world = caster.getWorld();
        wings = telegraphCircle(caster.getLocation(), WING_RADIUS).floating().volume(TelegraphVolume.SERAPH).stage(FLY).aura().follow(caster).show();
        turnWings();
        marker = telegraphCircle(aimedGround(), impactRadius).lasting(flightTicks + LONGEST_DIVE).show();
        SafeLanding.grant(caster);
        SkillModel.ring(look, caster.getLocation().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, 0.8f, 5f, 10);
        SkillModel.scatter(look, caster.getLocation(), new Vector(0, 1, 0), THEME, "tongue", 8, 2.5, 0.9, 1.1f, 11);
        SkillSound.play(caster, "hierophant/avatar", 1.8f, 1f);
        return true;
    }

    private Location back() {
        double yaw = Math.toRadians(caster.getBodyYaw());
        Location back = caster.getLocation().add(Math.sin(yaw) * 0.32, caster.getHeight() * 0.72, -Math.cos(yaw) * 0.32);
        back.setRotation(caster.getBodyYaw(), 0);
        return back;
    }

    private Location aimedGround() {
        if (!(caster instanceof Player)) {
            LivingEntity enemy = aimed(diveRange, 180);
            return level(enemy == null ? caster.getLocation() : enemy.getLocation());
        }
        Location eye = caster.getEyeLocation();
        RayTraceResult block = eye.getWorld().rayTraceBlocks(eye, eye.getDirection(), diveRange, FluidCollisionMode.NEVER, true);
        Location at = block == null ? eye.clone().add(eye.getDirection().multiply(diveRange)) : block.getHitPosition().toLocation(eye.getWorld()).add(0, 0.1, 0);
        Location ground = floor(at);
        Location result = ground == null ? at : ground.clone();
        result.setRotation(0, 0);
        return result;
    }

    @Override
    public boolean recast() {
        if (state == State.FORM) {
            if (releasedAt < 0 && currentTicks - since >= EARLIEST_BURST) release();
            return true;
        }
        if (state != State.FLIGHT || wings == null) return state == State.DIVE;
        if (currentTicks >= EARLIEST) dive();
        return true;
    }

    @Override
    public Recast recastState() {
        if (state == State.FORM && releasedAt < 0) return currentTicks - since >= EARLIEST_BURST ? Recast.READY : Recast.SOON;
        if (state != State.FLIGHT || wings == null) return Recast.OVER;
        return currentTicks >= EARLIEST ? Recast.READY : Recast.SOON;
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (state == State.DONE || wings == null) return;
        if (!caster.isValid() || caster.isDead() || caster.getWorld() != world) {
            end();
            return;
        }
        switch (state) {
            case FLIGHT -> fly();
            case DIVE -> fall();
            case FORM -> {
                if (currentTicks % 16 == 0) SkillModel.scatter(look, back(), new Vector(0, 1, 0), THEME, "tongue", 1, 1, 0.9, 0.5f, 10);
                burn();
            }
            default -> { }
        }
        if (state != State.DONE) turnWings();
    }

    private void fly() {
        marker.move(aimedGround());
        double missing = floorY + flightHeight - caster.getLocation().getY();
        Vector glide = caster.getEyeLocation().getDirection().setY(0);
        if (glide.lengthSquared() > 1.0E-4) glide.normalize().multiply(currentTicks < 8 ? 0.1 : glideSpeed);
        caster.setVelocity(glide.setY(Math.clamp(missing * 0.22, -0.2, 0.95) + 0.05));
        caster.setFallDistance(0);
        boolean sneaks = caster instanceof Player player && player.isSneaking() && currentTicks >= 10;
        if (sneaks || currentTicks >= (caster instanceof Player ? flightTicks : 20)) dive();
    }

    private void dive() {
        state = State.DIVE;
        since = currentTicks;
        wings.stage(FOLD);
        goal = aimedGround();
        marker.move(goal);
        trail = new DashLine(look, world, middle(caster).toVector(), diveWay(), THEME, 1.5f);
        trackVfx(trail.display());
        if (HeldWeapon.of(caster) != null) {
            weapon = OwnWeapon.blade(look, caster, weaponPlace(), diveWay(), THEME, WEAPON_LENGTH);
            trackVfx(weapon.display());
        }
        caster.setVelocity(diveWay().multiply(-0.15).setY(0.22));
        SafeLanding.grant(caster);
        SkillModel.ring(look, middle(caster), goal.toVector().subtract(caster.getLocation().toVector()), THEME, 0.6f, 3.4f, 8);
        SkillSound.play(caster, "hierophant/dive", 1.6f, 1f);
    }

    private void fall() {
        Vector way = goal.toVector().subtract(caster.getLocation().toVector());
        double distance = way.length();
        int ticks = currentTicks - since;
        if (distance < 1.8 || ticks > 2 && caster.isOnGround() || ticks >= LONGEST_DIVE) {
            impact();
            return;
        }
        caster.setFallDistance(0);
        if (weapon != null) {
            weapon.move(weaponPlace());
            weapon.pose(new Vector3f(), diveWay(), 0, WEAPON_LENGTH, 1);
        }
        if (ticks <= DRAW) return;
        // It gets faster all the way down.
        double speed = Math.min(diveSpeed * (0.9 + 0.08 * (ticks - DRAW)), diveSpeed * 1.5);
        if (!braked && distance < 1.8 + speed * (BEAT - 1)) brake();
        Vector head = middle(caster).toVector();
        caster.setVelocity(way.multiply(Math.min(speed, distance) / distance));
        trail.draw(head.clone().subtract(diveWay().multiply(Math.min(TRAIL, speed * (ticks - DRAW)))), head);
    }

    /** Ahead of the caster, tip first. */
    private Location weaponPlace() {
        Location place = middle(caster).add(diveWay().multiply(1.4));
        place.setRotation(0, 0);
        return place;
    }

    /** It stays in the ground for a moment. */
    private void plantWeapon() {
        if (weapon == null) return;
        Location place = level(caster.getLocation()).add(facing().multiply(0.9)).add(0, WEAPON_LENGTH * 0.4, 0);
        place.setRotation(0, 0);
        weapon.move(place);
        weapon.pose(new Vector3f(), new Vector(0, -1, 0), 0, WEAPON_LENGTH, 1);
        SkillVfx.removeAfter(weapon.display(), PLANTED_TICKS);
        weapon = null;
    }

    private Vector diveWay() {
        Vector way = goal.toVector().subtract(caster.getLocation().toVector());
        return way.lengthSquared() < 0.01 ? new Vector(0, -1, 0) : way.normalize();
    }

    /** The wings tear open right above the ground and beat down together with the impact. */
    private void brake() {
        braked = true;
        wings.stage(SLAM);
    }

    private void impact() {
        state = State.FORM;
        since = currentTicks;
        keepAliveTicks = currentTicks + duration * 20 + burstTicks + AFTERGLOW + 2;
        caster.setVelocity(new Vector());
        caster.setFallDistance(0);
        marker.close();
        trail.fade(6);
        plantWeapon();
        if (!braked) brake();
        blast(level(caster.getLocation()), 1);
        modify(Attribute.ADVANTAGE_MAGICAL, magicDamageBonus, AttributeModifier.Operation.MULTIPLY_SCALAR_1);
        modify(Attribute.ENTITY_INTERACTION_RANGE, attackRangeBonus, AttributeModifier.Operation.ADD_NUMBER);
    }

    /** The time after the impact, until the sun has burst. */
    private void burn() {
        int ticks = currentTicks - since;
        if (releasedAt < 0) {
            if (ticks >= duration * 20 - burstTicks) {
                if (wrath == 0) end();
                else release();
            }
            return;
        }
        int after = currentTicks - releasedAt;
        if (after == burstTicks - BEAT) {
            wings.stage(SLAM);
            caster.setVelocity(caster.getVelocity().multiply(0.4).setY(0.34));
            SafeLanding.grant(caster);
            SkillSound.play(caster, "hierophant/dive", 1.6f, 1.2f);
        }
        if (after == burstTicks) {
            caster.setVelocity(new Vector(0, -0.6, 0));
            blast(level(caster.getLocation()), burstDamage + burstDamagePerWrath * wrath);
        }
        if (after >= burstTicks + AFTERGLOW) end();
    }

    /** Spends all wrath. The ground fills first, then the wings lift the caster a bit and beat down with the blow. */
    private void release() {
        releasedAt = currentTicks;
        keepAliveTicks = currentTicks + burstTicks + AFTERGLOW + 2;
        warning = telegraphCircle(caster.getLocation(), impactRadius).charge(burstTicks).follow(caster).show();
        SkillSound.play(caster, "hierophant/gather", 1.5f, 0.8f);
    }

    private void blast(Location center, double factor) {
        SkillModel.scatter(look, center.clone().add(0, 0.4, 0), new Vector(0, 1, 0), THEME, "tongue", 8, 3, 1.4, 1.3f, 12);
        telegraphCircle(center, impactRadius).volume(TelegraphVolume.SUNBURST).strike(18).show();
        SkillSound.play(center, "hierophant/impact", 2f, releasedAt < 0 ? 1f : 0.85f);
        Set<LivingEntity> struck = new HashSet<>();
        for (LivingEntity enemy : enemies(center, impactRadius, 4)) {
            if (!lightHit(enemy, factor)) continue;
            struck.add(enemy);
            burn(enemy);
            Vector out = enemy.getLocation().toVector().subtract(center.toVector()).setY(0);
            showHit(enemy, new Vector(0, 1, 0), 1.5f);
            if (BossControl.apply(caster, enemy, 50)) continue;
            if (out.lengthSquared() > 0.01) out.normalize();
            Spellbook.push(caster, enemy, out.multiply(enemy instanceof Player ? 0.35 : 0.5).setY(0.5));
        }
        if (!struck.isEmpty()) triggerTraits(struck);
    }

    private void modify(Attribute attribute, double amount, AttributeModifier.Operation operation) {
        AttributeInstance instance = caster.getAttribute(attribute);
        if (instance == null) return;
        instance.removeModifier(KEY);
        instance.addTransientModifier(new AttributeModifier(KEY, amount, operation));
        changed.add(attribute);
    }

    private void turnWings() {
        double yaw = Math.toRadians(caster.getBodyYaw());
        Vector way = new Vector(-Math.sin(yaw), 0, Math.cos(yaw));
        // Every turn is sent to everybody around, so small ones are left out.
        if (way.dot(wingsWay) > 0.996) return;
        wingsWay = way;
        wings.face(way);
    }

    @Override
    public double onAttack(LivingEntity target, double damage, PDamageType type) {
        if (state == State.FORM && type == PDamageType.PHYSICAL && currentTicks - lastCleave >= 6) {
            lastCleave = currentTicks;
            // A tick later: this is still inside the hit.
            Bukkit.getScheduler().runTask(Spellbook.getInstance().getImplementer(), () -> cleave(target));
        }
        return super.onAttack(target, damage, type);
    }

    private void cleave(LivingEntity target) {
        if (state != State.FORM || !caster.isValid()) return;
        Vector way = facing();
        SkillModel.cut(look, middle(caster).add(way.clone().multiply(1.8)), way, THEME, "slash", 4.5f, currentTicks % 2 == 0 ? 0.3f : -0.3f, 7);
        wrath = Math.min(mostWrath, wrath + 1);
        wings.filled((double) wrath / mostWrath);
        // The wings strike along, unless they still come out of the impact.
        if (releasedAt < 0 && currentTicks - since > 20) wings.stage(CUT);
        SkillSound.play(caster, "hierophant/cleave", 0.45f, 0.9f + 0.5f * wrath / mostWrath);
        for (LivingEntity enemy : enemies(caster.getLocation(), cleaveRange, 2.5)) {
            Vector toward = enemy.getLocation().toVector().subtract(caster.getLocation().toVector()).setY(0);
            if (enemy != target && toward.lengthSquared() > 0.5 && toward.angle(way) > Math.toRadians(65)) continue;
            if (lightHit(enemy, cleaveDamage)) burn(enemy);
        }
    }

    private void end() {
        state = State.DONE;
        endSpell();
        SkillModel.scatter(look, back(), null, THEME, "tongue", 7, 1.6, 1, 0.8f, 11);
        SkillSound.play(caster, "hierophant/fade", 1f, 0.8f);
    }

    @Override
    protected void cleanup() {
        state = State.DONE;
        if (marker != null) marker.close();
        if (warning != null) warning.close();
        if (wings != null) wings.close();
        for (Attribute attribute : changed) {
            AttributeInstance instance = caster.getAttribute(attribute);
            if (instance != null) instance.removeModifier(KEY);
        }
        changed.clear();
        super.cleanup();
    }
}
