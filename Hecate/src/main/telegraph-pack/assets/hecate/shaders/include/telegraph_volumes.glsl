#ifndef HECATE_TELEGRAPH_VOLUMES_GLSL
#define HECATE_TELEGRAPH_VOLUMES_GLSL

// Light that stands in the air above a telegraph. Everything is cut off where the scene begins, so creatures and walls
// hide what is behind them. Every volume returns x: primary colour, y: secondary colour, z: how much it darkens.

const int VOLUME_BLADES = 1;
const int VOLUME_SLASH = 2;
const int VOLUME_VORTEX = 3;
const int VOLUME_DOME = 4;
const int VOLUME_PILLAR = 5;
const int VOLUME_WAVE = 6;
const int VOLUME_BEAM = 7;
const int VOLUME_SPIKES = 8;
const int VOLUME_ROCKS = 9;
const int VOLUME_SPEARS = 10;
const int VOLUME_ORB = 11;
const int VOLUME_FLAMES = 12;
const int VOLUME_LIGHTNING = 13;
const int VOLUME_LOOM = 14;
const int VOLUME_TEMPEST = 15;
const int VOLUME_SANCTUM = 16;
const int VOLUME_SOULS = 17;
const int VOLUME_VERDICT = 18;
const int VOLUME_SINGULARITY = 19;
const int VOLUME_ERUPTION = 20;
const int VOLUME_SERAPH = 21;
const int VOLUME_BLOODTIDE = 22;
const int VOLUME_SWING = 23;
const int VOLUME_REAP = 24;
const int VOLUME_FOCUS = 25;
const int VOLUME_SUNBURST = 26;
const int VOLUME_DARKFIRE = 27;
const int VOLUME_CRACK = 28;
const int VOLUME_HELLFIRE = 29;
const int VOLUME_SMOKE = 30;
const int VOLUME_CURTAIN = 31;

// Volumes that hide what is behind them instead of only shining on it.
bool isSolid(int kind) {
    return kind >= VOLUME_SPIKES && kind <= VOLUME_ORB || kind == VOLUME_SINGULARITY;
}

// The view ray relative to the middle of the area, turned so that z points along its facing.
struct Ray {
    vec3 origin;
    vec3 direction;
    float limit;
};

vec3 at(Ray ray, float s) {
    return ray.origin + ray.direction * s;
}

// Fades close to the camera and into whatever stands in the light.
float clearing(Ray ray, float s, float softness) {
    return s <= 0.0 || s >= ray.limit ? 0.0 : smoothstep(0.1, 0.9, s) * smoothstep(0.0, softness, ray.limit - s);
}

// Both distances at which the ray passes an upright cylinder, x > y when it misses.
vec2 cylinder(Ray ray, float radius) {
    vec2 o = ray.origin.xz, d = ray.direction.xz;
    float a = max(dot(d, d), 0.000001), b = dot(o, d), root = b * b - a * (dot(o, o) - radius * radius);
    if (root <= 0.0) {
        return vec2(1.0, 0.0);
    }
    root = sqrt(root);
    return vec2(-b - root, -b + root) / a;
}

vec2 sphere(Ray ray, float radius) {
    float b = dot(ray.origin, ray.direction), root = b * b - dot(ray.origin, ray.origin) + radius * radius;
    if (root <= 0.0) {
        return vec2(1.0, 0.0);
    }
    root = sqrt(root);
    return vec2(-b - root, -b + root);
}

// Noise that runs around a circle without a seam.
float around(vec2 way, float scale, float y) {
    return noise(way * scale + vec2(y, -y * 0.7) + 40.0);
}

// Straight pieces that meet at random heights, from -1 to 1.
float zigzag(float x, float seed) {
    float i = floor(x);
    return mix(hash(vec2(i, seed)), hash(vec2(i + 1.0, seed)), x - i) * 2.0 - 1.0;
}

// How far the crack has run open, and how hot it still is. Its charge is the time it needs to its end.
vec2 crackState(Telegraph t) {
    float run = t.charge > 0.0 ? t.charge : 3.0, since = max(t.age - run, 0.0);
    return vec2(min(t.age / run, 1.0), exp(-3.2 * since / max(t.total - run, 1.0)));
}

// The ground tears open along a lane, or from the middle of a circle in all directions. It glows and then cools down.
vec3 crackPaint(Telegraph t, vec2 q, float footprint) {
    float far, along, aside, half_, seed = t.seed;
    if (t.shape == SHAPE_CIRCLE) {
        const float ARMS = 7.0;
        float turn = atan(q.x, q.y) / (2.0 * PI) * ARMS + ARMS, arm = mod(floor(turn), ARMS);
        seed += arm * 7.0;
        float h = hash(vec2(arm, t.seed));
        along = length(q);
        aside = (fract(turn) - 0.5 + 0.25 * (h - 0.5)) * 2.0 * PI / ARMS * along;
        far = t.size.x * (0.62 + 0.38 * fract(h * 31.0));
        half_ = clamp(t.size.x * 0.075, 0.12, 0.34);
    } else {
        along = q.y + t.size.y;
        aside = q.x;
        far = 2.0 * t.size.y;
        half_ = t.size.x;
    }
    vec2 state = crackState(t);
    float open = state.x * far;
    if (along < -0.3 || along > open + 0.3 || abs(aside) > half_ * 5.0 + 0.5) return vec3(0.0);
    float n = along / far, heat = state.y;
    float bend = zigzag(along * 1.15, seed) * half_ * 1.1 + zigzag(along * 3.1, seed + 9.0) * half_ * 0.35;
    float wide = half_ * 0.62 * pow(max(1.0 - n, 0.0), 0.7) * (0.75 + 0.35 * zigzag(along * 4.3, seed + 4.0));
    // It is pointed where it runs, and only just begins to gape there.
    wide *= smoothstep(open + 0.1, open - 0.9, along) * smoothstep(-0.2, 0.35, along);
    float d = abs(aside - bend) - wide, soft = max(footprint, 0.015);
    float gape = wide < 0.004 ? 0.0 : 1.0 - smoothstep(-soft, soft, d);
    // Fine cracks that leave it to both sides.
    float near_ = exp(-max(d, 0.0) / (half_ * 1.2)) * smoothstep(open, open - 1.0, along);
    float hair = (1.0 - smoothstep(0.01, 0.04 + footprint * 2.0, cracks(q * 2.7 + seed).x)) * smoothstep(0.30, 0.9, near_) * (1.0 - gape);
    float deep = gape * smoothstep(0.12, 1.0, -d / max(wide, 0.01));
    float ember = 0.65 + 0.5 * noise(q * 5.0 + seed);
    float front = exp(-abs(open - along) * 2.2) * exp(-abs(aside - bend) / half_) * (1.0 - smoothstep(0.75, 1.0, state.x));
    return vec3(gape * 0.6 * heat + hair * 0.7 * heat + near_ * 0.28 * heat + front * 0.9,
            deep * ember * (1.7 * heat + 0.2 * sqrt(heat)) + front * 1.0 + hair * 0.25 * heat * heat,
            max(gape, hair * 0.7) + near_ * 0.35) * smoothstep(0.0, 0.06, heat);
}

