#version 330
#extension GL_ARB_separate_shader_objects : require

// Paints the areas of skills onto whatever ground the camera sees, with a wall of light along their edge.

#include <minecraft:globals.glsl>

uniform sampler2D MainSampler;
uniform sampler2D MainDepthSampler;

#include <hecate:shader_data.glsl>
#include <hecate:depth_mark.glsl>
#include <hecate:telegraph.glsl>
#include <hecate:telegraph_patterns.glsl>
#include <hecate:telegraph_volumes.glsl>
#include <hecate:telegraph_ultimates.glsl>

layout(location = 0) in vec2 pane;
layout(location = 0) out vec4 fragColor;

// What is the same for the whole frame, see telegraphs.vsh.
layout(location = 1) flat in uint blocks;
layout(location = 2) flat in int foreign;
layout(location = 3) flat in vec4 view0;
layout(location = 4) flat in vec4 view1;
layout(location = 5) flat in vec4 view2;
layout(location = 6) flat in vec4 view3;
layout(location = 7) flat in vec4 water;
layout(location = 8) flat in vec2 waterBox;
layout(location = 9) flat in vec3 nudge;

// The place in the frame this pixel shows. Only a nudge makes it differ from the pane.
vec2 texCoord;

mat4 inverseView;

vec3 offsetAt(ivec2 pixel, ivec2 size) {
    pixel = clamp(pixel, ivec2(0), size - 1);
    float depth = texelFetch(MainDepthSampler, pixel, 0).r;
    return sceneOffset(inverseView, (vec2(pixel) + 0.5) / vec2(size), max(depth, 0.00000001));
}

// Surface normal from the neighbours that lie on the same surface.
vec3 normalAt(ivec2 pixel, ivec2 size, vec3 here) {
    vec3 right = offsetAt(pixel + ivec2(1, 0), size) - here, left = here - offsetAt(pixel - ivec2(1, 0), size);
    vec3 up = offsetAt(pixel + ivec2(0, 1), size) - here, down = here - offsetAt(pixel - ivec2(0, 1), size);
    vec3 dx = dot(right, right) < dot(left, left) ? right : left;
    vec3 dy = dot(up, up) < dot(down, down) ? up : down;
    return normalize(cross(dx, dy));
}

const int MARK_CREATURE = 1;
const int MARK_VEIL = 2;

int markAt(ivec2 pixel) {
    float depth = texelFetch(MainDepthSampler, pixel, 0).r;
    return isMarked(depth, pixel) ? MARK_CREATURE : isVeiled(depth, pixel) ? MARK_VEIL : 0;
}

// Any pixel of the terrain can look marked by chance, but its neighbours hardly ever do too.
int surfaceMark(ivec2 pixel) {
    int mark = markAt(pixel);
    if (mark == 0) return 0;
    int around = min(markAt(pixel + ivec2(1, 0)), 1) + min(markAt(pixel - ivec2(1, 0)), 1)
            + min(markAt(pixel + ivec2(0, 1)), 1) + min(markAt(pixel - ivec2(0, 1)), 1);
    return around >= 2 ? mark : 0;
}

// These only hang in the air.
bool isAirborne(Telegraph t) {
    return t.volume == VOLUME_SWING || t.volume == VOLUME_FOCUS || t.volume == VOLUME_REAP || t.volume == VOLUME_SERAPH
            || t.volume == VOLUME_CURTAIN && t.shape == SHAPE_RECTANGLE;
}

// Which area counts where several lie on top of each other: threats first, then the smaller one.
float rankOf(Telegraph t) {
    float area = t.shape == SHAPE_RECTANGLE ? 4.0 * t.size.x * t.size.y
            : t.size.x * t.size.x * (t.shape == SHAPE_CONE ? t.halfAngle : PI);
    return (has(t, FLAG_DANGER) ? 100.0 : 0.0) - log2(max(area, 0.01));
}

