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
//   6 ultimate charge 7 bits: tick it is full, or broke off, modulo 128, then 6 bits: its length in ticks, or the
//                    share reached out of 63, 6 bits: hue, 3 bits: saturation, 0 if it broke off, and 2 bits that stay 0.
//                    The marks of hecate:subtitle.glsl and hecate:dialogue.glsl need other last bits.
//   7 the same for the wider plate of disciplines with an offhand item
// Needs Sampler0 and minecraft:globals.glsl.

const int HUD_HEALTH = 1;
const int HUD_ENERGY = 2;
const int HUD_HEALTH_CHANGE = 3;
const int HUD_ENERGY_CHANGE = 4;
const int HUD_COOLDOWN = 5;
const int HUD_CHARGE = 6;
const int HUD_CHARGE_WIDE = 7;

const vec2 HUD_BAR_SIZE = vec2(252.0, 45.0);
// Fill area of the bar glyphs in texels: x from, x to, y from, y to.
const vec4 HUD_BAR_AREA = vec4(34.0, 247.0, 10.0, 35.0);
const vec2 HUD_SOCKET_SIZE = vec2(72.0, 88.0);
const vec2 HUD_WELL_CENTER = vec2(36.0, 52.0);
const float HUD_WELL_RADIUS = 32.0;
// The charge glyph covers the console plate and a strip above it, in texels of the plate.
const vec2 HUD_CHARGE_SIZE = vec2(912.0, 240.0);
const vec2 HUD_CHARGE_WIDE_SIZE = vec2(976.0, 240.0);
const float HUD_PLATE_TOP = 40.0;
// The gold rim of the plate: up the side, over the corner and from there along the top to the gem in the middle.
const vec2 HUD_RIM[3] = vec2[3](vec2(2.0, 200.0), vec2(2.0, 36.0), vec2(29.0, 10.5));
const vec3 HUD_INK = vec3(14.0, 17.0, 23.0) / 255.0;

