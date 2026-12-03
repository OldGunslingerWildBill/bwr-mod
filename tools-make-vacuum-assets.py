#!/usr/bin/env python3
"""Textures and block models of the condenser vacuum and gas recovery machines (A63). Original work: flat painted tiles and box models. These are only the old compact one-block units (formed=false, kept for old worlds); the full-size machines are tools-export-vacuum.py.
Run from anywhere; rewrites mod/src/main/resources/assets/bwr/{textures/block/offgas,models/block/*,models/item/plenum_valve_kit.json}."""
import json, os, random
from PIL import Image
ROOT = os.path.dirname(os.path.abspath(__file__))
A = os.path.join(ROOT, "mod/src/main/resources/assets/bwr")
COL = {"steel_blue": (92, 124, 150), "brass": (150, 128, 82), "steam_red": (166, 104, 48), "pump_green": (52, 108, 82),
       "motor_blue": (45, 92, 154), "charcoal": (52, 54, 58), "band_yellow": (204, 170, 48), "base_dark": (58, 63, 68), "purple": (44, 108, 110),
       "shell_grey": (150, 156, 160)}
os.makedirs(os.path.join(A, "textures/block/offgas"), exist_ok=True)
rnd = random.Random(63)
for name, (r, g, b) in COL.items():
    im = Image.new("RGB", (16, 16))
    for x in range(16):
        for y in range(16):
            n = rnd.randint(-5, 5)
            edge = -14 if x in (0, 15) or y in (0, 15) else 0
            im.putpixel((x, y), tuple(max(0, min(255, c + n + edge)) for c in (r, g, b)))
    im.save(os.path.join(A, "textures/block/offgas/%s.png" % name))
# plenum valve kit icon: a brass hand wheel on a stem
ic = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
for x in range(16):
    for y in range(16):
        d = ((x - 7.5) ** 2 + (y - 6.5) ** 2) ** .5
        if 4 <= d <= 6: ic.putpixel((x, y), (184, 148, 69, 255))
        if x in (7, 8) and 7 <= y <= 14: ic.putpixel((x, y), (120, 124, 130, 255))
        if y in (13, 14) and 4 <= x <= 11: ic.putpixel((x, y), (92, 124, 150, 255))
        if x in (7, 8) and y in (5, 6, 7, 8) or y in (6, 7) and 5 <= x <= 10: ic.putpixel((x, y), (217, 178, 43, 255))
ic.save(os.path.join(A, "textures/item/plenum_valve_kit.png"))
json.dump({"parent": "minecraft:item/generated", "textures": {"layer0": "bwr:item/plenum_valve_kit"}}, open(os.path.join(A, "models/item/plenum_valve_kit.json"), "w"), indent=2)

T = {k: "bwr:block/offgas/" + k for k in COL}
T["flange"] = "bwr:block/pipes/flange_steel"
T["particle"] = T["steel_blue"]

def box(a, b, tex, rot=None):
    e = {"from": a, "to": b, "faces": {d: {"texture": "#" + tex} for d in ("north", "east", "south", "west", "up", "down")}}
    if rot: e["rotation"] = rot
    return e

def cyl(axis, a, b, tex):
    """A chamfered cylinder: two overlapping boxes (full width one way, 80% the other), from corner a to corner b along axis 'x','y' or 'z'."""
    cross = [i for i, ax in enumerate("xyz") if ax != axis]
    out = []
    for full in cross:
        lo, hi = list(a), list(b)
        other = cross[1] if full == cross[0] else cross[0]
        inset = (b[other] - a[other]) * 0.1
        lo[other] += inset
        hi[other] -= inset
        out.append(box(lo, hi, tex))
    return out

def save(name, els):
    json.dump({"textures": T, "elements": els, "display": {"gui": {"rotation": [25, 225, 0], "scale": [0.6, 0.6, 0.6]}}},
              open(os.path.join(A, "models/block/%s.json" % name), "w"), indent=2)

def flange_z(z0, z1, c=8, w=6):
    return box([c - w / 2, c - w / 2, z0], [c + w / 2, c + w / 2, z1], "flange")

