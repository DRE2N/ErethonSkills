"""Draws the skill icons: python tools/skill_icons.py [skill ...] (from the Hecate folder, needs Edge)

One symbol per skill after its key image in docs/skill-visuals.md, in the colors of its discipline.
Run recast_icons.py afterwards, it lights up the icons of the skills that can be pressed again.
"""
import json
import math
import random
import subprocess
import sys
import tempfile
from pathlib import Path

from PIL import Image

ASSETS = Path(__file__).resolve().parents[1] / "src/main/combat-hud-pack/assets/erethon"
EDGE = r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe"
CELL, COLUMNS = 256, 8
# Accent, ground and edge of the ground
COLORS = {
    "vanguard": ("#e39a58", "#4a2a16", "#1d100a"), "swordstorm": ("#8fd0ec", "#1e3b4a", "#0b161c"), "bladeweaver": ("#ff8a2a", "#4f2206", "#1a0a03"),
    "guardian": ("#48c4ee", "#0f3d52", "#07171f"), "inquisitor": ("#f0505f", "#501019", "#1c070a"), "hierophant": ("#f7c83f", "#493708", "#1a1304"),
    "cutthroat": ("#e8333f", "#480a12", "#1a0407"), "shadow": ("#a584ff", "#2a1c56", "#0e0a1f"), "sharpshooter": ("#4db2ff", "#10345a", "#061322"),
}
L, A, D = "#f4e8cc", "ACCENT", "DARK"


# --- Parts. The symbol lies around 0,0 and is about 44 wide. Angles run clockwise, 0 is to the right.

def at(content, x=0, y=0, turn=0, size=1.0, flip=1):
    return f'<g transform="translate({x} {y}) rotate({turn}) scale({size * flip} {size})">{content}</g>'


def fill(path, color=L):
    return f'<path d="{path}" fill="{color}" stroke="{D}" stroke-width="2" stroke-linejoin="round" paint-order="stroke"/>'


def line(path, color=L, width=2.6, dash=""):
    return (f'<path d="{path}" fill="none" stroke="{D}" stroke-width="{width + 2}" stroke-linecap="round" stroke-linejoin="round"/>' if not dash else "") + \
        f'<path d="{path}" fill="none" stroke="{color}" stroke-width="{width}" stroke-linecap="round" stroke-linejoin="round" stroke-dasharray="{dash}"/>'


def cut(path, width=1.4):
    return f'<path d="{path}" fill="none" stroke="{D}" stroke-width="{width}" stroke-linecap="round" stroke-linejoin="round"/>'


def polygon(points):
    return "M" + " L".join(f"{x:.2f},{y:.2f}" for x, y in points) + "Z"


def ellipse(x, y, rx, ry):
    return f"M{x - rx},{y} A{rx},{ry} 0 1 1 {x + rx},{y} A{rx},{ry} 0 1 1 {x - rx},{y}Z"


def arc(start, end, rx, ry=None, x=0, y=0):
    steps, ry = 24, ry or rx
    return "M" + " L".join(f"{x + rx * math.cos(math.radians(start + (end - start) * i / steps)):.2f},{y + ry * math.sin(math.radians(start + (end - start) * i / steps)):.2f}" for i in range(steps + 1))


def sweep(start, end, radius, width, color=A, head=True, x=0, y=0, flat=1.0):
    """A swing: with a head it is widest just before the end, else in the middle."""
    outer, inner = [], []
    for i in range(41):
        t = i / 40
        wide = width * (t ** .9 * min(1, (1 - t) / .12) ** .5 if head else math.sin(math.pi * t) ** .8)
        angle = math.radians(start + (end - start) * t)
        for side, r in (outer, radius), (inner, radius - wide):
            side.append((x + r * math.cos(angle), y + r * math.sin(angle) * flat))
    return fill(polygon(outer + inner[::-1]), color)


def star(points, far, near, color=L, x=0, y=0, turn=-90):
    return fill(polygon([(x + (far if i % 2 == 0 else near) * math.cos(math.radians(turn + 180 * i / points)),
                          y + (far if i % 2 == 0 else near) * math.sin(math.radians(turn + 180 * i / points))) for i in range(points * 2)]), color)


def regular(corners, radius, x=0, y=0, turn=-90):
    return polygon([(x + radius * math.cos(math.radians(turn + 360 * i / corners)), y + radius * math.sin(math.radians(turn + 360 * i / corners))) for i in range(corners)])


