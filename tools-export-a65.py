"""Export the Blender-authored a65 models: feedwater heaters, moisture separator reheater and the radwaste equipment; --check verifies byte-for-byte.

Blender side:  blender --background --factory-startup --python art/models/a65_build.py -- all
For every block it writes the OBJ models (block/<group>/<variant>/body, and the one-block copy `compact` that the item shows), the sparse cell layout
in the vacuum machines' format (data/bwr/offgas/<block id>.json: the occupied cells with their collision box, and the ports with face and pipe type),
the blockstate, the item model, the loot table and a placeholder crafting recipe pair (vanilla and Mekanism tier). The big ones are BigMachineBlock machines: a controller block with `formed` and `cell`
(`formed=false` is the one-block compact form the framework keeps; nothing places it). The waste drum is a plain one-block model.
docs/A65-MODELS-SPEC.md lists the sizes, sources and ports. Standard library only (loads tools-export-modern.py for the OBJ/MTL writers)."""
import importlib.util
import json
import math
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location('modern', ROOT / 'tools-export-modern.py')
m = importlib.util.module_from_spec(spec)
spec.loader.exec_module(m)

# block id -> (group, [model variants]); the first variant gives the layout, the item and the compact model
MACHINES = {
    'lp_feedwater_heater': ('fwheat', ['lp_feedwater_heater']),
    'hp_feedwater_heater': ('fwheat', ['hp_feedwater_heater']),
    'moisture_separator_reheater': ('fwheat', ['moisture_separator_reheater']),
    'radwaste_collector_tank': ('radwaste', ['radwaste_collector_tank']),
    'radwaste_filter_demineralizer': ('radwaste', ['radwaste_filter_demineralizer']),
    'radwaste_sample_tank': ('radwaste', ['radwaste_sample_tank']),
    'spent_resin_tank': ('radwaste', ['spent_resin_tank']),
    'hic_dewatering_station': ('radwaste', ['hic_dewatering_station_empty', 'hic_dewatering_station_loaded']),
    'waste_drum_compactor': ('radwaste', ['waste_drum_compactor_empty', 'waste_drum_compactor_loaded']),
    'high_integrity_container': ('radwaste', ['high_integrity_container']),
    'waste_drum': ('radwaste', ['waste_drum']),
}
HORIZONTAL = tuple(zip(('north', 'east', 'south', 'west'), (0, 90, 180, 270)))
FACE_BOUND = {'down': (1, 0), 'up': (1, 1), 'north': (2, 0), 'south': (2, 1), 'west': (0, 0), 'east': (0, 1)}
FACE_AXES = {'down': (0, 2), 'up': (0, 2), 'north': (0, 1), 'south': (0, 1), 'west': (2, 1), 'east': (2, 1)}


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
    for p in s['ports']:
        x, y, z = p['cell']
        idx = x + w * (z + d * y)
        assert idx in cells, ('port is not modelled', p)
        a, hi = FACE_BOUND[p['face']]
        b = cells[idx]['bounds']
        assert abs(b[a + (3 if hi else 0)] - hi) < 1e-3, ('the port cell does not reach its flange face', p, b)
        # a pipe port must be the outside of the machine: the neighbouring cell on that face is not part of it
        n = list(p['cell'])
        n[a] += 1 if hi else -1
        inside = all(0 <= n[k] < s['size'][k] for k in range(3))
        assert not (inside and n[0] + w * (n[2] + d * n[1]) in cells), ('a port faces another cell of the machine', p)
        if p['pipe'] != 'item':
            u, v = FACE_AXES[p['face']]
            assert b[u] <= .5 - .2 and b[u + 3] >= .5 + .2 and b[v] <= .5 - .2 and b[v + 3] >= .5 + .2, ('the port cell does not cover the flange', p, b)
    assert len({p['role'] for p in s['ports']}) == len(s['ports']), 'port roles must be unique'
    c = s['controller']
    assert c[0] + w * (c[2] + d * c[1]) in cells, 'controller cell is not occupied'
    order = [cells[i] for i in sorted(cells)]
    for ordinal, cell in enumerate(order):
        cell['ordinal'] = ordinal
    return {'size': s['size'], 'controller': c, 'ports': s['ports'], 'cells': order}


def flanges_on_face_centres(s):
    """Every pipe flange of the model is a ring of the 'flange' material whose axis passes through a cell face centre: check each port has mesh there."""
    for p in s['ports']:
        if p['pipe'] == 'item':
            continue
        a, hi = FACE_BOUND[p['face']]
        centre = [c + .5 for c in p['cell']]
        centre[a] = p['cell'][a] + hi
        rmax = {'water': .31, 'steam': .40, 'air': .37}[p['pipe']]
        found = 0
        for f in s['faces']:
            for v in f['vertices']:
                if abs(v[a] - centre[a]) < 1e-4:
                    r = math.sqrt(sum((v[k] - centre[k]) ** 2 for k in range(3) if k != a))
                    if r <= rmax + .001:
                        assert r >= .2, ('the flange bore is blocked on the port face', p, v[:3])
                        found += 1
        assert found >= 24, ('no flange on the port face centre', p)


