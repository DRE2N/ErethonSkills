package de.erethon.spellbook.traits.warrior.swordstorm;

import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.entity.LivingEntity;

/** Charging Slash becomes a wide swing that catches several enemies, but it is shorter and no longer pushes. */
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
}
