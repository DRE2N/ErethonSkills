package de.erethon.spellbook.spells.paladin.guardian;

import de.erethon.spellbook.spells.vfx.LooseProp;
import de.erethon.spellbook.AllySupport;
import de.erethon.spellbook.Spellbook;

import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.api.SpellbookSpell;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.HealingContext;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.spells.MovementSkill;
import de.erethon.spellbook.spells.SpellbookBaseSpell;
import de.erethon.spellbook.spells.vfx.DashLine;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillProp;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.utils.SafeLanding;
import de.erethon.spellbook.utils.SpellListeners;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.Map;

/**
 * Leaps to the aimed ally, or to the aimed place, faster and faster. The landing throws enemies back, and those who were
 * about to strike lose their balance. Everyone around is guarded until their guard is used up, and monsters turn to the
 * caster. Jumping during the flight lands earlier.
 */
@Controls({Control.TAUNT, Control.KNOCKBACK})
@AllySupport
public class ShoutOfResolve extends GuardianBaseSpell implements Listener, MovementSkill {

    private static final int LONGEST_LEAP = 22;
    private static final int EARLIEST_JUMP = 4;
    private static final double SHORTEST_LEAP = 3;
    private static final double START_SPEED = 0.55, SPEED_GAIN = 1.16, MOST_SPEED = 1.9;
    /** The shout leaves the body in flat rings, one above the other. */
    private static final double[] RING_HEIGHTS = {0.3, 1.2, 2.4};
    private static final float[] RING_SIZES = {2, 1.4f, 0.9f};
    private static final int RING_PAUSE = 2;

    private final double leapRange = data.getDouble("leapRange", 16);
    private final int activeTicks = data.getInt("activeTicks", 60);
    private final double basePrevented = data.getDouble("basePrevented", 10);
    private final double resistanceCoefficient = data.getDouble("resistanceCoefficient", 0.2);
    private final double preventedShare = data.getDouble("preventedShare", 0.7);
    private final double playerCombatMultiplier = data.getDouble("playerCombatMultiplier", 1);
    private final double maximumHealthFraction = data.getDouble("maximumHealthFraction", 0.35);
    private final double landingPush = data.getDouble("landingPush", 0.75);
    private final double landingRadius = data.getDouble("landingRadius", 4);
    private final int steadyStacks = data.getInt("steadyStacks", 2);
    private final int steadyTicks = data.getInt("steadyTicks", 100);
    private boolean over;
    private final Map<LivingEntity, SkillProp> guarded = new HashMap<>();
    /** What the guard of each can still take. */
    private final Map<LivingEntity, Double> left = new HashMap<>();
    /** What it could take at the start. */
    private final Map<LivingEntity, Double> whole = new HashMap<>();
    private LivingEntity ally;
    private Location goal;
    private Vector before;
    private double flight;
    private double pace = START_SPEED;
    private boolean leaping;
    private boolean jumpFree;
    private DashLine line;
    private int landedAt = -1;

    public ShoutOfResolve(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = activeTicks;
    }

    @Override
    public boolean isActing() {
        return leaping;
    }

    @Override
    protected boolean onPrecast() {
        return super.onPrecast() && hasEnergy(caster, data);
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        SpellListeners.register(this);
        ally = aimedAlly(leapRange, 14);
        goal = ally != null ? ally.getLocation() : caster instanceof Player ? aimedPlace() : null;
        flight = goal == null ? 0 : goal.distance(caster.getLocation());
        if (flight < SHORTEST_LEAP) {
            shout();
            return true;
        }
        leaping = true;
        keepAliveTicks = LONGEST_LEAP + activeTicks + 20;
        SafeLanding.grant(caster);
        telegraphCircle(goal, landingRadius).charge((int) Math.min(LONGEST_LEAP, 4 + flight)).show();
        SkillModel.ring(look, caster.getLocation().add(0, 0.2, 0), new Vector(0, 1, 0), THEME, 0.5f, 2.2f, 8);
        line = new DashLine(look, caster.getWorld(), middle(caster).toVector(), goal.toVector().subtract(caster.getLocation().toVector()), THEME, 1f);
        trackVfx(line.display());
        SkillSound.play(caster, "guardian/leap", 1f, 1f);
        fly();
        return true;
    }