// How much an area asks the ones below it to step back at p. It reaches a bit over its edge, so that the edge stands out.
float claim(Telegraph t, vec3 p) {
    if (isAirborne(t) || t.volume == VOLUME_CRACK || abs(p.y) > t.halfHeight + 0.5) return 0.0;
    float here = 1.0 - smoothstep(0.05, 0.40, shapeDistance(t, toLocal(p.xz, t.yaw)));
    return here * t.visible * smoothstep(0.0, 3.0, t.age) * (has(t, FLAG_STRIKE) ? exp(-t.age * 0.25) : 1.0);
}

// What the light wall is made of. h runs from 0 on the ground to 1 at its top.
float curtainLight(Telegraph t, float along, float y, float h, float seconds) {
    float fade = exp(-h * 3.4) * (1.0 - h);
    float glow;
    if (t.style == STYLE_BLOOD) {
        // Strands that run down.
        float strand = noise(vec2(along * 5.0, y * 0.9 + seconds * 0.8 + t.seed));
        float tall = noise(vec2(along * 2.1, t.seed + 3.0));
        glow = smoothstep(0.52, 0.78, strand) * smoothstep(tall, tall * 0.3, h) * 0.75 + fade * 0.22;
    } else if (t.style == STYLE_SCOPE) {
        glow = stroke(fract(h * 3.0 - seconds * 0.7) - 0.5, 0.10, 0.02) * (1.0 - h) * 0.45 + fade * 0.18;
    } else if (t.style == STYLE_BULWARK) {
        vec3 hex = hexagon(vec2(along, y) / 0.62 + 40.0);
        float wave = pow(0.5 + 0.5 * sin(hex.y * 0.9 - seconds * 2.6), 4.0);
        glow = (1.0 - h) * (smoothstep(0.10, 0.02, hex.x) * (0.22 + 0.45 * wave) + 0.06 + 0.10 * wave);
    } else if (t.style == STYLE_PYRE || t.style == STYLE_FIRE) {
        float tongue = noise(vec2(along * 2.3, seconds * 1.7 + t.seed)) * 0.65 + noise(vec2(along * 5.5, y * 1.6 - seconds * 4.0)) * 0.45;
        glow = smoothstep(0.0, 0.5, tongue * 0.80 - h) * (1.0 - h) * 0.55;
    } else if (t.style == STYLE_BRAND) {
        // Spikes of light.
        float cell = along * 1.3, spike = 1.0 - abs(fract(cell) - 0.5) * 2.0;
        float tall = 0.45 + 0.5 * hash(vec2(floor(cell), t.seed));
        glow = smoothstep(0.0, 0.12, spike * tall - h * 1.05) * (1.0 - h) * 0.55 + fade * 0.2;
    } else if (t.style == STYLE_STORM) {
        float flow = y * 1.6 + seconds * 6.5;
        float streak = noise(vec2(along * 0.8 - flow, y * 6.0 + t.seed));
        if (t.shape == SHAPE_CIRCLE) {
            // Around a circle the start and the end have to meet.
            float turn = (along - flow) / t.size.x;
            streak = noise(vec2(sin(turn), cos(turn)) * t.size.x * 0.8 + vec2(y * 4.0, y * 5.0) + t.seed);
        }
        glow = smoothstep(0.50, 0.85, streak) * (1.0 - h) * 0.85 + fade * 0.12;
    } else if (t.style == STYLE_WEAVE) {
        vec2 q = vec2(along + y, along - y) * 1.7 - vec2(seconds * 0.9, -seconds * 0.9);
        vec2 x = abs(fract(q) - 0.5);
        glow = (smoothstep(0.07, 0.0, x.x) + smoothstep(0.07, 0.0, x.y)) * fade * 0.9 + fade * 0.12;
    } else if (t.style == STYLE_QUAKE) {
        float dust = fbm(vec2(along * 1.5, y * 2.0 - seconds * 0.7) + t.seed);
        glow = smoothstep(0.35, 0.75, dust) * (1.0 - h) * (1.0 - h) * 0.75;
    } else {
        float streaks = noise(vec2(along * 3.0, y * 1.1 - seconds * 1.5 + t.seed)) * 0.65
                + noise(vec2(along * 9.0, y * 2.0 - seconds * 2.6)) * 0.35;
        float light = fade * (0.25 + 1.1 * streaks * streaks);
        // Motes that rise from the edge.
        vec2 cell = vec2(along * 2.2, y * 2.6 - seconds * 1.1);
        vec2 id = floor(cell);
        float mote = length(fract(cell) - 0.2 - 0.6 * hash2(id + t.seed));
        glow = light + step(0.72, hash(id + 5.0)) * smoothstep(0.12, 0.02, mote) * (1.0 - h) * 0.55;
    }
    return glow;
}

