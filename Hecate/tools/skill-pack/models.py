"""Builds the 3D effects of the skills. Run: python models.py

Shapes are curved surfaces made of small turned facets with smooth light painted on them, to sit next to the telegraph
shader. Every shape is built and painted once and then coloured for each discipline, so the item model
erethon:skill/<discipline>/<shape> exists for all of them. Shapes look along +X, are centred on the display and one
block large. preview.py renders them with Blender.
"""
import json
import shutil
from pathlib import Path

import numpy as np
from PIL import Image

OUT = Path(__file__).resolve().parents[2] / "src/main/skill-pack/assets/erethon"

# Colours from the faint edge of the light to its core.
RAMPS = {
    "guardian": ["#0E5F86", "#2FB4E0", "#A5ECFF", "#FFFFFF"],
    "hierophant": ["#8A5208", "#EFA92C", "#FFE49A", "#FFFEF6"],
    "inquisitor": ["#7A1226", "#E0364E", "#FFB08A", "#FFFBEA"],
    "cutthroat": ["#5A0714", "#C4142C", "#FF6A72", "#FFF0EE"],
    "shadow": ["#1B1430", "#5B4A9C", "#B9A8F2", "#F8F4FF"],
    "sharpshooter": ["#0B4F8A", "#1FA9E8", "#9CEBFF", "#FFFFFF"],
    "bladeweaver": ["#7A1C06", "#F0641A", "#FFC45A", "#FFFBE4"],
    # While the caster is a demon: black smoke with a blood red edge instead of fire.
    "bladeweaver_demon": ["#080102", "#6A0309", "#B0060E", "#DC120C"],
    "swordstorm": ["#3E5866", "#8FB4C4", "#DDF2F7", "#FFFFFF"],
    "vanguard": ["#5C2A16", "#C8713A", "#FFC890", "#FFF7E8"],
}


# Themes whose faint light is rather smoke, so it covers more of what is behind it.
SMOKE = {"bladeweaver_demon": 0.55}


def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, separators=(",", ":")) + "\n", encoding="utf-8", newline="\n")


def smooth(low, high, value):
    share = np.clip((value - low) / (high - low), 0, 1)
    return share * share * (3 - 2 * share)


def colour(light, ramp, cover=0.8):
    stops = np.array([[int(c[i:i + 2], 16) for i in (1, 3, 5)] for c in ramp], float)
    light = np.clip(light, 0, 1)
    rgb = np.stack([np.interp(light, [0.05, 0.4, 0.72, 0.95], stops[:, i]) for i in range(3)], -1)
    # Slightly wider than the light itself, so that edges glow instead of turning grey.
    alpha = 255 * light ** cover
    return Image.fromarray(np.dstack([rgb, alpha]).round().astype(np.uint8), "RGBA")


def field(width, height=None):
    """x and y from -1 to 1. y points up."""
    height = height or width
    x = (np.arange(width) + 0.5) / width * 2 - 1
    y = 1 - (np.arange(height) + 0.5) / height * 2
    return np.meshgrid(x, y)


def clouds(shape, scale, seed, around=False):
    """Soft noise from 0 to 1. around: repeats from the left to the right edge."""
    random, total, level, result = np.random.default_rng(seed), 0, 1.0, np.zeros(shape)
    for octave in range(4):
        cells = scale * 2 ** octave
        grid = random.random((cells + 2, cells + 2))
        if around:
            grid[:, cells] = grid[:, 0]
        v = np.linspace(0, cells - 1e-6, shape[0], endpoint=False)
        u = np.linspace(0, cells, shape[1], endpoint=False)
        i, j = v.astype(int)[:, None], u.astype(int)[None, :]
        a, b = smooth(0, 1, v % 1)[:, None], smooth(0, 1, u % 1)[None, :]
        result += level * ((grid[i, j] * (1 - b) + grid[i, j + 1] * b) * (1 - a)
                           + (grid[i + 1, j] * (1 - b) + grid[i + 1, j + 1] * b) * a)
        total, level = total + level, level / 2
    return result / total


def polar(cloud, r, angle):
    """Wraps noise around the middle: its left and right edge meet."""
    height, width = cloud.shape
    return cloud[(np.clip(r, 0, 0.999) * height).astype(int), ((angle / (2 * np.pi)) % 1 * width).astype(int) % width]


def ridge(distance, core, glow):
    """Light around a line: a hard core with a soft glow."""
    return np.clip(np.exp(-(distance / core) ** 2) + 0.45 * np.exp(-distance / glow), 0, 1)


SHAPES = {}
X, Y = field(128)
R, ANGLE = np.hypot(X, Y), np.arctan2(Y, X)
EDGE = 1 - smooth(0.9, 1.0, R)


# --- Surfaces: grids of points in blocks. u runs along the first axis and v along the second. --------------------------
def lathe(profile, segments, start=0.0, end=2 * np.pi):
    """Turns points (x, radius) around +X."""
    turn = np.linspace(start, end, segments + 1)
    x, r = np.array(profile, float).T
    return np.stack([np.repeat(x[:, None], len(turn), 1), np.outer(r, np.cos(turn)), np.outer(r, np.sin(turn))], -1)


def ribbon(path, across):
    """A band along a path. across: from the middle to its edge, one for all or one for each point."""
    path = np.array(path, float)
    across = np.broadcast_to(np.array(across, float), path.shape)
    return np.stack([path - across, path + across], 1)


def ball(radius, rows=8, segments=16):
    tilt = np.linspace(0, np.pi, rows + 1)
    return lathe(np.stack([-np.cos(tilt) * radius, np.sin(tilt) * radius], -1), segments)


def facets(points):
    """Every cell of the grid as middle, sides, size and place on the texture."""
    rows, columns = points.shape[0] - 1, points.shape[1] - 1
    for i in range(rows):
        for j in range(columns):
            a, b, c, d = points[i, j], points[i + 1, j], points[i + 1, j + 1], points[i, j + 1]
            u, v = (b + c - a - d) / 2, (c + d - a - b) / 2
            width = np.linalg.norm(u)
            if width < 1e-4 or np.linalg.norm(v) < 1e-4:
                continue
            u = u / width
            v = v - u * v.dot(u)
            height = np.linalg.norm(v)
            yield (a + b + c + d) / 4, u, v / height, width, height, (i / rows, j / columns, (i + 1) / rows, (j + 1) / columns)


def euler(u, v):
    """Angles of the turn Z * Y * X that lays +X on u and +Y on v."""
    n = np.cross(u, v)
    y = np.arcsin(np.clip(-u[2], -1, 1))
    if abs(u[2]) > 0.99999:
        return 0.0, np.degrees(y), np.degrees(np.arctan2(-v[0], v[1]))
    return np.degrees(np.arctan2(v[2], n[2])), np.degrees(y), np.degrees(np.arctan2(u[1], u[0]))


def elements(surfaces):
    """surfaces: (points, texture number). Textures lie with u to the right and v upwards."""
    result = []
    for points, texture in surfaces:
        for middle, u, v, width, height, (u0, v0, u1, v1) in facets(points):
            middle = middle * 16 + 8
            # A little too large, because the facets of a round surface leave wedges open.
            half = np.array([width, height * 1.03, 0]) * 8
            turn = euler(u, v)
            uv = [u0 * 16, 16 - v1 * 16, u1 * 16, 16 - v0 * 16]
            element = {"from": [round(float(c), 4) for c in middle - half], "to": [round(float(c), 4) for c in middle + half],
                       "shade": False, "light_emission": 15, "faces": {
                           "south": {"uv": [round(c, 3) for c in uv], "texture": f"#t{texture}", "tintindex": 0},
                           "north": {"uv": [round(uv[i], 3) for i in (2, 1, 0, 3)], "texture": f"#t{texture}", "tintindex": 0}}}
            if any(abs(c) > 1e-3 for c in turn):
                element["rotation"] = {"origin": [round(float(c), 4) for c in middle],
                                       **{axis: round(float(c), 3) for axis, c in zip("xyz", turn)}}
            assert min(element["from"] + element["to"]) >= -16 and max(element["from"] + element["to"]) <= 32
            result.append(element)
    return result


HEAD = {}


def define(name, surfaces, *lights, only=None, head=False):
    """
    lights: what is painted on texture 0, 1, ... as brightness, or as brightness with its own colours.
    only: the disciplines that use the shape, all of them if there are none named.
    head: whether it is worn. Then a block is ten pixels of the skin and its middle is the middle of the head.
    """
    if head:
        HEAD[name] = {"head": {"rotation": [0, 90, 0]}}
    SHAPES[name] = (elements(surfaces), lights, only or tuple(RAMPS))


