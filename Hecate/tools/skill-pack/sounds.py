"""Mixes the skill sounds from recorded samples. Run: blender -b --factory-startup --python sounds.py -- <folder> [<group> ...]

The folder holds the unpacked sample packs, one folder each. SOUND_CREDITS.md names them, where they come from and what
the folders are called. Blender is only used to read and write the audio files. Every sound has several variants of
different samples, and sounds.json lets the client pick one. They are mono, so that Minecraft places them in the world.
With groups such as "impact" only their sounds are made again.
"""
import json
import shutil
import sys
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import aud
import numpy as np

RATE = 44100
OUT = Path(__file__).resolve().parents[2] / "src/main/skill-pack/assets/hecate"
PACKS = Path(sys.argv[sys.argv.index("--") + 1])
GROUPS = sys.argv[sys.argv.index("--") + 2:]


def numbered(pack, name, numbers, digits=2):
    return [f"{pack}/{name}{n:0{digits}d}" for n in numbers]


# Samples of one kind. A variant takes the next one from the list.
POOLS = {
    # Air: a bamboo stick, swung fast for light things and slowly for heavy ones.
    "swish": numbered("swoshes", "swosh-", (15, 16, 17, 20, 22, 26, 14, 11)),
    "heavy": numbered("swoshes", "swosh-", (24, 37, 29, 33, 40, 43, 30)),
    "flick": numbered("swishes", "swish-", (10, 11, 12, 13), 1) + ["artisticdude/swing", "artisticdude/swing2", "artisticdude/swing3"],
    "slide": numbered("sword", "sword.", (4, 7, 8, 9, 10), 1),
    "slice": ["kenney/knifeSlice", "kenney/knifeSlice2", "kenney/drawKnife1", "kenney/drawKnife2"],
    "unsheathe": ["artisticdude/sword-unsheathe"] + numbered("artisticdude", "sword-unsheathe", (2, 3, 4, 5), 1),
    "cloth": numbered("kenney", "cloth", (1, 2, 3, 4), 1) + ["artisticdude/cloth-heavy", "artisticdude/cloth"],
    # Metal.
    "clash": numbered("clash", "sword_clash.", (1, 2, 3, 4, 8, 9), 1),
    "ding": numbered("ding", "ding.", (1, 2, 3, 4), 1),
    "plate": ["metal/metal_sheet_01", "metal/metal_sheet_02", "metal/metal_hit_03", "misc/metal_04", "misc/metal_01"],
    "chain": ["rpg/chain_01", "rpg/chain_03", "rpg/chain_02", "artisticdude/chainmail2", "artisticdude/chainmail1"],
    "gong": ["misc/gong_01", "kenney/metalPot1", "kenney/metalPot3"],
    "deepgong": ["misc/gong_02", "misc/metal_05"],
    # Bodies and ground.
    "body": numbered("impact", "impact.", (1, 3, 7, 9, 6), 1),
    "thud": ["breaking/bfh1_hit_08", "breaking/bfh1_hit_06", "metal/wood_hit_08", "metal/wood_hit_09", "misc/slam_06"],
    "deep": ["breaking/bfh1_hit_02", "misc/slam_02", "misc/metal_09", "breaking/bfh1_hit_07"],
    # Falling weight and breaking stone. There is no gunpowder in Erethon, so nothing here comes from shots or explosions.
    "boom": ["misc/slam_02", "breaking/bfh1_rock_breaking_02", "breaking/bfh1_hit_02", "breaking/bfh1_rock_hit_01", "breaking/bfh1_hit_07"],
    "crack": ["breaking/bfh1_rock_breaking_01", "breaking/bfh1_hit_03", "breaking/bfh1_breaking_02", "breaking/bfh1_rock_falling_02"],
    "rubble": numbered("breaking", "bfh1_rock_falling_", (1, 3, 9)) + numbered("rpg", "stones_", (2, 3)),
    "pebble": numbered("rpg", "stones_", (1, 4)) + numbered("breaking", "bfh1_rock_falling_", (4, 8)),
    # Light, fire and shadow.
    "fire": numbered("rpg", "spell_fire_", (1, 2, 4, 6)),
    "flame": numbered("rpg", "spell_fire_", (7, 5, 3)),
    "glass": numbered("breaking", "bfh1_glass_falling_", (2, 3, 4, 1)),
    "shatter": numbered("breaking", "bfh1_glass_breaking_", (3, 4, 1, 5)),
    "spark": ["rpg/item_gem_04", "rpg/item_coins_04", "rpg/item_misc_06", "rpg/spell_02"],
    "light": ["magical/magical_3", "magical/magical_1", "magical/magical_5"],
    "swell": ["magical/magical_2", "magical/magical_4", "artisticdude/magic1"],
    "dark": numbered("artisticdude", "shade", (3, 2, 5, 4, 1), 1),
    "ghost": numbered("artisticdude", "shade", (11, 7, 13, 12), 1),
    "roar": ["rpg/creature_roar_03", "rpg/creature_roar_02", "artisticdude/giant2", "artisticdude/giant5"],
    "wet": ["rpg/creature_slime_03", "rpg/creature_slime_02", "rpg/creature_slime_01"],
    "wind": ["loops/noise_03"],
    "rumble": ["loops/rolling", "loops/ambient_03"],
}

