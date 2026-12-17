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

vec3 pattern(Telegraph t, vec2 p, float d, float seconds, float footprint) {
    float radius = t.shape == SHAPE_RECTANGLE ? min(t.size.x, t.size.y) : t.size.x;
    bool round = t.style == STYLE_ARCANE || t.style == STYLE_HOLY || t.style == STYLE_NATURE;
    if (t.shape != SHAPE_CIRCLE && round) {
        // Round figures do not fit here, so these take the moving chevrons with a haze of their own.
        float haze = fbm(p * 1.2 + vec2(0.0, -seconds * 0.5) + t.seed);
        return steelPattern(t, p, seconds) + vec3(haze * haze * 0.35, haze * 0.06, 0.08);
    }
    if (t.style == STYLE_ARCANE) return arcanePattern(p, radius, seconds, t.seed, footprint);
    if (t.style == STYLE_HOLY) return holyPattern(p, radius, seconds, t.seed, footprint);
    if (t.style == STYLE_NATURE) return naturePattern(p, radius, seconds, t.seed, footprint);
    if (t.style == STYLE_SHADOW) return shadowPattern(p, radius, seconds, t.seed, footprint);
    if (t.style == STYLE_FROST) return frostPattern(p, d, seconds, t.seed, footprint);
    if (t.style == STYLE_FIRE) return firePattern(p, seconds, t.seed);
    if (t.style == STYLE_STEEL) return steelPattern(t, p, seconds);
    return plainPattern(p, d, seconds);
}

#endif