// Brightness of the light wall where the view ray passes it at distance s.
float wall(Telegraph t, vec3 direction, float s, float limit, float along, float seconds) {
    if (s <= 0.05 || s >= limit) {
        return 0.0;
    }
    float y = direction.y * s - t.center.y;
    float top = has(t, FLAG_DANGER) ? 1.7 : t.style == STYLE_QUAKE || t.style == STYLE_SCOPE ? 0.8
            : t.style == STYLE_BULWARK || t.style == STYLE_PYRE || t.style == STYLE_BRAND ? 1.9 : 1.3;
    if (y > top || y < -t.halfHeight) {
        return 0.0;
    }
    float h = max(y, 0.0) / top;
    float light = curtainLight(t, along, y, h, seconds);
    return light * 1.3 * smoothstep(-t.halfHeight - 0.01, -t.halfHeight * 0.4, y) * smoothstep(0.05, 1.2, s);
}

// The outline seen as a thin wall of light: straight edges, an arc, or both.
float curtain(Telegraph t, vec3 direction, float limit, float seconds) {
    vec2 origin = toLocal(-t.center.xz, t.yaw), ray = toLocal(direction.xz, t.yaw);
    bool rectangle = t.shape == SHAPE_RECTANGLE;
    float a = dot(ray, ray), b = dot(origin, ray), c = dot(origin, origin) - t.size.x * t.size.x;
    float root = b * b - a * c;
    bool arc = root > 0.0 && a > 0.000001;
    root = sqrt(max(root, 0.0));
    float light = 0.0;
    // Four edges, or two hits of the arc and then the two edges of a cone. They share one call of the wall, because
    // drivers copy it for every call and need seconds for that.
    int walls = t.shape == SHAPE_CIRCLE ? 2 : 4;
    for (int i = 0; i < walls; i++) {
        float side = i % 2 == 0 ? 1.0 : -1.0;
        float s = -1.0, along = 0.0, shown = 0.0;
        if (rectangle) {
            bool flank = i < 2;
            float speed = flank ? ray.x : ray.y;
            if (abs(speed) >= 0.00001) {
                s = ((flank ? t.size.x : t.size.y) * side - (flank ? origin.x : origin.y)) / speed;
                vec2 hit = origin + ray * s;
                along = flank ? hit.y : hit.x;
                shown = abs(along) <= (flank ? t.size.y : t.size.x) ? 1.0 : 0.0;
                along += float(i) * 19.0;
            }
        } else if (i < 2) {
            if (arc) {
                s = (-b - side * root) / a;
                vec2 hit = origin + ray * s;
                float angle = atan(hit.x, hit.y);
                shown = t.shape == SHAPE_CIRCLE || abs(angle) <= t.halfAngle ? 1.0 : 0.0;
                along = angle * t.size.x;
            }
        } else {
            vec2 edge = vec2(sin(t.halfAngle) * side, cos(t.halfAngle));
            float speed = ray.x * edge.y - ray.y * edge.x;
            if (abs(speed) >= 0.00001) {
                s = -(origin.x * edge.y - origin.y * edge.x) / speed;
                along = dot(origin + ray * s, edge);
                shown = along >= 0.0 && along <= t.size.x ? smoothstep(0.0, 1.0, along) : 0.0;
                along += float(i - 1) * 19.0;
            }
        }
        if (shown > 0.0) {
            light += wall(t, direction, s, limit, along, seconds) * shown;
        }
    }
    return light;
}

