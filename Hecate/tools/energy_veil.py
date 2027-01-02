"""Draws the grey film over skills without enough energy: python tools/energy_veil.py (from the Hecate folder)

It has the shape of a closed socket. Run this again when combat_sockets.png changes.
"""
from pathlib import Path

import numpy as np
from PIL import Image

FONT = Path(__file__).resolve().parents[1] / "src/main/combat-hud-pack/assets/hecate/textures/font"
WIDTH = 72
GREY, STRENGTH = (62, 65, 70), 0.5

socket = np.asarray(Image.open(FONT / "combat_sockets.png").convert("RGBA"))[:, :WIDTH]
veil = np.zeros_like(socket)
veil[..., :3] = GREY
veil[..., 3] = (socket[..., 3] * STRENGTH).round()
# The client measures a glyph by its last visible column. The texel for that is one nobody sees.
veil[0, -1, 3] = max(veil[0, -1, 3], 1)
veil[1:, -1, 3] = np.where(socket[1:, -1, 3] > 0, veil[1:, -1, 3], 0)
Image.fromarray(veil).save(FONT / "combat_veil.png", optimize=True)
