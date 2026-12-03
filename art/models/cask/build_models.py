"""Blender-authored dry storage cask. Run headless:

    "C:/Program Files (x86)/Steam/steamapps/common/Blender/blender.exe" --background --python art/models/cask/build_models.py

Writes cask.json (mesh and UV data for tools-export-cask.py) and a review render. Game coordinates, one unit is one block (one metre).
The cask is a ventilated concrete overpack standing on the middle of its 3 x 3 m footprint: axis at x = 0, z = 0, base at y = 0,
body radius 1.5 m up to y = 5.0, a lid layer to y = 5.6 (radius 1.3). Four low inlet vents and four high outlet vents at the middle of each
side, two lifting lugs on the lid, a steel base ring, a data plate and a yellow band.
"""
import json
import math
import sys
from pathlib import Path

import bpy
from mathutils import Vector

OUT = Path(__file__).resolve().parent
SCENE = bpy.data.scenes.new('BWR | cask')


def xyz(p):
    return Vector((p[0], -p[2], p[1]))


def game(p):
    return (p[0], p[2], -p[1])


def lin(c):
    c = c / 255.0
    return c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4


def material(name, rgb):
    m = bpy.data.materials.new('Cask | ' + name)
    m.diffuse_color = (*(lin(c) for c in rgb), 1)
    return m


CONCRETE = material('concrete', (150, 153, 150))
CONCRETE_D = material('concrete dark', (122, 125, 123))
STEEL = material('steel', (88, 94, 100))
STEEL_D = material('steel dark', (48, 52, 56))
GRILLE = material('vent grille', (22, 24, 26))
YELLOW = material('yellow band', (232, 170, 20))
PLATE = material('data plate', (196, 200, 196))


def mesh_object(name, vs, fs, mat):
    mesh = bpy.data.meshes.new(name)
    mesh.from_pydata([xyz(p) for p in vs], [], fs)
    mesh.update()
    uv = mesh.uv_layers.new(name='Material UV')
    for loop in uv.data:
        loop.uv = (.5, .5)
    o = bpy.data.objects.new(name, mesh)
    SCENE.collection.objects.link(o)
    mesh.materials.append(mat)
    return o


def ring_band(name, y0, y1, r0, r1, mat, n=48):
    """A turned band: radius r0 at y0, r1 at y1, with its top and bottom faces closed."""
    vs = [(r * math.cos(i * math.tau / n), y, r * math.sin(i * math.tau / n)) for y, r in ((y0, r0), (y1, r1)) for i in range(n)]
    vs += [(0, y0, 0), (0, y1, 0)]
    fs = [(i, i + n, (i + 1) % n + n, (i + 1) % n) for i in range(n)]
    fs += [(2 * n, (i + 1) % n, i) for i in range(n)]
    fs += [(2 * n + 1, n + i, n + (i + 1) % n) for i in range(n)]
    return mesh_object(name, vs, fs, mat)


BOX_FACES = [(0, 3, 2, 1), (4, 5, 6, 7), (0, 1, 5, 4), (1, 2, 6, 5), (2, 3, 7, 6), (3, 0, 4, 7)]


def box(name, lo, hi, mat):
    x0, x1 = sorted((lo[0], hi[0]))
    y0, y1 = sorted((lo[1], hi[1]))
    z0, z1 = sorted((lo[2], hi[2]))
    vs = [(x0, y0, z0), (x1, y0, z0), (x1, y1, z0), (x0, y1, z0), (x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1)]
    return mesh_object(name, vs, BOX_FACES, mat)


