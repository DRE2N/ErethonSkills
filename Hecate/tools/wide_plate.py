"""Widens the plate of the combat HUD for disciplines with an offhand item: python tools/wide_plate.py (from the Hecate folder)

The client draws the offhand slot next to the hotbar, a bit outside of the normal plate. Run this again when combat_frame.png changes.
"""
from pathlib import Path

import numpy as np
from PIL import Image

FONT = Path(__file__).resolve().parents[1] / "src/main/combat-hud-pack/assets/hecate/textures/font"
TILES, STAGES, HEIGHT = 4, 7, 200
# Added on each side, in texels: half of it on either side of the small diamond.
CUTS, ADDED = (31, 84), 16

plate = np.asarray(Image.open(FONT / "combat_frame.png").convert("RGBA"), float)
width = plate.shape[1]
noise = np.random.default_rng(7).normal(0, 1, (plate.shape[0], ADDED, 1))
parts, last = [], 0
for cut in (*CUTS, *(width - cut for cut in reversed(CUTS))):
    share = np.linspace(0, 1, ADDED)[None, :, None]
    left, right = plate[:, cut - 1:cut], plate[:, cut:cut + 1]
    grown = left * (1 - share) + right * share
    grown[..., :3] = np.where(grown[..., 3:] > 0, grown[..., :3] + noise, 0)
    parts += [plate[:, last:cut], grown]
    last = cut
wide = np.clip(np.hstack([*parts, plate[:, last:]]), 0, 255).round().astype("uint8")
# The client measures a glyph by its last visible column, so an empty one gets a texel nobody sees.
tile = wide.shape[1] // TILES
for stage in range(STAGES):
    for column in range(tile - 1, wide.shape[1], tile):
        cells = wide[stage * HEIGHT:(stage + 1) * HEIGHT, column]
        if not cells[:, 3].any():
            cells[-1] = (0, 0, 0, 1)
Image.fromarray(wide, "RGBA").save(FONT / "combat_frame_wide.png", optimize=True)

charge = np.full((60, wide.shape[1] // 4, 4), (0, 0, 0, 250), "uint8")
charge[[0, 0, -1, -1], [0, -1, 0, -1]] = (215, 7, 8, 253)
Image.fromarray(charge, "RGBA").save(FONT / "combat_live_charge_wide.png", optimize=True)
print(wide.shape[1] // 4, "pixels wide")
