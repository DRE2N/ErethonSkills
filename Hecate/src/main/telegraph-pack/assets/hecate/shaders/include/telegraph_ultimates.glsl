#ifndef HECATE_TELEGRAPH_ULTIMATES_GLSL
#define HECATE_TELEGRAPH_ULTIMATES_GLSL

// One volume for the ultimate of every discipline. They return the same as the volumes they are built from.

// What surrounds a model and what it stirs up. Everything solid in an ultimate is a model of Daedalus.

// The same ray in coordinates whose z runs towards the viewer, for light that should show its face to everybody.
Ray facingRay(Ray ray, vec3 middle) {
    vec2 f = normalize(ray.origin.xz + vec2(0.0001, 0.0));
    mat2 turn = mat2(f.y, f.x, -f.x, f.y);
    vec2 o = turn * ray.origin.xz, d = turn * ray.direction.xz;
    return Ray(vec3(o.x, ray.origin.y, o.y) - middle, vec3(d.x, ray.direction.y, d.y), ray.limit);
}

float pointGlow(Ray ray, vec3 p, float size, out float s) {
    s = dot(p - ray.origin, ray.direction);
    return exp(-length(p - at(ray, s)) / size) * clearing(ray, s + 0.3, 0.1);
}

// Distance at which the ray passes a height.
float levelReach(Ray ray, float level) {
    return (level - ray.origin.y) / (abs(ray.direction.y) < 0.0001 ? 0.0001 : ray.direction.y);
}

// How close the ray comes to the upright line through the middle, and where.
float axisMiss(Ray ray, out float s) {
    s = -dot(ray.origin.xz, ray.direction.xz) / max(dot(ray.direction.xz, ray.direction.xz), 0.00001);
    return length(at(ray, s).xz);
}

// Sparks that are thrown up from a place and fall again.
float sparks(Ray ray, vec3 from, int count, float force, float lift, float since, float seed) {
    float light = 0.0;
    for (int i = 0; i < count; i++) {
        float h = hash(vec2(float(i) + 1.5, seed)), g = fract(h * 57.0), age = max(since - fract(h * 23.0) * 2.0, 0.0);
        vec3 way = vec3(sin(h * 2.0 * PI) * (0.06 + 0.17 * g), lift * (0.7 + 0.5 * fract(h * 91.0)), cos(h * 2.0 * PI) * (0.06 + 0.17 * g)) * force;
        vec3 p = from + way * age - vec3(0.0, 0.026 * age * age, 0.0);
        float s;
        light += pointGlow(ray, p, 0.05 + 0.07 * g, s) * step(-0.1, p.y) * step(0.01, age);
    }
    return light;
}

// Smoke and lost souls that wind around a creature. They close in while the time runs out.
vec3 soulsVolume(Telegraph t, Ray ray, float seconds, float since) {
    float done = t.total < 4000.0 ? clamp(t.age / t.total, 0.0, 1.0) : 0.5;
    float opened = smoothstep(0.0, 10.0, since), tall = 1.6;
    float wide = t.size.x * mix(1.05, 0.62, done * done), pace = 1.1 + 1.5 * done;
    vec3 light = vec3(0.0);
    for (int shell = 0; shell < 3; shell++) {
        float k = float(shell);
        vec2 hits = cylinder(ray, wide * (1.0 - 0.27 * k));
        for (int i = 0; i < 2 && hits.x < hits.y; i++) {
            float s = i == 0 ? hits.x : hits.y;
            float shown = clearing(ray, s, 0.25);
            vec3 p = at(ray, s);
            float h = p.y / tall;
            if (shown <= 0.0 || h < 0.0 || h > 1.0) continue;
            vec2 way = spin(normalize(p.xz), p.y * 0.9 - seconds * pace * (1.0 + 0.3 * k));
            float smoke = around(way, 1.9, p.y * 0.9 - seconds * 1.1 + k * 9.0) * 0.65 + around(way, 4.6, p.y * 1.9 - seconds * 2.3 + k * 5.0) * 0.45;
            float veil = smoothstep(0.50, 0.86, smoke) * smoothstep(0.0, 0.08, h) * (1.0 - h);
            // Bright threads at the edge of the smoke.
            float thread = smoothstep(0.05, 0.0, abs(smoke - 0.60)) * (1.0 - h);
            light += vec3(veil * 0.60 + thread * 0.22, thread * 0.45 * (0.4 + done), veil * 0.55) * shown * (i == 0 ? 0.8 : 0.6);
        }
    }
    // Souls with a tail, each on its own way up.
    for (int i = 0; i < 6; i++) {
        float h = hash(vec2(float(i) + 0.5, t.seed)), run = fract(seconds * (0.22 + 0.12 * h) * pace + h * 7.0);
        for (int j = 0; j < 5; j++) {
            float late = run - float(j) * 0.022;
            if (late < 0.0) break;
            float turn = h * 2.0 * PI + late * 7.5;
            vec3 p = vec3(sin(turn) * wide * (1.0 - 0.45 * late), late * tall * 1.05, cos(turn) * wide * (1.0 - 0.45 * late));
            float s, tail = 1.0 - float(j) / 5.0;
            light.xy += vec2(0.55, 0.9) * pointGlow(ray, p, 0.045 + 0.05 * tail, s) * tail * sin(run * PI);
        }
    }
    // It lasts long, so it stays quiet.
    return light * opened * vec3(0.55, 0.55, 0.8);
}

// A straight thread of light between two places.
float strandGlow(Ray ray, vec3 a, vec3 b, float width) {
    vec3 way = b - a, from = ray.origin - a;
    float ww = max(dot(way, way), 0.0001), dw = dot(ray.direction, way), below = ww - dw * dw;
    float k = clamp((dot(from, way) - dot(from, ray.direction) * dw) / max(below, 0.0001), 0.0, 1.0);
    float s;
    vec3 p = a + way * k;
    s = dot(p - ray.origin, ray.direction);
    return exp(-length(p - at(ray, s)) / (width + max(s, 0.0) * 0.0012)) * clearing(ray, s, 0.1);
}

// A shaft of light with rings of letters around it. They sink while the charge runs and hit the ground with it.
vec3 verdictVolume(Telegraph t, Ray ray, float seconds, float since) {
    float ready = t.charge > 0.0 ? clamp(t.age / t.charge, 0.0, 1.0) : 1.0, formed = smoothstep(0.0, 0.3, ready);
    float gone = since > 0.0 ? exp(-since * 0.16) : 1.0, size = t.size.x;
    vec3 light = vec3(0.0);
    float s, miss = axisMiss(ray, s);
    vec3 p = at(ray, s);
    if (p.y > -0.3) {
        float width = size * (0.05 + 0.16 * ready * ready) * (since > 0.0 ? 1.0 + 1.5 * (1.0 - gone) : 1.0);
        vec2 across = vec2(dot(p.xz, normalize(vec2(ray.direction.z, -ray.direction.x) + 0.00001)), p.y);
        float streak = noise(vec2(across.x * 5.0 / size * 6.0 + 30.0, across.y * 0.22 + seconds * 1.3));
        float shaft = exp(-pow(miss / width, 1.5)) * (0.35 + 0.75 * streak) * smoothstep(20.0, 6.0, p.y);
        light.xy += vec2(0.42, 0.16) * shaft * formed * gone * clearing(ray, s, 0.5);
    }
    float slam = since < 0.0 ? clamp(1.0 + since / 5.0, 0.0, 1.0) : 1.0;
    for (int i = 0; i < 4; i++) {
        float k = float(i), high = mix(3.0 + 3.1 * k, 1.5 + 2.2 * k, ready);
        float level = high * (1.0 - slam * slam) + 0.12 + 0.25 * k * slam;
        float reach = levelReach(ray, level), shown = clearing(ray, reach, 0.3);
        if (shown <= 0.0) continue;
        vec3 q = at(ray, reach);
        float ring = size * (0.62 - 0.11 * k) * mix(0.5, 1.0, formed) + max(since, 0.0) * (0.34 - 0.05 * k);
        float r = length(q.xz) - ring, footprint = reach * 0.0016, turn = atan(q.x, q.z) / (2.0 * PI);
        float line = exp(-pow(r / (0.05 + footprint), 2.0)) + 0.6 * exp(-pow((r + 0.55) / (0.03 + footprint), 2.0));
        // Letters between both lines.
        float cells = floor(ring * 7.0), cell = turn * cells + seconds * (i % 2 == 0 ? 0.9 : -0.9);
        vec2 mark = vec2(fract(cell) * 2.0 - 1.0, (r + 0.275) / 0.19);
        float id = hash(vec2(mod(floor(cell), cells), k + t.seed));
        float letter = smoothstep(0.24, 0.10, abs(mark.x - 0.5 * (id - 0.5))) * step(abs(mark.y), 1.0)
                + smoothstep(0.24, 0.10, abs(mark.y - 1.4 * fract(id * 31.0) + 0.7)) * step(abs(mark.x), 0.62);
        light.xy += (vec2(0.60, 0.50) * line + vec2(0.35, 0.95) * min(letter, 1.0) * smoothstep(0.06, 0.0, footprint)) * shown
                * smoothstep(0.08 * k, 0.15 + 0.08 * k, ready) * (since > 0.0 ? exp(-since * 0.22) : 1.0);
    }
    // Threads from the eight marks around the circle to the tip of the spear. A short charge means that it was called early. They fall with it and lie on the ground like cracks.
    float held = t.charge < 20.0 ? 1.0 : smoothstep(6.0, 12.0, t.age), tip = mix(12.3, 0.15, slam * slam), flare = since > 0.0 ? 1.8 * exp(-since * 0.20) : 0.25 + 0.75 * ready * ready;
    if (held > 0.0 && flare > 0.02) {

        for (int i = 0; i < 8; i++) {
            float turn = float(i) * PI * 0.25;
            vec3 post = vec3(sin(turn) * size, 0.15, cos(turn) * size);
            float run = fract(seconds * 1.1 + float(i) * 0.375), s;
            light.xy += vec2(0.22, 0.75) * strandGlow(ray, post, mix(post, vec3(0.0, tip, 0.0), held), 0.035 + 0.05 * max(since > 0.0 ? flare * 0.5 : 0.0, slam)) * flare;
            if (since < 0.0) {
                light.xy += vec2(0.7, 0.9) * pointGlow(ray, mix(post, vec3(0.0, tip, 0.0), run), 0.07, s) * sin(run * PI) * held * flare;
                light.xy += vec2(0.20, 0.65) * pointGlow(ray, post, 0.22, s) * (0.5 + 0.5 * ready);
                // A low fence of light, so that the edge can be seen from inside.
                light.xy += vec2(0.55, 0.45) * strandGlow(ray, post, post + vec3(0.0, 1.5 * held, 0.0), 0.05) * (0.5 + 0.5 * ready);
            }
        }
    }
    if (since > -4.0) light.xy += pillarVolume(t, ray, seconds, since).xy * 0.7;
    if (since >= 0.0) {
        light.xy += waveVolume(t, ray, seconds, since).xy * 0.6;
        light.xy += vec2(0.9, 0.9) * sparks(ray, vec3(0.0, 0.3, 0.0), 10, size * 0.3, 0.42, since, t.seed);
    }
    return light;
}

