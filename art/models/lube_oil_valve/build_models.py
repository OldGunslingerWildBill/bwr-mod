"""Blender-authored Lube Oil Valve, second model: a gear-operated quarter-turn valve with a side handwheel and, on top, a valve
limit switch box with a rotating drum under a clear dome. Run headless:

    blender.exe --background --factory-startup --python art/models/lube_oil_valve/build_models.py

It builds the scene (every part is a named mesh object, the moving ones hung on an empty that is keyed from frame 0, shut, to
frame 11, wide open, so scrubbing the timeline strokes the valve), saves it as lube_oil_valve.blend and then writes, from the
scene's objects, the three mesh snapshots tools-export-lube-oil-valve.py bakes: lube_oil_valve_body.json (the block's own
model) and lube_oil_valve_wheel.json and lube_oil_valve_dome.json (the two moving parts the block entity renderer draws, at
step 0, shut). It also draws the two textures, dome.png (the drum's two legends) and glass.png (the clear dome: a cutout, like
vanilla glass), and renders the previews preview_beauty.png, preview_switch_box.png and preview_positions.png (shut, half, open).
The first model (a scale plate and a pointer on the gearbox, a square drum) is kept as lube_oil_valve_v1.blend.

Units: the geometry is written in sixteenths of a block (one texel of a vanilla texture); game coordinates are X east, Y up,
Z south, the flow runs along Z (the blockstate turns it for east and west), the pipe centre is (8, 8). In Blender a block is one
unit, X is east, Y is north and Z is up.

What it is (TURBINE-AUX.md, "The Lube Oil Valve"; drawn from reference photographs for its shapes only, nothing is copied, and
it carries no maker's name, mark or type number):
  * two bolted flanges on the block faces, the oil pipe's port flange pair (radius 4.5, 1.5 thick, four studs), where they
    always were;
  * the valve body in the pipe's lube-oil brown (the paint is baked in as the material colour; the block has no colour
    handler): a barrel between two necks, a bolted body joint, a drain plug, and the mounting pad the operator is bolted on;
  * the gear operator: a round worm gear housing with a bolted cover, and the worm's tube lying across the pipe on its south
    side with a bearing cap on one end and the input boss on the other;
  * the mounting bracket: two legs with bolted feet on the gearbox cover and a top plate, the stem coupling seen between them;
  * the VALVE LIMIT SWITCH BOX on the bracket: a black cast housing with rounded corners, a cover with a flange and a raised
    crown whose corners are cut away for the four cover screws, a conduit boss on its north face with a cable gland and a plug,
    and the indicator on top: a collar, a clear dome with two windows (towards the two sides of the pipe; the other two
    quarters of the dome are masked black, as on the real thing, so that a window never shows the wrong word) and the drum;
  * MOVING, the wheel: the input shaft and the handwheel on the east side (rim, four spokes, hub, a spinner knob on the rim,
    which is at the top when the valve is shut), in the vertical plane, its axis across the pipe;
  * MOVING, the dome: the drum inside the clear dome, on the valve's stem. Four quarters: the two that stand in the windows when
    the valve is shut read SHUT (white on green), the other two OPEN (white on red), the mod's own valve colours; the top of
    each quarter is its colour too, so the state is read from above as well. It turns a quarter turn over the stroke, so part
    open a window shows some of each. This is the valve's only position display.
"""
import json
import math
from pathlib import Path

import bmesh
import bpy
import numpy as np
from mathutils import Vector

OUT = Path(__file__).resolve().parent

STEPS = 11          # the last step (wide open); frame = step in the .blend
# How each moving part moves: the pivot (sixteenths), the axis it turns about and the degrees a step. A positive turn about +Y
# takes east to north; about +X it takes up to south. LubeOilValveRenderer holds the same numbers.
MOTION = {
    'wheel': {'pivot': (12.9, 11.7, 9.95), 'axis': 'x', 'degrees': 135.0},
    'dome': {'pivot': (8.0, 15.0, 8.0), 'axis': 'y', 'degrees': 90.0 / STEPS},
}
GROUPS = ('body', 'wheel', 'dome')

# ---- materials: key -> (sRGB colour as it goes into the MTL, texture). The texture is multiplied by the colour.
PAINT_TEX = 'bwr:block/pipes/painted_steel'      # the pipe's own paint texture, here with the brown baked in
STEEL_TEX = 'bwr:block/pipes/flange_steel'
FLAT_TEX = 'minecraft:block/white_concrete'
DOME_TEX = 'bwr:block/lube_oil_valve/dome'       # dome.png, drawn below: the drum's legends
GLASS_TEX = 'bwr:block/lube_oil_valve/glass'     # glass.png, drawn below: the clear dome
MATERIALS = {
    'body_brown': ((0x6F / 255, 0x4A / 255, 0x2E / 255), PAINT_TEX),   # 0x6F4A2E: the oil pipe's default colour
    'flange_steel': ((0.80, 0.80, 0.82), STEEL_TEX),
    'stud_steel': ((0.62, 0.64, 0.68), STEEL_TEX),
    'gearbox': ((0.16, 0.30, 0.44), FLAT_TEX),         # a cast operator in machine blue
    'gear_cover': ((0.22, 0.38, 0.54), FLAT_TEX),
    'bracket_steel': ((0.74, 0.75, 0.77), STEEL_TEX),  # the stainless mounting bracket
    'shaft_steel': ((0.82, 0.83, 0.84), STEEL_TEX),    # shafts and the cover screws
    'switch_box': ((0.105, 0.11, 0.12), FLAT_TEX),     # the black cast housing
    'switch_lid': ((0.15, 0.155, 0.17), FLAT_TEX),     # its cover, a shade lighter so the joint reads
    'gasket': ((0.04, 0.045, 0.05), FLAT_TEX),
    'plug': ((0.84, 0.84, 0.80), FLAT_TEX),            # the plug in the spare conduit entry
    'wheel_red': ((0.72, 0.10, 0.08), FLAT_TEX),
    'dome': ((1.0, 1.0, 1.0), DOME_TEX),
    'dome_glass': ((1.0, 1.0, 1.0), GLASS_TEX),
    'dome_mask': ((0.05, 0.052, 0.06), FLAT_TEX),
}

