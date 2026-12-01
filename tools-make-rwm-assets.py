#!/usr/bin/env python3
"""Writes the textures, models and blockstate of the rod worth minimizer (original pixel art, no outside source).

Run from anywhere with Pillow installed:  python tools-make-rwm-assets.py
Writes mod/src/main/resources/assets/bwr/textures/block/rod_worth_minimizer_*.png, the four lamp models
(off, on, block, bypass), the blockstate and the item model.
"""
import json
import os

from PIL import Image, ImageDraw

ROOT = os.path.dirname(os.path.abspath(__file__))
ASSETS = os.path.join(ROOT, "mod/src/main/resources/assets/bwr")
TEX = os.path.join(ASSETS, "textures")

# 3 x 5 pixel glyphs for the legend
GLYPHS = {
    "R": ["110", "101", "110", "101", "101"],
    "W": ["101", "101", "111", "111", "101"],
    "M": ["101", "111", "111", "101", "101"],
}


def save(img, rel):
    path = os.path.join(TEX, rel)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path)
    print("wrote", rel)


def body():
    img = Image.new("RGBA", (16, 16), (138, 144, 150, 255))
    d = ImageDraw.Draw(img)
    d.rectangle([0, 0, 15, 15], outline=(92, 98, 104, 255))
    d.rectangle([1, 1, 14, 14], outline=(160, 166, 172, 255))
    for x, y in ((2, 2), (13, 2), (2, 13), (13, 13)):
        img.putpixel((x, y), (60, 64, 68, 255))
    return img


def glyph(img, ch, x, y, colour):
    for row, bits in enumerate(GLYPHS[ch]):
        for col, bit in enumerate(bits):
            if bit == "1":
                img.putpixel((x + col, y + row), colour)


def front():
    """The 12 x 8 face drawn into a 16 x 16 sheet at u 2..14, v 4..12 (the model maps that rectangle)."""
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    d.rectangle([2, 4, 13, 11], fill=(26, 32, 38, 255), outline=(112, 118, 124, 255))
    white = (226, 232, 238, 255)
    x = 3
    for ch in "RWM":
        glyph(img, ch, x, 5, white)
        x += 4
    # the four sequence groups, A1 A2 B1 B2, as a row of small squares along the bottom
    for i, colour in enumerate(((90, 200, 120, 255), (90, 200, 120, 255), (200, 170, 70, 255), (200, 170, 70, 255))):
        d.rectangle([3 + i * 2, 10, 4 + i * 2, 10], fill=colour)
    return img


def lamp(core):
    img = Image.new("RGBA", (16, 16), (50, 54, 58, 255))
    d = ImageDraw.Draw(img)
    d.rectangle([3, 3, 12, 12], fill=core)
    d.rectangle([5, 5, 7, 7], fill=tuple(min(255, c + 70) for c in core[:3]) + (255,))
    return img


def model(lamp_name):
    return {
        "textures": {
            "particle": "bwr:block/rod_worth_minimizer_body",
            "body": "bwr:block/rod_worth_minimizer_body",
            "front": "bwr:block/rod_worth_minimizer_front",
            "lamp": "bwr:block/rod_worth_minimizer_lamp_" + lamp_name,
        },
        "elements": [
            {
                "from": [2, 4, 11], "to": [14, 12, 16],
                "faces": {
                    "north": {"texture": "#front", "uv": [2, 4, 14, 12]},
                    "south": {"texture": "#body"}, "east": {"texture": "#body"}, "west": {"texture": "#body"},
                    "up": {"texture": "#body"}, "down": {"texture": "#body"},
                },
            },
            {
                "from": [10.5, 5, 10], "to": [13, 7.5, 11],
                "faces": {f: {"texture": "#lamp"} for f in ("north", "south", "east", "west", "up", "down")},
            },
        ],
    }


def write_json(rel, data):
    path = os.path.join(ASSETS, rel)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, indent=2)
        f.write("\n")
    print("wrote", rel)


if __name__ == "__main__":
    save(body(), "block/rod_worth_minimizer_body.png")
    save(front(), "block/rod_worth_minimizer_front.png")
    lamps = {"off": (46, 50, 54, 255), "on": (70, 220, 100, 255), "block": (240, 50, 40, 255), "bypass": (250, 190, 40, 255)}
    for name, colour in lamps.items():
        save(lamp(colour), "block/rod_worth_minimizer_lamp_%s.png" % name)
    names = ["", "_on", "_block", "_bypass"]
    for i, lamp_name in enumerate(lamps):
        write_json("models/block/rod_worth_minimizer%s.json" % names[i], model(lamp_name))
    # lamp state 0 off, 1 on, 2 block, 3 bypass
    turns = {"north": {}, "south": {"y": 180}, "east": {"y": 90}, "west": {"y": 270}, "up": {"x": 270}, "down": {"x": 90}}
    variants = {}
    for facing, turn in turns.items():
        for lamp_state in range(4):
            entry = {"model": "bwr:block/rod_worth_minimizer" + names[lamp_state]}
            entry.update(turn)
            variants["facing=%s,lamp=%d" % (facing, lamp_state)] = entry
    write_json("blockstates/rod_worth_minimizer.json", {"variants": variants})
    write_json("models/item/rod_worth_minimizer.json", {"parent": "bwr:block/rod_worth_minimizer_on"})
