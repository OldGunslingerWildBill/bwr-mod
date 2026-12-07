"""Blender-authored Lube Oil Valve: a gear-operated quarter-turn valve with a side handwheel, a position scale and a limit switch
box with a rotating dome indicator. Run headless:

    blender.exe --background --factory-startup --python art/models/lube_oil_valve/build_models.py

Writes the four mesh snapshots tools-export-lube-oil-valve.py bakes (lube_oil_valve_body.json, the block's own model, and
lube_oil_valve_wheel.json, lube_oil_valve_pointer.json and lube_oil_valve_dome.json, the three moving parts the block entity
renderer draws, all at step 0, shut), dome.png (the dome's two legends) and scale.png (the 0 / 50 / 100 % scale), both drawn here,
lube_oil_valve.blend (one editable scene: each moving part hangs on an empty that is keyed from frame 0, shut, to frame 11, wide
open, so scrubbing the timeline strokes the valve) and the previews preview_shut.png, preview_half.png, preview_open.png,
preview_positions.png (steps 0, 3, 6, 9, 11 side by side, the scale side) and preview_indicators.png (the scale and the dome close
up at the same steps).

Units: the geometry is written in sixteenths of a block (one texel of a vanilla texture) and divided by 16; game coordinates
are X east, Y up, Z south, the flow runs along Z (the blockstate turns it for east and west), the pipe centre is (8, 8).

What it is (see TURBINE-AUX.md, "The Lube Oil Valve", with the references it was drawn from; no model or texture is copied):
  * two bolted flanges on the block faces, the oil pipe's port flange pair (radius 4.5, 1.5 thick, four studs), where the ball
    valve this replaces had them;
  * the valve body in the pipe's lube-oil brown (the paint is baked in as the material colour; the block has no colour
    handler): the chest between two tapered necks, a body seam, and the mounting neck and pad the operator is bolted on;
  * the gear operator: a cast worm gearbox on the pad, the worm's housing lying across the pipe along its south side with a
    bearing cap on the handwheel side, four cover bolts, and on its west face the position scale, 0 / 50 / 100 % on a quarter arc;
  * on a bracket on the gearbox the limit switch box: a dark enclosure with a lid, a nameplate and a conduit gland, and the
    seat of the dome indicator;
  * MOVING, the wheel: the input shaft and the handwheel on the east side (rim, four spokes, hub, a white index mark), in the
    vertical plane, its axis across the pipe. TURN degrees a step;
  * MOVING, the pointer: the red pointer of the scale, pivoted at the foot of the arc. It sweeps the quarter arc, 0 to 100 %;
  * MOVING, the dome: the indicator on the switch box, a four-faced drum that turns a quarter turn with the valve stem. Two
    opposite faces read SHUT (white on green), the other two OPEN (white on red), the mod's own valve colours; a dark bar on
    its top lies across the pipe when shut and along it when open. Shut, the faces seen from the sides of the pipe read SHUT;
    wide open they read OPEN; between, the drum stands part turned and shows some of each.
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
    'wheel': {'pivot': (12.6, 12.5, 9.7), 'axis': 'x', 'degrees': 135.0},
    'pointer': {'pivot': (5.3, 11.95, 8.0), 'axis': 'x', 'degrees': 90.0 / STEPS},
    'dome': {'pivot': (8.0, 15.5, 8.0), 'axis': 'y', 'degrees': 90.0 / STEPS},
}

# ---- materials: key -> (sRGB colour as it goes into the MTL, texture). The texture is multiplied by the colour.
PAINT_TEX = 'bwr:block/pipes/painted_steel'      # the pipe's own paint texture, here with the brown baked in
STEEL_TEX = 'bwr:block/pipes/flange_steel'
FLAT_TEX = 'minecraft:block/white_concrete'
DOME_TEX = 'bwr:block/lube_oil_valve/dome'       # dome.png, drawn below
SCALE_TEX = 'bwr:block/lube_oil_valve/scale'     # scale.png, drawn below
MATERIALS = {
    'body_brown': ((0x6F / 255, 0x4A / 255, 0x2E / 255), PAINT_TEX),   # 0x6F4A2E: the oil pipe's default colour
    'flange_steel': ((0.80, 0.80, 0.82), STEEL_TEX),
    'stud_steel': ((0.62, 0.64, 0.68), STEEL_TEX),
    'gearbox': ((0.16, 0.30, 0.44), FLAT_TEX),         # a cast operator in machine blue
    'gear_cover': ((0.22, 0.38, 0.54), FLAT_TEX),
    'switch_box': ((0.13, 0.14, 0.16), FLAT_TEX),
    'switch_lid': ((0.22, 0.23, 0.26), FLAT_TEX),
    'nameplate': ((0.80, 0.80, 0.76), FLAT_TEX),
    'gasket': ((0.04, 0.045, 0.05), FLAT_TEX),
    'shaft_steel': ((0.78, 0.79, 0.80), STEEL_TEX),
    'wheel_red': ((0.72, 0.10, 0.08), FLAT_TEX),
    'wheel_mark': ((0.97, 0.97, 0.94), FLAT_TEX),
    'pointer_red': ((0.85, 0.10, 0.08), FLAT_TEX),
    'dome': ((1.0, 1.0, 1.0), DOME_TEX),
    'dome_top': ((0.88, 0.88, 0.84), FLAT_TEX),
    'scale': ((1.0, 1.0, 1.0), SCALE_TEX),
}

GROUP = 'body'   # the snapshot the faces being added belong to: body, wheel, pointer or dome

FACES = []   # {'group', 'part', 'mat', 'pts': [(x, y, z)] in blocks, 'uvs'}


def P(x, y, z):
    return Vector((x / 16, y / 16, z / 16))


def add(part, mat, pts, outward, uvs=None):
    """One polygon, wound so its normal (right hand rule) points along `outward`. Fans anything over four corners."""
    pts = [Vector(p) for p in pts]
    n = Vector((0, 0, 0))
    for i in range(len(pts)):   # Newell's normal
        a, b = pts[i], pts[(i + 1) % len(pts)]
        n += Vector(((a.y - b.y) * (a.z + b.z), (a.z - b.z) * (a.x + b.x), (a.x - b.x) * (a.y + b.y)))
    if n.length < 1e-12:
        return
    if n.dot(outward) < 0:
        pts.reverse()
        if uvs:
            uvs = list(reversed(uvs))
    if uvs is None:
        k = max(range(3), key=lambda i: abs(n[i]))
        a, b = [i for i in range(3) if i != k]
        uvs = [(p[a], 1 - p[b]) for p in pts]
    if len(pts) <= 4:
        FACES.append({'group': GROUP, 'part': part, 'mat': mat, 'pts': pts, 'uvs': uvs})
    else:
        for i in range(1, len(pts) - 1):
            FACES.append({'group': GROUP, 'part': part, 'mat': mat, 'pts': [pts[0], pts[i], pts[i + 1]], 'uvs': [uvs[0], uvs[i], uvs[i + 1]]})


def frame(axis):
    d = Vector(axis).normalized()
    a = d.cross(Vector((0, 1, 0)) if abs(d.y) < .9 else Vector((1, 0, 0))).normalized()
    return d, a, d.cross(a).normalized()


def cylinder(part, mat, a, b, r, n=12, caps=(True, True), r_b=None):
    """A solid (optionally tapered) cylinder from point a to point b (blocks), n sides."""
    a, b = Vector(a), Vector(b)
    d, u, v = frame(b - a)
    r_b = r if r_b is None else r_b
    ring = lambda c, rr: [c + rr * (math.cos(t * math.tau / n) * u + math.sin(t * math.tau / n) * v) for t in range(n)]
    ra, rb = ring(a, r / 16), ring(b, r_b / 16)
    length = (b - a).length
    for t in range(n):
        s = (t + 1) % n
        mid = (ra[t] + ra[s]) / 2 - a
        mid -= d * mid.dot(d)
        add(part, mat, [ra[t], ra[s], rb[s], rb[t]], mid, [(t / n, 0), ((t + 1) / n, 0), ((t + 1) / n, length), (t / n, length)])
    if caps[0]:
        add(part, mat, ra, -d, [(.5 + .5 * math.cos(t * math.tau / n), .5 + .5 * math.sin(t * math.tau / n)) for t in range(n)])
    if caps[1]:
        add(part, mat, rb, d, [(.5 + .5 * math.cos(t * math.tau / n), .5 + .5 * math.sin(t * math.tau / n)) for t in range(n)])


def box(part, mat, lo, hi, faces='xXyYzZ'):
    """An axis aligned box from lo to hi (sixteenths). faces: x/X = -x/+x, y/Y, z/Z to draw."""
    x0, y0, z0 = [c / 16 for c in lo]
    x1, y1, z1 = [c / 16 for c in hi]
    v = lambda x, y, z: Vector((x, y, z))
    table = {
        'x': ([v(x0, y0, z0), v(x0, y0, z1), v(x0, y1, z1), v(x0, y1, z0)], (-1, 0, 0)),
        'X': ([v(x1, y0, z0), v(x1, y1, z0), v(x1, y1, z1), v(x1, y0, z1)], (1, 0, 0)),
        'y': ([v(x0, y0, z0), v(x1, y0, z0), v(x1, y0, z1), v(x0, y0, z1)], (0, -1, 0)),
        'Y': ([v(x0, y1, z0), v(x0, y1, z1), v(x1, y1, z1), v(x1, y1, z0)], (0, 1, 0)),
        'z': ([v(x0, y0, z0), v(x0, y1, z0), v(x1, y1, z0), v(x1, y0, z0)], (0, 0, -1)),
        'Z': ([v(x0, y0, z1), v(x1, y0, z1), v(x1, y1, z1), v(x0, y1, z1)], (0, 0, 1)),
    }
    for f in faces:
        pts, n = table[f]
        add(part, mat, pts, Vector(n))


def sphere(part, mat, c, r, rings=8, segs=14):
    c = Vector(c)
    rr = r / 16
    grid = []
    for i in range(rings + 1):
        phi = math.pi * i / rings
        grid.append([c + rr * Vector((math.sin(phi) * math.cos(t * math.tau / segs), math.cos(phi), math.sin(phi) * math.sin(t * math.tau / segs)))
                     for t in range(segs)])
    for i in range(rings):
        for t in range(segs):
            s = (t + 1) % segs
            quad = [grid[i][t], grid[i][s], grid[i + 1][s], grid[i + 1][t]]
            uv = [(t / segs, i / rings), ((t + 1) / segs, i / rings), ((t + 1) / segs, (i + 1) / rings), (t / segs, (i + 1) / rings)]
            pts = []
            uvs = []
            for p, q in zip(quad, uv):   # drop the repeated pole point
                if not any((p - o).length < 1e-9 for o in pts):
                    pts.append(p)
                    uvs.append(q)
            add(part, mat, pts, sum(pts, Vector()) / len(pts) - c, uvs)


def flange(part_prefix, z_face, inward):
    """The bolted flange on a block face: the port flange of the oil pipe, 4.5 radius, 1.5 thick, four stud nuts behind it.
    z_face is 0 or 16; inward is +1 for the z=0 end and -1 for the z=16 end."""
    za, zb = z_face, z_face + inward * 1.5
    cylinder(part_prefix + ' flange', 'flange_steel', P(8, 8, za), P(8, 8, zb), 4.5, n=16)
    cylinder(part_prefix + ' gasket', 'gasket', P(8, 8, zb), P(8, 8, zb + inward * .3), 3.1, n=12, caps=(False, True))
    for i in range(4):
        ang = (i + .5) * math.tau / 4
        cx, cy = 8 + 3.5 * math.cos(ang), 8 + 3.5 * math.sin(ang)
        lo = min(zb, zb + inward * 1.0)
        box(part_prefix + ' stud nut', 'stud_steel', (cx - .55, cy - .55, lo), (cx + .55, cy + .55, lo + 1.0))



def quad(part, mat, pts, outward, uvs=None):
    add(part, mat, [P(*p) for p in pts], Vector(outward), uvs)



# ---- the gear operator (sixteenths)
GB_X0, GB_X1 = 5.5, 10.5               # the gearbox, across the pipe
GB_Z0, GB_Z1 = 5.9, 10.1               # ... and along it
GB_Y0, GB_Y1 = 11.5, 13.9
SCALE_Y0, SCALE_Y1 = 11.7, 13.8        # the scale plate on the west face: 4.2 x 2.1, twice as wide as tall like scale.png
WHEEL_R = 3.2


def turned_box(part, mat, centre, along, across, up, length, width, height):
    """A box of the given length along `along`, centred on `centre` (blocks), for parts that do not lie on an axis."""
    a, b, c = Vector(along).normalized(), Vector(across).normalized(), Vector(up).normalized()
    o = Vector(centre)
    l, w, h = length / 32, width / 32, height / 32
    corner = lambda sa, sb, sc: o + sa * l * a + sb * w * b + sc * h * c
    for axis, (u, v, n) in enumerate(((b, c, a), (a, c, b), (a, b, c))):
        for s in (-1, 1):
            if axis == 0:
                pts = [corner(s, -1, -1), corner(s, 1, -1), corner(s, 1, 1), corner(s, -1, 1)]
            elif axis == 1:
                pts = [corner(-1, s, -1), corner(1, s, -1), corner(1, s, 1), corner(-1, s, 1)]
            else:
                pts = [corner(-1, -1, s), corner(1, -1, s), corner(1, 1, s), corner(-1, 1, s)]
            add(part, mat, pts, s * n)


def build():
    global GROUP
    FACES.clear()
    # ================= the body: the block's own model
    GROUP = 'body'
    # flanges at both block faces and the tapered necks to the chest
    flange('inlet', 0.0, +1)
    flange('outlet', 16.0, -1)
    cylinder('inlet neck', 'body_brown', P(8, 8, 1.8), P(8, 8, 5.4), 2.6, caps=(False, False), r_b=3.0)
    cylinder('outlet neck', 'body_brown', P(8, 8, 14.2), P(8, 8, 10.6), 2.6, caps=(False, False), r_b=3.0)
    sphere('valve body', 'body_brown', P(8, 8, 8), 3.4)
    cylinder('body seam', 'body_brown', P(8, 8, 7.7), P(8, 8, 8.3), 3.55, n=14, caps=(True, True))
    # the mounting neck and the pad the operator is bolted on
    cylinder('mounting neck', 'body_brown', P(8, 10.2, 8), P(8, 11.0, 8), 1.9, n=12, caps=(False, False))
    cylinder('mounting pad', 'flange_steel', P(8, 11.0, 8), P(8, GB_Y0, 8), 2.9, n=12)
    # the worm gearbox: the case, its cover with four bolts, and the worm's housing along the south side with its bearing cap on the handwheel side
    box('gearbox', 'gearbox', (GB_X0, GB_Y0, GB_Z0), (GB_X1, GB_Y1, GB_Z1), faces='xXyzZ')
    box('gearbox cover', 'gear_cover', (GB_X0 - .15, GB_Y1, GB_Z0 - .15), (GB_X1 + .15, GB_Y1 + .3, GB_Z1 + .15))
    for sx in (-1, 1):
        for sz in (-1, 1):
            box('cover bolt', 'stud_steel', (8 + sx * 2.2 - .25, GB_Y1 + .3, 8 + sz * 1.75 - .25), (8 + sx * 2.2 + .25, GB_Y1 + .5, 8 + sz * 1.75 + .25), faces='xXYzZ')
    wy, wz = MOTION['wheel']['pivot'][1], MOTION['wheel']['pivot'][2]
    cylinder('worm housing', 'gearbox', P(GB_X0, wy, wz), P(GB_X1 + .5, wy, wz), 1.05, n=10)   # flush on the west face: the scale is there
    cylinder('worm bearing cap', 'gear_cover', P(GB_X1 + .5, wy, wz), P(GB_X1 + .9, wy, wz), .7, n=8, caps=(False, True))
    # the position scale on the west face, in a thin steel frame
    xs = GB_X0 - .06
    quad('position scale', 'scale', [(xs, SCALE_Y0, GB_Z0), (xs, SCALE_Y0, GB_Z1), (xs, SCALE_Y1, GB_Z1), (xs, SCALE_Y1, GB_Z0)], (-1, 0, 0),
         [(0, 0), (1, 0), (1, 1), (0, 1)])
    cylinder('pointer boss', 'stud_steel', P(xs, MOTION['pointer']['pivot'][1], 8), P(xs - .12, MOTION['pointer']['pivot'][1], 8), .22, n=8, caps=(False, True))
    # the limit switch box on its bracket: enclosure, lid, nameplate (west), conduit gland (north) and the dome's seat
    box('switch bracket', 'stud_steel', (6.0, GB_Y1 + .3, 6.3), (10.0, GB_Y1 + .45, 9.7), faces='xXyzZ')
    box('limit switch box', 'switch_box', (6.2, GB_Y1 + .45, 6.4), (9.8, 14.85, 9.6), faces='xXzZ')
    box('limit switch box lid', 'switch_lid', (6.05, 14.85, 6.25), (9.95, 15.0, 9.75))
    quad('nameplate', 'nameplate', [(6.17, 14.5, 7.0), (6.17, 14.5, 9.0), (6.17, 14.78, 9.0), (6.17, 14.78, 7.0)], (-1, 0, 0))
    cylinder('conduit gland', 'stud_steel', P(8, 14.6, 6.4), P(8, 14.6, 5.9), .35, n=6, caps=(False, True))

    # ================= the wheel: the input shaft and the handwheel on the east side, in the vertical plane (it turns about X)
    GROUP = 'wheel'
    px = MOTION['wheel']['pivot'][0]
    cylinder('input shaft', 'shaft_steel', P(GB_X1 + .9, wy, wz), P(px + .45, wy, wz), .32, n=8, caps=(False, True))
    cylinder('handwheel hub', 'wheel_red', P(px - .3, wy, wz), P(px + .3, wy, wz), .8, n=10)
    n = 16
    for t in range(n):   # the rim: a flat ring in the YZ plane
        a0, a1 = t * math.tau / n, (t + 1) * math.tau / n
        pt = lambda r, a, x: P(x, wy + r * math.cos(a), wz + r * math.sin(a))
        mid = Vector((0, math.cos((a0 + a1) / 2), math.sin((a0 + a1) / 2)))
        r_in, r_out, x0, x1 = WHEEL_R - .5, WHEEL_R, px - .2, px + .2
        add('handwheel rim', 'wheel_red', [pt(r_in, a0, x1), pt(r_out, a0, x1), pt(r_out, a1, x1), pt(r_in, a1, x1)], Vector((1, 0, 0)))
        add('handwheel rim', 'wheel_red', [pt(r_in, a0, x0), pt(r_out, a0, x0), pt(r_out, a1, x0), pt(r_in, a1, x0)], Vector((-1, 0, 0)))
        add('handwheel rim', 'wheel_red', [pt(r_out, a0, x0), pt(r_out, a1, x0), pt(r_out, a1, x1), pt(r_out, a0, x1)], mid)
        add('handwheel rim', 'wheel_red', [pt(r_in, a0, x0), pt(r_in, a1, x0), pt(r_in, a1, x1), pt(r_in, a0, x1)], -mid)
    for i in range(4):
        ang = i * math.tau / 4
        d = Vector((0, math.cos(ang), math.sin(ang)))
        mid_r = (.75 + WHEEL_R - .45) / 2
        turned_box('handwheel spoke', 'wheel_red', P(px, wy, wz) + d * mid_r / 16, d, Vector((1, 0, 0)), d.cross(Vector((1, 0, 0))), WHEEL_R - .45 - .75, .26, .44)
    # the index mark: a white pad on the rim, at the top when the valve is shut
    box('handwheel index mark', 'wheel_mark', (px + .2, wy + WHEEL_R - .5, wz - .4), (px + .27, wy + WHEEL_R, wz + .4), faces='XyYzZ')

    # ================= the pointer of the scale, at step 0: at 0 %, 45 degrees to the left of upright as the scale is read (it turns about X)
    GROUP = 'pointer'
    pv = MOTION['pointer']['pivot']
    lean = Vector((0, math.cos(math.radians(45)), -math.sin(math.radians(45))))   # up and towards -Z: the 0 % end of the arc
    turned_box('scale pointer', 'pointer_red', P(pv[0], pv[1], pv[2]) + lean * (1.3 / 2 - .1) / 16, lean, Vector((1, 0, 0)), lean.cross(Vector((1, 0, 0))), 1.3, .1, .2)
    cylinder('pointer hub', 'pointer_red', P(pv[0] + .05, pv[1], pv[2]), P(pv[0] - .08, pv[1], pv[2]), .2, n=8, caps=(False, True))

    # ================= the dome: a four-faced drum on the switch box, at step 0 (it turns about Y). West and east read SHUT, north and south OPEN.
    GROUP = 'dome'
    cylinder('dome seat', 'stud_steel', P(8, 15.0, 8), P(8, 15.12, 8), 1.45, n=12, caps=(False, True))
    h, y0, y1 = 1.0, 15.12, 15.93
    # texture rows from the top: SHUT is the upper half of dome.png (v 0.5 to 1), OPEN the lower (v 0 to 0.5); v runs up
    shut_uv = [(0, .5), (1, .5), (1, 1), (0, 1)]
    open_uv = [(0, 0), (1, 0), (1, .5), (0, .5)]
    quad('dome face west', 'dome', [(8 - h, y0, 8 - h), (8 - h, y0, 8 + h), (8 - h, y1, 8 + h), (8 - h, y1, 8 - h)], (-1, 0, 0), shut_uv)
    quad('dome face east', 'dome', [(8 + h, y0, 8 + h), (8 + h, y0, 8 - h), (8 + h, y1, 8 - h), (8 + h, y1, 8 + h)], (1, 0, 0), shut_uv)
    quad('dome face south', 'dome', [(8 - h, y0, 8 + h), (8 + h, y0, 8 + h), (8 + h, y1, 8 + h), (8 - h, y1, 8 + h)], (0, 0, 1), open_uv)
    quad('dome face north', 'dome', [(8 + h, y0, 8 - h), (8 - h, y0, 8 - h), (8 - h, y1, 8 - h), (8 + h, y1, 8 - h)], (0, 0, -1), open_uv)
    quad('dome top', 'dome_top', [(8 - h, y1, 8 - h), (8 - h, y1, 8 + h), (8 + h, y1, 8 + h), (8 + h, y1, 8 - h)], (0, 1, 0))
    # the bar on top: across the pipe when shut, along it when open, like the stem flat of a quarter-turn valve
    box('dome bar', 'switch_box', (8 - .8, y1, 8 - .2), (8 + .8, 16.0, 8 + .2), faces='xXYzZ')


def moved(group, pts, step):
    """Where a moving part's points are at a step (the renderer's pose, for the previews and the bounds check)."""
    m = MOTION.get(group)
    if m is None:
        return pts
    a = math.radians(step * m['degrees'])
    c, s = math.cos(a), math.sin(a)
    px, py, pz = [v / 16 for v in m['pivot']]
    out = []
    for p in pts:
        x, y, z = p.x - px, p.y - py, p.z - pz
        if m['axis'] == 'y':     # east goes to north
            x, z = x * c + z * s, -x * s + z * c
        else:                    # about X: up goes to south
            y, z = y * c - z * s, y * s + z * c
        out.append(Vector((px + x, py + y, pz + z)))
    return out


def snapshot(group):
    filename = f'lube_oil_valve_{group}.json'
    mine = [f for f in FACES if f['group'] == group]
    faces = [{'vertices': [[round(c, 7) for c in p] + [round(u, 7) for u in uv] for p, uv in zip(f['pts'], f['uvs'])],
              'material': f['mat'], 'part': f['part']} for f in mine]
    pts = [p for f in mine for p in f['pts']]
    boxes = [[min(p[a] for p in pts) for a in range(3)] + [max(p[a] for p in pts) for a in range(3)]]
    mats = {k: {'color': list(v[0]), 'texture': v[1], 'tint': -1} for k, v in MATERIALS.items()}
    data = {'size': [1, 1, 1], 'controller': [0, 0, 0], 'ports': [], 'faces': faces, 'boxes': boxes, 'materials': mats,
            'motion': {'steps': STEPS, 'parts': MOTION}}
    (OUT / filename).write_text(json.dumps(data, separators=(',', ':')), encoding='utf-8', newline='\n')
    quads = sum(1 for f in mine if len(f['pts']) == 4)
    print(filename, len(mine), 'polygons,', quads, 'quads, bounds', [round(min(p[a] for p in pts) * 16, 2) for a in range(3)],
          [round(max(p[a] for p in pts) * 16, 2) for a in range(3)])


# ---- the two textures: the dome's SHUT over OPEN in a 5 x 7 letter, and the scale's quarter arc, both drawn here -----------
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


INK = (0x16, 0x18, 0x1C)
PLATE = (0xEE, 0xEE, 0xE6)
DIGITS = {   # 3 x 5
    '0': ['###', '#.#', '#.#', '#.#', '###'],
    '1': ['.#.', '##.', '.#.', '.#.', '###'],
    '5': ['###', '#..', '###', '..#', '###'],
    '%': ['#.#', '..#', '.#.', '#..', '#.#'],
}


def dome_pixels(size=64):
    """Rows from the top: the upper half SHUT on green, the lower half OPEN on red, a white rule round each."""
    img = np.zeros((size, size, 3), dtype=np.uint8)
    half = size // 2
    for row, (word, ground) in enumerate((('SHUT', SHUT_GREEN), ('OPEN', OPEN_RED))):
        y0 = row * half
        img[y0:y0 + half, :] = ground
        img[y0 + 1, 2:size - 2] = LEGEND_WHITE
        img[y0 + half - 2, 2:size - 2] = LEGEND_WHITE
        img[y0 + 1:y0 + half - 1, 2] = LEGEND_WHITE
        img[y0 + 1:y0 + half - 1, size - 3] = LEGEND_WHITE
        scale, gap = 2, 3
        width = len(word) * 5 * scale + (len(word) - 1) * gap
        x = (size - width) // 2
        top = y0 + (half - 21) // 2      # the letters are 3 texels a dot tall, 2 wide: a tall, narrow legend face
        for ch in word:
            for r, line in enumerate(FONT[ch]):
                for c, dot in enumerate(line):
                    if dot == '#':
                        img[top + r * 3:top + r * 3 + 3, x + c * scale:x + (c + 1) * scale] = LEGEND_WHITE
            x += 5 * scale + gap
    return img


def scale_pixels(w=64, h=32):
    """The scale plate, rows from the top: a quarter arc of twelve ticks (one a step) about the pointer's pivot, 0, 50 and 100 %."""
    img = np.zeros((h, w, 3), dtype=np.uint8)
    img[:, :] = PLATE
    img[0, :] = img[h - 1, :] = INK
    img[:, 0] = img[:, w - 1] = INK
    # the pivot on the plate: the pointer's pivot against the plate's corners
    cx = (MOTION['pointer']['pivot'][2] - GB_Z0) / (GB_Z1 - GB_Z0) * w
    cy = (SCALE_Y1 - MOTION['pointer']['pivot'][1]) / (SCALE_Y1 - SCALE_Y0) * h
    per = w / (GB_Z1 - GB_Z0)   # texels a sixteenth
    for step in range(STEPS + 1):
        a = math.radians(-45 + step * 90 / STEPS)
        major = step in (0, STEPS) or step * 2 in (STEPS - 1, STEPS + 1)
        for r in np.arange(1.25 * per - (4 if major else 2), 1.25 * per + 1.5, .25):
            x, y = int(round(cx + r * math.sin(a) - .5)), int(round(cy - r * math.cos(a) - .5))
            if 0 < x < w - 1 and 0 < y < h - 1:
                img[y, x] = INK

    def text(s, x, y):
        for ch in s:
            for r, line in enumerate(DIGITS[ch]):
                for c, dot in enumerate(line):
                    if dot == '#':
                        img[y + r, x + c] = INK
            x += 4

    text('0', 11, 9)
    text('50', 29, 2)
    text('100', w - 19, 9)
    text('%', w - 7, 24)
    return img


