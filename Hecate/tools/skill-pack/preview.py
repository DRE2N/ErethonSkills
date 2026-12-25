"""Renders shapes. Run: blender -b --factory-startup --python preview.py -- <image.png> <discipline> <shape>..."""
import json
import math
import sys
from pathlib import Path

import bpy
from mathutils import Euler, Matrix, Vector

PACK = Path(__file__).resolve().parents[2] / "src/main/skill-pack/assets/erethon"
target, theme, *names = sys.argv[sys.argv.index("--") + 1:]
COLUMNS = min(6, len(names))
bpy.ops.wm.read_factory_settings(use_empty=True)
scene = bpy.context.scene


def material(path):
    result = bpy.data.materials.new(path)
    result.use_nodes = True
    if hasattr(result, "surface_render_method"):
        result.surface_render_method = "BLENDED"
    nodes, links = result.node_tree.nodes, result.node_tree.links
    nodes.clear()
    image = nodes.new("ShaderNodeTexImage")
    image.image = bpy.data.images.load(str(PACK / "textures" / (path.split(":")[1] + ".png")), check_existing=True)
    glow, clear, mix, out = (nodes.new(n) for n in ("ShaderNodeEmission", "ShaderNodeBsdfTransparent", "ShaderNodeMixShader", "ShaderNodeOutputMaterial"))
    links.new(image.outputs["Color"], glow.inputs["Color"])
    links.new(image.outputs["Alpha"], mix.inputs[0])
    links.new(clear.outputs[0], mix.inputs[1])
    links.new(glow.outputs[0], mix.inputs[2])
    links.new(mix.outputs[0], out.inputs["Surface"])
    return result


for index, name in enumerate(names):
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
    for loop, place in zip(layer.data, places):
        loop.uv = place
    for key in keys:
        mesh.materials.append(material(textures[key]))
    for polygon, slot in zip(mesh.polygons, slots):
        polygon.material_index = slot
    thing = bpy.data.objects.new(name, mesh)
    # Minecraft's up is +Y.
    thing.rotation_euler = Euler((math.radians(90), 0, math.radians(-35)))
    thing.rotation_euler = (Euler((math.radians(25), 0, 0)).to_matrix() @ Euler((math.radians(90), 0, math.radians(-40))).to_matrix()).to_euler()
    thing.location = (index % COLUMNS * 1.25, 0, -(index // COLUMNS) * 1.25)
    scene.collection.objects.link(thing)

rows = (len(names) + COLUMNS - 1) // COLUMNS
camera = bpy.data.objects.new("camera", bpy.data.cameras.new("camera"))
camera.data.type = "ORTHO"
camera.data.ortho_scale = max(COLUMNS, rows) * 1.25
camera.location = ((COLUMNS - 1) * 0.625, -20, -(rows - 1) * 0.625)
camera.rotation_euler = (math.radians(90), 0, 0)
scene.collection.objects.link(camera)
scene.camera = camera
scene.world = bpy.data.worlds.new("world")
scene.world.use_nodes = True
scene.world.node_tree.nodes["Background"].inputs[0].default_value = (0.035, 0.05, 0.04, 1)
for engine in ("BLENDER_EEVEE", "BLENDER_EEVEE_NEXT"):
    try:
        scene.render.engine = engine
        break
    except TypeError:
        pass
scene.view_settings.view_transform = "Standard"
scene.render.resolution_x, scene.render.resolution_y = COLUMNS * 260, rows * 260
scene.render.filepath = str(Path(target).resolve())
bpy.ops.render.render(write_still=True)
