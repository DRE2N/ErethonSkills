package de.erethon.spellbook.spells;

/** A skill that does something else when its key is pressed again while it runs, even during its cooldown. */
public interface Recastable {

    /** @return true if the press was used up */
    boolean recast();

    /** What the skill bar shows for the skill right now. */
    Recast recastState();

    enum Recast {
        /** Nothing left to press, so the cooldown counts. */
        OVER,
        /** The skill can be pressed again in a moment. */
        SOON,
        READY
    }
}
