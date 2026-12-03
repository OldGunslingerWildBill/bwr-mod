"""Geometry kit for the dry storage cask and the cask transporter (the vacuum machines' kit, with its own materials and a few more solids).

Everything is built in game coordinates (X east, Y up, Z south, 1 unit = 1 block = 1 m) as closed solids, collected per material,
then turned into Blender meshes by build_models.py. Machines are authored facing NORTH (front = z 0)."""
import math
from mathutils import Vector

# sRGB colours, as they go into the MTL. Plant paints, no toy colours.
MATERIALS = {
    'cask_concrete': (0.58, 0.59, 0.57), 'cask_concrete_dark': (0.45, 0.46, 0.45), 'cask_steel': (0.33, 0.36, 0.39), 'cask_steel_dark': (0.24, 0.26, 0.28),
    'lid_steel': (0.26, 0.29, 0.32), 'grille': (0.07, 0.075, 0.08), 'slat': (0.40, 0.43, 0.46), 'plate': (0.74, 0.76, 0.74),
    'vct_blue': (0.20, 0.40, 0.56), 'vct_blue_dark': (0.14, 0.29, 0.42), 'vct_steel': (0.46, 0.49, 0.52), 'track': (0.05, 0.055, 0.06),
    'track_pad': (0.11, 0.115, 0.12), 'chrome': (0.72, 0.74, 0.76), 'glass': (0.07, 0.17, 0.21), 'rope': (0.10, 0.10, 0.11), 'lamp': (0.95, 0.88, 0.60),
    'deck': (0.38, 0.40, 0.41), 'white': (0.82, 0.83, 0.82),
    'shell_grey':   (0.60, 0.63, 0.64),   # painted condenser shells
    'shell_blue':   (0.17, 0.35, 0.48),   # plant blue enamel (as the condenser)
    'ejector_steel':(0.36, 0.40, 0.43),
    'pump_green':   (0.22, 0.44, 0.34),
    'motor_blue':   (0.15, 0.30, 0.48),
    'vessel_green': (0.50, 0.60, 0.54),   # pale plant green, charcoal vessels
    'vessel_dark':  (0.24, 0.40, 0.33),
    'frame':        (0.20, 0.22, 0.25),   # skid steel
    'concrete':     (0.47, 0.47, 0.45),
    'shield':       (0.55, 0.55, 0.52),   # shielded cell wall
    'air_pipe':     (0.66, 0.71, 0.72),   # the Air Line's grey
    'steam_pipe':   (0.80, 0.55, 0.20),   # steam amber, lagged
    'water_pipe':   (0.25, 0.52, 0.76),
    'gas_pipe':     (0.17, 0.45, 0.47),
    'drain':        (0.16, 0.17, 0.18),
    'flange':       (0.55, 0.58, 0.60),
    'bolt':         (0.40, 0.42, 0.45),
    'grating':      (0.50, 0.52, 0.52),
    'yellow':       (0.86, 0.70, 0.12),   # safety trim only
    'valve_red':    (0.66, 0.14, 0.10),
    'brass':        (0.70, 0.57, 0.30),
    'black':        (0.04, 0.045, 0.05),
    'lagging':      (0.74, 0.72, 0.64),
    'lamp_on':      (0.20, 0.85, 0.30),
    'lamp_off':     (0.30, 0.08, 0.07),
    'lamp_amber':   (0.90, 0.55, 0.10),
}
FACE_DIRS = {'down': (0, -1, 0), 'up': (0, 1, 0), 'north': (0, 0, -1), 'south': (0, 0, 1), 'west': (-1, 0, 0), 'east': (1, 0, 0)}


class Builder:
    def __init__(self, name):
        self.name = name
        self.mesh = {}      # material -> (verts, faces)
        self.boxes = []     # collision boxes [x,y,z,X,Y,Z]
        self.ports = []     # {'role','cell','face'}
        self.size = (1, 1, 1)
        self.controller = (0, 0, 0)

    def add(self, mat, verts, faces):
        assert mat in MATERIALS, mat
        vs, fs = self.mesh.setdefault(mat, ([], []))
        base = len(vs)
        vs.extend(tuple(v) for v in verts)
        fs.extend(tuple(base + i for i in f) for f in faces)

    def col(self, lo, hi):
        self.boxes.append([*lo, *hi])

    def port(self, role, cell, face):
        self.ports.append({'role': role, 'cell': list(cell), 'face': face})


B = None


def use(builder):
    global B
    B = builder


def V(p):
    return Vector(p)