def sheet(width, height, corner=(0, 0, 0), u=(1, 0, 0), v=(0, 1, 0)):
    """One flat facet around a point."""
    u, v, corner = np.array(u, float) * width / 2, np.array(v, float) * height / 2, np.array(corner, float)
    return np.array([[corner - u - v, corner - u + v], [corner + u - v, corner + u + v]])


def star_planes(width, height, turns=(0, 60, 120)):
    """Planes that cross along +X, so that a ray has a body from every side."""
    return [(sheet(width, height, v=(0, np.cos(np.radians(t)), np.sin(np.radians(t)))), 0) for t in turns]


# --- Rays: they can be stretched to any length. ------------------------------------------------------------------------
_, across = field(8, 128)
define("beam", star_planes(1, 1, (0, 45, 90, 135)), ridge(np.abs(across), 0.16, 0.2) * (1 - smooth(0.8, 1, np.abs(across))))
define("beam_glow", star_planes(1, 1), 0.42 * np.exp(-(across / 0.45) ** 2) * (1 - smooth(0.8, 1, np.abs(across))))


def helix(turns, radius, width, strands, steps, taper=False):
    result = []
    for strand in range(strands):
        share = np.linspace(0, 1, steps + 1)
        turn = share * turns * 2 * np.pi + strand * 2 * np.pi / strands
        wide = radius * (np.sin(share * np.pi) ** 0.5 if taper else np.ones_like(share))
        path = np.stack([share - 0.5, np.cos(turn) * wide, np.sin(turn) * wide], -1)
        result.append((ribbon(path, [width / 2, 0, 0]), 0))
    return result


_, across = field(16, 32)
define("beam_twist", helix(3, 0.5, 0.05, 3, 42), 0.9 * ridge(np.abs(across), 0.3, 0.3) * (1 - smooth(0.7, 1, np.abs(across))))

along, across = field(256, 64)
head = smooth(-1, 0.75, along) * (1 - smooth(0.82, 0.99, along))
body = np.abs(across) / (0.05 + 0.5 * head)
define("bolt", star_planes(1, 0.25, (0, 45, 90, 135)), np.clip(np.exp(-(body / 0.42) ** 2) + 0.4 * np.exp(-body / 0.5), 0, 1)
       * head * (1 - smooth(0.8, 1, np.abs(across))))
slim = 0.5 * (1 - np.abs(along)) ** 0.8 + 1e-3
define("shard", star_planes(1, 0.25, (0, 90)), np.exp(-(across / slim) ** 2) * (1 - smooth(0.5, 1, np.abs(along)))
       * (1 - smooth(0.8, 1, np.abs(across))))

# --- Shockwaves: a hoop around +X with a body of crossing bands. Later frames are thinner and torn. ----------------------
torn = clouds((64, 512), 6, 11, True)
width = np.linspace(-1, 1, 64)[:, None]


def hoop(radius, thick, segments=30):
    result = []
    for tilt in (0, 60, 120):
        x, r = np.cos(np.radians(tilt)) * thick / 2, np.sin(np.radians(tilt)) * thick / 2
        result.append((lathe([(-x, radius - r), (x, radius + r)], segments), 0))
    return result


for frame in range(4):
    age = frame / 3
    # u runs across the band and v around the hoop, so the picture is painted sideways.
    band = ridge(np.abs(width + (torn - 0.5) * 0.7 * age), 0.2 - 0.09 * age, 0.24 - 0.1 * age) * (1 - smooth(0.75, 1, np.abs(width)))
    band = band * smooth(0.62 * age - 0.05, 0.62 * age + 0.16, torn)
    define(f"ring_{frame}", hoop(0.42, 0.16), band.T)

# The weights of a lifted axe: the same hoop, hotter with every step.
locks = (ridge(np.abs(width), 0.34, 0.3) * (1 - smooth(0.8, 1, np.abs(width)))).T * np.ones((512, 1))
for step, heat in enumerate((["#2A1602", "#8A4E08", "#F0A020", "#FFE08A"], ["#2A0A02", "#B03404", "#FF5A0A", "#FFB070"],
                             ["#8A7A70", "#E0D4C8", "#FFF8EC", "#FFFFFF"])):
    define(f"lock_{step}", hoop(0.42, 0.2), lambda theme, heat=heat: colour(locks, heat), only=("vanguard",))

# --- A cone of pressure that opens along +X. ---------------------------------------------------------------------------
streaks = clouds((256, 128), 9, 51).mean(1, keepdims=True) * 0.4 + 0.6 * clouds((256, 128), 12, 52)
u = np.linspace(0, 1, 128)[None, :]
gust = smooth(0.32, 0.7, streaks) * smooth(0, 0.25, u) * (1 - smooth(0.6, 1, u)) + 0.8 * ridge(np.abs(u - 0.82), 0.05, 0.06)
define("cone", [(lathe([(-0.5, 0.05), (-0.2, 0.17), (0.15, 0.33), (0.5, 0.5)], 26), 0),
                (lathe([(-0.45, 0.02), (0, 0.13), (0.38, 0.28)], 18), 0)], np.clip(gust, 0, 1) * (1 - smooth(0.92, 1, u)))

# --- Aim marks ---------------------------------------------------------------------------------------------------------
face = [(sheet(1, 1, u=(0, 0, -1)), 0)]
quarter = np.abs((np.degrees(ANGLE) % 90) - 45)
brackets = (1 - smooth(20, 24, quarter)) * ridge(np.abs(R - 0.86), 0.035, 0.035)
define("reticle", face, brackets * EDGE)
ticks = ridge(np.minimum(np.abs(X), np.abs(Y)), 0.022, 0.02) * smooth(0.36, 0.4, R) * (1 - smooth(0.68, 0.74, R))
define("reticle_full", face, np.clip(brackets * 1.2 + ticks + 0.9 * ridge(R, 0.05, 0.05), 0, 1) * EDGE)

# --- Light that faces the viewer: the only flat pictures, for the glare in the middle of a burst. ------------------------
rays = polar(clouds((64, 512), 14, 21, True), R * 0.05, ANGLE)
front = [(sheet(1, 1), 0)]
define("flare", front, np.clip(np.exp(-(R / 0.2) ** 2) + np.exp(-R / (0.06 + 0.42 * rays ** 2.2)), 0, 1) * EDGE)
star = np.exp(-np.abs(X) / 0.32 - np.abs(Y) / 0.022) + np.exp(-np.abs(Y) / 0.32 - np.abs(X) / 0.022)
define("star", front, np.clip(star + np.exp(-(R / 0.13) ** 2), 0, 1) * EDGE)
define("halo", front, 0.75 * np.exp(-(R / 0.42) ** 2) * EDGE)

# --- Bodies --------------------------------------------------------------------------------------------------------------
veins = 1 - np.abs(clouds((128, 256), 5, 31, True).T * 2 - 1) * 2.4
pole = np.linspace(0, 1, 128)[None, :]
veins = veins * smooth(0.04, 0.24, pole) * (1 - smooth(0.76, 0.96, pole))
define("orb", [(ball(0.5, 10, 20), 0), (ball(0.17, 6, 12), 1)], np.clip(0.16 + smooth(0.45, 1, veins), 0, 1), np.full((8, 8), 0.97))
define("shell", [(ball(0.5, 10, 20), 0)], np.clip(0.05 + 0.75 * smooth(0.6, 1, veins), 0, 1))

VOID = ["#05040C", "#05040C", "#0A0718", "#120C28"]
round_ = np.linspace(0, 2 * np.pi, 49)
flow = clouds((128, 512), 6, 41, True)
gas = smooth(0.34, 0.7, np.roll(flow, 0, 1)) * (1 - smooth(0.35, 1, np.linspace(0, 1, 128)[:, None])) * 1.15
gas = np.clip(gas + ridge(np.linspace(0, 1, 128)[:, None], 0.09, 0.08), 0, 1)
twisted = np.stack([np.roll(gas[i], int(i * 1.6)) for i in range(128)])


def bowl(inner, outer, lift, segments=32):
    """A disc around +Y whose rim is lifted a little, so that it has depth from the side."""
    turn = np.linspace(0, 2 * np.pi, segments + 1)
    return np.stack([np.stack([np.cos(turn) * r, np.full_like(turn, lift * (r - inner) ** 2), np.sin(turn) * r], -1)
                     for r in np.linspace(inner, outer, 4)])


