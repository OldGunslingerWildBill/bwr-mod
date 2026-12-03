"""Blender-authored cask transporter (a tracked vertical cask transporter). Run headless:

    "C:/Program Files (x86)/Steam/steamapps/common/Blender/blender.exe" --background --python art/models/cask/build_transporter.py

Writes transporter.json (for tools-export-cask.py) and a review render. Game coordinates, one unit is one metre: origin on the ground at the middle,
the front (the cab) towards +X, 7 m long (x -3.5..3.5), 4 m wide (z -2..2), the deck 1.4 m up, a lifting gantry round the cask bay (the cask, 3 m across and
5.6 m tall, stands in the middle on the deck).
"""
import json
import math
import sys
from pathlib import Path

import bpy
from mathutils import Vector

OUT = Path(__file__).resolve().parent
SCENE = bpy.data.scenes.new('BWR | transporter')


def xyz(p):
    return Vector((p[0], -p[2], p[1]))


def game(p):
    return (p[0], p[2], -p[1])


def lin(c):
    c = c / 255.0
    return c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4


def material(name, rgb):
    m = bpy.data.materials.new('Transporter | ' + name)
    m.diffuse_color = (*(lin(c) for c in rgb), 1)
    return m


YELLOW = material('machinery yellow', (226, 168, 22))
YELLOW_D = material('yellow shade', (196, 140, 14))
TRACK = material('track black', (30, 32, 34))
STEEL = material('steel', (96, 102, 108))
STEEL_D = material('steel dark', (52, 56, 60))
GLASS = material('cab glass', (30, 62, 74))
RED = material('beacon', (210, 40, 24))
GREY = material('concrete grey', (140, 143, 141))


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


BOX_FACES = [(0, 3, 2, 1), (4, 5, 6, 7), (0, 1, 5, 4), (1, 2, 6, 5), (2, 3, 7, 6), (3, 0, 4, 7)]


def box(name, lo, hi, mat):
    x0, x1 = sorted((lo[0], hi[0]))
    y0, y1 = sorted((lo[1], hi[1]))
    z0, z1 = sorted((lo[2], hi[2]))
    vs = [(x0, y0, z0), (x1, y0, z0), (x1, y1, z0), (x0, y1, z0), (x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1)]
    return mesh_object(name, vs, BOX_FACES, mat)


def cyl_z(name, cx, cy, r, z0, z1, mat, n=20):
    """A cylinder with its axis along z (a track roller or a drive sprocket)."""
    vs = [(cx + r * math.cos(i * math.tau / n), cy + r * math.sin(i * math.tau / n), z) for z in (z0, z1) for i in range(n)]
    fs = [tuple(range(n - 1, -1, -1)), tuple(range(n, 2 * n))] + [(i, (i + 1) % n, (i + 1) % n + n, i + n) for i in range(n)]
    return mesh_object(name, vs, fs, mat)


def cyl_y(name, cx, cz, r, y0, y1, mat, n=16):
    vs = [(cx + r * math.cos(i * math.tau / n), y, cz + r * math.sin(i * math.tau / n)) for y in (y0, y1) for i in range(n)]
    fs = [tuple(range(n - 1, -1, -1)), tuple(range(n, 2 * n))] + [(i, (i + 1) % n, (i + 1) % n + n, i + n) for i in range(n)]
    return mesh_object(name, vs, fs, mat)


