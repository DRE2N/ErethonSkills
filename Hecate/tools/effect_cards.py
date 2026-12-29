"""Paints the effect cards below the player list and the effect icons of the combat HUD. Run from the Hecate folder: python tools/effect_cards.py

A card is a sheet of warm ink with a stroke of colour on its left, green for good effects and red for bad ones, and a
glow behind the symbol. The cards and the HUD share their symbols: simple ones are smoothed from the pixel art in
tools/effect_symbols.png, the others drawn new. On the cards they get their colour from the text. Uses the brushes of the Rhea menus and is seeded.
"""
import json
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "Rhea/theme"))
from brush import noise, stroke  # noqa: E402

ASSETS = Path("src/main/combat-hud-pack/assets/hecate")
FONT = ASSETS / "textures/font"
S = 4  # texels per GUI pixel
# EffectCards.java has the same sizes, in GUI pixels
WIDTH, HEIGHT, TILES, ICON = 150, 25, 3, 18
UMBER = np.array((30, 23, 18), np.float32) / 255
COLORS = {"good": (0x5F, 0xC9, 0x97), "bad": (0xD9, 0x5B, 0x48)}
rng = np.random.default_rng(83)


def over(rgb, alpha, color, cover):
    """Paints a color on top, straight alpha."""
    out = cover + alpha * (1 - cover)
    rgb[:] = (color * cover[..., None] + rgb * (alpha * (1 - cover))[..., None]) / np.maximum(out, 1e-4)[..., None]
    alpha[:] = out