DISPLAY_DRUM = {
    'gui': {'rotation': [25, 225, 0], 'translation': [0, -.5, 0], 'scale': [.72, .72, .72]},
    'ground': {'translation': [0, 3, 0], 'scale': [.3, .3, .3]},
    'fixed': {'rotation': [0, 180, 0], 'scale': [.6, .6, .6]},
    'thirdperson_righthand': {'rotation': [75, 45, 0], 'translation': [0, 2.5, 0], 'scale': [.375, .375, .375]},
    'thirdperson_lefthand': {'rotation': [75, 45, 0], 'translation': [0, 2.5, 0], 'scale': [.375, .375, .375]},
    'firstperson_righthand': {'rotation': [0, 45, 0], 'scale': [.4, .4, .4]},
    'firstperson_lefthand': {'rotation': [0, 225, 0], 'scale': [.4, .4, .4]},
}

summary = []
for block, (group, variants) in MACHINES.items():
    m.SOURCE = ROOT / 'art/models' / group
    for i, v in enumerate(variants):
        s = m.read(v + '.json')
        folder = m.RES / f'assets/bwr/models/block/{group}/{v}'
        mats = m.materials(s, folder)
        pts = [p for f in s['faces'] for p in f['vertices']]
        b = m.bounds(pts)
        assert all(b[a] >= -1e-6 and b[a + 3] <= s['size'][a] + 1e-6 for a in range(3)), (v, b, s['size'])
        m.put(folder / 'body.obj', m.obj(s['faces'], mats))
        m.put(folder / 'body.json', m.model(f'bwr:models/block/{group}/{v}/body.obj'))
        if s.get('single'):
            variants_json = {}
            for d_, y in HORIZONTAL:
                var = {'model': f'bwr:block/{group}/{v}/body'}
                if y:
                    var['y'] = y
                variants_json[f'facing={d_}'] = var
            m.put(m.RES / f'assets/bwr/blockstates/{block}.json', {'variants': variants_json})
            m.put(m.RES / f'assets/bwr/models/item/{block}.json', {'parent': f'bwr:block/{group}/{v}/body', 'display': DISPLAY_DRUM})
            m.put(m.RES / f'data/bwr/loot_table/blocks/{block}.json', {
                'type': 'minecraft:block',
                'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': 'bwr:' + block}], 'conditions': [{'condition': 'minecraft:survives_explosion'}]}]})
            summary.append((block, 1, len(s['faces'])))
            continue
        flanges_on_face_centres(s)
        if i == 0:
            scale = .9 / max(b[a + 3] - b[a] for a in range(3))
            compact = [dict(f, vertices=[[(p[a] - (b[a] + b[a + 3]) / 2) * scale + .5 for a in range(3)] + p[3:] for p in f['vertices']]) for f in s['faces']]
            m.put(folder / 'compact.obj', m.obj(compact, mats))
            m.put(folder / 'compact.json', m.model(f'bwr:models/block/{group}/{v}/compact.obj'))
            lay = layout(s)
            m.put(m.RES / f'data/bwr/offgas/{block}.json', lay)
            summary.append((block, len(lay['cells']), len(s['faces'])))
            variants_json = {}
            for d_, y in HORIZONTAL:
                var = {'model': f'bwr:block/{group}/{v}/compact'}
                if y:
                    var['y'] = y
                variants_json[f'formed=false,facing={d_}'] = var
            variants_json['formed=true'] = {'model': 'bwr:block/vacuum/empty'}
            m.put(m.RES / f'assets/bwr/blockstates/{block}.json', {'variants': variants_json})
            m.put(m.RES / f'assets/bwr/models/item/{block}.json',
                  {'parent': f'bwr:block/{group}/{v}/compact', 'display': {'gui': {'rotation': [25, 225, 0], 'scale': [1.0, 1.0, 1.0]}}})
            ordinal = next(c['ordinal'] for c in lay['cells'] if c['cell'] == lay['controller'])
            m.put(m.RES / f'data/bwr/loot_table/blocks/{block}.json', {
                'type': 'minecraft:block',
                'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': 'bwr:' + block}],
                           'conditions': [{'condition': 'minecraft:any_of', 'terms': [
                               {'condition': 'minecraft:block_state_property', 'block': 'bwr:' + block, 'properties': {'formed': 'false'}},
                               {'condition': 'minecraft:block_state_property', 'block': 'bwr:' + block, 'properties': {'cell': str(ordinal)}}]},
                               {'condition': 'minecraft:survives_explosion'}]}]})
        else:
            first = m.read(variants[0] + '.json')
            assert s['size'] == first['size'] and s['ports'] == first['ports'] and s['controller'] == first['controller'], (v, 'variants must share size, ports and controller')