define("void", [(ball(0.5, 10, 20), 0)], (np.full((8, 8), 1.0), VOID, True))
define("disc", [(bowl(0.2, 0.5, 0.35), 0), (bowl(0.2, 0.46, -0.35), 0)], twisted.T)

# --- Sharpshooter: the hook is a solid thing. ----------------------------------------------------------------------------
METAL = ["#20262E", "#5C6876", "#AEBBC7", "#EEF6FB"]
_, sheen = field(8, 64)
steel = 0.45 + 0.4 * np.exp(-((sheen - 0.3) / 0.22) ** 2) - 0.25 * np.abs(sheen)
claw = [(lathe([(-0.5, 0.03), (-0.42, 0.09), (-0.05, 0.09), (0.02, 0.13), (0.1, 0.06), (0.14, 0.0001)], 10), 0),
        (lathe([(-0.32, 0.105), (-0.24, 0.105)], 10), 1), (lathe([(0.06, 0.1), (0.1, 0.075)], 10), 1)]
for k in range(4):
    turn = np.radians(90 * k + 45)
    out, side = np.array([0, np.cos(turn), np.sin(turn)]), np.array([0, -np.sin(turn), np.cos(turn)])
    bend = [(0.0, 0.08), (0.04, 0.2), (0.15, 0.29), (0.3, 0.3), (0.42, 0.22), (0.5, 0.1)]
    path = np.array([[x, 0, 0] + out * r for x, r in bend])
    thin = np.array([0.055, 0.055, 0.05, 0.042, 0.028, 0.006])[:, None]
    claw.append((ribbon(path, side * thin), 0))
    claw.append((ribbon(path + out * 0.012, side * thin * 0.35), 1))
    claw.append((ribbon(path - out * 0.03, side * thin), 0))
    for edge in (-1, 1):
        claw.append((np.stack([path + side * thin * edge, path + side * thin * edge - out * 0.03], 1), 0))
define("claw", claw, (steel, METAL, True), np.full((8, 8), 0.8), only=("sharpshooter",))


# --- Bladeweaver: burning steel, portals and the demon. ------------------------------------------------------------------
def tube(path, radii, sides=8):
    """A round body along a path."""
    path, radii = np.array(path, float), np.array(radii, float)
    along = np.gradient(path, axis=0)
    along /= np.linalg.norm(along, axis=1)[:, None]
    side = np.cross(along, [0, 0, 1.0])
    side /= np.linalg.norm(side, axis=1)[:, None]
    up = np.cross(along, side)
    turn = np.linspace(0, 2 * np.pi, sides + 1)[None, :, None]
    return path[:, None] + radii[:, None, None] * (np.cos(turn) * side[:, None] + np.sin(turn) * up[:, None])


def mirrored(points, axis):
    points = points.copy()
    points[..., axis] *= -1
    return points


# The blade is a flat diamond with a fuller. Texture 1 is the burning edge and core.
outline = [(-0.2, 0.062), (-0.1, 0.055), (0.1, 0.05), (0.3, 0.052), (0.4, 0.045), (0.5, 0.002)]
rim = np.array([[x, h, 0] for x, h in outline])
ridge_ = np.array([[x, 0, 0.016 if x < 0.45 else 0.001] for x, _ in outline])
blade = []
for up in (1, -1):
    for front in (1, -1):
        edge, middle = rim * [1, up, 1], ridge_ * [1, 1, front]
        blade.append((np.stack([middle, middle * 0.25 + edge * 0.75], 1), 0))
        blade.append((np.stack([middle * 0.25 + edge * 0.75, edge], 1), 1))
core = ridge_[:5] + [0, 0, 0.002]
blade += [(ribbon(core, [0, 0.006, 0]), 1), (ribbon(mirrored(core, 2), [0, 0.006, 0]), 1)]
blade += [(tube([(-0.5, 0, 0), (-0.47, 0, 0), (-0.45, 0, 0), (-0.44, 0, 0)], [0.004, 0.028, 0.028, 0.012]), 0),
          (tube([(-0.44, 0, 0), (-0.33, 0, 0), (-0.21, 0, 0)], [0.013, 0.016, 0.014]), 2)]
guard = tube([(-0.17, 0.15, 0), (-0.195, 0.1, 0), (-0.205, 0.0, 0), (-0.195, -0.1, 0), (-0.17, -0.15, 0)],
             [0.004, 0.02, 0.03, 0.02, 0.004])
blade.append((guard, 0))
EMBER = ["#17100F", "#4A2A22", "#A8694A", "#F2D3B0"]
grip = 0.25 + 0.2 * (np.sin(field(64, 64)[0] * 40) > 0)
define("greatsword", blade, (steel, EMBER, True), np.full((8, 8), 0.82), (grip, EMBER, True), only=("bladeweaver", "bladeweaver_demon"))

# A cut that flies along +X: a bent lens, so that it has a body from above and from the front.
arc = np.linspace(-1.25, 1.25, 23)
thick = np.cos(arc / 1.25 * np.pi / 2) ** 0.7
outer = np.stack([np.cos(arc) * 0.5 - 0.1, np.zeros_like(arc), np.sin(arc) * 0.5], -1)
inner = outer - np.stack([np.cos(arc) * 0.3 * thick, np.zeros_like(arc), np.sin(arc) * 0.12 * thick], -1)
belly = (outer * 0.6 + inner * 0.4) + np.stack([np.zeros_like(arc), 0.05 * thick, np.zeros_like(arc)], -1)
u, v = np.meshgrid(np.linspace(0, 1, 128), np.linspace(1, 0, 64))
fibre = clouds((64, 512), 10, 61)[:, :128]
edge_light = np.clip(v ** 3.2 * 1.25 + 0.5 * v * smooth(0.35, 0.75, fibre), 0, 1) * smooth(0, 0.12, u) * (1 - smooth(0.88, 1, u))
skin = [(np.stack([inner, belly, outer], 1), 0), (np.stack([inner, belly * [1, -1, 1], outer], 1), 0)]
define("crescent", skin + [(ribbon(outer, [0, 0.03, 0]), 1)], edge_light,
       (ridge(np.abs(v * 2 - 1), 0.1, 0.35) * np.sin(u * np.pi) ** 0.5))


def sweep_band(inner, outer, lift, share, segments=34):
    turn = np.linspace(0, share * 2 * np.pi, segments + 1)
    rows = []
    for k in np.linspace(0, 1, 4):
        r = inner + (outer - inner) * k
        rows.append(np.stack([np.cos(turn) * r, lift * np.sin(k * np.pi) + 0 * turn, np.sin(turn) * r], -1))
    return np.stack(rows)


# The trail of a turning blade around +Y. It is brightest where the blade is.
trail = np.clip(u ** 2.6 * 1.5 + 0.4 * ridge(np.abs(v - 0.92), 0.03, 0.05) * u, 0, 1)
trail = trail * smooth(0, 0.3, v) * (1 - smooth(0.93, 1, v)) * (0.55 + 0.6 * smooth(0.3, 0.7, fibre)) * (1 - smooth(0.985, 1, u))
define("sweep", [(sweep_band(0.16, 0.5, 0.035, 0.85), 0), (sweep_band(0.16, 0.5, -0.035, 0.85), 0),
                 (lathe([(-0.02, 0.485), (0.02, 0.485)], 34, 0, 0.85 * 2 * np.pi)[..., [1, 0, 2]], 1)],
       np.clip(trail, 0, 1).T[::-1, ::-1], (np.clip(u ** 2, 0, 1) * ridge(np.abs(v * 2 - 1), 0.2, 0.4)).T[::-1, ::-1])

# For the last and widest turn: its edge glows white.
hot_edge = np.clip(trail + 0.9 * ridge(np.abs(v - 0.9), 0.05, 0.08) * smooth(0.15, 0.9, u) * (1 - smooth(0.985, 1, u)), 0, 1)
define("sweep_hot", [(sweep_band(0.16, 0.5, 0.0, 0.85), 0)], hot_edge.T[::-1, ::-1], only=("bladeweaver", "bladeweaver_demon"))

