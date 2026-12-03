"""The big RWCU pump package, authored facing NORTH (front = discharge side at z = 0), 1 unit = 1 block = 1 m.

A 160 hp class horizontal end-suction centrifugal pump with a mechanical seal: totally enclosed motor, coupling guard, bearing frame, seal housing, volute
casing with the suction on the axis at the back and the discharge off the top, suction and discharge isolation valves and a check valve, the seal-water
cooler and its pot on the same baseplate, a local control stand with the running and stopped lamps, drains and vents. 2 wide, 5 long, 2 high.
Dimensions and sources: docs/RWCU-PUMP-MODEL.md."""
import math
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / 'vacuum'))
import kit                       # noqa: E402
from kit import *                # noqa: E402,F401,F403

kit.MATERIALS.update({
    'lamp_green_off': (0.06, 0.20, 0.10),
    'lamp_red_on':    (0.92, 0.12, 0.10),
    'teal':           (0.17, 0.45, 0.47),     # the RWCU water band
})
PX, PY = .5, .5       # the shaft axis; suction and discharge pipes are on the cell-face centres (x .5; y .5 and 1.5)


def water_port(role, cell, face, c):
    """The round High-Pressure Water Pipe flange of the water valves (bolted flange r .31, bore .205, studs, dark gasket) on the cell face centre c."""
    d = Vector(FACE_DIRS[face])
    c = V(c)
    ring(c - d * .12, c - d * .025, .31, .205, 'flange', 24)
    ring(c - d * .025, c, .29, .205, 'black', 24)
    bolts(c - d * .12, d, .255, 8, size=.026, length=.11)
    cyl(c - d * .125, c - d * .1, .2, 'black', n=24)
    kit.B.port(role, cell, face)


def small_flange(c, d, r, bore, mat='flange', blind=False):
    c, d = V(c), Vector(d).normalized()
    ring(c - d * .035, c, r, bore, mat, 16)
    if blind:
        cyl(c - d * .0, c + d * .02, r, mat, n=16)
    bolts(c - d * .035, d, (r + bore) / 2, 6, size=.012, length=.05)


