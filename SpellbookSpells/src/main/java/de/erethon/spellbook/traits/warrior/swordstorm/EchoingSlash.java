package de.erethon.spellbook.traits.warrior.swordstorm;

import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.spells.vfx.SkillSignatureVfx;
import de.erethon.spellbook.spells.warrior.swordstorm.ChargingSlash;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;

/** Charging Slash comes back as a second, longer cut. The first one is weaker. */
public class EchoingSlash extends DisciplineTrait {

    public EchoingSlash(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    public double firstHit() {
        return data.getDouble("firstHit", 0.7);
    }

    /** @param strike hits the lane again with that range and damage factor */
    public void echo(Location origin, Vector direction, double width, Strike strike) {
        double range = data.getDouble("echoRange", 9);
        int delay = data.getInt("delay", 14);
        show(Telegraph.lane(origin, direction, range, width).charge(delay));
        later(delay, () -> {
            if (caster.getWorld() != origin.getWorld()) return;
            origin.getWorld().playSound(origin, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1.0f, 0.6f);
            SkillSignatureVfx.accent(origin.clone().add(direction.clone().multiply(range / 2)).add(0, 1, 0),
                    ChargingSlash.class, "wake", 3.0f, 10, direction);
            strike.hit(range, data.getDouble("echoHit", 0.7));
        });
    }

    public interface Strike {
        void hit(double range, double factor);
    }
}
