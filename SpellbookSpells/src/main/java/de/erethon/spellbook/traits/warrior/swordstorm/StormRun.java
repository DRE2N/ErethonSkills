package de.erethon.spellbook.traits.warrior.swordstorm;

import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.traits.DisciplineTrait;
import org.bukkit.entity.LivingEntity;

/** Charging Slash can be pressed again for more runs, each in a new direction. Every run hits weaker. */
public class StormRun extends DisciplineTrait {

    public StormRun(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    /** How many runs follow the first one. */
    public int runs() {
        return data.getInt("runs", 2);
    }

    /** How many ticks the next run can wait. */
    public int window() {
        return data.getInt("window", 30);
    }

    public double factor() {
        return data.getDouble("factor", 0.6);
    }
}