    private Location aimedPlace() {
        Location eye = caster.getEyeLocation();
        RayTraceResult hit = eye.getWorld().rayTraceBlocks(eye, eye.getDirection(), leapRange, FluidCollisionMode.NEVER, true);
        Location at = hit == null ? eye.clone().add(eye.getDirection().multiply(leapRange))
                : hit.getHitPosition().toLocation(eye.getWorld()).subtract(eye.getDirection().multiply(0.6));
        return floor(at);
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (leaping) fly();
        else if (landedAt >= 0) sound(currentTicks - landedAt);
    }

    private void sound(int age) {
        int ring = age / RING_PAUSE;
        if (age <= 0 || age % RING_PAUSE != 0 || ring >= RING_HEIGHTS.length) return;
        SkillModel.ring(look, caster.getLocation().add(0, RING_HEIGHTS[ring], 0), new Vector(0, 1, 0), THEME, 0.6f, (float) range * RING_SIZES[ring], 9);
    }

    private void fly() {
        if (ally != null) {
            if (!ally.isValid() || ally.isDead() || ally.getWorld() != caster.getWorld()) ally = null;
            else goal = ally.getLocation();
        }
        Vector way = goal.toVector().subtract(caster.getLocation().toVector());
        double distance = way.length();
        Vector here = caster.getLocation().toVector();
        boolean stuck = currentTicks > 6 && before != null && here.distanceSquared(before) < 0.01;
        before = here;
        if (distance < 1.2 + pace * 0.5 || currentTicks >= LONGEST_LEAP || stuck || wantsDown()) {
            land();
            return;
        }
        line.draw(middle(caster).toVector());
        pace = Math.min(MOST_SPEED, pace * SPEED_GAIN);
        // Up in the first half, and down hard at the end.
        double done = Math.clamp(1 - distance / flight, 0, 1);
        double lift = (0.5 - done) * Math.min(0.9, flight * 0.07);
        caster.setVelocity(way.multiply(1 / distance).multiply(Math.min(pace, distance)).add(new Vector(0, lift, 0)));
    }

    /** Jump counts once it was let go, as many jump into the leap. */
    private boolean wantsDown() {
        if (!(caster instanceof Player player)) return false;
        boolean jump = player.getCurrentInput().isJump();
        if (!jump) jumpFree = true;
        return jump && jumpFree && currentTicks >= EARLIEST_JUMP;
    }

    private void land() {
        leaping = false;
        line.fade(6);
        boolean high = !caster.isOnGround() && !hasGround(caster.getLocation());
        caster.setVelocity(caster.getVelocity().multiply(0.15).setY(high ? -0.9 : -0.3));
        shout();
    }

    private void throwBack() {
        for (LivingEntity enemy : enemies(caster.getLocation(), landingRadius, 3)) {
            if (isAboutToStrike(enemy)) openings().throwOff(caster, enemy);
            if (BossControl.apply(caster, enemy, 30)) continue;
            Vector out = enemy.getLocation().toVector().subtract(caster.getLocation().toVector()).setY(0);
            if (out.lengthSquared() < 0.01) out = ahead();
            Spellbook.push(caster, enemy, out.normalize().multiply(enemy instanceof Player ? landingPush * 0.7 : landingPush).setY(0.3));
            SkillModel.scatter(look, middle(enemy), out, THEME, "shard", 3, 1.3, 0.7, 0.35f, 8);
        }
    }

    private static boolean isAboutToStrike(LivingEntity enemy) {
        for (SpellbookSpell spell : enemy.getActiveSpells()) {
            if (spell instanceof SpellbookBaseSpell cast && cast.isCasting()) return true;
        }
        return false;
    }