// Fire that licks out of a crack while it is hot.
vec3 crackVolume(Telegraph t, Ray ray, float seconds) {
    if (t.shape == SHAPE_CIRCLE || abs(ray.direction.x) < 0.0001) return vec3(0.0);
    vec2 state = crackState(t);
    float far = 2.0 * t.size.y, s = -ray.origin.x / ray.direction.x, shown = clearing(ray, s, 0.1);
    vec3 p = at(ray, s);
    float along = p.z + t.size.y, tall = (0.25 + 0.75 * t.size.x) * (1.0 - 0.6 * along / far) * state.y * state.y;
    if (shown <= 0.0 || along < 0.0 || along > state.x * far || p.y < -0.3 || p.y > tall * 1.3) return vec3(0.0);
    float h = max(p.y, 0.0) / max(tall, 0.02);
    float tongue = noise(vec2(along * 3.5, p.y * 2.2 - seconds * 5.0 + t.seed)) * 0.65 + noise(vec2(along * 9.0, p.y * 4.0 - seconds * 8.0)) * 0.45;
    float fire = smoothstep(0.15 + 0.6 * h, 0.75 + 0.4 * h, tongue) * smoothstep(0.0, 0.6, along) * smoothstep(0.0, 0.5, state.x * far - along);
    return vec3(fire * 0.8, fire * fire * (1.0 - h) * 1.0, fire * 0.3) * shown;
}

// The trail of a blade. behind: 0 at its tip and 1 where the trail ends, n: 1 at the edge of the area.
vec3 crescent(float behind, float n, float width, float seed) {
    if (behind < 0.0 || behind > 1.0) {
        return vec3(0.0);
    }
    float tail = 1.0 - behind;
    float thick = width * pow(tail, 0.75) * smoothstep(0.0, 0.10, behind + 0.012);
    float x = (0.98 - n) / max(thick, 0.0001);
    if (x < 0.0 || x > 1.0) {
        return vec3(0.0);
    }
    float streak = noise(vec2(n * 34.0 + seed, behind * 2.5));
    float body = (1.0 - x) * (1.0 - x) * tail * sqrt(tail);
    float edge = exp(-x * 11.0) * tail + exp(-behind * 16.0) * (1.0 - x);
    return vec3(body * (0.65 + 1.3 * streak) + edge * 0.5, edge * 1.2 + body * streak * 0.25, body * 0.65);
}

// A tilted disc that blades run along. 'lead' is the angle of the first tip, 'trail' the angle its light covers.
vec3 bladeDisc(Ray ray, float radius, float height, vec2 slope, float lead, float trail, float blades, float width, float seed) {
    vec3 light = vec3(0.0);
    float falling = ray.direction.y - dot(slope, ray.direction.xz);
    float s = abs(falling) < 0.00001 ? -1.0 : (height + dot(slope, ray.origin.xz) - ray.origin.y) / falling;
    float shown = clearing(ray, s, 0.15);
    float sector = 2.0 * PI / blades;
    if (shown > 0.0) {
        vec3 p = at(ray, s);
        float n = length(p.xz) / radius;
        if (n < 1.0) {
            float behind = mod(lead - atan(p.x, p.z), sector) / trail;
            light += crescent(behind, n, width, seed) * shown;
        }
    }
    // Seen from the side a disc is nothing but its rim.
    vec2 hits = cylinder(ray, radius * 0.96);
    for (int i = 0; i < 2 && hits.x < hits.y; i++) {
        float reach = i == 0 ? hits.x : hits.y;
        shown = clearing(ray, reach, 0.15);
        if (shown > 0.0) {
            vec3 p = at(ray, reach);
            float behind = mod(lead - atan(p.x, p.z), sector) / trail;
            if (behind < 1.0) {
                float off = (p.y - height - dot(slope, p.xz)) / max(0.045 * (1.0 - behind), reach * 0.0016);
                float rim = exp(-off * off) * (1.0 - behind) * shown;
                light += vec3(rim * 0.6, rim * 0.8, rim * 0.3);
            }
        }
    }
    return light;
}

vec3 bladesVolume(Telegraph t, Ray ray, float seconds) {
    float radius = t.size.x;
    vec3 light = vec3(0.0);
    for (int i = 0; i < 3; i++) {
        float k = float(i);
        // The discs sway, which keeps them apart from every point of view.
        float sway = seconds * 1.7 + k * 2.1 + t.seed;
        vec2 slope = vec2(sin(sway), cos(sway)) * (0.22 + 0.05 * k) * min(1.0, 2.5 / radius);
        float size = radius * (i == 1 ? 1.0 : 0.82 + 0.04 * k);
        light += bladeDisc(ray, size, 0.45 + 0.55 * k, slope, seconds * (11.0 + 1.6 * k) + k * 2.0, 2.5, 2.0, 0.62, t.seed + k * 9.0);
    }
    // The air that is dragged along.
    vec2 hits = cylinder(ray, radius * 0.9);
    for (int i = 0; i < 2 && hits.x < hits.y; i++) {
        float s = i == 0 ? hits.x : hits.y;
        float shown = clearing(ray, s, 0.3);
        if (shown > 0.0) {
            vec3 p = at(ray, s);
            vec2 way = spin(p.xz / radius, seconds * 7.0);
            float wind = smoothstep(0.60, 0.95, noise(vec2(p.y * 9.0 + way.x * 1.4, way.y * 1.4 + t.seed)));
            light.x += wind * shown * 0.35 * smoothstep(0.0, 0.3, p.y) * (1.0 - smoothstep(1.3, 2.1, p.y));
        }
    }
    return light;
}

