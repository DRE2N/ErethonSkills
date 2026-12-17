#version 330
#extension GL_ARB_separate_shader_objects : require

// Based on Minecraft Java 26.3's item.fsh. Generated skill-VFX textures use a
// near-white marker; per-effect color comes from the item's constant tint.
// Every other item follows the vanilla path.
#include <minecraft:globals.glsl>
#include <minecraft:fog.glsl>
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:oit.glsl>
#include <hecate:depth_mark.glsl>

uniform sampler2D Sampler0;
#ifdef GLINT
uniform sampler2D GlintSampler;
#endif

#ifndef OIT_ALPHA_ONLY
layout(location = 0) in float sphericalVertexDistance;
layout(location = 1) in float cylindricalVertexDistance;
#endif
layout(location = 2) in vec4 vertexColor;
#ifndef OIT_ALPHA_ONLY
layout(location = 3) in vec4 lightMapColor;
layout(location = 4) in vec4 overlayColor;
#endif
layout(location = 5) in vec2 texCoord0;
#ifdef GLINT
layout(location = 6) in vec2 texCoordGlint;
#endif

#ifndef OIT_ALPHA_ONLY
layout(location = 0) out vec4 fragColor;

vec4 calculateFinalColor(vec4 color) {
    color.rgb = mix(overlayColor.rgb, color.rgb, overlayColor.a);
    color *= lightMapColor;
#ifdef GLINT
    vec4 glintColor = GlintAlpha * texture(GlintSampler, texCoordGlint);
    color.rgb += glintColor.rgb * glintColor.rgb;
#endif
#ifdef OIT_ACCUMULATE
    color = sampleColorForAccumulation(color);
    vec4 fogColor = vec4(FogColor.rgb * color.a, FogColor.a);
#else
    vec4 fogColor = FogColor;
#endif
    return apply_fog(color, sphericalVertexDistance, cylindricalVertexDistance,
        FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart,
        FogRenderDistanceEnd, fogColor);
}
#endif

void main() {
    vec4 color = texture(Sampler0, texCoord0);
    // The generator assigns this marker to generated textures, while its item
    // model supplies the actual RGB tint through vertexColor.
    vec3 vfxMarker = vec3(250.0, 249.0, 247.0) / 255.0;
    if (distance(color.rgb, vfxMarker) < 0.008) {
        float seconds = GameTime * 1200.0;
        color.rgb = vec3(0.96 + 0.04 * sin(seconds * 5.0));
    }
#ifdef ALPHA_CUTOUT
    if (color.a < ALPHA_CUTOUT) discard;
#endif
    color *= vertexColor * ColorModulator;
#ifdef GLINT
    color.a = max(color.a, GlintAlpha);
#endif
#ifdef OIT_ALPHA_ONLY
    executeAlphaOnlyPhase(markedDepth(gl_FragCoord.z, ivec2(gl_FragCoord.xy)), color.a);
#else
    fragColor = calculateFinalColor(color);
#endif
#ifndef OIT
    gl_FragDepth = markedDepth(gl_FragCoord.z, ivec2(gl_FragCoord.xy));
#endif
}
