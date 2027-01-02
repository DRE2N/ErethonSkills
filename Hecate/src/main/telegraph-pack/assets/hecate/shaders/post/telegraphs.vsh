#version 330
#extension GL_ARB_separate_shader_objects : require

// Reads what is the same for the whole frame once, instead of again for every pixel.

#include <minecraft:fullscreen_triangle.glsl>
#include <minecraft:globals.glsl>

uniform sampler2D MainSampler;

#include <hecate:shader_data.glsl>
#include <hecate:telegraph.glsl>

layout(location = 0) out vec2 texCoord;
// One bit for each block that holds a visible area.
layout(location = 1) flat out uint blocks;
layout(location = 2) flat out int foreign;
layout(location = 3) flat out vec4 view0;
layout(location = 4) flat out vec4 view1;
layout(location = 5) flat out vec4 view2;
layout(location = 6) flat out vec4 view3;
// Clear water relative to the camera. x: height of the surface, yz: middle, w: radius, 0 for a box.
layout(location = 7) flat out vec4 water;
layout(location = 8) flat out vec2 waterBox;
// How far the view gives way on a heavy blow. xy: shift, z: how much closer it gets, so that no edge shows.
layout(location = 9) flat out vec3 nudge;

// First slot of the data another effect keeps in the same rows. It runs later and hides them itself.
const int OTHER_DATA = 0xDEAD1A;
const int ATMOSPHERE_DATA = 0xA7305E;
// The water of a dungeon in those rows. If it is clear, people stand on blocks that nobody sees.
const int WATER_DATA = 0xA9A7E4;
const int WATER_CLEAR = 1 << 20;

void readWater() {
    int box = pixelValue(4, 0);
    if (pixelValue(9, 0) != WATER_DATA || (box & WATER_CLEAR) == 0) {
        return;
    }
    int form = pixelValue(3, 0);
    water.x = float((form >> 8) - 2048 - CameraBlockPos.y) + CameraOffset.y;
    water.yz = vec2(ivec2(pixelValue(1, 0), pixelValue(2, 0)) - 8388608 - CameraBlockPos.xz * 2) * 0.5 + CameraOffset.xz;
    water.w = float(form & 255) * 0.5;
    box &= WATER_CLEAR - 1;
    waterBox = vec2(float(box >> 8), float(box & 255)) * 0.5;
    if (water.x < 0.0) {
        foreign |= FOREIGN_WATER;
    }
}

void addNudge(int index) {
    Telegraph t;
    readPlace(index, t);
    readTime(index, t);
    readLook(index, t);
    // There within a tick, and back without swinging over.
    float amount = t.size.x / 1000.0 * smoothstep(0.0, 1.2, t.age) * (1.0 - smoothstep(1.2, 6.0, t.age));
    nudge += vec3(sin(t.yaw) * amount, 0.0, amount);
}

void main() {
    vec2 position = fullscreen_triangle_position();
    #ifdef RENDERPEARL_DEPTH_IS_ZERO_TO_ONE
    float z = 0.0;
    #else
    float z = -1.0;
    #endif
    gl_Position = vec4(position, z, 1.0);
    texCoord = position * 0.5 + 0.5;

    blocks = 0u;
    foreign = 0;
    water = vec4(0.0);
    waterBox = vec2(0.0);
    nudge = vec3(0.0);
    mat4 view = mat4(1.0);
    if (textureSize(MainSampler, 0).x >= 256) {
        bool other = pixelValue(0, 0) == OTHER_DATA;
        if (other || pixelValue(126, 1) == ATMOSPHERE_DATA) {
            foreign |= FOREIGN_ROWS;
        }
        if (other) {
            readWater();
        }
        for (int i = 0; i < MAX_TELEGRAPHS; i++) {
            if (!isActive(i)) {
                continue;
            }
            if (isNudge(i)) {
                addNudge(i);
            } else {
                blocks |= 1u << i;
            }
        }
        view = readInverseView();
    }
    // Several blows at once are not stronger than the strongest one alone.
    nudge.z = min(nudge.z, 0.007);
    nudge.x = clamp(nudge.x, -nudge.z, nudge.z);
    view0 = view[0];
    view1 = view[1];
    view2 = view[2];
    view3 = view[3];
}