// One swing through a cone from side to side, or once around a circle.
vec3 slashVolume(Telegraph t, Ray ray) {
    float swing = max(t.age - t.charge, 0.0) / clamp((t.total - t.charge) * 0.45, 4.0, 8.0);
    bool cone = t.shape == SHAPE_CONE;
    float open = cone ? t.halfAngle * 2.0 : 2.0 * PI;
    float tilt = fract(t.seed * 0.37) < 0.5 ? 1.0 : -1.0;
    float eased = 1.0 - (1.0 - min(swing, 1.0)) * (1.0 - min(swing, 1.0));
    float lead = -open * 0.5 + open * eased;
    // The trail never reaches back behind the start of the swing.
    float trail = max(min(open * 0.9, open * eased), 0.05);
    vec2 slope = vec2(0.42 * tilt, 0.06) * min(1.0, 3.0 / t.size.x);
    vec3 light = bladeDisc(ray, t.size.x, 1.05, slope, lead, trail, 1.0, 0.75, t.seed);
    light += bladeDisc(ray, t.size.x * 0.9, 1.22, slope * 1.35, lead - 0.12, trail * 0.8, 1.0, 0.55, t.seed + 5.0) * 0.7;
    return light * 1.5 * exp(-max(swing - 0.85, 0.0) * 2.6);
}

// Funnels inside each other that turn faster the closer they are to the middle.
vec3 vortexVolume(Telegraph t, Ray ray, float seconds) {
    float radius = t.size.x, height = clamp(radius * 1.15, 2.2, 6.0);
    // It leans from side to side.
    vec2 lean = vec2(sin(seconds * 1.3 + t.seed), cos(seconds * 1.1 + t.seed)) * 0.13 * radius / height;
    vec2 o = ray.origin.xz - lean * ray.origin.y, d = ray.direction.xz - lean * ray.direction.y;
    vec3 light = vec3(0.0);
    for (int i = 0; i < 4; i++) {
        float k = float(i);
        float foot = radius * (0.24 - 0.05 * k), opening = radius * (0.68 - 0.13 * k) / height;
        float widened = foot + opening * ray.origin.y, widening = opening * ray.direction.y;
        float a = dot(d, d) - widening * widening;
        a = abs(a) < 0.00001 ? 0.00001 : a;
        float b = dot(o, d) - widened * widening, root = b * b - a * (dot(o, o) - widened * widened);
        if (root <= 0.0) {
            continue;
        }
        root = sqrt(root);
        for (int j = 0; j < 2; j++) {
            float s = (-b + (j == 0 ? -root : root)) / a;
            float shown = clearing(ray, s, 0.4);
            float y = (ray.origin.y + ray.direction.y * s) / height;
            if (shown <= 0.0 || y < 0.0 || y > 1.0) {
                continue;
            }
            vec2 way = normalize(o + d * s);
            float turning = seconds * (5.0 + 1.6 * k);
            float coil = (atan(way.x, way.y) * 2.0 - turning * 2.0) / (2.0 * PI) + y * (2.6 + 0.5 * k) + k * 0.37;
            vec2 moved = spin(way, turning);
            float torn = around(moved, 1.8, y * 5.0 - seconds * 0.8 + k * 7.0 + t.seed);
            float fine = around(moved, 1.2, y * 26.0 - seconds * 3.0 + torn * 3.0 + k * 11.0);
            float band = abs(fract(coil + torn * 0.35) - 0.5) * 2.0;
            float ribbon = smoothstep(0.35, 0.95, band) * (0.35 + 0.9 * fine);
            float thread = smoothstep(0.90, 1.0, band) * smoothstep(0.25, 0.6, torn);
            float fade = smoothstep(0.0, 0.08, y) * (1.0 - smoothstep(0.55, 1.0, y + (torn - 0.5) * 0.35));
            float weight = (j == 0 ? 1.0 : 0.7) * (1.0 - 0.14 * k) * fade * shown;
            light += vec3(ribbon * 0.62 + 0.05, thread * 0.55 + ribbon * ribbon * 0.12, ribbon * 0.30 + 0.05) * weight;
        }
    }
    return light;
}

vec3 domeVolume(Telegraph t, Ray ray, float seconds, float since) {
    float radius = t.size.x;
    float centre = radius < 2.0 ? 0.9 : 0.0;
    // Around a single creature the shell is an egg, over an area it stands on the ground.
    float stretch = radius < 2.0 ? radius / 1.35 : 1.0;
    Ray local = Ray((ray.origin - vec3(0.0, centre, 0.0)) * vec3(1.0, stretch, 1.0), ray.direction * vec3(1.0, stretch, 1.0), 0.0);
    float pace = length(local.direction);
    local.direction /= pace;
    vec2 hits = sphere(local, radius);
    if (hits.x >= hits.y) {
        return vec3(0.0);
    }
    vec3 light = vec3(0.0);
    bool ice = t.style == STYLE_FROST || t.style == STYLE_SHADOW;
    float growth = min(since / 7.0, 1.0);
    for (int i = 0; i < 2; i++) {
        float s = (i == 0 ? hits.x : hits.y) / pace;
        if (s <= 0.0) {
            continue;
        }
        vec3 n = (local.origin + local.direction * s * pace) / radius;
        // Where creatures and walls reach through the shell it lights up.
        float touch = exp(-abs(ray.limit - s) * 7.0);
        if (s >= ray.limit) {
            continue;
        }
        float facing = abs(dot(n, local.direction));
        float rim = pow(1.0 - facing, 2.6);
        float polar = acos(clamp(n.y, -1.0, 1.0));
        // It closes from the ground up.
        float closing = PI * 0.5 * (1.0 - growth) - polar + (centre > 0.0 ? PI * 0.5 * (1.0 - growth) : 0.0);
        if (closing > 0.0) {
            continue;
        }
        vec2 flat_ = n.xz / max(length(n.xz), 0.0001) * polar * radius;
        float cell = clamp(radius * 0.22, 0.28, 0.9);
        float border = ice ? cracks(flat_ / cell / 1.4 + t.seed).x : hexagon(flat_ / cell).x;
        float line = 1.0 - smoothstep(0.02, 0.07 + s * 0.0016 / cell, border);
        float wave = pow(0.5 + 0.5 * sin(polar * 5.0 + seconds * 2.2 + noise(flat_ * 0.7 + t.seed) * 4.0), 4.0);
        float glow = exp(-max(n.y, 0.0) * radius * 1.6) * 0.25 * (centre > 0.0 ? 0.0 : 1.0);
        float front = exp(closing * 9.0) * (1.0 - growth);
        float side = i == 0 ? 1.0 : 0.55;
        float shown = smoothstep(0.15, 0.9, s) * side;
        light += vec3(rim * 0.85 + line * (0.12 + 0.45 * wave + 0.25 * rim) + glow + touch * 0.5 + front + 0.035,
                line * wave * 0.35 + rim * rim * 0.45 + touch * 0.35 + front * 0.8, 0.05 + rim * 0.22) * shown;
    }
    return light;
}

