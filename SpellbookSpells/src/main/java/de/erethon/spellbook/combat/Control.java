package de.erethon.spellbook.combat;

/** The ways a skill can take control of an enemy. All of them also count against the break bar of a boss. */
public enum Control {
    STUN("Stun", "Stun"),
    SLOW("Slow", "Slow"),
    PULL("Pull", "Pull"),
    KNOCKBACK("Knockback", "Knockback"),
    LAUNCH("Launch", "Launch"),
    INTERRUPT("Interrupt", "Interrupt"),
    TAUNT("Taunt", "Taunt");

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
