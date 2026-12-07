"""Blender-authored Key Machine (bwr:key_machine): a bench-top key duplicator on a one-block footprint. Run headless:

    blender.exe --background --factory-startup --python art/models/key_machine/build_models.py [-- --preview]

Writes key_machine.json (mesh and UV data for tools-export-key-machine.py) and key_machine.blend (the editable scene);
with --preview it also renders previews/key_machine_{beauty,front,top,back}.png. One unit is one block; game coordinates
are X east, Y up, Z south. The machine's FRONT (carriage, lever, switch) faces NORTH (low Z), as the blockstate's
facing=north with no rotation expects. Everything is inside the block; the machine stands on the block's floor.

What it is (shapes from the common bench duplicator layout; no maker's machine is copied and it carries no name):
a cast base; a motor at the back with a belt guard on one side driving a spindle; on the spindle a cutter wheel under a
yellow guard and, at the other end, a wire deburring brush; a tracer (guide) finger beside the cutter; in front a carriage
on a round bar with two vises, the one under the tracer holding the pattern key and the one under the cutter the blank;
a lever with a ball knob to move the carriage; a chip tray under the cutter; an on/off switch on the base's front.
"""
import json
import math
import sys
from pathlib import Path

import bmesh
import bpy
from mathutils import Vector

OUT = Path(__file__).resolve().parent


def xyz(p):
    return Vector((p[0], -p[2], p[1]))


def game(p):
    return (p[0], p[2], -p[1])


def material(name, rgb, metal=0.0, rough=0.4):
    m = bpy.data.materials.new('Key machine | ' + name)
    m.diffuse_color = (*rgb, 1)
    m.use_nodes = True
    bsdf = next(n for n in m.node_tree.nodes if n.bl_idname == 'ShaderNodeBsdfPrincipled')
    bsdf.inputs['Base Color'].default_value = (*rgb, 1)
    bsdf.inputs['Metallic'].default_value = metal
    bsdf.inputs['Roughness'].default_value = rough
    return m


# linear RGB (the exporter writes them as sRGB)
PAINT = material('body enamel', (.045, .13, .21))          # blue-grey hammertone casting
PAINT_HI = material('body enamel light', (.075, .19, .29))  # top faces of the casting
MOTOR = material('motor grey', (.22, .23, .24), .3)
STEEL = material('machined steel', (.48, .50, .52), .7)
DARK = material('dark steel', (.055, .06, .065), .5)
BLACK = material('black phenolic', (.012, .012, .014))
BRASS = material('brass', (.72, .45, .09), .8)
BRUSH = material('wire brush', (.33, .25, .10), .6)
GUARD = material('guard yellow', (.80, .40, .02))
RED = material('switch red', (.55, .02, .015))
GREEN = material('lamp green', (.03, .50, .08))
TRAY = material('chip tray', (.10, .105, .11), .4)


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


def cyl(scene, name, a, b, radius, mat, segments=12, radius_b=None):
    """Solid cylinder (or cone frustum) from a to b."""
    a, b = Vector(a), Vector(b)
    d, u, v = basis(b - a)
    rb = radius if radius_b is None else radius_b
    vs = [tuple(p + r * (math.cos(t * math.tau / segments) * u + math.sin(t * math.tau / segments) * v))
          for p, r in ((a, radius), (b, rb)) for t in range(segments)]
    fs = [tuple(range(segments - 1, -1, -1)), tuple(range(segments, 2 * segments))]
    fs += [(i, (i + 1) % segments, (i + 1) % segments + segments, i + segments) for i in range(segments)]
    return mesh_object(scene, name, vs, fs, mat)


def box(scene, name, lo, hi, mat):
    x0, y0, z0 = lo
    x1, y1, z1 = hi
    vs = [(x0, y0, z0), (x1, y0, z0), (x1, y1, z0), (x0, y1, z0), (x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1)]
    fs = [(0, 3, 2, 1), (4, 5, 6, 7), (0, 1, 5, 4), (3, 7, 6, 2), (0, 4, 7, 3), (1, 2, 6, 5)]
    return mesh_object(scene, name, vs, fs, mat)


def extrude_x(scene, name, profile, x0, x1, mat):
    """Prism along X from a convex-or-not (z, y) profile; the caps are fans from the first point (keep it star-shaped)."""
    n = len(profile)
    vs = [(x, y, z) for x in (x0, x1) for z, y in profile]
    fs = [tuple(range(n)), tuple(range(2 * n - 1, n - 1, -1))]
    fs += [(i, (i + 1) % n, (i + 1) % n + n, i + n) for i in range(n)]
    return mesh_object(scene, name, vs, fs, mat)


