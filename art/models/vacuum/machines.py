"""The four machines, authored facing north (front, discharge side, at z = 0). See docs/A63-FUEL-OFFGAS-DESIGN.md section 8 for the dimensions and sources."""
import math
from kit import *



def ejector(x, y, z_in, z_out, r_chest, r_max, chest_len, mat_body='ejector_steel', steam_up=True, drop_to=None, drop_x=None):
    """One ejector element on a horizontal axis, flowing toward -z: suction connection and flange at z_in, steam chest, suction chamber,
    converging cone, throat, long diverging diffuser, discharge flange at z_out and (optionally) a 90 degree discharge neck dropping to drop_to."""
    L = z_in - z_out
    z = z_in
    # suction connection flange
    cyl((x, y, z + .02), (x, y, z - .06), r_chest * .8, 'flange', n=18)
    ring((x, y, z + .06), (x, y, z - .02), r_chest * 1.3, r_chest * .8, 'flange', 18)
    # steam chest: the nozzle block with the motive steam inlet flange on top
    cyl((x, y, z - .06), (x, y, z - chest_len), r_chest, mat_body, n=20)
    cyl((x, y + r_chest * .9, z - chest_len * .5), (x, y + r_chest + .22, z - chest_len * .5), r_chest * .38, 'steam_pipe', n=14)
    ring((x, y + r_chest + .22, z - chest_len * .5), (x, y + r_chest + .3, z - chest_len * .5), r_chest * .66, r_chest * .38, 'flange', 16)
    cyl((x, y, z - chest_len), (x, y, z - chest_len - .05), r_chest * 1.25, 'flange', n=20)
    # suction chamber, converging cone, throat, diffuser
    z1 = z - chest_len - .05
    cyl((x, y, z1), (x, y, z1 - .35 * L), r_max * .85, mat_body, n=20)
    z2 = z1 - .35 * L
    cyl((x, y, z2), (x, y, z2 - .12 * L), r_max * .85, mat_body, n=20, r2=r_max * .45)
    z3 = z2 - .12 * L
    cyl((x, y, z3), (x, y, z3 - .08 * L), r_max * .45, mat_body, n=16)
    z4 = z3 - .08 * L
    cyl((x, y, z4), (x, y, z_out + .08), r_max * .45, mat_body, n=18, r2=r_max)
    for t in (.2, .45, .7):   # stiffening bands on the diffuser
        zz = z4 + (z_out + .08 - z4) * t
        rr = r_max * .45 + (r_max - r_max * .45) * t + .015
        cyl((x, y, zz), (x, y, zz - .04), rr, 'flange', n=18)
    flange((x, y, z_out), (0, 0, -1), r_max * 1.35, r_max * .9, .07, 8)


