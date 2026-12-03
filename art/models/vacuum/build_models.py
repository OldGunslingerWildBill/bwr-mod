r"""Blender-authored condenser vacuum machines (A63): SJAE, CAR pump, off-gas holdup bed, fission gas recovery station.

Run headless:
    "C:\Program Files (x86)\Steam\steamapps\common\Blender\blender.exe" --background --factory-startup --python art/models/vacuum/build_models.py -- [sjae|car|bed|station|all]

Writes <id>.json (mesh snapshot, collision boxes and ports; baked by tools-export-vacuum.py), vacuum.blend (one scene per machine) and
preview_<id>_<view>.png. Units: blocks (1 m), game axes X east, Y up, Z south; the machines face north (front at z = 0)."""
import json
import math
import sys
from pathlib import Path

import bmesh
import bpy
from mathutils import Vector

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import kit          # noqa: E402
import machines     # noqa: E402


def xyz(p):
    return Vector((p[0], -p[2], p[1]))


def game(p):
    return (p[0], p[2], -p[1])


def lin(x):
    return x / 12.92 if x <= .04045 else ((x + .055) / 1.055) ** 2.4


def to_scene(b):
    scene = bpy.data.scenes.new('BWR | ' + b.name)
    bpy.context.window.scene = scene if bpy.context.window else None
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
        m = bpy.data.materials.get('vac | ' + mat)
        if m is None:
            c = kit.MATERIALS[mat]
            m = bpy.data.materials.new('vac | ' + mat)
            m.diffuse_color = (lin(c[0]), lin(c[1]), lin(c[2]), 1)
            m['srgb'] = list(c)
        mesh.materials.append(m)
        o = bpy.data.objects.new(b.name + ' ' + mat, mesh)
        scene.collection.objects.link(o)
    return scene


def snapshot(b, scene, name):
    dg = bpy.context.evaluated_depsgraph_get()
    faces, mats = [], {}
    for o in scene.objects:
        if o.type != 'MESH':
            continue
        me = o.evaluated_get(dg).to_mesh()
        me.calc_loop_triangles()
        pts = [game(v.co) for v in me.vertices]
        key = o.data.materials[0].name
        mats[key] = {'color': list(o.data.materials[0]['srgb']), 'texture': 'minecraft:block/white_concrete', 'tint': -1}
        for t in me.loop_triangles:
            vs = [list(pts[i]) + [.5, .5] for i in t.vertices]
            if (Vector(vs[1][:3]) - Vector(vs[0][:3])).cross(Vector(vs[2][:3]) - Vector(vs[0][:3])).length > 1e-10:
                faces.append({'vertices': vs, 'material': key, 'part': o.name})
        o.evaluated_get(dg).to_mesh_clear()
    meta = {'id': b.name, 'size': list(b.size), 'controller': list(b.controller), 'ports': b.ports, 'boxes': b.boxes}
    (HERE / (name + '.json')).write_text(json.dumps(dict(meta, faces=faces, materials=mats), separators=(',', ':')), encoding='utf-8')
    print(name, len(faces), 'triangles,', len(b.boxes), 'collision boxes,', len(b.ports), 'ports')


def render(scene, path, eye, target, size=(1500, 1000), lens=40):
    scene.render.engine = 'BLENDER_WORKBENCH'
    sh = scene.display.shading
    sh.light = 'STUDIO'; sh.color_type = 'MATERIAL'; sh.show_cavity = False
    sh.show_shadows = True
    scene.render.resolution_x, scene.render.resolution_y = size
    scene.render.image_settings.file_format = 'PNG'
    scene.render.film_transparent = False
    w = bpy.data.worlds.new('w'); w.color = (.46, .52, .58); scene.world = w
    cam = bpy.data.cameras.new('cam'); cam.lens = lens; cam.clip_end = 500
    co = bpy.data.objects.new('cam', cam); scene.collection.objects.link(co)
    co.location = xyz(eye)
    co.rotation_euler = (xyz(target) - co.location).to_track_quat('-Z', 'Y').to_euler()
    scene.camera = co
    scene.render.filepath = str(path)
    bpy.ops.render.render(write_still=True, scene=scene.name)


def views(b):
    sx, sy, sz = b.size
    c = (sx / 2, sy * .4, sz / 2)
    d = math.sqrt(sx * sx + sy * sy + sz * sz) * 1.05
    return {'front': ((sx / 2 + d * .55, sy * .65 + d * .15, -d * .9), c),
            'rear': ((sx / 2 - d * .55, sy * .7 + d * .1, sz + d * .85), c),
            'top': ((sx / 2 + d * .2, sy + d * .9, sz / 2 + d * .35), c),
            'side': ((-d * 1.0, sy * .6, sz * .55), c)}


def main():
    argv = sys.argv[sys.argv.index('--') + 1:] if '--' in sys.argv else ['all']
    which = argv[0]
    todo = {'sjae': [('sjae', lambda: machines.sjae())], 'car': [('car_pump_off', lambda: machines.car(False)), ('car_pump_on', lambda: machines.car(True))],
            'bed': [('off_gas_bed', lambda: machines.bed())], 'station': [('fission_gas_station', lambda: machines.station())]}
    names = list(todo) if which == 'all' else [which]
    scenes = []
    for n in names:
        for fname, fn in todo[n]:
            b = fn(); b.name = fname
            sc = to_scene(b)
            snapshot(b, sc, fname)
            if '--noshots' not in argv:
                for vname, (eye, tgt) in views(b).items():
                    if fname.endswith('_on'):
                        continue
                    render(sc, HERE / f'preview_{fname}_{vname}.png', eye, tgt)
            scenes.append(sc)
    if which == 'all':
        bpy.data.libraries.write(str(HERE / 'vacuum.blend'), set(scenes), fake_user=True)


main()
