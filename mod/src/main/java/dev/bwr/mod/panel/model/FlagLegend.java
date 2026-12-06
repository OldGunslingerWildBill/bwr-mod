package dev.bwr.mod.panel.model;

/**
 * The white engraving of a control switch's red and green indications (the owner's rule, 2026-12-06), by the switch's
 * Device: on a BREAKER (or pump, the default) red means closed / on and reads CLOSE, green open / off and reads OPEN; on a
 * VALVE red means the valve is open and reads OPEN, green closed and reads CLOSED (NSSS and water practice). Fixed text,
 * uppercase, white; only the Device chooses it. The classic look engraves its two lamp lenses; the GE and Westinghouse models, which have one target
 * flag and no lamps, engrave the flag with the word of the colour it shows (nothing while it is the neutral dark).
 *
 * <p>{@link #box} fits the engraving into a model's flag: the largest box of the text's shape, centred across the
 * flag, that lies inside the flag's face (whatever its outline: the GE target is a fan, the Westinghouse one a
 * trapezoid), less a margin. Pure geometry, no client classes, so the GameTests check it too.
 */
public final class FlagLegend {
    private FlagLegend() {
    }

    /** The word on a breaker's red (on / closed) indication. */
    public static final String CLOSE = "CLOSE";
    /** The word on a breaker's green (off / open) indication, and on a valve's red (open) one. */
    public static final String OPEN = "OPEN";
    /** The word on a valve's green (closed) indication. */
    public static final String CLOSED = "CLOSED";
    /** White. */
    public static final int INK = 0xFFFFFF;
    /**
     * The shape the box is made for, in font pixels: CLOSED, the longest word (six 5-pixel glyphs and their 1-pixel
     * gaps, 35 wide), by the 8-pixel line. The shorter words drawn in the same box come out the same height.
     */
    public static final float TEXT_W = 35.0f;
    public static final float TEXT_H = 8.0f;
    /** The share of the largest box that fits that is kept on each side as a clear edge. */
    public static final float MARGIN = 0.08f;

    /** The word a breaker's flag of colour {@code rgb} ({@link FlagState}) carries, or null for the neutral flag. */
    public static String text(int rgb) {
        return text(rgb, false);
    }

    /** The word the flag of colour {@code rgb} carries on a valve switch ({@code valve}) or a breaker one; null for the neutral flag. */
    public static String text(int rgb, boolean valve) {
        if (rgb == FlagState.RED) {
            return valve ? OPEN : CLOSE;
        }
        if (rgb == FlagState.GREEN) {
            return valve ? CLOSED : OPEN;
        }
        return null;
    }

    /**
     * The box, in the component's cells, that the engraving of {@code flag} is fitted into: {@code {x, y, w, h, z}}, with
     * {@code z} the top of the flag's face (elevation, as {@link PartDraw} draws it). Its shape is the text's: {@code w}
     * is {@link #TEXT_W} font pixels at some scale and {@code h} {@link #TEXT_H} at the same scale times {@code rowAspect}
     * (as the panel's text is drawn). Null when the part has no faces or nothing fits.
     */
    public static float[] box(BakedPanelModel.Part flag, Placement place, float rowAspect) {
        int faces = flag.faceCount;
        if (faces == 0) {
            return null;
        }
        // The face, as triangles in cells (each face is a quad, or a triangle whose last corner repeats).
        float[] tri = new float[faces * 2 * 6];
        float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE, top = -Float.MAX_VALUE;
        int n = 0;
        for (int f = 0; f < faces; f++) {
            float[] x = new float[4];
            float[] y = new float[4];
            for (int c = 0; c < 4; c++) {
                x[c] = place.offsetX + flag.corner(f, c, 0) * place.scale;
                y[c] = place.offsetY + flag.corner(f, c, 1) * place.rowScale;
                top = Math.max(top, flag.corner(f, c, 2) * place.scale);
                minX = Math.min(minX, x[c]);
                maxX = Math.max(maxX, x[c]);
                minY = Math.min(minY, y[c]);
                maxY = Math.max(maxY, y[c]);
            }
            int[][] split = {{0, 1, 2}, {0, 2, 3}};
            for (int[] t : split) {
                for (int k = 0; k < 3; k++) {
                    tri[n++] = x[t[k]];
                    tri[n++] = y[t[k]];
                }
            }
        }
        float cx = (minX + maxX) / 2.0f;
        float height = maxY - minY;
        // From the widest the text could be, smaller until a box of its shape fits at some height on the flag.
        for (float s = (maxX - minX) / TEXT_W; s > 1.0e-4f; s *= 0.97f) {
            float w = TEXT_W * s;
            float h = TEXT_H * s * rowAspect;
            if (h > height) {
                continue;
            }
            float first = Float.NaN;
            float last = Float.NaN;
            int steps = 48;
            for (int i = 0; i <= steps; i++) {
                float cy = minY + h / 2.0f + (height - h) * i / steps;
                if (inside(tri, n, cx - w / 2.0f, cy - h / 2.0f, w, h)) {
                    if (Float.isNaN(first)) {
                        first = cy;
                    }
                    last = cy;
                }
            }
            if (!Float.isNaN(first)) {
                float cy = (first + last) / 2.0f;
                float keep = 1.0f - 2.0f * MARGIN;
                return new float[] {cx - w * keep / 2.0f, cy - h * keep / 2.0f, w * keep, h * keep, top};
            }
        }
        return null;
    }

    /**
     * Whether the point {@code (x, y)} (cells) lies on the face of {@code flag} as placed. A printed legend whose anchor is on the
     * flag (the GE model's middle position legend sits on its target window) is not drawn while the flag carries its word.
     */
    public static boolean onFlag(BakedPanelModel.Part flag, Placement place, float x, float y) {
        float[] tri = new float[flag.faceCount * 2 * 6];
        int n = 0;
        for (int f = 0; f < flag.faceCount; f++) {
            for (int[] t : new int[][] {{0, 1, 2}, {0, 2, 3}}) {
                for (int k = 0; k < 3; k++) {
                    tri[n++] = place.offsetX + flag.corner(f, t[k], 0) * place.scale;
                    tri[n++] = place.offsetY + flag.corner(f, t[k], 1) * place.rowScale;
                }
            }
        }
        return onFace(tri, n, x, y);
    }

    /** Whether a grid of points over the rectangle, its edges included, all lie on the face. */
    private static boolean inside(float[] tri, int n, float x, float y, float w, float h) {
        int across = 10;
        int down = 5;
        for (int i = 0; i <= across; i++) {
            for (int j = 0; j <= down; j++) {
                if (!onFace(tri, n, x + w * i / across, y + h * j / down)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean onFace(float[] tri, int n, float px, float py) {
        for (int t = 0; t < n; t += 6) {
            float ax = tri[t], ay = tri[t + 1], bx = tri[t + 2], by = tri[t + 3], cx = tri[t + 4], cy = tri[t + 5];
            float d1 = (px - bx) * (ay - by) - (ax - bx) * (py - by);
            float d2 = (px - cx) * (by - cy) - (bx - cx) * (py - cy);
            float d3 = (px - ax) * (cy - ay) - (cx - ax) * (py - ay);
            float area = Math.abs((bx - ax) * (cy - ay) - (cx - ax) * (by - ay));
            if (area < 1.0e-9f) {
                continue; // a repeated corner
            }
            float eps = 1.0e-5f * area;
            boolean negative = d1 < -eps || d2 < -eps || d3 < -eps;
            boolean positive = d1 > eps || d2 > eps || d3 > eps;
            if (!(negative && positive)) {
                return true;
            }
        }
        return false;
    }
}