    private void shout() {
        landedAt = currentTicks;
        throwBack();
        keepAliveTicks = currentTicks + activeTicks;
        Location center = caster.getLocation();
        caster.swingMainHand();
        telegraphCircle(center, range).aura().strike(14).show();
        SkillModel.ring(look, center.clone().add(0, RING_HEIGHTS[0], 0), new Vector(0, 1, 0), THEME, 1f, (float) range * RING_SIZES[0], 10);
        SkillSound.play(caster, "guardian/shout", 1.3f, 1f);
        int count = 0;
        for (LivingEntity entity : center.getNearbyLivingEntities(range)) {
            if (isAlly(entity)) {
                guard(entity);
                if (entity != caster) tell("guardian/raise", ++count);
            } else if (entity instanceof Mob mob && Spellbook.canAttack(caster, mob) && caster.hasLineOfSight(mob)
                    && !BossControl.apply(caster, mob, 10)) {
                mob.setTarget(caster);
            }
        }
        triggerTraits(guarded.keySet());
    }

    private void guard(LivingEntity entity) {
        Location start = place(entity);
        SkillProp plate = LooseProp.show(look.shared(), "resolve_plate", start, size(entity, 1), keepAliveTicks - currentTicks + 5, prop -> {
            if (guarded.get(entity) != prop || over || !LooseProp.carries(entity, start)) return false;
            prop.move(place(entity));
            prop.turn(around());
            return true;
        });
        guarded.put(entity, plate);
        double guard = Math.min(entity.getMaxHealth() * maximumHealthFraction, byHealth(basePrevented + Spellbook.toughness(caster) * resistanceCoefficient));
        left.put(entity, guard);
        whole.put(entity, guard);
        give(entity, "Stability", steadyTicks, steadyStacks);
        SkillSound.play(entity, "guardian/raise", 0.5f, 1.3f);
    }

    private Vector around() {
        double angle = currentTicks * 0.11;
        return new Vector(Math.cos(angle), 0, Math.sin(angle));
    }

    /** A small shield that circles the guarded one. */
    private Location place(LivingEntity entity) {
        return entity.getLocation().add(0, entity.getHeight() * 0.5, 0).add(around().multiply(0.45 + entity.getWidth() * 0.6));
    }

    /** It gets smaller the less it can still take. */
    private static double size(LivingEntity entity, double left) {
        return (0.45 + 0.3 * Math.clamp(left, 0, 1)) * Math.max(1, entity.getWidth() / 0.9);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onIncomingHit(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof LivingEntity entity) || event.getDamage() <= 0) return;
        SkillProp plate = guarded.get(entity);
        if (plate == null) return;
        double guard = left.get(entity);
        double strength = HealingContext.shieldStrength(event, playerCombatMultiplier);
        double prevented = HealingContext.absorb(event, guard * strength, preventedShare) / strength;
        SkillSound.play(entity, "guardian/block", 1f, 1.2f);
        SkillModel.ring(look.shared(), place(entity), around(), THEME, 0.3f, 1.3f, 6);
        if (guard - prevented > 0.01) {
            left.put(entity, guard - prevented);
            plate.resize(size(entity, (guard - prevented) / Math.max(1, whole.get(entity))));
            plate.play("hit", 5, "idle");
            return;
        }
        guarded.remove(entity);
        left.remove(entity);
        plate.end();
        SkillModel.scatter(look.shared(), middle(entity), null, THEME, "shard", 10, 1.8, 1, 0.5f, 9);
        // Whoever gave the guard knows that it was needed.
        if (entity != caster) SkillSound.playTo(caster, "guardian/block", 0.5f, 1.5f);
        ShieldStuds.light(caster, 1);
    }

    @Override
    protected void cleanup() {
        over = true;
        SpellListeners.unregister(this);
        super.cleanup();
    }
}
