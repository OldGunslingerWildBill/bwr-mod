"""Geometry kit for the a65 models (feedwater heaters, MSR, radwaste): the vacuum machines' kit (art/models/vacuum/kit.py) plus plant
materials, the three pipe flanges of the mod with the pipe type recorded, vessel parts, instruments, signs and cell collision helpers.

Game coordinates: X east, Y up, Z south, 1 unit = 1 block = 1 m. Machines are authored facing NORTH (front at z = 0)."""
import math
import sys
from pathlib import Path

from mathutils import Vector

sys.path.insert(0, str(Path(__file__).resolve().parent / 'vacuum'))
import kit                      # noqa: E402
from kit import *               # noqa: E402,F401,F403
from kit import V, basis, FACE_DIRS, Builder, use, box, cyl, ring, dome, sphere, pipe, bolts, flange, gauge, valve, rail, grating, ladder_y, handwheel  # noqa: E402,F401

kit.MATERIALS.update({
    'cladding':        (0.73, 0.75, 0.76),   # aluminium insulation jacketing on hot vessels and lines
    'cladding_band':   (0.58, 0.61, 0.63),   # jacket straps and lap seams
    'heater_green':    (0.30, 0.47, 0.40),   # painted channel of the LP heater (plant machinery green)
    'heater_blue':     (0.16, 0.31, 0.45),   # painted channel of the HP heater
    'steel':           (0.42, 0.45, 0.47),   # bare or primed carbon steel: nozzles, forgings
    'steel_dark':      (0.27, 0.29, 0.31),
    'stainless':       (0.68, 0.70, 0.70),   # stainless tanks and vessels
    'stainless_dark':  (0.52, 0.54, 0.55),
    'tank_green':      (0.46, 0.57, 0.51),   # pale plant green tank paint
    'tank_blue':       (0.40, 0.53, 0.62),   # pale plant blue-grey tank paint
    'resin_amber':     (0.60, 0.44, 0.20),   # sight glass with resin behind it
    'poly_black':      (0.15, 0.16, 0.175),  # carbon-black polyethylene (HIC)
    'poly_grey':       (0.23, 0.25, 0.27),
    'drum_yellow':     (0.78, 0.62, 0.13),   # waste drum enamel
    'drum_ring':       (0.50, 0.53, 0.55),   # zinc plated closing ring
    'sign_yellow':     (0.93, 0.79, 0.12),   # radiation sign background
    'sign_magenta':    (0.60, 0.09, 0.42),   # the trefoil
    'nameplate':       (0.80, 0.80, 0.76),   # blank stainless data plate
    'chrome':          (0.82, 0.84, 0.85),   # cylinder rods
    'glass':           (0.30, 0.44, 0.50),
    'screen':          (0.10, 0.20, 0.22),
    'hose':            (0.09, 0.09, 0.10),
    'hose_green':      (0.20, 0.36, 0.26),
    'curb':            (0.52, 0.52, 0.49),
    'epoxy':           (0.56, 0.60, 0.58),   # epoxy-coated floor inside a curb
    'filter_white':    (0.80, 0.81, 0.78),   # HEPA housing
    'panel_grey':      (0.62, 0.65, 0.63),   # control cabinets (light plant grey-green)
})
MATERIALS = kit.MATERIALS
X, Y, Z = Vector((1, 0, 0)), Vector((0, 1, 0)), Vector((0, 0, 1))


# ------------------------------------------------------------------ ports
def _port(role, cell, face, kind):
    kit.B.ports.append({'role': role, 'cell': list(cell), 'face': face, 'pipe': kind})


def water_port(role, cell, face, c):
    """The High-Pressure Water Pipe's machine flange (r .31, bore .205, eight studs, dark gasket), sealing face on the cell face centre c."""
    d = Vector(FACE_DIRS[face])
    c = V(c)
    ring(c - d * .12, c - d * .025, .31, .205, 'flange', 24)
    ring(c - d * .025, c, .29, .205, 'black', 24)
    bolts(c - d * .12, d, .255, 8, size=.026, length=.11)
    cyl(c - d * .125, c - d * .1, .2, 'black', n=24)
    _port(role, cell, face, 'water')


