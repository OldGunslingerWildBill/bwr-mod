"""Phase 2 of the GUI makeover: crops the changed screens out of a GuiScreenCheck run and builds the review sheets.

usage: python phase2.py <gui-check dir> <docs/gui-makeover dir> [<repository dir>]

Like after.py, it reads gui-check/panels.txt for where each panel is in its 1920 x 1080 picture. Unlike after.py it
leaves the pictures of the screens phase 2 did not touch alone: only the states listed in CHANGED are cropped again
into after/ (same file names; new states get new files).

Sheets, in after/sheets/, named by the item of PROPOSAL.md section 5 they show:
  * 28-, 30-, 32- and 17-...png: whole panels, phase 1 on the left (the picture phase 1 committed, read with
    "git show PHASE1:..."), phase 2 on the right;
  * 12-, 13-, 14-, 20-, 21-, 24-...png: the new instrument alone, cut out of the GUI-scale-4 pictures and enlarged;
  * 00-phase2-smallest-window.png: the flagship screens and a turbine screen laid out for 320 x 240, the smallest GUI size;
  * turbine-hp, turbine-lp, turbine-generator.png: the phase 1 sheets (before the makeover / now), rebuilt.
"""
import io
import os
import re
import subprocess
import sys

from PIL import Image, ImageDraw

PHASE1 = '07369c76'
MARGIN = 6
BG = (16, 16, 16)
INK = (220, 220, 210)

# every state whose picture changed in phase 2, or is new
CHANGED = [
    'reactor-flux', 'reactor-rods', 'reactor-info', 'reactor-info-breaks', 'reactor-info-flood-checklist', 'reactor-unformed',
    'reactor-flux-alarms', 'reactor-map-focus', 'reactor-info-scrolled', 'reactor-info-steam', 'reactor-refuelling', 'reactor-half-scram', 'reactor-short-period',
    'power-hp', 'power-lp', 'power-generator', 'power-hp-overspeed', 'power-lp-running-up', 'power-generator-turning-gear',
    'pump-rhr', 'pump-rhr-computer', 'pump-hpcs', 'pump-slc', 'pump-recirc', 'pump-feed', 'pump-absent', 'pump-hover-and-focus',
    'pump-invalid-entry', 'pump-stopped', 'pump-rwcu', 'pump-rhr-pool-cooling',
    'fabricator', 'fabricator-hot', 'fabricator-feed', 'fabricator-absent', 'fabricator-mox', 'fabricator-thorium',
    'fabricator-no-energy', 'fabricator-full-energy',
    'terry', 'terry-computer', 'recirc-legacy', 'recirc-legacy-computer', 'pool-spray',
]

# whole-panel sheets: phase 1 beside phase 2
PANEL_SHEETS = [
    ('28-reactor-panel', ['reactor-flux', 'reactor-half-scram', 'reactor-short-period', 'reactor-flux-alarms', 'reactor-rods', 'reactor-info', 'reactor-refuelling']),
    ('13-turbine-displays', ['power-hp', 'power-lp', 'power-generator', 'power-hp-overspeed', 'power-generator-turning-gear']),
    ('30-pump-panel', ['pump-rhr', 'pump-rhr-computer', 'pump-stopped', 'pump-absent', 'pump-hover-and-focus', 'pump-rhr-pool-cooling']),
    ('30-pump-panel-other-kinds', ['pump-hpcs', 'pump-slc', 'pump-recirc', 'pump-feed', 'pump-rwcu']),
    ('32-fuel-fabricator', ['fabricator', 'fabricator-hot', 'fabricator-mox', 'fabricator-thorium', 'fabricator-no-energy',
                            'fabricator-full-energy', 'fabricator-absent']),
    ('17-selector-switches-other-screens', ['terry', 'terry-computer', 'recirc-legacy', 'recirc-legacy-computer', 'pool-spray']),
]

