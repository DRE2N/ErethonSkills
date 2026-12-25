"""Draws the bar under the nameplate of a boss and the health bar of bosses at the top of the screen.

Run: python boss_bars.py
"""
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter

FONT = Path(__file__).parent.parent / "src/main/combat-hud-pack/assets/hecate/textures/font"
INK, EDGE, TRIM = (27, 23, 31, 255), (113, 97, 103, 255), (170, 137, 114, 255)
STEPS = 20


def overhead():
    """21 steps of the bar that is still to break, then 21 of the time it stays broken."""
    old = Image.open(FONT / "combat_overhead.png").convert("RGBA")
    width = old.width // 22
    sheet = Image.new("RGBA", (width * (STEPS + 1), 18))
    for row, colors in enumerate((((150, 224, 255), (62, 164, 226), (30, 104, 168)), ((255, 240, 176), (240, 184, 72), (176, 116, 32)))):
        for step in range(STEPS + 1):
            cell = Image.new("RGBA", (width, 9))
            pen = ImageDraw.Draw(cell)
            pen.rectangle((0, 1, width - 1, 6), INK, TRIM if row else EDGE)
            filled = round((width - 4) * step / STEPS)
            for y, color in zip((2, 3, 4, 5), (colors[0], colors[1], colors[1], colors[2])):
                if filled:
                    pen.line((2, y, 1 + filled, y), color + (255,))
            sheet.paste(cell, (width * step, 9 * row))
    sheet.save(FONT / "combat_breakbar.png")


# The frame is cut into tiles, because the client drops glyphs wider than its atlas. Everything is drawn at four times
# its size on screen.
TILES, TILE, HEIGHT, SCALE = 4, 50, 16, 4
LEFT, RIGHT, TOP, BOTTOM = 10, 190, 3, 9


def frame():
    fine = 4
    size = (TILES * TILE * SCALE, HEIGHT * SCALE)
    big = Image.new("RGBA", (size[0] * fine, size[1] * fine))
    pen = ImageDraw.Draw(big)
    u = SCALE * fine

    def plate(grow, color):
        middle = (TOP + BOTTOM) / 2 * u
        half = ((BOTTOM - TOP) / 2 + grow) * u
        left, right = (LEFT - grow) * u, (RIGHT + grow) * u
        pen.polygon([(left - half * .9, middle), (left, middle - half), (right, middle - half), (right + half * .9, middle),
                     (right, middle + half), (left, middle + half)], color)

    plate(1.6, (14, 12, 18, 150))
    plate(1.0, (122, 84, 40, 255))
    plate(.75, (236, 196, 122, 255))
    plate(.4, (150, 106, 52, 255))
    plate(.15, (22, 17, 24, 255))
    for x in (LEFT - 5.2, RIGHT + 5.2):
        middle = (TOP + BOTTOM) / 2
        for reach, color in ((3.4, (60, 38, 20, 255)), (3.0, (236, 196, 122, 255)), (2.2, (110, 30, 34, 255)), (1.4, (232, 84, 78, 255))):
            pen.polygon([((x - reach) * u, middle * u), (x * u, (middle - reach) * u), ((x + reach) * u, middle * u), (x * u, (middle + reach) * u)], color)
    art = big.resize(size, Image.LANCZOS)
    # Every tile has to end with a visible column, otherwise the client makes it narrower.
    for tile in range(TILES):
        x = (tile + 1) * TILE * SCALE - 1
        if art.crop((x, 0, x + 1, size[1])).getbbox() is None:
            art.putpixel((x, size[1] // 2), (0, 0, 0, 1))
    art.save(FONT / "boss_frame.png")


def fill():
    """Pieces as wide as the powers of two, below each other: red while it fights, gold while it is broken."""
    for name, stops in (("boss_fill", ((255, 140, 116), (214, 58, 56), (128, 24, 38))), ("boss_fill_broken", ((255, 246, 200), (246, 190, 82), (178, 112, 32)))):
        column = Image.new("RGBA", (1, HEIGHT * SCALE))
        top, bottom = TOP * SCALE + 1, BOTTOM * SCALE - 1
        for y in range(top, bottom):
            t = (y - top) / (bottom - 1 - top)
            a, b, share = (stops[0], stops[1], t / .4) if t < .4 else (stops[1], stops[2], (t - .4) / .6)
            column.putpixel((0, y), tuple(round(p + (q - p) * share) for p, q in zip(a, b)) + (255,))
        for bit in range(6):
            column.resize(((1 << bit) * SCALE, HEIGHT * SCALE), Image.NEAREST).save(FONT / f"{name}_{1 << bit}.png")


overhead()
frame()
fill()
