#ifndef HECATE_TELEGRAPH_ULTIMATES_GLSL
#define HECATE_TELEGRAPH_ULTIMATES_GLSL

// One volume for the ultimate of every discipline. They return the same as the volumes they are built from.

// Turns a point so that z runs towards the viewer, for things that should show their face to everybody.
vec3 faceViewer(Ray ray, vec3 p) {
    vec2 f = normalize(ray.origin.xz + vec2(0.0001, 0.0));
    return vec3(dot(p.xz, vec2(f.y, -f.x)), p.y, dot(p.xz, f));
}

float blend(float a, float b, float k) {
    float h = clamp(0.5 + 0.5 * (b - a) / k, 0.0, 1.0);
    return mix(b, a, h) - k * h * (1.0 - h);
}

float roundBox(vec3 p, vec3 size, float edge) {
    vec3 d = abs(p) - size + edge;
    return length(max(d, 0.0)) + min(max(d.x, max(d.y, d.z)), 0.0) - edge;
}

// z runs out of the face, the skull is about one block in radius. open: how far the jaw hangs down.
float skullShape(vec3 p, float open) {
    p.x = abs(p.x);
    vec3 r = vec3(0.76, 0.72, 0.86);
    float d = (length((p - vec3(0.0, 0.28, -0.05)) / r) - 1.0) * 0.72;
    d = blend(d, roundBox(p - vec3(0.0, -0.28, 0.34), vec3(0.40, 0.26, 0.36), 0.12), 0.16);
    // Cheekbones and brows.
    d = blend(d, length((p - vec3(0.44, -0.10, 0.46)) / vec3(1.0, 0.6, 1.0)) - 0.17, 0.12);
    d = blend(d, length((p - vec3(0.27, 0.34, 0.70)) / vec3(1.6, 0.6, 1.0)) - 0.13, 0.10);
    d = max(d, 0.23 - length((p - vec3(0.29, 0.10, 0.80)) / vec3(1.0, 0.92, 1.4)));
    d = max(d, 0.10 - length((p - vec3(0.05, -0.16, 0.84)) / vec3(0.7, 1.4, 2.0)));
    float teeth = (0.5 + 0.5 * cos(p.x * 41.0)) * 0.035;
    d += teeth * smoothstep(-0.36, -0.42, p.y) * step(0.2, p.z);
    // The jaw turns around a hinge below the ears.
    vec3 q = p - vec3(0.0, -0.22, -0.02);
    q.zy = spin(q.zy, open);
    float jaw = max(roundBox(q - vec3(0.0, -0.44, 0.34), vec3(0.36, 0.13, 0.38), 0.09), 0.20 - length(q.xz - vec2(0.0, 0.18)));
    jaw = min(jaw, roundBox(q - vec3(0.35, -0.24, 0.05), vec3(0.06, 0.26, 0.13), 0.05));
    jaw += teeth * smoothstep(-0.44, -0.38, q.y) * step(0.3, q.z);
    return min(d, jaw);
}

// Points down, its tip is at zero.
float swordShape(vec3 p) {
    float x = abs(p.x);
    float wide = 0.66 * clamp(p.y / 1.7, 0.0, 1.0) * (1.0 + 0.12 * smoothstep(5.0, 6.8, p.y));
    float blade = max(max(x - wide, abs(p.z) + x * 0.20 - 0.17 + 0.05 * smoothstep(0.15, 0.05, x)), max(-p.y, p.y - 6.9)) * 0.85;
    vec3 g = p - vec3(0.0, 6.95 - 0.13 * x * x, 0.0);
    float guard = roundBox(g, vec3(1.75, 0.24 + 0.10 * smoothstep(1.1, 1.7, x), 0.24), 0.10) * 0.8;
    float grip = max(length(p.xz) - 0.17 - 0.02 * sin(p.y * 22.0), abs(p.y - 8.1) - 1.1);
    float pommel = length(p - vec3(0.0, 9.4, 0.0)) - 0.36;
    return min(min(blade, guard), min(grip, pommel));
}

// Two rows of fangs around the area. shut: 0 wide open, 1 the tips meet above the middle.
float mawShape(vec3 p, float radius, float height, float shut) {
    float result = 100.0;
    for (int i = 0; i < 2; i++) {
        float k = float(i), sector = 2.0 * PI / 9.0;
        float angle = atan(p.x, p.z) + k * sector * 0.5;
        angle = mod(angle + sector * 0.5, sector) - sector * 0.5;
        float r = length(p.xz), tall = height * (1.0 - 0.34 * k), foot = radius * (1.0 - 0.17 * k);
        vec3 q = vec3(sin(angle) * r, p.y, cos(angle) * r);
        float u = clamp(p.y / tall, 0.0, 1.0);
        float middle = foot + mix(0.45 * u - 0.25 * u * u, -(foot - 0.10) * pow(u, 1.7), shut);
        float thick = (0.27 - 0.05 * k) * pow(1.0 - u, 0.75) + 0.004;
        float d = length(vec2(q.x * 1.15, q.z - middle)) - thick;
        result = min(result, max(d, p.y - tall));
    }
    return result * 0.55;
}

