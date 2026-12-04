"""Radwaste: collector tank, filter / demineralizer skid, sample tank, spent resin tank, HIC dewatering station, drum compactor, the 208 litre
waste drum and the high-integrity container. Authored facing north (front at z = 0). Sizes and sources: docs/A65-MODELS-SPEC.md."""
import math
from a65kit import *


# ------------------------------------------------------------------ shared parts
def circ(cx, cz, r, deg):
    a = math.radians(deg)
    return cx + r * math.cos(a), cz + r * math.sin(a)


def top_rail(cx, cz, r, y, h=1.0, a0=0, a1=360, step=30, mat='yellow'):
    """A guard rail round a tank roof: posts, top and knee rails, toe plate, from angle a0 to a1 (degrees, 0 = east, 90 = south)."""
    n = max(1, round((a1 - a0) / step))
    for i in range(n + 1):
        x, z = circ(cx, cz, r, a0 + (a1 - a0) * i / n)
        cyl((x, y, z), (x, y + h, z), .024, mat, n=6)
    for f in (1.0, .52):
        pts = [(circ(cx, cz, r, a0 + (a1 - a0) * i / (n * 3))[0], y + h * f, circ(cx, cz, r, a0 + (a1 - a0) * i / (n * 3))[1]) for i in range(n * 3 + 1)]
        sweep(pts, .021, mat, n=6)
    arc((cx, y + .1, cz), (cx, y, cz), r + .006, r - .006, math.radians(a0), math.radians(a1), mat, u=(1, 0, 0), n=n * 3)


def gooseneck(x, y, z, r=.1, h=.45, d=(1, 0, 0), mat='stainless_dark', filt=True):
    """A tank vent: riser, return bend, and an open end with a bird screen (or a small filter canister)."""
    d = Vector(d).normalized()
    p = V((x, y, z))
    pipe([p, p + Y * h, p + Y * h + d * (r * 4), p + Y * (h - r * 3.2) + d * (r * 4)], r, mat, bend=r * 2, n=12)
    e = p + Y * (h - r * 3.2) + d * (r * 4)
    if filt:
        cyl(e - Y * .26, e, r * 1.7, 'filter_white', n=14)
        cyl(e - Y * .29, e - Y * .26, r * 1.75, 'steel_dark', n=14)
    else:
        cyl(e - Y * .03, e, r * 1.25, 'steel_dark', n=12)
    cyl(p - Y * .02, p + Y * .04, r * 1.5, 'flange', n=12)


def radar(x, y, z, h=.22):
    """A top-mounted level transmitter on a nozzle."""
    cyl((x, y - .03, z), (x, y + .1, z), .07, 'stainless_dark', n=10)
    cyl((x, y + .1, z), (x, y + .13, z), .11, 'flange', n=12)
    cyl((x, y + .13, z), (x, y + .13 + h * .4, z), .05, 'steel_dark', n=8)
    cyl((x - .09, y + .13 + h * .7, z), (x + .09, y + .13 + h * .7, z), .075, 'motor_blue', n=12)


def weld_seams(cx, cz, r, ys, mat):
    for y in ys:
        cyl((cx, y - .015, cz), (cx, y + .015, cz), r + .006, mat, n=40, caps=False)


def radial_manway(cx, cz, r, deg, y, rm=.27, neck=.16, nb=16):
    x, z = circ(cx, cz, r - .03, deg)
    a = math.radians(deg)
    manway((x, y, z), (math.cos(a), 0, math.sin(a)), r=rm, neck=neck, mat='steel', davit=(0, 1, 0), nb=nb)


def radial_sign(cx, cz, r, deg, y, size=.5, sign=True):
    a = math.radians(deg)
    nrm = Vector((math.cos(a), 0, math.sin(a)))
    c = V((cx, y, cz)) + nrm * (r + .05)
    side = Y.cross(nrm).normalized()
    for s in (-1, 1):
        q = c + side * (s * size * .3) - nrm * .012
        cyl(q, q - nrm * .06, .012, 'steel_dark', n=5)
    if sign:
        trefoil(c, nrm, Y, size)
    else:
        nameplate(c, nrm, Y, w=size, h=size * .62, standoff=.05)


def drum(cx, cz, y0, s=1.0, body='drum_yellow', label_dir=(0, 0, -1)):
    """A 208 litre (55 US gallon) open-head steel drum: 572 mm inside diameter, 880 mm high, two rolling hoops, lid with a bolted closing ring.
    s scales it (the placed block uses 1.13 so that the drum fills its block's height and drums stack)."""
    r = .291 * s
    cyl((cx, y0, cz), (cx, y0 + .018 * s, cz), r + .008 * s, body, n=24)                 # bottom chime
    cyl((cx, y0 + .018 * s, cz), (cx, y0 + .852 * s, cz), r, body, n=24, caps=False)
    cyl((cx, y0 + .006 * s, cz), (cx, y0 + .012 * s, cz), r * .97, 'black', n=24)
    for f in (.30, .615):
        yy = y0 + f * .88 * s
        cyl((cx, yy - .022 * s, cz), (cx, yy - .008 * s, cz), r, body, n=24, r2=r + .011 * s, caps=False)
        cyl((cx, yy - .008 * s, cz), (cx, yy + .008 * s, cz), r + .011 * s, body, n=24, caps=False)
        cyl((cx, yy + .008 * s, cz), (cx, yy + .022 * s, cz), r + .011 * s, body, n=24, r2=r, caps=False)
    # lid, slightly recessed, and the closing ring with its bolt
    cyl((cx, y0 + .852 * s, cz), (cx, y0 + .866 * s, cz), r + .004 * s, body, n=24)
    ring((cx, y0 + .84 * s, cz), (cx, y0 + .885 * s, cz), r + .016 * s, r - .028 * s, 'drum_ring', 24)
    lx, lz = cx + (r + .03 * s) * math.cos(math.radians(140)), cz + (r + .03 * s) * math.sin(math.radians(140))
    obox((lx, y0 + .862 * s, lz), (math.cos(math.radians(50)), 0, math.sin(math.radians(50))), (0, 1, 0), (math.cos(math.radians(140)), 0, math.sin(math.radians(140))), .05 * s, .018 * s, .018 * s, 'drum_ring')
    t = Vector((math.cos(math.radians(50)), 0, math.sin(math.radians(50))))
    cyl(V((lx, y0 + .862 * s, lz)) - t * .075 * s, V((lx, y0 + .862 * s, lz)) + t * .075 * s, .008 * s, 'bolt', n=6)
    cyl((cx + .12 * s, y0 + .866 * s, cz + .1 * s), (cx + .12 * s, y0 + .876 * s, cz + .1 * s), .035 * s, 'drum_ring', n=10)
    cyl((cx - .14 * s, y0 + .866 * s, cz - .08 * s), (cx - .14 * s, y0 + .874 * s, cz - .08 * s), .014 * s, 'drum_ring', n=8)
    # radiation label on a flat holder
    d = Vector(label_dir).normalized()
    c = V((cx, y0 + .46 * s, cz)) + d * (r + .008 * s)
    plate(c - d * .003, d, Y, .2 * s, .2 * s, .008 * s, 'sign_yellow')
    trefoil(c, d, Y, .19 * s, plate_t=.004)
    # blank waste label
    c2 = V((cx, y0 + .73 * s, cz)) + d * (r + .004 * s)
    plate(c2, d, Y, .2 * s, .1 * s, .006 * s, 'nameplate')