HIT, CAST, BIG, HUGE = .42, .55, .7, .85

# name: (loudest level, variants, room, layers). A layer is (start, level, pool, speed, options): low and high cut the pitch
# range, long ends it after that many seconds, slow lets it begin softly, back plays it backwards.
SOUNDS = {
    # --- Bladeweaver: a heavy blade and fire. ---
    "bladeweaver/hit": (HIT, 5, 0, [(0, 1, "body", .9, {}), (0, .35, "clash", .7, dict(high=5200, long=.16)), (0, .3, "fire", 1.5, dict(long=.18))]),
    "bladeweaver/slash": (CAST, 3, .12, [(0, 1, "swish", .97, {}), (0, .6, "fire", 1.15, dict(long=.5)), (.02, .3, "slide", .75, dict(high=6500))]),
    "bladeweaver/whirl": (CAST, 4, 0, [(0, 1, "swish", 1, {}), (.02, .3, "fire", 1.35, dict(long=.3)), (.03, .22, "slide", .8, dict(high=6000))]),
    "bladeweaver/finisher": (BIG, 3, .15, [(0, .9, "heavy", .93, {}), (.05, .9, "thud", .8, {}), (.03, .6, "fire", .95, dict(long=.6)), (.05, .3, "clash", .6, dict(high=4500))]),
    "bladeweaver/dash": (CAST, 3, .1, [(0, 1, "heavy", .92, {}), (0, .5, "flame", 1.25, dict(long=.5)), (0, .5, "cloth", .9, {})]),
    "bladeweaver/launch": (CAST, 3, .12, [(0, 1, "thud", .9, {}), (.02, .9, "heavy", .95, {}), (.02, .35, "fire", 1.2, dict(long=.35))]),
    "bladeweaver/step": (CAST, 3, .25, [(0, .7, "fire", 1.1, dict(long=.45)), (0, .6, "heavy", .95, {}), (0, .3, "dark", .7, dict(high=2500))]),
    "bladeweaver/chains": (CAST, 3, .1, [(0, 1, "chain", .85, dict(high=8000)), (0, .7, "heavy", .95, {}), (.09, .6, "chain", 1, dict(high=8000))]),
    "bladeweaver/chain_hit": (HIT, 4, 0, [(0, 1, "body", 1, {}), (0, .5, "chain", .9, dict(high=7000, long=.25))]),
    "bladeweaver/yank": (CAST, 3, .08, [(0, 1, "chain", .75, dict(high=7000)), (.03, .6, "heavy", .95, {})]),
    "bladeweaver/call": (CAST, 2, .35, [(0, .8, "flame", .7, dict(slow=.15)), (0, .5, "deep", .7, {}), (.1, .35, "slide", .5, dict(high=5000))]),
    "bladeweaver/impact": (BIG, 3, .25, [(0, 1, "boom", .8, {}), (0, .7, "crack", .8, {}), (0, .4, "clash", .5, dict(high=4500)), (.08, .4, "rubble", .85, {}), (.02, .4, "fire", .9, {})]),
    "bladeweaver/gate_blade": (HIT, 4, 0, [(0, 1, "swish", 1.07, {}), (.01, .3, "slide", .9, dict(high=6500, long=.25))]),
    "bladeweaver/ready": (.3, 2, .15, [(0, 1, "ding", .8, dict(high=5000, long=.4)), (0, .5, "fire", 1.4, dict(long=.25))]),
    "bladeweaver/demon": (HUGE, 2, .4, [(0, .9, "roar", .65, {}), (0, .9, "boom", .6, {}), (.05, .7, "flame", .75, {}), (.05, .5, "fire", .8, {})]),
    "bladeweaver/demon_end": (BIG, 2, .35, [(0, .8, "flame", .7, {}), (0, .5, "roar", .55, dict(high=1200)), (.1, .3, "ghost", .7, {})]),
    # --- Swordstorm: thin steel and wind, light and quick. ---
    "swordstorm/draw": (.35, 3, 0, [(0, 1, "unsheathe", 1.05, dict(high=8000, long=.3))]),
    "swordstorm/slash": (CAST, 4, .08, [(0, 1, "swish", 1.1, {}), (0, .3, "slice", 1, dict(high=8000, long=.3))]),
    "swordstorm/storm": (BIG, 3, .15, [(0, 1, "heavy", .95, {}), (.04, .8, "swish", 1.05, {}), (0, .4, "slide", .8, dict(high=7000)), (0, .35, "wind", 1.2, dict(long=.6, slow=.05))]),
    "swordstorm/hit": (HIT, 5, 0, [(0, 1, "body", 1.15, {}), (0, .35, "clash", 1, dict(high=7000, long=.12))]),
    "swordstorm/ready": (.22, 3, .1, [(0, 1, "ding", 1.2, dict(high=6000, long=.25))]),
    "swordstorm/third": (HIT, 4, .08, [(0, 1, "body", .95, {}), (0, .55, "clash", .9, dict(high=6500, long=.25))]),
    "swordstorm/cast": (CAST, 3, .05, [(0, 1, "swish", 1.12, {}), (.04, .6, "chain", 1.15, dict(high=9000))]),
    "swordstorm/hook": (CAST, 3, .05, [(0, 1, "body", .95, {}), (0, .5, "clash", .8, dict(high=6500)), (.03, .4, "chain", 1, dict(high=8000))]),
    "swordstorm/parry": (CAST, 5, .12, [(0, 1, "clash", 1, dict(high=8500)), (0, .5, "thud", 1.2, {})]),
    "swordstorm/rise": (CAST, 3, .12, [(0, 1, "swish", 1, {}), (.05, .7, "swish", 1.12, {}), (.02, .3, "slide", 1, dict(high=7500))]),
    "swordstorm/wave": (HIT, 4, .05, [(0, 1, "swish", 1.05, {}), (0, .2, "slice", .9, dict(high=6000, long=.25))]),
    "swordstorm/rush": (HUGE, 2, .3, [(0, 1, "wind", .8, dict(long=1.3, slow=.1)), (0, .9, "deep", .8, {}), (.05, .6, "unsheathe", .7, dict(high=7000)), (0, .8, "heavy", .91, {}), (.18, .5, "heavy", .95, {})]),
    # --- Vanguard: an axe, wood, iron and rock. ---
    "vanguard/hit": (HIT, 5, 0, [(0, 1, "body", .8, {}), (0, .6, "thud", .9, dict(long=.25))]),
    "vanguard/draw": (.35, 3, 0, [(0, 1, "cloth", .85, {}), (.05, .4, "unsheathe", .75, dict(high=5000, long=.3))]),
    "vanguard/lift": (.35, 3, 0, [(0, 1, "cloth", .75, {}), (.04, .8, "heavy", .91, {})]),
    "vanguard/swing": (CAST, 4, .06, [(0, 1, "heavy", .92, {}), (.03, .6, "swish", .97, {})]),
    "vanguard/crush": (BIG, 3, .12, [(0, 1, "thud", .75, {}), (0, .7, "body", .7, {}), (0, .5, "crack", .9, dict(long=.35))]),
    "vanguard/execute": (BIG, 3, .25, [(0, 1, "boom", .75, dict(long=.7)), (0, .8, "body", .65, {}), (0, .5, "crack", .75, {}), (.02, .3, "deepgong", .6, {})]),
    "vanguard/slam": (BIG, 3, .12, [(0, 1, "deep", .85, {}), (0, .8, "crack", .85, {}), (.06, .4, "rubble", 1, dict(long=.6))]),
    "vanguard/shatter": (BIG, 3, .15, [(0, 1, "plate", .75, {}), (0, .8, "thud", .8, {}), (.02, .5, "shatter", .7, dict(high=6000)), (0, .5, "clash", .7, dict(high=6000))]),
    "vanguard/stance": (CAST, 2, .15, [(0, 1, "plate", .7, {}), (.05, .5, "deepgong", .8, {})]),
    "vanguard/block": (HIT, 5, 0, [(0, 1, "thud", 1, {}), (0, .6, "plate", .9, dict(high=5000, long=.25))]),
    "vanguard/full": (.3, 5, 0, [(0, 1, "thud", .85, dict(long=.25))]),
    "vanguard/roar": (CAST, 2, .25, [(0, 1, "roar", .75, {})]),
    "vanguard/quake": (HUGE, 2, .4, [(0, 1, "boom", .55, {}), (0, .8, "crack", .6, {}), (.05, .8, "rubble", .7, {}), (.2, .6, "rubble", .85, {}), (0, .5, "rumble", .7, dict(long=1.5))]),
    "vanguard/rock": (CAST, 4, .08, [(0, 1, "crack", .85, {}), (.04, .6, "pebble", .9, {}), (0, .6, "thud", .8, {})]),
    # --- Cutthroat: quick knives. ---
    "cutthroat/hit": (HIT, 5, 0, [(0, 1, "body", 1.2, dict(long=.18)), (0, .4, "slice", 1.1, dict(high=7000, long=.18))]),
    "cutthroat/stab": (CAST, 4, 0, [(0, .9, "flick", .75, {}), (.03, .9, "body", 1.1, {}), (.02, .4, "slice", 1.2, dict(high=8000, long=.2))]),
    "cutthroat/deep": (CAST, 3, .05, [(0, 1, "body", .85, {}), (.01, .45, "wet", .9, dict(high=4500, long=.3)), (0, .4, "slice", .85, dict(high=6500))]),
    "cutthroat/dash": (CAST, 3, .06, [(0, 1, "swish", .97, {}), (0, .5, "cloth", 1.1, {}), (.05, .3, "slice", 1, dict(high=7500))]),
    "cutthroat/whirl": (CAST, 4, 0, [(0, 1, "swish", 1.07, {}), (.02, .3, "slice", 1.1, dict(high=7500, long=.25))]),
    "cutthroat/windup": (.35, 3, 0, [(0, 1, "unsheathe", .95, dict(high=7500)), (0, .5, "cloth", 1, {})]),
    "cutthroat/leap": (CAST, 3, .05, [(0, 1, "cloth", .95, {}), (0, 1, "heavy", .95, {})]),
    "cutthroat/ready": (.22, 3, 0, [(0, 1, "slice", 1.25, dict(high=7000, long=.2))]),
    "cutthroat/heart": (.35, 2, 0, [(0, 1, "deep", .75, dict(high=250, long=.2)), (.17, .7, "deep", .7, dict(high=220, long=.2))]),
    "cutthroat/craze": (BIG, 2, .25, [(0, .9, "roar", .85, dict(high=2500)), (0, .8, "deep", .7, {}), (.05, .5, "unsheathe", .8, dict(high=6500))]),
    "cutthroat/execute": (BIG, 3, .15, [(0, 1, "body", .7, {}), (0, .8, "deep", .9, {}), (0, .5, "slice", .75, dict(high=7000)), (.03, .4, "wet", .8, dict(high=4000, long=.35))]),
    # --- Shadow: breath, cloth and thin blades. ---
    "shadow/hit": (HIT, 5, 0, [(0, 1, "body", 1.1, dict(long=.18)), (0, .4, "dark", 1.2, dict(long=.22))]),
    "shadow/throw": (CAST, 4, 0, [(0, 1, "flick", .65, {}), (0, .4, "slice", 1.25, dict(high=8000, long=.25))]),
    "shadow/backstab": (CAST, 3, .08, [(0, 1, "body", .85, {}), (0, .5, "slice", .95, dict(high=7500)), (0, .45, "dark", .85, {})]),
    "shadow/jump": (CAST, 3, .15, [(0, .8, "dark", .9, {}), (0, .8, "heavy", .95, {}), (0, .4, "cloth", 1.1, {})]),
    "shadow/fade": (CAST, 3, .25, [(0, 1, "dark", .75, dict(slow=.06)), (0, .5, "cloth", .85, {})]),
    "shadow/swap": (CAST, 3, .2, [(0, .8, "dark", 1, dict(back=True)), (.12, .8, "swish", 1, {})]),
    "shadow/echo": (CAST, 2, .35, [(0, 1, "ghost", .85, dict(slow=.08)), (0, .4, "cloth", .8, {})]),
    "shadow/cloak": (CAST, 2, .35, [(0, 1, "ghost", .7, dict(slow=.05)), (0, .9, "cloth", .65, {}), (0, .5, "deep", .8, {})]),
    "shadow/ready": (.25, 3, .1, [(0, 1, "dark", 1.35, dict(long=.25))]),
    "shadow/seal": (BIG, 2, .35, [(0, .9, "ghost", .65, {}), (0, .8, "deep", .7, {}), (0, .3, "deepgong", .7, {})]),
    "shadow/burst": (BIG, 2, .35, [(0, 1, "boom", .65, {}), (0, .7, "ghost", .75, {}), (0, .4, "shatter", .6, dict(high=5000))]),
    # --- Sharpshooter: a mechanism, a shot and stones that are drawn in. ---
    "sharpshooter/light": (.4, 5, 0, [(0, 1, "flick", .95, {}), (0, .55, "swell", 2.1, dict(long=.16)), (0, .3, "ding", 1.7, dict(high=7000, long=.12))]),
    "sharpshooter/full": (CAST, 4, .15, [(0, 1, "swell", 1.5, dict(long=.4)), (0, .8, "swish", .9, {}), (0, .45, "ding", .85, dict(high=6000, long=.35)), (0, .5, "deep", 1.2, dict(long=.2))]),
    "sharpshooter/hit": (.3, 5, 0, [(0, 1, "body", 1.25, dict(long=.15))]),
    "sharpshooter/headshot": (.4, 3, .08, [(0, 1, "ding", 1.05, dict(high=6000, long=.35)), (0, .7, "body", 1.1, {})]),
    "sharpshooter/ready": (.22, 2, 0, [(0, 1, "ding", 1.5, dict(high=6500, long=.18))]),
    "sharpshooter/pierce": (BIG, 3, .25, [(0, 1, "swell", 1.15, dict(long=.6)), (0, .9, "heavy", .93, {}), (0, .6, "ding", .6, dict(high=6000, long=.5)), (0, .7, "deep", .9, dict(long=.35))]),
    "sharpshooter/blast": (BIG, 3, .2, [(0, 1, "heavy", .8, {}), (0, .8, "deep", .8, {}), (0, .7, "swell", .8, dict(high=5000, long=.5)), (.03, .5, "wind", 1.1, dict(long=.4))]),
    "sharpshooter/hook": (CAST, 3, .05, [(0, 1, "swish", 1.02, {}), (0, .6, "chain", 1.1, dict(high=8000)), (0, .4, "swell", 1.8, dict(long=.2))]),
    "sharpshooter/latch": (CAST, 3, .05, [(0, 1, "thud", 1.1, {}), (0, .6, "clash", .9, dict(high=6000, long=.2))]),
    "sharpshooter/fling": (CAST, 3, .08, [(0, 1, "heavy", .92, {}), (0, .6, "cloth", 1, {})]),
    "sharpshooter/slam": (BIG, 3, .15, [(0, 1, "deep", .9, {}), (0, .6, "crack", .95, {}), (.05, .3, "rubble", 1.1, dict(long=.5))]),
    "sharpshooter/snare": (CAST, 2, .3, [(0, .8, "deep", .7, {}), (0, .6, "rumble", .9, dict(long=.7, slow=.05)), (0, .4, "rubble", .7, dict(back=True, long=.6))]),
    "sharpshooter/burst": (BIG, 3, .3, [(0, 1, "deep", .7, {}), (0, .8, "ghost", .9, {}), (0, .7, "swell", .7, dict(high=4500, long=.6)), (.04, .4, "rubble", .9, {})]),
    "sharpshooter/charge": (BIG, 1, .1, [(0, 1, "rumble", 1.1, dict(long=1.1, slow=.9)), (0, .7, "swell", 1, dict(long=1.1, slow=.8)), (0, .5, "wind", 1.3, dict(long=1.1, slow=.9))]),
    "sharpshooter/hole": (BIG, 2, .4, [(0, 1, "boom", .5, {}), (0, .7, "rumble", .6, dict(long=1.6)), (0, .5, "flame", .55, dict(high=1800))]),
    "sharpshooter/collapse": (HUGE, 2, .4, [(0, .7, "rubble", .7, dict(back=True, long=.35)), (.3, 1, "boom", .55, {}), (.32, .6, "crack", .65, {}), (.35, .5, "rubble", .75, {})]),
    # --- Guardian: a shield, a bell and warm light. ---
    "guardian/block": (HIT, 5, .06, [(0, 1, "thud", 1.05, {}), (0, .5, "plate", 1.1, dict(high=5500, long=.25)), (0, .2, "ding", .7, dict(high=4000, long=.3))]),
    "guardian/perfect": (CAST, 3, .2, [(0, 1, "clash", .8, dict(high=7000)), (0, .7, "ding", .75, dict(high=5000)), (0, .7, "thud", .9, {})]),
    "guardian/raise": (.4, 3, .08, [(0, 1, "plate", .8, dict(high=4500)), (0, .7, "cloth", .85, {})]),
    "guardian/bash": (CAST, 3, .06, [(0, 1, "thud", .8, {}), (0, .8, "plate", .8, dict(long=.35)), (0, .6, "heavy", .95, {})]),
    "guardian/leap": (CAST, 3, .1, [(0, 1, "heavy", .92, {}), (0, .8, "cloth", .8, {}), (.02, .3, "chain", .8, dict(high=5000))]),
    "guardian/rescue": (CAST, 2, .25, [(0, 1, "thud", .85, {}), (0, .6, "ding", .6, dict(high=4000)), (0, .35, "light", .8, dict(high=2500, slow=.05))]),
    "guardian/shout": (BIG, 2, .25, [(0, 1, "roar", .95, {}), (0, .5, "gong", .7, dict(high=3000))]),
    "guardian/heal": (.32, 3, .3, [(0, 1, "light", .9, dict(high=2500, slow=.06, long=.9)), (0, .15, "spark", .8, dict(high=5000))]),
    "guardian/wave": (CAST, 3, .2, [(0, 1, "heavy", .92, {}), (0, .5, "swell", .85, dict(high=2500, long=.8)), (0, .3, "wind", 1, dict(long=.6, slow=.05))]),
    "guardian/turn": (.38, 2, .2, [(0, 1, "heavy", .95, {}), (0, .4, "ding", .7, dict(high=4000, long=.4))]),
    "guardian/light": (CAST, 2, .35, [(0, 1, "light", .75, dict(high=2500, slow=.05)), (0, .5, "gong", .9, dict(high=3500))]),
    "guardian/purify": (CAST, 2, .35, [(0, 1, "light", 1, dict(high=3000, slow=.04)), (0, .5, "heavy", .93, {}), (0, .25, "spark", .75, dict(high=6000))]),
    "guardian/bastion": (BIG, 2, .3, [(0, 1, "deep", .8, {}), (0, .6, "gong", .6, dict(high=3500)), (0, .6, "plate", .65, {})]),
    "guardian/collapse": (BIG, 2, .3, [(0, 1, "boom", .8, {}), (0, .5, "shatter", .65, dict(high=6000)), (0, .4, "gong", .7, dict(high=3000))]),
    "guardian/aegis": (HUGE, 2, .45, [(0, .9, "gong", .5, dict(high=3500)), (0, .9, "boom", .6, {}), (.05, .6, "light", .6, dict(high=2500, slow=.1)), (0, .5, "deepgong", .6, {})]),
    # --- Hierophant: holy fire and a deep bell. ---
    "hierophant/hit": (HIT, 5, 0, [(0, 1, "body", 1, {}), (0, .45, "fire", 1.35, dict(long=.25))]),
    "hierophant/chain": (CAST, 3, .1, [(0, 1, "chain", .9, dict(high=8000)), (0, .7, "swish", .97, {}), (0, .3, "fire", 1.2, dict(long=.4))]),
    "hierophant/chain_hit": (HIT, 4, .05, [(0, 1, "body", .95, {}), (0, .5, "chain", .9, dict(high=6500, long=.3))]),
    "hierophant/kindle": (CAST, 3, .15, [(0, 1, "fire", 1, dict(long=.8)), (0, .5, "heavy", .95, {})]),
    "hierophant/fade": (.35, 3, .15, [(0, 1, "fire", .8, dict(high=3500, long=.6))]),
    "hierophant/gather": (.45, 2, .15, [(0, 1, "fire", .95, dict(back=True, long=.6)), (0, .4, "wind", 1, dict(long=.6, slow=.3))]),
    "hierophant/burst": (CAST, 3, .2, [(0, 1, "boom", 1, {}), (0, .7, "fire", 1, {})]),
    "hierophant/burst_kindled": (BIG, 3, .25, [(0, 1, "boom", .75, {}), (0, .8, "flame", .85, {}), (.03, .6, "fire", .9, {})]),
    "hierophant/barrier": (CAST, 2, .3, [(0, .8, "gong", .8, dict(high=3500)), (0, .8, "fire", .85, dict(slow=.05)), (0, .4, "deep", .9, {})]),
    "hierophant/barrier_burst": (BIG, 2, .3, [(0, 1, "boom", .8, {}), (0, .5, "shatter", .7, dict(high=6000)), (.03, .6, "fire", .85, {})]),
    "hierophant/shielded": (.38, 3, .1, [(0, 1, "thud", 1.1, {}), (0, .5, "fire", 1.3, dict(long=.3))]),
    "hierophant/heal": (.32, 3, .3, [(0, 1, "light", .8, dict(high=2200, slow=.06, long=.9)), (0, .3, "fire", 1.2, dict(long=.4, high=4000))]),
    "hierophant/raise": (.45, 2, .15, [(0, 1, "cloth", .75, {}), (0, .6, "fire", .9, dict(slow=.1, long=.7))]),
    "hierophant/release": (CAST, 3, .15, [(0, 1, "heavy", .92, {}), (0, .7, "fire", 1.05, {})]),
    "hierophant/wall": (CAST, 2, .2, [(0, 1, "flame", .85, {}), (0, .6, "deep", .85, {}), (.05, .5, "fire", .9, {})]),
    "hierophant/verdict": (BIG, 2, .3, [(0, 1, "deepgong", .75, {}), (0, .8, "boom", .8, {}), (.02, .7, "fire", .85, {})]),
    "hierophant/cleave": (.38, 4, 0, [(0, 1, "swish", 1, {}), (0, .35, "fire", 1.3, dict(long=.3))]),
    "hierophant/avatar": (HUGE, 2, .45, [(0, .9, "gong", .45, dict(high=3000)), (0, .8, "flame", .7, {}), (.05, .7, "fire", .8, {}), (0, .8, "heavy", .87, {}), (.25, .5, "cloth", .5, {})]),
    "hierophant/dive": (BIG, 2, .2, [(0, 1, "heavy", .87, {}), (0, .7, "wind", 1.1, dict(long=.8, slow=.2)), (0, .5, "fire", .95, {})]),
    "hierophant/impact": (HUGE, 2, .4, [(0, 1, "boom", .6, {}), (0, .7, "crack", .7, {}), (.03, .8, "flame", .75, {}), (0, .4, "deepgong", .55, {}), (.1, .4, "rubble", .8, {})]),
    # --- Inquisitor: a spear, chains and a court bell. ---
    "inquisitor/hit": (HIT, 5, 0, [(0, 1, "body", 1, {}), (0, .3, "clash", .85, dict(high=6000, long=.15))]),
    "inquisitor/thrust": (CAST, 4, .05, [(0, 1, "swish", 1.07, {}), (0, .3, "slice", .9, dict(high=7000, long=.3))]),
    "inquisitor/tip": (CAST, 4, .1, [(0, 1, "body", .9, {}), (0, .5, "clash", .95, dict(high=7000, long=.25))]),
    "inquisitor/throw": (CAST, 3, .06, [(0, 1, "heavy", .95, {}), (0, .5, "cloth", 1, {}), (.02, .25, "slide", 1, dict(high=7000))]),
    "inquisitor/stick": (CAST, 4, .06, [(0, 1, "thud", 1, {}), (0, .5, "crack", 1.1, dict(long=.25)), (0, .3, "clash", .8, dict(high=6000, long=.2))]),
    "inquisitor/recall": (.45, 3, .1, [(0, 1, "heavy", .95, dict(back=True)), (0, .4, "slide", .9, dict(high=7000, back=True))]),
    "inquisitor/catch": (.42, 3, 0, [(0, 1, "thud", 1.25, dict(long=.2)), (0, .4, "clash", 1, dict(high=6000, long=.15))]),
    "inquisitor/purge": (CAST, 3, .15, [(0, 1, "heavy", .95, {}), (.02, .7, "body", .85, {}), (0, .4, "fire", 1.1, dict(long=.4))]),
    "inquisitor/silenced": (CAST, 2, .2, [(0, 1, "thud", .75, {}), (0, .5, "deepgong", .9, dict(high=2000, long=.6))]),
    "inquisitor/smite": (BIG, 3, .25, [(0, 1, "boom", .95, {}), (0, .6, "crack", .95, {}), (0, .3, "gong", .9, dict(high=3500))]),
    "inquisitor/fire": (CAST, 3, .15, [(0, 1, "flame", .95, {}), (0, .6, "fire", .95, {})]),
    "inquisitor/burst": (BIG, 3, .2, [(0, 1, "boom", .85, {}), (0, .7, "fire", .9, {})]),
    "inquisitor/heal": (.32, 3, .3, [(0, 1, "light", .85, dict(high=2300, slow=.06, long=.9))]),
    "inquisitor/judged": (.35, 3, .15, [(0, 1, "ding", .65, dict(high=3500, long=.5))]),
    "inquisitor/toll": (CAST, 2, .4, [(0, 1, "gong", .5, dict(high=2500))]),
    "inquisitor/call": (BIG, 2, .4, [(0, 1, "gong", .45, dict(high=2500)), (0, .5, "swell", .6, dict(high=2000, slow=.2))]),
    "inquisitor/chains": (CAST, 3, .12, [(0, 1, "chain", .75, dict(high=7000)), (.1, .8, "chain", .85, dict(high=7000)), (0, .5, "thud", .9, {})]),
    "inquisitor/trial": (BIG, 2, .35, [(0, 1, "deepgong", .6, {}), (0, .7, "chain", .65, dict(high=5500)), (0, .7, "deep", .75, {})]),
    "inquisitor/god": (HUGE, 2, .5, [(0, 1, "gong", .4, dict(high=2500)), (0, .8, "swell", .5, dict(high=2000, slow=.2)), (0, .6, "wind", .7, dict(long=1.5, slow=.3))]),
    "inquisitor/verdict": (HUGE, 2, .45, [(0, 1, "boom", .55, {}), (0, .8, "crack", .65, {}), (0, .5, "gong", .5, dict(high=3000)), (.08, .5, "rubble", .75, {})]),
    # --- Two players did something together. ---
    "combo/link": (.5, 2, .3, [(0, 1, "ding", .75, dict(high=5000)), (.09, .8, "ding", 1, dict(high=5500)), (0, .4, "light", 1, dict(high=3000, long=.8))]),
    # --- What a hit did, only for whoever dealt it. Short and dry, below the sound of the skill. ---
    "impact/hit": (.3, 4, 0, [(0, 1, "body", 1.5, dict(low=150, high=5000, long=.07))]),
    "impact/strong": (.45, 4, 0, [(0, 1, "thud", 1.1, dict(long=.14)), (0, .7, "body", 1.1, dict(high=6000, long=.1))]),
    "impact/opening": (.5, 3, .1, [(0, 1, "clash", 1.25, dict(high=7000, long=.2)), (.04, .6, "ding", .8, dict(high=5000, long=.5))]),
    "impact/finisher": (.7, 3, .15, [(0, 1, "thud", .7, dict(long=.3)), (0, .8, "crack", .8, dict(long=.3)), (.02, .6, "clash", .8, dict(high=6000, long=.4))]),
    "impact/link": (.25, 2, 0, [(0, 1, "ding", 1.2, dict(high=6000, long=.15))]),
    "impact/kill": (.5, 3, .08, [(0, 1, "thud", .8, dict(long=.22)), (0, .7, "crack", 1.3, dict(long=.15)), (.03, .35, "ding", .6, dict(high=3500, long=.35))]),
}


