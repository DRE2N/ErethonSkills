package de.erethon.spellbook.spells.warrior.swordstorm;

import de.erethon.papyrus.PDamageType;
import de.erethon.papyrus.combat.CombatSource;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.combat.HealingContext;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.traits.DisciplineTrait;
import de.erethon.spellbook.traits.warrior.swordstorm.SharedRush;
import de.erethon.spellbook.utils.SpellListeners;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.util.Vector;

/** A rush that heals at once and with every sword hit. Each hit also cuts everyone around its target. */
public class AdrenalineRush extends SwordstormBaseSpell implements Listener {

    private final int activeTicks = data.getInt("activeTicks", 100);
    private final double castHealBase = data.getDouble("castHealBase", 12);
    private final double hitHealBase = data.getDouble("hitHealBase", 2);
    private final double playerCombatMultiplier = data.getDouble("playerCombatMultiplier", 0.6);
    private final double playerDamageMultiplier = data.getDouble("playerDamageMultiplier", 1.2);
    private final double entityDamageMultiplier = data.getDouble("entityDamageMultiplier", 1.4);
    private final double waveRadius = data.getDouble("waveRadius", 3.5);
    private final double waveDamage = data.getDouble("waveDamage", 0.45);
    private final AttributeModifier haste = new AttributeModifier(new NamespacedKey("spellbook", "adrenaline_rush"),
            data.getDouble("speedBonus", 0.15), AttributeModifier.Operation.ADD_SCALAR);
    private double remainingHitHealing;
    private Telegraph rushArea;

    public AdrenalineRush(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = activeTicks;
        tickInterval = 0;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void strengthenSwordHit(EntityDamageByEntityEvent event) {
        CombatSource source = event.getCombatSource();
        if (event.getDamager() != caster || !(event.getEntity() instanceof LivingEntity target)
                || source == null || source.type() != CombatSource.Type.BASIC_ATTACK
                || event.getDamage() <= 0 || !Spellbook.canAttack(caster, target)) return;
        double multiplier = HealingContext.isPlayerCombat(caster, target)
                ? playerDamageMultiplier : entityDamageMultiplier;
        event.setDamage(event.getDamage() * multiplier);
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        double healingPower = Math.min(100, Math.max(0,
                caster.getAttribute(Attribute.STAT_HEALINGPOWER).getValue()));
        double castHeal = Math.min(caster.getMaxHealth() * 0.2,
                Spellbook.byHealth(caster, castHealBase + 0.3 * healingPower));
        caster.heal(HealingContext.isPlayerCombat(caster)
                ? castHeal * playerCombatMultiplier : castHeal);
        remainingHitHealing = Math.min(caster.getMaxHealth() * 0.25,
                Spellbook.byHealth(caster, 12 + 0.4 * healingPower));
        SpellListeners.register(this);
        caster.getAttribute(Attribute.MOVEMENT_SPEED).removeModifier(haste);
        caster.getAttribute(Attribute.MOVEMENT_SPEED).addTransientModifier(haste);
        SkillModel.ring(look, caster.getLocation().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, 0.5f, 5f, 11);
        SkillModel.scatter(look, caster.getLocation().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, "crescent", 4, 1.8, 1.2, 0.8f, 11);
        SkillSound.play(caster, "swordstorm/rush", 1.4f, 1f);
        rushArea = telegraphCircle(caster.getLocation(), 1.15).volume(TelegraphVolume.TEMPEST).aura().follow(caster)
                .lasting(activeTicks).timer().show();
        return true;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onConfirmedSwordHit(EntityDamageByEntityEvent event) {
        CombatSource source = event.getCombatSource();
        if (event.getDamager() != caster || !(event.getEntity() instanceof LivingEntity target)
                || source == null || source.type() != CombatSource.Type.BASIC_ATTACK
                || event.getFinalDamage() <= 0 || remainingHitHealing <= 0
                || !Spellbook.canAttack(caster, target)) return;
        double healingPower = Math.min(100, Math.max(0,
                caster.getAttribute(Attribute.STAT_HEALINGPOWER).getValue()));
        double amount = Math.min(remainingHitHealing, Spellbook.byHealth(caster, hitHealBase + 0.1 * healingPower));
        remainingHitHealing -= amount;
        if (HealingContext.isPlayerCombat(caster) || HealingContext.isPlayerCombat(target)) {
            amount *= playerCombatMultiplier;
        }
        SharedRush shared = DisciplineTrait.find(caster, SharedRush.class);
        if (shared == null) {
            caster.heal(amount);
        } else {
            LivingEntity receiver = shared.receiver();
            CombatSourceContext.heal(this, receiver, amount * shared.factor(receiver));
            if (receiver != caster) shared.shared(receiver);
        }
        showHit(target, target.getLocation().toVector().subtract(caster.getLocation().toVector()), 0.9f);
    }

    /** Every sword hit goes on to everyone who stands near the target. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void spreadSwordHit(EntityDamageByEntityEvent event) {
        CombatSource source = event.getCombatSource();
        if (event.getDamager() != caster || !(event.getEntity() instanceof LivingEntity target)
                || source == null || source.type() != CombatSource.Type.BASIC_ATTACK
                || event.getFinalDamage() <= 0 || !Spellbook.canAttack(caster, target)) return;
        double damage = caster.withoutDealtFactor(HealingContext.withoutPlayerFactor(event, event.getDamage())) * waveDamage;
        // A tick later: this is still inside the hit.
        Bukkit.getScheduler().runTask(Spellbook.getInstance().getImplementer(), () -> wave(target, damage));
    }

    private void wave(LivingEntity target, double damage) {
        if (!caster.isValid() || caster.isDead() || caster.getWorld() != target.getWorld()) return;
        Vector way = target.getLocation().toVector().subtract(caster.getLocation().toVector());
        if (way.lengthSquared() < 0.01) way = caster.getLocation().getDirection();
        SkillModel.cut(look, middle(target), way, THEME, "crescent", (float) waveRadius * 0.8f, currentTicks % 2 == 0 ? 25 : -25, 6);
        // At the feet, because this comes with every hit and must not stand in the view.
        SkillModel.ring(look, target.getLocation().add(0, 0.15, 0), new Vector(0, 1, 0), THEME, 0.5f, (float) waveRadius * 1.5f, 7);
        for (LivingEntity enemy : enemies(target.getLocation(), waveRadius, 2.5)) {
            if (enemy == target) continue;
            CombatSourceContext.runSpell(this, () -> enemy.damage(damage, caster, PDamageType.PHYSICAL));
            showHit(enemy, enemy.getLocation().toVector().subtract(target.getLocation().toVector()).add(new Vector(0, 0.1, 0)), 0.8f);
        }
    }

    @Override
    protected void cleanup() {
        caster.getAttribute(Attribute.MOVEMENT_SPEED).removeModifier(haste);
        SpellListeners.unregister(this);
        if (rushArea != null) rushArea.close();
        super.cleanup();
    }
}