def plus(x, y, size, color=L):
    a, b = size, size * .36
    return fill(polygon([(x - b, y - a), (x + b, y - a), (x + b, y - b), (x + a, y - b), (x + a, y + b), (x + b, y + b), (x + b, y + a), (x - b, y + a), (x - b, y + b), (x - a, y + b), (x - a, y - b), (x - b, y - b)]), color)


# Weapons point up
SWORD = fill("M-1.7,11 H1.7 V19 H-1.7Z") + fill("M-3.3,9 V-17 L0,-24 L3.3,-17 V9Z") + cut("M0,-15 V6") + fill("M-9,8 H9 V11.6 H-9Z", A) + fill(ellipse(0, 20.5, 2.6, 2.6), A)
GREATSWORD = fill("M-2,12 H2 V21 H-2Z") + fill("M-5.6,10 V-16 L0,-25 L5.6,-16 V10Z") + cut("M-1.6,-15 V7 M1.6,-15 V7", 1.2) + fill("M-11,13 L-9,8 H9 L11,13 L8,12.4 H-8Z", A) + fill(ellipse(0, 22, 2.8, 2.8), A)
DAGGER = fill("M-1.9,9 H1.9 V18 H-1.9Z", A) + fill("M0,-22 C5.5,-12 5.5,-1 3.6,7 H-3.6 C-5.5,-1 -5.5,-12 0,-22Z") + cut("M0,-14 V4") + fill("M-8,6 Q0,9.5 8,6 L7,9.6 Q0,12.5 -7,9.6Z", A)
SPEAR = fill("M-1.5,-8 H1.5 V26 H-1.5Z", A) + fill("M0,-26 L5.6,-14 L2.2,-6 H-2.2 L-5.6,-14Z") + cut("M0,-20 V-9") + fill("M-6,-6.5 H6 V-3.6 H-6Z")
GLAIVE = fill("M-1.6,-4 H1.6 V25 H-1.6Z", A) + fill("M-3,-4 C-4.5,-13 -2,-21 7,-27 C10,-18 8.5,-9 3.4,-4Z") + cut("M0,-7 C0,-13 2,-18 5.4,-21.5") + fill("M-5,-5 H5 V-1.6 H-5Z")
AXE = fill("M-1.7,-20 H1.7 V24 H-1.7Z", A) + fill("M1,-17 C6,-17 9,-21 11,-24 C17,-17 17,-5 11,2 C9,-2 6,-5 1,-5Z") + cut("M12,-18 C14.4,-13 14.4,-8 12,-3.5") + fill("M-1,-15.5 L-7,-11 L-1,-7Z")
SHIELD_PATH = "M-14,-15 Q0,-20 14,-15 V-1 C14,10 6,16 0,20 C-6,16 -14,10 -14,-1Z"
SHIELD = fill(SHIELD_PATH) + fill("M-10,-11.6 Q0,-15 10,-11.6 V-1 C10,7 4.5,12 0,15 C-4.5,12 -10,7 -10,-1Z", A)
FLAME_PATH = "M0,-20 C3,-11 13,-7 12,6 C11.4,14 5,18 0,18 C-5,18 -11.4,14 -12,6 C-12,0 -8,-3 -7,-9 C-3,-7 -1,-12 0,-20Z"
FLAME = fill(FLAME_PATH, A) + f'<path d="M0,-4 C2,1 6,3 5.6,9 C5.2,14 2.4,15.5 0,15.5 C-2.4,15.5 -5.6,14 -5.6,9 C-5.6,4 -1.6,2 0,-4Z" fill="{L}"/>'
DROP = "M0,-7 C2,-3 4.6,-.6 4.6,2.6 A4.6,4.6 0 1 1 -4.6,2.6 C-4.6,-.6 -2,-3 0,-7Z"
BUST_PATH = "M0,-17 A7,7 0 0 1 4.6,-4.6 C12,-3 15,4 15,16 H-15 C-15,4 -12,-3 -4.6,-4.6 A7,7 0 0 1 0,-17Z"
EYES = f'<path d="M-3.6,-18.4 H-1 V-15.8 H-3.6Z M1,-18.4 H3.6 V-15.8 H1Z" fill="{D}"/>'
BODY = "M-5,-22 H5 V-12 H-5Z M-9.5,-11 H9.5 V4 H-9.5Z M-5,5 H-.5 V21 H-5Z M.5,5 H5 V21 H.5Z"
# Four feathers at 0,0, to the right
WING = "".join(fill(f"M0,{y} C{w * .35},{y - 8 - lift} {w * .8},{y - 7 - lift} {w},{y - 3 - lift} C{w * .75},{y + 3 - lift * .5} {w * .35},{y + 5} 0,{y + 5}Z", c)
               for y, w, lift, c in ((9, 12, 0, A), (4, 17, 3, L), (-1, 21, 7, A), (-6, 23, 12, L)))


