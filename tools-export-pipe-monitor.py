"""Export the Blender Pipe Process Monitor meshes; --check verifies without writes.

Blender side:  blender --background --python art/models/pipe_monitor/build_models.py
This tool turns the exported meshes into the OBJ models, blockstate, item model, loot table and recipe.
"""
import importlib.util
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location('modern', ROOT / 'tools-export-modern.py')
m = importlib.util.module_from_spec(spec)
spec.loader.exec_module(m)
m.SOURCE = ROOT / 'art/models/pipe_monitor'
ID = 'pipe_process_monitor'
MODELS = {'': ID, 'alarm': ID + '_alarm'}
ROT = {'z': {}, 'x': {'y': 90}, 'y': {'x': 90}}   # the model runs along Z with the enclosure on top

variants = {}
for key, source in MODELS.items():
    s = m.read(source + '.json')
    folder = m.RES / f'assets/bwr/models/block/pipe_monitor/{source}'
    b = m.bounds([p for f in s['faces'] for p in f['vertices']])
    assert all(b[a] >= -1e-6 and b[a + 3] <= 1.000001 for a in range(3)), (source, b)
    mats = m.materials(s, folder)
    m.put(folder / 'body.obj', m.obj(s['faces'], mats))
    m.put(folder / 'body.json', m.model(f'bwr:models/block/pipe_monitor/{source}/body.obj'))
    for axis, rot in ROT.items():
        variants[f'alarm={"true" if key else "false"},axis={axis}'] = dict(rot, model=f'bwr:block/pipe_monitor/{source}/body')
m.put(m.RES / f'assets/bwr/blockstates/{ID}.json', {'variants': variants})
m.put(m.RES / f'assets/bwr/models/item/{ID}.json',
      {'parent': f'bwr:block/pipe_monitor/{ID}/body', 'display': {'gui': {'rotation': [25, 225, 0], 'scale': [.85, .85, .85]}}})
m.put(m.RES / f'data/bwr/loot_table/blocks/{ID}.json',
      {'type': 'minecraft:block', 'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': 'bwr:' + ID}],
                                              'conditions': [{'condition': 'minecraft:survives_explosion'}]}]})
m.put(m.RES / f'data/bwr/recipe/{ID}.json',
      {'type': 'minecraft:crafting_shaped', 'category': 'redstone', 'pattern': [' R ', 'GPG', 'ICI'],
       'key': {'R': {'item': 'minecraft:comparator'}, 'G': {'item': 'minecraft:glass_pane'}, 'P': {'item': 'bwr:high_pressure_water_pipe'},
               'I': {'item': 'minecraft:iron_ingot'}, 'C': {'item': 'minecraft:copper_ingot'}},
       'result': {'id': 'bwr:' + ID, 'count': 1}})

for p, content in m.OUTPUTS.items():
    if '--check' in sys.argv:
        assert p.exists() and p.read_bytes() == content, 'Stale pipe monitor asset: ' + str(p)
    else:
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_bytes(content)
print(len(m.OUTPUTS), 'pipe monitor assets verified' if '--check' in sys.argv else 'pipe monitor assets exported')
