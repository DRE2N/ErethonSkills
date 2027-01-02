"""Draws the highlighted icons of the skills that can be pressed again: python tools/recast_icons.py (from the Hecate folder)

The symbol lights up, the ground glows and a light runs around the rim. Skills are found by their Recastable interface.
"""
import json
from pathlib import Path

import numpy as np
from PIL import Image, ImageFilter

HECATE = Path(__file__).resolve().parents[1]
ASSETS = HECATE / "src/main/combat-hud-pack/assets/erethon"
SPELLS = HECATE.parent / "SpellbookSpells/src/main/java"
FRAMES = 16
GOLD, WHITE = np.array([255, 205, 95.]), np.array([255, 250, 228.])


def blur(mask, radius):
    return np.asarray(Image.fromarray((mask * 255).astype("uint8")).filter(ImageFilter.GaussianBlur(radius)), float) / 255


def frames(icon):
    pixels = np.asarray(icon.convert("RGBA"), float)
    color, alpha = pixels[..., :3], pixels[..., 3] / 255
    inside = np.asarray(Image.fromarray(((alpha > .5) * 255).astype("uint8")).filter(ImageFilter.MinFilter(9)), float) / 255
    rim = alpha * (1 - inside)
    light = color.max(2)
    symbol = np.clip((light - 95) / 90, 0, 1) * inside
    y, x = np.mgrid[:64, :64] - 31.5
    angle, distance = np.arctan2(y, x), np.hypot(x, y)
    for frame in range(FRAMES):
        turn = frame / FRAMES
        pulse = .5 - .5 * np.cos(2 * np.pi * turn)
        ground = np.clip(1 - distance / 32, 0, 1)[..., None] * GOLD * (.42 + .22 * pulse)
        out = color * .9 + ground * inside[..., None]
        halo = blur(symbol, 2.2)[..., None] * inside[..., None]
        out += GOLD * halo * (.45 + .3 * pulse)
        out = out * (1 - symbol[..., None]) + WHITE * symbol[..., None]
        # Two lights on opposite sides
        run = np.maximum(np.cos(angle - np.pi * turn), -np.cos(angle - np.pi * turn)) ** 10
        edge = GOLD * .85 + (WHITE - GOLD * .85) * run[..., None]
        out = out * (1 - rim[..., None]) + edge * rim[..., None]
        yield Image.fromarray(np.dstack([np.clip(out, 0, 255), alpha * 255]).astype("uint8"), "RGBA")


def write(path, content):
    path.write_text(json.dumps(content, indent=2) + "\n", encoding="utf-8")


for source in sorted(SPELLS.rglob("*.java")):
    text = source.read_text(encoding="utf-8")
    name = source.stem.lower()
    # Skills that share their class name with another one have their discipline in front.
    if (ASSETS / f"textures/item/spellbook_icon/{source.parent.name}{name}.png").exists():
        name = source.parent.name + name
    icon = ASSETS / f"textures/item/spellbook_icon/{name}.png"
    if "Recast recastState()" not in text or source.stem == "Recastable":
        continue
    if not icon.exists():
        print("No icon for", source.relative_to(SPELLS))
        continue
    strip = Image.new("RGBA", (64, 64 * FRAMES))
    for index, frame in enumerate(frames(Image.open(icon))):
        strip.paste(frame, (0, 64 * index))
    target = icon.with_name(f"{name}_recast.png")
    strip.save(target, optimize=True)
    write(target.with_name(target.name + ".mcmeta"), {"animation": {"frametime": 2, "interpolate": True}})
    write(ASSETS / f"models/item/spellbook_icon/{name}_recast.json",
          {"parent": "minecraft:item/generated", "textures": {"layer0": f"erethon:item/spellbook_icon/{name}_recast"}})
    write(ASSETS / f"items/spellbook_icon_{name}_recast.json",
          {"model": {"type": "minecraft:model", "model": f"erethon:item/spellbook_icon/{name}_recast"}})
    print(name)