def steam_port(role, cell, face, c):
    """The steam line's machine flange (r .40, bore .205, twelve studs), as the MSIV, the condenser bypass and the air ejector use."""
    d = Vector(FACE_DIRS[face])
    c = V(c)
    ring(c - d * .12, c - d * .025, .40, .205, 'flange', 24)
    ring(c - d * .025, c, .27, .205, 'black', 24)
    bolts(c - d * .12, d, .324, 12, size=.026, length=.11)
    cyl(c - d * .13, c - d * .1, .2, 'black', n=24)
    _port(role, cell, face, 'steam')


def item_port(role, cell, face):
    """An item hatch: no flange of the pipe kit, the model draws its own door or chute at the cell face."""
    _port(role, cell, face, 'item')


# ------------------------------------------------------------------ collision
def col(lo, hi):
    lo = [max(0, v) for v in lo]
    hi = [min(kit.B.size[a], hi[a]) for a in range(3)]
    if all(hi[a] - lo[a] > 1e-6 for a in range(3)):
        kit.B.col(tuple(lo), tuple(hi))


def col_cyl_z(cx, cy, r, z0, z1):
    """Collision for a cylinder along z: one box per cell row, as wide as the cylinder is in that row, so the empty corner cells stay free."""
    y = math.floor(cy - r + 1e-6)
    while y < cy + r - 1e-6:
        lo, hi = max(y, cy - r), min(y + 1, cy + r)
        near = 0 if lo <= cy <= hi else min(abs(lo - cy), abs(hi - cy))
        w = math.sqrt(max(0, r * r - near * near))
        col((cx - w, lo, z0), (cx + w, hi, z1))
        y += 1


def col_cyl_x(cy, cz, r, x0, x1):
    y = math.floor(cy - r + 1e-6)
    while y < cy + r - 1e-6:
        lo, hi = max(y, cy - r), min(y + 1, cy + r)
        near = 0 if lo <= cy <= hi else min(abs(lo - cy), abs(hi - cy))
        w = math.sqrt(max(0, r * r - near * near))
        col((x0, lo, cz - w), (x1, hi, cz + w))
        y += 1


def col_cyl_y(cx, cz, r, y0, y1):
    """Collision for a vertical cylinder: per cell column, the part of the circle's bounding box that is in a cell the circle reaches."""
    for i in range(math.floor(cx - r + 1e-6), math.ceil(cx + r - 1e-6)):
        for k in range(math.floor(cz - r + 1e-6), math.ceil(cz + r - 1e-6)):
            px, pz = min(max(cx, i), i + 1), min(max(cz, k), k + 1)
            dx, dz = px - cx, pz - cz
            if dx * dx + dz * dz >= r * r - 1e-6:
                continue
            # extent of the circle inside this cell
            wz = math.sqrt(max(0, r * r - dx * dx)); wx = math.sqrt(max(0, r * r - dz * dz))
            col((max(i, cx - wx), y0, max(k, cz - wz)), (min(i + 1, cx + wx), y1, min(k + 1, cz + wz)))


# ------------------------------------------------------------------ shapes
def arc(a, b, ro, ri, a0, a1, mat, u=None, n=12):
    """A sector of a hollow cylinder from a to b, angles a0..a1 (radians) measured from u towards (b-a) x u."""
    a, b = V(a), V(b)
    d = (b - a).normalized()
    if u is None:
        u = basis(d)[1]
    u = (Vector(u) - d * Vector(u).dot(d)).normalized()
    v = d.cross(u).normalized()
    vs = []
    for p in (a, b):
        for rad in (ri, ro):
            vs += [tuple(p + rad * (math.cos(a0 + (a1 - a0) * i / n) * u + math.sin(a0 + (a1 - a0) * i / n) * v)) for i in range(n + 1)]
    m = n + 1
    A_i, A_o, B_i, B_o = 0, m, 2 * m, 3 * m
    fs = []
    for i in range(n):
        fs += [(A_o + i, A_o + i + 1, B_o + i + 1, B_o + i), (A_i + i + 1, A_i + i, B_i + i, B_i + i + 1),
               (A_i + i, A_i + i + 1, A_o + i + 1, A_o + i), (B_i + i + 1, B_i + i, B_o + i, B_o + i + 1)]
    fs += [(A_i, A_o, B_o, B_i), (A_o + n, A_i + n, B_i + n, B_o + n)]
    kit.B.add(mat, vs, fs)


