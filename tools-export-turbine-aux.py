"""Export the Blender turbine auxiliary meshes (main oil tank, generator cooling skid, shaft oil pump, the duplex oil filter housing in four
states as one block and four at full size (3 x 3 x 1), the lube oil conditioner); --check verifies without writes.

Blender side:  blender --background --python art/models/turbine_aux/build_models.py
This tool turns the exported meshes into the OBJ models, blockstates, item models, loot tables and recipes.
"""
import importlib.util
import math
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location('modern', ROOT / 'tools-export-modern.py')
m = importlib.util.module_from_spec(spec)
spec.loader.exec_module(m)
m.SOURCE = ROOT / 'art/models/turbine_aux'

HORIZONTAL_VARIANTS = {f'facing={d}': {'model': None, 'y': a} for d, a in zip(('north', 'east', 'south', 'west'), (0, 90, 180, 270))}


def block(id, variants, recipe):
    """One body model; recipe None writes no recipe file (the recipe tools own it)."""
    s = m.read(id + '.json')
    folder = m.RES / f'assets/bwr/models/block/turbine_aux/{id}'
    points = [p for f in s['faces'] for p in f['vertices']]
    b = m.bounds(points)
    assert all(b[a] >= -1e-6 and b[a + 3] <= 1.000001 for a in range(3)), (id, b)
    mats = m.materials(s, folder)
    m.put(folder / 'body.obj', m.obj(s['faces'], mats))
    m.put(folder / 'body.json', m.model(f'bwr:models/block/turbine_aux/{id}/body.obj'))
    model = f'bwr:block/turbine_aux/{id}/body'
    m.put(m.RES / f'assets/bwr/blockstates/{id}.json', {'variants': {k: dict(v, model=model) if v else {'model': model} for k, v in variants.items()}})
    m.put(m.RES / f'assets/bwr/models/item/{id}.json',
          {'parent': model, 'display': {'gui': {'rotation': [25, 225, 0], 'scale': [.85, .85, .85]}}})
    m.put(m.RES / f'data/bwr/loot_table/blocks/{id}.json',
          {'type': 'minecraft:block', 'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': 'bwr:' + id}],
                                                  'conditions': [{'condition': 'minecraft:survives_explosion'}]}]})
    if recipe is not None:
        m.put(m.RES / f'data/bwr/recipe/{id}.json', dict(recipe, result={'id': 'bwr:' + id, 'count': 1}))


def conditioner():
    """The Lube Oil Conditioner: the body (dark lamp lens) always, and the lit lamp lens, its own emissive part, when the blockstate says it
    runs (property lit). The lit part is full-bright through emissive_ambient (the OBJ loader takes the light level from the material's Ka, as
    the industrial lamps' lit lenses do, LIGHTING.md) and its texture has a labPBR _s map with the emission in the alpha channel."""
    id = 'lube_oil_conditioner'
    block(id, {}, None)
    lamp = m.read(id + '_lamp_on.json')
    folder = m.RES / f'assets/bwr/models/block/turbine_aux/{id}'
    assert len(lamp['materials']) == 1, lamp['materials'].keys()
    key = next(iter(lamp['materials']))
    obj = m.obj(lamp['faces'], {key: 'lamp_on'}).replace('mtllib materials.mtl', 'mtllib lamp_on.mtl')
    m.put(folder / 'lamp_on.obj', obj)
    m.put(folder / 'lamp_on.mtl', 'newmtl lamp_on\nKd 1 1 1\nKa 1 1 1\nmap_Kd ' + lamp['materials'][key]['texture'] + '\n\n')
    m.put(folder / 'lamp_on.json', dict(m.model(f'bwr:models/block/turbine_aux/{id}/lamp_on.obj'), emissive_ambient=True))
    body, lit = f'bwr:block/turbine_aux/{id}/body', f'bwr:block/turbine_aux/{id}/lamp_on'
    parts = []
    # side_b and off_open belong to every TurbineAuxBlock (the filter housing uses them) and mean nothing here: any value takes the part,
    # named so that every state of the block gets exactly one body and, when it runs, one lamp (tools-audit-assets.py insists on it).
    anyside = {'side_b': 'false|true', 'off_open': 'false|true'}
    for d, a in zip(('north', 'east', 'south', 'west'), (0, 90, 180, 270)):
        turn = {'y': a} if a else {}
        parts.append({'when': dict({'facing': d}, **anyside), 'apply': dict({'model': body}, **turn)})
        parts.append({'when': dict({'facing': d, 'lit': 'true'}, **anyside), 'apply': dict({'model': lit}, **turn)})
    m.put(m.RES / f'assets/bwr/blockstates/{id}.json', {'multipart': parts})