def link(x, y, turn, wide, color):
    return at(line(ellipse(0, 0, 5.4, 3.2 if wide else .6), color, 2.3), x, y, turn)


def chain(x1, y1, x2, y2, count, color=L):
    turn = math.degrees(math.atan2(y2 - y1, x2 - x1))
    return "".join(link(x1 + (x2 - x1) * i / (count - 1), y1 + (y2 - y1) * i / (count - 1), turn, i % 2 == 0, color) for i in sorted(range(count), key=lambda i: i % 2))


def portal(x, y, rx, ry):
    tongues = []
    for i in range(18):
        # The flames lean over in the turn of the swirl
        for out, lean in (1.2, 0), (3.6 if i % 2 else 2.2, .24):
            tongues.append((x + (rx + out) * math.cos(i * math.pi / 9 + lean), y + (ry + out) * math.sin(i * math.pi / 9 + lean)))
    return fill(polygon(tongues), A) + f'<path d="{ellipse(x, y, rx - .6, ry - .6)}" fill="{L}"/><path d="{ellipse(x, y, rx - 2.8, ry - 2.8)}" fill="{D}"/>'


def claws(count, near, far, color, start=-90, bend=34):
    def point(radius, angle):
        return f"{radius * math.cos(math.radians(angle)):.2f},{radius * math.sin(math.radians(angle)):.2f}"
    return "".join(fill(f"M{point(far, a - 11)} Q{point(far * 1.08, a + bend * .7)} {point(near, a + bend)} Q{point(far * .72, a + bend * .45)} {point(far * .74, a - 9)}Z", color)
                   for a in (start + 360 * i / count for i in range(count)))


def sliced(path, shifts, top=-22, height=43):
    part = height / len(shifts)
    return "".join(f'<clipPath id="s{i}"><rect x="-40" y="{top + part * i + .5}" width="80" height="{part - 1}"/></clipPath><g transform="translate({x} 0)"><path d="{path}" fill="{color}" clip-path="url(#s{i})"/></g>'
                   for i, (x, color) in enumerate(shifts))


SKULL = fill("M0,-17 C11,-17 16,-9 15,-1 C14.6,4 12,6 9,8 V15 H-9 V8 C-12,6 -14.6,4 -15,-1 C-16,-9 -11,-17 0,-17Z") + \
    f'<path d="M-10,-3 L-3,-1 L-4,5 L-9,4Z M10,-3 L3,-1 L4,5 L9,4Z M0,5 L2,9 H-2Z" fill="{D}"/>' + cut("M-4,11 V15 M0,11 V15 M4,11 V15", 1.5)

