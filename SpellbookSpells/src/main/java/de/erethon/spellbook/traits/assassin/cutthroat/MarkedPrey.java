package de.erethon.spellbook.traits.assassin.cutthroat;

import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

/** Precise Stab hits less hard, but shows allies the prey. Their next hits on it hurt more and wound. */
public class MarkedPrey extends DisciplineTrait implements Listener {

    private LivingEntity prey;
    private int until;
    private int left;
    private Telegraph sign;

    public MarkedPrey(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    public double factor() {
        return data.getDouble("factor", 0.7);
    }

    public void mark(LivingEntity target) {
        int duration = data.getInt("duration", 100);
        if (sign != null) sign.close();
        prey = target;
        until = now() + duration;
        left = data.getInt("hits", 3);
        sign = sign(target, 1.3, duration);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (prey == null || left <= 0 || until <= now() || event.getEntity() != prey || !isWeaponHit(event)
                || !isAlly(event.getDamager())) return;
        double bonus = power("damage", 5, Attribute.ADVANTAGE_PHYSICAL);
        event.setDamage(event.getDamage() + (prey instanceof Player ? bonus * 0.6 : bonus));
        effect(prey, "Bleeding", data.getInt("woundTicks", 100), 1);
        prey.getWorld().playSound(prey.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT, 0.9f, 0.8f);
        if (--left == 0 && sign != null) sign.close();
    }
}
