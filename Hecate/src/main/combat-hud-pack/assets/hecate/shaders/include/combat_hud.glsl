#ifndef HECATE_COMBAT_HUD_GLSL
#define HECATE_COMBAT_HUD_GLSL

// Combat HUD glyphs in the action bar. Their text colour carries values instead of a tint, and the
// shader animates from them on its own clock, so the server only resends when a value changes.
// A glyph is recognised by marker texels in its four corners: red 215, blue 8, alpha 253, and the
// kind in green. Texels with alpha 250 mark the area the shader paints.
//   1 health bar     red: fill 0-255
//   2 energy bar     red: fill 0-255, green and blue: bar colour as RGB 565
//   3 health change  red: fill, green: fill before the change, blue: tick of the change modulo 256
//   4 energy change  as 3
//   5 cooldown       24 bits: tick it ends modulo 24000 (15 bits), then its length in 10 tick steps
// Needs Sampler0 and minecraft:globals.glsl.

const int HUD_HEALTH = 1;
const int HUD_ENERGY = 2;
const int HUD_HEALTH_CHANGE = 3;
const int HUD_ENERGY_CHANGE = 4;
const int HUD_COOLDOWN = 5;

const vec2 HUD_BAR_SIZE = vec2(252.0, 45.0);
// Fill area of the bar glyphs in texels: x from, x to, y from, y to.
const vec4 HUD_BAR_AREA = vec4(34.0, 247.0, 10.0, 35.0);
const vec2 HUD_SOCKET_SIZE = vec2(72.0, 88.0);
const vec2 HUD_WELL_CENTER = vec2(36.0, 52.0);
const float HUD_WELL_RADIUS = 32.0;
const vec3 HUD_INK = vec3(14.0, 17.0, 23.0) / 255.0;

void hudVertex(vec2 uv, vec4 color, out vec4 data, out vec2 local, inout vec4 tint) {
    data = vec4(0.0);
    local = vec2(0.0);
    vec2 texel = uv * vec2(textureSize(Sampler0, 0));
    ivec4 marker = ivec4(texelFetch(Sampler0, ivec2(floor(texel)), 0) * 255.0 + 0.5);
    if (marker.r == 215 && marker.b == 8 && marker.a == 253 && marker.g >= HUD_HEALTH && marker.g <= HUD_COOLDOWN) {
        data = vec4(color.rgb, float(marker.g));
        // Glyph UVs sit a hair inside the glyph's texels, which tells the corners apart.
        local = step(0.5, fract(texel));
        tint = vec4(1.0, 1.0, 1.0, color.a);
    }
}

float hudHash(float n) {
    return fract(sin(n * 12.9898) * 43758.5453);
}

float hudNoise(float x) {
    float i = floor(x);
    float f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    return mix(hudHash(i), hudHash(i + 1.0), f) * 2.0 - 1.0;
}

float hudNow() {
    return GameTime * 24000.0;
}

// Right edge of a bar filled to the given share, wandering a little from row to row like a brush stroke.
float hudReach(float share, float row) {
    if (share <= 0.0) return -1.0;
    return HUD_BAR_AREA.x + (HUD_BAR_AREA.y - HUD_BAR_AREA.x) * share + hudNoise(row * 0.21 + 5.0) * 2.6;
}

vec3 hudUnpack565(vec2 gb) {
    int bits = (int(gb.x * 255.0 + 0.5) << 8) | int(gb.y * 255.0 + 0.5);
    return vec3(float(bits >> 11) / 31.0, float((bits >> 5) & 63) / 63.0, float(bits & 31) / 31.0);
}

vec4 hudBar(int kind, vec4 data, vec2 p, vec4 art) {
    float share = data.r;
    float row = floor(p.y);
    float now = hudNow();
    vec3 hi;
    vec3 mid;
    vec3 low;
    if (kind == HUD_HEALTH) {
        hi = vec3(236.0, 104.0, 92.0) / 255.0;
        mid = vec3(186.0, 52.0, 48.0) / 255.0;
        low = vec3(118.0, 30.0, 34.0) / 255.0;
    } else {
        vec3 tint = hudUnpack565(data.gb);
        hi = tint * 0.91;
        mid = tint * 0.77;
        low = tint * 0.52;
    }
    float edge = hudReach(share, row);
    if (p.x > edge) {
        return vec4(art.rgb, 0.8);
    }
    float t = (p.y - HUD_BAR_AREA.z) / (HUD_BAR_AREA.w - HUD_BAR_AREA.z);
    vec3 base = t < 0.45 ? mix(hi, mid, min(1.0, t * 2.2)) : mix(mid, low, (t - 0.45) / 0.55);
    base *= 1.0 + 0.10 * hudNoise(p.x / 17.0 + row * 7.3);
    vec3 color = mix(HUD_INK, base, min(1.0, (edge - p.x) / 2.2 + 0.35));
    // A bright lip on the leading edge.
    color = mix(color, hi * 1.15, 0.35 * (1.0 - smoothstep(0.0, 3.0, edge - p.x)));
    if (kind == HUD_HEALTH && share < 0.35) {
        float pulse = 0.5 + 0.5 * sin(now * 0.45);
        float danger = (0.35 - share) / 0.35;
        color = mix(color, color * 1.5 + vec3(0.10, 0.0, 0.0), pulse * (0.35 + 0.65 * danger) * 0.6);
    }
    if (kind == HUD_ENERGY && share > 0.996) {
        // A full bar shows a slow sheen.
        float phase = mod(now, 70.0) / 70.0;
        float center = HUD_BAR_AREA.x - 30.0 + (HUD_BAR_AREA.y - HUD_BAR_AREA.x + 60.0) * phase;
        color += exp(-pow((p.x - center + (p.y - 22.0) * 0.6) / 6.0, 2.0)) * 0.22;
    }
    color *= 1.0 + (hudHash(floor(p.x) * 31.0 + row * 17.0) - 0.5) * 0.07;
    return vec4(color, 0.96);
}

