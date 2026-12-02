"""Crops the machine panels out of a GuiScreenCheck run made after the makeover, and builds the before / after sheets.

usage: python after.py <gui-check dir> <docs/gui-makeover dir> [--contact <dir>]

GuiScreenCheck now writes gui-check/panels.txt (where each panel is in its 1920 x 1080 picture), so nothing is guessed
from colours. The GUI-scale-3 pictures are cropped to the panel plus a 6 px margin, like the crops in current/, and
saved under the same file names in after/. after/sheets/ gets one picture per chosen screen with today's crop on the
left and the new one on the right. --contact also writes contact sheets of all the crops, nine to a sheet, for
looking through the whole set.
"""
import os
import re
import sys

from PIL import Image, ImageDraw

MARGIN = 6
# before / after sheets: the reactor panel, the pump, the fuel fabricator and every turbine module screen
SHEETS = [
    ('reactor-panel', ['reactor-flux', 'reactor-rods', 'reactor-info', 'reactor-flux-alarms']),
    ('pump', ['pump-rhr', 'pump-rhr-computer', 'pump-recirc', 'pump-absent']),
    ('fuel-fabricator', ['fabricator', 'fabricator-hot', 'fabricator-mox', 'fabricator-absent']),
    ('turbine-hp', ['power-hp', 'power-hp-aux', 'power-hp-overspeed', 'power-hp-connections']),
    ('turbine-lp', ['power-lp', 'power-lp-blades', 'power-lp-blades-motoring', 'power-lp-running-up']),
    ('turbine-generator', ['power-generator', 'power-generator-aux', 'power-generator-aux-alarms', 'power-generator-legacy-aux-tab',
                           'power-generator-turning-gear', 'power-generator-turning-gear-aux']),
]
BG = (16, 16, 16)
INK = (220, 220, 210)


def crops(check, scale=3):
    out = {}
    for line in open(os.path.join(check, 'panels.txt'), encoding='utf-8'):
        parts = line.split()
        if len(parts) != 5 or not parts[0].startswith('scale%d/' % scale):
            continue
        x, y, w, h = (int(v) for v in parts[1:])
        im = Image.open(os.path.join(check, parts[0])).convert('RGB')
        box = (max(0, x - MARGIN), max(0, y - MARGIN), min(im.width, x + w + MARGIN), min(im.height, y + h + MARGIN))
        out[os.path.basename(parts[0])] = im.crop(box)
    return out


def bare(name):
    return re.sub(r'^\d+-', '', name)[:-4]


def pair(before, after, title):
    """Before on the left, after on the right, both at their own size (the same GUI scale), with a caption each."""
    gap, head = 24, 22
    w = (before.width if before else 0) + after.width + gap * 3
    h = max(before.height if before else 0, after.height) + head + gap
    sheet = Image.new('RGB', (w, h), BG)
    d = ImageDraw.Draw(sheet)
    x = gap
    if before:
        d.text((x, 5), 'BEFORE  ' + title, fill=INK)
        sheet.paste(before, (x, head))
        x += before.width + gap
    d.text((x, 5), 'AFTER  ' + title, fill=INK)
    sheet.paste(after, (x, head))
    return sheet


def stack(images):
    w = max(i.width for i in images)
    h = sum(i.height for i in images)
    sheet = Image.new('RGB', (w, h), BG)
    y = 0
    for i in images:
        sheet.paste(i, (0, y))
        y += i.height
    return sheet


def main():
    check, docs = sys.argv[1], sys.argv[2]
    contact = sys.argv[sys.argv.index('--contact') + 1] if '--contact' in sys.argv else None
    after_dir = os.path.join(docs, 'after')
    sheet_dir = os.path.join(after_dir, 'sheets')
    current_dir = os.path.join(docs, 'current')
    os.makedirs(sheet_dir, exist_ok=True)
    for old in os.listdir(after_dir):
        if old.endswith('.png'):
            os.remove(os.path.join(after_dir, old))
    after = crops(check)
    before = {bare(n): os.path.join(current_dir, n) for n in os.listdir(current_dir) if n.endswith('.png')}
    by_name = {}
    for name, im in sorted(after.items(), key=lambda kv: int(kv[0].split('-')[0])):
        im.save(os.path.join(after_dir, name), optimize=True)
        by_name[bare(name)] = im
    print(len(after), 'crops in', after_dir)
    for sheet, names in SHEETS:
        rows = []
        for n in names:
            if n not in by_name:
                print('no after picture for', n)
                continue
            rows.append(pair(Image.open(before[n]).convert('RGB') if n in before else None, by_name[n], n))
        if rows:
            stack(rows).save(os.path.join(sheet_dir, sheet + '.png'), optimize=True)
            print('sheet', sheet, len(rows))
    if contact:
        os.makedirs(contact, exist_ok=True)
        items = list(by_name.items())
        cw, ch = 640, 400
        for s in range(0, len(items), 9):
            sheet = Image.new('RGB', (cw * 3, ch * 3), (30, 30, 30))
            d = ImageDraw.Draw(sheet)
            for i, (name, crop) in enumerate(items[s:s + 9]):
                c = crop.copy()
                c.thumbnail((cw - 8, ch - 20), Image.LANCZOS)
                sheet.paste(c, ((i % 3) * cw + 4, (i // 3) * ch + 16))
                d.text(((i % 3) * cw + 4, (i // 3) * ch + 2), name, fill=INK)
            sheet.save(os.path.join(contact, 'contact-%02d.png' % (s // 9)))


if __name__ == '__main__':
    main()