// Light and darkness on the ground at p, relative to the centre. x: primary, y: secondary, z: darkness.
// calm: how much of the filling is left. The edge always stays.
vec3 groundPaint(Telegraph t, vec3 p, float facing, float distance, float beat, float charging, float seconds, float calm) {
    vec2 q = toLocal(p.xz, t.yaw);
    float d = shapeDistance(t, q);
    if (d > 3.0) {
        return vec3(0.0);
    }
    // How much ground one pixel covers, so that thin lines stay calm in the distance.
    float footprint = distance * 0.0016 / max(facing, 0.12);
    float inside = 1.0 - smoothstep(-footprint, footprint, d);
    float since = t.age - t.charge;
    bool armed = since >= 0.0;

    // 0 where the fill starts, 1 at the far end.
    bool rectangle = t.shape == SHAPE_RECTANGLE, directional = rectangle && has(t, FLAG_DIRECTIONAL);
    float progress = directional ? (q.y + t.size.y) / (2.0 * t.size.y)
            : rectangle ? max(abs(q.x) / t.size.x, abs(q.y) / t.size.y) : length(q) / t.size.x;
    float span = directional ? 2.0 * t.size.y : rectangle ? min(t.size.x, t.size.y) : t.size.x;

    vec3 fill = inside > 0.0 ? pattern(t, q, d, seconds, footprint) * calm : vec3(0.0);
    float edge = outline(t, q, d, seconds, footprint);
    float spill = (1.0 - inside) * exp(-max(d, 0.0) * 2.4) * 0.20;
    // The ring that runs past the edge when a charge lands.
    float ring = d - (since * 0.36 - 0.6);
    float wave = armed ? exp(-ring * ring * 7.0) * exp(-since * 0.30) : 0.0;

    if (has(t, FLAG_STRIKE)) {
        // The blow runs through the area once and leaves a fading trace.
        float swing = t.age / clamp(t.total * 0.5, 2.0, 7.0);
        bool cone = t.shape == SHAPE_CONE;
        float lead = cone ? atan(q.x, q.y) / max(t.halfAngle, 0.1) * 0.5 + 0.5
                : has(t, FLAG_GATHER) ? 1.0 - progress : progress;
        float behind = swing * 1.15 - lead;
        float trace = step(0.0, behind) * exp(-behind * 2.2);
        float blade = exp(-abs(behind) * 22.0);
        float rim = cone ? mix(0.25, 1.0, smoothstep(0.25, 0.95, progress)) : 1.0;
        return vec3(inside * (trace * rim * (0.65 + fill.x * 1.5) + blade * 0.8) + edge * trace * 1.6 + spill * trace,
                inside * (blade * rim * 1.1 + trace * fill.y * 2.0), inside * trace * 0.6);
    }

    bool danger = has(t, FLAG_DANGER);
    float front = span * (has(t, FLAG_GATHER) ? charging - 1.0 + progress : charging - progress);
    float filled = armed ? 1.0 : smoothstep(-footprint, footprint, front);
    float lead = armed ? 0.0 : inside * exp(-abs(front) * 5.0);
    float solid = (armed ? 0.10 : 0.05 + 0.17 * filled) * (danger ? 1.7 : 1.0) * (0.8 + 0.4 * beat) * calm;
    float body = mix(0.34, 1.0, filled);
    vec3 paint = vec3(inside * (fill.x * body + solid) + edge * (0.85 + 0.5 * beat) + spill * (0.7 + 0.6 * beat) + lead * 0.45,
            inside * fill.y * body + lead * 0.55 + stroke(d + 0.05, 0.022, footprint) * 0.75,
            inside * max(fill.z * mix(0.6, 1.0, body), danger ? 0.85 * calm : 0.0));

    if (has(t, FLAG_TIMER) && armed && t.total < 100000.0) {
        // A second line inside the edge that runs down like a clock.
        float left = 1.0 - clamp(since / max(t.total - t.charge, 1.0), 0.0, 1.0);
        float turn = fract(atan(q.x, q.y) / (2.0 * PI) + 1.0);
        float line = stroke(d + 0.24, 0.045, footprint);
        paint.x += line * (step(turn, left) * 0.9 + 0.12);
        paint.y += line * step(turn, left) * exp((turn - left) * 60.0) * 1.5;
    }
    if (t.charge > 0.0) {
        paint *= smoothstep(0.0, 4.0, t.age);
        if (armed) {
            float burst = exp(-since * 0.28);
            paint.x += inside * burst * 0.75 + wave * 0.9;
            paint.y += inside * burst * 0.55 * (1.0 - 0.5 * progress) + wave * 0.4;
        }
    } else {
        // Areas without a charge spread out from their middle when they appear.
        float growth = progress - t.age * 0.16;
        paint *= 1.0 - smoothstep(0.0, 0.12, growth);
        paint.x += inside * exp(-abs(growth) * 9.0) * exp(-t.age * 0.28) * 1.4;
    }
    return paint;
}