def ball(scene, name, c, r, mat, segments=8, rings=4):
    c = Vector(c)
    vs = [tuple(c + Vector((0, -r, 0)))]
    for k in range(1, rings):
        phi = math.pi * k / rings
        vs += [tuple(c + r * Vector((math.sin(phi) * math.cos(t * math.tau / segments), -math.cos(phi),
                                     math.sin(phi) * math.sin(t * math.tau / segments)))) for t in range(segments)]
    vs.append(tuple(c + Vector((0, r, 0))))
    top = len(vs) - 1
    fs = [(0, 1 + (t + 1) % segments, 1 + t) for t in range(segments)]
    for k in range(rings - 2):
        a, b = 1 + k * segments, 1 + (k + 1) * segments
        fs += [(a + t, a + (t + 1) % segments, b + (t + 1) % segments, b + t) for t in range(segments)]
    a = 1 + (rings - 2) * segments
    fs += [(a + t, a + (t + 1) % segments, top) for t in range(segments)]
    return mesh_object(scene, name, vs, fs, mat)


def arc(cz, cy, r, a0, a1, n):
    """Points (z, y) on a circle in the Z-Y plane; angle 0 is toward the front (low Z), 90 is up."""
    return [(cz - r * math.cos(math.radians(a0 + (a1 - a0) * i / n)), cy + r * math.sin(math.radians(a0 + (a1 - a0) * i / n)))
            for i in range(n + 1)]


def key(scene, name, x_bow, x_tip, y, z_back, cut):
    """A small brass key lying along X, its cut edge toward the cutter (back, high Z)."""
    s = 1 if x_tip > x_bow else -1
    box(scene, name + ' bow', (min(x_bow, x_bow + s * .07), y, z_back - .07), (max(x_bow, x_bow + s * .07), y + .012, z_back + .008), BRASS)
    x0, x1 = x_bow + s * .07, x_tip
    box(scene, name + ' blade', (min(x0, x1), y, z_back - .045), (max(x0, x1), y + .012, z_back - .012 if cut else z_back), BRASS)
    if cut:  # the bitting: teeth of different heights left standing on the cut edge
        w = (x1 - x0) / 5
        for i, h in enumerate((.010, .004, .012, .006, .012)):
            a, b = x0 + i * w, x0 + (i + 1) * w
            box(scene, name + ' tooth', (min(a, b), y, z_back - .012), (max(a, b), y + .012, z_back - .012 + h), BRASS)


SPINDLE = (.30, .40)   # spindle axis: y, z
MOTOR_AXIS = (.30, .70)
CUTTER_X = .665
TRACER_X = .345


