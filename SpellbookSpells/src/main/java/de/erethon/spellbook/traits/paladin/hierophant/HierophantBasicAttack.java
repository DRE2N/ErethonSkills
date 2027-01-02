package de.erethon.spellbook.traits.paladin.hierophant;

import de.erethon.spellbook.spells.vfx.SkillSound;
import org.jetbrains.annotations.Nullable;
import org.bukkit.Bukkit;
import java.util.WeakHashMap;
import java.util.Map;
import de.erethon.spellbook.spells.vfx.SkillLook;
import de.erethon.papyrus.PDamageType;
import de.erethon.papyrus.combat.CombatSource;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellTrait;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.spells.paladin.hierophant.HierophantBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillModel;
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
 * Hits with the glaive earn Wrath that Kindle can spend. Hits with the blade at its end earn twice as much, and three
 * of them in a row set the enemy on fire.
 */
public class HierophantBasicAttack extends SpellTrait implements Listener {

    private final SkillLook look = SkillLook.of(caster, getClass());

    private final int wrathPerHit = data.getInt("wrathPerHit", 11);
    private final double edgeShare = data.getDouble("edgeShare", 0.66);

    private final int edgeSeries = data.getInt("edgeSeries", 3);
    private final int seriesTicks = data.getInt("seriesTicks", 60);
    /** From here on the caster can kindle. */
    private final int kindleWrath = data.getInt("kindleWrath", 40);

    private record Hit(LivingEntity enemy, int at) {
    }

    private static final Map<LivingEntity, Hit> LAST = new WeakHashMap<>();

    private int edges;

    /** @return whom somebody hit with their glaive within the last ticks, or null */
    public static @Nullable LivingEntity lastHit(LivingEntity caster, int ticks) {
        Hit hit = LAST.get(caster);
        return hit == null || Bukkit.getCurrentTick() - hit.at > ticks || !hit.enemy.isValid() || hit.enemy.isDead()
                || hit.enemy.getWorld() != caster.getWorld() ? null : hit.enemy;
    }

    public HierophantBasicAttack(TraitData data, LivingEntity caster) {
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
    public void onConfirmedGlaiveHit(EntityDamageByEntityEvent event) {
        CombatSource source = event.getCombatSource();
        if (event.getDamager() != caster || !(event.getEntity() instanceof LivingEntity target)
                || !Spellbook.canAttack(caster, target)
                || event.getDamageType() != PDamageType.PHYSICAL
                || source == null || source.type() != CombatSource.Type.BASIC_ATTACK
                || event.getFinalDamage() <= 0) return;
        boolean outer = isAtEdge(target);
        Hit last = LAST.get(caster);
        if (last == null || last.enemy != target || Bukkit.getCurrentTick() - last.at > seriesTicks) edges = 0;
        LAST.put(caster, new Hit(target, Bukkit.getCurrentTick()));
        int before = caster.getEnergy();
        caster.addEnergy(outer ? wrathPerHit * 2 : wrathPerHit);
        if (before < kindleWrath && caster.getEnergy() >= kindleWrath) SkillSound.playTo(caster, "hierophant/gather", 0.7f, 1.5f);
        BossControl.apply(caster, target, 10);
        if (!outer) {
            edges = 0;
            return;
        }
        Location at = target.getBoundingBox().getCenter().toLocation(target.getWorld());
        Vector way = at.toVector().subtract(caster.getEyeLocation().toVector());
        SkillModel.scatter(look, at, way, HierophantBaseSpell.THEME, "tongue", 3, 1.2, 0.6, 0.6f, 8);
        edges++;
        SkillModel.cut(look, at, way, HierophantBaseSpell.THEME, "crescent", 1.2f + 0.3f * edges, 0, 5);
        SkillSound.play(target, "hierophant/cleave", 0.45f, 1 + 0.15f * edges);
        if (edges < edgeSeries) return;
        // The blade is hot: whoever keeps the distance sets them alight.
        edges = 0;
        target.addEffect(caster, Spellbook.getEffectData("Burning"), 60, 1);
        SkillModel.ring(look, at, way, HierophantBaseSpell.THEME, 0.3f, 1.8f, 7);
        SkillModel.scatter(look, at, new Vector(0, 1, 0), HierophantBaseSpell.THEME, "tongue", 4, 1.4, 0.7, 0.8f, 9);
        SkillSound.play(target, "hierophant/hit", 0.8f, 1.1f);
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
