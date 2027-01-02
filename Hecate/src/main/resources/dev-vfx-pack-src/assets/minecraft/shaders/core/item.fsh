#version 330
#extension GL_ARB_separate_shader_objects : require

// Based on Minecraft Java 26.4's item.fsh. Generated skill-VFX textures use a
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
    color = apply_fog(color, sphericalVertexDistance, cylindricalVertexDistance,
        FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart,
        FogRenderDistanceEnd, FogColor);
#ifdef OIT_ACCUMULATE
    color = sampleColorForAccumulation(color);
#endif
    return color;
}
#endif

// The models of skills carry the constant tint 255, 255, 251. Light dims it, but keeps the ratio.
bool isSkill(vec3 tint) {
    return tint.r > 0.05 && abs(tint.r - tint.g) < 0.0005 && abs(tint.b / tint.r - 251.0 / 255.0) < 0.0012;
}

// Skills that are close to the camera hide the fight from whoever uses them. They thin out there, most of all
// around the crosshair. From the outside, also in third person, they keep their full light.
float closeFade() {
    float near = 1.0 - smoothstep(1.2, 5.5, 1.0 / gl_FragCoord.w);
    vec2 aim = (gl_FragCoord.xy / ScreenSize - 0.5) * vec2(ScreenSize.x / ScreenSize.y, 1.0);
    float open = smoothstep(0.10, 0.55, length(aim * vec2(0.8, 1.0)));
    return mix(1.0, 0.10 + 0.42 * open, near);
}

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
    bool skill = isSkill(vertexColor.rgb);
    if (skill) {
        color.a *= closeFade();
    }
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    float depth = skill ? veiledDepth(gl_FragCoord.z, pixel) : markedDepth(gl_FragCoord.z, pixel);
#ifdef GLINT
    color.a = max(color.a, GlintAlpha);
#endif
#ifdef OIT_ALPHA_ONLY
    executeAlphaOnlyPhase(depth, color.a);
#else
    fragColor = calculateFinalColor(color);
#endif
#ifndef OIT
    gl_FragDepth = depth;
#endif
}
