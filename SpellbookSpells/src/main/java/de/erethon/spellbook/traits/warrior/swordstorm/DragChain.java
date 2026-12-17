package de.erethon.spellbook.traits.warrior.swordstorm;

import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** The harpoon deals no damage. Instead it marks the target, and the first hit of every ally on it gives both energy. */
public class DragChain extends DisciplineTrait implements Listener {

    private final Set<UUID> rewarded = new HashSet<>();
    private LivingEntity marked;
    private int until;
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
        target.getWorld().playSound(target.getLocation(), Sound.BLOCK_CHAIN_PLACE, 1.0f, 0.8f);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (marked == null || until <= now() || event.getEntity() != marked || !isWeaponHit(event)
                || !isAlly(event.getDamager()) || !rewarded.add(event.getDamager().getUniqueId())) return;
        int energy = data.getInt("energy", 10);
        ((LivingEntity) event.getDamager()).addEnergy(energy);
        caster.addEnergy(energy);
        marked.getWorld().playSound(marked.getLocation(), Sound.BLOCK_CHAIN_BREAK, 0.9f, 1.3f);
        marked.getWorld().spawnParticle(Particle.CRIT, marked.getEyeLocation(), 8, 0.3, 0.3, 0.3, 0.05);
    }
}
