"""Renders the makeover mockups (proposal pictures only).

usage: python mockups.py <ascii.png> <docs/gui-makeover dir>

<ascii.png> is the vanilla font sheet, extracted from the game's resource jar, e.g.
  unzip -j mod/build/moddev/artifacts/neoforge-*-client-extra-aka-minecraft-resources.jar assets/minecraft/textures/font/ascii.png
It is only read, never copied into the repository.

Every mockup is drawn at the screen's real GUI size (the size GuiScreenCheck reports for the current screen) and
enlarged 3x with nearest-neighbour, next to the current screen's GUI-scale-3 shot from current/.
"""
import math
import os
import random
import sys

from PIL import Image

from kit import Canvas, Font, T, T_LIGHT, mix, rgb

GREEN, AMBER, RED = 0x3FAE6A, 0xE0A520, 0xD64545


# ---------------------------------------------------------------- reactor panel, 384 x 224
def core_map(c, x, y, cells=31, pitch=5, alarms=False):
    random.seed(7)
    r = cells / 2.0
    for j in range(cells):
        for i in range(cells):
            dx, dy = i + 0.5 - r, j + 0.5 - r
            d = math.hypot(dx, dy)
            if d > r - 0.2:
                continue
            if i % 4 == 1 and j % 4 == 1 and d < r - 2:
                col = 0x101412
            else:
                f = max(0.0, math.cos(d / r * 1.45)) * (0.92 + 0.08 * random.random())
                if f < 0.5:
                    col = mix(0x8FA08A, 0xE6D24E, f / 0.5)
                elif f < 0.8:
                    col = mix(0xE6D24E, 0xF29A4A, (f - 0.5) / 0.3)
                else:
                    col = mix(0xF29A4A, 0xF0604E, (f - 0.8) / 0.2)
            c.fill(x + i * pitch, y + j * pitch, pitch - 1, pitch - 1, col)


