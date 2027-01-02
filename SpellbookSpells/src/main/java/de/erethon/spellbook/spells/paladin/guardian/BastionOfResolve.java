package de.erethon.spellbook.spells.paladin.guardian;

import java.util.Map;
import java.util.HashMap;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.AllySupport;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;

import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.api.SpellbookSpell;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.combat.HealingContext;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.combat.SkillField;
import de.erethon.spellbook.spells.Recastable;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillProp;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.traits.DisciplineTrait;
import de.erethon.spellbook.traits.paladin.guardian.WanderingBastion;
import de.erethon.spellbook.utils.SpellListeners;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.util.Vector;

import java.util.HashSet;
import java.util.Set;

/**
 * A ring of tower shields that takes the hits of everyone inside and stops enemy projectiles. Pressed again the shields
 * tip over and run to where the caster looks as a wall that carries enemies away: the more they took, the farther and
 * the harder. If nobody presses, or they can take no more, they glow up and then fall outwards.
 */
@Controls(Control.KNOCKBACK)
@AllySupport
public class BastionOfResolve extends GuardianBaseSpell implements Listener, Recastable {

    private enum State {STANDING, BREAKING, RUNNING, DONE}

    /** The second press counts from here on, so that a double press does not waste the skill. */
    private static final int EARLIEST = 10;
    private static final int CRACKS = 8;
    private static final int PLOUGH_PAUSE = 15;
    private static final double MODEL_RADIUS = 2, MODEL_WIDTH = 3;
    private static final double WALL_SPEED = 0.95;
    private static final int STEADY_INTERVAL = 5;
    private static final int STEADY_TICKS = 30;

    private final WanderingBastion wandering = DisciplineTrait.find(caster, WanderingBastion.class);
    private final double radius = wandering == null ? data.getDouble("range", 4) : wandering.radius();
    private final double baseAbsorb = data.getDouble("baseAbsorb", 18);
    private final double resistanceCoefficient = data.getDouble("resistanceCoefficient", 0.5);
    private final double projectileCharge = data.getDouble("projectileCharge", 6);
    private final double absorbedShare = data.getDouble("absorbedShare", 0.35);
    private final double playerCombatMultiplier = data.getDouble("playerCombatMultiplier", 1);
    private final double wallReach = data.getDouble("wallReach", 5);
    private final double wallReachCharged = data.getDouble("wallReachCharged", 7);
    private final int breakTicks = data.getInt("breakTicks", 7);
    private final int steadyPause = data.getInt("steadyPause", 40);
    private final Map<LivingEntity, Integer> steadyAt = new HashMap<>();
    private State state = State.STANDING;
    private int breaksAt;
    private Location center;
    private double capacity;
    private double remainingAbsorb;
    private double absorbed;
    private int cracks;
    private Vector before;
    private final Map<LivingEntity, Integer> ploughed = new HashMap<>();
    private Telegraph sanctuary;
    private SkillProp shields;
    private SkillField light;
    /* The wall */
    private SkillProp wall;
    private Location front;
    private Vector way;
    private double left;
    private final Set<LivingEntity> struck = new HashSet<>();
    private final Set<LivingEntity> carried = new HashSet<>();

    public BastionOfResolve(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = duration * 20;
    }

    /** Perfect and plain blocks of the caster inside their own bastion count for it. */
    static void charge(LivingEntity caster, double amount) {
        for (SpellbookSpell spell : caster.getActiveSpells()) {
            if (spell instanceof BastionOfResolve bastion && bastion.state == State.STANDING && bastion.center != null
                    && bastion.isInside(caster)) bastion.absorbed += amount;
        }
    }

    @Override
    protected boolean onPrecast() {
        return super.onPrecast() && hasEnergy(caster, data);
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        center = caster.getLocation().clone();
        center.setRotation(0, 0);
        remainingAbsorb = Math.min(caster.getMaxHealth() * data.getDouble("maximumHealthFraction", 0.7),
                byHealth(baseAbsorb + Spellbook.toughness(caster) * resistanceCoefficient));
        sanctuary = telegraphCircle(center, radius).lasting(keepAliveTicks).timer();
        if (wandering != null) {
            remainingAbsorb *= wandering.absorb();
            sanctuary.follow(caster);
        }
        sanctuary.show();
        capacity = remainingAbsorb;
        light = carriesLight(radius, () -> center);
        shields = model("bastion_shields", center, radius / MODEL_RADIUS);
        shields.turn(ahead());
        for (int i = 1; i <= CRACKS; i++) shields.hide("cracks_" + i);
        caster.swingMainHand();
        SkillSound.play(center, "guardian/bastion", 1.2f, 1f);
        SpellListeners.register(this);
        pushOut();
        return true;
    }