# --- SJAE: facing north (discharge north, suction south, steam up). Two stages on an inter- and an after-condenser shell.
sj = []
sj += [box([1, 0, 0], [15, 1.5, 16], "base_dark")]
sj += cyl("z", [3, 1.5, 6], [13, 10, 15], "steel_blue")           # inter-condenser shell
sj += [box([2.5, 3, 5.5], [13.5, 4, 6], "shell_grey"), box([2.5, 7, 5.5], [13.5, 8, 6], "shell_grey")]
sj += cyl("z", [4.5, 1.5, 1.5], [11.5, 8, 5.5], "steel_blue")     # after-condenser shell
sj += [box([5, 5, 14.5], [11, 11, 16], "flange"), box([6.5, 6.5, 12], [9.5, 9.5, 14.5], "shell_grey")]   # suction nozzle and flange
sj += [box([5, 5, 0], [11, 11, 1], "flange"), box([6.5, 6.5, 1], [9.5, 9.5, 2], "shell_grey")]            # discharge flange
# stage 1: steam chest (red) at the south end, long slim nozzle and diffuser (brass) running north, on top of the inter-condenser shell
sj += [box([6, 10, 12], [10, 14, 15], "steam_red"), box([6.8, 14, 12.8], [9.2, 16, 14.2], "flange")]       # chest and steam inlet up
sj += [box([6.8, 10.5, 8], [9.2, 12.5, 12], "brass"), box([7.2, 10.8, 3], [8.8, 12.2, 8], "brass"), box([7.5, 11, 2], [8.5, 12, 3], "brass")]
# stage 2: second chest and ejector on the west side, discharging into the after-condenser
sj += [box([2, 9, 6], [5, 12, 9], "steam_red"), box([3, 10, 3], [4.2, 11.2, 6], "brass"), box([3.2, 10.2, 2], [4, 11, 3], "brass")]
sj += [box([3, 9, 9], [4.2, 10.2, 12], "brass"), box([4, 12, 12], [6, 13.2, 13], "brass")]                 # steam crossover pipe
sj += [box([11, 9, 3], [13, 11, 6], "brass")]                                                              # drain loop seal
save("steam_jet_air_ejector", sj)

# --- CAR pump: liquid-ring vacuum pump (green head and separator) with a blue motor on a skid. Suction south, discharge north.
car = []
car += [box([0, 0, 0], [16, 3, 16], "base_dark"), box([0.5, 3, 2], [3.5, 5, 14], "base_dark")]
car += cyl("z", [2.5, 3, 3], [9.5, 12, 13], "pump_green")        # pump head (casing)
car += [box([5, 6, 13], [11, 10, 16], "flange"), box([6.5, 6.5, 10], [9.5, 9.5, 13], "pump_green"),
        box([5, 6, 0], [11, 10, 1], "flange"), box([6.5, 6.5, 1], [9.5, 9.5, 3], "pump_green")]
car += cyl("x", [9.5, 3.5, 4], [15, 11, 12], "motor_blue")       # motor
car += [box([15, 5, 6], [16, 9, 10], "base_dark"), box([9.2, 5, 7], [9.8, 9, 9], "brass")]                # fan cowl and coupling
car += cyl("y", [3.5, 12, 5], [8.5, 16, 11], "pump_green")       # seal-water separator tank on top
car += [box([10, 11, 7.5], [13, 12.5, 8.5], "steam_red")]        # motor terminal box
save("car_pump", car)

# --- Off-gas holdup bed: two tall charcoal vessels with domed heads, yellow bands, a header and a small recombiner skid. Inlet on the south.
og = []
og += [box([0, 0, 0], [16, 1, 16], "base_dark")]
for x0 in (1, 9):
    og += cyl("y", [x0, 1, 3], [x0 + 6, 13, 11], "charcoal")
    og += [box([x0 + 1, 13, 4], [x0 + 5, 14.5, 10], "charcoal"), box([x0 + 2, 14.5, 5], [x0 + 4, 15.5, 9], "charcoal")]
    og += [box([x0 - 0.1, 4, 2.9], [x0 + 6.1, 5, 11.1], "band_yellow"), box([x0 - 0.1, 9, 2.9], [x0 + 6.1, 10, 11.1], "band_yellow")]
og += [box([6, 3, 11], [10, 6, 15], "pump_green"), box([6.5, 6, 11.5], [9.5, 7, 14.5], "brass")]               # recombiner skid
og += [box([5, 5, 14.5], [11, 11, 16], "flange"), box([6.5, 6.5, 13], [9.5, 9.5, 14.5], "shell_grey")]        # inlet nozzle and flange
og += [box([6, 2, 8], [10, 3, 11], "shell_grey")]                                                              # header between the vessels
save("off_gas_holdup_bed", og)

# --- Fission gas recovery station: a gas drum with a bundle hatch, valve lines and a purple gas band, on a frame.
fg = []
fg += [box([1, 0, 1], [15, 2, 15], "base_dark"), box([1, 2, 1], [2, 8, 2], "base_dark"), box([14, 2, 1], [15, 8, 2], "base_dark"),
       box([1, 2, 14], [2, 8, 15], "base_dark"), box([14, 2, 14], [15, 8, 15], "base_dark")]
fg += cyl("y", [3, 2, 3], [13, 12, 13], "steel_blue")
fg += [box([3.9, 6, 2.9], [12.1, 7.5, 13.1], "purple")]
fg += [box([5, 12, 5], [11, 14, 11], "brass"), box([6.5, 14, 6.5], [9.5, 15, 9.5], "flange"), box([7.4, 15, 7.4], [8.6, 16, 8.6], "steam_red")]
fg += [box([13, 8, 6.5], [16, 9.5, 8], "brass"), box([0, 8, 8.5], [3, 9.5, 10], "brass"), box([14.5, 7, 6], [16, 11, 9.5], "steam_red")]
fg += [box([2, 3, 0], [14, 4.5, 3], "motor_blue")]                                                              # vacuum pump and power skid
save("fission_gas_station", fg)
print("wrote textures and models")