def duplex_housing(recipe):
    """The Oil Filter Housing: four baked bodies (side A or B in service, the off-service lid closed or open), chosen by the blockstate
    properties side_b and off_open (TURBINE-AUX.md). One shared materials file, so the four meshes use one numbering."""
    id = 'oil_filter_housing'
    labels = ('a_closed', 'a_open', 'b_closed', 'b_open')
    sources = {l: m.read(f'{id}_{l}.json') for l in labels}
    folder = m.RES / f'assets/bwr/models/block/turbine_aux/{id}'
    combined = {}
    for l in labels:
        for k, v in sources[l]['materials'].items():
            assert combined.setdefault(k, v) == v, (l, k)
    mats = m.materials({'materials': dict(sorted(combined.items()))}, folder)
    for l in labels:
        src = sources[l]
        b = m.bounds([p for f in src['faces'] for p in f['vertices']])
        assert all(b[a] >= -1e-6 and b[a + 3] <= 1.000001 for a in range(3)), (l, b)
        m.put(folder / f'body_{l}.obj', m.obj(src['faces'], mats))
        m.put(folder / f'body_{l}.json', m.model(f'bwr:models/block/turbine_aux/{id}/body_{l}.obj'))
    # The full-size housing (3 wide, 3 high, 1 deep): four bodies drawn by the controller's renderer (BigMachineRenderer), the cell layout
    # (data/bwr/offgas/oil_filter_housing.json, the vacuum machines' format) and a held-item copy scaled into one block.
    big = {l: m.read(f'{id}_big_{l}.json') for l in labels}
    big_folder = m.RES / f'assets/bwr/models/block/turbine_aux/{id}_big'
    big_combined = {}
    for l in labels:
        for k, v in big[l]['materials'].items():
            assert big_combined.setdefault(k, v) == v, (l, k)
    big_mats = m.materials({'materials': dict(sorted(big_combined.items()))}, big_folder)
    for l in labels:
        src = big[l]
        b = m.bounds([p for f in src['faces'] for p in f['vertices']])
        assert all(b[a] >= -1e-6 and b[a + 3] <= src['size'][a] + 1e-6 for a in range(3)), (l, b)
        m.put(big_folder / f'body_{l}.obj', m.obj(src['faces'], big_mats))
        m.put(big_folder / f'body_{l}.json', m.model(f'bwr:models/block/turbine_aux/{id}_big/body_{l}.obj'))
    src = big['a_closed']
    b = m.bounds([p for f in src['faces'] for p in f['vertices']])
    scale = .9 / max(b[a + 3] - b[a] for a in range(3))
    compact = [dict(f, vertices=[[(p[a] - (b[a] + b[a + 3]) / 2) * scale + .5 for a in range(3)] + p[3:] for p in f['vertices']]) for f in src['faces']]
    m.put(big_folder / 'compact.obj', m.obj(compact, big_mats))
    m.put(big_folder / 'compact.json', m.model(f'bwr:models/block/turbine_aux/{id}_big/compact.obj'))
    lay = big_layout(src)
    assert len(lay['cells']) == 9, len(lay['cells'])
    m.put(m.RES / f'data/bwr/offgas/{id}.json', lay)
    ordinal = next(c['ordinal'] for c in lay['cells'] if c['cell'] == lay['controller'])
    # Block state: formed=false is the one-block housing of old saves, with its four bodies; every formed cell is drawn by the controller.
    variants = {}
    for d, a in zip(('north', 'east', 'south', 'west'), (0, 90, 180, 270)):
        for side_b in ('false', 'true'):
            for off_open in ('false', 'true'):
                label = ('b' if side_b == 'true' else 'a') + ('_open' if off_open == 'true' else '_closed')
                variants[f'formed=false,facing={d},side_b={side_b},off_open={off_open}'] = {'model': f'bwr:block/turbine_aux/{id}/body_{label}', 'y': a}
    variants['formed=true'] = {'model': 'bwr:block/vacuum/empty'}
    m.put(m.RES / f'assets/bwr/blockstates/{id}.json', {'variants': variants})
    m.put(m.RES / f'assets/bwr/models/item/{id}.json',
          {'parent': f'bwr:block/turbine_aux/{id}_big/compact', 'display': {'gui': {'rotation': [25, 225, 0], 'scale': [1.0, 1.0, 1.0]}}})
    m.put(m.RES / f'data/bwr/loot_table/blocks/{id}.json', {
        'type': 'minecraft:block',
        'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': 'bwr:' + id}],
                   'conditions': [{'condition': 'minecraft:any_of', 'terms': [
                       {'condition': 'minecraft:block_state_property', 'block': 'bwr:' + id, 'properties': {'formed': 'false'}},
                       {'condition': 'minecraft:block_state_property', 'block': 'bwr:' + id, 'properties': {'cell': str(ordinal)}}]},
                       {'condition': 'minecraft:survives_explosion'}]}]})
    m.put(m.RES / f'data/bwr/recipe/{id}.json', dict(recipe, result={'id': 'bwr:' + id, 'count': 1}))


