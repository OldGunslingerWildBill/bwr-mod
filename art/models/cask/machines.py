"""The dry storage cask and the cask transporter, as solids (see kit.py). Units: blocks (1 m), X east / front of the transporter, Y up, Z south.

Cask: ventilated concrete overpack, axis at x = 0, z = 0, base at y = 0, body radius 1.5 up to y = 5.0, a lid layer to y = 5.6 (radius 1.3), four low inlet
and four high outlet vents (one at the middle of each side), a steel base ring, a bolted lid with a central lifting plate, two lifting lugs on the lid and two
trunnions at mid-height of the upper body.

Transporter: a tracked vertical cask transporter after the crawler types used at US and European stores (Holtec, NAC): two crawler tracks, a deck, an engine bay
aft, an operator cab forward, four lattice-braced towers at the corners of the cask bay carrying a hoist frame with winches, winch falls parked under the hoist frame and guide shoes that centre the cask. 7 m long (x -3.5..3.5), 4 m wide on the deck (z -1.95..1.95), deck 1.42 m up, the towers 8.4 m. The cask stands in the
middle of the deck. Yellow is safety trim only: handrails, edge stripes, the beacon."""
import math

from mathutils import Vector

import kit
from kit import box, cyl, ring, beam3, prism, pipe, bolts, V


def cask():
    R = 1.5
    # base ring and plinth shadow
    cyl((0, 0, 0), (0, .2, 0), R + .03, 'cask_steel_dark', n=48)
    for i in range(24):
        a = i * math.tau / 24
        q = (math.cos(a) * (R + .03), .1, math.sin(a) * (R + .03))
        cyl((q[0], .06, q[2]), (q[0] * 1.012, .14, q[2] * 1.012), .035, 'bolt', n=6)
    # the concrete body in cast lifts with joint lines
    levels = [(.2, 1.4), (1.4, 2.6), (2.6, 3.8), (3.8, 5.0)]
    for k, (y0, y1) in enumerate(levels):
        cyl((0, y0, 0), (0, y1 - .02, 0), R, 'cask_concrete' if k % 2 == 0 else 'cask_concrete', n=48)
        cyl((0, y1 - .02, 0), (0, y1 + .005, 0), R + .012, 'cask_concrete_dark', n=48)
    cyl((0, 3.15, 0), (0, 3.35, 0), R + .008, 'yellow', n=48)          # a safety band, as the real casks carry a number band
    # top shoulder, steel liner collar
    cyl((0, 5.0, 0), (0, 5.06, 0), R + .02, 'cask_steel', n=48, r2=1.32)
    # the lid: a stepped steel shield plug, bolt ring, central lifting plate
    cyl((0, 5.06, 0), (0, 5.55, 0), 1.3, 'lid_steel', n=48)
    cyl((0, 5.55, 0), (0, 5.6, 0), 1.3, 'cask_steel', n=48, r2=1.26)
    for i in range(24):
        a = i * math.tau / 24 + .05
        q = (math.cos(a) * 1.12, 5.6, math.sin(a) * 1.12)
        cyl(q, (q[0], 5.66, q[2]), .045, 'bolt', n=6)
    cyl((0, 5.6, 0), (0, 5.64, 0), .62, 'cask_steel', n=32)
    for sgn in (-1, 1):
        # lifting lugs: a lug plate with an eye
        box((sgn * .5 - .07, 5.6, -.16), (sgn * .5 + .07, 5.84, .16), 'cask_steel_dark')
        cyl((sgn * .5 - .09, 5.74, 0), (sgn * .5 + .09, 5.74, 0), .085, 'black', n=14)
    # data plate and ground stud
    box((R - .01, 1.5, -.28), (R + .03, 1.95, .28), 'plate')
    box((R + .03, 1.55, -.24), (R + .04, 1.9, .24), 'cask_steel_dark')
    cyl((-R, .45, .2), (-R - .12, .45, .2), .03, 'brass', n=8)
    # trunnions at 45 degrees, mid upper body
    for a in (math.pi / 4, math.pi / 4 + math.pi):
        d = Vector((math.cos(a), 0, math.sin(a)))
        c = d * (R - .1)
        cyl((c.x, 4.45, c.z), (d.x * (R + .26), 4.45, d.z * (R + .26)), .13, 'cask_steel', n=16)
        cyl((d.x * (R + .26), 4.45, d.z * (R + .26)), (d.x * (R + .31), 4.45, d.z * (R + .31)), .16, 'cask_steel_dark', n=16)
        # a steel pad plate round the root
        beam3((d.x * (R - .02), 4.45, d.z * (R - .02)), (d.x * (R + .05), 4.45, d.z * (R + .05)), .55, .55, 'cask_steel_dark')
    # vents: a framed opening with a recessed dark throat and louvre slats, one on each side
    for k in range(4):
        a = k * math.pi / 2
        c, s = math.cos(a), math.sin(a)

        def at(u, y, v):
            return (c * u - s * v, y, s * u + c * v)

        for y0, y1 in ((.2, .85), (4.15, 4.8)):
            box(at(R - .12, y0, -.52), at(R + .035, y1, .52), 'grille')
            for yy in (y0, y1):
                box(at(R - .02, yy - .035, -.6), at(R + .07, yy + .035, .6), 'cask_steel_dark')
            for vv in (-.6, .6):
                box(at(R - .02, y0 - .035, vv - .035), at(R + .07, y1 + .035, vv + .035), 'cask_steel_dark')
            n = 6
            for i in range(n):
                yy = y0 + .07 + i * (y1 - y0 - .14) / (n - 1)
                box(at(R - .04, yy, -.5), at(R + .045, yy + .035, .5), 'slat')
            # a bird screen mesh frame
            box(at(R + .045, y0 + .02, -.47), at(R + .055, y1 - .02, -.45), 'cask_steel')
            box(at(R + .045, y0 + .02, .45), at(R + .055, y1 - .02, .47), 'cask_steel')