def reactor(font, tokens=T, alarms=False):
    W, H = 384, 224
    c = Canvas(W, H, font, tokens)
    t = c.t
    c.panel(0, 0, W, H, "REACTOR CONTROL PANEL", hazard=True)
    c.tabs(W - 14 - 3 * 42, 4, ["FLUX", "RODS", "INFO"], 0)
    c.tile(176, 4, 62, 13, ["SHUTDOWN"], 'INFO', True)

    # annunciator row: one window per condition the screen already colours a row for
    tiles = [("SCRAM", 'ALARM', alarms), ("POWER", 'CAUTION', alarms), ("PRESS", 'CAUTION', alarms),
             ("LEVEL", 'ALARM', alarms), ("PERIOD", 'ALARM', alarms), ("CLAD T", 'ALARM', alarms),
             ("ACCUM", 'CAUTION', alarms)]
    tx = 8
    for name, status, lit in tiles:
        c.tile(tx, 25, 43, 13, [name], status, lit)
        tx += 44

    # core map in an instrument bezel
    c.well(8, 41, 160, 159)
    core_map(c, 8 + 3, 41 + 2)
    c.label("0 %", 9, 205)
    for i in range(98):
        f = i / 97.0
        col = mix(0x3050E0, 0xE6D24E, f / 0.55) if f < 0.55 else mix(0xE6D24E, 0xF0604E, (f - 0.55) / 0.45)
        c.fill(30 + i, 204, 1, 9, col)
    c.frame(29, 203, 100, 11, 0x060807)
    c.label("100 %", 133, 205)

    # headline instruments
    mx, mw = 172, 140
    c.display(mx, 40, 68, 29, "112.0" if alarms else "87.4", "Power", "%", 'CAUTION' if alarms else None)
    c.display(mx + 72, 40, 68, 29, "1301" if alarms else "1008", "Press.", "psig", 'CAUTION' if alarms else None)

    # level: edgewise meter with its zones (the same limits the row colouring uses)
    c.label("Level", mx + 1, 72)
    if alarms:
        c.lamp(mx + 84, 72, 'ALARM')
    c.text_r("-12.4" if alarms else "33.2", mx + mw - 14, 72, t['ALARM'] if alarms else t['TEXT_PRIMARY'])
    c.label("in", mx + mw - 10, 72)
    c.edgewise_h(mx, 81, mw, 0.18 if alarms else 0.55, zones=[(0.0, 0.25, RED), (0.25, 0.4, AMBER), (0.4, 0.75, GREEN), (0.75, 1.0, AMBER)], h=11)

    rows = [("Thermal", "3,714" if alarms else "2,905", "MWth", None),
            ("dP/dt", "4.8" if alarms else "0.1", "psi/s", None),
            ("Core flow", "82.0", "%", None),
            ("Steam flow", "1,612", "kg/s", None),
            ("Reactivity", "1.04" if alarms else "0.00", "$", 'ALARM' if alarms else None),
            ("SRM rate", "3.40e+04", "cps", None),
            ("SRM period", "inf", "", None),
            ("IRM period", "-38.2" if alarms else "94.7", "s", None),
            ("Fuel temp", "702", "C", None),
            ("Peak clad", "1,214" if alarms else "318", "C", 'ALARM' if alarms else None),
            ("Void", "41.2", "%", None),
            ("Accum.", "118/137" if alarms else "137/137", "", 'CAUTION' if alarms else 'NORMAL')]
    ry = 95
    for i, (label, value, unit, status) in enumerate(rows):
        c.row(mx, ry + i * 10, mw, label, value, unit, status, unit_w=28, win=54, lamp_in_unit=(unit == ''))
    # controls: the scram behind a guard frame, then the rod group, then the vessel group
    bx, bw = 316, 60
    c.scram(bx, 25, bw, 28)
    by = 57
    c.button(bx, by, bw, "Reset")
    by += 23
    c.fill(bx, by, bw, 1, t['BEVEL_DARK']); c.fill(bx, by + 1, bw, 1, t['BEVEL_LIGHT'])
    by += 4
    for label in ("Insert rod", "Pull rod", "All in (00)", "All out (48)"):
        c.button(bx, by, bw, label)
        by += 22
    by += 1
    c.fill(bx, by, bw, 1, t['BEVEL_DARK']); c.fill(bx, by + 1, bw, 1, t['BEVEL_LIGHT'])
    by += 4
    for label in ("Lift head", "Refuel"):
        c.button(bx, by, bw, label)
        by += 22
    return c