// Whoever stands inside a volume has to see through it: it gets faint, and fainter still around the crosshair.
vec3 clarity(Telegraph t, ivec2 size) {
    // It is over in a moment, and whoever swings wants to see it.
    if (t.volume == VOLUME_SWING) return vec3(0.75, 0.75, 0.3);
    // A thin ray hides nobody, and its area is as wide as the ray is long.
    if (t.volume == VOLUME_FOCUS) return vec3(1.0);
    // It lies low on the ground.
    if (t.volume == VOLUME_CRACK) return vec3(0.8);
    float reach = t.shape == SHAPE_RECTANGLE ? t.size.y : t.size.x;
    float inside = 1.0 - smoothstep(0.0, clamp(reach * 0.4, 0.6, 1.5), shapeDistance(t, toLocal(-t.center.xz, t.yaw)));
    vec2 aim = (texCoord - 0.5) * vec2(float(size.x) / float(size.y), 1.0);
    float open = smoothstep(0.10, 0.55, length(aim * vec2(0.8, 1.0)));
    // Light above the horizon hides more than light at the feet.
    open *= mix(0.45, 1.0, smoothstep(0.05, -0.30, aim.y));
    float most = 0.05 + 0.48 * open;
    // These surround their caster for as long as they last.
    if (t.volume == VOLUME_TEMPEST) most *= 0.4;
    if (t.volume == VOLUME_BLADES || t.volume == VOLUME_FLAMES || t.volume == VOLUME_DARKFIRE) most *= 0.55;
    float light = mix(1.0, most, inside);
    // Without its dark half it would be a bright haze from inside.
    if (t.volume == VOLUME_SMOKE) return vec3(light);
    if (t.volume == VOLUME_SINGULARITY) {
        // The shooter stands in the lane and should see what they fire. It is over in a moment.
        return vec3(max(light, 0.62), max(light, 0.62), 1.0);
    }
    return vec3(light, light, mix(1.0, 0.15, inside));
}

// Distance to the clear water that this pixel looks through, or 0.
float clearWater(vec3 direction, float limit) {
    if ((foreign & FOREIGN_WATER) == 0 || direction.y >= -0.0005) return 0.0;
    float reach = water.x / direction.y;
    if (reach >= limit) return 0.0;
    vec2 place = abs(direction.xz * reach - water.yz);
    bool inside = water.w > 0.0 ? length(place) <= water.w : all(lessThanEqual(place, waterBox));
    return inside ? reach : 0.0;
}

// How bright the scene is around a pixel, for what only reflects light.
float daylight(ivec2 pixel, ivec2 size) {
    float sum = 0.0;
    for (int i = 0; i < 9; i++) {
        ivec2 spot = pixel + ivec2(i % 3 - 1, i / 3 - 1) * (size.y / 14);
        sum += dot(texelFetch(MainSampler, clamp(spot, ivec2(0), size - LAST_ROW - 2), 0).rgb, vec3(0.3, 0.55, 0.15));
    }
    return clamp(0.10 + sum / 9.0 * 2.2, 0.0, 1.0);
}

