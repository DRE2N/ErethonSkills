"""Renders one scene per discipline from its own skill models, without a background.

Run: blender -b --factory-startup --python scenes.py -- <folder> [discipline ...]
Afterwards paint.py turns them into the pictures of the discipline window.
"""
import json
import math
import sys
from pathlib import Path

import bpy
from mathutils import Matrix, Vector

PACK = Path(__file__).resolve().parents[2] / "src/main/skill-pack/assets/erethon"
SIZE = (1110, 600)
WIDTH = 4.0
# shape, x, height, depth (larger is further away), size, roll, tilt, yaw. Everything points to the right before it is
# turned. "theme:shape" takes the shape of another discipline.
SCENES = {
    "vanguard": [("sweep", .15, .0, .6, 2.7, 18, 38, 290), ("axe", -.1, -.12, -.3, 2.35, 40, 0, 0), ("disc", 0, -.95, .5, 3.2, 0, 18, 0),
                 ("rock_0", -1.25, -.45, -.2, .66, 20, 30, 10), ("rock_1", 1.25, -.35, -.2, .56, -30, 10, 60), ("rock_2", -.8, .35, .3, .32, 50, 10, 60),
                 ("rock_0", 1.6, .42, .3, .26, 80, 10, 20), ("rock_2", .62, -.72, -.4, .4, 10, 0, 0), ("flare", -.05, -.85, .1, 1.6, 0, 0, 180)],
    "swordstorm": [("sweep", -.1, .1, .5, 3.0, -16, 30, 250), ("sweep", .1, -.15, .4, 2.5, 24, 34, 110), ("bladeweaver:greatsword", .05, .0, -.2, 2.6, 34, 0, 0),
                   ("crescent", 1.25, .1, .1, 1.6, 40, 20, 100), ("crescent", -1.25, -.1, .1, 1.5, 205, 20, 100), ("shard", 1.45, .8, 0, .9, 34, 0, 0),
                   ("shard", 1.65, -.45, 0, .7, 34, 0, 0), ("shard", -1.5, .6, 0, .8, 34, 0, 0), ("star", .92, .62, -.5, 1.2, 0, 0, 180)],
    "bladeweaver": [("portal", -1.05, .0, .3, 2.1, 0, 0, 142), ("portal", 1.4, .1, .5, 1.5, 0, 0, 215), ("sweep", .2, -.3, .5, 2.4, -10, 26, 100),
                    ("greatsword", .1, .0, -.4, 2.8, 6, 0, -10), ("flame", -1.0, -.8, -.5, 1.0, 90, 0, 0), ("flame", 1.45, -.75, -.5, .8, 90, 0, 0),
                    ("chain", .45, .72, .4, 1.7, -12, 0, 0), ("flare", -1.0, 0, -.2, 1.6, 0, 0, 180)],
    "guardian": [("dome", 0, -.75, .8, 3.8, 0, 8, 0), ("halo", 0, .0, .5, 3.4, 0, 0, 180), ("shield", 0, .02, -.4, 1.8, 0, 0, 90),
                 ("shield", -1.05, -.12, .2, 1.15, 0, 0, 122), ("shield", 1.05, -.12, .2, 1.15, 0, 0, 58), ("star", .5, .62, -.8, 1.1, 0, 0, 180),
                 ("shard", 1.5, .72, 0, .8, 35, 0, 0), ("shard", -1.5, .72, 0, .8, 145, 0, 0)],
    "inquisitor": [("halo", .5, .1, .9, 3.2, 0, 0, 180), ("beam", .5, .35, .8, 2.2, 90, 0, 0), ("beam_twist", .5, .4, .7, 1.1, 90, 0, 0), ("disc", .5, -.8, .5, 2.9, 0, 20, 0),
                   ("chain", -1.3, .45, .1, 1.6, -24, 0, 0), ("chain", 1.55, .5, .1, 1.4, 30, 0, 0), ("spear", -.05, -.02, -.4, 3.2, 24, 0, 0),
                   ("star", 1.28, .56, -.8, 1.4, 0, 0, 180)],
    "hierophant": [("halo", 0, .1, .8, 3.6, 0, 0, 180), ("wing_left", 0, .2, .2, 2.0, 0, 0, 90), ("wing_right", 0, .2, .2, 2.0, 0, 0, 90),
                   ("disc", 0, -.88, .3, 2.8, 0, 18, 0), ("flame", 0, -.05, -.4, 2.0, 90, 0, 0), ("flame", -1.5, -.62, -.1, .9, 90, 0, 0),
                   ("flame", 1.5, -.62, -.1, .9, 90, 0, 0), ("star", 0, .82, -.8, 1.0, 0, 0, 180)],
    "cutthroat": [("rake", .6, .05, .4, 2.5, 24, 16, 100), ("rake", -.75, .0, .5, 2.2, 160, 16, 100), ("disc", 0, -.98, .6, 2.8, 0, 16, 0),
                  ("shadow:dagger", .0, .0, -.2, 2.4, 40, 0, 0), ("shadow:dagger", .0, .0, -.4, 2.4, 140, 0, 0), ("shard", 1.55, .6, 0, .9, 40, 0, 0),
                  ("shard", -1.55, .55, 0, .9, 140, 0, 0), ("star", 0, .0, -.8, 1.3, 0, 0, 180)],
    "sharpshooter": [("halo", 1.25, .02, .9, 2.4, 0, 0, 180), ("beam_twist", .35, .02, .3, .9, 0, 0, 0), ("bolt", .75, .02, -.1, 2.0, 0, 0, 0),
                     ("claw", -1.0, .0, -.2, 2.3, 0, 12, 14), ("reticle_full", 1.25, .02, .5, 1.9, 0, 0, 152), ("ring_1", .35, .02, .2, .8, 0, 0, 30),
                     ("ring_1", .8, .02, .2, 1.1, 0, 0, 30), ("flare", -.25, .02, -.4, 1.3, 0, 0, 180)],
    "shadow": [("portal", 1.1, .05, .5, 2.0, 0, 0, 208), ("void", 1.08, .05, .3, .8, 0, 0, 0), ("portal", -1.2, .0, .6, 1.6, 0, 0, 148),
               ("crescent", .1, .35, .1, 2.0, 12, 20, 100), ("dagger", -.75, .1, .2, 1.6, 196, 0, 0), ("dagger", .2, -.05, -.4, 2.5, 20, 0, 0),
               ("shard", -.2, -.7, 0, 1.0, 20, 0, 0), ("shard", 1.65, .75, 0, .7, 30, 0, 0), ("star", 1.1, .38, -.8, 1.0, 0, 0, 180)],
}
BASE = Matrix(((1, 0, 0), (0, 0, -1), (0, 1, 0)))  # x to the right, y up


