"""Paints the skill tooltip. Run from the Hecate folder: python tools/tooltip_art.py

A sheet of warm ink inside four dry strokes of gold that cross at the corners. Ultimates have a second line, a stone in
every corner and light that runs along the gold: the client animates the frame by itself. Item tooltips come from
Hephaestus and have a coloured stroke behind the name instead. Uses the brushes of the Rhea menus and is seeded.
Also writes the symbols between the text and the letter widths that SkillTooltip needs to wrap and align it.
"""
import json
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "Rhea/theme"))
from brush import noise, stroke  # noqa: E402

ASSETS = Path("src/main/combat-hud-pack/assets/hecate")
SPRITES = ASSETS / "textures/gui/sprites/tooltip"
S, SIZE, BORDER = 4, 100, 16  # texels per GUI pixel, sprite size and border in GUI pixels. The text starts 12 pixels inside
FRAMES, COLUMNS = 24, 6
BODY, SYMBOL = 10.5, 8  # sizes of the text and its symbols in GUI pixels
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


def ultimate_sheet():
    rgb, cover = sheet()
    y, x = np.mgrid[0:SIZE * S, 0:SIZE * S] / (SIZE * S)
    glow = np.exp(-(y / .42) ** 2) * (1 - .55 * np.abs(x * 2 - 1))
    return rgb * .72 + np.array((96, 20, 14), np.float32) / 255 * glow[..., None] * .62, cover


def stones():
    """A small cut stone where the lines cross."""
    size = SIZE * S
    stone, rim = (Image.new("L", (size, size)) for _ in range(2))
    for x in (6, 93):
        for y in (8, 92):
            for picture, half in ((rim, 4.4), (stone, 2.9)):
                ImageDraw.Draw(picture).polygon([(round((x + dx * half) * S), round((y + dy * half) * S)) for dx, dy in ((0, -1), (1, 0), (0, 1), (-1, 0))], fill=255)
    return [np.asarray(part.filter(ImageFilter.GaussianBlur(.8)), np.float32) / 255 for part in (stone, rim)]


def ultimate_frame():
    """The frame without light, and for every texel where it lies on the way around: 0 to 1, clockwise."""
    rgb, alpha = frame()
    inner = np.zeros_like(alpha)
    for mask, x, y in ((line(82, .9, (3, 4)), 9, 10.2), (line(82, .9, (4, 3))[:, ::-1], 9, 88.9), (line(78, .9, (3, 4)).T, 8.6, 11), (line(78, .9, (4, 3)).T[::-1], 90.2, 11)):
        place(inner, mask, x, y)
    inner *= .55
    stone, rim = stones()
    for part, colour in ((inner, GOLD), (rim, GOLD), (stone, (150, 22, 24))):
        out = part + alpha * (1 - part)
        rgb = (np.array(colour, np.float32) / 255 * grain(.2) * part[..., None] + rgb * (alpha * (1 - part))[..., None]) / np.maximum(out, 1e-3)[..., None]
        alpha = out
    y, x = np.mgrid[0:SIZE * S, 0:SIZE * S] / (SIZE * S) * 2 - 1
    side = np.select([(-y >= np.abs(x)), (x >= np.abs(y)), (y >= np.abs(x))], [(x + 1) / 8, (y + 1) / 8 + .25, (1 - x) / 8 + .5], (1 - y) / 8 + .75)
    return rgb, alpha, side, stone