float monumentShape(int kind, Telegraph t, vec3 p, float a, float b, float c) {
    if (kind == VOLUME_SKULL) return skullShape(p / a, b) * a;
    if (kind == VOLUME_SWORD) return swordShape(p / a) * a;
    return mawShape(p, a, b, c);
}

// Walks to the surface. x: distance or -1, y: how close it came, z: light that gathered around it.
vec3 reachMonument(int kind, Telegraph t, Ray ray, vec2 span, float a, float b, float c) {
    float s = max(span.x, 0.05), end = min(span.y, ray.limit), closest = 100.0, aura = 0.0;
    for (int i = 0; i < 60 && s < end; i++) {
        float d = monumentShape(kind, t, at(ray, s), a, b, c);
        closest = min(closest, d);
        if (d < 0.006 + s * 0.0006) return vec3(s, 0.0, aura);
        aura += exp(-d * 7.0) * 0.03;
        s += max(d, 0.012);
    }
    return vec3(-1.0, closest, aura);
}

vec3 monumentNormal(int kind, Telegraph t, vec3 p, float a, float b, float c) {
    vec2 e = vec2(0.015, -0.015);
    return normalize(e.xyy * monumentShape(kind, t, p + e.xyy, a, b, c) + e.yyx * monumentShape(kind, t, p + e.yyx, a, b, c)
            + e.yxy * monumentShape(kind, t, p + e.yxy, a, b, c) + e.xxx * monumentShape(kind, t, p + e.xxx, a, b, c));
}

// The same ray in coordinates that face the viewer, moved to a new middle.
Ray facingRay(Ray ray, vec3 middle) {
    return Ray(faceViewer(ray, ray.origin) - middle, faceViewer(ray, ray.direction), ray.limit);
}

float pointGlow(Ray ray, vec3 p, float size, out float s) {
    s = dot(p - ray.origin, ray.direction);
    return exp(-length(p - at(ray, s)) / size) * clearing(ray, s + 0.3, 0.1);
}

// A skull that hovers over its victim. Its jaw drops while the time runs out.
vec3 skullVolume(Telegraph t, Ray ray, float seconds, float since) {
    float size = clamp(t.size.x * 0.52, 0.70, 1.60) * smoothstep(-2.0, 9.0, since);
    float done = t.total < 4000.0 ? clamp(t.age / t.total, 0.0, 1.0) : 0.5;
    float open = 0.08 + 0.72 * done + 0.05 * sin(seconds * 9.0) * done;
    Ray local = facingRay(ray, vec3(0.0, 2.55 + size * 0.75 + 0.10 * sin(seconds * 2.1), 0.0));
    // It leans over and looks down on whom it follows.
    float nod = 0.24;
    local.origin.zy = spin(local.origin.zy, nod);
    local.direction.zy = spin(local.direction.zy, nod);
    vec2 span = sphere(local, size * 1.9);
    if (span.x >= span.y) return vec3(0.0);
    vec3 found = reachMonument(VOLUME_SKULL, t, local, span, size, open, 0.0);
    vec3 light = vec3(0.0);
    if (found.x > 0.0) {
        vec3 p = at(local, found.x), n = monumentNormal(VOLUME_SKULL, t, p, size, open, 0.0);
        float sun = clamp(dot(n, normalize(vec3(-0.4, 0.8, 0.5))), 0.0, 1.0);
        float rim = pow(1.0 - abs(dot(n, local.direction)), 2.6);
        float below = clamp(-n.y, 0.0, 1.0);
        float bone = 0.75 + 0.5 * noise(p.xy / size * 5.0 + 11.0);
        light = vec3((0.10 + 0.52 * sun) * bone + rim * 0.9 + below * 0.25, sun * sun * 0.26 + rim * 0.30, 1.25);
    }
    // Smoke that burns off to the top.
    float s = max(-dot(local.origin, local.direction), 0.0);
    vec3 m = at(local, s) / size;
    float smoke = noise(vec2(m.x * 2.4 + 9.0, m.y * 1.6 - seconds * 2.4)) * noise(vec2(m.x * 4.5, m.y * 2.6 - seconds * 3.6 + 40.0));
    float veil = smoothstep(0.16, 0.50, smoke * smoothstep(1.85, 0.75, length(m.xy * vec2(1.25, 0.85) - vec2(0.0, 0.25))));
    float back = found.x > 0.0 ? 0.0 : clearing(local, s, 0.3);
    light += vec3(veil * 0.85 + found.z * 0.5, veil * veil * 0.35, veil * 0.55) * back;
    for (int i = 0; i < 2; i++) {
        float reach;
        float eye = pointGlow(local, vec3(i == 0 ? -0.29 : 0.29, 0.10, 0.62) * size, size * 0.085, reach);
        float shown = found.x > 0.0 && found.x < reach - size * 0.45 ? 0.0 : 1.0;
        light.xy += vec2(0.9, 1.9) * eye * shown * (0.75 + 0.25 * sin(seconds * 13.0)) * (0.6 + 0.8 * done);
    }
    // The light in its throat.
    float reach;
    light.xy += vec2(1.3, 0.7) * pointGlow(local, vec3(0.0, -0.62 - open * 0.2, 0.42) * size, size * 0.12, reach) * done;
    return light;
}