ICONS = {
    "vanguard": {
        "executionersswing": at(AXE, -3, 2, 28, 1.0) + "".join(at(line(ellipse(0, y, 5.4, 2), color, 2), -3, 2, 28) for y, color in ((18, A), (11, A), (4, L))),
        "impale": line("M-23,-8 H-12 M-23,8 H-12", A, 2.4) + at(fill("M-2,-9 H2 V24 H-2Z", A) + fill("M0,-25 L4.6,-10 L0,-4 L-4.6,-10Z") + fill("M3,-7 C8,-8 11,-12 13,-15 C17,-8 16,2 12,7 C10,3 7,1 3,1Z M-3,-7 C-8,-8 -11,-12 -13,-15 C-17,-8 -16,2 -12,7 C-10,3 -7,1 -3,1Z"), -1, 0, 90) + at(fill(DROP, "#e0393b"), 19, 12, 0, 1.1),
        "shieldbreaker": at(f'<g clip-path="url(#left)">{SHIELD}</g>', -4, 1, -13) + at(f'<g clip-path="url(#right)">{SHIELD}</g>', 4, 1, 13) +
                         '<clipPath id="left"><path d="M-20,-24 H1 L-3,-8 L2,0 L-3,9 L0,24 H-20Z"/></clipPath><clipPath id="right"><path d="M20,-24 H1 L-3,-8 L2,0 L-3,9 L0,24 H20Z"/></clipPath>' +
                         line("M0,-22 V-16 M-7,-23 L-5,-18 M7,-23 L5,-18", L, 2),
        "sweepingcleave": sweep(165, 20, 23, 12, A, flat=-.8, y=-1) + at(AXE, 1, 3, 62, .86),
        "unflinchingstance": fill("M-10,-18 C-20,-19 -23,-10 -21,-3 L-11,-6Z M10,-18 C20,-19 23,-10 21,-3 L11,-6Z", A) + fill("M-11,-17 Q0,-10 11,-17 L14,-5 L12,3 L0,8 L-12,3 L-14,-5Z") + fill("M-12,6 L0,11 L12,6 L11,12 L0,17 L-11,12Z", A) + fill("M-11,15 L0,20 L11,15 L10,19 L0,24 L-10,19Z") + cut("M0,-12 V6", 1.8),
        "warstomp": fill("M-9,-22 H5 V-6 C6,-2 15,-2 16,5 V9 H-9Z") + cut("M-9,4 H15 M-9,-15 H5", 1.6) + fill("M-17,16 L-22,2 L-14,-2 L-12,13Z", A) + fill("M17,17 L23,7 L20,2 L14,14Z", A) + line("M-20,20 L-11,15 L-5,20 L2,14 L8,20 L19,18", A, 2.6),
    },
    "swordstorm": {
        "adrenalinerush": "".join(at(fill("M-2.4,13 V-9 L0,-15 L2.4,-9 V13Z", A), x, y) for x, y in ((-18, 7), (18, 7), (-11, 1), (11, 1))) + at(SWORD, 0, 1, 0, 1.0),
        "bladedance": "".join(at(at(SWORD, 11, 0, 0, .72), 0, 0, turn + 15) for turn in (0, 120, 240)) + line(ellipse(0, 0, 4, 4), A, 2.2),
        "blocking": at(SWORD, 0, 6, 74, 1.05) + star(4, 13, 3, A, 0, -6) + line("M-15,-15 L-11,-11 M15,-15 L11,-11", L, 2.2),
        "chargingslash": line("M-23,-8 H-2 M-20,0 H-8 M-23,8 H-4", A, 2.4) + at(SWORD, 3, 0, 90, .95) + line("M8,-15 Q20,-11 23,0 Q20,11 8,15", A, 2.2),
        "harpoon": line("M-20,20 Q-16,8 -7,7", A, 2.6) + at(fill("M-1.9,-10 H1.9 V16 H-1.9Z") + fill("M0,-25 L4,-14 H-4Z") + line("M0,-5 C10,-5 12,-11 11,-17", L, 3) + line("M0,-5 C-10,-5 -12,-11 -11,-17", L, 3) + fill(ellipse(0, 15, 3.4, 3.4), A), 3, -3, 45),
        "risingcut": sweep(95, -72, 22, 6.5, A, x=-1, y=1) + at(SWORD, -5, -2, 0, .92) + line("M-21,13 Q-8,22 6,18 M-17,7 Q-13,11 -10,11", A, 2.2),
    },
    "bladeweaver": {
        "bladechains": chain(-18, 17, 2, -3, 5, A) + at(fill("M-4.6,8 L-6,-2 L0,-17 L6,-2 L4.6,8 L0,5Z") + cut("M0,-10 V2"), 10, -11, 45) + chain(-20, -14, -9, -5, 3, L) + chain(7, 9, 17, 17, 3, L),
        "bladedash": fill("M-23,19 C-10,19 -2,15 4,7 L9,11 C3,19 -8,22 -23,19Z", A) + fill("M-22,11 C-13,11 -7,8 -2,2 L1,5 C-5,12 -12,14 -22,11Z", A) + at(GREATSWORD, 4, -4, 42, .9),
        "bladegate": portal(-15, 0, 5.5, 18) + portal(15, 0, 5.5, 18) + at(fill("M-3.4,13 V-7 L0,-14 L3.4,-7 V13Z"), -2, -6.5, 90) + at(fill("M-3.4,13 V-7 L0,-14 L3.4,-7 V13Z"), 2, 6.5, -90),
        "bladeslash": sweep(-105, 75, 24, 13, A, head=False, x=-4, y=2) + sweep(-85, 55, 22.4, 6, L, head=False, x=-4, y=2) + "".join(at(fill("M0,-4 L1.8,0 L0,4 L-1.8,0Z", A), x, y, 70, s) for x, y, s in ((-8, -7, 1.1), (-15, 2, 1.4), (-5, 9, 1))),
        "bladestep": portal(-5, 0, 11, 19.5) + at(f'<path d="{BODY}" fill="{L}" stroke="{D}" stroke-width="2" paint-order="stroke"/>' + EYES, 8, 2, 0, .84),
        "bladewhirl": sweep(150, 385, 23, 10, A, flat=.95) + sweep(-30, 120, 15, 6, L) + at(GREATSWORD, 0, 0, -45, .62),
        "weave": fill("M-9,-7 C-20,-8 -22,-16 -19,-24 C-16,-17 -11,-17 -5,-13Z M9,-7 C20,-8 22,-16 19,-24 C16,-17 11,-17 5,-13Z", A) + fill("M0,-15 C8,-15 13,-9 12,0 L7,15 L0,21 L-7,15 L-12,0 C-13,-9 -8,-15 0,-15Z") +
                 f'<path d="M-10,-3 L-2,2 L-4,5 L-9,3Z M10,-3 L2,2 L4,5 L9,3Z" fill="{D}"/>' + cut("M-4,12 L0,10 L4,12 M0,-14 V-5", 1.6),
    },
    "guardian": {
        "aegisofdivinity": fill("M-22,12 A22,24 0 0 1 22,12Z", A) + cut("M-15,-6 L-7,-1 L0,-5 L7,-1 L15,-6 M-7,-1 V11 M7,-1 V11 M0,-5 V-12", 1.5) + line(ellipse(0, 13, 22, 5), L, 2.6) + star(4, 12, 3.6, L, 0, 1),
        "bastionofresolve": at(SHIELD, -12, 2, -10, .74) + at(SHIELD, 12, 2, 10, .74) + at(SHIELD, 0, 0, 0, .98) + line("M-22,21 H22", L, 2.4),
        "lightofpurification": line("M-5,-15 A5.5,5.5 0 1 1 5,-15", L, 2.4) + fill("M0,-17 L10,-9 H-10Z") + fill("M-9,-8 H9 V11 H-9Z", A) + star(4, 8.5, 2.8, L, 0, 1.5) + fill("M-11,11 H11 V15.5 H-11Z") + line("M-20,-6 L-15,-4 M-21,3 H-15 M20,-6 L15,-4 M21,3 H15", A, 2.4),
        "shieldoffaith": at(SHIELD, 0, 1, 0, 1.08) + star(4, 7, 2.3, L, 0, 7) + star(4, 5.5, 1.9, L, -6, -5) + star(4, 5.5, 1.9, L, 6, -5),
        "shoutofresolve": at(f'<path d="{BODY}" fill="{L}" stroke="{D}" stroke-width="2" paint-order="stroke"/>' + EYES, 0, 0, 0, .95) + "".join(line(arc(-58, 238, rx, rx * .24, y=y), A, 2.7) for y, rx in ((-6, 22), (5, 17.5), (15, 13))),
        "waveofhealing": fill("M-23,15 C-15,15 -12,5 -4,2 C5,-2 14,2 15,10 C12,7 8,7 7,11 C8,15 15,16 23,13 V18 Q0,24 -23,19Z", A) + cut("M-16,17 C-9,16 -6,9 0,7", 1.6) + plus(4, -11, 9.5),
    },
    "inquisitor": {
        "condemn": line(ellipse(-7, 14, 15, 5.4), A, 2.6) + at(SPEAR, 2, -3, 207, .88) + line("M21,10 A20,20 0 0 0 14,-15 M14,-15 L21,-15 M14,-15 L14.6,-8", A, 2.4),
        "holyfire": at(FLAME, 0, -1, 0, .78) + line(ellipse(0, 0, 19, 19), L, 2.2) + "".join(at(fill("M-2.3,0 L.6,-6 L2.3,0Z"), 19 * math.cos(a), 19 * math.sin(a), math.degrees(a) + 90 + (18 if i % 2 else -18)) for i, a in ((i, i * math.pi / 5) for i in range(10))),
        "holysmite": f'<path d="M-4,-30 H4 L13,20 H-13Z" fill="{A}" opacity=".45"/>' + at(fill("M-2,-24 H2 V-4 H-2Z", A) + fill("M-19,-5 L-17,-7 H17 L19,-5 V7 L17,9 H-17 L-19,7Z") + cut("M-12,-6 V8 M12,-6 V8", 1.8) + star(4, 6, 2, A, 0, 1), 0, 1) + line("M-21,20 L-14,15 M21,20 L14,15 M-6,20 H6", A, 2.6),
        "judgementofgod": line(ellipse(0, 15, 20, 5.6), A, 2.6) + "".join(at(fill("M-1.9,2 V-12 L0,-18 L1.9,-12 V2Z", A), x, 14, turn) for x, turn in ((-17, 16), (17, -16))) + at(SPEAR, 0, -3, 180, .84) + line("M-8,-18 V-10 M8,-18 V-10", A, 2),
        "purgingstrike": line("M-21,21 L-3,3", A, 3.2) + line("M-5,5 C1,-3 2,-20 -9,-20 C-15,-20 -18,-15 -17,-10", L, 4) + fill("M-22,-11 L-17,-3 L-12,-11Z") + fill("M13,-16 L22,-5 L13,6 L4,-5Z", A) + cut("M13,-11 V1 M8.5,-5 H17.5", 1.8) + line("M7,13 L10,10 M15,16 V11", A, 2.2),
        "spearthrust": at("".join(line(arc(180, 360, r, r * .34, y=y), A, 2.3) for y, r in ((13, 8), (1, 12.5))) + SPEAR + "".join(line(arc(0, 180, r, r * .34, y=y), A, 2.3) for y, r in ((13, 8), (1, 12.5))), -2, 2, 45) + star(4, 7, 1.8, L, 18, -18),
    },
    "hierophant": {
        "avatarofwrath": at(WING, 4, 4, -6, .92) + at(WING, -4, 4, 6, .92, -1) + star(8, 11.5, 5, A, 0, 1) + fill(ellipse(0, 1, 4.6, 4.6)),
        "celestialbarrier": "".join(f'<g transform="scale({side} 1)">' + "".join(fill(f"M2,{20 - i * 2} C{9 + i * 4.4},{15 - i * 3} {10 + i * 4.4},{-4 - i * 3} {1 + i * 5},{-21 + i * 2.4} C{5 + i * 2.6},{-6} {3 + i * 2},{8} 2,{20 - i * 2}Z", c) for i, c in ((3, L), (2, A), (1, L))) + "</g>" for side in (1, -1)) + star(4, 7, 2.4, A, 0, -3),
        "chainofpurification": chain(-17, -18, 4, -8, 4) + fill("M-3,-2 Q6,-12 15,-2Z") + fill("M-6,0 H18 C18,10 12,15 6,15 C0,15 -6,10 -6,0Z", A) + cut("M-1,5 H13 M2,10 H10", 1.8) + fill("M2,15 H10 L12,20 H0Z") + line("M-14,2 C-20,7 -9,11 -15,18 M-5,-20 C0,-23 4,-19 9,-22", A, 2.2),
        "hierophantsverdict": at(GLAIVE, 4, -6, 205, .88) + at(FLAME, -17, 12, 0, .44) + at(FLAME, 17, 13, 0, .4) + at(FLAME, 7, 14, 0, .36) + line("M-22,21 L-10,19 L-5,22 L3,20 L9,22 L21,21", L, 2.2),
        "kindle": "".join(at(at(FLAME, 0, -13, 0, .5), 0, 0, turn) for turn in (45, 135, 225, 315)) + star(4, 7, 2.6, L),
        "righteousblow": sweep(-150, 35, 23, 11, A) + at(GLAIVE, -3, 3, 38, .92) + line("M15,15 L20,20 M8,19 L10,23 M19,8 L23,10", A, 2.2),
        "wrathfulburst": sweep(165, 335, 23, 12, A, flat=.9) + sweep(-15, 155, 23, 12, L, flat=.9) + at(FLAME, 0, 0, 0, .5),
    },
    "cutthroat": {
        "cutthroatbladedash": fill("M-24,14 L-6,1 L-9,7 L8,-5 L3,6 L-8,11 L-4,12Z", A) + at(DAGGER, 6, -6, 56, .92) + at(fill(DROP, A), 8, 16, 0, .9) + at(fill(DROP, A), 17, 10, 0, .6),
        "bloodcraze": fill("M0,19 C-10,11 -20,4 -20,-6 C-20,-13 -15,-17 -10,-17 C-5,-17 -2,-14 0,-10 C2,-14 5,-17 10,-17 C15,-17 20,-13 20,-6 C20,4 10,11 0,19Z", A) + line("M-23,1 H-8 L-4,-9 L2,9 L6,-2 L8,1 H23", L, 2.6),
        "coupdegrace": at(SKULL, 0, 2, 0, 1.08) + at(fill("M-27,1.5 Q0,-5 27,-.5 Q0,5 -27,1.5Z", A), 0, 0, -42),
        "mangle": "".join(at(fill("M-22,2 L-9,-2.6 L-7,-1 L0,-3.6 L3,-1.6 L22,-1 L5,2 L2,3.6 L-5,2 L-8,3.6Z", c), x, y, -52, s) for x, y, s, c in ((-12, -2, .9, A), (0, 0, 1.12, L), (12, 2, .9, A))),
        "precisestab": at(DAGGER, 0, -5, 180, .95) + line(arc(20, 160, 13, 5, y=14), A, 2.6) + line("M-14,6 L-8,11 M14,6 L8,11", A, 2.6) + at(fill(DROP, A), 0, 20, 0, .55),
        "whirlingblades": sweep(190, 340, 23, 8, A) + sweep(10, 160, 23, 8, A) + at(DAGGER, 7, 2, 25, .66) + at(DAGGER, -7, -2, 205, .66),
    },
    "shadow": {
        "backstab": at(fill(BUST_PATH, A), -5, 6, 0, .98) + at(DAGGER, 9, -6, 218, .9),
        "daggerthrow": line("M-23,11 L-8,-4 M-17,20 L-2,5 M-11,23 L4,11", A, 2.2) + at(DAGGER, 5, -5, 45, .98),
        "sealofdeath": line(ellipse(0, 0, 21, 21), A, 2.2, "7 4") + line("M-9,21 L6,-15", L, 3) + fill("M3,-19 C-9,-22 -19,-14 -21,1 C-15,-8 -7,-11 6,-11Z") + fill(regular(4, 4.5, 11, 8), A),
        "shadowcloak": fill("M0,-22 C9,-18 12,-10 12,-4 C17,4 18,12 19,21 L11,17 L6,22 L0,18 L-6,22 L-11,17 L-19,21 C-18,12 -17,4 -12,-4 C-12,-10 -9,-18 0,-22Z", A) + f'<path d="M0,-15 C5,-12 7,-7 7,-3 C5,3 2,6 0,7 C-2,6 -5,3 -7,-3 C-7,-7 -5,-12 0,-15Z" fill="{D}"/><path d="M-5,-4 L-1,-2 L-4.4,-.6Z M5,-4 L1,-2 L4.4,-.6Z" fill="{L}"/>',
        "shadowecho": at(f'<path d="{BODY}" fill="{A}" stroke="{D}" stroke-width="2" paint-order="stroke"/>' + EYES, 8, -3, 0, .88) + at(f'<path d="{BODY}" fill="{L}" stroke="{D}" stroke-width="2.6" paint-order="stroke"/>' + EYES, -6, 2, 0, .88),
        "shadowjump": f'<g opacity=".5">{at(sliced(BODY, ((-3, A), (-7, A), (-1, A), (-8, A), (-4, A))).replace("s0", "t0").replace("s1", "t1").replace("s2", "t2").replace("s3", "t3").replace("s4", "t4"), -9)}</g>' + at(f'<path d="{BODY}" fill="{L}" stroke="{D}" stroke-width="2" paint-order="stroke"/>' + EYES, 9, 0, 12, .95) + line("M-23,-17 H-15 M-23,18 H-16", A, 2.2),
    },
    "sharpshooter": {
        "concussiveblast": "".join(line(arc(-50, 50, r, r, -20, 0), c, w) for r, c, w in ((13, L, 3.6), (24, A, 3.8), (35, A, 4))) + star(4, 7.5, 2.8, L, -17, 0),
        "gravitysnare": claws(4, 10, 23, L, -65) + line(ellipse(0, 0, 11, 11), A, 2.2, "12 5") + fill(ellipse(0, 0, 5.4, 5.4), A),
        "huntersfocus": line(ellipse(0, 0, 17, 17), A, 2.8) + line("M0,-23 V-13 M0,23 V13 M-23,0 H-13 M23,0 H13", L, 2.8) + plus(0, 0, 9),
        "kineticlauncher": line("M-22,20 C-20,4 -12,9 -4,4", A, 2.8) + at(line("M0,8 V-2", L, 3.4) + line("M0,1 C-11,0 -14,-10 -7,-19", L, 3.4) + line("M0,1 C11,0 14,-10 7,-19", L, 3.4) + line("M0,1 V-7", L, 3) + fill(regular(6, 6.2, 0, -10), A), 0, 2, 45, 1.12),
        "piercinground": at(line(regular(6, 13.5, 0, 7, 0), A, 2.6) + line(regular(3, 12, 0, -9), A, 2.6) + fill("M-1,27 L-2.2,-10 L0,-28 L2.2,-10 L1,27Z"), 0, 0, 45),
        "singularitycannon": line(arc(180, 360, 23, 7), A, 3) + f'<circle r="12.5" fill="{D}" stroke="{L}" stroke-width="2.4"/>' + line(arc(-6, 186, 23, 7), A, 3.4) + line("M0,-23 V-17 M0,23 V17", L, 2.6),
    },
}