# the instruments alone: (sheet, title, [(state, caption, (left, top, width, height) in GUI pixels inside the panel)])
DETAIL_SCALE = 4
DETAIL_ZOOM = 2
DETAILS = [
    ('12-edgewise-meter', 'Item 12: edgewise meter (zone bands, red pointer, blue demand bug)', [
        ('pump-rhr', 'pump speed: pointer at the actual 61.2 %, bug at the 65 % target', (12, 82, 184, 22)),
        ('pump-stopped', 'pump stopped: pointer at 0, bug at the 65 % target', (12, 82, 184, 22)),
        ('pump-absent', 'no reading: the card without pointer or bug', (12, 92, 184, 22)),
        ('reactor-flux', 'reactor water level, slim form: green band L3 to L8, red band below the top of the fuel', (176, 71, 136, 26)),
        ('reactor-flux-alarms', 'the same at -12.4 in', (176, 71, 136, 26)),
        ('reactor-refuelling', 'flooded for refuelling, +58 in', (176, 71, 136, 26)),
    ]),
    ('13-seven-segment-display', 'Item 13: seven-segment headline displays', [
        ('reactor-flux', 'reactor power and pressure', (176, 40, 136, 34)),
        ('reactor-flux-alarms', 'the same in caution: amber digits and a lamp', (176, 40, 136, 34)),
        ('pump-rhr', 'pump: state window, actual and target speed', (12, 49, 184, 35)),
        ('pump-stopped', 'stopped', (12, 49, 184, 35)),
        ('pump-absent', 'no reading', (12, 61, 184, 35)),
    ]),
    ('14-annunciator-windows', 'Item 14: annunciator windows (dark until lit)', [
        ('reactor-flux', 'all dark: nothing needs attention', (4, 24, 308, 20)),
        ('reactor-flux-alarms', 'the alarm state of the check', (4, 24, 308, 20)),
        ('reactor-half-scram', 'half scram (one manual channel tripped): SCRAM amber', (4, 24, 308, 20)),
        ('reactor-short-period', 'flux rising on a 22 s period: PERIOD amber', (4, 24, 308, 20)),
        ('reactor-refuelling', 'shut down for refuelling: only SCRAM', (4, 24, 308, 20)),
    ]),
    ('17-selector-switch', 'Item 17: selector switches (every position shown, the current one raised)', [
        ('pump-rhr', 'RHR pump: run, control, suction, mode', (204, 84, 184, 124)),
        ('pump-rhr-computer', 'a computer holds the pump: locked switches are flat, Control stays live', (204, 84, 184, 124)),
        ('pump-rhr-pool-cooling', 'keyboard focus on Mode, the pointer over SHUTDOWN (with its tooltip)', (204, 84, 184, 136)),
    ]),
    ('20-progress-arrow', 'Item 20: progress arrow between the feed slots and the assembly slot', [
        ('fabricator-no-energy', 'nothing done', (12, 84, 160, 40)),
        ('fabricator', '49 %', (12, 84, 160, 40)),
        ('fabricator-full-energy', '96 %', (12, 84, 160, 40)),
    ]),
    ('21-tank-column', 'Item 21: tank / energy column', [
        ('fabricator-no-energy', 'empty: caution lamp', (368, 24, 44, 196)),
        ('fabricator', '740,000 of 1,000,000 FE', (368, 24, 44, 196)),
        ('fabricator-full-energy', 'full', (368, 24, 44, 196)),
    ]),
    ('24-mimic-line', 'Item 24: mimic line (source, pipe, pump, pipe, destination)', [
        ('pump-rhr', 'RHR pump running, pool to the heat exchanger', (12, 102, 184, 30)),
        ('pump-stopped', 'stopped: grey pipes, the pump symbol an outline', (12, 102, 184, 30)),
        ('pump-recirc', 'recirculation pump', (12, 102, 184, 30)),
        ('pump-slc', 'SLC pump', (12, 102, 184, 30)),
        ('pump-absent', 'no reading', (12, 112, 184, 30)),
    ]),
]

FLOOR = ['reactor-flux', 'pump-rhr', 'fabricator', 'power-hp']

# the turbine sheets of phase 1 (the screens before the makeover beside the screens now), rebuilt from after/
TURBINE_SHEETS = [
    ('turbine-hp', ['power-hp', 'power-hp-aux', 'power-hp-overspeed', 'power-hp-connections']),
    ('turbine-lp', ['power-lp', 'power-lp-blades', 'power-lp-blades-motoring', 'power-lp-running-up']),
    ('turbine-generator', ['power-generator', 'power-generator-aux', 'power-generator-aux-alarms', 'power-generator-legacy-aux-tab',
                           'power-generator-turning-gear', 'power-generator-turning-gear-aux']),
]


def panels(check, scale):
    """name -> (picture path, left, top, width, height) for one GUI scale."""
    out = {}
    for line in open(os.path.join(check, 'panels.txt'), encoding='utf-8'):
        parts = line.split()
        if len(parts) != 5 or not parts[0].startswith('scale%d/' % scale):
            continue
        out[bare(os.path.basename(parts[0]))] = (os.path.join(check, parts[0]),) + tuple(int(v) for v in parts[1:])
    return out