// One sword from the sky. It hangs above the area while the charge runs and falls in the last moment.
vec3 swordVolume(Telegraph t, Ray ray, float seconds, float since) {
    float size = clamp(t.size.x / 4.5, 0.55, 1.5);
    float fall = clamp(-since / 4.0, 0.0, 1.0);
    float formed = t.charge > 0.0 ? smoothstep(0.0, 0.45, t.age / t.charge) : 1.0;
    float lift = (4.6 * (1.0 - (1.0 - fall) * (1.0 - fall)) + 1.3 * smoothstep(-11.0, -4.0, since) * step(0.001, fall)) * size;
    float shake = since > 0.0 ? exp(-since * 0.6) * sin(since * 6.0) * 0.05 : 0.0;
    vec3 tip = vec3(0.0, lift - 0.9 * size, 0.0);
    Ray local = facingRay(ray, tip);
    local.origin.xz = spin(local.origin.xz, 0.42);
    local.direction.xz = spin(local.direction.xz, 0.42);
    local.origin.xy = spin(local.origin.xy, 0.05 + shake);
    local.direction.xy = spin(local.direction.xy, 0.05 + shake);
    vec3 light = vec3(0.0);
    vec2 span = cylinder(local, 2.0 * size);
    bool solid = false;
    if (span.x < span.y) {
        vec3 found = reachMonument(VOLUME_SWORD, t, local, span, size, 0.0, 0.0);
        if (found.x > 0.0) {
            vec3 p = at(local, found.x), n = monumentNormal(VOLUME_SWORD, t, p, size, 0.0, 0.0);
            vec3 q = p / size;
            float sun = clamp(dot(n, normalize(vec3(-0.5, 0.55, 0.65))), 0.0, 1.0);
            float rim = pow(1.0 - abs(dot(n, local.direction)), 2.5);
            float gleam = exp(-pow((q.y - fract(seconds * 0.7) * 14.0 + 2.0 + q.x) * 1.6, 2.0));
            bool blade = q.y < 6.6;
            // Letters burn in the groove, brighter as the blow comes closer.
            float cell = floor(q.y / 0.52);
            vec2 sign_ = vec2(q.x * 7.0, fract(q.y / 0.52) * 2.0 - 1.0);
            float letter = blade && q.y > 1.6 && abs(q.x) < 0.16
                    ? smoothstep(0.30, 0.12, abs(abs(sign_.x) - 0.55 * hash(vec2(cell, 3.0)))) * step(abs(sign_.y), 0.62)
                      + smoothstep(0.26, 0.10, abs(sign_.y - hash(vec2(cell, 8.0)) + 0.5)) * step(abs(sign_.x), 0.7) : 0.0;
            float edge = blade ? smoothstep(0.42, 0.66, abs(q.x)) : 0.0;
            light = vec3(0.22 + 0.80 * sun + rim * 0.45 + gleam * 0.6 + edge * 0.25,
                    letter * (0.9 + 0.9 * formed) + (blade ? 0.05 : 0.30 * sun) + edge * 0.15, 1.25);
            // While it takes shape it is nothing but light.
            light.z *= smoothstep(0.55, 1.0, formed + 0.2 * noise(q.xy * 3.0));
            light.xy *= formed;
            solid = true;
        }
        light.x += found.z * 0.55 * formed;
    }
    // Rings of light around the guard, they widen when it lands.
    for (int i = 0; i < 2; i++) {
        float k = float(i);
        float level = tip.y + (6.95 + 1.3 * k) * size;
        float s = (level - ray.origin.y) / (abs(ray.direction.y) < 0.0001 ? 0.0001 : ray.direction.y);
        float shown = clearing(ray, s, 0.3);
        if (shown <= 0.0) continue;
        vec3 p = at(ray, s);
        float r = length(p.xz) / size, ring = (2.7 - 0.8 * k) * formed + max(since, 0.0) * 0.10;
        float footprint = s * 0.0016 / size;
        float line = exp(-pow((r - ring) / (0.05 + footprint), 2.0)) + 0.5 * exp(-pow((r - ring + 0.28) / (0.025 + footprint), 2.0));
        float teeth = step(0.5, fract(atan(p.x, p.z) / (2.0 * PI) * (24.0 - 8.0 * k) + seconds * (0.25 - 0.5 * k)));
        line += teeth * smoothstep(0.02, 0.0, abs(r - ring + 0.14) - 0.07) * 0.6;
        light.xy += vec2(0.65, 0.55) * line * shown * formed * (1.0 - smoothstep(6.0, 16.0, since));
    }
    // It stands in a shaft of light and throws up a wave.
    if (since > -4.0) light.xy += pillarVolume(t, ray, seconds, since).xy * (solid ? 0.15 : 0.55);
    if (since >= 0.0) light.xy += waveVolume(t, ray, seconds, since).xy * 0.8;
    return light;
}

