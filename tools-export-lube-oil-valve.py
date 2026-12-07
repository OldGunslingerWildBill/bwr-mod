"""Export the Blender Lube Oil Valve meshes (a gear-operated valve: side handwheel, valve limit switch box with a drum under a clear dome); --check verifies without writes.

Blender side:  blender --background --factory-startup --python art/models/lube_oil_valve/build_models.py
This tool turns the three mesh snapshots into OBJ models that share one materials.mtl: block/lube_oil_valve/body (the block's
own model, every state), wheel and dome (the two moving parts LubeOilValveRenderer draws, authored at step 0; dome is the
indicator drum) and item (all three in one, wide open, for the item in the hand and the inventory). It also writes the
blockstate (facing; the position is drawn by the renderer), the item model, the two textures (dome.png, the drum's legends, and
glass.png, the clear dome, from art/models/lube_oil_valve, copied) and the loot table. The body and the item are cutout models:
the clear dome is a cutout texture, as vanilla glass is. Recipes, lang and Java are not here. Standard library only (it loads tools-export-modern.py for the
shared OBJ/MTL writers).
"""
import importlib.util
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location('modern', ROOT / 'tools-export-modern.py')
m = importlib.util.module_from_spec(spec)
spec.loader.exec_module(m)
m.SOURCE = ROOT / 'art/models/lube_oil_valve'

ID = 'lube_oil_valve'
FOLDER = m.RES / f'assets/bwr/models/block/{ID}'
PARTS = ('body', 'wheel', 'dome')

import math

snapshots = {part: m.read(f'{ID}_{part}.json') for part in PARTS}
# One material table for every part, so one materials.mtl serves all the OBJ files (the unused ones are simply not referenced).
assert all(s['materials'] == snapshots['body']['materials'] for s in snapshots.values()), 'the parts must share their material table'
motion = snapshots['body']['motion']
mats = m.materials(snapshots['body'], FOLDER)


def moved(part, vertices, step):
    """A moving part's vertices at a step: the pose LubeOilValveRenderer applies (a turn about its pivot, about X or about Y)."""
    spec = motion['parts'].get(part)
    if spec is None:
        return [list(v) for v in vertices]
    a = math.radians(step * spec['degrees'])
    c, s = math.cos(a), math.sin(a)
    px, py, pz = [v / 16 for v in spec['pivot']]
    out = []
    for x, y, z, u, v in vertices:
        x, y, z = x - px, y - py, z - pz
        if spec['axis'] == 'y':   # east goes to north
            x, z = x * c + z * s, -x * s + z * c
        else:                     # about X: up goes to south
            y, z = y * c - z * s, y * s + z * c
        out.append([px + x, py + y, pz + z, u, v])
    return out


def write(name, faces):
    m.put(FOLDER / f'{name}.obj', m.obj(faces, mats))
    model = m.model(f'bwr:models/block/{ID}/{name}.obj')
    model['textures'] = {'particle': 'bwr:block/pipes/flange_steel'}
    if name in ('body', 'item'):   # they hold the clear dome (glass.png is a cutout); the moving parts are drawn by the renderer, cutout already
        model['render_type'] = 'minecraft:cutout'
    m.put(FOLDER / f'{name}.json', model)


for part, s in snapshots.items():
    for step in range(motion['steps'] + 1):   # nothing leaves the block at any step
        b = m.bounds([p for f in s['faces'] for p in moved(part, f['vertices'], step)])
        assert all(b[a] >= -1e-6 and b[a + 3] <= 1.000001 for a in range(3)), (part, step, b)
    write(part, s['faces'])
# The item: the three parts in one mesh, wide open (as a valve placed new is).
whole = []
for part, s in snapshots.items():
    for f in s['faces']:
        g = dict(f)
        g['vertices'] = moved(part, f['vertices'], motion['steps'])
        g['normal'] = m.normal(g['vertices'])
        whole.append(g)
write('item', whole)

HORIZONTAL = tuple(zip(('north', 'east', 'south', 'west'), (0, 90, 180, 270)))
variants = {}
for d, y in HORIZONTAL:
    v = {'model': f'bwr:block/{ID}/body'}
    if y:
        v['y'] = y
    variants[f'facing={d}'] = v
m.put(m.RES / f'assets/bwr/blockstates/{ID}.json', {'variants': variants})
m.put(m.RES / f'assets/bwr/models/item/{ID}.json',
      {'parent': f'bwr:block/{ID}/item', 'display': {'gui': {'rotation': [25, 225, 0], 'scale': [.85, .85, .85]}}})
for texture in ('dome', 'glass'):
    m.put(m.RES / f'assets/bwr/textures/block/{ID}/{texture}.png', (m.SOURCE / f'{texture}.png').read_bytes())
m.put(m.RES / f'data/bwr/loot_table/blocks/{ID}.json',
      {'type': 'minecraft:block', 'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': 'bwr:' + ID}],
                                              'conditions': [{'condition': 'minecraft:survives_explosion'}]}]})

for p, content in m.OUTPUTS.items():
    if '--check' in sys.argv:
        assert p.exists() and p.read_bytes() == content, 'Stale lube oil valve asset: ' + str(p)
    else:
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_bytes(content)
print(len(m.OUTPUTS), 'lube oil valve assets verified' if '--check' in sys.argv else 'lube oil valve assets exported')
