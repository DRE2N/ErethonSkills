package de.erethon.spellbook.traits.warrior.swordstorm;

import org.bukkit.entity.ItemDisplay;
import de.erethon.spellbook.AllySupport;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.spells.vfx.LooseProp;
import de.erethon.spellbook.spells.warrior.swordstorm.SwordstormBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.traits.DisciplineTrait;

import java.util.function.BooleanSupplier;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.bukkit.util.Vector;

/**
 * The harpoon deals no damage and does not tug. Instead the line stays: whoever hangs on it is jerked back when they get too
 * far away, and the first hit of every ally on them gives both energy. The line tears if the caster goes away.
 */
@AllySupport
public class DragChain extends DisciplineTrait implements Listener {

    private final Set<UUID> rewarded = new HashSet<>();
    private LivingEntity marked;
    private int until;
    private int nextJerk;
    private Telegraph sign;

    public DragChain(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    public void mark(LivingEntity target) {
        int duration = data.getInt("duration", 80);
        if (sign != null) sign.close();
        rewarded.clear();
        marked = target;
        until = now() + duration;
        sign = sign(target, 1.3, duration);
        int end = until;
        SkillSound.play(target, "swordstorm/hook", 1f, 0.85f);
        chain(target, duration, () -> usable() && marked == target && until == end && target.isValid() && !target.isDead() && target.getWorld() == caster.getWorld());
        repeat(4, 2, duration / 2, () -> {
            if (marked == target && until == end) holdBack(target);
        });
    }

    /** The hook sits in the body, and the chain runs from it to the hand. */
    private void chain(LivingEntity target, int duration, BooleanSupplier holds) {
        Vector way = chest(target).toVector().subtract(chest(caster).toVector());
        LooseProp.show(look, "storm_hook", chest(target), 0.7, way, duration, holds, hook -> {
            hook.move(chest(target));
            Vector out = chest(target).toVector().subtract(chest(caster).toVector());
            if (out.lengthSquared() > 0.05) hook.turn(out);
        }).play("bite", 5, "held");
        // It gets thicker and brighter the closer it is to the jerk.
        double length = data.getDouble("length", 7);
        ItemDisplay line = keep(SkillModel.beam(look, chest(caster), chest(target).toVector(), SwordstormBaseSpell.THEME, "beam", 0.1f), duration);
        during(line, duration, holds, age -> {
            Vector from = chest(caster).toVector(), to = chest(target).toVector();
            double tension = Math.min(1, from.distance(to) / length);
            SkillModel.stretch(line, from, to, (float) (0.1 + 0.2 * tension * tension));
        });
    }

    private void holdBack(LivingEntity target) {
        double length = data.getDouble("length", 7);
        if (!target.isValid() || target.isDead() || target.getWorld() != caster.getWorld()
                || target.getLocation().distanceSquared(caster.getLocation()) > length * length * 4) {
            tear();
            return;
        }
        Vector back = caster.getLocation().toVector().subtract(target.getLocation().toVector());
        if (back.length() <= length || now() < nextJerk) return;
        nextJerk = now() + 12;
        if (BossControl.apply(caster, target, 10)) return;
        double speed = data.getDouble("jerk", 0.8) * (target instanceof Player ? 0.7 : 1);
        Spellbook.push(caster, target, back.setY(0).normalize().multiply(speed).setY(0.2));
        SkillModel.scatter(look, chest(target), back, SwordstormBaseSpell.THEME, "shard", 5, 1.5, 0.6, 0.4f, 7);
        SkillModel.flash(look, chest(caster), chest(target).toVector(), SwordstormBaseSpell.THEME, "beam_glow", 1f, 6);
        SkillSound.play(target, "swordstorm/hook", 0.9f, 1.15f);
    }

    private void tear() {
        marked = null;
        if (sign != null) sign.close();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (marked == null || until <= now() || event.getEntity() != marked || !isWeaponHit(event)
                || !isAlly(event.getDamager()) || !rewarded.add(event.getDamager().getUniqueId())) return;
        int energy = data.getInt("energy", 10);
        ((LivingEntity) event.getDamager()).addEnergy(energy);
        caster.addEnergy(energy);
        LivingEntity helper = (LivingEntity) event.getDamager();
        SkillModel.flash(look, chest(marked), chest(helper).toVector(), SwordstormBaseSpell.THEME, "beam_twist", 0.4f, 9);
        SkillModel.flash(look, chest(marked), chest(caster).toVector(), SwordstormBaseSpell.THEME, "beam_twist", 0.4f, 9);
        SkillModel.scatter(look, chest(marked), null, SwordstormBaseSpell.THEME, "shard", 7, 1.6, 1, 0.4f, 9);
        SkillSound.play(marked, "swordstorm/hook", 0.8f, 1.3f);
    }
}
