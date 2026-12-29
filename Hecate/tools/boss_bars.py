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
# The bar below it, which shows how far a boss is from being broken.
BREAK_TILES, BREAK_TILE, BREAK_LEFT, BREAK_RIGHT, BREAK_TOP, BREAK_BOTTOM = 3, 40, 10, 110, 5, 8


def close_tiles(art, tiles, tile_width):
    """Every tile has to end with a visible column, otherwise the client makes it narrower."""
    for tile in range(tiles):
        x = (tile + 1) * tile_width * SCALE - 1
        if art.crop((x, 0, x + 1, art.height)).getbbox() is None:
            art.putpixel((x, art.height // 2), (0, 0, 0, 1))


def frame(name, tiles, tile_width, left_end, right_end, top, bottom, gem):
    fine = 4
    size = (tiles * tile_width * SCALE, HEIGHT * SCALE)
    big = Image.new("RGBA", (size[0] * fine, size[1] * fine))
    pen = ImageDraw.Draw(big)
    u = SCALE * fine
    size_of_gem = (bottom - top) / (BOTTOM - TOP) * .4 + .6

    def plate(grow, color):
        middle = (top + bottom) / 2 * u
        half = ((bottom - top) / 2 + grow) * u
        left, right = (left_end - grow) * u, (right_end + grow) * u
        pen.polygon([(left - half * .9, middle), (left, middle - half), (right, middle - half), (right + half * .9, middle),
                     (right, middle + half), (left, middle + half)], color)

    plate(1.6, (14, 12, 18, 150))
    plate(1.0, (122, 84, 40, 255))
    plate(.75, (236, 196, 122, 255))
    plate(.4, (150, 106, 52, 255))
    plate(.15, (22, 17, 24, 255))
    for x in (left_end - 5.2 * size_of_gem, right_end + 5.2 * size_of_gem):
        middle = (top + bottom) / 2
        for reach, color in ((3.4, (60, 38, 20, 255)), (3.0, (236, 196, 122, 255)), (2.2, gem[0]), (1.4, gem[1])):
            reach *= size_of_gem
            pen.polygon([((x - reach) * u, middle * u), (x * u, (middle - reach) * u), ((x + reach) * u, middle * u), (x * u, (middle + reach) * u)], color)
    art = big.resize(size, Image.LANCZOS)
    close_tiles(art, tiles, tile_width)
    art.save(FONT / f"{name}.png")


def fill(top_end, bottom_end, colors):
    """Pieces as wide as the powers of two, below each other: one for each color."""
    for name, stops in colors:
        column = Image.new("RGBA", (1, HEIGHT * SCALE))
        top, bottom = top_end * SCALE + 1, bottom_end * SCALE - 1
        for y in range(top, bottom):
            t = (y - top) / (bottom - 1 - top)
            a, b, share = (stops[0], stops[1], t / .4) if t < .4 else (stops[1], stops[2], (t - .4) / .6)
            column.putpixel((0, y), tuple(round(p + (q - p) * share) for p, q in zip(a, b)) + (255,))
        for bit in range(6):
            column.resize(((1 << bit) * SCALE, HEIGHT * SCALE), Image.NEAREST).save(FONT / f"{name}_{1 << bit}.png")


# The bar for what is about to happen: a needle with an eye in the middle, towards which the fill draws together.
OMEN_TILES, OMEN_TILE, OMEN_LEFT, OMEN_RIGHT, OMEN_TOP, OMEN_BOTTOM = 4, 40, 14, 146, 6, 10
OMEN_EYES = ((96, 10, 22), (226, 40, 52), (255, 176, 150)), ((14, 56, 100), (82, 176, 236), (224, 248, 255)), ((120, 74, 16), (246, 190, 82), (255, 250, 220)), ((40, 8, 74), (246, 238, 220), (176, 84, 255))

DEADLY = 3


def omen_frame():
    u = SCALE * 4
    big = Image.new("RGBA", (OMEN_TILES * OMEN_TILE * u, HEIGHT * u))
    pen = ImageDraw.Draw(big)
    middle, half = (OMEN_TOP + OMEN_BOTTOM) / 2, (OMEN_BOTTOM - OMEN_TOP) / 2

    def needle(grow, point, color):
        top, bottom, left, right = middle - half - grow, middle + half + grow, OMEN_LEFT - grow, OMEN_RIGHT + grow
        pen.polygon([(x * u, y * u) for x, y in ((left - point, middle), (left, top), (right, top), (right + point, middle), (right, bottom), (left, bottom))], color)

    needle(1.5, 12, (10, 8, 14, 150))
    needle(1.0, 11, (78, 66, 80, 255))
    needle(.7, 10, (206, 198, 210, 255))
    needle(.4, 7, (112, 98, 114, 255))
    needle(.1, 3, (24, 12, 20, 255))
    # Thread wound around both ends.
    for end, way in ((OMEN_LEFT, -1), (OMEN_RIGHT, 1)):
        for turn in range(3):
            x, reach = end + way * (2 + turn * 2), 3 - turn * .6
            pen.line(((x - .7) * u, (middle + reach) * u, (x + .7) * u, (middle - reach) * u), (70, 6, 18, 255), round(1.5 * u))
            pen.line(((x - .7) * u, (middle + reach) * u, (x + .7) * u, (middle - reach) * u), (214, 40, 54, 255), round(.8 * u))
    art = big.resize((big.width // 4, big.height // 4), Image.LANCZOS)
    close_tiles(art, OMEN_TILES, OMEN_TILE)
    art.save(FONT / "omen_frame.png")


def omen_eyes():
    u = SCALE * 4
    big = Image.new("RGBA", (len(OMEN_EYES) * HEIGHT * u, HEIGHT * u))
    pen = ImageDraw.Draw(big)
    for eye, (dark, color, light) in enumerate(OMEN_EYES):
        x, y = (eye + .5) * HEIGHT, HEIGHT / 2
        for wide, high, tone in ((7.6, 6.4, (10, 8, 14, 170)), (7, 5.8, (78, 66, 80, 255)), (6.4, 5.2, (206, 198, 210, 255)), (5.5, 4.3, (20, 10, 18, 255)), (4.8, 3.6, dark + (255,)), (3.3, 3, color + (255,))):
            pen.polygon([((x - wide) * u, y * u), (x * u, (y - high) * u), ((x + wide) * u, y * u), (x * u, (y + high) * u)], tone)
        if eye == DEADLY:
            # A skull with glowing holes instead of the eye.
            pen.polygon([(x * u - 3.3 * u, y * u), (x * u, (y - 3) * u), (x * u + 3.3 * u, y * u), (x * u, (y + 3) * u)], dark + (255,))
            pen.ellipse(((x - 2.6) * u, (y - 3.1) * u, (x + 2.6) * u, (y + 1.5) * u), color + (255,))
            pen.rounded_rectangle(((x - 1.4) * u, (y + .4) * u, (x + 1.4) * u, (y + 2.9) * u), round(.4 * u), color + (255,))
            for side in (-1, 1):
                pen.ellipse(((x + side * 1.15 - .75) * u, (y - 1.2) * u, (x + side * 1.15 + .75) * u, (y + .5) * u), (22, 4, 40, 255))
                pen.ellipse(((x + side * 1.15 - .3) * u, (y - .7) * u, (x + side * 1.15 + .3) * u, (y - .1) * u), light + (255,))
                pen.line(((x + side * .5) * u, (y + 1.7) * u, (x + side * .5) * u, (y + 2.9) * u), (22, 4, 40, 255), round(.3 * u))
            continue
        pen.ellipse(((x - .7) * u, (y - 2.2) * u, (x + .7) * u, (y + 2.2) * u), (16, 6, 14, 255))
        pen.ellipse(((x - 1.9) * u, (y - 1.5) * u, (x - .8) * u, (y - .4) * u), light + (255,))
    art = big.resize((big.width // 4, big.height // 4), Image.LANCZOS)
    close_tiles(art, len(OMEN_EYES), HEIGHT)
    art.save(FONT / "omen_eyes.png")


GOLD = (255, 246, 200), (246, 190, 82), (178, 112, 32)

overhead()
frame("boss_frame", TILES, TILE, LEFT, RIGHT, TOP, BOTTOM, ((110, 30, 34, 255), (232, 84, 78, 255)))
fill(TOP, BOTTOM, (("boss_fill", ((255, 140, 116), (214, 58, 56), (128, 24, 38))), ("boss_fill_broken", GOLD)))
frame("boss_break_frame", BREAK_TILES, BREAK_TILE, BREAK_LEFT, BREAK_RIGHT, BREAK_TOP, BREAK_BOTTOM, ((24, 62, 104, 255), (110, 200, 255, 255)))
fill(BREAK_TOP, BREAK_BOTTOM, (("boss_break_fill", ((190, 236, 255), (82, 176, 236), (34, 104, 168))), ("boss_break_fill_broken", GOLD)))
omen_frame()
omen_eyes()
fill(OMEN_TOP, OMEN_BOTTOM, (("omen_fill_danger", ((255, 150, 130), (222, 38, 52), (120, 12, 34))), ("omen_fill_chance", ((214, 244, 255), (82, 176, 236), (30, 96, 160))), ("omen_fill_done", GOLD), ("omen_fill_deadly", ((232, 196, 255), (154, 44, 255), (66, 10, 124)))))
