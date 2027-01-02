package de.erethon.spellbook.spells;

/** A skill that cannot be used without enough energy. */
public interface EnergyUser {

    /** What the caster needs to have right now. The skill bar greys the skill out below that. */
    int energyNeeded();
}