def plate(c, normal, up, w, h, t, mat):
    """A rectangular plate centred on c, facing normal, w wide (across), h high (along up), t thick (back from c)."""
    c = V(c)
    nrm = Vector(normal).normalized()
    upv = (Vector(up) - nrm * Vector(up).dot(nrm)).normalized()
    side = upv.cross(nrm).normalized()
    vs = []
    for dn in (-t, 0):
        for su, sv in ((-1, -1), (1, -1), (1, 1), (-1, 1)):
            vs.append(tuple(c + nrm * dn + side * (su * w / 2) + upv * (sv * h / 2)))
    kit.B.add(mat, vs, [(0, 3, 2, 1), (4, 5, 6, 7), (0, 1, 5, 4), (1, 2, 6, 5), (2, 3, 7, 6), (3, 0, 4, 7)])


def obox(c, ax, ay, az, hx, hy, hz, mat):
    """An oriented box: centre c, unit axes ax, ay, az with half sizes."""
    c = V(c)
    ax, ay, az = Vector(ax).normalized(), Vector(ay).normalized(), Vector(az).normalized()
    vs = [tuple(c + ax * (sx * hx) + ay * (sy * hy) + az * (sz * hz)) for sz in (-1, 1) for sy in (-1, 1) for sx in (-1, 1)]
    kit.B.add(mat, vs, [(0, 2, 3, 1), (4, 5, 7, 6), (0, 1, 5, 4), (2, 6, 7, 3), (0, 4, 6, 2), (1, 3, 7, 5)])


def trefoil(c, normal, up, size=.4, plate_t=.012, border=True):
    """A plain radiation warning sign: yellow square plate, magenta trefoil (centre disc R, three 60 degree blades from 1.5 R to 5 R)."""
    c = V(c)
    nrm = Vector(normal).normalized()
    upv = (Vector(up) - nrm * Vector(up).dot(nrm)).normalized()
    plate(c, nrm, upv, size, size, plate_t, 'sign_yellow')
    R = size * .42 / 5
    f = c + nrm * .004
    cyl(c, f, R, 'sign_magenta', n=14)
    for k in range(3):
        a = math.pi / 2 + k * math.tau / 3      # one blade straight up... the trefoil has a blade pointing down: turn by 60 degrees
        a += math.pi / 3
        arc(c, f, 5 * R, 1.5 * R, a - math.pi / 6, a + math.pi / 6, 'sign_magenta', u=upv.cross(nrm), n=6)
    if border:
        for s in (-1, 1):
            plate(c + upv * (s * size * .47) + nrm * .003, nrm, upv, size, size * .035, .003, 'sign_magenta')
            plate(c + upv.cross(nrm) * (s * size * .47) + nrm * .003, nrm, upv, size * .035, size, .003, 'sign_magenta')


def nameplate(c, normal, up, w=.42, h=.26, standoff=.06):
    """A blank data plate on a bracket (no maker's name, no text)."""
    c = V(c)
    nrm = Vector(normal).normalized()
    upv = Vector(up).normalized()
    side = upv.cross(nrm).normalized()
    plate(c, nrm, upv, w, h, .008, 'nameplate')
    plate(c - nrm * .008, nrm, upv, w + .03, h + .03, .006, 'steel_dark')
    for s in (-1, 1):
        cyl(c - nrm * .014 + side * (s * w * .3), c - nrm * (standoff + .014) + side * (s * w * .3), .012, 'steel_dark', n=6)
    for su in (-1, 1):
        for sv in (-1, 1):
            q = c + side * (su * (w / 2 - .025)) + upv * (sv * (h / 2 - .025))
            cyl(q, q + nrm * .004, .008, 'bolt', n=6)