def pump(running=False):
    b = Builder('rwcu_pump'); use(b)
    b.size = (2, 2, 5); b.controller = (0, 0, 2)
    px, py = PX, PY
    # ---- baseplate: two outer channels and a middle one, cross members, drain deck
    for x0 in (.02, .9, 1.86):
        box((x0, 0, .06), (x0 + .12, .12, 4.94), 'frame')
    for z in [.1 + i * .8 for i in range(7)]:
        box((.02, 0, z), (1.98, .1, z + .1), 'frame')
    box((.14, .1, .06), (1.86, .13, 4.94), 'drain')
    box((.14, .13, .06), (1.86, .15, .09), 'frame')
    b.col((.02, 0, .06), (1.98, .14, 4.94))
    # ---- motor: ribbed TEFC frame, fan cowl at the back (north), feet, terminal box, lifting lugs
    cyl((px, py, .52), (px, py, 1.74), .33, 'motor_blue', n=32)
    for i in range(13):
        z = .58 + i * .09
        cyl((px, py, z), (px, py, z + .035), .355, 'motor_blue', n=32)
    cyl((px, py, .27), (px, py, .52), .30, 'ejector_steel', n=28)
    dome((px, py, .27), (0, 0, -1), .29, .06, 'ejector_steel', n=24, rings=3)
    for k in range(8):
        a = k * math.pi / 4
        box((px + .05 * math.cos(a) - .01, py + .05 * math.sin(a) - .01, .205), (px + .27 * math.cos(a) + .01, py + .27 * math.sin(a) + .01, .22), 'frame')
    cyl((px, py, 1.74), (px, py, 1.88), .31, 'ejector_steel', n=28)
    for z0, z1 in ((.62, .92), (1.38, 1.68)):
        box((.13, .14, z0), (.87, .22, z1), 'frame')
    box((px - .2, .85, .88), (px + .2, 1.07, 1.30), 'ejector_steel')
    box((px - .21, 1.07, .87), (px + .21, 1.10, 1.31), 'frame')
    for x in (px - .12, px + .12):
        for z in (.94, 1.24):
            cyl((x, 1.10, z), (x, 1.125, z), .012, 'bolt', n=6)
    pipe([(px + .2, .96, 1.09), (.93, .96, 1.09), (.93, .15, 1.09)], .028, 'black', bend=.06, n=8)
    for z in (.78, 1.4):
        cyl((px, .84, z), (px, .92, z), .03, 'bolt', n=8)
        ring((px, .92, z), (px, .94, z), .05, .03, 'bolt', 10)
    box((px - .06, 1.095, 1.02), (px + .06, 1.125, 1.16), 'lamp_on' if running else 'lamp_off')
    # ---- shaft, coupling and its guard (safety yellow)
    cyl((px, py, 1.86), (px, py, 2.34), .05, 'bolt', n=12)
    cyl((px, py, 2.0), (px, py, 2.2), .09, 'ejector_steel', n=16)
    box((px - .2, py - .26, 1.9), (px + .2, py + .27, 2.3), 'yellow')
    box((px - .21, py + .27, 1.9), (px + .21, py + .30, 2.3), 'yellow')
    box((px - .2, py - .26, 1.9), (px - .17, py + .27, 2.3), 'yellow')
    # ---- bearing frame with its oiler, seal housing with the mechanical seal gland, and their foot
    cyl((px, py, 2.3), (px, py, 2.7), .17, 'ejector_steel', n=24)
    for z in (2.38, 2.62):
        cyl((px, py, z), (px, py, z + .03), .185, 'ejector_steel', n=24)
    box((px - .16, .15, 2.36), (px + .16, py - .12, 2.64), 'frame')
    cyl((px + .17, py, 2.5), (px + .26, py, 2.5), .02, 'bolt', n=6)
    sphere((px + .28, py - .01, 2.5), .045, 'lagging', n=10, rings=5)
    cyl((px + .28, py + .04, 2.5), (px + .28, py + .075, 2.5), .02, 'bolt', n=6)
    cyl((px, py, 2.7), (px, py, 2.74), .25, 'flange', n=28)
    cyl((px, py, 2.74), (px, py, 2.9), .19, 'ejector_steel', n=24)
    bolts((px, py, 2.74), (0, 0, 1), .22, 8, size=.014, length=.05)
    # ---- casing: back cover, volute (with the RWCU teal band), suction cone, suction flange; foot and drain
    cyl((px, py, 2.9), (px, py, 3.0), .34, 'ejector_steel', n=32)
    ring((px, py, 2.99), (px, py, 3.03), .395, .30, 'flange', 32)
    bolts((px, py, 3.03), (0, 0, 1), .37, 16, size=.016, length=.04)
    cyl((px, py, 3.03), (px, py, 3.36), .36, 'ejector_steel', n=32)
    cyl((px, py, 3.12), (px, py, 3.2), .365, 'teal', n=32)
    cyl((px, py, 3.36), (px, py, 3.64), .36, 'ejector_steel', n=32, r2=.225)
    box((px - .18, .14, 2.98), (px + .18, py - .3, 3.32), 'frame')
    cyl((px, py, 3.62), (px, py, 3.74), .31, 'flange', n=28)
    bolts((px, py, 3.62), (0, 0, 1), .27, 8, size=.02, length=.15)
    # ---- suction: pipe on the axis to the nozzle at the back, motor-operated isolation valve, gauge
    cyl((px, py, 3.7), (px, py, 4.9), .225, 'ejector_steel', n=24)
    cyl((px, py, 3.95), (px, py, 4.0), .27, 'teal', n=24)
    valve((px, py, 4.35), (0, 0, 1), .19, up=(0, 1, 0), stem=.2)
    box((px + .12, py + .27, 4.28), (px + .34, py + .5, 4.42), 'motor_blue')
    gauge((px, py + .31, 3.88), (0, 1, 0), .075)
    water_port('PUMP_SUCTION', (0, 0, 4), 'south', (px, py, 5.0))
    # ---- discharge: nozzle off the top, riser, elbow, check valve and isolation valve to the nozzle at the front (y 1.5)
    cyl((px, .78, 3.2), (px, .98, 3.2), .19, 'ejector_steel', n=24)
    cyl((px, .98, 3.2), (px, 1.05, 3.2), .30, 'flange', n=28)
    bolts((px, .98, 3.2), (0, 1, 0), .26, 8, size=.02, length=.11)
    pipe([(px, 1.04, 3.2), (px, 1.5, 3.2), (px, 1.5, .1)], .225, 'ejector_steel', bend=.34, n=24)
    cyl((px, 1.5, 2.1), (px, 1.5, 2.55), .27, 'ejector_steel', n=24)
    for z in (2.1, 2.55):
        cyl((px, 1.5, z - .02), (px, 1.5, z + .02), .31, 'flange', n=24)
    cyl((px, 1.7, 2.32), (px, 1.8, 2.32), .17, 'ejector_steel', n=18)
    cyl((px, 1.8, 2.32), (px, 1.84, 2.32), .2, 'flange', n=18)
    bolts((px, 1.8, 2.32), (0, 1, 0), .18, 6, size=.014, length=.04)
    valve((px, 1.5, 1.0), (0, 0, 1), .19, up=(0, 1, 0), stem=.12)
    box((px + .12, 1.69, .93), (px + .34, 1.88, 1.07), 'motor_blue')
    gauge((px + .26, .93, 3.2), (1, 0, 0), .075)
    water_port('PUMP_DISCHARGE', (0, 1, 0), 'north', (px, 1.5, 0.0))
    # ---- drain at the casing low point to a drip funnel, vent on the casing top
    pipe([(px + .3, py - .22, 3.2), (px + .42, py - .22, 3.2), (px + .42, .22, 3.2)], .03, 'drain', bend=.05, n=8)
    valve((px + .42, .27, 3.2), (0, 1, 0), .035, up=(1, 0, 0), stem=.3)
    cyl((px + .42, .16, 3.2), (px + .42, .22, 3.2), .09, 'drain', n=12, r2=.03)
    cyl((px - .22, .83, 3.05), (px - .22, .97, 3.05), .028, 'drain', n=8)
    valve((px - .22, .92, 3.05), (0, 1, 0), .035, up=(1, 0, 0), stem=.3)
    # ---- seal-water cooler (shell and tube) with its saddles, pot, and the seal legs
    kx, ky = 1.5, .42
    cyl((kx, ky, 1.75), (kx, ky, 2.95), .17, 'shell_grey', n=22, caps=False)
    for z, d in ((1.75, -1), (2.95, 1)):
        dome((kx, ky, z), (0, 0, d), .17, .08, 'water_pipe', n=18, rings=3)
        ring((kx, ky, z - .03 * d), (kx, ky, z + .02 * d), .21, .17, 'flange', 22)
    for z in (1.95, 2.75):
        saddle(kx - .14, kx + .14, z, .15, ky - .1, thick=.1, foot=.03)
    for z in (2.05, 2.65):          # cooling water (closed cooling water) nozzles, run to the skid edge and blind-flanged: the mod models no seal cooling
        pipe([(kx, ky + .15, z), (kx, .78, z), (1.9, .78, z)], .05, 'water_pipe', bend=.1, n=12)
        small_flange((1.945, .78, z), (1, 0, 0), .11, .05, blind=True)
        cyl((1.55, .78, z), (1.6, .78, z), .065, 'flange', n=12)
    pipe([(px + .19, py + .02, 2.82), (1.06, py + .02, 2.82), (1.06, ky, 3.2), (kx, ky, 3.2), (kx, ky, 3.03)], .03, 'water_pipe', bend=.07, n=8)
    pipe([(kx, ky, 1.67), (kx, ky, 1.5), (.95, ky, 1.5), (.95, .39, 2.72), (px + .17, .39, 2.72)], .03, 'water_pipe', bend=.07, n=8)
    cyl((1.2, .15, 1.3), (1.2, .62, 1.3), .11, 'shell_grey', n=18)
    dome((1.2, .62, 1.3), (0, 1, 0), .11, .05, 'shell_grey', n=18, rings=3)
    cyl((1.2, ky - .02, 1.5), (1.2, ky - .02, 1.4), .03, 'water_pipe', n=8)
    box((1.22, .3, 1.185), (1.26, .55, 1.215), 'lagging')
    gauge((1.2, .62, 1.3), (0, 1, 0), .06)
    b.col((.95, .14, 1.19), (1.72, .8, 3.2))
    for z in (2.05, 2.65):
        b.col((1.4, .14, z - .06), (1.96, .84, z + .06))
    # ---- local control stand: start/stop lamps and an ammeter on the east face
    box((1.4, .15, .32), (1.85, 1.15, .72), 'ejector_steel')
    box((1.4, 1.15, .31), (1.86, 1.18, .73), 'frame')
    box((1.845, .35, .38), (1.86, .95, .66), 'frame')
    run_g, run_r = ('lamp_on', 'lamp_off') if running else ('lamp_green_off', 'lamp_red_on')
    box((1.86, .86, .40), (1.885, .94, .48), run_g)
    box((1.86, .86, .52), (1.885, .94, .60), run_r)
    cyl((1.86, .62, .44), (1.9, .62, .44), .055, 'black', n=14)
    cyl((1.9, .62, .44), (1.905, .62, .44), .048, 'lagging', n=14)
    cyl((1.86, .62, .58), (1.9, .62, .58), .055, 'black', n=14)
    cyl((1.9, .62, .58), (1.905, .62, .58), .048, 'lagging', n=14)
    box((1.86, .42, .4), (1.9, .5, .46), 'valve_red')
    box((1.86, .42, .5), (1.9, .5, .56), 'brass')
    b.col((1.4, .14, .31), (1.91, 1.18, .73))
    # ---- collision for the machinery
    b.col((.15, .14, .22), (.85, 1.12, 1.9))
    b.col((.17, .14, 1.88), (.83, .86, 3.4))
    b.col((.2, .14, 2.85), (.8, 1.06, 3.4))
    b.col((.19, .22, 3.4), (.81, .8, 5.0))
    b.col((.2, .2, 3.9), (.8, 1.0, 4.6))
    b.col((.19, 1.19, 0), (.81, 1.81, .12))
    b.col((.275, 1.275, 0), (.725, 1.725, 3.5))
    b.col((.2, 1.2, .72), (.8, 1.95, 1.28))
    b.col((.28, 1.2, 2.0), (.72, 1.9, 2.65))
    return b
