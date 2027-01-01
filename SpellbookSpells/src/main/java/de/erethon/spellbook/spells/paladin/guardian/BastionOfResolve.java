package de.erethon.spellbook.spells.paladin.guardian;

import de.erethon.spellbook.AllySupport;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.combat.HealingContext;
import de.erethon.spellbook.combat.SkillField;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.traits.DisciplineTrait;
import de.erethon.spellbook.traits.paladin.guardian.WanderingBastion;
import de.erethon.spellbook.spells.Recastable;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import de.erethon.spellbook.utils.SpellListeners;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Projectile;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;

import java.util.List;

/**
 * A dome that takes the hits of everyone inside and stops enemy projectiles. Pressing the key again or sneaking bursts
 * it: the more it took, the harder.
 */
@Controls(Control.KNOCKBACK)
@AllySupport
public class BastionOfResolve extends GuardianBaseSpell implements Listener, Recastable {

    /** The second press counts from here on, so that a double press does not waste the skill. */
    private static final int EARLIEST = 10;
    private final WanderingBastion wandering = DisciplineTrait.find(caster, WanderingBastion.class);
    private final double radius = wandering == null ? data.getDouble("range", 4) : wandering.radius();
    private final double baseAbsorb = data.getDouble("baseAbsorb", 18);
    private final double resistanceCoefficient = data.getDouble("resistanceCoefficient", 0.5);
    private Location center;
    private double remainingAbsorb;
    private double absorbed;
    private boolean collapsed;
    private Telegraph sanctuary;
    private final double absorbedShare = data.getDouble("absorbedShare", 0.35);
    private final double projectileCharge = data.getDouble("projectileCharge", 6);
    private final double playerCombatMultiplier = data.getDouble("playerCombatMultiplier", 1);
    private ItemDisplay dome;
    private double capacity;
    private float flash;
    private SkillField light;

    public BastionOfResolve(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = duration * 20;
    }