// Fangs that grow around the victim and snap shut with the blow.
vec3 mawVolume(Telegraph t, Ray ray, float seconds, float since) {
    float charge = max(t.charge, 1.0);
    float radius = t.size.x * 1.08, height = clamp(t.size.x * 1.75, 1.8, 3.6);
    float risen = since < 0.0 ? smoothstep(0.0, 0.55, t.age / charge) : 1.0 - smoothstep(9.0, 17.0, since);
    float shut = since < 0.0 ? smoothstep(-2.5, 0.0, since) : 1.0 - 0.10 * exp(-since * 0.5) * sin(since * 2.6);
    shut *= shut;
    float sunk = (1.0 - risen) * (height + 0.3);
    Ray local = Ray(ray.origin + vec3(0.0, sunk, 0.0), ray.direction, ray.limit);
    vec2 span = cylinder(local, radius + 0.65);
    vec3 light = vec3(0.0);
    if (span.x < span.y) {
        float dy = abs(ray.direction.y) < 0.0001 ? 0.0001 : ray.direction.y;
        vec2 slab = vec2(-0.4 - local.origin.y, height + 0.1 - local.origin.y) / dy;
        span = vec2(max(span.x, min(slab.x, slab.y)), min(span.y, max(slab.x, slab.y)));
        vec3 found = reachMonument(VOLUME_MAW, t, local, span, radius, height, shut);
        light.x = found.z * 0.7;
        if (found.x > 0.0) {
            vec3 p = at(local, found.x), n = monumentNormal(VOLUME_MAW, t, p, radius, height, shut);
            vec3 sun = normalize(vec3(0.45, 0.8, 0.3));
            float lit = clamp(dot(n, sun), 0.0, 1.0), rim = pow(1.0 - abs(dot(n, ray.direction)), 3.0);
            float wet = pow(clamp(dot(reflect(ray.direction, n), sun), 0.0, 1.0), 22.0);
            float up = clamp(p.y / height, 0.0, 1.0);
            // Pale at the tips, with blood that runs down.
            float run = smoothstep(0.45, 0.62, noise(vec2(atan(p.x, p.z) * radius * 7.0, p.y * 1.2 + seconds * 1.5)));
            light = vec3((0.16 + 0.75 * lit) * (1.0 + 0.4 * run) + rim * 0.7, wet * 1.1 + up * up * (1.0 - run) * 0.55 * (0.3 + lit), 1.25);
        }
    }
    if (since >= 0.0) {
        // Where they meet the blood sprays.
        vec3 bite = vec3(0.0, height * 0.86, 0.0);
        for (int i = 0; i < 12; i++) {
            float h = hash(vec2(float(i) + 0.5, t.seed)), g = fract(h * 57.0);
            vec3 way = vec3(sin(h * 2.0 * PI), 0.5 + g, cos(h * 2.0 * PI)) * (0.20 + 0.16 * g);
            vec3 p = bite + way * since - vec3(0.0, 0.022 * since * since, 0.0);
            float s;
            light.xy += vec2(1.4, 0.35) * pointGlow(ray, p, 0.045 + 0.05 * g, s) * exp(-since * 0.12) * step(0.0, p.y);
        }
        light.xy += waveVolume(t, ray, seconds, since).xy * 0.7;
    }
    return light;
}

