package de.erethon.spellbook.traits.paladin.guardian;

import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;

/** A dodged hit puts a guard around the nearest ally, which takes half of the next hit. Dodges are shorter. */
public class PassedGuard extends DisciplineTrait implements Listener {

    private LivingEntity guarded;
    private int until;
    private Telegraph sign;

    public PassedGuard(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    @Override
    public void onEvade(Entity attacker) {
        Player ally = nearestAlly(data.getDouble("radius", 10));
        if (ally == null) return;
        int duration = data.getInt("duration", 60);
        if (sign != null) sign.close();
        guarded = ally;
        until = now() + duration;
        sign = show(Telegraph.circle(ally.getLocation(), 1.2).volume(TelegraphVolume.DOME).aura().follow(ally).lasting(duration).timer());
        ally.getWorld().playSound(ally.getLocation(), Sound.ITEM_ARMOR_EQUIP_NETHERITE, 1.0f, 1.4f);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamaged(EntityDamageEvent event) {
        if (guarded == null || event.getEntity() != guarded || until <= now() || event.getDamage() <= 0) return;
        event.setDamage(event.getDamage() * data.getDouble("factor", 0.5));
        guarded.getWorld().playSound(guarded.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1.0f, 1.2f);
        guarded = null;
        if (sign != null) sign.close();
    }
}