def write_png(name, px):
    h, w = px.shape[:2]
    image = bpy.data.images.new('lube oil valve ' + name, w, h, alpha=False)
    image.colorspace_settings.name = 'sRGB'
    rgba = np.ones((h, w, 4), dtype=np.float32)
    rgba[:, :, :3] = px[::-1].astype(np.float32) / 255     # Blender keeps rows from the bottom; an 8-bit image holds sRGB values
    image.pixels.foreach_set(rgba.ravel())
    image.filepath_raw = str(OUT / (name + '.png'))
    image.file_format = 'PNG'
    image.save()
    return image


# ---- Blender scenes and previews --------------------------------------------------------------------------------------
def lin(x):
    return x / 12.92 if x <= .04045 else ((x + .055) / 1.055) ** 2.4



def blender_material(key, image=None):
    m = bpy.data.materials.new('Lube oil valve | ' + key)
    rgb = [lin(c) for c in MATERIALS[key][0]]
    m.diffuse_color = (*rgb, 1)
    m.use_nodes = True
    b = next(n for n in m.node_tree.nodes if n.bl_idname == 'ShaderNodeBsdfPrincipled')
    b.inputs['Base Color'].default_value = (*rgb, 1)
    if image is not None:
        tex = m.node_tree.nodes.new('ShaderNodeTexImage')
        tex.image = image
        tex.interpolation = 'Closest'
        m.node_tree.links.new(tex.outputs['Color'], b.inputs['Base Color'])
    return m