PARTS = []


# ---- modelling helpers: every part is a bmesh in game sixteenths; it becomes a Blender mesh object in to_scene() --------
class Part:
    def __init__(self, name, group, mat):
        assert group in GROUPS and mat in MATERIALS, (name, group, mat)
        self.name, self.group, self.mat = name, group, mat
        self.bm = bmesh.new()
        self.uv = self.bm.loops.layers.uv.new('UVMap')
        self.own = self.bm.faces.layers.int.new('own_uv')   # 1: the face has its own UVs (a textured legend); 0: projected
        PARTS.append(self)

    def v(self, p):
        return self.bm.verts.new(Vector(p))

    def face(self, verts, outward, uvs=None):
        """One polygon over existing vertices, wound so its normal (right hand rule) points along `outward`."""
        verts = list(verts)
        n = Vector((0, 0, 0))
        for i in range(len(verts)):   # Newell's normal
            a, b = verts[i].co, verts[(i + 1) % len(verts)].co
            n += Vector(((a.y - b.y) * (a.z + b.z), (a.z - b.z) * (a.x + b.x), (a.x - b.x) * (a.y + b.y)))
        if n.length < 1e-10:
            return None
        if n.dot(Vector(outward)) < 0:
            verts.reverse()
            uvs = list(reversed(uvs)) if uvs else None
        f = self.bm.faces.new(verts)
        if uvs:
            f[self.own] = 1
            for loop, uv in zip(f.loops, uvs):
                loop[self.uv].uv = uv
        return f

    def quad(self, pts, outward, uvs=None):
        return self.face([self.v(p) for p in pts], outward, uvs)


def frame(axis):
    """The axis and the two directions a ring is drawn in: the angle runs from the first to the second."""
    d = Vector(axis).normalized()
    k = max(range(3), key=lambda i: abs(d[i]))
    u, v = {0: ((0, 1, 0), (0, 0, 1)), 1: ((1, 0, 0), (0, 0, 1)), 2: ((1, 0, 0), (0, 1, 0))}[k]
    return d, Vector(u), Vector(v)