def build():
    # two crawler tracks, each a belt of 0.8 m width between rounded ends
    for side in (-1, 1):
        z0, z1 = (1.15, 1.95) if side > 0 else (-1.95, -1.15)
        box('track belt', (-3.0, 0.0, z0), (3.0, 1.1, z1), TRACK)
        cyl_z('track front', 3.0, 0.55, 0.55, z0, z1, TRACK)
        cyl_z('track rear', -3.0, 0.55, 0.55, z0, z1, TRACK)
        for k in range(-2, 3):
            cyl_z('road wheel', k * 1.2, 0.55, 0.36, z0 - 0.05 if side < 0 else z0 + 0.05, z1 + 0.05 if side > 0 else z1 - 0.05, STEEL_D, 14)
        box('track guard', (-3.4, 1.1, z0 - 0.05), (3.4, 1.22, z1 + 0.05), YELLOW_D)
    # the chassis and the deck
    box('chassis beam', (-3.3, 0.75, -1.15), (3.3, 1.25, 1.15), YELLOW)
    box('deck', (-3.3, 1.25, -1.9), (3.3, 1.4, 1.9), STEEL)
    box('deck edge', (-3.35, 1.2, -1.95), (3.35, 1.25, 1.95), YELLOW_D)
    # the lifting gantry round the cask bay: four posts, two cross beams and two side beams
    for sx in (-1, 1):
        for sz in (-1, 1):
            box('gantry post', (sx * 2.0 - 0.2, 1.4, sz * 1.8 - 0.2), (sx * 2.0 + 0.2, 6.45, sz * 1.8 + 0.2), YELLOW)
            box('gantry foot', (sx * 2.0 - 0.3, 1.4, sz * 1.8 - 0.3), (sx * 2.0 + 0.3, 1.7, sz * 1.8 + 0.3), STEEL_D)
        box('gantry cross beam', (sx * 2.0 - 0.22, 6.2, -2.0), (sx * 2.0 + 0.22, 6.6, 2.0), YELLOW)
    for sz in (-1, 1):
        box('gantry side beam', (-2.2, 6.2, sz * 1.8 - 0.2), (2.2, 6.6, sz * 1.8 + 0.2), YELLOW)
        box('gantry brace', (-2.0, 4.0, sz * 1.8 - 0.07), (2.0, 4.18, sz * 1.8 + 0.07), YELLOW_D)
    for sx in (-1, 1):
        # the lifting jaws that cradle the cask at its lugs' height
        box('guide pad', (sx * 1.62 - 0.1, 2.4, -0.4), (sx * 1.62 + 0.1, 3.0, 0.4), STEEL_D)
    # the cab at the front
    box('cab', (2.55, 1.4, -1.0), (3.35, 3.2, 1.0), YELLOW)
    box('cab roof', (2.5, 3.2, -1.1), (3.4, 3.3, 1.1), YELLOW_D)
    box('cab window', (3.36, 1.9, -0.8), (3.38, 3.0, 0.8), GLASS)
    box('cab side window', (2.7, 1.9, 1.01), (3.2, 3.0, 1.03), GLASS)
    box('cab side window', (2.7, 1.9, -1.03), (3.2, 3.0, -1.01), GLASS)
    # engine bay behind, an exhaust stack, a beacon
    box('engine bay', (-3.2, 1.4, -1.2), (-2.3, 2.6, 1.2), YELLOW)
    cyl_y('exhaust', -2.9, -0.8, 0.12, 2.6, 3.8, STEEL_D)
    box('beacon', (2.9, 3.3, -0.1), (3.1, 3.55, 0.1), RED)
    box('handrail', (-2.3, 1.4, 1.85), (2.3, 1.45, 1.9), STEEL)


def export():
    faces, mats, boxes = [], {}, []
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
    (OUT / 'transporter.json').write_text(json.dumps({'faces': faces, 'boxes': boxes, 'materials': mats}, separators=(',', ':')), encoding='utf-8')
    return len(faces)


def render(name, eye, target, lens=35):
    cam = bpy.data.objects.new('cam', bpy.data.cameras.new('cam'))
    SCENE.collection.objects.link(cam)
    cam.data.lens = lens
    cam.location = xyz(eye)
    cam.rotation_euler = (xyz(target) - cam.location).to_track_quat('-Z', 'Y').to_euler()
    SCENE.camera = cam
    SCENE.render.engine = 'BLENDER_WORKBENCH'
    SCENE.display.shading.light = 'STUDIO'
    SCENE.display.shading.color_type = 'MATERIAL'
    SCENE.render.resolution_x = 1400
    SCENE.render.resolution_y = 900
    SCENE.render.filepath = str(OUT / name)
    bpy.ops.render.render(write_still=True, scene=SCENE.name)


build()
print('transporter faces', export())
if '--no-render' not in sys.argv:
    box('review floor', (-8, -0.2, -8), (8, 0, 8), GREY)
    # the cask standing on it, for scale (a plain cylinder here; the game draws the real model)
    cyl_y('review cask', 0.0, 0.0, 1.5, 1.4, 6.0, GREY, 32)
    render('transporter-review.png', (11.5, 5.5, 9.5), (0, 2.8, 0), 36)