def nozzle(base, d, length, r, mat='steel', pad=True, taper=0.0):
    """A set-in nozzle neck from base along d, with a reinforcing pad collar at the wall and (taper) a forged conical root."""
    base, d = V(base), Vector(d).normalized()
    if taper:
        cyl(base, base + d * taper, r * 1.35, mat, n=20, r2=r)
        cyl(base + d * taper, base + d * length, r, mat, n=20)
    else:
        cyl(base, base + d * length, r, mat, n=20)
    if pad:
        cyl(base - d * .02, base + d * .035, r * 1.55, mat, n=20)


def blind(c, d, r, nb=8, t=.05, mat='flange'):
    """A flange pair with a blind cover: face at c, going back against d."""
    c, d = V(c), Vector(d).normalized()
    cyl(c - d * t * 2, c, r, mat, n=18)
    bolts(c, d, r * .82, nb, size=r * .07, length=.02)
    bolts(c - d * t * 2, -d, r * .82, nb, size=r * .07, length=.02)


def manway(c, d, r=.26, neck=.14, mat='steel', davit=None, nb=16):
    """A manway: neck from c along d, flange, bolted cover with a handle; davit (a unit vector, usually up) adds the hinge arm."""
    c, d = V(c), Vector(d).normalized()
    cyl(c - d * .03, c + d * neck, r, mat, n=20)
    cyl(c + d * neck, c + d * (neck + .05), r * 1.32, 'flange', n=20)
    cyl(c + d * (neck + .05), c + d * (neck + .1), r * 1.32, 'steel_dark', n=20)
    bolts(c + d * (neck + .1), d, r * 1.17, nb, size=.018, length=.03)
    bolts(c + d * neck, -d, r * 1.17, nb, size=.018, length=.03)
    a = basis(d)[1]
    h0, h1 = c + d * (neck + .1) - a * .09, c + d * (neck + .1) + a * .09
    pipe([h0, h0 + d * .07, h1 + d * .07, h1], .012, 'bolt', bend=.02, n=6, seg=2)
    if davit is not None:
        dv = Vector(davit).normalized()
        side = d.cross(dv).normalized()
        p0 = c + d * (neck - .02) + side * (r * 1.32 + .05)
        cyl(p0 - dv * r * .9, p0 + dv * (r * 1.5), .03, 'steel_dark', n=8)
        pipe([p0 + dv * (r * 1.5), p0 + dv * (r * 1.5) + d * (.16), p0 + dv * (r * 1.5) + d * .16 - side * (r * 1.32 + .05)], .022, 'steel_dark', bend=.05, n=6, seg=2)
        q = c + d * (neck + .1)
        cyl(q + d * .0, q + d * .0 + dv * 0 + d * .06, .02, 'steel_dark', n=6)
        cyl(q + d * .06, q + d * .06 + dv * (r * 1.5), .012, 'steel_dark', n=6) if False else None


def relief_valve(base, up=(0, 1, 0), out=(1, 0, 0), s=1.0, cap='valve_red'):
    """A spring safety valve on a nozzle at base: inlet neck and flange, angle body, side outlet flange, bonnet with the spring, cap, lifting lever."""
    base, up, out = V(base), Vector(up).normalized(), Vector(out).normalized()
    cyl(base - up * .03, base + up * .10 * s, .07 * s, 'steel', n=12)
    cyl(base + up * .10 * s, base + up * .13 * s, .12 * s, 'flange', n=12)
    cyl(base + up * .13 * s, base + up * .16 * s, .12 * s, 'steel_dark', n=12)
    cyl(base + up * .16 * s, base + up * .32 * s, .095 * s, 'steel', n=12)
    body = base + up * .24 * s
    cyl(body, body + out * .2 * s, .075 * s, 'steel', n=12)
    cyl(body + out * .2 * s, body + out * .23 * s, .12 * s, 'flange', n=12)
    cyl(base + up * .32 * s, base + up * .345 * s, .11 * s, 'flange', n=12)
    cyl(base + up * .345 * s, base + up * .50 * s, .065 * s, cap, n=12)
    cyl(base + up * .50 * s, base + up * .53 * s, .045 * s, 'steel_dark', n=8)
    lv = base + up * .515 * s
    cyl(lv - out * .02 * s, lv - out * .16 * s + up * .03 * s, .009 * s + .003, 'steel_dark', n=5)
    return body + out * .23 * s


