package de.erethon.hecate.combat;

import org.jetbrains.annotations.NotNull;

import java.util.function.LongSupplier;

/**
 * Remembers the last skill pressed shortly before its cooldown ended and casts it once it is ready.
 * Times are in milliseconds, like skill cooldowns.
 */
public final class InputBuffer {

    /** Cooldowns can end between two ticks, and a slow server ticks late. */
    private static final long GRACE_MILLIS = 150;

    private LongSupplier remaining;
    private Runnable cast;
    private long expiresAt;

    /**
     * @param remaining the time until the skill is ready, asked again every tick
     * @return true if the press came early enough to be remembered; it replaces an older one
     */
    public boolean offer(long now, long window, @NotNull LongSupplier remaining, @NotNull Runnable cast) {
        long left = remaining.getAsLong();
        if (left <= 0 || left > window) {
            return false;
        }
        this.remaining = remaining;
        this.cast = cast;
        this.expiresAt = now + left + GRACE_MILLIS;
        return true;
    }

    /** Called once per server tick. */
    public void tick(long now) {
        if (cast == null) {
            return;
        }
        if (now > expiresAt) {
            clear();
        } else if (remaining.getAsLong() <= 0) {
            Runnable ready = cast;
            clear();
            ready.run();
        }
    }

    public void clear() {
        remaining = null;
        cast = null;
    }
}