# A gate across +X: a burning rim and a funnel that sinks away behind it on both sides.
spin = np.stack([np.roll(clouds((128, 512), 7, 71, True)[i], int(i * 2.6)) for i in range(128)])
depth = np.linspace(0, 1, 128)[:, None]
funnel = np.clip(smooth(0.35, 0.75, spin) * (0.25 + 0.75 * depth) + 0.9 * ridge(np.abs(depth - 0.97), 0.02, 0.06), 0, 1)
funnel = np.maximum(funnel, 0.35 * (1 - depth) ** 2)
gate = [(lathe([(side * 0.12, 0.02), (side * 0.07, 0.16), (side * 0.03, 0.3), (0, 0.44)], 28), 0) for side in (-1, 1)]
define("portal", gate + hoop(0.45, 0.09, 28)[:0] + [(p, 1) for p, _ in hoop(0.45, 0.09, 28)], funnel.T,
       (ridge(np.abs(np.linspace(-1, 1, 64)), 0.22, 0.4) * np.ones((64, 1))))

# Five links of a chain, each turned a quarter against the last.
links = []
oval = np.linspace(0, 2 * np.pi, 11)
for k in range(5):
    x0 = -0.4 + 0.2 * k
    flat = np.stack([np.cos(oval) * 0.125 + x0, np.sin(oval) * 0.055, 0 * oval], -1)
    if k % 2:
        flat = flat[:, [0, 2, 1]]
    normal = [0, 1, 0] if k % 2 else [0, 0, 1]
    links.append((ribbon(flat, np.array(normal) * 0.018), 0))
    widen = (flat - [x0, 0, 0]) * [0.16, 0.36, 0.36]
    links.append((ribbon(flat, widen), 1))
define("chain", links, (steel, EMBER, True), np.full((8, 8), 0.62), only=("bladeweaver", "bladeweaver_demon", "inquisitor", "hierophant"))

# The head of the demon: horns, brow and eyes. It looks along +X.
horn = tube([(0.02, 0.05, 0.15), (-0.02, 0.17, 0.27), (0.0, 0.32, 0.36), (0.09, 0.44, 0.36), (0.21, 0.5, 0.28)],
            [0.075, 0.062, 0.046, 0.026, 0.003], 9)
bands = 0.3 + 0.25 * (np.sin(np.linspace(0, 26, 128)) * 0.5 + 0.5)[None, :] + 0.25 * (np.linspace(0, 1, 128) ** 2)[None, :]
bands = np.repeat(bands, 16, 0)
brow = np.stack([np.array([[0.2, 0.0, 0.02], [0.17, 0.06, 0.13], [0.05, 0.08, 0.22]]),
                 np.array([[0.17, 0.1, 0.0], [0.12, 0.13, 0.12], [0.02, 0.14, 0.2]])], 1)
eye = np.stack([np.array([[0.205, -0.03, 0.045], [0.185, 0.0, 0.1], [0.15, 0.035, 0.15]]),
                np.array([[0.205, -0.035, 0.05], [0.185, -0.045, 0.1], [0.15, 0.025, 0.15]])], 1)
demon = []
for part, light in ((horn, 0), (brow, 0), (eye, 1)):
    demon += [(part, light), (mirrored(part, 2), light)]
define("demon", demon, (bands, EMBER, True), np.full((8, 8), 0.9), only=("bladeweaver",))


# --- Weapons of the other disciplines. Steel is neutral and only the edge has the colour of the discipline. --------------
GOLD = ["#3A2508", "#9C6A1C", "#E8BC58", "#FFF3C8"]
DARK = ["#0C0B12", "#2C2938", "#6B6780", "#C9C4DC"]


def flat_blade(shape, thick, sheer=0.7):
    """A diamond shaped blade around X. shape: (x, middle of the blade in y, half its height)"""
    x, y, h = np.array(shape, float).T
    keep = np.minimum(1, h / h.max() * 2)
    result = []
    for up in (1, -1):
        edge = np.stack([x, y + h * up, 0 * x], -1)
        for front in (1, -1):
            spine = np.stack([x, y, thick * keep * front], -1)
            seam = spine * (1 - sheer) + edge * sheer
            result += [(np.stack([spine, seam], 1), 0), (np.stack([seam, edge], 1), 1)]
    return result


define("dagger", flat_blade([(-0.12, 0, 0.07), (0.05, 0.01, 0.085), (0.22, 0.03, 0.08), (0.38, 0.065, 0.05), (0.5, 0.1, 0.002)], 0.025)
       + [(tube([(-0.14, 0.13, 0), (-0.13, 0.05, 0), (-0.13, -0.05, 0), (-0.16, -0.12, 0)], [0.008, 0.026, 0.026, 0.008]), 0),
          (tube([(-0.46, -0.02, 0), (-0.3, 0, 0), (-0.13, 0, 0)], [0.024, 0.03, 0.026]), 2),
          (tube([(-0.5, -0.03, 0), (-0.47, -0.02, 0), (-0.44, -0.02, 0)], [0.004, 0.036, 0.012]), 0)],
       (steel, DARK, True), np.full((8, 8), 0.8), (grip, DARK, True), only=("shadow", "cutthroat"))

define("spear", flat_blade([(0.2, 0, 0.012), (0.26, 0, 0.055), (0.34, 0, 0.048), (0.5, 0, 0.001)], 0.014)
       + flat_blade([(0.16, 0.0, 0.02), (0.2, 0.0, 0.1), (0.215, 0.0, 0.1), (0.235, 0, 0.02)], 0.01)
       + [(tube([(-0.47, 0, 0), (-0.2, 0, 0), (0.22, 0, 0)], [0.011, 0.012, 0.012]), 2),
          (tube([(-0.5, 0, 0), (-0.48, 0, 0), (-0.44, 0, 0)], [0.002, 0.02, 0.01]), 0),
          (tube([(0.1, 0, 0), (0.13, 0, 0), (0.18, 0, 0)], [0.013, 0.021, 0.015]), 0)],
       (steel, GOLD, True), np.full((8, 8), 0.85), (grip, GOLD, True), only=("inquisitor", "hierophant", "guardian"))


def axe_plate(side):
    """Thick at the shaft and thin at the edge. The outline is painted on it."""
    x, y = np.meshgrid(np.linspace(-0.02, 0.62, 2), np.linspace(-0.2, 0.42, 9), indexing="ij")
    return np.stack([x, y, side * (0.004 + 0.034 * np.clip(1 - np.abs(y) / 0.36, 0, 1))], -1)


ax, ay = np.meshgrid(np.linspace(-0.02, 0.62, 256), np.linspace(0.42, -0.2, 256))
ax = ax - 0.3
reach = np.clip(ay / 0.36, 0, 1)
low_side, high_side = -0.07 - 0.17 * reach ** 1.7, 0.07 + 0.17 * reach ** 1.7
curve = 0.36 - 1.1 * ax ** 2
beard = np.minimum(np.minimum(ax - low_side, high_side - ax), curve - ay)
spike = np.minimum(0.055 * (1 + ay / 0.17) - np.abs(ax), ay + 0.17)
head_ = np.where(ay > 0, beard, spike)
filled = smooth(0, 0.006, head_)
rim_ = np.where(ay > 0.05, 1 - smooth(0.012, 0.03, curve - ay), 0)
sheen_ = 0.35 + 0.35 * np.exp(-((ay - 0.12) / 0.09) ** 2) + 0.2 * ridge(np.abs(head_ - 0.018), 0.003, 0.006)


define("axe", [(axe_plate(side), light) for side in (1, -1) for light in (0, 1)]
       + [(tube([(-0.5, 0, 0), (-0.1, 0, 0), (0.42, 0, 0)], [0.016, 0.018, 0.018]), 2),
          (tube([(0.4, 0, 0), (0.44, 0, 0), (0.5, 0, 0)], [0.018, 0.024, 0.001]), 3)],
       (sheen_, METAL, filled), 0.95 * rim_ * filled, (grip, EMBER, True), (steel, METAL, True), only=("vanguard",))

# --- Guard: shields, domes and light from above. --------------------------------------------------------------------------
def plate(size, front):
    """A square that bends around +X. The outline of the shield is painted on it."""
    z, y = np.meshgrid(np.linspace(-0.5, 0.5, 11) * size, np.linspace(-0.5, 0.5, 5) * size, indexing="ij")
    return np.stack([front - 0.9 * z ** 2 - 0.12 * y ** 2, y, z], -1)


px, py = np.meshgrid(np.linspace(-1, 1, 128), np.linspace(1, -1, 128))
# A diamond above two chevrons.
crest = ridge(np.abs(np.abs(px) * 1.35 + np.abs(py - 0.32) - 0.27), 0.03, 0.05)
for drop in (0.12, 0.36):
    crest = np.maximum(crest, ridge(np.abs(py + drop + 0.24 - np.abs(px) * 0.75), 0.03, 0.05) * (1 - smooth(0.36, 0.44, np.abs(px))))
