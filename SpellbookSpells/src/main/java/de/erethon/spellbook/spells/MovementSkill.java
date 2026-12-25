package de.erethon.spellbook.spells;

/** Marks a dash or step. A successful cast calls {@link de.erethon.spellbook.events.MovementSkillEvent}. */
public interface MovementSkill {

    /** Whether it avoids hits and sets off everything that a dodge sets off. It costs no endurance. */
    default boolean isDodge() {
        return false;
    }
}
