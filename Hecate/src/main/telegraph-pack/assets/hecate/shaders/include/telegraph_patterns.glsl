#ifndef HECATE_TELEGRAPH_PATTERNS_GLSL
#define HECATE_TELEGRAPH_PATTERNS_GLSL

// What fills a telegraph. Every pattern returns x: strength of the primary colour, y: strength of the secondary colour,
// z: how much the ground below is darkened.

float hash(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

vec2 hash2(vec2 p) {
    return vec2(hash(p), hash(p + 71.7));
}

float noise(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + 1.0), f.x), f.y);
}

float fbm(vec2 p) {
    return noise(p) * 0.55 + noise(p * 2.1 + 17.3) * 0.3 + noise(p * 4.3 + 41.9) * 0.15;
}

vec2 spin(vec2 p, float angle) {
    float c = cos(angle), s = sin(angle);
    return vec2(p.x * c - p.y * s, p.x * s + p.y * c);
}

// A line of the given half width around d == 0. Far lines get wider and dimmer instead of flickering.
float stroke(float d, float width, float footprint) {
    float w = max(width, footprint);
    return (1.0 - smoothstep(w * 0.5, w + footprint, abs(d))) * width / w;
}

// x: distance to the cell borders of a voronoi pattern, y: random value of the cell.
vec2 cracks(vec2 p) {
    vec2 cell = floor(p), f = fract(p);
    vec2 best = vec2(8.0), second = vec2(9.0);
    float nearest = 100.0, next = 100.0, id = 0.0;
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            vec2 o = vec2(float(x), float(y));
            vec2 h = hash2(cell + o);
            vec2 r = o + h * 0.8 + 0.1 - f;
            float d = dot(r, r);
            if (d < nearest) {
                next = nearest;
                second = best;
                nearest = d;
                best = r;
                id = h.x;
            } else if (d < next) {
                next = d;
                second = r;
            }
        }
    }
    return vec2(dot(0.5 * (best + second), normalize(second - best)), id);
}

// Outline of a star that connects each of its n corners with the one 'skip' further along.
float starDistance(vec2 p, float corners, float skip, float radius) {
    float sector = 2.0 * PI / corners;
    float a = mod(atan(p.x, p.y) + sector * 0.5, sector) - sector * 0.5;
    float reach = radius * cos(PI * skip / corners), halfLength = radius * sin(PI * skip / corners);
    float shift = mod(skip, 2.0) > 0.5 ? 0.5 : 0.0;
    float r = length(p), best = 100.0;
    for (int i = -2; i <= 2; i++) {
        float normal = a - sector * (float(i) + shift);
        vec2 off = vec2(r * cos(normal) - reach, max(abs(r * sin(normal)) - halfLength, 0.0));
        best = min(best, length(off));
    }
    return best;
}

// A ring of invented runes.
float runes(float angle, float r, float radius, float height, float count, float seed, float footprint) {
    float u = angle / (2.0 * PI) * count;
    float id = mod(floor(u), count);
    vec2 p = vec2((fract(u) - 0.5) * 2.0 * PI * radius / count, r - radius) / height;
    if (abs(p.y) > 0.6 || abs(p.x) > 0.5) {
        return 0.0;
    }
    float h = hash(vec2(id, seed));
    float s = fract(h * 7.31) > 0.5 ? 1.0 : -1.0;
    float d = length(vec2(p.x - (h > 0.5 ? 0.18 : -0.18), max(abs(p.y) - 0.42, 0.0)));
    d = min(d, length(vec2((p.y - s * p.x * 1.4) * 0.6, max(abs(p.x) - 0.28, 0.0))));
    if (fract(h * 13.7) > 0.4) {
        d = min(d, length(vec2((p.y + s * 0.3 - p.x * 0.8) * 0.8, max(abs(p.x) - 0.26, 0.0))));
    }
    if (fract(h * 29.1) > 0.6) {
        d = min(d, abs(length(p - vec2(0.0, 0.2 * s)) - 0.16));
    }
    return stroke(d, 0.055, footprint / height);
}

vec3 plainPattern(vec2 p, float d, float seconds) {
    float diagonal = abs(fract((p.x + p.y) * 0.9 - seconds * 0.25) - 0.5);
    float hatch = smoothstep(0.32, 0.40, diagonal);
    return vec3(hatch * 0.14 * smoothstep(-2.6, -0.1, d), 0.04, 0.10);
}

vec3 arcanePattern(vec2 p, float radius, float seconds, float seed, float footprint) {
    float r = length(p);
    float scale = clamp(radius / 5.0, 0.35, 1.6);
    float thin = 0.022 * scale + 0.008;
    float band = 0.46 * scale;
    float outer = radius - 0.16 * scale, inner = outer - band;
    float lines = stroke(r - inner, thin, footprint) + 0.7 * stroke(r - inner + 0.09 * scale, thin * 0.6, footprint);
    float count = floor(clamp(inner * 2.0 * PI / (band * 0.95), 8.0, 64.0));
    float angle = mod(atan(p.x, p.y) + seconds * 0.16 + seed, 2.0 * PI);
    float written = runes(angle, r, (outer + inner) * 0.5, band * 0.66, count, seed, footprint);

    float turn = seconds * 0.22 + seed;
    float core = radius * 0.30;
    float figure = stroke(starDistance(spin(p, turn), 7.0, 3.0, inner - 0.09 * scale), thin * 1.1, footprint);
    figure += stroke(r - core, thin, footprint) + stroke(r - core * 1.16, thin * 0.7, footprint);
    figure += 0.9 * stroke(starDistance(spin(p, -turn * 2.6), 3.0, 1.0, core), thin, footprint);

    float haze = fbm(p * 0.9 + vec2(seconds * 0.12, -seconds * 0.09) + seed);
    float pulse = 0.5 + 0.5 * sin(r * 2.4 - seconds * 2.6);
    return vec3(lines * 0.8 + figure * 0.75 + haze * haze * 0.30, written * 1.1 + pulse * 0.07, 0.34);
}