def big_layout(s):
    """The cells a full-size model occupies, each with the collision box of what is in it, and its ports (tools-export-rwcu-pump.py's layout)."""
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


def shaped(pattern, key):
    return {'type': 'minecraft:crafting_shaped', 'category': 'misc', 'pattern': pattern,
            'key': {k: {'item': v} for k, v in key.items()}}


IRON, COPPER = 'minecraft:iron_ingot', 'minecraft:copper_ingot'
block('main_oil_tank', dict(HORIZONTAL_VARIANTS),
      shaped(['ITI', 'PBP', 'III'], {'I': IRON, 'T': 'minecraft:cauldron', 'P': 'bwr:high_pressure_water_pipe', 'B': 'minecraft:bucket'}))
block('generator_cooling_skid', dict(HORIZONTAL_VARIANTS),
      shaped(['ICI', 'PTP', 'III'], {'I': IRON, 'C': COPPER, 'P': 'bwr:high_pressure_water_pipe', 'T': 'minecraft:cauldron'}))
duplex_housing(shaped(['ILI', 'BPB', 'III'], {'I': IRON, 'L': 'minecraft:lever', 'B': 'minecraft:bucket', 'P': 'bwr:high_pressure_water_pipe'}))
conditioner()
# The feed pump turbine's AC auxiliary oil pump (TURBINE-DRIVEN-PUMPS.md); its recipes are the recipe tools' (plain and Mekanism).
block('rft_aux_oil_pump', dict(HORIZONTAL_VARIANTS), None)
block('shaft_oil_pump', dict(HORIZONTAL_VARIANTS),
      shaped(['ICI', 'RPR', 'III'], {'I': IRON, 'C': COPPER, 'R': 'minecraft:redstone', 'P': 'minecraft:piston'}))

for p, content in m.OUTPUTS.items():
    if '--check' in sys.argv:
        assert p.exists() and p.read_bytes() == content, 'Stale turbine aux asset: ' + str(p)
    else:
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_bytes(content)
print(len(m.OUTPUTS), 'turbine aux assets verified' if '--check' in sys.argv else 'turbine aux assets exported')
