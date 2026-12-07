"""Export the Blender water valve meshes (motor-operated water valve, cavity drain port); --check verifies without writes.

Blender side:  blender --background --factory-startup --python art/models/water_valves/build_models.py
This tool turns the exported meshes into the OBJ models, blockstates, item models, loot tables and recipes.

The Motor-Operated Water Valve is two mesh snapshots that share one materials.mtl: block/water_valves/motor_operated_water_valve/body
(the block's own model, every facing) and drum (the indicator drum of its valve limit switch box, which
MotorOperatedWaterValveRenderer turns with the valve's position; authored shut), plus item (both in one, shut, as a valve placed new
is: the item in the hand, and what art/models/inventory/render_icons.py renders the inventory icon from). Its two textures,
limit_switch_drum.png (the drum's legends) and limit_switch_glass.png (the clear dome), are copied from art/models/water_valves. The
body and the item are cutout models: the clear dome is a cutout texture, as vanilla glass is.
"""
import importlib.util
import math
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location('modern', ROOT / 'tools-export-modern.py')
m = importlib.util.module_from_spec(spec)
spec.loader.exec_module(m)
m.SOURCE = ROOT / 'art/models/water_valves'

HORIZONTAL = {f'facing={d}': {'model': None, 'y': a} for d, a in zip(('north', 'east', 'south', 'west'), (0, 90, 180, 270))}


def common(id, model, variants, recipe):
    """The blockstate, the item model, the loot table and the recipe of a block whose block model is `model`."""
    m.put(m.RES / f'assets/bwr/blockstates/{id}.json', {'variants': {k: dict(v, model=model) if v else {'model': model} for k, v in variants.items()}})
    m.put(m.RES / f'data/bwr/loot_table/blocks/{id}.json',
          {'type': 'minecraft:block', 'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': 'bwr:' + id}],
                                                  'conditions': [{'condition': 'minecraft:survives_explosion'}]}]})
    m.put(m.RES / f'data/bwr/recipe/{id}.json', dict(recipe, result={'id': 'bwr:' + id, 'count': 1}))


def item(id, parent):
    m.put(m.RES / f'assets/bwr/models/item/{id}.json', {'parent': parent, 'display': {'gui': {'rotation': [25, 225, 0], 'scale': [.85, .85, .85]}}})


def block(id, variants, recipe):
    s = m.read(id + '.json')
    folder = m.RES / f'assets/bwr/models/block/water_valves/{id}'
    points = [p for f in s['faces'] for p in f['vertices']]
    b = m.bounds(points)
    assert all(b[a] >= -1e-6 and b[a + 3] <= 1.000001 for a in range(3)), (id, b)
    mats = m.materials(s, folder)
    m.put(folder / 'body.obj', m.obj(s['faces'], mats))
    m.put(folder / 'body.json', m.model(f'bwr:models/block/water_valves/{id}/body.obj'))
    model = f'bwr:block/water_valves/{id}/body'
    common(id, model, variants, recipe)
    item(id, model)


def motor_operated_water_valve(recipe):
    id = 'motor_operated_water_valve'
    folder = m.RES / f'assets/bwr/models/block/water_valves/{id}'
    parts = ('body', 'drum')
    snapshots = {part: m.read(f'{id}_{part}.json') for part in parts}
    # One material table for both parts, so one materials.mtl serves every OBJ file (the unused ones are simply not referenced).
    assert all(s['materials'] == snapshots['body']['materials'] for s in snapshots.values()), 'the parts must share their material table'
    motion = snapshots['body']['motion']
    mats = m.materials(snapshots['body'], folder)

    def moved(part, vertices, step):
        """A moving part's vertices at a step: the pose MotorOperatedWaterValveRenderer applies (a turn about its pivot, about Y)."""
        spec = motion['parts'].get(part)
        if spec is None:
            return [list(v) for v in vertices]
        assert spec['axis'] == 'y', spec
        a = math.radians(step * spec['degrees'])
        c, s = math.cos(a), math.sin(a)
        px, py, pz = [v / 16 for v in spec['pivot']]
        return [[px + (x - px) * c + (z - pz) * s, y, pz - (x - px) * s + (z - pz) * c, u, v] for x, y, z, u, v in vertices]

    def write(name, faces):
        m.put(folder / f'{name}.obj', m.obj(faces, mats))
        model = m.model(f'bwr:models/block/water_valves/{id}/{name}.obj')
        model['textures'] = {'particle': 'bwr:block/pipes/flange_steel'}
        if name in ('body', 'item'):   # they hold the clear dome (a cutout texture); the drum is drawn by the renderer, cutout already
            model['render_type'] = 'minecraft:cutout'
        m.put(folder / f'{name}.json', model)

    for part, s in snapshots.items():
        for step in range(motion['steps'] + 1):   # nothing leaves the block at any position
            b = m.bounds([p for f in s['faces'] for p in moved(part, f['vertices'], step)])
            assert all(b[a] >= -1e-6 and b[a + 3] <= 1.000001 for a in range(3)), (part, step, b)
        write(part, s['faces'])
    write('item', [f for s in snapshots.values() for f in s['faces']])   # shut: the snapshots are authored shut
    for texture in ('limit_switch_drum', 'limit_switch_glass'):
        m.put(m.RES / f'assets/bwr/textures/block/water_valves/{texture}.png', (m.SOURCE / f'{texture}.png').read_bytes())
    common(id, f'bwr:block/water_valves/{id}/body', {k: dict(v) for k, v in HORIZONTAL.items()}, recipe)
    item(id, f'bwr:block/water_valves/{id}/item')


motor_operated_water_valve(
    {'type': 'minecraft:crafting_shaped', 'category': 'misc', 'pattern': [' R ', 'IPI', 'CIC'],
     'key': {'R': {'item': 'minecraft:redstone'}, 'I': {'item': 'minecraft:iron_ingot'}, 'C': {'item': 'minecraft:copper_ingot'},
             'P': {'item': 'bwr:high_pressure_water_pipe'}}})
block('cavity_drain_port',
      {'facing=north': {}, 'facing=east': {'y': 90}, 'facing=south': {'y': 180}, 'facing=west': {'y': 270},
       'facing=up': {'x': 270}, 'facing=down': {'x': 90}},
      {'type': 'minecraft:crafting_shaped', 'category': 'misc', 'pattern': ['III', 'SPS', 'III'],
       'key': {'I': {'item': 'minecraft:iron_ingot'}, 'S': {'item': 'minecraft:iron_bars'}, 'P': {'item': 'bwr:high_pressure_water_pipe'}}})

for p, content in m.OUTPUTS.items():
    if '--check' in sys.argv:
        assert p.exists() and p.read_bytes() == content, 'Stale water valve asset: ' + str(p)
    else:
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_bytes(content)
print(len(m.OUTPUTS), 'water valve assets verified' if '--check' in sys.argv else 'water valve assets exported')