def animation():
    """Two lights on opposite sides. After half the way each is where the other began, so half a round is a whole loop."""
    rgb, alpha, side, stone = ultimate_frame()
    halo = np.asarray(Image.fromarray((alpha * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(2.2 * S)), np.float32) / 255
    grid = Image.new("RGBA", (COLUMNS * SIZE * S, FRAMES // COLUMNS * SIZE * S))
    for index in range(FRAMES):
        behind = np.mod(index / FRAMES / 2 - side, .5)  # how far the light has passed this texel
        light = np.exp(-behind / .055) + np.exp(-((.5 - behind) / .012) ** 2)
        pulse = .5 + .5 * np.cos(2 * np.pi * index / FRAMES)
        lit = np.clip(rgb * (1 + 1.1 * light[..., None]) + np.array((.42, .3, .13)) * light[..., None], 0, 1)
        lit = lit + stone[..., None] * np.array((.4, .07, .03)) * pulse
        glow = np.clip(halo * light * .5, 0, 1) * (1 - alpha)
        out = alpha + glow
        lit = (lit * alpha[..., None] + np.array((1, .62, .22)) * glow[..., None]) / np.maximum(out, 1e-3)[..., None]
        grid.paste(picture(lit, out), (index % COLUMNS * SIZE * S, index // COLUMNS * SIZE * S))
    return grid


def picture(rgb, alpha):
    return Image.fromarray((np.clip(np.dstack([rgb, alpha]), 0, 1) * 255 + .5).astype(np.uint8), "RGBA")


def save(name, image, extra=None):
    path = SPRITES / f"{name}.png"
    image.save(path, optimize=True)
    meta = {"gui": {"scaling": {"type": "nine_slice", "width": SIZE, "height": SIZE, "border": BORDER, "stretch_inner": True}}, **(extra or {})}
    path.with_name(path.name + ".mcmeta").write_text(json.dumps(meta, indent=2) + "\n")


def symbols():
    """White shapes on a grid of 24, in the order of TooltipFont.Symbol."""
    cell, scale = 36, 12
    shapes = [
        lambda d: (d.polygon(p((21, 2), (21, 8), (11, 17), (7, 13), (16, 3)), fill=255), d.line(p((4, 11), (13, 20)), 255, 34), d.line(p((9, 15), (3, 21)), 255, 38)),
        lambda d: d.polygon(p((12, 1), (15, 9), (23, 12), (15, 15), (12, 23), (9, 15), (1, 12), (9, 9)), fill=255),
        lambda d: (d.rectangle(p((8.6, 2), (15.4, 22)), fill=255), d.rectangle(p((2, 8.6), (22, 15.4)), fill=255)),
        lambda d: (d.ellipse(p((2, 2), (22, 22)), outline=255, width=30), d.line(p((12, 6.5), (12, 12.5), (16, 15)), 255, 28)),
        lambda d: d.polygon(p((14, 1), (4, 14), (11, 14), (9, 23), (20, 9), (13, 9)), fill=255),
        lambda d: (d.line(p((3, 12), (21, 12)), 255, 28), d.line(p((8, 6.5), (2.5, 12), (8, 17.5)), 255, 28), d.line(p((16, 6.5), (21.5, 12), (16, 17.5)), 255, 28)),
        lambda d: mouse(d, False),
        lambda d: mouse(d, True),
    ]
    def mouse(d, right):
        """A computer mouse with one of its two buttons filled."""
        d.rounded_rectangle(p((4.5, 1.5), (19.5, 22.5)), 7 * scale, outline=255, width=24)
        d.line(p((4.5, 11), (19.5, 11)), 255, 22)
        d.line(p((12, 2), (12, 11)), 255, 22)
        d.pieslice(p((4.5, 1.5), (19.5, 16.5)), 270 if right else 180, 360 if right else 270, fill=255)
        d.rectangle(p((12, 9), (19.5, 11)) if right else p((4.5, 9), (12, 11)), fill=255)
    def p(*points):
        return [(round(x * scale), round(y * scale)) for x, y in points]
    sheet = Image.new("RGBA", (cell * len(shapes), cell), (255, 255, 255, 0))
    for index, shape in enumerate(shapes):
        mask = Image.new("L", (24 * scale, 24 * scale))
        shape(ImageDraw.Draw(mask))
        mask = mask.resize((cell, cell), Image.LANCZOS)
        mask.putpixel((cell - 1, cell // 2), max(1, mask.getpixel((cell - 1, cell // 2))))  # all symbols are equally wide
        white = Image.new("RGBA", (cell, cell), (255, 255, 255, 0))
        white.putalpha(mask)
        sheet.paste(white, (index * cell, 0))
    sheet.save(ASSETS / "textures/font/tooltip_symbols.png", optimize=True)
    glyphs = "".join(chr(0xE300 + index) for index in range(len(shapes)))
    font = {"providers": [
        {"type": "bitmap", "file": "hecate:font/tooltip_symbols.png", "ascent": 7, "height": SYMBOL, "chars": [glyphs]},
        {"type": "ttf", "file": "hecate_ui:body.ttf", "shift": [0, .5], "size": BODY, "oversample": S},
        {"type": "reference", "id": "minecraft:default"}]}
    (ASSETS / "font/tooltip.json").write_text(json.dumps(font, indent=2) + "\n")
    body = ImageFont.truetype("src/main/rhea/assets/AlegreyaSans-Medium.ttf", BODY * S)
    letters = [chr(c) for c in range(0x20, 0x180) if chr(c).isprintable()] + list("–—‘’“”„•…×€−")
    widths = {letter: round(body.getlength(letter) / S, 2) for letter in letters}
    widths["\u00a0"] = widths[" "]
    widths |= {glyph: SYMBOL + 1 for glyph in glyphs}
    Path("src/main/resources/skill-tooltip-widths.json").write_text(json.dumps(widths, ensure_ascii=False, separators=(",", ":")) + "\n", encoding="utf-8")


save("spell_background", picture(*sheet()))
save("spell_frame", picture(*frame()))
save("ultimate_background", picture(*ultimate_sheet()))
save("ultimate_frame", animation(), {"animation": {"width": SIZE * S, "height": SIZE * S, "frametime": 3, "interpolate": True}})
symbols()
