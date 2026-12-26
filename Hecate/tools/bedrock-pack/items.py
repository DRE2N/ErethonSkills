"""Item icons and 3D weapons for Bedrock."""
import re

from PIL import Image

from javapack import bedrock_cubes, png, render_icon

# Menus put their icons on paper
MENU_ITEM = "minecraft:paper"
MENUS = {"hephaestus": ("accessory/", "crafting/", "menu/"), "factions": ("depot/",), "hecate": ("bank/",)}
# Bedrock only raises its own shield, so that one keeps the vanilla look
KEEP_VANILLA = {"minecraft:shield"}


class Items:
    def __init__(self, pack, folder):
        self.pack = pack
        self.folder = folder
        self.files = {}
        self.icons = {}
        self.mappings = {}
        self.missing = set()
        self.models = {}

    def convert(self):
        for path in sorted(self.pack.own):
            match = re.fullmatch(r"assets/(\w+)/items/(.+)\.json", path)
            if match and match[2].startswith(MENUS.get(match[1], ("\0",))):
                self.add(MENU_ITEM, f"{match[1]}:{match[2]}")
        for file in sorted(self.folder.rglob("*.yml")):
            text = file.read_text(encoding="utf-8")
            model, base = re.search(r"^model: *(\S+)", text, re.M), re.search(r"^baseItem: *(\S+)", text, re.M)
            if model and base and base[1] not in KEEP_VANILLA:
                self.add(base[1], model[1])

    def add(self, base, key):
        definition = self.pack.json(key, "items")
        if definition is None:
            self.missing.add(key)
            return
        model = definition["model"]
        kind = model["type"].removeprefix("minecraft:")
        if kind == "range_dispatch":
            for entry in model["entries"]:
                self.define(base, key, entry["model"], {"type": "range_dispatch", "property": "custom_model_data",
                                                        "threshold": entry["threshold"]}, f"_{entry['threshold']:g}")
        else:
            self.define(base, key, model.get("fallback", model), None, "")

    def define(self, base, key, model, predicate, suffix):
        definitions = self.mappings.setdefault(base, [])
        name = re.sub(r"\W", "_", key.replace(":", "_")) + suffix
        identifier = f"erethon:{base.removeprefix('minecraft:')}_{name}"
        if any(entry["bedrock_identifier"] == identifier for entry in definitions):
            return
        if model["type"].removeprefix("minecraft:") == "empty":
            icon, handheld = "erethon.empty", False
        else:
            look = self.look(name, model["model"])
            if look is None:
                self.missing.add(key)
                return
            icon, handheld, solid = look
            if solid:
                self.files[f"attachables/erethon/{identifier.removeprefix('erethon:')}.json"] = self.attachable(identifier, name)
        entry = {"type": "definition", "model": key, "bedrock_identifier": identifier,
                 "bedrock_options": {"icon": icon, "display_handheld": handheld}}
        if predicate:
            entry["predicate"] = predicate
        definitions.append(entry)

    def look(self, name, key):
        """Icon, whether it is held like a tool, and whether it has a 3D model."""
        if name not in self.models:
            self.models[name] = self.create(name, key)
        return self.models[name]

    def create(self, name, key):
        model = self.pack.model(key)
        if model is None:
            return None
        icon, path = f"erethon.item.{name}", f"textures/items/erethon/{name}"
        if model["flat"]:
            layers = [self.pack.texture(model["textures"][layer]) for layer in sorted(model["textures"]) if layer.startswith("layer")]
            if not layers or None in layers:
                return None
            image = layers[0]
            for layer in layers[1:]:
                image = Image.alpha_composite(image, layer.resize(image.size, Image.NEAREST))
            image = image.crop((0, 0, image.width, min(image.width, image.height)))
        else:
            try:
                self.solid(name, model)
            except LookupError:
                return None
            image = render_icon(self.pack, model)
        self.files[path + ".png"] = png(image)
        self.icons[icon] = {"textures": path}
        handheld = not model["flat"] or model["display"].get("thirdperson_righthand", {}).get("rotation", [0])[0:1] == [0] and "firstperson_righthand" in model["display"]
        return icon, bool(handheld), not model["flat"]

    def solid(self, name, model):
        """Geometry, animations and one texture with all textures of the model below each other."""
        sheets = {}

        def place(key):
            if key not in sheets:
                texture = self.pack.texture(key)
                if texture is None:
                    raise LookupError(key)
                sheets[key] = (len(sheets) * 16, texture)
            return sheets[key][0], {}

        cubes = bedrock_cubes(model, place)
        width = max(texture.width for _, texture in sheets.values())
        sheet = Image.new("RGBA", (width, width * len(sheets)))
        for offset, texture in sheets.values():
            sheet.paste(texture.crop((0, 0, texture.width, texture.width)).resize((width, width), Image.NEAREST), (0, offset * width // 16))
        self.files[f"textures/entity/erethon/{name}.png"] = png(sheet)
        pivot = {"pivot": [0, 8, 0]}
        self.files[f"models/entity/erethon/{name}.geo.json"] = {"format_version": "1.21.0", "minecraft:geometry": [{
            "description": {"identifier": f"geometry.erethon.item.{name}", "texture_width": 16, "texture_height": 16 * len(sheets),
                            "visible_bounds_width": 4, "visible_bounds_height": 4.5, "visible_bounds_offset": [0, 0.75, 0]},
            "bones": [
                {"name": "item", "binding": "c.item_slot == 'head' ? 'head' : q.item_slot_to_bone_name(c.item_slot)", **pivot},
                {"name": "item_x", "parent": "item", **pivot},
                {"name": "item_y", "parent": "item_x", **pivot},
                {"name": "item_z", "parent": "item_y", **pivot, "cubes": cubes}]}]}
        self.files[f"animations/erethon/{name}.animation.json"] = {"format_version": "1.8.0", "animations": {
            f"animation.erethon.{name}.{slot}": self.pose(model["display"], slot) for slot in POSES}}

    @staticmethod
    def pose(display, slot):
        java, hand = POSES[slot]
        shown = display.get(java) or display.get(java.replace("left", "right"), {})
        turn, move = shown.get("rotation", [0, 0, 0]), shown.get("translation", [0, 0, 0])
        return {"loop": True, "bones": {
            "item_x": {"rotation": [-turn[0], 0, 0], "position": [-move[0], move[1], move[2]], "scale": shown.get("scale", [1, 1, 1])},
            "item_y": {"rotation": [0, -turn[1], 0]}, "item_z": {"rotation": [0, 0, turn[2]]}, "item": hand}}

    @staticmethod
    def attachable(identifier, name):
        return {"format_version": "1.10.0", "minecraft:attachable": {"description": {
            "identifier": identifier,
            "materials": {"default": "entity_alphatest", "enchanted": "entity_alphatest_glint"},
            "textures": {"default": f"textures/entity/erethon/{name}", "enchanted": "textures/misc/enchanted_item_glint"},
            "geometry": {"default": f"geometry.erethon.item.{name}"},
            "animations": {slot: f"animation.erethon.{name}.{slot}" for slot in POSES},
            "scripts": {"animate": [{slot: condition} for slot, condition in CONDITIONS.items()]},
            "render_controllers": ["controller.render.item_default"]}}}


# Where Bedrock holds an item compared with Java, per hand and camera
THIRD_PERSON = {"rotation": [90, 0, 0], "position": [0, 13, -3]}
FIRST_PERSON = {"rotation": [90, 60, -40], "position": [4, 10, 4], "scale": 1.5}
POSES = {
    "thirdperson_main_hand": ("thirdperson_righthand", THIRD_PERSON), "thirdperson_off_hand": ("thirdperson_lefthand", THIRD_PERSON),
    "firstperson_main_hand": ("firstperson_righthand", FIRST_PERSON), "firstperson_off_hand": ("firstperson_lefthand", FIRST_PERSON),
    "head": ("head", {"position": [0, 19.9, 0]}),
}
CONDITIONS = {
    "thirdperson_main_hand": "c.item_slot == 'main_hand' && !c.is_first_person", "thirdperson_off_hand": "c.item_slot == 'off_hand' && !c.is_first_person",
    "firstperson_main_hand": "c.item_slot == 'main_hand' && c.is_first_person", "firstperson_off_hand": "c.item_slot == 'off_hand' && c.is_first_person",
    "head": "c.item_slot == 'head'",
}