// A black ray in a sheath of light, wound in two strands. During the charge a black sphere grows at its start.
vec3 singularityVolume(Telegraph t, Ray ray, float seconds, float since) {
    if (t.shape != SHAPE_RECTANGLE) return vec3(0.0);
    const float HEIGHT = 1.25;
    float halfLength = t.size.y;
    float gone = exp(-max(since - 6.0, 0.0) * 0.16);
    vec3 light = vec3(0.0);
    // The sphere at the muzzle.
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

// The ground breaks open: slabs, lava and glowing stones that fly.
vec3 eruptionVolume(Telegraph t, Ray ray, float seconds, float since) {
    vec3 light = standingVolume(t, ray, VOLUME_ERUPTION, seconds, since);
    float open = light.z > 0.9 ? 0.25 : 1.0;
    light.xy += waveVolume(t, ray, seconds, since).xy * vec2(0.45, 1.3) * open;
    float force = clamp(t.size.x / 4.0, 0.7, 1.6);
    for (int i = 0; i < 18; i++) {
        float h = hash(vec2(float(i) + 1.5, t.seed)), g = fract(h * 57.0), late = fract(h * 23.0) * 2.0;
        float age = max(since - late, 0.0);
        vec3 way = vec3(sin(h * 2.0 * PI) * (0.06 + 0.17 * g), 0.42 + 0.30 * fract(h * 91.0), cos(h * 2.0 * PI) * (0.06 + 0.17 * g)) * force;
        vec3 p = way * age - vec3(0.0, 0.026 * age * age, 0.0);
        float s;
        float spark = pointGlow(ray, p, 0.05 + 0.07 * g, s);
        light.xy += vec2(0.35, 1.9) * spark * step(-0.1, p.y) * step(0.01, age);
    }
    // The column in the middle.
    float a = max(dot(ray.direction.xz, ray.direction.xz), 0.00001);
    float s = -dot(ray.origin.xz, ray.direction.xz) / a;
    vec3 p = at(ray, s);
    float tall = t.size.x * 1.25 * (1.0 - exp(-since * 0.45));
    float h = max(p.y, 0.0) / max(tall, 0.1);
    float torn = noise(vec2(p.x * 2.0 + p.z * 2.0 + 30.0, p.y * 1.1 - since * 0.55));
    float wide = t.size.x * (0.10 + 0.10 * h);
    float column = smoothstep(wide * 1.5, 0.0, length(p.xz)) * smoothstep(1.0, 0.45, h + (torn - 0.5) * 0.8) * step(-0.2, p.y);
    light.xy += vec2(0.5, 1.5) * column * (0.4 + torn) * exp(-since * 0.13) * clearing(ray, s, 0.4) * open;
    return light;
}

// Six wings of fire and a halo behind the one who carries them.
vec3 seraphVolume(Telegraph t, Ray ray, float seconds, float since) {
    float size = clamp(t.size.x / 3.0, 0.7, 1.5);
    Ray local = facingRay(ray, vec3(0.0, 0.0, -0.45));
    float s = -local.origin.z / (abs(local.direction.z) < 0.0001 ? 0.0001 : local.direction.z);
    float shown = clearing(local, s, 0.15);
    vec3 p = at(local, s);
    p.xy /= size;
    if (shown <= 0.0 || abs(p.x) > 4.6 || p.y < -0.6 || p.y > 5.2) return vec3(0.0);
    float opened = smoothstep(0.0, 9.0, since), footprint = s * 0.0015;
    float x = abs(p.x), body = 0.0, edge = 0.0;
    for (int pair = 0; pair < 3; pair++) {
        float k = float(pair);
        // They beat one after the other.
        float beat = sin(seconds * 3.2 - k * 0.9) * 0.09;
        float raise = mix(-1.25, 0.88 - 0.72 * k, opened) + beat;
        float len = (pair == 0 ? 2.7 : pair == 1 ? 3.0 : 2.1) * mix(0.4, 1.0, opened);
        vec2 q = vec2(x - 0.16, p.y - 1.55 + 0.20 * k);
        vec2 arm = vec2(cos(raise), sin(raise));
        for (int i = 0; i < 8; i++) {
            float f = float(i) / 7.0;
            // The feathers start along the arm and turn from down to outwards.
            float bend = raise - (1.0 - f) * 1.35 - 0.10;
            vec2 root = arm * len * 0.50 * f + vec2(0.0, 0.16 * sin(f * PI));
            vec2 way = vec2(cos(bend), sin(bend)), off = q - root;
            float reach = len * (0.42 + 0.34 * f);
            float u = dot(off, way) / reach, v = abs(dot(off, vec2(-way.y, way.x)));
            if (u < 0.0 || u > 1.0) continue;
            float wide = 0.17 * sqrt(u) * (1.0 - u * u) + 0.02;
            float inner = smoothstep(wide, wide * 0.35, v);
            body = max(body, inner * (1.0 - 0.55 * u));
            edge = max(edge, smoothstep(0.03 + footprint, 0.0, abs(v - wide * 0.85)) * (1.0 - u * 0.5)
                    + smoothstep(0.02 + footprint, 0.0, v) * 0.5);
        }
    }
    float fire = noise(vec2(p.x * 3.0, p.y * 2.2 - seconds * 2.8)) * 0.6 + noise(vec2(p.x * 7.0, p.y * 5.0 - seconds * 5.0)) * 0.5;
    vec3 light = vec3(body * (0.35 + 1.1 * fire), edge * (0.45 + 0.7 * fire) + body * fire * fire * 0.55, body * 0.45);
    // The halo.
    vec2 h = p.xy - vec2(0.0, 2.75);
    float r = length(h), angle = atan(h.x, h.y);
    float ring = exp(-pow((r - 0.62) / (0.035 + footprint), 2.0)) + 0.6 * exp(-pow((r - 0.76) / (0.018 + footprint), 2.0));
    float ray_ = pow(abs(cos(angle * 6.0 + seconds * 0.5)), 26.0) * smoothstep(0.76, 0.82, r) * smoothstep(1.35, 0.8, r);
    float glare = pow(abs(cos(angle * 3.0 - seconds * 0.3)), 60.0) * smoothstep(0.76, 0.82, r) * smoothstep(1.9, 0.8, r);
    light += vec3(exp(-abs(r - 0.68) * 5.0) * 0.40 + ray_ * 0.4, ring * 1.1 + ray_ * 0.6 + glare * 0.7, 0.0) * opened;
    return light * shown;
}

// A cathedral of light: pillars, pointed windows with coloured glass, spires and the ribs of a vault.
vec3 sanctumVolume(Telegraph t, Ray ray, float seconds, float since) {
    float radius = t.size.x * 0.985, height = clamp(radius * 0.62, 2.6, 6.0);
    float bays = max(floor(2.0 * PI * radius / 3.3 + 0.5), 6.0), bay = 2.0 * PI * radius / bays;
    float grown = 1.0 - pow(1.0 - clamp(since / 16.0, 0.0, 1.0), 3.0);
    vec3 light = vec3(0.0);
    vec2 hits = cylinder(ray, radius);
    for (int i = 0; i < 2 && hits.x < hits.y; i++) {
        float s = i == 0 ? hits.x : hits.y;
        float shown = clearing(ray, s, 0.3);
        vec3 p = at(ray, s);
        if (shown <= 0.0 || p.y < -1.0 || p.y > height + 2.4) continue;
        float cell = atan(p.x, p.z) / (2.0 * PI) * bays;
        float number = mod(floor(cell), bays), u = (fract(cell) - 0.5) * bay;
        // It rises out of the ground.
        float v = p.y + (1.0 - grown) * (height + 2.0);
        float soft = 0.02 + s * 0.0014 / max(abs(dot(normalize(p.xz), normalize(ray.direction.xz + 0.00001))), 0.25);
        float pillar = bay * 0.5 - abs(u);
        float half_ = bay * 0.5 - 0.42, spring_ = height * 0.55;
        float x = abs(u);
        float arch = v < spring_ ? x - half_ : length(vec2(x + half_ * 0.55, v - spring_)) - half_ * 1.55;
        float line = smoothstep(soft * 1.6, 0.0, abs(arch) - 0.035) + 0.5 * smoothstep(soft * 1.4, 0.0, abs(arch + 0.14) - 0.012);
        vec3 wall = vec3(0.0);
        if (arch < 0.0) {
            // Lead between the panes, and a rose in the upper part.
            vec2 rose = vec2(u, v - spring_ - half_ * 0.25);
            float r = length(rose) / (half_ * 0.62), petals = abs(fract(atan(rose.x, rose.y) / (2.0 * PI) * 8.0) - 0.5);
            float lead, pane;
            if (r < 1.0) {
                float leaf = r - 0.62 - 0.30 * cos(petals * 2.0 * PI);
                lead = smoothstep(0.09, 0.02, abs(leaf)) + smoothstep(0.10, 0.03, abs(r - 0.94)) + smoothstep(0.08, 0.02, abs(r - 0.24));
                pane = leaf < 0.0 ? 0.95 : 0.25;
            } else {
                vec2 g = vec2(u + v * 0.62, u - v * 0.62) / 0.52, id = floor(g), e = 0.5 - abs(fract(g) - 0.5);
                lead = smoothstep(0.07 + soft, 0.02, min(e.x, e.y));
                pane = hash(id + number * 7.0);
            }
            float sweep = 0.5 + 0.5 * sin(seconds * 0.9 + number * 1.3 + v * 0.8);
            float glass = 0.10 + 0.26 * pane + 0.14 * sweep;
            wall += vec3(glass * (pane < 0.7 ? 1.0 : 0.35), glass * (pane < 0.7 ? 0.0 : 0.80), 0.42) * (1.0 - 0.6 * min(lead, 1.0));
            wall.xy += vec2(0.30, 0.22) * min(lead, 1.0);
        }
        wall.xy += vec2(0.65, 0.30) * line * step(arch, 0.2);
        // Pillars with a base, a capital and a spire.
        float column = smoothstep(0.24 + soft, 0.20, pillar) * step(v, height);
        float round_ = sqrt(max(1.0 - pillar * pillar / 0.0576, 0.0));
        wall += vec3(0.26 + 0.34 * round_, 0.02 + 0.30 * pow(round_, 6.0), 0.60) * column;
        float band = smoothstep(0.10 + soft, 0.08, abs(v - height)) + smoothstep(0.05 + soft, 0.03, abs(v - spring_)) * step(pillar, 0.32)
                + smoothstep(0.14 + soft, 0.12, abs(v - 0.14)) * step(pillar, 0.36);
        wall.xy += vec2(0.55, 0.22) * band;
        float spire = (v - height) / 1.9;
        if (spire > 0.0 && spire < 1.0) {
            float d = pillar - 0.26 * (1.0 - spire);
            wall.xy += vec2(0.50, 0.35) * smoothstep(soft, 0.0, d) + vec2(0.2, 0.6) * smoothstep(soft + 0.02, 0.0, abs(d));
            // A gable above every window.
            float gable = v - height - max(0.95 - x * 1.05, 0.0);
            wall.xy += vec2(0.35, 0.45) * smoothstep(soft + 0.04, 0.0, abs(gable)) * step(x, 0.92) + vec2(0.10, 0.03) * step(gable, 0.0);
        }
        // The side that is nearer lets through what happens inside.
        float side = i == 0 && hits.x > 0.0 ? 0.45 : 0.9;
        light += wall * shown * side * smoothstep(-0.2, 0.3, p.y);
    }
    // Ribs that meet above the middle.
    Ray vault = Ray((ray.origin - vec3(0.0, height, 0.0)) * vec3(1.0, 1.7, 1.0), ray.direction * vec3(1.0, 1.7, 1.0), 0.0);
    float pace = length(vault.direction);
    vault.direction /= pace;
    hits = sphere(vault, radius);
    for (int i = 0; i < 2 && hits.x < hits.y; i++) {
        float s = (i == 0 ? hits.x : hits.y) / pace;
        float shown = clearing(ray, s, 0.3);
        vec3 p = (vault.origin + vault.direction * s * pace) / radius;
        if (shown <= 0.0 || p.y < 0.0) continue;
        float cell = fract(atan(p.x, p.z) / (2.0 * PI) * bays) - 0.5, flat_ = length(p.xz);
        float off = (0.5 - abs(cell)) * 2.0 * PI / bays * flat_ * radius;
        float rib = smoothstep(0.07 + s * 0.0016, 0.03, off) + smoothstep(0.012 + s * 0.0002, 0.004, abs(flat_ - 0.32)) + smoothstep(0.012, 0.004, abs(flat_ - 0.68));
        light.xy += vec2(0.42, 0.30) * min(rib, 1.0) * shown * smoothstep(1.0 - grown, 1.1 - grown, flat_ + 0.05);
    }
    return light;
}

// Threads that are woven around the body, with blades that circle outside of them.
vec3 loomVolume(Telegraph t, Ray ray, float seconds, float since) {
    float radius = clamp(t.size.x * 0.52, 0.65, 2.0), tall = 2.5, opened = smoothstep(0.0, 8.0, since);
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
        float ends = smoothstep(0.0, 0.10, h) * smoothstep(opened * 1.12, opened * 1.12 - 0.35, h + 0.14 * noise(vec2(angle * 30.0, seconds)));
        float side = i == 0 ? 1.0 : 0.55;
        light += vec3((first + second) * (0.38 + 0.30 * glow), core * (0.35 + 0.65 * glow), (first + second) * 0.35) * ends * shown * side;
    }
    for (int i = 0; i < 6; i++) {
        float k = float(i), angle = k * PI / 3.0 - seconds * 2.3;
        float lap = clamp(t.size.x, 1.2, 3.0) * mix(0.4, 1.0, opened);
        vec3 middle = vec3(sin(angle) * lap, 1.30 + 0.22 * sin(seconds * 2.0 + k * 2.1), cos(angle) * lap);
        float s = dot(middle.xz - ray.origin.xz, ray.direction.xz) / max(dot(ray.direction.xz, ray.direction.xz), 0.00001);
        float shown = clearing(ray, s, 0.1);
        vec3 p = at(ray, s) - middle;
        vec2 across = normalize(vec2(ray.direction.z, -ray.direction.x) + 0.00001);
        vec2 q = vec2(dot(p.xz, across), p.y);
        if (shown <= 0.0 || abs(q.y) > 1.0) continue;
        // A dagger, point down. It turns with its way, so it gets slim at the sides.
        float turned = 0.45 + 0.55 * abs(dot(normalize(middle.xz), across));
        float x = abs(q.x) / turned, soft = s * 0.0015;
        float wide = q.y < 0.32 ? 0.105 * smoothstep(-0.82, -0.35, q.y) : 0.0;
        float blade = q.y > -0.82 && q.y < 0.32 ? smoothstep(wide + 0.012 + soft, wide, x) : 0.0;
        float guard = smoothstep(0.035 + soft, 0.02, abs(q.y - 0.34)) * step(x, 0.22);
        float grip = step(x, 0.035 + soft) * step(0.34, q.y) * step(q.y, 0.66);
        float ridge = smoothstep(0.03 + soft, 0.0, x) * blade;
        light += vec3(blade * 0.65 + guard * 0.8 + grip * 0.6 + exp(-length(q * vec2(1.6, 0.8)) * 6.0) * 0.35, blade * 0.45 + ridge * 0.8 + guard * 0.3, blade * 0.5) * shown * opened;
    }
    return light;
}

