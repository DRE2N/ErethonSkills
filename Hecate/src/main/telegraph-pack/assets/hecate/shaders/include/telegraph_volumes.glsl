#ifndef HECATE_TELEGRAPH_VOLUMES_GLSL
#define HECATE_TELEGRAPH_VOLUMES_GLSL

// Light that stands in the air above a telegraph. Everything is cut off where the scene begins, so creatures and walls
// hide what is behind them. Every volume returns x: primary colour, y: secondary colour, z: how much it darkens.

const int VOLUME_SHIFT = 5;
const int VOLUME_BLADES = 1;
const int VOLUME_SLASH = 2;
const int VOLUME_VORTEX = 3;
const int VOLUME_DOME = 4;
const int VOLUME_PILLAR = 5;
const int VOLUME_WAVE = 6;
const int VOLUME_BEAM = 7;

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

// Distance to the border of a hexagon, 0.5 in its middle.
float hexagon(vec2 p) {
    const vec2 STEP = vec2(1.0, 1.7320508);
    vec2 a = mod(p, STEP) - STEP * 0.5, b = mod(p - STEP * 0.5, STEP) - STEP * 0.5;
    vec2 c = abs(dot(a, a) < dot(b, b) ? a : b);
    return 0.5 - max(dot(c, STEP * 0.5), c.x);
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
        float border = ice ? cracks(flat_ / cell / 1.4 + t.seed).x : hexagon(flat_ / cell);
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

vec3 volume(Telegraph t, vec3 direction, float limit, float seconds) {
    int kind = t.flags >> VOLUME_SHIFT;
    float since = t.age - t.charge;
    if (kind == 0 || since < 0.0 && kind != VOLUME_PILLAR && kind != VOLUME_VORTEX) {
        return vec3(0.0);
    }
    vec2 o = toLocal(-t.center.xz, t.yaw), d = toLocal(direction.xz, t.yaw);
    Ray ray = Ray(vec3(o.x, -t.center.y, o.y), vec3(d.x, direction.y, d.y), limit);
    if (kind == VOLUME_SLASH) return slashVolume(t, ray);
    if (kind == VOLUME_WAVE) return waveVolume(t, ray, seconds, since);
    if (kind == VOLUME_BEAM) return beamVolume(t, ray, seconds, since);
    if (kind == VOLUME_PILLAR) return since < -4.0 ? vec3(0.0) : pillarVolume(t, ray, seconds, since);
    if (kind == VOLUME_DOME) return domeVolume(t, ray, seconds, since);
    float grown = smoothstep(0.0, 4.0, since);
    if (kind == VOLUME_BLADES) return bladesVolume(t, ray, seconds) * grown;
    return vortexVolume(t, ray, seconds) * (since < 0.0 ? 0.6 * smoothstep(0.0, t.charge, t.age) : mix(t.charge > 0.0 ? 0.6 : 0.0, 1.0, grown));
}

#endif
