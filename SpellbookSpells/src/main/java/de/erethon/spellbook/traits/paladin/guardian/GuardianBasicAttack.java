package de.erethon.spellbook.traits.paladin.guardian;

import de.erethon.spellbook.spells.vfx.SkillLook;
import de.erethon.papyrus.PDamageType;
import de.erethon.papyrus.combat.CombatSource;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellTrait;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.HealingContext;
import de.erethon.spellbook.spells.paladin.guardian.GuardianBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillModel;
import org.bukkit.Bukkit;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.util.Vector;

/** Confirmed weapon contacts build Devotion; the third returns a bounded self heal. */
public class GuardianBasicAttack extends SpellTrait implements Listener {

    private final SkillLook look = SkillLook.of(caster, getClass());

    private final int devotionPerAttack = data.getInt("devotionPerAttack", 5);
    private int hits;

    public GuardianBasicAttack(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    @Override
    protected void onAdd() {
        super.onAdd();
        caster.setMaxEnergy(100);
        Bukkit.getPluginManager().registerEvents(this, Spellbook.getInstance().getImplementer());
    }

    @Override
    protected void onRemove() {
        HandlerList.unregisterAll(this);
        super.onRemove();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onConfirmedWeaponHit(EntityDamageByEntityEvent event) {
        CombatSource source = event.getCombatSource();
        if (event.getDamager() != caster || !(event.getEntity() instanceof LivingEntity target)
                || !Spellbook.canAttack(caster, target)
                || event.getDamageType() != PDamageType.PHYSICAL
                || source == null || source.type() != CombatSource.Type.BASIC_ATTACK
                || event.getFinalDamage() <= 0) return;
        caster.addEnergy(devotionPerAttack);
        BossControl.apply(caster, target, 5);
        if (++hits < 3) return;
        hits = 0;
        double healingPower = Math.min(100, Math.max(0,
                caster.getAttribute(Attribute.STAT_HEALINGPOWER).getValue()));
        double healing = Math.min(caster.getMaxHealth() * 0.15,
                Spellbook.byHealth(caster, data.getDouble("baseHealing", 8) + healingPower * data.getDouble("healingPowerCoefficient", 0.2)));
        caster.heal(HealingContext.isPlayerCombat(caster, target) ? healing * 0.5 : healing);
        SkillModel.ring(look, caster.getLocation().add(0, 0.2, 0), new Vector(0, 1, 0), GuardianBaseSpell.THEME, 0.4f, 2.4f, 9);
        SkillModel.scatter(look, caster.getLocation().add(0, 0.6, 0), new Vector(0, 1, 0), GuardianBaseSpell.THEME, "star", 5, 1.4, 0.5, 0.4f, 12);
    }
}