// A small storm around the body: torn wind, sparks that jump over it, and now and then a bolt from above.
vec3 tempestVolume(Telegraph t, Ray ray, float seconds, float since) {
    float radius = max(t.size.x, 1.0), opened = smoothstep(0.0, 6.0, since);
    Telegraph wind = t;
    wind.size = vec2(radius * 1.35, 0.0);
    vec3 light = vortexVolume(wind, ray, seconds * 1.5) * vec3(0.70, 0.70, 0.5);
    for (int shell = 0; shell < 2; shell++) {
        vec2 hits = cylinder(ray, radius * (0.72 + 0.42 * float(shell)));
        for (int i = 0; i < 2 && hits.x < hits.y; i++) {
            float s = i == 0 ? hits.x : hits.y;
            float shown = clearing(ray, s, 0.1);
            vec3 p = at(ray, s);
            if (shown <= 0.0 || p.y < -0.2 || p.y > 3.0) continue;
            float angle = atan(p.x, p.z);
            for (int j = 0; j < 3; j++) {
                // Every spark lives for a moment and comes back somewhere else.
                float rate = seconds * 5.5 + float(j) * 0.37 + float(shell) * 0.19, turn = floor(rate), age = fract(rate);
                float h = hash(vec2(turn, float(j) * 5.0 + float(shell) * 17.0 + t.seed));
                float along = mod(angle - h * 2.0 * PI + PI, 2.0 * PI) - PI, span = 0.7 + 0.8 * fract(h * 31.0);
                if (abs(along) > span) continue;
                float way = 0.4 + 1.9 * fract(h * 77.0) + along * (fract(h * 13.0) - 0.5) * 1.6;
                way += (noise(vec2(along * 4.5, turn)) - 0.5) * 0.75 + (noise(vec2(along * 15.0, turn + 30.0)) - 0.5) * 0.26;
                float off = abs(p.y - way), thin = 1.0 - abs(along) / span;
                light.xy += (vec2(0.55, 0.20) * exp(-off * 9.0) + vec2(0.3, 1.7) * exp(-off / (0.018 + s * 0.0010))) * sqrt(thin) * exp(-age * 2.6) * shown;
            }
        }
    }
    Telegraph above = t;
    above.size = vec2(radius * 1.2, 0.0);
    light += lightningVolume(above, ray, seconds, since * 0.45) * 0.75;
    // Rings that rise from the ground.
    for (int i = 0; i < 3; i++) {
        float run = fract(seconds * 0.9 + float(i) / 3.0), level = run * 2.5;
        float s = (level - ray.origin.y) / (abs(ray.direction.y) < 0.0001 ? 0.0001 : ray.direction.y);
        float r = length(at(ray, s).xz), ring = radius * (1.25 - 0.45 * run);
        light.xy += vec2(0.55, 0.45) * exp(-pow((r - ring) / (0.035 + s * 0.0014), 2.0)) * sin(run * PI) * clearing(ray, s, 0.1);
    }
    return light * opened;
}

