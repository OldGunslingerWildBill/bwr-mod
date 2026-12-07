"""Export the Blender Lube Oil Pipe Monitor meshes; --check verifies without writes.

Blender side:  blender --background --factory-startup --python art/models/lube_oil_pipe_monitor/build_models.py
This tool turns the exported meshes into the OBJ models, blockstate, item model and loot table. The recipe (and its Mekanism
variant, tools-generate-mekanism-recipes.py), lang and Java are not here. Standard library only.
"""
import importlib.util
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location('modern', ROOT / 'tools-export-modern.py')
m = importlib.util.module_from_spec(spec)
spec.loader.exec_module(m)
m.SOURCE = ROOT / 'art/models/lube_oil_pipe_monitor'
ID = 'lube_oil_pipe_monitor'
MODELS = {'': ID, 'alarm': ID + '_alarm'}
ROT = {'z': {}, 'x': {'y': 90}, 'y': {'x': 90}}   # the model runs along Z with the enclosure on top

variants = {}
for key, source in MODELS.items():
    s = m.read(source + '.json')
    folder = m.RES / f'assets/bwr/models/block/{ID}/{source}'
    b = m.bounds([p for f in s['faces'] for p in f['vertices']])
    assert all(b[a] >= -1e-6 and b[a + 3] <= 1.000001 for a in range(3)), (source, b)
    mats = m.materials(s, folder)
    m.put(folder / 'body.obj', m.obj(s['faces'], mats))
    model = m.model(f'bwr:models/block/{ID}/{source}/body.obj')
    model['textures'] = {'particle': 'bwr:block/pipes/flange_steel'}
    m.put(folder / 'body.json', model)
    for axis, rot in ROT.items():
        variants[f'alarm={"true" if key else "false"},axis={axis}'] = dict(rot, model=f'bwr:block/{ID}/{source}/body')
# (waterlogged is not listed: a variant that names fewer properties matches every value of the others, the water does not change the model)
m.put(m.RES / f'assets/bwr/blockstates/{ID}.json', {'variants': variants})
m.put(m.RES / f'assets/bwr/models/item/{ID}.json',
      {'parent': f'bwr:block/{ID}/{ID}/body', 'display': {'gui': {'rotation': [25, 225, 0], 'scale': [.85, .85, .85]}}})
m.put(m.RES / f'data/bwr/loot_table/blocks/{ID}.json',
      {'type': 'minecraft:block', 'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': 'bwr:' + ID}],
                                              'conditions': [{'condition': 'minecraft:survives_explosion'}]}]})

for p, content in m.OUTPUTS.items():
    if '--check' in sys.argv:
        assert p.exists() and p.read_bytes() == content, 'Stale lube oil pipe monitor asset: ' + str(p)
    else:
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_bytes(content)
print(len(m.OUTPUTS), 'lube oil pipe monitor assets verified' if '--check' in sys.argv else 'lube oil pipe monitor assets exported')