# A straight top with a small dip and sides that run together at the bottom.
half = np.where(py > 0.1, 0.72, 0.72 * np.sqrt(np.clip(1 - ((0.1 - py) / 1.04) ** 2, 0, 1)))
inside = np.minimum(half - np.abs(px), 0.86 - 0.1 * np.abs(px) - py)
body = smooth(0, 0.03, inside)
border = ridge(np.abs(inside - 0.06), 0.03, 0.05)
veil = 0.24 + 0.2 * smooth(0.4, 0.8, clouds((128, 128), 4, 81))
define("shield", [(plate(1, 0.1), 0), (plate(0.92, 0.03), 1)], np.clip(veil + crest + border, 0, 1) * body, np.clip(veil * 0.8, 0, 1) * body,
       only=("guardian", "hierophant", "vanguard"))


def half_ball(radius, rows=6, segments=20):
    """Opens downwards."""
    tilt = np.linspace(0.02, np.pi / 2, rows + 1)
    return lathe(np.stack([np.cos(tilt) * radius, np.sin(tilt) * radius], -1), segments)[..., [1, 0, 2]]


cells = clouds((128, 256), 8, 82, True)
lattice = np.maximum(ridge(np.abs((np.linspace(0, 6, 128)[:, None] + np.linspace(0, 12, 256)[None, :]) % 1 - 0.5), 0.02, 0.05),
                     ridge(np.abs((np.linspace(0, 6, 128)[:, None] - np.linspace(0, 12, 256)[None, :]) % 1 - 0.5), 0.02, 0.05))
low = np.linspace(0, 1, 128)[:, None]
define("dome", [(half_ball(0.5), 0)], np.clip(0.07 + lattice * (0.15 + 0.5 * low ** 2) + 0.9 * smooth(0.93, 1, low) + 0.12 * cells, 0, 1).T[::-1],
       only=("guardian", "inquisitor", "hierophant", "vanguard"))

# A shaft of light along +X that goes out towards its end.
shaft = clouds((256, 128), 10, 83).mean(1, keepdims=True)
fall = np.linspace(1, 0, 128)[None, :]
define("pillar", [(lathe([(-0.5, 0.5), (-0.2, 0.47), (0.15, 0.43), (0.5, 0.38)], 20), 0),
                  (lathe([(-0.5, 0.24), (0, 0.22), (0.4, 0.18)], 12), 1)],
       np.clip((0.04 + 0.4 * smooth(0.4, 0.75, shaft)) * fall ** 1.5, 0, 1), np.repeat(0.42 * fall ** 1.8, 64, 0),
       only=("guardian", "inquisitor", "hierophant"))

# A tongue of fire along +X.
def flame(radius, bend, segments=10):
    result = lathe([(-0.5, radius * 0.45), (-0.32, radius), (-0.08, radius * 0.86), (0.16, radius * 0.52), (0.36, radius * 0.22), (0.5, 0.001)], segments)
    lean = (result[..., :1] + 0.5) ** 2
    return result + lean * np.array([0, np.sin(bend), np.cos(bend)]) * 0.12


lick = clouds((128, 256), 6, 84, True).T
rise = np.linspace(0, 1, 128)[None, :]
define("flame", [(flame(0.22, 0.4), 0), (flame(0.09, 2.4), 1)],
       np.clip((0.2 + 0.8 * smooth(0.35, 0.75, lick)) * smooth(0, 0.18, rise) * (1.05 - rise) ** 0.7, 0, 1),
       np.repeat(0.95 * smooth(0, 0.2, rise) * (1 - smooth(0.6, 1, rise)), 32, 0), only=("inquisitor", "hierophant", "bladeweaver", "bladeweaver_demon"))

# One wing for the left shoulder: feathers that fan out and bend back. It opens to +Z and hangs behind at -X.
feathers = []
for row, (count, long, tone) in enumerate(((9, 1.0, 0), (7, 0.62, 1))):
    for k in range(count):
        share = k / (count - 1)
        root = np.array([-0.04 - 0.02 * row, 0.12 + 0.24 * np.sin(share * 2.2), 0.04 + 0.4 * share])
        aim = np.radians(-88 + 112 * share ** 1.15)
        length_ = long * (0.42 + 0.2 * np.sin(share * np.pi * 0.8))
        way = np.array([-0.16, np.sin(aim), np.cos(aim)])
        side_ = np.array([0, -np.cos(aim), np.sin(aim)])
        steps = np.linspace(0, 1, 6)[:, None]
        path = root + way * steps * length_ - np.array([0.12, 0, 0]) * steps ** 2 * long
        wide = (0.066 * np.sin(np.clip(steps * 0.86 + 0.16, 0, 1) * np.pi) ** 0.6 + 0.002)
        feathers.append((ribbon(path, side_ * wide), tone))
bone = tube([(0, 0, 0), (-0.03, 0.2, 0.08), (-0.04, 0.36, 0.24), (-0.05, 0.33, 0.45)], [0.02, 0.026, 0.02, 0.004])
quill = np.linspace(0, 1, 128)[None, :]
vane = np.linspace(-1, 1, 64)[:, None]
feather = np.clip(0.42 + 0.45 * quill ** 1.6 + 0.5 * ridge(np.abs(vane), 0.05, 0.08) + 0.12 * np.sin(quill * 90 + np.abs(vane) * 9), 0, 1)
feather = feather * (1 - smooth(0.88, 1, np.abs(vane)))
wing = feathers + [(bone, 2)]
define("wing_left", wing, feather, feather * 0.85, np.full((8, 8), 0.95), only=("hierophant", "inquisitor"))
define("wing_right", [(mirrored(part, 2), light) for part, light in wing], feather, feather * 0.85, np.full((8, 8), 0.95),
       only=("hierophant", "inquisitor"))

# --- Broken ground ------------------------------------------------------------------------------------------------------
STONE = ["#1E1A18", "#4B443F", "#857B72", "#C9BFB2"]
grain = 0.25 + 0.6 * clouds((128, 128), 5, 91)
chips = np.random.default_rng(9)
for index in range(3):
    rough = ball(0.5, 5, 8)
    rough[1:-1, :-1] *= chips.uniform(0.62, 1.05, (4, 8, 1))
    rough[:, -1] = rough[:, 0]
    cracks = smooth(0.86, 0.97, 1 - np.abs(clouds((128, 128), 4, 95 + index) * 2 - 1))
    define(f"rock_{index}", [(rough * [1, 0.7, 0.8], 0), (rough * [1.012, 0.712, 0.812], 1)], (grain, STONE, True), cracks * 0.8,
           only=("vanguard", "guardian"))

# Three cuts next to each other, as if from claws.
define("rake", [(skin_[0] * [1, 1, 0.9] + [0, offset, -0.0], skin_[1]) for offset in (-0.2, 0, 0.2) for skin_ in skin], edge_light,
       only=("cutthroat", "shadow"))


# --- Flat pictures: a skill that needs no body is one plane with a good painting on it. ----------------------------------
# What a dash leaves behind: wide and hot at its head, nothing at its tail. Stretched between two places like a ray.
along, across = field(256, 64)
share = (along + 1) / 2
strands = np.repeat(clouds((64, 64), 9, 101), 4, 1)
half = 0.04 + 0.86 * share ** 1.3
inside = np.abs(across) / half
streak = np.clip(np.exp(-(inside / 0.2) ** 2) + 0.75 * np.exp(-(inside / 0.55) ** 2) * (0.35 + 0.9 * smooth(0.35, 0.7, strands)), 0, 1)
define("streak", star_planes(1, 1, (0, 90)), streak * smooth(0, 0.5, share) * (1 - smooth(0.93, 1, share)) * (1 - smooth(0.85, 1, inside)))

# The line of a dash in blood: as the streak of the others, but red to its core instead of white.
define("bloodline", star_planes(1, 1, (0, 90)), np.clip(0.52 * np.exp(-(inside / 0.34) ** 4) + 0.3 * np.exp(-(inside / 0.6) ** 2)
       * (0.5 + 0.8 * smooth(0.35, 0.7, strands)), 0, 1) * smooth(0, 0.3, share) * (1 - smooth(0.93, 1, share)) * (1 - smooth(0.85, 1, inside)),
       only=("cutthroat",))

