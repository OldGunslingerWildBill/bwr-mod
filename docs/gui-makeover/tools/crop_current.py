"""Crops the machine panel out of the GuiScreenCheck shots (1920 x 1080 pictures with the world behind the screen).

usage: python crop_current.py <gui-check/scaleN dir> <out dir> [--sheets <sheet dir>]

The panel is found by its frame colour (BwrStyle.BORDER_STRONG): the outermost long horizontal and vertical runs of it.
With --sheets it also writes contact sheets (3 x 3 crops each) for looking through the whole set quickly.
"""
import os
import sys

import numpy as np
from PIL import Image

BORDER = np.array([0x66, 0x76, 0x8A])


def panel_box(im):
    a = np.asarray(im.convert("RGB")).astype(int)
    mask = (np.abs(a - BORDER).sum(axis=2) < 40)
    cols = mask.sum(axis=0)
    rows = mask.sum(axis=1)
    xs = np.where(cols > 120)[0]
    ys = np.where(rows > 120)[0]
    if len(xs) < 2 or len(ys) < 2:
        return None
    return int(xs[0]), int(ys[0]), int(xs[-1]) + 1, int(ys[-1]) + 1


def main():
    src, out = sys.argv[1], sys.argv[2]
    sheets = sys.argv[sys.argv.index("--sheets") + 1] if "--sheets" in sys.argv else None
    os.makedirs(out, exist_ok=True)
    crops = []
    for name in sorted(os.listdir(src), key=lambda n: int(n.split("-")[0])):
        im = Image.open(os.path.join(src, name)).convert("RGB")
        box = panel_box(im)
        if box is None or box[2] - box[0] < 200:
            box = (360, 140, 1560, 940)
        else:
            box = (max(0, box[0] - 6), max(0, box[1] - 6), min(im.width, box[2] + 6), min(im.height, box[3] + 6))
        crop = im.crop(box)
        crop.save(os.path.join(out, name), optimize=True)
        crops.append((name, crop))
        print(name, box[2] - box[0] - 12, "x", box[3] - box[1] - 12)
    if sheets:
        os.makedirs(sheets, exist_ok=True)
        per = 9
        for s in range(0, len(crops), per):
            cw, ch = 860, 560
            sheet = Image.new("RGB", (cw * 3, ch * 3), (30, 30, 30))
            for i, (name, crop) in enumerate(crops[s:s + per]):
                c = crop.copy()
                c.thumbnail((cw - 8, ch - 8), Image.LANCZOS)
                sheet.paste(c, ((i % 3) * cw + 4, (i // 3) * ch + 4))
            sheet.save(os.path.join(sheets, "sheet-%02d.png" % (s // per)))


if __name__ == "__main__":
    main()
