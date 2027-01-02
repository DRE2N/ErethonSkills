package de.erethon.spellbook.aoe.telegraph;

/** The numbers the telegraph shader reads. Has to match telegraph.glsl in the Hecate pack. */
final class TelegraphData {

    static final int MAX_TELEGRAPHS = 32;
    static final int MATRIX_SLOT = 511;
    /** The displays float this far above the spot they mark, where clients draw them no matter which chunks are loaded. */
    static final int ANCHOR_HEIGHT = 4096;

    static final int CIRCLE = 0, RECTANGLE = 1, CONE = 2;
    /** No area at all: it moves the view of the player. */
    static final int NUDGE = 3;
    static final int DANGER = 1, STRIKE = 2, TIMER = 4, DIRECTIONAL = 8, GATHER = 16;

    static final int NONE = 0xFFFFFF;
    /** Longer areas count as endless for the shader, the server ends them. */
    static final int MAX_TICKS = 4094;

    /** Its pixel tells the shader that the position next to it counts. */
    static final int RIDER_MARK = 0x5AC3E9;

    private static final int FIRST_SLOT = 512;
    private static final int SLOTS = 16;
    private static final int HEADER_MARK = 0xE7;
    /** The volume takes the bits of the flags above the others. */
    static final int VOLUME_SHIFT = 5;
    private static final int FOOTER_MARK = 0x7E3C;

    private TelegraphData() {
    }

    /** The lower bits of a volume belong to the flags. The shape only needs two of its four bits, the others take the rest. */
    static int volumeFlags(TelegraphVolume volume) {
        return (volume.ordinal() & 7) << VOLUME_SHIFT;
    }

    static int volumeShape(TelegraphVolume volume) {
        return volume.ordinal() >> 3 << 2;
    }

    /**
     * The style only has four bits. Circles do not need a second size, so for them its whole blocks carry the rest.
     */
    private static double secondSize(int shape, int style, double sizeB) {
        return (shape & 3) == CIRCLE ? style >> 4 : sizeB;
    }

    /** Pairs of slot and value. Start and end are game times, negative for none. Angles are in radians, sizes in blocks. */
    static int[] encode(int block, int shape, int style, int flags, long start, int charge, int total,
                        double sizeA, double sizeB, double height, double inner, double yaw, double halfAngle,
                        int primary, int secondary, long end, int seed) {
        int first = FIRST_SLOT + block * SLOTS;
        int turn = (int) Math.floorMod(Math.round(yaw / (2 * Math.PI) * 4096), 4096L);
        int opening = (int) Math.round(Math.clamp(halfAngle / Math.PI, 0.0, 1.0) * 4095);
        return new int[]{
                first, NONE, // Its pixels carry the position, not the colour.
                first + 6, HEADER_MARK << 16 | shape << 12 | (style & 15) << 8 | flags,
                first + 7, start < 0 ? NONE : clock(start),
                first + 8, Math.clamp(charge, 0, MAX_TICKS) << 12 | (total < 0 || total > MAX_TICKS ? 4095 : total),
                first + 9, fixed(sizeA) << 12 | fixed(secondSize(shape, style, sizeB)),
                first + 10, fixed(height) << 12 | fixed(inner),
                first + 11, turn << 12 | opening,
                first + 12, primary & 0xFFFFFF,
                first + 13, secondary & 0xFFFFFF,
                first + 14, end < 0 ? NONE : clock(end),
                first + 15, FOOTER_MARK << 8 | seed & 255,
                MATRIX_SLOT, NONE
        };
    }

    /**
     * The slot of a block for a display that rides on the creature the area follows. Its horizontal position replaces
     * the one of the block, because clients move riders exactly with the creature.
     */
    static int[] encodeRider(int block) {
        return new int[]{FIRST_SLOT + block * SLOTS + 1, RIDER_MARK};
    }

    /** The shader clock only counts one day. */
    private static int clock(long gameTime) {
        return (int) Math.floorMod(gameTime, 24000L);
    }

    /**
     * @param side from -1 for left to 1 for right, as the player looks
     * @param size the share of the view by which it moves, which is far smaller than a block
     */
    static int[] encodeNudge(int block, double side, double size, long start, int ticks) {
        return encode(block, NUDGE, 0, 0, start, 0, ticks, size * 1000, 0, 0, 0, Math.asin(Math.clamp(side, -1, 1)), 0, 0, 0, -1, 0);
    }

    private static int fixed(double blocks) {
        return Math.clamp(Math.round(blocks * 32), 0, 4095);
    }
}
