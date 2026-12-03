"""Export the Blender-authored dry storage cask as an OBJ model; --check verifies byte-for-byte without writing.

Blender side:  blender --background --python art/models/cask/build_models.py
Writes assets/bwr/models/block/cask/body.{obj,json} and materials.mtl. The renderer (CaskRenderer) draws it from MachineMeshCache.
"""
import importlib.util
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location('modern', ROOT / 'tools-export-modern.py')
m = importlib.util.module_from_spec(spec)
spec.loader.exec_module(m)
m.SOURCE = ROOT / 'art/models/cask'

for part, rel in (('cask', 'cask'), ('transporter', 'cask/transporter')):
    s = m.read(part + '.json')
    folder = m.RES / ('assets/bwr/models/block/' + rel)
    mats = m.materials(s, folder)
    m.put(folder / 'body.obj', m.obj(s['faces'], mats))
    m.put(folder / 'body.json', m.model('bwr:models/block/' + rel + '/body.obj'))

for p, content in m.OUTPUTS.items():
    if '--check' in sys.argv:
        assert p.exists() and p.read_bytes() == content, 'Stale cask asset: ' + str(p)
    else:
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_bytes(content)
print(len(m.OUTPUTS), 'cask assets verified' if '--check' in sys.argv else 'cask assets exported')
