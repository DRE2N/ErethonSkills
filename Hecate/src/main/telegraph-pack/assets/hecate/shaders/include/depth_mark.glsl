#ifndef HECATE_DEPTH_MARK_GLSL
#define HECATE_DEPTH_MARK_GLSL

// Creatures and items leave a pattern in the lowest bits of their depth, so that post effects can tell them from the
// terrain. The difference is about a millimetre at 30 blocks.

const uint DEPTH_MARK_BITS = 255u;
// The flat light of skills leaves the same pattern with these bits turned. What lies behind it still counts.
const uint VEIL_BITS = 0x5Au;

uint depthPattern(ivec2 pixel) {
    uint h = uint(pixel.x) * 0x9E3779B1u ^ uint(pixel.y) * 0x85EBCA77u;
    h = (h ^ (h >> 15)) * 0x2C1B3C6Du;
    return (h ^ (h >> 13)) & DEPTH_MARK_BITS;
}

// Only ever moves away from the camera: whatever is drawn onto the same surface without a mark still passes the depth
// test. Everything that compares for equal depth has to use the mark as well.
float patternedDepth(float depth, uint pattern) {
#ifdef RENDERPEARL_DEPTH_IS_ZERO_TO_ONE
    uint bits = floatBitsToUint(depth);
    uint marked = (bits & ~DEPTH_MARK_BITS) | pattern;
    if (marked > bits) {
        marked -= DEPTH_MARK_BITS + 1u;
    }
    return depth < 0.0000001 ? depth : uintBitsToFloat(marked);
#else
    // The other depth range has no bits to spare.
    return depth;
#endif
}

float markedDepth(float depth, ivec2 pixel) {
    return patternedDepth(depth, depthPattern(pixel));
}

float veiledDepth(float depth, ivec2 pixel) {
    return patternedDepth(depth, depthPattern(pixel) ^ VEIL_BITS);
}

bool isMarked(float depth, ivec2 pixel) {
    return depth > 0.0 && (floatBitsToUint(depth) & DEPTH_MARK_BITS) == depthPattern(pixel);
}

bool isVeiled(float depth, ivec2 pixel) {
    return depth > 0.0 && (floatBitsToUint(depth) & DEPTH_MARK_BITS) == (depthPattern(pixel) ^ VEIL_BITS);
}

#endif