// Blood that is drawn in around the victim while the charge runs, and bursts with the blow.
vec3 bloodtideVolume(Telegraph t, Ray ray, float seconds, float since) {
    float ready = t.charge > 0.0 ? clamp(t.age / t.charge, 0.0, 1.0) : 1.0, tall = 2.7;
    // Everything keeps its proportion to the trap. Half a second after the blow nothing is left.
    float scale = t.size.x / 2.3, over = 1.0 - smoothstep(4.0, 10.0, since);
    if (over <= 0.0) return vec3(0.0);
    t.size.x = 2.3;
    ray = Ray(ray.origin / scale, ray.direction, ray.limit / scale);
    vec3 light = vec3(0.0);
    for (int shell = 0; shell < 3; shell++) {
        float k = float(shell);
        float radius = since < 0.0 ? t.size.x * mix(1.5 - 0.3 * k, 0.35 + 0.12 * k, ready * ready)
                : t.size.x * (0.3 + (0.75 + 0.45 * k) * (1.0 - exp(-since * 0.30)));
        vec2 hits = cylinder(ray, radius);
        for (int i = 0; i < 2 && hits.x < hits.y; i++) {
            float s = i == 0 ? hits.x : hits.y;
            float shown = clearing(ray, s, 0.2);
            vec3 p = at(ray, s);
            if (shown <= 0.0 || p.y < -0.2 || p.y > tall * 1.4) continue;
            vec2 way = normalize(p.xz);
            if (since < 0.0) {
                // Ribbons that wind upwards and get thin at both ends.
                float cell = atan(p.x, p.z) / (2.0 * PI) * 3.0 + p.y * 0.42 - seconds * 1.7 + k * 0.37, lane = fract(cell);
                float body = smoothstep(0.0, 0.05, lane) * smoothstep(0.34, 0.05, lane);
                float torn = smoothstep(0.30, 0.62, around(way, 3.0, p.y * 2.4 - seconds * 3.0 + k * 7.0));
                float edge = smoothstep(0.05, 0.0, abs(lane - 0.04));
                float h = sin(clamp(p.y / tall, 0.0, 1.0) * PI);
                light += vec3(body * torn * 1.15 + edge * 0.45, edge * 1.1 * torn, body * torn * 0.75) * h * shown * smoothstep(0.0, 0.3, ready);
            } else {
                // A crown of blood with drops along its rim.
                float jag = around(way, 3.4, k * 11.0 + t.seed), fine = around(way, 11.0, k * 5.0);
                float top = tall * (0.85 - 0.18 * k) * (0.35 + 0.9 * jag * jag + 0.25 * fine) * (1.0 - exp(-since * 0.8)) * exp(-since * 0.10);
                float h = p.y / max(top, 0.05);
                float sheet = smoothstep(1.0, 0.75, h) * (0.25 + 0.75 * h * h) * (0.5 + 0.8 * around(way, 7.0, p.y * 1.5 - since * 0.3));
                float rim = smoothstep(0.16, 0.0, abs(h - 0.93));
                light += vec3(sheet * 1.1 + rim * 0.6, rim * 0.55, sheet * 0.8) * exp(-since * 0.20) * shown;
            }
        }
    }
    // The blow itself: light that falls with the blade, a flash in the wound and a fountain out of it.
    float s, miss = axisMiss(ray, s), y = at(ray, s).y, shown = clearing(ray, s, 0.3);
    if (since > -3.0 && since < 4.0 && y > 0.0 && shown > 0.0) {
        float front = since < 0.0 ? -since * 2.6 : 0.0;
        float streak = exp(-pow(miss / 0.16, 1.4)) + 0.30 * exp(-miss * 2.6);
        light.xy += vec2(0.9, 1.1) * streak * smoothstep(front - 0.2, front + 0.5, y) * smoothstep(front + 2.8, front + 0.8, y) * exp(-max(since, 0.0) * 0.9) * shown;
    }
    if (since >= 0.0) {
        float flash, glow = pointGlow(ray, vec3(0.0, 2.5, 0.0), 0.80, flash);
        light.xy += vec2(1.9, 1.7) * glow * exp(-since * 0.55) * clearing(ray, flash, 0.3);
        float top = 4.6 * (1.0 - exp(-(since + 0.5) * 0.8)) * exp(-since * 0.13);
        if (y > 0.2 && y < top && shown > 0.0) {
            float h = y / top, width = 0.45 + 1.1 * h;
            vec2 flat2 = normalize(vec2(ray.direction.z, -ray.direction.x) + 0.00001);
            float side = dot(at(ray, s).xz, flat2) / width;
            float drops = noise(vec2(side * 4.4 + t.seed, y * 1.3 - since * 0.8));
            float body = exp(-side * side * 1.6) * smoothstep(0.30, 0.55, drops + 0.25 * (1.0 - h)) * smoothstep(1.0, 0.7, h);
            light += vec3(1.5 * body, 1.2 * body * smoothstep(0.50, 0.80, drops), 1.0 * body) * exp(-since * 0.15) * shown;
        }
        light.xy += vec2(1.5, 0.45) * sparks(ray, vec3(0.0, 2.4, 0.0), 12, 1.0, 0.24, since, t.seed) * exp(-since * 0.06);
    }
    return light * over;
}

// The light around the black hole of a circle. With a charge it falls in, and bursts when the charge lands.
vec3 blackHole(Telegraph t, Ray ray, float seconds, float since) {
    const vec3 MIDDLE = vec3(0.0, 2.2, 0.0);
    bool falls = t.charge > 0.0;
    float done = falls ? clamp(t.age / t.charge, 0.0, 1.0) : 0.0, opened = falls ? 1.0 : smoothstep(0.0, 9.0, t.age);
    // First it swells, then everything is gone within a few ticks.
    float size = opened * (falls ? (1.0 + 0.5 * smoothstep(0.0, 0.45, done)) * (1.0 - smoothstep(0.62, 1.0, done)) : 1.0), core = 1.12 * size;
    vec3 light = vec3(0.0), o = ray.origin - MIDDLE, d = ray.direction;
    Ray r = Ray(o, d, ray.limit);
    float closest = -dot(o, d), miss = length(o + d * closest), shown = clearing(ray, closest, 0.4), s;
    if (since < 0.0 || !falls) {
        // A thin ring of bent light, and the glow that is swallowed behind it.
        light.xy += vec2(0.55, 1.5) * exp(-pow((miss - core * 1.13) / (0.055 + closest * 0.0012), 2.0)) * shown * min(size * 2.0, 1.0);
        light += vec3(0.55, 0.0, 0.35) * exp(-max(miss - core, 0.0) / 0.9) * step(core, miss) * shown * opened;
        // Two discs, one of them steep, out of streaks that spiral inwards.
        for (int i = 0; i < 2; i++) {
            vec3 axis = normalize(i == 0 ? vec3(0.22 * sin(seconds * 0.5), 1.0, 0.22 * cos(seconds * 0.5)) : vec3(0.85, 1.0, -0.5));
            float falling = dot(d, axis);
            s = abs(falling) < 0.0001 ? -1.0 : -dot(o, axis) / falling;
            float seen = clearing(ray, s, 0.25);
            if (seen <= 0.0) continue;
            vec3 q = o + d * s;
            float far = length(q) / max(size, 0.05), last = i == 0 ? 4.6 : 3.1;
            if (far < 1.15 || far > last) continue;
            vec2 way = spin(normalize(q.xz + 0.00001), seconds * (2.6 + 3.0 * done) + 3.4 / far);
            float streak = around(way, 2.4, far * 1.9 + seconds * 2.2 + float(i) * 11.0) * 0.6 + around(way, 6.5, far * 4.5 + seconds * 4.0) * 0.5;
            float band = smoothstep(1.15, 1.5, far) * smoothstep(last, last * 0.45, far);
            light += vec3(0.95 * smoothstep(0.35, 0.85, streak), 1.3 * smoothstep(0.62, 0.95, streak), 0.35 * streak) * band * seen * opened * (i == 0 ? 1.0 : 0.5);
        }
        // Threads that are pulled up from the edge of the field.
        for (int i = 0; i < 7; i++) {
            float h = hash(vec2(float(i) + 0.5, t.seed)), run = fract(seconds * (0.55 + 0.35 * h + done) + h * 5.0), k = 1.0 - run * run;
            float turn = h * 2.0 * PI + float(i) * 0.9 + run * 1.8, off = t.size.x * 0.95 * k;
            vec3 p = vec3(sin(turn) * off, mix(0.0, -2.0, k * k) + 0.3, cos(turn) * off);
            light.xy += vec2(0.7, 1.0) * pointGlow(r, p, 0.05 + 0.06 * run, s) * sin(run * PI) * opened;
        }
    }
    if (falls && since > -4.0) {
        float k = since < 0.0 ? 1.0 + since / 4.0 : exp(-since * 0.45);
        light.xy += vec2(1.3, 1.9) * k * pointGlow(r, vec3(0.0), since < 0.0 ? 0.35 : 1.1, s);
        // A flat star, as through the lens of a scope.
        Ray seen = facingRay(ray, MIDDLE);
        s = -seen.origin.z / (abs(seen.direction.z) < 0.0001 ? 0.0001 : seen.direction.z);
        vec2 q = abs(at(seen, s).xy);
        float wide = t.size.x * (since < 0.0 ? 0.45 * k : 1.1 * (1.0 - exp(-(since + 0.5) * 0.9)));
        float beam = exp(-q.y / (0.05 + 0.10 * k)) * smoothstep(wide, 0.0, q.x) + 0.6 * exp(-q.x / (0.04 + 0.08 * k)) * smoothstep(wide * 0.55, 0.0, q.y);
        light.xy += vec2(0.8, 1.5) * beam * k * clearing(seen, s + 0.9, 0.4);
    }
    if (since >= 0.0 && falls) {
        // A shell that flies out, thin and quickly gone.
        float radius = t.size.x * 1.15 * (1.0 - exp(-(since + 0.4) * 0.45));
        vec2 hits = sphere(r, radius);
        float rim = hits.x < hits.y ? pow(clamp(miss / radius, 0.0, 1.0), 7.0) : exp(-(miss - radius) * 6.0);
        light.xy += vec2(0.7, 1.0) * rim * exp(-since * 0.35) * shown;
        light.xy += vec2(0.9, 1.0) * sparks(ray, MIDDLE, 16, t.size.x * 0.42, 0.16, since, t.seed) * exp(-since * 0.08);
        light.xy += waveVolume(t, ray, seconds, since).xy;
    }
    return light;
}