# ---------------------------------------------------------------- pump panel, 392 x 208
def pump(font, tokens=T):
    W, H = 392, 208
    c = Canvas(W, H, font, tokens)
    t = c.t
    c.panel(0, 0, W, H, "RHR / LPCI PUMP")
    # who holds control, as a lit window in the title rail
    c.tile(W - 14 - 86, 4, 86, 13, ["PANEL CONTROL"], 'INFO', True)

    # --- pump card
    x, y, w, h = 8, 26, 208, 174
    c.card(x, y, w, h, "Pump", lamp='NORMAL')
    # state window + speed meter (pointer = actual, blue bug = target)
    c.label("State", x + 9, y + 16)
    c.tile(x + 8, y + 26, 58, 20, ["RUNNING"], 'NORMAL', True)
    c.display(x + 70, y + 16, 62, 30, "61.2", "Actual", "%")
    c.display(x + 136, y + 16, 64, 30, "65.0", "Target", "%")
    c.edgewise_h(x + 8, y + 50, w - 16, 0.612, demand=0.65, h=14,
                 labels=[(0, "0"), (0.5, "50"), (1.0, "100")])
    # mimic: where the water comes from and goes, drawn from fields the menu already carries
    my = y + 79
    c.well(x + 8, my, w - 16, 28)
    wt = t['WATER']
    c.nameplate(x + 12, my + 9, "POOL", w=30)
    c.fill(x + 42, my + 14, 40, 2, wt)
    c.fill(x + 60, my + 12, 2, 6, wt); c.fill(x + 62, my + 13, 1, 4, wt); c.fill(x + 63, my + 14, 1, 2, wt)
    # pump symbol: circle with a discharge triangle
    px, py = x + 96, my + 15
    c.d.ellipse((px - 9, py - 9, px + 9, py + 9), outline=rgb(0xC8CEC8), fill=rgb(t['SURFACE']))
    c.d.polygon([(px - 4, py - 5), (px - 4, py + 5), (px + 6, py)], fill=rgb(t['NORMAL']))
    c.fill(x + 106, my + 14, 34, 2, wt)
    c.fill(x + 122, my + 12, 2, 6, wt); c.fill(x + 124, my + 13, 1, 4, wt); c.fill(x + 125, my + 14, 1, 2, wt)
    c.nameplate(x + 140, my + 9, "RHR HX", w=42)
    c.label("SDC", x + 186 - 2, my + 3) if False else None
    c.text("Suction", x + 44, my + 3, 0xB4BBB2)
    c.text("Disch.", x + 108, my + 3, 0xB4BBB2)
    ry = y + 111
    for i, (label, value, unit) in enumerate([("Water flow", "1,480.3", "kg/s"), ("Pressure rise", "412.7", "psi"),
                                               ("Water temperature", "38.4", "C"), ("Stored energy", "8,400,000", "FE")]):
        c.row(x + 8, ry + i * 12, w - 16, label, value, unit, unit_w=28, win=62)
    c.label("Drive: electric motor", x + 8, ry + 51)

    # --- controls card
    x2, w2 = 220, 164
    c.card(x2, y, w2, h, "Controls")
    cx, cw = x2 + 8, w2 - 16
    c.label("Speed demand", cx, y + 18)
    c.text_r("%", cx + cw - 1, y + 18, t["TEXT_SECONDARY"])
    c.field(cx, y + 28, cw - 54, "65.0", h=20)
    c.label("%", cx + cw - 50 - 12, y + 36) if False else None
    c.button(cx + cw - 50, y + 28, 50, "Apply", 'primary')
    yy = y + 53
    for name, positions, index in (("Pump", ["STOP", "START"], 1),
                                   ("Control from", ["PANEL", "REDSTONE", "COMPUTER"], 0),
                                   ("Suction from", ["TANK / PIPE", "POOL"], 1),
                                   ("Mode", ["INJECT", "POOL", "SHUTDOWN"], 2)):
        c.label(name, cx, yy)
        c.selector(cx, yy + 9, cw, positions, index, h=20)
        yy += 30
    return c