def level_column(top, bottom, off, wall_dir, length=None, glass=True, transmitter=True):
    """A level standpipe beside a vessel: two valved connections from the wall points top and bottom (same horizontal position), the column standing off
    by `off` along wall_dir (pointing away from the vessel), a magnetic level gauge and a transmitter head."""
    top, bottom, w = V(top), V(bottom), Vector(wall_dir).normalized()
    up = (top - bottom).normalized()
    ct, cb = top + w * off, bottom + w * off
    for p, q in ((top, ct), (bottom, cb)):
        cyl(p - w * .03, q, .028, 'steel', n=8)
        m = (p + q) / 2
        cyl(m - w * .045, m + w * .045, .045, 'steel_dark', n=8)
        cyl(m, m + up.cross(w).normalized() * .09, .014, 'bolt', n=5)
        handwheel(m + up.cross(w).normalized() * .09, up.cross(w), .05)
    cyl(cb - up * .12, ct + up * .12, .05, 'stainless', n=10)
    cyl(ct + up * .12, ct + up * .15, .075, 'flange', n=10)
    cyl(cb - up * .15, cb - up * .12, .075, 'flange', n=10)
    cyl(cb - up * .22, cb - up * .15, .02, 'steel_dark', n=6)     # column drain
    if glass:
        side = up.cross(w).normalized()
        g0, g1 = cb + side * .085, ct + side * .085
        obox((g0 + g1) / 2, side, up, w, .028, (g1 - g0).length / 2, .04, 'black')
        obox((g0 + g1) / 2 + side * .029, side, up, w, .002, (g1 - g0).length / 2 - .03, .022, 'lagging')
        obox(g0 + (g1 - g0) * .42 + side * .031, side, up, w, .002, .02, .024, 'valve_red')
    if transmitter:
        t = ct + up * .15
        cyl(t, t + up * .09, .03, 'steel_dark', n=8)
        cyl(t + up * .09, t + up * .2, .065, 'motor_blue', n=12)
        cyl(t + up * .13 + w * .0, t + up * .13 + w * .1, .03, 'steel_dark', n=6)


def transmitter(c, d, up=(0, 1, 0), mat='motor_blue'):
    """A small process transmitter on an impulse stub at c pointing along d (the two-chamber head, conduit side)."""
    c, d, up = V(c), Vector(d).normalized(), Vector(up).normalized()
    cyl(c - d * .03, c + d * .09, .014, 'bolt', n=5)
    cyl(c + d * .09, c + d * .13, .04, 'steel_dark', n=8)
    side = d.cross(up).normalized()
    cyl(c + d * .16 - side * .07, c + d * .16 + side * .07, .05, mat, n=12)
    cyl(c + d * .16 + up * .0, c + d * .16 - up * .1, .014, 'black', n=5)


def lagged_band(a, b, r, mat='cladding_band', w=.035, n=32):
    """A jacket strap round a horizontal or vertical vessel at the point a, axis towards b."""
    a, b = V(a), V(b)
    d = (b - a).normalized()
    cyl(a - d * w / 2, a + d * w / 2, r, mat, n=n, caps=False)
    ring(a - d * w / 2, a + d * w / 2, r, r - .012, mat, n) if False else None


def support_saddle(cx, cy, z, r, y0, half=.8, thick=.05, ribs=3, mat='frame', wrap=(200, 340), wrap_w=.34):
    """A steel saddle under a horizontal vessel (axis along z at cx, cy; radius r) from the base at y0: web, ribs, base plate, wrapper plate."""
    top = cy - math.sqrt(max(0, r * r - half * half)) + .04
    # web follows the shell: stepped boxes
    steps = 8
    for i in range(steps):
        x0 = cx - half + i * (2 * half / steps)
        x1 = x0 + 2 * half / steps
        xm = min(abs(x0 - cx), abs(x1 - cx))
        yt = cy - math.sqrt(max(0, r * r - xm * xm)) + .02
        box((x0, y0, z - thick / 2), (x1, yt, z + thick / 2), mat)
    box((cx - half - .08, y0, z - wrap_w / 2 - .04), (cx + half + .08, y0 + .04, z + wrap_w / 2 + .04), mat)
    for i in range(ribs):
        x = cx - half + .03 + i * (2 * half - .06) / (ribs - 1)
        yt = cy - math.sqrt(max(0, r * r - (x - cx) ** 2)) + .02
        box((x - .02, y0, z - wrap_w / 2), (x + .02, yt, z + wrap_w / 2), mat)
    arc((cx, cy, z - wrap_w / 2), (cx, cy, z + wrap_w / 2), r + .025, r - .01, math.radians(wrap[0]), math.radians(wrap[1]), mat, u=(1, 0, 0), n=14)
    for sx in (-1, 1):
        for sz in (-1, 1):
            q = (cx + sx * (half + .02), y0 + .04, z + sz * (wrap_w / 2 - .02))
            cyl(q, (q[0], q[1] + .05, q[2]), .022, 'bolt', n=6)