def sjae():
    b = Builder('sjae'); use(b)
    b.size = (4, 4, 10); b.controller = (1, 0, 5)
    # ---- skid and plinth: two longitudinal channels, cross members, drip pan
    for x0 in (.12, 3.62):
        box((x0, 0, .12), (x0 + .26, .25, 9.88), 'frame')
    for z in [.15 + i * 1.18 for i in range(9)]:
        box((.12, .05, z), (3.88, .22, z + .16), 'frame')
    box((.38, .02, .2), (3.62, .06, 9.8), 'drain')
    b.col((.1, 0, .1), (3.9, .25, 9.9))
    # ---- inter-condenser: horizontal shell and tube, water box at the suction end, ellipsoidal heads
    cx, cy, r = 1.5, 1.5, .70
    cyl((cx, cy, 2.8), (cx, cy, 8.0), r, 'shell_grey', n=32, caps=False)
    dome((cx, cy, 2.8), (0, 0, -1), r, .24, 'shell_grey', n=32)
    ring((cx, cy, 8.0), (cx, cy, 8.1), r + .07, r - .01, 'flange', 32)
    bolts((cx, cy, 8.1), (0, 0, 1), r + .03, 28, size=.025, length=.05)
    cyl((cx, cy, 8.1), (cx, cy, 9.0), r + .01, 'shell_blue', n=32, caps=False)
    dome((cx, cy, 9.0), (0, 0, 1), r + .01, .24, 'shell_blue', n=32)
    for z in (4.2, 6.4):  # lagging and stiffening rings
        cyl((cx, cy, z), (cx, cy, z + .06), r + .035, 'flange', n=32, caps=False)
    for z in (3.5, 7.4):
        saddle(cx - .62, cx + .62, z, .25, cy - .45, thick=.16)
        cyl((cx, cy, z - .08), (cx, cy, z + .08), r + .02, 'frame', n=32)
        box((cx - .70, .25, z - .1), (cx + .70, .30, z + .1), 'frame')
    b.col((.8, .25, 2.55), (2.2, 2.2, 9.25))
    # water box nozzles (cooling condensate in and out) on the west side, ending in blind flanges
    for y, tag in ((1.05, 'in'), (1.95, 'out')):
        pipe([(cx - r + .02, y, 8.55), (.62, y, 8.55)], .12, 'water_pipe', n=14, caps=False)
        flange((.62, y, 8.55), (-1, 0, 0), .2, .0, .06, 6)
        cyl((.62, y, 8.55), (.6, y, 8.55), .2, 'flange', n=14)
    # relief valve on the shell top: nozzle, body, spring bonnet, discharge elbow
    cyl((cx, cy + r - .02, 6.0), (cx, 2.5, 6.0), .1, 'ejector_steel', n=12)
    cyl((cx, 2.5, 6.0), (cx, 2.72, 6.0), .13, 'ejector_steel', n=12)
    cyl((cx, 2.72, 6.0), (cx, 3.0, 6.0), .09, 'valve_red', n=12)
    cyl((cx, 3.0, 6.0), (cx, 3.08, 6.0), .11, 'flange', n=12)
    pipe([(cx + .1, 2.6, 6.0), (cx + .3, 2.6, 6.0), (cx + .3, 2.95, 6.0)], .05, 'ejector_steel', bend=.1, n=10)
    gauge((cx, 2.2 + .02, 7.1), (0, 1, 0), .09)
    gauge((cx, 2.2 + .02, 3.0), (0, 1, 0), .09)
    # ---- after-condenser
    ax, ay, ar = 3.5, 1.5, .45
    cyl((ax, ay, .8), (ax, ay, 4.5), ar, 'shell_grey', n=28, caps=False)
    dome((ax, ay, .8), (0, 0, -1), ar, .18, 'shell_grey', n=28)
    ring((ax, ay, 4.5), (ax, ay, 4.58), ar + .045, ar - .01, 'flange', 28)
    cyl((ax, ay, 4.58), (ax, ay, 5.3), ar + .01, 'shell_blue', n=28, caps=False)
    dome((ax, ay, 5.3), (0, 0, 1), ar + .01, .18, 'shell_blue', n=28)
    bolts((ax, ay, 4.58), (0, 0, 1), ar + .02, 22, size=.02, length=.045)
    for z in (1.5, 4.0):
        saddle(ax - .4, ax + .4, z, .25, ay - .3, thick=.14)
        cyl((ax, ay, z - .07), (ax, ay, z + .07), ar + .02, 'frame', n=28)
    b.col((3.05, .25, .6), (3.95, 1.95, 5.5))
    for z, tag in ((4.85, 0), (5.05, 1)):   # cooling water stubs downward from the water box
        pipe([(ax + (-.12 if tag == 0 else .12), ay - ar + .02, z), (ax + (-.12 if tag == 0 else .12), .62, z)], .075, 'water_pipe', n=12, caps=False)
        cyl((ax + (-.12 if tag == 0 else .12), .62, z), (ax + (-.12 if tag == 0 else .12), .56, z), .13, 'flange', n=12)
    # ---- discharge port: front face, after-condenser outlet pipe to the flange at (3.5, 1.5, 0)
    air_port('SJAE_DISCHARGE', (3, 1, 0), 'north', (3.5, 1.5, 0.0))
    cyl((3.5, 1.5, .0), (3.5, 1.5, .84), .25, 'air_pipe', n=20)
    b.col((3.25, 1.25, 0), (3.75, 1.75, .82))
    # ---- twin first-stage ejectors on the intercondenser (flow north), second-stage twins on the after-condenser
    def stage(xs, y, z_in, z_out, rc, rm, cl, drop_y, label):
        for x in xs:
            ejector(x, y, z_in, z_out, rc, rm, cl, steam_up=True)
            # discharge neck: a 90 degree elbow dropping onto the condenser shell
            pipe([(x, y, z_out + .02), (x, y, z_out - .22), (x, drop_y, z_out - .22)], rm * .95, 'ejector_steel', bend=.22, n=16)
            flange((x, drop_y + .0, z_out - .22), (0, -1, 0), rm * 1.4, rm * .8, .06, 8)
    stage((1.12, 1.88), 2.62, 9.4, 5.9, .18, .24, .42, 2.08, 'first')
    stage((3.2, 3.76), 2.5, 4.1, 1.6, .14, .17, .36, 1.84, 'second')
    # suction manifold from the port at (1.5, 2.5, 10): stub, tee along x, isolation valves, ejector suction flanges
    air_port('SJAE_SUCTION', (1, 2, 9), 'south', (1.5, 2.5, 10.0))
    pipe([(1.5, 2.5, 10.0), (1.5, 2.5, 9.72)], .25, 'air_pipe', n=20)
    pipe([(1.12, 2.62, 9.72), (1.88, 2.62, 9.72)], .22, 'air_pipe', n=18)
    for x in (1.12, 1.88):
        pipe([(x, 2.62, 9.72), (x, 2.62, 9.5)], .16, 'air_pipe', n=16, caps=False)
        valve((x, 2.62, 9.6), (0, 0, 1), .13, up=(0, 1, 0))
    # inter-condenser vapour outlet to the second-stage suction, along x at y 2.5
    cyl((1.5, 2.1, 4.1), (1.5, 2.5, 4.1), .2, 'air_pipe', n=16)
    flange((1.5, 2.2, 4.1), (0, -1, 0), .3, .2, .06, 8)
    pipe([(1.5, 2.5, 4.1), (3.5, 2.5, 4.1)], .2, 'air_pipe', bend=.3, n=16)
    for x in (3.2, 3.76):
        pipe([(x, 2.5, 4.1), (x, 2.5, 4.14)], .14, 'air_pipe', n=14)
    pipe([(3.2, 2.5, 4.12), (3.76, 2.5, 4.12)], .2, 'air_pipe', n=16)
    # collision for the elements and manifolds
    b.col((.85, 2.0, 5.5), (2.15, 3.0, 9.8))
    b.col((1.25, 2.25, 9.7), (1.75, 2.75, 10.0))
    b.col((2.95, 1.9, 1.3), (4.0, 2.9, 4.35))
    b.col((1.3, 2.1, 3.9), (3.4, 2.7, 4.3))
    # ---- motive steam: header on supports, branch drops with globe valves to the four chests, riser to the flange at the top
    hy, hx = 3.5, 2.5
    pipe([(hx, hy, 1.2), (hx, hy, 9.2)], .205, 'steam_pipe', n=18)
    dome((hx, hy, 1.2), (0, 0, -1), .205, .12, 'steam_pipe', n=18, rings=3)
    dome((hx, hy, 9.2), (0, 0, 1), .205, .12, 'steam_pipe', n=18, rings=3)
    for z in (1.6, 3.0, 4.6, 7.8, 8.9):   # lagging bands
        cyl((hx, hy, z), (hx, hy, z + .3), .24, 'lagging', n=18)
    steam_port('STEAM', (2, 3, 6), 'up', (2.5, 4.0, 6.5))
    pipe([(hx, hy, 6.5), (hx, 3.9, 6.5)], .205, 'steam_pipe', n=18, caps=False)
    b.col((2.29, 3.28, 1.1), (2.71, 3.72, 9.3))
    b.col((2.29, 3.7, 6.29), (2.71, 4.0, 6.71))
    for x, z, ytop, ych in ((1.12, 9.1, 2.62, .18), (1.88, 9.1, 2.62, .18), (3.2, 3.7, 2.5, .14), (3.76, 3.7, 2.5, .14)):
        # branch: header tee to the chest, over the shell, down
        zc = z - (.42 if ych == .18 else .36) * .5
        pipe([(hx, hy, zc), (x, hy, zc), (x, ytop + ych + .3, zc)], .09, 'steam_pipe', bend=.2, n=12)
        valve((x, ytop + ych + .65, zc), (0, 1, 0), .075, up=(1, 0, 0) if x < hx else (-1, 0, 0), stem=.35)
    # header supports: columns in the corridor between the shells, with a cross beam under the header
    for z in (2.0, 5.2, 8.6):
        for dx in (-.0,):
            box((hx - .06, .25, z - .06), (hx + .06, hy - .26, z + .06), 'frame')
        box((hx - .35, hy - .27, z - .05), (hx + .35, hy - .21, z + .05), 'frame')
        box((hx - .06, .25, z - .2), (hx + .06, .3, z + .2), 'frame')
        cyl((hx - .3, hy - .205, z), (hx + .3, hy - .205, z), .03, 'bolt', n=6)
    for z in (2.0, 5.2, 8.6):
        b.col((hx - .08, .25, z - .08), (hx + .08, hy - .2, z + .08))
    # ---- drains: shell bottoms to loop seals, with valves
    for (x, z) in ((1.5, 3.1), (1.5, 7.8), (3.5, 1.1)):
        yb = 1.5 - (.7 if x == 1.5 else .45)
        pipe([(x, yb + .02, z), (x, .62, z), (x + .0, .45, z), (x + .0, .45, z - .35)], .06, 'drain', bend=.1, n=10)
        valve((x, .7, z), (0, 1, 0), .06, up=(1, 0, 0), stem=.35)
        pipe([(x, .45, z - .35), (x, .38, z - .5), (x, .38, z - .6)], .06, 'drain', bend=.08, n=10)
    # ---- service platform (west of the intercondenser), ladder and rails; local control cabinet at the front corner
    grating((.1, 2.2, 4.6), (.8, 2.3, 8.6))
    rail((.1, 2.3, 4.6), (.1, 2.3, 8.6)); rail((.1, 2.3, 4.6), (.8, 2.3, 4.6)); rail((.1, 2.3, 8.6), (.8, 2.3, 8.6))
    for z in (4.9, 6.6, 8.3):
        box((.14, .25, z - .05), (.2, 2.2, z + .05), 'frame')
    ladder_y(.45, 4.55, .25, 2.3, cage=True)
    # the gap in the rail where the ladder arrives is not modelled: the rail stops short of it
    b.col((.1, 2.2, 4.6), (.8, 2.32, 8.6))
    box((.15, .25, .3), (.8, 1.55, .95), 'shell_blue')
    box((.15, 1.55, .3), (.8, 1.62, .95), 'frame')
    box((.78, .5, .4), (.84, 1.4, .85), 'frame')
    for i, m in enumerate(('lamp_on', 'lamp_amber', 'lamp_off')):
        box((.8, 1.2 - i * .12, .5 + 0.0), (.84, 1.28 - i * .12, .58), m)
    gauge((.5, 1.0, .3), (0, 0, -1), .09); gauge((.5, 1.3, .3), (0, 0, -1), .09)
    b.col((.15, .25, .3), (.85, 1.65, .95))
    return b