# ---------------------------------------------------------------- fuel fabricator, 416 x 224
def fabricator(font, tokens=T):
    W, H = 416, 224
    c = Canvas(W, H, font, tokens)
    t = c.t
    c.panel(0, 0, W, H, "FUEL FABRICATOR")
    c.tile(W - 14 - 62, 4, 62, 13, ["WORKING"], 'NORMAL', True)

    # --- item route (the four slots stay where the menu puts them)
    x, y, w = 8, 26, 164
    c.card(x, y, w, 96, "Item route")
    c.button(x + 8, y + 18, 22, "<")
    c.well(x + 33, y + 18, w - 66, 20)
    c.seg(x + 33 + (w - 66 - c.seg_w("3.50", 1) - 12) // 2, y + 24, "3.50", 0xF0EEE2, 1)
    c.text("%", x + 33 + (w - 66 + c.seg_w("3.50", 1)) // 2 - 2, y + 24, 0xB4BBB2)
    c.button(x + w - 30, y + 18, 22, ">")
    c.label("Costs 29 uranium, 4 steel", x + 8, y + 42)
    sx = [x + 14, x + 50, x + 96, x + 132]
    caps = ["Uranium", "Steel", "Fuel", "Depleted"]
    for i in range(4):
        c.text_c(caps[i], sx[i] + 9, y + 55, 0xB4BBB2)
        c.slot(sx[i], y + 66, tag=t['INFO'] if i < 2 else t['CAUTION'])
    c.item(sx[0] + 1, y + 67, 0x6FCF6A)
    c.item(sx[1] + 1, y + 67, 0x9AA0A4)
    c.item(sx[2] + 1, y + 67, 0xB9C0BE, 'rod')
    c.item(sx[3] + 1, y + 67, 0x5A5F58)
    # progress arrow between the feed slots and the product slots: fills left to right
    ax, ay = sx[1] + 21, y + 71
    for i in range(22):
        on = i < 11
        hh = 4 if i < 15 else max(0, (22 - i)) + 1
        c.fill(ax + i, ay + 4 - hh // 2, 1, hh if i < 15 else hh, t['NORMAL'] if on else 0x4A544E)
    c.inventory(x + 2, y + 104, pad=2)

    # --- right column
    rx = x + w + 6
    rw = W - 8 - rx - 30
    c.card(rx, y, rw, 68, "Item assembly", lamp='NORMAL')
    for i, (label, value, unit) in enumerate([("Uranium in", "29 / 29", "ingots"), ("Steel in", "6 / 4", "ingots"),
                                               ("Depleted U held", "24", "ingots")]):
        c.row(rx + 8, y + 17 + i * 11, rw - 16, label, value, unit, unit_w=36, win=50)
    c.label("Progress", rx + 8, y + 54)
    c.bar(rx + 60, y + 53, rw - 60 - 46, 0.492, t['NORMAL'])
    c.text_r("49.2 %", rx + rw - 8, y + 54, 0xF0EEE2)

    y2 = y + 72
    c.card(rx, y2, rw, 102, "Chemical batch", lamp='INFO')
    for i, (label, value, unit) in enumerate([("Heavy metal", "61.3 / 180", "kg HM"), ("Fissile", "4.1", "%")]):
        c.row(rx + 8, y2 + 17 + i * 11, rw - 16, label, value, unit, unit_w=36, win=62)
    c.label("Would make", rx + 8, y2 + 42)
    c.well(rx + 8, y2 + 51, rw - 16, 13)
    c.text_c("LEU 4.1% UO2 assembly", rx + rw // 2, y2 + 54, t['INFO'])
    c.label("Progress", rx + 8, y2 + 70)
    c.bar(rx + 60, y2 + 69, rw - 60 - 46, 0.341, t['NORMAL'])
    c.text_r("34.1 %", rx + rw - 8, y2 + 70, 0xF0EEE2)
    c.label("Feed: uranium oxide 0.82 kg/s", rx + 8, y2 + 82)
    c.label("from a Mekanism pipe", rx + 8, y2 + 91)

    # --- energy column, full height
    ex = W - 8 - 26
    c.card(ex, y, 26, 174)
    c.text_c("FE", ex + 13, y + 5, t['ACCENT'])
    c.column(ex + 6, y + 16, 132, 0.74, t['ENERGY'], w=14, ticks=8)
    c.text_c("740", ex + 13, y + 152, 0xF0EEE2)
    c.text_c("k", ex + 13, y + 162, 0xB4BBB2)
    return c


# ---------------------------------------------------------------- the widget kit on one sheet
def kit_sheet(font, tokens=T, title="WIDGET KIT - PALETTE A (GUNMETAL)"):
    W, H = 470, 348
    c = Canvas(W, H, font, tokens)
    t = c.t
    c.panel(0, 0, W, H, title)
    c.tabs(W - 14 - 3 * 42, 4, ["TAB A", "TAB B", "TAB C"], 0)

    def cap(s, x, y):
        c.text(s, x, y, t['TEXT_DISABLED'] if not t.get('LIGHT') else 0x2A302B)

    # column 1
    c.card(8, 26, 150, 142, "Sub-panel", lamp='NORMAL')
    c.row(16, 44, 134, "Readout", "1,008", "psig", unit_w=28, win=50)
    c.row(16, 56, 134, "Caution", "1,301", "psig", 'CAUTION', unit_w=28, win=50)
    c.row(16, 68, 134, "Alarm", "-12.4", "in", 'ALARM', unit_w=28, win=50)
    c.row(16, 80, 134, "Normal", "137/137", "", 'NORMAL', unit_w=28, win=50, lamp_in_unit=True)
    c.display(16, 96, 64, 27, "87.4", "POWER", "%")
    c.display(84, 96, 66, 27, "1301", "PRESS", "psig", 'CAUTION')
    c.label("Bar graph", 16, 129)
    c.bar(70, 128, 80, 0.62, t['NORMAL'])
    c.label("Edgewise", 16, 146)
    c.edgewise_h(70, 142, 80, 0.61, demand=0.65, zones=[(0, 0.2, RED), (0.2, 0.8, GREEN), (0.8, 1, AMBER)], h=13)

    # column 2: lamps and annunciator
    c.card(162, 26, 150, 142, "Annunciator")
    names = [("SCRAM", 'ALARM', True), ("PRESS", 'CAUTION', True), ("LEVEL", 'ALARM', False),
             ("PERIOD", 'ALARM', False), ("READY", 'NORMAL', True), ("AUTO", 'INFO', True)]
    for i, (n, s, lit) in enumerate(names):
        c.tile(170 + (i % 3) * 45, 44 + (i // 3) * 17, 45, 17, [n], s, lit)
    c.tile(170, 82, 67, 22, ["TURBINE", "TRIP"], 'ALARM', True)
    c.tile(238, 82, 67, 22, ["LUBE OIL", "LOW"], 'CAUTION', False)
    lx = 170
    for s in ('NORMAL', 'CAUTION', 'ALARM', 'INFO'):
        c.lamp(lx, 112, s)
        c.lamp(lx + 10, 112, s, lit=False)
        lx += 34
    c.label("lit / dark lamps", 170, 124)
    c.chart(170, 136, 135, 28, [[0.5 + 0.3 * math.sin(i / 6.0) for i in range(60)], [0.3 + 0.002 * i * i / 6 for i in range(60)]], [0xC0281C, 0x1B4FA8])

    # column 3: gauges and columns
    c.card(316, 26, 146, 142, "Gauges")
    c.dial(346, 70, 20, 0.7, zones=[(0, 0.75, GREEN), (0.75, 0.9, AMBER), (0.9, 1.0, RED)])
    c.text_c("rpm", 346, 96, t['TEXT_SECONDARY'])
    c.edgewise_v(376, 44, 62, 0.55, demand=0.6, zones=[(0, 0.2, RED), (0.2, 0.8, GREEN), (0.8, 1, AMBER)])
    for i, (col, f, n) in enumerate([(t['WATER'], 0.77, "H2O"), (t['STEAM'], 0.4, "STM"), (t['OIL'], 0.68, "OIL"), (t['ENERGY'], 0.9, "FE")]):
        c.column(398 + i * 16, 44, 62, f, col, w=13)
    c.label("H2O STM OIL FE", 380, 110) if False else None
    c.text("W  S  O  E", 401, 109, t['TEXT_SECONDARY'])
    c.label("Level", 324, 124)
    c.edgewise_h(324, 134, 130, 0.33, zones=[(0.0, 0.25, RED), (0.25, 0.4, AMBER), (0.4, 0.75, GREEN), (0.75, 1.0, AMBER)], h=12)
    c.label("in", 444, 152) if False else None

    # row 2: controls
    c.card(8, 172, 228, 168, "Controls")
    c.button(16, 190, 60, "Secondary")
    c.button(80, 190, 60, "Apply", 'primary')
    c.button(144, 190, 60, "Disabled", disabled=True)
    c.scram(16, 214, 60, 28)
    c.button(80, 218, 60, "Abort", 'danger')
    c.button(144, 218, 84, "AC pump", lamp=('NORMAL', True))
    c.label("Control", 16, 254)
    c.selector(58, 248, 170, ["PANEL", "REDSTONE", "COMPUTER"], 0)
    c.label("Demand", 16, 278)
    c.field(58, 272, 60, "65.0")
    c.selector(124, 272, 104, ["STOP", "START"], 1)
    c.label("Tooltip", 16, 314)
    c.tooltip(58, 304, ["Start pump", "Disabled: a computer holds"], w=170)

    # row 2: slots
    c.card(240, 172, 222, 168, "Slots and plates")
    for i in range(4):
        c.slot(250 + i * 22, 192, tag=t['INFO'] if i < 2 else t['CAUTION'] if i == 3 else None)
    c.item(251, 193, 0x6FCF6A)
    c.item(251 + 44, 193, 0xB9C0BE, 'rod')
    c.label("in", 256, 216)
    c.label("in", 278, 216)
    c.label("out", 318, 216)
    c.nameplate(350, 192, "RHR PUMP 2A", bold=True)
    c.nameplate(350, 208, "DIV 2")
    c.hazard(250, 232, 202, 5)
    c.label("Hazard stripe: only for scram, abort", 250, 242)
    c.label("and other irreversible controls.", 250, 252)
    c.fill(250, 270, 202, 1, t['BEVEL_DARK']); c.fill(250, 271, 202, 1, t['BEVEL_LIGHT'])
    c.label("Engraved demarcation line", 250, 276)
    c.label("Status = colour + mark + word:", 250, 298)
    for i, s in enumerate(('NORMAL', 'CAUTION', 'ALARM', 'INFO')):
        c.lamp(250 + i * 52, 312, s)
        c.text(s.capitalize(), 260 + i * 52, 312, t[s])
    return c


# ---------------------------------------------------------------- composition
def side_by_side(font, current_png, mock, out, caption_a="CURRENT (GUI scale 3)", caption_b="PROPOSED (same GUI size, 3x)"):
    cur = Image.open(current_png).convert("RGB")
    m = mock.scaled(3)
    pad, head = 24, 40
    W = cur.width + m.width + pad * 3
    H = max(cur.height, m.height) + head + pad
    sheet = Image.new("RGB", (W, H), (18, 20, 19))
    cap = Canvas(W // 2, 12, font, T, bg=0x121413)
    cap.text(caption_a, pad // 2, 2, 0xB4BBB2)
    cap.text(caption_b, (cur.width + pad * 2) // 2, 2, 0xE6DDB8)
    sheet.paste(cap.im.resize((cap.w * 2, cap.h * 2), Image.NEAREST), (0, 8))
    sheet.paste(cur, (pad, head + (H - head - pad - cur.height) // 2))
    sheet.paste(m, (cur.width + pad * 2, head + (H - head - pad - m.height) // 2))
    sheet.save(out, optimize=True)


def main():
    font = Font(sys.argv[1])
    base = sys.argv[2]
    cur = os.path.join(base, "current")
    out = os.path.join(base, "mockups")
    os.makedirs(out, exist_ok=True)

    r = reactor(font)
    r.scaled(3).save(os.path.join(out, "reactor-panel-proposed.png"), optimize=True)
    side_by_side(font, os.path.join(cur, "00-reactor-flux.png"), r, os.path.join(out, "reactor-panel-side-by-side.png"))
    ra = reactor(font, alarms=True)
    side_by_side(font, os.path.join(cur, "125-reactor-flux-alarms.png"), ra, os.path.join(out, "reactor-panel-alarms-side-by-side.png"))

    p = pump(font)
    p.scaled(3).save(os.path.join(out, "pump-proposed.png"), optimize=True)
    side_by_side(font, os.path.join(cur, "13-pump-rhr.png"), p, os.path.join(out, "pump-side-by-side.png"))

    f = fabricator(font)
    f.scaled(3).save(os.path.join(out, "fuel-fabricator-proposed.png"), optimize=True)
    side_by_side(font, os.path.join(cur, "69-fabricator.png"), f, os.path.join(out, "fuel-fabricator-side-by-side.png"))

    kit_sheet(font).scaled(3).save(os.path.join(out, "widget-kit-palette-a.png"), optimize=True)
    kit_sheet(font, T_LIGHT, "WIDGET KIT - PALETTE B (BOARD GREEN)").scaled(3).save(os.path.join(out, "widget-kit-palette-b.png"), optimize=True)
    pl = pump(font, T_LIGHT)
    side_by_side(font, os.path.join(out, "pump-proposed.png"), pl, os.path.join(out, "pump-palette-a-vs-b.png"),
                 "PALETTE A: GUNMETAL", "PALETTE B: BOARD GREEN")


if __name__ == "__main__":
    main()