// A black ray in a sheath of light, wound in two strands. During the charge a black sphere grows at its start.
vec3 singularityVolume(Telegraph t, Ray ray, float seconds, float since) {
    if (t.shape != SHAPE_RECTANGLE) return blackHole(t, ray, seconds, since);
    const float HEIGHT = 1.25;
    float halfLength = t.size.y;
    float gone = exp(-max(since - 6.0, 0.0) * 0.16);
    vec3 light = vec3(0.0);
    // The sphere at its start.
    Telegraph orb = t;
    orb.shape = SHAPE_CIRCLE;
    orb.size = vec2(3.0 * (since < 0.0 ? 1.0 : gone));
    Ray moved = Ray(ray.origin - vec3(0.0, 0.0, -halfLength + 2.4), ray.direction, ray.limit);
    light = orbVolume(orb, moved, seconds, min(since, 0.0));
    vec3 o = ray.origin - vec3(0.0, HEIGHT + 0.25, 0.0), d = ray.direction;
    float a = max(dot(d.xy, d.xy), 0.00001);
    float nearest = -dot(o.xy, d.xy) / a;
    float start = -halfLength + 2.4;
    if (since < 0.0) {
        // Matter is drawn along the later path into the sphere.
        float s = clamp(nearest, 0.0, ray.limit);
        vec3 p = o + d * s;
        float miss = length(p.xy), done = clamp(t.age / max(t.charge, 1.0), 0.0, 1.0);
        float inside = step(start, p.z) * step(p.z, halfLength);
        float flow = noise(vec2(p.z * 1.4 + seconds * 16.0, atan(p.x, p.y) * 0.8 + t.seed));
        float thread = exp(-miss / (0.03 + s * 0.0014)) + exp(-miss * 5.0) * smoothstep(0.55, 0.85, flow) * 0.5;
        light.xy += vec2(0.5, 0.45) * thread * inside * done * done * clearing(ray, s, 0.2);
        for (int i = 0; i < 4; i++) {
            float run = fract(seconds * 1.6 + float(i) * 0.25);
            float z = mix(start + min(halfLength * 1.2, 9.0), start, run * run);
            float reach = abs(d.z) < 0.0001 ? -1.0 : (z - o.z) / d.z;
            float shown = clearing(ray, reach, 0.2);
            float r = length((o + d * reach).xy), ring = 0.35 + 1.5 * (1.0 - run);
            light.xy += vec2(0.7, 0.5) * exp(-pow((r - ring) / (0.045 + reach * 0.0012), 2.0)) * shown * run * done;
        }
        return light;
    }
    float tip = mix(start, halfLength, clamp(since / 2.0, 0.0, 1.0));
    float width = clamp(t.size.x * 0.40, 0.25, 0.80) * gone * (1.0 + 0.6 * exp(-since * 0.7));
    float core = width * 0.55;
    float shownCore = clearing(ray, nearest, 0.3);
    vec3 p = o + d * nearest;
    float miss = length(p.xy);
    float along = smoothstep(start - 0.1, start + 0.3, p.z) * smoothstep(tip + 0.1, tip - 0.4, p.z);
    float solid = nearest > 0.0 && nearest - core < ray.limit ? 1.0 - smoothstep(core * 0.88, core, miss) : 0.0;
    solid *= along;
    if (solid > 0.5) light *= 0.0;
    float pulse = 0.75 + 0.5 * noise(vec2(p.z * 0.9 - seconds * 26.0, t.seed));
    float sheath = exp(-pow(max(miss - core, 0.0) / (width * 0.20), 1.2)) * (1.0 - solid);
    float halo = exp(-max(miss - core, 0.0) / (width * 1.1)) * (1.0 - solid);
    light += vec3(halo * 0.60, sheath * 1.6 * pulse, max(halo * 0.5, solid * 1.4)) * along * vec3(vec2(shownCore), max(shownCore, solid));
    // Two strands wind around it.
    float shell = width * 1.75;
    float b = dot(o.xy, d.xy), root = b * b - a * (dot(o.xy, o.xy) - shell * shell);
    if (root > 0.0) {
        root = sqrt(root);
        for (int i = 0; i < 2; i++) {
            float s = (-b + (i == 0 ? -root : root)) / a;
            float shown = clearing(ray, s, 0.2);
            vec3 q = o + d * s;
            if (shown <= 0.0 || q.z < start || q.z > tip || i == 1 && solid > 0.5) continue;
            float turn = fract((atan(q.x, q.y) + q.z * 1.5 - seconds * 14.0) / PI) - 0.5;
            float strand = exp(-pow(turn * PI * shell / (0.07 + s * 0.0012), 2.0)) + 0.35 * exp(-abs(turn) * 14.0);
            light.xy += vec2(0.75, 0.70) * strand * shown;
        }
    }
    // Rings that burst along the way.
    for (int i = 0; i < 6; i++) {
        float z = mix(start, halfLength, (float(i) + 0.5) / 6.0), age = since - 2.0 * (z - start) / (2.0 * halfLength);
        float s = abs(d.z) < 0.0001 ? -1.0 : (z - o.z) / d.z;
        float shown = clearing(ray, s, 0.25);
        if (shown <= 0.0 || age < 0.0) continue;
        float r = length((o + d * s).xy), ring = width * 1.2 + 2.3 * (1.0 - exp(-age * 0.28));
        float line = exp(-pow((r - ring) / (0.06 + s * 0.0012), 2.0)) + 0.4 * smoothstep(ring - 0.9, ring, r) * step(r, ring);
        light.xy += vec2(0.85, 0.65) * line * exp(-age * 0.20) * shown * (solid > 0.5 && s > nearest ? 0.0 : 1.0);
    }
    return light;
}

// Lava breaks out of the ground from the middle to the edge, with dust and glowing stones. During a charge the ground
// already glows, and what is loose is drawn up.
vec3 eruptionVolume(Telegraph t, Ray ray, float seconds, float since) {
    float reach = t.size.x;
    vec3 light = vec3(0.0);
    if (since < 0.0) {
        float ready = clamp(t.age / max(t.charge, 1.0), 0.0, 1.0);
        // Seams of light that stand higher and higher over the cracks.
        for (int shell = 0; shell < 2; shell++) {
            float k = float(shell), tall = reach * (0.05 + 0.20 * ready * ready) * (1.0 - 0.3 * k);
            vec2 hits = cylinder(ray, reach * (0.30 + 0.34 * k));
            for (int i = 0; i < 2 && hits.x < hits.y; i++) {
                float s = i == 0 ? hits.x : hits.y;
                vec3 p = at(ray, s);
                if (p.y < -0.2 || p.y > tall * 1.2) continue;
                vec2 way = normalize(p.xz);
                float seam = smoothstep(0.52, 0.80, around(way, 4.0 + 3.0 * k, k * 13.0 + t.seed)), h = max(p.y, 0.0) / tall;
                float flow = 0.5 + 0.7 * around(way, 9.0, p.y * 1.6 - seconds * 4.0);
                light.xy += vec2(0.25, 0.85) * seam * flow * (1.0 - h) * (1.0 - h) * ready * clearing(ray, s, 0.3) * (i == 0 ? 0.8 : 0.5);
            }
        }
        for (int i = 0; i < 12; i++) {
            float h = hash(vec2(float(i) + 0.5, t.seed)), run = fract(t.age * (0.035 + 0.03 * h) + h * 7.0), lap = reach * (0.25 + 0.6 * fract(h * 17.0)), turn = h * 40.0 + run, s;
            light.xy += vec2(0.3, 1.3) * pointGlow(ray, vec3(sin(turn) * lap, run * reach * (0.25 + 0.35 * ready), cos(turn) * lap), 0.04 + 0.04 * fract(h * 31.0), s) * sin(run * PI) * ready;
        }
        return light;
    }
    float cooled = exp(-since * 0.07);
    light.xy += waveVolume(t, ray, seconds, since).xy * vec2(0.55, 1.4);
    for (int shell = 0; shell < 4; shell++) {
        float k = float(shell), age = since - 1.2 * k;
        if (age < 0.0) break;
        vec2 hits = cylinder(ray, reach * (0.22 + 0.25 * k));
        // Jets that shoot up once and then only lick out of the cracks.
        float tall = reach * (0.78 - 0.11 * k) * (1.0 - exp(-age * 0.9)) * mix(0.14, 1.0, exp(-age * 0.20));
        for (int i = 0; i < 2 && hits.x < hits.y; i++) {
            float s = i == 0 ? hits.x : hits.y;
            float shown = clearing(ray, s, 0.3);
            vec3 p = at(ray, s);
            if (shown <= 0.0 || p.y < -0.3 || p.y > tall * 1.5) continue;
            vec2 way = normalize(p.xz);
            float places = smoothstep(0.34, 0.74, around(way, 2.6 + 1.5 * k, k * 13.0 + t.seed) * 0.7 + around(way, 9.0, k * 5.0) * 0.4);
            float tongue = around(way, 7.0 + 3.0 * k, p.y * 1.8 - seconds * 5.0 + k * 3.0) * 0.6 + around(way, 19.0, p.y * 3.5 - seconds * 8.0) * 0.5;
            float h = max(p.y, 0.0) / max(tall, 0.05), fire = smoothstep(0.0, 0.8, places * (0.25 + 1.25 * tongue) - h * 0.9) * places;
            light += vec3(fire * 0.55, fire * (1.55 - 0.7 * h), fire * 0.25) * cooled * shown * (i == 0 ? 0.9 : 0.6);
        }
    }
    // Dust that rolls outwards.
    vec2 hits = cylinder(ray, reach * (0.5 + 0.75 * (1.0 - exp(-since * 0.14))));
    for (int i = 0; i < 2 && hits.x < hits.y; i++) {
        float s = i == 0 ? hits.x : hits.y;
        float shown = clearing(ray, s, 0.6);
        vec3 p = at(ray, s);
        float h = p.y / (reach * 0.42);
        if (shown <= 0.0 || h < -0.1 || h > 1.0) continue;
        vec2 way = normalize(p.xz);
        float cloud = around(way, 3.0, p.y * 0.8 - since * 0.10) * 0.6 + around(way, 8.0, p.y * 1.9 - since * 0.16) * 0.4;
        float dust = smoothstep(0.25 + 0.5 * h, 0.75 + 0.4 * h, cloud + 0.2) * exp(-since * 0.11);
        light += vec3(dust * 0.55, 0.0, dust * 0.5) * shown;
    }
    float force = clamp(reach / 4.0, 0.7, 1.6);
    light.xy += vec2(0.35, 1.9) * sparks(ray, vec3(0.0), 22, force, 0.45, since, t.seed);
    // The column in the middle.
    float s, miss = axisMiss(ray, s);
    vec3 p = at(ray, s);
    float h = max(p.y, 0.0) / max(reach * 1.25 * (1.0 - exp(-since * 0.45)), 0.1);
    float torn = noise(vec2(p.x * 2.0 + p.z * 2.0 + 30.0, p.y * 1.1 - since * 0.55));
    float column = smoothstep(reach * (0.15 + 0.15 * h), 0.0, miss) * smoothstep(1.0, 0.45, h + (torn - 0.5) * 0.8) * step(-0.2, p.y);
    light.xy += vec2(0.5, 1.5) * column * (0.4 + torn) * exp(-since * 0.13) * clearing(ray, s, 0.4);
    return light;
}