def basis(axis):
    d = Vector(axis).normalized()
    a = d.cross(Vector((0, 1, 0)) if abs(d.y) < .9 else Vector((1, 0, 0))).normalized()
    return d, a, d.cross(a).normalized()


def box(lo, hi, mat):
    x, y, z = lo
    X, Y, Z = hi
    vs = [(x, y, z), (X, y, z), (X, Y, z), (x, Y, z), (x, y, Z), (X, y, Z), (X, Y, Z), (x, Y, Z)]
    B.add(mat, vs, [(0, 3, 2, 1), (4, 5, 6, 7), (0, 1, 5, 4), (3, 7, 6, 2), (0, 4, 7, 3), (1, 2, 6, 5)])


def cyl(a, b, r, mat, n=20, r2=None, caps=True):
    """Solid cylinder, or a cone frustum when r2 is given, from a to b."""
    a, b = V(a), V(b)
    d, u, v = basis(b - a)
    r2 = r if r2 is None else r2
    vs = []
    for p, rad in ((a, r), (b, r2)):
        vs += [tuple(p + rad * (math.cos(i * math.tau / n) * u + math.sin(i * math.tau / n) * v)) for i in range(n)]
    fs = [(i, (i + 1) % n, (i + 1) % n + n, i + n) for i in range(n)]
    if caps:
        fs += [tuple(range(n - 1, -1, -1)), tuple(range(n, 2 * n))]
    B.add(mat, vs, fs)


def ring(a, b, ro, ri, mat, n=24):
    """Hollow cylinder (flange, sleeve) with annular end faces."""
    a, b = V(a), V(b)
    d, u, v = basis(b - a)
    vs = []
    for p, rad in ((a, ro), (b, ro), (b, ri), (a, ri)):
        vs += [tuple(p + rad * (math.cos(i * math.tau / n) * u + math.sin(i * math.tau / n) * v)) for i in range(n)]
    fs = [(r * n + i, r * n + (i + 1) % n, ((r + 1) % 4) * n + (i + 1) % n, ((r + 1) % 4) * n + i) for r in range(4) for i in range(n)]
    B.add(mat, vs, fs)


def dome(c, d, r, depth, mat, n=20, rings=5, flat=True):
    """Ellipsoidal head: base circle of radius r at c, apex at c + d*depth."""
    c = V(c)
    d, u, v = basis(d)
    vs, fs = [], []
    for k in range(rings):
        th = k / rings * math.pi / 2
        rad, off = r * math.cos(th), depth * math.sin(th)
        vs += [tuple(c + d * off + rad * (math.cos(i * math.tau / n) * u + math.sin(i * math.tau / n) * v)) for i in range(n)]
    vs.append(tuple(c + d * depth))
    for k in range(rings - 1):
        fs += [(k * n + i, k * n + (i + 1) % n, (k + 1) * n + (i + 1) % n, (k + 1) * n + i) for i in range(n)]
    last = (rings - 1) * n
    fs += [(last + i, last + (i + 1) % n, len(vs) - 1) for i in range(n)]
    if flat:
        fs.append(tuple(range(n - 1, -1, -1)))
    B.add(mat, vs, fs)


def sphere(c, r, mat, n=12, rings=6):
    c = V(c)
    vs, fs = [], []
    for k in range(1, rings):
        th = k / rings * math.pi
        vs += [tuple(c + Vector((r * math.sin(th) * math.cos(i * math.tau / n), r * math.cos(th), r * math.sin(th) * math.sin(i * math.tau / n)))) for i in range(n)]
    for k in range(rings - 2):
        fs += [(k * n + i, k * n + (i + 1) % n, (k + 1) * n + (i + 1) % n, (k + 1) * n + i) for i in range(n)]
    top = len(vs); vs.append(tuple(c + Vector((0, r, 0))))
    bot = len(vs); vs.append(tuple(c + Vector((0, -r, 0))))
    fs += [(i, top, (i + 1) % n) for i in range(n)]
    last = (rings - 2) * n
    fs += [(last + (i + 1) % n, bot, last + i) for i in range(n)]
    B.add(mat, vs, fs)


