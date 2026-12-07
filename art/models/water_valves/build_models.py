"""Blender-authored Motor-Operated Water Valve (second model) and cavity drain port. Run headless:

    blender.exe --background --factory-startup --python art/models/water_valves/build_models.py

It builds two scenes and saves them as water_valves.blend (the first model of the valve is kept as water_valves_v1.blend):

  * "BWR | motor-operated water valve": every part is a named mesh object; the one moving part, the indicator drum, hangs on an
    empty that is keyed from frame 0 (shut) to frame 100 (wide open; the frame is the opening in per cent), so scrubbing the
    timeline strokes the valve. From the scene's objects it writes the two mesh snapshots tools-export-water-valves.py bakes:
    motor_operated_water_valve_body.json (the block's own model) and motor_operated_water_valve_drum.json (the drum the block
    entity renderer draws, at frame 0, shut). It also draws the two textures, limit_switch_drum.png (the drum's two legends) and
    limit_switch_glass.png (the clear dome: a cutout, like vanilla glass), and renders the previews preview_beauty.png,
    preview_actuator.png and preview_positions.png (shut, half, open). `-- --no-previews` skips the renders.
  * "BWR | cavity drain port": unchanged; cavity_drain_port.json comes out byte for byte as it was.

Units: the valve's geometry is written in sixteenths of a block (one texel of a vanilla texture); game coordinates are X east,
Y up, Z south, the flow runs along Z (the blockstate turns it for the other facings), the pipe centre is (8, 8). In Blender a
block is one unit, X is east, Y is north and Z is up.

What the valve is (WATER-PLUMBING.md, "The Motor-Operated Water Valve"; drawn from what such valves look like, for the shapes
only: nothing is copied, and it carries no maker's name, mark or type number):
  * two bolted flanges on the block faces, the High-Pressure Water Pipe's own port flange (radius 6.5, 2 thick, eight studs), so
    a pipe laid against the valve makes a flange pair with it; a flange with nothing bolted to it shows its open bore;
  * the valve body in the water pipe's plant light blue (0x5A9FCC, the pipe's default paint, baked in as the material colour:
    the block has no colour handler): two necks of the pipe's own bore, a wider chest between them, machined flat on top, with
    the short bonnet and its steel mounting pad; a bolted body joint on the north neck, a drain plug underneath;
  * the electric actuator in the blue of the mod's other valve operators: the worm wheel housing on the stem with a bolted
    cover, the worm's tube lying across the pipe on its south side, at the tube's east end the spur gear case with the MOTOR on
    it (a finned grey motor lying along the pipe on its east side, a fan cowl on its north end, a terminal box on top), and at
    its west end the small red declutch handwheel with its declutch lever (a static detail: the motor drives this valve);
  * the VALVE LIMIT SWITCH BOX on a bracket over the stem, the same box as the Lube Oil Valve's: a black cast housing with
    rounded corners, a cover with a flange and a raised crown whose corners are cut away for the four cover screws, a conduit
    boss on its north face with a cable gland and a plug, and the indicator on top: a collar, a clear dome with two windows
    (towards the two sides of the pipe; the other two quarters of the dome are masked black, as on the real thing, so that a
    window never shows the wrong word) and the drum;
  * MOVING, the drum: inside the clear dome, on the valve's stem. Four quarters: the two that stand in the windows when the valve
    is shut read SHUT (white on green), the other two OPEN (white on red), the mod's own valve colours; the top of each quarter is
    its colour too, so the state is read from above as well. It turns a quarter turn over the stroke, so part open a window
    shows some of each. This is the valve's only position display: there is no scale and no pointer.
"""
import json
import math
import sys
from pathlib import Path

import bmesh
import bpy
import numpy as np
from mathutils import Vector

OUT = Path(__file__).resolve().parent
TEXTURES = OUT.parents[2] / 'mod/src/main/resources/assets/bwr/textures'
ID = 'motor_operated_water_valve'

STEPS = 100         # the last frame (wide open): the frame is the opening in per cent
# How the moving part moves: the pivot (sixteenths), the axis it turns about and the degrees a step. A positive turn about +Y
# takes east to north. MotorOperatedWaterValveRenderer holds the same numbers.
MOTION = {
    'drum': {'pivot': (8.0, 15.0, 8.0), 'axis': 'y', 'degrees': 90.0 / STEPS},
}
GROUPS = ('body', 'drum')

