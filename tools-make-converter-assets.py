#!/usr/bin/env python3
"""Writes the textures and models of the Redstone Converter (our own pixel art, no third-party assets).

    python tools-make-converter-assets.py

Textures (16 x 16) in mod/src/main/resources/assets/bwr/textures/block/:
  redstone_converter_side.png   dark steel casing with a lighter edge
  redstone_converter_front.png  the face that touches the machine: a steel plate with a copper contact pad
  redstone_converter_back.png   the outer face: a steel plate with a socket for the lamp
  redstone_converter_lamp_off.png / _lamp_on.png   the state lamp: dark glass / lit red
Models: block/redstone_converter_off.json and _on.json (a flat box, front toward the machine, a lamp on the back), and the item model.
Needs Pillow. The converter faces north in the model; the blockstate turns it.
"""
import json
import os
from PIL import Image

ROOT = os.path.dirname(os.path.abspath(__file__))
ASSETS = os.path.join(ROOT, "mod", "src", "main", "resources", "assets", "bwr")
TEX = os.path.join(ASSETS, "textures", "block")
MODELS = os.path.join(ASSETS, "models", "block")

STEEL = (88, 94, 102, 255)
STEEL_DARK = (60, 65, 72, 255)
STEEL_LIGHT = (124, 131, 140, 255)
COPPER = (184, 110, 62, 255)
COPPER_DARK = (130, 74, 40, 255)
LAMP_OFF = (74, 28, 30, 255)
LAMP_OFF_DARK = (44, 18, 20, 255)
LAMP_ON = (255, 70, 60, 255)
LAMP_ON_LIGHT = (255, 170, 150, 255)


def plate(base, edge, corner):
    img = Image.new("RGBA", (16, 16), base)
    for i in range(16):
        for p in ((i, 0), (i, 15), (0, i), (15, i)):
            img.putpixel(p, edge)
    for p in ((0, 0), (15, 0), (0, 15), (15, 15)):
        img.putpixel(p, corner)
    return img


def rect(img, x0, y0, x1, y1, colour):
    for x in range(x0, x1 + 1):
        for y in range(y0, y1 + 1):
            img.putpixel((x, y), colour)


def side():
    img = plate(STEEL, STEEL_LIGHT, STEEL_DARK)
    for y in range(2, 14, 2):
        for x in range(2, 14):
            img.putpixel((x, y), STEEL_DARK if (x + y) % 4 == 0 else STEEL)
    return img


def front():
    img = plate(STEEL, STEEL_DARK, STEEL_DARK)
    rect(img, 4, 4, 11, 11, COPPER_DARK)
    rect(img, 5, 5, 10, 10, COPPER)
    rect(img, 7, 7, 8, 8, (222, 150, 96, 255))
    for p in ((2, 2), (13, 2), (2, 13), (13, 13)):
        img.putpixel(p, STEEL_LIGHT)
    return img


def back():
    img = plate(STEEL, STEEL_LIGHT, STEEL_DARK)
    rect(img, 4, 4, 11, 11, STEEL_DARK)
    rect(img, 5, 5, 10, 10, STEEL)
    for p in ((2, 2), (13, 2), (2, 13), (13, 13)):
        img.putpixel(p, STEEL_DARK)
    return img


def lamp(on):
    img = Image.new("RGBA", (16, 16), LAMP_ON if on else LAMP_OFF)
    rect(img, 0, 0, 15, 0, LAMP_ON_LIGHT if on else LAMP_OFF_DARK)
    rect(img, 0, 0, 0, 15, LAMP_ON_LIGHT if on else LAMP_OFF_DARK)
    rect(img, 6, 6, 9, 9, LAMP_ON_LIGHT if on else LAMP_OFF_DARK)
    return img


def box(lo, hi, faces):
    return {"from": lo, "to": hi, "faces": {k: {"texture": "#" + v} for k, v in faces.items()}}


def model(lamp_tex):
    return {
        "textures": {
            "particle": "bwr:block/redstone_converter_side",
            "side": "bwr:block/redstone_converter_side",
            "front": "bwr:block/redstone_converter_front",
            "back": "bwr:block/redstone_converter_back",
            "lamp": "bwr:block/" + lamp_tex,
        },
        "elements": [
            box([2, 2, 0], [14, 14, 5], {"north": "front", "south": "back", "east": "side", "west": "side", "up": "side", "down": "side"}),
            box([6, 6, 5], [10, 10, 6], {"north": "side", "south": "lamp", "east": "lamp", "west": "lamp", "up": "lamp", "down": "lamp"}),
        ],
    }


def write_json(path, data):
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, indent=2)
        f.write("\n")


def main():
    os.makedirs(TEX, exist_ok=True)
    side().save(os.path.join(TEX, "redstone_converter_side.png"))
    front().save(os.path.join(TEX, "redstone_converter_front.png"))
    back().save(os.path.join(TEX, "redstone_converter_back.png"))
    lamp(False).save(os.path.join(TEX, "redstone_converter_lamp_off.png"))
    lamp(True).save(os.path.join(TEX, "redstone_converter_lamp_on.png"))
    write_json(os.path.join(MODELS, "redstone_converter_off.json"), model("redstone_converter_lamp_off"))
    write_json(os.path.join(MODELS, "redstone_converter_on.json"), model("redstone_converter_lamp_on"))
    write_json(os.path.join(ASSETS, "models", "item", "redstone_converter.json"), {"parent": "bwr:block/redstone_converter_off"})
    rot = {"north": {}, "south": {"y": 180}, "east": {"y": 90}, "west": {"y": 270}, "up": {"x": 270}, "down": {"x": 90}}
    variants = {}
    for facing, turn in rot.items():
        for powered in ("false", "true"):
            entry = {"model": "bwr:block/redstone_converter_" + ("on" if powered == "true" else "off")}
            entry.update(turn)
            variants["facing=%s,powered=%s" % (facing, powered)] = entry
    write_json(os.path.join(ASSETS, "blockstates", "redstone_converter.json"), {"variants": variants})


if __name__ == "__main__":
    main()