# The cut of a blade: a level arc across +X with a hard outer edge. SkillModel.cut turns it.
x, y = field(256)
r, turn = np.hypot(x, y), np.arctan2(y, x)
wide = np.clip(np.cos(turn / 1.38 * np.pi / 2), 0, 1) * (np.abs(turn) < 1.38)
deep = (0.97 - r) / np.maximum(0.46 * wide ** 0.8, 1e-3)
inked = (deep > 0) & (deep < 1)
deep = np.clip(deep, 0, 1)
torn_ = clouds((512, 64), 12, 102)[(np.clip(r, 0, 0.999) * 511).astype(int), np.clip((turn + np.pi) / (2 * np.pi) * 63, 0, 63).astype(int)]
slash = np.where(inked, (1 - deep) ** 1.1 * (0.35 + 0.95 * smooth(0.3, 0.75, torn_)) + 1.1 * np.exp(-deep * 9), 0)
define("slash", [(sheet(1, 1, v=(0, 0, -1)), 0)], np.clip(slash, 0, 1) * smooth(0, 0.12, deep) * smooth(0, 0.25, wide),
       only=("bladeweaver", "bladeweaver_demon", "swordstorm", "vanguard", "cutthroat", "shadow", "hierophant", "inquisitor", "guardian"))

# Portals: a burning rim around a dark place that turns. They are upright planes across +X with an edge that can be seen from the side.
DEPTHS = {"bladeweaver": ["#080203", "#3A0F05", "#9A3208", "#F08A30"], "bladeweaver_demon": ["#020001", "#1E0307", "#5E0810", "#C8141C"]}


HOT = {"bladeweaver_demon": ["#B0060E", "#DC120C", "#FF3A18", "#FF6A30"]}


def over(top, below):
    """One picture on top of another."""
    a, b = np.asarray(top, float) / 255, np.asarray(below, float) / 255
    alpha = a[..., 3:] + b[..., 3:] * (1 - a[..., 3:])
    rgb = (a[..., :3] * a[..., 3:] + b[..., :3] * b[..., 3:] * (1 - a[..., 3:])) / np.maximum(alpha, 1e-4)
    return Image.fromarray((np.dstack([rgb, alpha]) * 255).round().astype(np.uint8), "RGBA")


def portal(width, height, phase=0.0, heat=0.0):
    """heat: how far it is from its own colours to a white glow."""
    x, y = field(width, height)
    r, turn = np.hypot(x, y) / 0.8, np.arctan2(y, x)
    lick = polar(clouds((128, 512), 15, 103, True), np.clip(r * 0.16, 0, 1), turn + phase * 0.35)
    ragged = r + (lick - 0.5) * 0.16
    swirl = polar(clouds((128, 512), 5, 104, True), np.clip(r * 0.5, 0, 1), turn + 2.6 * np.log(np.maximum(r, 0.06)) + phase)
    arms = 0.5 + 0.5 * np.sin(3 * (turn + 2.6 * np.log(np.maximum(r, 0.06)) + phase) + (swirl - 0.5) * 9)
    inner = (arms ** 2.5 * 0.75 + 0.35 * smooth(0.45, 0.7, swirl)) * smooth(0.08, 0.6, r)
    inner = np.clip(inner * (0.35 + 0.35 * r) + 0.45 * smooth(0.7, 1, r) ** 2, 0, 1)
    flames = np.clip(smooth(0.3, 0.7, lick) * 1.25 - (r - 0.97) / 0.22, 0, 1) * smooth(0.94, 1.02, r)
    core = ridge(np.abs(ragged - 0.97), 0.014, 0.008)
    rim = np.clip(0.9 * ridge(np.abs(ragged - 0.97), 0.026, 0.05) + 0.62 * flames, 0, 1) * (1 - smooth(1.12, 1.25, r))
    cover = 1 - smooth(0.96, 1.0, ragged)

    def paint(theme):
        back = colour(np.clip(inner + heat * 0.35 * smooth(0.2, 1, r), 0, 1), DEPTHS[theme])
        back.putalpha(Image.fromarray((cover * 245).astype(np.uint8)))
        picture_ = over(colour(np.clip(rim * (1 + heat) + heat * 0.5 * smooth(0.55, 1, r) * cover, 0, 1), RAMPS[theme], 0.7), back)
        # A dark theme has no white to glow in, so only a thin line gets hot.
        return over(colour(core, HOT[theme]), picture_) if heat and theme in HOT else picture_
    return paint


def rim_edge(high, wide, depth=0.05, segments=28):
    """A narrow band around a portal, so that it does not vanish when somebody stands beside it."""
    turn = np.linspace(0, 2 * np.pi, segments + 1)
    path = np.stack([0 * turn, np.sin(turn) * high * 0.39, np.cos(turn) * wide * 0.39], -1)
    return ribbon(path, [depth / 2, 0, 0])


glow = ridge(np.abs(np.linspace(-1, 1, 32)), 0.3, 0.3)[None, :] * np.ones((32, 1)) * 0.9
PORTALS = ("bladeweaver", "bladeweaver_demon")
# The narrow one is as large as a body and only lives for a moment, so three pictures are enough for it to turn.
for frame in range(3):
    define(f"rift_{frame}", [(sheet(0.5, 1, u=(0, 0, -1)), 0), (rim_edge(1, 0.5), 1)], portal(128, 256, frame * 0.45), glow, only=PORTALS)
define("gate", [(sheet(1, 1, u=(0, 0, -1)), 0), (rim_edge(1, 1), 1)], portal(256, 256), glow, only=PORTALS)
define("gate_hot", [(sheet(1, 1, u=(0, 0, -1)), 0), (rim_edge(1, 1), 1)], portal(256, 256, 0, 1), np.clip(glow * 1.3, 0, 1), only=PORTALS)

# Where the demon stepped: burnt ground that still glows. It lies flat and looks up.
x, y = field(64)
burnt = np.hypot(x / 0.9, y / 0.62) + (clouds((64, 64), 4, 106) - 0.5) * 0.7
seams = 1 - np.abs(clouds((64, 64), 5, 107) * 2 - 1) * 5
define("scorch", [(sheet(1, 1, v=(0, 0, -1)), 0)], lambda theme: over(
    colour(np.clip(seams, 0, 1) * (1 - smooth(0.35, 0.75, burnt)), RAMPS[theme], 0.7),
    Image.fromarray(np.dstack([np.full((64, 64, 3), (12, 5, 5), np.uint8), (200 * (1 - smooth(0.5, 0.85, burnt))).astype(np.uint8)]), "RGBA")),
       only=("bladeweaver_demon",))

# Five strokes of light in a half circle around +X, open to below.
x, y = field(256)
strokes = np.zeros((256, 256))
for angle in np.radians((-72, -36, 0, 36, 72)):
    out = np.array([np.sin(angle), np.cos(angle)])
    far, off = x * out[0] + y * out[1], np.abs(x * out[1] - y * out[0])
    slim = 0.06 * np.clip(np.sin(np.clip((far - 0.38) / 0.58, 0, 1) * np.pi), 1e-3, 1) ** 0.6
    strokes = np.maximum(strokes, np.clip(np.exp(-(off / slim / 0.5) ** 2) + 0.4 * np.exp(-off / slim), 0, 1) * (far > 0.38) * (far < 0.96))
define("fan", [(sheet(1, 1, u=(0, 0, -1)), 0)], strokes, only=("swordstorm",))

# A shield of light that breaks: two halves that fit together along a torn edge.
x, y = field(128)
half = np.where(y > 0.1, 0.72, 0.72 * np.sqrt(np.clip(1 - ((0.1 - y) / 1.04) ** 2, 0, 1)))
inside = np.minimum(half - np.abs(x), 0.86 - 0.1 * np.abs(x) - y)
tear = x - 0.16 * (np.abs(((y * 2.4) % 1) - 0.5) * 4 - 1) - 0.12 * y
guarded = np.clip(ridge(np.abs(inside - 0.07), 0.035, 0.05) + 0.16, 0, 1) * smooth(0, 0.03, inside)
for name, side in (("guard_left", -1), ("guard_right", 1)):
    part = smooth(0, 0.03, tear * side)
    define(name, [(sheet(1, 1, u=(0, 0, -1)), 0)], np.clip(guarded + 0.9 * ridge(np.abs(tear * side - 0.04), 0.03, 0.05) * smooth(0, 0.03, inside), 0, 1) * part,
           only=("vanguard",))


# --- Flat signs and planes of the assassins. -----------------------------------------------------------------------------
def stroke(x, y, start, end, width):
    """Light of a cut between two points: thick in its middle and pointed at both ends."""
    a, b = np.array(start, float), np.array(end, float)
    way = (b - a) / np.hypot(*(b - a))
    far = ((x - a[0]) * way[0] + (y - a[1]) * way[1]) / np.hypot(*(b - a))
    off = np.abs((x - a[0]) * way[1] - (y - a[1]) * way[0])
    slim = width * np.clip(np.sin(np.clip(far, 0, 1) * np.pi), 1e-3, 1) ** 0.7
    return np.clip(np.exp(-(off / slim / 0.62) ** 4) + 0.35 * np.exp(-off / slim), 0, 1) * (far > 0) * (far < 1)