def hic(cx, cz, y0, pallet=True):
    """A polyethylene high-integrity container of the 3.4 m3 (120 ft3) class: 1.56 m diameter, 1.80 m high, moulded hoop ribs, a wide screwed
    closure with a fill port, four lifting loops, on a steel pallet."""
    if pallet:
        box((cx - .8, y0 + .1, cz - .8), (cx + .8, y0 + .14, cz + .8), 'steel_dark')
        for s in (-1, 0, 1):
            box((cx - .8, y0, cz + s * .7 - .06), (cx + .8, y0 + .1, cz + s * .7 + .06), 'steel')
        for sx in (-1, 1):
            box((cx + sx * .74 - .06, y0, cz - .8), (cx + sx * .74 + .06, y0 + .1, cz + .8), 'steel')
            box((cx + sx * .3 - .13, y0 + .012, cz - .802), (cx + sx * .3 + .13, y0 + .088, cz + .802), 'black')      # fork pockets
        y0 += .14
    R = .78
    cyl((cx, y0, cz), (cx, y0 + .1, cz), R - .09, 'poly_black', n=36, r2=R)
    cyl((cx, y0 + .1, cz), (cx, y0 + 1.46, cz), R, 'poly_black', n=36, caps=False)
    for yy in (.34, .78, 1.22):
        cyl((cx, y0 + yy - .05, cz), (cx, y0 + yy - .025, cz), R, 'poly_black', n=36, r2=R + .022, caps=False)
        cyl((cx, y0 + yy - .025, cz), (cx, y0 + yy + .025, cz), R + .022, 'poly_black', n=36, caps=False)
        cyl((cx, y0 + yy + .025, cz), (cx, y0 + yy + .05, cz), R + .022, 'poly_black', n=36, r2=R, caps=False)
    cyl((cx, y0 + 1.46, cz), (cx, y0 + 1.66, cz), R, 'poly_black', n=36, r2=.6, caps=False)
    cyl((cx, y0 + 1.66, cz), (cx, y0 + 1.70, cz), .6, 'poly_black', n=36)
    # the closure: threaded ring with driving lugs, lid, fill port plug, passive vent
    cyl((cx, y0 + 1.70, cz), (cx, y0 + 1.77, cz), .56, 'poly_grey', n=36)
    for k in range(12):
        x, z = circ(cx, cz, .57, k * 30)
        a = math.radians(k * 30)
        obox((x, y0 + 1.735, z), (math.cos(a), 0, math.sin(a)), (0, 1, 0), (-math.sin(a), 0, math.cos(a)), .03, .035, .05, 'poly_grey')
    cyl((cx, y0 + 1.77, cz), (cx, y0 + 1.79, cz), .5, 'poly_black', n=36)
    cyl((cx, y0 + 1.79, cz), (cx, y0 + 1.80, cz), .2, 'poly_grey', n=20)
    for k in range(6):
        x, z = circ(cx, cz, .15, k * 60)
        cyl((x, y0 + 1.80, z), (x, y0 + 1.812, z), .014, 'bolt', n=6)
    cyl((cx + .34, y0 + 1.79, cz + .1), (cx + .34, y0 + 1.80, cz + .1), .045, 'filter_white', n=10)
    # lifting loops on the shoulder
    for k in range(4):
        a = math.radians(45 + k * 90)
        rad = Vector((math.cos(a), 0, math.sin(a)))
        tan = Vector((-math.sin(a), 0, math.cos(a)))
        c = V((cx, y0 + 1.58, cz)) + rad * .68
        pts = [c - tan * .09, c - tan * .09 + Y * .13 + rad * .0, c + tan * .09 + Y * .13, c + tan * .09]
        pipe(pts, .016, 'chrome', bend=.05, n=6, seg=3)
    # signs: a trefoil on the front and the back, a blank label
    for d in ((0, 0, -1), (0, 0, 1)):
        d = Vector(d)
        c = V((cx, y0 + 1.0, cz)) + d * (R + .012)
        plate(c - d * .003, d, Y, .42, .42, .03, 'sign_yellow')
        trefoil(c, d, Y, .4, plate_t=.004)
    c = V((cx, y0 + .56, cz)) + Vector((0, 0, -1)) * (R + .006)
    plate(c, (0, 0, -1), Y, .34, .16, .012, 'nameplate')


def tank_ladder(x, z, y0, y1, cage=True):
    ladder_y(x, z, y0, y1, width=.46, cage=cage)
    for yy in [y0 + 1.2 + i * 1.6 for i in range(int((y1 - y0 - 1.2) / 1.6) + 1)]:
        for s in (-1, 1):
            cyl((x + s * .23, yy, z), (x + s * .23, yy, z + .16), .014, 'bolt', n=5)


# ------------------------------------------------------------------ collector tank
def collector_tank():
    """Equipment / floor drain collector tank: vertical, 3.6 m diameter, 4.3 m shell on a skirt (about 47 m3), in a curbed, coated containment pad."""
    b = Builder('radwaste_collector_tank'); use(b)
    b.size = (5, 7, 5); b.controller = (2, 0, 0)
    cx = cz = 2.5
    r = 1.8
    curb_pad(5, 5, sump=(.75, 4.2), gaps=(('east', 2.5),))
    # skirt with base ring, anchor bolts and an access opening
    cyl((cx, .2, cz), (cx, 1.2, cz), r - .04, 'vessel_dark', n=40, caps=False)
    ring((cx, .2, cz), (cx, .26, cz), r + .1, r - .12, 'vessel_dark', 40)
    bolts((cx, .26, cz), (0, 1, 0), r + .04, 16, size=.03, length=.07)
    for deg in (200, 340):
        x, z = circ(cx, cz, r - .03, deg)
        a = math.radians(deg)
        plate((x, .72, z), (math.cos(a), 0, math.sin(a)), Y, .5, .62, .02, 'black')
    y0, y1, hd = 1.15, 5.45, .5
    vshell(cx, cz, y0, y1, r, 'tank_green', n=40, top=hd)
    weld_seams(cx, cz, r, (y0 + .02, 2.2, 3.3, 4.4, y1), 'vessel_dark')
    col_cyl_y(cx, cz, r + .1, .2, 1.2)
    col_cyl_y(cx, cz, r + .02, 1.2, y1 + hd)
    # inlet (west, high) with a drop pipe inside; blank spare inlet beside it
    nozzle((cx - r + .03, 4.5, cz), (-1, 0, 0), cx - r + .03 - .11, .235, mat='stainless_dark')
    water_port('INLET', (0, 4, 2), 'west', (0, 4.5, cz))
    col((0, 4.17, cz - .33), (cx - r + .1, 4.83, cz + .33))
    x, z = circ(cx, cz, r - .02, 225)
    a = math.radians(225)
    cyl((x, 4.5, z), (x + .2 * math.cos(a), 4.5, z + .2 * math.sin(a)), .13, 'stainless_dark', n=14)
    blind((x + .26 * math.cos(a), 4.5, z + .26 * math.sin(a)), (math.cos(a), 0, math.sin(a)), .2)
    # outlet: bottom head, out through the skirt to the east at floor level, isolation valve inside the curb
    pipe([(cx, .72, cz), (cx, .5, cz), (4.88, .5, cz)], .2, 'stainless_dark', bend=.22, n=16)
    valve((4.5, .5, cz), (1, 0, 0), .2, up=(0, 1, 0), stem=.45)
    water_port('OUTLET', (4, 0, 2), 'east', (5.0, .5, cz))
    col((cx + r - .1, .2, cz - .33), (5.0, .82, cz + .33))
    col((4.2, .2, cz - .3), (4.8, 1.25, cz + .3))
    # recirculation / mixing connection (blanked), low on the south side
    x, z = circ(cx, cz, r - .02, 90)
    cyl((x, 1.7, z), (x, 1.7, z + .22), .13, 'stainless_dark', n=14)
    blind((x, 1.7, z + .28), (0, 0, 1), .2)
    # manway on the front, sign and blank data plate
    radial_manway(cx, cz, r, 270 + 20, 1.95)
    radial_sign(cx, cz, r, 270 - 8, 3.2, size=.56)
    radial_sign(cx, cz, r, 270 + 22, 2.85, size=.4, sign=False)
    # overflow: from near the top, down the west-south side to the floor, loop seal
    x, z = circ(cx, cz, r - .02, 150)
    xo, zo = circ(cx, cz, r + .22, 150)
    pipe([(x, 5.25, z), (xo, 5.25, zo), (xo, .62, zo), (xo - .25, .62, zo + .0), (xo - .25, .95, zo), (xo - .5, .95, zo), (xo - .5, .34, zo)], .09, 'stainless_dark', bend=.14, n=12)
    for yy in (4.2, 2.8, 1.5):
        xs, zs = circ(cx, cz, r, 150)
        cyl((xs, yy, zs), (xo, yy, zo), .016, 'steel_dark', n=5)
        cyl((xo, yy - .03, zo), (xo, yy + .03, zo), .105, 'steel_dark', n=12, caps=False)
    col((xo - .62, .2, zo - .12), (xo + .12, 1.1, zo + .12))
    col((xo - .12, 1.1, zo - .12), (xo + .25, 5.4, zo + .12))
    # level: full-height standpipe with magnetic gauge on the east-north side, radar on the roof
    lx, lz = circ(cx, cz, r, 315)
    level_column((lx, 5.1, lz), (lx, 1.5, lz), .24, (math.cos(math.radians(315)), 0, math.sin(math.radians(315))))
    lx2, lz2 = circ(cx, cz, r + .24, 315)
    col((lx2 - .16, 1.2, lz2 - .16), (lx2 + .16, 5.5, lz2 + .16))
    # sample tap and temperature well
    x, z = circ(cx, cz, r - .01, 245)
    a = math.radians(245)
    cyl((x, 1.6, z), (x + .14 * math.cos(a), 1.6, z + .14 * math.sin(a)), .02, 'stainless_dark', n=6)
    valve((x + .2 * math.cos(a), 1.6, z + .2 * math.sin(a)), (math.cos(a), 0, math.sin(a)), .025, up=(0, 1, 0), stem=.6)
    transmitter(circ3(cx, cz, r, 215, 2.4), (math.cos(math.radians(215)), 0, math.sin(math.radians(215))))
    # roof: manway, vent with filter, radar level, lifting lugs, guard rail, landing; caged ladder on the front left
    yt = y1 + hd
    def roof(dx, dz):
        return y1 + hd * math.sqrt(max(0, 1 - (dx * dx + dz * dz) / (r * r)))
    manway((cx + .75, roof(.75, .5) - .02, cz + .5), (0, 1, 0), r=.28, neck=.14, mat='steel', davit=None)
    gooseneck(cx - .5, roof(.5, .6) - .02, cz + .6, r=.1, h=.55, d=(-.4, 0, 1))
    radar(cx + .1, roof(.1, .7) - .01, cz - .7)
    cyl((cx, yt - .02, cz), (cx, yt + .12, cz), .1, 'stainless_dark', n=12)
    blind((cx, yt + .2, cz), (0, 1, 0), .17)
    for deg in (60, 180, 300):
        x, z = circ(cx, cz, r - .35, deg)
        lifting_lug((x, roof(x - cx, z - cz) - .02, z), (0, 1, 0), (-math.sin(math.radians(deg)), 0, math.cos(math.radians(deg))), s=.13)
    lad = 238
    top_rail(cx, cz, r - .06, y1, h=1.0, a0=lad + 12, a1=lad + 348)
    arc((cx, y1 + .02, cz), (cx, y1 - .03, cz), r + .02, r - .55, math.radians(lad - 40), math.radians(lad + 40), 'grating', u=(1, 0, 0), n=10)
    lx, lz = circ(cx, cz, r, lad)
    # the ladder stands in the x-y plane on the front-left of the tank
    xl = cx - 1.05
    zl = cz - math.sqrt(r * r - 1.05 * 1.05) - .2
    tank_ladder(xl, zl, .42, y1 + 1.0, cage=True)
    col((xl - .4, .42, zl - .42), (xl + .4, y1 + 1.0, zl + .2))
    return b