def limited(wave, low, high):
    spectrum, pitch = np.fft.rfft(wave), np.fft.rfftfreq(len(wave), 1 / RATE)
    return np.fft.irfft(spectrum / np.sqrt(1 + (low / np.maximum(pitch, 1)) ** 6) / np.sqrt(1 + (pitch / high) ** 6), len(wave))


SAMPLES = {}


def sample(name):
    """The recording without the silence around it, at full level."""
    if name not in SAMPLES:
        folder, file = name.split("/")
        found = [p for p in sorted((PACKS / folder).rglob(file + ".*"))
                 if not p.name.startswith("._") and "__MACOSX" not in p.parts and p.suffix in (".ogg", ".wav", ".mp3", ".flac")]
        assert found, name
        sound = aud.Sound.file(str(found[0]))
        wave = np.asarray(sound.data(), float).mean(1)
        wave = np.interp(np.arange(0, len(wave) - 1, sound.specs[0] / RATE), np.arange(len(wave)), wave)
        wave -= wave.mean()
        level = np.convolve(np.abs(wave), np.ones(200) / 200, "same")
        loud = np.flatnonzero(level > level.max() * .03)
        wave = wave[max(0, loud[0] - 60):loud[-1] + 400]
        SAMPLES[name] = wave / np.abs(wave).max()
    return SAMPLES[name]


