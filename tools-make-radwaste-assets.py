#!/usr/bin/env python3
"""Writes the provisional radwaste assets: machine layouts (data/bwr/offgas/NAME.json, the BigLayout format), their loot tables,
blockstates, block/item models and 16x16 placeholder textures. Provisional until the models agent's layouts land (A65-MODELS-SPEC.md).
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
ITEMS = {"ion_exchange_resin": (200, 170, 70), "radwaste_prefilter_cartridge": (220, 220, 200), "spent_prefilter_cartridge": (160, 150, 120)}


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


for name, (size, ctrl, ports, rgb) in MACHINES.items():
    cells = []
    ordinal_of = {}
    for z in range(size[2]):
        for y in range(size[1]):
            for x in range(size[0]):
                o = len(cells)
                ordinal_of[(x, y, z)] = o
                cells.append({"index": o, "cell": [x, y, z], "bounds": [0, 0, 0, 1, 1, 1], "ordinal": o})
    w("data/bwr/offgas/%s.json" % name, {"size": list(size), "controller": list(ctrl),
        "ports": [{"role": r, "cell": list(c), "face": f} for r, c, f in ports], "cells": cells})
    loot(name, [{"formed": "false"}, {"cell": str(ordinal_of[ctrl])}])
    w("assets/bwr/blockstates/%s.json" % name, {"variants": {"": {"model": "bwr:block/radwaste/" + name}}})
    w("assets/bwr/models/block/radwaste/%s.json" % name, {"parent": "minecraft:block/cube_all", "textures": {"all": "bwr:block/radwaste/" + name}})
    w("assets/bwr/models/item/%s.json" % name, {"parent": "bwr:block/radwaste/" + name})
    tex("assets/bwr/textures/block/radwaste/%s.png" % name, rgb, band=True)

for name, rgb in SINGLES.items():
    loot(name, [{}]) if False else w("data/bwr/loot_table/blocks/%s.json" % name, {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [
        {"type": "minecraft:item", "name": "bwr:" + name, "functions": [{"function": "minecraft:copy_components", "source": "block_entity", "include": ["bwr:waste_load"]}]}],
        "conditions": [{"condition": "minecraft:survives_explosion"}]}]})
    w("assets/bwr/blockstates/%s.json" % name, {"variants": {"": {"model": "bwr:block/radwaste/" + name}}})
    box = [3, 0, 3, 13, 14, 13] if name == "waste_drum" else [1, 0, 1, 15, 16, 15]
    w("assets/bwr/models/block/radwaste/%s.json" % name, {"textures": {"all": "bwr:block/radwaste/" + name, "particle": "bwr:block/radwaste/" + name},
        "elements": [{"from": box[:3], "to": box[3:], "faces": {d: {"texture": "#all"} for d in ("north", "south", "east", "west", "up", "down")}}]})
    w("assets/bwr/models/item/%s.json" % name, {"parent": "bwr:block/radwaste/" + name})
    tex("assets/bwr/textures/block/radwaste/%s.png" % name, rgb, band=True)

for name, rgb in ITEMS.items():
    w("assets/bwr/models/item/%s.json" % name, {"parent": "minecraft:item/generated", "textures": {"layer0": "bwr:item/" + name}})
    tex("assets/bwr/textures/item/%s.png" % name, rgb)
print("ok")