def strongest(*lights):
    return np.maximum.reduce(lights)


def dark_body(cover, rim):
    """A dark shape whose edge glows."""
    def paint(theme):
        cover_ = Image.fromarray((np.clip(cover, 0, 1) * 225).astype(np.uint8))
        body = Image.new("RGB", cover_.size, "#07050D")
        body.putalpha(cover_)
        return over(colour(np.clip(rim, 0, 1), RAMPS[theme], 0.8), body)
    return paint


FLAT, UPRIGHT = [(sheet(1, 1), 0)], [(sheet(1, 1, u=(0, 0, -1)), 0)]
HUNTERS = ("cutthroat",)
x, y = field(128)
# A taut thread of blood with a knot where it is hooked in, so that several of them can be counted.
along, across = field(256, 64)
knot = 0.2 + 0.5 * np.exp(-((along - 0.93) / 0.035) ** 2)
define("thread", star_planes(1, 1, (0, 45, 90, 135)), 0.66 * ridge(np.abs(across), knot, 0.16) * (1 - smooth(0.8, 1, np.abs(across)))
       * (1 - smooth(0.97, 1, along)) * smooth(-1, -0.9, along), only=("cutthroat",))

# A blast that one sees through: only its thin edge and some streaks along its skin.
_, rim_ = field(8, 64)
define("wave", hoop(0.47, 0.06, 48), ridge(np.abs(rim_), 0.3, 0.25).T * (1 - smooth(0.75, 1, np.abs(rim_))).T, only=("sharpshooter",))
u_ = np.linspace(0, 1, 128)[None, :]
grain_ = clouds((256, 128), 9, 51).mean(1, keepdims=True) * 0.4 + 0.6 * clouds((256, 128), 12, 52)
define("gust", [(lathe([(-0.5, 0.34), (0, 0.42), (0.5, 0.5)], 26), 0)],
       0.7 * smooth(0.55, 0.8, grain_) * smooth(0, 0.4, u_) * (1 - smooth(0.7, 1, u_)), only=("sharpshooter",))

# How many hits are still missing until the strong one. The last cut glows.
cut_ = [stroke(x, y, (0.30 + o, 0.72), (-0.30 + o, -0.72), 0.13) for o in (-0.26, 0.26, 0)]
define("hunt_1", FLAT, cut_[2] * 0.72, only=HUNTERS)
define("hunt_2", FLAT, np.clip(strongest(cut_[0], cut_[1]) * 1.25 + 0.3 * np.exp(-(np.hypot(x, y) / 0.5) ** 2), 0, 1) * EDGE, only=HUNTERS)
# A ring around as many claws as allies may still strike.
hunted = np.where(np.abs((np.degrees(np.arctan2(y, x)) + 60) % 120 - 60) > 14, ridge(np.abs(np.hypot(x, y) - 0.84), 0.05, 0.05), 0) * 0.85
for left, places in ((1, (0,)), (2, (-0.22, 0.22)), (3, (-0.38, 0, 0.38))):
    claws = strongest(*[stroke(x, y, (o + 0.2, 0.56 - 0.1 * abs(o)), (o - 0.2, -0.56 + 0.1 * abs(o)), 0.14) for o in places])
    define(f"prey_{left}", FLAT, strongest(hunted, claws) * (1 - smooth(0.94, 1, np.hypot(x, y))), only=("cutthroat",))

# A dagger that points at an open back.
blade_ = np.clip(1 - np.abs(x) / (0.15 * np.clip((y + 0.86) / 0.5, 0, 1) + 1e-3), 0, 1) * (y > -0.86) * (y < 0.22)
hilt = np.maximum((np.abs(x) < 0.36) * (np.abs(y - 0.27) < 0.055), (np.abs(x) < 0.06) * (y > 0.27) * (y < 0.66))
wings = strongest(*[stroke(x, y, (side * 0.80, 0.34), (side * 0.26, -0.62), 0.09) for side in (1, -1)])
define("rear", FLAT, np.clip(strongest(0.55 * (blade_ > 0) + 0.5 * blade_, 0.8 * hilt, 0.75 * wings), 0, 1), only=("shadow",))

# The beats of a heart as marks that stand around the hips. The first one is in front, the next ones beside it.
mark_x, mark_y = field(64)
thorn = stroke(mark_x, mark_y, (0, 0.95), (0, -0.95), 0.42)
order = [0, 45, -45, 90, -90, 135, -135, 180]
for count in range(9):
    ring_ = []
    for place, angle in enumerate(np.radians(order)):
        out, side = np.array([np.cos(angle), 0, np.sin(angle)]), np.array([-np.sin(angle), 0, np.cos(angle)])
        lit = place < count
        ring_.append((sheet(0.16 if lit else 0.07, 0.34 if lit else 0.14, out * 0.5, u=side), 0 if lit else 1))
    define(f"beats_{count}", ring_, np.clip(thorn * 1.1, 0, 1), thorn * 0.35, only=("cutthroat",))

# Two blades that jerk half around: a flat trail each, and the same again when it goes out.
for frame, gone in enumerate((0, 1)):
    light = np.clip(hot_edge * (1 - 0.3 * gone), 0, 1) * (1 - gone * smooth(0.35, 0.6, clouds(hot_edge.shape, 8, 120)))
    bands_ = [(sweep_band(0.14, 0.5, 0.0, 0.42) * [way, 1, way], 0) for way in (1, -1)]
    define(f"swipe_{frame}", bands_, light.T[::-1, ::-1], only=("cutthroat",))

# A cut that stays open in the air, along +X: white where it is deepest, dark around it.
x, y = field(256, 64)
ragged_ = np.repeat(clouds((64, 64), 9, 121)[32][None, :], 64, 0).repeat(4, 1)
open_ = np.clip(1 - np.abs(x) ** 2.2, 0, 1) * (0.42 + 0.5 * ragged_)
deep_ = np.abs(y) / np.maximum(open_, 1e-3)
define("gash", [(sheet(1, 1), 0)], dark_body(1 - smooth(0.82, 0.95, deep_), np.clip(
    1.05 * np.exp(-(deep_ / 0.22) ** 2) + 0.85 * np.exp(-((deep_ - 0.86) / 0.11) ** 2), 0, 1) * (deep_ < 1.05) * smooth(0, 0.12, open_)), only=("cutthroat",))

# A body of shadow, two blocks high if it is two blocks large. It faces along z and tears in the second picture.
x, y = field(64, 128)
blocks_ = [((0, 0.75), (0.5, 0.25)), ((0, 0.125), (0.5, 0.375)), ((-0.72, 0.125), (0.22, 0.375)), ((0.72, 0.125), (0.22, 0.375)),
           ((-0.25, -0.625), (0.24, 0.375)), ((0.25, -0.625), (0.24, 0.375))]
depth_ = np.maximum.reduce([np.minimum((w - np.abs(x - a)) * 0.5, h - np.abs(y - b)) for (a, b), (w, h) in blocks_])
wisps = clouds((128, 64), 7, 122)
for frame, gone in enumerate((0.0, 0.52)):
    left_ = smooth(gone - 0.02, gone + 0.05, wisps) if gone else np.ones_like(wisps)
    tear_ = np.exp(-((wisps - gone - 0.03) / 0.035) ** 2) if gone else 0
    eyes = ((np.abs(np.abs(x) - 0.24) < 0.11) & (np.abs(y - 0.76) < 0.035)) * 1.0
    define(f"silhouette_{frame}", [(sheet(0.5, 1), 0)], dark_body(
        (depth_ > 0) * left_, ((np.exp(-np.abs(depth_) / 0.028) * 0.85 + tear_ * 0.7) * left_ + eyes * (gone == 0)) * (depth_ > 0)), only=("shadow",))

# Flat rims that a shot goes through.
x, y = field(128)
for corners in (3, 4, 6):
    turn_ = np.arctan2(x, y)
    half_ = np.pi / corners
    flat_ = np.hypot(x, y) * np.cos((turn_ + half_) % (2 * half_) - half_) / np.cos(half_)
    define(f"frame_{corners}", UPRIGHT, np.clip(ridge(np.abs(flat_ - 0.78), 0.04, 0.05) + 0.4 * ridge(np.abs(flat_ - 0.64), 0.014, 0.02), 0, 1)
           * (1 - smooth(0.92, 1, np.maximum(np.abs(x), np.abs(y)))), only=("sharpshooter",))