// A shaft of light that comes down from the sky and lands together with the charge.
vec3 pillarVolume(Telegraph t, Ray ray, float seconds, float since) {
    float radius = t.size.x, top = 16.0;
    float lower = max(-since * 4.0, 0.0);
    float slim = since < 0.0 ? 0.45 : mix(1.0, 0.82, smoothstep(0.0, 10.0, since)) * mix(0.45, 1.0, smoothstep(0.0, 1.5, since));
    vec3 light = vec3(0.0);
    for (int i = 0; i < 3; i++) {
        float shell = radius * slim * (0.30 + 0.31 * float(i));
        vec2 hits = cylinder(ray, shell);
        for (int j = 0; j < 2 && hits.x < hits.y; j++) {
            float s = j == 0 ? hits.x : hits.y;
            float shown = clearing(ray, s, 0.4);
            vec3 p = at(ray, s);
            if (shown <= 0.0 || p.y < lower - 0.3 || p.y > top) {
                continue;
            }
            vec2 way = spin(p.xz / shell, seconds * (0.5 - 0.35 * float(i)));
            float shafts = around(way, 2.6 + float(i) * 1.4, seconds * 0.25 + t.seed);
            float falling = noise(vec2(way.x * 5.0 + way.y * 3.0 + 20.0, p.y * 0.35 + seconds * 4.0));
            float body = smoothstep(0.25, 0.85, shafts) * (0.5 + 0.8 * falling) + 0.10;
            float fade = exp(-max(p.y, 0.0) * 0.13) * (1.0 - smoothstep(top * 0.6, top, p.y)) * smoothstep(lower - 0.3, lower + 0.3, p.y);
            // Seen along the surface there is more light in the way.
            float graze = 0.6 + 0.6 * pow(1.0 - abs(dot(p.xz / shell, normalize(ray.direction.xz + 0.00001))), 2.0);
            light += vec3(body * 0.40, body * (2.0 - float(i)) * 0.10, 0.10) * fade * shown * graze;
        }
    }
    // Chord through the inner glow, shortened by whatever stands inside.
    vec2 core = cylinder(ray, radius * slim * 0.55);
    if (core.x < core.y) {
        float thick = max(min(core.y, ray.limit) - max(core.x, 0.0), 0.0) / radius;
        float y = at(ray, clamp(max(core.x, 0.0), 0.0, ray.limit)).y;
        float glow = thick * thick * exp(-max(y, 0.0) * 0.15) * smoothstep(lower - 0.5, lower + 0.5, y) * (1.0 - smoothstep(top * 0.5, top, y));
        light += vec3(glow * 0.32, glow * 0.18, 0.0);
    }
    return light * (since < 0.0 ? 0.8 : 0.45 + 1.1 * exp(-since * 0.16));
}

// A ring that bursts out of the middle and throws up dust and light.
vec3 waveVolume(Telegraph t, Ray ray, float seconds, float since) {
    float run = clamp(since / 9.0, 0.0, 1.0);
    float front = t.size.x * (1.0 - pow(1.0 - run, 2.2));
    float strength = smoothstep(0.0, 1.0, since) * (1.0 - smoothstep(0.55, 1.6, since / 9.0));
    float tall = clamp(t.size.x * 0.38, 0.9, 2.2) * mix(0.55, 1.0, smoothstep(0.0, 0.4, run));
    vec3 light = vec3(0.0);
    for (int i = 0; i < 5; i++) {
        float k = float(i);
        float radius = front - k * 0.13 * min(t.size.x * 0.35, 1.4);
        if (radius < 0.1) {
            break;
        }
        vec2 hits = cylinder(ray, radius);
        for (int j = 0; j < 2 && hits.x < hits.y; j++) {
            float s = j == 0 ? hits.x : hits.y;
            float shown = clearing(ray, s, 0.35);
            vec3 p = at(ray, s);
            if (shown <= 0.0 || p.y < -t.halfHeight || t.shape == SHAPE_CONE && abs(atan(p.x, p.z)) > t.halfAngle) {
                continue;
            }
            vec2 way = p.xz / radius;
            float scale = clamp(t.size.x, 2.0, 7.0);
            float crest = around(way, scale, t.seed) * 0.6 + around(way, scale * 2.7, t.seed + since * 0.12 + k * 0.4) * 0.5;
            float h = max(p.y, 0.0) / (tall * (0.35 + crest) * (1.0 - k * 0.11));
            float tongue = around(way, scale * 2.2, p.y * 1.6 - since * 0.22 + k * 3.0);
            float body = (1.0 - smoothstep(0.35, 1.0, h + (tongue - 0.5) * 0.7)) * smoothstep(-t.halfHeight, -0.3, p.y);
            float weight = exp(-k * 0.45);
            light += vec3(body * (0.35 + 0.6 * tongue) * weight, body * exp(-h * 4.0) * weight * 0.5, body * weight * 0.28) * shown;
        }
    }
    return light * strength;
}

