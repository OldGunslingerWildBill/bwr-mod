"""Blender-authored Lube Oil Pipe Monitor: the Pipe Process Monitor's instrument enclosure on the lube oil pipe's small bore (a brown spool
between the oil pipe's own flanges, radius 4.5/16, with a pressure gauge and a thermowell). Adapted from art/models/pipe_monitor/build_models.py. Run headless:

    blender.exe --background --factory-startup --python art/models/lube_oil_pipe_monitor/build_models.py

Writes lube_oil_pipe_monitor.json and lube_oil_pipe_monitor_alarm.json (mesh and UV data for tools-export-lube-oil-pipe-monitor.py)
and lube_oil_pipe_monitor.blend (the editable scenes). One unit is one block; game coordinates are X right, Y up, Z south; the line runs along Z with
the enclosure on top (the blockstate turns it for the other axes). The flanges sit on the block faces and match the Lube Oil Pipe's port flange
(the Lube Oil Valve's too: radius 4.5/16, 1.5/16 thick, four studs).
"""
import json
import math
from pathlib import Path

import bmesh
import bpy
from mathutils import Vector

OUT = Path(__file__).resolve().parent
SCENES = []


def xyz(p):
    return Vector((p[0], -p[2], p[1]))


def game(p):
    return (p[0], p[2], -p[1])


def material(name, rgb, metal=0.0):
    m = bpy.data.materials.new('Oil pipe monitor | ' + name)
    m.diffuse_color = (*rgb, 1)
    m.use_nodes = True
    bsdf = next(n for n in m.node_tree.nodes if n.bl_idname == 'ShaderNodeBsdfPrincipled')
    bsdf.inputs['Base Color'].default_value = (*rgb, 1)
    bsdf.inputs['Metallic'].default_value = metal
    bsdf.inputs['Roughness'].default_value = 0.32
    return m


STEEL = material('machined steel', (.48, .55, .59), .65)
PIPE = material('oil pipe paint', (0x6F / 255, 0x4A / 255, 0x2E / 255), .0)   # the oil pipe's default brown
FLANGE = material('flange steel', (.80, .80, .82), .65)
GAUGE = material('gauge face', (.92, .92, .88))
TEXTURES = {'oil pipe paint': 'bwr:block/pipes/painted_steel', 'flange steel': 'bwr:block/pipes/flange_steel'}
BODY = material('pipe steel', (.24, .29, .32), .6)
DARK = material('gasket', (.022, .028, .033))
BLUE = material('motor blue', (.015, .28, .55))
TEAL = material('water band', (.025, .45, .32))
CONCRETE = material('wall frame', (.42, .43, .44))
LEAD = material('lead shield', (.30, .32, .38), .35)
ENCL = material('instrument enclosure', (.34, .40, .36), .5)
GLASS = material('display window', (.02, .09, .10))
LAMP_DARK = material('lamp unlit', (.12, .02, .02))
LAMP_RED = material('lamp alarm', (1.0, .06, .04))
LAMP_GREEN = material('lamp ok', (.05, .75, .12))
BAND = material('strap', (.62, .64, .66), .7)


def mesh_object(scene, name, vs, fs, mat):
    mesh = bpy.data.meshes.new(name)
    mesh.from_pydata([xyz(p) for p in vs], [], fs)
    mesh.update()
    bm = bmesh.new()
    bm.from_mesh(mesh)
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    bm.to_mesh(mesh)
    bm.free()
    uv = mesh.uv_layers.new(name='Material UV')
    for loop in uv.data:
        loop.uv = (.5, .5)
    o = bpy.data.objects.new(name, mesh)
    scene.collection.objects.link(o)
    mesh.materials.append(mat)
    return o


def basis(axis):
    d = Vector(axis).normalized()
    a = d.cross(Vector((0, 1, 0)) if abs(d.y) < .9 else Vector((1, 0, 0))).normalized()
    return d, a, d.cross(a).normalized()


