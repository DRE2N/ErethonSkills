"""Paints the bank menu. Run from the Hecate folder: python tools/bank_art.py [preview.png]

Uses the painting tools of the Hephaestus checkout next to this repository. BankStyle places the glyphs.
"""
import sys
from pathlib import Path

HEPHAESTUS = Path(__file__).resolve().parents[3] / "Hephaestus"
sys.path.insert(0, str(HEPHAESTUS / "tools"))

from PIL import Image

import crafting_art as art
import menu_art

ASSETS = Path("src/main/pack/assets/hecate")


def bank():
    image = art.backdrop()
    art.header(image)
    art.rows(image, art.at(0, 0)[1], 5, menu_art.SELLING)
    art.key(image, *art.at(0, 5))
    art.key(image, *art.at(4, 5))
    return menu_art.finish(image)


def main():
    panel = bank()
    menu_art.save_panel(ASSETS, "hecate", "bank", panel)
    menu_art.write(ASSETS / "font/bank_title.json", {"providers": [
        {"type": "ttf", "file": "hecate_ui:body.ttf", "shift": [0, 0], "size": 12, "oversample": 4}]})
    back = Image.open(HEPHAESTUS / "src/wardrobe/assets/hephaestus/textures/item/accessory/back.png").convert("RGBA")
    icons = {"back": back, "previous": art.icon("previous"), "next": art.icon("next"), "page": art.icon("collection")}
    for name, image in icons.items():
        menu_art.save_icon(ASSETS, "hecate", f"bank/{name}", image)
    if len(sys.argv) > 1:
        preview = panel.convert("RGBA")
        for column, name in {0: "back", 3: "previous", 4: "page", 5: "next"}.items():
            preview.alpha_composite(icons[name], tuple(map(art.px, art.at(column, 5))))
        preview.save(sys.argv[1])


if __name__ == "__main__":
    main()
