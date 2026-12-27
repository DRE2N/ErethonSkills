"""Paints the skill tooltip. Run from the Hecate folder: python tools/tooltip_art.py

A sheet of warm ink inside four dry strokes of gold that cross at the corners. Item tooltips come from
Hephaestus and have a coloured stroke behind the name instead. Uses the brushes of the Rhea menus and is seeded.
"""
import json
import sys
from pathlib import Path

import numpy as np
from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "Rhea/theme"))
from brush import noise, stroke  # noqa: E402

SPRITES = Path("src/main/combat-hud-pack/assets/hecate/textures/gui/sprites/tooltip")
S, SIZE, BORDER = 4, 100, 16  # texels per GUI pixel, sprite size and border in GUI pixels. The text starts 12 pixels inside
UMBER, GOLD, SHADE = (32, 23, 17), (206, 156, 78), (84, 54, 24)
rng = np.random.default_rng(61)


def grain(strength):
    texture = noise(rng, SIZE * S, SIZE * S, 3, SIZE * S * .5) - .5 + (noise(rng, SIZE * S, SIZE * S, 2, SIZE * S * .15) - .5) * .5
    return 1 + texture[..., None] * strength


def place(cover, mask, x, y):
    x, y = round(x * S), round(y * S)
    part = (slice(y, y + mask.shape[0]), slice(x, x + mask.shape[1]))
    cover[part] = np.maximum(cover[part], mask)


def line(length, breadth, ends):
    """A thin stroke, painted larger so its bristles stay visible."""
    big = stroke(rng, round(length * S * 2), round(breadth * S * 2), 2.4, .3, (ends[0] / length, ends[1] / length), .2)
    return np.asarray(Image.fromarray(big).resize((round(length * S), round(breadth * S)), Image.BOX))


def sheet():
    cover = np.zeros((SIZE * S, SIZE * S), np.float32)
    for y, height in ((5, 24), (22, 24), (39, 24), (56, 22), (71, 24)):
        left, right = rng.uniform(3, 4.5), rng.uniform(95.5, 97.5)
        mask = stroke(rng, round((right - left) * S), round(height * S), 2.6, .3, (.025, .035), .05)
        place(cover, mask, left, y)
    cover[8 * S:-8 * S, 8 * S:-8 * S] = 1
    # A little warmer in the light at the top
    light = np.linspace(1.3, .8, SIZE * S)[:, None, None]
    return np.array(UMBER, np.float32) / 255 * grain(.35) * light, cover * .97


def frame():
    cover = np.zeros((SIZE * S, SIZE * S), np.float32)
    place(cover, line(92, 1.7, (2, 5)), 4, 7)
    place(cover, line(91, 1.5, (4, 3))[:, ::-1], 5, 91.4)
    place(cover, line(91, 1.6, (2, 4)).T, 7, 4.5)
    place(cover, line(92, 1.5, (4, 2)).T[::-1], 91.4, 4)
    under = np.roll(cover, (3, 3), (0, 1)) * .9
    alpha = cover + under * (1 - cover)
    gold = np.array(GOLD, np.float32) / 255 * grain(.2)
    shade = np.array(SHADE, np.float32) / 255
    rgb = (gold * cover[..., None] + shade * (under * (1 - cover))[..., None]) / np.maximum(alpha, 1e-3)[..., None]
    return rgb, alpha


for name, (rgb, alpha) in (("background", sheet()), ("frame", frame())):
    path = SPRITES / f"spell_{name}.png"
    pixels = (np.clip(np.dstack([rgb, alpha]), 0, 1) * 255 + .5).astype(np.uint8)
    Image.fromarray(pixels, "RGBA").save(path, optimize=True)
    meta = {"gui": {"scaling": {"type": "nine_slice", "width": SIZE, "height": SIZE, "border": BORDER, "stretch_inner": True}}}
    path.with_name(path.name + ".mcmeta").write_text(json.dumps(meta, indent=2) + "\n")