// How the wings stand. x: lifted, y: swept to the front, both as angles, z: how far the feathers are folded.
vec3 seraphPose(Telegraph t, int stage, float seconds) {
    float flap = seconds * 20.0 * 2.0 * PI / 14.0, calm = seconds * 20.0 * 2.0 * PI / 48.0, age = t.age;
    vec3 flight = vec3(0.30 + 0.62 * sin(flap), -0.45 - 0.30 * cos(flap), 0.10);
    vec3 spread = vec3(0.34 + 0.10 * sin(calm), -0.34 - 0.08 * cos(calm), 0.0);
    vec3 high = vec3(1.02, -0.70, 0.25), low = vec3(-0.62, -0.10, 0.05);
    if (stage == 0) {
        // Folded around the back, thrown up, then one strong beat after the other.
        vec3 pose = mix(vec3(-0.5, -1.2, 1.0), high, smoothstep(0.0, 4.0, age));
        pose = mix(pose, low, smoothstep(5.0, 9.0, age));
        return mix(pose, flight, smoothstep(9.0, 14.0, age));
    }
    if (stage == 1) {
        return mix(flight, vec3(1.15 + 0.03 * sin(seconds * 60.0), -1.05, 0.85), smoothstep(0.0, 3.0, age));
    }
    if (stage == 2) {
        // Down with the blow in tick 4.
        vec3 pose = mix(high, low, smoothstep(0.5, 4.0, age));
        return mix(pose, spread, smoothstep(6.0, 15.0, age));
    }
    return mix(mix(spread, low, 0.7), spread, age < 2.0 ? 1.0 - smoothstep(0.0, 2.0, age) : smoothstep(2.0, 10.0, age));
}

// One flat wing from its root at 0, u outwards and v upwards. x: the vanes, y: quills and edges.
vec2 featherWing(vec2 p, float folded, float seconds, float seed) {
    vec2 light = vec2(0.0);
    for (int i = 0; i < 10; i++) {
        float k = float(i) / 9.0;
        // The arm rises to the wrist, where the long feathers begin. The others hang from it.
        vec2 root = k < 0.55 ? mix(vec2(0.06, 0.0), vec2(0.62, 0.34), k / 0.55) : mix(vec2(0.62, 0.34), vec2(0.78, 0.36), (k - 0.55) / 0.45);
        float way = mix(mix(-1.50, 0.42, pow(k, 1.25)), 0.30, folded * 0.8);
        float len = mix(0.42, 1.12, pow(k, 1.1)) * (k > 0.95 ? 0.93 : 1.0);
        vec2 q = p - root;
        float c = cos(way), s = sin(way);
        q = vec2(q.x * c + q.y * s, q.y * c - q.x * s);
        // Slightly curved like a blade.
        q.y += 0.16 * q.x * q.x;
        float along = q.x / len;
        if (along < -0.1 || along > 1.0) continue;
        float width = 0.085 * smoothstep(-0.1, 0.25, along) * sqrt(max(1.0 - along * along, 0.0));
        float side = abs(q.y) / max(width, 0.001);
        float inside = smoothstep(1.0, 0.80, side);
        float burn = noise(vec2(along * 4.0 - seconds * 3.5 + seed + float(i) * 7.0, q.y * 16.0));
        float body = inside * mix(0.55, 0.42, along) * (0.45 + 1.0 * burn);
        float edge = exp(-pow((side - 0.88) / 0.16, 2.0)) * (0.35 + 0.55 * along) + exp(-side * 7.0) * 0.38 * (1.0 - along);
        // The one further out lies on top, so they stay single feathers instead of one bright cloud.
        light = mix(light, vec2(body, edge * 0.75), smoothstep(1.15, 0.95, side));
    }
    return light;
}

// Burning wings on the back of a creature and a small sun behind its head. The angle carries what the wings do, the
// inner radius how many of the eight rays of the sun are lit.
vec3 seraphVolume(Telegraph t, Ray ray, float seconds, float since) {
    int stage = int(t.halfAngle / PI * 8.0 + 0.5);
    float opened = stage == 0 ? smoothstep(0.0, 5.0, since) : 1.0, size = stage < 2 ? 1.25 : 1.15;
    vec3 pose = seraphPose(t, stage, seconds), light = vec3(0.0);
    for (int i = 0; i < 2; i++) {
        float side = i == 0 ? 1.0 : -1.0;
        // A plane that turns around the spine.
        vec3 root = vec3(side * 0.10, 1.28, -0.24), out_ = vec3(side * cos(pose.y), 0.0, sin(pose.y)), normal = vec3(-out_.z, 0.0, out_.x);
        float speed = dot(ray.direction, normal), s = dot(root - ray.origin, normal) / (abs(speed) < 0.0001 ? 0.0001 : speed);
        float shown = clearing(ray, s, 0.08);
        if (shown <= 0.0) continue;
        vec3 hit = at(ray, s) - root;
        vec2 p = vec2(dot(hit, out_), hit.y) / (size * (0.35 + 0.65 * opened));
        float far = length(p);
        if (far > 2.1 || p.x < -0.15) continue;
        // The tips follow the shoulder.
        float turn = -pose.x * (1.15 - 0.30 * far), c = cos(turn), d = sin(turn);
        vec2 wing = featherWing(vec2(p.x * c - p.y * d, p.y * c + p.x * d), pose.z, seconds, side * 3.0);
        light.xy += wing * vec2(1.7, 1.0) * shown * opened;
        light.z = max(light.z, min(wing.x * 2.4, 0.8) * shown * opened);
    }
    // The sun. In the dive it is out of the way.
    float s = (-0.34 - ray.origin.z) / (abs(ray.direction.z) < 0.0001 ? 0.0001 : ray.direction.z), shown = clearing(ray, s, 0.08) * opened;
    vec2 p = at(ray, s).xy - vec2(0.0, 1.78);
    float r = length(p);
    if (shown > 0.0 && r < 1.1) {
        float lit = floor(t.innerRadius * 8.0 + 0.5), angle = atan(p.x, p.y) / (2.0 * PI);
        float full = lit > 7.5 ? 0.75 + 0.35 * sin(seconds * 9.0) : 0.0, grown = 1.0 + 0.25 * t.innerRadius;
        light.xy += vec2(0.8, 0.7) * exp(-pow((r - 0.40 * grown) / 0.028, 2.0)) * shown;
        float cell = fract(angle + 1.0 / 16.0 + 1.0) * 8.0, number = floor(cell), across = (fract(cell) - 0.5) * 2.0 * PI / 8.0 * r;
        float ray_ = smoothstep(0.065 * smoothstep(0.86 * grown, 0.46 * grown, r), 0.0, abs(across)) * smoothstep(0.44 * grown, 0.48 * grown, r);
        light.xy += vec2(1.5, 1.3 + full) * ray_ * step(number + 0.5, lit) * shown;
        light.xy += vec2(0.25, 0.12) * exp(-r * 3.0) * (1.0 + 2.0 * t.innerRadius) * shown;
    }
    // The same eight around the feet, because the caster does not see their own back.
    s = (0.07 - ray.origin.y) / min(ray.direction.y, -0.0001);
    shown = clearing(ray, s, 0.03);
    r = length(at(ray, s).xz);
    if (stage > 1 && shown > 0.0 && r < 2.8) {
        vec2 foot = at(ray, s).xz;
        float part = fract(atan(foot.x, foot.y) / (2.0 * PI) + 1.0625) * 8.0, lit = floor(t.innerRadius * 8.0 + 0.5);
        float gap = smoothstep(0.5, 0.42, abs(fract(part) - 0.5)), on = step(floor(part) + 0.5, lit);
        float line = exp(-pow((r - 2.2) / mix(0.02, 0.045, on), 2.0)), glow = exp(-abs(r - 2.2) * 6.0) * on;
        light.xy += vec2(0.25 + 1.6 * on, 1.3 * on) * line * gap * shown + vec2(0.35, 0.0) * glow * gap * shown;
    }
    return light;
}

// One sheet of painted fire. along in blocks, y above the ground.
vec3 fireSheet(float along, float y, float tall, float seconds, float seed) {
    float crest = tall * (0.45 + 0.75 * noise(vec2(along * 1.3 + seed, seconds * 2.3)));
    float h = max(y, 0.0) / max(crest, 0.1);
    float bend = (noise(vec2(along * 0.9 - seed, y * 1.2 - seconds * 2.6)) - 0.5) * 0.7 * h;
    float lick = noise(vec2((along + bend) * 3.2 + seed, y * 0.9 - seconds * 4.0)), fine = noise(vec2((along + bend) * 8.0, y * 2.6 - seconds * 7.5 + seed));
    // Separate tongues at the top, one glowing body at the bottom.
    float fuel = lick * 0.85 + fine * 0.35 + 0.35 * (1.0 - h);
    float body = smoothstep(0.0, 0.16, fuel - h * 0.95) * smoothstep(1.25, 0.85, h) * smoothstep(-0.05, 0.0, y);
    float hot = smoothstep(0.45, 1.05, fuel - h * 0.9);
    return vec3(body * (0.50 + 0.45 * lick), hot * 0.60 * body, body * 0.85);
}

// A wall of fire: across the middle of a rectangle, from one side to the other, or along the edge of a circle.
vec3 curtainVolume(Telegraph t, Ray ray, float seconds, float since) {
    bool ring = t.shape == SHAPE_CIRCLE;
    float tall = (ring ? 1.25 : 2.1) * smoothstep(0.0, 5.0, since);
    vec3 light = vec3(0.0);
    vec2 hits = cylinder(ray, t.size.x);
    for (int i = 0; i < 3; i++) {
        float s, along, side = 1.0;
        if (ring) {
            if (i == 2 || hits.x >= hits.y) break;
            s = i == 0 ? hits.x : hits.y;
            vec3 p = at(ray, s);
            // Twice around, so that the noise closes where it begins.
            along = abs(atan(p.x, p.z)) * t.size.x;
            along += p.x < 0.0 ? 40.0 : 0.0;
            side = mix(1.0, smoothstep(0.0, 0.25, abs(p.x)), 0.25);
        } else {
            // Three sheets behind each other give it a body.
            float speed = abs(ray.direction.z) < 0.0001 ? 0.0001 : ray.direction.z;
            s = (-0.38 * float(i) - ray.origin.z) / speed;
            along = at(ray, s).x;
            side = smoothstep(t.size.x + 0.15, t.size.x - 0.35, abs(along));
        }
        float shown = clearing(ray, s, 0.25) * side;
        if (shown <= 0.0) continue;
        vec3 sheet = fireSheet(along, at(ray, s).y, tall * (i == 1 && !ring ? 1.0 : 0.85), seconds, t.seed + float(i) * 13.0) * shown;
        light.xy += sheet.xy * (ring ? 0.8 : 0.62);
        light.z = max(light.z, sheet.z);
    }
    return light;
}

