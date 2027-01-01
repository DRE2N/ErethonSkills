package de.erethon.spellbook.spells.vfx;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Sorts viewers into squares once, so that finding those near a place reads a few squares instead of everyone.
 * It may also return viewers who are a little farther away than the range: the caller still measures.
 */
final class ViewerGrid<V> {

    private final double size;
    private final Map<Long, List<V>> squares = new HashMap<>();
    /** Effects come in bursts at one place, which then share one search. */
    private final Map<Long, List<V>> found = new HashMap<>();

    /** @param range how far away viewers are looked for, which is also how wide a square is */
    ViewerGrid(double range) {
        this.size = Math.max(1, range);
    }

    void add(V viewer, double x, double z) {
        squares.computeIfAbsent(key(square(x), square(z)), ignored -> new ArrayList<>()).add(viewer);
        found.clear();
    }

    /** Everyone within the range of this place. The list is shared and must not be changed. */
    List<V> near(double x, double z) {
        int squareX = square(x);
        int squareZ = square(z);
        return found.computeIfAbsent(key(squareX, squareZ), middle -> {
            List<V> around = new ArrayList<>();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    List<V> there = squares.get(key(squareX + dx, squareZ + dz));
                    if (there != null) around.addAll(there);
                }
            }
            return around;
        });
    }

    private int square(double coordinate) {
        return (int) Math.floor(coordinate / size);
    }

    private static long key(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }
}