def build():
    scene = bpy.data.scenes.new('BWR | key machine')
    sy, sz = SPINDLE
    my, mz = MOTOR_AXIS

    # --- base casting ---
    box(scene, 'base plinth', (.06, 0, .14), (.94, .03, .90), DARK)
    box(scene, 'base', (.08, .03, .16), (.92, .10, .88), PAINT)

    # --- motor at the back ---
    box(scene, 'motor cradle', (.28, .10, .60), (.64, my - .08, .80), PAINT)
    cyl(scene, 'motor', (.24, my, mz), (.68, my, mz), .125, MOTOR, 16)
    for x0, x1 in ((.205, .24), (.68, .715)):
        cyl(scene, 'motor end bell', (x0, my, mz), (x1, my, mz), .105, DARK, 16)
    for x in (.30, .40, .50, .60):
        cyl(scene, 'motor band', (x, my, mz), (x + .014, my, mz), .131, DARK, 16)
    box(scene, 'motor terminal box', (.38, my + .115, mz - .05), (.54, my + .16, mz + .05), DARK)
    cyl(scene, 'motor shaft', (.715, my, mz), (.76, my, mz), .02, STEEL, 8)

    # --- belt guard on the +X side, from the motor shaft forward to the spindle ---
    r = .078
    stadium = arc(sz, sy, r, -90, 90, 6)[::-1] + [(z, y) for z, y in arc(mz, my, r, 90, 270, 6)][::-1]
    extrude_x(scene, 'belt guard', stadium, .755, .82, PAINT)
    for z in (sz, mz):
        cyl(scene, 'belt guard boss', (.82, sy, z), (.828, sy, z), .03, STEEL, 8)

    # --- spindle: column with the bearing housing, shaft, cutter, guard, brush ---
    box(scene, 'spindle column', (.43, .10, .335), (.57, sy - .02, .465), PAINT)
    cyl(scene, 'bearing housing', (.40, sy, sz), (.60, sy, sz), .055, PAINT_HI, 12)
    cyl(scene, 'spindle shaft', (.15, sy, sz), (.755, sy, sz), .017, STEEL, 8)
    cyl(scene, 'cutter hub', (CUTTER_X - .026, sy, sz), (CUTTER_X + .026, sy, sz), .034, DARK, 10)
    cyl(scene, 'cutter wheel', (CUTTER_X - .009, sy, sz), (CUTTER_X + .009, sy, sz), .10, STEEL, 16)
    # guard: a hood over the top and back of the cutter, open at the front-bottom where the key meets it
    outer, inner = arc(sz, sy, .13, 55, 235, 9), arc(sz, sy, .113, 55, 235, 9)
    for i in range(9):  # one closed segment per step keeps every cap convex
        extrude_x(scene, 'cutter guard', [outer[i], outer[i + 1], inner[i + 1], inner[i]], CUTTER_X - .04, CUTTER_X + .04, GUARD)
    extrude_x(scene, 'cutter guard cheek', [(sz, sy)] + outer, CUTTER_X + .04, CUTTER_X + .048, GUARD)
    cyl(scene, 'brush hub', (.165, sy, sz), (.235, sy, sz), .03, DARK, 10)
    cyl(scene, 'wire brush', (.175, sy, sz), (.225, sy, sz), .07, BRUSH, 14)

    # --- tracer (guide): an arm on the column and a finger at the cutter's height and reach ---
    box(scene, 'tracer arm', (TRACER_X - .02, sy + .03, sz - .10), (.43, sy + .065, sz - .04), PAINT_HI)
    box(scene, 'tracer finger', (TRACER_X - .008, sy - .02, sz - .096), (TRACER_X + .008, sy + .03, sz - .066), STEEL)
    cyl(scene, 'tracer adjuster', (TRACER_X, sy + .048, sz - .13), (TRACER_X, sy + .048, sz - .10), .02, BLACK, 8)

    # --- carriage on its round bar in front ---
    by, bz = .175, .225
    for x0, x1 in ((.10, .15), (.85, .90)):
        box(scene, 'bar support', (x0, .10, bz - .045), (x1, by + .04, bz + .045), PAINT)
    cyl(scene, 'carriage bar', (.11, by, bz), (.89, by, bz), .022, STEEL, 10)
    box(scene, 'carriage', (.25, by - .04, bz - .055), (.765, by + .045, bz + .06), DARK)
    ky = sy - .012                     # the keys lie at the cutter's centre height
    kz = sz - .10                     # their cut edge at the cutter's front
    for name, xc, cut in (('pattern', TRACER_X, True), ('blank', CUTTER_X, False)):
        x0, x1 = xc - .055, xc + .055
        box(scene, name + ' vise lower jaw', (x0, by + .045, bz - .05), (x1, ky, kz - .012), STEEL)
        box(scene, name + ' vise upper jaw', (x0, ky + .012, bz - .05), (x1, ky + .045, kz - .012), STEEL)
        cyl(scene, name + ' vise screw', (xc, ky + .045, bz), (xc, ky + .067, bz), .014, DARK, 8)
        box(scene, name + ' vise wing', (xc - .045, ky + .067, bz - .012), (xc + .045, ky + .087, bz + .012), BLACK)
        key(scene, name + ' key', x0 - .075, x1 + .015, ky, kz, cut)

    # --- lever with a ball knob ---
    a, b = Vector((.505, by + .01, bz - .05)), Vector((.505, by + .115, .075))
    cyl(scene, 'lever', a, b, .013, STEEL, 8)
    ball(scene, 'lever knob', b, .036, BLACK)

    # --- chip tray under the cutter, with brass swarf ---
    tx0, tx1, tz0, tz1 = .59, .745, .29, .50
    box(scene, 'chip tray floor', (tx0, .10, tz0), (tx1, .108, tz1), TRAY)
    for lo, hi in (((tx0, .10, tz0), (tx1, .14, tz0 + .008)), ((tx0, .10, tz1 - .008), (tx1, .14, tz1)),
                   ((tx0, .10, tz0), (tx0 + .008, .14, tz1)), ((tx1 - .008, .10, tz0), (tx1, .14, tz1))):
        box(scene, 'chip tray wall', lo, hi, TRAY)
    for x, z, w in ((.63, .37, .022), (.675, .41, .028), (.655, .33, .016), (.70, .36, .018), (.62, .44, .016), (.705, .45, .014)):
        box(scene, 'brass chips', (x - w / 2, .108, z - w / 2), (x + w / 2, .115, z + w / 2), BRASS)

    # --- on/off switch on the base's front ---
    box(scene, 'switch plate', (.15, .035, .152), (.29, .09, .16), BLACK)
    box(scene, 'switch rocker', (.17, .045, .144), (.215, .08, .152), RED)
    cyl(scene, 'switch lamp', (.255, .0625, .145), (.255, .0625, .152), .013, GREEN, 8)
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
            key_ = m.name
            if key_ not in mats:
                bsdf = next((n for n in m.node_tree.nodes if n.bl_idname == 'ShaderNodeBsdfPrincipled'), None) if m.node_tree else None
                rgb = list(bsdf.inputs['Base Color'].default_value[:3]) if bsdf else list(m.diffuse_color[:3])
                mats[key_] = {'color': [round(srgb(x), 6) for x in rgb], 'texture': 'minecraft:block/white_concrete', 'tint': -1}
            vs = [[round(c, 6) for c in points[i]] + list(uv.data[loop].uv if uv else (.5, .5)) for i, loop in zip(t.vertices, t.loops)]
            if (Vector(vs[1][:3]) - Vector(vs[0][:3])).cross(Vector(vs[2][:3]) - Vector(vs[0][:3])).length > 1e-10:
                faces.append({'vertices': vs, 'material': key_, 'part': o.name})
    (OUT / filename).write_text(json.dumps(dict(meta, faces=faces, boxes=boxes, materials=mats), separators=(',', ':')), encoding='utf-8')
    print(filename, len(faces), 'triangles')


