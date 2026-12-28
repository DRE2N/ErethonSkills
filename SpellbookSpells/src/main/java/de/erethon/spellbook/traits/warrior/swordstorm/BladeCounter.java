package de.erethon.spellbook.traits.warrior.swordstorm;

import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import org.bukkit.util.Vector;
import de.erethon.spellbook.spells.warrior.swordstorm.SwordstormBaseSpell;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

/** A dodged hit opens a counter with the sword. Dodges are shorter. */
@Controls(Control.SLOW)
public class BladeCounter extends DisciplineTrait implements Listener {

    private int readyUntil;
    private Telegraph sign;

    public BladeCounter(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    @Override
    public void onEvade(Entity attacker) {
        if (readyUntil > now()) return;
        int window = data.getInt("window", 40);
        readyUntil = now() + window;
        sign = sign(caster, 1.1, window);
        SkillModel.ring(look, chest(caster), new Vector(0, 1, 0), SwordstormBaseSpell.THEME, 2.4f, 0.6f, 7);
        SkillModel.pop(look, chest(caster), SwordstormBaseSpell.THEME, "star", 0.3f, 1.6f, 7);
        SkillSound.play(caster, "swordstorm/ready", 0.9f, 1.2f);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (readyUntil <= now() || event.getDamager() != caster || !isWeaponHit(event)
                || !(event.getEntity() instanceof LivingEntity target) || !Spellbook.canAttack(caster, target)) return;
        readyUntil = 0;
        if (sign != null) sign.close();
        caster.addEnergy(data.getInt("energy", 10));
        if (!BossControl.apply(caster, target, 35)) effect(target, "Slow", data.getInt("slowTicks", 30), 2);
        Vector way = chest(target).toVector().subtract(chest(caster).toVector());
        SkillModel.cut(look, chest(target), way, SwordstormBaseSpell.THEME, "crescent", 3f, 0.7f, 7);
        SkillModel.cut(look, chest(target), way, SwordstormBaseSpell.THEME, "crescent", 3f, -0.7f, 7);
        SkillModel.scatter(look, chest(target), way, SwordstormBaseSpell.THEME, "shard", 9, 2, 0.7, 0.45f, 9);
        SkillSound.play(target, "swordstorm/third", 1f, 0.9f);
    }
}
