"""Export the Blender Key Machine mesh; --check verifies without writes.

Blender side:  blender --background --factory-startup --python art/models/key_machine/build_models.py
This tool turns the exported mesh into the block's OBJ model (assets/bwr/models/block/key_machine/body.json, body.obj,
materials.mtl). The model's front faces north, for a blockstate whose facing=north has no rotation (east y 90, south y 180,
west y 270). The blockstate, item model, loot table, recipe, lang and Java are not here. Standard library only.
"""
import importlib.util
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location('modern', ROOT / 'tools-export-modern.py')
m = importlib.util.module_from_spec(spec)
spec.loader.exec_module(m)
m.SOURCE = ROOT / 'art/models/key_machine'
ID = 'key_machine'

s = m.read(ID + '.json')
folder = m.RES / f'assets/bwr/models/block/{ID}'
b = m.bounds([p for f in s['faces'] for p in f['vertices']])
assert all(b[a] >= -1e-6 and b[a + 3] <= 1.000001 for a in range(3)), (ID, b)
mats = m.materials(s, folder)
m.put(folder / 'body.obj', m.obj(s['faces'], mats))
model = m.model(f'bwr:models/block/{ID}/body.obj')
model['textures'] = {'particle': 'minecraft:block/iron_block'}
m.put(folder / 'body.json', model)

for p, content in m.OUTPUTS.items():
    if '--check' in sys.argv:
        assert p.exists() and p.read_bytes() == content, 'Stale key machine asset: ' + str(p)
    else:
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_bytes(content)
print(len(m.OUTPUTS), 'key machine assets verified' if '--check' in sys.argv else 'key machine assets exported')
