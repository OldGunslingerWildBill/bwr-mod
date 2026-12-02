"""Phase 3 of the GUI makeover: crops the changed screens out of a GuiScreenCheck run and builds the review sheets.

usage: python phase3.py <gui-check dir> <docs/gui-makeover dir> [<repository dir>]

Works like phase2.py (whose helpers it uses): only the states listed in CHANGED are cropped again into after/ (same file
names; new states get new files). The sheets go to after/sheets/, named by the item of PROPOSAL.md section 5 they show,
with the picture phase 2 committed (read with "git show PHASE2:...") on the left and the picture now on the right.
"""
import io
import os
import subprocess
import sys

from PIL import Image, ImageDraw

import phase2
from phase2 import BG, INK, MARGIN, bare, panels, stack

PHASE2 = '3b959014'

# every state whose picture changed in phase 3, or is new
CHANGED = [
    'reactor-flux', 'reactor-rods', 'reactor-info', 'reactor-info-breaks', 'reactor-info-flood-checklist', 'reactor-unformed',
    'reactor-flux-alarms', 'reactor-map-focus', 'reactor-info-scrolled', 'reactor-info-steam', 'reactor-refuelling', 'reactor-half-scram', 'reactor-short-period',
    'reactor-alarms-unacknowledged', 'reactor-alarms-unacknowledged-dark',
    'power-generator-aux', 'power-generator-aux-alarms', 'power-hp-aux', 'power-generator-turning-gear-aux', 'power-generator-legacy-aux-tab',
    'power-generator-aux-alarms-unacknowledged', 'power-generator-aux-alarms-unacknowledged-dark',
    'valve-control', 'valve-stop',
    'terry', 'terry-computer', 'terry-ports', 'terry-waiting',
    'reprocessor', 'reprocessor-fresh', 'reprocessor-hot', 'reprocessor-absent',
    'isotope-separator', 'isotope-separator-absent',
]

# whole-panel sheets: phase 2 beside phase 3
PANEL_SHEETS = [
    ('14-alarm-windows-acknowledge', ['reactor-alarms-unacknowledged', 'reactor-alarms-unacknowledged-dark', 'reactor-flux-alarms', 'reactor-flux',
                                      'power-generator-aux-alarms-unacknowledged', 'power-generator-aux-alarms-unacknowledged-dark',
                                      'power-generator-aux-alarms', 'power-generator-aux']),
    ('31-terry-turbine', ['terry', 'terry-computer', 'terry-waiting', 'terry-ports']),
    ('33-reprocessing-plant', ['reprocessor', 'reprocessor-fresh', 'reprocessor-hot', 'reprocessor-absent']),
    ('33-isotope-separator', ['isotope-separator', 'isotope-separator-absent']),
    ('37-turbine-valve', ['valve-control', 'valve-stop']),
]

# captions for the states of the acknowledge sheet
NOTES = {
    'reactor-alarms-unacknowledged': 'new alarms, the lit half of the flash: Ack is live',
    'reactor-alarms-unacknowledged-dark': 'the same, the dark half: legends in the alarm colour',
    'reactor-flux-alarms': 'acknowledged: steady, Ack is flat',
    'reactor-flux': 'nothing in: dark',
    'power-generator-aux-alarms-unacknowledged': 'new alarms, the lit half (the turning gear window is a state and never flashes)',
    'power-generator-aux-alarms-unacknowledged-dark': 'the same, the dark half',
    'power-generator-aux-alarms': 'acknowledged: steady',
    'power-generator-aux': 'nothing in: dark',
}

FLOOR = ['reactor-flux', 'terry', 'reprocessor', 'power-generator-aux-alarms']


def committed(repo, names):
    """The pictures phase 2 committed, by bare name."""
    listing = subprocess.run(['git', '-C', repo, 'ls-tree', '--name-only', PHASE2, 'docs/gui-makeover/after/'], capture_output=True, text=True, check=True).stdout
    out = {}
    for path in listing.split('\n'):
        if path.endswith('.png') and bare(os.path.basename(path)) in names:
            data = subprocess.run(['git', '-C', repo, 'show', PHASE2 + ':' + path], capture_output=True, check=True).stdout
            out[bare(os.path.basename(path))] = Image.open(io.BytesIO(data)).convert('RGB')
    return out


def pair(before, after, title):
    gap, head = 24, 22
    w = (before.width if before else 0) + after.width + gap * 3
    h = max(before.height if before else 0, after.height) + head + gap
    sheet = Image.new('RGB', (w, h), BG)
    d = ImageDraw.Draw(sheet)
    x = gap
    if before:
        d.text((x, 5), 'PHASE 2  ' + title, fill=INK)
        sheet.paste(before, (x, head))
        x += before.width + gap
    note = NOTES.get(title)
    d.text((x, 5), ('PHASE 3  ' if before else 'PHASE 3 (new state)  ') + title + (': ' + note if note else ''), fill=INK)
    sheet.paste(after, (x, head))
    return sheet


def main():
    check, docs = sys.argv[1], sys.argv[2]
    repo = sys.argv[3] if len(sys.argv) > 3 else os.path.join(docs, '..', '..')
    after_dir = os.path.join(docs, 'after')
    sheet_dir = os.path.join(after_dir, 'sheets')
    at3 = panels(check, 3)
    old = committed(repo, set(CHANGED))
    new = {}
    for name in CHANGED:
        if name not in at3:
            print('no picture for', name)
            continue
        path, x, y, w, h = at3[name]
        im = Image.open(path).convert('RGB')
        crop = im.crop((max(0, x - MARGIN), max(0, y - MARGIN), min(im.width, x + w + MARGIN), min(im.height, y + h + MARGIN)))
        crop.save(os.path.join(after_dir, os.path.basename(path)), optimize=True)
        new[name] = crop
    print(len(new), 'crops written to', after_dir)

    for sheet, names in PANEL_SHEETS:
        rows = [pair(old.get(n), new[n], n) for n in names if n in new]
        if rows:
            stack(rows).save(os.path.join(sheet_dir, sheet + '.png'), optimize=True)
            print('sheet', sheet, len(rows))

    floor = []
    for name in FLOOR:
        path = os.path.join(check, 'floor', '320x240-%s.png' % name)
        if os.path.exists(path):
            # the check draws the 320 x 240 layout at GUI scale 2 in the top left corner of its picture
            im = Image.open(path).convert('RGB').crop((0, 0, 640, 480))
            row = Image.new('RGB', (im.width + 48, im.height + 40), BG)
            ImageDraw.Draw(row).text((24, 8), name + ', laid out for a 320 x 240 window', fill=INK)
            row.paste(im, (24, 26))
            floor.append(row)
    if floor:
        stack(floor, 'Phase 3 at the smallest GUI size').save(os.path.join(sheet_dir, '00-phase3-smallest-window.png'), optimize=True)
        print('sheet 00-phase3-smallest-window', len(floor))


if __name__ == '__main__':
    main()