def car(running=False):
    """Two-stage liquid-ring condenser vacuum pump package: motor, coupling guard, pump, horizontal seal-water separator, seal-water cooler, on a skid.
    3 m wide, 5 m long, 3 m high (Nash/Kenflo style condenser exhauster skids run 4 to 6 m)."""
    b = Builder('car'); use(b)
    b.size = (3, 3, 5); b.controller = (1, 0, 2)
    # skid: channels, cross members, drip pan
    for x0 in (.12, 2.62):
        box((x0, 0, .1), (x0 + .26, .22, 4.9), 'frame')
    for z in [.14 + i * .75 for i in range(7)]:
        box((.12, .04, z), (2.88, .2, z + .14), 'frame')
    box((.38, .02, .15), (2.62, .06, 4.85), 'drain')
    b.col((.1, 0, .1), (2.9, .22, 4.9))
    px, py = 1.5, .92
    # ---- motor: ribbed frame, fan cowl at the back, terminal box, feet, lifting eyes
    cyl((px, py, 2.78), (px, py, 4.55), .45, 'motor_blue', n=28)
    for i in range(12):
        z = 2.88 + i * .14
        cyl((px, py, z), (px, py, z + .045), .48, 'motor_blue', n=28)
    dome((px, py, 4.55), (0, 0, 1), .42, .13, 'motor_blue', n=24, rings=3)
    cyl((px, py, 4.62), (px, py, 4.84), .38, 'ejector_steel', n=24)
    cyl((px, py, 4.84), (px, py, 4.86), .38, 'black', n=24)
    for k in range(6):
        a = k * math.pi / 3
        box((px + .02 * math.cos(a) - .012, py + .02 * math.sin(a) - .012, 4.855), (px + .36 * math.cos(a) + .012, py + .36 * math.sin(a) + .012, 4.875), 'frame')
    for z in (3.0, 4.2):
        box((px - .5, .22, z - .12), (px + .5, .5, z + .12), 'frame')
    box((px - .2, py + .45, 3.25), (px + .2, py + .73, 3.65), 'ejector_steel')
    box((px - .21, py + .73, 3.24), (px + .21, py + .76, 3.66), 'frame')
    cyl((px, py + .73, 3.45), (px, py + .73, 3.45), .01, 'bolt', n=4)
    pipe([(px + .2, py + .6, 3.45), (px + .42, py + .6, 3.45), (px + .42, py + .1, 3.45)], .03, 'black', bend=.06, n=8)
    box((px - .28, py + .45, 4.05), (px - .14, py + .62, 4.19), 'frame')
    # pilot lamp on the terminal box
    box((px - .06, py + .76, 3.4), (px + .06, py + .86, 3.5), 'lamp_on' if running else 'lamp_off')
    # ---- coupling and its guard (guards are safety yellow)
    cyl((px, py, 2.4), (px, py, 2.78), .06, 'bolt', n=12)
    box((px - .2, py - .26, 2.42), (px + .2, py + .3, 2.74), 'yellow')
    box((px - .21, py + .3, 2.42), (px + .21, py + .33, 2.74), 'yellow')
    # ---- pump: two-stage drum, end covers, bearing housings, suction and discharge nozzles on top
    cyl((px, py, 1.05), (px, py, 2.4), .54, 'pump_green', n=32)
    for z in (1.4, 1.75, 2.1):
        cyl((px, py, z), (px, py, z + .05), .58, 'pump_green', n=32)
    dome((px, py, 1.05), (0, 0, -1), .5, .17, 'pump_green', n=28, rings=4)
    cyl((px, py, .78), (px, py, .88), .2, 'ejector_steel', n=16)
    cyl((px, py, .88), (px, py, 1.0), .26, 'ejector_steel', n=16)
    ring((px, py, 1.28), (px, py, 1.34), .62, .53, 'flange', 32)
    ring((px, py, 2.0), (px, py, 2.06), .62, .53, 'flange', 32)
    bolts((px, py, 1.34), (0, 0, 1), .6, 24, size=.02, length=.04)
    cyl((px, py, 2.4), (px, py, 2.5), .3, 'ejector_steel', n=16)
    for z in (1.1, 2.3):
        box((px - .5, .22, z - .14), (px + .5, py - .2, z + .14), 'frame')
    cyl((px, py + .45, 1.3), (px, py + .72, 1.3), .2, 'pump_green', n=18)
    flange((px, py + .79, 1.3), (0, 1, 0), .31, .2, .07, 8)
    cyl((px, py + .45, 2.05), (px, py + .72, 2.05), .17, 'pump_green', n=18)
    flange((px, py + .79, 2.05), (0, 1, 0), .27, .17, .07, 8)
    b.col((1.0, .22, .78), (2.0, 1.42, 4.88))
    # ---- air piping: suction in at the back (1.5, 2.5, 5) over the motor, drops to the pump; discharge to the separator; separator outlet to the front
    air_port('CAR_SUCTION', (1, 2, 4), 'south', (1.5, 2.5, 5.0))
    pipe([(1.5, 2.5, 5.0), (1.5, 2.5, 1.3), (1.5, py + .79, 1.3)], .25, 'air_pipe', bend=.3, n=20)
    valve((1.5, 2.5, 4.3), (0, 0, 1), .17, up=(0, 1, 0))
    pipe([(1.5, py + .79, 2.05), (1.5, 2.0, 2.05), (.5, 2.0, 2.05), (.5, 1.84, 2.05)], .2, 'air_pipe', bend=.25, n=18)
    pipe([(.5, 1.85, .9), (.5, 2.2, .9), (.5, 2.2, .45), (1.5, 2.2, .45), (1.5, 1.5, .45), (1.5, 1.5, 0.0)], .25, 'air_pipe', bend=.25, n=20)
    air_port('CAR_DISCHARGE', (1, 1, 0), 'north', (1.5, 1.5, 0.0))
    valve((1.0, 2.2, .45), (1, 0, 0), .16, up=(0, 1, 0))
    b.col((1.25, 2.25, 1.0), (1.75, 2.75, 5.0))
    b.col((1.28, 1.4, 1.0), (1.72, 2.5, 1.6))
    b.col((.25, 1.25, 0), (1.75, 2.45, .72))
    gauge((1.5, 2.75, 3.4), (0, 1, 0), .1)
    # ---- separator: horizontal drum on saddles, dished ends, level gauge, drain
    sx, sy = .5, 1.4
    cyl((sx, sy, .55), (sx, sy, 3.95), .43, 'pump_green', n=28, caps=False)
    dome((sx, sy, .55), (0, 0, -1), .43, .16, 'pump_green', n=24)
    dome((sx, sy, 3.95), (0, 0, 1), .43, .16, 'pump_green', n=24)
    for z in (.95, 3.55):
        saddle(sx - .34, sx + .34, z, .22, sy - .3, thick=.14, foot=.05)
        cyl((sx, sy, z - .07), (sx, sy, z + .07), .45, 'frame', n=28)
    for z in (1.8, 2.8):
        cyl((sx, sy, z), (sx, sy, z + .05), .46, 'flange', n=28)
    b.col((.08, .22, .39), (.92, 1.85, 4.11))
    cyl((sx + .43, 1.05, 2.0), (sx + .5, 1.05, 2.0), .03, 'bolt', n=6)
    for y in (1.05, 1.7):
        pipe([(sx + .38, y, 2.55), (sx + .62, y, 2.55)], .035, 'bolt', n=6)
    box((sx + .6, 1.05, 2.5), (sx + .66, 1.7, 2.6), 'black')
    box((sx + .64, 1.1, 2.52), (sx + .68, 1.45, 2.58), 'lagging')
    pipe([(sx, sy - .43, 3.55), (sx, .55, 3.55), (sx, .4, 3.4)], .06, 'drain', bend=.08, n=10)
    # ---- seal-water cooler: shell-and-tube with bonnets, water nozzles up, saddles
    kx, ky = 2.5, .75
    cyl((kx, ky, 1.6), (kx, ky, 3.6), .22, 'shell_grey', n=22, caps=False)
    for z, d in ((1.6, -1), (3.6, 1)):
        dome((kx, ky, z), (0, 0, d), .22, .1, 'water_pipe' if d < 0 else 'water_pipe', n=18, rings=3)
        ring((kx, ky, z - .03 * d), (kx, ky, z + .02 * d), .27, .2, 'flange', 22)
    for z in (1.95, 3.3):
        saddle(kx - .18, kx + .18, z, .22, ky - .12, thick=.1, foot=.04)
    for z in (1.85, 3.35):
        pipe([(kx, ky + .22, z), (kx, 1.12, z)], .07, 'water_pipe', n=12, caps=False)
        flange((kx, 1.2, z), (0, 1, 0), .13, .07, .05, 6)
        cyl((kx, 1.12, z), (kx, 1.18, z), .07, 'water_pipe', n=12)
    b.col((2.26, .22, 1.46), (2.74, 1.22, 3.72))
    # seal water: separator drain to the cooler, cooler to the pump casing
    pipe([(sx, sy - .43, .85), (sx, .45, .85), (kx, .45, .85), (kx, ky, .85), (kx, ky, 1.5)], .08, 'water_pipe', bend=.12, n=10)
    pipe([(kx, ky + .22, 2.1), (kx, 1.28, 2.1), (1.9, 1.28, 2.1)], .07, 'water_pipe', bend=.12, n=10)
    valve((kx - .5, .45, .85), (1, 0, 0), .07, up=(0, 1, 0), stem=.3)
    return b