def circ3(cx, cz, r, deg, y):
    x, z = circ(cx, cz, r, deg)
    return (x, y, z)


# ------------------------------------------------------------------ sample (monitor) tank
def sample_tank():
    """Sample / monitor tank: vertical, 2.4 m diameter, 3.6 m shell on four legs (about 18 m3), with its recirculation pump and a sample station."""
    b = Builder('radwaste_sample_tank'); use(b)
    b.size = (3, 6, 4); b.controller = (1, 0, 0)
    cx, cz, r = 1.5, 2.5, 1.2
    curb_pad(3, 4, pad=.2, curb=.4, t=.12, gaps=(('east', 2.5), ('south', 1.5)))
    y0, y1, hd = 1.35, 4.95, .34
    vshell(cx, cz, y0, y1, r, 'tank_blue', n=36, top=hd, bottom=hd)
    weld_seams(cx, cz, r, (y0, 2.55, 3.75, y1), 'motor_blue')
    for deg in (45, 135, 225, 315):
        x, z = circ(cx, cz, r - .02, deg)
        a = math.radians(deg)
        rad, tan = Vector((math.cos(a), 0, math.sin(a))), Vector((-math.sin(a), 0, math.cos(a)))
        obox((x, .2 + (1.75 - .2) / 2, z), rad, Y, tan, .07, (1.75 - .2) / 2, .07, 'frame')
        obox((x, .215, z), rad, Y, tan, .16, .015, .16, 'frame')
        obox(V((x, 1.6, z)) - rad * .02, rad, Y, tan, .09, .22, .12, 'frame')
    for k in range(4):         # bracing between the legs
        p, q = circ(cx, cz, r - .02, 45 + k * 90), circ(cx, cz, r - .02, 135 + k * 90)
        if k == 3:      # leave the front bay open for the pump
            continue
        cyl((p[0], .45, p[1]), (q[0], 1.15, q[1]), .022, 'frame', n=6)
        cyl((p[0], 1.15, p[1]), (q[0], .45, q[1]), .022, 'frame', n=6)
    col_cyl_y(cx, cz, r + .02, .2, y1 + hd)
    # inlet, west
    nozzle((cx - r + .03, 3.5, cz), (-1, 0, 0), cx - r + .03 - .11, .235, mat='stainless_dark')
    water_port('INLET', (0, 3, 2), 'west', (0, 3.5, cz))
    col((0, 3.17, cz - .33), (.4, 3.83, cz + .33))
    # bottom outlet to a tee: east = recycle, south = discharge; each with a valve
    yb = y0 - hd
    pipe([(cx, yb + .03, cz), (cx, .5, cz), (2.88, .5, cz)], .2, 'stainless_dark', bend=.22, n=16)
    pipe([(cx, .5, cz), (cx, .5, 3.88)], .2, 'stainless_dark', n=16)
    valve((2.25, .5, cz), (1, 0, 0), .2, up=(0, 1, 0), stem=.4)
    valve((cx, .5, 3.35), (0, 0, 1), .2, up=(0, 1, 0), stem=.4)
    water_port('RECYCLE_OUT', (2, 0, 2), 'east', (3.0, .5, cz))
    water_port('DISCHARGE_OUT', (1, 0, 3), 'south', (cx, .5, 4.0))
    col((cx - .25, .2, cz - .3), (3.0, 1.2, cz + .3))
    col((cx - .3, .2, cz), (cx + .3, 1.2, 4.0))
    # recirculation pump on the pad at the front right, suction from the outlet line, discharge up to the roof
    px, pz = 2.3, .75
    box((px - .32, .2, pz - .42), (px + .32, .3, pz + .5), 'frame')
    cyl((px, .58, pz + .02), (px, .58, pz + .46), .17, 'motor_blue', n=18)
    for i in range(5):
        cyl((px, .58, pz + .08 + i * .075), (px, .58, pz + .1 + i * .075), .185, 'motor_blue', n=18)
    cyl((px, .58, pz + .46), (px, .58, pz + .53), .15, 'steel_dark', n=16)
    box((px - .08, .72, pz + .16), (px + .08, .84, pz + .32), 'steel_dark')
    cyl((px, .58, pz - .06), (px, .58, pz + .02), .06, 'bolt', n=8)
    cyl((px, .58, pz - .26), (px, .58, pz - .06), .2, 'pump_green', n=20)
    cyl((px, .58, pz - .36), (px, .58, pz - .26), .11, 'pump_green', n=14)
    box((px - .14, .3, pz - .24), (px + .14, .42, pz - .08), 'frame')
    box((px - .16, .3, pz + .1), (px + .16, .42, pz + .4), 'frame')
    pipe([(cx, .62, cz - .2), (cx, .62, pz - .6), (px, .62, pz - .6), (px, .58, pz - .36)], .075, 'stainless_dark', bend=.12, n=10)
    xr, zr = circ(cx, cz, r + .12, 300)
    pipe([(px, .78, pz - .16), (px, 1.0, pz - .16), (xr, 1.0, pz - .16), (xr, 1.0, zr), (xr, y1 + .25, zr), (cx + .35, y1 + .25, cz - .6), (cx + .35, y1 + hd * .8, cz - .6)], .06, 'stainless_dark', bend=.12, n=10)
    valve((xr, 2.0, zr), (0, 1, 0), .06, up=(0, 0, -1), stem=.4)
    for yy in (2.9, 4.2):
        xs, zs = circ(cx, cz, r, 300)
        cyl((xs, yy, zs), (xr, yy, zr), .014, 'steel_dark', n=5)
    col((px - .34, .2, pz - .65), (px + .34, 1.1, pz + .55))
    col((xr - .1, 1.0, zr - .1), (xr + .1, y1 + .3, zr + .12))
    # sample station at the front left: stainless sink cabinet with a splash back, sample valves, cooler coil
    box((.2, .2, .22), (1.15, 1.05, .72), 'stainless')
    box((.2, 1.05, .22), (1.15, 1.09, .72), 'stainless_dark')
    box((.3, 1.07, .3), (.82, 1.095, .64), 'black')                       # the sink
    box((.2, 1.09, .66), (1.15, 1.95, .72), 'stainless')                  # splash back
    box((.24, .28, .215), (.66, .98, .22), 'stainless_dark'); box((.69, .28, .215), (1.11, .98, .22), 'stainless_dark')
    for i in range(3):
        x = .36 + i * .2
        cyl((x, 1.62, .66), (x, 1.62, .56), .014, 'stainless_dark', n=6)
        valve((x, 1.62, .54), (0, 1, 0), .02, up=(0, 0, -1), stem=.8)
        cyl((x, 1.56, .54), (x, 1.32, .54), .01, 'stainless_dark', n=5)
    cyl((.98, 1.3, .58), (.98, 1.75, .58), .07, 'stainless_dark', n=12)     # sample cooler
    gauge((.98, 1.86, .62), (0, 0, -1), .055)
    trefoil((.68, 1.84, .655), (0, 0, -1), Y, .16)
    pipe([(.4, 1.9, .69), (.4, 2.1, .69), (.4, 2.1, 1.0), (cx - .9, 2.1, 1.3), (cx - .75, 2.1, cz - .92)], .012, 'stainless_dark', bend=.05, n=5)
    col((.2, .2, .2), (1.15, 1.95, .72))
    # manway, signs
    radial_manway(cx, cz, r, 258, 2.3, rm=.24, neck=.14)
    radial_sign(cx, cz, r, 292, 3.3, size=.44)
    radial_sign(cx, cz, r, 250, 3.3, size=.36, sign=False)
    # level column on the east side, radar and vent on the roof, roof manway
    lx, lz = circ(cx, cz, r, 20)
    level_column((lx, 4.7, lz), (lx, 1.6, lz), .16, (math.cos(math.radians(20)), 0, math.sin(math.radians(20))))
    lx2, lz2 = circ(cx, cz, r + .16, 20)
    col((lx2 - .12, 1.3, lz2 - .14), (min(3.0, lx2 + .14), 5.1, lz2 + .14))
    def roof(dx, dz):
        return y1 + hd * math.sqrt(max(0, 1 - (dx * dx + dz * dz) / (r * r)))
    gooseneck(cx - .45, roof(.45, .3) - .02, cz + .3, r=.08, h=.42, d=(-.3, 0, 1))
    radar(cx - .1, roof(.1, .55) - .01, cz - .55)
    manway((cx + .35, roof(.35, .45) - .02, cz + .45), (0, 1, 0), r=.24, neck=.12, mat='steel')
    # ladder at the back left (plain, the tank is under 6 m)
    xl = cx - .55
    zl = cz + math.sqrt(r * r - .55 * .55) + .2
    ladder_y(xl, zl, .9, y1 + .15, width=.42, cage=False)
    for yy in (1.6, 3.2, 4.8):
        for s in (-1, 1):
            cyl((xl + s * .21, yy, zl), (xl + s * .21, yy, zl - .17), .014, 'bolt', n=5)
    col((xl - .25, .9, zl - .2), (xl + .25, y1 + .15, zl + .04))
    return b