def pier(x0, x1, z0, z1, h, mat='concrete'):
    box((x0, 0, z0), (x1, h, z1), mat)
    box((x0 - .0, h - .0, z0), (x1, h + .0, z1), mat) if False else None
    col((x0, 0, z0), (x1, h, z1))


def hshell(cx, cy, z0, z1, r, mat, n=40, front=None, back=None, head_mat=None):
    """A horizontal shell along z with optional ellipsoidal heads (depth given)."""
    cyl((cx, cy, z0), (cx, cy, z1), r, mat, n=n, caps=False)
    if front:
        dome((cx, cy, z0), (0, 0, -1), r, front, head_mat or mat, n=n, rings=6)
    if back:
        dome((cx, cy, z1), (0, 0, 1), r, back, head_mat or mat, n=n, rings=6)


def vshell(cx, cz, y0, y1, r, mat, n=40, top=None, bottom=None, head_mat=None):
    cyl((cx, y0, cz), (cx, y1, cz), r, mat, n=n, caps=False)
    if top:
        dome((cx, y1, cz), (0, 1, 0), r, top, head_mat or mat, n=n, rings=6)
    if bottom:
        dome((cx, y0, cz), (0, -1, 0), r, bottom, head_mat or mat, n=n, rings=6)


def lifting_lug(c, up, along, s=.12, mat='steel_dark'):
    c, up, along = V(c), Vector(up).normalized(), Vector(along).normalized()
    side = up.cross(along).normalized()
    obox(c + up * s * .6, along, up, side, s * .7, s * .6, .018, mat)
    cyl(c + up * s * .75 - side * .022, c + up * s * .75 + side * .022, s * .22, 'black', n=8)


def hose(points, r=.04, mat='hose', n=8):
    pipe(points, r, mat, bend=r * 5, n=n, seg=4)
    for p, q in ((points[0], points[1]), (points[-1], points[-2])):
        p, q = V(p), V(q)
        d = (q - p).normalized()
        cyl(p, p + d * .07, r * 1.35, 'chrome', n=8)


def cabinet(lo, hi, face, mat='panel_grey', lamps=('lamp_on', 'lamp_amber', 'lamp_off'), gauges=0, screen=False):
    """A local control cabinet: box, door frame, lamps, optional gauges or a small screen, on the given horizontal face."""
    box(lo, hi, mat)
    d = Vector(FACE_DIRS[face])
    cx, cy, cz = [(lo[a] + hi[a]) / 2 for a in range(3)]
    w = (hi[0] - lo[0]) if d.x == 0 else (hi[2] - lo[2])
    h = hi[1] - lo[1]
    fc = V((cx, cy, cz)) + Vector((d.x * (hi[0] - lo[0]) / 2, 0, d.z * (hi[2] - lo[2]) / 2))
    side = Y.cross(d).normalized()
    plate(fc + d * .012, d, Y, w * .86, h * .88, .012, 'steel_dark')
    plate(fc + d * .016, d, Y, w * .8, h * .82, .004, mat)
    for i, m in enumerate(lamps):
        q = fc + d * .016 + side * ((i - (len(lamps) - 1) / 2) * w * .2) + Y * (h * .3)
        cyl(q, q + d * .025, min(.03, w * .06), m, n=10)
    for i in range(gauges):
        q = fc + d * .016 + side * ((i - (gauges - 1) / 2) * w * .3) + Y * (h * .05)
        cyl(q, q + d * .03, min(.07, w * .12), 'black', n=14)
        cyl(q + d * .03, q + d * .034, min(.058, w * .1), 'lagging', n=14)
    if screen:
        plate(fc + d * .022 + Y * (h * .02), d, Y, w * .55, h * .28, .006, 'black')
        plate(fc + d * .025 + Y * (h * .02), d, Y, w * .5, h * .24, .003, 'screen')
    q = fc + d * .016 - side * (w * .33) - Y * (h * .1)
    cyl(q, q + d * .04, .012, 'bolt', n=6)
    for j in range(3):
        q = fc + d * .016 + side * ((j - 1) * w * .2) - Y * (h * .25)
        cyl(q, q + d * .02, min(.022, w * .05), ('black', 'valve_red', 'black')[j], n=8)


