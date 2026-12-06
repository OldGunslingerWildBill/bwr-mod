"""Feedwater heating: the low-pressure and high-pressure feedwater heaters and the moisture separator reheater.
Authored facing north (the channel / tube-bundle end is the front, z = 0). Sizes and sources: docs/A65-MODELS-SPEC.md."""
import math
from a65kit import *


def _jacket_bands(cx, cy, r, z0, z1, pitch=.92):
    n = max(1, round((z1 - z0) / pitch))
    for i in range(1, n):
        z = z0 + (z1 - z0) * i / n
        cyl((cx, cy, z - .02), (cx, cy, z + .02), r + .008, 'cladding_band', n=40, caps=False)
        # the strap's buckle
        box((cx - .03, cy + r + .004, z - .03), (cx + .03, cy + r + .02, z + .03), 'cladding_band')
    # longitudinal lap seam just off the top
    obox((cx + r * math.sin(.35), cy + r * math.cos(.35), (z0 + z1) / 2), (math.cos(.35), -math.sin(.35), 0), (math.sin(.35), math.cos(.35), 0), (0, 0, 1), .02, .004, (z1 - z0) / 2, 'cladding_band')


def _small_vent(cx, top, z, to_z, y_run):
    """Shell vent: stub up from the jacket, valve, a small line running along the shell top to a capped end."""
    pipe([(cx, top - .02, z), (cx, y_run, z), (cx, y_run, to_z)], .028, 'steel', bend=.07, n=8)
    valve((cx, y_run, (z + to_z) / 2), (0, 0, 1), .03, up=(0, 1, 0), stem=.5)


