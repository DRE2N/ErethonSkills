package de.erethon.spellbook.spells.paladin.hierophant;

import de.erethon.spellbook.AllySupport;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.combat.HealingContext;
import de.erethon.spellbook.spells.Recastable;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import de.erethon.spellbook.utils.SpellListeners;
import net.kyori.adventure.text.Component;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.Set;

/**
 * Heals and raises a dome that takes damage for everyone inside. What it took goes back to the enemies when it bursts.
 * Kindled it walks with an ally and takes more. Pressing the key again bursts it early.
 */
@AllySupport
public class CelestialBarrier extends HierophantBaseSpell implements Listener, Recastable {

    /** The second press counts from here on, so that a double press does not waste the skill. */
    private static final int EARLIEST = 10;
    private final double range = data.getDouble("range", 14);
    private final double radius = data.getDouble("radius", 4.5);
    private final double explosionRadius = data.getDouble("explosionRadius", 5.5);
    private final double reflected = data.getDouble("reflectDamageMultiplier", 0.7);
    private final double kindledReflected = data.getDouble("bonusReflectDamageMultiplier", 1.0);
    private final double magicalShare = data.getDouble("magicalShare", 0.2);
    private final double baseHealing = data.getDouble("baseHealing", 14);
    private final double healingPowerCoefficient = data.getDouble("healingPowerCoefficient", 0.3);
    private final double baseAbsorb = data.getDouble("baseAbsorb", 24);
    private final double resistanceCoefficient = data.getDouble("resistanceCoefficient", 0.2);
    private final double empoweredAbsorb = data.getDouble("empoweredAbsorb", 14);
    private final double playerCombatMultiplier = data.getDouble("playerCombatMultiplier", 0.65);
    private Location center;
    private LivingEntity bearer;
    private ItemDisplay dome;
    private Telegraph ground;
    private double capacity;
    private double remaining;
    private double taken;
    private float flash;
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

        capacity = absorbs(kindled);
        remaining = capacity;
        heal(caster);
        if (ally != null) heal(ally);