vec3 holyPattern(vec2 p, float radius, float seconds, float seed, float footprint) {
    float r = length(p), a = atan(p.x, p.y);
    float n = r / radius;
    float thin = 0.024 * clamp(radius / 5.0, 0.35, 1.6) + 0.008;
    // Sun rays of alternating length that slowly turn.
    float petals = 12.0;
    float turn = a * petals / (2.0 * PI) + seconds * 0.14 + 20.0;
    float ray = abs(fract(turn) - 0.5) * 2.0;
    float tip = mod(floor(turn), 2.0) < 0.5 ? 0.86 : 0.66;
    // 0 on the axis of a ray, 1 between two rays.
    float width = clamp((tip - n) / (tip - 0.30), 0.0, 1.0) * 0.8;
    float within = step(0.30, n) * step(n, tip);
    float border = (ray - width) * r * PI / petals;
    float body = within * (1.0 - smoothstep(-footprint, footprint, border));
    float outline = stroke(border, thin, footprint) * within;
    float rings = stroke(r - radius * 0.28, thin * 1.3, footprint) + stroke(r - radius * 0.23, thin * 0.7, footprint)
            + 0.8 * stroke(r - radius * 0.92, thin * 0.8, footprint);
    float beads = length(vec2((fract(a * 36.0 / (2.0 * PI) - seconds * 0.08) - 0.5) * 2.0 * PI * r / 36.0, r - radius * 0.92));
    rings += 1.0 - smoothstep(thin * 1.8, thin * 1.8 + footprint + 0.01, beads);
    float shafts = fbm(p * 1.4 / max(n, 0.2) + seconds * 0.15 + seed);
    float glow = exp(-n * n * 5.0);
    return vec3(body * 0.28 + outline * 0.9 + rings * 0.85 + shafts * shafts * 0.45 * (1.0 - n), glow * 0.40 + body * 0.18, 0.22);
}

vec3 naturePattern(vec2 p, float radius, float seconds, float seed, float footprint) {
    float r = length(p), a = atan(p.x, p.y);
    float n = r / radius;
    float thin = 0.03 * clamp(radius / 5.0, 0.4, 1.5) + 0.008;
    // Vines that wind outwards with leaves on both sides.
    float arms = 6.0;
    float u = (a + n * 1.9 + 0.18 * sin(r * 2.1 - seconds * 0.9 + seed)) * arms / (2.0 * PI) + seconds * 0.02 + 20.0;
    float across = (fract(u) - 0.5) * 2.0 * PI * r / arms;
    float vine = stroke(across, thin * (1.3 - 0.8 * n), footprint) * smoothstep(0.06, 0.2, n);
    float spacing = clamp(radius * 0.13, 0.28, 0.75);
    float along = r / spacing + step(0.0, across) * 0.5;
    // Each leaf is the overlap of two circles, tilted away from its stem.
    vec2 leaf = spin(vec2((fract(along) - 0.5) * spacing, abs(across) - spacing * 0.40), 0.7);
    float blade = length(vec2(abs(leaf.x) + spacing * 0.24, leaf.y)) - spacing * 0.40;
    float leaves = smoothstep(footprint + 0.01, -0.01, blade) * smoothstep(0.16, 0.3, n) * step(abs(across), spacing);
    float vein = stroke(leaf.x, 0.014, footprint) * leaves;
    float rim = stroke(blade, 0.016, footprint) * smoothstep(0.16, 0.3, n);
    float moss = smoothstep(0.42, 0.75, fbm(p * 1.3 + seed + seconds * 0.05));
    vec2 cell = p * 2.2 + vec2(0.0, seconds * 0.12);
    float id = hash(floor(cell) + seed);
    float spark = smoothstep(0.13, 0.02, length(fract(cell) - 0.2 - 0.6 * hash2(floor(cell) + 3.0)));
    spark *= step(0.6, id) * (0.5 + 0.5 * sin(seconds * 2.4 + id * 90.0));
    return vec3(vine * 0.9 + leaves * 0.34 + rim * 0.5 + moss * 0.18, vein * 0.6 + spark * 0.9, 0.30);
}

vec3 shadowPattern(vec2 p, float radius, float seconds, float seed, float footprint) {
    float r = length(p);
    // Smoke drawn towards the middle.
    vec2 q = spin(p, 2.6 * exp(-r / radius * 1.6) + seconds * 0.3);
    vec2 pull = q / max(r, 0.001) * seconds * 0.4;
    float drift = fract(seconds * 0.12);
    // Two layers fade into each other so that the inward flow never jumps.
    float one = fbm(q * (0.75 + drift * 0.55) + seed), two = fbm(q * (0.75 + fract(drift + 0.5) * 0.55) + seed + 31.0);
    float smoke = mix(one, two, abs(drift * 2.0 - 1.0));
    float fine = fbm(p * 2.2 + vec2(seconds * 0.3, -seconds * 0.4));
    float body = smoothstep(0.36, 0.68, smoke * 0.75 + fine * 0.3);
    float vein = 1.0 - smoothstep(0.0, 0.040 + footprint * 0.4, abs(smoke - 0.5));
    return vec3(vein * 0.80 * (0.35 + fine) + body * 0.05, body * 0.05, 0.75 + 0.35 * body);
}

vec3 frostPattern(vec2 p, float d, float seconds, float seed, float footprint) {
    vec2 big = cracks(p * 0.95 + seed);
    vec2 small = cracks(p * 2.6 + seed * 1.7);
    float line = 1.0 - smoothstep(0.015, 0.05 + footprint, big.x);
    float hair = 1.0 - smoothstep(0.02, 0.07 + footprint * 2.6, small.x);
    float facet = 0.35 + 0.65 * fract(big.y * 7.0 + small.y * 0.35);
    float glint = pow(0.5 + 0.5 * sin(seconds * 1.7 + big.y * 40.0 + small.y * 11.0), 12.0);
    float rim = smoothstep(-1.6, 0.0, d);
    return vec3(line * 0.8 + facet * 0.26 + rim * 0.2, hair * 0.30 + glint * 0.30 * facet, 0.22);
}

vec3 firePattern(vec2 p, float seconds, float seed) {
    vec2 flow = vec2(fbm(p * 0.8 + seconds * 0.18 + seed), fbm(p * 0.8 - seconds * 0.15 + 9.0));
    float crack = cracks(p * 1.15 + flow * 0.9 + seed).x;
    float heat = fbm(p * 1.1 + flow * 1.6 - seconds * 0.35);
    float vein = exp(-crack * crack * mix(260.0, 40.0, heat));
    float lick = smoothstep(0.46, 0.80, heat);
    return vec3(vein * (0.55 + heat) + lick * 0.45, vein * vein * heat + lick * lick * 0.25, 0.70);
}