def card(color):
    w, h = WIDTH * S, HEIGHT * S
    rgb, alpha = np.zeros((h, w, 3), np.float32), np.zeros((h, w), np.float32)
    tone = np.array(color, np.float32) / 255
    sheet = np.maximum(stroke(rng, w, h, 2.6, .22, (.012, .03), .03), 0)
    sheet[3 * S:-3 * S, 2 * S:-6 * S] = 1
    light = np.linspace(1.25, .8, h)[:, None, None] * (1 + (noise(rng, h, w, 3, w * .4) - .5)[..., None] * .3)
    # A breath of the color behind the symbol
    glow = np.exp(-np.linspace(0, 5, w))[None, :, None] * .22
    over(rgb, alpha, UMBER * light * (1 - glow) + tone * glow, sheet * .93)
    edge = stroke(rng, (HEIGHT - 2) * S, round(2.4 * S), 2.2, .25, (.03, .08), .12).T
    cover = np.zeros((h, w), np.float32)
    cover[S:S + edge.shape[0], S // 2:S // 2 + edge.shape[1]] = edge
    over(rgb, alpha, np.broadcast_to(tone, rgb.shape), cover)
    line = np.zeros((h, w), np.float32)
    thin = stroke(rng, 118 * S, S, 1.2, .5, (.02, .4), .2)
    line[-3 * S:-2 * S, 26 * S:26 * S + thin.shape[1]] = thin * .3
    over(rgb, alpha, np.broadcast_to(tone, rgb.shape), line)
    image = np.dstack([rgb, alpha])
    return (image.clip(0, 1) * 255 + .5).astype(np.uint8)


def keep_width(cell):
    """The client cuts empty columns off a glyph. A texel too faint to see in the last one keeps its width."""
    cell[0, -1, 3] = max(cell[0, -1, 3], 1)
    return cell


def drawn():
    """Symbols whose thin lines do not survive smoothing, by their place in the row. On a field of 18 by 18."""
    result = {}

    def symbol(place):
        scale = S * 4
        image = Image.new("L", (ICON * scale, ICON * scale))
        draw = ImageDraw.Draw(image)
        result[place] = image

        def line(*points, width=2.0, fill=255):
            draw.line([(x * scale, y * scale) for x, y in points], fill=fill, width=round(width * scale), joint="curve")
            for x, y in points:
                dot(x, y, width / 2, fill)

        def dot(x, y, radius, fill=255):
            draw.ellipse([(x - radius) * scale, (y - radius) * scale, (x + radius) * scale, (y + radius) * scale], fill=fill)

        def shape(*points, fill=255):
            draw.polygon([(x * scale, y * scale) for x, y in points], fill=fill)
        return line, dot, shape

    line, dot, shape = symbol(0)  # Bleeding: a drop
    dot(9, 11.2, 4.8)
    shape((9, 1.6), (13.1, 8.7), (4.9, 8.7))
    line((6.9, 11.4), (7.5, 13), (8.8, 13.7), width=1.1, fill=0)
    line, dot, shape = symbol(1)  # Blindness: an eye, struck out
    upper = [(1.8 + i * .6, 9 - 4.6 * np.sin(np.pi * i / 24)) for i in range(25)]
    lower = [(x, 18 - y) for x, y in upper]
    line(*upper, width=1.6)
    line(*lower, width=1.6)
    dot(9, 9, 2.4)
    line((3.2, 15), (14.8, 3), width=4, fill=0)
    line((3.2, 15), (14.8, 3), width=1.7)
    line, dot, shape = symbol(2)  # Break: a cracked shield
    shape((3, 3), (15, 3), (15, 9), (13, 13), (9, 16), (5, 13), (3, 9))
    line((10.5, 2), (7.6, 7), (10.6, 9.6), (8.2, 16.5), width=1.5, fill=0)
    line, dot, shape = symbol(6)  # Fury: crossed swords
    for a, b in ((0, 1), (18, -1)):
        line((a + b * 3, 3), (a + b * 12.4, 12.4), width=2)
        line((a + b * 10.2, 14.4), (a + b * 14.4, 10.2), width=1.5)
        line((a + b * 13, 13), (a + b * 15, 15), width=1.8)
    line, dot, shape = symbol(7)  # Poison: a drop with bubbles
    dot(7.2, 12, 3.9)
    shape((7.2, 4.4), (10.5, 10), (3.9, 10))
    dot(13, 5, 2.2)
    dot(13.6, 10.4, 1.3)
    line, dot, shape = symbol(11)  # Silence: a speech bubble, struck out
    dot(6, 7.6, 3.8)
    dot(12, 7.6, 3.8)
    shape((6, 3.8), (12, 3.8), (12, 11.4), (6, 11.4))
    shape((4.6, 10), (9, 11), (5, 15.4))
    line((3, 15.4), (15.4, 2.6), width=4, fill=0)
    line((3, 15.4), (15.4, 2.6), width=1.7)
    for place, a, b in ((12, 18, -1), (13, 0, 1)):  # Slow and speed: chevrons
        line, dot, shape = symbol(place)
        for x in (4, 9.4):
            line((a + b * x, 4.2), (a + b * (x + 4.6), 9), (a + b * x, 13.8), width=2.1)
    line, dot, shape = symbol(14)  # Stability: an anchor
    dot(9, 3.8, 2.2)
    dot(9, 3.8, .9, 0)
    line((9, 6), (9, 15), width=1.8)
    line((5.8, 7.8), (12.2, 7.8), width=1.5)
    line((3, 10.6), (4.2, 13.2), (6.4, 14.8), (9, 15.4), (11.6, 14.8), (13.8, 13.2), (15, 10.6), width=1.8)
    line, dot, shape = symbol(17)  # Judgement: a sun
    dot(9, 9, 3.1)
    for i in range(8):
        x, y = np.cos(i * np.pi / 4), np.sin(i * np.pi / 4)
        line((9 + x * 5, 9 + y * 5), (9 + x * 7.2, 9 + y * 7.2), width=1.5)
    line, dot, shape = symbol(18)  # Razor mark: three cuts
    for x, y, length in ((2.6, 11.4, 7), (4.6, 14.6, 10), (8.8, 15.4, 7)):
        shape((x, y), (x + length * .55 - .8, y - length * .55 - .8), (x + length, y - length), (x + length * .45 + .8, y - length * .45 + .8))
    return result


def symbols():
    own = drawn()
    source = np.asarray(Image.open("tools/effect_symbols.png").convert("RGBA")).astype(np.float32)
    count, size = source.shape[1] // 13, ICON * S
    sheet = np.zeros((size, size * count, 4), np.uint8)
    masks = []
    sheet[..., :3] = 255
    for i in range(count):
        # Inside its frame the symbol is the light part
        part = source[2:11, i * 13 + 2:i * 13 + 11]
        mask = np.clip((part[..., :3].min(axis=2) - 90) / 60, 0, 1)
        big = Image.fromarray((mask * 255).astype(np.uint8)).resize((size * 4, size * 4), Image.NEAREST)
        big = np.asarray(big.filter(ImageFilter.GaussianBlur(size * 4 / 9 * .42))).astype(np.float32) / 255
        smooth = Image.fromarray((np.clip((big - .44) * 9, 0, 1) * 255).astype(np.uint8)).resize((size, size), Image.BOX)
        cell = sheet[:, i * size:(i + 1) * size]
        masks.append(own[i].resize((size, size), Image.BOX) if i in own else smooth)
        cell[..., 3] = np.asarray(masks[-1])
        keep_width(cell)
    Image.fromarray(sheet).save(FONT / "effect_symbols.png")
    return masks


def icons(masks):
    """The small icons of the HUD: the symbol in a frame, with a notch above good effects and below bad ones."""
    size, big = 13 * S, 13 * S * 4
    sheet = Image.new("RGBA", (size * len(masks), size * 2))
    for row, (frame, light) in enumerate((((0x4F, 0xD0, 0x9C), (0xDC, 0xFF, 0xF0)), ((0xE8, 0x64, 0x50), (0xFF, 0xEC, 0xD8)))):
        plate = Image.new("RGBA", (big, big))
        draw = ImageDraw.Draw(plate)
        unit = S * 4
        notch = [(5 * unit, 1.5 * unit), (6.5 * unit, 0), (8 * unit, 1.5 * unit)]
        draw.polygon(notch if row == 0 else [(x, big - y) for x, y in notch], fill=(*light, 255))
        draw.rounded_rectangle((0, unit, big - 1, big - unit), unit * 1.6, fill=(16, 17, 24, 255), outline=(*frame, 255), width=round(unit * .8))
        plate = plate.resize((size, size), Image.BOX)
        for i, mask in enumerate(masks):
            inside = round(9 * S)
            symbol = Image.new("RGBA", (inside, inside), (*light, 0))
            symbol.putalpha(mask.resize((inside, inside), Image.LANCZOS))
            icon = plate.copy()
            icon.alpha_composite(symbol, ((size - inside) // 2, (size - inside) // 2))
            sheet.paste(icon, (i * size, row * size))
    sheet.save(FONT / "combat_effects.png")


def main():
    tiles = []
    for color in COLORS.values():
        image, tile = card(color), WIDTH * S // TILES
        tiles.append(np.hstack([keep_width(image[:, i * tile:(i + 1) * tile].copy()) for i in range(TILES)]))
    Image.fromarray(np.vstack(tiles)).save(FONT / "effect_cards.png")
    masks = symbols()
    icons(masks)
    count = len(masks)
    advances = {chr(0xE600 + bit): 1 << bit for bit in range(9)} | {chr(0xE610 + bit): -(1 << bit) for bit in range(9)}
    space = {"type": "space", "advances": advances | {"\ue620": .25, "\ue621": .5}}

    def text(file, size, shift):  # A positive shift is down
        return {"type": "ttf", "file": file, "shift": [0, shift], "size": size, "oversample": 4}

    def bitmap(file, ascent, height, chars):
        return {"type": "bitmap", "file": f"hecate:font/{file}.png", "ascent": ascent, "height": height, "chars": chars}

    # The first line of a card holds the sheet, the symbol and the name, the second one the description.
    fonts = {
        "effect_card": [space, bitmap("effect_cards", 7, HEIGHT, ["\ue700\ue701\ue702", "\ue703\ue704\ue705"]),
                        bitmap("effect_symbols", 3, ICON, ["".join(chr(0xE710 + i) for i in range(count))]),
                        text("hecate:effect_name.ttf", 10.5, 3.5)],
        "effect_text": [space, text("hecate_ui:body.ttf", 9.5, 4)],
    }
    # On nameplates the icons are smaller and stay clear of the health bar below them.
    row = "".join(chr(0xE600 + i) for i in range(count))
    fonts["nameplate_effects"] = [bitmap("combat_effects", 9, 11, [row, "".join(chr(0xE600 + count + i) for i in range(count))]),
                                  bitmap("combat_numbers", 8, 9, ["0123456789/smx+-hd"])]
    for name, providers in fonts.items():
        (ASSETS / f"font/{name}.json").write_text(json.dumps({"providers": providers}, indent=2) + "\n", encoding="utf-8")


main()
