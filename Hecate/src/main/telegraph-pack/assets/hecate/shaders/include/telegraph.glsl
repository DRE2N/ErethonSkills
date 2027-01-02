#ifndef HECATE_TELEGRAPH_GLSL
#define HECATE_TELEGRAPH_GLSL

// Data layout of one telegraph and the distance functions of its shape.

const int MAX_TELEGRAPHS = 32;
// Both have to match, or ordinary pixels of the scene could pass for a telegraph.
const int HEADER_MARK = 0xE7;
const int FOOTER_MARK = 0x7E3C;
// The displays float this far above the spot they mark, outside of the world.
const float ANCHOR_HEIGHT = 4096.0;
const int RIDER_ROW = 5;
const int RIDER_MARK = 0x5AC3E9;
// Further away from the position the server sent, a rider has lost its creature.
const float RIDER_REACH = 4.0;

// What the vertex shader found out about the data of other effects.
const int FOREIGN_ROWS = 1;
const int FOREIGN_WATER = 2;

const int SHAPE_CIRCLE = 0;
const int SHAPE_RECTANGLE = 1;
const int SHAPE_CONE = 2;

const int STYLE_PLAIN = 0;
const int STYLE_ARCANE = 1;
const int STYLE_HOLY = 2;
const int STYLE_NATURE = 3;
const int STYLE_SHADOW = 4;
const int STYLE_FROST = 5;
const int STYLE_FIRE = 6;
const int STYLE_STEEL = 7;
const int STYLE_BLOOD = 8;
const int STYLE_SCOPE = 9;
const int STYLE_BULWARK = 10;
const int STYLE_PYRE = 11;
const int STYLE_BRAND = 12;
const int STYLE_STORM = 13;
const int STYLE_WEAVE = 14;
const int STYLE_QUAKE = 15;
const int STYLE_DOOM = 16;

const int FLAG_DANGER = 1;
const int FLAG_STRIKE = 2;
const int FLAG_TIMER = 4;
const int FLAG_DIRECTIONAL = 8;
const int FLAG_GATHER = 16;

const float FADE_TICKS = 8.0;
const float PI = 3.14159265;

struct Telegraph {
    int shape;
    int style;
    int flags;
    int volume;
    vec3 center;
    float age;
    float charge;
    float total;
    // Circle and cone: x is the radius. Rectangle: half width and half length.
    vec2 size;
    float halfHeight;
    float innerRadius;
    float yaw;
    float halfAngle;
    vec3 primary;
    vec3 secondary;
    float seed;
    float visible;
};

bool has(Telegraph t, int flag) {
    return (t.flags & flag) != 0;
}

vec3 rgb(int value) {
    return vec3(float(value >> 16), float((value >> 8) & 255), float(value & 255)) / 255.0;
}

// Where the area lies and how large it is.
void readPlace(int index, out Telegraph t) {
    int x = (index % 16) * 16;
    int row = 3 + index / 16;
    int header = pixelValue(x + 6, row);
    // The volume did not fit into the flags alone, its upper bits sit above the shape.
    t.shape = (header >> 12) & 3;
    t.volume = ((header >> 5) & 7) | (((header >> 14) & 3) << 3);
    t.style = (header >> 8) & 15;
    t.flags = header & 31;
    t.center = vec3(pixelFloat(x, row), pixelFloat(x + 2, row) - ANCHOR_HEIGHT, pixelFloat(x + 4, row));
    if (pixelValue(index * 8 + 4, RIDER_ROW) == RIDER_MARK) {
        // The client moves riders exactly with their creature, while positions from the server arrive late.
        vec2 rider = vec2(pixelFloat(index * 8, RIDER_ROW), pixelFloat(index * 8 + 2, RIDER_ROW));
        if (distance(rider, t.center.xz) < RIDER_REACH) {
            t.center.xz = rider;
        }
    }
    int size = pixelValue(x + 9, row);
    t.size = vec2(float(size >> 12), float(size & 4095)) / 32.0;
    // Styles that did not fit into their four bits. Circles have no second size.
    t.style += t.shape == SHAPE_CIRCLE ? 16 * int(t.size.y + 0.5) : 0;
}

// Since when it is there, and how much of it is left.
void readTime(int index, inout Telegraph t) {
    int x = (index % 16) * 16;
    int row = 3 + index / 16;
    int start = pixelValue(x + 7, row);
    t.age = start == 0xFFFFFF ? 1000.0 : ticksSince(start);
    int timing = pixelValue(x + 8, row);
    t.charge = float(timing >> 12);
    int total = timing & 4095;
    t.total = total == 4095 ? 1000000.0 : float(total);
    int end = pixelValue(x + 14, row);
    float ended = end == 0xFFFFFF ? 0.0 : ticksSince(end);
    t.visible = (1.0 - smoothstep(0.0, FADE_TICKS, t.age - t.total)) * (1.0 - smoothstep(0.0, FADE_TICKS, ended));
}

void readLook(int index, inout Telegraph t) {
    int x = (index % 16) * 16;
    int row = 3 + index / 16;
    int height = pixelValue(x + 10, row);
    t.halfHeight = float(height >> 12) / 64.0;
    t.innerRadius = float(height & 4095) / 32.0;
    int angles = pixelValue(x + 11, row);
    t.yaw = float(angles >> 12) / 4096.0 * 2.0 * PI;
    t.halfAngle = float(angles & 4095) / 4095.0 * PI;
    t.primary = rgb(pixelValue(x + 12, row));
    t.secondary = rgb(pixelValue(x + 13, row));
    t.seed = float(pixelValue(x + 15, row) & 255);
}

// No area at all: it moves the view of the player.
bool isNudge(int index) {
    return ((pixelValue((index % 16) * 16 + 6, 3 + index / 16) >> 12) & 3) == 3;
}

// Whether a block holds an area that can be seen.
bool isActive(int index) {
    int x = (index % 16) * 16;
    int row = 3 + index / 16;
    if ((pixelValue(x + 6, row) >> 16) != HEADER_MARK || (pixelValue(x + 15, row) >> 8) != FOOTER_MARK) {
        return false;
    }
    Telegraph t;
    readTime(index, t);
    return t.visible > 0.001;
}

// Turns a horizontal offset so that y points along the facing of the telegraph.
vec2 toLocal(vec2 p, float yaw) {
    float c = cos(yaw), s = sin(yaw);
    return vec2(p.x * c + p.y * s, p.y * c - p.x * s);
}

float rectangleDistance(vec2 p, vec2 halfSize) {
    vec2 d = abs(p) - halfSize;
    return length(max(d, 0.0)) + min(max(d.x, d.y), 0.0);
}

float coneDistance(vec2 p, float radius, float halfAngle) {
    vec2 c = vec2(sin(halfAngle), cos(halfAngle));
    p.x = abs(p.x);
    float arc = length(p) - radius;
    float side = length(p - c * clamp(dot(p, c), 0.0, radius));
    return max(arc, side * sign(c.y * p.x - c.x * p.y));
}

// Distance to the outline in blocks, negative inside.
float shapeDistance(Telegraph t, vec2 p) {
    float d = t.shape == SHAPE_RECTANGLE ? rectangleDistance(p, t.size)
            : t.shape == SHAPE_CONE ? coneDistance(p, t.size.x, t.halfAngle)
            : length(p) - t.size.x;
    return t.innerRadius > 0.0 ? max(d, t.innerRadius - length(p)) : d;
}

#endif