vec4 hudChange(int kind, vec4 data, vec2 p) {
    float share = data.r;
    float before = data.g;
    float since = mod(hudNow() - data.b * 255.0 + 256.0, 256.0);
    if (since > 40.0 || abs(share - before) < 0.001) return vec4(0.0);
    float row = floor(p.y);
    // Muted, so the light value text on top of the lost part stays readable.
    vec3 pale = kind == HUD_HEALTH_CHANGE ? vec3(0.70, 0.44, 0.34) : vec3(0.56, 0.60, 0.66);
    if (before > share) {
        // The lost part lingers, then drains towards the new value.
        float trail = mix(before, share, smoothstep(7.0, 18.0, since));
        if (p.x <= hudReach(share, row) || p.x > hudReach(trail, row)) return vec4(0.0);
        float flash = 1.0 - smoothstep(0.0, 3.0, since);
        return vec4(mix(pale, vec3(1.0, 0.94, 0.86), flash * 0.8), 0.9);
    }
    if (p.x <= hudReach(before, row) || p.x > hudReach(share, row)) return vec4(0.0);
    return vec4(mix(pale, vec3(1.0), 0.45), 0.5 * (1.0 - smoothstep(0.0, 14.0, since)));
}

vec4 hudCooldown(vec4 data, vec2 p) {
    ivec3 bytes = ivec3(data.rgb * 255.0 + 0.5);
    int bits = (bytes.r << 16) | (bytes.g << 8) | bytes.b;
    float end = float(bits >> 9);
    float span = float(bits & 511) * 10.0;
    float remaining = mod(end - hudNow() + 24000.0, 24000.0);
    vec2 d = p - HUD_WELL_CENTER;
    float radius = length(d) / HUD_WELL_RADIUS;
    if (remaining > 20000.0) {
        // Ready: a short warm flash with a ring running outwards.
        float since = 24000.0 - remaining;
        if (since > 14.0) return vec4(0.0);
        float fade = 1.0 - since / 14.0;
        float ring = exp(-pow((radius - since / 10.0) * 5.0, 2.0));
        return vec4(vec3(1.0, 0.86, 0.52), fade * (0.45 * (1.0 - radius * 0.5) + 0.5 * ring));
    }
    float share = clamp(remaining / max(span, 1.0), 0.0, 1.0);
    float angle = atan(d.x, -d.y) / 6.2831853;
    if (angle < 0.0) angle += 1.0;
    float sweep = 1.0 - share;
    float gap = abs(angle - sweep) * 6.2831853 * length(d);
    if (gap < 2.2 && length(d) > 3.0 && share < 0.999) {
        return vec4(1.0, 0.72, 0.38, 0.9 * (1.0 - gap / 2.2 * 0.6));
    }
    if (angle < sweep) return vec4(0.0);
    return vec4(0.03, 0.035, 0.05, 0.58);
}

vec4 hudFragment(vec4 data, vec2 local, vec2 uv) {
    int kind = int(data.a + 0.5);
    vec4 art = texture(Sampler0, uv);
    ivec4 bytes = ivec4(art * 255.0 + 0.5);
    if (bytes.a == 253) return vec4(0.0);
    bool area = bytes.a == 250;
    if (kind == HUD_HEALTH || kind == HUD_ENERGY) {
        return area ? hudBar(kind, data, local * HUD_BAR_SIZE, art) : art;
    }
    if (!area) return vec4(0.0);
    if (kind == HUD_COOLDOWN) return hudCooldown(data, local * HUD_SOCKET_SIZE);
    return hudChange(kind, data, local * HUD_BAR_SIZE);
}

#endif