def cap(part, ring, outward):
    """A convex ring of an even number of vertices closed with quads (strips across it)."""
    n = len(ring)
    for i in range(n // 2 - 1):
        part.face([ring[i], ring[i + 1], ring[n - 2 - i], ring[n - 1 - i]], outward)


def lathe(part, origin, axis, profile, n=12, caps=(True, True), phase=0.0):
    """A turned shape: rings of n sides about the axis through `origin`, one for each (distance along the axis, radius)."""
    o = Vector(origin)
    d, u, v = frame(axis)
    rings = []
    for t, r in profile:
        c = o + d * t
        rings.append([part.v(c + r * (math.cos(phase + k * math.tau / n) * u + math.sin(phase + k * math.tau / n) * v)) for k in range(n)])
    for ra, rb in zip(rings, rings[1:]):
        for k in range(n):
            s = (k + 1) % n
            a = phase + (k + .5) * math.tau / n
            part.face([ra[k], ra[s], rb[s], rb[k]], math.cos(a) * u + math.sin(a) * v)
    if caps[0]:
        cap(part, rings[0], -d)
    if caps[1]:
        cap(part, rings[-1], d)
    return rings


def box(part, lo, hi, faces='xXyYzZ'):
    """An axis aligned box from lo to hi. faces: x/X = -x/+x, y/Y, z/Z to draw."""
    (x0, y0, z0), (x1, y1, z1) = lo, hi
    c = {(i, j, k): part.v((x, y, z)) for i, x in enumerate((x0, x1)) for j, y in enumerate((y0, y1)) for k, z in enumerate((z0, z1))}
    table = {
        'x': ([c[0, 0, 0], c[0, 0, 1], c[0, 1, 1], c[0, 1, 0]], (-1, 0, 0)), 'X': ([c[1, 0, 0], c[1, 1, 0], c[1, 1, 1], c[1, 0, 1]], (1, 0, 0)),
        'y': ([c[0, 0, 0], c[1, 0, 0], c[1, 0, 1], c[0, 0, 1]], (0, -1, 0)), 'Y': ([c[0, 1, 0], c[0, 1, 1], c[1, 1, 1], c[1, 1, 0]], (0, 1, 0)),
        'z': ([c[0, 0, 0], c[0, 1, 0], c[1, 1, 0], c[1, 0, 0]], (0, 0, -1)), 'Z': ([c[0, 0, 1], c[1, 0, 1], c[1, 1, 1], c[0, 1, 1]], (0, 0, 1)),
    }
    for f in faces:
        part.face(*table[f])


def rounded_rect(cx, cz, hx, hz, r, segs):
    """The outline (x, z) of a rectangle with rounded corners (segs = 1 cuts them at 45 degrees), an even number of points."""
    pts = []
    for sx, sz, a0 in ((1, 1, 0), (-1, 1, 90), (-1, -1, 180), (1, -1, 270)):
        for i in range(segs + 1):
            a = math.radians(a0 + 90 * i / segs)
            pts.append((cx + sx * (hx - r) + r * math.cos(a), cz + sz * (hz - r) + r * math.sin(a)))
    return pts


def loft(part, cx, cz, hx, hz, r, segs, levels, caps=(True, True)):
    """A cast shape: the rounded rectangle drawn at each (height, inset), joined level to level."""
    rings = []
    for y, inset in levels:
        rings.append([part.v((x, y, z)) for x, z in rounded_rect(cx, cz, hx - inset, hz - inset, max(r - inset, .05), segs)])
    n = len(rings[0])
    for ra, rb in zip(rings, rings[1:]):
        for k in range(n):
            s = (k + 1) % n
            mid = (ra[k].co + ra[s].co) / 2 - Vector((cx, ra[k].co.y, cz))
            part.face([ra[k], ra[s], rb[s], rb[k]], Vector((mid.x, 0, mid.z)))
    if caps[0]:
        cap(part, rings[0], Vector((0, -1, 0)))
    if caps[1]:
        cap(part, rings[-1], Vector((0, 1, 0)))


def torus(part, centre, axis, big, small, n=20, m=6):
    """A ring of round section about the axis."""
    o = Vector(centre)
    d, u, v = frame(axis)
    grid = []
    for i in range(n):
        a = i * math.tau / n
        radial = math.cos(a) * u + math.sin(a) * v
        grid.append([(part.v(o + radial * (big + small * math.cos(j * math.tau / m)) + d * small * math.sin(j * math.tau / m)),
                      radial * math.cos((j + .5) * math.tau / m) + d * math.sin((j + .5) * math.tau / m)) for j in range(m)])
    for i in range(n):
        for j in range(m):
            a, b = grid[i], grid[(i + 1) % n]
            part.face([a[j][0], a[(j + 1) % m][0], b[(j + 1) % m][0], b[j][0]], a[j][1] + b[j][1])


# ---- the stack above the pipe (sixteenths). The body's top is at 11; everything above it has five sixteenths to stand in.
GEAR_Y0, GEAR_Y1, COVER_Y1 = 11.0, 12.1, 12.3      # the worm gear housing and its cover
PLATE_Y0, BOX_Y0 = 12.8, 12.95                     # the bracket's top plate; the switch box stands on it
BOX_Y1, LID_Y1, CROWN_Y1 = 13.7, 13.9, 14.35       # the housing, the cover's flange, the cover's crown
COLLAR_Y1 = 14.47
DRUM_Y0, DRUM_Y1, DRUM_R = 14.55, 15.82, 1.5
DOME_R, DOME_WALL_Y1, DOME_TOP_R, DOME_Y1 = 1.8, 15.7, 1.5, 16.0
BOX_HX, BOX_HZ = 2.5, 2.7                          # half the housing, across the pipe and along it
SEGS = 24                                          # the dome and the drum: 15 degrees a side, six sides a quarter
WY, WZ = MOTION['wheel']['pivot'][1], MOTION['wheel']['pivot'][2]
WHEEL_X, WHEEL_R = MOTION['wheel']['pivot'][0], 3.0


def quarter_angle(k):
    """The angle (from east towards south) of the dome's k-th corner: quarter 0 looks east, 1 south, 2 west, 3 north."""
    return math.radians(-45 + k * 360 / SEGS)


def ring_point(r, y, k):
    return (8 + r * math.cos(quarter_angle(k)), y, 8 + r * math.sin(quarter_angle(k)))


def build():
    PARTS.clear()
    # ================= the body: the block's own model
    for name, z0, s in (('inlet', 0.0, 1), ('outlet', 16.0, -1)):
        lathe(Part(f'{name} flange', 'body', 'flange_steel'), (8, 8, z0), (0, 0, s), [(0, 4.5), (1.5, 4.5)], n=16)
        lathe(Part(f'{name} flange raised face', 'body', 'gasket'), (8, 8, z0), (0, 0, s), [(1.5, 3.05), (1.75, 3.05)], n=12, caps=(False, True))
        nuts = Part(f'{name} flange stud nuts', 'body', 'stud_steel')
        for i in range(4):
            ang = (i + .5) * math.tau / 4
            c = (8 + 3.5 * math.cos(ang), 8 + 3.5 * math.sin(ang), z0)
            lathe(nuts, c, (0, 0, s), [(1.5, .62), (2.1, .62)], n=6, caps=(False, True))
            lathe(nuts, c, (0, 0, s), [(2.1, .3), (2.4, .3)], n=6, caps=(False, True))
    lathe(Part('valve body', 'body', 'body_brown'), (8, 8, 0), (0, 0, 1),
          [(1.5, 2.6), (4.2, 2.6), (4.8, 2.85), (5.5, 3.0), (10.5, 3.0), (11.2, 2.85), (11.8, 2.6), (14.5, 2.6)], n=16, caps=(False, False))
    lathe(Part('body joint', 'body', 'body_brown'), (8, 8, 0), (0, 0, 1), [(10.8, 3.55), (11.35, 3.55)], n=16)
    bolts = Part('body joint bolts', 'body', 'stud_steel')
    for i in range(8):
        ang = (i + .5) * math.tau / 8
        c = (8 + 3.27 * math.cos(ang), 8 + 3.27 * math.sin(ang), 0)
        lathe(bolts, c, (0, 0, 1), [(10.55, .2), (10.8, .2)], n=6, caps=(True, False))
        lathe(bolts, c, (0, 0, 1), [(11.35, .2), (11.6, .2)], n=6, caps=(False, True))
    lathe(Part('drain plug', 'body', 'stud_steel'), (8, 5.1, 8), (0, -1, 0), [(0, .55), (.45, .55)], n=6, caps=(False, True))
    lathe(Part('bonnet neck', 'body', 'body_brown'), (8, 0, 8), (0, 1, 0), [(10.3, 1.9), (10.8, 1.9)], n=12, caps=(False, False))
    lathe(Part('mounting pad', 'body', 'flange_steel'), (8, 0, 8), (0, 1, 0), [(10.8, 2.35), (GEAR_Y0, 2.35)], n=16)
    # the worm gear operator: the round housing of the wheel on the stem, its cover, and the worm's tube across the pipe on the south side
    lathe(Part('gear housing', 'body', 'gearbox'), (8, 0, 8), (0, 1, 0), [(GEAR_Y0, 2.3), (GEAR_Y0 + .15, 2.5), (GEAR_Y1, 2.5)], n=16, caps=(False, False))
    lathe(Part('gear cover', 'body', 'gear_cover'), (8, 0, 8), (0, 1, 0), [(GEAR_Y1, 2.62), (COVER_Y1, 2.62)], n=16)
    bolts = Part('gear cover bolts', 'body', 'stud_steel')
    for i in range(6):
        ang = (i + .5) * math.tau / 6
        lathe(bolts, (8 + 2.2 * math.cos(ang), 0, 8 + 2.2 * math.sin(ang)), (0, 1, 0), [(COVER_Y1, .22), (COVER_Y1 + .13, .22)], n=6, caps=(False, True))
    lathe(Part('worm tube', 'body', 'gearbox'), (0, WY, WZ), (1, 0, 0), [(5.5, .7), (10.7, .7)], n=10)
    box(Part('worm web', 'body', 'gearbox'), (6.3, GEAR_Y0, 8.0), (9.7, GEAR_Y1, WZ), faces='xXy')
    lathe(Part('worm bearing cap', 'body', 'gear_cover'), (5.5, WY, WZ), (-1, 0, 0), [(0, .5), (.3, .5)], n=8, caps=(False, True))
    lathe(Part('worm input boss', 'body', 'gear_cover'), (10.7, WY, WZ), (1, 0, 0), [(0, .55), (.5, .55)], n=8, caps=(False, True))
    # the mounting bracket: two legs with bolted feet on the gearbox cover, a top plate, and the stem coupling between the legs
    bracket = Part('switch box bracket', 'body', 'bracket_steel')
    box(bracket, (5.9, PLATE_Y0, 6.6), (10.1, BOX_Y0, 9.4))
    for x0, x1, foot0, foot1 in ((6.15, 6.37, 5.6, 6.37), (9.63, 9.85, 9.63, 10.4)):
        box(bracket, (x0, COVER_Y1, 6.9), (x1, PLATE_Y0, 9.1), faces='xXzZ')
        box(bracket, (foot0, COVER_Y1, 7.3), (foot1, COVER_Y1 + .12, 8.7), faces='xXYzZ')
    bolts = Part('bracket foot bolts', 'body', 'stud_steel')
    for x in (5.9, 10.1):
        lathe(bolts, (x, 0, 8), (0, 1, 0), [(COVER_Y1 + .12, .19), (COVER_Y1 + .24, .19)], n=6, caps=(False, True))
    lathe(Part('stem coupling shaft', 'body', 'shaft_steel'), (8, 0, 8), (0, 1, 0), [(COVER_Y1, .32), (PLATE_Y0, .32)], n=8, caps=(False, False))
    lathe(Part('stem coupling', 'body', 'stud_steel'), (8, 0, 8), (0, 1, 0), [(COVER_Y1 + .1, .56), (PLATE_Y0 - .12, .56)], n=6)
    # the valve limit switch box: the housing, the cover (a flange and a crown with its corners cut away for the screws), the
    # four cover screws, the conduit boss on the north face with a gland and a plug, and the indicator's collar
    loft(Part('limit switch box housing', 'body', 'switch_box'), 8, 8, BOX_HX, BOX_HZ, .6, 3, [(BOX_Y0, .14), (BOX_Y0 + .12, 0), (BOX_Y1, 0)], caps=(True, False))
    loft(Part('limit switch box cover flange', 'body', 'switch_lid'), 8, 8, BOX_HX + .12, BOX_HZ + .12, .7, 3, [(BOX_Y1, 0), (LID_Y1, 0)])
    loft(Part('limit switch box cover crown', 'body', 'switch_lid'), 8, 8, BOX_HX - .2, BOX_HZ - .2, 1.3, 1,
         [(LID_Y1, 0), (CROWN_Y1 - .14, 0), (CROWN_Y1, .14)], caps=(False, True))
    screws = Part('cover screws', 'body', 'shaft_steel')
    slots = Part('cover screw slots', 'body', 'gasket')
    for sx in (-1, 1):
        for sz in (-1, 1):
            c = (8 + sx * (BOX_HX - .48), 0, 8 + sz * (BOX_HZ - .48))
            lathe(screws, c, (0, 1, 0), [(LID_Y1, .38), (LID_Y1 + .06, .38)], n=8, caps=(False, True))
            lathe(screws, c, (0, 1, 0), [(LID_Y1 + .06, .27), (LID_Y1 + .2, .27), (LID_Y1 + .25, .19)], n=8, caps=(False, True))
            slots.quad([(c[0] - .17, LID_Y1 + .255, c[2] - .04), (c[0] + .17, LID_Y1 + .255, c[2] - .04), (c[0] + .17, LID_Y1 + .255, c[2] + .04), (c[0] - .17, LID_Y1 + .255, c[2] + .04)], (0, 1, 0))
    zb = 8 - BOX_HZ   # the north face
    box(Part('conduit boss', 'body', 'switch_box'), (6.55, BOX_Y0 + .08, zb - .5), (9.45, BOX_Y1 - .04, zb), faces='xXyYz')
    by = (BOX_Y0 + .08 + BOX_Y1 - .04) / 2
    lathe(Part('cable gland', 'body', 'stud_steel'), (7.3, by, zb - .5), (0, 0, -1), [(0, .3), (.12, .3)], n=6, caps=(False, True))
    lathe(Part('cable gland seal', 'body', 'gasket'), (7.3, by, zb - .62), (0, 0, -1), [(0, .17), (.1, .17)], n=6, caps=(False, True))
    lathe(Part('conduit plug', 'body', 'plug'), (8.7, by, zb - .5), (0, 0, -1), [(0, .27), (.1, .27), (.16, .17)], n=8, caps=(False, True))
    lathe(Part('indicator collar', 'body', 'switch_box'), (8, 0, 8), (0, 1, 0), [(CROWN_Y1, 2.05), (COLLAR_Y1, 2.05)], n=SEGS, caps=(False, True), phase=quarter_angle(0))
    # the clear dome: glass in the two quarters that look across the pipe (east and west), a black mask on the other two
    glass = Part('indicator dome glass', 'body', 'dome_glass')
    mask = Part('indicator dome mask', 'body', 'dome_mask')
    for k in range(SEGS):
        q, j = divmod(k, SEGS // 4)
        window = q % 2 == 0
        part = glass if window else mask
        a = quarter_angle(k + .5)
        out = Vector((math.cos(a), 0, math.sin(a)))
        u0, u1 = 1 - j * 4 / SEGS, 1 - (j + 1) * 4 / SEGS    # left to right as the window is looked at from outside
        wall = [ring_point(DOME_R, COLLAR_Y1, k), ring_point(DOME_R, COLLAR_Y1, k + 1), ring_point(DOME_R, DOME_WALL_Y1, k + 1), ring_point(DOME_R, DOME_WALL_Y1, k)]
        part.quad(wall, out, [(u0, .5), (u1, .5), (u1, 1), (u0, 1)] if window else None)
        shoulder = [ring_point(DOME_R, DOME_WALL_Y1, k), ring_point(DOME_R, DOME_WALL_Y1, k + 1), ring_point(DOME_TOP_R, DOME_Y1, k + 1), ring_point(DOME_TOP_R, DOME_Y1, k)]
        part.quad(shoulder, out + Vector((0, 1, 0)), [(u0, .375), (u1, .375), (u1, .5), (u0, .5)] if window else None)
        if k % 2 == 0:   # the top, two sides to a quad
            top = [(8, DOME_Y1, 8), ring_point(DOME_TOP_R, DOME_Y1, k), ring_point(DOME_TOP_R, DOME_Y1, k + 1), ring_point(DOME_TOP_R, DOME_Y1, k + 2)]
            # the glass top's UVs: the lower part of glass.png, laid flat over the top
            part.quad(top, (0, 1, 0), [(.5 + (x - 8) / (2 * DOME_TOP_R) * .9, .19 + (z - 8) / (2 * DOME_TOP_R) * .34) for x, _, z in top] if window else None)

    # ================= the wheel: the input shaft and the handwheel on the east side, in the vertical plane (it turns about X)
    lathe(Part('input shaft', 'wheel', 'shaft_steel'), (11.2, WY, WZ), (1, 0, 0), [(0, .3), (1.5, .3)], n=8, caps=(False, False))
    lathe(Part('handwheel hub', 'wheel', 'wheel_red'), (WHEEL_X - .33, WY, WZ), (1, 0, 0), [(0, .6), (.15, .8), (.5, .8), (.65, .6)], n=12)
    lathe(Part('handwheel nut', 'wheel', 'shaft_steel'), (WHEEL_X + .32, WY, WZ), (1, 0, 0), [(0, .38), (.2, .38)], n=6, caps=(False, True))
    torus(Part('handwheel rim', 'wheel', 'wheel_red'), (WHEEL_X, WY, WZ), (1, 0, 0), WHEEL_R, .3, n=20, m=6)
    spokes = Part('handwheel spokes', 'wheel', 'wheel_red')
    r0, r1, w, t = .7, WHEEL_R - .2, .2, .11
    box(spokes, (WHEEL_X - t, WY + r0, WZ - w), (WHEEL_X + t, WY + r1, WZ + w), faces='xXzZ')
    box(spokes, (WHEEL_X - t, WY - r1, WZ - w), (WHEEL_X + t, WY - r0, WZ + w), faces='xXzZ')
    box(spokes, (WHEEL_X - t, WY - w, WZ + r0), (WHEEL_X + t, WY + w, WZ + r1), faces='xXyY')
    box(spokes, (WHEEL_X - t, WY - w, WZ - r1), (WHEEL_X + t, WY + w, WZ - r0), faces='xXyY')
    # the spinner knob on the rim: at the top when the valve is shut, so the wheel's turns can be counted
    lathe(Part('handwheel spinner knob', 'wheel', 'gasket'), (WHEEL_X + .2, WY + WHEEL_R, WZ), (1, 0, 0), [(0, .2), (.15, .34), (.85, .34), (.95, .24)], n=8, caps=(False, True))

    # ================= the dome: the drum under the clear dome, at step 0 (it turns about Y). East and west read SHUT, north and south OPEN.
    drum = Part('indicator drum', 'dome', 'dome')
    for k in range(SEGS):
        q, j = divmod(k, SEGS // 4)
        v0 = .5 if q % 2 == 0 else 0     # SHUT is the upper half of dome.png (v 0.5 to 1), OPEN the lower; v runs up
        a = quarter_angle(k + .5)
        u0, u1 = 1 - j * 4 / SEGS, 1 - (j + 1) * 4 / SEGS
        wall = [ring_point(DRUM_R, DRUM_Y0, k), ring_point(DRUM_R, DRUM_Y0, k + 1), ring_point(DRUM_R, DRUM_Y1, k + 1), ring_point(DRUM_R, DRUM_Y1, k)]
        drum.quad(wall, (math.cos(a), 0, math.sin(a)), [(u0, v0), (u1, v0), (u1, v0 + .5), (u0, v0 + .5)])
        if k % 2 == 0:   # the top, in the quarter's colour: a patch of the legend's plain ground
            top = [(8, DRUM_Y1, 8), ring_point(DRUM_R, DRUM_Y1, k), ring_point(DRUM_R, DRUM_Y1, k + 1), ring_point(DRUM_R, DRUM_Y1, k + 2)]
            g = v0 + .5 - 2.5 / 64
            drum.quad(top, (0, 1, 0), [(1.5 / 64, g), (2.5 / 64, g), (2.5 / 64, g + 1 / 64), (1.5 / 64, g + 1 / 64)])
    lathe(Part('indicator drum boss', 'dome', 'dome_mask'), (8, 0, 8), (0, 1, 0), [(DRUM_Y1, .34), (DRUM_Y1 + .08, .34)], n=8, caps=(False, True))


def finish_uvs():
    """Faces without their own UVs get the block's: projected along the axis their normal is nearest, a block to a texture."""
    for part in PARTS:
        part.bm.normal_update()
        for f in part.bm.faces:
            if f[part.own]:
                continue
            n = f.normal
            k = max(range(3), key=lambda i: abs(n[i]))
            a, b = [i for i in range(3) if i != k]
            for loop in f.loops:
                p = loop.vert.co
                loop[part.uv].uv = (p[a] / 16, 1 - p[b] / 16)


def moved(group, p, step):
    """Where a point (game blocks) of a moving part is at a step: the renderer's pose."""
    m = MOTION.get(group)
    if m is None:
        return p
    a = math.radians(step * m['degrees'])
    c, s = math.cos(a), math.sin(a)
    px, py, pz = [v / 16 for v in m['pivot']]
    x, y, z = p[0] - px, p[1] - py, p[2] - pz
    if m['axis'] == 'y':     # east goes to north
        x, z = x * c + z * s, -x * s + z * c
    else:                    # about X: up goes to south
        y, z = y * c - z * s, y * s + z * c
    return (px + x, py + y, pz + z)


# ---- the two textures: the drum's SHUT over OPEN in a 5 x 7 letter, and the dome's glass, both drawn here -------------------
FONT = {
    'S': ['.###.', '#...#', '#....', '.###.', '....#', '#...#', '.###.'],
    'H': ['#...#', '#...#', '#...#', '#####', '#...#', '#...#', '#...#'],
    'U': ['#...#', '#...#', '#...#', '#...#', '#...#', '#...#', '.###.'],
    'T': ['#####', '..#..', '..#..', '..#..', '..#..', '..#..', '..#..'],
    'O': ['.###.', '#...#', '#...#', '#...#', '#...#', '#...#', '.###.'],
    'P': ['####.', '#...#', '#...#', '####.', '#....', '#....', '#....'],
    'E': ['#####', '#....', '#....', '####.', '#....', '#....', '#####'],
    'N': ['#...#', '##..#', '#.#.#', '#.#.#', '#..##', '#...#', '#...#'],
}
SHUT_GREEN = (0x1C, 0x86, 0x3A)
OPEN_RED = (0xC2, 0x22, 0x1C)
LEGEND_WHITE = (0xF6, 0xF6, 0xEE)
GLINT = (0xE4, 0xF1, 0xF8)


def dome_pixels(size=64):
    """Rows from the top: the upper half SHUT on green, the lower half OPEN on red; each half is one quarter of the drum."""
    img = np.zeros((size, size, 4), dtype=np.uint8)
    img[:, :, 3] = 255
    half = size // 2
    for row, (word, ground) in enumerate((('SHUT', SHUT_GREEN), ('OPEN', OPEN_RED))):
        y0 = row * half
        img[y0:y0 + half, :, :3] = ground
        scale, gap = 2, 3
        width = len(word) * 5 * scale + (len(word) - 1) * gap
        x = (size - width) // 2 + 1
        top = y0 + 6                     # the letters are 3 texels a dot tall, 2 wide: a tall, narrow legend face
        for ch in word:
            for r, line in enumerate(FONT[ch]):
                for c, dot in enumerate(line):
                    if dot == '#':
                        img[top + r * 3:top + r * 3 + 3, x + c * scale:x + (c + 1) * scale, :3] = LEGEND_WHITE
            x += 5 * scale + gap
    return img


def glass_pixels(size=32):
    """Rows from the top. The upper half is one window of the dome's wall: clear (a glint there reads as a stray mark in the
    legend behind it). Rows 16 to 19 are the dome's shoulder, the rim of its top drawn along row 16: the one line that gives
    the dome its outline, and from no angle above the horizon does it cross the legend. The rest, the top, is clear.
    Everything not drawn is cut out, as in vanilla glass."""
    img = np.zeros((size, size, 4), dtype=np.uint8)
    img[:, :, :3] = GLINT

    def dot(x, y):
        img[y, x, 3] = 255

    for x in range(size):
        dot(x, 16)                       # the rim of the top
    return img


def write_png(name, px):
    h, w = px.shape[:2]
    image = bpy.data.images.new('lube oil valve ' + name, w, h, alpha=True)
    image.colorspace_settings.name = 'sRGB'
    image.alpha_mode = 'STRAIGHT'
    image.pixels.foreach_set((px[::-1].astype(np.float32) / 255).ravel())   # Blender keeps rows from the bottom; an 8-bit image holds sRGB values
    image.filepath_raw = str(OUT / (name + '.png'))
    image.file_format = 'PNG'
    image.save()
    return image


# ---- the Blender scene ---------------------------------------------------------------------------------------------------
def lin(x):
    return x / 12.92 if x <= .04045 else ((x + .055) / 1.055) ** 2.4


def blender_material(key, image=None):
    m = bpy.data.materials.new('Lube oil valve | ' + key)
    rgb = [lin(c) for c in MATERIALS[key][0]]
    m.diffuse_color = (*rgb, 1)
    m.use_nodes = True
    b = next(n for n in m.node_tree.nodes if n.bl_idname == 'ShaderNodeBsdfPrincipled')
    b.inputs['Base Color'].default_value = (*rgb, 1)
    b.inputs['Roughness'].default_value = .55
    if image is not None:
        tex = m.node_tree.nodes.new('ShaderNodeTexImage')
        tex.image = image
        tex.interpolation = 'Closest'
        m.node_tree.links.new(tex.outputs['Color'], b.inputs['Base Color'])
        if key == 'dome_glass':          # a cutout, as the game draws it
            m.node_tree.links.new(tex.outputs['Alpha'], b.inputs['Alpha'])
    return m


def g2b(x, y, z):   # game blocks -> Blender coordinates
    return (x, -z, y)


def b2g(p):         # ... and back
    return (p[0], p[2], -p[1])


def to_scene(name, images):
    """One scene: a collection for each snapshot; the body's parts as they are, each moving part hung on an empty at its pivot
    that is keyed from step 0 to step 11."""
    scene = bpy.data.scenes.new(name)
    scene.frame_start, scene.frame_end = 0, STEPS
    mats, empties, collections = {}, {}, {}
    bpy.context.preferences.edit.keyframe_new_interpolation_type = 'LINEAR'   # a step is a frame: no easing between the two keys
    for group in GROUPS:
        collections[group] = bpy.data.collections.new(group if group == 'body' else group + ' (moving)')
        scene.collection.children.link(collections[group])
    for group, m in MOTION.items():
        e = bpy.data.objects.new(f'{group} (turns about {m["axis"].upper()}; frame = step)', None)
        e.empty_display_size = .08
        e.location = Vector(g2b(*[v / 16 for v in m['pivot']]))
        collections[group].objects.link(e)
        e.rotation_mode = 'XYZ'
        for frame in (0, STEPS):
            a = math.radians(frame * m['degrees'])
            # game Y is Blender Z and game X is Blender X; the sense of the turn is the same in both
            e.rotation_euler = (a, 0, 0) if m['axis'] == 'x' else (0, 0, a)
            e.keyframe_insert('rotation_euler', frame=frame)
        empties[group] = e
    for part in PARTS:
        origin = empties[part.group].location.copy() if part.group in empties else Vector((0, 0, 0))
        for v in part.bm.verts:
            v.co = Vector(g2b(*(v.co / 16))) - origin
        me = bpy.data.meshes.new(part.name)
        part.bm.to_mesh(me)
        part.bm.free()
        me.update()
        if part.mat not in mats:
            mats[part.mat] = blender_material(part.mat, images.get(part.mat))
        me.materials.append(mats[part.mat])
        ob = bpy.data.objects.new(part.name, me)
        ob['bwr_material'] = part.mat    # the key in MATERIALS the exporter writes for this object's faces
        collections[part.group].objects.link(ob)
        if part.group in empties:
            ob.parent = empties[part.group]
    return scene, collections


def snapshots(scene, collections):
    """The scene's meshes as the exporter's snapshots, at frame 0: what is in the .blend is what the game gets."""
    scene.frame_set(0)
    deps = bpy.context.evaluated_depsgraph_get()
    deps.update()
    result = {}
    for group in GROUPS:
        faces, pts = [], []
        for ob in collections[group].objects:
            if ob.type != 'MESH':
                continue
            ev = ob.evaluated_get(deps)
            me = ev.to_mesh()
            uv = me.uv_layers.active.data
            world = ev.matrix_world
            for poly in me.polygons:
                loops = list(poly.loop_indices)
                corners = [[*b2g(world @ me.vertices[me.loops[i].vertex_index].co), *uv[i].uv] for i in loops]
                fans = [corners] if len(corners) <= 4 else [[corners[0], corners[i], corners[i + 1]] for i in range(1, len(corners) - 1)]
                for fan in fans:
                    faces.append({'vertices': [[round(c, 7) for c in p] for p in fan], 'material': ob['bwr_material'], 'part': ob.name})
                    pts += [p[:3] for p in fan]
            ev.to_mesh_clear()
        # Nothing may leave the block at any step.
        for step in range(STEPS + 1):
            for p in pts:
                q = moved(group, p, step)
                assert all(-1e-6 <= c <= 1 + 1e-6 for c in q), (group, step, [round(c * 16, 3) for c in q])
        boxes = [[min(p[a] for p in pts) for a in range(3)] + [max(p[a] for p in pts) for a in range(3)]]
        mats = {k: {'color': list(v[0]), 'texture': v[1], 'tint': -1} for k, v in MATERIALS.items()}
        data = {'size': [1, 1, 1], 'controller': [0, 0, 0], 'ports': [], 'faces': faces, 'boxes': boxes, 'materials': mats,
                'motion': {'steps': STEPS, 'parts': MOTION}}
        filename = f'lube_oil_valve_{group}.json'
        (OUT / filename).write_text(json.dumps(data, separators=(',', ':')), encoding='utf-8', newline='\n')
        print(filename, len(faces), 'polygons,', sum(1 for f in faces if len(f['vertices']) == 4), 'quads, bounds',
              [round(c * 16, 2) for c in boxes[0]])
        result[group] = len(faces)
    return result


# ---- previews --------------------------------------------------------------------------------------------------------------
def lighting(scene):
    world = bpy.data.worlds.new('preview ' + scene.name)
    world.use_nodes = True
    bg = world.node_tree.nodes['Background']
    bg.inputs['Color'].default_value = (.60, .64, .69, 1)
    bg.inputs['Strength'].default_value = .65
    scene.world = world
    rig = bpy.data.collections.new('preview lights')
    scene.collection.children.link(rig)
    for name, energy, direction in (('key', 2.1, (-1.0, 1.6, -1.2)), ('fill', .6, (1.5, .7, .6))):
        sun = bpy.data.lights.new('preview ' + name, 'SUN')
        sun.energy = energy
        sun.angle = math.radians(8)
        ob = bpy.data.objects.new('preview ' + name, sun)
        ob.rotation_euler = (-Vector(g2b(*direction))).to_track_quat('-Z', 'Y').to_euler()   # it shines from `direction` (game)
        rig.objects.link(ob)


def render(scene, path, location, target, frame, size=(900, 900), ortho=None, lens=80):
    scene.render.engine = 'CYCLES'
    scene.cycles.device = 'CPU'
    scene.cycles.samples = 48
    scene.cycles.use_denoising = True
    scene.view_settings.view_transform = 'Standard'
    scene.render.resolution_x, scene.render.resolution_y = size
    scene.render.resolution_percentage = 100
    scene.render.image_settings.file_format = 'PNG'
    scene.render.film_transparent = False
    cam = bpy.data.cameras.new('cam')
    cam.lens = lens
    if ortho:
        cam.type = 'ORTHO'
        cam.ortho_scale = ortho
    co = bpy.data.objects.new('preview camera', cam)
    scene.collection.objects.link(co)
    co.location = Vector(g2b(*location))
    co.rotation_euler = (Vector(g2b(*target)) - Vector(g2b(*location))).to_track_quat('-Z', 'Y').to_euler()
    scene.camera = co
    scene.frame_set(frame)
    scene.render.filepath = str(path)
    bpy.ops.render.render(write_still=True, scene=scene.name)
    scene.camera = None
    bpy.data.objects.remove(co)
    bpy.data.cameras.remove(cam)


def strip(paths, out):
    """The pictures side by side, left to right."""
    imgs = [bpy.data.images.load(str(p)) for p in paths]
    w, h = imgs[0].size
    both = bpy.data.images.new(out.stem, len(imgs) * w, h, alpha=False)
    buf = np.zeros((h, len(imgs) * w, 4), dtype=np.float32)
    for i, im in enumerate(imgs):
        a = np.empty(w * h * 4, dtype=np.float32)
        im.pixels.foreach_get(a)
        buf[:, i * w:(i + 1) * w, :] = a.reshape(h, w, 4)
    both.pixels.foreach_set(buf.ravel())
    both.filepath_raw = str(out)
    both.file_format = 'PNG'
    both.save()
    for im in imgs + [both]:
        bpy.data.images.remove(im)
    for p in paths:
        p.unlink()


build()
finish_uvs()
images = {'dome': write_png('dome', dome_pixels()), 'dome_glass': write_png('glass', glass_pixels())}
scene, collections = to_scene('BWR | lube oil valve', images)
bpy.context.window.scene = scene   # the scene on screen is the one whose animation a frame change evaluates
snapshots(scene, collections)
lighting(scene)

import sys
if '--no-previews' not in sys.argv:   # (after a `--` on the command line)
    # the whole valve, wide open, from the north-west and above: the switch box's window and its conduit boss, the handwheel behind
    render(scene, OUT / 'preview_beauty.png', (.5 - 3.0, .6 + 1.5, .5 - 1.7), (.5, .6, .5), STEPS, size=(1100, 1000), ortho=1.36)
    # the limit switch box close up, shut, from the west and a little north
    render(scene, OUT / 'preview_switch_box.png', (.5 - 3, .87 + 1.35, .5 - 1.5), (.5, .87, .5), 0, size=(1100, 900), ortho=.56)
    # shut, half and open side by side, from the west and above: a window of the dome square on
    shots = []
    for frame in (0, 6, STEPS):
        shots.append(OUT / f'_pos_{frame}.png')
        render(scene, shots[-1], (.5 - 3, .66 + 1.3, .5 + 1.0), (.5, .66, .5), frame, size=(700, 800), ortho=1.2)
    strip(shots, OUT / 'preview_positions.png')

for obj in list(bpy.data.scenes['Scene'].objects):
    bpy.data.objects.remove(obj)
bpy.data.scenes.remove(bpy.data.scenes['Scene'])
scene.frame_set(0)
for image in images.values():
    image.pack()
bpy.context.preferences.filepaths.save_version = 0   # no lube_oil_valve.blend1 beside it
bpy.ops.wm.save_as_mainfile(filepath=str(OUT / 'lube_oil_valve.blend'))
print('Saved the editable Blender scene and exported its meshes.')