def vessel_v(cx, cz, r, y0, y1, shell, head, skirt=None, nozzle=None, bands=(), dome_d=None):
    """A vertical vessel: shell y0..y1, dished heads top and bottom (bottom head hangs below y0), optional skirt, weld bands."""
    dd = dome_d if dome_d is not None else r * .42
    cyl((cx, y0, cz), (cx, y1, cz), r, shell, n=32, caps=False)
    dome((cx, y1, cz), (0, 1, 0), r, dd, head, n=32)
    dome((cx, y0, cz), (0, -1, 0), r, dd, head, n=32)
    for y in bands:
        cyl((cx, y, cz), (cx, y + .05, cz), r + .025, 'frame', n=32, caps=False)
    if skirt:
        cyl((cx, skirt[0], cz), (cx, y0 - dd * .6, cz), r * .88, 'frame', n=32, caps=False)
        ring((cx, skirt[0], cz), (cx, skirt[0] + .06, cz), r * 1.05, r * .85, 'frame', 32)
        bolts((cx, skirt[0] + .06, cz), (0, 1, 0), r * .97, 12, size=.03, length=.06)


def manway(c, d, r=.25, mat='shell_grey'):
    c, d = V(c), Vector(d).normalized()
    cyl(c - d * .02, c + d * .12, r, mat, n=16)
    cyl(c + d * .12, c + d * .2, r * 1.35, 'flange', n=16)
    bolts(c + d * .2, d, r * 1.2, 12, size=.02, length=.035)


