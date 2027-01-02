package de.erethon.spellbook.spells;

import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.spells.vfx.SkillLook;

/** Marks a dash or step. A successful cast calls {@link de.erethon.spellbook.events.MovementSkillEvent}. */
public interface MovementSkill {

    /** Whether it avoids hits and sets off everything that a dodge sets off. It costs no endurance. */
    default boolean isDodge() {
        return false;
    }

    /** Whether this use avoids hits even right after another one, for example because a kill paid for it. */
    default boolean isEarned() {
        return false;
    }

    static boolean is(SpellData skill) {
        Class<?> type = SkillLook.typeOf(skill);
        return type != null && MovementSkill.class.isAssignableFrom(type);
    }
}