// A sun that bursts out of the middle. Its rays lie between the blades of the model that breaks out with it.
vec3 sunburstVolume(Telegraph t, Ray ray, float seconds, float since) {
    float size = t.size.x, run = clamp(since / 8.0, 0.0, 1.0), front = size * (1.0 - pow(1.0 - run, 2.6)), fade = 1.0 - smoothstep(6.0, 17.0, since);
    vec3 light = waveVolume(t, ray, seconds, since) * 0.8;
    // A shell that opens and tears.
    vec2 hits = sphere(ray, max(front, 0.2));
    for (int i = 0; i < 2 && hits.x < hits.y; i++) {
        float s = i == 0 ? hits.x : hits.y, shown = clearing(ray, s, 0.4);
        if (shown <= 0.0) continue;
        vec3 n = at(ray, s) / max(front, 0.2);
        if (n.y < -0.02) continue;
        float rim = pow(1.0 - abs(dot(n, ray.direction)), 2.5), torn = around(normalize(n.xz + 0.0001), 3.0, n.y * 4.0 - since * 0.12 + t.seed);
        light.xy += vec2(0.75, 0.55) * (rim + 0.10) * smoothstep(run * 0.75 - 0.15, run * 0.75 + 0.15, torn) * shown * (1.0 - run * 0.55) * (1.0 - smoothstep(6.0, 11.0, since));
    }
    // Long rays on the ground that thin out.
    float s = levelReach(ray, 0.25), shown = clearing(ray, s, 0.5);
    if (shown > 0.0) {
        vec3 p = at(ray, s);
        float r = length(p.xz), along = r / (size * 1.25), turn = atan(p.x, p.z) / (2.0 * PI);
        float cell = turn * 12.0 + 0.5, off = abs(fract(cell) - 0.5) * 2.0 * PI * r / 12.0, id = hash(vec2(mod(floor(cell), 12.0), t.seed));
        float reach = 1.0 - pow(1.0 - clamp(since / 5.0, 0.0, 1.0), 3.0), wide = 0.42 * (1.0 - along) * (0.5 + 0.8 * id) * fade + 0.01;
        if (along < reach && since > 0.0) {
            light.xy += (vec2(0.9, 0.5) * exp(-off / wide) + vec2(0.1, 0.9) * exp(-off / (wide * 0.25))) * (1.0 - along) * smoothstep(0.0, 0.1, along) * fade * shown;
        }
    }
    // The core, a column above it and what is thrown up.
    float core, miss = axisMiss(ray, core), high = at(ray, core).y;
    light.xy += vec2(0.8, 0.9) * pointGlow(ray, vec3(0.0, 0.9, 0.0), 0.16 * size, s) * exp(-since * 0.28);
    if (high > -0.2) light.xy += vec2(0.55, 0.45) * exp(-miss / (0.05 * size + 0.05 * since)) * exp(-high * 0.16) * exp(-since * 0.22) * clearing(ray, core, 0.5);
    light.xy += vec2(0.8, 0.9) * sparks(ray, vec3(0.0, 0.3, 0.0), 20, size * 0.34, 0.40, since, t.seed);
    return light;
}

// A shield of light over a circle: honeycombs that flare up one after the other, and veils that hang between them.
vec3 sanctumVolume(Telegraph t, Ray ray, float seconds, float since) {
    float radius = t.size.x * 0.985, height = clamp(radius * 0.62, 2.6, 6.0);
    float grown = 1.0 - pow(1.0 - clamp(since / 16.0, 0.0, 1.0), 3.0);
    vec3 light = vec3(0.0);
    vec2 hits = cylinder(ray, radius);
    for (int i = 0; i < 2 && hits.x < hits.y; i++) {
        float s = i == 0 ? hits.x : hits.y;
        float shown = clearing(ray, s, 0.3);
        vec3 p = at(ray, s);
        float h = p.y / (height * grown + 0.01);
        if (shown <= 0.0 || h < -0.1 || h > 1.0) continue;
        vec2 way = normalize(p.xz);
        // A whole number of combs, so that they meet again behind the back.
        float combs = floor(2.0 * PI * radius / 0.95);
        vec3 hex = hexagon(vec2(atan(p.x, p.z) / (2.0 * PI) * combs, p.y / 0.95) + 60.0);
        float flare = pow(0.5 + 0.5 * sin(p.y * 1.5 - seconds * 2.2 + around(way, 1.5, 3.0) * 9.0), 5.0);
        float veil = around(way, 5.0, seconds * 0.25) * around(way, 13.0, -seconds * 0.35) * 2.0;
        float line = smoothstep(0.08 + s * 0.0012, 0.02, hex.x), fade = (1.0 - h) * (1.0 - h);
        vec3 wall = vec3(line * (0.16 + 0.60 * flare) + veil * 0.34 * fade + fade * 0.10, line * flare * 0.55 + veil * veil * 0.22 * fade, 0.10 * fade);
        wall.xy += vec2(0.55, 0.45) * exp(-abs(h - 1.0) * height * 9.0);
        light += wall * shown * (i == 0 && hits.x > 0.0 ? 0.5 : 0.9);
    }
    // Light from the crown above the middle, in the nine blocks below it.
    float s, miss = axisMiss(ray, s), high = at(ray, s).y;
    if (high > -0.2 && high < 9.4) {
        float wide = mix(0.9, 2.3, high / 9.4);
        vec2 across = vec2(dot(at(ray, s).xz, normalize(vec2(ray.direction.z, -ray.direction.x) + 0.00001)), high);
        float streak = noise(vec2(across.x * 4.0 / wide * 1.4 + 30.0, across.y * 0.2 + seconds * 0.9));
        light.xy += vec2(0.30, 0.22) * exp(-pow(miss / wide, 2.0)) * (0.15 + 1.1 * streak * streak) * smoothstep(9.4, 8.0, high) * clearing(ray, s, 0.6) * smoothstep(2.0, 7.0, length(ray.origin.xz));
    }
    // Light that falls from the top of the shield.
    for (int i = 0; i < 8; i++) {
        float h = hash(vec2(float(i) + 0.5, t.seed)), run = fract(seconds * (0.10 + 0.08 * h) + h * 5.0), reach;
        float turn = h * 50.0, lap = radius * (0.25 + 0.7 * fract(h * 19.0));
        vec3 q = vec3(sin(turn) * lap, (1.0 - run) * height, cos(turn) * lap);
        light.xy += vec2(0.7, 0.7) * pointGlow(ray, q, 0.05, reach) * sin(run * PI);
    }
    return light * grown;
}

// Threads that bind a demon to the body below it, and the fire it came out of.
vec3 loomVolume(Telegraph t, Ray ray, float seconds, float since) {
    float radius = clamp(t.size.x * 0.52, 0.65, 2.0), tall = 2.5, opened = smoothstep(0.0, 8.0, since);
    // It tears itself free at the seventh tick, and the threads tear again and again shortly before the end.
    float torn = exp(-pow((since - 6.5) / (since < 6.5 ? 2.4 : 4.5), 2.0)), late = t.total < 4000.0 ? smoothstep(60.0, 0.0, t.total - t.age) : 0.0;
    vec3 light = vec3(0.0);
    vec2 hits = cylinder(ray, radius);
    for (int i = 0; i < 2 && hits.x < hits.y; i++) {
        float s = i == 0 ? hits.x : hits.y;
        float shown = clearing(ray, s, 0.12);
        vec3 p = at(ray, s);
        float h = p.y / tall;
        if (shown <= 0.0 || h < 0.0 || h > 1.15) continue;
        float angle = atan(p.x, p.z) / (2.0 * PI);
        float left = angle * 4.0 + p.y * 1.35 - seconds * 0.9, right = angle * 4.0 - p.y * 1.35 + seconds * 0.9;
        float a = abs(fract(left) - 0.5), b = abs(fract(right) - 0.5), wide = 0.13;
        // Which of both runs on top changes at every crossing.
        bool over = mod(floor(left) + floor(right), 2.0) < 0.5;
        float first = smoothstep(wide, wide * 0.4, a), second = smoothstep(wide, wide * 0.4, b);
        if (over) second *= 1.0 - smoothstep(wide * 1.7, wide, a); else first *= 1.0 - smoothstep(wide * 1.7, wide, b);
        float core = smoothstep(0.05, 0.0, a) * step(0.05, first) + smoothstep(0.05, 0.0, b) * step(0.05, second);
        float glow = 0.55 + 0.45 * sin(p.y * 6.0 - seconds * 9.0 + angle * 12.0);
        glow *= 1.0 - late * step(0.55, noise(vec2(seconds * 9.0, h * 3.0)));
        float ends = smoothstep(0.0, 0.10, h) * smoothstep(opened * 1.12, opened * 1.12 - 0.35, h + 0.14 * noise(vec2(angle * 30.0, seconds)));
        float side = i == 0 ? 1.0 : 0.55;
        light += vec3((first + second) * (0.38 + 0.30 * glow), core * (0.35 + 0.65 * glow), (first + second) * 0.35) * ends * shown * side;
    }
    // Fire that licks up from the ring on the ground, and shoots up when the demon tears itself free.
    for (int shell = 0; shell < 2; shell++) {
        float k = float(shell), high = mix(1.1 + 0.5 * late, 5.2 - 1.2 * k, torn) * smoothstep(0.0, 3.0, since);
        vec2 ring = cylinder(ray, t.size.x * (0.98 - 0.34 * k) * (1.0 + 0.25 * torn * k));
        for (int i = 0; i < 2 && ring.x < ring.y; i++) {
            float s = i == 0 ? ring.x : ring.y;
            vec3 p = at(ray, s);
            if (p.y < -0.1 || p.y > high * 1.3) continue;
            vec2 way = normalize(p.xz);
            float h = max(p.y, 0.0) / high;
            float tongue = around(way, 3.5 + 2.0 * k, p.y * 0.9 - seconds * 3.2 + k * 7.0) * 0.65 + around(way, 9.0, p.y * 2.2 - seconds * 5.5 + k * 3.0) * 0.5;
            float fire = smoothstep(0.30 + 0.55 * h, 0.95 + 0.25 * h, tongue + 0.25 * torn) * (1.0 - h * 0.6);
            light += vec3(fire * 0.95, fire * fire * (0.5 + 0.9 * torn), fire * 0.4) * clearing(ray, s, 0.25) * (i == 0 ? 0.8 : 0.55) * (0.55 + 0.45 * torn + 0.4 * late);
        }
    }
    // The heat in which the shoulders of the demon stand.
    float heat = exp(-length(at(ray, max(dot(vec3(0.0, 2.7, 0.0) - ray.origin, ray.direction), 0.0)) - vec3(0.0, 2.7, 0.0)) * 0.95);
    light.xy += vec2(0.30, 0.10) * heat * opened * (1.0 + 2.6 * torn + 0.25 * sin(seconds * 3.0)) * smoothstep(1.0, 4.0, length(ray.origin.xz));
    for (int i = 0; i < 14; i++) {
        float h = hash(vec2(float(i) + 0.5, t.seed)), run = fract(seconds * (0.35 + 0.3 * h) + h * 7.0), reach;
        float angle = h * 40.0 + run * 3.0, lap = t.size.x * (0.55 + 0.75 * fract(h * 17.0)) * (1.0 - 0.35 * run);
        vec3 q = vec3(sin(angle) * lap, 0.1 + (3.0 + 2.2 * fract(h * 23.0)) * run, cos(angle) * lap);
        light.xy += vec2(0.7, 1.1) * pointGlow(ray, q, 0.035 + 0.04 * fract(h * 71.0), reach) * sin(run * PI) * opened;
    }
    return light;
}

