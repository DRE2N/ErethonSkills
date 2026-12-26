#ifndef HECATE_SCREEN_EDGE_GLSL
#define HECATE_SCREEN_EDGE_GLSL

// Aergia's line at the top of the screen (ScreenEdge) is centred and always equally long, whatever the size of the
// screen. This moves the text at its right end to the edge of the screen. The text is recognised by its exact colours,
// whose last two bits say how large the minimap in that corner is, 0 for none.
// Needs minecraft:globals.glsl.

const float EDGE_LINE = 625.0;
const float EDGE_MARGIN = 6.0;
// Atlas' minimap (atlas:minimap.fsh) on a screen 1080 pixels high: its radius, the gap above it and the room for the two
// lines below it, the region and the target. The room stays the same without a target, so that the text does not jump.
const vec3 EDGE_MINIMAP_RADIUS = vec3(84.0, 104.0, 130.0);
const float EDGE_MINIMAP_GAP = 22.0;
const float EDGE_MINIMAP_LINES = 9.0 + 52.0;

// How far to move a vertex, in GUI pixels.
vec2 edgeShift(vec4 color, mat4 projection) {
    ivec3 bytes = ivec3(color.rgb * 255.0 + 0.5);
    int rgb = (bytes.r << 16) | (bytes.g << 8) | bytes.b;
    int base = rgb & ~3;
    if (base != 0xFFFFF8 && base != 0xE8E1C8 && base != 0x8C9A98 && base != 0x0E1318) {
        return vec2(0.0);
    }
    float width = 2.0 / abs(projection[0][0]);
    vec2 shift = vec2((width - EDGE_LINE) * 0.5 - EDGE_MARGIN, 0.0);
    int minimap = rgb & 3;
    if (minimap > 0) {
        float unit = min(ScreenSize.y, ScreenSize.x * 9.0 / 16.0) / 1080.0;
        shift.y = (EDGE_MINIMAP_RADIUS[minimap - 1] * 2.0 + EDGE_MINIMAP_GAP + EDGE_MINIMAP_LINES) * unit * width / ScreenSize.x;
    }
    // Whole pixels, so that the letters stay sharp.
    return floor(shift);
}

#endif