def pipe(points, r, mat, bend=None, n=12, seg=5, caps=True):
    """A swept round pipe along a polyline with filleted corners."""
    pts = [V(p) for p in points]
    path = [pts[0]]
    for i in range(1, len(pts) - 1):
        p0, p1, p2 = pts[i - 1], pts[i], pts[i + 1]
        d1, d2 = (p1 - p0), (p2 - p1)
        l1, l2 = d1.length, d2.length
        d1.normalize(); d2.normalize()
        R = bend if bend is not None else 1.6 * r
        ang = math.acos(max(-1, min(1, d1.dot(d2))))
        if ang < 1e-3:
            path.append(p1); continue
        t = min(R * math.tan(ang / 2), .48 * l1, .48 * l2)
        a, b = p1 - d1 * t, p1 + d2 * t
        for k in range(seg + 1):
            s = k / seg
            path.append((1 - s) ** 2 * a + 2 * s * (1 - s) * p1 + s * s * b)
    path.append(pts[-1])
    vs, u = [], None
    for j, p in enumerate(path):
        d = (path[min(len(path) - 1, j + 1)] - path[max(0, j - 1)]).normalized()
        if u is None:
            u = basis(d)[1]
        else:
            u = (u - d * u.dot(d)).normalized()
        v = d.cross(u).normalized()
        vs += [tuple(p + r * (math.cos(i * math.tau / n) * u + math.sin(i * math.tau / n) * v)) for i in range(n)]
    fs = [(j * n + i, j * n + (i + 1) % n, (j + 1) * n + (i + 1) % n, (j + 1) * n + i) for j in range(len(path) - 1) for i in range(n)]
    if caps:
        fs += [tuple(range(n - 1, -1, -1)), tuple(range((len(path) - 1) * n, len(path) * n))]
    B.add(mat, vs, fs)


def bolts(c, d, rad, count, mat='bolt', size=.03, length=.05):
    c = V(c)
    d, u, v = basis(d)
    for i in range(count):
        q = c + rad * (math.cos(i * math.tau / count) * u + math.sin(i * math.tau / count) * v)
        cyl(q, q + d * length, size, mat, n=6)


def flange(c, d, ro, ri, t=.08, nb=8, mat='flange', outward=True):
    """A bolted flange whose sealing face is at c, thickness t going back against d (d points out of the machine)."""
    c, d = V(c), Vector(d).normalized()
    ring(c - d * t, c, ro, ri, mat)
    bolts(c - d * t, -d, (ro + ri) / 2 + .015, nb, size=.022, length=.035)


def air_port(role, cell, face, c, extra=None):
    """The Air Line flange: sealing face on the cell face centre c, pipe bore .25 (the Air Line's own radius)."""
    d = Vector(FACE_DIRS[face])
    flange(c, d, .37, .25, .1, 8)
    cyl(V(c) - d * .5, V(c) - d * .1, .25, 'air_pipe', n=20)
    B.port(role, cell, face)


def steam_port(role, cell, face, c):
    """The steam flange (r .40, bore .205, 12 studs), as the MSIV and condenser bypass use."""
    d = Vector(FACE_DIRS[face])
    c = V(c)
    ring(c - d * .12, c - d * .025, .40, .205, 'flange', 24)
    ring(c - d * .025, c, .27, .205, 'black', 24)
    bolts(c - d * .12, -d * 0 + d, .324, 12, size=.026, length=.11)
    cyl(c - d * .55, c - d * .12, .205, 'steam_pipe', n=20)
    B.port(role, cell, face)


def handwheel(c, up, r, mat='valve_red'):
    c = V(c)
    cyl(c, c + Vector(up) * .035, r, mat, n=16)
    cyl(c - Vector(up) * .02, c + Vector(up) * .06, r * .12, mat, n=8)


def valve(c, d, r, up=(0, 1, 0), mat='valve_red', body='flange', stem=.5):
    """An inline valve: body on the pipe axis d, bonnet and stem up, handwheel."""
    c = V(c)
    d = Vector(d).normalized()
    up = Vector(up).normalized()
    cyl(c - d * r * 1.1, c + d * r * 1.1, r * 1.35, 'ejector_steel', n=16)
    for s in (-1, 1):
        cyl(c + d * s * r * 1.05, c + d * s * r * 1.25, r * 1.55, body, n=16)
    cyl(c, c + up * r * 1.9, r * .7, 'ejector_steel', n=12)
    cyl(c + up * r * 1.8, c + up * (r * 1.9 + stem * r), r * .13, 'bolt', n=6)
    handwheel(c + up * (r * 1.9 + stem * r), up, r * 1.0, mat)


def gauge(c, d, r=.1):
    c, d = V(c), Vector(d).normalized()
    cyl(c - d * .08, c, .02, 'bolt', n=6)
    cyl(c, c + d * .05, r, 'black', n=16)
    cyl(c + d * .05, c + d * .06, r * .85, 'lagging', n=16)