# ------------------------------------------------------------------ spent resin tank
def spent_resin_tank():
    """Spent resin storage tank: stainless, 3.2 m diameter, 4.2 m shell over a 60 degree cone (about 38 m3), on four braced legs in a curbed pad."""
    b = Builder('spent_resin_tank'); use(b)
    b.size = (5, 8, 5); b.controller = (2, 0, 0)
    cx = cz = 2.5
    r = 1.6
    curb_pad(5, 5, sump=(4.2, 4.2), gaps=(('east', 2.5),))
    yc, y0, y1, hd = 1.2, 2.6, 6.8, .45
    cyl((cx, yc, cz), (cx, y0, cz), .22, 'stainless', n=40, r2=r, caps=False)
    vshell(cx, cz, y0, y1, r, 'stainless', n=40, top=hd)
    weld_seams(cx, cz, r, (y0, 3.65, 4.7, 5.75, y1), 'stainless_dark')
    cyl((cx, 1.9 - .012, cz), (cx, 1.9 + .012, cz), .22 + (r - .22) * (1.9 - yc) / (y0 - yc) + .006, 'stainless_dark', n=40, caps=False)
    # ring girder and four legs with bracing
    ring((cx, y0 - .12, cz), (cx, y0 + .06, cz), r + .1, r - .01, 'frame', 40)
    for deg in (45, 135, 225, 315):
        x, z = circ(cx, cz, r + .03, deg)
        a = math.radians(deg)
        rad, tan = Vector((math.cos(a), 0, math.sin(a))), Vector((-math.sin(a), 0, math.cos(a)))
        obox((x, .2 + (y0 - .2) / 2, z), rad, Y, tan, .09, (y0 - .2) / 2, .09, 'frame')
        obox((x, .22, z), rad, Y, tan, .2, .02, .2, 'frame')
        obox(V((x, y0 + .2, z)) - rad * .04, rad, Y, tan, .1, .3, .14, 'frame')
        for s in (-1, 1):
            cyl(V((x, .24, z)) + rad * .13 + tan * s * .13, V((x, .31, z)) + rad * .13 + tan * s * .13, .02, 'bolt', n=6)
    for k in range(4):
        p, q = circ(cx, cz, r + .03, 45 + k * 90), circ(cx, cz, r + .03, 135 + k * 90)
        cyl((p[0], .5, p[1]), (q[0], 2.3, q[1]), .028, 'frame', n=6)
        cyl((p[0], 2.3, p[1]), (q[0], .5, q[1]), .028, 'frame', n=6)
    col_cyl_y(cx, cz, r + .12, .2, y1 + hd)
    # resin slurry inlet (west, high)
    nozzle((cx - r + .03, 6.5, cz), (-1, 0, 0), cx - r + .03 - .11, .235, mat='stainless_dark')
    water_port('RESIN_IN', (0, 6, 2), 'west', (0, 6.5, cz))
    col((0, 6.17, cz - .33), (cx - r + .1, 6.83, cz + .33))
    # slurry outlet: cone apex, knife gate valve, out to the east at floor level; sluice water connection into the cone
    cyl((cx, yc - .06, cz), (cx, yc, cz), .3, 'flange', n=18)
    pipe([(cx, yc - .06, cz), (cx, .5, cz), (4.88, .5, cz)], .2, 'stainless_dark', bend=.24, n=16)
    valve((3.7, .5, cz), (1, 0, 0), .2, up=(0, 1, 0), stem=.5)
    water_port('SLURRY_OUT', (4, 0, 2), 'east', (5.0, .5, cz))
    col((cx - .25, .2, cz - .3), (5.0, 1.3, cz + .3))
    xs, zs = circ(cx, cz, .75, 250)
    pipe([(xs, 1.72, zs), (xs - .12, 1.55, zs - .4), (xs - .12, .9, zs - .4), (xs - .12, .9, zs - .9)], .05, 'stainless_dark', bend=.1, n=8)
    valve((xs - .12, 1.2, zs - .4), (0, 1, 0), .05, up=(0, 0, -1), stem=.5)
    blind((xs - .12, .9, zs - .96), (0, 0, -1), .09, nb=4)
    # decant outlet with its strainer housing (south)
    zsouth = cz + r
    cyl((cx, 4.5, zsouth - .05), (cx, 4.5, zsouth + .2), .16, 'stainless_dark', n=16)
    cyl((cx, 4.5, zsouth + .2), (cx, 4.5, zsouth + .26), .3, 'flange', n=18)
    cyl((cx, 4.5, zsouth + .26), (cx, 4.5, zsouth + .56), .27, 'stainless', n=18)
    cyl((cx, 4.5, zsouth + .56), (cx, 4.5, zsouth + .62), .3, 'flange', n=18)
    cyl((cx, 4.5, zsouth + .62), (cx, 4.5, 5.0 - .11), .2, 'stainless_dark', n=16)
    bolts((cx, 4.5, zsouth + .2), (0, 0, -1), .25, 10, size=.016, length=.025)
    water_port('DECANT_OUT', (2, 4, 4), 'south', (cx, 4.5, 5.0))
    col((cx - .33, 4.17, zsouth - .1), (cx + .33, 4.83, 5.0))
    # sight glasses with a lamp, on the front
    for yy, m in ((3.3, 'resin_amber'), (5.6, 'glass')):
        x, z = circ(cx, cz, r - .02, 270 + 12)
        a = math.radians(282)
        d = Vector((math.cos(a), 0, math.sin(a)))
        p = V((x, yy, z))
        cyl(p, p + d * .08, .16, 'stainless_dark', n=16)
        cyl(p + d * .08, p + d * .1, .19, 'flange', n=16)
        cyl(p + d * .1, p + d * .105, .12, m, n=16)
        bolts(p + d * .1, d, .155, 8, size=.012, length=.015)
    radial_manway(cx, cz, r, 270 - 28, 3.4)
    radial_sign(cx, cz, r, 270 - 6, 4.55, size=.62)
    radial_sign(cx, cz, r, 270 + 14, 4.4, size=.4, sign=False)
    # roof: vent with filter, level probes, flush water spray connection, manway, rail, ladder
    def roof(dx, dz):
        return y1 + hd * math.sqrt(max(0, 1 - (dx * dx + dz * dz) / (r * r)))
    gooseneck(cx - .5, roof(.5, .5) - .02, cz + .5, r=.09, h=.5, d=(-.4, 0, 1))
    radar(cx + .15, roof(.15, .6) - .01, cz - .6)
    radar(cx + .75, roof(.75, .1) - .01, cz + .1, h=.16)
    manway((cx + .2, roof(.2, .75) - .02, cz + .75), (0, 1, 0), r=.26, neck=.12, mat='steel')
    cyl((cx, y1 + hd - .02, cz), (cx, y1 + hd + .14, cz), .07, 'stainless_dark', n=10)
    pipe([(cx, y1 + hd + .12, cz), (cx, y1 + hd + .3, cz), (cx + 1.0, y1 + hd + .3, cz - 1.0)], .04, 'stainless_dark', bend=.1, n=8)
    valve((cx + .5, y1 + hd + .3, cz - .5), (1, 0, -1), .04, up=(0, 1, 0), stem=.5)
    lad = 238
    top_rail(cx, cz, r - .06, y1, h=1.0, a0=lad + 13, a1=lad + 347)
    xl = cx - .95
    zl = cz - math.sqrt(r * r - .95 * .95) - .2
    tank_ladder(xl, zl, .42, y1 + 1.0, cage=True)
    col((xl - .4, .42, zl - .42), (xl + .4, y1 + 1.0, zl + .2))
    lx, lz = circ(cx, cz, r, 330)
    level_column((lx, 6.3, lz), (lx, 3.0, lz), .22, (math.cos(math.radians(330)), 0, math.sin(math.radians(330))))
    lx2, lz2 = circ(cx, cz, r + .22, 330)
    col((lx2 - .15, 2.7, lz2 - .15), (lx2 + .15, 6.7, lz2 + .15))
    return b


