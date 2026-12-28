package de.erethon.spellbook.traits.assassin.cutthroat;

import de.erethon.spellbook.spells.vfx.SkillLook;
import de.erethon.papyrus.PDamageType;
import de.erethon.papyrus.combat.CombatSource;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellTrait;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.spells.assassin.cutthroat.CutthroatBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.util.Vector;

/** Every third hit on the same enemy is stronger and wounds. Killing an enemy makes the next Blade Dash free. */
public class CutthroatBasicAttack extends SpellTrait implements Listener {

    private final SkillLook look = SkillLook.of(caster, getClass());


    private final int attacksForBonus = data.getInt("attacksForBonus", 3);
    private final int normalEnergy = data.getInt("normalEnergy", 5);
    private final int bonusEnergy = data.getInt("bonusEnergy", 15);
    private final double bonusDamageMultiplier = data.getDouble("bonusDamageMultiplier", 1.2);
    private final int bleedMinDuration = data.getInt("bleedMinDuration", 5);
    private final int bleedMaxDuration = data.getInt("bleedMaxDuration", 10);

    private final int freeDashTicks = data.getInt("freeDashTicks", 80);

    private int freeDashUntil;
    private int currentAttacks = 0;
    private LivingEntity target;
    private final EffectData bleedEffectData = Spellbook.getEffectData("Bleeding");

    public CutthroatBasicAttack(TraitData data, LivingEntity caster) {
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

    /** @return the trait of this caster, or null if they do not have it */
    public static CutthroatBasicAttack of(LivingEntity caster) {
        for (SpellTrait trait : caster.getActiveTraits()) {
            if (trait instanceof CutthroatBasicAttack found) return found;
        }
        return null;
    }

    public boolean isDashFree() {
        return Bukkit.getCurrentTick() < freeDashUntil;
    }

    public void useFreeDash() {
        freeDashUntil = 0;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onKill(EntityDeathEvent event) {
        if (event.getDamageSource().getCausingEntity() != caster || event.getEntity() == caster) return;
        freeDashUntil = Bukkit.getCurrentTick() + freeDashTicks;
        SkillSound.playTo(caster, "cutthroat/ready", 0.7f, 1.2f);
        SkillModel.ring(look, caster.getLocation().add(0, 0.2, 0), new Vector(0, 1, 0), CutthroatBaseSpell.THEME, 2.4f, 0.8f, 8);
    }

    private boolean isWeaponHit(EntityDamageByEntityEvent event) {
        CombatSource source = event.getCombatSource();
        return event.getDamager() == caster && event.getEntity() instanceof LivingEntity
                && event.getDamageType() == PDamageType.PHYSICAL
                && source != null && source.type() == CombatSource.Type.BASIC_ATTACK;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void empowerThirdHit(EntityDamageByEntityEvent event) {
        if (!isWeaponHit(event) || event.getDamage() <= 0) {
            return;
        }
        int count = event.getEntity() == target ? currentAttacks : 0;
        if (count + 1 >= attacksForBonus) {
            event.setDamage(event.getDamage() * bonusDamageMultiplier);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void confirmHit(EntityDamageByEntityEvent event) {
        if (!isWeaponHit(event) || event.getDamage() <= 0) {
            return;
        }
        LivingEntity hit = (LivingEntity) event.getEntity();
        if (hit != target) {
            target = hit;
            currentAttacks = 0;
        }
        caster.addEnergy(normalEnergy);
        if (++currentAttacks < attacksForBonus) {
            return;
        }
        currentAttacks = 0;
        caster.addEnergy(bonusEnergy);
        Vector way = hit.getLocation().toVector().subtract(caster.getLocation().toVector()).setY(0);
        if (way.lengthSquared() < 0.01) way = new Vector(1, 0, 0);
        Location at = hit.getLocation().add(0, hit.getHeight() * 0.6, 0);
        SkillModel.cut(look, at, way, CutthroatBaseSpell.THEME, "crescent", 2.2f, -0.7f, 6);
        SkillModel.scatter(look, at, way, CutthroatBaseSpell.THEME, "shard", 6, 1.6, 0.6, 0.4f, 8);
        hit.addEffect(caster, bleedEffectData, (int) Spellbook.getGrowingValue(data, caster, hit,
                Attribute.ADVANTAGE_MAGICAL, bleedMinDuration, bleedMaxDuration, "bleed") * 20, 1);
    }
}