def rail(p0, p1, h=1.05, mat='yellow', posts=True, toe=True):
    p0, p1 = V(p0), V(p1)
    L = (p1 - p0).length
    up = Vector((0, 1, 0))
    n = max(1, int(L / 1.1))
    if posts:
        for i in range(n + 1):
            q = p0 + (p1 - p0) * (i / n)
            cyl(q, q + up * h, .025, mat, n=6)
    for f in (1.0, .5):
        cyl(p0 + up * h * f, p1 + up * h * f, .022, mat, n=6)
    if toe:
        d = (p1 - p0).normalized()
        side = d.cross(up).normalized() * .004
        box_between(p0 + side, p1 + side, .1, mat)


def box_between(p0, p1, hgt, mat):
    """A thin upright plate along p0..p1 starting at p0's height, hgt tall, 6 mm thick."""
    p0, p1 = V(p0), V(p1)
    d = (p1 - p0).normalized()
    side = d.cross(Vector((0, 1, 0))).normalized() * .006
    a, b = p0 - side, p0 + side
    c, e = p1 + side, p1 - side
    h = Vector((0, hgt, 0))
    vs = [a, b, c, e, a + h, b + h, c + h, e + h]
    B.add(mat, [tuple(x) for x in vs], [(0, 3, 2, 1), (4, 5, 6, 7), (0, 1, 5, 4), (1, 2, 6, 5), (2, 3, 7, 6), (3, 0, 4, 7)])


def grating(lo, hi, mat='grating'):
    x, y, z = lo
    X, Y, Z = hi
    box((x, y, z), (X, y + .045, Z), 'frame')
    box((x + .04, y + .02, z + .04), (X - .04, y + .06, Z - .04), mat)


def ladder_y(x, z, y0, y1, width=.46, cage=False):
    """A vertical ladder in the x-y plane at depth z: two rails, rungs every 0.3 m, optional hoop cage (safety yellow)."""
    for s in (-1, 1):
        cyl((x + s * width / 2, y0, z), (x + s * width / 2, y1, z), .02, 'bolt', n=6)
    y = y0 + .25
    while y < y1 - .05:
        cyl((x - width / 2, y, z), (x + width / 2, y, z), .016, 'bolt', n=6)
        y += .3
    if cage:
        y = y0 + 2.1
        while y < y1 - 1.1:
            pts = [(x + .36 * math.sin(a), y, z - .36 * math.cos(a) - .0) for a in [(-90 + 180 * k / 8) * math.pi / 180 for k in range(9)]]
            pipe(pts, .012, 'yellow', bend=.05, n=5, seg=1)
            y += .9
        for s in (-1, 1):
            cyl((x + s * .36, y0 + 2.1, z), (x + s * .36, y - .9, z), .012, 'yellow', n=5)


def saddle(x0, x1, z, y0, ytop, thick=.14, mat='frame', foot=.1):
    box((x0, y0, z - thick / 2), (x1, ytop, z + thick / 2), mat)
    box((x0 - foot, y0, z - thick), (x1 + foot, y0 + .05, z + thick), mat)


def prism(profile, z0, z1, mat):
    """An extrusion along z of a convex polygon given in the x-y plane (counter-clockwise)."""
    n = len(profile)
    vs = [(x, y, z0) for x, y in profile] + [(x, y, z1) for x, y in profile]
    fs = [tuple(range(n - 1, -1, -1)), tuple(range(n, 2 * n))] + [(i, (i + 1) % n, (i + 1) % n + n, i + n) for i in range(n)]
    B.add(mat, vs, fs)


def beam3(p0, p1, w, d, mat, up=(0, 1, 0)):
    """A square-ended member from p0 to p1, w wide and d deep (a diagonal brace, a rope as a thin one)."""
    p0, p1 = V(p0), V(p1)
    a = (p1 - p0).normalized()
    s = a.cross(Vector(up))
    if s.length < 1e-6:
        s = a.cross(Vector((1, 0, 0)))
    s.normalize()
    t = a.cross(s).normalized()
    vs = []
    for p in (p0, p1):
        for sx, sy in ((-1, -1), (1, -1), (1, 1), (-1, 1)):
            vs.append(tuple(p + s * (sx * w / 2) + t * (sy * d / 2)))
    B.add(mat, vs, [(0, 3, 2, 1), (4, 5, 6, 7), (0, 1, 5, 4), (1, 2, 6, 5), (2, 3, 7, 6), (3, 0, 4, 7)])
