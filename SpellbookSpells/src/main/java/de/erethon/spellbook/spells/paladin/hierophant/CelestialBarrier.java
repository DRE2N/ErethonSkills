package de.erethon.spellbook.spells.paladin.hierophant;

import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.spells.vfx.SkillProp;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.AllySupport;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.combat.HealingContext;
import de.erethon.spellbook.spells.Recastable;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.utils.SpellListeners;
import net.kyori.adventure.text.Component;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.HashSet;
import java.util.Set;

/**
 * Heals and closes two wings around the group, which take the damage for everyone inside. Each hit lights a feather and
 * can be heard. What they took goes back to the enemies when they burst open. Pressing again does it early, and right
 * after a hit it is a perfect burst: more damage, and allies inside get Power, Fury and a readied weapon. Wings that
 * burst on their own are never perfect, and the ground warns of them. Kindled the wings walk with an ally and take more.
 */
@AllySupport
@Controls(Control.KNOCKBACK)
public class CelestialBarrier extends HierophantBaseSpell implements Listener, Recastable {

    /** The second press counts from here on, so that a double press does not waste the skill. */
    private static final int EARLIEST = 10;
    private final double range = data.getDouble("range", 14);
    private final double radius = data.getDouble("radius", 4.5);
    private final double explosionRadius = data.getDouble("explosionRadius", 5.5);
    private final double reflected = data.getDouble("reflectDamageMultiplier", 0.5);
    private final double kindledReflected = data.getDouble("bonusReflectDamageMultiplier", 0.7);
    private final double magicalShare = data.getDouble("magicalShare", 0.2);
    private final double baseHealing = data.getDouble("baseHealing", 14);
    private final double healingPowerCoefficient = data.getDouble("healingPowerCoefficient", 0.3);
    private final double baseAbsorb = data.getDouble("baseAbsorb", 50);
    private final double resistanceCoefficient = data.getDouble("resistanceCoefficient", 0.2);
    private final double empoweredAbsorb = data.getDouble("empoweredAbsorb", 25);
    private final double playerCombatMultiplier = data.getDouble("playerCombatMultiplier", 0.65);
    private static final int FEATHERS = 8;
    private static final double MODEL_RADIUS = 2.25;
    /** Time to answer the hit that broke it. */
    private static final int BROKEN_TICKS = 8;
    private final int perfectTicks = data.getInt("perfectTicks", 10);
    private final double perfectDamage = data.getDouble("perfectDamage", 1.6);
    private final double mostFromPlayers = data.getDouble("playerDamageLimit", 0.25);
    private final int courageTicks = data.getInt("courageTicks", 100);
    private final int powerStacks = data.getInt("powerStacks", 5);
    private final int furyStacks = data.getInt("furyStacks", 1);
    private final int steadyTicks = data.getInt("steadyTicks", 100);
    private final double push = data.getDouble("push", 0.5);
    private Location center;
    private LivingEntity bearer;
    private SkillProp wings;
    private int feathers;
    private int hitAt = -100;
    private int endWingsAt;
    private Telegraph ground;
    private Telegraph warning;
    private double capacity;
    private double remaining;
    private double taken;
    private boolean over;

    public CelestialBarrier(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = duration * 20;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        useKindled();
        SpellListeners.register(this);
        LivingEntity ally = aimedAlly(range, 12);
        if (kindled) bearer = ally == null ? caster : ally;
        center = bearer != null ? bearer.getLocation() : ally != null ? ally.getLocation() : place();
        center.setRotation(0, 0);

        double resistance = Spellbook.toughness(caster);
        capacity = Math.min(caster.getMaxHealth() * (kindled ? 0.55 : 0.4),
                byHealth(baseAbsorb + resistance * resistanceCoefficient + (kindled ? empoweredAbsorb : 0)));
        remaining = capacity;
        heal(caster);
        if (ally != null) heal(ally);
        for (LivingEntity inside : center.getNearbyLivingEntities(radius, 4, radius, this::isAlly)) {
            if (isInside(inside)) give(inside, "Stability", steadyTicks, 1);
        }

        ground = telegraphCircle(center, radius).aura().lasting(keepAliveTicks).timer().show();
        wings = model("celestial_wings", center, radius / MODEL_RADIUS);
        wings.turn(facing());
        for (int i = 1; i <= FEATHERS; i++) wings.hide("feather_" + i);
        caster.swingMainHand();
        SkillSound.play(center, "hierophant/barrier", 1.2f, kindled ? 0.9f : 1f);
        return true;
    }

