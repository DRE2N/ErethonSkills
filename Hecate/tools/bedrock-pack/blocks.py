"""Block textures and custom block shapes for Bedrock."""
import itertools

from javapack import bedrock_cubes, extent, png

# Java texture -> file of the same vanilla texture on Bedrock
SAME_TEXTURE = {
    "black_stained_glass": "glass_black", "gray_stained_glass": "glass_gray", "light_blue_stained_glass": "glass_light_blue",
    "light_gray_stained_glass": "glass_silver", "white_stained_glass": "glass_white", "tinted_glass": "tinted_glass",
    "black_terracotta": "hardened_clay_stained_black", "gray_terracotta": "hardened_clay_stained_gray",
    "light_gray_terracotta": "hardened_clay_stained_silver", "white_terracotta": "hardened_clay_stained_white",
    "cherry_log": "cherry_log_side", "cherry_log_top": "cherry_log_top",
    "stripped_cherry_log": "stripped_cherry_log_side", "stripped_cherry_log_top": "stripped_cherry_log_top",
    "dark_oak_log_top": "log_big_oak_top", "stripped_dark_oak_log": "stripped_dark_oak_log",
    "stripped_dark_oak_log_top": "stripped_dark_oak_log_top", "dark_oak_planks": "planks_big_oak",
    "dark_oak_door_bottom": "door_dark_oak_lower", "dark_oak_door_top": "door_dark_oak_upper",
    "dark_oak_trapdoor": "dark_oak_trapdoor", "spruce_planks": "planks_spruce",
    "oak_log_stripped": "stripped_oak_log", "oak_log_top_stripped": "stripped_oak_log_top",
    "crimson_planks": "huge_fungus/crimson_planks", "crimson_trapdoor": "huge_fungus/crimson_trapdoor",
    "crimson_door_bottom": "huge_fungus/crimson_door_lower", "crimson_door_top": "huge_fungus/crimson_door_top",
    "stripped_crimson_stem": "huge_fungus/stripped_crimson_stem_side", "stripped_crimson_stem_top": "huge_fungus/stripped_crimson_stem_top",
    "warped_planks": "huge_fungus/warped_planks", "warped_trapdoor": "huge_fungus/warped_trapdoor",
    "warped_door_bottom": "huge_fungus/warped_door_lower", "warped_door_top": "huge_fungus/warped_door_top",
    "stripped_warped_stem": "huge_fungus/stripped_warped_stem_side", "stripped_warped_stem_top": "huge_fungus/stripped_warped_stem_top",
    "sandstone": "sandstone_normal", "sandstone_top": "sandstone_top", "sandstone_bottom": "sandstone_bottom",
    "chiseled_sandstone": "sandstone_carved", "cut_sandstone": "sandstone_smooth",
    "red_sandstone": "red_sandstone_normal", "red_sandstone_top": "red_sandstone_top", "red_sandstone_bottom": "red_sandstone_bottom",
    "chiseled_red_sandstone": "red_sandstone_carved", "cut_red_sandstone": "red_sandstone_smooth",
    "chiseled_deepslate": "deepslate/chiseled_deepslate", "polished_blackstone": "polished_blackstone",
    "chiseled_tuff": "chiseled_tuff", "chiseled_tuff_top": "chiseled_tuff_top", "chiseled_tuff_bricks": "chiseled_tuff_bricks",
    "chiseled_tuff_bricks_top": "chiseled_tuff_bricks_top", "polished_tuff": "polished_tuff", "tuff": "tuff", "tuff_bricks": "tuff_bricks",
    "stone": "stone", "sand": "sand", "red_sand": "red_sand", "ice": "ice", "packed_ice": "ice_packed", "quartz_pillar": "quartz_block_lines",
    "hay_block_side": "hay_block_side", "hay_block_top": "hay_block_top", "mushroom_block_inside": "mushroom_block_inside",
    "tnt_side": "tnt_side", "tnt_top": "tnt_top", "tnt_bottom": "tnt_bottom", "pale_oak_sapling": "pale_oak_sapling",
    "cornflower": "flower_cornflower", "poppy": "flower_rose", "oxeye_daisy": "flower_oxeye_daisy",
}
# Leaves have a second, solid texture for players without fancy graphics
LEAVES = {"cherry_leaves": "cherry_leaves", "pale_oak_leaves": "pale_oak_leaves", "dark_oak_leaves": "big_oak_leaves"}
# Bedrock texture name -> Java block whose random variants it shows
VARIANTS = {
    "flattened_redsandstone": "red_sandstone", "smooth_sandstone": "smooth_sandstone", "smooth_sandstone_slab": "smooth_sandstone_slab",
    "smooth_red_sandstone": "smooth_red_sandstone", "smooth_red_sandstone_slab": "smooth_red_sandstone_slab",
    "flattened_purpur_block": "purpur_block", "purpur_pillar_side": "purpur_pillar", "purpur_pillar_top": "purpur_pillar",
    "resin_bricks": "resin_bricks",
}
# Blocks that look like something else on the server, with the properties their looks depend on
FACING = {"facing": ["north", "south", "west", "east"]}
SHAPES = {
    "beehive": {**FACING, "honey_level": list("012345")},
    "birch_sapling": {}, "brewing_stand": {}, "brown_mushroom": {}, "red_mushroom": {}, "bush": {}, "crafting_table": {}, "dandelion": {},
    "dead_brain_coral": {}, "dead_bubble_coral": {}, "dead_fire_coral": {}, "dead_horn_coral": {}, "dead_tube_coral": {},
    "dead_brain_coral_fan": {}, "dead_tube_coral_fan": {},
    "dead_brain_coral_wall_fan": {**FACING, "waterlogged": ["true", "false"]},
    "dead_tube_coral_wall_fan": {**FACING, "waterlogged": ["true", "false"]},
    "leaf_litter": {**FACING, "segment_amount": list("1234")}, "lily_pad": {},
    "sunflower": {"half": ["upper", "lower"]}, "tnt": {}, "wildflowers": {**FACING, "flower_amount": list("1234")},
    "red_concrete": {}, "orange_concrete": {}, "yellow_concrete": {}, "white_concrete": {},
}
# Bedrock refuses block shapes that are larger
LARGEST = 30


