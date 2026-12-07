"""Blender-authored Lube Oil Valve: a hand-operated, rising-stem globe valve with a handwheel and a post indicator. Run headless:

    blender.exe --background --factory-startup --python art/models/lube_oil_valve/build_models.py

Writes the three mesh snapshots tools-export-lube-oil-valve.py bakes (lube_oil_valve_body.json, the block's own model, and
lube_oil_valve_stem.json and lube_oil_valve_target.json, the two moving parts the block entity renderer draws, both at step 0,
shut), target.png (the target's two legends, drawn here), lube_oil_valve.blend (one editable scene: the moving parts hang on two
empties that are keyed from frame 0, shut, to frame 11, wide open, so scrubbing the timeline strokes the valve) and the previews
preview_shut.png, preview_half.png, preview_open.png, preview_positions.png (steps 0, 3, 6, 9, 11 side by side) and
preview_post_indicator.png (the window close up at the same steps).

Units: the geometry is written in sixteenths of a block (one texel of a vanilla texture) and divided by 16; game coordinates
are X east, Y up, Z south, the flow runs along Z (the blockstate turns it for east and west), the pipe centre is (8, 8).

What it is (see TURBINE-AUX.md, "The Lube Oil Valve", with the references it was drawn from; no model or texture is copied):
  * two bolted flanges on the block faces, the oil pipe's port flange pair (radius 4.5, 1.5 thick, four studs), where the ball
    valve this replaces had them;
  * a globe valve body in the pipe's lube-oil brown (the paint is baked in as the material colour; the block has no colour
    handler): the globular chest between two tapered necks, a body seam, a bonnet neck and a bolted bonnet flange;
  * on the bonnet the indicator post: a square cast barrel with a window in each side face (the faces across the pipe), a steel
    bezel round each window, a dark core behind, a cap and the stem bush;
  * MOVING, the stem: the rising stem, the stem nut and the red handwheel (rim, four spokes, hub, a white index mark on the
    rim). Per step it rises LIFT / 11 and turns TURN degrees, counter-clockwise from above to open;
  * MOVING, the target: the target carrier's two plates, one behind each window. Each carries SHUT (white on green) above OPEN
    (white on red), the mod's own valve colours (red open, green shut). It rises PITCH (one legend) over the stroke, so SHUT fills
    the window at step 0, OPEN at step 11 and part of each between: the more red, the more open.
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
LIFT = 0.45         # the stem's rise over the stroke, sixteenths (LubeOilValveRenderer.LIFT_PER_STEP * 11 * 16)
TURN = 135.0        # the handwheel's turn per step, degrees (LubeOilValveRenderer.TURN_PER_STEP)
PITCH = 1.3         # the target's rise over the stroke, sixteenths: the height of one legend (TARGET_PER_STEP * 11 * 16)

# ---- materials: key -> (sRGB colour as it goes into the MTL, texture). The texture is multiplied by the colour.
PAINT_TEX = 'bwr:block/pipes/painted_steel'      # the pipe's own paint texture, here with the brown baked in
STEEL_TEX = 'bwr:block/pipes/flange_steel'
FLAT_TEX = 'minecraft:block/white_concrete'
TARGET_TEX = 'bwr:block/lube_oil_valve/target'   # target.png, drawn below
MATERIALS = {
    'body_brown': ((0x6F / 255, 0x4A / 255, 0x2E / 255), PAINT_TEX),   # 0x6F4A2E: the oil pipe's default colour
    'flange_steel': ((0.80, 0.80, 0.82), STEEL_TEX),
    'stud_steel': ((0.62, 0.64, 0.68), STEEL_TEX),
    'post': ((0.20, 0.27, 0.31), FLAT_TEX),
    'post_cap': ((0.33, 0.36, 0.39), FLAT_TEX),
    'core': ((0.04, 0.045, 0.05), FLAT_TEX),
    'gasket': ((0.04, 0.045, 0.05), FLAT_TEX),
    'stem_steel': ((0.78, 0.79, 0.80), STEEL_TEX),
    'wheel_red': ((0.72, 0.10, 0.08), FLAT_TEX),
    'wheel_mark': ((0.97, 0.97, 0.94), FLAT_TEX),
    'target': ((1.0, 1.0, 1.0), TARGET_TEX),
}

GROUP = 'body'   # the snapshot the faces being added belong to: body, stem or target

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


# ---- the post and its windows (sixteenths)
POST_LO, POST_HI = 6.2, 9.8            # the square barrel, x and z
POST_Y0, POST_Y1 = 11.7, 14.5
WIN_Z0, WIN_Z1 = 6.7, 9.3              # the window in each of the two faces across the pipe
WIN_C = 12.45                          # its centre line: the legend in it is centred here at step 0 (SHUT) and step 11 (OPEN)
WIN_Y0, WIN_Y1 = WIN_C - 0.6, WIN_C + 0.6
REVEAL = 0.32                          # how deep the window is: the core stands this far behind the face
PLATE = 0.22                           # the target plate stands this far behind the face


def quad(part, mat, pts, outward, uvs=None):
    add(part, mat, [P(*p) for p in pts], Vector(outward), uvs)


def ring(part, mat, y0, y1, r_in, r_out, n=16):
    """A flat ring about the stem axis (the handwheel's rim): top, bottom, outer and inner faces."""
    for t in range(n):
        a0, a1 = t * math.tau / n, (t + 1) * math.tau / n
        pt = lambda r, a, y: P(8 + r * math.cos(a), y, 8 + r * math.sin(a))
        mid = Vector((math.cos((a0 + a1) / 2), 0, math.sin((a0 + a1) / 2)))
        add(part, mat, [pt(r_in, a0, y1), pt(r_out, a0, y1), pt(r_out, a1, y1), pt(r_in, a1, y1)], Vector((0, 1, 0)))
        add(part, mat, [pt(r_in, a0, y0), pt(r_out, a0, y0), pt(r_out, a1, y0), pt(r_in, a1, y0)], Vector((0, -1, 0)))
        add(part, mat, [pt(r_out, a0, y0), pt(r_out, a1, y0), pt(r_out, a1, y1), pt(r_out, a0, y1)], mid)
        add(part, mat, [pt(r_in, a0, y0), pt(r_in, a1, y0), pt(r_in, a1, y1), pt(r_in, a0, y1)], -mid)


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
    # the globe: the chest that gives the valve its name, with the cast seam round it in the plane of the stem
    sphere('valve body', 'body_brown', P(8, 8, 8), 3.4)
    cylinder('body seam', 'body_brown', P(8, 8, 7.7), P(8, 8, 8.3), 3.55, n=14, caps=(True, True))
    # the bonnet: a neck out of the chest and the bolted bonnet flange, four stud nuts clear of the post
    cylinder('bonnet neck', 'body_brown', P(8, 10.2, 8), P(8, 11.2, 8), 2.3, n=12, caps=(False, False))
    cylinder('bonnet flange', 'flange_steel', P(8, 11.2, 8), P(8, 11.7, 8), 2.9, n=12)
    for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        cx, cz = 8 + dx * 2.35, 8 + dz * 2.35
        box('bonnet stud nut', 'stud_steel', (cx - .3, 11.7, cz - .3), (cx + .3, 12.05, cz + .3), faces='xXYzZ')
    # the indicator post: the two plain faces (along the pipe) ...
    box('post barrel', 'post', (POST_LO, POST_Y0, POST_LO), (POST_HI, POST_Y1, POST_HI), faces='zZ')
    # ... and the two window faces: four strips round the hole, the hole's reveal, the dark core behind and the bezel in front
    for x_face, sx in ((POST_LO, -1), (POST_HI, +1)):
        n = (sx, 0, 0)
        quad('post barrel', 'post', [(x_face, POST_Y0, POST_LO), (x_face, POST_Y0, POST_HI), (x_face, WIN_Y0, POST_HI), (x_face, WIN_Y0, POST_LO)], n)
        quad('post barrel', 'post', [(x_face, WIN_Y1, POST_LO), (x_face, WIN_Y1, POST_HI), (x_face, POST_Y1, POST_HI), (x_face, POST_Y1, POST_LO)], n)
        quad('post barrel', 'post', [(x_face, WIN_Y0, POST_LO), (x_face, WIN_Y0, WIN_Z0), (x_face, WIN_Y1, WIN_Z0), (x_face, WIN_Y1, POST_LO)], n)
        quad('post barrel', 'post', [(x_face, WIN_Y0, WIN_Z1), (x_face, WIN_Y0, POST_HI), (x_face, WIN_Y1, POST_HI), (x_face, WIN_Y1, WIN_Z1)], n)
        x_in = x_face - sx * REVEAL
        quad('window reveal', 'core', [(x_face, WIN_Y0, WIN_Z0), (x_face, WIN_Y0, WIN_Z1), (x_in, WIN_Y0, WIN_Z1), (x_in, WIN_Y0, WIN_Z0)], (0, 1, 0))
        quad('window reveal', 'core', [(x_face, WIN_Y1, WIN_Z0), (x_face, WIN_Y1, WIN_Z1), (x_in, WIN_Y1, WIN_Z1), (x_in, WIN_Y1, WIN_Z0)], (0, -1, 0))
        quad('window reveal', 'core', [(x_face, WIN_Y0, WIN_Z0), (x_face, WIN_Y1, WIN_Z0), (x_in, WIN_Y1, WIN_Z0), (x_in, WIN_Y0, WIN_Z0)], (0, 0, 1))
        quad('window reveal', 'core', [(x_face, WIN_Y0, WIN_Z1), (x_face, WIN_Y1, WIN_Z1), (x_in, WIN_Y1, WIN_Z1), (x_in, WIN_Y0, WIN_Z1)], (0, 0, -1))
        quad('post core', 'core', [(x_in, WIN_Y0, WIN_Z0), (x_in, WIN_Y0, WIN_Z1), (x_in, WIN_Y1, WIN_Z1), (x_in, WIN_Y1, WIN_Z0)], n)
        xa, xb = sorted((x_face, x_face + sx * .14))
        b = .16   # the bezel's width
        box('window bezel', 'flange_steel', (xa, WIN_Y0 - b, WIN_Z0 - b), (xb, WIN_Y0, WIN_Z1 + b), faces='xXyYzZ')
        box('window bezel', 'flange_steel', (xa, WIN_Y1, WIN_Z0 - b), (xb, WIN_Y1 + b, WIN_Z1 + b), faces='xXyYzZ')
        box('window bezel', 'flange_steel', (xa, WIN_Y0, WIN_Z0 - b), (xb, WIN_Y1, WIN_Z0), faces='xXzZ')
        box('window bezel', 'flange_steel', (xa, WIN_Y0, WIN_Z1), (xb, WIN_Y1, WIN_Z1 + b), faces='xXzZ')
    # the cap and the bush the stem comes out of
    box('post cap', 'post_cap', (POST_LO - .2, POST_Y1, POST_LO - .2), (POST_HI + .2, POST_Y1 + .3, POST_HI + .2))
    cylinder('stem bush', 'stud_steel', P(8, POST_Y1 + .3, 8), P(8, POST_Y1 + .5, 8), .85, n=8, caps=(False, True))

    # ================= the stem: the rising stem and the handwheel, at step 0 (they rise and turn about the stem axis)
    GROUP = 'stem'
    wy = POST_Y1 + .55   # the underside of the handwheel, shut: just clear of the bush
    cylinder('stem', 'stem_steel', P(8, 13.6, 8), P(8, wy + .3, 8), .4, n=8, caps=(False, False))
    cylinder('handwheel hub', 'wheel_red', P(8, wy - .05, 8), P(8, wy + .35, 8), .95, n=10)
    cylinder('stem nut', 'stud_steel', P(8, wy + .35, 8), P(8, wy + .5, 8), .55, n=6)
    ring('handwheel rim', 'wheel_red', wy, wy + .3, 2.75, 3.3)
    for i in range(4):
        ang = i * math.tau / 4
        ca, sa = math.cos(ang), math.sin(ang)
        # a spoke from the hub to the rim, 0.5 wide, built as a turned box
        pts = lambda r, w, y: P(8 + r * ca - w * sa, y, 8 + r * sa + w * ca)
        y0, y1, r0, r1, w = wy + .05, wy + .25, .9, 2.8, .25
        corners = [pts(r0, -w, y0), pts(r1, -w, y0), pts(r1, w, y0), pts(r0, w, y0), pts(r0, -w, y1), pts(r1, -w, y1), pts(r1, w, y1), pts(r0, w, y1)]
        side = Vector((-sa, 0, ca))
        add('handwheel spoke', 'wheel_red', [corners[4], corners[5], corners[6], corners[7]], Vector((0, 1, 0)))
        add('handwheel spoke', 'wheel_red', [corners[0], corners[1], corners[2], corners[3]], Vector((0, -1, 0)))
        add('handwheel spoke', 'wheel_red', [corners[0], corners[1], corners[5], corners[4]], -side)
        add('handwheel spoke', 'wheel_red', [corners[3], corners[2], corners[6], corners[7]], side)
    # the index mark: a white pad on the rim at the end of the spoke that points along the pipe when the valve is shut
    box('handwheel index mark', 'wheel_mark', (7.6, wy + .3, 8 - 3.25), (8.4, wy + .36, 8 - 2.8), faces='xXYzZ')

    # ================= the target: one plate behind each window, at step 0 (it slides straight up)
    GROUP = 'target'
    y_top = WIN_C + PITCH / 2            # SHUT, the upper legend, is centred in the window at step 0
    y_bot = y_top - 2 * PITCH
    # west face (seen looking east, text runs towards +Z) and east face (seen looking west, text runs towards -Z)
    xw, xe = POST_LO + PLATE, POST_HI - PLATE
    quad('target west', 'target', [(xw, y_bot, WIN_Z0), (xw, y_bot, WIN_Z1), (xw, y_top, WIN_Z1), (xw, y_top, WIN_Z0)], (-1, 0, 0),
         [(0, 0), (1, 0), (1, 1), (0, 1)])   # v runs up, as the exporter's OBJ wants it (flip_v): the top row of target.png is the top edge
    quad('target east', 'target', [(xe, y_bot, WIN_Z1), (xe, y_bot, WIN_Z0), (xe, y_top, WIN_Z0), (xe, y_top, WIN_Z1)], (1, 0, 0),
         [(0, 0), (1, 0), (1, 1), (0, 1)])   # v runs up, as the exporter's OBJ wants it (flip_v): the top row of target.png is the top edge


def moved(group, pts, step):
    """Where a moving part's points are at a step (the renderer's pose, for the previews and the bounds check)."""
    if group == 'target':
        return [p + Vector((0, step * PITCH / STEPS / 16, 0)) for p in pts]
    if group == 'stem':
        a = math.radians(step * TURN)
        out = []
        for p in pts:
            x, z = p.x - .5, p.z - .5
            # a positive turn about +Y: east goes to north (counter-clockwise from above)
            out.append(Vector((.5 + x * math.cos(a) + z * math.sin(a), p.y + step * LIFT / STEPS / 16, .5 - x * math.sin(a) + z * math.cos(a))))
        return out
    return pts


def snapshot(group):
    filename = f'lube_oil_valve_{group}.json'
    mine = [f for f in FACES if f['group'] == group]
    faces = [{'vertices': [[round(c, 7) for c in p] + [round(u, 7) for u in uv] for p, uv in zip(f['pts'], f['uvs'])],
              'material': f['mat'], 'part': f['part']} for f in mine]
    pts = [p for f in mine for p in f['pts']]
    boxes = [[min(p[a] for p in pts) for a in range(3)] + [max(p[a] for p in pts) for a in range(3)]]
    mats = {k: {'color': list(v[0]), 'texture': v[1], 'tint': -1} for k, v in MATERIALS.items()}
    data = {'size': [1, 1, 1], 'controller': [0, 0, 0], 'ports': [], 'faces': faces, 'boxes': boxes, 'materials': mats,
            'motion': {'steps': STEPS, 'lift': LIFT, 'turn': TURN, 'pitch': PITCH}}
    (OUT / filename).write_text(json.dumps(data, separators=(',', ':')), encoding='utf-8', newline='\n')
    quads = sum(1 for f in mine if len(f['pts']) == 4)
    print(filename, len(mine), 'polygons,', quads, 'quads, bounds', [round(min(p[a] for p in pts) * 16, 2) for a in range(3)],
          [round(max(p[a] for p in pts) * 16, 2) for a in range(3)])


# ---- the target's texture: SHUT over OPEN, in a 5 x 7 letter drawn here -------------------------------------------------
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


def target_pixels(size=64):
    """Rows from the top: the upper half SHUT on green, the lower half OPEN on red, a white rule along the outer edges."""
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
        top = y0 + (half - 7 * scale * 1) // 2 - 3      # the letters are 3 texels a dot tall, 2 wide: a tall, narrow legend face
        for ch in word:
            for r, line in enumerate(FONT[ch]):
                for c, dot in enumerate(line):
                    if dot == '#':
                        img[top + r * 3:top + r * 3 + 3, x + c * scale:x + (c + 1) * scale] = LEGEND_WHITE
            x += 5 * scale + gap
    return img


def write_target_png():
    px = target_pixels()
    size = px.shape[0]
    image = bpy.data.images.new('lube oil valve target', size, size, alpha=False)
    image.colorspace_settings.name = 'sRGB'
    rgba = np.ones((size, size, 4), dtype=np.float32)
    rgba[:, :, :3] = px[::-1].astype(np.float32) / 255     # Blender keeps rows from the bottom; an 8-bit image holds sRGB values
    image.pixels.foreach_set(rgba.ravel())
    image.filepath_raw = str(OUT / 'target.png')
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


def to_scene(name, image):
    """One scene: the body's parts as they are, the stem's and the target's hung on an empty each, keyed from step 0 to step 11."""
    scene = bpy.data.scenes.new(name)
    scene.frame_start, scene.frame_end = 0, STEPS
    mats = {}
    pivot = Vector(g2b(.5, 0, .5))
    empties = {}
    bpy.context.preferences.edit.keyframe_new_interpolation_type = 'LINEAR'   # a step is a frame: no easing between the two keys
    for group, label in (('stem', 'stem (rises and turns; frame = step)'), ('target', 'target (slides up; frame = step)')):
        e = bpy.data.objects.new(label, None)
        e.empty_display_size = .1
        e.location = pivot
        scene.collection.objects.link(e)
        e.rotation_mode = 'XYZ'
        for frame in (0, STEPS):
            rise = frame * (LIFT if group == 'stem' else PITCH) / STEPS / 16
            e.location = pivot + Vector((0, 0, rise))
            e.rotation_euler = (0, 0, math.radians(frame * TURN) if group == 'stem' else 0)
            e.keyframe_insert('location', frame=frame)
            e.keyframe_insert('rotation_euler', frame=frame)
        empties[group] = e
    groups = {}
    for f in FACES:
        groups.setdefault((f['group'], f['part'], f['mat']), []).append(f)
    for (group, part, mat), faces in groups.items():
        verts, polys, uvs = [], [], []
        origin = pivot if group in empties else Vector((0, 0, 0))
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
            mats[mat] = blender_material(mat, image if mat == 'target' else None)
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
# Nothing may leave the block at any step (the stem is at its highest wide open).
for step in range(STEPS + 1):
    for f in FACES:
        for p in moved(f['group'], f['pts'], step):
            assert all(-1e-6 <= c <= 1 + 1e-6 for c in p), (step, f['part'], tuple(round(c * 16, 3) for c in p))
for group in ('body', 'stem', 'target'):
    snapshot(group)
image = write_target_png()
scene = to_scene('BWR | lube oil valve', image)
bpy.context.window.scene = scene   # the scene on screen is the one whose animation a frame change evaluates

# overviews from the south-east, above, as the game shows a block (the pipe runs towards the viewer's left)
for name, frame in (('shut', 0), ('half', 6), ('open', STEPS)):
    render(scene, OUT / f'preview_{name}.png', g2b(.5 + 2.2, .5 + 1.9, .5 + 2.6), g2b(.5, .5, .5), frame, ortho=1.45)
# the positions side by side, from the east and a little above: the window face square on
shots = []
for frame in (0, 3, 6, 9, STEPS):
    shots.append(OUT / f'_pos_{frame}.png')
    render(scene, shots[-1], g2b(.5 + 3, .62 + .9, .5 + .9), g2b(.5, .62, .5), frame, size=(520, 620), ortho=1.25)
strip(shots, OUT / 'preview_positions.png')
shots = []
for frame in (0, 3, 6, 9, STEPS):
    shots.append(OUT / f'_win_{frame}.png')
    render(scene, shots[-1], g2b(.5 + 3, .82 + .35, .5 + .35), g2b(.5, .82, .5), frame, size=(520, 520), ortho=.42)
strip(shots, OUT / 'preview_post_indicator.png')

for obj in list(bpy.data.scenes['Scene'].objects):
    bpy.data.objects.remove(obj)
bpy.data.scenes.remove(bpy.data.scenes['Scene'])
scene.frame_set(0)
image.pack()
bpy.ops.wm.save_as_mainfile(filepath=str(OUT / 'lube_oil_valve.blend'))
print('Saved the editable Blender scene and exported its meshes.')
