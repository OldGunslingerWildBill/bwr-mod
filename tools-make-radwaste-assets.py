#!/usr/bin/env python3
"""Writes the 16x16 item textures and models of the radwaste items. (The machines' layouts, models, blockstates and loot tables are the models
agent's: tools-export-a65.py.)
Run from anywhere. Idempotent."""
import json, os
from PIL import Image, ImageDraw

ROOT = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(ROOT, "mod/src/main/resources")

# name: (size W,H,L, controller cell, ports [(role, cell, face)], colour)
MACHINES = {
    "radwaste_collector_tank": ((3, 4, 3), (1, 0, 1), [("DRAIN_IN", (0, 1, 1), "west"), ("FEED_OUT", (2, 0, 1), "east")], (122, 140, 150)),
    "radwaste_filter_demineralizer": ((3, 3, 4), (1, 0, 1), [("FEED_IN", (1, 0, 3), "south"), ("CLEAN_OUT", (1, 0, 0), "north"), ("RESIN_OUT", (2, 1, 1), "east")], (96, 128, 112)),
    "radwaste_sample_tank": ((2, 3, 2), (0, 0, 0), [("CLEAN_IN", (0, 1, 0), "west"), ("RECYCLE_OUT", (1, 0, 1), "east")], (150, 150, 120)),
    "spent_resin_tank": ((3, 4, 3), (1, 0, 1), [("SLUICE_IN", (0, 1, 1), "west"), ("RESIN_OUT", (2, 0, 1), "east")], (140, 120, 96)),
    "hic_dewatering_station": ((4, 3, 4), (1, 0, 1), [("RESIN_IN", (0, 0, 1), "west"), ("DECANT_OUT", (3, 0, 1), "east")], (112, 120, 140)),
    "waste_drum_compactor": ((3, 3, 4), (1, 0, 1), [], (130, 130, 135)),
}
SINGLES = {"waste_drum": (150, 70, 60), "high_integrity_container": (190, 190, 175)}
ITEMS = {"ion_exchange_resin": (200, 170, 70), "radwaste_prefilter_cartridge": (220, 220, 200)}


def w(path, obj):
    p = os.path.join(RES, path)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    with open(p, "w", encoding="utf-8", newline="\n") as f:
        json.dump(obj, f, indent=2)
        f.write("\n")


def tex(path, rgb, band=False):
    p = os.path.join(RES, path)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    im = Image.new("RGB", (16, 16), rgb)
    d = ImageDraw.Draw(im)
    d.rectangle([0, 0, 15, 15], outline=tuple(max(0, c - 45) for c in rgb))
    if band:
        d.rectangle([0, 6, 15, 8], fill=(230, 190, 40))
    im.save(p)


def loot(name, cond_props):
    terms = [{"condition": "minecraft:block_state_property", "block": "bwr:" + name, "properties": p} for p in cond_props]
    w("data/bwr/loot_table/blocks/%s.json" % name, {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": "bwr:" + name}],
        "conditions": [{"condition": "minecraft:any_of", "terms": terms}, {"condition": "minecraft:survives_explosion"}]}]})


for name, rgb in ITEMS.items():
    w("assets/bwr/models/item/%s.json" % name, {"parent": "minecraft:item/generated", "textures": {"layer0": "bwr:item/" + name}})
    tex("assets/bwr/textures/item/%s.png" % name, rgb)
print("ok")