vec3 steelPattern(Telegraph t, vec2 p, float seconds) {
    float r = length(p);
    if (t.shape == SHAPE_CIRCLE) {
        // Arcs of a blade that circles around the middle. Mirrored, so that the angle has no seam.
        float turn = abs(fract(atan(p.x, p.y) / (2.0 * PI) + seconds * 0.12 + t.seed) - 0.5) * 2.0;
        float arc = smoothstep(0.62, 0.90, noise(vec2(r * 6.0 + t.seed, turn * 5.0))) * smoothstep(0.4, 1.4, r);
        float sweep = pow(1.0 - fract(atan(p.x, p.y) / (2.0 * PI) - seconds * 0.35 + 2.0), 3.0);
        return vec3(arc * 0.45 + sweep * (0.16 + arc * 0.5), arc * sweep * 0.5, 0.24);
    }
    float along = t.shape == SHAPE_RECTANGLE ? p.y : r;
    float across = t.shape == SHAPE_RECTANGLE ? p.x : atan(p.x, p.y) * max(r, 0.6);
    // Fine scratches left by the blade, and chevrons that run ahead.
    float scratch = smoothstep(0.72, 0.95, noise(vec2(across * 9.0 + t.seed, along * 0.55 - seconds * 0.4)));
    float bend = t.shape == SHAPE_RECTANGLE ? abs(across) * 0.55 : 0.0;
    float chevron = fract((along + bend) * 0.55 - seconds * 1.1);
    chevron = smoothstep(0.0, 0.30, chevron) * (1.0 - smoothstep(0.34, 0.42, chevron));
    return vec3(scratch * 0.40 + chevron * 0.20, scratch * 0.12, 0.20);
}

// x: distance to the border of a hexagon, 0.5 in its middle. yz: middle of the hexagon.
vec3 hexagon(vec2 p) {
    const vec2 STEP = vec2(1.0, 1.7320508);
    vec2 a = mod(p, STEP) - STEP * 0.5, b = mod(p - STEP * 0.5, STEP) - STEP * 0.5;
    vec2 c = dot(a, a) < dot(b, b) ? a : b;
    return vec3(0.5 - max(dot(abs(c), STEP * 0.5), abs(c.x)), p - c);
}

float segment(vec2 p, vec2 a, vec2 b) {
    vec2 q = p - a, along = b - a;
    return length(q - along * clamp(dot(q, along) / max(dot(along, along), 0.00001), 0.0, 1.0));
}

// Where a point lies in the running direction of the area. x: blocks from its start, y: blocks to the side,
// z: 0 at the start and 1 at the end. Circles run from their middle outwards.
vec3 course(Telegraph t, vec2 p) {
    if (t.shape == SHAPE_RECTANGLE) {
        return vec3(p.y + t.size.y, p.x, (p.y + t.size.y) / (2.0 * t.size.y));
    }
    float r = length(p);
    return vec3(r, atan(p.x, p.y) * max(r, 0.6), r / t.size.x);
}

// Two beats and a pause.
float heartbeat(float seconds) {
    float h = fract(seconds * 0.95);
    return exp(-h * 9.0) + 0.75 * step(0.24, h) * exp(-(h - 0.24) * 8.0);
}

// Cutthroat: a pool that spreads with the heartbeat, torn open by three gashes.
vec3 bloodPattern(Telegraph t, vec2 p, float d, float seconds, float footprint) {
    vec3 c = course(t, p);
    float beat = heartbeat(seconds);
    float warp = fbm(p * 1.5 + t.seed);
    float level = fbm(p * 0.62 + warp * 0.9 + t.seed * 1.3) + 0.05 * beat;
    float pool = smoothstep(0.44, 0.50, level);
    float shore = exp(-abs(level - 0.47) * 55.0);
    float wet = smoothstep(0.66, 0.80, noise(p * 2.3 + vec2(warp * 3.0, seconds * 0.18))) * pool;
    // Veins that swell with every beat.
    float ridge = 1.0 - abs(fbm(p * 1.05 + warp * 0.5 + 60.0 + t.seed) * 2.0 - 1.0);
    float vein = smoothstep(0.90 - 0.04 * beat, 1.0, ridge);
    float surge = 0.5 + 0.5 * sin(c.x * 1.7 - seconds * 6.0);

    vec2 q = t.shape == SHAPE_CIRCLE ? spin(p, t.seed * 0.7) : t.shape == SHAPE_CONE ? p - vec2(0.0, t.size.x * 0.58) : p;
    float reach = t.shape == SHAPE_RECTANGLE ? t.size.y * 0.86 : t.size.x * (t.shape == SHAPE_CONE ? 0.36 : 0.72);
    float gap = t.shape == SHAPE_RECTANGLE ? t.size.x * 0.52 : reach * 0.36;
    float gash = 0.0, open = 0.0;
    for (int i = -1; i <= 1; i++) {
        float k = float(i);
        float y = q.y / (reach * (1.0 - 0.16 * abs(k))) + k * 0.10;
        float taper = max(1.0 - y * y, 0.0);
        float x = q.x - k * gap - 0.10 * gap * sin(y * 2.4 + k) + (noise(vec2(q.y * 5.0, k * 7.0 + t.seed)) - 0.5) * 0.06;
        float width = min(gap * 0.20, 0.17) * taper;
        float lips = abs(abs(x) - width);
        gash += taper * exp(-lips * lips * 900.0 / (1.0 + footprint * 60.0));
        open = max(open, step(0.001, taper) * (1.0 - smoothstep(width * 0.5, width + footprint, abs(x))));
    }
    vec2 cell = p * 2.7;
    vec2 id = floor(cell);
    float h = hash(id + t.seed);
    float drop = smoothstep(0.05, -0.03, length(fract(cell) - 0.3 - 0.4 * hash2(id + 9.0)) - 0.24 * h) * step(0.62, h);
    return vec3(shore * 0.50 + pool * 0.30 + vein * (0.20 + 0.80 * beat * surge) + gash * 1.1 + open * (0.25 + 0.5 * beat) + drop * 0.55,
            wet * 0.10 + gash * (0.05 + 0.22 * beat), 0.80 + 0.45 * max(pool, open));
}