def bed():
    """Off-gas holdup: four charcoal adsorbers (about 1.8 m diameter, 6 m shell, 7.7 m overall; real BWR beds run 6 to 15 m tall, 1.8 to 2.5 m diameter),
    a recombiner / cooler / separator / dryer / guard-bed skid behind them, pipe rack, catwalk and caged ladder."""
    b = Builder('bed'); use(b)
    b.size = (8, 9, 6); b.controller = (3, 0, 4)
    box((0, 0, 0), (8, .3, 6), 'concrete')
    box((0, .3, 0), (8, .36, .08), 'frame')
    b.col((0, 0, 0), (8, .3, 6))
    cz = 1.2
    for i in range(4):
        cx = 1.0 + 2 * i
        vessel_v(cx, cz, .9, 1.35, 7.35, 'vessel_green', 'vessel_dark', skirt=(.3, 0), bands=(2.8, 4.3, 5.8), dome_d=.4)
        for a in (0, 90, 180, 270):
            pass
        manway((cx, 6.4, cz - .9), (0, 0, -1), .24)
        manway((cx, 1.9, cz - .9), (0, 0, -1), .2)
        # inlet low on the back, outlet on top, with isolation valves
        pipe([(cx, .55, 2.35), (cx, 1.6, 2.35), (cx, 1.6, cz + .85)], .15, 'gas_pipe', bend=.2, n=14)
        valve((cx, 1.0, 2.35), (0, 1, 0), .13, up=(1, 0, 0), stem=.35)
        cyl((cx, 7.35 + .4 - .05, cz), (cx, 7.95, cz), .18, 'vessel_dark', n=14)
        pipe([(cx, 7.95, cz), (cx, 8.3, cz), (cx, 8.3, 2.35)], .15, 'gas_pipe', bend=.2, n=14)
        flange((cx, 7.98, cz), (0, 1, 0), .27, .15, .07, 8)
        valve((cx, 8.3, 1.75), (0, 0, 1), .13, up=(0, 1, 0), stem=.35)
        gauge((cx + .9, 4.9, cz - .1), (1, 0, 0), .1)
        # lifting lugs and sampling nozzle
        box((cx - .06, 7.55, cz - .1), (cx + .06, 7.8, cz + .1), 'frame') if False else None
        b.col((cx - .9, .3, .3), (cx + .9, 7.9, 2.1))
        b.col((cx - .2, 7.6, cz - .2), (cx + .2, 8.5, 2.5))
        b.col((cx - .2, .35, 2.1), (cx + .2, 1.8, 2.5))
    # header and manifold along x on the rack
    pipe([(.3, 8.3, 2.35), (7.7, 8.3, 2.35), (7.7, 8.7, 2.35)], .18, 'gas_pipe', bend=.25, n=16)
    cyl((7.7, 8.7, 2.35), (7.7, 8.95, 2.35), .2, 'gas_pipe', n=16)
    cyl((7.7, 8.95, 2.35), (7.7, 9.0, 2.35), .3, 'shell_grey', n=16, r2=.0) if False else None
    cyl((7.7, 8.88, 2.35), (7.7, 8.96, 2.35), .27, 'flange', n=16)
    cyl((7.7, 8.96, 2.35), (7.7, 9.0, 2.35), .27, 'black', n=16)
    pipe([(1.0, .55, 2.35), (7.0, .55, 2.35)], .18, 'gas_pipe', n=16)
    dome((1.0, .55, 2.35), (-1, 0, 0), .18, .08, 'gas_pipe', n=12, rings=2)
    dome((7.0, .55, 2.35), (1, 0, 0), .18, .08, 'gas_pipe', n=12, rings=2)
    b.col((.8, .35, 2.15), (7.2, .75, 2.55))
    b.col((.3, 8.1, 2.15), (7.7, 8.5, 2.55))
    b.col((7.45, 8.4, 2.1), (7.95, 9.0, 2.6))
    for x in (1.0, 3.0, 5.0, 7.0):
        pass
    # rack columns and catwalk behind the vessels at y 6.9, caged ladder at the west end
    for x in (.3, 2.0, 4.0, 6.0, 7.7):
        box((x - .07, .3, 2.88), (x + .07, 6.9, 3.02), 'frame')
        box((x - .1, 6.8, 2.5), (x + .1, 6.9, 3.1), 'frame')
        b.col((x - .08, .3, 2.86), (x + .08, 6.9, 3.04))
    grating((.1, 6.9, 2.5), (7.9, 7.0, 3.1))
    rail((.1, 7.0, 3.1), (7.9, 7.0, 3.1))
    rail((.1, 7.0, 2.5), (.1, 7.0, 3.1)); rail((7.9, 7.0, 2.5), (7.9, 7.0, 3.1))
    b.col((.1, 6.9, 2.5), (7.9, 7.02, 3.1))
    ladder_y(.75, 3.25, .3, 6.95, cage=True)
    for y in (2.3, 4.6):
        box((.5, y, 3.2), (1.0, y + .05, 3.27), 'frame')
    # ---- the skid: base, recombiner, preheater and cooler, separator, dryer, guard bed
    box((1.15, .3, 3.3), (7.85, .42, 5.95), 'frame')
    b.col((1.15, .3, 3.3), (7.85, .45, 5.95))
    # recombiner: vertical catalytic vessel with manway and heating jacket band
    vessel_v(1.9, 4.7, .55, .75, 2.9, 'vessel_dark', 'vessel_dark', skirt=(.42, 0), bands=(1.4, 2.2), dome_d=.25)
    manway((1.9, 1.9, 4.15), (0, 0, -1), .17)
    box((1.4, .42, 4.2), (2.4, .75, 5.2), 'frame') if False else None
    b.col((1.35, .3, 4.15), (2.45, 3.4, 5.25))
    # preheater (upper) and gas cooler (lower), shell and tube, side by side along x at z 5.3, with saddles
    for (y, name) in ((1.5, 'pre'), (.82, 'cool')):
        cyl((3.0, y, 5.3), (4.6, y, 5.3), .28, 'shell_grey' if name == 'pre' else 'shell_blue', n=24, caps=False)
        dome((3.0, y, 5.3), (-1, 0, 0), .28, .1, 'shell_grey' if name == 'pre' else 'shell_blue', n=20, rings=3)
        dome((4.6, y, 5.3), (1, 0, 0), .28, .1, 'shell_grey' if name == 'pre' else 'shell_blue', n=20, rings=3)
        ring((3.45, y, 5.3), (3.5, y, 5.3), .31, .27, 'flange', 24)
        ring((4.2, y, 5.3), (4.25, y, 5.3), .31, .27, 'flange', 24)
    for x in (3.3, 4.3):
        box((x - .05, .42, 5.0), (x + .05, 1.25, 5.6), 'frame')
    for x in (3.9,):
        pipe([(x, 1.83, 5.3), (x, 2.05, 5.3)], .06, 'water_pipe', n=10)
    b.col((2.88, .42, 4.98), (4.72, 1.85, 5.62))
    # separator and dryer, guard bed
    vessel_v(5.6, 4.5, .38, .7, 2.3, 'vessel_green', 'vessel_dark', skirt=(.42, 0), dome_d=.2)
    b.col((5.2, .3, 4.1), (6.0, 2.75, 4.9))
    vessel_v(7.0, 4.6, .55, .75, 2.7, 'vessel_green', 'vessel_dark', skirt=(.42, 0), bands=(1.6,), dome_d=.25)
    box((6.55, .42, 5.2), (7.45, 1.4, 5.8), 'motor_blue')   # the dryer's refrigeration unit
    for k in range(5):
        box((6.6, .5 + k * .16, 5.78), (7.4, .52 + k * .16, 5.82), 'black')
    manway((7.0, 1.7, 4.05), (0, 0, -1), .15)
    b.col((6.45, .3, 4.05), (7.55, 3.2, 5.95))
    vessel_v(4.4, 3.95, .5, .7, 2.2, 'vessel_green', 'vessel_dark', skirt=(.42, 0), bands=(1.4,), dome_d=.22)
    b.col((3.9, .3, 3.45), (4.9, 2.65, 4.45))
    # skid piping: inlet from the port, preheater, recombiner, cooler, separator, dryer, guard bed, manifold
    air_port('OFFGAS_INLET', (3, 1, 5), 'south', (3.5, 1.5, 6.0))
    pipe([(3.5, 1.5, 6.0), (3.5, 1.5, 5.58)], .25, 'air_pipe', n=20)
    b.col((3.25, 1.25, 5.5), (3.75, 1.75, 6.0))
    pipe([(3.0, 1.5, 5.3), (2.6, 1.5, 5.3), (2.5, 1.5, 4.7), (2.42, 1.5, 4.7)], .1, 'gas_pipe', bend=.15, n=12)
    pipe([(1.9, 3.15, 4.7), (1.9, 3.7, 4.7), (2.75, 3.7, 4.7), (2.75, .82, 4.7), (2.75, .82, 5.3), (3.0, .82, 5.3)], .1, 'gas_pipe', bend=.15, n=12)
    valve((2.75, 2.6, 4.7), (0, 1, 0), .08, up=(1, 0, 0), stem=.35)
    pipe([(4.6, .82, 5.3), (4.95, .82, 5.3), (4.95, 1.2, 4.5), (5.22, 1.2, 4.5)], .1, 'gas_pipe', bend=.15, n=12)
    pipe([(5.6, 2.5, 4.5), (5.6, 3.4, 4.5), (7.0, 3.4, 4.5), (7.0, 3.2, 4.5)], .1, 'gas_pipe', bend=.15, n=12)
    pipe([(7.0, .85, 4.1), (7.0, .85, 3.9), (4.9, .85, 3.9)], .1, 'gas_pipe', bend=.15, n=12)
    pipe([(4.4, 2.5, 3.95), (4.4, 3.2, 3.95), (4.4, 3.2, 3.5), (3.3, 3.2, 3.5), (3.3, .55, 3.5), (3.3, .55, 2.45)], .12, 'gas_pipe', bend=.18, n=12)
    valve((3.3, 2.2, 3.5), (0, 1, 0), .1, up=(1, 0, 0), stem=.35)
    gauge((2.4, 2.3, 4.15), (0, 0, -1), .09); gauge((7.0, 2.3, 4.05), (0, 0, -1), .09)
    # local control cabinet at the east end
    box((7.55, .42, 3.5), (7.85, 1.9, 4.1), 'shell_blue')
    for i, m in enumerate(('lamp_on', 'lamp_amber', 'lamp_off')):
        box((7.53, 1.55 - i * .14, 3.65), (7.55, 1.63 - i * .14, 3.75), m)
    b.col((7.55, .42, 3.5), (7.88, 1.92, 4.1))
    return b