// A ray of light at chest height along a lane.
vec3 beamVolume(Telegraph t, Ray ray, float seconds, float since) {
    if (t.shape != SHAPE_RECTANGLE) {
        return vec3(0.0);
    }
    const float HEIGHT = 1.25;
    float halfLength = t.size.y, width = clamp(t.size.x * 0.42, 0.12, 0.9) * (0.35 + 0.65 * exp(-max(since - 2.0, 0.0) * 0.22));
    float tip = -halfLength + 2.0 * halfLength * min(since / 2.0, 1.0);
    vec3 o = ray.origin - vec3(0.0, HEIGHT, 0.0), d = ray.direction;
    vec3 light = vec3(0.0);
    // Closest point between the view and the axis.
    float a = dot(d.xy, d.xy);
    float s = clamp(-dot(o.xy, d.xy) / max(a, 0.00001), 0.0, ray.limit);
    vec3 p = o + d * s;
    float along = clamp(p.z, -halfLength, tip);
    float r = length(vec3(p.xy, p.z - along)) / width;
    // Looking along the beam its light would add up without end.
    float flare = min(1.0 / sqrt(max(a, 0.05)), 2.5);
    float flow = 0.75 + 0.5 * noise(vec2(p.z * 1.4 - seconds * 14.0, t.seed));
    float near = smoothstep(0.1, 1.0, s);
    light += vec3(exp(-r * r * 1.2) * 0.75 * flow + exp(-r * 1.6) * 0.30, exp(-r * r * 7.0) * 1.5, exp(-r * r) * 0.35) * flare * near;
    // Ribbons that wind around it.
    vec2 hits = vec2(1.0, 0.0);
    float shell = width * 1.7, b = dot(o.xy, d.xy), root = b * b - a * (dot(o.xy, o.xy) - shell * shell);
    if (root > 0.0 && a > 0.00001) {
        hits = vec2(-b - sqrt(root), -b + sqrt(root)) / a;
    }
    for (int i = 0; i < 2 && hits.x < hits.y; i++) {
        float reach = i == 0 ? hits.x : hits.y;
        vec3 q = o + d * reach;
        if (q.z < -halfLength || q.z > tip) {
            continue;
        }
        float turn = fract((atan(q.x, q.y) + q.z * 1.6 - seconds * 16.0) / PI);
        float ribbon = pow(1.0 - abs(turn - 0.5) * 2.0, 5.0);
        light += vec3(ribbon * 0.55, ribbon * 0.25, 0.0) * clearing(ray, reach, 0.2) * smoothstep(0.0, 1.0, tip - q.z + 0.2);
    }
    return light * exp(-max(since - 3.0, 0.0) * 0.20);
}

// One solid thing that stands in a cell of the ground. p is relative to its foot. x: distance, y: how much it glows.
vec2 standingShape(int kind, vec3 p, float height, float h) {
    if (kind == VOLUME_SPIKES) {
        // A thorn that bends towards its tip.
        float up = clamp(p.y / height, 0.0, 1.0);
        vec2 lean = (vec2(fract(h * 17.0), fract(h * 31.0)) - 0.5) * 0.75 * height * up * up;
        float thick = 0.17 * (1.0 - up) * (0.85 + 0.15 * sin(p.y * 9.0 + h * 20.0)) + 0.004;
        return vec2((length(p.xz - lean) - thick) * 0.72 + max(p.y - height, 0.0), up);
    }
    if (kind == VOLUME_ROCKS) {
        // A slab that was thrown up at an angle.
        vec3 q = p;
        q.xz = spin(q.xz, h * 40.0);
        q.xy = spin(q.xy, (fract(h * 23.0) - 0.5) * 0.9);
        q.zy = spin(q.zy, (fract(h * 41.0) - 0.5) * 0.7);
        vec3 size = vec3(0.20 + 0.16 * fract(h * 7.0), height, 0.15 + 0.13 * fract(h * 11.0));
        size.xz *= 1.0 - 0.42 * clamp(q.y / height, 0.0, 1.0);
        vec3 d = abs(q) - size;
        float cut = dot(q, normalize(vec3(0.7, 1.0, 0.35))) - height * 0.74;
        return vec2(max(length(max(d, 0.0)) + min(max(d.x, max(d.y, d.z)), 0.0), cut) * 0.80, 0.0);
    }
    // A spear with its head in the ground.
    vec2 lean = (vec2(fract(h * 17.0), fract(h * 31.0)) - 0.5) * 0.30 * p.y;
    vec2 q = spin(p.xz - lean, h * 30.0);
    float shaft = max(length(q) - 0.035, p.y - height);
    float along = p.y - 0.42;
    float head = max(abs(q.x) * 0.85 + abs(along) * 0.30 - 0.15, abs(q.y) - 0.035);
    float guard = max(max(abs(q.x) - 0.20, abs(p.y - 0.92) - 0.035), abs(q.y) - 0.035);
    return vec2(min(min(shaft, head), guard) * 0.9, 1.0 - smoothstep(0.0, 1.1, p.y));
}

// One round puff of the smoke: its middle and its radius. They stand in two rings around one in the middle, so that
// the area is full and its edge still uneven.
vec4 smokePuff(int i, float radius, float seconds, float seed, float thin) {
    float k = float(i), lot = fract(k * 0.618 + seed * 0.37), other = fract(k * 0.755 + seed * 0.71);
    bool rim = i > 6;
    float turn = (rim ? (k - 7.0) * 0.6283 : k * 1.0472) + 0.45 * lot + seconds * (rim ? 0.05 : -0.08);
    float far = i == 0 ? 0.0 : rim ? 0.71 + 0.05 * other : 0.38 + 0.08 * other;
    float size = (rim ? 0.21 : 0.27) + 0.07 * lot;
    // Smoke spreads while it gets thin.
    size *= 1.0 + 0.12 * thin;
    float lift = (rim ? 0.07 : 0.17) + 0.07 * other + 0.025 * sin(seconds * 1.3 + k * 2.4);
    return vec4(vec3(cos(turn) * far, lift, sin(turn) * far) * radius, size * radius);
}

