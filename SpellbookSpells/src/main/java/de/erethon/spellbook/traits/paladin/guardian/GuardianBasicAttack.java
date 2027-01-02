package de.erethon.spellbook.traits.paladin.guardian;

import de.erethon.spellbook.spells.paladin.OwnWeapon;
import de.erethon.spellbook.spells.vfx.LooseProp;
import de.erethon.spellbook.spells.vfx.SkillProp;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.paladin.guardian.ShieldStuds;
import de.erethon.spellbook.combat.Impact;
import org.bukkit.Location;
import org.bukkit.Bukkit;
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
import de.erethon.spellbook.utils.SpellListeners;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.util.Vector;

/** Every hit builds Devotion. The third in a row is a blow with the shield: it heals, pushes and lights a stud. */
public class GuardianBasicAttack extends SpellTrait implements Listener {

    private final SkillLook look = SkillLook.of(caster, getClass());

    private final int devotionPerAttack = data.getInt("devotionPerAttack", 6);
    private int hits;
    private int lastHit;

    public GuardianBasicAttack(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    @Override
    protected void onAdd() {
        super.onAdd();
        caster.setMaxEnergy(100);
        SpellListeners.register(this);
    }

    @Override
    protected void onRemove() {
        SpellListeners.unregister(this);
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
        Location shield = target.getBoundingBox().getCenter().toLocation(target.getWorld());
        Vector way = shield.toVector().subtract(caster.getEyeLocation().toVector()).setY(0);
        if (Bukkit.getCurrentTick() - lastHit > data.getInt("seriesTicks", 80)) hits = 0;
        lastHit = Bukkit.getCurrentTick();
        if (++hits < 3) {
            // One light, two lights, then the blow.
            SkillModel.scatter(look, shield, way, GuardianBaseSpell.THEME, "star", hits, 1, 0.5, 0.35f, 8);
            SkillSound.playTo(caster, "guardian/block", 0.3f, 1.1f + 0.2f * hits);
            return;
        }
        hits = 0;
        if (way.lengthSquared() > 0.01) {
            Location front = shield.clone().subtract(way.clone().normalize().multiply(target.getWidth() / 2 + 0.3));
            SkillProp blow = LooseProp.show(look, "guardian_blow", front.subtract(0, 0.2, 0), 0.7, 5, null);
            blow.wield("shield", OwnWeapon.shieldOf(caster), 1);
            blow.turn(way);
        }
        SkillModel.ring(look, shield, way, GuardianBaseSpell.THEME, 0.3f, 1.5f, 6);
        SkillSound.play(target, "guardian/bash", 0.7f, 1.2f);
        ShieldStuds.light(caster, 1);
        // The damage of this hit is not done yet.
        Bukkit.getScheduler().runTask(Spellbook.getInstance().getImplementer(), () -> {
            if (target.isValid() && caster.isValid()) Impact.MEDIUM.land(caster, target, way, null);
        });
        double healingPower = Math.min(100, Math.max(0,
                caster.getAttribute(Attribute.STAT_HEALINGPOWER).getValue()));
        double healing = Math.min(caster.getMaxHealth() * 0.15,
                Spellbook.byHealth(caster, data.getDouble("baseHealing", 8) + healingPower * data.getDouble("healingPowerCoefficient", 0.2)));
        caster.heal(HealingContext.isPlayerCombat(caster, target) ? healing * data.getDouble("playerCombatMultiplier", 0.5) : healing);
        SkillModel.scatter(look, caster.getLocation().add(0, 0.6, 0), new Vector(0, 1, 0), GuardianBaseSpell.THEME, "star", 3, 1.2, 0.5, 0.35f, 10);
    }
}
