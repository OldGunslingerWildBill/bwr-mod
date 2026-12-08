"""Counts the quads each item's inventory (GUI slot) model bakes to, offline, from the model files.

Run: python tools-count-inventory-quads.py [list-above]     (lists every item above 64 quads, or above the number given)
An item listed in assets/bwr/inventory_icons.json draws its flat icon (models/inventory/<id>.json) in GUI slots, so
that is what is counted for it; every other item is counted from models/item/<id>.json through its parents: one quad
per OBJ face (neoforge:obj), one per element face, and for a flat sprite (item/generated) the front, the back and one
edge strip per pixel row or column and side that has an exposed edge (vanilla's ItemModelGenerator). The limits are those of InventoryModelCheck, which enforces them on the real baked models at every model check launch:
a mesh 64 quads, a mesh that takes the stack's paint (panel finish: it has to stay a mesh to show it) 128, a flat sprite
300 (a 64 pixel texture gives up to 258). Exits 1 if an item is over its limit: give it an icon in
art/models/inventory/render_icons.py.
"""
import json, sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent
ASSETS = ROOT / 'mod/src/main/resources/assets/bwr'
FLAT_PARENTS = ('item/generated', 'item/handheld', 'minecraft:item/generated', 'minecraft:item/handheld', 'builtin/generated')
LIMITS = {'mesh': 64, 'painted mesh': 128, 'sprite': 300}
CUBES = {'cube_all': 6, 'cube': 6, 'cube_column': 6, 'cube_bottom_top': 6, 'orientable': 6, 'cube_top': 6,
         'orientable_with_bottom': 6, 'cube_column_horizontal': 6, 'slab': 6, 'cube_mirrored_all': 6, 'block': 0}


def sprite_quads(texture):
    """Front + back + one strip per pixel row/column and side with an exposed edge, as vanilla's ItemModelGenerator."""
    png = ASSETS / 'textures' / (texture.split(':', 1)[-1] + '.png')
    if not png.exists():
        return 2
    try:
        from PIL import Image
    except ImportError:
        return 2
    image = Image.open(png).convert('RGBA')
    w = image.width
    h = min(image.height, w)  # an animated strip: the first frame
    solid = [[image.getpixel((x, y))[3] > 0 for x in range(w)] for y in range(h)]
    def at(x, y): return 0 <= x < w and 0 <= y < h and solid[y][x]
    strips = 0
    for dx, dy in ((0, -1), (0, 1), (-1, 0), (1, 0)):
        for line in (range(h) if dy else range(w)):
            cells = [(i, line) if dy else (line, i) for i in (range(w) if dy else range(h))]
            strips += any(at(x, y) and not at(x + dx, y + dy) for x, y in cells)
    return 2 + strips


def count(model, textures=None):
    """-> (quads, kind): kind is 'sprite', 'painted mesh' (a material takes the item's tint) or 'mesh'."""
    textures = dict(model.get('textures', {}), **(textures or {}))
    if model.get('loader') == 'neoforge:obj':
        obj = ASSETS / model['model'].split(':', 1)[1]
        lines = obj.read_text().splitlines()
        lib = next((line.split()[1] for line in lines if line.startswith('mtllib ')), 'materials.mtl')
        tinted, active = set(), None
        for line in (obj.parent / lib).read_text().splitlines():
            words = line.split()
            if words and words[0] == 'newmtl': active = words[1]
            elif words and words[0] == 'neoforge_TintIndex': tinted.add(active)
        used = {line.split()[1] for line in lines if line.startswith('usemtl ')}
        return sum(1 for line in lines if line.startswith('f ')), 'painted mesh' if used & tinted else 'mesh'
    if 'elements' in model:
        return sum(len(e.get('faces', {})) for e in model['elements']), 'mesh'
    parent = model.get('parent', '')
    if parent in FLAT_PARENTS:
        return sum(sprite_quads(v) for k, v in textures.items() if k.startswith('layer')), 'sprite'
    if parent.startswith('bwr:'):
        return count(json.loads((ASSETS / 'models' / (parent[4:] + '.json')).read_text()), textures)
    name = parent.split('/')[-1]
    if name in CUBES:
        return CUBES[name], 'mesh'
    raise SystemExit('unknown parent ' + parent)


def main():
    listing = int(sys.argv[1]) if len(sys.argv) > 1 else LIMITS['mesh']
    icons = set(json.loads((ASSETS / 'inventory_icons.json').read_text()))
    rows = []
    for path in sorted((ASSETS / 'models/item').glob('*.json')):
        if path.stem in icons:
            flat = json.loads((ASSETS / 'models/inventory' / path.name).read_text())
            rows.append((sum(len(e['faces']) for e in flat['elements']), path.stem, 'sprite'))
        else:
            quads, kind = count(json.loads(path.read_text()))
            rows.append((quads, path.stem, kind))
    heavy = [r for r in rows if r[0] > LIMITS[r[2]]]
    for quads, item, kind in sorted((r for r in rows if r[0] > listing), reverse=True):
        print(f'{quads:7d}  {item}  ({kind}{", OVER " + str(LIMITS[kind]) if quads > LIMITS[kind] else ""})')
    print(f'{len(rows)} item models, {len(icons)} flat icons, {len(heavy)} over their limit '
          f'(mesh {LIMITS["mesh"]}, painted mesh {LIMITS["painted mesh"]}, sprite {LIMITS["sprite"]})')
    return 1 if heavy else 0


if __name__ == '__main__':
    sys.exit(main())