def build():
    R = 1.5
    ring_band('steel base ring', 0.0, 0.18, R + 0.02, R + 0.02, STEEL_D)
    ring_band('body low', 0.18, 2.4, R, R, CONCRETE)
    ring_band('body mid joint', 2.4, 2.5, R + 0.015, R + 0.015, CONCRETE_D)
    ring_band('body high', 2.5, 5.0, R, R, CONCRETE)
    ring_band('yellow band', 3.15, 3.35, R + 0.012, R + 0.012, YELLOW)
    ring_band('top shoulder', 5.0, 5.02, R, 1.32, STEEL_D)
    ring_band('lid', 5.02, 5.6, 1.3, 1.3, STEEL)
    ring_band('lid cap', 5.6, 5.6, 1.3, 1.25, STEEL_D)
    for k in range(4):
        a = k * math.pi / 2
        c, s = math.cos(a), math.sin(a)

        def at(u, y, v):
            # u along the outward normal of side k, v across it
            return (c * u - s * v, y, s * u + c * v)

        for y0, y1, tag in ((0.18, 0.78, 'inlet'), (4.25, 4.85, 'outlet')):
            box(f'{tag} grille {k}', at(R - 0.1, y0, -0.5), at(R + 0.0, y1, 0.5), GRILLE)
            box(f'{tag} frame top {k}', at(R - 0.02, y1, -0.56), at(R + 0.05, y1 + 0.06, 0.56), STEEL_D)
            box(f'{tag} frame bottom {k}', at(R - 0.02, y0 - 0.06, -0.56), at(R + 0.05, y0, 0.56), STEEL_D)
            for v in (-0.56, 0.5):
                box(f'{tag} frame side {k}', at(R - 0.02, y0, v), at(R + 0.05, y1, v + 0.06), STEEL_D)
    for sgn in (-1, 1):
        box('lifting lug', (sgn * 0.5 - 0.06, 5.6, -0.12), (sgn * 0.5 + 0.06, 5.78, 0.12), STEEL_D)
    box('data plate', (R - 0.01, 1.4, -0.25), (R + 0.03, 1.8, 0.25), PLATE)


def export():
    faces, mats = [], {}
    boxes = []
    for o in SCENE.objects:
        me = o.data
        me.calc_loop_triangles()
        pts = [game(o.matrix_world @ v.co) for v in me.vertices]
        boxes.append([min(p[a] for p in pts) for a in range(3)] + [max(p[a] for p in pts) for a in range(3)])
        uv = me.uv_layers.active
        for t in me.loop_triangles:
            m = me.materials[t.material_index]
            if m.name not in mats:
                def srgb(x):
                    return 12.92 * x if x <= .0031308 else 1.055 * x ** (1 / 2.4) - .055
                mats[m.name] = {'color': [srgb(x) for x in m.diffuse_color[:3]], 'texture': 'minecraft:block/white_concrete', 'tint': -1}
            vs = [list(pts[i]) + list(uv.data[l].uv) for i, l in zip(t.vertices, t.loops)]
            if (Vector(vs[1][:3]) - Vector(vs[0][:3])).cross(Vector(vs[2][:3]) - Vector(vs[0][:3])).length > 1e-10:
                faces.append({'vertices': vs, 'material': m.name, 'part': o.name})
    (OUT / 'cask.json').write_text(json.dumps({'faces': faces, 'boxes': boxes, 'materials': mats}, separators=(',', ':')), encoding='utf-8')
    return len(faces)


def render(name, eye, target, lens=35):
    cam = bpy.data.objects.new('cam', bpy.data.cameras.new('cam'))
    SCENE.collection.objects.link(cam)
    cam.data.lens = lens
    cam.location = xyz(eye)
    d = xyz(target) - cam.location
    cam.rotation_euler = d.to_track_quat('-Z', 'Y').to_euler()
    SCENE.camera = cam
    SCENE.render.engine = 'BLENDER_WORKBENCH'
    SCENE.display.shading.light = 'STUDIO'
    SCENE.display.shading.color_type = 'MATERIAL'
    SCENE.render.resolution_x = 900
    SCENE.render.resolution_y = 1100
    SCENE.render.filepath = str(OUT / name)
    bpy.ops.render.render(write_still=True, scene=SCENE.name)


build()
print('cask faces', export())
if '--no-render' not in sys.argv:
    floor = box('review floor', (-4, -0.2, -4), (4, 0, 4), CONCRETE_D)
    render('cask-review.png', (7.5, 3.8, 8.5), (0, 2.6, 0), 40)
