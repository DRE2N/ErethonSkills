"""Builds what Geyser needs to show the server's look to Bedrock players: a Bedrock resource pack and the mappings for it.

    python tools/bedrock-pack/build.py [--pack <Java pack>] [--client <client jar>] [--plugins <folder>] [--geyser <Geyser folder>]

It holds the spell icons of the combat hotbar, the block textures and custom blocks (blocks.py), and the menu icons and weapons
(items.py). Blocks and items come from the finished Java pack that Hecate merges. Needs Pillow and NumPy, and a Minecraft client for
the vanilla models. Run it again after the Java pack, icons, items or cooldowns change, then restart Geyser.

Bedrock only sweeps a cooldown over items that name the cooldown's group. The server uses the dye of the hotbar slot as the
group, so every spell gets one Bedrock item per slot.
"""
import argparse
import hashlib
import io
import json
import os
import re
import uuid
import zipfile
from pathlib import Path

from blocks import Blocks
from items import Items
from javapack import JavaPack

HECATE = Path(__file__).resolve().parents[2]
WORKSPACE = HECATE.parents[2]
ASSETS = HECATE / "src/main/combat-hud-pack/assets/erethon"
STATICS = HECATE / "src/main/java/de/erethon/hecate/casting/CastingStatics.java"
PREFIX = "spellbook_icon_"
# Bedrock recognises the pack by these
PACK_ID = str(uuid.uuid5(uuid.NAMESPACE_DNS, "bedrock-pack.erethon.de"))
MODULE_ID = str(uuid.uuid5(uuid.NAMESPACE_DNS, "bedrock-pack-resources.erethon.de"))


def slot_dyes():
    dyes = re.findall(r"Material\.([A-Z_]+_DYE)", STATICS.read_text(encoding="utf-8"))
    if len(dyes) != 9:
        raise SystemExit(f"Expected 9 slot dyes in {STATICS}, found {len(dyes)}")
    return [dye.lower() for dye in dyes]


def cooldowns(folder):
    found = {}
    for file in folder.rglob("*.yml"):
        match = re.search(r"^cooldown:\s*([\d.]+)", file.read_text(encoding="utf-8"), re.M)
        found[file.stem.lower()] = float(match[1]) if match else 0
    if not found:
        raise SystemExit(f"No spells in {folder}")
    return found


def icon_texture(spell):
    item = json.loads((ASSETS / f"items/{PREFIX}{spell}.json").read_text(encoding="utf-8"))
    model = item["model"]["model"].removeprefix("erethon:")
    texture = json.loads((ASSETS / f"models/{model}.json").read_text(encoding="utf-8"))["textures"]["layer0"]
    return ASSETS / f"textures/{texture.removeprefix('erethon:')}.png"


def first_frame(texture):
    """Animated icons stand still on Bedrock."""
    if not texture.with_name(texture.name + ".mcmeta").exists():
        return texture.read_bytes()
    from PIL import Image
    image = Image.open(texture)
    still = io.BytesIO()
    image.crop((0, 0, image.width, image.width)).save(still, "PNG")
    return still.getvalue()


def definition(model, identifier, icon, dye, seconds):
    return {
        "type": "definition",
        "model": model,
        "bedrock_identifier": identifier,
        "bedrock_options": {"icon": icon, "allow_offhand": False, "display_handheld": False},
        "components": {"minecraft:use_cooldown": {"seconds": seconds, "cooldown_group": f"minecraft:{dye}"}},
    }


def newest(files, what):
    found = sorted(files, key=lambda file: file.stat().st_mtime)
    if not found:
        raise SystemExit(f"No {what} found")
    return found[-1]