def render_previews(scene):
    """Beauty, front, top and back renders into previews/ (Blender axes: X east, Y north, Z up; the front faces +Y)."""
    out = OUT / 'previews'
    out.mkdir(exist_ok=True)
    bpy.context.window.scene = scene
    scene.render.engine = 'CYCLES'   # EEVEE's shadow maps blotch the flat base
    scene.cycles.samples = 48
    scene.cycles.use_denoising = False
    scene.render.resolution_x = scene.render.resolution_y = 768
    scene.view_settings.view_transform = 'Standard'
    world = bpy.data.worlds.new('preview world')
    world.use_nodes = True
    world.node_tree.nodes['Background'].inputs['Color'].default_value = (.45, .47, .50, 1)
    world.node_tree.nodes['Background'].inputs['Strength'].default_value = .9
    scene.world = world
    extra = []
    floor = bpy.data.meshes.new('preview floor')
    floor.from_pydata([(-3, -3, 0), (4, -3, 0), (4, 4, 0), (-3, 4, 0)], [], [(0, 1, 2, 3)])
    fo = bpy.data.objects.new('preview floor', floor)
    floor.materials.append(material('preview bench', (.30, .22, .14)))
    scene.collection.objects.link(fo)
    extra.append(fo)
    sun = bpy.data.objects.new('preview sun', bpy.data.lights.new('preview sun', 'SUN'))
    sun.data.energy = 3.0
    sun.data.angle = math.radians(3)
    sun.rotation_euler = (math.radians(50), math.radians(10), math.radians(150))
    scene.collection.objects.link(sun)
    extra.append(sun)
    cam = bpy.data.objects.new('preview camera', bpy.data.cameras.new('preview camera'))
    scene.collection.objects.link(cam)
    extra.append(cam)
    scene.camera = cam
    target = Vector((.5, -.5, .22))
    views = {'beauty': (Vector((-.75, 1.05, 1.0)), 'PERSP'), 'front': (Vector((.5, 2.5, .22)), 'ORTHO'),
             'top': (Vector((.5, -.5, 3)), 'ORTHO'), 'back': (Vector((1.6, -1.9, .95)), 'PERSP')}
    for name, (eye, kind) in views.items():
        cam.data.type = kind
        cam.data.ortho_scale = 1.15
        cam.data.lens = 60
        cam.location = eye
        look = target if kind == 'PERSP' else Vector((eye.x, -.5, .28 if name == 'front' else 0))
        cam.rotation_euler = (look - eye).to_track_quat('-Z', 'Y' if name != 'top' else 'Y').to_euler()
        if name == 'top':
            cam.rotation_euler = (0, 0, math.radians(180))   # front (north) at the bottom of the picture
        scene.render.filepath = str(out / f'key_machine_{name}.png')
        bpy.ops.render.render(write_still=True)
    for o in extra:
        data = o.data
        bpy.data.objects.remove(o)
        if isinstance(data, bpy.types.Mesh):
            bpy.data.meshes.remove(data)
    scene.world = None
    bpy.data.worlds.remove(world)


SCENE = build()
export_scene(SCENE, 'key_machine.json', {'size': [1, 1, 1], 'controller': [0, 0, 0], 'ports': []})
bpy.ops.wm.save_as_mainfile(filepath=str(OUT / 'key_machine.blend'))
print('Saved the editable Blender scene and exported its mesh.')
if '--preview' in sys.argv:
    render_previews(SCENE)