vec3 volume(Telegraph t, vec3 direction, float limit, float seconds) {
    int kind = t.volume;
    float since = t.age - t.charge;
    if (kind == 0 || since < 0.0 && kind != VOLUME_PILLAR && kind != VOLUME_VORTEX
            && kind != VOLUME_ORB && kind != VOLUME_SPEARS && kind != VOLUME_SWORD
            && kind != VOLUME_SINGULARITY && kind != VOLUME_MAW) {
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
    } else if (kind == VOLUME_TEMPEST) {
        light = tempestVolume(t, ray, seconds, since);
    } else if (kind == VOLUME_SANCTUM) {
        light = sanctumVolume(t, ray, seconds, since);
    } else if (kind == VOLUME_SKULL) {
        light = skullVolume(t, ray, seconds, since);
    } else if (kind == VOLUME_SWORD) {
        light = swordVolume(t, ray, seconds, since);
    } else if (kind == VOLUME_SINGULARITY) {
        light = singularityVolume(t, ray, seconds, since);
    } else if (kind == VOLUME_ERUPTION) {
        light = eruptionVolume(t, ray, seconds, since);
    } else if (kind == VOLUME_SERAPH) {
        light = seraphVolume(t, ray, seconds, since);
    } else if (kind == VOLUME_MAW) {
        light = mawVolume(t, ray, seconds, since);
    } else if (kind == VOLUME_BLADES) {
        light = bladesVolume(t, ray, seconds) * grown;
    } else {
        light = vortexVolume(t, ray, seconds) * (since < 0.0 ? 0.6 * smoothstep(0.0, t.charge, t.age) : mix(t.charge > 0.0 ? 0.6 : 0.0, 1.0, grown));
    }
    return light;
}

#endif