def bare(name):
    return re.sub(r'^\d+-', '', name)[:-4]


def phase1(repo, names):
    """The pictures phase 1 committed, by bare name."""
    listing = subprocess.run(['git', '-C', repo, 'ls-tree', '--name-only', PHASE1, 'docs/gui-makeover/after/'], capture_output=True, text=True, check=True).stdout
    out = {}
    for path in listing.split('\n'):
        if path.endswith('.png') and bare(os.path.basename(path)) in names:
            data = subprocess.run(['git', '-C', repo, 'show', PHASE1 + ':' + path], capture_output=True, check=True).stdout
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
        d.text((x, 5), 'PHASE 1  ' + title, fill=INK)
        sheet.paste(before, (x, head))
        x += before.width + gap
    d.text((x, 5), ('PHASE 2  ' if before else 'PHASE 2 (new state)  ') + title, fill=INK)
    sheet.paste(after, (x, head))
    return sheet


def original_pair(before, after, title):
    """As pair, for a sheet whose left side is the screen before the makeover."""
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


def stack(images, title=None):
    w = max(i.width for i in images)
    head = 26 if title else 0
    sheet = Image.new('RGB', (w, sum(i.height for i in images) + head), BG)
    if title:
        ImageDraw.Draw(sheet).text((12, 8), title, fill=INK)
    y = head
    for i in images:
        sheet.paste(i, (0, y))
        y += i.height
    return sheet


def main():
    check, docs = sys.argv[1], sys.argv[2]
    repo = sys.argv[3] if len(sys.argv) > 3 else os.path.join(docs, '..', '..')
    after_dir = os.path.join(docs, 'after')
    sheet_dir = os.path.join(after_dir, 'sheets')
    at3 = panels(check, 3)
    old = phase1(repo, set(CHANGED))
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

    # the turbine sheets: the screens before the makeover (current/) beside the pictures now in after/
    def by_bare(folder):
        return {bare(n): os.path.join(folder, n) for n in os.listdir(folder) if n.endswith('.png')}
    before, now = by_bare(os.path.join(docs, 'current')), by_bare(after_dir)
    for sheet, names in TURBINE_SHEETS:
        rows = []
        for n in names:
            if n in now:
                rows.append(original_pair(Image.open(before[n]).convert('RGB') if n in before else None, Image.open(now[n]).convert('RGB'), n))
        if rows:
            stack(rows).save(os.path.join(sheet_dir, sheet + '.png'), optimize=True)
            print('sheet', sheet, len(rows))

    at4 = panels(check, DETAIL_SCALE)
    for sheet, title, parts in DETAILS:
        rows = []
        side = sheet.startswith('21-')
        for name, caption, (left, top, width, height) in parts:
            if name not in at4:
                print('no scale-%d picture for' % DETAIL_SCALE, name)
                continue
            path, x, y, _, _ = at4[name]
            k = DETAIL_SCALE
            crop = Image.open(path).convert('RGB').crop((x + left * k, y + top * k, x + (left + width) * k, y + (top + height) * k))
            crop = crop.resize((crop.width * DETAIL_ZOOM, crop.height * DETAIL_ZOOM), Image.NEAREST)
            row = Image.new('RGB', (max(crop.width + 48, 200 if side else 0), crop.height + 40), BG)
            ImageDraw.Draw(row).text((24, 8), caption if side else caption + '   (' + name + ')', fill=INK)
            row.paste(crop, (24, 26))
            rows.append(row)
        if rows and side:
            # tall narrow crops go side by side
            wide = Image.new('RGB', (max(sum(r.width for r in rows), 560), max(r.height for r in rows) + 26), BG)
            ImageDraw.Draw(wide).text((12, 8), title, fill=INK)
            x = 0
            for r in rows:
                wide.paste(r, (x, 26))
                x += r.width
            wide.save(os.path.join(sheet_dir, sheet + '.png'), optimize=True)
            print('sheet', sheet, len(rows))
        elif rows:
            stack(rows, title).save(os.path.join(sheet_dir, sheet + '.png'), optimize=True)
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
        stack(floor, 'The flagship screens at the smallest GUI size: the narrow forms of the new elements').save(
            os.path.join(sheet_dir, '00-phase2-smallest-window.png'), optimize=True)
        print('sheet 00-phase2-smallest-window', len(floor))


if __name__ == '__main__':
    main()