// Sharpshooter: a reticle that measures and scans.
vec3 scopePattern(Telegraph t, vec2 p, float seconds, float footprint) {
    if (t.shape != SHAPE_CIRCLE) {
        vec3 c = course(t, p);
        float side = t.shape == SHAPE_RECTANGLE ? t.size.x : t.halfAngle * max(c.x, 0.6);
        float axis = stroke(c.y, 0.016, footprint) * step(0.35, fract(c.x * 1.5 - seconds * 1.6));
        // A mark for every block and a longer one for every fifth.
        float block = floor(c.x + 0.5);
        float mark = mod(block, 5.0) < 0.5 ? 0.62 : 0.24;
        float ticks = stroke(c.x - block, 0.020, footprint) * step(side * (1.0 - mark), abs(c.y)) * step(0.5, block);
        ticks += stroke(c.x - block, 0.016, footprint) * step(abs(c.y), 0.16) * step(0.5, block);
        // Brackets that run out to the target.
        float length_ = t.shape == SHAPE_RECTANGLE ? 2.0 * t.size.y : t.size.x;
        float run = fract(seconds * 0.9), at_ = run * length_;
        float bracket = exp(-max(at_ - c.x, 0.0) * 1.3) * step(c.x, at_);
        float front = stroke(c.x - at_, 0.05, footprint) * step(side * 0.35, abs(c.y));
        return vec3(axis * 0.8 + ticks * 0.8 + bracket * 0.30 + front * 0.8, front * 0.7 + ticks * 0.15, 0.42);
    }
    float radius = t.size.x, r = length(p), a = atan(p.x, p.y);
    float thin = 0.015 * clamp(radius / 4.0, 0.5, 1.5) + 0.006;
    float cross = (stroke(p.x, thin, footprint) + stroke(p.y, thin, footprint)) * step(radius * 0.16, r) * step(r, radius * 0.90);
    vec2 q = abs(p.x) < abs(p.y) ? p : p.yx;
    float step_ = radius / 10.0;
    cross += stroke(mod(q.y + step_ * 0.5, step_) - step_ * 0.5, thin, footprint) * step(abs(q.x), radius * 0.030)
            * step(radius * 0.16, r) * step(r, radius * 0.80);
    float rings = stroke(r - radius * 0.36, thin, footprint) + 0.6 * stroke(r - radius * 0.62, thin, footprint) * step(0.5, fract(a * 24.0 / PI));
    // The scale along the rim.
    float notch = a * 60.0 / (2.0 * PI) + seconds * 0.5;
    float whole = mod(floor(notch + 0.5) + 600.0, 5.0) < 0.5 ? 0.11 : 0.05;
    float scale = stroke((fract(notch + 0.5) - 0.5) * 2.0 * PI * r / 60.0, thin * 1.2, footprint) * step(radius * (0.97 - whole), r);
    // Four brackets that close in and turn.
    float turning = a - seconds * 0.7, lock_ = radius * (0.74 + 0.05 * sin(seconds * 3.0));
    float quarter = abs(fract(turning * 2.0 / PI) - 0.5);
    float brackets = stroke(r - lock_, thin * 3.0, footprint) * step(quarter, 0.24);
    brackets += stroke((quarter - 0.24) * PI * 0.5 * r, thin * 2.4, footprint) * step(abs(r - lock_ + radius * 0.035), radius * 0.035);
    float sweep = pow(1.0 - fract(a / (2.0 * PI) - seconds * 0.42 + 2.0), 7.0) * step(r, radius * 0.93);
    float dot_ = 1.0 - smoothstep(radius * 0.022, radius * 0.022 + footprint + 0.01, r);
    return vec3(cross * 0.65 + rings * 0.6 + scale * 0.75 + sweep * 0.42, brackets * 1.0 + dot_ * 1.2 + sweep * sweep * 0.25, 0.46);
}

// Guardian: plates of a shield that lock together in waves.
vec3 bulwarkPattern(Telegraph t, vec2 p, float d, float seconds, float footprint) {
    float radius = t.shape == SHAPE_RECTANGLE ? t.size.x * 1.6 : t.size.x;
    float cell = clamp(radius * 0.25, 0.42, 1.15);
    vec3 hex = hexagon(p / cell);
    vec2 middle = hex.yz * cell;
    vec3 c = course(t, middle);
    float id = hash(floor(hex.yz * 4.0 + 0.5) + t.seed);
    float wave = pow(0.5 + 0.5 * sin(c.x * 1.9 - seconds * 3.2), 6.0);
    float line = stroke(hex.x - 0.035, 0.030, footprint / cell);
    float bevel = smoothstep(0.16, 0.05, hex.x) * smoothstep(0.03, 0.06, hex.x);
    // Every plate catches the light from the same side.
    vec2 off = p / cell - hex.yz;
    float sheen = clamp(0.5 + dot(off, vec2(0.55, 0.83)), 0.0, 1.0);
    float plate = smoothstep(0.04, 0.08, hex.x) * (0.07 + 0.16 * sheen + 0.10 * id + 0.55 * wave * sheen);
    float inner = stroke(hex.x - 0.24, 0.022, footprint / cell) * step(0.55, id) * (0.4 + wave);
    float rim = stroke(d + 0.30, 0.10, footprint) + stroke(d + 0.52, 0.025, footprint);
    return vec3(line * 0.75 + bevel * 0.30 + plate + inner * 0.7 + rim * 0.65, line * wave * 0.8 + inner * wave + rim * 0.12, 0.40);
}

