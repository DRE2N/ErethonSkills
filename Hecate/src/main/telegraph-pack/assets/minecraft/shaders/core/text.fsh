#version 330
#extension GL_ARB_separate_shader_objects : require

#ifdef AFFECTED_BY_FOG_AND_LIGHT
#include <minecraft:fog.glsl>
#endif

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:oit.glsl>

uniform sampler2D Sampler0;

#ifdef AFFECTED_BY_FOG_AND_LIGHT
layout(location = 0) in float sphericalVertexDistance;
layout(location = 1) in float cylindricalVertexDistance;
#endif

layout(location = 2) in vec4 vertexColor;
layout(location = 3) in vec2 texCoord0;

// GUI text and see-through text in the world share one variant. The vertex shader tells them apart by the projection:
// combat HUD glyphs only exist in the GUI, shader data glyphs only in the world.
#ifndef AFFECTED_BY_FOG_AND_LIGHT
#define GUI_OR_SEE_THROUGH
#ifndef IS_GRAYSCALE
#define SHADER_DATA
#endif
#endif
#ifdef SHADER_DATA
layout(location = 4) flat in vec4 shaderData;
layout(location = 5) flat in vec4 shaderDataRow0;
layout(location = 6) flat in vec4 shaderDataRow1;
layout(location = 7) flat in vec4 shaderDataRow2;
layout(location = 8) flat in vec4 shaderDataRow3;
layout(location = 9) in float shaderDataPixel;
#endif
// Combat HUD glyphs in the action bar, see hecate:combat_hud.glsl.
#ifdef GUI_OR_SEE_THROUGH
#include <minecraft:globals.glsl>
layout(location = 10) flat in vec4 hudData;
layout(location = 11) in vec2 hudLocal;
layout(location = 12) flat in float guiText;
layout(location = 13) in vec2 glyphCorner; // 0 to 1 across the glyph
#include <hecate:combat_hud.glsl>
// Where the vertex shader puts the shader data, from the top left corner.
const float DATA_WIDTH = 256.0;
const float DATA_ROWS = 10.0;

// Font textures use nearest filtering. TrueType fonts are rasterised larger than
// they are drawn, so plain sampling drops whole texel rows and strokes look
// broken. When a glyph is scaled down, average the texels under the pixel instead.
// Only those of the glyph itself: the texel between two glyphs in the font texture is
// never cleared by the client, and the next glyph follows right behind it.
vec4 guiGlyph(vec2 uv, vec2 footprint, vec2 cornerStep) {
    if (max(footprint.x, footprint.y) <= 1.01) {
        return texture(Sampler0, uv);
    }
    vec2 texel = uv * vec2(textureSize(Sampler0, 0));
    vec2 size = footprint / max(cornerStep, vec2(1e-6));
    vec2 first = floor(texel - glyphCorner * size + 0.5);
    vec2 last = max(first, floor(texel + (1.0 - glyphCorner) * size + 0.5) - 1.0);
    vec4 sum = vec4(0.0);
    for (int y = 0; y < 4; y++) {
        for (int x = 0; x < 4; x++) {
            vec2 offset = ((vec2(x, y) + 0.5) / 4.0 - 0.5) * footprint;
            sum += texelFetch(Sampler0, ivec2(clamp(floor(texel + offset), first, last)), 0);
        }
    }
    return sum / 16.0;
}
#endif

#ifndef OIT_ALPHA_ONLY
layout(location = 0) out vec4 fragColor;
#endif

vec4 calculateFinalColor(vec4 color) {
    #ifdef AFFECTED_BY_FOG_AND_LIGHT
    color = apply_fog(color, sphericalVertexDistance, cylindricalVertexDistance, FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, FogColor);
    #endif

    #ifdef OIT_ACCUMULATE
    color = sampleColorForAccumulation(color);
    #endif

    return color;
}

void main() {
    #ifdef GUI_OR_SEE_THROUGH
    // Derivatives before any branch.
    vec2 texelUv = texCoord0 * vec2(textureSize(Sampler0, 0));
    vec2 footprint = abs(dFdx(texelUv)) + abs(dFdy(texelUv));
    vec2 cornerStep = abs(dFdx(glyphCorner)) + abs(dFdy(glyphCorner));
    #endif

    #if defined(SHADER_DATA) && !defined(OIT_ALPHA_ONLY)
    bool riderMark = shaderData.a > 2.5 && shaderDataPixel >= 4.0;
    if (shaderData.a > 1.5 && !riderMark) {
        // Each float takes two pixels: the upper 24 bits, then the lower 8.
        int index = clamp(int(floor(shaderDataPixel)), 0, 31);
        int element = index / 2;
        vec4 row = element < 4 ? shaderDataRow0 : element < 8 ? shaderDataRow1 : element < 12 ? shaderDataRow2 : shaderDataRow3;
        uint bits = floatBitsToUint(row[element % 4]);
        uint part = index % 2 == 0 ? bits >> 8 : bits & 255u;
        fragColor = vec4(float((part >> 16) & 255u), float((part >> 8) & 255u), float(part & 255u), 255.0) / 255.0;
        return;
    }
    if (shaderData.a > 0.5) {
        fragColor = vec4(shaderData.rgb, 1.0);
        return;
    }
    #endif

    #ifdef GUI_OR_SEE_THROUGH
    // Name tags and other see-through text in the world must not cover the shader data, or the maps flicker.
    if (guiText < 0.5 && gl_FragCoord.x < DATA_WIDTH && ScreenSize.y - gl_FragCoord.y < DATA_ROWS) {
        discard;
    }
    #endif

    #if defined(GUI_OR_SEE_THROUGH) && !defined(OIT_ALPHA_ONLY)
    if (hudData.a > 0.5) {
        vec4 hud = hudFragment(hudData, hudLocal, texCoord0);
        hud.a *= vertexColor.a;
        if (hud.a < 0.02) {
            discard;
        }
        fragColor = hud;
        return;
    }
    #endif

    #ifdef GUI_OR_SEE_THROUGH
    bool scaledDown = guiText > 0.5 && max(footprint.x, footprint.y) > 1.01;
    vec4 texColor = scaledDown ? guiGlyph(texCoord0, footprint, cornerStep) : texture(Sampler0, texCoord0);
    float cutoff = scaledDown ? 0.02 : 0.1;
    #else
    vec4 texColor = texture(Sampler0, texCoord0);
    float cutoff = 0.1;
    #endif
    #ifdef IS_GRAYSCALE
    texColor = texColor.rrrr;
    #endif

    vec4 color = texColor * vertexColor * ColorModulator;

    if (color.a < cutoff) {
        discard;
    }

    #ifdef OIT_ALPHA_ONLY
    executeAlphaOnlyPhase(gl_FragCoord.z, color.a);
    #else
    fragColor = calculateFinalColor(color);
    #endif
}