        ground = telegraphCircle(center, radius).aura().lasting(keepAliveTicks).timer().show();
        dome = trackVfx(SkillModel.spawn(look, center, THEME, "dome", new Vector3f(0.5f), new Quaternionf()));
        SkillVfx.hideWithin(dome, radius);
        caster.swingMainHand();
        SkillModel.ring(look, center.clone().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, 0.8f, (float) radius * 2.3f, 10);
        SkillSound.play(center, "hierophant/barrier", 1.2f, kindled ? 0.9f : 1f);
        return true;
    }

    /** Grows with all of the caster's health, also with what comes from their gear. */
    private double absorbs(boolean kindled) {
        double health = caster.getMaxHealth();
        return Math.min(health * (kindled ? 0.55 : 0.4), Spellbook.byHealth(health,
                baseAbsorb + Spellbook.toughness(caster) * resistanceCoefficient + (kindled ? empoweredAbsorb : 0)));
    }

    @Override
    protected void addSpellPlaceholders() {
        double absorb = absorbs(false);
        spellAddedPlaceholders.add(Component.text(absorb, VALUE_COLOR));
        placeholderNames.add("absorb");
        spellAddedPlaceholders.add(Component.text(absorbs(true) - absorb, VALUE_COLOR));
        placeholderNames.add("empoweredAbsorb");
    }

    private Location place() {
        Location eye = caster.getEyeLocation();
        RayTraceResult block = eye.getWorld().rayTraceBlocks(eye, eye.getDirection(), range, FluidCollisionMode.NEVER, true);
        return block == null ? caster.getLocation() : level(block.getHitPosition().toLocation(eye.getWorld()).add(0, 0.1, 0));
    }

    private void heal(LivingEntity target) {
        double healing = Math.min(target.getMaxHealth() * 0.25, Spellbook.byHealth(caster, baseHealing + healingPowerCoefficient
                * Math.clamp(caster.getAttribute(Attribute.STAT_HEALINGPOWER).getValue(), 0, 100)));
        CombatSourceContext.heal(this, target, HealingContext.isPlayerCombat(caster, target) ? healing * playerCombatMultiplier : healing);
        showHeal(target);
        SkillSound.play(target, "hierophant/heal", 0.7f, 1f);
    }

    @Override
    public boolean recast() {
        if (over || center == null) return false;
        if (currentTicks >= EARLIEST) burst();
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
        if (over || center == null) return;
        if (bearer != null && bearer.isValid() && !bearer.isDead() && bearer.getWorld() == center.getWorld()) {
            center = bearer.getLocation();
            center.setRotation(0, 0);
            ground.move(center);
            SkillVfx.move(dome, center);
        }
        flash = Math.max(0, flash - 0.12f);
        float grown = Math.min(1, (currentTicks + 1) / 6f);
        float strength = (float) Math.max(0.35, remaining / capacity);
        float size = (float) radius * 2 * grown + 0.35f * flash;
        SkillModel.pose(dome, new Vector3f(), new Vector3f(size, size * (0.55f + 0.4f * strength), size),
                new Quaternionf().rotateY(currentTicks * 0.02f), 1);
        if (currentTicks >= keepAliveTicks - 1) burst();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    private void onDamage(EntityDamageEvent event) {
        if (over || center == null || !(event.getEntity() instanceof LivingEntity damaged) || !isAlly(damaged)
                || damaged.getWorld() != center.getWorld() || damaged.getLocation().distanceSquared(center) > radius * radius
                || remaining <= 0 || event.getDamage() <= 0) return;
        double strength = HealingContext.shieldStrength(event, playerCombatMultiplier);
        double prevented = HealingContext.absorb(event, remaining * strength);
        remaining -= prevented / strength;
        taken += prevented;
        flash = 1;
        SkillModel.scatter(look, middle(damaged), null, THEME, "shard", 6, 1.5, 1, 0.4f, 8);
        SkillSound.play(damaged, "hierophant/shielded", 0.9f, 1f);
        // Not here: the burst deals damage itself.
        if (remaining <= 0.01) keepAliveTicks = Math.min(keepAliveTicks, currentTicks + 2);
    }

    private void burst() {
        if (over) return;
        over = true;
        endSpell();
        dome.remove();
        float size = (float) explosionRadius * 2;
        SkillModel.pop(look, center.clone().add(0, 0.8, 0), THEME, "shell", (float) radius * 1.6f, size, 7);
        SkillModel.ring(look, center.clone().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, (float) radius * 1.5f, size * 1.25f, 10);
        SkillModel.scatter(look, center.clone().add(0, 1, 0), null, THEME, "shard", 20, explosionRadius, 1, 0.8f, 12);
        telegraphCircle(center, explosionRadius).volume(TelegraphVolume.WAVE).strike(16).show();
        SkillSound.play(center, "hierophant/barrier_burst", 1.4f, 1f);
        double magical = Math.max(0, caster.getAttribute(Attribute.ADVANTAGE_MAGICAL).getValue());
        double whole = taken * (kindled ? kindledReflected : reflected) + magical * magicalShare;
        Set<LivingEntity> struck = new HashSet<>(enemies(center, explosionRadius, 4));
        for (LivingEntity enemy : struck) {
            double damage = Math.min(burstLimit(enemy, 0.45), whole);
            double back = enemy instanceof Player ? damage * playerCombatMultiplier : damage;
            if (back > 0) CombatSourceContext.runSpell(this, () -> enemy.damage(back, caster, PDamageType.MAGIC));
            showHit(enemy, new Vector(0, 1, 0), 1);
            if (kindled) burn(enemy);
        }
        if (!struck.isEmpty()) triggerTraits(struck);
    }

    @Override
    protected void cleanup() {
        if (ground != null) ground.close();
        SpellListeners.unregister(this);
        super.cleanup();
    }
}