    @Override
    protected boolean onPrecast() {
        return super.onPrecast() && hasEnergy(caster, data);
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        center = caster.getLocation().clone();
        double resistance = Spellbook.toughness(caster);
        remainingAbsorb = Math.min(caster.getMaxHealth() * data.getDouble("maximumHealthFraction", 0.7),
                Spellbook.byHealth(caster, baseAbsorb + resistance * resistanceCoefficient));
        sanctuary = telegraphCircle(center, radius).lasting(keepAliveTicks).timer();
        if (wandering != null) {
            remainingAbsorb *= wandering.absorb();
            sanctuary.follow(caster);
        }
        sanctuary.show();
        capacity = remainingAbsorb;
        light = carriesLight(radius, () -> center);
        dome = trackVfx(SkillModel.spawn(look, center, THEME, "dome", new Vector3f(0.5f), new Quaternionf()));
        SkillVfx.hideWithin(dome, radius);
        SkillSound.play(center, "guardian/bastion", 1.2f, 1f);
        SpellListeners.register(this);
        return true;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    private void protect(EntityDamageEvent event) {
        if (!collapsed && center != null) walk();
        if (collapsed || center == null || !(event.getEntity() instanceof LivingEntity ally)
                || Spellbook.canAttack(caster, ally) || ally.getWorld() != center.getWorld()
                || ally.getLocation().distanceSquared(center) > radius * radius
                || event.getDamage() <= 0 || remainingAbsorb <= 0) return;
        double strength = HealingContext.shieldStrength(event, playerCombatMultiplier);
        double blocked = HealingContext.absorb(event, remainingAbsorb * strength);
        remainingAbsorb -= blocked / strength;
        absorbed += blocked;
        struck(ally.getEyeLocation());
        if (remainingAbsorb <= 0.01) collapse();
    }

    private void struck(Location at) {
        flash = 1;
        Vector out = at.toVector().subtract(center.toVector());
        if (out.lengthSquared() < 0.01) out = new Vector(0, 1, 0);
        Location edge = center.clone().add(out.clone().normalize().multiply(radius));
        SkillModel.ring(look, edge, out, THEME, 0.3f, 2.2f, 7);
        SkillSound.play(at, "guardian/block", 0.8f, 0.9f);
    }

    private void stopProjectiles() {
        for (Projectile shot : center.getNearbyEntitiesByType(Projectile.class, radius + 1.5)) {
            if (!(shot.getShooter() instanceof LivingEntity shooter) || !Spellbook.canAttack(caster, shooter)
                    || shot.isOnGround()) continue;
            struck(shot.getLocation());
            shot.remove();
            absorbed += Spellbook.byHealth(caster, projectileCharge);
        }
    }

    @Override
    public boolean recast() {
        if (collapsed || center == null) return false;
        if (currentTicks >= EARLIEST) collapse();
        return true;
    }

    @Override
    public Recast recastState() {
        if (collapsed || center == null) return Recast.OVER;
        return currentTicks >= EARLIEST ? Recast.READY : Recast.SOON;
    }

    private void showDome() {
        if (dome == null || !dome.isValid()) return;
        flash = Math.max(0, flash - 0.12f);
        float grown = Math.min(1, (currentTicks + 1) / 6f);
        // It bulges when it takes a hit and gets lower the less it can still take.
        float strength = (float) Math.max(0.35, remainingAbsorb / capacity);
        float size = (float) radius * 2 * grown + 0.35f * flash;
        SkillVfx.move(dome, center);
        SkillModel.pose(dome, new Vector3f(), new Vector3f(size, size * (0.55f + 0.45f * strength), size),
                new Quaternionf().rotateY(currentTicks * 0.02f), 1);
    }

    private void walk() {
        if (wandering != null && caster.isValid()) center = caster.getLocation();
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (collapsed) return;
        walk();
        showDome();
        stopProjectiles();
        if (currentTicks >= 20 && caster instanceof Player player && player.isSneaking()
                && player.getWorld() == center.getWorld()
                && player.getLocation().distanceSquared(center) <= radius * radius) collapse();
    }

    private void collapse() {
        if (collapsed || center == null) return;
        collapsed = true;
        light.close();
        SpellListeners.unregister(this);
        if (sanctuary != null) sanctuary.close();
        telegraphCircle(center, radius).volume(TelegraphVolume.WAVE).strike(14).show();
        if (dome != null) dome.remove();
        SkillModel.pop(look, center.clone().add(0, 0.8, 0), THEME, "shell", (float) radius * 1.6f, (float) radius * 2.3f, 7);
        SkillModel.ring(look, center.clone().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, (float) radius, (float) radius * 2.6f, 10);
        SkillModel.scatter(look, center.clone().add(0, 1, 0), null, THEME, "shard", 22, radius, 1, 0.9f, 12);
        SkillSound.play(center, "guardian/collapse", 1.4f, 1f);
        endSpell();
        for (LivingEntity target : center.getWorld().getNearbyLivingEntities(center, radius, 2.5, radius)) {
            if (!Spellbook.canAttack(caster, target)
                    || target.getLocation().distanceSquared(center) > radius * radius
                    || !caster.hasLineOfSight(target)) continue;
            double damage = Math.min(burstLimit(target, 0.3),
                    Spellbook.getVariedAttributeBasedDamage(data, caster, target, false,
                            Attribute.ADVANTAGE_MAGICAL, "collapseDamage") + absorbed * absorbedShare);
            double before = target.getHealth() + target.getAbsorptionAmount();
            CombatSourceContext.runSpell(this, () -> target.damage(damage, caster, PDamageType.MAGIC));
            if (target.getHealth() + target.getAbsorptionAmount() < before) {
                if (!BossControl.apply(caster, target, 40)) {
                    Vector out = target.getLocation().toVector().subtract(center.toVector()).setY(0);
                    if (out.lengthSquared() > 0.01) Spellbook.push(caster, target, out.normalize().multiply(0.6).setY(0.3));
                }
            }
        }
    }

    @Override
    protected void onTickFinish() {
        if (!collapsed) collapse();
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