def sleeve(scene, name, a, b, outer, inner, mat, segments=20):
    """Hollow spool with annular end faces; no plug in its bore. inner = 0 makes it a solid cylinder."""
    a, b = Vector(a), Vector(b)
    d, u, v = basis(b - a)
    if inner <= 0:
        vs = [tuple(p + outer * (math.cos(t * math.tau / segments) * u + math.sin(t * math.tau / segments) * v))
              for p in (a, b) for t in range(segments)]
        fs = [tuple(range(segments - 1, -1, -1)), tuple(range(segments, 2 * segments))]
        fs += [(i, (i + 1) % segments, (i + 1) % segments + segments, i + segments) for i in range(segments)]
        return mesh_object(scene, name, vs, fs, mat)
    rings = [(a, outer), (b, outer), (b, inner), (a, inner)]
    vs = [tuple(p + radius * (math.cos(t * math.tau / segments) * u + math.sin(t * math.tau / segments) * v))
          for p, radius in rings for t in range(segments)]
    fs = [(r * segments + t, r * segments + (t + 1) % segments, ((r + 1) % 4) * segments + (t + 1) % segments, ((r + 1) % 4) * segments + t)
          for r in range(4) for t in range(segments)]
    return mesh_object(scene, name, vs, fs, mat)


def bolt(scene, name, a, b, radius=.025):
    a, b = Vector(a), Vector(b)
    d, u, v = basis(b - a)
    n = 6
    vs = [tuple(p + radius * (math.cos(t * math.tau / n) * u + math.sin(t * math.tau / n) * v)) for p in (a, b) for t in range(n)]
    fs = [tuple(range(n - 1, -1, -1)), tuple(range(n, 2 * n))]
    fs += [(i, (i + 1) % n, (i + 1) % n + n, i + n) for i in range(n)]
    return mesh_object(scene, name, vs, fs, STEEL)


def flange(scene, name, endpoint, outward, radius=.28125, bolts=4, inner=.13):
    p = Vector(endpoint)
    d, u, v = basis(outward)
    sleeve(scene, name + ' flange', p - d * .094, p - d * .019, radius, inner, FLANGE)
    sleeve(scene, name + ' gasket', p - d * .019, p, radius * .93, inner, DARK)
    for i in range(bolts):
        c = p + radius * .78 * (math.cos((i + .5) * math.tau / bolts) * u + math.sin((i + .5) * math.tau / bolts) * v)
        bolt(scene, name + ' stud ' + str(i), c - d * .125, c - d * .014, .026)


def box(scene, name, lo, hi, mat):
    x0, y0, z0 = lo
    x1, y1, z1 = hi
    vs = [(x0, y0, z0), (x1, y0, z0), (x1, y1, z0), (x0, y1, z0), (x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1)]
    fs = [(0, 3, 2, 1), (4, 5, 6, 7), (0, 1, 5, 4), (3, 7, 6, 2), (0, 4, 7, 3), (1, 2, 6, 5)]
    return mesh_object(scene, name, vs, fs, mat)


def new_scene(name):
    scene = bpy.data.scenes.new(name)
    SCENES.append(scene)
    return scene


def srgb(x):
    return 12.92 * x if x <= .0031308 else 1.055 * x ** (1 / 2.4) - .055


def export_scene(scene, filename, meta):
    faces, boxes, mats = [], [], {}
    for o in scene.objects:
        if o.type != 'MESH':
            continue
        me = o.data  # plain meshes at the origin: nothing to evaluate
        me.calc_loop_triangles()
        points = [game(o.matrix_world @ v.co) for v in me.vertices]
        boxes.append([min(p[a] for p in points) for a in range(3)] + [max(p[a] for p in points) for a in range(3)])
        uv = me.uv_layers.active
        for t in me.loop_triangles:
            m = me.materials[t.material_index]
            key = m.name
            if key not in mats:
                bsdf = next((n for n in m.node_tree.nodes if n.bl_idname == 'ShaderNodeBsdfPrincipled'), None) if m.node_tree else None
                rgb = list(bsdf.inputs['Base Color'].default_value[:3]) if bsdf else list(m.diffuse_color[:3])
                textured = key.split(' | ')[-1] in TEXTURES   # the textured paint and steel colours are already the sRGB values the pipe and valve use
                mats[key] = {'color': list(rgb) if textured else [srgb(x) for x in rgb], 'texture': TEXTURES.get(key.split(' | ')[-1], 'minecraft:block/white_concrete'), 'tint': -1}
            vs = [list(points[i]) + list(uv.data[loop].uv if uv else (.5, .5)) for i, loop in zip(t.vertices, t.loops)]
            if (Vector(vs[1][:3]) - Vector(vs[0][:3])).cross(Vector(vs[2][:3]) - Vector(vs[0][:3])).length > 1e-10:
                faces.append({'vertices': vs, 'material': key, 'part': o.name})
    (OUT / filename).write_text(json.dumps(dict(meta, faces=faces, boxes=boxes, materials=mats), separators=(',', ':')), encoding='utf-8')
    print(filename, len(faces), 'triangles')