    @Override
    protected boolean catchesFire() {
        return !over && center != null;
    }

    /** It takes more from now on, and goes with whoever is in it. */
    @Override
    protected void ignite() {
        super.ignite();
        double more = Math.max(0, Math.min(caster.getMaxHealth() * 0.55 - capacity, byHealth(empoweredAbsorb)));
        capacity += more;
        remaining += more;
        LivingEntity ally = aimedAlly(range, 12);
        bearer = ally != null && isInside(ally) ? ally : isInside(caster) ? caster : null;
        SkillModel.ring(look, center.clone().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, 0.8f, (float) radius * 2.3f, 10);
    }

    private boolean isInside(LivingEntity one) {
        return one.getWorld() == center.getWorld() && one.getLocation().distanceSquared(center) <= radius * radius;
    }

    private Location place() {
        Location eye = caster.getEyeLocation();
        RayTraceResult block = eye.getWorld().rayTraceBlocks(eye, eye.getDirection(), range, FluidCollisionMode.NEVER, true);
        return block == null ? caster.getLocation() : level(block.getHitPosition().toLocation(eye.getWorld()).add(0, 0.1, 0));
    }

    private void heal(LivingEntity target) {
        double healing = Math.min(target.getMaxHealth() * 0.25, byHealth(baseHealing + healingPowerCoefficient
                * Math.clamp(caster.getAttribute(Attribute.STAT_HEALINGPOWER).getValue(), 0, 100)));
        CombatSourceContext.heal(this, target, HealingContext.isPlayerCombat(caster, target) ? healing * playerCombatMultiplier : healing);
        showHeal(target);
        SkillSound.play(target, "hierophant/heal", 0.7f, 1f);
    }

    @Override
    public boolean recast() {
        if (over || center == null) return false;
        if (currentTicks >= EARLIEST) burst(true);
        return true;
    }

    @Override
    public Recast recastState() {
        if (over || center == null) return Recast.OVER;
        return currentTicks >= EARLIEST ? Recast.READY : Recast.SOON;
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (over && currentTicks == endWingsAt) wings.end();
        if (over || center == null) return;
        if (bearer != null && bearer.isValid() && !bearer.isDead() && bearer.getWorld() == center.getWorld()) {
            center = bearer.getLocation();
            center.setRotation(0, 0);
            ground.move(center);
            wings.move(center);
            if (warning != null) warning.move(center);
        }
        if (warning == null && currentTicks >= keepAliveTicks - 1 - BROKEN_TICKS) warn();
        if (currentTicks >= keepAliveTicks - 1) burst(false);
    }