// Hierophant: tongues of holy fire, three wreaths deep.
vec3 pyrePattern(Telegraph t, vec2 p, float seconds, float footprint) {
    float radius = t.size.x;
    vec3 c = course(t, p);
    float light = 0.0, core = 0.0, body = 0.0;
    for (int i = 0; i < 3; i++) {
        float k = float(i);
        float flame;
        if (t.shape == SHAPE_CIRCLE) {
            float count = 7.0 + 5.0 * k;
            float a = atan(p.x, p.y) + seconds * (0.30 - 0.22 * k) * (i == 1 ? -1.0 : 1.0);
            float u = a * count / (2.0 * PI) + 40.0;
            float lean = 0.16 * sin(c.x * 3.2 / radius * 2.0 - seconds * 3.0 + k);
            float tongue = 1.0 - abs(fract(u + lean) - 0.5) * 2.0;
            float flicker = noise(vec2(mod(floor(u + lean), count) * 3.7 + k * 11.0, seconds * 2.6));
            flame = radius * (0.24 + 0.24 * k) + radius * (0.10 + 0.17 * flicker) * tongue * tongue * (3.0 - 2.0 * tongue) - c.x;
        } else {
            float side = t.shape == SHAPE_RECTANGLE ? t.size.x : t.halfAngle * max(c.x, 0.6);
            float end = t.shape == SHAPE_RECTANGLE ? 2.0 * t.size.y : radius;
            float u = c.y / max(side, 0.1) * (1.5 + k) + k * 0.5 + 10.0 + 0.12 * sin(c.x * 2.2 - seconds * 5.0 + k);
            float tongue = 1.0 - abs(fract(u) - 0.5) * 2.0;
            float flicker = noise(vec2(floor(u) * 3.7 + k * 11.0, seconds * 2.6));
            flame = end * (0.18 + 0.27 * k) + end * (0.10 + 0.18 * flicker) * tongue * tongue * (3.0 - 2.0 * tongue) - c.x;
        }
        float within = smoothstep(-footprint, footprint, flame);
        // Far ahead of the flames of a long lane this would become infinite, and black.
        float depth = max(flame, 0.0);
        light += stroke(flame, 0.035, footprint) * (1.1 - 0.2 * k) + within * exp(-depth * 4.5) * 0.36;
        core += within * exp(-depth * 9.0) * 0.30;
        body = max(body, within);
    }
    float heat = fbm(p * 1.6 + vec2(seconds * 0.35, -seconds * 0.5) + t.seed);
    vec2 cell = p * 2.4 - normalize(p + 0.0001) * seconds * 0.8;
    float ember = smoothstep(0.12, 0.02, length(fract(cell) - 0.2 - 0.6 * hash2(floor(cell) + 3.0))) * step(0.72, hash(floor(cell) + t.seed));
    float glow = exp(-c.z * c.z * 9.0);
    return vec3(light + body * heat * heat * 0.30 + ember * 0.4, min(core, 0.35) + (t.shape == SHAPE_CIRCLE ? glow * 0.40 : glow * 0.12) + ember * 0.6, 0.66);
}

// A chain along x, closed links alternating with links seen from the side.
float chain(float along, float across, float link, float footprint) {
    float u = along / link;
    bool upright = mod(floor(u), 2.0) < 0.5;
    vec2 q = vec2((fract(u) - 0.5) * link, across);
    float face = stroke(length(vec2(max(abs(q.x) - link * 0.30, 0.0), q.y)) - link * 0.26, link * 0.075, footprint);
    float side = stroke(length(vec2(max(abs(q.x) - link * 0.55, 0.0), q.y)), link * 0.09, footprint);
    return upright ? face : side;
}

// Inquisitor: a brand of spears around a seal, bound by chains.
vec3 brandPattern(Telegraph t, vec2 p, float seconds, float footprint) {
    if (t.shape != SHAPE_CIRCLE) {
        vec3 c = course(t, p);
        float side = t.shape == SHAPE_RECTANGLE ? t.size.x : t.halfAngle * max(c.x, 0.6);
        float bound = chain(c.x - seconds * 0.8 + 100.0, abs(c.y) - side * 0.80, 0.42, footprint);
        // Spear heads that thrust forward one after the other.
        float pitch = 2.1, u = c.x / pitch - seconds * 1.15;
        float x = (fract(u) - 0.5) * pitch;
        float tip = 0.75 - x, half_ = side * 0.50;
        float shape_ = max(abs(c.y) - half_ * clamp(tip / 1.0, 0.0, 1.0), -x - 0.35 + abs(c.y) * 0.9);
        float head = smoothstep(footprint, -footprint, shape_);
        float outline = stroke(shape_, 0.035, footprint);
        float shaft = exp(-abs(c.y) * 9.0) * smoothstep(-1.05, 0.3, x);
        return vec3(head * 0.22 + outline * 0.9 + shaft * 0.35, bound * 0.95 + head * exp(-abs(c.y) * 14.0) * 0.9 + shaft * 0.25, 0.70);
    }
    float radius = t.size.x, r = length(p), n = r / radius, a = atan(p.x, p.y);
    float thin = 0.022 * clamp(radius / 4.0, 0.5, 1.5) + 0.008;
    float link = 2.0 * PI * radius * 0.80 / (2.0 * floor(clamp(radius * 5.0, 6.0, 26.0)));
    float bound = chain((a + PI + seconds * 0.10) * radius * 0.80, r - radius * 0.80, link, footprint);
    // Eight spears that point at the middle and close in with every breath.
    float sector = PI / 4.0;
    float turned = mod(a - seconds * 0.12 + sector * 0.5, sector) - sector * 0.5;
    vec2 q = vec2(sin(turned), cos(turned)) * r / radius;
    float thrust = 0.27 + 0.05 * pow(0.5 + 0.5 * sin(seconds * 2.4), 3.0);
    float blade = max(abs(q.x) - 0.075 * clamp((q.y - thrust) / 0.17, 0.0, 1.0) * clamp((thrust + 0.27 - q.y) / 0.09, 0.0, 1.0), max(thrust - q.y, q.y - thrust - 0.27)) * radius;
    float spear = smoothstep(footprint, -footprint, blade);
    float edge = stroke(blade, thin, footprint) * step(thrust - 0.01, q.y) * step(q.y, thrust + 0.28);
    float shaft = stroke(q.x * radius, thin * 1.6, footprint) * step(thrust + 0.26, q.y) * step(q.y, 0.74);
    float seal = stroke(r - radius * 0.20, thin * 1.6, footprint) + 0.8 * stroke(starDistance(spin(p, seconds * 0.3), 6.0, 2.0, radius * 0.20), thin, footprint);
    float burn = exp(-n * n * 34.0) * (0.75 + 0.35 * sin(seconds * 4.0));
    float smoulder = fbm(p * 1.8 + vec2(0.0, -seconds * 0.4) + t.seed);
    return vec3(spear * 0.30 + edge * 0.8 + shaft * 0.6, bound * 1.05 + smoulder * smoulder * 0.40 + seal * 1.1 + burn * 0.9 + spear * exp(-abs(q.x) * radius * 16.0) * 0.8, 0.72);
}