def matches(when, state):
    if "OR" in when:
        return any(matches(part, state) for part in when["OR"])
    if "AND" in when:
        return all(matches(part, state) for part in when["AND"])
    # A property that SHAPES leaves out does not change the look, so any of its values will do
    return all(name not in state or state[name] in str(value).split("|") for name, value in when.items())


def models_of(blockstate, state):
    """Models of a state with their turn around y. Bedrock has no random shapes, so the most common one is used."""
    choices = []
    for key, value in blockstate.get("variants", {}).items():
        if matches(dict(part.split("=") for part in key.split(",")) if key else {}, state):
            choices.append(value)
            break
    for part in blockstate.get("multipart", []):
        if matches(part.get("when", {}), state):
            choices.append(part["apply"])
    models = []
    for choice in choices:
        if isinstance(choice, list):
            choice = max(choice, key=lambda model: model.get("weight", 1))
        entry = (choice["model"], choice.get("y", 0))
        if entry not in models:
            models.append(entry)
    return models


class Blocks:
    def __init__(self, pack):
        self.pack = pack
        self.files = {}
        self.textures = {}
        self.mappings = {}
        self.notes = []
        self.geometries = {}

    def texture(self, key):
        """Adds a texture to the pack and returns its Bedrock name."""
        name = key.removeprefix("minecraft:").replace("erethon:", "").removeprefix("block/").replace("/", "_").lower()
        name = f"erethon.{'own' if key.startswith('erethon:') else 'java'}.{name}"
        if name not in self.textures:
            image = self.pack.texture(key)
            if image is None:
                return None
            path = f"textures/blocks/erethon/{name.removeprefix('erethon.')}"
            self.files[path + ".png"] = png(image)
            self.textures[name] = {"textures": path}
        return name

    def convert(self):
        for java, bedrock in SAME_TEXTURE.items():
            if self.pack.is_own(f"block/{java}"):
                self.files[f"textures/blocks/{bedrock}.png"] = png(self.pack.texture(f"block/{java}"))
            else:
                self.notes.append(f"block/{java} is no longer in the pack")
        for java, bedrock in LEAVES.items():
            if not self.pack.is_own(f"block/{java}"):
                continue
            image = self.pack.texture(f"block/{java}")
            visible = [pixel for pixel in image.getdata() if pixel[3] > 127]
            shadow = tuple(sum(pixel[i] for pixel in visible) // (2 * len(visible)) for i in range(3))
            solid = image.copy()
            solid.putdata([(*(pixel[:3] if pixel[3] > 127 else shadow), 255) for pixel in image.getdata()])
            path = f"textures/blocks/erethon/{java}"
            self.files[f"{path}.png"], self.files[f"{path}_solid.png"] = png(image), png(solid)
            self.textures[bedrock] = {"textures": [path, f"{path}_solid"]}
        for bedrock, java in VARIANTS.items():
            self.variants(bedrock, java)
        for java, properties in SHAPES.items():
            self.shape(java, properties)

    def variants(self, bedrock, java):
        blockstate = self.pack.json(java, "blockstates")
        choices = next(iter(blockstate["variants"].values()))
        weights = {}
        for choice in choices if isinstance(choices, list) else [choices]:
            textures = self.pack.model(choice["model"])["textures"]
            texture = next(textures[name] for name in ("side", "all", "north", *textures) if textures.get(name))
            path = self.textures[self.texture(texture)]["textures"]
            weights[path] = weights.get(path, 0) + choice.get("weight", 1)
        if len(weights) == 1:
            self.textures[bedrock] = {"textures": next(iter(weights))}
        else:
            self.textures[bedrock] = {"textures": {"variations": [{"path": path, "weight": weight} for path, weight in weights.items()]}}

    def shape(self, java, properties):
        blockstate = self.pack.json(java, "blockstates")
        names = sorted(properties)
        states = {}
        for values in itertools.product(*(properties[name] for name in names)):
            state = dict(zip(names, values))
            look = self.look(java, models_of(blockstate, state))
            if look is None:
                self.notes.append(f"{java} has a model without shape or texture")
                return
            states[",".join(f"{name}={value}" for name, value in state.items())] = look
        entry = {"name": f"erethon_{java}", "included_in_creative_inventory": False, "only_override_states": False, **next(iter(states.values()))}
        if names:
            entry["state_overrides"] = states
        self.mappings[f"minecraft:{java}"] = entry

    def look(self, java, parts):
        models = [(self.pack.model(key), turn) for key, turn in parts]
        if not models or any(model is None or not model["elements"] for model, _ in models):
            return None
        materials = {}

        def place(key):
            name = self.texture(key)
            if name is None:
                raise LookupError(key)
            return 0, {"material_instance": materials.setdefault(name, f"m{len(materials)}")}

        low, high = extent([model for model, _ in models])
        reach = max(abs(low[0]), abs(high[0]), abs(low[2]), abs(high[2])) * 2
        scale = min(1.0, LARGEST / max(reach, high[1], high[1] - low[1]))
        try:
            bones = [{"name": f"part{i}", "pivot": [0, 0, 0], **({"rotation": [0, turn, 0]} if turn else {}),
                      "cubes": bedrock_cubes(model, place, scale)} for i, (model, turn) in enumerate(models)]
        except LookupError as missing:
            self.notes.append(f"{java} uses the missing texture {missing}")
            return None
        full = len(models) == 1 and [(e["from"], e["to"]) for e in models[0][0]["elements"]] == [([0, 0, 0], [16, 16, 16])] and len(materials) == 1
        if full:
            geometry = "minecraft:geometry.full_block"
        else:
            geometry = self.geometry(java, bones)
        shaded = all(element.get("shade", True) for model, _ in models for element in model["elements"])
        instances = {instance: self.material(name, shaded) for name, instance in materials.items()}
        look = {"geometry": geometry, "material_instances": {"*": next(iter(instances.values())), **({} if full else instances)}}
        if not full:
            look["light_dampening"] = 0
        return look

    @staticmethod
    def material(texture, shaded):
        return {"texture": texture, "render_method": "alpha_test", "face_dimming": shaded, "ambient_occlusion": shaded}

    def geometry(self, java, bones):
        key = str(bones)
        if key not in self.geometries:
            name = f"geometry.erethon.{java}_{len(self.geometries)}"
            self.geometries[key] = name
            self.files[f"models/blocks/erethon/{name.removeprefix('geometry.erethon.')}.geo.json"] = {
                "format_version": "1.21.0", "minecraft:geometry": [{
                    "description": {"identifier": name, "texture_width": 16, "texture_height": 16,
                                    "visible_bounds_width": 4, "visible_bounds_height": 4, "visible_bounds_offset": [0, 1, 0]},
                    "bones": bones}]}
        return self.geometries[key]
