"""Drawing kit for the GUI makeover mockups (proposal only: nothing here ships in the mod).

Everything is drawn from scratch with rectangle fills at GUI-pixel size, the way the mod's Ui class draws, so a mockup
is a fair picture of what a fills-only reskin can do. Text uses the vanilla bitmap font, read from a copy of
ascii.png that the caller extracts from the game's own resource jar (it is Mojang's file: it is NOT committed here).
"""
import math

from PIL import Image, ImageDraw

# ---------------------------------------------------------------- tokens (proposal A: "benchboard gunmetal")
T = dict(
    PANEL=0x262C29, SURFACE=0x2D3430, RAISED=0x303733, RAISED_HOVER=0x343C37, RAISED_PRESSED=0x1C211E,
    INSET=0x0B0E0C, TITLEBAR=0x1A1F1C,
    BORDER=0x4A544E, BORDER_STRONG=0x7A867F, RULE=0x39423D, FOCUS=0xFFFFFF,
    BEVEL_LIGHT=0x5C6861, BEVEL_DARK=0x121513,
    TEXT_PRIMARY=0xF0EEE2, TEXT_SECONDARY=0xB4BBB2, TEXT_DISABLED=0x9BA39C, ACCENT=0xE6DDB8,
    PLATE=0xDAD6C4, PLATE_INK=0x1C1C1A,
    FACE=0xE9E5D4, INK=0x202020, POINTER=0xD03010, DEMAND=0x1B6FE0, BEZEL=0x23282C,
    NORMAL=0x62D690, CAUTION=0xF2B93B, ALARM=0xFF7B7B, INFO=0x6FBAFF, OFF=0xB4BBB2,
    PRIMARY=0x1F5F9E, PRIMARY_BORDER=0x5AA5EE, DANGER=0xA02C2C, DANGER_BORDER=0xE06A6A, ON_FILL=0xFFFFFF,
    HAZ_Y=0xE2B714, HAZ_K=0x15140F,
    WATER=0x3F8FD8, STEAM=0xC9D3D8, OIL=0xB98A2E, ENERGY=0xE8C53A,
    LAMP_OFF=0x2A2F2C, GLASS=0x0A0C0B,
)
# proposal B: light "control-room paint" (pale green-grey board, black instrument cut-outs, black engraved legends)
T_LIGHT = dict(T, PANEL=0xA7B3A4, SURFACE=0xB4BFB0, TITLEBAR=0x1A1F1C,
               BORDER=0x6F7B6E, BORDER_STRONG=0x3F4841, RULE=0x8F9B8D, BEVEL_LIGHT=0xD6DED2, BEVEL_DARK=0x4C564D,
               TEXT_SECONDARY=0x1E2420, ACCENT=0xE6DDB8, LIGHT=True)


def rgb(c):
    if not isinstance(c, int):
        return c
    return (c >> 16 & 255, c >> 8 & 255, c & 255)


def lum(c):
    def ch(v):
        v /= 255.0
        return v / 12.92 if v <= 0.03928 else ((v + 0.055) / 1.055) ** 2.4
    r, g, b = rgb(c)
    return 0.2126 * ch(r) + 0.7152 * ch(g) + 0.0722 * ch(b)


def contrast(a, b):
    la, lb = lum(a), lum(b)
    return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)


def mix(a, b, t):
    ra, rb = rgb(a), rgb(b)
    return tuple(int(round(ra[i] + (rb[i] - ra[i]) * t)) for i in range(3))