// A fork of lightning along x that jumps to another way several times per second.
float bolt(float along, float across, float width, float reach, float seed, float footprint) {
    float bend = (noise(vec2(along * 1.4, seed * 13.7)) - 0.5) * 2.0 + (noise(vec2(along * 5.0, seed * 5.1 + 40.0)) - 0.5) * 0.7;
    float x = across - bend * reach * smoothstep(0.0, 1.2, along);
    return stroke(x, width, footprint) + exp(-abs(x) * 7.0) * 0.25;
}

// Swordstorm: gusts that spiral outwards, with lightning between them.
vec3 stormPattern(Telegraph t, vec2 p, float seconds, float footprint) {
    vec3 c = course(t, p);
    float gust = 0.0, crest = 0.0;
    bool circle = t.shape == SHAPE_CIRCLE;
    float a = atan(p.x, p.y);
    for (int i = 0; i < 2; i++) {
        float k = float(i), u, strand;
        if (circle) {
            float arms = i == 0 ? 5.0 : 9.0;
            u = a * arms / (2.0 * PI) + log(c.x / t.size.x + 0.12) * (i == 0 ? 2.6 : 3.4) - seconds * (0.9 + 0.7 * k) + 60.0;
            strand = mod(floor(u), arms);
        } else {
            float side = t.shape == SHAPE_RECTANGLE ? t.size.x : t.halfAngle * max(c.x, 0.6);
            float lane = c.y / max(side, 0.1) * (2.0 + k) + 20.0 + 0.30 * sin(c.x * 0.9 - seconds * 4.0 + k * 2.0);
            strand = floor(lane);
            u = fract(lane) * 0.85 + 0.08;
        }
        float x = fract(u);
        float torn = noise(vec2(c.x * (circle ? 1.6 : 0.8) - seconds * (circle ? 1.4 : 7.0), strand * 7.3 + k * 31.0 + t.seed));
        float sharp = circle ? x * x * x * smoothstep(1.0, 0.96, x) : pow(1.0 - abs(x - 0.5) * 2.0, 3.0);
        float length_ = smoothstep(0.30, 0.62, torn);
        gust += sharp * length_ * (0.75 - 0.25 * k);
        crest += (circle ? smoothstep(0.86, 0.97, x) * smoothstep(1.0, 0.97, x) : smoothstep(0.80, 1.0, 1.0 - abs(x - 0.5) * 2.0)) * length_;
    }
    float flashes = 0.0;
    for (int i = 0; i < 3; i++) {
        float k = float(i), rate = seconds * 2.3 + k * 0.37;
        float seed = hash(vec2(floor(rate), k + t.seed)), glow = exp(-fract(rate) * 5.0);
        if (circle) {
            vec2 q = spin(p, seed * 2.0 * PI);
            flashes += step(0.0, q.y) * bolt(q.y, q.x, 0.030, 0.45, seed, footprint) * glow * smoothstep(1.0, 0.75, c.z);
        } else {
            flashes += bolt(c.x, c.y, 0.030, t.shape == SHAPE_RECTANGLE ? t.size.x * 0.8 : c.x * 0.45, seed, footprint) * glow * 0.8;
        }
    }
    float eye = circle ? smoothstep(0.10, 0.22, c.z) : 1.0;
    return vec3((gust * 0.75 + crest * 0.35) * eye + flashes * 0.35, crest * 0.30 * eye + flashes * 0.95, 0.40);
}

// Bladeweaver: a web of razor threads, with a blade at every knot.
vec3 weavePattern(Telegraph t, vec2 p, float seconds, float footprint) {
    if (t.shape != SHAPE_CIRCLE) {
        vec3 c = course(t, p);
        float side = t.shape == SHAPE_RECTANGLE ? t.size.x : t.halfAngle * max(c.x, 0.6);
        float mesh = clamp(side * 0.95, 0.55, 1.5);
        vec2 q = vec2(c.x - seconds * 0.7 + c.y, c.x - seconds * 0.7 - c.y) / mesh;
        vec2 near_ = (fract(q) - 0.5) * mesh * 0.7071;
        float threads = stroke(near_.x, 0.022, footprint) + stroke(near_.y, 0.022, footprint);
        float glint = pow(0.5 + 0.5 * sin(c.x * 2.2 - seconds * 9.0), 14.0);
        vec2 knot = vec2(near_.x + near_.y, near_.x - near_.y) * 0.7071;
        float blade = abs(knot.x) / 0.36 + abs(knot.y) / 0.085 - 1.0;
        float steel = smoothstep(0.12, -0.12, blade);
        return vec3(threads * 0.60 + glint * threads * 0.8 + steel * 0.55, steel * smoothstep(0.0, 0.05, knot.y) * 0.8 + glint * threads * 0.9, 0.48);
    }
    float radius = t.size.x, r = length(p);
    float thin = 0.017 * clamp(radius / 4.0, 0.5, 1.5) + 0.007;
    float reach = radius * 0.86, turn = seconds * 0.45 + t.seed;
    float outer = stroke(starDistance(spin(p, turn), 9.0, 4.0, reach), thin, footprint);
    float inner = stroke(starDistance(spin(p, -turn * 1.7), 7.0, 2.0, reach * 0.56), thin, footprint);
    float a = atan(p.x, p.y);
    float glint = pow(0.5 + 0.5 * sin(r * 3.4 / radius * 4.0 - seconds * 7.0 + a * 3.0), 10.0);
    // The blades sit on the tips of the outer star and lean into its turn.
    vec2 q = spin(p, turn);
    float sector = 2.0 * PI / 9.0;
    float local = mod(atan(q.x, q.y) + sector * 0.5, sector) - sector * 0.5;
    vec2 k = spin(vec2(sin(local) * r, cos(local) * r - reach), 0.95);
    float size = radius * 0.17;
    float blade = max(abs(k.x) / (size * 0.17 * clamp((size - k.y) / (size * 1.1), 0.0, 1.0) + 0.0001) - 1.0, abs(k.y) / size - 1.0);
    float steel = smoothstep(0.15, -0.15, blade);
    float swirl = pow(1.0 - fract(local / sector + 0.5), 4.0) * exp(-abs(r - reach) / radius * 26.0);
    return vec3(outer * 0.75 + inner * 0.65 + glint * (outer + inner) * 0.8 + steel * 0.7 + swirl * 0.55,
            steel * step(0.0, k.x) * 0.9 + glint * (outer + inner) * 0.9, 0.46);
}

