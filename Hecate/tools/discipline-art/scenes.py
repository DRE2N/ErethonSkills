"""Renders one scene per discipline from its own skill models, without a background.

Run: blender -b --factory-startup --python scenes.py -- <folder> [discipline ...]
Afterwards plates.py renders the effects that only exist as shaders, and paint.py turns both into the pictures of the
discipline window. The window covers the left of the large picture and cuts its top and bottom, so the scenes sit a bit right.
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
    "vanguard": [("sweep", .45, .0, .6, 3.1, 14, 40, 290), ("axe", .25, -.08, -.3, 2.35, 40, 0, 0), ("lock_0", -.14, -.41, -.35, .5, 40, 0, -58),
                 ("lock_1", .08, -.22, -.35, .6, 40, 0, -58), ("lock_2", .3, -.03, -.35, .7, 40, 0, -58),
                 ("rock_0", 1.45, -.52, -.2, .34, 20, 30, 10), ("rock_1", 1.72, -.2, -.2, .24, -30, 10, 60), ("rock_2", -.75, -.5, .3, .26, 50, 10, 60)],
    "swordstorm": [("sweep", .35, .0, .5, 3.3, -14, 34, 250), ("fan", .5, .1, .3, 2.3, 0, 0, 90), ("bladeweaver:greatsword", .4, .0, -.2, 2.3, 34, 0, 0),
                   ("slash", 1.3, .05, .1, 1.7, 40, 50, 100), ("slash", -.75, -.1, .1, 1.5, 205, 50, 100), ("star", 1.1, .48, -.5, .9, 0, 0, 180)],
    "bladeweaver": [("gate_hot", -.55, .0, .4, 2.0, 0, 0, 62), ("gate", 1.5, .05, .5, 1.7, 0, 0, 122), ("slash", .55, .1, .3, 2.7, 8, 62, 95),
                    ("greatsword", .45, .0, -.4, 2.5, 6, 0, -10), ("shard", .35, -.5, 0, .6, 8, 0, 0), ("shard", .95, -.4, 0, .4, 4, 0, 0), ("shard", 1.0, .62, 0, .5, 20, 0, 0)],
    "guardian": [("shield", .5, .0, -.4, 1.6, 0, 0, 90), ("shield", -.42, -.08, .2, 1.1, 0, 0, 118), ("shield", 1.42, -.08, .2, 1.1, 0, 0, 62),
                 ("star", .92, .5, -.8, .9, 0, 0, 180)],
    "inquisitor": [("slash", .55, .05, .4, 2.9, 24, 60, 95), ("spear", .4, -.02, -.4, 3.0, 24, 0, 0), ("judgement_3", 1.3, -.12, -.2, 1.0, 0, 0, 90),
                   ("star", 1.66, .54, -.8, 1.1, 0, 0, 180)],
    "hierophant": [("tongue", -.5, -.62, -.1, 1.2, 74, 90, 0), ("tongue", 1.5, -.62, -.1, 1.2, 106, 90, 0), ("tongue", .1, -.78, -.2, .8, 84, 90, 0),
                   ("tongue", .95, -.78, -.2, .8, 96, 90, 0)],
    "cutthroat": [("swipe_0", .5, -.1, .5, 2.9, 10, 34, 40), ("rake", .6, .05, .3, 2.5, 24, 40, 100), ("shadow:dagger", .5, .0, -.3, 2.2, 36, 0, 0),
                  ("gash", -.75, .05, .0, 1.0, 62, 0, 0), ("star", 1.3, .6, -.8, .9, 0, 0, 180)],
    "sharpshooter": [("frame_3", -.6, .0, .3, 1.35, 0, 0, 52), ("frame_4", .1, .0, .3, 1.35, 0, 0, 52), ("frame_6", .85, .0, .3, 1.5, 0, 0, 52),
                     ("wave", 1.4, .0, .4, 1.2, 0, 0, 52), ("bolt", .05, .0, -.1, 3.2, 0, 0, 0), ("beam_twist", .2, .0, .1, .55, 0, 0, 0),
                     ("beam_twist", .75, .0, .1, .55, 0, 0, 0), ("star", 1.55, .0, -.8, 1.4, 0, 0, 180)],
    "shadow": [("silhouette_0", -.35, .02, .5, 1.5, 0, 0, 0), ("silhouette_0", 1.5, .02, .5, 1.5, 0, 0, 0), ("souls_6", .58, .0, .4, 1.9, 0, 0, 90),
               ("slash", .6, .0, .1, 2.2, 28, 62, 95), ("dagger", .58, .0, -.4, 1.9, 28, 0, 0), ("dagger", .58, .0, -.3, 1.9, 152, 0, 0), ("star", .58, .03, -.8, .9, 0, 0, 180)],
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