    /** They are about to burst on their own. */
    private void warn() {
        warning = telegraphCircle(center, explosionRadius).charge(Math.max(1, keepAliveTicks - 1 - currentTicks)).show();
        SkillSound.play(center, "hierophant/gather", 1f, 1.3f);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    private void onDamage(EntityDamageEvent event) {
        if (over || center == null || !(event.getEntity() instanceof LivingEntity damaged) || !isAlly(damaged)
                || !isInside(damaged)
                || remaining <= 0 || event.getDamage() <= 0) return;
        double strength = HealingContext.shieldStrength(event, playerCombatMultiplier);
        double prevented = HealingContext.absorb(event, remaining * strength);
        remaining -= prevented / strength;
        taken += prevented;
        light();
        SkillModel.scatter(look, middle(damaged), null, THEME, "shard", 3, 1.2, 1, 0.35f, 8);
        SkillSound.play(damaged, "hierophant/shielded", 0.9f, 1f);
        // Not here: the burst deals damage itself.
        if (remaining <= 0.01) keepAliveTicks = Math.min(keepAliveTicks, currentTicks + BROKEN_TICKS);
    }

    /** From here on a burst is perfect for a moment. What burns or bleeds would keep that moment open all the time. */
    private void light() {
        boolean answerable = !CombatSourceContext.isOverTime();
        if (answerable) hitAt = currentTicks;
        int lit = (int) Math.ceil(taken / capacity * FEATHERS);
        while (feathers < Math.min(FEATHERS, lit)) wings.show("feather_" + ++feathers);
        wings.play("hit", 6, "idle");
        SkillSound.playTo(caster, "hierophant/shielded", 0.7f, 0.9f + 0.1f * feathers);
        if (answerable) SkillModel.ring(look, caster.getEyeLocation().add(caster.getLocation().getDirection().multiply(2)), caster.getLocation().getDirection(), THEME, 1f, 0.3f, perfectTicks);
    }

    /** Allies go on the attack with it. */
    private void encourage() {
        int count = 0;
        for (LivingEntity ally : center.getNearbyLivingEntities(radius, 4, radius, this::isAlly)) {
            give(ally, "Power", courageTicks, powerStacks);
            give(ally, "Fury", courageTicks, furyStacks);
            readyWeapon(ally);
            SkillModel.ring(look.shared(), ally.getLocation().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, 0.4f, 2f, 9);
            SkillSound.play(ally, "hierophant/kindle", 0.6f, 1.3f);
            if (ally != caster) tell("hierophant/heal", ++count);
        }
    }

    private void burst(boolean pressed) {
        if (over) return;
        over = true;
        keepAliveTicks = currentTicks + 14;
        ground.close();
        if (warning != null) warning.close();
        boolean perfect = pressed && currentTicks - hitAt <= perfectTicks;
        wings.play("burst", 10, "open");
        endWingsAt = currentTicks + 10;
        if (perfect) {
            encourage();
            SkillSound.play(center, "hierophant/impact", 1.1f, 1.2f);
            SkillSound.playTo(caster, "impact/strong", 0.9f, 1.1f);
        }
        SkillModel.ring(look, center.clone().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, (float) radius * 1.5f, (float) explosionRadius * 2.2f, 9);
        SkillModel.scatter(look, center.clone().add(0, 1, 0), null, THEME, "shard", 8, explosionRadius * 0.8, 1, 0.6f, 11);
        telegraphCircle(center, explosionRadius).strike(14).show();
        SkillSound.play(center, "hierophant/barrier_burst", 1.4f, 1f);
        double magical = Math.max(0, caster.getAttribute(Attribute.ADVANTAGE_MAGICAL).getValue());
        double returned = taken * (kindled ? kindledReflected : reflected) + magical * magicalShare;
        Set<LivingEntity> struck = new HashSet<>(enemies(center, explosionRadius, 4));
        for (LivingEntity enemy : struck) {
            double before = enemy.getHealth() + enemy.getAbsorptionAmount();
            // Against players a perfect burst is still held to the limit.
            double most = burstLimit(enemy, enemy instanceof Player ? mostFromPlayers : perfect ? 0.45 * perfectDamage : 0.45);
            double damage = Math.min(most, returned * (perfect ? perfectDamage : 1) * (enemy instanceof Player ? playerCombatMultiplier : 1));
            if (damage > 0) CombatSourceContext.runSpell(this, () -> enemy.damage(damage, caster, PDamageType.MAGIC));
            if (enemy.getHealth() + enemy.getAbsorptionAmount() >= before) continue;
            Vector out = enemy.getLocation().toVector().subtract(center.toVector()).setY(0);
            out = out.lengthSquared() < 0.01 ? facing() : out.normalize();
            if (!BossControl.apply(caster, enemy, perfect ? 35 : 20)) {
                double share = (perfect ? 1.4 : 1) * (enemy instanceof Player ? 0.7 : 1);
                Spellbook.push(caster, enemy, out.clone().multiply(push * share).setY(0.25));
            }
            showHit(enemy, out, 1, perfect ? Impact.HUGE : Impact.HEAVY);
            if (kindled) burn(enemy);
        }
        if (!struck.isEmpty()) triggerTraits(struck);
    }

    @Override
    protected void addSpellPlaceholders() {
        spellAddedPlaceholders.add(Component.text(Math.round(byHealth(empoweredAbsorb)), VALUE_COLOR));
        placeholderNames.add("kindledAbsorb");
    }

    @Override
    protected void cleanup() {
        if (ground != null) ground.close();
        if (warning != null) warning.close();
        SpellListeners.unregister(this);
        super.cleanup();
    }
}