// Smoke that lies low over a circle, built out of small cubes like everything else in the world. x and y are its dark and
// its bright tone, z how much it hides. It puffs out at once, and in the end one puff after the other is gone.
vec3 smokeVolume(Telegraph t, Ray ray, float seconds, float since) {
    float radius = t.size.x * max(1.0 - exp(-max(since, 0.0) * 0.45), 0.05);
    vec2 span = cylinder(ray, radius);
    // Most rays miss it.
    if (span.x >= span.y || span.y < 0.4 || span.x > ray.limit) return vec3(0.0);
    // From inside it is thin and blurred anyway, so that coarse steps do.
    float cell = length(ray.origin.xz) < radius && ray.origin.y < 3.0 ? 0.42 : 0.25;
    float thin = t.total > 4000.0 ? 0.0 : 1.0 - smoothstep(0.0, 26.0, t.total - t.age);
    float dy = abs(ray.direction.y) < 0.0001 ? 0.0001 : ray.direction.y;
    vec2 slab = vec2(-0.5 - ray.origin.y, 0.62 * radius - ray.origin.y) / dy;
    span = vec2(max(span.x, min(slab.x, slab.y)), min(min(span.y, ray.limit), max(slab.x, slab.y)));
    if (span.x > span.y || span.y < 0.4) return vec3(0.0);
    // Only the puffs on the way of this ray count, which are mostly two or three.
    vec4 near[7];
    int count = 0;
    float s = ray.limit, end = 0.0;
    for (int i = 0; i < 17 && count < 7; i++) {
        vec4 puff = smokePuff(i, radius, seconds, t.seed, thin);
        vec3 o = ray.origin - puff.xyz;
        float b = dot(o, ray.direction), wide = puff.w + cell * 0.5, root = b * b - dot(o, o) + wide * wide;
        if (root <= 0.0 || puff.w < 0.05) continue;
        root = sqrt(root);
        if (root - b < 0.4 || -b - root > ray.limit) continue;
        near[count++] = puff;
        s = min(s, -b - root);
        end = max(end, root - b);
    }
    if (count == 0) return vec3(0.0);
    // Right in front of the eyes it is clear.
    s = max(s, 0.4);
    end = min(end, span.y);
    vec3 pace = cell / max(abs(ray.direction), vec3(0.0001)), way = step(0.0, ray.direction);
    float thick = 1.0 - 0.6 * thin, clear = 1.0, dark = 0.0, bright = 0.0;
    for (int i = 0; i < 14 && s < end && clear > 0.1; i++) {
        vec3 inner = at(ray, s + 0.001) / cell, id = floor(inner);
        inner -= id;
        vec3 ahead = mix(inner, 1.0 - inner, way) * pace, p = (id + 0.5) * cell;
        float leave = min(min(ahead.x, ahead.y), min(ahead.z, end - s)) + 0.001, deep = 1.0;
        vec4 mine = near[0];
        // Only half bound to the cubes. Fully, they would line up to columns along the view.
        p = mix(p, at(ray, s + leave * 0.5), 0.6);
        for (int k = 0; k < count; k++) {
            vec3 o = p - near[k].xyz;
            float d = dot(o, o) / (near[k].w * near[k].w);
            if (d < deep) {
                deep = d;
                mine = near[k];
            }
        }
        if (deep < 1.0) {
            // Its skin is torn, or the puffs would look like stones. In the end only shreds are left.
            float torn = noise(vec2(p.x + p.z * 0.7, p.y * 1.3 - p.z * 0.6) * 3.1 + vec2(seconds * 0.25, -seconds * 0.35) + t.seed);
            deep += (0.62 - torn) * 0.75 + thin * (0.35 + 0.9 * (1.0 - torn));
            float gone = clear * (1.0 - exp(-smoothstep(1.0, 0.25, deep) * thick * leave * 7.5)) * smoothstep(0.2, 1.2, s);
            // Each puff is lit from above and from one side, and dark where it meets the next one.
            vec3 up = (p - mine.xyz) / mine.w;
            float lit = clamp(0.40 + dot(up, vec3(0.28, 0.58, 0.16)) + 0.45 * (torn - 0.5), 0.0, 1.0);
            dark += gone * (1.0 - lit);
            bright += gone * lit;
            clear -= gone;
        }
        s += leave;
    }
    // What is left behind the last step is as good as hidden.
    float full = clear <= 0.1 ? 1.0 / (1.0 - clear) : 1.0;
    return vec3(dark, bright, 1.0 - clear) * full;
}