def transporter():
    # ------------------------------------------------------------ crawler tracks
    prof = []
    n = 14
    for i in range(n + 1):                     # front drum (x > 0), counter-clockwise from the bottom
        a = -math.pi / 2 + i * math.pi / n
        prof.append((2.9 + .55 * math.cos(a), .55 + .55 * math.sin(a)))
    for i in range(n + 1):
        a = math.pi / 2 + i * math.pi / n
        prof.append((-2.9 + .55 * math.cos(a), .55 + .55 * math.sin(a)))
    for zs in (-1, 1):
        z0, z1 = (1.1, 1.95) if zs > 0 else (-1.95, -1.1)
        prism(prof, z0, z1, 'track')
        # grousers (track shoes) along the top and bottom runs, and round the drums
        x = -2.9
        while x <= 2.9:
            box((x, 1.09, z0 - .02), (x + .16, 1.15, z1 + .02), 'track_pad')
            box((x, -.0, z0 - .02), (x + .16, .06, z1 + .02), 'track_pad')
            x += .34
        for sx in (-1, 1):
            for i in range(1, n):
                a = -math.pi / 2 + i * math.pi / n
                if sx < 0:
                    a += math.pi
                cx, cy = sx * 2.9 + .55 * math.cos(a), .55 + .55 * math.sin(a)
                beam3((cx, cy, z0 - .02), (cx + math.cos(a) * .06, cy + math.sin(a) * .06, z0 - .02), .12, .02, 'track_pad')
                beam3((cx, cy, z1 + .02), (cx + math.cos(a) * .06, cy + math.sin(a) * .06, z1 + .02), .12, .02, 'track_pad')
        # sprocket, idler and road wheels on the outer face
        zo = z1 + .03 if zs > 0 else z0 - .03
        zi = z1 - .02 if zs > 0 else z0 + .02
        for wx, wr in ((2.9, .45), (-2.9, .45)):
            cyl((wx, .55, min(zo, zi)), (wx, .55, max(zo, zi)), wr, 'vct_steel', n=24)
            cyl((wx, .55, zo - .0 if zs > 0 else zo), (wx, .55, zo + (.03 if zs > 0 else -.03)), .18, 'chrome', n=12)
        for i in range(6):
            wx = -2.0 + i * .8
            cyl((wx, .4, min(zo, zi)), (wx, .4, max(zo, zi)), .3, 'vct_steel', n=20)
            cyl((wx, .4, zo), (wx, .4, zo + (.04 if zs > 0 else -.04)), .13, 'cask_steel_dark', n=10)
        for i in range(4):                      # carrier rollers on the top run
            wx = -1.8 + i * 1.2
            cyl((wx, 1.02, z0 + .12), (wx, 1.02, z1 - .12), .06, 'cask_steel_dark', n=8)
        # side skirt of the track frame, steel, and a mud guard
        sk0, sk1 = (z1 - .02, z1 + .05) if zs > 0 else (z0 - .05, z0 + .02)
        box((-3.2, 1.12, sk0), (3.2, 1.34, sk1), 'vct_steel')
        box((-3.55, 1.0, sk0), (-3.2, 1.2, sk1), 'vct_steel')
        box((3.2, 1.0, sk0), (3.55, 1.2, sk1), 'vct_steel')
    # ------------------------------------------------------------ chassis and deck
    box((-3.3, .7, -1.12), (3.3, 1.3, 1.12), 'vct_blue_dark')
    box((-3.45, 1.3, -1.95), (3.45, 1.42, 1.95), 'deck')
    box((-3.5, 1.3, -1.98), (3.5, 1.4, -1.95), 'vct_steel')
    box((-3.5, 1.3, 1.95), (3.5, 1.4, 1.98), 'vct_steel')
    for x in [-3.3 + i * .22 for i in range(0, 5)] + [2.5 + i * .22 for i in range(0, 4)]:
        box((x, 1.42, -1.7), (x + .06, 1.455, 1.7), 'vct_steel')
    # cask seat: a ring plate on the deck
    cyl((0, 1.42, 0), (0, 1.5, 0), 1.7, 'cask_steel_dark', n=40)
    cyl((0, 1.5, 0), (0, 1.52, 0), 1.58, 'vct_steel', n=40)
    # warning stripes on the deck edge (safety trim)
    for i in range(14):
        x = -3.3 + i * .5
        box((x, 1.4, -1.98), (x + .24, 1.42, -1.93), 'yellow')
        box((x, 1.4, 1.93), (x + .24, 1.42, 1.98), 'yellow')
    # ------------------------------------------------------------ engine bay, aft
    box((-3.55, 1.42, -1.55), (-2.55, 2.85, 1.55), 'vct_blue')
    box((-3.58, 2.85, -1.6), (-2.5, 2.93, 1.6), 'vct_blue_dark')
    for i in range(9):                          # louvres on the aft face and on the sides
        y = 1.6 + i * .12
        box((-3.6, y, -1.35), (-3.55, y + .05, 1.35), 'grille')
        box((-3.4 + 0, y, -1.58), (-2.7, y + .05, -1.55), 'grille')
        box((-3.4 + 0, y, 1.55), (-2.7, y + .05, 1.58), 'grille')
    box((-3.61, 1.55, -1.42), (-3.55, 2.65, -1.38), 'vct_steel')
    box((-3.61, 1.55, 1.38), (-3.55, 2.65, 1.42), 'vct_steel')
    cyl((-3.0, 2.93, 1.15), (-3.0, 4.0, 1.15), .13, 'cask_steel_dark', n=14)          # exhaust stack
    cyl((-3.0, 4.0, 1.15), (-3.0, 4.06, 1.15), .17, 'cask_steel_dark', n=14)
    box((-3.12, 4.08, 1.03), (-2.88, 4.11, 1.27), 'cask_steel_dark')
    cyl((-2.8, 2.93, -1.1), (-2.8, 3.25, -1.1), .22, 'cask_steel_dark', n=14)          # air cleaner
    box((-3.35, 1.42, 1.55), (-2.8, 1.95, 1.9), 'vct_steel')                           # fuel tank beside the bay
    cyl((-3.1, 1.95, 1.72), (-3.1, 2.0, 1.72), .07, 'brass', n=8)
    # ------------------------------------------------------------ operator cab, forward
    box((2.55, 1.42, -.95), (3.55, 2.05, .95), 'vct_blue')                              # cab base and step
    for s in (-1, 1):
        for x in (2.58, 3.52):
            box((x - .04, 2.05, s * .92 - .04), (x + .04, 3.45, s * .92 + .04), 'vct_steel')
    box((2.5, 3.45, -1.05), (3.62, 3.55, 1.05), 'vct_blue_dark')                        # roof
    box((3.5, 2.12, -.9), (3.54, 3.4, .9), 'glass')                                     # windscreen
    box((2.6, 2.12, .9), (3.5, 3.4, .94), 'glass')
    box((2.6, 2.12, -.94), (3.5, 3.4, -.9), 'glass')
    box((2.54, 2.12, -.88), (2.58, 3.4, .88), 'glass')
    box((3.0, 2.12, .94), (3.04, 3.4, .96), 'vct_steel')                                # door frame line
    box((2.9, 2.0, .94), (3.4, 2.05, 1.12), 'deck')                                     # step plate
    box((3.52, 1.55, -.85), (3.6, 1.75, .85), 'grille')                                 # front grille
    for z in (-.7, .7):
        box((3.56, 1.82, z - .12), (3.62, 1.95, z + .12), 'lamp')                       # headlights
    box((3.15, 3.55, -.1), (3.4, 3.72, .1), 'yellow')                                   # beacon (safety trim)
    cyl((3.28, 3.72, 0), (3.28, 3.8, 0), .1, 'lamp_amber', n=10)
    # handrails round the engine bay roof and the cab step: yellow trim
    for z in (-1.9, 1.9):
        kit.rail((-2.4, 1.42, z), (2.35, 1.42, z), h=.95, mat='yellow', posts=True, toe=False)
    # ------------------------------------------------------------ the four towers and the hoist frame
    cols = [(sx * 2.25, sz * 1.9) for sx in (-1, 1) for sz in (-1, 1)]
    for cx, cz in cols:
        box((cx - .2, 1.42, cz - .2), (cx + .2, 8.4, cz + .2), 'vct_steel')
        box((cx - .26, 1.42, cz - .26), (cx + .26, 1.62, cz + .26), 'cask_steel_dark')       # base plate
        for sx in (-1, 1):
            for sz in (-1, 1):
                cyl((cx + sx * .21, 1.42, cz + sz * .21), (cx + sx * .21, 1.66, cz + sz * .21), .025, 'bolt', n=6)
        box((cx - .23, 4.55, cz - .23), (cx + .23, 4.7, cz + .23), 'vct_steel')               # a collar
        box((cx - .23, 8.0, cz - .23), (cx + .23, 8.4, cz + .23), 'vct_steel')
    # braces: along the long sides (x) and across the ends (z)
    for sz in (-1, 1):
        z = sz * 1.9
        box((-2.25, 4.45, z - .12), (2.25, 4.65, z + .12), 'vct_steel')
        box((-2.25, 7.85, z - .15), (2.25, 8.25, z + .15), 'vct_blue')
        beam3((-2.25, 1.7, z), (2.25, 4.5, z), .14, .12, 'vct_steel', up=(0, 0, 1))
        beam3((2.25, 1.7, z), (-2.25, 4.5, z), .14, .12, 'vct_steel', up=(0, 0, 1))
        beam3((-2.25, 4.7, z), (2.25, 7.85, z), .12, .1, 'vct_steel', up=(0, 0, 1))
        beam3((2.25, 4.7, z), (-2.25, 7.85, z), .12, .1, 'vct_steel', up=(0, 0, 1))
    for sx in (-1, 1):
        x = sx * 2.25
        box((x - .12, 4.45, -1.9), (x + .12, 4.65, 1.9), 'vct_steel')
        box((x - .15, 7.85, -1.9), (x + .15, 8.25, 1.9), 'vct_blue')
        beam3((x, 1.7, -1.9), (x, 4.5, 1.9), .12, .1, 'vct_steel', up=(1, 0, 0))
        beam3((x, 1.7, 1.9), (x, 4.5, -1.9), .12, .1, 'vct_steel', up=(1, 0, 0))
    # the hoist frame on top: a gearbox and winch drum over each long beam, and the sheave blocks
    for sz in (-1, 1):
        z = sz * 1.9
        box((-.9, 8.25, z - .3), (.9, 8.95, z + .3), 'vct_blue')                           # winch housing
        cyl((-.7, 8.6, z - .45), (-.7, 8.6, z + .45), .3, 'vct_steel', n=20)
        cyl((.7, 8.6, z - .45), (.7, 8.6, z + .45), .3, 'vct_steel', n=20)
        box((-1.5, 8.25, z - .22), (-.95, 8.75, z + .22), 'vct_blue_dark')                  # motor
        box((.95, 8.25, z - .22), (1.5, 8.75, z + .22), 'vct_blue_dark')
        cyl((-1.5, 8.5, z), (-1.62, 8.5, z), .16, 'chrome', n=12)
        for x in (-1.2, 1.2):
            cyl((x, 8.75, z - .12), (x, 8.82, z - .12), .05, 'lamp_amber', n=6)
    # work lights on the tower heads
    for cx, cz in cols:
        box((cx - .08, 8.4, cz - .08), (cx + .08, 8.62, cz + .08), 'cask_steel_dark')
        box((cx + (.1 if cx > 0 else -.26), 8.45, cz - .12), (cx + (.26 if cx > 0 else -.1), 8.6, cz + .12), 'lamp')
    # guide shoes on the tower braces: the cask is lowered between them and stands on the seat ring, so nothing hangs in its path;
    # the winches above carry the lifting rigging only when a cask is being picked (the crane's own hook does the lowering in the game)
    for sx in (-1, 1):
        for z in (-.7, .7):
            box((sx * 2.05 - .06, 3.0, z - .18), (sx * 2.05 + .06, 3.9, z + .18), 'cask_steel_dark')
            cyl((sx * 2.0, 3.45, z - .12), (sx * 1.84, 3.45, z - .12), .07, 'chrome', n=10)
            cyl((sx * 2.0, 3.45, z + .12), (sx * 1.84, 3.45, z + .12), .07, 'chrome', n=10)
    # the lifting rope ends are stowed on the drums: a short fall and a hook block parked under each winch
    for sz in (-1, 1):
        for x in (-.7, .7):
            cyl((x, 7.55, sz * 1.9), (x, 8.0, sz * 1.9), .03, 'rope', n=6)
            box((x - .09, 7.35, sz * 1.9 - .09), (x + .09, 7.57, sz * 1.9 + .09), 'cask_steel_dark')
    # hydraulic hoses and cable trays on the near tower
    pipe([(2.05, 1.7, 1.7), (2.05, 3.2, 1.7), (1.6, 3.2, 1.75)], .035, 'rope', n=8)
    pipe([(-2.05, 1.7, -1.7), (-2.05, 3.0, -1.7), (-1.6, 3.0, -1.75)], .035, 'rope', n=8)
    # a ladder up the aft tower on the engine bay side
    kit.ladder_y(-2.25, 2.12, 1.42, 8.0)
