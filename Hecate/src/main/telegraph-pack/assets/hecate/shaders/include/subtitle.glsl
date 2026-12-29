#ifndef HECATE_SUBTITLE_GLSL
#define HECATE_SUBTITLE_GLSL

// Subtitles of QuestsXL's cutscenes (CutsceneSubtitle) sit in the action bar. This enlarges them by one step of the GUI
// scale, which keeps the pixels even, and centers them on the bottom bar of the letterbox. The text is recognised by
// where it is and by the last three bits of its color channels.
// Needs minecraft:globals.glsl.

const ivec3 SUBTITLE_MARK = ivec3(3, 1, 6);
// The baseline above the bottom of the screen: 72 for the action bar, 49 lower through the font, 7 for the letters.
const float SUBTITLE_BASELINE = 16.0;
const float SUBTITLE_CAPITALS = 7.0;
// The middle of the bottom bar in questsxl:misc/cinematic_239, as a share of the screen height.
const float SUBTITLE_CENTER = 16.5 / 256.0;
// Room for a long line, in text pixels. Lines stay as they are if a larger one would not fit.
const float SUBTITLE_LINE = 340.0;

// How far to move a vertex, in GUI pixels.
vec2 subtitleShift(vec4 color, vec2 position, mat4 projection) {
    if ((ivec3(color.rgb * 255.0 + 0.5) & 7) != SUBTITLE_MARK) {
        return vec2(0.0);
    }
    vec2 size = 2.0 / abs(vec2(projection[0][0], projection[1][1]));
    // The client rounds the size of the screen up before it places text.
    vec2 whole = ceil(size - 0.01);
    float above = whole.y - position.y;
    if (above < 4.0 || above > 32.0) {
        return vec2(0.0);
    }
    float scale = ScreenSize.x / size.x;
    float larger = floor(scale + 0.5) + 1.0;
    if (SUBTITLE_LINE * larger > ScreenSize.x) {
        larger -= 1.0;
    }
    vec2 anchor = vec2(floor(whole.x * 0.5), whole.y - SUBTITLE_BASELINE);
    vec2 target = floor(vec2(ScreenSize.x * 0.5, ScreenSize.y * (1.0 - SUBTITLE_CENTER) + SUBTITLE_CAPITALS * larger * 0.5) + 0.5);
    return (target + (position - anchor) * larger) / scale - position;
}

#endif
