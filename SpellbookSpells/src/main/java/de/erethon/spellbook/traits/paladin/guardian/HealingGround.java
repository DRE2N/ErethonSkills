package de.erethon.spellbook.traits.paladin.guardian;

import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.combat.HealingContext;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.LivingEntity;

/** Wave of Healing heals a little at once and leaves the rest on the ground, for whoever stays there. */
public class HealingGround extends DisciplineTrait {

    public HealingGround(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    public double instant() {
        return data.getDouble("instant", 0.35);
    }

    public void spread(Location center, double healing) {
        double radius = data.getDouble("radius", 3.5);
        int pulses = data.getInt("pulses", 5);
        double each = healing * data.getDouble("ground", 0.95) / pulses;
        zone(Telegraph.circle(center, radius).aura(), center, radius,
                entity -> (entity == caster || isAlly(entity)) && entity.getLocation().distanceSquared(center) <= radius * radius + 1,
                pulses * 20, 20, entity -> {
                    double amount = Math.min(each, entity.getMaxHealth() * 0.1);
                    entity.heal(HealingContext.isPlayerCombat(caster, entity) ? amount * 0.65 : amount);
                    entity.getWorld().spawnParticle(Particle.END_ROD, entity.getLocation().add(0, 0.3, 0), 4, 0.3, 0.1, 0.3, 0.02);
                });
    }
}