// The flames on the body of the demon: where they start, how high they get and how wide they are. +x is the right, +z the front.
const int DEMON_FLAMES = 15;
const vec4 DEMON_FLAME[DEMON_FLAMES] = vec4[](
        vec4(-0.40, 1.22, -0.10, 1.05), vec4(0.42, 1.12, -0.10, 1.15), vec4(-0.20, 1.20, -0.30, 1.35), vec4(0.20, 1.05, -0.30, 1.30),
        vec4(0.02, 0.70, -0.34, 1.45), vec4(0.00, 1.55, -0.26, 0.95), vec4(-0.56, 0.72, -0.04, 0.85), vec4(0.55, 0.58, -0.04, 0.95),
        vec4(-0.34, 0.45, -0.16, 1.00), vec4(0.32, 0.28, -0.16, 0.95), vec4(-0.16, 0.02, -0.18, 0.85), vec4(0.20, 0.00, -0.18, 0.70),
        vec4(-0.18, -0.05, 0.14, 0.42), vec4(0.20, -0.05, 0.12, 0.34), vec4(-0.50, 1.00, -0.08, 0.80));

// Black fire on the body of a creature. Its flames are flat and look at the viewer, and where they touch they are one fire.
vec3 darkfireVolume(Telegraph t, Ray ray, float seconds, float since) {
    // Has to match the sizes that Weave gives the area.
    float power = clamp((t.size.x - 1.65) / 0.65, 0.0, 1.0), late = t.total < 4000.0 ? smoothstep(60.0, 0.0, t.total - t.age) : 0.0;
    float torn = exp(-pow((since - 4.5) / (since < 4.5 ? 2.2 : 4.0), 2.0)), opened = smoothstep(0.0, 4.0, since);
    // Shortly before the end it goes out again and again.
    float beat = 1.0 - late * 0.75 * step(0.55, noise(vec2(seconds * 7.0, t.seed)));
    vec3 light = vec3(0.0);
    vec2 ahead = ray.direction.xz / max(length(ray.direction.xz), 0.0001);
    vec2 across = vec2(ahead.y, -ahead.x);
    float fire = -1.0, seen = 0.0, rooted = 0.0, middle;
    if (axisMiss(ray, middle) < 1.6) {
        float y0 = at(ray, middle).y, x0 = dot(ray.origin.xz, across);
        // It leans and tears more the higher it gets. One noise for all flames keeps them together.
        float lean = (noise(vec2(y0 * 1.5 - seconds * 2.6, t.seed)) - 0.5) * 0.55 + (noise(vec2(y0 * 4.5 - seconds * 5.5, t.seed + 7.0)) - 0.5) * 0.16;
        float eaten = noise(vec2((x0 + lean * 0.4) * 6.5 + t.seed, y0 * 1.7 - seconds * 4.2)) * 0.66 + noise(vec2((x0 + lean * 0.4) * 14.0, y0 * 3.6 - seconds * 7.0 + 9.0)) * 0.34;
        for (int i = 0; i < DEMON_FLAMES; i++) {
            vec4 flame = DEMON_FLAME[i];
            float s = dot(flame.xz - ray.origin.xz, ahead) / max(length(ray.direction.xz), 0.0001);
            float shown = clearing(ray, s, 0.05);
            if (shown <= 0.0) continue;
            // Each one breathes on its own.
            float own = 0.72 + 0.5 * noise(vec2(seconds * 1.7 + float(i) * 5.3, float(i) * 3.1));
            float high = flame.w * own * (0.85 + 0.80 * power + 0.9 * torn) * opened, wide = 0.15 + 0.12 * flame.w + 0.05 * power;
            float v = (at(ray, s).y - flame.y) / max(high, 0.05) + 0.12;
            if (v < 0.0 || v > 1.0) continue;
            // It comes out of the body below and stands free above.
            float x = x0 - dot(flame.xz, across) * mix(0.55, 1.08, smoothstep(0.0, 0.6, v)) + lean * v;
            float shape = smoothstep(0.0, 0.30, v) * (1.0 - v * v);
            float f = shape - abs(x) / (wide * (0.45 + 0.55 * smoothstep(0.0, 0.40, v))) * (0.45 + 0.35 * v) - eaten * (0.55 + 0.60 * v) + 0.22;
            if (f * shown > fire) {
                fire = f * shown;
                seen = shown;
                // Where a flame begins it grows out of the body, so nothing may end there.
                rooted = smoothstep(0.02, 0.24, v);
            }
        }
    }
    if (fire > -0.2) {
        float body = smoothstep(0.0, 0.12, fire), rim = exp(-pow((fire - 0.03) / 0.055, 2.0)), core = exp(-pow((fire - 0.03) / 0.016, 2.0));
        // Fainter tongues inside of the black.
        float inner = exp(-pow((fire - 0.30) / 0.045, 2.0));
        float hot = smoothstep(0.62, 0.85, noise(vec2(dot(ray.origin.xz, across) * 3.0, at(ray, middle).y * 1.6 - seconds * 2.4)));
        light.xy = vec2(rim * 1.5 + inner * 0.55 + body * 0.08, core * (0.15 + 0.65 * hot) + rim * 0.35 * torn) * seen * beat * rooted;
        // The dark half is wider than the edge, or the edge would be pink in front of a bright sky.
        light.z = max(body, smoothstep(-0.10, 0.0, fire)) * 1.25 * seen * rooted;
    }
    // Embers that are drawn into the body.
    for (int i = 0; i < 10; i++) {
        float h = hash(vec2(float(i) + 0.5, t.seed)), run = fract(seconds * (0.45 + 0.35 * h) + h * 7.0), reach;
        float angle = h * 40.0 + run * 2.2, lap = mix(t.size.x * 1.05, 0.25, run * run);
        vec3 q = vec3(sin(angle) * lap, 0.15 + 2.0 * fract(h * 23.0) + 0.3 * run, cos(angle) * lap);
        float ember = pointGlow(ray, q, 0.025 + 0.025 * fract(h * 71.0), reach) * sin(run * PI) * opened * (0.5 + 0.5 * power);
        light += vec3(1.5, 0.35, 1.2 * (1.0 - min(light.z, 1.0))) * ember;
    }
    return light;
}

// The slam of the demon. During the charge a thread of fire hangs down to the place, then a crown of black fire bursts
// outwards and everything that glows is drawn back into the middle.
vec3 hellfireVolume(Telegraph t, Ray ray, float seconds, float since) {
    float reach = t.size.x, s;
    vec3 light = vec3(0.0);
    float miss = axisMiss(ray, s);
    vec3 p = at(ray, s);
    if (since < 0.0) {
        float ready = clamp(t.age / max(t.charge, 1.0), 0.0, 1.0), low = mix(4.5, 0.0, smoothstep(0.0, 0.8, ready));
        float sway = 0.08 * sin(p.y * 4.0 - seconds * 11.0), thin = 0.05 + 0.16 * ready * ready;
        float line = smoothstep(low - 0.2, low + 0.4, p.y) * smoothstep(5.6, 4.8, p.y) * clearing(ray, s, 0.3);
        light.xy += vec2(1.5 * exp(-abs(miss + sway) / (thin * 1.5)), 0.5 * exp(-miss / (thin * 0.5))) * line;
        light.z = 1.4 * exp(-miss / (thin * 4.0)) * line;
        for (int i = 0; i < 10; i++) {
            float h = hash(vec2(float(i) + 0.5, t.seed)), run = fract(t.age * (0.06 + 0.05 * h) + h * 7.0), lap = reach * (1.0 - run * run), turn = h * 40.0 + run;
            light.xy += vec2(1.0, 0.35) * pointGlow(ray, vec3(sin(turn) * lap, 0.2 + 0.8 * fract(h * 17.0), cos(turn) * lap), 0.05 + 0.04 * h, s) * sin(run * PI) * ready;
        }
        return light;
    }
    float gone = exp(-since * 0.13), flash = exp(-since * 0.55);
    for (int shell = 0; shell < 4; shell++) {
        float k = float(shell), age = since - 0.8 * k;
        if (age < 0.0) break;
        // The outermost crown stands at the edge, so that it shows how far the blow reaches.
        float radius = reach * (1.0 - 0.24 * k) * (1.0 - exp(-age * 0.55 - 0.3));
        float high = reach * (0.75 - 0.06 * k) * (1.0 - exp(-age * 0.8)) * mix(0.35, 1.0, exp(-age * 0.16));
        vec2 hits = cylinder(ray, radius);
        for (int i = 0; i < 2 && hits.x < hits.y; i++) {
            float side = i == 0 ? 1.0 : 0.7;
            s = i == 0 ? hits.x : hits.y;
            float shown = clearing(ray, s, 0.3);
            p = at(ray, s);
            if (shown <= 0.0 || p.y < -0.3 || p.y > high * 1.4) continue;
            vec2 way = normalize(p.xz);
            float h = max(p.y, 0.0) / max(high, 0.05);
            float fine = radius * 1.7;
            float tongue = around(way, fine, p.y * 0.7 - seconds * 3.4 + k * 7.0) * 0.62 + around(way, fine * 2.6, p.y * 1.7 - seconds * 6.0 + k * 3.0) * 0.48;
            float height = tongue - 0.26 - 0.60 * h + 0.25 * flash;
            float body = smoothstep(0.0, 0.2, height);
            float rim = exp(-pow((height - 0.04) / 0.06, 2.0)), inner = exp(-pow((height - 0.04) / 0.018, 2.0));
            light.xy += vec2(rim * 1.2 + body * 0.06, inner * 0.3 + rim * flash * 0.5) * shown * side * gone;
            // Black in front of whatever is behind it, also just outside of the edge, or that would be pink in front of a bright sky.
            light.z = max(light.z, smoothstep(-0.12, 0.02, height) * 1.3 * shown * side * sqrt(gone));
        }
    }
    // The blow itself: one shaft that is gone at once.
    miss = axisMiss(ray, s);
    p = at(ray, s);
    float shaft = smoothstep(6.5, 3.5, p.y) * step(-0.3, p.y) * clearing(ray, s, 0.4);
    light.xy += vec2(1.8 * exp(-miss / (0.08 * reach)), 0.9 * exp(-miss / (0.02 * reach))) * shaft * flash;
    light.z = max(light.z, 1.4 * exp(-miss / (0.16 * reach)) * shaft * flash);
    for (int i = 0; i < 18; i++) {
        float h = hash(vec2(float(i) + 0.5, t.seed)), turn = h * 40.0, age = since / 16.0;
        // Out with the blow, and back in when it is over.
        float lap = reach * (0.5 + 0.6 * fract(h * 13.0)) * sin(min(age * 1.4 + 0.1, 1.0) * PI);
        light.xy += vec2(1.2, 0.5) * pointGlow(ray, vec3(sin(turn) * lap, 0.3 + 2.4 * fract(h * 29.0) * sin(min(age, 1.0) * PI), cos(turn) * lap), 0.06 + 0.05 * h, s)
                * (1.0 - smoothstep(0.7, 1.0, age));
    }
    return light;
}