def layer(name, speed, low=45, high=9500, long=None, slow=.0015, back=False):
    wave = sample(name)[:RATE * 3]
    if back:
        wave = wave[::-1]
    elif slow < .02:
        # Recorded swings and flames build up slowly. A skill has to be heard when the key is pressed.
        peak = int(np.argmax(np.convolve(np.abs(wave), np.ones(300) / 300, "same")))
        wave, slow = wave[max(0, peak - int(.09 * RATE * speed)):], .012 if peak > .09 * RATE * speed else slow
    at = np.arange(0, len(wave) - 1, speed)
    # A faster recording folds its highest tones down, so they go first.
    wave = np.interp(at, np.arange(len(wave)), limited(wave, 20, 20000 / max(1, speed)))
    if name.startswith(("swoshes/", "swishes/", "artisticdude/swing")):
        # The microphone was close, so the air needs less rumble and more hiss.
        spectrum, pitch = np.fft.rfft(wave), np.fft.rfftfreq(len(wave), 1 / RATE)
        wave = np.fft.irfft(spectrum * np.clip(pitch / 350, .02, 12) ** 1.1, len(wave))
        low = max(low, 180)
    wave = limited(wave, low, high)
    if long:
        wave = wave[:int(long * RATE)].copy()
        end = max(1, int(len(wave) * .5))
        wave[-end:] *= np.cos(np.linspace(0, np.pi / 2, end)) ** 2
    begin = min(len(wave), int(slow * RATE))
    wave[:begin] *= np.linspace(0, 1, begin)
    end = min(len(wave), 500)
    wave[-end:] *= np.linspace(1, 0, end)
    return wave / max(1e-6, np.abs(wave).max())


