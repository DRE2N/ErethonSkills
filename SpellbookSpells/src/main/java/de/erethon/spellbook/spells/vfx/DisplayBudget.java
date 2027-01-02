package de.erethon.spellbook.spells.vfx;

/**
 * How many skill displays one viewer is sent. When a fight gets crowded, decoration and what allies do are refused first,
 * which leaves room for what tells a player something: their own skills and those of enemies.
 */
final class DisplayBudget {

    /**
     * @param alive how many displays a viewer has at once
     * @param fresh how many of them may be new in one tick
     */
    record Limits(int alive, int fresh) {

        int alive(Rank rank) {
            return (int) (alive * rank.share);
        }

        int fresh(Rank rank) {
            return (int) (fresh * rank.share);
        }
    }

    /** What a display is to a viewer. Each rank is refused once this share of the limits is used up. */
    enum Rank {
        IMPORTANT(1),
        DECORATION(0.75),
        ALLIED(0.6),
        ALLIED_DECORATION(0.35);

        private final double share;

        Rank(double share) {
            this.share = share;
        }

        static Rank of(boolean allied, boolean decoration) {
            return allied ? decoration ? ALLIED_DECORATION : ALLIED : decoration ? DECORATION : IMPORTANT;
        }

        /** @param most of something else that only has one limit */
        int of(int most) {
            return (int) (most * share);
        }
    }

    private int alive;
    private int fresh;

    /** @return whether the viewer gets one more. It counts until {@link #release()} */
    boolean admit(Limits limits, Rank rank) {
        if (alive >= limits.alive(rank) || fresh >= limits.fresh(rank)) return false;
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