// A small storm around the body: torn wind low around the legs, sparks that jump along the wheel of swords, and now and
// then a bolt from above. The first bolt strikes when the storm begins.
vec3 tempestVolume(Telegraph t, Ray ray, float seconds, float since) {
    float radius = max(t.size.x, 1.0), opened = smoothstep(0.0, 6.0, since), struck = exp(-since * 0.22);
    Telegraph wind = t;
    wind.size = vec2(radius * 1.35, 0.0);
    // Thinner above the hips, so that the swords stay clear.
    float s, miss = axisMiss(ray, s), low = smoothstep(2.0, 0.5, at(ray, s).y);
    vec3 light = miss > radius * 3.0 ? vec3(0.0) : vortexVolume(wind, ray, seconds * 1.5) * vec3(0.75, 0.75, 0.45) * mix(0.30, 1.0, low) * (1.0 + 1.5 * struck);
    for (int shell = 0; shell < 2; shell++) {
        vec2 hits = cylinder(ray, radius * (0.80 + 0.62 * float(shell)));
        for (int i = 0; i < 2 && hits.x < hits.y; i++) {
            float s = i == 0 ? hits.x : hits.y;
            float shown = clearing(ray, s, 0.1);
            vec3 p = at(ray, s);
            if (shown <= 0.0 || p.y < -0.2 || p.y > 3.6) continue;
            float angle = atan(p.x, p.z);
            for (int j = 0; j < 3; j++) {
                // Every spark lives for a moment and comes back somewhere else.
                float rate = seconds * 5.5 + float(j) * 0.37 + float(shell) * 0.19, turn = floor(rate), age = fract(rate);
                float h = hash(vec2(turn, float(j) * 5.0 + float(shell) * 17.0 + t.seed));
                float along = mod(angle - h * 2.0 * PI + PI, 2.0 * PI) - PI, span = 0.7 + 0.8 * fract(h * 31.0);
                if (abs(along) > span) continue;
                float way = 0.4 + 2.5 * fract(h * 77.0) + along * (fract(h * 13.0) - 0.5) * 1.6;
                way += (noise(vec2(along * 4.5, turn)) - 0.5) * 0.75 + (noise(vec2(along * 15.0, turn + 30.0)) - 0.5) * 0.26;
                float off = abs(p.y - way), thin = 1.0 - abs(along) / span;
                light.xy += (vec2(0.55, 0.20) * exp(-off * 9.0) + vec2(0.3, 1.7) * exp(-off / (0.018 + s * 0.0010))) * sqrt(thin) * exp(-age * 2.6) * shown;
            }
        }
    }
    // One bolt with every second, and a strong one at the start.
    float turn = fract(seconds * 0.9), flash = struck * 1.3 + 0.7 * exp(-turn * 7.0);
    if (flash > 0.03) {
        Telegraph above = t;
        above.size = vec2(radius * 1.2, 0.0);
        light += lightningVolume(above, ray, seconds, since * 0.45) * flash;
    }
    // Rings that rise from the ground.
    for (int i = 0; i < 2; i++) {
        float run = fract(seconds * 0.9 + float(i) / 2.0), level = run * 1.6;
        float s = levelReach(ray, level);
        float r = length(at(ray, s).xz), ring = radius * (1.35 - 0.45 * run);
        light.xy += vec2(0.55, 0.45) * exp(-pow((r - ring) / (0.035 + s * 0.0014), 2.0)) * sin(run * PI) * clearing(ray, s, 0.1);
    }
    return light * opened;
}

// The burning trail of a blade that somebody swings in front of them from one side to the other. The opening of the cone says
// how the swing is tilted: 0 is level from right to left, 90 comes from above, 180 is level from left to right. The inner radius is the height of its middle.
vec3 swingVolume(Telegraph t, Ray ray, float seconds) {
    const float FROM = -1.45, TO = 0.85;
    float run = (t.age - 2.0) / 2.6, gone = exp(-max(t.age - 4.8, 0.0) * 0.42);
    if (run <= 0.0 || gone < 0.02) {
        return vec3(0.0);
    }
    float roll = t.halfAngle * 2.0, radius = t.size.x;
    vec3 side = vec3(cos(roll), -sin(roll), 0.0), normal = vec3(sin(roll), cos(roll), 0.0);
    Ray local = Ray(ray.origin - vec3(0.0, t.innerRadius, 0.0), ray.direction, ray.limit);
    float eased = min(run, 1.0);
    eased = eased * eased * (3.0 - 2.0 * eased);
    float lead = mix(FROM, TO, eased), trail = max(lead - FROM, 0.05);
    // The end of the trail catches up once the blade has stopped.
    float cold = clamp((t.age - 4.2) / 6.0, 0.0, 1.0);
    vec3 light = vec3(0.0);
    float falling = dot(local.direction, normal), s = abs(falling) < 0.00001 ? -1.0 : -dot(local.origin, normal) / falling;
    float shown = clearing(local, s, 0.15);
    if (shown > 0.0) {
        vec3 p = at(local, s);
        float n = length(p) / radius, angle = atan(dot(p, side), p.z), behind = (lead - angle) / trail;
        if (n < 1.25 && behind > -0.02 && behind < 1.0) {
            float tail = 1.0 - behind;
            light += crescent(max(behind, 0.0), n, 0.52, t.seed) * 1.5 * (1.0 - cold * smoothstep(0.0, 1.0, behind + cold));
            // Fire that is torn off the edge and stays behind it.
            vec2 q = vec2(angle * 5.0 + seconds * 1.5, n * 6.0 - seconds * 7.0);
            float tongue = noise(q + t.seed) * 0.65 + noise(q * vec2(2.3, 1.7) + 9.0) * 0.45;
            float band = smoothstep(0.38, 0.86, n) * smoothstep(1.22, 0.92, n);
            float fire = smoothstep(0.30 + 0.35 * behind + 0.4 * cold, 0.85, tongue) * band * sqrt(tail) * smoothstep(0.0, 0.06, behind);
            light += vec3(fire * 1.1, fire * fire * 0.9, fire * 0.55);
        }
    }
    // Seen along its plane only the edge is left of it.
    vec2 hits = sphere(local, radius * 0.97);
    for (int i = 0; i < 2 && hits.x < hits.y; i++) {
        float reach = i == 0 ? hits.x : hits.y;
        vec3 p = at(local, reach);
        float behind = (lead - atan(dot(p, side), p.z)) / trail;
        if (behind < 0.0 || behind > 1.0) {
            continue;
        }
        float off = dot(p, normal) / max(0.11 * (1.0 - behind), reach * 0.0018);
        light.xy += vec2(0.7, 1.0) * exp(-off * off) * (1.0 - behind) * clearing(local, reach, 0.15);
    }
    for (int i = 0; i < 9; i++) {
        float h = hash(vec2(float(i) + 0.5, t.seed)), angle = mix(FROM, TO, (float(i) + h) / 9.0), age = t.age - 2.0 - 2.6 * (float(i) + h) / 9.0, reach;
        if (age <= 0.0) {
            break;
        }
        vec3 way = side * sin(angle) + vec3(0.0, 0.0, cos(angle)), on = side * cos(angle) - vec3(0.0, 0.0, sin(angle));
        vec3 p = way * radius * (0.8 + 0.18 * fract(h * 13.0)) + (on * 0.16 + way * 0.07) * age * exp(-age * 0.10) + vec3(0.0, 0.03 * age, 0.0);
        light.xy += vec2(0.8, 1.5) * pointGlow(local, p, 0.05 + 0.05 * fract(h * 31.0), reach) * exp(-age * 0.16);
    }
    return light * gone;
}

// A scythe goes level through the victim, and what it cuts loose rises. The reaper stands behind them.
vec3 reapVolume(Telegraph t, Ray ray, float seconds, float since) {
    const float AWAY = 2.75, FROM = 2.3, MIDDLE = 0.35, TO = -1.9;
    // Large victims get a larger reaper.
    float scale = t.size.x / 2.6;
    t.size.x = 2.6;
    // The reaper floats, so its cut goes through the chest.
    ray = Ray(ray.origin / scale - vec3(0.0, 0.82, 0.0), ray.direction, ray.limit / scale);
    vec3 light = vec3(0.0);
    float s, reach;
    if (since > -2.5 && since < 12.0) {
        // The trail of the blade, a level ring around the reaper.
        float k = clamp((since + 2.5) / 2.5, 0.0, 1.0);
        float lead = since < 0.0 ? mix(FROM, MIDDLE, k * k) : max(TO, MIDDLE - since * 0.75), gone = exp(-max(since, 0.0) * 0.30);
        for (int i = 0; i < 3; i++) {
            reach = levelReach(ray, 1.15 + 0.16 * float(i));
            float shown = clearing(ray, reach, 0.15);
            vec3 p = at(ray, reach) + vec3(0.0, 0.0, AWAY);
            float r = length(p.xz), behind = atan(p.x, p.z) - lead;
            if (shown <= 0.0 || r > 5.2 || r < 1.2 || behind < 0.0 || behind > 2.6) continue;
            float tail = exp(-behind * (1.1 + 0.12 * max(since, 0.0)));
            float edge = exp(-pow((r - 3.9 + 0.25 * behind) / (0.07 + reach * 0.0016), 2.0));
            float body = smoothstep(1.6, 3.8, r) * smoothstep(4.3, 3.9, r) * (0.45 + 0.75 * noise(vec2(r * 7.0, behind * 2.2 + t.seed)));
            float front = exp(-behind * 14.0) * smoothstep(1.2, 2.2, r) * smoothstep(4.6, 4.0, r);
            light += vec3(body * 0.75 + edge * 0.4, edge * 1.3 + front * 1.1, body * 0.7) * tail * gone * shown * (i == 1 ? 1.0 : 0.45);
        }
    }
    if (since >= 0.0) {
        // The cut itself stands across the victim and shows its face to everybody.
        Ray seen = facingRay(ray, vec3(0.0, 1.15, 0.0));
        s = -seen.origin.z / (abs(seen.direction.z) < 0.0001 ? 0.0001 : seen.direction.z);
        vec2 q = spin(at(seen, s).xy, -0.20);
        float wide = 3.4 * (1.0 - exp(-(since + 0.6) * 1.1)), thin = max(0.16 * (1.0 - abs(q.x) / max(wide, 0.01)), 0.0) * exp(-since * 0.22);
        if (thin > 0.002) {
            light += vec3(0.9 * exp(-abs(q.y) / (thin * 2.6)), 1.9 * exp(-pow(q.y / thin, 2.0)), 0.5 * exp(-abs(q.y) / (thin * 4.0)))
                    * exp(-since * 0.26) * clearing(seen, s + 0.9, 0.4);
        }
        light.xy += vec2(1.5, 1.0) * pointGlow(ray, vec3(0.0, 1.15, 0.0), 0.8, s) * exp(-since * 0.6);
        // Souls that leave, each with a tail.
        for (int i = 0; i < 8; i++) {
            float h = hash(vec2(float(i) + 0.5, t.seed)), turn = 2.0 * PI * (float(i) + h) / 8.0;
            for (int j = 0; j < 5; j++) {
                float age = since - 0.7 * float(j) - h * 2.0;
                if (age <= 0.0) break;
                float off = (0.3 + 1.5 * (1.0 - exp(-age * 0.25))) * (0.7 + 0.6 * h), a = turn + age * 0.16, tail = 1.0 - float(j) / 5.0;
                light.xy += vec2(0.8, 1.1) * pointGlow(ray, vec3(sin(a) * off, 0.9 + age * (0.16 + 0.10 * h), cos(a) * off), 0.05 + 0.08 * tail, s)
                        * tail * exp(-age * 0.13);
            }
        }
    }
    return light;
}

