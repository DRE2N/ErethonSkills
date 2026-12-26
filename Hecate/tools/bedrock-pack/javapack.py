"""Reads models and textures of the Java resource pack and turns their shapes into Bedrock geometry."""
import json
import math
import zipfile
from io import BytesIO

import numpy as np
from PIL import Image

SIDES = ("north", "east", "south", "west", "up", "down")


class JavaPack:
    """The merged server pack on top of the vanilla client, like a Java client sees them."""

    def __init__(self, pack, client):
        self.pack = zipfile.ZipFile(pack)
        self.client = zipfile.ZipFile(client)
        self.own = set(self.pack.namelist())
        self.vanilla = set(self.client.namelist())

    @staticmethod
    def path(key, kind, suffix):
        namespace, name = key.split(":", 1) if ":" in key else ("minecraft", key)
        return f"assets/{namespace}/{kind}/{name}{suffix}"

    def read(self, path):
        if path in self.own:
            return self.pack.read(path)
        return self.client.read(path) if path in self.vanilla else None

    def json(self, key, kind):
        data = self.read(self.path(key, kind, ".json"))
        return None if data is None else json.loads(data.decode("utf-8-sig"))

    def is_own(self, texture):
        return self.path(texture, "textures", ".png") in self.own

    def texture(self, key):
        data = self.read(self.path(key, "textures", ".png"))
        return None if data is None else Image.open(BytesIO(data)).convert("RGBA")

    def model(self, key):
        """Elements, textures and display settings including those of the parents, or None if a parent is missing."""
        elements, textures, display, shade_parents = None, {}, {}, []
        while key:
            if key.removeprefix("minecraft:") in ("builtin/generated", "item/generated"):
                shade_parents.append("generated")
            data = self.json(key, "models")
            if data is None:
                if key.removeprefix("minecraft:").startswith("builtin/"):
                    break
                return None
            for name, texture in data.get("textures", {}).items():
                textures.setdefault(name, texture if isinstance(texture, str) else texture["sprite"])
            for name, transform in data.get("display", {}).items():
                display.setdefault(name, transform)
            elements = elements if elements is not None else data.get("elements")
            key = data.get("parent")

        def resolve(name):
            for _ in range(10):
                if not name or not name.startswith("#"):
                    return name
                name = textures.get(name[1:])
            return None

        return {"elements": elements or [], "textures": {name: resolve(value) for name, value in textures.items()},
                "display": display, "flat": "generated" in shade_parents and not elements, "resolve": resolve}


def rotation(element):
    """Rotation of an element as Java angles around x, y and z."""
    spec = element.get("rotation") or {}
    if "axis" in spec:
        return [spec["angle"] if axis == spec["axis"] else 0 for axis in "xyz"]
    return [spec.get(axis, 0) for axis in "xyz"]


def default_uv(side, start, end):
    (x1, y1, z1), (x2, y2, z2) = start, end
    return {"north": [16 - x2, 16 - y2, 16 - x1, 16 - y1], "south": [x1, 16 - y2, x2, 16 - y1],
            "west": [z1, 16 - y2, z2, 16 - y1], "east": [16 - z2, 16 - y2, 16 - z1, 16 - y1],
            "up": [x1, z1, x2, z2], "down": [x1, 16 - z2, x2, 16 - z1]}[side]


def bedrock_cubes(model, place, scale=1.0):
    """Bedrock mirrors x and centres the block. `place` returns the UV offset and extra keys of a texture."""
    cubes = []
    for element in model["elements"]:
        start, end = element["from"], element["to"]
        faces = {}
        for side, face in element.get("faces", {}).items():
            texture = model["resolve"](face["texture"] if face["texture"].startswith("#") else "#" + face["texture"])
            if texture is None:
                continue
            offset, extra = place(texture)
            u1, v1, u2, v2 = face.get("uv") or default_uv(side, start, end)
            if side in ("up", "down"):
                u1, v1, u2, v2 = u2, v2, u1, v1
            faces[side] = {"uv": [round(u1, 4), round(v1 + offset, 4)], "uv_size": [round(u2 - u1, 4), round(v2 - v1, 4)], **extra}
            if face.get("rotation"):
                faces[side]["uv_rotation"] = face["rotation"]
        if not faces:
            continue
        cube = {"origin": [round((8 - end[0]) * scale, 4), round(start[1] * scale, 4), round((start[2] - 8) * scale, 4)],
                "size": [round((end[i] - start[i]) * scale, 4) for i in range(3)], "uv": faces}
        angles = rotation(element)
        if any(angles):
            pivot = element["rotation"].get("origin", [8, 8, 8])
            cube["pivot"] = [round((8 - pivot[0]) * scale, 4), round(pivot[1] * scale, 4), round((pivot[2] - 8) * scale, 4)]
            cube["rotation"] = [-angles[0], -angles[1], angles[2]]
        cubes.append(cube)
    return cubes


