package de.erethon.spellbook.combat;

/** The ways a skill can take control of an enemy. All of them also count against the break bar of a boss. */
public enum Control {
    STUN("Stun", "Betäubung"),
    SLOW("Slow", "Verlangsamung"),
    PULL("Pull", "Heranziehen"),
    KNOCKBACK("Knockback", "Rückstoß"),
    LAUNCH("Launch", "Hochschleudern"),
    INTERRUPT("Interrupt", "Unterbrechung"),
    TAUNT("Taunt", "Verspotten");

    private final String english;
    private final String german;

    Control(String english, String german) {
        this.english = english;
        this.german = german;
    }

    public String label(boolean inGerman) {
        return inGerman ? german : english;
    }
}