# ------------------------------------------------------------------ filter / demineralizer skid
def filter_demin():
    """Radwaste filter / demineralizer skid: a cartridge filter and two mixed-bed demineralizer vessels in series with their valve manifold,
    resin trap and local panel, on one lifting-frame skid 5 m long, 4 m deep and 4 m high."""
    b = Builder('radwaste_filter_demineralizer'); use(b)
    b.size = (5, 4, 4); b.controller = (2, 0, 0)
    # skid: perimeter channels, cross members, drip pan, deck grating at the front, lifting frame
    for z0 in (.06, 3.72):
        box((.06, 0, z0), (4.94, .2, z0 + .22), 'frame')
    for x0 in (.06, 4.72):
        box((x0, 0, .06), (x0 + .22, .2, 3.94), 'frame')
    for x in (1.3, 2.5, 3.7):
        box((x - .07, .04, .28), (x + .07, .18, 3.72), 'frame')
    box((.28, .02, .28), (4.72, .06, 3.72), 'drain')
    grating((.28, .16, .28), (4.72, .21, 1.25))
    col((.06, 0, .06), (4.94, .22, 3.94))
    for (x, z) in ((.12, .12), (4.88, .12), (.12, 3.88), (4.88, 3.88)):
        box((x - .06, .2, z - .06), (x + .06, 3.74, z + .06), 'frame')
        col((x - .07, .2, z - .07), (x + .07, 3.84, z + .07))
        lifting_lug((x, 3.84, z), (0, 1, 0), (1, 0, 0), s=.1)
    for z in (.12, 3.88):
        box((.06, 3.74, z - .06), (4.94, 3.84, z + .06), 'frame')
        col((.06, 3.74, z - .07), (4.94, 3.84, z + .07))
    for x in (.12, 4.88):
        box((x - .06, 3.74, .18), (x + .06, 3.84, 3.82), 'frame')
        col((x - .07, 3.74, .06), (x + .07, 3.84, 3.94))
    zv = 2.6
    # ---- cartridge filter
    fx = .9
    vshell(fx, zv, .75, 2.2, .38, 'stainless', n=28, bottom=.16)
    ring((fx, 2.2, zv), (fx, 2.27, zv), .47, .36, 'flange', 28)
    cyl((fx, 2.27, zv), (fx, 2.34, zv), .47, 'stainless_dark', n=28)
    dome((fx, 2.34, zv), (0, 1, 0), .38, .14, 'stainless', n=28, rings=4)
    bolts((fx, 2.34, zv), (0, 1, 0), .425, 16, size=.016, length=.03)
    for deg in (30, 150, 270):
        x, z = circ(fx, zv, .34, deg)
        box((x - .035, .2, z - .035), (x + .035, .8, z + .035), 'frame')
    cyl((fx - .5, .22, zv + .3), (fx - .5, 2.75, zv + .3), .03, 'steel_dark', n=8)       # head davit
    pipe([(fx - .5, 2.75, zv + .3), (fx - .5, 2.9, zv + .3), (fx, 2.9, zv)], .025, 'steel_dark', bend=.08, n=6)
    cyl((fx, 2.48, zv), (fx, 2.9, zv), .012, 'bolt', n=5)
    gauge((fx + .1, 2.58, zv - .2), (0, 0, -1), .06)
    cyl((fx + .1, 2.44, zv - .2), (fx + .1, 2.58, zv - .2), .012, 'bolt', n=5)
    col_cyl_y(fx, zv, .48, .2, 2.5)
    col((fx - .56, .2, zv + .24), (fx - .44, 2.95, zv + .36))
    # ---- demineralizers A and B
    for i, dx in enumerate((2.5, 4.1)):
        vshell(dx, zv, .95, 2.95, .6, 'tank_green', n=32, top=.24, bottom=.24)
        weld_seams(dx, zv, .6, (.95, 1.95, 2.95), 'vessel_dark')
        cyl((dx, .2, zv), (dx, .9, zv), .5, 'vessel_dark', n=28, caps=False)
        ring((dx, .2, zv), (dx, .25, zv), .62, .46, 'vessel_dark', 28)
        radial_sign(dx, zv, .6, 270, 2.45, size=.3)
        radial_sign(dx, zv, .6, 270, 1.95, size=.26, sign=False)
        # sight glass and hand hole
        x, z = circ(dx, zv, .59, 245)
        a = math.radians(245)
        d = Vector((math.cos(a), 0, math.sin(a)))
        cyl((x, 1.5, z), V((x, 1.5, z)) + d * .06, .1, 'stainless_dark', n=14)
        cyl(V((x, 1.5, z)) + d * .06, V((x, 1.5, z)) + d * .066, .075, 'resin_amber', n=14)
        col_cyl_y(dx, zv, .63, .2, 3.2)
        # resin fill nozzle on top
        cyl((dx, 3.15, zv), (dx, 3.5, zv), .14, 'stainless_dark', n=16)
        if i == 0:
            cyl((dx, 3.5, zv), (dx, 3.78, zv), .14, 'stainless', n=20, r2=.36)
            ring((dx, 3.78, zv), (dx, 3.86, zv), .4, .33, 'flange', 20)
            cyl((dx, 3.86, zv), (dx, 3.92, zv), .4, 'steel_dark', n=20)
            pipe([(dx - .1, 3.92, zv), (dx - .1, 3.97, zv), (dx + .1, 3.97, zv), (dx + .1, 3.92, zv)], .012, 'bolt', bend=.02, n=5, seg=2)
            box((dx - .05, 3.82, zv + .38), (dx + .05, 3.94, zv + .46), 'steel_dark')      # lid hinge
            item_port('RESIN_FILL', (2, 3, 2), 'up')
            col((dx - .42, 3.2, zv - .42), (dx + .42, 4.0, zv + .46))
        else:
            cyl((dx, 3.5, zv), (dx, 3.56, zv), .22, 'flange', n=16)
            blind((dx, 3.66, zv), (0, 1, 0), .22)
            col((dx - .25, 3.2, zv - .25), (dx + .25, 3.7, zv + .25))
        # resin sluice outlet low on the back, with a valve, to the sluice header
        pipe([(dx + .25, .98, zv + .5), (dx + .25, .98, 3.45), (dx + .25, .5, 3.45)], .07, 'stainless_dark', bend=.12, n=10)
        valve((dx + .25, .98, 3.25), (0, 0, 1), .07, up=(0, 1, 0), stem=.5)
    # sluice header along the back to the resin outlet port
    pipe([(4.35, .5, 3.45), (2.5, .5, 3.45)], .1, 'stainless_dark', n=12)
    dome((4.35, .5, 3.45), (1, 0, 0), .1, .05, 'stainless_dark', n=12, rings=2)
    pipe([(2.5, .5, 3.3), (2.5, .5, 3.89)], .2, 'stainless_dark', n=16)
    dome((2.5, .5, 3.3), (0, 0, -1), .2, .1, 'stainless_dark', n=16, rings=3)
    water_port('RESIN_OUT', (2, 0, 3), 'south', (2.5, .5, 4.0))
    col((2.2, .22, 3.2), (4.5, .85, 3.7))
    col((2.18, .18, 3.2), (2.82, .82, 4.0))
    # ---- process piping (stainless): inlet to the filter, filter to A, A to B, B through the resin trap to the outlet
    zm = 1.7
    pipe([(.12, 1.5, 1.5), (fx, 1.5, 1.5), (fx, 1.5, zv - .36)], .2, 'stainless_dark', bend=.26, n=16)
    water_port('INLET', (0, 1, 1), 'west', (0, 1.5, 1.5))
    valve((.5, 1.5, 1.5), (1, 0, 0), .2, up=(0, 1, 0), stem=.4)
    col((0, 1.17, 1.17), (fx + .25, 1.95, zv - .3))
    pipe([(fx + .36, 1.0, zv), (1.7, 1.0, zv), (1.7, 1.0, zm), (1.7, 3.38, zm), (2.25, 3.38, zm), (2.25, 3.38, zv - .1), (2.25, 3.1, zv - .1)], .1, 'stainless_dark', bend=.16, n=12)
    valve((1.7, 1.7, zm), (0, 1, 0), .1, up=(0, 0, -1), stem=.45)
    pipe([(2.5, .72, zv), (2.5, .45, zv), (2.5, .45, zm), (3.3, .45, zm), (3.3, 3.38, zm), (3.85, 3.38, zm), (3.85, 3.38, zv - .1), (3.85, 3.1, zv - .1)], .1, 'stainless_dark', bend=.16, n=12)
    valve((3.3, 1.7, zm), (0, 1, 0), .1, up=(0, 0, -1), stem=.45)
    pipe([(4.1, .72, zv), (4.1, .45, zv), (4.1, .45, 1.5), (4.1, 1.5, 1.5), (4.88, 1.5, 1.5)], .1, 'stainless_dark', bend=.16, n=12)
    cyl((4.1, .75, 1.5), (4.1, 1.2, 1.5), .17, 'stainless', n=16)                    # resin trap
    cyl((4.1, .72, 1.5), (4.1, .75, 1.5), .2, 'flange', n=16); cyl((4.1, 1.2, 1.5), (4.1, 1.23, 1.5), .2, 'flange', n=16)
    cyl((4.45, 1.5, 1.5), (4.88, 1.5, 1.5), .2, 'stainless_dark', n=16)
    cyl((4.3, 1.5, 1.5), (4.45, 1.5, 1.5), .1, 'stainless_dark', n=16, r2=.2)
    water_port('OUTLET', (4, 1, 1), 'east', (5.0, 1.5, 1.5))
    col((3.9, .22, 1.3), (5.0, 1.83, 1.83))
    col((1.55, .22, zm - .25), (3.5, 3.55, zm + .15))
    col((2.1, 3.2, zm - .12), (2.4, 3.5, zv)); col((3.7, 3.2, zm - .12), (4.0, 3.5, zv))
    # differential pressure gauges on a small board between the risers, impulse tubing
    box((2.3, 1.3, zm - .16), (2.9, 1.9, zm - .12), 'panel_grey')
    for i in range(3):
        gauge((2.42 + i * .18, 1.68, zm - .16 - .0), (0, 0, -1), .07)
        cyl((2.42 + i * .18, 1.42, zm - .17), (2.42 + i * .18, 1.42, zm - .2), .02, 'valve_red', n=6)
    for x in (2.35, 2.85):
        box((x - .02, .2, zm - .15), (x + .02, 1.3, zm - .11), 'frame')
    # local control panel at the front left, sample point at the front right
    cabinet((.35, .21, .32), (1.05, 1.75, .62), 'north', gauges=2, screen=True)
    col((.35, .21, .3), (1.05, 1.76, .64))
    box((.55, 1.75, .4), (.85, 1.83, .54), 'steel_dark')
    box((4.25, .21, .34), (4.6, .95, .6), 'stainless')
    box((4.27, .95, .36), (4.58, .97, .58), 'black')
    cyl((4.42, .97, .5), (4.42, 1.22, .5), .012, 'stainless_dark', n=5)
    valve((4.42, 1.25, .5), (0, 1, 0), .02, up=(0, 0, -1), stem=.8)
    pipe([(4.42, 1.3, .5), (4.42, 1.5, .5), (4.42, 1.5, 1.3)], .012, 'stainless_dark', bend=.04, n=5)
    col((4.25, .21, .34), (4.6, 1.55, .62))
    return b


