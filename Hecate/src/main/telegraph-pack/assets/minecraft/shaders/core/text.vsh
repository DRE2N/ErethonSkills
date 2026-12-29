#version 330
#extension GL_ARB_separate_shader_objects : require

#ifdef AFFECTED_BY_FOG_AND_LIGHT
#include <minecraft:fog.glsl>
#include <minecraft:sample_lightmap.glsl>
#endif

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>

// The client has no channel for custom shader values, so see-through glyphs with a marker texel carry them instead of
// text. Each one writes its colour into a slot in the top rows of the frame, where a post effect reads and hides it.
//   slots 0-510      rows 0 and 1
//   slot 511         row 2, inverse view matrix as 32 pixels
//   slots 512-1023   rows 3 and 4, blocks of 16; the first slot of a block writes the camera-relative position of the
//                    display over 6 pixels, so moving displays stay smooth
//   second of each   row 5, blocks of 8: x and z of a display that rides on a creature over 4 pixels, then its colour
//   slots 1024-1278  row 6, the minimap
//   slot 1279        row 6 from pixel 224, inverse view matrix again. Effects clean up row 2 before the minimap runs
//   slots 1280-2047  rows 7 to 9, the full map
// GUI text and see-through text in the world share one variant. The vertex shader tells them apart by the projection:
// combat HUD glyphs only exist in the GUI, shader data glyphs only in the world.
#ifndef AFFECTED_BY_FOG_AND_LIGHT
#define GUI_OR_SEE_THROUGH
#ifndef IS_GRAYSCALE
#define SHADER_DATA
#endif
#endif
#ifdef SHADER_DATA
layout(location = 4) flat out vec4 shaderData;
layout(location = 5) flat out vec4 shaderDataRow0;
layout(location = 6) flat out vec4 shaderDataRow1;
layout(location = 7) flat out vec4 shaderDataRow2;
layout(location = 8) flat out vec4 shaderDataRow3;
layout(location = 9) out float shaderDataPixel;
#endif
// Combat HUD glyphs in the action bar, see hecate:combat_hud.glsl.
#ifdef GUI_OR_SEE_THROUGH
#include <minecraft:globals.glsl>
uniform sampler2D Sampler0;
layout(location = 10) flat out vec4 hudData;
layout(location = 11) out vec2 hudLocal;
layout(location = 12) flat out float guiText;
layout(location = 13) out vec2 glyphCorner;
#include <hecate:combat_hud.glsl>
#include <hecate:screen_edge.glsl>
#include <hecate:subtitle.glsl>
#include <hecate:dialogue.glsl>
#endif

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
#ifdef AFFECTED_BY_FOG_AND_LIGHT
layout(location = 3) in ivec2 UV2;
#endif

#ifdef AFFECTED_BY_FOG_AND_LIGHT
uniform sampler2D Sampler2;
layout(location = 0) out float sphericalVertexDistance;
layout(location = 1) out float cylindricalVertexDistance;
#endif

layout(location = 2) out vec4 vertexColor;
layout(location = 3) out vec2 texCoord0;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);

#ifdef AFFECTED_BY_FOG_AND_LIGHT
    sphericalVertexDistance = fog_spherical_distance(Position);
    cylindricalVertexDistance = fog_cylindrical_distance(Position);
    vertexColor = Color * sample_lightmap(Sampler2, UV2);
#else
    vertexColor = Color;
#endif
    texCoord0 = UV0;
#ifdef GUI_OR_SEE_THROUGH
    // The GUI projection is orthographic, the world's is not.
    bool gui = ProjMat[2][3] == 0.0;
    guiText = gui ? 1.0 : 0.0;
    // Glyph UVs sit a hair inside the glyph's texels, which tells the corners apart.
    glyphCorner = step(0.5, fract(UV0 * vec2(textureSize(Sampler0, 0))));
    hudData = vec4(0.0);
    hudLocal = vec2(0.0);
    if (gui) {
        hudVertex(UV0, Color, hudData, hudLocal, vertexColor);
        dialogueVertex(Color, Position.xy, ProjMat, vertexColor);
        vec2 shift = edgeShift(Color, ProjMat) + subtitleShift(Color, Position.xy, ProjMat);
        gl_Position.xy += shift * vec2(ProjMat[0][0], ProjMat[1][1]);
    }
#endif

#ifdef SHADER_DATA
    shaderData = vec4(0.0);
    shaderDataRow0 = vec4(0.0);
    shaderDataRow1 = vec4(0.0);
    shaderDataRow2 = vec4(0.0);
    shaderDataRow3 = vec4(0.0);
    shaderDataPixel = 0.0;

    vec2 glyphTexel = UV0 * vec2(textureSize(Sampler0, 0));
    ivec4 marker = ivec4(texelFetch(Sampler0, ivec2(floor(glyphTexel)), 0) * 255.0 + 0.5);
    if (!gui && marker.r == 215 && marker.a == 253 && marker.b < 8) {
        int slot = marker.g + marker.b * 256;
        bool minimapMatrixSlot = slot == 1279;
        bool matrixSlot = slot == 511 || minimapMatrixSlot;
        bool anchorSlot = slot >= 512 && slot < 1024 && slot % 16 == 0;
        bool riderSlot = slot >= 512 && slot < 1024 && slot % 16 == 1;
        float row = riderSlot ? 5.0 : matrixSlot ? (minimapMatrixSlot ? 6.0 : 2.0) : slot >= 1024 ? float(slot / 256 + 2) : float(slot / 256 + (slot >= 512 ? 1 : 0));
        float width = matrixSlot ? 32.0 : anchorSlot ? 6.0 : riderSlot ? 5.0 : 1.0;
        vec2 corner = step(0.5, fract(glyphTexel));
        vec2 pixel = vec2(minimapMatrixSlot ? 224.0 : matrixSlot ? 0.0 : riderSlot ? float((slot - 512) / 16 * 8) : float(slot % 256), row) + corner * vec2(width, 1.0);
        gl_Position = vec4(pixel.x / ScreenSize.x * 2.0 - 1.0, 1.0 - pixel.y / ScreenSize.y * 2.0, 0.5, 1.0);
        shaderData = vec4(Color.rgb, riderSlot ? 3.0 : matrixSlot || anchorSlot ? 2.0 : 1.0);
        shaderDataPixel = corner.x * width;
        if (anchorSlot) {
            shaderDataRow0 = vec4(Position, 0.0);
        }
        if (riderSlot) {
            shaderDataRow0 = vec4(Position.xz, 0.0, 0.0);
        }
        if (matrixSlot) {
            mat4 view = ProjMat * ModelViewMat;
#ifndef RENDERPEARL_DEPTH_IS_ZERO_TO_ONE
            view = mat4(1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 0.5, 0.0, 0.0, 0.0, 0.5, 1.0) * view;
#endif
            mat4 inverseView = inverse(view);
            shaderDataRow0 = inverseView[0];
            shaderDataRow1 = inverseView[1];
            shaderDataRow2 = inverseView[2];
            shaderDataRow3 = inverseView[3];
        }
    }
#endif
}