// Between pixels, so that the moved picture does not flicker.
vec3 moved(ivec2 size, int top) {
    vec2 spot = texCoord * vec2(size) - 0.5;
    ivec2 corner = ivec2(floor(spot));
    vec2 part = spot - vec2(corner);
    ivec2 most = ivec2(size.x - 1, top);
    vec3 below = mix(texelFetch(MainSampler, clamp(corner, ivec2(0), most), 0).rgb,
            texelFetch(MainSampler, clamp(corner + ivec2(1, 0), ivec2(0), most), 0).rgb, part.x);
    vec3 above = mix(texelFetch(MainSampler, clamp(corner + ivec2(0, 1), ivec2(0), most), 0).rgb,
            texelFetch(MainSampler, clamp(corner + ivec2(1, 1), ivec2(0), most), 0).rgb, part.x);
    return mix(below, above, part.y);
}

// Areas that can push others back at one place. More hardly ever overlap.
const int MAX_FRONTS = 6;

// How far away the ground of an area is along the view, or -1.
float veilDistance(Telegraph t, vec3 direction) {
    float reach = direction.y < -0.01 ? t.center.y / direction.y : -1.0;
    return reach > 0.0 && reach < 64.0 ? reach : -1.0;
}

void main() {
    texCoord = pane;
    ivec2 size = textureSize(MainSampler, 0);
    ivec2 pixel = min(ivec2(texCoord * vec2(size)), size - 1);
    if (size.x < 256) {
        fragColor = vec4(texelFetch(MainSampler, pixel, 0).rgb, 1.0);
        return;
    }
    if (pixel.y >= size.y - SHARED_ROWS && (foreign & FOREIGN_ROWS) != 0 || pixel.y >= size.y - 1 - LAST_ROW && isMapData(pixel)) {
        fragColor = vec4(texelFetch(MainSampler, pixel, 0).rgb, 1.0);
        return;
    }
    // The data rows at the top edge repeat the first clean row below them.
    vec3 color = texelFetch(MainSampler, ivec2(pixel.x, min(pixel.y, size.y - LAST_ROW - 2)), 0).rgb;
    if (nudge.z > 0.0) {
        texCoord = 0.5 + (pane - 0.5) * (1.0 - 2.0 * nudge.z) + nudge.xy;
        pixel = clamp(ivec2(texCoord * vec2(size)), ivec2(0), size - 1);
        color = moved(size, size.y - LAST_ROW - 2);
    }

    if (blocks == 0u) {
        fragColor = vec4(color, 1.0);
        return;
    }

    inverseView = mat4(view0, view1, view2, view3);
    float depth = texelFetch(MainDepthSampler, pixel, 0).r;
    vec3 near = sceneOffset(inverseView, texCoord, 1.0);
    vec3 direction = normalize(sceneOffset(inverseView, texCoord, 0.01) - near);
    bool solid = depth > 0.0000001;
    // Creatures stand on the paint, they do not wear it.
    int mark = solid ? surfaceMark(pixel) : 0;
    bool creature = mark == MARK_CREATURE;
    // Light of a skill in front of everything. The ground behind it is not known, so each area takes its own height.
    bool veil = mark == MARK_VEIL;
    bool ground = solid && mark == 0;
    vec3 offset = solid ? sceneOffset(inverseView, texCoord, depth) : direction * 1000.0;
    float limit = length(offset);
    vec3 normal = vec3(0.0);
    float surface = clearWater(direction, limit);
    if (surface > 0.0) {
        creature = false;
        veil = false;
        ground = true;
        limit = surface;
        offset = direction * surface;
        normal = vec3(0.0, 1.0, 0.0);
    }
    // The hand is closer than anything in the world and keeps its look.
    float world = veil ? 1.0 : smoothstep(0.4, 1.2, limit);
    float seconds = GameTime * 1200.0;

    float shade = 0.0;
    // How much of the scene is hidden behind something solid.
    float cover = 0.0;
    float hidden = 0.0, smoke = 0.0;
    // They are only mixed at the end, so that the order of the areas does not matter.
    vec3 marks = vec3(0.0), air = vec3(0.0), body = vec3(0.0);

    // First who lies on top here.
    int fronts = 0;
    float frontRank[MAX_FRONTS], frontClaim[MAX_FRONTS];
    for (int i = 0; i < MAX_TELEGRAPHS && (ground || veil) && fronts < MAX_FRONTS; i++) {
        uint left = blocks >> i;
        if (left == 0u) break;
        if ((left & 1u) == 0u) continue;
        Telegraph t;
        readPlace(i, t);
        float reach = veil ? veilDistance(t, direction) : limit;
        if (reach < 0.0) continue;
        vec3 p = (veil ? direction * reach : offset) - t.center;
        if (length(p.xz) > (t.shape == SHAPE_RECTANGLE ? length(t.size) : t.size.x) + 0.5) continue;
        readTime(i, t);
        readLook(i, t);
        float claimed = claim(t, p);
        if (claimed > 0.01) {
            frontRank[fronts] = rankOf(t);
            frontClaim[fronts++] = claimed;
        }
    }

    for (int i = 0; i < MAX_TELEGRAPHS; i++) {
        uint left = blocks >> i;
        if (left == 0u) {
            break;
        }
        if ((left & 1u) == 0u) {
            continue;
        }
        Telegraph t;
        readPlace(i, t);
        float reach = (t.shape == SHAPE_RECTANGLE ? length(t.size) : t.size.x) + 3.0;
        // Closest approach seen from above, where the area is a disc.
        float floorAt = veil ? veilDistance(t, direction) : limit;
        // How far the view goes. Behind the light of a skill it goes on.
        float sight = veil ? max(limit, floorAt > 0.0 ? floorAt : limit + 12.0) : limit;
        float along = clamp(dot(t.center.xz, direction.xz) / max(dot(direction.xz, direction.xz), 0.000001), 0.0, sight);
        if (length(t.center.xz - direction.xz * along) > reach) {
            continue;
        }
        readTime(i, t);
        readLook(i, t);

        bool strike = has(t, FLAG_STRIKE);
        float charging = t.charge > 0.0 ? clamp(t.age / t.charge, 0.0, 1.0) : 1.0;
        float since = t.age - t.charge;
        // The closer the blow, the faster the edge beats.
        float beat = since < 0.0 ? 0.5 + 0.5 * sin(charging * charging * t.charge * 0.55) : 0.5;
        float shown = t.visible * world;

        float below = 0.0;
        if (fronts > 1) {
            float rank = rankOf(t) + 0.3;
            for (int k = 0; k < fronts; k++) below = max(below, frontRank[k] > rank ? frontClaim[k] : 0.0);
        }
        // Its own marks lie under its own body.
        bool bodied = isSolid(t.volume) || t.volume == VOLUME_SMOKE;
        vec3 p = (veil ? direction * floorAt : offset) - t.center;
        bool airborne = isAirborne(t);
        if ((ground || veil && floorAt > 0.0) && !airborne && abs(p.y) < t.halfHeight + 0.5) {
            if (veil) {
                normal = vec3(0.0, 1.0, 0.0);
            } else if (normal == vec3(0.0)) {
                normal = normalAt(pixel, size, offset);
            }
            // Walls and plants only catch the light near the ground.
            float upward = smoothstep(0.35, 0.75, normal.y);
            float catching = mix(mix(0.62, 0.10, smoothstep(0.2, 1.7, p.y)), 1.0, upward);
            catching *= 1.0 - smoothstep(t.halfHeight - 0.1, t.halfHeight + 0.5, abs(p.y));
            float facing = abs(dot(normal, direction));
            vec3 paint = (t.volume == VOLUME_CRACK ? crackPaint(t, toLocal(p.xz, t.yaw), sight * 0.0016 / max(facing, 0.12))
                    : groundPaint(t, p, facing, sight, beat, charging, seconds, 1.0 - 0.8 * below)) * catching * shown;
            // Skills that are used often keep their mark dark.
            if (t.volume == VOLUME_SOULS || t.volume == VOLUME_BLOODTIDE) paint.xy *= 0.45;
            // Only its edge stays, which shows the time that is left.
            if (t.volume == VOLUME_DARKFIRE) paint *= 0.08 + 0.42 * smoothstep(0.16, 0.06, abs(length(p.xz) - t.size.x));
            // Its fire is black, so the ground is burnt rather than lit.
            if (t.volume == VOLUME_HELLFIRE) paint *= vec3(0.45, 0.5, 2.2);
            // Smoke hides its middle. What counts is where it ends.
            if (t.volume == VOLUME_SMOKE) paint *= mix(0.10, 0.60, smoothstep(-0.45, -0.10, length(p.xz) - t.size.x));
            if (t.volume == VOLUME_BLOODTIDE) paint *= 1.0 - smoothstep(3.0, 10.0, since);
            vec3 painted = t.primary * paint.x + t.secondary * paint.y;
            if (bodied) air += painted;
            else marks += painted;
            shade = max(shade, paint.z);
        }

        float strength = strike ? exp(-t.age * 0.22) * 0.5
                : (0.55 + 0.35 * beat) * smoothstep(0.0, 4.0, t.age) + (since >= 0.0 ? exp(-since * 0.28) * 0.9 : 0.0);
        // Light in the air steps back as well, or it would wash out the marks it is seen in front of.
        shown *= 1.0 - 0.5 * below;
        if (!airborne && t.volume != VOLUME_CRACK) air += mix(t.primary, t.secondary, 0.18) * curtain(t, direction, sight, seconds) * strength * shown * (t.volume == VOLUME_SMOKE ? 0.35 : t.volume == VOLUME_DARKFIRE ? 0.0 : t.volume == VOLUME_HELLFIRE ? 0.3 : 1.0);
        if (t.volume == 0) {
            continue;
        }
        vec3 standing = volume(t, direction, sight, seconds) * shown * clarity(t, size);
        if (creature) {
            // Targets stay readable behind the light.
            standing *= vec3(0.45, 0.45, 0.2);
        }
        if (isSolid(t.volume)) {
            float solidity = smoothstep(0.75, 0.85, standing.z);
            body *= 1.0 - 0.94 * solidity;
            hidden = max(hidden, solidity);
            cover = max(cover, solidity);
        }
        if (t.volume == VOLUME_SMOKE) {
            // Only its edge warns. Smoke has the same colour for everybody, and no light of its own in the night.
            float day = daylight(pixel, size);
            t.primary = vec3(0.10, 0.09, 0.14) * day;
            t.secondary = vec3(0.48, 0.44, 0.58) * day;
            smoke = max(smoke, standing.z);
            cover = max(cover, 0.95 * standing.z);
        }
        vec3 standingLight = t.primary * standing.x + t.secondary * standing.y;
        if (bodied) body += standingLight;
        else air += standingLight;
        shade = max(shade, min(standing.z, 1.0));
    }

    // Marks on the ground still shine through what stands on them.
    vec3 light = marks * (1.0 - 0.5 * hidden) * (1.0 - 0.3 * smoke) + air * (1.0 - 0.94 * hidden) * (1.0 - 0.6 * smoke) + body;
    color *= (1.0 - 0.72 * shade) * (1.0 - 0.80 * cover);
    // Screen blending keeps the hue where many lights meet.
    light = 1.0 - exp(-light * 1.25);
    color = 1.0 - (1.0 - color) * (1.0 - light);
    fragColor = vec4(clamp(color, 0.0, 1.0), 1.0);
}