# Souls that wait in a half circle and light up one after the other. Alone they fly along +X.
x, y = field(128, 64)
lick_ = clouds((64, 128), 7, 123)


def soul(x, y, lick):
    """A flame that points along +x."""
    wide_ = 0.62 * np.clip((x + 0.95) / 0.5, 0, 1) ** 0.6 * np.clip((0.97 - x) / 1.35, 0, 1) ** 0.9
    inside_ = np.abs(y + 0.16 * np.sin(x * 4) * (x + 1) / 2) / np.maximum(wide_ * (0.75 + 0.5 * lick), 1e-3)
    return np.clip(1.1 * np.exp(-(inside_ / 0.36) ** 2) + 0.55 * np.exp(-(inside_ / 0.8) ** 2), 0, 1) * (wide_ > 0) * (1 - smooth(0.9, 1.2, inside_))


define("soul", [(sheet(1, 0.5), 0), (sheet(1, 0.5, v=(0, 0, 1)), 0)], soul(x, y, lick_), only=("shadow",))
x, y = field(256)
for count in range(7):
    light = np.zeros((256, 256))
    for place in range(6):
        angle = np.radians(-10 + 40 * place)
        out, side = x * np.cos(angle) + y * np.sin(angle), -x * np.sin(angle) + y * np.cos(angle)
        one = soul((out - 0.68) / 0.28, side / 0.20, clouds((256, 256), 20, 124))
        light = np.maximum(light, one * (1 if place < count else 0.42))
    define(f"souls_{count}", UPRIGHT, light, only=("shadow",))


# What the caster of Weave wears: horns, a brow and burning eyes out of plain boxes, like everything else people wear.
def box(middle, size, tilt=0.0, lean=0.0):
    """tilt: around +X, lean: around +Z, both in degrees."""
    a, b = np.radians(tilt), np.radians(lean)
    turned = np.array([[np.cos(b), -np.sin(b), 0], [np.sin(b), np.cos(b), 0], [0, 0, 1]]) @ np.array(
        [[1, 0, 0], [0, np.cos(a), -np.sin(a)], [0, np.sin(a), np.cos(a)]])
    result = []
    for axis in range(3):
        u, v = np.eye(3)[(axis + 1) % 3], np.eye(3)[(axis + 2) % 3]
        for way in (1, -1):
            corner = np.array(middle, float) + turned @ (np.eye(3)[axis] * size[axis] / 2 * way)
            result.append(sheet(size[(axis + 1) % 3], size[(axis + 2) % 3] / 1.03, corner, turned @ u, turned @ v * way))
    return result


CHAR = ["#0B0708", "#241416", "#4A2A2A", "#8C5A50"]
pixels = np.random.default_rng(12).uniform(0.1, 0.55, (8, 8))
tips = np.random.default_rng(13).uniform(0.45, 0.9, (8, 8))
worn = []
for side in (1, -1):
    for middle, size, tilt, lean, light in (
            ((0.08, 0.46, 0.34), (0.24, 0.20, 0.22), 20, 0, 0), ((0.06, 0.58, 0.50), (0.20, 0.18, 0.24), -35, 0, 0),
            ((0.05, 0.75, 0.61), (0.16, 0.26, 0.16), 8, 4, 0), ((0.08, 0.96, 0.60), (0.12, 0.22, 0.12), -14, -14, 0),
            ((0.16, 1.11, 0.55), (0.08, 0.16, 0.08), -18, -34, 1),
            ((0.45, 0.16, 0.20), (0.10, 0.11, 0.40), -16, 0, 0), ((0.46, 0.03, 0.19), (0.03, 0.07, 0.20), -16, 0, 1)):
        worn += [(p * [1, 1, side], light) for p in box(middle, size, tilt, lean)]
define("horns", worn, (pixels, CHAR, True), lambda theme: colour(tips, RAMPS[theme], 0), only=("bladeweaver_demon",), head=True)


# A painted tongue of fire along +X, licking to both sides.
along, across = field(256, 128)
rise = (along + 1) / 2
sway = np.abs(across + 0.22 * np.sin(rise * 5) * rise) / (0.9 * smooth(-0.05, 0.3, rise) * (1 - rise) ** 0.7 + 0.02)
# Long streaks eat into it, more and more towards the tip.
eaten = clouds((128, 640), 8, 115)[:, :256]
eaten = (eaten - eaten.min()) / np.ptp(eaten)
burning = 1 - sway ** 1.6 - 2.3 * rise * np.clip(0.75 - eaten, 0, 1)
define("tongue", star_planes(1, 0.55, (0, 90)), np.clip(0.36 * smooth(0, 0.16, burning) + 0.64 * smooth(0.2, 1, burning) * (1 - 0.45 * rise), 0, 1)
       * smooth(0, 0.16, rise) * (1 - smooth(0.93, 1, rise)) * (1 - smooth(0.9, 1, np.abs(across))), only=("hierophant", "inquisitor"))

# The judgement over a head: one spear of light for each level, and a sun around the last one.
x, y = field(128)
for level in (1, 2, 3):
    sign = np.zeros_like(x)
    for k in range(level):
        beside = x - (k - (level - 1) / 2) * 0.34
        tall = 0.50 if level < 3 or k == 1 else 0.38
        edge = np.abs(beside) / np.maximum(0.095 * np.clip(1 - (np.abs(y + 0.04) / tall) ** 1.6, 0, 1), 1e-3)
        sign = np.maximum(sign, np.where(np.abs(y + 0.04) < tall, np.clip(1.25 - 0.55 * edge, 0, 1) * (1 - smooth(0.85, 1.05, edge)), 0))
        sign = np.maximum(sign, 0.42 * np.exp(-(beside / 0.15) ** 2 - ((y + 0.04) / (tall * 0.8)) ** 4))
    if level == 3:
        wheel = np.abs(((ANGLE / (2 * np.pi) * 16) + 0.5) % 1 - 0.5) * 2 * np.pi / 16 * R
        spokes = (1 - smooth(0.5, 1, wheel / np.maximum(0.075 * (0.97 - R) / 0.25, 1e-3))) * (R > 0.72) * (R < 0.97)
        sign = np.maximum(sign, np.maximum(ridge(np.abs(R - 0.66), 0.03, 0.05), spokes))
    define(f"judgement_{level}", [(sheet(1, 1), 0)], np.clip(sign, 0, 1) * EDGE, only=("inquisitor",))


def picture(light, theme):
    if callable(light):
        return light(theme)
    if not isinstance(light, tuple):
        return colour(light, RAMPS[theme], SMOKE.get(theme, 0.8))
    image = colour(light[0], light[1])
    # Solid things have an outline instead of a transparency that follows the light.
    cover = np.asarray(light[2], float) * np.ones(light[0].shape)
    image.putalpha(Image.fromarray((cover * 255).astype(np.uint8)))
    return image


if __name__ == "__main__":
    for folder in ("models/skill", "items/skill", "textures/item/skill"):
        shutil.rmtree(OUT / folder, ignore_errors=True)
    for name, (parts, lights, themes) in SHAPES.items():
        write(OUT / f"models/skill/shape/{name}.json", {"textures": {"particle": "#t0"}, "elements": parts, "display": {
            # The client turns every item display half around, so this lets +X stay +X.
            "fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]}, **HEAD.get(name, {})}})
        for theme in themes:
            textures = {}
            for number, light in enumerate(lights):
                file = f"{name}_{number}" if number else name
                path = OUT / f"textures/item/skill/{theme}/{file}.png"
                path.parent.mkdir(parents=True, exist_ok=True)
                picture(light, theme).quantize(160, Image.Quantize.FASTOCTREE).save(path, optimize=True)
                textures[f"t{number}"] = f"erethon:item/skill/{theme}/{file}"
            write(OUT / f"models/skill/{theme}/{name}.json", {"parent": f"erethon:skill/shape/{name}", "textures": textures})
            write(OUT / f"items/skill/{theme}/{name}.json", {
                # The tint is the mark by which item.fsh knows skills. It lets them fade in front of the camera.
                "model": {"type": "minecraft:model", "model": f"erethon:skill/{theme}/{name}",
                          "tints": [{"type": "minecraft:constant", "value": 0xFFFFFB}]}})
        print(f"{name:14} {len(parts):4} facets")
