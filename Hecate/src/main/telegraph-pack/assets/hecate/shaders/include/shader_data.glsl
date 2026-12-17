#ifndef HECATE_SHADER_DATA_GLSL
#define HECATE_SHADER_DATA_GLSL

// Reads the values the text shader writes into the top rows of the frame.
// Include after minecraft:globals.glsl; needs MainSampler.

// Other effects share the first rows. The last one belongs to the telegraphs alone.
const int SHARED_ROWS = 5;
const int DATA_ROWS = 6;
// The rows below belong to the minimap and the full map, which run last and hide them.
const int MINIMAP_ROW = 6;
const int LAST_ROW = 9;
const int MINIMAP_DATA = 0x3A7D21;
const int MAP_DATA = 0x3A7D31;

int pixelValue(int x, int row) {
    ivec3 b = ivec3(texelFetch(MainSampler, ivec2(x, textureSize(MainSampler, 0).y - 1 - row), 0).rgb * 255.0 + 0.5);
    return (b.r << 16) | (b.g << 8) | b.b;
}

float pixelFloat(int x, int row) {
    return uintBitsToFloat((uint(pixelValue(x, row)) << 8) | uint(pixelValue(x + 1, row) & 255));
}

bool isMapData(ivec2 pixel) {
    int row = textureSize(MainSampler, 0).y - 1 - pixel.y;
    return row >= MINIMAP_ROW && row <= LAST_ROW && pixel.x < 256
            && (row == MINIMAP_ROW && pixelValue(0, row) == MINIMAP_DATA || pixelValue(0, MINIMAP_ROW + 1) == MAP_DATA);
}

mat4 readInverseView() {
    mat4 result;
    for (int i = 0; i < 16; i++) {
        result[i / 4][i % 4] = pixelFloat(i * 2, 2);
    }
    return result;
}

// Position relative to the camera. Depth is reversed: 1 is near, 0 is infinitely far.
vec3 sceneOffset(mat4 inverseView, vec2 uv, float depth) {
    vec4 p = inverseView * vec4(uv * 2.0 - 1.0, depth, 1.0);
    return p.xyz / p.w;
}

// Start ticks only count one day.
float ticksSince(int start) {
    float age = mod(GameTime * 24000.0 - float(start) + 24000.0, 24000.0);
    // A start slightly ahead of the client clock wraps to almost a full day.
    return age > 23000.0 ? 0.0 : age;
}

#endif