def curb_pad(w, l, pad=.2, curb=.42, t=.14, sump=None, floor='epoxy', gaps=()):
    """A concrete pad with a containment curb round it and a coated floor; sump = (x, z) puts a small grated sump pit in the floor.
    gaps = (side, position) pairs: the curb is cut there (0.72 m) and closed by a steel penetration plate that a pipe at floor level passes."""
    box((0, 0, 0), (w, pad, l), 'concrete')
    box((t, pad, t), (w - t, pad + .008, l - t), floor)
    col((0, 0, 0), (w, pad, l))

    def run(side, a0, a1):
        if a1 - a0 < 1e-6:
            return
        lo, hi = {'north': ((a0, pad, 0), (a1, curb, t)), 'south': ((a0, pad, l - t), (a1, curb, l)),
                  'west': ((0, pad, a0), (t, curb, a1)), 'east': ((w - t, pad, a0), (w, curb, a1))}[side]
        box(lo, hi, 'curb')
        box((lo[0], curb, lo[2]), (hi[0], curb + .004, hi[2]), 'yellow')
        col((lo[0], 0, lo[2]), hi)

    for side, length in (('north', w), ('south', w), ('west', l), ('east', l)):
        cuts = sorted(p for sd, p in gaps if sd == side)
        a = 0 if side in ('north', 'south') else t
        end = length if side in ('north', 'south') else length - t
        for p in cuts:
            run(side, a, p - .36)
            a = p + .36
            # the penetration plate, on the inner edge of the curb line
            lo, hi = {'north': ((p - .4, pad, t - .03), (p + .4, .9, t)), 'south': ((p - .4, pad, l - t), (p + .4, .9, l - t + .03)),
                      'west': ((t - .03, pad, p - .4), (t, .9, p + .4)), 'east': ((w - t, pad, p - .4), (w - t + .03, .9, p + .4))}[side]
            box(lo, hi, 'steel_dark')
            col((lo[0], 0, lo[2]), hi)
        run(side, a, end)
    if sump:
        x, z = sump
        box((x - .22, pad + .008, z - .22), (x + .22, pad + .02, z + .22), 'frame')
        box((x - .19, pad + .012, z - .19), (x + .19, pad + .026, z + .19), 'grating')

def sweep(points, r, mat, n=6, caps=True):
    """A round section swept along a polyline as given (no fillets): for smooth curves that are already sampled."""
    path = [V(p) for p in points]
    vs, u = [], None
    for j, p in enumerate(path):
        d = (path[min(len(path) - 1, j + 1)] - path[max(0, j - 1)]).normalized()
        u = basis(d)[1] if u is None else (u - d * u.dot(d)).normalized()
        v = d.cross(u).normalized()
        vs += [tuple(p + r * (math.cos(i * math.tau / n) * u + math.sin(i * math.tau / n) * v)) for i in range(n)]
    fs = [(j * n + i, j * n + (i + 1) % n, (j + 1) * n + (i + 1) % n, (j + 1) * n + i) for j in range(len(path) - 1) for i in range(n)]
    if caps:
        fs += [tuple(range(n - 1, -1, -1)), tuple(range((len(path) - 1) * n, len(path) * n))]
    kit.B.add(mat, vs, fs)
