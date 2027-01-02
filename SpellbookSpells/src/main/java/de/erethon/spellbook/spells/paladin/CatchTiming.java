package de.erethon.spellbook.spells.paladin;

/**
 * The second press for something that comes back to its caster. It counts shortly before the arrival and, because of the
 * ping, also shortly after it. Whoever presses too early does not catch it, and loses nothing else.
 */
public final class CatchTiming {

    public static final int EARLY_TICKS = 6;
    public static final int LATE_TICKS = 4;
    /** The press that called it back must not count again. */
    private static final int GAP_TICKS = 4;

    private int started;
    private boolean caught;
    private boolean spoiled;
    private boolean announced;

    public void start(int now) {
        started = now;
        caught = false;
        spoiled = false;
        announced = false;
    }

    /** @param ticksLeft until it arrives, 0 or less if it is already there */
    public void press(int now, double ticksLeft) {
        if (now - started < GAP_TICKS || spoiled) return;
        if (ticksLeft <= EARLY_TICKS) caught = true;
        else spoiled = true;
    }

    /** @return true once, when a press begins to count */
    public boolean opens(double ticksLeft) {
        if (announced || ticksLeft > EARLY_TICKS) return false;
        announced = true;
        return !spoiled;
    }

    public boolean isOpen() {
        return announced && !spoiled && !caught;
    }

    public boolean isCaught() {
        return caught;
    }
}
