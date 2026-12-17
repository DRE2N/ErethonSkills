package de.erethon.spellbook.traits.warrior.swordstorm;

import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

import java.util.Comparator;

/** The healing of Adrenaline Rush goes to a hurt ally nearby. Without one, half of it is lost. */
public class SharedRush extends DisciplineTrait {

    public SharedRush(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    /** @return who gets the healing of a hit */
    public LivingEntity receiver() {
        return allies(caster.getLocation(), data.getDouble("radius", 8)).stream()
                .filter(ally -> ally.getHealth() < ally.getMaxHealth() - 0.5)
                .min(Comparator.comparingDouble(ally -> ally.getHealth() / ally.getMaxHealth()))
                .map(LivingEntity.class::cast).orElse(caster);
    }

    public double factor(LivingEntity receiver) {
        return receiver == caster ? data.getDouble("aloneFactor", 0.5) : data.getDouble("allyFactor", 1.3);
    }

    public void shared(LivingEntity receiver) {
        Location from = caster.getLocation().add(0, 1.2, 0);
        Vector way = receiver.getLocation().add(0, 1.2, 0).toVector().subtract(from.toVector());
        for (int step = 1; step <= 6; step++) {
            from.getWorld().spawnParticle(Particle.HEART, from.clone().add(way.clone().multiply(step / 6.0)), 1, 0, 0, 0, 0);
        }
    }
}
