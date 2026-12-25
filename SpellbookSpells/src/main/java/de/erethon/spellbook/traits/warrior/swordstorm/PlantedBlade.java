package de.erethon.spellbook.traits.warrior.swordstorm;

import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

/** A block at the last moment stops a hit almost entirely and throws the attacker back. A late one stops less. */
public class PlantedBlade extends DisciplineTrait {

    public PlantedBlade(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    public boolean isPerfect(int heldTicks) {
        return heldTicks <= data.getInt("window", 8);
    }

    public double factor(boolean perfect) {
        return perfect ? data.getDouble("perfectFactor", 0.1) : data.getDouble("lateFactor", 0.65);
    }

    public void deflect(LivingEntity attacker) {
        Location spot = caster.getLocation();
        later(1, () -> {
            if (!attacker.isValid() || attacker.getWorld() != spot.getWorld()
                    || attacker.getLocation().distanceSquared(spot) > 25) return;
            if (BossControl.apply(caster, attacker, 30)) return;
            Vector away = attacker.getLocation().toVector().subtract(spot.toVector()).setY(0);
            if (away.lengthSquared() > 0.01) attacker.setVelocity(away.normalize().multiply(0.8).setY(0.25));
        });
        caster.addEnergy(data.getInt("energy", 10));
        show(Telegraph.circle(spot, 2).volume(TelegraphVolume.LIGHTNING).strike(8).aura());
        spot.getWorld().playSound(spot, Sound.BLOCK_ANVIL_LAND, 0.5f, 1.8f);
    }
}