void hudVertex(vec2 uv, vec4 color, out vec4 data, out vec2 local, inout vec4 tint) {
    data = vec4(0.0);
    local = vec2(0.0);
    vec2 texel = uv * vec2(textureSize(Sampler0, 0));
    ivec4 marker = ivec4(texelFetch(Sampler0, ivec2(floor(texel)), 0) * 255.0 + 0.5);
    if (marker.r == 215 && marker.b == 8 && marker.a == 253 && marker.g >= HUD_HEALTH && marker.g <= HUD_CHARGE_WIDE) {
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

// Distance to the rim, and how far along it the nearest point is from 0 at the bottom to 1 at the gem.
vec2 hudRim(vec2 p, vec2 middle) {
    float total = 0.0;
    float along = 0.0;
    float nearest = 1e6;
    for (int i = 0; i < 3; i++) {
        vec2 line = (i < 2 ? HUD_RIM[i + 1] : middle) - HUD_RIM[i];
        float size = length(line);
        float share = clamp(dot(p - HUD_RIM[i], line) / (size * size), 0.0, 1.0);
        float away = length(p - HUD_RIM[i] - line * share);
        if (away < nearest) {
            nearest = away;
            along = total + size * share;
        }
        total += size;
    }
    return vec2(nearest, along / total);
}

// Light runs up both sides of the rim and meets in the gem, which bursts when the ultimate fires.
vec4 hudCharge(vec4 data, vec2 p, float width) {
    ivec3 bytes = ivec3(data.rgb * 255.0 + 0.5);
    int bits = (bytes.r << 16) | (bytes.g << 8) | bytes.b;
    float amount = float((bits >> 11) & 63);
    float saturation = float((bits >> 2) & 7) / 7.0;
    bool broken = saturation == 0.0;
    float now = hudNow();
    // A charge takes 40 ticks at most.
    float since = mod(now - float(bits >> 17) + 64.0, 128.0) - 64.0;
    // The light has the color of the discipline and only its hottest parts are paler.
    vec3 hue = clamp(abs(fract(float((bits >> 5) & 63) / 64.0 + vec3(0.0, 2.0 / 3.0, 1.0 / 3.0)) * 6.0 - 3.0) - 1.0, 0.0, 1.0);
    vec3 tint = mix(vec3(1.0), hue, saturation * 0.88);
    // Grey disciplines glow like ash, not white.
    if (saturation < 0.2) tint *= 0.62;
    vec3 hot = mix(tint, vec3(1.0), saturation < 0.2 ? 0.35 : 0.6);

    vec2 q = vec2(min(p.x, width - p.x), p.y - HUD_PLATE_TOP);
    vec2 middle = vec2(width * 0.5, HUD_RIM[2].y);
    vec2 rim = hudRim(q, middle);
    vec2 toGem = q - middle;
    // The gem is a diamond.
    float gem = abs(toGem.x) + abs(toGem.y);

    if (broken) {
        // The light turns red and falls apart from where it was.
        float age = since / 14.0;
        if (age < 0.0 || age > 1.0 || rim.y > amount / 63.0) return vec4(0.0);
        float piece = hudHash(floor(rim.y * 70.0) + (p.x > middle.x ? 100.0 : 0.0));
        float left = 1.0 - smoothstep(piece * 0.6, piece * 0.6 + 0.4, age);
        float light = exp(-rim.x * rim.x / 7.0) + 0.35 * exp(-rim.x / 9.0);
        return vec4(mix(vec3(0.86, 0.20, 0.15), vec3(1.0, 0.75, 0.62), 1.0 - smoothstep(0.0, 0.25, age)), min(1.0, light) * left);
    }

    if (since >= 0.0) {
        float age = since / 14.0;
        if (age > 1.0) return vec4(0.0);
        float fade = (1.0 - age) * (1.0 - age);
        // The rim cools down from the gem outwards while a wave runs back along it.
        float wave = exp(-pow((1.0 - rim.y - age * 1.3) * 9.0, 2.0));
        float light = (exp(-rim.x * rim.x / 9.0) + 0.45 * exp(-rim.x / 12.0)) * (fade + 0.8 * wave * (1.0 - age));
        float away = length(toGem);
        float ring = exp(-pow((away - 12.0 - 62.0 * sqrt(age)) / 5.0, 2.0)) * fade * 0.8;
        // Four rays, the long ones along the rim.
        float rays = exp(-abs(toGem.y) / 2.5 - abs(toGem.x) / 90.0) + exp(-abs(toGem.x) / 2.5 - abs(toGem.y) / 22.0);
        float core = exp(-gem / 16.0) * 1.4;
        float burst = (rays + core) * fade;
        float heat = clamp(burst + wave * 0.5 + fade * 0.4, 0.0, 1.0);
        return vec4(mix(tint, hot, heat), min(1.0, light + ring + burst));
    }

    float share = clamp(1.0 + since / max(amount, 1.0), 0.0, 1.0);
    // Slow at first, then it rushes to the gem.
    float head = pow(share, 1.35);
    float behind = head - rim.y;
    float light = 0.0;
    float heat = 0.0;
    if (behind > 0.0) {
        float shimmer = 0.85 + 0.15 * hudNoise(rim.y * 60.0 - now * 1.6);
        float tail = exp(-behind * 7.0);
        light = (exp(-rim.x * rim.x / 6.0) + (0.22 + 0.3 * tail) * smoothstep(0.0, 0.03, behind) * exp(-rim.x / 9.0)) * shimmer;
        heat = tail * exp(-rim.x * rim.x / 8.0);
        // Sparks rise from the hot part.
        float column = floor(p.x / 5.0);
        float seed = hudHash(column + 3.0);
        float rise = fract(now * (0.05 + 0.05 * seed) + hudHash(column * 1.7)) * 34.0;
        vec2 spark = vec2(p.x - (column + 0.5) * 5.0, middle.y - q.y - rise);
        if (seed > 0.45 && q.x > HUD_RIM[2].x) {
            light += exp(-dot(spark, spark) / 1.6) * (1.0 - rise / 34.0) * (0.35 + tail);
        }
    }
    // The bright tip.
    vec2 tip = vec2(rim.x, behind * 660.0);
    float glow = exp(-length(tip) / 7.0) * 1.2;
    // The gem heats up as the light gets closer.
    float gemGlow = exp(-max(0.0, gem - 9.0) / 9.0) * share * share * 0.85;
    light += glow + gemGlow;
    heat = clamp(heat + glow + gemGlow * share, 0.0, 1.0);
    return vec4(mix(tint, hot, heat), min(1.0, light));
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
    if (kind == HUD_CHARGE) return hudCharge(data, local * HUD_CHARGE_SIZE, HUD_CHARGE_SIZE.x);
    if (kind == HUD_CHARGE_WIDE) return hudCharge(data, local * HUD_CHARGE_WIDE_SIZE, HUD_CHARGE_WIDE_SIZE.x);
    if (kind == HUD_COOLDOWN) return hudCooldown(data, local * HUD_SOCKET_SIZE);
    return hudChange(kind, data, local * HUD_BAR_SIZE);
}

#endif