def matrix(angles):
    x, y, z = (math.radians(angle) for angle in angles)
    rx = np.array([[1, 0, 0], [0, math.cos(x), -math.sin(x)], [0, math.sin(x), math.cos(x)]])
    ry = np.array([[math.cos(y), 0, math.sin(y)], [0, 1, 0], [-math.sin(y), 0, math.cos(y)]])
    rz = np.array([[math.cos(z), -math.sin(z), 0], [math.sin(z), math.cos(z), 0], [0, 0, 1]])
    return rx, ry, rz


def corners(start, end, side):
    """Corners of a face in the order of its texture: top left, top right, bottom right, bottom left."""
    (x1, y1, z1), (x2, y2, z2) = start, end
    return np.array({
        "north": [(x2, y2, z1), (x1, y2, z1), (x1, y1, z1), (x2, y1, z1)],
        "south": [(x1, y2, z2), (x2, y2, z2), (x2, y1, z2), (x1, y1, z2)],
        "west": [(x1, y2, z1), (x1, y2, z2), (x1, y1, z2), (x1, y1, z1)],
        "east": [(x2, y2, z2), (x2, y2, z1), (x2, y1, z1), (x2, y1, z2)],
        "up": [(x1, y2, z1), (x2, y2, z1), (x2, y2, z2), (x1, y2, z2)],
        "down": [(x1, y1, z2), (x2, y1, z2), (x2, y1, z1), (x1, y1, z1)],
    }[side], dtype=float)


def turned(points, element):
    angles = rotation(element)
    if not any(angles):
        return points
    pivot = np.array(element["rotation"].get("origin", [8, 8, 8]), dtype=float)
    rx, ry, rz = matrix(angles)
    return (points - pivot) @ (rz @ ry @ rx).T + pivot


def extent(models):
    """Lowest and highest corner of all elements, relative to the middle of the block's floor."""
    points = [turned(corners(element["from"], element["to"], side), element)
              for model in models for element in model["elements"] for side in ("up", "down")]
    points = np.concatenate(points) - np.array([8, 0, 8])
    return points.min(axis=0), points.max(axis=0)


def render_icon(pack, model, size=64):
    """Draws a 3D model the way the Java inventory shows it."""
    gui = model["display"].get("gui", {})
    rx, ry, rz = matrix(gui.get("rotation", [0, 0, 0]))
    turn, scale = rx @ ry @ rz, np.array(gui.get("scale", [1, 1, 1]), dtype=float)
    move = np.array(gui.get("translation", [0, 0, 0]), dtype=float)
    image, depth = np.zeros((size, size, 4), dtype=float), np.full((size, size), -1e9)
    light = np.array([0.25, 0.85, 0.45])
    for element in model["elements"]:
        for side, face in element.get("faces", {}).items():
            key = model["resolve"](face["texture"] if face["texture"].startswith("#") else "#" + face["texture"])
            texture = pack.texture(key) if key else None
            if texture is None:
                continue
            texels = np.asarray(texture, dtype=float)[:texture.width]
            points = turned(corners(element["from"], element["to"], side), element) - 8
            points = (points * scale) @ turn.T + move
            normal = np.cross(points[3] - points[0], points[1] - points[0])
            length = np.linalg.norm(normal)
            if length < 1e-9 or normal[2] <= 1e-9:
                continue
            shade = 0.65 + 0.35 * max(0.0, float(normal @ light) / length)
            u1, v1, u2, v2 = face.get("uv") or default_uv(side, element["from"], element["to"])
            screen = np.column_stack([(points[:, 0] + 8) * size / 16, (8 - points[:, 1]) * size / 16])
            basis = np.column_stack([screen[1] - screen[0], screen[3] - screen[0]])
            if abs(np.linalg.det(basis)) < 1e-9:
                continue
            low = np.clip(np.floor(screen.min(axis=0)).astype(int), 0, size)
            high = np.clip(np.ceil(screen.max(axis=0)).astype(int), 0, size)
            ys, xs = np.mgrid[low[1]:high[1], low[0]:high[0]]
            if not xs.size:
                continue
            s, t = np.linalg.inv(basis) @ (np.vstack([xs.ravel() + 0.5, ys.ravel() + 0.5]) - screen[0][:, None])
            inside = (s >= 0) & (s < 1) & (t >= 0) & (t < 1)
            xs, ys, s, t = xs.ravel()[inside], ys.ravel()[inside], s[inside], t[inside]
            z = points[0][2] + s * (points[1][2] - points[0][2]) + t * (points[3][2] - points[0][2])
            for _ in range(int(face.get("rotation", 0)) // 90):
                s, t = t, 1 - s
            column = np.clip(((u1 + s * (u2 - u1)) / 16 * texels.shape[1]).astype(int), 0, texels.shape[1] - 1)
            row = np.clip(((v1 + t * (v2 - v1)) / 16 * texels.shape[0]).astype(int), 0, texels.shape[0] - 1)
            colours = texels[row, column].copy()
            visible = (colours[:, 3] > 25) & (z > depth[ys, xs])
            colours[:, :3] *= shade
            image[ys[visible], xs[visible]] = colours[visible]
            depth[ys[visible], xs[visible]] = z[visible]
    return Image.fromarray(np.clip(image, 0, 255).astype(np.uint8), "RGBA")


def png(image):
    out = BytesIO()
    image.save(out, "PNG")
    return out.getvalue()