def g2b(x, y, z):   # game blocks -> Blender coordinates
    return (x, -z, y)



def to_scene(name, images):
    """One scene: the body's parts as they are, each moving part's hung on an empty at its pivot, keyed from step 0 to step 11."""
    scene = bpy.data.scenes.new(name)
    scene.frame_start, scene.frame_end = 0, STEPS
    mats = {}
    empties = {}
    bpy.context.preferences.edit.keyframe_new_interpolation_type = 'LINEAR'   # a step is a frame: no easing between the two keys
    for group, m in MOTION.items():
        e = bpy.data.objects.new(f'{group} (turns about {m["axis"].upper()}; frame = step)', None)
        e.empty_display_size = .08
        e.location = Vector(g2b(*[v / 16 for v in m['pivot']]))
        scene.collection.objects.link(e)
        e.rotation_mode = 'XYZ'
        for frame in (0, STEPS):
            a = math.radians(frame * m['degrees'])
            # game Y is Blender Z and game X is Blender X; the sense of the turn is the same in both
            e.rotation_euler = (a, 0, 0) if m['axis'] == 'x' else (0, 0, a)
            e.keyframe_insert('rotation_euler', frame=frame)
        empties[group] = e
    groups = {}
    for f in FACES:
        groups.setdefault((f['group'], f['part'], f['mat']), []).append(f)
    for (group, part, mat), faces in groups.items():
        verts, polys, uvs = [], [], []
        origin = empties[group].location.copy() if group in empties else Vector((0, 0, 0))
        for f in faces:
            idx = []
            for p, uv in zip(f['pts'], f['uvs']):
                verts.append(Vector(g2b(p.x, p.y, p.z)) - origin)
                idx.append(len(verts) - 1)
                uvs.append((uv[0], uv[1]))
            polys.append(tuple(idx))
        me = bpy.data.meshes.new(part)
        me.from_pydata(verts, [], polys)
        layer = me.uv_layers.new(name='UVMap')
        for i, uv in enumerate(uvs):
            layer.data[i].uv = uv
        me.update()
        if mat not in mats:
            mats[mat] = blender_material(mat, images.get(mat))
        me.materials.append(mats[mat])
        ob = bpy.data.objects.new(part, me)
        scene.collection.objects.link(ob)
        if group in empties:
            ob.parent = empties[group]
    return scene