def heater(hp):
    """A horizontal U-tube feedwater heater. LP: 1.76 m shell (1.9 m over the jacket), 11.5 m long, elliptical channel head.
    HP: 1.86 m shell (2.0 m over the jacket), 10.5 m long, hemispherical channel head on a thick tubesheet forging."""
    b = Builder('hp_feedwater_heater' if hp else 'lp_feedwater_heater'); use(b)
    L = 11 if hp else 12
    b.size = (3, 4, L); b.controller = (1, 0, 4)
    cx, cy = 1.5, 2.5
    rs = 1.0 if hp else .95               # over the jacket
    rc = 1.0 if hp else .90               # channel
    paint = 'heater_blue' if hp else 'heater_green'
    zs = 2.3 if hp else 2.22              # the jacket starts
    zt = L - 1.25 if hp else L - .9       # rear tangent line
    hd = .55 if hp else .5                # rear head depth
    # ---------------- channel
    if hp:
        # hemispherical head (centre z 1.4), short barrel, tubesheet forging
        dome((cx, cy, 1.4), (0, 0, -1), rc, 1.0, paint, n=40, rings=8, flat=False)
        cyl((cx, cy, 1.4), (cx, cy, 1.9), rc, paint, n=40, caps=False)
        cyl((cx, cy, 1.9), (cx, cy, 2.26), 1.09, 'steel', n=40)
        cyl((cx, cy, 1.86), (cx, cy, 1.9), 1.03, 'steel_dark', n=40)
        cyl((cx, cy, 2.26), (cx, cy, 2.32), 1.03, 'steel_dark', n=40)
        manway((cx, cy, .43), (0, 0, -1), r=.3, neck=.1, mat='steel', davit=(0, 1, 0), nb=20)
        for a in (40, 140):       # lifting lugs on the forging
            ang = math.radians(a)
            lifting_lug((cx + 1.09 * math.cos(ang), cy + 1.09 * math.sin(ang), 2.08), (math.cos(ang), math.sin(ang), 0), (0, 0, 1), s=.1)
    else:
        dome((cx, cy, .88), (0, 0, -1), rc, .52, paint, n=40, rings=7, flat=False)
        cyl((cx, cy, .88), (cx, cy, 1.94), rc, paint, n=40, caps=False)
        # body flange pair with the tubesheet clamped between
        ring((cx, cy, 1.94), (cx, cy, 2.02), 1.04, rc - .02, 'flange', 40)
        cyl((cx, cy, 2.02), (cx, cy, 2.1), .99, 'steel_dark', n=40)
        ring((cx, cy, 2.1), (cx, cy, 2.18), 1.04, rc - .02, 'flange', 40)
        bolts((cx, cy, 1.94), (0, 0, -1), .985, 40, size=.02, length=.035)
        bolts((cx, cy, 2.18), (0, 0, 1), .985, 40, size=.02, length=.035)
        for i in range(40):
            a = i * math.tau / 40
            p = (cx + .985 * math.cos(a), cy + .985 * math.sin(a))
            cyl((p[0], p[1], 2.02), (p[0], p[1], 2.1), .012, 'bolt', n=5)
        manway((cx, cy, .37), (0, 0, -1), r=.26, neck=.1, mat='steel', davit=(0, 1, 0))
        # pass partition cover vent and drain on the channel
        cyl((cx, cy + rc - .02, 1.0), (cx, cy + rc + .1, 1.0), .03, 'steel', n=8)
        valve((cx, cy + rc + .14, 1.0), (0, 1, 0), .03, up=(0, 0, -1), stem=.4)
    # channel vent and drain stubs
    cyl((cx, cy - rc + .02, 1.3), (cx, cy - rc - .12, 1.3), .035, 'steel', n=8)
    valve((cx, cy - rc - .17, 1.3), (0, 1, 0), .035, up=(0, 0, -1), stem=.4)
    cyl((cx, cy - rc - .22, 1.3), (cx, cy - rc - .3, 1.3), .03, 'steel_dark', n=8)
    # ---------------- feedwater nozzles, opposed on the channel at z 1.5
    rn = .27 if hp else .245
    for s, role, cell, face in ((-1, 'FEEDWATER_IN', (0, 2, 1), 'west'), (1, 'FEEDWATER_OUT', (2, 2, 1), 'east')):
        xw = cx + s * (rc - .04)
        xe = 0 if s < 0 else 3
        nozzle((xw, cy, 1.5), (s, 0, 0), abs(xe - xw) - .11, rn, mat=paint, pad=True, taper=.14 if hp else .0)
        water_port(role, cell, face, (xe, cy, 1.5))
        col((min(xw, xe), cy - .33, 1.17), (max(xw, xe), cy + .33, 1.83))
        # thermowell and test connection on the neck
        gx = (xw + xe) / 2 + s * .05
        cyl((gx, cy + rn - .01, 1.5), (gx, cy + rn + .09, 1.5), .014, 'bolt', n=6)
        gauge((gx, cy + rn + .17, 1.5), (0, 0, -1), .06) if s < 0 else None
        cyl((gx, cy + rn + .09, 1.5), (gx, cy + rn + .17, 1.5), .014, 'bolt', n=6) if s < 0 else None
    # ---------------- shell under its aluminium jacket
    hshell(cx, cy, zs, zt, rs, 'cladding', n=40, back=hd)
    cyl((cx, cy, zs - .012), (cx, cy, zs), rs, 'cladding_band', n=40)     # the jacket's end cap ring at the tubesheet
    _jacket_bands(cx, cy, rs, zs, zt)
    cyl((cx, cy, zt - .02), (cx, cy, zt + .02), rs + .008, 'cladding_band', n=40, caps=False)
    # gores on the rear head jacket
    for k in range(8):
        a = k * math.tau / 8
        pts = []
        for j in range(7):
            th = j / 6 * math.pi / 2 * .96
            rad, off = (rs + .004) * math.cos(th), (hd + .004) * math.sin(th)
            pts.append((cx + rad * math.cos(a), cy + rad * math.sin(a), zt + off))
        sweep(pts, .008, 'cladding_band', n=4, caps=False)
    col_cyl_z(cx, cy, 1.09 if hp else 1.04, .12, zt + hd)
    # ---------------- extraction steam inlet (top), with its lagged neck and impingement dome pad
    z = 3.5 if hp else 5.5
    cyl((cx, cy + rs - .06, z), (cx, 3.6, z), .44, 'cladding', n=24, r2=.31)
    cyl((cx, 3.6, z), (cx, 3.86, z), .31, 'cladding', n=24)
    cyl((cx, 3.6, z), (cx, 3.63, z), .32, 'cladding_band', n=24, caps=False)
    cyl((cx, 3.84, z), (cx, 3.88, z), .33, 'cladding_band', n=24)
    steam_port('EXTRACTION_STEAM_IN', (1, 3, int(z)), 'up', (cx, 4.0, z))
    col((cx - .42, 3.4, z - .42), (cx + .42, 4.0, z + .42))
    # ---------------- drain outlet: bottom of the drain cooling zone, down and out to the west at floor level
    zd = 3.5
    pipe([(cx, cy - rs + .04, zd), (cx, .5, zd), (.12, .5, zd)], .2, 'steel', bend=.34, n=18)
    cyl((cx, cy - rs - .04, zd), (cx, cy - rs + .02, zd), .29, 'cladding_band', n=18)
    steam_port('DRAIN_OUT', (0, 0, 3), 'west', (0, .5, zd))
    col((cx - .22, .28, zd - .22), (cx + .22, cy - rs + .1, zd + .22))
    col((0, .2, zd - .32), (cx + .22, .82, zd + .32))
    # ---------------- cascaded drain inlet from the next higher heater: east side, with a flash chamber pad
    zi = 7.5 if hp else 8.5
    nozzle((cx + rs - .04, cy, zi), (1, 0, 0), 3 - (cx + rs - .04) - .11, .235, mat='steel', pad=False)
    cyl((cx + rs - .02, cy, zi), (cx + rs + .03, cy, zi), .33, 'cladding_band', n=18)
    steam_port('DRAIN_IN', (2, 2, int(zi)), 'east', (3, cy, zi))
    col((cx + .5, cy - .33, zi - .33), (3, cy + .33, zi + .33))
    # ---------------- relief valve(s) on the shell top
    for zr in ((6.2, 6.75) if hp else (7.2,)):
        tip = relief_valve((cx, cy + rs - .01, zr), up=(0, 1, 0), out=(1, 0, 0), s=.85 if hp else .86)
        pipe([tip, (tip.x + .18, tip.y, tip.z), (tip.x + .18, tip.y - .5, tip.z)], .05, 'steel', bend=.09, n=8)
    col((cx - .2, cy + rs - .05, (6.0 if hp else 7.0)), (cx + .55, 3.98, (6.95 if hp else 7.4)))
    # ---------------- vents: startup and continuous, to a small header along the top
    _small_vent(cx - .35 * 0, cy + rs, (4.6 if hp else 3.0), (5.4 if hp else 3.9), cy + rs + .17)
    _small_vent(cx, cy + rs, zt - .5, zt - 1.4, cy + rs + .17)
    for zz in ((5.0,) if hp else (3.45,)):
        col((cx - .12, cy + rs - .02, zz - .5), (cx + .12, cy + rs + .4, zz + .5))
    col((cx - .12, cy + rs - .02, zt - 1.5), (cx + .12, cy + rs + .4, zt - .4))
    # pressure gauge and temperature well on the shell
    zg = 8.6 if hp else 9.6
    cyl((cx - .25, cy + math.sqrt(rs * rs - .0625) - .02, zg), (cx - .25, cy + rs + .14, zg), .014, 'bolt', n=6)
    gauge((cx - .25, cy + rs + .2, zg), (-1, 0, 0), .075)
    cyl((cx - .25, cy + rs + .12, zg), (cx - .25, cy + rs + .2, zg), .014, 'bolt', n=6)
    cyl((cx + .3, cy + math.sqrt(rs * rs - .09) - .02, zg), (cx + .3, cy + rs + .1, zg), .02, 'steel', n=6)
    cyl((cx + .3, cy + rs + .1, zg), (cx + .3, cy + rs + .16, zg), .04, 'steel_dark', n=8)
    # ---------------- level instruments on the west side at the drain cooler end
    zl = 2.72 if hp else 2.75
    for (zz, dual) in ((zl, True), (zl + (6.6 if hp else 7.3), False)):
        ang_t, ang_b = math.radians(28), math.radians(-52)
        x_t = cx - rs * math.cos(ang_t); x_b = cx - rs * math.cos(ang_b)
        xo = .22
        top, bot = (x_t, cy + rs * math.sin(ang_t), zz), (x_b, cy + rs * math.sin(ang_b), zz)
        # connections run out to a common vertical line at x = xo
        for p in (top, bot):
            cyl((p[0] + .03, p[1], p[2]), (xo, p[1], p[2]), .028, 'steel', n=8)
            m = ((p[0] + xo) / 2, p[1], p[2])
            cyl((m[0] - .045, m[1], m[2]), (m[0] + .045, m[1], m[2]), .045, 'steel_dark', n=8)
            cyl(m, (m[0], m[1], m[2] - .09), .014, 'bolt', n=5)
            handwheel((m[0], m[1], m[2] - .09), (0, 0, -1), .05)
        cyl((xo, bot[1] - .12, zz), (xo, top[1] + .12, zz), .05, 'stainless', n=10)
        cyl((xo, top[1] + .12, zz), (xo, top[1] + .15, zz), .075, 'flange', n=10)
        cyl((xo, bot[1] - .15, zz), (xo, bot[1] - .12, zz), .075, 'flange', n=10)
        cyl((xo, bot[1] - .24, zz), (xo, bot[1] - .15, zz), .02, 'steel_dark', n=6)
        # magnetic gauge beside the column, facing west
        hh = (top[1] - bot[1]) / 2
        ym = (top[1] + bot[1]) / 2
        box((xo - .04, ym - hh, zz + .06), (xo + .04, ym + hh, zz + .115), 'black')
        box((xo - .045, ym - hh + .03, zz + .066), (xo - .04, ym + hh - .03, zz + .109), 'lagging')
        box((xo - .048, ym - .1, zz + .064), (xo - .044, ym - .06, zz + .111), 'valve_red')
        if dual:
            cyl((xo, top[1] + .15, zz), (xo, top[1] + .22, zz), .03, 'steel_dark', n=8)
            cyl((xo, top[1] + .22, zz), (xo, top[1] + .33, zz), .065, 'motor_blue', n=12)
            # level switch chambers on a second line
            for yy in (ym + .25, ym - .2):
                cyl((xo, yy, zz - .0), (xo, yy, zz - .16), .022, 'steel', n=6)
                cyl((xo, yy - .07, zz - .22), (xo, yy + .07, zz - .22), .06, 'steel_dark', n=10)
                cyl((xo, yy + .07, zz - .22), (xo, yy + .13, zz - .22), .04, 'motor_blue', n=8)
        col((xo - .09, bot[1] - .25, zz - .3), (cx - .5, top[1] + .35, zz + .14))
    # ---------------- blank data plate, west side
    zn = 5.2 if hp else 6.3
    nameplate((cx - rs - .075, cy + .1, zn), (-1, 0, 0), (0, 1, 0), w=.44, h=.28, standoff=.07)
    # ---------------- supports: concrete piers, a fixed and a sliding steel saddle
    for i, zz in enumerate((4.5, 8.5 if hp else 9.5)):
        pier(.45, 2.55, zz - .34, zz + .34, .95)
        box((.38, .95, zz - .3), (2.62, 1.0, zz + .3), 'steel_dark')       # sole plate
        support_saddle(cx, cy, zz, rs, 1.0, half=.86 if hp else .8, thick=.06 if hp else .05, ribs=4 if hp else 3, wrap_w=.4 if hp else .34)
        col((cx - .95, .95, zz - .25), (cx + .95, cy - .6, zz + .25))
        if i == 1:      # sliding end: slotted holes shown as bright slide plate
            box((.4, 1.0, zz - .28), (2.6, 1.012, zz + .28), 'chrome')
    # ---------------- lifting lugs / trunnions on the shell
    for zz in (zs + .8, zt - .6):
        for s in (-1, 1):
            ang = math.radians(90 - s * 38)
            lifting_lug((cx + (rs + .0) * math.cos(ang), cy + rs * math.sin(ang), zz), (math.cos(ang), math.sin(ang), 0), (0, 0, 1), s=.11)
    # ---------------- shell drain valve under the rear, and the earthing lug
    cyl((cx, cy - rs + .02, zt - .3), (cx, cy - rs - .1, zt - .3), .03, 'steel', n=8)
    valve((cx, cy - rs - .15, zt - .3), (0, 1, 0), .03, up=(1, 0, 0), stem=.4)
    cyl((cx, cy - rs - .2, zt - .3), (cx, cy - rs - .27, zt - .3), .026, 'steel_dark', n=8)
    return b


