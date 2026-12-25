package de.erethon.spellbook.spells;

/** A skill that does something else when its key is pressed again while it runs, even during its cooldown. */
public interface Recastable {

    /** @return true if the press was used up */
    boolean recast();
}