// Spikes, slabs and spears share one walk over the cells of the ground, each holds at most one of them.
vec3 standingVolume(Telegraph t, Ray ray, int kind, float seconds, float since) {
    bool spears = kind == VOLUME_SPEARS;
    if (spears && since < -7.0) {
        return vec3(0.0);
    }
    float reach = t.shape == SHAPE_RECTANGLE ? length(t.size) : t.size.x;
    float cell = clamp(reach * 0.36, 0.62, spears ? 1.35 : 1.05);
    float tall = kind == VOLUME_ROCKS ? clamp(reach * 0.34, 0.65, 1.5) : spears ? 2.5 : clamp(reach * 0.55, 0.9, 2.1);
    float top = spears ? tall + 11.0 * clamp(-since / 7.0, 0.0, 1.0) + 0.2 : tall * 1.25;
    float bottom = -0.5;
    // Only the part of the ray between the lowest and the highest point, inside of the area.
    vec2 span = cylinder(ray, reach + 0.6);
    if (span.x >= span.y) {
        return vec3(0.0);
    }
    float dy = abs(ray.direction.y) < 0.0001 ? 0.0001 : ray.direction.y;
    vec2 slab = vec2(bottom - ray.origin.y, top - ray.origin.y) / dy;
    float s = max(max(span.x, min(slab.x, slab.y)), 0.05), end = min(min(span.y, max(slab.x, slab.y)), ray.limit);
    float aura = 0.0;
    vec2 pace = cell / max(abs(ray.direction.xz), vec2(0.0001));
    for (int i = 0; i < 56 && s < end; i++) {
        vec3 p = at(ray, s);
        vec2 id = floor(p.xz / cell), inner = p.xz / cell - id;
        vec2 ahead = mix(inner, 1.0 - inner, step(0.0, ray.direction.xz)) * pace;
        float leave = min(ahead.x, ahead.y) + 0.004;
        float h = hash(id + t.seed * 1.7 + 0.5);
        vec2 foot = (id + 0.5 + (vec2(h, fract(h * 57.0)) - 0.5) * 0.36) * cell;
        if (h < (spears ? 0.35 : 0.14) || shapeDistance(t, foot) > -0.12) {
            s += leave;
            continue;
        }
        // They break out from the middle to the edge, spears rain down in any order.
        float order = spears ? fract(h * 91.0) * 3.0 - 3.0 : length(foot) / reach * 5.0;
        float moved = clamp((since - order) / (spears ? 4.0 : 2.6), spears ? -1.0 : 0.0, 1.0);
        float height = tall * (0.62 + 0.38 * fract(h * 13.0));
        float lift = spears ? min(moved, 0.0) * -11.0 : (moved * (1.0 + 0.45 * (1.0 - moved)) - 1.0) * (height + 0.35);
        vec3 q = vec3(p.x - foot.x, p.y - lift, p.z - foot.y);
        vec2 hit = standingShape(kind, q, height, h);
        if (hit.x < 0.012 + s * 0.0008 && moved > (spears ? -1.0 : 0.0)) {
            vec2 e = vec2(0.02, 0.0);
            vec3 n = normalize(vec3(standingShape(kind, q + e.xyy, height, h).x, standingShape(kind, q + e.yxy, height, h).x,
                    standingShape(kind, q + e.yyx, height, h).x) - hit.x + 0.00001);
            float sun = clamp(dot(n, normalize(vec3(0.45, 0.8, 0.3))), 0.0, 1.0);
            float rim = pow(1.0 - abs(dot(n, ray.direction)), 3.0);
            float near = smoothstep(0.3, 1.4, s);
            float hot = exp(-max(q.y, 0.0) * 3.2) + exp(-max(since, 0.0) * 0.35) * 0.5;
            if (kind == VOLUME_ROCKS) {
                float grain = noise(q.xy * 7.0 + h * 9.0) * 0.5 + noise(q.zy * 15.0) * 0.5;
                return vec3((0.16 + 0.85 * sun) * (0.55 + 0.65 * grain) + rim * 0.12, hot * 0.42 * grain, 1.25) * near + vec3(0.0, aura, 0.0);
            }
            if (spears) {
                return vec3(0.35 + 0.75 * sun + rim * 0.5, hit.y * 0.75 + hot * 0.25, 0.85) * near + vec3(aura * 0.5, aura, 0.0);
            }
            float wet = pow(clamp(dot(reflect(ray.direction, n), normalize(vec3(0.45, 0.8, 0.3))), 0.0, 1.0), 18.0);
            return vec3(0.18 + 0.75 * sun + rim * 0.75, wet * 0.9 + hit.y * hit.y * 0.35 + hot * 0.12, 1.15) * near + vec3(aura, 0.0, 0.0);
        }
        aura += exp(-max(hit.x, 0.0) * 16.0) * (kind == VOLUME_ROCKS ? 0.004 : 0.022) * step(0.0, q.y + 0.3);
        s += min(max(hit.x, 0.012), leave);
    }
    return vec3(aura, spears ? aura * 0.6 : 0.0, 0.0);
}

// A black sphere that swallows the light around it, with a disc of glowing matter.
vec3 orbVolume(Telegraph t, Ray ray, float seconds, float since) {
    float grown = since < 0.0 ? 0.45 * smoothstep(-max(t.charge, 1.0), 0.0, since) : mix(0.45, 1.0, smoothstep(0.0, 3.0, since));
    float core = clamp(t.size.x * 0.20, 0.32, 0.95) * grown;
    if (core < 0.02) {
        return vec3(0.0);
    }
    vec3 middle = vec3(0.0, 1.35 + core * 0.5 + 0.08 * sin(seconds * 2.0), 0.0);
    vec3 o = ray.origin - middle, d = ray.direction;
    float closest = -dot(o, d);
    float miss = length(o + d * closest);
    float shown = clearing(ray, closest, 0.4);
    float solid = closest > 0.0 && closest - core < ray.limit ? 1.0 - smoothstep(core * 0.93, core, miss) : 0.0;
    float ring = exp(-pow(max(miss - core, 0.0) / (core * 0.13), 1.2)) * (1.0 - solid);
    float halo = exp(-max(miss - core, 0.0) / (core * 0.9));
    vec3 light = vec3(halo * 0.30 * (1.0 - solid), ring * 1.3, 0.0) * shown;
    light.z = max(solid * 1.4, min(halo * 0.55 * shown, 0.7));
    // The disc passes in front of the sphere and behind it. Its light bends over the top.
    vec3 axis = normalize(vec3(0.32 * sin(seconds * 0.4), 1.0, 0.32 * cos(seconds * 0.4)));
    float falling = dot(d, axis);
    float s = abs(falling) < 0.0001 ? -1.0 : -dot(o, axis) / falling;
    shown = clearing(ray, s, 0.25);
    if (shown > 0.0 && !(solid > 0.5 && s > closest)) {
        vec3 q = o + d * s;
        float r = length(q) / core;
        vec2 way = normalize(q.xz + 0.00001);
        vec2 moved = spin(way, seconds * 5.0 + 5.0 / max(r, 0.5));
        float streak = around(moved, 2.6, r * 3.4 + t.seed) * 0.6 + around(moved, 6.0, r * 8.0) * 0.5;
        float band = smoothstep(1.12, 1.45, r) * (1.0 - smoothstep(1.9, 3.6, r));
        // The side that turns towards the viewer is brighter.
        float side = 1.0 + 0.45 * dot(way, normalize(vec2(-d.z, d.x) + 0.00001));
        light.xy += vec2(band * (0.25 + 1.2 * streak * streak), band * exp(-(r - 1.2) * 1.8) * streak * 1.5) * side * shown;
    }
    float arch = exp(-pow((miss - core * 1.42) / (core * 0.12), 2.0)) * smoothstep(-0.2, 0.9, (o + d * closest).y / core);
    light.xy += vec2(arch * 0.45, arch * 0.35) * clearing(ray, closest, 0.4);
    return light;
}

