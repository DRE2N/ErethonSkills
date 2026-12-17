package de.erethon.spellbook.traits.warrior.swordstorm;

import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

/** A dodged hit opens a counter with the sword. Dodges are shorter. */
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
        caster.getWorld().playSound(caster.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 0.6f, 1.8f);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (readyUntil <= now() || event.getDamager() != caster || !isWeaponHit(event)
                || !(event.getEntity() instanceof LivingEntity target) || !Spellbook.canAttack(caster, target)) return;
        readyUntil = 0;
        if (sign != null) sign.close();
        caster.addEnergy(data.getInt("energy", 10));
        if (!BossControl.apply(caster, target, 35)) effect(target, "Slow", data.getInt("slowTicks", 30), 2);
        target.getWorld().playSound(target.getLocation(), Sound.ITEM_SHIELD_BREAK, 0.8f, 1.4f);
        target.getWorld().spawnParticle(Particle.CRIT, target.getEyeLocation(), 12, 0.3, 0.3, 0.3, 0.1);
    }
}
