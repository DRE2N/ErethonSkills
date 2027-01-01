package de.erethon.spellbook.spells.vfx;

/**
 * How many skill displays one viewer is sent. Decoration is refused first, which leaves room for what tells a player
 * something when a fight gets crowded.
 */
final class DisplayBudget {

    /**
     * @param alive how many displays a viewer has at once
     * @param fresh how many of them may be new in one tick
     */
    record Limits(int alive, int fresh) {

        /** The share of both that decoration may use up. */
        private static final double DECORATION = 0.75;

        int alive(boolean decoration) {
            return decoration ? (int) (alive * DECORATION) : alive;
        }

        int fresh(boolean decoration) {
            return decoration ? (int) (fresh * DECORATION) : fresh;
        }
    }

    private int alive;
    private int fresh;

    /** @return whether the viewer gets one more. It counts until {@link #release()} */
    boolean admit(Limits limits, boolean decoration) {
        if (alive >= limits.alive(decoration) || fresh >= limits.fresh(decoration)) return false;
        alive++;
        fresh++;
        return true;
    }

    void release() {
        if (alive > 0) alive--;
    }

    void nextTick() {
        fresh = 0;
    }

    /** For a viewer whose client lost everything it was shown. */
    void clear() {
        alive = 0;
        fresh = 0;
    }
}