def station():
    """Fission gas recovery station: a shielded cell (concrete and steel, 3.4 x 3 x 2.75 m) with a fuel transfer sleeve on top, a viewing window and a control cabinet,
    and a gas processing skid beside it (cold trap, dry vacuum pump, compressor and a three-cylinder krypton/xenon rack)."""
    b = Builder('station'); use(b)
    b.size = (7, 4, 5); b.controller = (1, 0, 2)
    box((0, 0, 0), (7, .2, 5), 'concrete')
    b.col((0, 0, 0), (7, .2, 5))
    # shielded cell
    box((.2, .2, .5), (3.6, .35, 3.5), 'frame')
    box((.25, .35, .55), (3.55, 3.0, 3.45), 'shield')
    for y in (1.0, 2.0):
        box((.22, y, .52), (3.58, y + .04, 3.48), 'frame')
    box((.2, 3.0, .5), (3.6, 3.12, 3.5), 'frame')
    b.col((.2, .2, .5), (3.6, 3.12, 3.5))
    # fuel transfer sleeve with bolted cap, lifting lugs and a yellow guard rail
    cx, cz = 1.9, 2.0
    cyl((cx, 3.12, cz), (cx, 3.55, cz), .38, 'ejector_steel', n=24)
    ring((cx, 3.5, cz), (cx, 3.6, cz), .5, .3, 'flange', 24)
    cyl((cx, 3.6, cz), (cx, 3.66, cz), .5, 'frame', n=24)
    bolts((cx, 3.66, cz), (0, 1, 0), .42, 16, size=.025, length=.05)
    for s in (-1, 1):
        pipe([(cx + s * .12, 3.66, cz), (cx + s * .12, 3.85, cz), (cx - s * .12, 3.85, cz), (cx - s * .12, 3.66, cz)], .018, 'bolt', bend=.05, n=6) if False else None
    cyl((cx, 3.66, cz), (cx, 3.9, cz), .06, 'bolt', n=8)
    cyl((cx - .18, 3.88, cz), (cx + .18, 3.88, cz), .03, 'bolt', n=8)
    b.col((cx - .5, 3.0, cz - .5), (cx + .5, 3.7, cz + .5))
    rail((.25, 3.12, .55), (3.55, 3.12, .55), h=.82); rail((.25, 3.12, 3.45), (3.55, 3.12, 3.45), h=.82)
    rail((.25, 3.12, .55), (.25, 3.12, 3.45), h=.82); rail((3.55, 3.12, .55), (3.55, 3.12, 3.45), h=.82)
    b.col((.2, 3.0, .5), (3.6, 4.0, 3.5)) if False else None
    # front: viewing window with manipulator sleeves and a control cabinet
    box((1.0, 1.25, .5), (2.8, 2.45, .55), 'frame')
    box((1.12, 1.37, .46), (2.68, 2.33, .5), 'black')
    for x in (.62, 3.2):
        ring((x, 1.55, .38), (x, 1.55, .55), .17, .1, 'flange', 18)
        cyl((x, 1.55, .38), (x, 1.55, .36), .1, 'black', n=14)
    box((.3, .2, .08), (.95, 2.05, .48), 'motor_blue')
    box((.28, 2.05, .06), (.97, 2.1, .5), 'frame')
    for i, m in enumerate(('lamp_on', 'lamp_amber', 'lamp_off')):
        box((.35 + i * .2, 1.7, .06), (.45 + i * .2, 1.8, .08), m)
    gauge((.62, 1.3, .06), (0, 0, -1), .09)
    b.col((.3, .2, .06), (.97, 2.1, .5))
    # gas line leaving the cell on the east wall
    pipe([(3.55, 1.5, 1.8), (3.95, 1.5, 1.8), (3.95, 1.5, 2.6), (4.3, 1.5, 2.6)], .1, 'gas_pipe', bend=.15, n=12)
    # ---- skid: base frame
    box((3.8, .2, .3), (6.95, .32, 4.85), 'frame')
    # cold trap (charcoal), vertical
    vessel_v(4.4, 3.9, .38, .7, 2.2, 'vessel_green', 'vessel_dark', skirt=(.32, 0), bands=(1.4,), dome_d=.2)
    manway((4.4, 1.5, 3.52), (0, 0, -1), .13)
    b.col((4.0, .3, 3.5), (4.8, 2.6, 4.3))
    # dry screw vacuum pump with its motor
    box((4.1, .32, .8), (5.1, .85, 1.7), 'pump_green')
    cyl((4.6, .6, 1.7), (4.6, .6, 2.6), .27, 'motor_blue', n=22)
    dome((4.6, .6, 2.6), (0, 0, 1), .25, .1, 'motor_blue', n=20, rings=3)
    for z in (1.9, 2.1, 2.3, 2.5):
        cyl((4.6, .6, z), (4.6, .6, z + .04), .295, 'motor_blue', n=22)
    for z in (.85, 1.55):
        box((4.15, .85, z), (5.05, .93, z + .1), 'frame')
    cyl((4.6, .85, 1.25), (4.6, 1.15, 1.25), .14, 'pump_green', n=14)
    b.col((4.05, .32, .75), (5.15, .95, 2.9))
    # compressor on a block, blue motor
    box((5.4, .32, 2.9), (6.5, .9, 4.0), 'frame')
    cyl((5.95, 1.15, 2.9), (5.95, 1.15, 4.0), .3, 'pump_green', n=22)
    cyl((5.95, 1.15, 4.0), (5.95, 1.15, 4.6), .26, 'motor_blue', n=22)
    for z in (4.12, 4.28, 4.44):
        cyl((5.95, 1.15, z), (5.95, 1.15, z + .04), .29, 'motor_blue', n=22)
    box((5.55, .9, 4.0), (6.35, 1.0, 4.6), 'frame')
    box((5.8, 1.45, 3.3), (6.1, 1.65, 3.6), 'ejector_steel')
    b.col((5.35, .32, 2.85), (6.55, 1.62, 4.65))
    # krypton / xenon cylinders in a rack: three horizontal bottles, teal shoulders
    for (x, y) in ((5.75, .72), (6.4, .72), (6.07, 1.28)):
        cyl((x, y, .55), (x, y, 2.45), .28, 'shell_grey', n=22, caps=False)
        dome((x, y, .55), (0, 0, -1), .28, .14, 'gas_pipe', n=18, rings=3)
        dome((x, y, 2.45), (0, 0, 1), .28, .14, 'gas_pipe', n=18, rings=3)
        cyl((x, y, 1.1), (x, y, 1.18), .29, 'gas_pipe', n=22)
        cyl((x, y, 1.9), (x, y, 1.98), .29, 'gas_pipe', n=22)
    for z in (.85, 2.15):
        box((5.4, .32, z), (6.8, .4, z + .1), 'frame')
        box((5.45, .4, z), (5.5, 1.62, z + .08), 'frame'); box((6.7, .4, z), (6.75, 1.62, z + .08), 'frame')
        box((5.45, 1.55, z), (6.75, 1.62, z + .08), 'frame')
    b.col((5.4, .32, .3), (6.8, 1.65, 2.6))
    # manifold: trap -> pump -> compressor -> rack
    pipe([(4.3, 1.5, 2.6), (4.4, 1.5, 3.1), (4.4, 2.2, 3.9)], .08, 'gas_pipe', bend=.12, n=10) if False else None
    pipe([(4.4, 2.38, 3.9), (4.4, 2.95, 3.9), (4.4, 2.95, 2.9), (4.6, 2.95, 2.9)], .08, 'gas_pipe', bend=.12, n=10)
    pipe([(4.3, 1.5, 2.6), (4.3, 1.5, 3.05), (4.3, 1.1, 3.5)], .07, 'gas_pipe', bend=.1, n=10) if False else None
    pipe([(4.6, 1.15, 1.25), (4.6, 1.8, 1.25), (5.4, 1.8, 1.25), (5.4, 1.8, 3.4), (5.8, 1.8, 3.4), (5.8, 1.65, 3.4)], .08, 'gas_pipe', bend=.12, n=10)
    pipe([(5.95, 1.65, 3.5), (5.95, 2.0, 3.5), (6.07, 2.0, 2.5), (6.07, 1.52, 2.5)], .08, 'gas_pipe', bend=.12, n=10)
    for x, y in ((5.75, .72), (6.4, .72), (6.07, 1.28)):
        cyl((x, y + .26, .65), (x, y + .5, .65), .04, 'brass', n=8)
        handwheel((x, y + .5, .65), (0, 1, 0), .08, 'valve_red')
    valve((5.4, 1.8, 2.3), (0, 0, 1), .09, up=(1, 0, 0), stem=.35)
    gauge((4.4, 3.1, 3.9), (0, 1, 0), .1)
    b.col((4.3, 1.4, 2.5), (4.5, 1.6, 2.7))
    return b