# ---- placeholder crafting recipes (every bwr item must be craftable; the Mekanism tier makes the same thing from steel and bronze).
# The pairs are written with the functions of tools-generate-mekanism-recipes.py, whose TABLE lists these ids, so both tools agree byte for byte.
mspec = importlib.util.spec_from_file_location('mekanism_recipes', ROOT / 'tools-generate-mekanism-recipes.py')
mek = importlib.util.module_from_spec(mspec)
mspec.loader.exec_module(mek)
_P, _T, _I, _C = 'bwr:high_pressure_water_pipe', 'bwr:pressurised_tube', 'minecraft:iron_ingot', 'minecraft:copper_ingot'
_B, _K = 'minecraft:iron_block', 'minecraft:copper_block'
RECIPES = {
    'lp_feedwater_heater': (['PCP', 'ITI', 'ICI'], {'P': _P, 'C': _C, 'I': _I, 'T': _T}, 1),
    'hp_feedwater_heater': (['PCP', 'BTB', 'ICI'], {'P': _P, 'C': _C, 'I': _I, 'T': _T, 'B': _B}, 1),
    'moisture_separator_reheater': (['TBT', 'BKB', 'PBP'], {'T': _T, 'B': _B, 'K': _K, 'P': _P}, 1),
    'radwaste_collector_tank': (['IGI', 'IPI', 'III'], {'I': _I, 'G': 'minecraft:green_dye', 'P': _P}, 1),
    'radwaste_sample_tank': (['ILI', 'IPI', 'III'], {'I': _I, 'L': 'minecraft:light_blue_dye', 'P': _P}, 1),
    'spent_resin_tank': (['IPI', 'I I', 'IHI'], {'I': _I, 'P': _P, 'H': 'minecraft:hopper'}, 1),
    'radwaste_filter_demineralizer': (['PRP', 'IRI', 'III'], {'P': _P, 'R': 'bwr:demineralizer_resin', 'I': _I}, 1),
    'hic_dewatering_station': (['ICI', 'PHP', 'SSS'], {'I': _I, 'C': 'minecraft:chain', 'P': _P, 'H': 'minecraft:hopper', 'S': 'minecraft:smooth_stone'}, 1),
    'waste_drum_compactor': (['IPI', 'I I', 'IBI'], {'I': _I, 'P': 'minecraft:piston', 'B': _B}, 1),
    'waste_drum': (['IYI', 'I I', 'III'], {'I': _I, 'Y': 'minecraft:yellow_dye'}, 4),
    'high_integrity_container': (['DID', 'I I', 'DSD'], {'D': 'minecraft:black_dye', 'I': _I, 'S': 'minecraft:smooth_stone_slab'}, 1),
}
assert set(RECIPES) == set(MACHINES) == set(mek.A65_MODELS)
RECIPE_DIR = m.RES / 'data/bwr/recipe'
# the feedwater heating blocks are adopted by a65-fwheat, which owns their recipe pairs (data/bwr/recipe/*, FEEDWATER-HEATING.md)
ADOPTED = ('lp_feedwater_heater', 'hp_feedwater_heater', 'moisture_separator_reheater')
for name, (pattern, key, count) in RECIPES.items():
    if name in ADOPTED:
        continue
    vanilla = {'type': 'minecraft:crafting_shaped', 'category': 'misc', 'key': {k: {'item': v} for k, v in key.items()}, 'pattern': pattern,
               'result': {'count': count, 'id': 'bwr:' + name}}
    text = mek.gate_vanilla(json.dumps(vanilla, indent=2) + chr(10))
    path = RECIPE_DIR / (name + '.json')
    if '--check' not in sys.argv and (not path.is_file() or path.read_bytes() != text.encode()):
        path.write_bytes(text.encode())        # the variant is built from the vanilla file on disk
    m.OUTPUTS[path] = text.encode()
    assert path.is_file(), 'Missing a65 recipe ' + str(path)
    m.OUTPUTS[RECIPE_DIR / (name + '_mekanism.json')] = mek.render(mek.build(name, mek.TABLE[name])).encode()
for p, data in m.OUTPUTS.items():
    if '--check' in sys.argv:
        assert p.is_file() and p.read_bytes() == data, 'Stale a65 asset ' + str(p)
    else:
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_bytes(data)
print(len(m.OUTPUTS), 'a65 assets verified' if '--check' in sys.argv else 'a65 assets exported')
for row in summary:
    print('  %-32s %4d cells %6d triangles' % row)
