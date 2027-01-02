package de.erethon.spellbook.traits.warrior.swordstorm;

import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/**
 * Charging Slash becomes a wide swing that drags everyone it catches together in front of its user. It hits weaker and no
 * longer runs.
 */
public class WideSweep extends DisciplineTrait {

    public WideSweep(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    public double range() {
        return data.getDouble("range", 3.2);
    }

    public double angle() {
        return data.getDouble("angle", 140);
    }

    public double factor() {
        return data.getDouble("factor", 0.75);
    }

    public int targets() {
        return data.getInt("targets", 4);
    }

    /** Brings somebody in front of the blade. */
    public void gather(LivingEntity enemy, Location from, Vector forward) {
        if (BossControl.apply(caster, enemy, 10)) return;
        Vector way = from.toVector().add(forward.clone().multiply(1.9)).subtract(enemy.getLocation().toVector()).setY(0);
        double distance = way.length();
        if (distance < 0.4) return;
        double speed = Math.min(data.getDouble("gatherSpeed", 0.8), distance * 0.35) * (enemy instanceof Player ? 0.6 : 1);
        Spellbook.push(caster, enemy, way.multiply(speed / distance).setY(Spellbook.getInstance().getOpenings().isAirborne(enemy) ? 0.3 : 0.15));
    }
}