def conduit(scene, name, pts, radius=.014):
    for i in range(len(pts) - 1):
        bolt(scene, name + ' ' + str(i), pts[i], pts[i + 1], radius)


def build(alarm):
    scene = new_scene('BWR | lube oil pipe monitor' + (' (alarm)' if alarm else ''))
    # the spool: the oil pipe's bore (radius 2.5/16) the full block, a slightly fatter barrel between the flanges
    sleeve(scene, 'oil bore', (.5, .5, 0), (.5, .5, 1), .156, .12, PIPE)
    sleeve(scene, 'spool barrel', (.5, .5, .2), (.5, .5, .8), .19, .12, PIPE)
    for z, d in ((0, (0, 0, -1)), (1, (0, 0, 1))):
        flange(scene, 'oil connection', (.5, .5, z), d)
    # two straps hold the enclosure's saddle on the barrel
    for z in (.36, .64):
        sleeve(scene, 'strap', (.5, .5, z - .016), (.5, .5, z + .016), .205, .19, BAND)
    # the instrument enclosure on a saddle on top
    box(scene, 'saddle', (.43, .675, .42), (.57, .70, .58), STEEL)
    box(scene, 'enclosure', (.37, .70, .38), (.63, .87, .62), ENCL)
    box(scene, 'enclosure lid rim', (.36, .84, .37), (.64, .87, .63), STEEL)
    for lo, hi in ((.362, .37), (.63, .638)):  # the same fittings on both side faces of the enclosure
        box(scene, 'display window', (lo, .745, .41), (hi, .815, .59), GLASS)
        box(scene, 'lamp alarm', (lo, .712, .405), (hi, .738, .445), LAMP_RED if alarm else LAMP_DARK)
        box(scene, 'lamp ok', (lo, .712, .555), (hi, .738, .595), LAMP_GREEN)
    for x in (.40, .60):
        for z in (.40, .60):
            bolt(scene, 'lid screw', (x, .87, z), (x, .882, z), .012)
    sleeve(scene, 'cable gland', (.5, .87, .5), (.5, .905, .5), .026, 0, STEEL)
    # the pressure gauge on the east side: a stub into the barrel and a round dial
    sleeve(scene, 'gauge stub', (.5 + .17, .5, .5), (.5 + .24, .5, .5), .018, 0, STEEL)
    sleeve(scene, 'gauge case', (.5 + .24, .5, .5), (.5 + .30, .5, .5), .075, 0, STEEL)
    sleeve(scene, 'gauge face', (.5 + .30, .5, .5), (.5 + .303, .5, .5), .062, 0, GAUGE)
    box(scene, 'gauge needle', (.5 + .303, .495, .5 - .003), (.5 + .306, .56, .5 + .003), LAMP_DARK)
    # the thermowell on the west side: a boss in the barrel and the sensor head
    sleeve(scene, 'thermowell boss', (.5 - .17, .5, .5), (.5 - .22, .5, .5), .03, 0, STEEL)
    sleeve(scene, 'thermowell head', (.5 - .22, .5, .5), (.5 - .27, .5, .5), .045, 0, BAND)
    return scene


build(False)
export_scene(SCENES[-1], 'lube_oil_pipe_monitor.json', {'size': [1, 1, 1], 'controller': [0, 0, 0], 'ports': []})
build(True)
export_scene(SCENES[-1], 'lube_oil_pipe_monitor_alarm.json', {'size': [1, 1, 1], 'controller': [0, 0, 0], 'ports': []})
bpy.ops.wm.save_as_mainfile(filepath=str(OUT / 'lube_oil_pipe_monitor.blend'))
print('Saved the editable Blender scene and exported its meshes.')
