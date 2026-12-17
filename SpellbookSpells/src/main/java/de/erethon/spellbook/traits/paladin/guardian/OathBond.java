package de.erethon.spellbook.traits.paladin.guardian;

import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.util.Vector;

/** An ally healed by Wave of Healing is bound to you. Part of what hits them hits you instead. */
public class OathBond extends DisciplineTrait implements Listener {

    private LivingEntity bound;
    private int until;
    private Telegraph sign;

    public OathBond(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    public void bind(LivingEntity ally) {
        int duration = data.getInt("duration", 120);
        if (sign != null) sign.close();
        bound = ally;
        until = now() + duration;
        sign = sign(ally, 1.2, duration);
        repeat(1, 10, duration / 10, () -> {
            if (bound != ally || !holds()) return;
            Location from = caster.getLocation().add(0, 1, 0);
            Vector way = ally.getLocation().add(0, 1, 0).toVector().subtract(from.toVector());
            for (int step = 1; step < 8; step++) {
                from.getWorld().spawnParticle(Particle.END_ROD, from.clone().add(way.clone().multiply(step / 8.0)), 1, 0, 0, 0, 0);
            }
        });
    }

    private boolean holds() {
        double radius = data.getDouble("radius", 10);
        return bound != null && until > now() && usable() && bound.getWorld() == caster.getWorld()
                && bound.getLocation().distanceSquared(caster.getLocation()) <= radius * radius;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamaged(EntityDamageEvent event) {
        if (event.getEntity() != bound || event.getDamage() <= 0 || !holds()) return;
        double share = data.getDouble("share", 0.35);
        double taken = event.getFinalDamage() * share;
        // The bond never kills its keeper.
        if (caster.getHealth() - taken < 1) return;
        event.setDamage(event.getDamage() * (1 - share));
        caster.setHealth(caster.getHealth() - taken);
        caster.playHurtAnimation(0);
        caster.getWorld().playSound(caster.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_HIT, 1.0f, 0.7f);
    }
}
