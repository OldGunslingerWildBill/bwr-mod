package dev.bwr.mod.panel.component;

/**
 * Where things are on the interlock relay's face, as fractions of its width and height, shared by the server (which button
 * a click lands on) and the client model (where it draws them). Top to bottom: the legend, the status window (NORMAL,
 * TRIPPED or BYPASSED), the four first-out lamps, and the RESET and TEST buttons.
 */
public final class RelayFace {
    private RelayFace() {
    }

    public static final int RESET = 0;
    public static final int TEST = 1;

    public static final float LEGEND_TOP = 0.03f, LEGEND_BOTTOM = 0.17f;
    public static final float STATUS_TOP = 0.19f, STATUS_BOTTOM = 0.47f;
    public static final float LAMPS_TOP = 0.51f, LAMPS_BOTTOM = 0.70f;
    public static final float BUTTONS_TOP = 0.74f, BUTTONS_BOTTOM = 0.97f;
    /** Margin at each side, and the gap between the two buttons, as fractions of the width. */
    public static final float SIDE = 0.05f, GAP = 0.06f;

    /** The button under a click at {@code (cellX, cellY)} on a face {@code width} x {@code height} cells, or -1 for none. */
    public static int buttonAt(double width, double height, double cellX, double cellY) {
        if (height <= 0.0 || cellY < height * (BUTTONS_TOP - 0.03f) || cellY > height) {
            return -1;
        }
        return cellX < width / 2.0 ? RESET : TEST;
    }
}
