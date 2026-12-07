"""Blender-authored turbine auxiliaries: main oil tank, generator cooling skid, shaft oil pump, the duplex oil filter housing (four
states) and the lube oil conditioner.
Run headless:

    blender.exe --background --python art/models/turbine_aux/build_models.py

Writes <id>.json for each block (mesh and UV data for tools-export-turbine-aux.py), turbine_aux.blend (the editable
scenes) and preview PNGs. One unit is one block; game coordinates are X right, Y up, Z south; every model is drawn facing
NORTH (its front is -Z). Pipe flanges sit on the block faces and match the round High-Pressure pipes (centre 0.5, 0.5).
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
    m = bpy.data.materials.new('Turbine aux | ' + name)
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
PALE = material('gas cylinder', (.62, .70, .76), .35)
AMBER = material('oil amber', (.62, .40, .08))
GLASS = material('sight glass', (.10, .25, .30))
YELLOW = material('guard yellow', (.80, .60, .05))
GREY = material('frame grey', (.30, .33, .35), .5)
STEAMBAND = material('steam band', (.10, .11, .12), .5)
RED = material('valve red', (.55, .06, .04))
BROWN = material('lube oil pipe brown', (.30, .16, .055))

# Materials whose faces carry a real texture (planar UVs over the lens disc) instead of a flat colour on white concrete. The lit lens is
# emissive: tools-export-turbine-aux.py writes it as its own model part (emissive_ambient, Ka 1) with a labPBR _s map.
TEXTURES = {'Turbine aux | conditioner lamp lens off': 'bwr:block/turbine_aux/conditioner_lamp_off',
            'Turbine aux | conditioner lamp lens on': 'bwr:block/turbine_aux/conditioner_lamp_on'}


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


def flange(scene, name, endpoint, outward, radius=.31, bolts=8, band=None):
    p = Vector(endpoint)
    d, u, v = basis(outward)
    sleeve(scene, name + ' flange', p - d * .12, p - d * .025, radius, .205, STEEL)
    sleeve(scene, name + ' gasket', p - d * .025, p, radius * .93, .205, DARK)
    if band is not None:
        sleeve(scene, name + ' band', p - d * .105, p - d * .06, radius + .006, radius - .03, band)
    for i in range(bolts):
        c = p + radius * .81 * (math.cos(i * math.tau / bolts) * u + math.sin(i * math.tau / bolts) * v)
        bolt(scene, name + ' stud ' + str(i), c - d * .14, c - d * .018, .026)


def lens_disc(scene, name, a, b, radius, mat, segments=16):
    """A solid disc along -Z from a (back) to b (front), with planar UVs over its front face so a 16 x 16 lens texture fills the circle."""
    o = sleeve(scene, name, a, b, radius, 0, mat, segments)
    uv = o.data.uv_layers.active
    cx, cy = a[0], a[1]
    for poly in o.data.polygons:
        for loop in poly.loop_indices:
            g = game(o.data.vertices[o.data.loops[loop].vertex_index].co)
            uv.data[loop].uv = tuple(min(.97, max(.03, .5 + (g[i] - c) / (2 * radius))) for i, c in ((0, cx), (1, cy)))
    return o


def cone(scene, name, a, b, ra, rb, mat, segments=20):
    """A solid frustum from radius ra at a to rb at b, capped at both ends (a pipe reducer)."""
    a, b = Vector(a), Vector(b)
    d, u, v = basis(b - a)
    vs = [tuple(p + r * (math.cos(t * math.tau / segments) * u + math.sin(t * math.tau / segments) * v))
          for p, r in ((a, ra), (b, rb)) for t in range(segments)]
    fs = [tuple(range(segments - 1, -1, -1)), tuple(range(segments, 2 * segments))]
    fs += [(i, (i + 1) % segments, (i + 1) % segments + segments, i + segments) for i in range(segments)]
    return mesh_object(scene, name, vs, fs, mat)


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
                if key in TEXTURES:
                    mats[key] = {'color': [1.0, 1.0, 1.0], 'texture': TEXTURES[key], 'tint': -1}
            vs = [list(points[i]) + list(uv.data[loop].uv if uv else (.5, .5)) for i, loop in zip(t.vertices, t.loops)]
            if (Vector(vs[1][:3]) - Vector(vs[0][:3])).cross(Vector(vs[2][:3]) - Vector(vs[0][:3])).length > 1e-10:
                faces.append({'vertices': vs, 'material': key, 'part': o.name})
    (OUT / filename).write_text(json.dumps(dict(meta, faces=faces, boxes=boxes, materials=mats), separators=(',', ':')), encoding='utf-8')
    print(filename, len(faces), 'triangles')




def cyl(scene, name, a, b, radius, mat, segments=20):
    """Solid cylinder between two points (game coordinates)."""
    return sleeve(scene, name, a, b, radius, 0, mat, segments)


def water_flange(scene, x, outward):
    flange(scene, 'water connection', (x, .5, .5), outward, radius=.30, bolts=8, band=TEAL)


def cooler(scene, y=.5, z=.5, radius=.15, x0=.12, x1=.88):
    """Shell-and-tube cooler along X: shell, tube sheets, two water boxes and saddles. Water bore reaches both faces."""
    cyl(scene, 'cooler shell', (x0 + .06, y, z), (x1 - .06, y, z), radius, STEEL)
    for x in (x0 + .06, x1 - .06):
        sleeve(scene, 'cooler shell ring', (x - .02, y, z), (x + .02, y, z), radius + .018, radius - .01, BODY)
    for x in (x0, x1):
        cyl(scene, 'water box', (x, y, z), (x + (.07 if x < .5 else -.07), y, z), radius + .02, BLUE)
    sleeve(scene, 'water bore west', (0, y, z), (x0, y, z), .225, .19, BODY)
    sleeve(scene, 'water bore east', (x1, y, z), (1, y, z), .225, .19, BODY)
    for x in (.3, .7):
        box(scene, 'cooler saddle', (x - .035, y - radius - .045, z - radius * .75), (x + .035, y - radius * .55, z + radius * .75), GREY)
    for x in (.4, .6):
        sleeve(scene, 'cooler tube nozzle', (x, y + radius - .01, z), (x, y + radius + .04, z), .028, .012, DARK)


# ---- main oil tank: reservoir drum under the cooler, pumps on a shelf, DC box on the top face ----
scene = new_scene('BWR | main oil tank')
box(scene, 'base frame', (.05, 0, .06), (.95, .045, .94), GREY)
for x in (.08, .92):
    for z in (.09, .91):
        box(scene, 'frame post', (x - .02, .045, z - .02), (x + .02, .66, z + .02), GREY)
cyl(scene, 'oil reservoir', (.12, .2, .5), (.88, .2, .5), .165, BODY)
for x in (.12, .88):
    cyl(scene, 'reservoir dished head', (x - .02, .2, .5), (x + .02, .2, .5), .17, STEEL)
for x in (.3, .7):
    box(scene, 'reservoir band', (x - .012, .02, .32), (x + .012, .38, .68), STEEL)
box(scene, 'sight glass frame', (.42, .12, .335), (.58, .30, .352), STEEL)
box(scene, 'sight glass', (.45, .14, .325), (.55, .28, .338), GLASS)
box(scene, 'oil in sight glass', (.45, .14, .322), (.55, .21, .327), AMBER)
sleeve(scene, 'filler neck', (.26, .35, .5), (.26, .395, .5), .035, .02, STEEL)
cooler(scene, y=.52, z=.5, radius=.13)
box(scene, 'pump shelf', (.1, .66, .56), (.9, .69, .94), GREY)
box(scene, 'AC pump plinth', (.14, .69, .62), (.52, .72, .9), STEEL)
cyl(scene, 'AC pump motor', (.33, .72, .76), (.33, .86, .76), .12, BLUE)
cyl(scene, 'AC motor cooling fins', (.33, .76, .76), (.33, .80, .76), .128, STEEL)
cyl(scene, 'AC motor fan cover', (.33, .86, .76), (.33, .92, .76), .105, STEEL)
bolt(scene, 'AC motor lifting eye', (.33, .92, .76), (.33, .96, .76), .018)
cyl(scene, 'AC pump casing', (.33, .66, .76), (.33, .72, .76), .08, BODY)
box(scene, 'DC pump plinth', (.58, .69, .62), (.9, .72, .9), STEEL)
cyl(scene, 'DC pump motor', (.68, .72, .76), (.68, .86, .76), .075, TEAL)
cyl(scene, 'DC pump motor cap', (.68, .86, .76), (.68, .89, .76), .06, STEEL)
box(scene, 'DC junction box', (.76, .72, .66), (.88, .86, .80), BLUE)
box(scene, 'DC junction lid', (.755, .86, .655), (.885, .885, .805), STEEL)
sleeve(scene, 'DC conduit', (.82, .885, .73), (.82, .975, .73), .022, .01, DARK)
box(scene, 'DC label plate', (.77, .74, .655), (.87, .80, .66), YELLOW)
box(scene, 'AC junction box', (.40, .36, .93), (.62, .56, .995), BLUE)
box(scene, 'AC junction lid', (.395, .555, .925), (.625, .575, .995), STEEL)
sleeve(scene, 'AC conduit', (.51, .5, .93), (.51, .5, 1.0), .02, .01, DARK)
water_flange(scene, 0.0, (-1, 0, 0))
water_flange(scene, 1.0, (1, 0, 0))
export_scene(scene, 'main_oil_tank.json', {'size': [1, 1, 1], 'controller': [0, 0, 0], 'ports': []})

# ---- generator cooling skid: pumps below, cooler, stator water tank, hydrogen rack on top ----
scene = new_scene('BWR | generator cooling skid')
box(scene, 'base frame', (.05, 0, .06), (.95, .045, .94), GREY)
for x in (.08, .92):
    for z in (.09, .91):
        box(scene, 'frame post', (x - .02, .045, z - .02), (x + .02, .64, z + .02), GREY)
cooler(scene, y=.5, z=.5, radius=.13)
box(scene, 'stator water tank', (.12, .06, .56), (.62, .36, .92), BLUE)
box(scene, 'tank cover', (.11, .36, .55), (.63, .385, .93), STEEL)
sleeve(scene, 'tank vent', (.5, .385, .8), (.5, .45, .8), .03, .015, DARK)
for i, (x, z) in enumerate(((.16, .16), (.40, .36))):
    cyl(scene, 'stator pump motor', (x, .17, z), (x + .24, .17, z), .095, BLUE)
    cyl(scene, 'stator motor fan cover', (x + .24, .17, z), (x + .30, .17, z), .08, STEEL)
    cyl(scene, 'stator pump casing', (x - .1, .17, z), (x, .17, z), .105, BODY)
    sleeve(scene, 'stator pump discharge', (x - .05, .17, z), (x - .05, .17, z + .2), .04, .02, STEEL)
    box(scene, 'pump skid foot', (x - .1, .045, z - .08), (x + .3, .075, z + .08), GREY)
box(scene, 'rack shelf', (.1, .64, .54), (.9, .67, .94), GREY)
for i in range(3):
    for j in range(2):
        cx, cz = .26 + i * .24, .66 + j * .2
        cyl(scene, 'hydrogen cylinder', (cx, .67, cz), (cx, .90, cz), .075, PALE)
        sleeve(scene, 'cylinder shoulder', (cx, .90, cz), (cx, .93, cz), .05, .02, PALE)
        cyl(scene, 'cylinder valve', (cx, .93, cz), (cx, .965, cz), .028, STEAMBAND)
for y in (.72, .84):
    box(scene, 'cylinder strap', (.15, y, .575), (.85, y + .02, .59), STEEL)
box(scene, 'electrical junction box', (.62, .22, .93), (.88, .46, .995), BLUE)
box(scene, 'junction lid', (.615, .455, .925), (.885, .475, .995), STEEL)
sleeve(scene, 'cable conduit', (.75, .35, .93), (.75, .35, 1.0), .02, .01, DARK)
water_flange(scene, 0.0, (-1, 0, 0))
water_flange(scene, 1.0, (1, 0, 0))
export_scene(scene, 'generator_cooling_skid.json', {'size': [1, 1, 1], 'controller': [0, 0, 0], 'ports': []})

# ---- shaft-driven main oil pump: shaft stub and coupling at the back (+Z), gear-driven volute pump ----
scene = new_scene('BWR | shaft oil pump')
box(scene, 'base plate', (.04, 0, .04), (.96, .06, .96), GREY)
for x in (.1, .9):
    for z in (.1, .9):
        bolt(scene, 'anchor bolt', (x, .06, z), (x, .1, z), .025)
cyl(scene, 'shaft stub', (.5, .5, .62), (.5, .5, 1.0), .07, STEEL)
sleeve(scene, 'coupling guard disc', (.5, .5, .86), (.5, .5, .95), .28, .1, YELLOW)
sleeve(scene, 'coupling guard rim', (.5, .5, .95), (.5, .5, .99), .30, .26, STEEL)
for a in range(8):
    ang = a * math.tau / 8
    bolt(scene, 'coupling bolt', (.5 + .2 * math.cos(ang), .5 + .2 * math.sin(ang), .95), (.5 + .2 * math.cos(ang), .5 + .2 * math.sin(ang), .99), .016)
box(scene, 'bearing housing', (.36, .36, .46), (.64, .64, .70), BODY)
box(scene, 'bearing cap', (.34, .62, .44), (.66, .68, .72), STEEL)
cyl(scene, 'gearbox', (.5, .5, .30), (.5, .5, .46), .2, STEEL)
sleeve(scene, 'gearbox flange', (.5, .5, .44), (.5, .5, .48), .22, .08, BODY)
cyl(scene, 'pump volute', (.5, .5, .08), (.5, .5, .30), .24, BLUE)
cyl(scene, 'pump volute rim', (.5, .5, .08), (.5, .5, .11), .26, STEEL)
sleeve(scene, 'pump suction eye', (.5, .5, .045), (.5, .5, .08), .1, .06, DARK)
sleeve(scene, 'pump discharge neck', (.74, .5, .19), (.9, .5, .19), .07, .045, STEEL)
sleeve(scene, 'suction stub pipe', (.5, .26, .2), (.5, .1, .2), .06, .04, STEEL)
sleeve(scene, 'discharge stub pipe', (.9, .5, .19), (.9, .62, .19), .06, .04, STEEL)
sleeve(scene, 'discharge stub flange', (.9, .62, .19), (.9, .66, .19), .08, .04, TEAL)
box(scene, 'name plate', (.345, .44, .52), (.36, .58, .64), YELLOW)
box(scene, 'electrical junction box', (.62, .68, .40), (.84, .85, .58), BLUE)
box(scene, 'junction lid', (.615, .845, .395), (.845, .865, .585), STEEL)
sleeve(scene, 'cable conduit', (.73, .865, .49), (.73, .96, .49), .022, .01, DARK)
export_scene(scene, 'shaft_oil_pump.json', {'size': [1, 1, 1], 'controller': [0, 0, 0], 'ports': []})

# ---- oil filter housing: a duplex full-flow filter, two vertical canisters (A on the left seen from the FRONT, that is at x .75, and B
# at x .25) and a changeover (transfer) valve between them whose lever points at the canister that is in service. The oil flow runs
# along Z through the middle: it comes in on the back (+Z) and leaves on the front (-Z), a round flange on each face at the pipe centre
# (0.5, 0.5), so a lube oil pipe can be run in-line. The in-service canister has a green band and lamp, the off-service one an amber
# band and lamp; with its cartridge slot empty ("open for a change") the off-service canister's lid stands open on its hinge.
# Four baked models: side A or B in service, off-service lid closed or open.
def oil_flange(scene, name, z, out):
    p, d = Vector((.5, .5, z)), Vector((0, 0, out))
    _, u, v = basis(d)
    sleeve(scene, name + ' flange', p - d * .10, p - d * .025, .15, .06, STEEL)
    sleeve(scene, name + ' gasket', p - d * .025, p, .14, .06, DARK)
    sleeve(scene, name + ' band', p - d * .085, p - d * .045, .157, .14, BROWN)
    for i in range(6):
        c = p + .112 * (math.cos(i * math.tau / 6) * u + math.sin(i * math.tau / 6) * v)
        bolt(scene, name + ' stud ' + str(i), c - d * .12, c - d * .018, .014)


def housing_flange(scene, name, z, out):
    """The duplex filter's inlet or outlet nozzle flange on a block face, the mate of the Lube Oil Pipe's machine flange: the size of
    the pipe's own joint flanges (4/16), its four studs lined up with the nuts of the pipe's flange (radius 3.5/16, at 45 degrees),
    a gasket ring at the rim of the face."""
    p, d = Vector((.5, .5, z)), Vector((0, 0, out))
    sleeve(scene, name + ' flange', p - d * .105, p - d * .015, .25, .10, STEEL)
    sleeve(scene, name + ' gasket', p - d * .015, p, .245, .20, DARK)
    sleeve(scene, name + ' band', p - d * .085, p - d * .045, .257, .24, BROWN)
    for i in range(4):
        a = (i + .5) * math.tau / 4
        c = p + .219 * Vector((math.cos(a), math.sin(a), 0))
        bolt(scene, name + ' stud ' + str(i), c - d * .15, c - d * .005, .022)


GREENBAND = material('in service band', (.04, .42, .14))
LENSOFF = material('conditioner lamp lens off', (.008, .03, .015))
LENSON = material('conditioner lamp lens on', (.02, .55, .10))
_bsdf = next(n for n in LENSON.node_tree.nodes if n.bl_idname == 'ShaderNodeBsdfPrincipled')
_bsdf.inputs['Emission Color'].default_value = (.05, 1.0, .12, 1)
_bsdf.inputs['Emission Strength'].default_value = 1.1

GREENLAMP = material('in service lamp', (.10, .90, .30))
AMBERLAMP = material('off service lamp', (.95, .52, .04))
LETTER = material('letter white', (.92, .93, .90))

# Block letters on a 5 x 7 grid, as rectangles (col0, row0, col1, row1), rows from the top, end exclusive.
FONT = {
    'A': [(1, 0, 4, 1), (0, 1, 1, 7), (4, 1, 5, 7), (1, 3, 4, 4)],
    'B': [(0, 0, 1, 7), (1, 0, 4, 1), (1, 3, 4, 4), (1, 6, 4, 7), (4, 1, 5, 3), (4, 4, 5, 6)],
}


def letter_front(scene, ch, cx, cy, z, cell, depth=.011):
    """A letter standing out of a face that looks to -Z (the front), read from the front: its left is +X."""
    for c0, r0, c1, r1 in FONT[ch]:
        box(scene, 'letter ' + ch, (cx + (2.5 - c1) * cell, cy + (3.5 - r1) * cell, z - depth), (cx + (2.5 - c0) * cell, cy + (3.5 - r0) * cell, z), LETTER)


def letter_top(scene, ch, cx, cz, y, cell, depth=.011):
    """A letter lying on a face that looks up, read from the front: its top points to +Z and its left is +X."""
    for c0, r0, c1, r1 in FONT[ch]:
        box(scene, 'letter ' + ch, (cx + (2.5 - c1) * cell, y, cz + (3.5 - r1) * cell), (cx + (2.5 - c0) * cell, y + depth, cz + (3.5 - r0) * cell), LETTER)


def yaw_box(scene, name, centre, half, yaw_deg, mat):
    """A box turned about the vertical axis through its centre (game coordinates)."""
    cx, cy, cz = centre
    hx, hy, hz = half
    c, s = math.cos(math.radians(yaw_deg)), math.sin(math.radians(yaw_deg))
    pts = []
    for dy in (-hy, hy):
        for dx, dz in ((-hx, -hz), (hx, -hz), (hx, hz), (-hx, hz)):
            pts.append((cx + dx * c - dz * s, cy + dy, cz + dx * s + dz * c))
    fs = [(0, 3, 2, 1), (4, 5, 6, 7), (0, 1, 5, 4), (1, 2, 6, 5), (2, 3, 7, 6), (3, 0, 4, 7)]
    return mesh_object(scene, name, pts, fs, mat)


def filter_housing(label, side_a, off_open):
    scene = new_scene('BWR | oil filter housing ' + label)
    box(scene, 'base frame', (.05, 0, .06), (.95, .045, .94), GREY)
    for x in (.25, .75):
        in_service = (x == .75) == side_a
        ch = 'A' if x == .75 else 'B'
        box(scene, 'canister saddle', (x - .17, .045, .32), (x + .17, .075, .68), GREY)
        cyl(scene, 'filter canister', (x, .075, .5), (x, .70, .5), .15, BODY)
        sleeve(scene, 'canister band', (x, .16, .5), (x, .185, .5), .158, .14, STEEL)
        sleeve(scene, 'service band', (x, .56, .5), (x, .595, .5), .162, .14, GREENBAND if in_service else AMBER)
        cyl(scene, 'canister drain plug', (x, .045, .5), (x, .075, .5), .03, STEEL)
        # the service lamp and the sight glass on the front
        cyl(scene, 'service lamp', (x, .635, .36), (x, .635, .322), .024, GREENLAMP if in_service else AMBERLAMP)
        box(scene, 'cartridge sight glass', (x - .05, .21, .345), (x + .05, .33, .355), GLASS)
        box(scene, 'cartridge sight frame', (x - .065, .195, .35), (x + .065, .345, .36), STEEL)
        # the letter plate: A or B, standing out of the front, white on black
        box(scene, 'letter plate', (x - .08, .382, .338), (x + .08, .552, .352), DARK)
        letter_front(scene, ch, x, .4675, .338, .0215)
        if off_open and not in_service:
            # open for a change: the lid stands up on its back hinge, the rim and the dark empty bore show
            sleeve(scene, 'canister rim', (x, .70, .5), (x, .725, .5), .165, .125, STEEL)
            cyl(scene, 'empty bore', (x, .70, .5), (x, .706, .5), .127, DARK)
            box(scene, 'lid hinge', (x - .05, .70, .665), (x + .05, .735, .695), STEEL)
            phi = math.radians(45)
            hinge = Vector((x, .7175, .67))
            centre = hinge + .17 * Vector((0, math.sin(phi), -math.cos(phi)))
            normal = Vector((0, math.cos(phi), math.sin(phi)))
            cyl(scene, 'open lid', tuple(centre - normal * .0175), tuple(centre + normal * .0175), .17, STEEL)
            for i in range(8):
                a = i * math.tau / 8
                bolt(scene, 'rim stud', (x + .145 * math.cos(a), .725, .5 + .145 * math.sin(a)), (x + .145 * math.cos(a), .755, .5 + .145 * math.sin(a)), .014)
        else:
            cyl(scene, 'canister lid', (x, .70, .5), (x, .735, .5), .17, STEEL)
            for i in range(8):
                a = i * math.tau / 8
                bolt(scene, 'lid bolt', (x + .145 * math.cos(a), .735, .5 + .145 * math.sin(a)), (x + .145 * math.cos(a), .76, .5 + .145 * math.sin(a)), .016)
            box(scene, 'lid letter plate', (x - .085, .735, .395), (x + .085, .75, .605), DARK)
            letter_top(scene, ch, x, .5, .75, .02)
            cyl(scene, 'vent plug', (x + .106, .735, .5 + .044), (x + .106, .78, .5 + .044), .02, STEEL)
    # The pipework, sized for the canisters and the Lube Oil Pipe (5 px bore): an inlet and an outlet nozzle as wide as the pipe
    # from the face flanges in past the canisters, a reducer down onto the valve chest that runs between the two canisters and is
    # bolted to both (a collar on each side), the changeover valve's bonnet standing on the chest.
    for z0, z1, zr, zc in ((.985, .70, .66, .655), (.015, .30, .34, .345)):
        cyl(scene, 'nozzle', (.5, .5, z0), (.5, .5, z1), .156, BODY)
        cone(scene, 'nozzle reducer', (.5, .5, z1), (.5, .5, zr), .156, .098, BODY)
        sleeve(scene, 'nozzle weld collar', (.5, .5, (z0 + z1) / 2 - .02), (.5, .5, (z0 + z1) / 2 + .02), .166, .15, STEEL)
    cyl(scene, 'valve chest', (.5, .5, .345), (.5, .5, .655), .098, BODY)
    for x0, x1 in ((.388, .412), (.588, .612)):
        cyl(scene, 'chest to canister collar', (x0, .5, .5), (x1, .5, .5), .085, STEEL)
    # the transfer valve: a bonnet on the chest, its flange, a quadrant plate with a stop at each end, and the lever pointing at
    # the canister in service
    cyl(scene, 'changeover valve bonnet', (.5, .5, .5), (.5, .655, .5), .085, RED)
    cyl(scene, 'changeover valve bonnet flange', (.5, .655, .5), (.5, .685, .5), .1, RED)
    for i in range(4):
        a = (i + .5) * math.tau / 4
        bolt(scene, 'bonnet bolt', (.5 + .082 * math.cos(a), .685, .5 + .082 * math.sin(a)), (.5 + .082 * math.cos(a), .70, .5 + .082 * math.sin(a)), .012)
    cyl(scene, 'quadrant plate', (.5, .685, .5), (.5, .70, .5), .07, STEEL)
    for yaw in (45, 135):
        a = math.radians(yaw)
        bolt(scene, 'quadrant stop', (.5 + .06 * math.cos(a), .70, .5 - .06 * math.sin(a)), (.5 + .06 * math.cos(a), .745, .5 - .06 * math.sin(a)), .014)
    cyl(scene, 'valve stem', (.5, .70, .5), (.5, .795, .5), .022, STEEL)
    cyl(scene, 'lever boss', (.5, .765, .5), (.5, .815, .5), .038, STEEL)
    # A is at +X (left from the front): the lever leans forward and toward it; B is at -X. The two positions are 90 degrees apart.
    sign = 1 if side_a else -1
    tip = (.5 + sign * .107, .80, .5 - .107)
    yaw_box(scene, 'transfer lever', ((.5 + tip[0]) / 2, .795, (.5 + tip[2]) / 2), (.092, .016, .018), -sign * 45, RED)
    cyl(scene, 'lever knob', (tip[0], .78, tip[2]), (tip[0], .855, tip[2]), .03, YELLOW)
    # the differential pressure gauge, beside the outlet flange on canister A's side, its impulse tube into canister A
    box(scene, 'differential pressure gauge case', (.745, .665, .045), (.925, .845, .17), YELLOW)
    cyl(scene, 'gauge dial glass', (.835, .755, .045), (.835, .755, .02), .068, GLASS)
    cyl(scene, 'gauge impulse tube', (.80, .70, .17), (.80, .70, .37), .014, DARK)
    box(scene, 'name plate', (.44, .12, .045), (.56, .20, .052), YELLOW)
    housing_flange(scene, 'inlet', 1.0, 1)
    housing_flange(scene, 'outlet', 0.0, -1)
    export_scene(scene, 'oil_filter_housing_' + label + '.json', {'size': [1, 1, 1], 'controller': [0, 0, 0], 'ports': []})
    return scene


HOUSING = {label: filter_housing(label, side_a, off_open)
           for label, side_a, off_open in (('a_closed', True, False), ('a_open', True, True), ('b_closed', False, False), ('b_open', False, True))}


# ---- oil filter housing, full size (TURBINE-AUX.md, "The full-size duplex filter"): a duplex full-flow turbine lube oil filter three blocks
# wide, three high and one deep, authored facing NORTH in the cells x 0..3, y 0..3, z 0..1; the controller cell is the bottom middle one
# (1, 0, 0), which carries both oil flanges at its pipe centre (1.5, 0.5): the inlet on the back (+Z), the outlet on the front (-Z).
# Proportions after real equipment (the references are listed in TURBINE-AUX.md): two 30 inch (0.76 m) vertical filter vessels 67 inches
# (1.70 m) apart, 106 inches (2.69 m) over all, with 8 inch (0.22 m) pipework and a cover top 84 inches (2.14 m) above the floor (a vessel
# for 40 inch elements); a vertical six-port transfer valve between them (the clean outlet tier below, the dirty inlet tier above), its
# lever on top pointing at the vessel in service; hinged covers held by swing bolts; a pressure-equalising (fill) line with a small valve
# across the front; a vent valve on each vessel into a common vent return line with a sight flow glass; a drain valve under each vessel;
# a differential pressure gauge across the two tiers; all on one skid with a drip pan. Vessel A is on the left seen from the front (+X).
# The in-service vessel has a green band and lamp, the other an amber one; with its cartridge slot empty the off-service vessel's cover
# stands open on its hinge with its swing bolts dropped. Four baked models, as for the one-block housing.
BIG_R, BIG_XB, BIG_XA = .381, .65, 2.35


def ball(scene, name, centre, radius, mat, segments=12, rings=6):
    """A small sphere (a pipe bend's elbow), game coordinates."""
    cx, cy, cz = centre
    vs = [(cx, cy - radius, cz)]
    for i in range(1, rings):
        a = -math.pi / 2 + i * math.pi / rings
        for t in range(segments):
            b = t * math.tau / segments
            vs.append((cx + radius * math.cos(a) * math.cos(b), cy + radius * math.sin(a), cz + radius * math.cos(a) * math.sin(b)))
    vs.append((cx, cy + radius, cz))
    top = len(vs) - 1
    fs = [(0, 1 + (t + 1) % segments, 1 + t) for t in range(segments)]
    for i in range(rings - 2):
        r0, r1 = 1 + i * segments, 1 + (i + 1) * segments
        fs += [(r0 + t, r0 + (t + 1) % segments, r1 + (t + 1) % segments, r1 + t) for t in range(segments)]
    r0 = 1 + (rings - 2) * segments
    fs += [(r0 + t, r0 + (t + 1) % segments, top) for t in range(segments)]
    return mesh_object(scene, name, vs, fs, mat)


def pipe_run(scene, name, points, radius, mat, segments=12):
    """A small-bore line through the given points (game coordinates), an elbow at every bend."""
    for a, b in zip(points, points[1:]):
        cyl(scene, name, a, b, radius, mat, segments)
    for p in points[1:-1]:
        ball(scene, name + ' elbow', p, radius * 1.25, mat, 8, 4)


def big_flange(scene, name, z, out):
    """The inlet or outlet flange on the controller cell's face, the mate of the Lube Oil Pipe's machine flange (as housing_flange, at x 1.5)."""
    p, d = Vector((1.5, .5, z)), Vector((0, 0, out))
    sleeve(scene, name + ' flange', p - d * .105, p - d * .015, .25, .10, STEEL)
    sleeve(scene, name + ' gasket', p - d * .015, p, .245, .20, DARK)
    sleeve(scene, name + ' band', p - d * .085, p - d * .045, .257, .24, BROWN)
    for i in range(4):
        a = (i + .5) * math.tau / 4
        c = p + .219 * Vector((math.cos(a), math.sin(a), 0))
        bolt(scene, name + ' stud ' + str(i), c - d * .15, c - d * .005, .022)


def big_vessel(scene, x, ch, in_service, lid_open):
    R, z = BIG_R, .5
    for dx in (-.27, .27):
        for dz in (-.27, .27):
            box(scene, 'vessel leg', (x + dx - .03, .08, z + dz - .03), (x + dx + .03, .45, z + dz + .03), GREY)
            box(scene, 'vessel leg foot', (x + dx - .06, .08, z + dz - .06), (x + dx + .06, .10, z + dz + .06), STEEL)
    for (y0, r0), (y1, r1) in zip(((.24, .14), (.28, .27), (.33, .35)), ((.28, .27), (.33, .35), (.38, R))):
        cone(scene, 'vessel bottom head', (x, y0, z), (x, y1, z), r0, r1, BODY, 32)
    cyl(scene, 'filter vessel shell', (x, .38, z), (x, 1.86, z), R, BODY, 32)
    sleeve(scene, 'vessel girth seam', (x, 1.08, z), (x, 1.11, z), R + .008, R - .02, STEEL, 32)
    sleeve(scene, 'service band', (x, 1.62, z), (x, 1.68, z), R + .012, R - .02, GREENBAND if in_service else AMBER, 32)
    sleeve(scene, 'vessel body flange', (x, 1.83, z), (x, 1.90, z), R + .055, R - .02, STEEL, 32)
    for s in (-1, 1):
        box(scene, 'vessel lifting lug', (x + s * (R - .01) - .02, 1.70, z - .05), (x + s * (R - .01) + .02, 1.80, z + .05), STEEL)
    # the letter plate, the service lamp and the name plate on the front
    zf = z - R
    box(scene, 'letter plate', (x - .17, 1.20, zf - .012), (x + .17, 1.56, zf + .06), DARK)
    letter_front(scene, ch, x, 1.38, zf - .012, .042, .012)
    sleeve(scene, 'service lamp bezel', (x, 1.76, zf + .03), (x, 1.76, zf - .03), .055, .04, STEEL, 12)
    cyl(scene, 'service lamp', (x, 1.76, zf + .03), (x, 1.76, zf - .042), .04, GREENLAMP if in_service else AMBERLAMP, 12)
    box(scene, 'vessel name plate', (x - .09, .92, zf - .006), (x + .09, 1.0, zf + .03), YELLOW)
    # the drain: out of the bottom head, forward to a drain valve over the drip pan
    pipe_run(scene, 'vessel drain line', ((x, .26, z), (x, .17, z), (x, .17, .20)), .028, STEEL)
    cyl(scene, 'drain valve body', (x, .17, .25), (x, .17, .17), .045, STEEL, 12)
    cyl(scene, 'drain valve stem', (x, .17, .21), (x, .25, .21), .012, STEEL, 8)
    box(scene, 'drain valve handle', (x - .07, .25, .195), (x + .07, .265, .225), YELLOW)
    # the cover: hinged at the back, held by twelve swing bolts in slotted lugs
    hz, hy, reach, top = z + R + .06, 1.925, R + .06, R + .055
    box(scene, 'cover hinge bracket', (x - .09, 1.80, hz - .035), (x + .09, 1.925, hz + .03), STEEL)
    cyl(scene, 'cover hinge pin', (x - .11, hy, hz), (x + .11, hy, hz), .018, DARK, 8)
    phi = math.radians(70)
    if lid_open:
        centre, normal = Vector((x, hy, hz)) + reach * Vector((0, math.sin(phi), -math.cos(phi))), Vector((0, math.cos(phi), math.sin(phi)))
        sleeve(scene, 'vessel rim', (x, 1.90, z), (x, 1.915, z), R + .02, R - .03, DARK, 32)
        cyl(scene, 'empty bore', (x, 1.895, z), (x, 1.903, z), R - .028, DARK, 32)
    else:
        centre, normal = Vector((x, hy, z)), Vector((0, 1, 0))
    at = lambda h: tuple(centre + normal * h)
    cyl(scene, 'vessel cover', at(-.022), at(.03), top, STEEL, 32)
    for (h0, r0), (h1, r1) in zip(((.03, R + .01), (.085, .30), (.125, .18)), ((.085, .30), (.125, .18), (.14, .06))):
        cone(scene, 'vessel cover dome', at(h0), at(h1), r0, r1, BODY, 32)
    cyl(scene, 'cover lifting eye', at(.135), at(.165), .035, STEEL, 8)
    for i in range(12):
        a = (i + .5) * math.tau / 12
        ca, sa = math.cos(a), math.sin(a)
        if abs(sa) > .96 and sa > 0:
            continue  # the hinge is here
        px, pz = x + (R + .075) * ca, z + (R + .075) * sa
        box(scene, 'swing bolt lug', (px - .018, 1.775, pz - .018), (px + .018, 1.83, pz + .018), STEEL)
        if lid_open:
            ox, oz = x + (R + .10) * ca, z + (R + .10) * sa
            bolt(scene, 'swing bolt (dropped)', (px, 1.80, pz), (ox, 1.60, oz), .012)
            bolt(scene, 'swing bolt nut', (ox, 1.60, oz), (ox + .012 * ca, 1.57, oz + .012 * sa), .022)
        else:
            bolt(scene, 'swing bolt', (px, 1.80, pz), (px, 1.985, pz), .012)
            bolt(scene, 'swing bolt nut', (px, 1.955, pz), (px, 1.99, pz), .024)
            box(scene, 'cover bolt lug', (px - .02, 1.925, pz - .02), (px + .02, 1.955, pz + .02), STEEL)


def big_filter_housing(label, side_a, off_open):
    scene = new_scene('BWR | oil filter housing big ' + label)
    R, z = BIG_R, .5
    # the skid: two channels, cross members and a drip pan
    for z0, z1 in ((.06, .14), (.86, .94)):
        box(scene, 'skid channel', (.10, 0, z0), (2.90, .08, z1), GREY)
    for x in (.12, .98, 1.94, 2.80):
        box(scene, 'skid cross member', (x, 0, .14), (x + .08, .08, .86), GREY)
    box(scene, 'drip pan', (.14, .03, .14), (2.86, .05, .86), BODY)
    for x in (.16, 2.84):
        for zz in (.10, .90):
            bolt(scene, 'anchor bolt', (x, .08, zz), (x, .11, zz), .02)
    big_vessel(scene, BIG_XA, 'A', side_a, off_open and not side_a)
    big_vessel(scene, BIG_XB, 'B', not side_a, off_open and side_a)
    # the six-port transfer valve: one vertical body, the outlet tier at y .5 and the inlet tier at y 1.25
    box(scene, 'transfer valve pedestal', (1.40, .08, .40), (1.60, .28, .60), GREY)
    cyl(scene, 'transfer valve bottom cover', (1.5, .27, z), (1.5, .31, z), .195, STEEL, 24)
    cyl(scene, 'transfer valve body', (1.5, .31, z), (1.5, 1.46, z), .17, BODY, 24)
    sleeve(scene, 'transfer valve body joint', (1.5, .85, z), (1.5, .90, z), .20, .15, STEEL, 24)
    cyl(scene, 'transfer valve bonnet flange', (1.5, 1.46, z), (1.5, 1.51, z), .20, RED, 24)
    cyl(scene, 'transfer valve bonnet', (1.5, 1.51, z), (1.5, 1.58, z), .11, RED, 16)
    for i in range(8):
        a = (i + .5) * math.tau / 8
        bolt(scene, 'bonnet bolt', (1.5 + .165 * math.cos(a), 1.51, z + .165 * math.sin(a)), (1.5 + .165 * math.cos(a), 1.535, z + .165 * math.sin(a)), .016)
    for y in (.5, 1.25):
        for s in (-1, 1):
            cyl(scene, 'vessel branch', (1.5 + s * .16, y, z), (1.5 + s * (.85 - R + .02), y, z), .11, BODY, 20)
            sleeve(scene, 'branch flange', (1.5 + s * .29, y, z), (1.5 + s * .34, y, z), .16, .10, STEEL, 20)
            for i in range(8):
                a = i * math.tau / 8
                bolt(scene, 'branch flange bolt', (1.5 + s * .275, y + .135 * math.cos(a), z + .135 * math.sin(a)), (1.5 + s * .355, y + .135 * math.cos(a), z + .135 * math.sin(a)), .012)
    # the position plate, the stem and the lever: it points at the vessel in service (A at +X, B at -X)
    cyl(scene, 'position plate', (1.5, 1.58, z), (1.5, 1.60, z), .20, STEEL, 24)
    letter_top(scene, 'A', 1.5 + .13, z + .05, 1.60, .013, .008)
    letter_top(scene, 'B', 1.5 - .13, z + .05, 1.60, .013, .008)
    for s in (-1, 1):
        bolt(scene, 'lever stop', (1.5 + s * .06, 1.60, z - .17), (1.5 + s * .06, 1.66, z - .17), .016)
    cyl(scene, 'transfer valve stem', (1.5, 1.58, z), (1.5, 1.70, z), .03, STEEL, 12)
    cyl(scene, 'lever boss', (1.5, 1.65, z), (1.5, 1.725, z), .06, STEEL, 12)
    sign = 1 if side_a else -1
    # A is at +X (left from the front): the lever leans forward and toward it; B is at -X. The two positions are 90 degrees apart.
    tip = (1.5 + sign * .283, 1.6875, z - .283)
    yaw_box(scene, 'transfer lever', ((1.5 + tip[0]) / 2, 1.6875, (z + tip[2]) / 2), (.20, .0175, .022), -sign * 45, RED)
    cyl(scene, 'lever grip', tip, (tip[0] + sign * .085, 1.6875, tip[2] - .085), .03, YELLOW, 12)
    # the outlet nozzle to the front flange; the inlet from the back flange, up a riser behind the valve into the upper tier
    cyl(scene, 'outlet nozzle', (1.5, .5, z - .15), (1.5, .5, .015), .156, BODY)
    sleeve(scene, 'outlet weld collar', (1.5, .5, .16), (1.5, .5, .20), .166, .15, STEEL)
    cyl(scene, 'inlet nozzle', (1.5, .5, .985), (1.5, .5, .86), .156, BODY)
    cone(scene, 'inlet reducer', (1.5, .5, .86), (1.5, .5, .80), .156, .11, BODY)
    ball(scene, 'inlet elbow', (1.5, .5, .80), .125, BODY, 16, 8)
    cyl(scene, 'inlet riser', (1.5, .5, .80), (1.5, 1.25, .80), .11, BODY, 20)
    ball(scene, 'inlet elbow', (1.5, 1.25, .80), .125, BODY, 16, 8)
    cyl(scene, 'inlet riser to valve', (1.5, 1.25, .80), (1.5, 1.25, .64), .11, BODY, 20)
    sleeve(scene, 'riser flange', (1.5, .84, .80), (1.5, .89, .80), .155, .10, STEEL, 20)
    big_flange(scene, 'inlet', 1.0, 1)
    big_flange(scene, 'outlet', 0.0, -1)
    # the differential pressure gauge on the front of the valve, an impulse line to each tier
    box(scene, 'gauge bracket', (1.47, .87, .28), (1.53, .93, .35), GREY)
    cyl(scene, 'differential pressure gauge case', (1.5, .90, .30), (1.5, .90, .235), .10, YELLOW, 20)
    cyl(scene, 'gauge dial', (1.5, .90, .235), (1.5, .90, .228), .085, PALE, 20)
    box(scene, 'gauge needle', (1.495, .90, .222), (1.505, .965, .228), RED)
    cyl(scene, 'gauge needle hub', (1.5, .90, .228), (1.5, .90, .220), .014, DARK, 8)
    pipe_run(scene, 'impulse line (inlet tier)', ((1.42, .93, .28), (1.34, .93, .28), (1.34, 1.25, .28), (1.34, 1.25, .40)), .013, STEEL, 8)
    pipe_run(scene, 'impulse line (outlet tier)', ((1.58, .93, .28), (1.72, .93, .28), (1.72, .5, .28), (1.72, .5, .40)), .013, STEEL, 8)
    box(scene, 'transfer valve name plate', (1.44, 1.05, .327), (1.56, 1.13, .335), YELLOW)
    # the pressure-equalising (fill) line across the front, vessel to vessel, with its small valve
    ex = math.sqrt(R * R - .26 * .26)
    cyl(scene, 'equalising line', (BIG_XB + ex - .01, 1.52, .24), (BIG_XA - ex + .01, 1.52, .24), .022, STEEL, 10)
    cyl(scene, 'equalising valve body', (1.44, 1.52, .24), (1.56, 1.52, .24), .045, STEEL, 12)
    cyl(scene, 'equalising valve bonnet', (1.5, 1.52, .24), (1.5, 1.52, .15), .022, STEEL, 8)
    sleeve(scene, 'equalising valve handwheel', (1.5, 1.52, .155), (1.5, 1.52, .14), .065, .045, RED, 12)
    box(scene, 'handwheel spoke', (1.44, 1.513, .142), (1.56, 1.527, .153), RED)
    box(scene, 'handwheel spoke', (1.493, 1.46, .142), (1.507, 1.58, .153), RED)
    # the vents: a nozzle and a valve on each vessel, a crossover above the transfer lever, one return line down the back with a sight glass
    for s, vx in ((-1, BIG_XB), (1, BIG_XA)):
        rx = vx - s * (R + .09)
        pipe_run(scene, 'vent line', ((vx - s * (R - .01), 1.75, z), (rx, 1.75, z), (rx, 2.45, z)), .02, STEEL, 8)
        cyl(scene, 'vent valve body', (rx, 2.08, z), (rx, 2.18, z), .04, STEEL, 12)
        cyl(scene, 'vent valve stem', (rx, 2.13, z), (rx, 2.13, z - .07), .01, STEEL, 8)
        box(scene, 'vent valve handle', (rx - .06, 2.122, z - .085), (rx + .06, 2.138, z - .065), RED)
    pipe_run(scene, 'vent crossover', ((BIG_XB + R + .09, 2.45, z), (1.72, 2.45, z), (BIG_XA - R - .09, 2.45, z)), .02, STEEL, 8)
    pipe_run(scene, 'vent return line', ((1.72, 2.45, z), (1.72, 2.45, .93), (1.72, .06, .93)), .02, STEEL, 8)
    cyl(scene, 'vent sight flow glass', (1.72, 1.36, .93), (1.72, 1.50, .93), .045, GLASS, 12)
    for y in (1.34, 1.50):
        cyl(scene, 'sight glass collar', (1.72, y, .93), (1.72, y + .02, .93), .052, STEEL, 12)
    for y in (.60, 2.0):
        box(scene, 'vent line clip', (1.60, y, .90), (1.74, y + .03, .94), GREY)
    export_scene(scene, 'oil_filter_housing_big_' + label + '.json', {'size': [3, 3, 1], 'controller': [1, 0, 0], 'ports': [
        {'role': 'OIL_IN', 'cell': [1, 0, 0], 'face': 'south', 'pipe': 'oil'}, {'role': 'OIL_OUT', 'cell': [1, 0, 0], 'face': 'north', 'pipe': 'oil'}]})
    return scene


BIG_HOUSING = {label: big_filter_housing(label, side_a, off_open)
               for label, side_a, off_open in (('a_closed', True, False), ('a_open', True, True), ('b_closed', False, False), ('b_open', False, True))}


# ---- lube oil conditioner: a side-stream oil cleanup skid. Oil comes in on the back (+Z) into a horizontal disc-stack centrifuge
# (coalescer) that a motor drives, goes up and over into a vertical vacuum dehydrator column (sight glass, vacuum line to a vacuum pump
# and a cold trap) and leaves on the front (-Z). A flange with a brown band on each of those two faces at the pipe centre (0.5, 0.5);
# a control cabinet with the FE terminal stands in the back left corner.
scene = new_scene('BWR | lube oil conditioner')
box(scene, 'base frame', (.05, 0, .06), (.95, .045, .94), GREY)
for x in (.08, .92):
    for z in (.09, .91):
        box(scene, 'frame post', (x - .02, .045, z - .02), (x + .02, .30, z + .02), GREY)
# centrifuge / coalescer, along X at y .5, z .68
for x in (.34, .56):
    box(scene, 'centrifuge saddle', (x - .03, .045, .56), (x + .03, .40, .80), GREY)
cyl(scene, 'centrifuge bowl housing', (.24, .5, .68), (.66, .5, .68), .125, STEEL)
sleeve(scene, 'bowl housing flange', (.24, .5, .68), (.275, .5, .68), .14, .07, BODY)
cyl(scene, 'inspection cover', (.215, .5, .68), (.24, .5, .68), .115, BODY)
cyl(scene, 'inspection cover boss', (.20, .5, .68), (.215, .5, .68), .045, STEEL)
for i in range(8):
    a = i * math.tau / 8
    bolt(scene, 'cover bolt', (.24, .5 + .095 * math.cos(a), .68 + .095 * math.sin(a)), (.20, .5 + .095 * math.cos(a), .68 + .095 * math.sin(a)), .013)
for x in (.34, .46, .58):
    sleeve(scene, 'bowl housing band', (x, .5, .68), (x + .02, .5, .68), .133, .12, BODY)
cyl(scene, 'drive gearbox', (.66, .5, .68), (.72, .5, .68), .10, BODY)
cyl(scene, 'drive motor', (.72, .5, .68), (.90, .5, .68), .095, BLUE)
for x in (.76, .79, .82):
    sleeve(scene, 'motor cooling fin', (x, .5, .68), (x + .015, .5, .68), .103, .09, STEEL)
cyl(scene, 'motor fan cover', (.90, .5, .68), (.94, .5, .68), .08, STEEL)
box(scene, 'motor foot', (.70, .38, .60), (.88, .405, .76), GREY)
box(scene, 'motor stand', (.70, .045, .60), (.88, .405, .62), GREY)
box(scene, 'motor stand', (.70, .045, .74), (.88, .405, .76), GREY)
# the inlet from the back flange into the bowl housing, and a drain at its low point
cyl(scene, 'inlet pipe', (.5, .5, .80), (.5, .5, .985), .06, BODY)
cyl(scene, 'bowl drain', (.42, .30, .68), (.42, .38, .68), .02, STEEL)
sleeve(scene, 'sludge discharge', (.30, .375, .68), (.30, .30, .68), .03, .015, DARK)
# transfer line: up out of the centrifuge, forward over the skid and down into the dehydrator head
cyl(scene, 'transfer riser', (.5, .60, .68), (.5, .86, .68), .035, BODY)
cyl(scene, 'transfer line', (.5, .86, .68), (.5, .86, .30), .035, BODY)
cyl(scene, 'transfer drop', (.5, .86, .30), (.5, .78, .30), .035, BODY)
sleeve(scene, 'transfer elbow', (.5, .86, .685), (.5, .86, .655), .042, 0, STEEL)
# vacuum dehydrator column
cyl(scene, 'column skirt', (.5, .045, .30), (.5, .10, .30), .125, GREY)
cyl(scene, 'dehydrator column', (.5, .10, .30), (.5, .72, .30), .115, STEEL)
cyl(scene, 'column dished head', (.5, .72, .30), (.5, .78, .30), .09, STEEL)
for y in (.20, .44, .66):
    sleeve(scene, 'column band', (.5, y, .30), (.5, y + .022, .30), .124, .11, BODY)
sleeve(scene, 'column head flange', (.5, .715, .30), (.5, .735, .30), .13, .09, BODY)
box(scene, 'sight glass frame', (.455, .24, .176), (.545, .62, .192), STEEL)
box(scene, 'sight glass', (.47, .26, .168), (.53, .60, .178), GLASS)
box(scene, 'oil in sight glass', (.47, .26, .165), (.53, .43, .170), AMBER)
cyl(scene, 'outlet pipe', (.5, .5, .015), (.5, .5, .20), .06, BODY)
cyl(scene, 'level transmitter', (.40, .38, .20), (.40, .38, .15), .022, STEEL)
# vacuum line to the pump (right) and a cold trap (left)
cyl(scene, 'vacuum header', (.5, .68, .30), (.84, .68, .30), .022, BODY)
cyl(scene, 'vacuum header left', (.5, .68, .30), (.22, .68, .30), .022, BODY)
cyl(scene, 'trap line', (.22, .68, .30), (.22, .44, .30), .022, BODY)
cyl(scene, 'cold trap', (.22, .08, .30), (.22, .44, .30), .065, PALE)
sleeve(scene, 'cold trap head', (.22, .44, .30), (.22, .48, .30), .07, .03, STEEL)
cyl(scene, 'cold trap drain valve', (.22, .045, .30), (.22, .08, .30), .02, STEAMBAND)
box(scene, 'cold trap sight glass', (.20, .18, .228), (.24, .34, .236), GLASS)
cyl(scene, 'vacuum pump casing', (.74, .20, .30), (.80, .20, .30), .075, BODY)
cyl(scene, 'vacuum pump motor', (.80, .20, .30), (.92, .20, .30), .06, BLUE)
cyl(scene, 'vacuum pump fan cover', (.92, .20, .30), (.945, .20, .30), .05, STEEL)
cyl(scene, 'vacuum pump line', (.84, .68, .30), (.84, .275, .30), .022, BODY)
sleeve(scene, 'vacuum pump discharge', (.74, .20, .30), (.74, .20, .22), .03, .015, DARK)
box(scene, 'pump skid foot', (.68, .045, .22), (.94, .075, .38), GREY)
# the control cabinet and the FE terminal, back left
box(scene, 'control cabinet', (.07, .045, .62), (.19, .62, .93), BLUE)
box(scene, 'cabinet door', (.065, .09, .66), (.07, .56, .89), STEEL)
box(scene, 'cabinet handle', (.055, .30, .85), (.065, .38, .865), YELLOW)
box(scene, 'cabinet roof', (.065, .62, .615), (.195, .64, .935), STEEL)
sleeve(scene, 'FE conduit', (.13, .64, .78), (.13, .72, .78), .022, .01, DARK)
box(scene, 'FE terminal plate', (.07, .66, .62), (.19, .70, .66), YELLOW)
# The running lamp (TURBINE-AUX.md): a small round green lamp on the front of the cabinet, about 2 px across. The body carries the box, the
# bezel and a DARK lens; the lit lens (lube_oil_conditioner_lamp_on.json) is its own part laid over it by the blockstate when it runs.
LAMP_X, LAMP_Y = .13, .53
box(scene, 'status lamp box', (.06, .45, .595), (.20, .61, .62), GREY)
sleeve(scene, 'lamp bezel', (LAMP_X, LAMP_Y, .595), (LAMP_X, LAMP_Y, .575), .068, .056, STEEL, segments=16)
lens_disc(scene, 'lamp lens (dark)', (LAMP_X, LAMP_Y, .595), (LAMP_X, LAMP_Y, .586), .056, LENSOFF)
oil_flange(scene, 'inlet', 1.0, 1)
oil_flange(scene, 'outlet', 0.0, -1)
export_scene(scene, 'lube_oil_conditioner.json', {'size': [1, 1, 1], 'controller': [0, 0, 0], 'ports': []})
# the lit lens: a disc a hair in front of the dark one (its face at z .580, the dark lens's at .586), same radius
scene = new_scene('BWR | lube oil conditioner lamp on')
lens_disc(scene, 'lamp lens (lit)', (LAMP_X, LAMP_Y, .586), (LAMP_X, LAMP_Y, .580), .056, LENSON)
export_scene(scene, 'lube_oil_conditioner_lamp_on.json', {'size': [1, 1, 1], 'controller': [0, 0, 0], 'ports': []})
# ---- feed pump turbine auxiliary oil pump (TURBINE-DRIVEN-PUMPS.md, "The auxiliary oil pump set"): a real-size horizontal pump set, two
# blocks wide (2 x 1 x 1 m). An inline three-screw pump (Leistritz L3NG size 70 class: DN 100 PN 16 flanges 270 mm face to face, 516 mm
# long) driven through a guarded coupling by a 15 kW 4-pole TEFC motor in IEC frame 160L (shaft height 160, feet 254 x 254, shaft 42 x 110,
# 310 across the fins, 602.5 long, 370 to the top of the terminal box), on a 1.32 x 0.45 m channel baseplate on a concrete plinth 0.24 m
# high, which puts the shaft and the two oil nozzles at the pipe centre (y 0.5).
# The PUMP cell is x 0..1 (the controller, the one block of the old model): oil in on its back (+Z) from a Main Oil Tank's suction outlet,
# out on its front (-Z) to the turbine's supply connection, a flange the size of the Lube Oil Pipe's machine flange on each of those two
# faces at the pipe centre (0.5, 0.5). The MOTOR cell is x 1..2: every object whose name starts with 'M|' is exported into it
# (tools-export-turbine-aux.py); the terminal box on the motor is where the FE goes in.
CONCRETE = material('plinth concrete', (.42, .42, .40))
PUMPGREEN = material('oil pump green', (.05, .22, .16), .3)
STARTGREEN = material('start button green', (.05, .45, .12))
PX, PY, PZ = .5, .5, .5          # the pump's nozzle axis (x) and the shaft axis (y, z)
DECK = .34                        # top of the baseplate: the motor's feet stand on it, the shaft is 160 mm above


def pump_face_flange(scene, name, z, out):
    """The pump set's nozzle on a block face, the mate of the Lube Oil Pipe's machine flange (as on the Oil Filter Housing): the size of the
    pipe's joint flanges (4/16), four studs at 45 degrees on radius 3.5/16, a gasket ring at the rim of the face, the lube oil band."""
    p, d = Vector((PX, PY, z)), Vector((0, 0, out))
    sleeve(scene, name + ' face flange', p - d * .105, p - d * .015, .25, .10, STEEL)
    sleeve(scene, name + ' face gasket', p - d * .015, p, .245, .20, DARK)
    sleeve(scene, name + ' band', p - d * .085, p - d * .045, .257, .24, BROWN)
    for i in range(4):
        a = (i + .5) * math.tau / 4
        c = p + .219 * Vector((math.cos(a), math.sin(a), 0))
        bolt(scene, name + ' face stud ' + str(i), c - d * .15, c - d * .005, .022)


def radial_fin(scene, name, x0, x1, r0, r1, angle, thick, mat):
    """A cooling fin of the motor frame: a thin plate along the shaft (x), standing radially at `angle` round the shaft axis."""
    er = Vector((0, math.cos(angle), math.sin(angle)))
    et = Vector((0, -math.sin(angle), math.cos(angle)))
    c = Vector((0, PY, PZ))
    vs = [tuple(c + Vector((x, 0, 0)) + er * r + et * s) for x in (x0, x1) for r, s in ((r0, -thick / 2), (r1, -thick / 2), (r1, thick / 2), (r0, thick / 2))]
    fs = [(0, 3, 2, 1), (4, 5, 6, 7), (0, 1, 5, 4), (3, 7, 6, 2), (0, 4, 7, 3), (1, 2, 6, 5)]
    return mesh_object(scene, name, vs, fs, mat)


def dn100_flange(scene, name, z0, z1):
    """A DN 100 PN 16 flange (220 mm across, 8 holes on a 180 mm circle) between two z planes."""
    sleeve(scene, name, (PX, PY, z0), (PX, PY, z1), .11, .05, STEEL)


scene = new_scene('BWR | rft aux oil pump')
# plinth and baseplate, each in two pieces so that the pump cell and the motor cell hold their own half
box(scene, 'plinth', (.10, 0, .20), (1.0, .24, .80), CONCRETE)
box(scene, 'M|plinth', (1.0, 0, .20), (1.56, .24, .80), CONCRETE)
for tag, x0, x1 in (('', .17, 1.0), ('M|', 1.0, 1.49)):
    box(scene, tag + 'baseplate channel front', (x0, .24, .275), (x1, .34, .315), GREY)
    box(scene, tag + 'baseplate channel back', (x0, .24, .685), (x1, .34, .725), GREY)
    box(scene, tag + 'baseplate deck', (x0, .315, .315), (x1, .33, .685), BODY)
box(scene, 'baseplate end channel', (.17, .24, .315), (.21, .34, .685), GREY)
box(scene, 'M|baseplate end channel', (1.45, .24, .315), (1.49, .34, .685), GREY)
box(scene, 'baseplate cross member', (.64, .24, .315), (.68, .33, .685), GREY)
cyl(scene, 'baseplate drain', (.17, .285, .5), (.14, .285, .5), .018, STEEL, 10)
for tag, x in (('', .25), ('', .83), ('M|', 1.41)):
    for z in (.295, .705):
        bolt(scene, tag + 'anchor bolt', (x, .34, z), (x, .375, z), .016)
        cyl(scene, tag + 'anchor washer', (x, .34, z), (x, .346, z), .026, STEEL, 10)
# the three-screw pump: casing along the shaft, inline nozzles across it
box(scene, 'pump foot', (.30, DECK, .40), (.56, DECK + .02, .60), GREY)
box(scene, 'pump pedestal', (.33, DECK + .02, .44), (.53, .42, .56), PUMPGREEN)
for x in (.32, .54):
    for z in (.42, .58):
        bolt(scene, 'pump foot bolt', (x, DECK + .02, z), (x, DECK + .04, z), .012)
cyl(scene, 'pump casing', (.26, PY, PZ), (.60, PY, PZ), .10, PUMPGREEN)
cyl(scene, 'pump end cover', (.245, PY, PZ), (.262, PY, PZ), .108, STEEL)
sleeve(scene, 'pump mounting flange', (.60, PY, PZ), (.62, PY, PZ), .125, .04, STEEL)
cyl(scene, 'pump bearing housing', (.62, PY, PZ), (.70, PY, PZ), .06, PUMPGREEN)
cyl(scene, 'pump bearing cap', (.70, PY, PZ), (.712, PY, PZ), .045, STEEL)
cyl(scene, 'pump shaft', (.712, PY, PZ), (.761, PY, PZ), .016, STEEL, 12)
for i in range(8):
    a = (i + .5) * math.tau / 8
    y, z = PY + .09 * math.cos(a), PZ + .09 * math.sin(a)
    bolt(scene, 'end cover bolt', (.235, y, z), (.262, y, z), .010)
    bolt(scene, 'mounting flange bolt', (.595, PY + .108 * math.cos(a), PZ + .108 * math.sin(a)), (.63, PY + .108 * math.cos(a), PZ + .108 * math.sin(a)), .010)
box(scene, 'pump name plate', (.36, PY + .096, .47), (.44, PY + .104, .53), PALE)
# the built-in relief valve of the "with valve" casing, on top, and a vent plug
cyl(scene, 'relief valve boss', (.47, PY + .07, PZ), (.47, PY + .14, PZ), .038, PUMPGREEN, 12)
cyl(scene, 'relief valve bonnet', (.47, PY + .14, PZ), (.47, PY + .20, PZ), .028, RED, 12)
cyl(scene, 'relief valve cap', (.47, PY + .20, PZ), (.47, PY + .225, PZ), .018, STEEL, 8)
bolt(scene, 'casing vent plug', (.31, PY + .09, PZ), (.31, PY + .115, PZ), .014)
# inline DN 100 nozzles, 270 mm face to face
cyl(scene, 'suction nozzle', (PX, PY, PZ + .07), (PX, PY, .613), .062, PUMPGREEN)
dn100_flange(scene, 'pump suction flange', .613, .635)
cyl(scene, 'discharge nozzle', (PX, PY, PZ - .07), (PX, PY, .387), .062, PUMPGREEN)
dn100_flange(scene, 'pump discharge flange', .387, .365)
# suction spool to the back face: flange, DN 100 pipe, reducer up to the game pipe's size, the face flange; a compound gauge
dn100_flange(scene, 'suction spool flange', .635, .657)
cyl(scene, 'suction spool pipe', (PX, PY, .657), (PX, PY, .80), .057, BODY)
cone(scene, 'suction spool reducer', (PX, PY, .80), (PX, PY, .86), .057, .10, BODY)
cyl(scene, 'suction face nozzle', (PX, PY, .86), (PX, PY, .985), .10, BODY)
pump_face_flange(scene, 'suction', 1.0, 1)
# discharge spool to the front face: a wafer check valve clamped between the flanges (an idle pump must not be turned backwards by the
# header), DN 100 pipe, reducer, the face flange; a pressure gauge
cyl(scene, 'discharge check valve', (PX, PY, .365), (PX, PY, .315), .082, RED)
dn100_flange(scene, 'discharge spool flange', .315, .293)
cyl(scene, 'discharge spool pipe', (PX, PY, .293), (PX, PY, .20), .057, BODY)
cone(scene, 'discharge spool reducer', (PX, PY, .20), (PX, PY, .14), .057, .10, BODY)
cyl(scene, 'discharge face nozzle', (PX, PY, .14), (PX, PY, .015), .10, BODY)
pump_face_flange(scene, 'discharge', 0.0, -1)
for i in range(8):
    a = (i + .5) * math.tau / 8
    x, y = PX + .09 * math.cos(a), PY + .09 * math.sin(a)
    bolt(scene, 'suction flange bolt', (x, y, .603), (x, y, .667), .010)
    bolt(scene, 'discharge flange stud', (x, y, .397), (x, y, .283), .010)
cyl(scene, 'discharge gauge stem', (PX, PY + .055, .245), (PX, PY + .17, .245), .010, STEEL, 8)
cyl(scene, 'discharge gauge cock', (PX - .02, PY + .11, .245), (PX + .02, PY + .11, .245), .008, RED, 8)
cyl(scene, 'discharge pressure gauge', (PX, PY + .21, .262), (PX, PY + .21, .232), .045, STEEL, 16)
lens_disc(scene, 'discharge gauge dial', (PX, PY + .21, .232), (PX, PY + .21, .227), .038, PALE)
cyl(scene, 'suction gauge stem', (PX, PY + .055, .73), (PX, PY + .17, .73), .010, STEEL, 8)
cyl(scene, 'suction gauge cock', (PX - .02, PY + .11, .73), (PX + .02, PY + .11, .73), .008, RED, 8)
cyl(scene, 'suction compound gauge', (PX, PY + .21, .713), (PX, PY + .21, .743), .045, STEEL, 16)
cyl(scene, 'suction gauge dial', (PX, PY + .21, .743), (PX, PY + .21, .748), .038, PALE, 16)
# coupling under its guard (the pump cell's; a pump from before the two-block model shows its bare coupling guard until its motor is set)
cyl(scene, 'coupling hub pump side', (.745, PY, PZ), (.815, PY, PZ), .05, STEEL, 16)
cyl(scene, 'coupling element', (.815, PY, PZ), (.835, PY, PZ), .058, DARK, 16)
cyl(scene, 'coupling hub motor side', (.835, PY, PZ), (.895, PY, PZ), .05, STEEL, 16)
sleeve(scene, 'coupling guard', (.725, PY, PZ), (.898, PY, PZ), .10, .092, YELLOW)
box(scene, 'coupling guard skirt front', (.725, DECK, PZ - .10), (.898, PY, PZ - .092), YELLOW)
box(scene, 'coupling guard skirt back', (.725, DECK, PZ + .092), (.898, PY, PZ + .10), YELLOW)
box(scene, 'coupling guard foot front', (.725, DECK, PZ - .14), (.898, DECK + .008, PZ - .092), YELLOW)
box(scene, 'coupling guard foot back', (.725, DECK, PZ + .092), (.898, DECK + .008, PZ + .14), YELLOW)
# the motor, IEC 160L: drive end at x .90, 492.5 mm of body and cowl behind the 110 mm shaft extension
cyl(scene, 'M|motor shaft', (.79, PY, PZ), (.90, PY, PZ), .021, STEEL, 12)
cyl(scene, 'M|motor drive end shield', (.90, PY, PZ), (.945, PY, PZ), .145, BLUE)
cyl(scene, 'M|motor bearing cap', (.888, PY, PZ), (.90, PY, PZ), .055, BLUE, 16)
cyl(scene, 'M|motor frame', (.945, PY, PZ), (1.245, PY, PZ), .128, BLUE)
cyl(scene, 'M|motor non-drive end shield', (1.245, PY, PZ), (1.275, PY, PZ), .145, BLUE)
for i in range(32):
    a = i * math.tau / 32
    up = math.cos(a)        # 1 at the top (terminal box), -1 at the bottom (between the feet)
    if up > .86 or up < -.80:
        continue
    radial_fin(scene, 'M|motor cooling fin', .95, 1.24, .12, .155, a, .008, BLUE)
cyl(scene, 'M|motor fan cowl', (1.275, PY, PZ), (1.3925, PY, PZ), .155, STEEL)
sleeve(scene, 'M|fan cowl grille ring', (1.3925, PY, PZ), (1.398, PY, PZ), .13, .035, DARK)
cyl(scene, 'M|fan cowl grille boss', (1.3925, PY, PZ), (1.399, PY, PZ), .035, STEEL, 12)
for z in (PZ - .127, PZ + .127):
    box(scene, 'M|motor foot', (.991, DECK, z - .028), (1.279, DECK + .02, z + .028), BLUE)
    s = 1 if z > PZ else -1
    box(scene, 'M|motor foot web', (1.01, DECK + .02, z - .028 if s > 0 else z - .045), (1.26, PY - .07, z + .045 if s > 0 else z + .028), BLUE)
    for x in (1.008, 1.262):
        bolt(scene, 'M|motor foot bolt', (x, DECK + .02, z + s * .008), (x, DECK + .04, z + s * .008), .012)
box(scene, 'M|motor terminal box', (1.02, PY + .12, PZ - .085), (1.23, PY + .20, PZ + .085), BLUE)
box(scene, 'M|terminal box lid', (1.015, PY + .20, PZ - .09), (1.235, PY + .21, PZ + .09), STEEL)
for x in (1.03, 1.22):
    for z in (PZ - .075, PZ + .075):
        bolt(scene, 'M|terminal box lid screw', (x, PY + .21, z), (x, PY + .216, z), .007)
box(scene, 'M|motor rating plate', (1.06, PY + .02, PZ - .158), (1.18, PY + .08, PZ - .152), PALE)
for x in (.975, 1.262):
    sleeve(scene, 'M|lifting eye', (x, PY + .165, PZ - .008), (x, PY + .165, PZ + .008), .028, .014, STEEL, 12)
    cyl(scene, 'M|lifting eye shank', (x, PY + .12, PZ), (x, PY + .14, PZ), .012, STEEL, 8)
# the FE supply: two cable glands on the terminal box, a conduit from one down to the floor and to the local control station
cyl(scene, 'M|cable gland supply', (1.09, PY + .16, PZ + .085), (1.09, PY + .16, PZ + .115), .022, DARK, 10)
cyl(scene, 'M|cable gland control', (1.18, PY + .16, PZ + .085), (1.18, PY + .16, PZ + .20), .020, DARK, 10)
cyl(scene, 'M|control conduit run', (1.17, PY + .16, PZ + .20), (1.62, PY + .16, PZ + .20), .018, DARK, 10)
cyl(scene, 'M|control conduit drop', (1.62, PY + .17, PZ + .20), (1.62, 0, PZ + .20), .018, DARK, 10)
cyl(scene, 'M|control conduit floor run', (1.61, .02, PZ + .20), (1.75, .02, PZ + .20), .018, DARK, 10)
cyl(scene, 'M|control conduit to the post', (1.74, .02, PZ + .21), (1.74, .02, .32), .018, DARK, 10)
box(scene, 'M|conduit clip', (1.60, .40, PZ + .175), (1.64, .43, PZ + .225), STEEL)
# local start/stop station on a post beside the motor, facing the front
box(scene, 'M|control station base', (1.68, 0, .24), (1.80, .012, .36), GREY)
box(scene, 'M|control station post', (1.72, .012, .28), (1.76, .80, .32), GREY)
box(scene, 'M|control station', (1.67, .78, .255), (1.81, .98, .335), GREY)
box(scene, 'M|control station rain hood', (1.66, .98, .235), (1.82, .99, .34), STEEL)
cyl(scene, 'M|start button', (1.74, .92, .255), (1.74, .92, .243), .020, STARTGREEN, 12)
cyl(scene, 'M|stop button', (1.74, .85, .255), (1.74, .85, .243), .020, RED, 12)
box(scene, 'M|control station label', (1.70, .955, .2535), (1.78, .97, .255), PALE)
export_scene(scene, 'rft_aux_oil_pump.json', {'size': [2, 1, 1], 'controller': [0, 0, 0], 'ports': []})


# ---- generator cooling skid at full size: 5 blocks wide, 3 deep, 2 high (TURBINE-AUX.md, "The full-size Generator Cooling Skid").
# A stator cooling water unit and a generator gas station on one U-shaped skid, after real equipment (the references are in TURBINE-AUX.md):
#   the stator cooling water unit (the three eastern columns, on the left seen from the front): two 100 % pump sets under a horizontal
#   stator water tank, two 100 % plate heat exchangers (1.94 m high, 0.61 m wide plates), a duplex filter, a mixed-bed deionizer vessel
#   and the local panel; the two cooling water flanges are on the east face, cold in at the back cell and warmed out at the front cell;
#   the gas station (the two western columns): a rack of four hydrogen and two carbon dioxide cylinders (229 mm x 1.3 m) on a manifold,
#   the gas control board with the purity analyser, and a twin-tower hydrogen dryer (1.10 m x 0.92 m) in its cage.
# The back row (+Z) stands against the generator; the cell missing at the middle of the back is the pipe chase under the shaft end.
# It is drawn with the water unit at low X and mirrored at the end, so that the flanges are on the left seen from the front.
CABINET = material('cabinet grey', (.50, .53, .52), .2)
LAMPRED = material('running lamp red', (.85, .05, .03))
LAMPGREEN = material('standby lamp green', (.05, .65, .15))
CO2GREY = material('carbon dioxide cylinder', (.20, .22, .23), .4)
SKID_W, SKID_D, SKID_H = 5, 3, 2


def big_cooling_skid():
    scene = new_scene('BWR | generator cooling skid big')
    DK = .12

    def gauge(name, x, y, z, r=.055):
        """A dial gauge looking to the front (-Z), its back at z."""
        cyl(scene, name + ' case', (x, y, z), (x, y, z - .035), r, YELLOW, 14)
        cyl(scene, name + ' dial', (x, y, z - .035), (x, y, z - .04), r * .84, PALE, 14)
        box(scene, name + ' needle', (x - .005, y, z - .045), (x + .005, y + r * .7, z - .04), RED)

    def handwheel(name, x, y, z, axis, r=.06):
        """A small valve with a red handwheel on a stem along axis (a unit vector), on a line through (x, y, z)."""
        ax = Vector(axis)
        p = Vector((x, y, z))
        ball(scene, name + ' body', (x, y, z), r * .75, STEEL, 10, 5)
        cyl(scene, name + ' stem', (x, y, z), tuple(p + ax * (r + .07)), .012, STEEL, 8)
        sleeve(scene, name + ' handwheel', tuple(p + ax * (r + .06)), tuple(p + ax * (r + .075)), r, r * .72, RED, 12)
        cyl(scene, name + ' handwheel hub', tuple(p + ax * (r + .06)), tuple(p + ax * (r + .075)), r * .3, RED, 8)

    # -- the skid: three bays of channel with a deck plate, U-shaped in plan
    for x0, x1, z1 in ((.04, 1.98, 2.96), (1.98, 3.02, 1.96), (3.02, 4.96, 2.96)):
        box(scene, 'skid deck plate', (x0, .08, .04), (x1, DK, z1), BODY)
        box(scene, 'skid channel (front)', (x0, 0, .04), (x1, .10, .12), GREY)
        box(scene, 'skid channel (back)', (x0, 0, z1 - .08), (x1, .10, z1), GREY)
    for x, z1 in ((.04, 2.96), (1.90, 2.96), (3.02, 2.96), (4.88, 2.96), (.98, 2.96), (3.96, 2.96), (2.46, 1.96)):
        box(scene, 'skid cross channel', (x, 0, .12), (x + .08, .10, z1 - .08), GREY)
    for x in (.10, 1.92, 3.08, 4.90):
        for z in (.10, 2.90):
            box(scene, 'lifting lug', (x - .04, .10, z - .015), (x + .04, .20, z + .015), YELLOW)
            bolt(scene, 'anchor bolt', (x, .10, z + (.05 if z < 1 else -.05)), (x, .135, z + (.05 if z < 1 else -.05)), .02)

    # -- the two plate heat exchangers (frame plate to the outside, the cooling water nozzles on it; the stator water on the pressure plate)
    def plate_hx(name, zc, s):
        x0 = .45
        box(scene, name + ' frame plate', (x0, DK, zc - .305), (x0 + .06, 1.90, zc + .305), BLUE)
        box(scene, name + ' plate pack', (x0 + .06, DK + .20, zc - .26), (x0 + .80, 1.80, zc + .26), STEEL)
        for i in range(1, 10):
            x = x0 + .06 + i * .074
            box(scene, name + ' plate gasket', (x - .006, DK + .195, zc - .265), (x + .006, 1.805, zc + .265), DARK)
        box(scene, name + ' pressure plate', (x0 + .80, DK + .10, zc - .305), (x0 + .86, 1.86, zc + .305), BLUE)
        box(scene, name + ' carrying bar', (x0, 1.90, zc - .04), (x0 + 1.20, 1.97, zc + .04), GREY)
        box(scene, name + ' guide bar', (x0 + .06, DK + .10, zc - .03), (x0 + 1.14, DK + .15, zc + .03), GREY)
        box(scene, name + ' support column', (x0 + 1.14, DK, zc - .05), (x0 + 1.20, 1.97, zc + .05), GREY)
        box(scene, name + ' name plate', (x0 - .006, 1.05, zc - .10), (x0, 1.20, zc + .10), YELLOW)
        for dz in (-.285, .285):
            for y in (.42, .80, 1.18, 1.56):
                cyl(scene, name + ' tie bolt', (x0 - .04, y, zc + dz), (x0 + .93, y, zc + dz), .014, STEEL, 8)
                cyl(scene, name + ' tie bolt nut', (x0 - .03, y, zc + dz), (x0, y, zc + dz), .028, STEEL, 6)
                cyl(scene, name + ' tie bolt nut', (x0 + .86, y, zc + dz), (x0 + .89, y, zc + dz), .028, STEEL, 6)
        for y in (.5, 1.55):
            # cooling water, on the frame plate
            sleeve(scene, name + ' cooling water nozzle', (.22, y, zc + s * .15), (x0, y, zc + s * .15), .085, .06, BODY, 14)
            sleeve(scene, name + ' cooling water nozzle flange', (x0 - .05, y, zc + s * .15), (x0 - .02, y, zc + s * .15), .12, .08, STEEL, 14)
            # stator water, on the pressure plate
            sleeve(scene, name + ' stator water nozzle', (x0 + .86, y, zc - s * .15), (1.48, y, zc - s * .15), .07, .05, STEEL, 14)
            sleeve(scene, name + ' stator water nozzle flange', (x0 + .88, y, zc - s * .15), (x0 + .91, y, zc - s * .15), .105, .07, STEEL, 14)

    plate_hx('cooler A', 2.60, 1)
    plate_hx('cooler B', 1.90, -1)
    # the cooling water: cold in at the back cell's flange into the lower header, warmed out of the upper header, forward and down to the front cell's flange
    for name, z in (('cold water in', 2.5), ('warm water out', .5)):
        sleeve(scene, name + ' bore', (0, .5, z), (.20, .5, z), .225, .19, BODY)
        cyl(scene, name + ' header box', (.20, .5, z), (.34, .5, z), .235, BLUE, 20)
        flange(scene, name, (0, .5, z), (-1, 0, 0), radius=.30, bolts=8, band=TEAL)
    pipe_run(scene, 'cold water header', ((.22, .5, 1.75), (.22, .5, 2.75)), .10, BODY, 14)
    for z in (1.75, 2.75):
        ball(scene, 'cold water header end', (.22, .5, z), .10, BODY, 12, 6)
    pipe_run(scene, 'warm water header', ((.22, 1.55, 2.75), (.22, 1.55, .5), (.22, .72, .5)), .10, BODY, 14)
    ball(scene, 'warm water header end', (.22, 1.55, 2.75), .10, BODY, 12, 6)
    for z in (2.2, 1.2):
        sleeve(scene, 'cooling water band', (.22, 1.55, z - .06), (.22, 1.55, z + .06), .106, .09, TEAL, 14)
    sleeve(scene, 'cooling water band', (.22, .5, 2.19), (.22, .5, 2.31), .106, .09, TEAL, 14)
    handwheel('cold water isolating valve', .22, .5, 2.10, (0, 1, 0), .07)
    handwheel('warm water isolating valve', .22, 1.55, .95, (0, 1, 0), .07)
    for z in (.5, 1.45, 2.4):
        box(scene, 'header support', (.19, DK, z + .13), (.25, 1.45 if z < 2 else .40, z + .17), GREY)

    # -- the two 100 % stator water pump sets, motor to the outside
    def pump_set(name, zc, running):
        box(scene, name + ' baseplate', (.55, DK, zc - .20), (1.80, DK + .06, zc + .20), GREY)
        cyl(scene, name + ' motor', (.64, .5, zc), (1.12, .5, zc), .17, BLUE, 20)
        for x in (.72, .80, .88, .96, 1.04):
            sleeve(scene, name + ' motor fin', (x - .012, .5, zc), (x + .012, .5, zc), .182, .16, BLUE, 20)
        cyl(scene, name + ' motor fan cover', (.57, .5, zc), (.64, .5, zc), .155, STEEL, 20)
        cyl(scene, name + ' motor end shield', (1.12, .5, zc), (1.15, .5, zc), .15, STEEL, 20)
        box(scene, name + ' motor terminal box', (.80, .64, zc - .08), (1.00, .76, zc + .08), BLUE)
        box(scene, name + ' terminal box lid', (.795, .76, zc - .085), (1.005, .775, zc + .085), STEEL)
        for x in (.70, 1.06):
            box(scene, name + ' motor foot', (x - .04, DK + .06, zc - .16), (x + .04, .36, zc + .16), BLUE)
        box(scene, name + ' coupling guard', (1.15, .38, zc - .11), (1.30, .62, zc + .11), YELLOW)
        cyl(scene, name + ' bearing frame', (1.30, .5, zc), (1.50, .5, zc), .095, BODY, 16)
        box(scene, name + ' bearing pedestal', (1.34, DK + .06, zc - .08), (1.46, .42, zc + .08), BODY)
        cyl(scene, name + ' pump casing', (1.50, .5, zc), (1.66, .5, zc), .21, STEEL, 24)
        sleeve(scene, name + ' casing cover ring', (1.50, .5, zc), (1.53, .5, zc), .225, .10, BODY, 24)
        box(scene, name + ' casing foot', (1.52, DK + .06, zc - .13), (1.64, .32, zc + .13), BODY)
        sleeve(scene, name + ' suction nozzle', (1.66, .5, zc), (1.93, .5, zc), .075, .055, STEEL, 14)
        sleeve(scene, name + ' suction flange', (1.74, .5, zc), (1.77, .5, zc), .115, .07, STEEL, 14)
        cyl(scene, name + ' discharge nozzle', (1.58, .66, zc), (1.58, .98, zc), .062, STEEL, 14)
        sleeve(scene, name + ' discharge flange', (1.58, .76, zc), (1.58, .79, zc), .105, .06, STEEL, 14)
        handwheel(name + ' discharge valve', 1.58, .88, zc, (0, 0, -1), .055)
        box(scene, name + ' rating plate', (.84, .50, zc - .178), (.98, .58, zc - .172), PALE)

    pump_set('stator pump A', .45, True)
    pump_set('stator pump B', 1.10, False)
    pipe_run(scene, 'pump suction header', ((1.93, .5, .45), (1.93, .5, 1.10)), .075, STEEL, 14)
    for z in (.45, 1.10):
        ball(scene, 'pump suction header end', (1.93, .5, z), .078, STEEL, 12, 6)
    cyl(scene, 'tank outlet to the pumps', (1.93, .5, .775), (1.93, 1.36, .775), .075, STEEL, 14)
    pipe_run(scene, 'pump discharge header', ((1.58, .98, .45), (1.58, .98, 1.42), (1.58, 1.55, 1.42), (1.48, 1.55, 1.42), (1.48, 1.55, 2.45)), .062, STEEL, 12)
    ball(scene, 'pump discharge header end', (1.58, .98, .45), .066, STEEL, 12, 6)
    ball(scene, 'pump discharge header end', (1.48, 1.55, 2.45), .066, STEEL, 12, 6)
    # cooled water from the lower nozzles to the duplex filter
    pipe_run(scene, 'cooled stator water line', ((1.48, .5, 2.45), (1.48, .5, 1.62), (2.16, .5, 1.62)), .062, STEEL, 12)
    ball(scene, 'cooled stator water line end', (1.48, .5, 2.45), .066, STEEL, 12, 6)

    # -- the stator water tank over the pumps, on a frame
    for x in (.80, 1.76):
        for z in (.16, 1.40):
            box(scene, 'tank frame post', (x - .03, DK, z - .03), (x + .03, 1.06, z + .03), GREY)
        box(scene, 'tank frame beam', (x - .04, 1.06, .12), (x + .04, 1.12, 1.44), GREY)
        box(scene, 'tank saddle', (x - .04, 1.12, .50), (x + .04, 1.24, 1.05), GREY)
    for z in (.16, 1.40):
        box(scene, 'tank frame tie', (.80, .98, z - .02), (1.76, 1.02, z + .02), GREY)
    cyl(scene, 'stator water tank', (.66, 1.5, .775), (1.90, 1.5, .775), .40, STEEL, 28)
    for x0, x1 in ((.66, .60), (1.90, 1.96)):
        cone(scene, 'tank dished head', (x0, 1.5, .775), (x1, 1.5, .775), .40, .30, STEEL, 28)
    for x in (.86, 1.70):
        sleeve(scene, 'tank band', (x - .02, 1.5, .775), (x + .02, 1.5, .775), .408, .39, BLUE, 28)
    sleeve(scene, 'tank manhole', (1.28, 1.88, .775), (1.28, 1.95, .775), .13, .0, STEEL, 16)
    cyl(scene, 'tank vent (gas detraining)', (.95, 1.88, .775), (.95, 1.98, .775), .035, STEEL, 10)
    box(scene, 'tank level gauge frame', (1.20, 1.20, .355), (1.30, 1.80, .385), STEEL)
    box(scene, 'tank level gauge glass', (1.225, 1.23, .345), (1.275, 1.77, .36), GLASS)
    box(scene, 'tank level (water)', (1.23, 1.23, .342), (1.27, 1.58, .347), TEAL)
    box(scene, 'tank name plate', (1.45, 1.42, .368), (1.70, 1.56, .376), YELLOW)

    # -- the middle bay: the local panel at the front, the deionizer behind it, the duplex filter behind that
    box(scene, 'local panel cabinet', (2.10, DK + .10, .10), (2.90, 1.92, .42), CABINET)
    box(scene, 'local panel plinth', (2.12, DK, .12), (2.88, DK + .10, .40), DARK)
    box(scene, 'local panel door', (2.13, .30, .09), (2.87, 1.88, .10), PALE)
    box(scene, 'local panel rain hood', (2.08, 1.92, .06), (2.92, 1.94, .44), STEEL)
    box(scene, 'local panel door handle', (2.16, .95, .075), (2.19, 1.15, .09), DARK)
    for i, x in enumerate((2.70, 2.50, 2.30)):
        gauge('panel gauge ' + 'ABC'[i], x, 1.66, .09, .075)
    box(scene, 'conductivity meter', (2.52, 1.30, .08), (2.78, 1.48, .09), DARK)
    box(scene, 'conductivity meter display', (2.55, 1.33, .074), (2.75, 1.45, .08), GLASS)
    box(scene, 'flow meter', (2.22, 1.30, .08), (2.44, 1.48, .09), DARK)
    box(scene, 'flow meter display', (2.25, 1.33, .074), (2.41, 1.45, .08), GLASS)
    # pump A running (red lamp), pump B on standby (green lamp): right is start, left is stop (the mod's control switch convention)
    for x, lamp, name in ((2.66, LAMPRED, 'pump A'), (2.34, LAMPGREEN, 'pump B')):
        cyl(scene, name + ' lamp', (x, 1.14, .09), (x, 1.14, .065), .035, lamp, 12)
        sleeve(scene, name + ' lamp bezel', (x, 1.14, .09), (x, 1.14, .078), .045, .033, STEEL, 12)
        cyl(scene, name + ' switch collar', (x, .98, .09), (x, .98, .078), .05, STEEL, 12)
        yaw_box(scene, name + ' switch handle', (x, .98, .062), (.012, .045, .016), 0, DARK)
        box(scene, name + ' label', (x - .07, .86, .086), (x + .07, .90, .09), YELLOW)
    box(scene, 'panel name plate', (2.36, 1.76, .086), (2.64, 1.83, .09), YELLOW)
    cyl(scene, 'panel supply conduit', (2.80, DK, .47), (2.80, 1.60, .47), .025, DARK, 10)
    cyl(scene, 'panel supply conduit to the cabinet', (2.80, 1.60, .47), (2.80, 1.60, .42), .025, DARK, 10)
    box(scene, 'FE terminal box', (2.70, .30, .42), (2.90, .60, .52), BLUE)
    box(scene, 'FE terminal box lid', (2.695, .295, .52), (2.905, .605, .532), STEEL)
    # the mixed-bed deionizer
    for a in range(3):
        ang = a * math.tau / 3 + .5
        lx, lz = 2.5 + .22 * math.cos(ang), .98 + .22 * math.sin(ang)
        box(scene, 'deionizer leg', (lx - .025, DK, lz - .025), (lx + .025, .50, lz + .025), GREY)
    cone(scene, 'deionizer bottom head', (2.5, .36, .98), (2.5, .46, .98), .12, .27, STEEL, 24)
    cyl(scene, 'deionizer vessel', (2.5, .46, .98), (2.5, 1.58, .98), .27, STEEL, 24)
    sleeve(scene, 'deionizer body flange', (2.5, 1.58, .98), (2.5, 1.63, .98), .32, .0, BODY, 24)
    cone(scene, 'deionizer top head', (2.5, 1.63, .98), (2.5, 1.74, .98), .27, .12, STEEL, 24)
    for i in range(10):
        ang = i * math.tau / 10
        bolt(scene, 'deionizer flange bolt', (2.5 + .295 * math.cos(ang), 1.56, .98 + .295 * math.sin(ang)), (2.5 + .295 * math.cos(ang), 1.655, .98 + .295 * math.sin(ang)), .014)
    cyl(scene, 'deionizer resin fill nozzle', (2.5, 1.74, .98), (2.5, 1.84, .98), .06, STEEL, 12)
    cyl(scene, 'deionizer resin fill cap', (2.5, 1.84, .98), (2.5, 1.87, .98), .085, BODY, 12)
    box(scene, 'deionizer sight glass frame', (2.44, .80, .70), (2.56, 1.20, .72), STEEL)
    box(scene, 'deionizer sight glass', (2.46, .82, .695), (2.54, 1.18, .705), GLASS)
    box(scene, 'deionizer name plate', (2.42, 1.30, .704), (2.58, 1.40, .712), YELLOW)
    pipe_run(scene, 'deionizer feed line', ((2.50, 1.30, 1.62), (2.50, 1.30, 1.36), (2.50, 1.68, 1.36), (2.50, 1.68, 1.14)), .028, STEEL, 8)
    pipe_run(scene, 'deionizer return line', ((2.5, .40, .98), (2.5, .26, .98), (2.02, .26, .98), (2.02, .26, .775), (1.93, .26, .775)), .028, STEEL, 8)
    handwheel('deionizer feed valve', 2.50, 1.50, 1.36, (0, 0, 1), .045)
    box(scene, 'conductivity cell', (2.20, .20, .93), (2.32, .32, 1.03), BLUE)
    # the duplex filter with its changeover lever and differential pressure gauge
    for i, x in enumerate((2.26, 2.74)):
        box(scene, 'filter pedestal', (x - .10, DK, 1.52), (x + .10, .32, 1.72), GREY)
        cyl(scene, 'filter housing', (x, .32, 1.62), (x, 1.22, 1.62), .15, STEEL, 20)
        sleeve(scene, 'filter cover flange', (x, 1.22, 1.62), (x, 1.27, 1.62), .185, .0, BODY, 20)
        cone(scene, 'filter cover', (x, 1.27, 1.62), (x, 1.34, 1.62), .15, .07, STEEL, 20)
        cyl(scene, 'filter vent', (x, 1.34, 1.62), (x, 1.40, 1.62), .02, STEEL, 8)
        for k in range(6):
            ang = k * math.tau / 6
            bolt(scene, 'filter cover bolt', (x + .168 * math.cos(ang), 1.20, 1.62 + .168 * math.sin(ang)), (x + .168 * math.cos(ang), 1.30, 1.62 + .168 * math.sin(ang)), .012)
    cyl(scene, 'filter changeover valve', (2.41, .5, 1.62), (2.59, .5, 1.62), .075, BODY, 14)
    cyl(scene, 'filter changeover stem', (2.5, .5, 1.62), (2.5, .5, 1.44), .018, STEEL, 8)
    box(scene, 'filter changeover lever', (2.48, .49, 1.42), (2.66, .51, 1.45), RED)
    cyl(scene, 'filter outlet manifold', (2.41, 1.02, 1.62), (2.59, 1.02, 1.62), .05, STEEL, 12)
    gauge('filter differential pressure gauge', 2.5, 1.02, 1.56, .06)
    # filtered water to the generator and the return from it: two nozzles on the back face
    pipe_run(scene, 'stator water supply to the generator', ((2.26, 1.02, 1.62), (2.08, 1.02, 1.62), (2.08, 1.02, 1.86), (1.85, 1.02, 1.86), (1.85, 1.02, 2.94)), .058, STEEL, 12)
    pipe_run(scene, 'stator water return from the generator', ((1.85, 1.78, 2.94), (1.85, 1.78, 1.04)), .058, STEEL, 12)
    for y in (1.02, 1.78):
        sleeve(scene, 'stator water nozzle flange', (1.85, y, 2.93), (1.85, y, 2.97), .11, .05, STEEL, 14)
        sleeve(scene, 'stator water band', (1.85, y, 2.70), (1.85, y, 2.80), .064, .05, BLUE, 12)

    # -- the gas station: the cylinder rack with its manifold at the front
    box(scene, 'cylinder rack tray', (3.12, DK, .14), (4.94, DK + .04, .52), GREY)
    for x in (3.14, 4.33, 4.92):
        box(scene, 'cylinder rack post', (x - .025, DK, .50), (x + .025, 1.74, .55), GREY)
    box(scene, 'cylinder rack top rail', (3.115, 1.70, .50), (4.945, 1.74, .55), GREY)
    for y in (.55, 1.05):
        box(scene, 'cylinder rack back rail', (3.115, y, .50), (4.945, y + .04, .53), GREY)
        box(scene, 'cylinder restraint bar', (3.115, y, .17), (4.945, y + .025, .185), STEEL)
        for x in (3.14, 4.33, 4.92):
            box(scene, 'restraint bar bracket', (x - .012, y, .185), (x + .012, y + .025, .50), STEEL)
    cylinders = [(3.30, True), (3.58, True), (3.86, True), (4.14, True), (4.52, False), (4.78, False)]
    for cx, hydrogen in cylinders:
        mat = PALE if hydrogen else CO2GREY
        name = 'hydrogen cylinder' if hydrogen else 'carbon dioxide cylinder'
        cyl(scene, name, (cx, DK + .04, .32), (cx, 1.33, .32), .115, mat, 20)
        cone(scene, name + ' shoulder', (cx, 1.33, .32), (cx, 1.43, .32), .115, .045, mat, 20)
        cyl(scene, name + ' neck ring', (cx, 1.43, .32), (cx, 1.455, .32), .05, mat, 12)
        cyl(scene, name + ' valve', (cx, 1.455, .32), (cx, 1.53, .32), .028, STEAMBAND, 10)
        cyl(scene, name + ' valve handwheel', (cx, 1.53, .32), (cx, 1.545, .32), .04, RED if hydrogen else STEEL, 10)
        pipe_run(scene, name + ' pigtail', ((cx, 1.49, .32), (cx, 1.49, .40), (cx, 1.62, .40), (cx, 1.62, .47)), .010, STEEL, 6)
    cyl(scene, 'hydrogen manifold', (3.20, 1.62, .47), (4.24, 1.62, .47), .03, STEEL, 10)
    cyl(scene, 'carbon dioxide manifold', (4.42, 1.62, .47), (4.86, 1.62, .47), .03, STEEL, 10)
    sleeve(scene, 'hydrogen manifold band', (3.70, 1.62, .47), (3.76, 1.62, .47), .034, .02, RED, 10)
    box(scene, 'hydrogen rack sign', (3.42, 1.76, .51), (4.02, 1.92, .525), YELLOW)
    box(scene, 'hydrogen rack sign post', (3.70, 1.74, .515), (3.74, 1.77, .535), GREY)
    # the gas control board: regulators, the purge line, the purity analyser
    for x in (3.34, 4.46):
        box(scene, 'gas board post', (x - .025, DK, 1.20), (x + .025, 1.80, 1.25), GREY)
    box(scene, 'gas control board', (3.30, .55, 1.185), (4.50, 1.80, 1.20), CABINET)
    pipe_run(scene, 'hydrogen feed line', ((3.22, 1.62, .47), (3.22, 1.62, 1.14), (3.22, 1.35, 1.14), (3.22, 1.35, 2.94)), .026, STEEL, 8)
    sleeve(scene, 'hydrogen feed nozzle flange', (3.22, 1.35, 2.93), (3.22, 1.35, 2.97), .07, .02, STEEL, 12)
    sleeve(scene, 'hydrogen feed band', (3.22, 1.35, 2.60), (3.22, 1.35, 2.70), .031, .02, RED, 10)
    pipe_run(scene, 'carbon dioxide purge line', ((4.42, 1.62, .47), (4.42, 1.62, 1.14), (4.42, 1.10, 1.14), (3.22, 1.10, 1.14), (3.22, 1.35, 1.14)), .026, STEEL, 8)
    handwheel('carbon dioxide purge valve', 4.20, 1.10, 1.14, (0, 0, -1), .05)
    handwheel('carbon dioxide stop valve', 3.50, 1.10, 1.14, (0, 0, -1), .05)
    handwheel('hydrogen feed valve', 3.22, 1.35, 1.70, (0, 1, 0), .05)
    cyl(scene, 'hydrogen pressure regulator', (3.22, 1.48, 1.14), (3.22, 1.48, 1.04), .055, YELLOW, 12)
    gauge('hydrogen supply pressure gauge', 3.42, 1.66, 1.185, .05)
    gauge('casing pressure gauge', 4.36, 1.66, 1.185, .05)
    box(scene, 'purity analyser', (3.62, 1.26, 1.03), (4.14, 1.74, 1.185), DARK)
    box(scene, 'purity analyser display', (3.68, 1.50, 1.022), (4.08, 1.68, 1.03), GLASS)
    box(scene, 'purity analyser name plate', (3.68, 1.32, 1.024), (3.92, 1.38, 1.03), YELLOW)
    cyl(scene, 'purity analyser lamp', (4.02, 1.36, 1.03), (4.02, 1.36, 1.01), .025, LAMPGREEN, 10)
    pipe_run(scene, 'analyser sample line', ((3.62, 1.30, 1.10), (3.30, 1.30, 1.10), (3.30, 1.35, 1.10)), .008, STEEL, 6)
    box(scene, 'gas board sign', (3.62, .70, 1.177), (4.14, .86, 1.185), YELLOW)

    # -- the twin-tower hydrogen dryer in its cage (1.10 m wide, 0.92 m deep), at the back
    X0, X1, Z0, Z1 = 3.50, 4.60, 1.95, 2.87
    box(scene, 'dryer base frame', (X0, DK, Z0), (X1, DK + .08, Z1), GREY)
    for x in (X0 + .02, X1 - .02):
        for z in (Z0 + .02, Z1 - .02):
            box(scene, 'dryer cage post', (x - .02, DK + .08, z - .02), (x + .02, 1.94, z + .02), GREY)
    for y in (1.02, 1.90):
        box(scene, 'dryer cage rail (front)', (X0, y, Z0), (X1, y + .04, Z0 + .04), GREY)
        box(scene, 'dryer cage rail (back)', (X0, y, Z1 - .04), (X1, y + .04, Z1), GREY)
        box(scene, 'dryer cage rail (side)', (X0, y, Z0), (X0 + .04, y + .04, Z1), GREY)
        box(scene, 'dryer cage rail (side)', (X1 - .04, y, Z0), (X1, y + .04, Z1), GREY)
    for i, x in enumerate((3.80, 4.30)):
        for dz in (-.13, .13):
            box(scene, 'dryer tower leg', (x - .02, DK + .08, 2.50 + dz - .02), (x + .02, .52, 2.50 + dz + .02), GREY)
        cone(scene, 'dryer tower bottom head', (x, .40, 2.50), (x, .50, 2.50), .08, .19, BLUE, 20)
        cyl(scene, 'dryer tower', (x, .50, 2.50), (x, 1.58, 2.50), .19, BLUE, 20)
        cone(scene, 'dryer tower top head', (x, 1.58, 2.50), (x, 1.68, 2.50), .19, .08, BLUE, 20)
        sleeve(scene, 'dryer tower band', (x, 1.00, 2.50), (x, 1.05, 2.50), .196, .18, STEEL, 20)
        box(scene, 'dryer heater terminal box', (x - .07, .62, 2.27), (x + .07, .80, 2.32), CABINET)
        cyl(scene, 'dryer tower pipe (top)', (x, 1.68, 2.50), (x, 1.76, 2.50), .04, STEEL, 10)
        cyl(scene, 'dryer tower pipe (bottom)', (x, .30, 2.50), (x, .40, 2.50), .04, STEEL, 10)
        box(scene, 'dryer tower name plate', (x - .06, 1.20, 2.302), (x + .06, 1.30, 2.312), YELLOW)
    for y, name in ((1.76, 'top'), (.30, 'bottom')):
        cyl(scene, 'dryer cross pipe (' + name + ')', (3.80, y, 2.50), (4.30, y, 2.50), .04, STEEL, 10)
        for x in (3.80, 4.30):
            ball(scene, 'dryer cross pipe elbow', (x, y, 2.50), .046, STEEL, 8, 4)
        cyl(scene, 'dryer four-way valve (' + name + ')', (3.98, y, 2.50), (4.12, y, 2.50), .07, BODY, 12)
        cyl(scene, 'dryer valve actuator (' + name + ')', (4.05, y, 2.50), (4.05, y, 2.30), .045, YELLOW, 12)
        pipe_run(scene, 'dryer line to the generator (' + name + ')', ((4.05, y, 2.50), (4.05, y, 2.94)), .035, STEEL, 10)
        sleeve(scene, 'dryer nozzle flange (' + name + ')', (4.05, y, 2.93), (4.05, y, 2.97), .075, .03, STEEL, 12)
    cyl(scene, 'dryer blower', (3.92, .30, 2.14), (4.18, .30, 2.14), .09, BODY, 14)
    cyl(scene, 'dryer blower motor', (4.18, .30, 2.14), (4.38, .30, 2.14), .07, BLUE, 12)
    cyl(scene, 'dryer blower duct', (4.05, .30, 2.14), (4.05, .30, 2.44), .03, STEEL, 8)
    box(scene, 'dryer control enclosure', (3.56, 1.10, 1.99), (3.96, 1.62, 2.14), CABINET)
    box(scene, 'dryer control display', (3.62, 1.36, 1.983), (3.84, 1.52, 1.99), GLASS)
    cyl(scene, 'dryer run lamp', (3.90, 1.44, 1.99), (3.90, 1.44, 1.975), .02, LAMPRED, 10)
    box(scene, 'dryer name plate', (3.62, 1.16, 1.984), (3.90, 1.24, 1.99), YELLOW)

    # mirror in X: the water unit to the east (the left seen from the front), every face turned back outward
    for o in scene.objects:
        if o.type != 'MESH':
            continue
        for v in o.data.vertices:
            v.co.x = SKID_W - v.co.x
        bm = bmesh.new()
        bm.from_mesh(o.data)
        bmesh.ops.reverse_faces(bm, faces=bm.faces)
        bm.to_mesh(o.data)
        bm.free()
        o.data.update()
    export_scene(scene, 'generator_cooling_skid_big.json', {'size': [SKID_W, SKID_H, SKID_D], 'controller': [1, 0, 2], 'ports': [
        {'role': 'COLD_IN', 'cell': [4, 0, 2], 'face': 'east', 'pipe': 'water'}, {'role': 'HOT_OUT', 'cell': [4, 0, 0], 'face': 'east', 'pipe': 'water'}]})
    return scene


BIG_SKID = big_cooling_skid()


bpy.ops.wm.save_as_mainfile(filepath=str(OUT / 'turbine_aux.blend'))
print('Saved the editable Blender scenes and exported their meshes.')


# ---- headless preview renders (one per block, one combined), written after the .blend is saved ----

def preview(scene_list, filename, offsets, size=(1280, 720), eye=(1.6, -2.1, 1.5), focus=None, zoom=None):
    pv = bpy.data.scenes.new('Preview | ' + filename)
    for sc, off in zip(scene_list, offsets):
        for o in sc.objects:
            c = o.copy()
            c.location = Vector(xyz(off))
            pv.collection.objects.link(c)
    pts = [c.location + v.co for c in pv.objects for v in c.data.vertices]
    lo = Vector([min(p[a] for p in pts) for a in range(3)])
    hi = Vector([max(p[a] for p in pts) for a in range(3)])
    centre, span = (lo + hi) / 2, max(hi - lo)
    cam_data = bpy.data.cameras.new('cam')
    cam = bpy.data.objects.new('cam', cam_data)
    pv.collection.objects.link(cam)
    pv.camera = cam
    cam_data.type = 'ORTHO'
    cam.location = centre + Vector(eye).normalized() * span * 3
    cam.rotation_euler = (centre - cam.location).to_track_quat('-Z', 'Y').to_euler()
    inv = cam.rotation_euler.to_matrix().transposed()
    proj = [inv @ (p - centre) for p in pts]
    w = max(p[0] for p in proj) - min(p[0] for p in proj)
    h = max(p[1] for p in proj) - min(p[1] for p in proj)
    cam_data.ortho_scale = max(w, h * size[0] / size[1]) * 1.12
    if focus is not None:
        # a close-up: look at a point (game coordinates) from the same side, the picture this many blocks wide
        centre = Vector(xyz(focus))
        cam.location = centre + Vector(eye).normalized() * span * 3
        cam.rotation_euler = (centre - cam.location).to_track_quat('-Z', 'Y').to_euler()
        cam_data.ortho_scale = zoom
    for n, offs, power in (('key', (-2, -3, 4), 700), ('fill', (3, -1, 2), 350), ('rim', (0, 3, 3), 500)):
        lamp = bpy.data.lights.new(n, 'AREA')
        lamp.energy = power * span * span
        lamp.size = 3 * span
        light = bpy.data.objects.new(n, lamp)
        pv.collection.objects.link(light)
        light.location = centre + Vector(offs) * span
        light.rotation_euler = (centre - light.location).to_track_quat('-Z', 'Y').to_euler()
    pv.world = bpy.data.worlds.new('w')
    pv.world.color = (.55, .6, .65)
    try:
        pv.render.engine = 'BLENDER_EEVEE'
    except TypeError:
        pass
    pv.render.resolution_x, pv.render.resolution_y = size
    pv.render.film_transparent = False
    pv.render.filepath = str(OUT / filename)
    bpy.ops.render.render(write_still=True, scene=pv.name)


def named(label):
    return next(sc for sc in SCENES if sc.name == 'BWR | ' + label)


if '--no-preview' not in __import__('sys').argv:
    # Blender coordinates: game x -> X, game z -> -Y, so "south" game offsets use xyz(). The camera looks from the front (north, -Z game = +Y blender).
    for name, scene_name in (('main_oil_tank', 'main oil tank'), ('generator_cooling_skid', 'generator cooling skid'), ('shaft_oil_pump', 'shaft oil pump'),
                             ('oil_filter_housing', 'oil filter housing a_closed'), ('lube_oil_conditioner', 'lube oil conditioner'),
                             ('rft_aux_oil_pump', 'rft aux oil pump')):
        preview([named(scene_name)], name + '.png', [(0, 0, 0)], eye=(-1.5, 2.2, 1.4))
        preview([named(scene_name)], name + '_back.png', [(0, 0, 0)], eye=(1.6, -2.2, 1.4))
    pair = [named('lube oil conditioner'), named('lube oil conditioner lamp on')]
    preview(pair, 'lube_oil_conditioner_lit.png', [(0, 0, 0), (0, 0, 0)], eye=(-1.5, 2.2, 1.4))
    preview(pair, 'lube_oil_conditioner_lit_close.png', [(0, 0, 0), (0, 0, 0)], size=(1100, 700), eye=(-.25, 1.6, .8), focus=(.13, .53, .585), zoom=.5)
    preview(pair[:1], 'lube_oil_conditioner_close.png', [(0, 0, 0)], size=(1100, 700), eye=(-.25, 1.6, .8), focus=(.13, .53, .585), zoom=.5)
    big = [named('oil filter housing big ' + n) for n in ('a_closed', 'a_open', 'b_closed', 'b_open')]
    preview(big[:1], 'oil_filter_housing_big.png', [(0, 0, 0)], eye=(-1.2, 2.4, 1.0))
    preview(big[:1], 'oil_filter_housing_big_back.png', [(0, 0, 0)], eye=(1.4, -2.3, 1.1))
    preview(big, 'oil_filter_housing_big_states.png', [(0, 0, 0), (-3.4, 0, 0), (-6.8, 0, 0), (-10.2, 0, 0)], size=(2600, 700), eye=(-0.6, 2.4, 1.2))
    preview(big[1:2], 'oil_filter_housing_big_top.png', [(0, 0, 0)], size=(1400, 800), eye=(-0.2, 1.3, 2.2))
    skid = [named('generator cooling skid big')]
    preview(skid, 'generator_cooling_skid_big.png', [(0, 0, 0)], size=(1600, 900), eye=(-1.3, 2.4, 1.3))
    preview(skid, 'generator_cooling_skid_big_right.png', [(0, 0, 0)], size=(1600, 900), eye=(1.5, 2.2, 1.3))
    preview(skid, 'generator_cooling_skid_big_back.png', [(0, 0, 0)], size=(1600, 900), eye=(1.4, -2.3, 1.4))
    preview(skid, 'generator_cooling_skid_big_top.png', [(0, 0, 0)], size=(1600, 1000), eye=(-0.1, 0.5, 3))
    states = [named('oil filter housing ' + n) for n in ('a_closed', 'a_open', 'b_closed', 'b_open')]
    preview(states, 'oil_filter_housing_states.png', [(0, 0, 0), (-1.3, 0, 0), (-2.6, 0, 0), (-3.9, 0, 0)], size=(1900, 560), eye=(-0.9, 2.2, 1.5))
    preview(states[:2] + states[2:3], 'oil_filter_housing_levers.png', [(0, 0, 0), (-1.3, 0, 0), (-2.6, 0, 0)], size=(1900, 700), eye=(-0.1, 1.2, 2.6))
    pump_set = [named('rft aux oil pump')]
    preview(pump_set, 'rft_aux_oil_pump_top.png', [(0, 0, 0)], eye=(-.2, .6, 3))
    preview(pump_set, 'rft_aux_oil_pump_motor_end.png', [(0, 0, 0)], eye=(-2.4, 1.4, 1.1))
    preview([named(n) for n in ('main oil tank', 'generator cooling skid', 'shaft oil pump', 'oil filter housing a_closed', 'lube oil conditioner')],
            'turbine_aux_all.png', [(0, 0, 0), (-1.3, 0, 0), (-2.6, 0, 0), (-3.9, 0, 0), (-5.2, 0, 0)], size=(2300, 560), eye=(-0.4, 2.6, 1.3))
