"""Export the Blender-authored full-size RWCU pump (art/models/rwcu_pump); --check verifies byte-for-byte.

Blender side:  blender --background --factory-startup --python art/models/rwcu_pump/build_models.py -- all
Writes the OBJ models (block/rwcu/pump_big/<variant>/body, plus the held-item copy compact), the sparse cell layout (data/bwr/offgas/rwcu_pump.json: the
cells with their collision box and the two flange cells), the blockstate, item model and loot table. The pump is a controller block (the old block id)
with `formed` and `cell`; `formed=false` is the old compact one-block pump (model block/rwcu/rwcu_pump/body, tools-export-rwcu.py), kept so old worlds
load, and rebuilt at full size in place by right-clicking it with the item. Standard library only (loads tools-export-modern.py for the OBJ writers)."""
import importlib.util
import json
import math
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location('modern', ROOT / 'tools-export-modern.py')
m = importlib.util.module_from_spec(spec)
spec.loader.exec_module(m)
m.SOURCE = ROOT / 'art/models/rwcu_pump'

HORIZONTAL = tuple(zip(('north', 'east', 'south', 'west'), (0, 90, 180, 270)))
BLOCK, LAYOUT, VARIANTS = 'rwcu_pump', 'rwcu_pump', ['rwcu_pump_off', 'rwcu_pump_on']


def layout(s):
    w, h, d = s['size']
    cells = {}
    for box in s['boxes']:
        low = [max(0, math.floor(box[a] + 1e-7)) for a in range(3)]
        high = [min(s['size'][a] - 1, math.ceil(box[a + 3] - 1e-7) - 1) for a in range(3)]
        for x in range(low[0], high[0] + 1):
            for y in range(low[1], high[1] + 1):
                for z in range(low[2], high[2] + 1):
                    pos = (x, y, z)
                    clip = [max(0, box[a] - pos[a]) for a in range(3)] + [min(1, box[a + 3] - pos[a]) for a in range(3)]
                    if any(clip[a + 3] - clip[a] < 1e-7 for a in range(3)):
                        continue
                    idx = x + w * (z + d * y)
                    if idx in cells:
                        old = cells[idx]['bounds']
                        clip = [min(old[a], clip[a]) for a in range(3)] + [max(old[a + 3], clip[a + 3]) for a in range(3)]
                    cells[idx] = {'index': idx, 'cell': [x, y, z], 'bounds': [round(v, 4) for v in clip]}
    face_bound = {'down': (1, 0), 'up': (1, 1), 'north': (2, 0), 'south': (2, 1), 'west': (0, 0), 'east': (0, 1)}
    for p in s['ports']:
        x, y, z = p['cell']
        idx = x + w * (z + d * y)
        assert idx in cells, ('port is not modelled', p)
        a, hi = face_bound[p['face']]
        b = cells[idx]['bounds']
        assert abs(b[a + (3 if hi else 0)] - hi) < 1e-3, ('the port cell does not reach its flange face', p, b)
    c = s['controller']
    assert c[0] + w * (c[2] + d * c[1]) in cells, 'controller cell is not occupied'
    order = [cells[i] for i in sorted(cells)]
    for ordinal, cell in enumerate(order):
        cell['ordinal'] = ordinal
    return {'size': s['size'], 'controller': c, 'ports': s['ports'], 'cells': order}



summary = []
for i, v in enumerate(VARIANTS):
    s = m.read(v + '.json')
    folder = m.RES / f'assets/bwr/models/block/rwcu/pump_big/{v}'
    mats = m.materials(s, folder)
    pts = [p for f in s['faces'] for p in f['vertices']]
    b = m.bounds(pts)
    assert all(b[a] >= -1e-6 and b[a + 3] <= s['size'][a] + 1e-6 for a in range(3)), (v, b, s['size'])
    m.put(folder / 'body.obj', m.obj(s['faces'], mats))
    m.put(folder / 'body.json', m.model(f'bwr:models/block/rwcu/pump_big/{v}/body.obj'))
    if i == 0:
        scale = .9 / max(b[a + 3] - b[a] for a in range(3))
        compact = [dict(f, vertices=[[(p[a] - (b[a] + b[a + 3]) / 2) * scale + .5 for a in range(3)] + p[3:] for p in f['vertices']]) for f in s['faces']]
        m.put(folder / 'compact.obj', m.obj(compact, mats))
        m.put(folder / 'compact.json', m.model(f'bwr:models/block/rwcu/pump_big/{v}/compact.obj'))
        lay = layout(s)
        m.put(m.RES / f'data/bwr/offgas/{LAYOUT}.json', lay)
        summary.append((BLOCK, len(lay['cells']), len(s['faces'])))
        # block state: the compact one-block unit keeps its old model; every formed state is drawn by the controller's renderer
        variants_json = {}
        for d_, y in HORIZONTAL:
            var = {'model': 'bwr:block/rwcu/rwcu_pump/body'}
            if y:
                var['y'] = y
            variants_json[f'formed=false,facing={d_}'] = var
        variants_json['formed=true'] = {'model': 'bwr:block/vacuum/empty'}
        m.put(m.RES / f'assets/bwr/blockstates/{BLOCK}.json', {'variants': variants_json})
        m.put(m.RES / f'assets/bwr/models/item/{BLOCK}.json',
              {'parent': f'bwr:block/rwcu/pump_big/{v}/compact', 'display': {'gui': {'rotation': [25, 225, 0], 'scale': [1.0, 1.0, 1.0]}}})
        ctrl = lay['controller']
        ordinal = next(c['ordinal'] for c in lay['cells'] if c['cell'] == ctrl)
        m.put(m.RES / f'data/bwr/loot_table/blocks/{BLOCK}.json', {
            'type': 'minecraft:block',
            'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': 'bwr:' + BLOCK}],
                       'conditions': [{'condition': 'minecraft:any_of', 'terms': [
                           {'condition': 'minecraft:block_state_property', 'block': 'bwr:' + BLOCK, 'properties': {'formed': 'false'}},
                           {'condition': 'minecraft:block_state_property', 'block': 'bwr:' + BLOCK, 'properties': {'cell': str(ordinal)}}]},
                           {'condition': 'minecraft:survives_explosion'}]}]})
for p, data in m.OUTPUTS.items():
    if '--check' in sys.argv:
        assert p.is_file() and p.read_bytes() == data, 'Stale RWCU pump asset ' + str(p)
    else:
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_bytes(data)
print(len(m.OUTPUTS), 'RWCU pump assets verified' if '--check' in sys.argv else 'RWCU pump assets exported', summary)