# ------------------------------------------------------------------ HIC dewatering station
def hic_station(loaded):
    """HIC fill and dewatering station: a three-sided shield bay for one high-integrity container, a gantry with a hoist carrying the fill head
    (fill, dewatering and vent hoses, level probe, camera), and the dewatering skid (diaphragm pump, water receiver, valves, panel)."""
    b = Builder('hic_dewatering_station'); use(b)
    b.size = (4, 5, 3); b.controller = (1, 0, 0)
    box((0, 0, 0), (4, .15, 3), 'concrete')
    box((.52, .15, .05), (2.48, .158, 2.5), 'epoxy')
    col((0, 0, 0), (4, .15, 3))
    hx, hz = 1.5, 1.45
    # shield walls (concrete, steel capped), 2.25 m high
    for lo, hi in (((.14, .15, .25), (.5, 2.25, 2.86)), ((2.5, .15, .25), (2.86, 2.25, 2.86)), ((.5, .15, 2.5), (2.5, 2.25, 2.86))):
        box(lo, hi, 'shield')
        box((lo[0] - .01, 2.25, lo[2] - .01), (hi[0] + .01, 2.28, hi[2] + .01), 'steel_dark')
        col(lo, (hi[0], 2.28, hi[2]))
    for x in (.14, 2.5):       # steel edge guards on the wall ends
        box((x - .005, .15, .245), (x + .365, 2.25, .26), 'yellow')
    trefoil((.32, 1.7, .244), (0, 0, -1), Y, .28)
    trefoil((2.68, 1.7, .244), (0, 0, -1), Y, .28)
    # the outside of the shield: signs on the west and rear walls, formwork joints, a cable tray with conduit drops along the rear wall
    trefoil((.139, 1.6, 1.5), (-1, 0, 0), Y, .4)
    trefoil((1.5, 1.6, 2.861), (0, 0, 1), Y, .4)
    for yy in (.85, 1.55):
        box((.136, yy - .008, .25), (.14, yy + .008, 2.86), 'steel_dark')
        box((.14, yy - .008, 2.86), (2.86, yy + .008, 2.864), 'steel_dark')
    box((.5, 2.3, 2.87), (2.5, 2.36, 2.99), 'steel_dark')
    for x in (.7, 1.5, 2.3):
        box((x - .03, 2.28, 2.86), (x + .03, 2.36, 2.88), 'frame')
    cyl((2.3, .5, 2.9), (2.3, 2.3, 2.9), .02, 'steel', n=6)
    box((2.22, 1.1, 2.865), (2.38, 1.3, 2.93), 'panel_grey')       # junction box
    col((.5, 2.28, 2.86), (2.5, 2.38, 3.0))
    # bay floor: a low steel turntable and the chain barrier across the opening
    cyl((hx, .158, hz), (hx, .19, hz), .86, 'steel_dark', n=32)
    for x in (.62, 2.38):
        cyl((x, .15, .34), (x, 1.05, .34), .035, 'yellow', n=8)
        cyl((x, 1.05, .34), (x, 1.08, .34), .05, 'yellow', n=8)
    pts = [(.62 + (2.38 - .62) * i / 10, 1.0 - .16 * math.sin(math.pi * i / 10), .34) for i in range(11)]
    sweep(pts, .014, 'steel_dark', n=5)
    col((.5, .15, .28), (2.5, 2.1, 2.5))
    # gantry: two columns behind the bay, cantilever beams, cross beam, trolley hoist
    for x in (.32, 2.68):
        box((x - .09, 2.28, 2.59), (x + .09, 4.3, 2.77), 'frame')
        box((x - .07, 4.3, .9), (x + .07, 4.5, 2.8), 'frame')
        cyl((x, 3.55, 2.62), (x, 4.32, 1.85), .035, 'frame', n=8)
        col((x - .1, 2.28, 2.57), (x + .1, 4.5, 2.8))
        col((x - .08, 4.28, .9), (x + .08, 4.5, 2.8))
    box((.25, 4.5, hz - .09), (2.75, 4.72, hz + .09), 'yellow')
    col((.25, 4.5, hz - .1), (2.75, 4.72, hz + .1))
    box((hx - .18, 4.3, hz - .16), (hx + .18, 4.5, hz + .16), 'steel_dark')            # trolley
    cyl((hx - .22, 4.22, hz), (hx + .22, 4.22, hz), .11, 'motor_blue', n=16)        # hoist
    box((hx - .1, 4.05, hz - .08), (hx + .1, 4.2, hz + .08), 'steel_dark')
    col((hx - .25, 4.0, hz - .2), (hx + .25, 4.5, hz + .2))
    yf = 2.2 if loaded else 3.0          # fill head height (underside)
    cyl((hx, yf + .42, hz), (hx, 4.05, hz), .012, 'bolt', n=5)                       # chain
    # fill head
    cyl((hx, yf, hz), (hx, yf + .1, hz), .6, 'stainless', n=32)
    ring((hx, yf - .05, hz), (hx, yf + .02, hz), .63, .57, 'stainless_dark', 32)
    cyl((hx, yf + .1, hz), (hx, yf + .14, hz), .3, 'stainless_dark', n=20)
    pipe([(hx - .2, yf + .1, hz), (hx - .2, yf + .42, hz), (hx + .2, yf + .42, hz), (hx + .2, yf + .1, hz)], .02, 'steel_dark', bend=.08, n=6)   # lifting bail
    box((hx + .3, yf + .1, hz - .32), (hx + .44, yf + .24, hz - .16), 'steel_dark')    # camera
    cyl((hx + .37, yf + .24, hz - .24), (hx + .37, yf + .3, hz - .24), .04, 'black', n=8)
    cyl((hx - .36, yf + .1, hz - .26), (hx - .36, yf + .2, hz - .26), .05, 'lamp_amber', n=8)   # light
    cyl((hx - .05, yf + .1, hz + .4), (hx - .05, yf + .45, hz + .4), .022, 'stainless_dark', n=6)  # level probe
    cyl((hx - .05, yf + .45, hz + .4), (hx - .05, yf + .55, hz + .4), .05, 'motor_blue', n=8)
    col((hx - .63, yf - .05, hz - .63), (hx + .63, yf + .5, hz + .63)) if not loaded else None
    # hose connections on the fill head: fill (west), dewatering (east), vent (rear)
    for (dx, dz, rr) in ((-.34, .12, .07), (.3, .2, .05), (0, .1, .045)):
        cyl((hx + dx, yf + .1, hz + dz), (hx + dx, yf + .22, hz + dz), rr * 1.2, 'chrome', n=10)
    # resin slurry inlet: port on the west face over the shield wall, hard pipe to a hose station, hose to the fill head
    return b, hx, hz, yf


