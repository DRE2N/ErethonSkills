package de.erethon.spellbook.traits.paladin.guardian;

import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.traits.DisciplineTrait;

import org.bukkit.entity.LivingEntity;

/**
 * Bastion of Resolve walks with you, and its shields push everyone aside you walk into. It is smaller and breaks earlier.
 */
public class WanderingBastion extends DisciplineTrait {

    public WanderingBastion(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    public double radius() {
        return data.getDouble("radius", 3);
    }

    /** How hard the walking shields push. */
    public double push() {
        return data.getDouble("push", 0.55);
    }

    public double absorb() {
        return data.getDouble("absorb", 0.7);
    }
}
