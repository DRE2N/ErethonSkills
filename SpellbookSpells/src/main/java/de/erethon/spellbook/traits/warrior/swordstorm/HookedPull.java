package de.erethon.spellbook.traits.warrior.swordstorm;

import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.traits.DisciplineTrait;
import org.bukkit.entity.LivingEntity;

/** The harpoon always pulls its user, and it also bites in walls and trees. It flies further and hurts less. */
public class HookedPull extends DisciplineTrait {

    public HookedPull(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    public double factor() {
        return data.getDouble("factor", 0.5);
    }

    /** What the range is multiplied with. */
    public double reach() {
        return data.getDouble("reachFactor", 1.5);
    }
}
