r"""Blender-authored dry storage cask and cask transporter. Run headless:

    "C:\Program Files (x86)\Steam\steamapps\common\Blender\blender.exe" --background --factory-startup --python art/models/cask/build_models.py -- [cask|transporter|all] [--no-render]

Writes cask.json and transporter.json (mesh data, baked by tools-export-cask.py), cask.blend and preview_<id>_<view>.png. Units: blocks (1 m), game axes."""
import json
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


def srgb(x):
    return 12.92 * x if x <= .0031308 else 1.055 * x ** (1 / 2.4) - .055


def to_scene(b):
    scene = bpy.data.scenes.new('BWR | ' + b.name)
    for mat, (vs, fs) in b.mesh.items():
        mesh = bpy.data.meshes.new(b.name + ' ' + mat)
        mesh.from_pydata([xyz(v) for v in vs], [], fs)
        mesh.update()
        bm = bmesh.new()
        bm.from_mesh(mesh)
        bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
        bm.to_mesh(mesh)
        bm.free()
        uv = mesh.uv_layers.new(name='Material UV')
        for loop in uv.data:
            loop.uv = (.5, .5)
        m = bpy.data.materials.get('cask | ' + mat)
        if m is None:
            c = kit.MATERIALS[mat]
            m = bpy.data.materials.new('cask | ' + mat)
            m.diffuse_color = (lin(c[0]), lin(c[1]), lin(c[2]), 1)
        mesh.materials.append(m)
        o = bpy.data.objects.new(b.name + ' ' + mat, mesh)
        scene.collection.objects.link(o)
    return scene


def export(scene, filename):
    faces, mats, boxes = [], {}, []
    for o in scene.objects:
        if o.type != 'MESH':
            continue
        me = o.data
        me.calc_loop_triangles()
        pts = [game(o.matrix_world @ v.co) for v in me.vertices]
        boxes.append([min(p[a] for p in pts) for a in range(3)] + [max(p[a] for p in pts) for a in range(3)])
        uv = me.uv_layers.active
        for t in me.loop_triangles:
            m = me.materials[t.material_index]
            if m.name not in mats:
                mats[m.name] = {'color': [srgb(x) for x in m.diffuse_color[:3]], 'texture': 'minecraft:block/white_concrete', 'tint': -1}
            vs = [list(pts[i]) + list(uv.data[l].uv) for i, l in zip(t.vertices, t.loops)]
            if (Vector(vs[1][:3]) - Vector(vs[0][:3])).cross(Vector(vs[2][:3]) - Vector(vs[0][:3])).length > 1e-10:
                faces.append({'vertices': vs, 'material': m.name, 'part': o.name})
    (HERE / filename).write_text(json.dumps({'faces': faces, 'boxes': boxes, 'materials': mats}, separators=(',', ':')), encoding='utf-8')
    return len(faces)


def render(scene, name, eye, target, lens=40, size=(1500, 1000), floor=None):
    for o in list(scene.objects):
        if o.name.startswith(('cam', 'floor')):
            bpy.data.objects.remove(o)
    cam = bpy.data.objects.new('cam', bpy.data.cameras.new('cam'))
    scene.collection.objects.link(cam)
    cam.data.lens = lens
    cam.data.clip_end = 200
    cam.location = xyz(eye)
    cam.rotation_euler = (xyz(target) - cam.location).to_track_quat('-Z', 'Y').to_euler()
    scene.camera = cam
    scene.render.engine = 'BLENDER_WORKBENCH'
    sh = scene.display.shading
    sh.light = 'STUDIO'
    sh.color_type = 'MATERIAL'
    sh.show_cavity = True
    sh.show_shadows = True
    scene.render.resolution_x, scene.render.resolution_y = size
    scene.render.film_transparent = False
    w = bpy.data.worlds.new('w')
    w.color = (.62, .66, .70)
    scene.world = w
    scene.render.filepath = str(HERE / name)
    bpy.ops.render.render(write_still=True, scene=scene.name)


def floor_for(scene, size=9):
    mesh = bpy.data.meshes.new('floor')
    mesh.from_pydata([xyz(v) for v in [(-size, -.02, -size), (size, -.02, -size), (size, -.02, size), (-size, -.02, size)]], [], [(0, 1, 2, 3)])
    mesh.update()
    m = bpy.data.materials.new('floorm')
    m.diffuse_color = (lin(.40), lin(.41), lin(.40), 1)
    mesh.materials.append(m)
    o = bpy.data.objects.new('floor', mesh)
    scene.collection.objects.link(o)


def main():
    args = sys.argv[sys.argv.index('--') + 1:] if '--' in sys.argv else []
    which = [a for a in args if not a.startswith('--')] or ['all']
    jobs = {'cask': machines.cask, 'transporter': machines.transporter}
    scenes = []
    for name, fn in jobs.items():
        if 'all' not in which and name not in which:
            continue
        b = kit.Builder(name)
        kit.use(b)
        fn()
        sc = to_scene(b)
        scenes.append(sc)
        print(name, 'faces', export(sc, name + '.json'))
        if '--no-render' in args:
            continue
        floor_for(sc)
        if name == 'cask':
            render(sc, 'preview_cask_front.png', (7.5, 3.6, 8.5), (0, 2.7, 0), 40, (1000, 1200))
            render(sc, 'preview_cask_top.png', (3.4, 9.0, 4.2), (0, 5.4, 0), 40, (1200, 900))
        else:
            # the transporter, with a stand-in cask cylinder so the proportions read
            import math
            from mathutils import Matrix
            cy = bpy.data.meshes.new('standin')
            n = 40
            vs = [(1.5 * math.cos(i * math.tau / n), y, 1.5 * math.sin(i * math.tau / n)) for y in (1.5, 7.0) for i in range(n)]
            fs = [(i, (i + 1) % n, (i + 1) % n + n, i + n) for i in range(n)] + [tuple(range(n - 1, -1, -1)), tuple(range(n, 2 * n))]
            cy.from_pydata([xyz(v) for v in vs], [], fs)
            cy.update()
            m = bpy.data.materials.new('standinm')
            m.diffuse_color = (lin(.58), lin(.59), lin(.57), 1)
            cy.materials.append(m)
            o = bpy.data.objects.new('standin', cy)
            sc.collection.objects.link(o)
            render(sc, 'preview_transporter_front.png', (17.0, 7.5, 14.0), (0, 4.2, 0), 34)
            render(sc, 'preview_transporter_rear.png', (-16.0, 7.5, -14.0), (0, 4.2, 0), 34)
            render(sc, 'preview_transporter_side.png', (0.0, 4.5, 21.0), (0, 4.2, 0), 36)
    bpy.data.libraries.write(str(HERE / 'cask.blend'), set(scenes), fake_user=True)


main()
