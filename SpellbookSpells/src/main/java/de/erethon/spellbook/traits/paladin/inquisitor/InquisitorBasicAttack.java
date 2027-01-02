package de.erethon.spellbook.traits.paladin.inquisitor;

import de.erethon.papyrus.PDamageType;
import de.erethon.papyrus.combat.CombatSource;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellTrait;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.spells.paladin.inquisitor.InquisitorBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillLook;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.utils.SpellListeners;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

/**
 * Each hit with the spear gives Judgement, a hit with its tip gives two. Whoever keeps the distance has the sentence
 * ready after two hits instead of three.
 */
public class InquisitorBasicAttack extends SpellTrait implements Listener {

    private final SkillLook look = SkillLook.of(caster, getClass());
    private final double tipShare = data.getDouble("tipShare", 0.72);

    public InquisitorBasicAttack(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    @Override
    protected void onAdd() {
        super.onAdd();
        SpellListeners.register(this);
    }

    @Override
    protected void onRemove() {
        SpellListeners.unregister(this);
        super.onRemove();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onConfirmedSpearHit(EntityDamageByEntityEvent event) {
        CombatSource source = event.getCombatSource();
        if (event.getDamager() != caster || !(event.getEntity() instanceof LivingEntity target)
                || !Spellbook.canAttack(caster, target)
                || event.getDamageType() != PDamageType.PHYSICAL
                || source == null || source.type() != CombatSource.Type.BASIC_ATTACK
                || event.getFinalDamage() <= 0) return;
        boolean tip = isTip(target);
        InquisitorBaseSpell.judge(caster, target, tip ? 2 : 1);
        BossControl.apply(caster, target, tip ? 10 : 5);
        Location at = target.getBoundingBox().getCenter().toLocation(target.getWorld());
        Vector way = at.toVector().subtract(caster.getEyeLocation().toVector());
        SkillModel.scatter(look, at, way, InquisitorBaseSpell.THEME, "shard", tip ? 5 : 2, 1.3, 0.6, 0.35f, 7);
        if (!tip) return;
        SkillModel.ring(look, at, way, InquisitorBaseSpell.THEME, 0.2f, 1.6f, 6);
        SkillModel.flash(look, at.clone().subtract(way.normalize().multiply(0.9)), at.toVector().add(way.clone().multiply(0.9)), InquisitorBaseSpell.THEME, "beam_glow", 0.5f, 5);
        SkillSound.play(target, "inquisitor/tip", 0.55f, 1.25f);
    }

    /** Measured from the eyes to the side of the body that faces them. */
    private boolean isTip(LivingEntity target) {
        Vector eye = caster.getEyeLocation().toVector();
        BoundingBox box = target.getBoundingBox();
        Vector nearest = new Vector(Math.clamp(eye.getX(), box.getMinX(), box.getMaxX()),
                Math.clamp(eye.getY(), box.getMinY(), box.getMaxY()), Math.clamp(eye.getZ(), box.getMinZ(), box.getMaxZ()));
        var reach = caster.getAttribute(Attribute.ENTITY_INTERACTION_RANGE);
        return nearest.distance(eye) >= (reach == null ? 3 : reach.getValue()) * tipShare;
    }
}