def room(wave, share):
    """A short hall, so that the layers sound like one place."""
    if not share:
        return wave
    long = int(RATE * (.35 + share * 1.6))
    tail = np.random.default_rng(7).normal(size=long) * np.exp(-np.arange(long) / RATE / (.09 + share * .38))
    tail = limited(tail, 180, 3200)
    size = len(wave) + long
    wet = np.fft.irfft(np.fft.rfft(wave, size) * np.fft.rfft(tail, size), size)
    result = np.concatenate([wave, np.zeros(long)])
    return result + wet / np.abs(wet).max() * np.abs(wave).max() * share


def mixed(number, variant, layers, share):
    chance = np.random.default_rng(1000 * number + variant)
    waves = []
    for place, (start, level, pool, speed, options) in enumerate(layers):
        names = POOLS[pool]
        wave = layer(names[(variant + place + number) % len(names)], speed * chance.uniform(.95, 1.05), **options)
        waves.append((int(start * chance.uniform(.8, 1.2) * RATE), wave * level * chance.uniform(.88, 1.1)))
    result = np.zeros(max(start + len(wave) for start, wave in waves))
    for start, wave in waves:
        result[start:start + len(wave)] += wave
    result = room(result, share)
    # A soft limit keeps single peaks from making the rest quiet.
    result = np.tanh(result / np.abs(result).max() * 1.6)
    quiet = np.flatnonzero(np.abs(result) > .004)
    result = result[:quiet[-1] + 1]
    end = min(len(result), 1500)
    result[-end:] *= np.linspace(1, 0, end)
    return result / np.abs(result).max()