# ---- materials: key -> (sRGB colour as it goes into the MTL, texture). The texture is multiplied by the colour.
PAINT_TEX = 'bwr:block/pipes/painted_steel'      # the pipe's own paint texture, here with the pipe's blue baked in
STEEL_TEX = 'bwr:block/pipes/flange_steel'
FLAT_TEX = 'minecraft:block/white_concrete'
DRUM_TEX = 'bwr:block/water_valves/limit_switch_drum'     # limit_switch_drum.png, drawn below: the drum's legends
GLASS_TEX = 'bwr:block/water_valves/limit_switch_glass'   # limit_switch_glass.png, drawn below: the clear dome
MATERIALS = {
    'body_blue': ((0x5A / 255, 0x9F / 255, 0xCC / 255), PAINT_TEX),   # 0x5A9FCC: the water pipe's default paint
    'flange_steel': ((1.0, 1.0, 1.0), STEEL_TEX),      # as the pipe's own port flange and collars: the bare texture
    'stud_steel': ((0.72, 0.74, 0.78), STEEL_TEX),
    'gearbox': ((0.16, 0.30, 0.44), FLAT_TEX),         # the cast actuator in machine blue, as the Lube Oil Valve's gear operator
    'gear_cover': ((0.22, 0.38, 0.54), FLAT_TEX),
    'motor': ((0.46, 0.48, 0.50), FLAT_TEX),           # the motor's finned frame, cast grey
    'motor_end': ((0.33, 0.35, 0.37), FLAT_TEX),       # its end bell and terminal box
    'cowl': ((0.12, 0.125, 0.135), FLAT_TEX),          # the fan cowl
    'bracket_steel': ((0.74, 0.75, 0.77), STEEL_TEX),  # the stainless mounting bracket
    'shaft_steel': ((0.82, 0.83, 0.84), STEEL_TEX),    # shafts and the cover screws
    'switch_box': ((0.105, 0.11, 0.12), FLAT_TEX),     # the black cast housing
    'switch_lid': ((0.15, 0.155, 0.17), FLAT_TEX),     # its cover, a shade lighter so the joint reads
    'gasket': ((0.04, 0.045, 0.05), FLAT_TEX),
    'plug': ((0.84, 0.84, 0.80), FLAT_TEX),            # the plug in the spare conduit entry, the blank rating plate
    'wheel_red': ((0.72, 0.10, 0.08), FLAT_TEX),
    'drum': ((1.0, 1.0, 1.0), DRUM_TEX),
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


def bore(part, origin, axis, outer, inner, depth, n, phase, floor):
    """The open end of a flange: its face from the rim (radius `outer`) in to the bore, the bore's wall `depth` deep, and
    the dark of the pipe at the bottom (the part `floor`). `axis` points into the flange."""
    o = Vector(origin)
    d, u, v = frame(axis)

    def ring(p, t, r):
        return [p.v(o + d * t + r * (math.cos(phase + k * math.tau / n) * u + math.sin(phase + k * math.tau / n) * v)) for k in range(n)]
    rim, mouth, bottom, dark = ring(part, 0, outer), ring(part, 0, inner), ring(part, depth, inner), ring(floor, depth, inner)
    for k in range(n):
        s = (k + 1) % n
        a = phase + (k + .5) * math.tau / n
        part.face([rim[k], rim[s], mouth[s], mouth[k]], -d)
        part.face([mouth[k], mouth[s], bottom[s], bottom[k]], -(math.cos(a) * u + math.sin(a) * v))
    cap(floor, dark, -d)


def flats(profile, n):
    """A lathe profile given by the distance to its flats (as the pipe's radius is) as the distance to its corners."""
    return [(t, r / math.cos(math.pi / n)) for t, r in profile]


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


def slab(part, centre, a, b, c, skip=()):
    """A box about `centre` that need not lie along the axes: a, b and c are its three half edges (vectors, at right angles).
    skip: the faces not drawn, as (index of the half edge, sign)."""
    o, e = Vector(centre), [Vector(a), Vector(b), Vector(c)]
    for i in range(3):
        j, k = (i + 1) % 3, (i + 2) % 3
        for s in (-1, 1):
            if (i, s) in skip:
                continue
            m = o + s * e[i]
            part.quad([m - e[j] - e[k], m + e[j] - e[k], m + e[j] + e[k], m - e[j] + e[k]], s * e[i])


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


# ---- the valve (sixteenths) --------------------------------------------------------------------------------------------------
PIPE_R, FLANGE_R, FLANGE_T = 4.0, 6.5, 2.0         # the water pipe (to its flats) and its port flange (art/models/pipes)
BORE_R = 3.3                                       # the open bore seen in a flange that nothing is bolted to
CHEST_R, PAD_Y = 4.6, 12.0                         # the body's chest; its top is machined flat at the pipe's own height
# The stack over the stem. The pad is at 12; everything above it has four sixteenths to stand in.
GEAR_Y0, GEAR_Y1, COVER_Y1 = 12.0, 12.5, 12.65     # the worm wheel housing and its cover
PLATE_Y0, BOX_Y0 = 12.8, 12.95                     # the bracket's top plate; the switch box stands on it
BOX_Y1, LID_Y1, CROWN_Y1 = 13.7, 13.9, 14.35       # the housing, the cover's flange, the cover's crown
COLLAR_Y1 = 14.47
DRUM_Y0, DRUM_Y1, DRUM_R = 14.55, 15.82, 1.5
DOME_R, DOME_WALL_Y1, DOME_TOP_R, DOME_Y1 = 1.8, 15.7, 1.5, 16.0
BOX_HX, BOX_HZ = 2.5, 2.7                          # half the housing, across the pipe and along it
SEGS = 24                                          # the dome and the drum: 15 degrees a side, six sides a quarter
WY, WZ = 12.7, 11.45                               # the worm's axis: across the pipe, south of the stem
CASE_X, MOTOR_X, MOTOR_Y, MOTOR_R = 13.0, 13.05, 12.6, 1.15   # the spur gear case at the worm's east end; the motor's axis (along Z)
WHEEL_X, WHEEL_R = 3.0, 1.7                        # the declutch handwheel at the worm's west end


def quarter_angle(k):
    """The angle (from east towards south) of the dome's k-th corner: quarter 0 looks east, 1 south, 2 west, 3 north."""
    return math.radians(-45 + k * 360 / SEGS)


def ring_point(r, y, k):
    return (8 + r * math.cos(quarter_angle(k)), y, 8 + r * math.sin(quarter_angle(k)))


def build():
    PARTS.clear()
    half = math.pi / 16   # sixteen sides with a flat on top, as the pipe has
    # ================= the body: the block's own model
    for name, z0, s in (('inlet', 0.0, 1), ('outlet', 16.0, -1)):
        flange = Part(f'{name} flange', 'body', 'flange_steel')
        lathe(flange, (8, 8, z0), (0, 0, s), flats([(0, FLANGE_R), (FLANGE_T - .3, FLANGE_R), (FLANGE_T, FLANGE_R - .3)], 16), n=16, caps=(False, True), phase=half)
        bore(flange, (8, 8, z0), (0, 0, s), FLANGE_R / math.cos(half), BORE_R / math.cos(half), 1.2, 16, half, Part(f'{name} bore', 'body', 'gasket'))
        lathe(Part(f'{name} flange hub', 'body', 'flange_steel'), (8, 8, z0), (0, 0, s), flats([(FLANGE_T, 4.9), (FLANGE_T + .2, 4.9), (FLANGE_T + .75, 4.2)], 16), n=16,
              caps=(False, False), phase=half)
        nuts = Part(f'{name} flange stud nuts', 'body', 'stud_steel')
        for i in range(8):
            ang = (i + .5) * math.tau / 8
            c = (8 + 5.6 * math.cos(ang), 8 + 5.6 * math.sin(ang), z0)
            lathe(nuts, c, (0, 0, s), [(FLANGE_T, .55), (FLANGE_T + .55, .55)], n=6, caps=(False, True))
            lathe(nuts, c, (0, 0, s), [(FLANGE_T + .55, .27), (FLANGE_T + .9, .27)], n=6, caps=(False, True))
    body = Part('valve body', 'body', 'body_blue')
    lathe(body, (8, 8, 0), (0, 0, 1),
          flats([(FLANGE_T, PIPE_R), (4.6, PIPE_R), (5.4, CHEST_R), (10.6, CHEST_R), (11.4, PIPE_R), (16 - FLANGE_T, PIPE_R)], 16), n=16, caps=(False, False), phase=half)
    for v in body.bm.verts:   # the chest's top is machined flat: the pad the actuator stands on
        v.co.y = min(v.co.y, PAD_Y)
    lathe(Part('body joint', 'body', 'body_blue'), (8, 8, 0), (0, 0, 1), flats([(3.4, 4.75), (4.0, 4.75)], 16), n=16, phase=half)
    bolts = Part('body joint bolts', 'body', 'stud_steel')
    for i in range(8):
        ang = i * math.tau / 8
        c = (8 + 4.38 * math.cos(ang), 8 + 4.38 * math.sin(ang), 0)
        lathe(bolts, c, (0, 0, 1), [(3.15, .22), (3.4, .22)], n=6, caps=(True, False))
        lathe(bolts, c, (0, 0, 1), [(4.0, .22), (4.25, .22)], n=6, caps=(False, True))
    lathe(Part('drain plug', 'body', 'stud_steel'), (8, 8 - CHEST_R, 8), (0, -1, 0), [(-.05, .6), (.45, .6)], n=6, caps=(False, True))
    lathe(Part('bonnet', 'body', 'body_blue'), (8, 0, 8), (0, 1, 0), [(10.0, 3.15), (11.55, 3.15)], n=16, caps=(False, False))
    lathe(Part('mounting pad', 'body', 'flange_steel'), (8, 0, 8), (0, 1, 0), [(11.55, 3.35), (PAD_Y, 3.35)], n=16)
    # the actuator: the round housing of the worm wheel on the stem, its cover, and the worm's tube across the pipe on the south side
    lathe(Part('worm wheel housing', 'body', 'gearbox'), (8, 0, 8), (0, 1, 0), [(GEAR_Y0, 2.75), (GEAR_Y0 + .15, 2.95), (GEAR_Y1, 2.95)], n=16, caps=(False, False))
    lathe(Part('worm wheel cover', 'body', 'gear_cover'), (8, 0, 8), (0, 1, 0), [(GEAR_Y1, 3.08), (COVER_Y1, 3.08)], n=16)
    bolts = Part('worm wheel cover bolts', 'body', 'stud_steel')
    for i in range(8):
        ang = (i + .5) * math.tau / 8
        lathe(bolts, (8 + 2.72 * math.cos(ang), 0, 8 + 2.72 * math.sin(ang)), (0, 1, 0), [(COVER_Y1, .2), (COVER_Y1 + .12, .2)], n=6, caps=(False, True))
    lathe(Part('worm tube', 'body', 'gearbox'), (0, WY, WZ), (1, 0, 0), [(4.4, .75), (11.7, .75)], n=10, caps=(False, False))
    box(Part('worm web', 'body', 'gearbox'), (6.2, GEAR_Y0, 8.0), (9.8, GEAR_Y1, WZ), faces='xXY')
    # ... its west end: the bearing housing, the declutch lever on it, and the small declutch handwheel on the worm's shaft
    lathe(Part('worm bearing housing', 'body', 'gear_cover'), (4.4, WY, WZ), (-1, 0, 0), [(-.2, .95), (.3, .95)], n=10)
    lathe(Part('handwheel shaft', 'body', 'shaft_steel'), (4.1, WY, WZ), (-1, 0, 0), [(0, .28), (1.2, .28)], n=8, caps=(False, False))
    lathe(Part('handwheel hub', 'body', 'wheel_red'), (WHEEL_X + .3, WY, WZ), (-1, 0, 0), [(0, .42), (.12, .55), (.48, .55), (.6, .42)], n=10)
    lathe(Part('handwheel nut', 'body', 'shaft_steel'), (WHEEL_X - .3, WY, WZ), (-1, 0, 0), [(0, .3), (.16, .3)], n=6, caps=(False, True))
    torus(Part('handwheel rim', 'body', 'wheel_red'), (WHEEL_X, WY, WZ), (1, 0, 0), WHEEL_R, .23, n=16, m=6)
    spokes = Part('handwheel spokes', 'body', 'wheel_red')
    r0, r1, w, t = .5, WHEEL_R - .15, .15, .09
    box(spokes, (WHEEL_X - t, WY + r0, WZ - w), (WHEEL_X + t, WY + r1, WZ + w), faces='xXzZ')
    box(spokes, (WHEEL_X - t, WY - r1, WZ - w), (WHEEL_X + t, WY - r0, WZ + w), faces='xXzZ')
    box(spokes, (WHEEL_X - t, WY - w, WZ + r0), (WHEEL_X + t, WY + w, WZ + r1), faces='xXyY')
    box(spokes, (WHEEL_X - t, WY - w, WZ - r1), (WHEEL_X + t, WY + w, WZ - r0), faces='xXyY')
    lathe(Part('declutch lever pivot', 'body', 'gear_cover'), (4.95, 0, WZ), (0, 1, 0), [(WY + .6, .34), (WY + .88, .34)], n=8, caps=(False, True))
    box(Part('declutch lever', 'body', 'shaft_steel'), (4.82, WY + .88, WZ - .1), (5.08, WY + 1.02, WZ + 1.35), faces='xXYzZy')
    lathe(Part('declutch lever grip', 'body', 'gasket'), (4.95, WY + .95, WZ + 1.35), (0, 0, 1), [(0, .2), (.1, .27), (.55, .27), (.65, .18)], n=8, caps=(False, True))
    # ... its east end: the spur gear case with its cover towards the south, and the motor on its north face, lying along the pipe
    loft(Part('motor gear case', 'body', 'gearbox'), CASE_X, 11.2, 1.45, 1.3, .45, 2, [(11.3, .16), (11.46, 0), (13.74, 0), (13.9, .16)])
    box(Part('motor gear case cover', 'body', 'gear_cover'), (CASE_X - 1.1, 11.6, 12.5), (CASE_X + 1.1, 13.6, 12.66), faces='xXyYZ')
    bolts = Part('motor gear case cover bolts', 'body', 'stud_steel')
    for dx in (-.85, .85):
        for y in (11.85, 13.35):
            lathe(bolts, (CASE_X + dx, y, 12.66), (0, 0, 1), [(0, .16), (.1, .16)], n=6, caps=(False, True))
    box(Part('rating plate', 'body', 'plug'), (CASE_X + 1.45, 12.2, 10.6), (CASE_X + 1.47, 13.1, 11.8), faces='XyYzZ')
    lathe(Part('motor flange', 'body', 'gear_cover'), (MOTOR_X, MOTOR_Y, 9.9), (0, 0, -1), [(0, 1.38), (.3, 1.38)], n=12, caps=(False, True))
    lathe(Part('motor frame', 'body', 'motor'), (MOTOR_X, MOTOR_Y, 9.6), (0, 0, -1), [(0, MOTOR_R), (5.2, MOTOR_R)], n=12, caps=(False, False))
    fins = Part('motor cooling fins', 'body', 'motor')
    for k in range(12):
        a = (k + .5) * math.tau / 12
        if abs(math.degrees(a) - 90) < 31:
            continue   # the terminal box sits there
        radial, tangent = Vector((math.cos(a), math.sin(a), 0)), Vector((-math.sin(a), math.cos(a), 0))
        slab(fins, Vector((MOTOR_X, MOTOR_Y, 7.0)) + radial * (MOTOR_R * math.cos(math.pi / 12) + .1), radial * .14, tangent * .075, Vector((0, 0, 2.3)), skip=((0, -1),))
    lathe(Part('motor end bell', 'body', 'motor_end'), (MOTOR_X, MOTOR_Y, 4.4), (0, 0, -1), [(-.25, 1.22), (0, 1.22)], n=12, caps=(True, False))
    lathe(Part('motor fan cowl', 'body', 'cowl'), (MOTOR_X, MOTOR_Y, 4.4), (0, 0, -1), [(0, 1.3), (1.25, 1.3), (1.5, 1.05)], n=12)
    lathe(Part('motor fan cowl intake', 'body', 'gasket'), (MOTOR_X, MOTOR_Y, 2.9), (0, 0, -1), [(0, .8), (.03, .8)], n=12, caps=(False, True))
    loft(Part('motor terminal box', 'body', 'motor_end'), MOTOR_X, 7.3, .8, 1.0, .2, 1, [(MOTOR_Y + .95, 0), (MOTOR_Y + 1.5, 0), (MOTOR_Y + 1.58, .08)], caps=(False, True))
    lathe(Part('motor cable gland', 'body', 'stud_steel'), (MOTOR_X, MOTOR_Y + 1.25, 8.3), (0, 0, 1), [(0, .26), (.22, .26)], n=6, caps=(False, True))
    lathe(Part('motor cable gland seal', 'body', 'gasket'), (MOTOR_X, MOTOR_Y + 1.25, 8.52), (0, 0, 1), [(0, .15), (.12, .15)], n=6, caps=(False, True))
    # the mounting bracket over the worm wheel cover: two short legs and the top plate the switch box stands on
    bracket = Part('switch box bracket', 'body', 'bracket_steel')
    box(bracket, (5.9, PLATE_Y0, 6.6), (10.1, BOX_Y0, 9.4))
    for x0, x1 in ((6.15, 6.37), (9.63, 9.85)):
        box(bracket, (x0, COVER_Y1, 6.9), (x1, PLATE_Y0, 9.1), faces='xXzZ')
    lathe(Part('stem coupling', 'body', 'shaft_steel'), (8, 0, 8), (0, 1, 0), [(COVER_Y1, .4), (PLATE_Y0, .4)], n=8, caps=(False, False))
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
            # the glass top's UVs: the lower part of the glass texture, laid flat over the top
            part.quad(top, (0, 1, 0), [(.5 + (x - 8) / (2 * DOME_TOP_R) * .9, .19 + (z - 8) / (2 * DOME_TOP_R) * .34) for x, _, z in top] if window else None)

    # ================= the drum under the clear dome, at frame 0 (it turns about Y). East and west read SHUT, north and south OPEN.
    drum = Part('indicator drum', 'drum', 'drum')
    for k in range(SEGS):
        q, j = divmod(k, SEGS // 4)
        v0 = .5 if q % 2 == 0 else 0     # SHUT is the upper half of the drum texture (v 0.5 to 1), OPEN the lower; v runs up
        a = quarter_angle(k + .5)
        u0, u1 = 1 - j * 4 / SEGS, 1 - (j + 1) * 4 / SEGS
        wall = [ring_point(DRUM_R, DRUM_Y0, k), ring_point(DRUM_R, DRUM_Y0, k + 1), ring_point(DRUM_R, DRUM_Y1, k + 1), ring_point(DRUM_R, DRUM_Y1, k)]
        drum.quad(wall, (math.cos(a), 0, math.sin(a)), [(u0, v0), (u1, v0), (u1, v0 + .5), (u0, v0 + .5)])
        if k % 2 == 0:   # the top, in the quarter's colour: a patch of the legend's plain ground
            top = [(8, DRUM_Y1, 8), ring_point(DRUM_R, DRUM_Y1, k), ring_point(DRUM_R, DRUM_Y1, k + 1), ring_point(DRUM_R, DRUM_Y1, k + 2)]
            g = v0 + .5 - 2.5 / 64
            drum.quad(top, (0, 1, 0), [(1.5 / 64, g), (2.5 / 64, g), (2.5 / 64, g + 1 / 64), (1.5 / 64, g + 1 / 64)])
    lathe(Part('indicator drum boss', 'drum', 'dome_mask'), (8, 0, 8), (0, 1, 0), [(DRUM_Y1, .34), (DRUM_Y1 + .08, .34)], n=8, caps=(False, True))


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


def drum_pixels(size=64):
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
    img[16, :, 3] = 255                  # the rim of the top
    return img


def write_png(name, px):
    h, w = px.shape[:2]
    image = bpy.data.images.new('water valve ' + name, w, h, alpha=True)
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


def game_texture(texture):
    """The mod's own texture behind a material (the pipe's paint and steel), so the previews show what the game multiplies in."""
    namespace, path = texture.split(':')
    file = TEXTURES / (path + '.png')
    if namespace != 'bwr' or not file.exists():
        return None
    image = bpy.data.images.load(str(file), check_existing=True)
    image.colorspace_settings.name = 'sRGB'
    return image


def blender_material(key, image=None):
    m = bpy.data.materials.new('Motor-operated water valve | ' + key)
    rgb = [lin(c) for c in MATERIALS[key][0]]
    m.diffuse_color = (*rgb, 1)
    m.use_nodes = True
    b = next(n for n in m.node_tree.nodes if n.bl_idname == 'ShaderNodeBsdfPrincipled')
    b.inputs['Base Color'].default_value = (*rgb, 1)
    b.inputs['Roughness'].default_value = .55
    own = image is not None
    image = image or game_texture(MATERIALS[key][1])
    if image is not None:
        tex = m.node_tree.nodes.new('ShaderNodeTexImage')
        tex.image = image
        tex.interpolation = 'Closest'
        if own:
            m.node_tree.links.new(tex.outputs['Color'], b.inputs['Base Color'])
        else:                            # the game multiplies the texture by the material's colour
            mix = m.node_tree.nodes.new('ShaderNodeMix')
            mix.data_type = 'RGBA'
            mix.blend_type = 'MULTIPLY'
            mix.inputs[0].default_value = 1.0
            mix.inputs[7].default_value = (*rgb, 1)
            m.node_tree.links.new(tex.outputs['Color'], mix.inputs[6])
            m.node_tree.links.new(mix.outputs[2], b.inputs['Base Color'])
        if key == 'dome_glass':          # a cutout, as the game draws it
            m.node_tree.links.new(tex.outputs['Alpha'], b.inputs['Alpha'])
    return m


def g2b(x, y, z):   # game blocks -> Blender coordinates
    return (x, -z, y)


def b2g(p):         # ... and back
    return (p[0], p[2], -p[1])


def to_scene(name, images):
    """One scene: a collection for each snapshot; the body's parts as they are, the moving part hung on an empty at its pivot
    that is keyed from frame 0 to frame 100."""
    scene = bpy.data.scenes.new(name)
    scene.frame_start, scene.frame_end = 0, STEPS
    mats, empties, collections = {}, {}, {}
    bpy.context.preferences.edit.keyframe_new_interpolation_type = 'LINEAR'   # a frame is a per cent: no easing between the two keys
    for group in GROUPS:
        collections[group] = bpy.data.collections.new(group if group == 'body' else group + ' (moving)')
        scene.collection.children.link(collections[group])
    for group, m in MOTION.items():
        e = bpy.data.objects.new(f'{group} (turns about {m["axis"].upper()}; frame = per cent open)', None)
        e.empty_display_size = .08
        e.location = Vector(g2b(*[v / 16 for v in m['pivot']]))
        collections[group].objects.link(e)
        e.rotation_mode = 'XYZ'
        for frame_no in (0, STEPS):
            a = math.radians(frame_no * m['degrees'])
            # game Y is Blender Z and game X is Blender X; the sense of the turn is the same in both
            e.rotation_euler = (a, 0, 0) if m['axis'] == 'x' else (0, 0, a)
            e.keyframe_insert('rotation_euler', frame=frame_no)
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
        # Nothing may leave the block at any frame.
        for step in range(STEPS + 1):
            for p in pts:
                q = moved(group, p, step)
                assert all(-1e-6 <= c <= 1 + 1e-6 for c in q), (group, step, [round(c * 16, 3) for c in q])
        boxes = [[min(p[a] for p in pts) for a in range(3)] + [max(p[a] for p in pts) for a in range(3)]]
        mats = {k: {'color': list(v[0]), 'texture': v[1], 'tint': -1} for k, v in MATERIALS.items()}
        data = {'size': [1, 1, 1], 'controller': [0, 0, 0], 'ports': [], 'faces': faces, 'boxes': boxes, 'materials': mats,
                'motion': {'steps': STEPS, 'parts': MOTION}}
        filename = f'{ID}_{group}.json'
        (OUT / filename).write_text(json.dumps(data, separators=(',', ':')), encoding='utf-8', newline='\n')
        print(filename, len(faces), 'polygons,', sum(1 for f in faces if len(f['vertices']) == 4), 'quads, bounds',
              [round(c * 16, 2) for c in boxes[0]])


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
    for name, energy, direction in (('key', 2.1, (1.2, 1.6, 1.0)), ('fill', .6, (-1.5, .7, -.6))):
        sun = bpy.data.lights.new('preview ' + name, 'SUN')
        sun.energy = energy
        sun.angle = math.radians(8)
        ob = bpy.data.objects.new('preview ' + name, sun)
        ob.rotation_euler = (-Vector(g2b(*direction))).to_track_quat('-Z', 'Y').to_euler()   # it shines from `direction` (game)
        rig.objects.link(ob)


def render(scene, path, location, target, frame_no, size=(900, 900), ortho=None, lens=80):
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
    scene.frame_set(frame_no)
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


# ---- the cavity drain port: as it has always been built (one unit is one block here) ------------------------------------------
def cavity_drain_port():
    """Flange to the north (-Z), the wet face on the south side. Writes cavity_drain_port.json and leaves its scene in the file."""

    def xyz(p):
        return Vector((p[0], -p[2], p[1]))

    def game(p):
        return (p[0], p[2], -p[1])

    def material(name, rgb, metal=0.0):
        m = bpy.data.materials.new('Water valve | ' + name)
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
    CONCRETE = material('wall frame', (.42, .43, .44))
    GRATE = material('strainer', (.12, .14, .15), .5)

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

    def block(scene, name, lo, hi, mat):
        x0, y0, z0 = lo
        x1, y1, z1 = hi
        vs = [(x0, y0, z0), (x1, y0, z0), (x1, y1, z0), (x0, y1, z0), (x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1)]
        fs = [(0, 3, 2, 1), (4, 5, 6, 7), (0, 1, 5, 4), (3, 7, 6, 2), (0, 4, 7, 3), (1, 2, 6, 5)]
        return mesh_object(scene, name, vs, fs, mat)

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

    scene = bpy.data.scenes.new('BWR | cavity drain port')
    block(scene, 'wall frame', (0.0, 0.0, .5), (1.0, 1.0, .93), CONCRETE)
    sleeve(scene, 'drain bore', (0.5, .5, 0), (0.5, .5, .52), .225, .19, BODY)
    flange(scene, 'drain connection', (0.5, .5, 0), (0, 0, -1), radius=.31, bolts=8)
    sleeve(scene, 'inner dish', (0.5, .5, .93), (0.5, .5, .945), .27, 0, DARK)
    sleeve(scene, 'strainer ring', (0.5, .5, .93), (0.5, .5, .99), .36, .27, STEEL)
    for k in range(-2, 3):
        block(scene, 'strainer bar', (0.5 + k * .09 - .012, .5 - .27, .945), (0.5 + k * .09 + .012, .5 + .27, .975), GRATE)
    for k in range(-2, 3):
        block(scene, 'strainer cross bar', (0.5 - .27, .5 + k * .09 - .012, .945), (0.5 + .27, .5 + k * .09 + .012, .96), GRATE)
    export_scene(scene, 'cavity_drain_port.json', {'size': [1, 1, 1], 'controller': [0, 0, 0], 'ports': []})
    return scene


# ---- build, export, preview, save --------------------------------------------------------------------------------------------
build()
finish_uvs()
images = {'drum': write_png('limit_switch_drum', drum_pixels()), 'dome_glass': write_png('limit_switch_glass', glass_pixels())}
scene, collections = to_scene('BWR | motor-operated water valve', images)
bpy.context.window.scene = scene   # the scene on screen is the one whose animation a frame change evaluates
snapshots(scene, collections)
lighting(scene)

if '--no-previews' not in sys.argv:   # (after a `--` on the command line)
    # the whole valve, shut, from the south-east and above: the motor along the pipe, its gear case, a window of the dome
    render(scene, OUT / 'preview_beauty.png', (.5 + 3.0, .55 + 2.3, .5 + 1.9), (.5, .55, .5), 0, size=(1100, 1000), ortho=1.5)
    # the actuator and the limit switch box close up, wide open, from the west and a little north: the handwheel, the conduit boss
    render(scene, OUT / 'preview_actuator.png', (.5 - 3, .84 + 1.5, .5 - 1.6), (.5, .84, .5), STEPS, size=(1100, 900), ortho=.74)
    # shut, half and open side by side, from the west and above: a window of the dome square on
    shots = []
    for frame_no in (0, STEPS // 2, STEPS):
        shots.append(OUT / f'_pos_{frame_no}.png')
        render(scene, shots[-1], (.5 - 3, .58 + 1.5, .5 + 1.0), (.5, .58, .5), frame_no, size=(700, 800), ortho=1.42)
    strip(shots, OUT / 'preview_positions.png')

cavity_drain_port()
for obj in list(bpy.data.scenes['Scene'].objects):   # the factory scene's cube, lamp and camera
    bpy.data.objects.remove(obj)
bpy.data.scenes.remove(bpy.data.scenes['Scene'])
scene.frame_set(0)
for image in images.values():
    image.pack()
bpy.context.preferences.filepaths.save_version = 0   # no water_valves.blend1 beside it
bpy.ops.wm.save_as_mainfile(filepath=str(OUT / 'water_valves.blend'))
print('Saved the editable Blender scenes and exported their meshes.')
