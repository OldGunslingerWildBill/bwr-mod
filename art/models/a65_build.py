r"""Builds the a65 models (feedwater heaters, moisture separator reheater, radwaste) in headless Blender.

    "C:\Program Files (x86)\Steam\steamapps\common\Blender\blender.exe" --background --factory-startup --python art/models/a65_build.py -- [fwheat|radwaste|all|<model id>] [--noshots]

For every model it writes art/models/<group>/<id>.json (mesh snapshot, collision boxes, ports; baked into the mod by tools-export-a65.py) and
preview_<id>_<view>.png; a whole group also writes <group>.blend (one scene per model). Units: blocks (1 m), game axes X east, Y up, Z south;
models face north (front at z = 0). See docs/A65-MODELS-SPEC.md."""
import importlib
import json
import math
import sys
from pathlib import Path

import bmesh
import bpy
from mathutils import Vector

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
sys.path.insert(0, str(HERE / 'vacuum'))
import kit          # noqa: E402
import a65kit       # noqa: E402,F401

GROUPS = ('fwheat', 'radwaste')


def load(group):
    sys.path.insert(0, str(HERE / group))
    return importlib.import_module(group + '_models')


def xyz(p):
    return Vector((p[0], -p[2], p[1]))


def game(p):
    return (p[0], p[2], -p[1])


def lin(x):
    return x / 12.92 if x <= .04045 else ((x + .055) / 1.055) ** 2.4


def to_scene(b):
    scene = bpy.data.scenes.new('BWR | ' + b.name)
    for mat, (vs, fs) in b.mesh.items():
        mesh = bpy.data.meshes.new(b.name + ' ' + mat)
        mesh.from_pydata([xyz(v) for v in vs], [], fs)
        mesh.update()
        bm = bmesh.new(); bm.from_mesh(mesh)
        bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
        bm.to_mesh(mesh); bm.free()
        uv = mesh.uv_layers.new(name='Material UV')
        for loop in uv.data:
            loop.uv = (.5, .5)
        m = bpy.data.materials.get('a65 | ' + mat)
        if m is None:
            c = kit.MATERIALS[mat]
            m = bpy.data.materials.new('a65 | ' + mat)
            m.diffuse_color = (lin(c[0]), lin(c[1]), lin(c[2]), 1)
            m['srgb'] = list(c)
        mesh.materials.append(m)
        o = bpy.data.objects.new(b.name + ' ' + mat, mesh)
        scene.collection.objects.link(o)
    return scene


def snapshot(b, scene, folder, name):
    dg = bpy.context.evaluated_depsgraph_get()
    faces, mats = [], {}
    lo, hi = [1e9] * 3, [-1e9] * 3
    for o in scene.objects:
        if o.type != 'MESH':
            continue
        me = o.evaluated_get(dg).to_mesh()
        me.calc_loop_triangles()
        pts = [game(v.co) for v in me.vertices]
        key = o.data.materials[0].name
        mats[key] = {'color': list(o.data.materials[0]['srgb']), 'texture': 'minecraft:block/white_concrete', 'tint': -1}
        for t in me.loop_triangles:
            vs = [[round(c, 5) for c in pts[i]] + [.5, .5] for i in t.vertices]
            if (Vector(vs[1][:3]) - Vector(vs[0][:3])).cross(Vector(vs[2][:3]) - Vector(vs[0][:3])).length > 1e-9:
                faces.append({'vertices': vs, 'material': key})
                for v in vs:
                    for a in range(3):
                        lo[a] = min(lo[a], v[a]); hi[a] = max(hi[a], v[a])
        o.evaluated_get(dg).to_mesh_clear()
    meta = {'id': b.name, 'size': list(b.size), 'controller': list(b.controller), 'ports': b.ports, 'boxes': [[round(v, 4) for v in bx] for bx in b.boxes],
            'single': bool(getattr(b, 'single', False))}
    (folder / (name + '.json')).write_text(json.dumps(dict(meta, faces=faces, materials=mats), separators=(',', ':')), encoding='utf-8')
    print('MODEL', name, len(faces), 'triangles,', len(b.boxes), 'collision boxes,', len(b.ports), 'ports, bounds',
          [round(v, 3) for v in lo], [round(v, 3) for v in hi], 'size', b.size)
    for a in range(3):
        if not getattr(b, 'overflow', False):
            assert lo[a] >= -1e-6 and hi[a] <= b.size[a] + 1e-6, (name, 'mesh leaves its cells', lo, hi)


def render(scene, path, eye, target, size=(1280, 800), lens=40):
    scene.render.engine = 'BLENDER_WORKBENCH'
    sh = scene.display.shading
    sh.light = 'STUDIO'; sh.color_type = 'MATERIAL'; sh.show_cavity = True; sh.cavity_type = 'WORLD'
    sh.show_shadows = True
    scene.render.resolution_x, scene.render.resolution_y = size
    scene.render.image_settings.file_format = 'PNG'
    scene.render.image_settings.color_depth = '8'
    scene.render.image_settings.compression = 100
    scene.render.film_transparent = False
    w = bpy.data.worlds.new('w'); w.color = (.46, .52, .58); scene.world = w
    cam = bpy.data.cameras.new('cam'); cam.lens = lens; cam.clip_end = 500
    co = bpy.data.objects.new('cam', cam); scene.collection.objects.link(co)
    co.location = xyz(eye)
    co.rotation_euler = (xyz(target) - co.location).to_track_quat('-Z', 'Y').to_euler()
    scene.camera = co
    scene.render.filepath = str(path)
    bpy.ops.render.render(write_still=True, scene=scene.name)
    scene.collection.objects.unlink(co)
    bpy.data.objects.remove(co)


def views(b):
    sx, sy, sz = b.size
    c = (sx / 2, sy * .45, sz / 2)
    d = math.sqrt(sx * sx + sy * sy + sz * sz) * (1.0 if max(sx, sz) > 2.2 * min(sx, sz) else 1.45)
    return {'front': ((c[0] + d * .8, c[1] + d * .3, c[2] - d * .58), c),
            'rear': ((c[0] - d * .8, c[1] + d * .3, c[2] + d * .58), c)}


def main():
    argv = sys.argv[sys.argv.index('--') + 1:] if '--' in sys.argv else ['all']
    which = argv[0]
    for group in GROUPS:
        if which in GROUPS and which != group:
            continue
        mod = load(group)
        todo = mod.MODELS      # {file name: function}
        if which not in ('all', group) and which not in todo:
            continue
        names = list(todo) if which in ('all', group) else [which]
        scenes = []
        for name in names:
            b = todo[name]()
            b.name = name
            sc = to_scene(b)
            snapshot(b, sc, HERE / group, name)
            if '--noshots' not in argv:
                for vname, (eye, tgt) in views(b).items():
                    render(sc, HERE / group / f'preview_{name}_{vname}.png', eye, tgt)
            scenes.append(sc)
        if which in ('all', group):
            bpy.data.libraries.write(str(HERE / group / (group + '.blend')), set(scenes), fake_user=True)


main()
