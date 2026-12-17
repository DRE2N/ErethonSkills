package de.erethon.hecate.hint;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** Spaces out the hints of one player, so that several first times at once do not turn into a wall of text. */
final class HintQueue {

    /** Seconds between two hints. */
    static final int PAUSE = 20;
    /** A hint that waited longer than this no longer fits what the player is doing. It comes up again next time. */
    static final int EXPIRY = 120;

    private record Entry(Hint hint, long since) {}

    private final List<Entry> waiting = new ArrayList<>();
    private long nextAt;

    void offer(Hint hint, long second) {
        if (waiting.stream().noneMatch(entry -> entry.hint() == hint)) {
            waiting.add(new Entry(hint, second));
        }
    }

    void remove(Hint hint) {
        waiting.removeIf(entry -> entry.hint() == hint);
    }

    /** Whether nothing is waiting and the pause after the last hint is over. */
    boolean isFinished(long second) {
        return waiting.isEmpty() && second >= nextAt;
    }

    /** @return the hint to show now. While fighting only hints about the fight come through. */
    @Nullable Hint poll(long second, boolean fighting) {
        waiting.removeIf(entry -> second - entry.since() > EXPIRY);
        if (second < nextAt) {
            return null;
        }
        for (Iterator<Entry> iterator = waiting.iterator(); iterator.hasNext(); ) {
            Hint hint = iterator.next().hint();
            if (fighting && !hint.isCombat()) {
                continue;
            }
            iterator.remove();
            nextAt = second + PAUSE;
            return hint;
        }
        return null;
    }
}