// Fire that stands on the whole area and licks higher along its edge.
vec3 flamesVolume(Telegraph t, Ray ray, float seconds, float since) {
    float reach = t.shape == SHAPE_RECTANGLE ? length(t.size) : t.size.x;
    float tall = clamp(reach * 0.62, 1.2, 3.0);
    vec2 span = cylinder(ray, reach + 0.1);
    if (span.x >= span.y) {
        return vec3(0.0);
    }
    float dy = abs(ray.direction.y) < 0.0001 ? 0.0001 : ray.direction.y;
    vec2 slab = vec2(-0.2 - ray.origin.y, tall - ray.origin.y) / dy;
    float start = max(max(span.x, min(slab.x, slab.y)), 0.1), end = min(min(span.y, max(slab.x, slab.y)), ray.limit);
    if (start >= end) {
        return vec3(0.0);
    }
    const int STEPS = 22;
    float pace = (end - start) / float(STEPS);
    // Every pixel starts a little differently, which hides the steps.
    float s = start + pace * hash(gl_FragCoord.xy + fract(seconds) * 61.0);
    float front = reach * smoothstep(-1.0, 5.0, since) * 1.2;
    vec3 light = vec3(0.0);
    for (int i = 0; i < STEPS; i++, s += pace) {
        vec3 p = at(ray, s);
        float d = shapeDistance(t, p.xz);
        float r = length(p.xz);
        if (d > 0.0 || r > front) {
            continue;
        }
        float h = max(p.y, 0.0) / tall;
        float bend = noise(p.xz * 1.1 + vec2(p.y * 0.8 - seconds * 1.4, t.seed)) - 0.5;
        float a = noise(vec2(p.x * 2.6 + p.z * 1.1 + bend * 2.2, p.y * 1.1 - seconds * 3.6 + t.seed));
        float b = noise(vec2(p.z * 2.6 - p.x * 1.1 - bend * 2.2, p.y * 1.3 - seconds * 4.3 + 31.0));
        float fine = noise(vec2(p.x * 6.5 - p.z * 4.0 + bend * 3.0, p.y * 3.4 - seconds * 7.0 + 57.0));
        float rim = exp(d * 1.9);
        float fuel = (a * b * 2.1 + 0.20 * rim + 0.30 * (fine - 0.5)) * (0.55 + 0.65 * rim);
        // Tongues get thinner towards their tips.
        float body = smoothstep(0.02, 0.20, fuel - h * 0.60) * (1.0 - h);
        float hot = smoothstep(0.24, 0.60, fuel - h * 1.1);
        light += vec3(body * 0.95, hot * 0.60, body * 0.75) * smoothstep(0.2, 1.2, s);
    }
    return light * min(pace, 0.6) * (1.0 + 0.6 * exp(-max(since, 0.0) * 0.3)) * 0.95;
}

// Bolts that strike the area from above, each time at another spot.
vec3 lightningVolume(Telegraph t, Ray ray, float seconds, float since) {
    const float TOP = 13.0;
    float reach = t.shape == SHAPE_RECTANGLE ? length(t.size) : t.size.x;
    float a = max(dot(ray.direction.xz, ray.direction.xz), 0.0001);
    vec3 light = vec3(0.0);
    for (int i = 0; i < 4; i++) {
        float k = float(i), rate = since / 5.0 + k * 0.23;
        float turn = floor(rate), age = fract(rate);
        float h = hash(vec2(turn + 3.0, k * 7.0 + t.seed));
        float far = sqrt(fract(h * 47.0)) * 0.85;
        vec2 foot = t.shape == SHAPE_RECTANGLE ? (vec2(h, fract(h * 47.0)) * 2.0 - 1.0) * t.size * 0.85
                : vec2(sin(h * 2.0 * PI), cos(h * 2.0 * PI)) * far * t.size.x;
        if (t.shape == SHAPE_CONE) {
            float side = (h * 2.0 - 1.0) * t.halfAngle * 0.85;
            foot = vec2(sin(side), cos(side)) * max(far, 0.25) * t.size.x;
        }
        float power = exp(-age * 4.5) * (0.6 + 0.4 * sin(age * 70.0));
        vec2 axis = foot;
        float s = 0.0, y = 0.0;
        // The closest point moves with the bends of the bolt, two rounds are enough.
        for (int j = 0; j < 3; j++) {
            s = dot(axis - ray.origin.xz, ray.direction.xz) / a;
            y = ray.origin.y + ray.direction.y * s;
            float up = clamp(y, 0.0, TOP);
            vec2 bends = vec2(noise(vec2(up * 0.9, h * 91.0)), noise(vec2(up * 0.9, h * 57.0 + 20.0))) - 0.5;
            bends += (vec2(noise(vec2(up * 3.6, h * 33.0)), noise(vec2(up * 3.6, h * 71.0 + 9.0))) - 0.5) * 0.42;
            axis = foot + bends * min(up, 1.6) * 0.95;
        }
        float shown = clearing(ray, s, 0.2);
        if (shown > 0.0 && y > -0.1 && y < TOP) {
            float miss = length(ray.origin.xz + ray.direction.xz * s - axis);
            float width = max(0.030, s * 0.0014);
            float fade = 1.0 - smoothstep(TOP * 0.45, TOP, y);
            light += vec3(exp(-miss * 5.0) * 0.50, exp(-miss * miss / (width * width)) * 1.6 + exp(-miss * 16.0) * 0.45, 0.0) * power * fade * shown;
        }
        // The flash where it strikes.
        vec3 p = vec3(foot.x, 0.15, foot.y) - ray.origin;
        float near = dot(p, ray.direction);
        float burst = length(p - ray.direction * near);
        light += vec3(exp(-burst * 2.4) * 0.40, exp(-burst * 6.0) * 0.9, 0.0) * power * clearing(ray, near, 0.05);
    }
    return light;
}

#endif