def hic_station_model(loaded):
    b, hx, hz, yf = hic_station(loaded)
    # SLURRY_IN: west face, cell (0, 2, 1), centre (0, 2.5, 1.5): the pipe runs just over the west wall cap
    cyl((.11, 2.5, 1.5), (.2, 2.5, 1.5), .2, 'stainless_dark', n=16)
    cyl((.2, 2.5, 1.5), (.34, 2.5, 1.5), .2, 'stainless_dark', n=16, r2=.085)
    cyl((.34, 2.5, 1.5), (.56, 2.5, 1.5), .085, 'stainless_dark', n=12)
    valve((.45, 2.5, 1.5), (1, 0, 0), .07, up=(0, 1, 0), stem=.5)
    water_port('SLURRY_IN', (0, 2, 1), 'west', (0, 2.5, 1.5))
    col((0, 2.43, 1.17), (.62, 2.95, 1.83))
    hose([(.56, 2.5, 1.5), (.9, 2.5, 1.5), (hx - .34, yf + 1.0, hz + .12), (hx - .34, yf + .22, hz + .12)], r=.07, mat='hose')
    # ---- dewatering skid, east of the bay
    box((2.95, .15, .3), (3.92, .25, 2.8), 'frame')
    col((2.95, .15, .3), (3.92, .25, 2.8))
    # air-operated double diaphragm pump
    px, pz = 3.45, 1.15
    for s in (-1, 1):
        cyl((px + s * .12, .62, pz), (px + s * .27, .62, pz), .2, 'pump_green', n=20)
        dome((px + s * .27, .62, pz), (s, 0, 0), .2, .07, 'pump_green', n=20, rings=3)
        ring((px + s * .1, .62, pz), (px + s * .13, .62, pz), .23, .15, 'flange', 20)
    box((px - .11, .46, pz - .14), (px + .11, .78, pz + .14), 'steel_dark')
    for yy in (.36, .9):
        pipe([(px - .22, .62 + (yy - .62) * .7, pz), (px - .22, yy, pz), (px + .22, yy, pz), (px + .22, .62 + (yy - .62) * .7, pz)], .045, 'stainless_dark', bend=.06, n=8)
    box((px - .2, .25, pz - .12), (px + .2, .31, pz + .12), 'frame')
    cyl((px, .78, pz - .1), (px, .98, pz - .1), .03, 'chrome', n=6)             # air inlet with filter-regulator
    cyl((px, .98, pz - .1), (px, 1.12, pz - .1), .05, 'glass', n=8)
    col((px - .36, .25, pz - .25), (px + .36, 1.15, pz + .25))
    # water receiver / moisture separator
    rx, rz = 3.45, 2.2
    vshell(rx, rz, .55, 1.55, .26, 'stainless', n=24, top=.1, bottom=.1)
    for deg in (0, 120, 240):
        x, z = circ(rx, rz, .22, deg)
        box((x - .025, .25, z - .025), (x + .025, .6, z + .025), 'frame')
    level_column((rx - .26, 1.4, rz), (rx - .26, .75, rz), .12, (-1, 0, 0), transmitter=False)
    gauge((rx, 1.78, rz), (0, 0, -1), .06)
    cyl((rx, 1.64, rz), (rx, 1.78, rz), .012, 'bolt', n=5)
    col_cyl_y(rx, rz, .3, .25, 1.85)
    # piping: dewatering hose from the fill head over the east wall to the pump suction; pump to receiver; receiver out to the east port
    hose([(hx + .3, yf + .22, hz + .2), (hx + .3, yf + .95, hz + .2), (2.68, 2.75, 1.3), (3.2, 2.2, 1.15), (px, 1.25, pz + .0), (px, .9, pz)], r=.05, mat='hose_green')
    pipe([(px + .1, .36, pz), (px + .1, .36, 1.75), (rx + .0, .36, 1.75), (rx, 1.2, 1.75), (rx, 1.2, rz - .24)], .045, 'stainless_dark', bend=.08, n=8)
    cyl((rx, .46, rz), (rx, .5, rz), .06, 'stainless_dark', n=8)
    pipe([(rx, .5, rz - .0), (rx, .5, 2.5), (3.6, .5, 2.5)], .08, 'stainless_dark', bend=.1, n=10)
    cyl((3.6, .5, 2.5), (3.72, .5, 2.5), .08, 'stainless_dark', n=14, r2=.2)
    cyl((3.72, .5, 2.5), (3.89, .5, 2.5), .2, 'stainless_dark', n=16)
    water_port('DEWATER_OUT', (3, 0, 2), 'east', (4.0, .5, 2.5))
    col((rx - .1, .25, 2.2), (4.0, .82, 2.82))
    # vent hose from the fill head to a small HEPA filter on the east wall
    box((2.9, 1.5, 2.3), (3.25, 2.05, 2.72), 'filter_white')
    box((2.89, 1.6, 2.36), (2.9, 1.95, 2.66), 'steel_dark')
    cyl((3.07, 2.05, 2.5), (3.07, 2.2, 2.5), .06, 'steel_dark', n=10)
    hose([(hx, yf + .22, hz + .1), (hx, yf + .9, hz + .3), (2.68, 2.85, 2.2), (3.07, 2.6, 2.5), (3.07, 2.2, 2.5)], r=.045, mat='hose')
    col((2.86, 1.5, 2.3), (3.25, 2.25, 2.72))
    # control cabinet with the camera monitor, at the front of the skid facing north
    cabinet((3.05, .25, .34), (3.85, 1.85, .7), 'north', gauges=2, screen=True)
    col((3.05, .25, .32), (3.85, 1.86, .72))
    box((3.3, 1.85, .45), (3.6, 1.93, .6), 'steel_dark')
    # item hatch: the bay opening (front), where a container goes in and comes out
    item_port('HIC_HATCH', (1, 0, 0), 'north')
    if loaded:
        hic(hx, hz, .19)
    return b


