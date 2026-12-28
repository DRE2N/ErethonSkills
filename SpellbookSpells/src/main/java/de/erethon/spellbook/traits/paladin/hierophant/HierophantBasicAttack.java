package de.erethon.spellbook.traits.paladin.hierophant;

import de.erethon.spellbook.spells.vfx.SkillLook;
import de.erethon.papyrus.PDamageType;
import de.erethon.papyrus.combat.CombatSource;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellTrait;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.spells.paladin.hierophant.HierophantBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillModel;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

/** Confirmed glaive hits earn Wrath that Kindle can spend. Hits with the blade at the end earn twice as much. */
public class HierophantBasicAttack extends SpellTrait implements Listener {

    private final SkillLook look = SkillLook.of(caster, getClass());

    private final int wrathPerHit = data.getInt("wrathPerHit", 8);
    private final double edgeShare = data.getDouble("edgeShare", 0.66);

    public HierophantBasicAttack(TraitData data, LivingEntity caster) {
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
    public void onConfirmedGlaiveHit(EntityDamageByEntityEvent event) {
        CombatSource source = event.getCombatSource();
        if (event.getDamager() != caster || !(event.getEntity() instanceof LivingEntity target)
                || !Spellbook.canAttack(caster, target)
                || event.getDamageType() != PDamageType.PHYSICAL
                || source == null || source.type() != CombatSource.Type.BASIC_ATTACK
                || event.getFinalDamage() <= 0) return;
        boolean outer = isAtEdge(target);
        caster.addEnergy(outer ? wrathPerHit * 2 : wrathPerHit);
        BossControl.apply(caster, target, 10);
        if (!outer) return;
        Location at = target.getBoundingBox().getCenter().toLocation(target.getWorld());
        Vector way = at.toVector().subtract(caster.getEyeLocation().toVector());
        SkillModel.scatter(look, at, way, HierophantBaseSpell.THEME, "flame", 4, 1.4, 0.6, 0.8f, 8);
        SkillModel.ring(look, at, way, HierophantBaseSpell.THEME, 0.3f, 1.6f, 6);
    }

    /** The blade sits at the end of the glaive. Whoever keeps that distance hits with it instead of the shaft. */
    private boolean isAtEdge(LivingEntity target) {
        Vector eye = caster.getEyeLocation().toVector();
        BoundingBox box = target.getBoundingBox();
        Vector nearest = new Vector(Math.clamp(eye.getX(), box.getMinX(), box.getMaxX()),
                Math.clamp(eye.getY(), box.getMinY(), box.getMaxY()), Math.clamp(eye.getZ(), box.getMinZ(), box.getMaxZ()));
        var reach = caster.getAttribute(Attribute.ENTITY_INTERACTION_RANGE);
        return nearest.distance(eye) >= (reach == null ? 3 : reach.getValue()) * edgeShare;
    }
}