// Vanguard: the ground breaks into slabs over glowing depths.
vec3 quakePattern(Telegraph t, vec2 p, float d, float seconds, float footprint) {
    vec3 c = course(t, p);
    float size = t.shape == SHAPE_RECTANGLE ? 0.95 : clamp(3.2 / t.size.x, 0.55, 1.3);
    vec2 q = t.shape == SHAPE_RECTANGLE ? p * size : p * size * 1.9 / (0.55 + 1.15 * c.z);
    q += (vec2(noise(p * 2.6 + t.seed), noise(p * 2.6 + 50.0)) - 0.5) * 0.30 + t.seed;
    vec2 slab = cracks(q);
    // The blow comes from the start of the area, there the ground gapes widest.
    float gape = mix(0.090, 0.022, smoothstep(0.0, 1.0, c.z));
    float open = 1.0 - smoothstep(gape * 0.6, gape + footprint * size, slab.x);
    float lip = exp(-max(slab.x - gape, 0.0) * 34.0) * (1.0 - open);
    float rumble = 0.5 + 0.5 * sin(c.x * 2.6 - seconds * 5.0);
    float deep = open * (0.55 + 0.45 * noise(q * 5.0 + vec2(0.0, seconds * 1.2)));
    // Each slab lies at an angle of its own.
    vec2 tilt = spin(vec2(1.0, 0.0), slab.y * 40.0);
    float face = (0.5 + 0.4 * sin(dot(q, tilt) * 2.2 + slab.y * 90.0)) * (0.35 + 0.65 * fract(slab.y * 17.0));
    float grit = noise(p * 13.0 + t.seed) * 0.5 + noise(p * 27.0) * 0.5;
    float hair = 1.0 - smoothstep(0.0, 0.035 + footprint * 2.0, cracks(p * size * 2.7 + 13.0).x);
    // Shocks that run through the stone.
    float shock = pow(0.5 + 0.5 * sin(c.x * 3.0 - seconds * 7.0), 10.0) * (1.0 - 0.6 * c.z);
    return vec3(face * (0.20 + 0.40 * grit) + lip * 0.22 + shock * (0.12 + 0.5 * grit) + deep * 0.35,
            deep * deep * (0.35 + 0.65 * rumble) * (1.0 - 0.7 * c.z) + shock * lip * 0.4, 0.55 + 0.35 * hair * (1.0 - open) + 0.65 * open + 0.30 * (1.0 - face));
}

// Position along the outline, counted so that a pattern with that many repeats per block closes around a circle.
float repeats(Telegraph t, vec2 q, float perBlock) {
    float a = atan(q.x, q.y);
    if (t.shape == SHAPE_CIRCLE) {
        return a / (2.0 * PI) * max(floor(2.0 * PI * t.size.x * perBlock + 0.5), 1.0);
    }
    return (t.shape == SHAPE_CONE && length(q) > t.size.x - 0.3 ? a * t.size.x : q.x + q.y) * perBlock;
}

// Noise along the outline, moved on by 'shift' blocks.
float outlineNoise(Telegraph t, vec2 q, float scale, float shift, float salt) {
    if (t.shape == SHAPE_CIRCLE) {
        return noise(spin(normalize(q + 0.00001), shift / t.size.x) * t.size.x * scale + salt + 90.0);
    }
    return noise(vec2(repeats(t, q, scale) - shift * scale, salt));
}

// A flat skull of about one unit in radius, y points to its crown. x: outside of the bone, y: outside of its holes.
vec2 skullFace(vec2 p) {
    p.x = abs(p.x);
    float crown = (length((p - vec2(0.0, 0.24)) / vec2(0.80, 0.72)) - 1.0) * 0.72;
    float jaw = rectangleDistance(p - vec2(0.0, -0.58), vec2(0.36, 0.30)) - 0.08;
    float bone = min(crown, jaw);
    float eye = (length((p - vec2(0.33, 0.10)) / vec2(0.25, 0.27)) - 1.0) * 0.25;
    float nose = max(abs(p.x) * 1.7 + (p.y + 0.10) * 0.9, -p.y - 0.36);
    float teeth = max(rectangleDistance(vec2(abs(p.x - 0.15), p.y + 0.76), vec2(0.02, 0.17)), -p.y - 0.95);
    teeth = min(teeth, rectangleDistance(p - vec2(0.0, -0.76), vec2(0.02, 0.17)));
    return vec2(bone, min(min(eye, nose), teeth));
}

// Black ground full of skulls that stand upright for everybody who looks at them.
vec3 doomPattern(Telegraph t, vec2 p, float seconds, float footprint) {
    // Small areas have a single one that fills them.
    float cell = t.size.x < 7.0 ? t.size.x * 1.6 : clamp(t.size.x * 0.46, 3.2, 4.4);
    float row = floor(p.y / cell + 0.5);
    float shift = 0.5 * mod(row, 2.0);
    vec2 id = vec2(floor(p.x / cell + 0.5 - shift), row);
    vec2 middle = vec2(id.x + shift, id.y) * cell;
    vec2 up = normalize(middle - toLocal(-t.center.xz, t.yaw) + 0.0001);
    vec2 q = p - middle;
    float scale = cell * 0.40;
    // A little taller, because the ground is seen from the side.
    q = vec2(dot(q, vec2(up.y, -up.x)), dot(q, up) / 1.25) / scale;
    float soft = max(footprint / scale, 0.02);
    vec2 face = skullFace(q);
    // Only whole ones.
    float whole = step(length(middle) + scale, t.size.x);
    float bone = (1.0 - smoothstep(-soft, soft, face.x)) * smoothstep(-soft, soft, face.y) * whole;
    float throb = 0.80 + 0.20 * sin(seconds * 5.0 + hash(id + t.seed) * 6.28);
    float halo = exp(-max(face.x, 0.0) * 5.0) * (1.0 - bone) * whole;
    float smoke = fbm(p * 0.55 + vec2(seconds * 0.25, -seconds * 0.40) + t.seed);
    return vec3(halo * 0.30 * throb + smoke * smoke * 0.30, bone * 1.15 * throb, 1.12);
}