def transparent_png():
    from io import BytesIO
    from PIL import Image
    out = BytesIO()
    Image.new("RGBA", (16, 16)).save(out, "PNG")
    return out.getvalue()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--plugins", type=Path, default=WORKSPACE / "server/plugins")
    parser.add_argument("--pack", type=Path)
    parser.add_argument("--client", type=Path)
    parser.add_argument("--geyser", type=Path, default=WORKSPACE / "server/geyser")
    args = parser.parse_args()
    client = args.client or newest((Path(os.environ.get("APPDATA", "")) / ".minecraft/versions").glob("*/*.jar"), "Minecraft client")
    java = JavaPack(args.pack or newest((args.plugins / "Hecate/resource-pack-cache").glob("merged-*.zip"), "merged Java pack"), client)

    *dyes, empty_dye = slot_dyes()
    seconds = cooldowns(args.plugins / "Spellbook/spells")
    spells = sorted(file.stem.removeprefix(PREFIX) for file in (ASSETS / "items").glob(f"{PREFIX}*.json"))

    files = {"textures/items/erethon/empty.png": transparent_png()}
    textures = {"erethon.empty": {"textures": "textures/items/erethon/empty"}}
    items = {f"minecraft:{dye}": [] for dye in (*dyes, empty_dye)}
    for spell in spells:
        icon = f"erethon.spell.{spell}"
        files[f"textures/items/erethon/{spell}.png"] = first_frame(icon_texture(spell))
        textures[icon] = {"textures": f"textures/items/erethon/{spell}"}
        for slot, dye in enumerate(dyes):
            items[f"minecraft:{dye}"].append(definition(f"erethon:{PREFIX}{spell}", f"erethon:{spell}_{slot}", icon, dye,
                                                        seconds.get(spell.removesuffix("_recast")) or 1))
    items[f"minecraft:{empty_dye}"].append(definition("minecraft:air", "erethon:empty_slot", "erethon.empty", empty_dye, 1))
    converted = Items(java, args.plugins / "Hephaestus/items")
    converted.convert()
    blocks = Blocks(java)
    blocks.convert()
    files |= converted.files | blocks.files
    textures |= converted.icons
    for item, definitions in converted.mappings.items():
        items.setdefault(item, []).extend(definitions)
    for colours in ("grass", "foliage", "dry_foliage"):
        if java.is_own(f"colormap/{colours}"):
            files[f"textures/colormap/{colours}.png"] = java.read(f"assets/minecraft/textures/colormap/{colours}.png")
    files["textures/terrain_texture.json"] = {"resource_pack_name": "erethon", "texture_name": "atlas.terrain", "padding": 8,
                                               "num_mip_levels": 4, "texture_data": blocks.textures}
    files["textures/item_texture.json"] = json.dumps(
        {"resource_pack_name": "erethon", "texture_name": "atlas.items", "texture_data": textures}, indent=1).encode()

    files = {name: data if isinstance(data, bytes) else json.dumps(data).encode() for name, data in files.items()}
    # Clients keep a pack until its version changes
    digest = hashlib.sha256(b"".join(name.encode() + files[name] for name in sorted(files))).digest()
    version = [1, digest[0], int.from_bytes(digest[1:3], "big")]
    files["manifest.json"] = json.dumps({
        "format_version": 2,
        "header": {"name": "Erethon", "description": "Erethon", "uuid": PACK_ID, "version": version, "min_engine_version": [1, 21, 0]},
        "modules": [{"type": "resources", "uuid": MODULE_ID, "version": version}],
    }, indent=1).encode()

    pack = args.geyser / "packs/Erethon.mcpack"
    mappings = args.geyser / "custom_mappings/erethon-spells.json"
    pack.parent.mkdir(parents=True, exist_ok=True)
    mappings.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(pack, "w", zipfile.ZIP_DEFLATED) as out:
        for name in sorted(files):
            out.writestr(zipfile.ZipInfo(name, (2026, 1, 1, 0, 0, 0)), files[name], zipfile.ZIP_DEFLATED)
    mappings.write_text(json.dumps({"format_version": 2, "items": items}, indent=1), encoding="utf-8")
    (mappings.parent / "erethon-blocks.json").write_text(json.dumps({"format_version": 1, "blocks": blocks.mappings}, indent=1), encoding="utf-8")

    missing = sorted(set(seconds) - set(spells))
    print(f"{len(spells)} icons, {sum(map(len, items.values()))} items, pack {'.'.join(map(str, version))}, {pack.stat().st_size // 1024} KiB")
    print(f"{len(blocks.mappings)} custom blocks, {len(blocks.textures)} new block textures, {len(converted.icons)} item icons")
    for note in blocks.notes:
        print("Block:", note)
    if converted.missing:
        print("Items without a model in the Java pack:", ", ".join(sorted(converted.missing)))
    if missing:
        print("Spells without an icon:", ", ".join(missing))


if __name__ == "__main__":
    main()