def loudness(wave):
    """The level of the loudest 80 milliseconds, with less weight on tones the ear hardly notices."""
    heard = limited(wave, 220, 9000)
    window = int(RATE * .08)
    return np.sqrt(np.convolve(heard ** 2, np.ones(window) / window, "same").max())


def save(name, wave):
    path = OUT / f"sounds/skill/{name}.ogg"
    path.parent.mkdir(parents=True, exist_ok=True)
    aud.Sound.buffer(wave.astype(np.float32).reshape(-1, 1), RATE).write(
        str(path), RATE, aud.CHANNELS_MONO, aud.FORMAT_S16, aud.CONTAINER_OGG, aud.CODEC_VORBIS, 96000, 4096)


def beam():
    """Plays again and again, so its end runs into its beginning."""
    size, overlap = int(RATE * 1.7), int(RATE * .3)
    parts = [("rumble", 0, .9, 1), ("rumble", 1, 1.3, .8), ("wind", 0, 1, .5)]
    result = np.zeros(size + overlap)
    for pool, index, speed, level in parts:
        wave = layer(POOLS[pool][index], speed)
        inner = wave[600:-600]
        result += np.resize(inner, size + overlap) * level
    rise = np.linspace(0, 1, overlap)
    result[:overlap] *= rise
    result[-overlap:] *= 1 - rise
    return result / np.abs(result).max()