// A ray through the air out of a dark sphere, and the place where it eats into the world. During the charge light is drawn
// into the sphere. The cone carries the slope and the height, its radius is the length of the ray.
vec3 focusVolume(Telegraph t, Ray ray, float seconds, float since) {
    // Has to match the knots that SingularityCannon sends along the ray, in blocks per tick and ticks between them.
    const float PACE = 2.5, GAP = 6.0;
    float slope = t.halfAngle - 0.5 * PI, c = cos(slope), n = sin(slope), far = t.size.x;
    vec3 a = ray.origin - vec3(0.0, t.innerRadius, 0.0), b = ray.direction;
    Ray r = Ray(vec3(a.x, a.y * c - a.z * n, a.z * c + a.y * n), vec3(b.x, b.y * c - b.z * n, b.z * c + b.y * n), ray.limit);
    vec3 light = vec3(0.0);
    float s, line = dot(r.direction.xy, r.direction.xy), nearest = -dot(r.origin.xy, r.direction.xy) / max(line, 0.00001);
    vec3 p = at(r, nearest);
    float miss = length(p.xy), shown = clearing(r, nearest, 0.25), along = abs(r.direction.z) < 0.0001 ? 0.0001 : r.direction.z;
    if (since < 0.0) {
        float done = clamp(t.age / max(t.charge, 1.0), 0.0, 1.0);
        light.xy += vec2(1.1, 0.8) * pointGlow(r, vec3(0.0), 0.08 + 0.22 * done * done, s) * done;
        for (int i = 0; i < 4; i++) {
            float run = fract(seconds * (1.1 + 0.9 * done) + float(i) * 0.25), z = 3.2 * (1.0 - run) * (1.0 - run);
            s = (z - r.origin.z) / along;
            float ring = 0.22 + 1.1 * (1.0 - run);
            light.xy += vec2(0.8, 0.4) * exp(-pow((length(at(r, s).xy) - ring) / (0.03 + s * 0.0014), 2.0)) * clearing(r, s, 0.2) * run * done;
        }
        return light;
    }
    float tip = min(far, 1.0 + since * 14.0), open = exp(-since * 0.3), wide = 1.0 + 0.9 * open + 0.08 * sin(t.age * 1.9), pixel = max(nearest, 0.0) * 0.0013;
    float inside = smoothstep(-0.1, 0.5, p.z) * smoothstep(tip + 0.1, tip - 0.3, p.z) * shown;
    if (inside > 0.0 && miss < 3.0) {
        vec2 side = normalize(vec2(-r.direction.y, r.direction.x) + 0.00001);
        float off = dot(p.xy, side), flow = noise(vec2(p.z * 0.7 - since * PACE * 0.7, off * 3.0 + t.seed));
        // Violet all around, a hard hot skin on the core.
        light.xy += vec2(2.8, 0.14) * smoothstep(2.0, 0.6, miss) * exp(-miss / (0.40 * wide)) * (0.65 + 0.7 * smoothstep(0.3, 0.8, flow)) * inside;
        light.y += 1.1 * exp(-pow((miss - 0.24 * wide) / (0.06 + pixel), 2.0)) * inside;
        // Daylight gives way around it, or the violet would look pale.
        light.z = 0.75 * exp(-pow(miss / (0.95 * wide), 2.0)) * inside;
        // Two strands that wind along it.
        for (int i = 0; i < 2; i++) {
            float turn = p.z * 1.15 - since * 1.1 + float(i) * PI;
            light.xy += vec2(1.6, 0.7) * exp(-abs(off - 0.62 * wide * sin(turn)) / (0.035 + pixel)) * (0.55 + 0.45 * cos(turn)) * inside;
        }
        // A surge behind each knot.
        float behind = mod(since * PACE - p.z, PACE * GAP);
        light.xy += vec2(1.8, 1.0) * exp(-behind * 0.55) * smoothstep(0.0, 1.2, behind) * smoothstep(1.6, 0.4, miss) * exp(-miss / (0.35 * wide)) * inside;
    }
    // The start: a bright rim around the sphere, and one wide ring as the ray breaks free.
    light.xy += vec2(0.9, 0.9) * pointGlow(r, vec3(0.0), 0.20 + 0.12 * open, s);
    float burst = 0.4 + 1.5 * (1.0 - exp(-since * 0.35));
    s = (0.2 + since * 0.25 - r.origin.z) / along;
    light.xy += vec2(1.0, 0.8) * open * exp(-pow((length(at(r, s).xy) - burst) / (0.05 + s * 0.0014), 2.0)) * clearing(r, s, 0.2);
    if (tip < far) return light;
    // The end: a whirl that grows until it is torn open.
    float torn = smoothstep(0.0, 50.0, since), size = 0.9 + 1.5 * torn;
    light.xy += vec2(1.2, 1.1) * pointGlow(r, vec3(0.0, 0.0, far - 0.1), 0.24 + 0.20 * torn, s);
    s = (far - 0.35 - r.origin.z) / along;
    float seen = clearing(r, s, 0.4);
    if (seen > 0.0) {
        vec2 q = at(r, s).xy;
        float from = length(q) / size;
        if (from < 1.6) {
            vec2 way = spin(normalize(q + 0.00001), -seconds * 5.0 - 2.6 / max(from, 0.2));
            float streak = around(way, 2.6, from * 2.4 + seconds * 3.0) * 0.6 + around(way, 6.0, from * 5.0 + seconds * 5.0) * 0.5;
            light.xy += vec2(2.2, 0.7) * smoothstep(0.42, 0.85, streak) * smoothstep(1.6, 0.5, from) * seen;
            light.z = max(light.z, 0.7 * smoothstep(1.6, 0.4, from) * seen);
        }
    }
    return light;
}

vec3 volume(Telegraph t, vec3 direction, float limit, float seconds) {
    int kind = t.volume;
    float since = t.age - t.charge;
    if (kind == 0 || since < 0.0 && kind != VOLUME_PILLAR && kind != VOLUME_VORTEX
            && kind != VOLUME_ORB && kind != VOLUME_SPEARS && kind != VOLUME_VERDICT
            && kind != VOLUME_SINGULARITY && kind != VOLUME_BLOODTIDE && kind != VOLUME_REAP && kind != VOLUME_FOCUS && kind != VOLUME_ERUPTION
            && kind != VOLUME_CRACK && kind != VOLUME_HELLFIRE) {
        return vec3(0.0);
    }
    vec2 o = toLocal(-t.center.xz, t.yaw), d = toLocal(direction.xz, t.yaw);
    Ray ray = Ray(vec3(o.x, -t.center.y, o.y), vec3(d.x, direction.y, d.y), limit);
    float grown = smoothstep(0.0, 4.0, since);
    vec3 light;
    if (kind == VOLUME_SLASH) {
        light = slashVolume(t, ray);
    } else if (kind == VOLUME_WAVE) {
        light = waveVolume(t, ray, seconds, since);
    } else if (kind == VOLUME_BEAM) {
        light = beamVolume(t, ray, seconds, since);
    } else if (kind == VOLUME_PILLAR) {
        light = since < -4.0 ? vec3(0.0) : pillarVolume(t, ray, seconds, since);
    } else if (kind == VOLUME_DOME) {
        light = domeVolume(t, ray, seconds, since);
    } else if (kind == VOLUME_SPIKES || kind == VOLUME_ROCKS || kind == VOLUME_SPEARS) {
        light = standingVolume(t, ray, kind, seconds, since);
    } else if (kind == VOLUME_ORB) {
        light = orbVolume(t, ray, seconds, since);
    } else if (kind == VOLUME_FLAMES) {
        light = flamesVolume(t, ray, seconds, since);
    } else if (kind == VOLUME_LIGHTNING) {
        light = lightningVolume(t, ray, seconds, since);
    } else if (kind == VOLUME_LOOM) {
        light = loomVolume(t, ray, seconds, since);
    } else if (kind == VOLUME_DARKFIRE) {
        light = darkfireVolume(t, ray, seconds, since);
    } else if (kind == VOLUME_HELLFIRE) {
        light = hellfireVolume(t, ray, seconds, since);
    } else if (kind == VOLUME_CURTAIN) {
        light = curtainVolume(t, ray, seconds, since);
    } else if (kind == VOLUME_SMOKE) {
        light = smokeVolume(t, ray, seconds, since);
    } else if (kind == VOLUME_CRACK) {
        light = crackVolume(t, ray, seconds);
    } else if (kind == VOLUME_TEMPEST) {
        light = tempestVolume(t, ray, seconds, since);
    } else if (kind == VOLUME_SANCTUM) {
        light = sanctumVolume(t, ray, seconds, since);
    } else if (kind == VOLUME_SOULS) {
        light = soulsVolume(t, ray, seconds, since);
    } else if (kind == VOLUME_VERDICT) {
        light = verdictVolume(t, ray, seconds, since);
    } else if (kind == VOLUME_SINGULARITY) {
        light = singularityVolume(t, ray, seconds, since);
    } else if (kind == VOLUME_ERUPTION) {
        light = eruptionVolume(t, ray, seconds, since);
    } else if (kind == VOLUME_SUNBURST) {
        light = sunburstVolume(t, ray, seconds, since);
    } else if (kind == VOLUME_SERAPH) {
        light = seraphVolume(t, ray, seconds, since);
    } else if (kind == VOLUME_BLOODTIDE) {
        light = bloodtideVolume(t, ray, seconds, since);
    } else if (kind == VOLUME_REAP) {
        light = reapVolume(t, ray, seconds, since);
    } else if (kind == VOLUME_FOCUS) {
        light = focusVolume(t, ray, seconds, since);
    } else if (kind == VOLUME_SWING) {
        light = swingVolume(t, ray, seconds);
    } else if (kind == VOLUME_BLADES) {
        light = bladesVolume(t, ray, seconds) * grown;
    } else {
        light = vortexVolume(t, ray, seconds) * (since < 0.0 ? 0.6 * smoothstep(0.0, t.charge, t.age) : mix(t.charge > 0.0 ? 0.6 : 0.0, 1.0, grown));
    }
    return light;
}

#endif
