"""Blender-authored Pipe Process Monitor (inline water spool with a strap-on gamma detector and a small instrument enclosure). Run headless:

    blender.exe --background --python art/models/pipe_monitor/build_models.py

Writes pipe_process_monitor.json and pipe_process_monitor_alarm.json (mesh and UV data for tools-export-pipe-monitor.py)
and pipe_monitor.blend (the editable scenes). One unit is one block; game coordinates are X right, Y up, Z south.
The pipe flanges sit on the block faces and match the round High-Pressure Water Pipe exactly (centre 0.5, 0.5).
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
    m = bpy.data.materials.new('Pipe monitor | ' + name)
    m.diffuse_color = (*rgb, 1)
    m.use_nodes = True
    bsdf = next(n for n in m.node_tree.nodes if n.bl_idname == 'ShaderNodeBsdfPrincipled')
    bsdf.inputs['Base Color'].default_value = (*rgb, 1)
    bsdf.inputs['Metallic'].default_value = metal
    bsdf.inputs['Roughness'].default_value = 0.32
    return m


STEEL = material('machined steel', (.48, .55, .59), .65)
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


def flange(scene, name, endpoint, outward, radius=.31, bolts=8):
    p = Vector(endpoint)
    d, u, v = basis(outward)
    sleeve(scene, name + ' flange', p - d * .12, p - d * .025, radius, .205, STEEL)
    sleeve(scene, name + ' gasket', p - d * .025, p, radius * .93, .205, DARK)
    for i in range(bolts):
        c = p + radius * .81 * (math.cos(i * math.tau / bolts) * u + math.sin(i * math.tau / bolts) * v)
        bolt(scene, name + ' stud ' + str(i), c - d * .14, c - d * .018, .026)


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
                mats[key] = {'color': [srgb(x) for x in rgb], 'texture': 'minecraft:block/white_concrete', 'tint': -1}
            vs = [list(points[i]) + list(uv.data[loop].uv if uv else (.5, .5)) for i, loop in zip(t.vertices, t.loops)]
            if (Vector(vs[1][:3]) - Vector(vs[0][:3])).cross(Vector(vs[2][:3]) - Vector(vs[0][:3])).length > 1e-10:
                faces.append({'vertices': vs, 'material': key, 'part': o.name})
    (OUT / filename).write_text(json.dumps(dict(meta, faces=faces, boxes=boxes, materials=mats), separators=(',', ':')), encoding='utf-8')
    print(filename, len(faces), 'triangles')



def conduit(scene, name, pts, radius=.014):
    for i in range(len(pts) - 1):
        bolt(scene, name + ' ' + str(i), pts[i], pts[i + 1], radius)


def build(alarm):
    scene = new_scene('BWR | pipe process monitor' + (' (alarm)' if alarm else ''))
    # the spool: water bore the full block, flanges on both faces exactly like the motor-operated valve
    sleeve(scene, 'water bore', (.5, .5, 0), (.5, .5, 1), .225, .19, BODY)
    sleeve(scene, 'spool barrel', (.5, .5, .2), (.5, .5, .8), .26, .19, BODY)
    for z, d in ((0, (0, 0, -1)), (1, (0, 0, 1))):
        flange(scene, 'water connection', (.5, .5, z), d, radius=.31, bolts=8)
    # two stainless straps clamp the detector shield and the saddle to the barrel
    for z in (.34, .66):
        sleeve(scene, 'strap', (.5, .5, z - .018), (.5, .5, z + .018), .285, .26, BAND)
        box(scene, 'strap lug', (.5 + .26, .5 - .035, z - .018), (.5 + .30, .5 + .035, z + .018), BAND)
    # strap-on gamma detector in a lead shield, alongside the barrel (the N-16 type monitor sits next to the line)
    sleeve(scene, 'lead shield', (.5 + .295, .5, .27), (.5 + .295, .5, .73), .105, 0, LEAD)
    for z in (.27, .73):
        sleeve(scene, 'shield end cap', (.5 + .295, .5, z - .012 if z < .5 else z), (.5 + .295, .5, z if z < .5 else z + .012), .085, 0, STEEL)
    sleeve(scene, 'shield band', (.5 + .295, .5, .47), (.5 + .295, .5, .53), .112, 0, BAND)
    # the instrument enclosure on a saddle on top: a surface RTD pad under it, conduit to the detector
    box(scene, 'saddle', (.4, .715, .38), (.6, .745, .62), STEEL)
    box(scene, 'enclosure', (.33, .745, .36), (.67, .93, .64), ENCL)
    box(scene, 'enclosure lid rim', (.32, .90, .35), (.68, .93, .65), STEEL)
    for sx, lo, hi in ((.33, .322, .33), (.67, .67, .678)):  # the same fittings on both side faces of the enclosure
        box(scene, 'display window', (lo, .79, .40), (hi, .87, .60), GLASS)
        box(scene, 'lamp radiation', (lo, .755, .405), (hi, .785, .44), LAMP_RED if alarm else LAMP_DARK)
        box(scene, 'lamp ok', (lo, .755, .56), (hi, .785, .595), LAMP_GREEN)
    for x in (.36, .64):
        for z in (.38, .62):
            bolt(scene, 'lid screw', (x, .93, z), (x, .945, z), .014)
    sleeve(scene, 'cable gland', (.5, .93, .5), (.5, .97, .5), .03, 0, STEEL)
    # conduit from the enclosure side down to the detector, and a thermowell stub into the line
    conduit(scene, 'conduit', [(.67, .77, .5), (.75, .77, .5), (.795, .72, .5), (.795, .62, .5)], .016)
    sleeve(scene, 'thermowell boss', (.5, .725, .5), (.5, .76, .5), .05, 0, STEEL)
    return scene


build(False)
export_scene(SCENES[-1], 'pipe_process_monitor.json', {'size': [1, 1, 1], 'controller': [0, 0, 0], 'ports': []})
build(True)
export_scene(SCENES[-1], 'pipe_process_monitor_alarm.json', {'size': [1, 1, 1], 'controller': [0, 0, 0], 'ports': []})
bpy.ops.wm.save_as_mainfile(filepath=str(OUT / 'pipe_monitor.blend'))
print('Saved the editable Blender scene and exported its meshes.')