def lp_heater():
    return heater(False)


def hp_heater():
    return heater(True)


def msr():
    """Moisture separator reheater: horizontal vessel, 3.74 m shell (3.9 m over the jacket), 18.8 m over the heads (19.6 m with the bundle headers).
    Two-stage reheater: the two tube bundle headers come through the front head. Cold reheat in at the bottom (two cross-under nozzles, brought
    out to the west at floor level), hot reheat out of the top (two nozzles), separator and reheater drain tanks under the shell."""
    b = Builder('moisture_separator_reheater'); use(b)
    b.size = (5, 6, 20); b.controller = (2, 0, 3)
    cx, cy, r = 2.5, 3.5, 1.95
    z0, z1, hd = 1.55, 18.55, .9
    hshell(cx, cy, z0, z1, r, 'cladding', n=56, front=hd, back=hd)
    _jacket_bands(cx, cy, r, z0, z1, pitch=1.2)
    for zz in (z0, z1):
        cyl((cx, cy, zz - .025), (cx, cy, zz + .025), r + .01, 'cladding_band', n=56, caps=False)
    for zt, sgn in ((z0, -1), (z1, 1)):       # gores on the head jackets
        for k in range(12):
            a = k * math.tau / 12
            pts = []
            for j in range(8):
                th = j / 7 * math.pi / 2 * .97
                rad, off = (r + .004) * math.cos(th), (hd + .004) * math.sin(th)
                pts.append((cx + rad * math.cos(a), cy + rad * math.sin(a), zt + sgn * off))
            sweep(pts, .01, 'cladding_band', n=4, caps=False)
    col_cyl_z(cx, cy, r + .01, z0 - hd, z1 + hd)
    # ---------------- reheater tube bundle headers through the front head: first stage (extraction steam) below, second stage (main steam) above
    for (yy, role, cell) in ((2.5, 'HEATING_STEAM_1_IN', (2, 2, 0)), (4.5, 'HEATING_STEAM_2_IN', (2, 4, 0))):
        cyl((cx, yy, .52), (cx, yy, 1.25), .46, 'heater_blue', n=28, caps=False)
        dome((cx, yy, .52), (0, 0, -1), .46, .2, 'heater_blue', n=28, rings=4)
        ring((cx, yy, .86), (cx, yy, .96), .56, .44, 'flange', 28)
        bolts((cx, yy, .86), (0, 0, -1), .51, 24, size=.018, length=.03)
        bolts((cx, yy, .96), (0, 0, 1), .51, 24, size=.018, length=.03)
        cyl((cx, yy, .1), (cx, yy, .36), .24, 'steel', n=20)
        steam_port(role, cell, 'north', (cx, yy, 0.0))
        col((cx - .56, yy - .5, 0), (cx + .56, yy + .5, 1.3))
        # condensate outlet of the bundle header and its vent
        s = -1 if yy < cy else 1
        cyl((cx + .43, yy, .68), (cx + .62, yy, .68), .03, 'steel', n=8)
        gauge((cx + .62, yy + .1, .68), (0, 0, -1), .06)
        cyl((cx + .62, yy, .68), (cx + .62, yy + .1, .68), .014, 'bolt', n=6)
    # header drains to the reheater drain tank (east, under the front of the shell)
    tx, ty = 3.9, .82
    hshell(tx, ty, 1.7, 3.3, .4, 'cladding', n=24, front=.14, back=.14)
    for zz in (2.0, 3.0):
        box((tx - .3, 0, zz - .06), (tx + .3, ty - .25, zz + .06), 'frame')
        box((tx - .36, 0, zz - .14), (tx + .36, .04, zz + .14), 'frame')
    for zz in (2.05, 2.5, 2.95):
        cyl((tx, ty, zz - .015), (tx, ty, zz + .015), .406, 'cladding_band', n=24, caps=False)
    col_cyl_z(tx, ty, .41, 1.56, 3.44)
    col((tx - .36, 0, 1.9), (tx + .36, .5, 3.1))
    for yy, xx in ((2.5, 3.02), (4.5, 3.3)):
        pipe([(cx + .2, yy - .4, .78), (cx + .2, yy - .62, .78), (xx + .2, yy - .62, .78), (xx + .2, 1.6, .78), (xx + .2, 1.6, 1.95), (tx - .05 + (xx - 3.02) * .5, 1.6, 1.95), (tx - .05 + (xx - 3.02) * .5, ty + .36, 1.95)] if yy > 3 else
             [(cx + .2, yy - .4, .78), (cx + .2, 1.75, .78), (xx + .3, 1.75, .78), (xx + .3, 1.75, 2.35), (tx - .12, 1.75, 2.35), (tx - .12, ty + .36, 2.35)],
             .06, 'cladding', bend=.12, n=10)
    col((3.0, 1.2, .6), (4.2, 3.95, 1.0))
    col((3.2, 1.2, .9), (4.2, 1.9, 2.5))
    level_column((tx + .4, ty + .2, 2.9), (tx + .4, ty - .2, 2.9), .2, (1, 0, 0))
    pipe([(tx, ty - .38, 2.5), (tx, .5, 2.5), (4.88, .5, 2.5)], .2, 'steel', bend=.3, n=16)
    steam_port('REHEATER_DRAIN_OUT', (4, 0, 2), 'east', (5.0, .5, 2.5))
    col((tx - .2, .28, 2.18), (5.0, .82, 2.82))
    # ---------------- cold reheat (cross-under) inlets: bottom of the shell, elbows out to the west at floor level
    for zz in (5.5, 14.5):
        cyl((cx, cy - r + .05, zz), (cx, cy - r - .22, zz), .58, 'cladding', n=28, r2=.4)
        pipe([(cx, cy - r - .2, zz), (cx, .5, zz), (.55, .5, zz)], .4, 'cladding', bend=.62, n=24, seg=7)
        cyl((.5, .5, zz), (.56, .5, zz), .41, 'cladding_band', n=24)
        cyl((cx, cy - r - .23, zz), (cx, cy - r - .19, zz), .41, 'cladding_band', n=24, caps=False)
        cyl((.13, .5, zz), (.52, .5, zz), .3, 'steel', n=20)
        steam_port('COLD_REHEAT_IN_%d' % (1 if zz < 10 else 2), (0, 0, int(zz)), 'west', (0, .5, zz))
        col((0, .08, zz - .42), (cx + .42, .92, zz + .42))
        col((cx - .6, .08, zz - .6), (cx + .6, cy - r + .1, zz + .6))
    # ---------------- hot reheat outlets on top
    for zz in (5.5, 14.5):
        cyl((cx, cy + r - .05, zz), (cx, 5.68, zz), .6, 'cladding', n=28, r2=.4)
        cyl((cx, 5.68, zz), (cx, 5.86, zz), .4, 'cladding', n=28)
        cyl((cx, 5.84, zz), (cx, 5.88, zz), .41, 'cladding_band', n=28)
        cyl((cx, 5.67, zz), (cx, 5.7, zz), .41, 'cladding_band', n=28, caps=False)
        steam_port('HOT_REHEAT_OUT_%d' % (1 if zz < 10 else 2), (2, 5, int(zz)), 'up', (cx, 6.0, zz))
        col((cx - .5, 5.3, zz - .5), (cx + .5, 6.0, zz + .5))
    # ---------------- moisture separator drains: bottom nozzles to a header, down to the separator drain tank (east side, mid length)
    sx, sy = 3.95, .85
    hshell(sx, sy, 11.2, 13.8, .45, 'cladding', n=24, front=.16, back=.16)
    for zz in (11.6, 13.4):
        box((sx - .34, 0, zz - .07), (sx + .34, sy - .28, zz + .07), 'frame')
        box((sx - .4, 0, zz - .16), (sx + .4, .04, zz + .16), 'frame')
    for zz in (11.7, 12.5, 13.3):
        cyl((sx, sy, zz - .015), (sx, sy, zz + .015), .456, 'cladding_band', n=24, caps=False)
    col_cyl_z(sx, sy, .46, 11.04, 13.96)
    col((sx - .4, 0, 11.5), (sx + .4, .5, 13.5))
    hx = cx + .95
    hy = cy - math.sqrt(r * r - .95 * .95) - .22
    pipe([(hx, hy, 7.6), (hx, hy, 12.1), (sx, hy, 12.1), (sx, sy + .4, 12.1)], .1, 'cladding', bend=.2, n=12)
    pipe([(hx, hy, 17.2), (hx, hy, 13.1), (sx, hy, 13.1), (sx, sy + .4, 13.1)], .1, 'cladding', bend=.2, n=12)
    for zz in (7.6, 9.4, 11.0, 15.4, 17.2):
        cyl((hx, hy, zz), (hx, hy + .3, zz), .08, 'cladding', n=10)
    col((hx - .12, hy - .12, 7.5), (hx + .12, hy + .3, 17.3))
    col((hx - .12, sy + .3, 11.95), (sx + .12, hy + .12, 13.25))
    level_column((sx + .45, sy + .25, 13.2), (sx + .45, sy - .22, 13.2), .2, (1, 0, 0))
    transmitter((sx + .3, sy + .34, 11.6), (0, 1, 0), up=(0, 0, 1))
    pipe([(sx, sy - .3, 12.5), (sx, .5, 12.5), (4.88, .5, 12.5)], .2, 'steel', bend=.22, n=16)
    steam_port('SEPARATOR_DRAIN_OUT', (4, 0, 12), 'east', (5.0, .5, 12.5))
    col((sx - .2, .28, 12.18), (5.0, .82, 12.82))
    # ---------------- supports: three concrete piers with steel saddles (the middle one fixed)
    for i, zz in enumerate((4.0, 10.0, 16.0)):
        pier(.75, 4.25, zz - .42, zz + .42, 1.05)
        box((.68, 1.05, zz - .36), (4.32, 1.1, zz + .36), 'steel_dark')
        support_saddle(cx, cy, zz, r, 1.1, half=1.5, thick=.07, ribs=5, wrap=(205, 335), wrap_w=.5)
        col((cx - 1.6, 1.05, zz - .3), (cx + 1.6, cy - 1.2, zz + .3))
        if i != 1:
            box((.7, 1.1, zz - .34), (4.3, 1.112, zz + .34), 'chrome')
    # ---------------- manways (west side, with an access platform and ladder at the first), rear head inspection opening
    for zz in (8.0, 17.0):
        manway((cx - r + .03, cy, zz), (-1, 0, 0), r=.3, neck=.2, mat='steel', davit=(0, 1, 0), nb=20)
        col((.14, cy - .45, zz - .45), (cx - r + .2, cy + .7, zz + .45))
    manway((cx + r - .03, cy, 10.2), (1, 0, 0), r=.3, neck=.2, mat='steel', davit=(0, 1, 0), nb=20)
    col((cx + r - .2, cy - .45, 9.75), (4.86, cy + .7, 10.65))
    manway((cx, cy, z1 + hd - .03), (0, 0, 1), r=.28, neck=.12, mat='steel', davit=(0, 1, 0), nb=18)
    col((cx - .4, cy - .4, z1 + hd - .1), (cx + .45, cy + .6, 19.9))
    grating((.03, 2.55, 7.2), (.62, 2.65, 8.8))
    rail((.05, 2.65, 7.2), (.05, 2.65, 8.8), h=1.0)
    rail((.05, 2.65, 8.8), (.6, 2.65, 8.8), h=1.0, toe=False)
    for zz in (7.3, 8.7):
        box((.06, 0, zz - .04), (.14, 2.55, zz + .04), 'frame')
        box((.14, 2.45, zz - .03), (.62, 2.55, zz + .03), 'frame')
        col((.04, 0, zz - .06), (.16, 2.55, zz + .06))
    col((.03, 2.5, 7.15), (.64, 2.68, 8.85))
    col((.03, 2.6, 7.18), (.09, 3.68, 8.82))
    ladder_y(.33, 7.14, .0, 3.55, width=.44, cage=False)
    col((.08, 0, 7.08), (.58, 3.55, 7.2))
    # ---------------- relief valves on top, vents, instruments
    for zz in (2.9, 10.0, 17.3):
        tip = relief_valve((cx - .45, cy + math.sqrt(r * r - .45 * .45) - .02, zz), up=(0, 1, 0), out=(-1, 0, 0), s=.95)
        pipe([tip, (tip.x - .2, tip.y, tip.z), (tip.x - .2, tip.y - .45, tip.z)], .055, 'steel', bend=.1, n=8)
        col((cx - 1.0, cy + r - .2, zz - .2), (cx - .2, 5.95, zz + .2))
    for zz in (8.2, 12.2):
        cyl((cx + .4, cy + r - .06, zz), (cx + .4, cy + r + .12, zz), .03, 'steel', n=8)
        gauge((cx + .4, cy + r + .2, zz), (1, 0, 0), .08)
        cyl((cx + .4, cy + r + .1, zz), (cx + .4, cy + r + .2, zz), .014, 'bolt', n=6)
    _small_vent(cx, cy + r, 11.0, 12.6, cy + r + .2)
    col((cx - .15, cy + r - .02, 10.9), (cx + .55, cy + r + .42, 12.7))
    transmitter((cx - r * math.cos(.5) - .0, cy + r * math.sin(.5), 4.2), (-math.cos(.5), math.sin(.5), 0), up=(0, 0, 1))
    transmitter((cx - r * math.cos(.5) - .0, cy + r * math.sin(.5), 12.9), (-math.cos(.5), math.sin(.5), 0), up=(0, 0, 1))
    # shell level column (separator sump), west side
    # ---------------- local instrument rack on the west side by the front pier: stand, three transmitters, junction box, impulse lines to the shell
    box((.12, 0, 2.3), (.2, 1.5, 2.38), 'frame'); box((.12, 0, 3.1), (.2, 1.5, 3.18), 'frame')
    box((.1, 1.0, 2.3), (.22, 1.08, 3.18), 'frame'); box((.1, 1.42, 2.3), (.22, 1.5, 3.18), 'frame')
    box((.06, 0, 2.24), (.26, .03, 2.44), 'frame'); box((.06, 0, 3.04), (.26, .03, 3.24), 'frame')
    for k, zz in enumerate((2.5, 2.74, 2.98)):
        cyl((.16, 1.08, zz), (.16, 1.2, zz), .02, 'steel_dark', n=6)
        cyl((.09, 1.26, zz), (.23, 1.26, zz), .06, 'motor_blue', n=12)
        cyl((.16, 1.2, zz), (.16, 1.26, zz), .035, 'steel_dark', n=8)
        sweep([(.16, 1.32, zz), (.16, 1.9, zz), (.5, 2.3 + k * .05, zz), (cx - math.sqrt(r * r - (1.2 - k * .05) ** 2) + .02, 2.3 + k * .05, zz)], .012, 'stainless_dark', n=5)
    box((.1, .5, 2.55), (.24, .86, 2.95), 'panel_grey')
    cyl((.17, .86, 2.75), (.17, 1.0, 2.75), .015, 'steel', n=6)
    col((.06, 0, 2.24), (.6, 2.5, 3.24))
    # ---------------- blank data plate, lifting trunnions
    nameplate((cx - r - .08, cy + .1, 6.6), (-1, 0, 0), (0, 1, 0), w=.5, h=.32, standoff=.075)
    for zz in (4.3, 15.7):
        for s in (-1, 1):
            cyl((cx + s * (r - .04), cy + .0, zz), (cx + s * (r + .22), cy, zz), .16, 'steel', n=16)
            cyl((cx + s * (r + .22), cy, zz), (cx + s * (r + .26), cy, zz), .22, 'steel_dark', n=16)
            cyl((cx + s * (r - .01), cy, zz), (cx + s * (r + .03), cy, zz), .27, 'cladding_band', n=16)
            col((cx + s * r - .3, cy - .25, zz - .25), (cx + s * r + .3, cy + .25, zz + .25))
    return b


MODELS = {'lp_feedwater_heater': lp_heater, 'hp_feedwater_heater': hp_heater, 'moisture_separator_reheater': msr}