# ------------------------------------------------------------------ drum compactor
def compactor(loaded):
    """In-drum compactor for dry active waste: a welded press frame with a barred door round one 208 litre drum, a vertical hydraulic ram and
    platen, its hydraulic power unit, a HEPA-filtered vent unit and a control box. 2 x 2 m, 3 m high."""
    b = Builder('waste_drum_compactor'); use(b)
    b.size = (2, 3, 2); b.controller = (0, 0, 0)
    box((0, 0, 0), (2, .06, 2), 'frame')
    box((.03, .06, .03), (1.97, .068, 1.97), 'steel_dark')
    col((0, 0, 0), (2, .07, 2))
    dx, dz = .5, .5
    # press frame: four columns, base and crosshead
    for x in (.02, .86):
        for z in (.2, .68):
            box((x, .06, z), (x + .12, 2.3, z + .12), 'heater_green')
    box((0, 2.2, .14), (1.0, 2.5, .86), 'heater_green')
    box((0, .06, .14), (1.0, .2, .86), 'heater_green')
    for x in (.14, .86):         # crosshead gussets
        for z in (.2, .8):
            obox((x + (.1 if x < .5 else -.1), 2.1, z + (.03 if z < .5 else -.03)), (1, 0, 0), (0, 1, 0), (0, 0, 1), .1, .1, .012, 'heater_green')
    cyl((dx, .2, dz), (dx, .23, dz), .34, 'steel_dark', n=24)                       # drum locating plate
    # drum infeed: a short roller table from the front face to the door
    for x in (.2, .8):
        box((x - .025, .068, .0), (x + .025, .2, .2), 'frame')
    for z in (.04, .1, .16):
        cyl((.2, .2, z), (.8, .2, z), .028, 'chrome', n=10)
    # guards: sheet at the back, sheet on the lower sides, the loading hatch on the upper west side, mesh on the upper east side and front
    box((.14, .2, .8), (.86, 2.2, .82), 'heater_green')
    for x in (.05, .93):
        box((x, .2, .32), (x + .02, 1.4, .68), 'heater_green')
    box((.03, 1.4, .3), (.07, 2.2, .7), 'steel_dark')                                # hatch frame
    box((.002, 1.44, .33), (.03, 2.16, .67), 'yellow')                               # the waste loading hatch (west)
    for zz in (.4, .6):
        cyl((.016, 2.17, zz - .05), (.016, 2.17, zz + .05), .014, 'bolt', n=6)
    box((.0, 1.52, .44), (.004, 1.56, .56), 'black')
    item_port('WASTE_IN', (0, 1, 0), 'west')
    for i in range(4):
        z = .36 + i * .093
        cyl((.95, 1.4, z), (.95, 2.2, z), .007, 'steel_dark', n=4)
    box((.93, 1.38, .32), (.97, 1.42, .68), 'heater_green')
    # front door: frame with bars, hinges and latch, on the column faces
    for (lo, hi) in (((.14, .22, .17), (.2, 1.4, .2)), ((.8, .22, .17), (.86, 1.4, .2)), ((.14, .22, .17), (.86, .28, .2)), ((.14, 1.34, .17), (.86, 1.4, .2))):
        box(lo, hi, 'steel_dark')
    for i in range(6):
        x = .25 + i * .1
        cyl((x, .28, .185), (x, 1.34, .185), .009, 'steel_dark', n=5)
    for yy in (.45, 1.15):
        cyl((.13, yy - .05, .175), (.13, yy + .05, .175), .016, 'bolt', n=6)
    box((.84, .74, .15), (.9, .88, .2), 'yellow')
    # upper front: fixed mesh, so the ram shows
    for i in range(7):
        x = .2 + i * .1
        cyl((x, 1.42, .2), (x, 2.2, .2), .007, 'steel_dark', n=4)
    box((.14, 1.4, .185), (.86, 1.44, .215), 'heater_green')
    item_port('DRUM_HATCH', (0, 0, 0), 'north')
    # hydraulic cylinder on the crosshead, rod, platen
    cyl((dx, 2.5, dz), (dx, 2.54, dz), .17, 'flange', n=20)
    cyl((dx, 2.54, dz), (dx, 2.9, dz), .12, 'steel', n=20)
    cyl((dx, 2.9, dz), (dx, 2.94, dz), .14, 'flange', n=20)
    for k in range(4):
        x, z = circ(dx, dz, .145, 45 + k * 90)
        cyl((x, 2.5, z), (x, 2.97, z), .012, 'bolt', n=5)
    yp = 1.55
    cyl((dx, yp + .08, dz), (dx, 2.2, dz), .045, 'chrome', n=12)
    cyl((dx, yp + .04, dz), (dx, yp + .12, dz), .09, 'steel_dark', n=14)
    cyl((dx, yp, dz), (dx, yp + .05, dz), .265, 'steel_dark', n=24)
    for k in range(6):
        a = math.radians(k * 60)
        obox((dx + .14 * math.cos(a), yp + .075, dz + .14 * math.sin(a)), (math.cos(a), 0, math.sin(a)), Y, (-math.sin(a), 0, math.cos(a)), .1, .025, .008, 'steel_dark')
    col((0, .06, 0), (1.0, 2.5, 1.0))
    col((dx - .2, 2.5, dz - .2), (dx + .2, 2.97, dz + .2))
    # hydraulic power unit: reservoir, motor and pump, gauge, valve block, hoses to the cylinder
    box((1.14, .068, .22), (1.9, .62, .82), 'steel')
    box((1.12, .62, .2), (1.92, .65, .84), 'steel_dark')
    cyl((1.3, .65, .34), (1.3, .72, .34), .04, 'yellow', n=8)                         # filler breather
    cyl((1.52, .84, .3), (1.52, .84, .7), .13, 'motor_blue', n=18)
    for i in range(4):
        cyl((1.52, .84, .36 + i * .08), (1.52, .84, .38 + i * .08), .143, 'motor_blue', n=18)
    cyl((1.52, .84, .7), (1.52, .84, .76), .115, 'steel_dark', n=16)
    box((1.44, .65, .34), (1.6, .72, .66), 'frame')
    box((1.7, .65, .4), (1.84, .8, .58), 'steel_dark')                                 # valve block
    gauge((1.77, .88, .49), (0, 0, -1), .05)
    cyl((1.77, .8, .49), (1.77, .88, .49), .01, 'bolt', n=5)
    box((1.9, .2, .4), (1.905, .5, .46), 'glass')                                     # level sight strip
    hose([(1.74, .8, .54), (1.74, 1.5, .62), (1.2, 2.6, .62), (dx + .12, 2.6, dz + .04)], r=.018, mat='hose')
    hose([(1.8, .8, .54), (1.8, 1.6, .7), (1.2, 2.86, .7), (dx + .12, 2.86, dz + .06)], r=.018, mat='hose')
    col((1.12, .06, .2), (1.92, 1.0, .84))
    # HEPA vent unit behind the press: flexible duct from the enclosure, filter housing, fan, exhaust stub
    box((.1, .068, 1.2), (.9, .95, 1.9), 'filter_white')
    box((.08, .95, 1.18), (.92, .98, 1.92), 'steel_dark')
    box((.1, .3, 1.9), (.9, .8, 1.905), 'steel_dark')
    for i in range(4):
        box((.16, .36 + i * .1, 1.905), (.84, .4 + i * .1, 1.91), 'filter_white')
    gauge((.3, .78, 1.2), (0, 0, -1), .05)
    pipe([(.5, 1.5, 1.0), (.5, 1.5, 1.25), (.5, .98, 1.5)], .09, 'hose', bend=.18, n=12)
    cyl((.5, 1.5, .98), (.5, 1.5, 1.02), .11, 'steel_dark', n=12)
    cyl((1.05, .5, 1.55), (1.45, .5, 1.55), .2, 'steel', n=18)                         # fan scroll
    cyl((1.45, .5, 1.55), (1.7, .5, 1.55), .1, 'motor_blue', n=14)
    box((1.05, .068, 1.4), (1.7, .3, 1.7), 'frame')
    cyl((.9, .5, 1.55), (1.05, .5, 1.55), .09, 'steel_dark', n=12)
    pipe([(1.25, .68, 1.55), (1.25, 1.25, 1.55)], .08, 'steel', n=12)
    cyl((1.25, 1.25, 1.55), (1.25, 1.28, 1.55), .1, 'steel_dark', n=12)
    col((.08, .06, 1.18), (.92, 1.0, 1.92))
    col((.9, .06, 1.3), (1.72, 1.3, 1.78))
    # control box on a pedestal at the front right, with an emergency stop
    box((1.38, .068, .12), (1.46, 1.0, .2), 'frame')
    cabinet((1.2, 1.0, .1), (1.64, 1.5, .24), 'north', lamps=('lamp_on', 'lamp_off'), gauges=0)
    col((1.2, .06, .05), (1.64, 1.5, .25))
    # signs
    trefoil((.952, 1.1, .5), (1, 0, 0), Y, .26)
    nameplate((.952 + .012, .72, .5), (1, 0, 0), Y, w=.26, h=.16, standoff=.0)
    if loaded:
        drum(dx, dz, .23, s=1.0)
    return b


# ------------------------------------------------------------------ single blocks
def waste_drum():
    b = Builder('waste_drum'); use(b)
    b.size = (1, 1, 1); b.controller = (0, 0, 0); b.single = True
    drum(.5, .5, 0, s=1 / .885)
    col((.15, 0, .15), (.85, 1, .85))
    return b


def high_integrity_container():
    b = Builder('high_integrity_container'); use(b)
    b.size = (2, 2, 2); b.controller = (0, 0, 0)
    hic(1.0, 1.0, 0)
    col_cyl_y(1.0, 1.0, .8, 0, 1.96)
    return b


MODELS = {
    'radwaste_collector_tank': collector_tank,
    'radwaste_filter_demineralizer': filter_demin,
    'radwaste_sample_tank': sample_tank,
    'spent_resin_tank': spent_resin_tank,
    'hic_dewatering_station_empty': lambda: hic_station_model(False),
    'hic_dewatering_station_loaded': lambda: hic_station_model(True),
    'waste_drum_compactor_empty': lambda: compactor(False),
    'waste_drum_compactor_loaded': lambda: compactor(True),
    'waste_drum': waste_drum,
    'high_integrity_container': high_integrity_container,
}
