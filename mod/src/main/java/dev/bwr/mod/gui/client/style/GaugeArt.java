package dev.bwr.mod.gui.client.style;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Draws the faces of the round and the edgewise switchboard instruments: a black bezel, a cream scale card with fine
 * black graduations, engraved numerals and zone bands, and a red pointer. Unlike the rest of the style, which is
 * rectangle fills at GUI-pixel size, an instrument is rasterised here at the window's real pixel size with smoothed
 * edges (a dial's graduations are a degree or two apart: they cannot be drawn in GUI pixels), into a plain array of
 * pixels that {@link GaugeTextures} uploads as a texture. Nothing is read from a file: there is no sprite, and the
 * numerals are a single-stroke engraving alphabet defined below.
 *
 * <p>Pure: no Minecraft class, so the same code can be run outside the game to look at a face
 * ({@code docs/gui-makeover/tools/GaugePreview.java}).
 */
public final class GaugeArt {
    private GaugeArt() {
    }

    /** A coloured band beside the scale from one value to another; {@code heavy} draws it twice as deep. */
    public record Band(double from, double to, int colour, boolean heavy) {
    }

    /**
     * A scale and what is marked on it: graduations every {@code minor}, longer ones every {@code mid}, numbered ones
     * every {@code major} (the numeral is the value divided by {@code divisor}); an index triangle at {@code index} (NaN
     * for none); the bands; and the engraved legends (the title above the hub, the unit and its multiplier below).
     */
    public record Scale(double min, double max, double major, double mid, double minor, double divisor, double index,
                        List<Band> bands, String title, String unit, String multiplier) {
        public double fraction(double value) {
            if (Double.isNaN(value)) {
                return 0.0;
            }
            return Math.max(0.0, Math.min(1.0, (value - min) / (max - min)));
        }
    }

    // ---------------------------------------------------------------
    // Canvas
    // ---------------------------------------------------------------

    /** Pixels as non-premultiplied ARGB, with primitives that blend by how much of a pixel a shape covers. */
    public static final class Canvas {
        public final int w;
        public final int h;
        public final int[] argb;

        public Canvas(int w, int h) {
            this.w = w;
            this.h = h;
            this.argb = new int[w * h];
        }

        public Canvas copy() {
            Canvas c = new Canvas(w, h);
            System.arraycopy(argb, 0, c.argb, 0, argb.length);
            return c;
        }

        public void set(Canvas other) {
            System.arraycopy(other.argb, 0, argb, 0, argb.length);
        }

        private void blend(int x, int y, int colour, double coverage) {
            if (coverage <= 0.0 || x < 0 || y < 0 || x >= w || y >= h) {
                return;
            }
            double sa = Math.min(1.0, coverage) * ((colour >>> 24) / 255.0);
            int i = y * w + x;
            int dst = argb[i];
            double da = (dst >>> 24) / 255.0;
            double oa = sa + da * (1.0 - sa);
            if (oa <= 0.0) {
                return;
            }
            int r = (int) Math.round(((colour >> 16 & 255) * sa + (dst >> 16 & 255) * da * (1.0 - sa)) / oa);
            int g = (int) Math.round(((colour >> 8 & 255) * sa + (dst >> 8 & 255) * da * (1.0 - sa)) / oa);
            int b = (int) Math.round(((colour & 255) * sa + (dst & 255) * da * (1.0 - sa)) / oa);
            argb[i] = (int) Math.round(oa * 255.0) << 24 | r << 16 | g << 8 | b;
        }

        private static double cover(double distance) {
            return Math.max(0.0, Math.min(1.0, 0.5 - distance));
        }

        /** A filled circle. */
        public void disc(double cx, double cy, double radius, int colour) {
            ring(cx, cy, -1.0, radius, colour);
        }

        /** The ring between two radii (a negative inner radius: a disc). */
        public void ring(double cx, double cy, double inner, double outer, int colour) {
            int x0 = (int) Math.floor(cx - outer - 1), x1 = (int) Math.ceil(cx + outer + 1);
            int y0 = (int) Math.floor(cy - outer - 1), y1 = (int) Math.ceil(cy + outer + 1);
            for (int y = y0; y <= y1; y++) {
                for (int x = x0; x <= x1; x++) {
                    double d = Math.hypot(x + 0.5 - cx, y + 0.5 - cy);
                    blend(x, y, colour, cover(Math.max(d - outer, inner - d)));
                }
            }
        }

        /**
         * A ring whose colour is {@code colour} lit from the upper left: lighter where its surface faces that way
         * ({@code raised}) or away from it (a recess), by up to {@code depth}.
         */
        public void shadedRing(double cx, double cy, double inner, double outer, int colour, double depth, boolean raised) {
            int x0 = (int) Math.floor(cx - outer - 1), x1 = (int) Math.ceil(cx + outer + 1);
            int y0 = (int) Math.floor(cy - outer - 1), y1 = (int) Math.ceil(cy + outer + 1);
            for (int y = y0; y <= y1; y++) {
                for (int x = x0; x <= x1; x++) {
                    double dx = x + 0.5 - cx, dy = y + 0.5 - cy;
                    double d = Math.hypot(dx, dy);
                    double c = cover(Math.max(d - outer, inner - d));
                    if (c <= 0.0) {
                        continue;
                    }
                    double facing = d < 1.0e-6 ? 0.0 : (-dx - dy) / (d * Math.sqrt(2.0));
                    if (!raised) {
                        facing = -facing;
                    }
                    blend(x, y, facing >= 0.0 ? mix(colour, 0xFFFFFFFF, facing * depth) : mix(colour, 0xFF000000, -facing * depth * 1.6), c);
                }
            }
        }

        /** Part of a ring: between two radii and from {@code fromDeg} round to {@code toDeg} (degrees, anticlockwise from east, less than half a turn). */
        public void arc(double cx, double cy, double inner, double outer, double fromDeg, double toDeg, int colour) {
            double a0 = Math.toRadians(Math.min(fromDeg, toDeg)), a1 = Math.toRadians(Math.max(fromDeg, toDeg));
            double c0 = Math.cos(a0), s0 = -Math.sin(a0), c1 = Math.cos(a1), s1 = -Math.sin(a1);
            int x0 = (int) Math.floor(cx - outer - 1), x1 = (int) Math.ceil(cx + outer + 1);
            int y0 = (int) Math.floor(cy - outer - 1), y1 = (int) Math.ceil(cy + outer + 1);
            for (int y = y0; y <= y1; y++) {
                for (int x = x0; x <= x1; x++) {
                    double dx = x + 0.5 - cx, dy = y + 0.5 - cy;
                    double d = Math.hypot(dx, dy);
                    // signed distances outside the two edge rays (screen y runs down, angles run anticlockwise)
                    double e0 = c0 * dy - s0 * dx;
                    double e1 = -(c1 * dy - s1 * dx);
                    blend(x, y, colour, cover(Math.max(Math.max(d - outer, inner - d), Math.max(e0, e1))));
                }
            }
        }

        /** A straight line {@code width} thick with square ends (a graduation). */
        public void bar(double xa, double ya, double xb, double yb, double width, int colour) {
            stroke(xa, ya, xb, yb, width, colour, false);
        }

        /** A straight line {@code width} thick with round ends (a stroke of a letter). */
        public void capsule(double xa, double ya, double xb, double yb, double width, int colour) {
            stroke(xa, ya, xb, yb, width, colour, true);
        }

        private void stroke(double xa, double ya, double xb, double yb, double width, int colour, boolean round) {
            double half = width / 2.0;
            double len = Math.hypot(xb - xa, yb - ya);
            double ux = len < 1.0e-9 ? 1.0 : (xb - xa) / len, uy = len < 1.0e-9 ? 0.0 : (yb - ya) / len;
            int x0 = (int) Math.floor(Math.min(xa, xb) - half - 1), x1 = (int) Math.ceil(Math.max(xa, xb) + half + 1);
            int y0 = (int) Math.floor(Math.min(ya, yb) - half - 1), y1 = (int) Math.ceil(Math.max(ya, yb) + half + 1);
            for (int y = y0; y <= y1; y++) {
                for (int x = x0; x <= x1; x++) {
                    double px = x + 0.5 - xa, py = y + 0.5 - ya;
                    double along = px * ux + py * uy;
                    double across = Math.abs(-px * uy + py * ux);
                    double d;
                    if (round) {
                        double t = Math.max(0.0, Math.min(len, along));
                        d = Math.hypot(px - t * ux, py - t * uy) - half;
                    } else {
                        d = Math.max(across - half, Math.max(-along, along - len));
                    }
                    blend(x, y, colour, cover(d));
                }
            }
        }

        /** A filled triangle. */
        public void triangle(double xa, double ya, double xb, double yb, double xc, double yc, int colour) {
            double area = (xb - xa) * (yc - ya) - (xc - xa) * (yb - ya);
            if (Math.abs(area) < 1.0e-9) {
                return;
            }
            double sign = area > 0 ? 1.0 : -1.0;
            double[][] p = {{xa, ya}, {xb, yb}, {xc, yc}};
            int x0 = (int) Math.floor(Math.min(xa, Math.min(xb, xc)) - 1), x1 = (int) Math.ceil(Math.max(xa, Math.max(xb, xc)) + 1);
            int y0 = (int) Math.floor(Math.min(ya, Math.min(yb, yc)) - 1), y1 = (int) Math.ceil(Math.max(ya, Math.max(yb, yc)) + 1);
            for (int y = y0; y <= y1; y++) {
                for (int x = x0; x <= x1; x++) {
                    double d = -1.0e9;
                    for (int i = 0; i < 3; i++) {
                        double[] a = p[i], b = p[(i + 1) % 3];
                        double ex = b[0] - a[0], ey = b[1] - a[1];
                        double el = Math.hypot(ex, ey);
                        // distance outside this edge
                        d = Math.max(d, -sign * (ex * (y + 0.5 - a[1]) - ey * (x + 0.5 - a[0])) / el);
                    }
                    blend(x, y, colour, cover(d));
                }
            }
        }

        /** A rectangle with rounded corners. */
        public void roundRect(double x, double y, double width, double height, double radius, int colour) {
            double cx = x + width / 2.0, cy = y + height / 2.0, hx = width / 2.0 - radius, hy = height / 2.0 - radius;
            for (int py = (int) Math.floor(y - 1); py <= Math.ceil(y + height + 1); py++) {
                for (int px = (int) Math.floor(x - 1); px <= Math.ceil(x + width + 1); px++) {
                    double qx = Math.abs(px + 0.5 - cx) - hx, qy = Math.abs(py + 0.5 - cy) - hy;
                    double d = Math.hypot(Math.max(qx, 0.0), Math.max(qy, 0.0)) + Math.min(Math.max(qx, qy), 0.0) - radius;
                    blend(px, py, colour, cover(d));
                }
            }
        }

        /** Engraves {@code text} with its middle at {@code (cx, cy)}: capitals {@code height} tall in strokes {@code weight} thick. */
        public void engrave(String text, double cx, double cy, double height, double weight, int colour) {
            double unit = height / 6.0;
            double x = cx - textWidth(text, height) / 2.0;
            double y = cy - height / 2.0;
            for (int i = 0; i < text.length(); i++) {
                char ch = text.charAt(i);
                double[][] strokes = GLYPHS.get(ch);
                if (strokes != null) {
                    for (double[] s : strokes) {
                        if (s.length == 2) {
                            capsule(x + s[0] * unit, y + s[1] * unit, x + s[0] * unit, y + s[1] * unit, weight * 1.25, colour);
                        }
                        for (int k = 0; k + 3 < s.length; k += 2) {
                            capsule(x + s[k] * unit, y + s[k + 1] * unit, x + s[k + 2] * unit, y + s[k + 3] * unit, weight, colour);
                        }
                    }
                }
                x += advance(ch) * unit;
            }
        }
    }

    public static int mix(int a, int b, double t) {
        t = Math.max(0.0, Math.min(1.0, t));
        int r = (int) Math.round((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * t);
        int g = (int) Math.round((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * t);
        int bl = (int) Math.round((a & 255) + ((b & 255) - (a & 255)) * t);
        return (a & 0xFF000000) | r << 16 | g << 8 | bl;
    }

    // ---------------------------------------------------------------
    // The engraving alphabet: single strokes on a grid 4 wide and 6 tall (y down)
    // ---------------------------------------------------------------

    private static final Map<Character, double[][]> GLYPHS = new HashMap<>();
    private static final Map<Character, Double> WIDTHS = new HashMap<>();
    private static final double GAP = 1.5;

    private static void glyph(char c, double width, String... strokes) {
        double[][] out = new double[strokes.length][];
        for (int i = 0; i < strokes.length; i++) {
            String[] parts = strokes[i].trim().split("[ ,]+");
            out[i] = new double[parts.length];
            for (int k = 0; k < parts.length; k++) {
                out[i][k] = Double.parseDouble(parts[k]);
            }
        }
        GLYPHS.put(c, out);
        WIDTHS.put(c, width);
    }

    private static double advance(char c) {
        return WIDTHS.getOrDefault(c, 2.0) + GAP;
    }

    /** The width of {@code text} engraved {@code height} tall. */
    public static double textWidth(String text, double height) {
        double units = 0.0;
        for (int i = 0; i < text.length(); i++) {
            units += advance(text.charAt(i));
        }
        return Math.max(0.0, units - GAP) * height / 6.0;
    }

    static {
        String o = "1,0 3,0 4,1 4,5 3,6 1,6 0,5 0,1 1,0";
        glyph('0', 4, o);
        glyph('1', 2, "0,1.2 1.4,0 1.4,6");
        glyph('2', 4, "0,1 1,0 3,0 4,1 4,2.2 0,6 4,6");
        glyph('3', 4, "0,1 1,0 3,0 4,1 4,2 3,3 1.6,3", "3,3 4,4 4,5 3,6 1,6 0,5");
        glyph('4', 4, "3,6 3,0 0,4.2 4,4.2");
        glyph('5', 4, "4,0 0.4,0 0,2.6 3,2.6 4,3.6 4,5 3,6 1,6 0,5");
        glyph('6', 4, "3.6,0 1.6,0 0,2 0,5 1,6 3,6 4,5 4,3.6 3,2.6 1,2.6 0,3.6");
        glyph('7', 4, "0,0 4,0 1.4,6");
        glyph('8', 4, "1,3 0,2 0,1 1,0 3,0 4,1 4,2 3,3 1,3 0,4 0,5 1,6 3,6 4,5 4,4 3,3");
        glyph('9', 4, "0.4,6 2.4,6 4,4 4,1 3,0 1,0 0,1 0,2.4 1,3.4 3,3.4 4,2.4");
        glyph('A', 4, "0,6 2,0 4,6", "0.8,4 3.2,4");
        glyph('B', 4, "0,0 0,6 3,6 4,5 4,4 3,3 0,3", "0,0 3,0 4,1 4,2 3,3");
        glyph('C', 4, "4,1 3,0 1,0 0,1 0,5 1,6 3,6 4,5");
        glyph('D', 4, "0,0 0,6 2.6,6 4,4.6 4,1.4 2.6,0 0,0");
        glyph('E', 3.6, "3.6,0 0,0 0,6 3.6,6", "0,3 2.8,3");
        glyph('F', 3.6, "3.6,0 0,0 0,6", "0,3 2.8,3");
        glyph('G', 4, "4,1 3,0 1,0 0,1 0,5 1,6 3,6 4,5 4,3.2 2.2,3.2");
        glyph('H', 4, "0,0 0,6", "4,0 4,6", "0,3 4,3");
        glyph('I', 0, "0,0 0,6");
        glyph('J', 3.4, "3.4,0 3.4,5 2.4,6 1,6 0,5");
        glyph('K', 4, "0,0 0,6", "4,0 0,3.8", "1.4,2.8 4,6");
        glyph('L', 3.4, "0,0 0,6 3.4,6");
        glyph('M', 4.6, "0,6 0,0 2.3,3.6 4.6,0 4.6,6");
        glyph('N', 4, "0,6 0,0 4,6 4,0");
        glyph('O', 4, o);
        glyph('P', 4, "0,6 0,0 3,0 4,1 4,2.2 3,3.2 0,3.2");
        glyph('Q', 4, o, "2.4,4.4 4.2,6.2");
        glyph('R', 4, "0,6 0,0 3,0 4,1 4,2.2 3,3.2 0,3.2", "2.2,3.2 4,6");
        glyph('S', 4, "4,1 3,0 1,0 0,1 0,2 1,3 3,3 4,4 4,5 3,6 1,6 0,5");
        glyph('T', 4, "0,0 4,0", "2,0 2,6");
        glyph('U', 4, "0,0 0,5 1,6 3,6 4,5 4,0");
        glyph('V', 4, "0,0 2,6 4,0");
        glyph('W', 5, "0,0 1.2,6 2.5,2.4 3.8,6 5,0");
        glyph('X', 4, "0,0 4,6", "4,0 0,6");
        glyph('Y', 4, "0,0 2,3 4,0", "2,3 2,6");
        glyph('Z', 4, "0,0 4,0 0,6 4,6");
        glyph('/', 3, "0,6 3,0");
        glyph('-', 2.4, "0,3 2.4,3");
        glyph('.', 0, "0,6");
        glyph('%', 4, "0,6 4,0", "0.6,0.9", "3.4,5.1");
        glyph(' ', 1.6);
    }

    // ---------------------------------------------------------------
    // Colours: those of the in-world panel instruments
    // ---------------------------------------------------------------

    private static final int FACE = BwrStyle.FACE;
    private static final int INK = BwrStyle.INK;
    private static final int BEZEL = 0xFF16191B;
    private static final int POINTER = BwrStyle.POINTER;

    // ---------------------------------------------------------------
    // The round dial
    // ---------------------------------------------------------------

    /** Where the scale starts (lower left) and how far it sweeps clockwise, in degrees. */
    private static final double DIAL_START = 225.0;
    private static final double DIAL_SWEEP = 270.0;

    /** Where the pointer of a dial points at {@code value}: degrees anticlockwise from east (the scale starts lower left and runs clockwise). */
    public static double dialAngle(Scale s, double value) {
        return DIAL_START - DIAL_SWEEP * s.fraction(value);
    }

    /** The dial without its pointer, {@code size} pixels across: bezel, scale card, graduations, numerals, bands and legends. */
    public static Canvas dialFace(Scale s, int size) {
        Canvas c = new Canvas(size, size);
        double m = size / 2.0;
        double R = size / 2.0 - 0.5;
        // the bezel: a black ring with a rolled edge, and the shadow it throws on the card
        c.disc(m, m, R, 0xFF050606);
        c.shadedRing(m, m, R * 0.90, R - Math.max(1.0, R * 0.012), BEZEL, 0.22, true);
        c.shadedRing(m, m, R * 0.865, R * 0.905, 0xFF0C0E0F, 0.30, false);
        double face = R * 0.868;
        c.disc(m, m, face, FACE);
        c.shadedRing(m, m, face - Math.max(1.5, R * 0.03), face, mix(FACE, 0xFF000000, 0.10), 0.16, false);

        double base = R * 0.725;
        double thin = Math.max(1.0, R * 0.0085);
        double thick = Math.max(1.6, R * 0.019);
        // zone bands, outside the base line
        for (Band b : s.bands()) {
            double from = dialAngle(s, b.from()), to = dialAngle(s, b.to());
            c.arc(m, m, base + thin, base + R * (b.heavy() ? 0.085 : 0.05), to, from, b.colour());
        }
        // the base line of the scale, drawn in pieces (each less than half a turn)
        for (int k = 0; k < 3; k++) {
            double a0 = DIAL_START - DIAL_SWEEP * k / 3.0, a1 = DIAL_START - DIAL_SWEEP * (k + 1) / 3.0;
            c.arc(m, m, base - thin / 2.0, base + thin / 2.0, a1 - 0.2, a0 + 0.2, INK);
        }
        // graduations, inwards from the base line
        int steps = (int) Math.round((s.max() - s.min()) / s.minor());
        for (int i = 0; i <= steps; i++) {
            double value = s.min() + i * s.minor();
            boolean major = multiple(value - s.min(), s.major());
            boolean mid = !major && multiple(value - s.min(), s.mid());
            double a = Math.toRadians(dialAngle(s, value));
            double inner = base - R * (major ? 0.125 : mid ? 0.085 : 0.05);
            double cos = Math.cos(a), sin = -Math.sin(a);
            c.bar(m + cos * inner, m + sin * inner, m + cos * (base + thin / 2.0), m + sin * (base + thin / 2.0), major ? thick : thin, INK);
        }
        // numerals, upright, inside the graduations
        double digit = R * 0.118;
        int majors = (int) Math.round((s.max() - s.min()) / s.major());
        for (int i = 0; i <= majors; i++) {
            double value = s.min() + i * s.major();
            double a = Math.toRadians(dialAngle(s, value));
            String text = number(value / s.divisor());
            // the numeral's box clears the long graduations by the same margin all the way round
            double r = base - R * 0.125 - R * 0.035 - (Math.abs(Math.cos(a)) * textWidth(text, digit) + Math.abs(Math.sin(a)) * digit) / 2.0;
            c.engrave(text, m + Math.cos(a) * r, m - Math.sin(a) * r, digit, Math.max(1.1, R * 0.017), INK);
        }
        // the index: a black triangle outside the base line, its point on it
        if (!Double.isNaN(s.index())) {
            double a = Math.toRadians(dialAngle(s, s.index()));
            double cos = Math.cos(a), sin = -Math.sin(a);
            double tip = base + thin, top = base + R * 0.10, half = R * 0.036;
            c.triangle(m + cos * tip, m + sin * tip, m + cos * top - sin * half, m + sin * top + cos * half,
                    m + cos * top + sin * half, m + sin * top - cos * half, INK);
        }
        // legends
        if (!s.title().isEmpty()) {
            c.engrave(s.title(), m, m - R * 0.18, R * 0.06, Math.max(1.0, R * 0.011), INK);
        }
        c.engrave(s.unit(), m, m + R * 0.43, R * 0.13, Math.max(1.2, R * 0.02), INK);
        if (!s.multiplier().isEmpty()) {
            c.engrave(s.multiplier(), m, m + R * 0.61, R * 0.07, Math.max(1.0, R * 0.012), INK);
        }
        return c;
    }

    /** The pointer of a dial at {@code value}, drawn over a copy of its face: a red lance with a counterweight and a black hub cap. */
    public static void dialPointer(Canvas c, Scale s, double value) {
        double m = c.w / 2.0;
        double R = c.w / 2.0 - 0.5;
        double a = Math.toRadians(dialAngle(s, value));
        double cos = Math.cos(a), sin = -Math.sin(a);
        double tip = R * 0.70, tail = R * 0.20, root = R * 0.034, point = Math.max(0.5, R * 0.006);
        // the shadow the pointer throws on the card, down and to the right
        double off = Math.max(1.0, R * 0.014);
        lance(c, m + off, m + off, cos, sin, tip, tail, root, point, 0x38000000);
        c.disc(m + off, m + off, R * 0.10, 0x38000000);
        lance(c, m, m, cos, sin, tip, tail, root, point, POINTER);
        c.disc(m - cos * tail, m - sin * tail, R * 0.052, POINTER);
        c.disc(m, m, R * 0.10, 0xFF101112);
        c.shadedRing(m, m, R * 0.062, R * 0.10, 0xFF1D2022, 0.30, true);
        c.disc(m - R * 0.022, m - R * 0.022, R * 0.018, 0xFF5A6064);
    }

    private static void lance(Canvas c, double x, double y, double cos, double sin, double tip, double tail, double root, double point, int colour) {
        double tx = x + cos * tip, ty = y + sin * tip;
        double bx = x - cos * tail, by = y - sin * tail;
        // a long thin quadrilateral: wide at the hub, a hair at the tip
        c.triangle(bx - sin * root, by + cos * root, bx + sin * root, by - cos * root, tx + sin * point, ty - cos * point, colour);
        c.triangle(bx - sin * root, by + cos * root, tx + sin * point, ty - cos * point, tx - sin * point, ty + cos * point, colour);
    }

    // ---------------------------------------------------------------
    // The edgewise meter (horizontal)
    // ---------------------------------------------------------------

    /** The pixel columns of an edgewise face {@code w} wide that the scale runs between: {@code {x of min, x of max}}. */
    public static double[] edgewiseSpan(int w, int h) {
        double frame = Math.max(2.0, h * 0.11);
        double inset = h * 0.34;
        return new double[] {frame + inset, w - frame - inset};
    }

    /** The edgewise meter without its pointer: the same card, graduations, numerals and bands as the dial, laid out straight. */
    public static Canvas edgewiseFace(Scale s, int w, int h) {
        Canvas c = new Canvas(w, h);
        double frame = Math.max(2.0, h * 0.11);
        c.roundRect(0, 0, w, h, frame * 1.2, 0xFF050606);
        c.roundRect(0.75, 0.75, w - 1.5, h - 1.5, frame * 1.1, BEZEL);
        c.roundRect(frame - 1.0, frame - 1.0, w - 2 * frame + 2.0, h - 2 * frame + 2.0, 2.0, 0xFF08090A);
        c.roundRect(frame, frame, w - 2 * frame, h - 2 * frame, 1.5, FACE);
        // the shadow of the bezel along the top of the card
        c.roundRect(frame, frame, w - 2 * frame, Math.max(1.0, h * 0.045), 0.5, mix(FACE, 0xFF000000, 0.16));
        double[] span = edgewiseSpan(w, h);
        double x0 = span[0], x1 = span[1];
        double inner = h - 2 * frame;
        double base = frame + inner * 0.30;
        double thin = Math.max(1.0, h * 0.022);
        double thick = Math.max(1.5, h * 0.045);
        for (Band b : s.bands()) {
            double from = x0 + (x1 - x0) * s.fraction(b.from()), to = x0 + (x1 - x0) * s.fraction(b.to());
            double depth = inner * (b.heavy() ? 0.20 : 0.12);
            c.roundRect(from, base - thin / 2.0 - depth, to - from, depth, 0.0, b.colour());
        }
        c.bar(x0 - thin / 2.0, base, x1 + thin / 2.0, base, thin, INK);
        int steps = (int) Math.round((s.max() - s.min()) / s.minor());
        for (int i = 0; i <= steps; i++) {
            double value = s.min() + i * s.minor();
            boolean major = multiple(value - s.min(), s.major());
            boolean mid = !major && multiple(value - s.min(), s.mid());
            double x = x0 + (x1 - x0) * s.fraction(value);
            c.bar(x, base - thin / 2.0, x, base + inner * (major ? 0.30 : mid ? 0.20 : 0.12), major ? thick : thin, INK);
        }
        double digit = inner * 0.26;
        int majors = (int) Math.round((s.max() - s.min()) / s.major());
        // every numeral where there is room for it, every second one where there is not
        double widest = textWidth(number(s.max() / s.divisor()), digit);
        int every = (x1 - x0) / majors < widest * 1.5 ? 2 : 1;
        for (int i = 0; i <= majors; i += every) {
            double value = s.min() + i * s.major();
            c.engrave(number(value / s.divisor()), x0 + (x1 - x0) * s.fraction(value), frame + inner * 0.80, digit, Math.max(1.0, h * 0.036), INK);
        }
        if (!Double.isNaN(s.index())) {
            double x = x0 + (x1 - x0) * s.fraction(s.index());
            double top = base - thin / 2.0 - inner * 0.22, half = inner * 0.085;
            c.triangle(x, base - thin / 2.0, x - half, top, x + half, top, INK);
        }
        return c;
    }

    /** The pointer of an edgewise meter at {@code value}: a red line across the card with a broad head at the top. */
    public static void edgewisePointer(Canvas c, Scale s, double value) {
        double frame = Math.max(2.0, c.h * 0.11);
        double[] span = edgewiseSpan(c.w, c.h);
        double x = span[0] + (span[1] - span[0]) * s.fraction(value);
        double inner = c.h - 2 * frame;
        double weight = Math.max(1.2, c.h * 0.04);
        double off = Math.max(1.0, c.h * 0.03);
        c.bar(x + off, frame + off, x + off, c.h - frame, weight, 0x30000000);
        c.bar(x, frame, x, c.h - frame, weight, POINTER);
        double head = inner * 0.10;
        c.triangle(x - head, frame, x + head, frame, x, frame + head * 1.8, POINTER);
        c.triangle(x - head, c.h - frame, x + head, c.h - frame, x, c.h - frame - head * 1.8, POINTER);
    }

    private static boolean multiple(double value, double step) {
        double q = value / step;
        return Math.abs(q - Math.rint(q)) < 1.0e-6;
    }

    private static String number(double v) {
        return Math.abs(v - Math.rint(v)) < 1.0e-9 ? Long.toString(Math.round(v)) : Double.toString(v);
    }
}