def render(scene, path, location, target, frame, lens=50, size=(900, 900), ortho=None):
    scene.render.engine = 'BLENDER_WORKBENCH'
    scene.display.shading.light = 'STUDIO'
    scene.display.shading.color_type = 'TEXTURE'
    scene.display.shading.show_cavity = False
    scene.render.resolution_x, scene.render.resolution_y = size
    scene.render.image_settings.file_format = 'PNG'
    scene.render.film_transparent = False
    if scene.world is None:
        world = bpy.data.worlds.new('preview ' + scene.name)
        world.color = (.72, .75, .78)
        scene.world = world
    cam = bpy.data.cameras.new('cam')
    cam.lens = lens
    if ortho:
        cam.type = 'ORTHO'
        cam.ortho_scale = ortho
    co = bpy.data.objects.new('preview camera', cam)
    scene.collection.objects.link(co)
    co.location = Vector(location)
    co.rotation_euler = (Vector(target) - Vector(location)).to_track_quat('-Z', 'Y').to_euler()
    scene.camera = co
    scene.frame_set(frame)
    scene.render.filepath = str(path)
    bpy.ops.render.render(write_still=True, scene=scene.name)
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
# Nothing may leave the block at any step.
for step in range(STEPS + 1):
    for f in FACES:
        for p in moved(f['group'], f['pts'], step):
            assert all(-1e-6 <= c <= 1 + 1e-6 for c in p), (step, f['part'], tuple(round(c * 16, 3) for c in p))