// How strongly the outline glows at a point beside it. The thin line on the exact border stays the same for all.
float outline(Telegraph t, vec2 q, float d, float seconds, float footprint) {
    float full = stroke(d + 0.05, 0.055, footprint) * 1.2 + exp(min(d, 0.0) * 4.5) * step(d, 0.0) * 0.42;
    float glow;
    if (has(t, FLAG_DANGER)) {
        // Wide marching dashes, so that a hostile area never passes for a red one of an ally.
        float dash = smoothstep(0.42, 0.50, abs(fract(repeats(t, q, 0.55) - seconds * 0.9) - 0.5) * 2.0);
        glow = full + stroke(d + 0.24, 0.13, footprint) * dash * 0.95;
    } else if (t.style == STYLE_BLOOD) {
        // It runs down into the area.
        float run = outlineNoise(t, q, 2.6, 0.0, t.seed) * outlineNoise(t, q, 6.5, 0.0, t.seed + 5.0);
        float drip = smoothstep(-0.25 - 1.9 * run, -0.05 - 1.2 * run, d) * step(d, 0.0);
        glow = drip * 0.55 + stroke(d + 0.05, 0.05, footprint) * 0.7;
    } else if (t.style == STYLE_SCOPE) {
        glow = stroke(d + 0.04, 0.030, footprint) * step(0.22, fract(repeats(t, q, 0.8))) * 1.2;
    } else if (t.style == STYLE_BULWARK) {
        glow = stroke(d + 0.08, 0.11, footprint) * 1.25;
    } else if (t.style == STYLE_PYRE || t.style == STYLE_FIRE) {
        float lick = outlineNoise(t, q, 2.4, 0.0, seconds * 1.6 + t.seed);
        glow = full * 0.6 + exp(-abs(d) * (9.0 - 6.0 * lick)) * step(d, 0.0) * lick * 0.8;
    } else if (t.style == STYLE_BRAND) {
        float thorn = 1.0 - abs(fract(repeats(t, q, 1.3)) - 0.5) * 2.0;
        glow = stroke(d + 0.05, 0.05, footprint) + smoothstep(-0.05 - 0.38 * thorn * thorn, -0.02 - 0.34 * thorn * thorn, d) * step(d, 0.0) * 0.75;
    } else if (t.style == STYLE_STORM) {
        float gust = outlineNoise(t, q, 0.75, seconds * 6.0, t.seed);
        glow = full * smoothstep(0.25, 0.75, gust) * 1.35;
    } else if (t.style == STYLE_WEAVE) {
        float wind = sin(repeats(t, q, 0.8) * 2.0 * PI - seconds * 3.0) * 0.07;
        glow = stroke(d + 0.13 + wind, 0.026, footprint) + stroke(d + 0.13 - wind, 0.026, footprint);
    } else if (t.style == STYLE_QUAKE) {
        float broken = outlineNoise(t, q, 1.9, 0.0, t.seed) - 0.5;
        glow = stroke(d + 0.16 + broken * 0.32, 0.07, footprint) * 1.1 + exp(min(d, 0.0) * 3.0) * step(d, 0.0) * 0.16;
    } else {
        glow = full;
    }
    return glow;
}

// One chain with one exit, here and in the other choices by style: drivers take far longer for early returns.
vec3 pattern(Telegraph t, vec2 p, float d, float seconds, float footprint) {
    float radius = t.shape == SHAPE_RECTANGLE ? min(t.size.x, t.size.y) : t.size.x;
    bool round = t.style == STYLE_ARCANE || t.style == STYLE_HOLY || t.style == STYLE_NATURE;
    // Round figures only fit into circles. Other shapes take the moving chevrons with a haze of their own.
    bool chevrons = round && t.shape != SHAPE_CIRCLE;
    vec3 paint;
    if (t.style == STYLE_STEEL || chevrons) {
        paint = steelPattern(t, p, seconds);
        if (chevrons) {
            float haze = fbm(p * 1.2 + vec2(0.0, -seconds * 0.5) + t.seed);
            paint += vec3(haze * haze * 0.35, haze * 0.06, 0.08);
        }
    } else if (t.style == STYLE_BLOOD) {
        paint = bloodPattern(t, p, d, seconds, footprint);
    } else if (t.style == STYLE_SCOPE) {
        paint = scopePattern(t, p, seconds, footprint);
    } else if (t.style == STYLE_BULWARK) {
        paint = bulwarkPattern(t, p, d, seconds, footprint);
    } else if (t.style == STYLE_PYRE) {
        paint = pyrePattern(t, p, seconds, footprint);
    } else if (t.style == STYLE_BRAND) {
        paint = brandPattern(t, p, seconds, footprint);
    } else if (t.style == STYLE_STORM) {
        paint = stormPattern(t, p, seconds, footprint);
    } else if (t.style == STYLE_WEAVE) {
        paint = weavePattern(t, p, seconds, footprint);
    } else if (t.style == STYLE_QUAKE) {
        paint = quakePattern(t, p, d, seconds, footprint);
    } else if (t.style == STYLE_DOOM) {
        paint = doomPattern(t, p, seconds, footprint);
    } else if (t.style == STYLE_ARCANE) {
        paint = arcanePattern(p, radius, seconds, t.seed, footprint);
    } else if (t.style == STYLE_HOLY) {
        paint = holyPattern(p, radius, seconds, t.seed, footprint);
    } else if (t.style == STYLE_NATURE) {
        paint = naturePattern(p, radius, seconds, t.seed, footprint);
    } else if (t.style == STYLE_SHADOW) {
        paint = shadowPattern(p, radius, seconds, t.seed, footprint);
    } else if (t.style == STYLE_FROST) {
        paint = frostPattern(p, d, seconds, t.seed, footprint);
    } else if (t.style == STYLE_FIRE) {
        paint = firePattern(p, seconds, t.seed);
    } else {
        paint = plainPattern(p, d, seconds);
    }
    return paint;
}

#endif
