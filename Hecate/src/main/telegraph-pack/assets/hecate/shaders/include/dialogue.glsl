#ifndef HECATE_DIALOGUE_GLSL
#define HECATE_DIALOGUE_GLSL

// The dialogue panel of QuestsXL (DialogueLayout) sits in the action bar. The colors of its texts are no colors: the
// upper five bits of the three channels hold an ink (3 bits) and the tick at which the text appears (12 bits). The
// letters then fade in from the left edge of the panel to the right on the clock of the client, so the server sends
// every line only once. Recognised by the last three bits of the channels and by where the text is.
// Needs minecraft:globals.glsl.

const ivec3 DIALOGUE_MARK = ivec3(1, 3, 5);
const float DIALOGUE_WIDTH = 360.0;
const float DIALOGUE_HEIGHT = 172.0;
const int DIALOGUE_ART = 7;
const float DIALOGUE_TICKS = 4096.0;
// GUI pixels in one tick. DialogueLayout.PACE has the same number.
const float DIALOGUE_PACE = 11.0;
const float DIALOGUE_ART_PACE = 72.0;
const float DIALOGUE_SOFT = 22.0;
const vec3 DIALOGUE_INKS[8] = vec3[8](
        vec3(241.0, 236.0, 226.0) / 255.0, vec3(240.0, 200.0, 120.0) / 255.0, vec3(195.0, 201.0, 200.0) / 255.0, vec3(1.0),
        vec3(224.0, 122.0, 95.0) / 255.0, vec3(128.0, 217.0, 169.0) / 255.0, vec3(143.0, 184.0, 222.0) / 255.0, vec3(1.0));

void dialogueVertex(vec4 color, vec2 position, mat4 projection, inout vec4 tint) {
    ivec3 bytes = ivec3(color.rgb * 255.0 + 0.5);
    if ((bytes & 7) != DIALOGUE_MARK) {
        return;
    }
    // The client rounds the size of the screen up before it places text.
    vec2 whole = ceil(2.0 / abs(vec2(projection[0][0], projection[1][1])) - 0.01);
    float x = position.x - floor((whole.x - DIALOGUE_WIDTH) * 0.5);
    if (x < -4.0 || x > DIALOGUE_WIDTH + 4.0 || whole.y - position.y > DIALOGUE_HEIGHT) {
        return;
    }
    ivec3 parts = bytes >> 3;
    int bits = (parts.r << 10) | (parts.g << 5) | parts.b;
    int ink = bits >> 12;
    float age = mod(GameTime * 24000.0 - float(bits & 4095), DIALOGUE_TICKS);
    // Not there yet
    if (age > DIALOGUE_TICKS - 600.0) {
        age -= DIALOGUE_TICKS;
    }
    float reached = age * (ink == DIALOGUE_ART ? DIALOGUE_ART_PACE : DIALOGUE_PACE);
    float soft = ink == DIALOGUE_ART ? 90.0 : DIALOGUE_SOFT;
    tint = vec4(DIALOGUE_INKS[ink], color.a * smoothstep(0.0, soft, reached - x));
}

#endif