for group in ('body', 'wheel', 'pointer', 'dome'):
    snapshot(group)
images = {'dome': write_png('dome', dome_pixels()), 'scale': write_png('scale', scale_pixels())}
scene = to_scene('BWR | lube oil valve', images)
bpy.context.window.scene = scene   # the scene on screen is the one whose animation a frame change evaluates

# overviews: from the south-east and above (the handwheel side) as the game shows a block
for name, frame in (('shut', 0), ('half', 6), ('open', STEPS)):
    render(scene, OUT / f'preview_{name}.png', g2b(.5 + 2.2, .5 + 1.9, .5 + 2.6), g2b(.5, .5, .5), frame, ortho=1.45)
# the positions side by side, from the west and a little above: the scale square on, the dome above it
shots = []
for frame in (0, 3, 6, 9, STEPS):
    shots.append(OUT / f'_pos_{frame}.png')
    render(scene, shots[-1], g2b(.5 - 3, .62 + .9, .5 + .9), g2b(.5, .62, .5), frame, size=(520, 620), ortho=1.25)
strip(shots, OUT / 'preview_positions.png')
shots = []
for frame in (0, 3, 6, 9, STEPS):
    shots.append(OUT / f'_ind_{frame}.png')
    render(scene, shots[-1], g2b(.5 - 3, .84 + .5, .5 + .5), g2b(.5, .84, .5), frame, size=(520, 520), ortho=.5)
strip(shots, OUT / 'preview_indicators.png')

for obj in list(bpy.data.scenes['Scene'].objects):
    bpy.data.objects.remove(obj)
bpy.data.scenes.remove(bpy.data.scenes['Scene'])
scene.frame_set(0)
for image in images.values():
    image.pack()
bpy.ops.wm.save_as_mainfile(filepath=str(OUT / 'lube_oil_valve.blend'))
print('Saved the editable Blender scene and exported its meshes.')
