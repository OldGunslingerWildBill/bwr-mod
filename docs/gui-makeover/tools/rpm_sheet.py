"""Builds the sheet of the turbine speed indicator from a GuiScreenCheck run: the round dial at four speeds, cropped
out of the GUI-scale-3 pictures of the shaft module screens, and the edgewise meter from the 320 x 240 picture.

usage: python rpm_sheet.py <gui-check dir> <out.png>
"""
import os
import sys

from PIL import Image, ImageDraw

BG = (16, 16, 16)
INK = (220, 220, 210)
# scenario, caption
DIALS = [
    ('power-generator-turning-gear', 'on the turning gear, 3 rpm'),
    ('power-lp-running-up', 'running up, 640 rpm'),
    ('power-hp', 'rated speed, 1,800 rpm'),
    ('power-hp-overspeed', 'overspeed, 1,712 rpm'),
]
# the speed card inside the panel, in GUI pixels: left, top, width, height
CARD = (8, 28, 112, 128)
SCALE = 3


def panels(check):
    out = {}
    for line in open(os.path.join(check, 'panels.txt'), encoding='utf-8'):
        parts = line.split()
        if len(parts) == 5 and parts[0].startswith('scale%d/' % SCALE):
            name = os.path.basename(parts[0])[:-4].split('-', 1)[1]
            out[name] = (os.path.join(check, parts[0]), [int(v) for v in parts[1:]])
    return out


def main():
    check, out = sys.argv[1], sys.argv[2]
    where = panels(check)
    crops = []
    for name, caption in DIALS:
        path, (x, y, w, h) = where[name]
        im = Image.open(path).convert('RGB')
        box = (x + CARD[0] * SCALE - 6, y + CARD[1] * SCALE - 6, x + (CARD[0] + CARD[2]) * SCALE + 6, y + (CARD[1] + CARD[3]) * SCALE + 6)
        crops.append((im.crop(box), caption))
    whole_path, (x, y, w, h) = where['power-hp']
    whole = Image.open(whole_path).convert('RGB').crop((x - 6, y - 6, x + w + 6, y + h + 6))
    floor_path = os.path.join(check, 'floor', '320x240-power-hp.png')
    floor = None
    if os.path.exists(floor_path):
        # the 320 x 240 layout is drawn at GUI scale 2 in the top left corner of the picture
        floor = Image.open(floor_path).convert('RGB').crop((0, 0, 640, 480))
    gap, head = 20, 22
    row1_w = sum(c.width for c, _ in crops) + gap * (len(crops) + 1)
    row1_h = max(c.height for c, _ in crops) + head
    row2_w = whole.width + (floor.width + gap if floor else 0) + 2 * gap
    row2_h = max(whole.height, floor.height if floor else 0) + head
    sheet = Image.new('RGB', (max(row1_w, row2_w), row1_h + row2_h + 3 * gap), BG)
    d = ImageDraw.Draw(sheet)
    cx = gap
    for crop, caption in crops:
        d.text((cx, gap - 14), caption, fill=INK)
        sheet.paste(crop, (cx, gap + head - 14))
        cx += crop.width + gap
    top = row1_h + 2 * gap
    d.text((gap, top - 14), 'the HP turbine screen, GUI scale 3 (1920 x 1080)', fill=INK)
    sheet.paste(whole, (gap, top + head - 14))
    if floor:
        d.text((whole.width + 2 * gap, top - 14), 'the same screen at 320 x 240: the edgewise meter (drawn at GUI scale 2)', fill=INK)
        sheet.paste(floor, (whole.width + 2 * gap, top + head - 14))
    sheet.save(out, optimize=True)
    print('wrote', out, sheet.size)


if __name__ == '__main__':
    main()