# ---------------------------------------------------------------- font
class Font:
    def __init__(self, ascii_png):
        im = Image.open(ascii_png).convert("RGBA")
        self.glyphs = {}
        for code in range(32, 127):
            cx, cy = (code % 16) * 8, (code // 16) * 8
            cell = im.crop((cx, cy, cx + 8, cy + 8))
            cols = [x for x in range(8) if any(cell.getpixel((x, y))[3] > 0 for y in range(8))]
            w = (max(cols) + 1) if cols else 3
            bits = [[cell.getpixel((x, y))[3] > 0 for x in range(w)] for y in range(8)]
            self.glyphs[chr(code)] = (w, bits)

    def width(self, s, bold=False):
        return sum(self.glyphs.get(ch, self.glyphs['?'])[0] + 1 + (1 if bold else 0) for ch in s)

    def draw(self, im, s, x, y, colour, scale=1, bold=False):
        px = im.load()
        col = rgb(colour)
        W, H = im.size
        for ch in s:
            w, bits = self.glyphs.get(ch, self.glyphs['?'])
            for gy in range(8):
                for gx in range(w):
                    if bits[gy][gx]:
                        for b in ((0, 1) if bold else (0,)):
                            for sy in range(scale):
                                for sx in range(scale):
                                    X, Y = x + (gx + b) * scale + sx, y + gy * scale + sy
                                    if 0 <= X < W and 0 <= Y < H:
                                        px[X, Y] = col
            x += (w + 1 + (1 if bold else 0)) * scale
        return x


class Canvas:
    """A GUI-pixel canvas with the makeover primitives. Every primitive is a handful of rectangle fills."""

    def __init__(self, w, h, font, tokens=T, bg=0x101010):
        self.t = tokens
        self.font = font
        self.im = Image.new("RGB", (w, h), rgb(bg))
        self.d = ImageDraw.Draw(self.im)
        self.w, self.h = w, h

    # -- basics
    def fill(self, x, y, w, h, c):
        if w > 0 and h > 0:
            self.d.rectangle((x, y, x + w - 1, y + h - 1), fill=rgb(c))

    def frame(self, x, y, w, h, c):
        self.fill(x, y, w, 1, c)
        self.fill(x, y + h - 1, w, 1, c)
        self.fill(x, y, 1, h, c)
        self.fill(x + w - 1, y, 1, h, c)

    def bevel(self, x, y, w, h, light, dark):
        """Raised edge: light top and left, dark bottom and right (swap the two for a recess)."""
        self.fill(x, y, w, 1, light)
        self.fill(x, y, 1, h, light)
        self.fill(x, y + h - 1, w, 1, dark)
        self.fill(x + w - 1, y, 1, h, dark)

    def text(self, s, x, y, c, scale=1, bold=False):
        return self.font.draw(self.im, s, x, y, c, scale, bold)

    def tw(self, s, bold=False):
        return self.font.width(s, bold) - 1

    def text_r(self, s, right, y, c, scale=1, bold=False):
        self.text(s, right - self.tw(s, bold) * scale, y, c, scale, bold)

    def text_c(self, s, cx, y, c, scale=1, bold=False):
        self.text(s, cx - (self.tw(s, bold) * scale) // 2, y, c, scale, bold)

    def label(self, s, x, y):
        """A legend on the board itself (dark board: light engraving; light board: black engraving)."""
        self.text(s, x, y, self.t['TEXT_SECONDARY'])

    # -- materials
    def screw(self, x, y):
        """A 5 x 5 slotted screw head."""
        t = self.t
        self.fill(x + 1, y, 3, 5, t['BORDER_STRONG'])
        self.fill(x, y + 1, 5, 3, t['BORDER_STRONG'])
        self.fill(x + 1, y + 1, 3, 3, mix(t['BORDER_STRONG'], 0xFFFFFF, 0.3))
        self.fill(x + 1, y + 2, 3, 1, t['BEVEL_DARK'])

    def hazard(self, x, y, w, h, period=8):
        """Black and yellow diagonal stripes (in the mod: short run fills, or one small tiled sprite)."""
        t = self.t
        for yy in range(h):
            for xx in range(w):
                on = ((xx + yy) // (period // 2)) % 2 == 0
                self.im.putpixel((x + xx, y + yy), rgb(t['HAZ_Y'] if on else t['HAZ_K']))

    def panel(self, x, y, w, h, title, hazard=False):
        """The window: a bevelled painted-steel plate, four screws, and the title on an engraved nameplate."""
        t = self.t
        self.fill(x, y, w, h, 0x060807)
        self.fill(x + 1, y + 1, w - 2, h - 2, t['PANEL'])
        self.bevel(x + 1, y + 1, w - 2, h - 2, t['BEVEL_LIGHT'], mix(t['PANEL'], 0x000000, 0.45))
        self.fill(x + 2, y + 2, w - 4, 18, t['TITLEBAR'])
        self.fill(x + 2, y + 20, w - 4, 1, 0x060807)
        self.fill(x + 2, y + 21, w - 4, 1, t['BEVEL_LIGHT'])
        if hazard:
            self.hazard(x + 2, y + 17, w - 4, 3)
        self.nameplate(x + 14, y + 5, title, bold=True)
        for sx, sy in ((x + 5, y + 8), (x + w - 10, y + 8), (x + 2, y + h - 7), (x + w - 7, y + h - 7)):
            self.screw(sx, sy)

    def nameplate(self, x, y, s, bold=False, w=None, h=11):
        """Engraved laminate label: cream plate, black legend."""
        t = self.t
        w = w or self.tw(s, bold) + 9
        self.fill(x, y, w, h, t['PLATE'])
        self.fill(x, y + h - 1, w, 1, mix(t['PLATE'], 0x000000, 0.35))
        self.fill(x + w - 1, y, 1, h, mix(t['PLATE'], 0x000000, 0.35))
        self.text_c(s, x + w // 2, y + (h - 8) // 2, t['PLATE_INK'], bold=bold)
        return w

    def card(self, x, y, w, h, title=None, lamp=None):
        """A sub-panel: a recessed plate; the group label sits on a dark tag with a demarcation line beside it."""
        t = self.t
        self.fill(x, y, w, h, t['SURFACE'])
        self.bevel(x, y, w, h, t['BEVEL_DARK'], t['BEVEL_LIGHT'])
        if title:
            tw = self.tw(title.upper()) + 7
            self.fill(x + 5, y + 4, tw, 10, t['TITLEBAR'])
            self.text(title.upper(), x + 9, y + 5, t['ACCENT'])
            self.fill(x + 5 + tw + 3, y + 9, w - tw - 14 - (11 if lamp else 0), 1, t['BORDER'])
            if lamp:
                self.lamp(x + w - 13, y + 5, lamp)

    def well(self, x, y, w, h):
        t = self.t
        self.fill(x, y, w, h, t['INSET'])
        self.bevel(x, y, w, h, t['BEVEL_DARK'] if not t.get('LIGHT') else 0x20241F, t['BEVEL_LIGHT'])

    def slot(self, x, y, tag=None):
        """18 x 18 recessed slot well (item drawn at x+1, y+1); an optional 2 px colour tag marks in / out."""
        t = self.t
        self.fill(x, y, 18, 18, 0x171B19)
        self.fill(x, y, 18, 1, 0x060807)
        self.fill(x, y, 1, 18, 0x060807)
        self.fill(x + 1, y + 1, 16, 1, 0x0D100E)
        self.fill(x + 1, y + 1, 1, 16, 0x0D100E)
        self.fill(x, y + 17, 18, 1, t['BEVEL_LIGHT'])
        self.fill(x + 17, y, 1, 18, t['BEVEL_LIGHT'])
        if tag is not None:
            self.fill(x + 1, y + 19, 16, 2, tag)

    def item(self, x, y, c, kind='ingot'):
        """A stand-in item icon (mockup only)."""
        if kind == 'ingot':
            self.fill(x + 3, y + 6, 11, 6, mix(c, 0x000000, 0.4))
            self.fill(x + 4, y + 5, 10, 5, c)
            self.fill(x + 5, y + 5, 8, 1, mix(c, 0xFFFFFF, 0.45))
        else:
            self.fill(x + 5, y + 1, 6, 14, mix(c, 0x000000, 0.4))
            self.fill(x + 6, y + 2, 4, 12, c)
            for yy in range(4, 13, 3):
                self.fill(x + 6, y + yy, 4, 1, mix(c, 0xFFFFFF, 0.4))

    # -- instruments
    def lamp(self, x, y, status, lit=True, size=7):
        """Indicator lamp: a lens in a black collar, with the status silhouette kept as a dark mark on the lens."""
        t = self.t
        c = t[status] if lit else t['LAMP_OFF']
        self.fill(x + 1, y, size - 2, size, t['GLASS'])
        self.fill(x, y + 1, size, size - 2, t['GLASS'])
        self.fill(x + 1, y + 1, size - 2, size - 2, c)
        if lit:
            self.fill(x + 1, y + 1, 2, 1, mix(c, 0xFFFFFF, 0.6))
            self.fill(x + 1, y + 1, 1, 2, mix(c, 0xFFFFFF, 0.6))
            ink = 0x101010
            m = x + size // 2
            if status == 'CAUTION':
                self.fill(m, y + 2, 1, 2, ink)
                self.fill(m, y + 5, 1, 1, ink) if size > 7 else None
            elif status == 'ALARM':
                self.fill(m - 1, y + 2, 1, 1, ink)
                self.fill(m + 1, y + 2, 1, 1, ink)
                self.fill(m, y + 3, 1, 1, ink)
                self.fill(m - 1, y + 4, 1, 1, ink)
                self.fill(m + 1, y + 4, 1, 1, ink)

    def tile(self, x, y, w, h, lines, status=None, lit=True):
        """Annunciator window: an engraved legend on a back-lit tile. Lit: status colour, black legend. Unlit: dark."""
        t = self.t
        self.fill(x, y, w, h, t['GLASS'])
        if status and lit:
            c = t[status]
            self.fill(x + 1, y + 1, w - 2, h - 2, c)
            self.fill(x + 1, y + 1, w - 2, 1, mix(c, 0xFFFFFF, 0.5))
            self.fill(x + 1, y + h - 2, w - 2, 1, mix(c, 0x000000, 0.25))
            ink = 0x141414
        else:
            self.fill(x + 1, y + 1, w - 2, h - 2, 0x2B302C)
            self.fill(x + 1, y + 1, w - 2, 1, 0x3A413C)
            ink = 0xA9B0A9
        ty = y + (h - (9 * len(lines) - 1)) // 2
        for i, s in enumerate(lines):
            self.text_c(s, x + w // 2, ty + i * 9, ink)

    def readout(self, x, y, w, value, status=None, h=12):
        """Digital readout window: right-aligned value on black glass."""
        t = self.t
        self.well(x, y, w, h)
        self.text_r(value, x + w - 3, y + (h - 8) // 2, t[status] if status else 0xF0EEE2)

    def row(self, x, y, w, label, value, unit='', status=None, unit_w=30, win=52, lamp_in_unit=False):
        """Label, readout window, unit: the existing ValueRow at its 12 px pitch."""
        t = self.t
        self.label(label, x, y + 2)
        rx = x + w - unit_w - win
        self.fill(rx, y, win, 11, t['INSET'])
        self.fill(rx, y, win, 1, 0x060807)
        self.fill(rx, y + 10, win, 1, t['BEVEL_LIGHT'] if t.get('LIGHT') else t['RULE'])
        if status:
            self.lamp(x + w - unit_w + 4 if lamp_in_unit else rx + 2, y + 2, status)
        self.text_r(value, rx + win - 3, y + 2, t[status] if status else 0xF0EEE2)
        if unit:
            self.label(unit, x + w - unit_w + 3, y + 2)

    SEG = {'0': 'abcdef', '1': 'bc', '2': 'abged', '3': 'abgcd', '4': 'fgbc', '5': 'afgcd', '6': 'afgedc',
           '7': 'abc', '8': 'abcdefg', '9': 'abfgcd', '-': 'g', ' ': ''}
    SEG_R = dict(a=(1, 0, 3, 1), b=(4, 1, 1, 3), c=(4, 5, 1, 3), d=(1, 8, 3, 1), e=(0, 5, 1, 3), f=(0, 1, 1, 3), g=(1, 4, 3, 1))

    def seg(self, x, y, s, c, scale=1, off=0x151916):
        """Seven-segment digits (5 x 9 px per digit at scale 1) for a headline number; unlit segments stay visible."""
        k = scale
        for ch in s:
            if ch == '.':
                self.fill(x, y + 8 * k, k, k, c)
                x += 2 * k
                continue
            if off is not None:
                for r in self.SEG_R.values():
                    self.fill(x + r[0] * k, y + r[1] * k, r[2] * k, r[3] * k, off)
            for sgm in self.SEG.get(ch, ''):
                r = self.SEG_R[sgm]
                self.fill(x + r[0] * k, y + r[1] * k, r[2] * k, r[3] * k, c)
            x += 6 * k
        return x

    def seg_w(self, s, scale=1):
        return (sum(2 if ch == '.' else 6 for ch in s) - 1) * scale

    def display(self, x, y, w, h, value, caption, unit, status=None, scale=2):
        """A headline instrument: caption and unit engraved above, seven-segment value on glass below."""
        t = self.t
        self.label(caption, x + 1, y)
        if unit:
            self.text_r(unit, x + w - 1, y, t['TEXT_SECONDARY'])
        wy, wh = y + 10, h - 10
        self.well(x, wy, w, wh)
        c = t[status] if status else 0xF0EEE2
        sw = self.seg_w(value, scale)
        self.seg(x + w - 5 - sw, wy + (wh - 9 * scale) // 2, value, c, scale)
        if status:
            self.lamp(x + 3, wy + (wh - 7) // 2, status)

    def edgewise_h(self, x, y, w, frac, zones=(), demand=None, h=14, ticks=10, labels=None):
        """Horizontal edgewise meter: cream scale card in a black bezel, zone bands, red pointer, blue demand bug."""
        t = self.t
        self.fill(x, y, w, h, t['BEZEL'])
        self.bevel(x, y, w, h, 0x060807, t['BEVEL_LIGHT'])
        fx, fy, fw, fh = x + 2, y + 2, w - 4, h - 4
        self.fill(fx, fy, fw, fh, t['FACE'])
        self.fill(fx, fy, fw, 1, mix(t['FACE'], 0x000000, 0.25))
        sx, sw = fx + 3, fw - 7
        for a, b, zc in zones:
            self.fill(sx + int(a * sw), fy + fh - 3, max(1, int((b - a) * sw) + 1), 3, zc)
        for i in range(ticks * 2 + 1):
            tx = sx + round(i * sw / (ticks * 2))
            major = i % 2 == 0
            self.fill(tx, fy + 1, 1, 5 if major else 3, t['INK'])
        if demand is not None:
            dx = sx + round(demand * sw)
            self.fill(dx - 1, fy + fh - 4, 3, 4, t['DEMAND'])
        px = sx + round(max(0, min(1, frac)) * sw)
        self.fill(px, fy, 1, fh, t['POINTER'])
        self.fill(px - 1, fy, 3, 2, t['POINTER'])
        if labels:
            for f, s in labels:
                self.text_c(s, sx + round(f * sw), y + h + 2, t['TEXT_SECONDARY'])

    def edgewise_v(self, x, y, h, frac, zones=(), demand=None, w=16, ticks=10):
        """Vertical edgewise meter, the benchboard staple."""
        t = self.t
        self.fill(x, y, w, h, t['BEZEL'])
        self.bevel(x, y, w, h, 0x060807, t['BEVEL_LIGHT'])
        fx, fy, fw, fh = x + 2, y + 2, w - 4, h - 4
        self.fill(fx, fy, fw, fh, t['FACE'])
        sy, sh = fy + 3, fh - 7
        for a, b, zc in zones:
            y0 = sy + sh - int(b * sh)
            self.fill(fx + fw - 3, y0, 3, max(1, int((b - a) * sh) + 1), zc)
        for i in range(ticks * 2 + 1):
            ty = sy + round(i * sh / (ticks * 2))
            major = i % 2 == 0
            self.fill(fx + 1, ty, 6 if major else 3, 1, t['INK'])
        if demand is not None:
            dy = sy + sh - round(demand * sh)
            self.fill(fx + fw - 4, dy - 1, 4, 3, t['DEMAND'])
        py = sy + sh - round(max(0, min(1, frac)) * sh)
        self.fill(fx, py, fw, 1, t['POINTER'])
        self.fill(fx, py - 1, 2, 3, t['POINTER'])

    def column(self, x, y, h, frac, colour, w=14, ticks=4):
        """Tank / fluid / energy column: a sight glass with graduations."""
        t = self.t
        self.fill(x, y, w, h, t['INSET'])
        self.bevel(x, y, w, h, 0x060807, t['BEVEL_LIGHT'])
        ih = h - 2
        fh = round(max(0, min(1, frac)) * ih)
        if fh > 0:
            self.fill(x + 1, y + 1 + ih - fh, w - 2, fh, colour)
            self.fill(x + 1, y + 1 + ih - fh, w - 2, 1, mix(colour, 0xFFFFFF, 0.5))
            self.fill(x + 2, y + 2 + ih - fh, 1, fh - 1, mix(colour, 0xFFFFFF, 0.25))
        for i in range(1, ticks):
            ty = y + 1 + round(i * ih / ticks)
            self.fill(x + w - 5, ty, 4, 1, 0xC8CEC8)

    def bar(self, x, y, w, frac, colour, h=8):
        """Bar graph: LED-segment trough (2 px segments, 1 px gaps) with quarter ticks underneath."""
        t = self.t
        self.fill(x, y, w, h, t['INSET'])
        self.bevel(x, y, w, h, 0x060807, t['BEVEL_LIGHT'])
        iw = w - 2
        fw = round(max(0, min(1, frac)) * iw)
        for sx in range(0, iw, 3):
            self.fill(x + 1 + sx, y + 1, min(2, iw - sx), h - 2, colour if sx < fw else 0x1B201D)
        for q in (0.25, 0.5, 0.75):
            self.fill(x + 1 + round(q * iw), y + h, 1, 2, t['BORDER_STRONG'])

    def dial(self, cx, cy, r, frac, zones=()):
        """Round dial gauge (cream face, 270 degree sweep). In the mod: a face sprite or arc fills, plus a needle."""
        t = self.t
        d = self.d
        d.ellipse((cx - r - 2, cy - r - 2, cx + r + 2, cy + r + 2), fill=rgb(t['BEZEL']), outline=rgb(0x060807))
        d.ellipse((cx - r, cy - r, cx + r, cy + r), fill=rgb(t['FACE']))
        a0, sweep = 225, 270
        for a, b, zc in zones:
            for k in range(int(a * sweep), int(b * sweep) + 1):
                ang = math.radians(a0 - k)
                for rr in (r - 1, r - 2):
                    self.im.putpixel((int(round(cx + rr * math.cos(ang))), int(round(cy - rr * math.sin(ang)))), rgb(zc))
        for i in range(11):
            ang = math.radians(a0 - i * sweep / 10)
            for rr in range(r - 6 if i % 5 == 0 else r - 5, r - 2):
                self.im.putpixel((int(round(cx + rr * math.cos(ang))), int(round(cy - rr * math.sin(ang)))), rgb(t['INK']))
        ang = math.radians(a0 - max(0, min(1, frac)) * sweep)
        d.line((cx, cy, cx + (r - 4) * math.cos(ang), cy - (r - 4) * math.sin(ang)), fill=rgb(t['POINTER']), width=1)
        self.fill(cx - 1, cy - 1, 3, 3, t['INK'])

    def chart(self, x, y, w, h, series, colours, grid=4):
        """Strip-chart recorder: green-ruled paper, one pen per series (values 0..1, oldest first)."""
        t = self.t
        self.fill(x, y, w, h, t['BEZEL'])
        self.bevel(x, y, w, h, 0x060807, t['BEVEL_LIGHT'])
        px, py, pw, ph = x + 2, y + 2, w - 4, h - 4
        self.fill(px, py, pw, ph, 0xE4E6D6)
        for i in range(1, grid):
            self.fill(px, py + round(i * ph / grid), pw, 1, 0xB4CDB0)
        for gx in range(px + pw - 1, px, -12):
            self.fill(gx, py, 1, ph, 0xC6D8C2)
        for s, c in zip(series, colours):
            n = len(s)
            prev = None
            for i, v in enumerate(s):
                X = px + round(i * (pw - 1) / (n - 1))
                Y = py + ph - 1 - round(max(0, min(1, v)) * (ph - 1))
                if prev is not None:
                    self.d.line((prev[0], prev[1], X, Y), fill=rgb(c))
                prev = (X, Y)

    # -- controls
    def button(self, x, y, w, label, variant='secondary', h=20, disabled=False, lamp=None):
        """Push-button: a bevelled cap in a black collar. The three existing variants; a lamp shows a held state."""
        t = self.t
        face = {'secondary': t['RAISED'], 'primary': t['PRIMARY'], 'danger': t['DANGER']}[variant]
        edge = {'secondary': t['BORDER_STRONG'], 'primary': t['PRIMARY_BORDER'], 'danger': t['DANGER_BORDER']}[variant]
        txt = 0xF0EEE2 if variant == 'secondary' else t['ON_FILL']
        if disabled:
            face, txt = (0x2D3430, 0x9BA39C)
        self.fill(x, y, w, h, t['GLASS'])
        self.fill(x + 1, y + 1, w - 2, h - 2, face)
        if not disabled:
            hi, lo = mix(face, 0xFFFFFF, 0.3), mix(face, 0x000000, 0.45)
            self.fill(x + 1, y + 1, w - 2, 1, hi)
            self.fill(x + 1, y + 1, 1, h - 2, hi)
            self.fill(x + 1, y + h - 3, w - 2, 2, lo)
            self.fill(x + w - 2, y + 1, 1, h - 2, lo)
            if variant != 'secondary':
                self.frame(x + 1, y + 1, w - 2, h - 2, edge)
        tx = x + w // 2 + (5 if lamp else 0)
        self.text_c(label, tx, y + (h - 8) // 2 - (0 if disabled else 1), txt)
        if lamp:
            lx = tx - self.tw(label) // 2 - 11
            self.lamp(lx, y + (h - 7) // 2 - 1, lamp[0], lit=lamp[1])

    def scram(self, x, y, w, h, label='SCRAM'):
        """The one dangerous control: a red cap inside a hazard-striped guard frame."""
        self.hazard(x, y, w, h)
        self.button(x + 3, y + 3, w - 6, label, 'danger', h=h - 6)

    def selector(self, x, y, w, positions, index, h=20):
        """A handswitch drawn flat: engraved positions, the selected one raised with a cream pointer bar under it."""
        t = self.t
        self.fill(x, y, w, h, t['GLASS'])
        n = len(positions)
        need = [self.tw(p) + 8 for p in positions]
        spare = (w - 2 - sum(need))
        widths = [nd + spare // n for nd in need]
        widths[-1] = w - 2 - sum(widths[:-1])
        cx = x + 1
        for i, p in enumerate(positions):
            ww = widths[i]
            on = i == index
            self.fill(cx, y + 1, ww, h - 2, 0x3E4741 if on else 0x1C211E)
            if on:
                self.fill(cx, y + 1, ww, 1, mix(0x3E4741, 0xFFFFFF, 0.3))
                self.fill(cx + 3, y + h - 4, ww - 6, 2, t['PLATE'])
            if i:
                self.fill(cx, y + 1, 1, h - 2, t['GLASS'])
            self.text_c(p, cx + ww // 2 + 1, y + (h - 8) // 2 - (1 if on else 0), 0xF0EEE2 if on else 0x9BA39C)
            cx += ww

    def tabs(self, x, y, labels, selected, w=40, h=14):
        t = self.t
        for i, s in enumerate(labels):
            tx = x + i * (w + 2)
            on = i == selected
            self.fill(tx, y, w, h, t['GLASS'])
            self.fill(tx + 1, y + 1, w - 2, h - 2, t['PLATE'] if on else 0x343C37)
            if not on:
                self.fill(tx + 1, y + 1, w - 2, 1, mix(0x343C37, 0xFFFFFF, 0.25))
            self.text_c(s, tx + w // 2, y + 3, t['PLATE_INK'] if on else 0xB4BBB2)
        return x + len(labels) * (w + 2)

    def field(self, x, y, w, value, h=20):
        self.well(x, y, w, h)
        self.text(value, x + 5, y + 6, 0xF0EEE2)
        self.fill(x + 5 + self.tw(value) + 2, y + 5, 1, 10, 0xF0EEE2)

    def tooltip(self, x, y, lines, w=None):
        t = self.t
        w = w or max(self.tw(s) for s in lines) + 10
        h = len(lines) * 10 + 8
        self.fill(x, y, w, h, t['GLASS'])
        self.frame(x, y, w, h, t['PLATE'])
        for i, s in enumerate(lines):
            self.text(s, x + 5, y + 5 + i * 10, 0xF0EEE2 if i == 0 else 0xB4BBB2)

    def inventory(self, x, y, pad=5):
        """The player inventory: 9 x 3 and the hotbar on a recessed sub-plate."""
        self.card(x - pad, y - pad, 9 * 18 + 2 * pad, 76 + 2 * pad)
        for r in range(3):
            for c in range(9):
                self.slot(x + c * 18, y + r * 18)
        for c in range(9):
            self.slot(x + c * 18, y + 58)

    def scaled(self, k=3):
        return self.im.resize((self.w * k, self.h * k), Image.NEAREST)