def icon(theme, name, symbol):
    accent, ground, edge = COLORS[theme]
    # A cut plate, a bit different for every skill
    dice = random.Random(name)
    corners = [(29.2 + dice.uniform(-.7, .6), 2 * math.pi * (i + dice.uniform(-.16, .16)) / 13) for i in range(13)]
    plate = polygon([(r * math.cos(a), r * math.sin(a)) for r, a in corners])
    art = symbol.replace(A, accent).replace(D, edge)
    for part in ("left", "right", *(f"{k}{i}" for k in "st" for i in range(9))):
        art = art.replace(f'id="{part}"', f'id="{name}{part}"').replace(f"url(#{part})", f"url(#{name}{part})")
    return (f'<svg viewBox="-32 -32 64 64"><radialGradient id="g{name}"><stop offset="0" stop-color="{ground}"/><stop offset="1" stop-color="{edge}"/></radialGradient>'
            f'<path d="{plate}" fill="url(#g{name})" stroke="{edge}" stroke-width="4"/><path d="{plate}" fill="none" stroke="{accent}" stroke-width="2.2" stroke-linejoin="round" opacity=".85"/>'
            f'<g transform="scale(.94)">{art}</g></svg>')


def main(wanted):
    icons = [(name, icon(theme, name, symbol)) for theme, symbols in ICONS.items() for name, symbol in symbols.items() if not wanted or name in wanted]
    rows = math.ceil(len(icons) / COLUMNS)
    with tempfile.TemporaryDirectory(ignore_cleanup_errors=True) as work:
        page, shot = Path(work) / "page.html", Path(work) / "icons.png"
        page.write_text(f'<style>body{{margin:0;width:{CELL * COLUMNS}px;font-size:0}}svg{{width:{CELL}px;height:{CELL}px}}</style>' + "".join(svg for _, svg in icons), encoding="utf-8")
        subprocess.run([EDGE, "--headless=new", "--hide-scrollbars", "--force-device-scale-factor=1", "--default-background-color=00000000", f"--user-data-dir={work}/profile",
                        f"--window-size={CELL * COLUMNS},{CELL * rows}", f"--screenshot={shot}", page.as_uri()], capture_output=True, timeout=120)
        sheet = Image.open(shot).convert("RGBA")
    for index, (name, _) in enumerate(icons):
        x, y = index % COLUMNS * CELL, index // COLUMNS * CELL
        sheet.crop((x, y, x + CELL, y + CELL)).resize((64, 64), Image.LANCZOS).save(ASSETS / f"textures/item/spellbook_icon/{name}.png", optimize=True)
        for path, content in ((ASSETS / f"models/item/spellbook_icon/{name}.json", {"parent": "minecraft:item/generated", "textures": {"layer0": f"erethon:item/spellbook_icon/{name}"}}),
                              (ASSETS / f"items/spellbook_icon_{name}.json", {"model": {"type": "minecraft:model", "model": f"erethon:item/spellbook_icon/{name}"}})):
            if not path.exists():
                path.write_text(json.dumps(content, indent=2) + "\n", encoding="utf-8")
    print(len(icons), "icons")


if __name__ == "__main__":
    main(set(sys.argv[1:]))