def material(path):
    result = bpy.data.materials.new(path)
    result.use_nodes = True
    result.surface_render_method = "BLENDED"
    nodes, links = result.node_tree.nodes, result.node_tree.links
    nodes.clear()
    image = nodes.new("ShaderNodeTexImage")
    image.image = bpy.data.images.load(str(PACK / "textures" / (path.split(":")[1] + ".png")), check_existing=True)
    image.interpolation = "Cubic"
    glow, clear, mix, out = (nodes.new(n) for n in ("ShaderNodeEmission", "ShaderNodeBsdfTransparent", "ShaderNodeMixShader", "ShaderNodeOutputMaterial"))
    links.new(image.outputs["Color"], glow.inputs["Color"])
    links.new(image.outputs["Alpha"], mix.inputs[0])
    links.new(clear.outputs[0], mix.inputs[1])
    links.new(glow.outputs[0], mix.inputs[2])
    links.new(mix.outputs[0], out.inputs["Surface"])
    return result


def place(scene, theme, name, x, up, depth, size, roll, tilt, yaw):
    shape = json.loads((PACK / f"models/skill/shape/{name}.json").read_text())
    textures = json.loads((PACK / f"models/skill/{theme}/{name}.json").read_text())["textures"]
    keys = list(textures)
    points, faces, places, slots = [], [], [], []
    for element in shape["elements"]:
        low, high = Vector(element["from"]), Vector(element["to"])
        corners = [Vector(c) for c in ((low.x, low.y, low.z), (high.x, low.y, low.z), (high.x, high.y, low.z), (low.x, high.y, low.z))]
        turn = element.get("rotation")
        if turn:
            origin = Vector(turn["origin"])
            matrix = (Matrix.Rotation(math.radians(turn["z"]), 3, "Z") @ Matrix.Rotation(math.radians(turn["y"]), 3, "Y")
                      @ Matrix.Rotation(math.radians(turn["x"]), 3, "X"))
            corners = [matrix @ (c - origin) + origin for c in corners]
        start = len(points)
        points += [(c - Vector((8, 8, 8))) / 16 for c in corners]
        faces.append(range(start, start + 4))
        face = element["faces"]["south"]
        u0, v0, u1, v1 = [c / 16 for c in face["uv"]]
        places += [(u0, 1 - v1), (u1, 1 - v1), (u1, 1 - v0), (u0, 1 - v0)]
        slots.append(keys.index(face["texture"][1:]))
    mesh = bpy.data.meshes.new(name)
    mesh.from_pydata(points, [], faces)
    layer = mesh.uv_layers.new()
    for loop, spot in zip(layer.data, places):
        loop.uv = spot
    for key in keys:
        mesh.materials.append(material(textures[key]))
    for polygon, slot in zip(mesh.polygons, slots):
        polygon.material_index = slot
    thing = bpy.data.objects.new(name, mesh)
    turned = (Matrix.Rotation(math.radians(-roll), 3, "Y") @ Matrix.Rotation(math.radians(tilt), 3, "X")
              @ Matrix.Rotation(math.radians(yaw), 3, "Z") @ BASE)
    thing.matrix_world = Matrix.LocRotScale(Vector((x, depth * 4, up)), turned.to_quaternion(), Vector((size,) * 3))
    scene.collection.objects.link(thing)


folder, *chosen = sys.argv[sys.argv.index("--") + 1:]
for discipline in chosen or SCENES:
    bpy.ops.wm.read_factory_settings(use_empty=True)
    scene = bpy.context.scene
    for entry in SCENES[discipline]:
        theme, _, name = entry[0].rpartition(":")
        place(scene, theme or discipline, name, *entry[1:])
    camera = bpy.data.objects.new("camera", bpy.data.cameras.new("camera"))
    camera.data.type = "ORTHO"
    camera.data.ortho_scale = WIDTH
    camera.location = (0, -20, 0)
    camera.rotation_euler = (math.radians(90), 0, 0)
    scene.collection.objects.link(camera)
    scene.camera = camera
    scene.render.engine = "BLENDER_EEVEE"
    scene.render.film_transparent = True
    scene.view_settings.view_transform = "Standard"
    scene.render.resolution_x, scene.render.resolution_y = SIZE
    scene.render.image_settings.color_mode = "RGBA"
    scene.render.filepath = str((Path(folder) / f"{discipline}.png").resolve())
    bpy.ops.render.render(write_still=True)