WANTED = [name for name in SOUNDS if not GROUPS or name.split("/")[0] in GROUPS]
if GROUPS:
    events = json.loads((OUT / "sounds.json").read_text("utf-8"))
    for group in GROUPS:
        shutil.rmtree(OUT / "sounds/skill" / group, ignore_errors=True)
else:
    events = {}
    shutil.rmtree(OUT / "sounds/skill", ignore_errors=True)
for pool in {layer[2] for name in WANTED for layer in SOUNDS[name][3]} if GROUPS else POOLS:
    for name in POOLS[pool]:
        sample(name)


def build(number, name):
    target, variants, share, layers = SOUNDS[name]
    entries = []
    for variant in range(variants):
        wave = mixed(number, variant, layers, share)
        # Equally loud variants: by what is heard, not by the highest peak.
        gain = min(target * .38 / loudness(wave), .84)
        file = f"{name}_{variant + 1}" if variants > 1 else name
        save(file, wave * gain)
        entries.append({"name": "hecate:skill/" + file})
    events["skill." + name.replace("/", ".")] = {"sounds": entries}


with ThreadPoolExecutor(6) as pool:
    list(pool.map(build, [list(SOUNDS).index(name) for name in WANTED], WANTED))
if not GROUPS or "sharpshooter" in GROUPS:
    loop = beam()
    save("sharpshooter/beam_loop", loop * min(.95, .5 * .38 / loudness(loop)))
    events["skill.sharpshooter.beam_loop"] = {"sounds": [{"name": "hecate:skill/sharpshooter/beam_loop"}]}
(OUT / "sounds.json").write_text(json.dumps(dict(sorted(events.items())), indent=1) + "\n", encoding="utf-8", newline="\n")
print(len(events), "sounds,", sum(len(e["sounds"]) for e in events.values()), "files")
