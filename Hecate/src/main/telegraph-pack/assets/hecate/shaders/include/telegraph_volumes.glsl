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
const int VOLUME_SKULL = 17;
const int VOLUME_SWORD = 18;
const int VOLUME_SINGULARITY = 19;
const int VOLUME_ERUPTION = 20;
const int VOLUME_SERAPH = 21;
const int VOLUME_MAW = 22;

// Volumes that hide what is behind them instead of only shining on it.
bool isSolid(int kind) {
    return kind >= VOLUME_SPIKES && kind <= VOLUME_ORB || kind == VOLUME_SKULL || kind == VOLUME_SWORD
            || kind == VOLUME_SINGULARITY || kind == VOLUME_ERUPTION || kind == VOLUME_MAW;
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
    if (kind == VOLUME_ROCKS || kind == VOLUME_ERUPTION) {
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

// Spikes, slabs and spears share one walk over the cells of the ground, each holds at most one of them.
vec3 standingVolume(Telegraph t, Ray ray, int kind, float seconds, float since) {
    bool spears = kind == VOLUME_SPEARS;
    if (spears && since < -7.0) {
        return vec3(0.0);
    }
    float reach = t.shape == SHAPE_RECTANGLE ? length(t.size) : t.size.x;
    float cell = clamp(reach * 0.36, 0.62, spears ? 1.35 : 1.05);
    bool eruption = kind == VOLUME_ERUPTION;
    float tall = eruption ? clamp(reach * 0.52, 0.9, 2.7) : kind == VOLUME_ROCKS ? clamp(reach * 0.34, 0.65, 1.5) : spears ? 2.5 : clamp(reach * 0.55, 0.9, 2.1);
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
        if (eruption) {
            // Everything leans away from the middle, as if something had come up there.
            height *= 0.65 + 0.35 * length(foot) / reach;
            q.xz -= normalize(foot + 0.001) * max(q.y, 0.0) * 0.60;
        }
        vec2 hit = standingShape(kind, q, height, h);
        if (hit.x < 0.012 + s * 0.0008 && moved > (spears ? -1.0 : 0.0)) {
            vec2 e = vec2(0.02, 0.0);
            vec3 n = normalize(vec3(standingShape(kind, q + e.xyy, height, h).x, standingShape(kind, q + e.yxy, height, h).x,
                    standingShape(kind, q + e.yyx, height, h).x) - hit.x + 0.00001);
            float sun = clamp(dot(n, normalize(vec3(0.45, 0.8, 0.3))), 0.0, 1.0);
            float rim = pow(1.0 - abs(dot(n, ray.direction)), 3.0);
            float near = smoothstep(0.3, 1.4, s);
            float hot = exp(-max(q.y, 0.0) * 3.2) + exp(-max(since, 0.0) * 0.35) * 0.5;
            if (eruption) {
                // Lava runs through the stone and cools down slowly.
                float grain = noise(q.xy * 7.0 + h * 9.0) * 0.5 + noise(q.zy * 15.0) * 0.5;
                float vein = abs(noise(vec2(q.x + q.z, q.y) * 2.6 + h * 31.0) - 0.5);
                float lava = smoothstep(0.075, 0.0, vein) * exp(-max(since, 0.0) * 0.05) + hot * 0.8;
                return vec3((0.12 + 0.75 * sun) * (0.5 + 0.6 * grain), lava * 1.5, 1.25) * near + vec3(0.0, aura, 0.0);
            }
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