    /** The shields break out of the ground, so nobody stays in their way. */
    private void pushOut() {

        for (LivingEntity enemy : enemies(center, radius, 2.5)) {
            Vector out = enemy.getLocation().toVector().subtract(center.toVector()).setY(0);
            if (out.lengthSquared() < 0.01 || BossControl.apply(caster, enemy, 10)) continue;
            Spellbook.push(caster, enemy, out.normalize().multiply(enemy instanceof Player ? 0.3 : 0.5).setY(0.15));
        }
    }

    private boolean isInside(LivingEntity one) {
        return one.getWorld() == center.getWorld() && one.getLocation().distanceSquared(center) <= radius * radius;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    private void protect(EntityDamageEvent event) {
        if (state != State.STANDING || center == null) return;
        walk();
        if (!(event.getEntity() instanceof LivingEntity ally) || Spellbook.canAttack(caster, ally) || !isInside(ally)
                || event.getDamage() <= 0 || remainingAbsorb <= 0) return;
        double strength = HealingContext.shieldStrength(event, playerCombatMultiplier);
        double blocked = HealingContext.absorb(event, remainingAbsorb * strength);
        remainingAbsorb -= blocked / strength;
        absorbed += blocked;
        struck(ally.getEyeLocation());
        if (remainingAbsorb <= 0.01) breakUp();
    }

    private void struck(Location at) {
        Vector out = at.toVector().subtract(center.toVector());
        if (out.lengthSquared() < 0.01) out = new Vector(0, 1, 0);
        Location edge = center.clone().add(out.clone().normalize().multiply(radius)).add(0, 0.8, 0);
        SkillModel.ring(look.shared(), edge, out, THEME, 0.3f, 1.6f, 7);
        SkillSound.play(at, "guardian/block", 0.8f, 0.9f);
        shields.play("hit", 6, "idle");
        // One shield after the other breaks.
        int worn = (int) Math.ceil((1 - remainingAbsorb / capacity) * CRACKS);
        while (cracks < Math.min(CRACKS, worn)) shields.show("cracks_" + ++cracks);
        if (caster instanceof Player) SkillSound.playTo(caster, "guardian/purify", 0.3f, 0.8f + (float) Math.min(1, absorbed / capacity));
    }

    private void stopProjectiles() {
        for (Projectile shot : center.getNearbyEntitiesByType(Projectile.class, radius + 1.5)) {
            if (!(shot.getShooter() instanceof LivingEntity shooter) || !Spellbook.canAttack(caster, shooter)
                    || shot.isOnGround()) continue;
            struck(shot.getLocation());
            shot.remove();
            absorbed += byHealth(projectileCharge);
        }
    }

    @Override
    public boolean recast() {
        if (state == State.DONE || center == null) return false;
        if (state == State.STANDING && currentTicks >= EARLIEST) run();
        return true;
    }

    @Override
    public Recast recastState() {
        if (state != State.STANDING || center == null) return Recast.OVER;
        return currentTicks >= EARLIEST ? Recast.READY : Recast.SOON;
    }

    private void walk() {
        if (wandering == null || !caster.isValid() || caster.getWorld() != center.getWorld()) return;
        center = caster.getLocation();
        center.setRotation(0, 0);
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (center == null) return;
        if (state == State.RUNNING) {
            advance();
        } else if (state == State.BREAKING) {
            if (currentTicks >= breaksAt) burst();
        } else if (state == State.STANDING) {
            walk();
            if (currentTicks % STEADY_INTERVAL == 0) steady();
            if (wandering != null) {
                shields.move(center);
                plough();
            }
            stopProjectiles();
            if (currentTicks >= keepAliveTicks - breakTicks - 1) breakUp();
        }
    }

    /** Whoever stands inside stands firm. Once that was used up, it takes a while to come back. */
    private void steady() {
        for (LivingEntity ally : center.getNearbyLivingEntities(radius, 3, radius, this::isAlly)) {
            if (!isInside(ally)) continue;
            if (has(ally, "Stability")) steadyAt.put(ally, currentTicks);
            else if (currentTicks - steadyAt.getOrDefault(ally, -steadyPause) < steadyPause) continue;
            give(ally, "Stability", STEADY_TICKS, 1);
        }
    }

    /** Whoever the caster walks into is pushed aside by the shields, again after a moment. */
    private void plough() {
        Vector step = center.toVector().subtract(before == null ? center.toVector() : before).setY(0);
        before = center.toVector();
        if (step.lengthSquared() < 0.01) return;
        step.normalize();
        for (LivingEntity enemy : enemies(center, radius + 0.4, 2.5)) {
            Vector out = enemy.getLocation().toVector().subtract(center.toVector()).setY(0);
            double distance = out.length();
            if (distance < radius * 0.5 || out.multiply(1 / distance).dot(step) < 0.3 || currentTicks - ploughed.getOrDefault(enemy, -100) < PLOUGH_PAUSE) continue;
            ploughed.put(enemy, currentTicks);
            if (BossControl.apply(caster, enemy, 5)) continue;
            Spellbook.push(caster, enemy, out.add(step).normalize().multiply(wandering.push() * (enemy instanceof Player ? 0.6 : 1)).setY(0.18));
            struck(enemy.getLocation());
        }
    }

    /* End */

    private double charged() {
        return Math.clamp(absorbed / capacity, 0, 1);
    }

    private void close() {
        light.close();
        SpellListeners.unregister(this);
        sanctuary.close();
    }

    /** The shields fold together in front of the caster and run. */
    private void run() {
        state = State.RUNNING;
        close();
        shields.remove();
        way = ahead();
        front = center.clone().add(way.clone().multiply(0.8));
        left = radius + wallReach + wallReachCharged * charged();
        keepAliveTicks = currentTicks + (int) (left / WALL_SPEED) + 20;
        wall = model("bastion_wall", front, radius * 1.6 / MODEL_WIDTH);
        wall.turn(way);
        wall.pose("run");
        caster.swingMainHand();
        telegraphLane(center, way, left, radius * 1.6).strike(12).show();

        SkillSound.play(center, "guardian/collapse", 1.2f, 1.1f);
        SkillSound.play(caster, "guardian/shout", 0.6f, 1.3f);
        // Whoever stands between the shields is taken along from the start.
        for (LivingEntity enemy : enemies(center, radius, 2.5)) {
            if (enemy.getLocation().toVector().subtract(center.toVector()).dot(way) > -0.5) strike(enemy);
        }
        advance();
    }

    private void advance() {
        if (left <= 0) {
            fall();
            return;
        }
        Location next = front.clone().add(way.clone().multiply(Math.min(WALL_SPEED, left)));
        left -= WALL_SPEED;
        Location ground = floor(next.clone().add(0, 1, 0));
        if (!next.clone().add(0, 1.3, 0).getBlock().isPassable() || !hasGround(next.clone().add(0, 1.1, 0))) {
            fall();
            return;
        }
        next.setY(ground.getY());
        front = next;
        wall.move(front);
        if (currentTicks % 3 == 0) SkillModel.scatter(look, front.clone().add(0, 0.2, 0), way.clone().multiply(-1), THEME, "shard", 1, 1, 0.9, 0.35f, 8);
        double half = radius * 0.8;
        for (LivingEntity enemy : enemies(front, half + 1, 2.8)) {
            Vector toward = enemy.getLocation().toVector().subtract(front.toVector()).setY(0);
            double along = toward.dot(way);
            if (along < -1.2 || along > 1.5 || toward.subtract(way.clone().multiply(along)).length() > half + enemy.getWidth() / 2) continue;
            if (struck.contains(enemy)) continue;
            strike(enemy);
        }
        carried.removeIf(enemy -> {
            if (!enemy.isValid() || enemy.isDead() || enemy.getWorld() != front.getWorld()) return true;
            if (!enemy.getLocation().add(0, 0.9, 0).add(way.clone().multiply(enemy.getWidth() / 2 + 0.5)).getBlock().isPassable()) {
                openings().throwOff(caster, enemy);
                return true;
            }
            // Behind the wall nobody is pushed any more, and whoever stands before it keeps its pace.
            double ahead = enemy.getLocation().toVector().subtract(front.toVector()).dot(way);
            if (ahead > 2.5) return false;
            return !Spellbook.push(caster, enemy, way.clone().multiply(enemy instanceof Player ? 0.7 : WALL_SPEED).setY(0.07));
        });
    }

    private void fall() {
        state = State.DONE;
        wall.end();
        SkillModel.ring(look, front.clone().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, 1f, (float) radius * 1.7f, 8);
        SkillModel.scatter(look, front.clone().add(0, 1, 0), way, THEME, "shard", 5, 2, 0.9, 0.5f, 10);
        SkillSound.play(front, "guardian/bash", 1.2f, 0.7f);
        for (LivingEntity enemy : carried) {
            if (enemy.isValid()) Spellbook.push(caster, enemy, way.clone().multiply(0.45 + 0.35 * charged()).setY(0.28));
        }
        if (!struck.isEmpty()) triggerTraits(struck);
        endSpell();
    }

    private void strike(LivingEntity enemy) {
        struck.add(enemy);
        if (!damage(enemy)) return;
        impact(enemy, way, Impact.HEAVY);
        if (!BossControl.apply(caster, enemy, 40)) carried.add(enemy);
    }

    private boolean damage(LivingEntity enemy) {
        double damage = Math.min(burstLimit(enemy, 0.3),
                Spellbook.getVariedAttributeBasedDamage(data, caster, enemy, false, Attribute.ADVANTAGE_MAGICAL, "collapseDamage")
                        + Math.min(absorbed, capacity) * absorbedShare);
        double before = enemy.getHealth() + enemy.getAbsorptionAmount();
        CombatSourceContext.runSpell(this, () -> enemy.damage(damage, caster, PDamageType.MAGIC));
        return enemy.getHealth() + enemy.getAbsorptionAmount() < before;
    }

    /** Nobody sent them anywhere, or they can take no more. Enemies see it before the shields fall. */
    private void breakUp() {
        if (state != State.STANDING || center == null) return;
        state = State.BREAKING;
        breaksAt = currentTicks + breakTicks;
        keepAliveTicks = breaksAt + 10;
        close();
        while (cracks < CRACKS) shields.show("cracks_" + ++cracks);
        shields.play("hit", 6, "idle");
        telegraphCircle(center, radius + 0.5).charge(breakTicks).show();
        SkillModel.ring(look, center.clone().add(0, 1.2, 0), new Vector(0, 1, 0), THEME, (float) radius * 2.3f, (float) radius * 1.8f, breakTicks);
        SkillSound.play(center, "guardian/turn", 1.2f, 0.7f);
    }

    /** They fall outwards. */
    private void burst() {
        if (state != State.STANDING && state != State.BREAKING || center == null) return;
        if (state == State.STANDING) close();
        state = State.DONE;
        shields.end();
        telegraphCircle(center, radius).strike(12).show();
        SkillModel.ring(look, center.clone().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, (float) radius, (float) radius * 2.1f, 9);
        SkillModel.scatter(look, center.clone().add(0, 1, 0), null, THEME, "shard", 6, radius * 0.8, 1, 0.6f, 11);
        SkillSound.play(center, "guardian/collapse", 1.4f, 1f);
        for (LivingEntity enemy : enemies(center, radius + 0.5, 2.5)) {
            if (!caster.hasLineOfSight(enemy) || !damage(enemy)) continue;
            Vector out = enemy.getLocation().toVector().subtract(center.toVector()).setY(0);
            if (!BossControl.apply(caster, enemy, 40) && out.lengthSquared() > 0.01) {
                Spellbook.push(caster, enemy, out.normalize().multiply(0.6).setY(0.3));
            }
            impact(enemy, out, Impact.HEAVY);
        }
        endSpell();
    }

    @Override
    protected void onTickFinish() {
        burst();
        super.onTickFinish();
    }

    @Override
    protected void cleanup() {
        if (light != null) light.close();
        SpellListeners.unregister(this);
        if (sanctuary != null) sanctuary.close();
        super.cleanup();
    }
}
