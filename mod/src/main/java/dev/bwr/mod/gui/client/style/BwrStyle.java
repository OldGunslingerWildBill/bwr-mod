package dev.bwr.mod.gui.client.style;

import java.util.ArrayList;
import java.util.List;

/**
 * The design tokens of every machine screen, in one place: the "gunmetal" benchboard palette (dark green-grey painted
 * steel, the colour family of the control consoles' apron and kick plates, with the cream scales, black bezels and red
 * pointers of the in-world panel instruments), a 4 px spacing scale, a type hierarchy and the status vocabulary.
 *
 * <p>This class is deliberately pure (integers and strings, no Minecraft type) so a test can load it on a dedicated
 * server and check the numbers: {@link #textPairs()} lists every text-on-background combination the screens draw and
 * the test requires each to reach {@value #MIN_CONTRAST}:1 (WCAG AA for normal text). A screen never writes a colour
 * literal; it asks for a token, and a token that is only ever used with the surfaces it was checked against stays
 * readable.
 *
 * <h2>Colour is typography, not logic</h2>
 * As before, colour here never decides anything in the plant. A value drawn amber is not a trip, it is a number that
 * has passed a published design figure, and it is always accompanied by a shape and a word ({@link Status}) so it is
 * readable without telling red from green.
 *
 * <h2>Type</h2>
 * Vanilla's bitmap font is only crisp at whole-number scales, so the hierarchy is built from weight, case, colour and
 * one 2x step ({@link Type}) rather than from fractional sizes, which blur at GUI scales 1 to 3.
 */
public final class BwrStyle {
    private BwrStyle() {
    }

    /** WCAG AA contrast for normal-size text. */
    public static final double MIN_CONTRAST = 4.5;

    // ---------------------------------------------------------------
    // Spacing: a 4 px scale. Every gap, padding and margin is one of these.
    // ---------------------------------------------------------------
    public static final int SP1 = 4;
    public static final int SP2 = 8;
    public static final int SP3 = 12;
    public static final int SP4 = 16;
    public static final int SP5 = 24;

    /** Height of one label-value row (a 9 px line plus breathing room). */
    public static final int ROW = 12;
    /** Height of a wrapped text line. */
    public static final int LINE = 10;
    /** Height of buttons, fields and sliders (vanilla's, so keyboard and gamepad users get a familiar target). */
    public static final int CONTROL = 20;
    /** Height of a tab. */
    public static final int TAB = 16;
    /** Height of the title bar. */
    public static final int TITLE_BAR = 20;
    /** Height of a bar meter. */
    public static final int METER = 8;
    /** Side of a status icon. */
    public static final int ICON = 7;
    /** Space kept between the panel and the window edge when the window is small. */
    public static final int WINDOW_MARGIN = SP2;

    // ---------------------------------------------------------------
    // Surfaces (ARGB)
    // ---------------------------------------------------------------
    /** The panel itself. */
    public static final int PANEL = 0xFF262C29;
    /** A card: the first step up from the panel. */
    public static final int SURFACE = 0xFF2D3430;
    /** Buttons and other raised controls. */
    public static final int RAISED = 0xFF303733;
    public static final int RAISED_HOVER = 0xFF343C37;
    public static final int RAISED_PRESSED = 0xFF1C211E;
    /** Wells: bar troughs, text fields, slot backgrounds, the core map. */
    public static final int INSET = 0xFF0B0E0C;
    public static final int TITLEBAR = 0xFF1A1F1C;

    public static final int BORDER = 0xFF4A544E;
    public static final int BORDER_STRONG = 0xFF7A867F;
    /** The keyboard focus ring. */
    public static final int FOCUS = 0xFFFFFFFF;
    /** The grid and rules inside a card. */
    public static final int RULE = 0xFF39423D;

    // ---------------------------------------------------------------
    // Materials: the bevels of the plates, the engraved nameplate, the instrument faces
    // ---------------------------------------------------------------
    /** The lit and the shadowed edge of a plate: light top and left on a raised part, the reverse on a recessed one. */
    public static final int BEVEL_LIGHT = 0xFF5C6861;
    public static final int BEVEL_DARK = 0xFF121513;
    /** The seam round the window and the collar round a button, a lamp or an annunciator window. */
    public static final int GLASS = 0xFF0A0C0B;
    /** An engraved laminate nameplate (the title, the selected tab) and its legend. */
    public static final int PLATE = 0xFFDAD6C4;
    public static final int PLATE_INK = 0xFF1C1C1A;
    /** The instruments, in the colours of the in-world panel gauges: scale card, ink, pointer, demand bug, bezel. */
    public static final int FACE = 0xFFE9E5D4;
    public static final int INK = 0xFF202020;
    public static final int POINTER = 0xFFD03010;
    public static final int DEMAND = 0xFF1B6FE0;
    public static final int BEZEL = 0xFF23282C;
    /** Zone bands on a scale card: the operating window and the limit. Position on the scale carries the meaning too. */
    public static final int ZONE_NORMAL = 0xFF2E8B4E;
    public static final int ZONE_LIMIT = 0xFFC02818;
    /** An annunciator window that is not lit, its legend, and the legend of a lit one. */
    public static final int WINDOW_DARK = 0xFF2B302C;
    public static final int WINDOW_LEGEND = 0xFFA9B0A9;
    public static final int WINDOW_INK = 0xFF141414;
    /** A lamp that is off, and an LED segment that is off. */
    public static final int LAMP_OFF = 0xFF2A2F2C;
    public static final int LED_OFF = 0xFF1B201D;
    /** Hazard stripes: only round a scram, an abort or another control that cannot be taken back. */
    public static final int HAZARD = 0xFFE2B714;
    public static final int HAZARD_DARK = 0xFF15140F;
    /** What a slot is for, as a 2 px tag under its well: the machine takes items here, or gives them. */
    public static final int SLOT_IN = 0xFF6FBAFF;
    public static final int SLOT_OUT = 0xFFF2B93B;
    /** Fluids and energy in a tank column (never text). */
    public static final int WATER = 0xFF3F8FD8;
    public static final int STEAM = 0xFFC9D3D8;
    public static final int OIL = 0xFFB98A2E;
    public static final int ENERGY = 0xFFE8C53A;

    // ---------------------------------------------------------------
    // Text
    // ---------------------------------------------------------------
    public static final int TEXT_PRIMARY = 0xFFF0EEE2;
    public static final int TEXT_SECONDARY = 0xFFB4BBB2;
    public static final int TEXT_DISABLED = 0xFF9BA39C;
    public static final int ACCENT = 0xFFE6DDB8;

    // ---------------------------------------------------------------
    // Buttons
    // ---------------------------------------------------------------
    public static final int PRIMARY = 0xFF1F5F9E;
    public static final int PRIMARY_HOVER = 0xFF2769AA;
    public static final int PRIMARY_PRESSED = 0xFF174C80;
    public static final int DANGER = 0xFFA02C2C;
    public static final int DANGER_HOVER = 0xFFB03535;
    public static final int DANGER_PRESSED = 0xFF7C2020;
    public static final int ON_FILL = 0xFFFFFFFF;
    /** Outlines of the filled button variants (graphic parts, not text). */
    public static final int PRIMARY_BORDER = 0xFF5AA5EE;
    public static final int DANGER_BORDER = 0xFFE06A6A;

    // ---------------------------------------------------------------
    // Status
    // ---------------------------------------------------------------

    /** The silhouette of a status icon: a second channel besides colour. */
    public enum Shape {
        NONE, CIRCLE, TRIANGLE, DIAMOND, SQUARE, RING
    }

    /**
     * What a value is telling the reader. {@link #NONE} is "just a number". Every other status has a colour, a
     * silhouette and a word, so none of them depends on colour perception.
     */
    public enum Status {
        NONE(TEXT_PRIMARY, Shape.NONE, ""),
        NORMAL(0xFF62D690, Shape.CIRCLE, "NORMAL"),
        CAUTION(0xFFF2B93B, Shape.TRIANGLE, "CAUTION"),
        ALARM(0xFFFF7B7B, Shape.DIAMOND, "ALARM"),
        INFO(0xFF6FBAFF, Shape.SQUARE, "INFO"),
        OFF(TEXT_SECONDARY, Shape.RING, "OFF");

        public final int colour;
        public final Shape shape;
        public final String label;

        Status(int colour, Shape shape, String label) {
            this.colour = colour;
            this.shape = shape;
            this.label = label;
        }

        /** The more severe of two statuses, for a card that summarises its rows. */
        public Status worst(Status other) {
            return rank() >= other.rank() ? this : other;
        }

        private int rank() {
            return switch (this) {
                case ALARM -> 4;
                case CAUTION -> 3;
                case INFO -> 2;
                case NORMAL -> 1;
                default -> 0;
            };
        }
    }

    // ---------------------------------------------------------------
    // Type
    // ---------------------------------------------------------------

    /** The type hierarchy. {@code scale} is a whole number so the bitmap font stays crisp. */
    public enum Type {
        /** The window title: bold, primary. */
        TITLE(1, true, false, TEXT_PRIMARY),
        /** A section header: upper case, accent. */
        HEADER(1, false, true, ACCENT),
        /** A section heading in plain sentence case ("Pump", "Water", "Controls"), in the same accent. */
        SECTION(1, false, false, ACCENT),
        /** Everything you read. */
        BODY(1, false, false, TEXT_PRIMARY),
        /** Units, help and secondary detail. */
        CAPTION(1, false, false, TEXT_SECONDARY),
        /** A headline number. */
        DISPLAY(2, false, false, TEXT_PRIMARY);

        public final int scale;
        public final boolean bold;
        public final boolean upper;
        public final int colour;

        Type(int scale, boolean bold, boolean upper, int colour) {
            this.scale = scale;
            this.bold = bold;
            this.upper = upper;
            this.colour = colour;
        }
    }

    // ---------------------------------------------------------------
    // Contrast
    // ---------------------------------------------------------------

    /** A foreground drawn on a background, named for the failure message. */
    public record Pair(String name, int foreground, int background) {
        public double contrast() {
            return BwrStyle.contrast(foreground, background);
        }
    }

    private static double channel(int c) {
        double v = c / 255.0;
        return v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
    }

    /** WCAG relative luminance of an RGB colour (alpha ignored). */
    public static double luminance(int argb) {
        return 0.2126 * channel(argb >> 16 & 0xFF) + 0.7152 * channel(argb >> 8 & 0xFF) + 0.0722 * channel(argb & 0xFF);
    }

    /** WCAG contrast ratio, 1 to 21. */
    public static double contrast(int a, int b) {
        double la = luminance(a);
        double lb = luminance(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    /**
     * Every text-on-background pair the screens draw. The surfaces a text colour may sit on are the ones listed
     * here; {@link #TEXT_DISABLED} is never drawn on a hovered control (a disabled control has no hover state).
     */
    public static List<Pair> textPairs() {
        List<Pair> pairs = new ArrayList<>();
        int[] surfaces = {PANEL, SURFACE, RAISED, INSET, TITLEBAR};
        String[] surfaceNames = {"PANEL", "SURFACE", "RAISED", "INSET", "TITLEBAR"};
        int[] texts = {TEXT_PRIMARY, TEXT_SECONDARY, TEXT_DISABLED, ACCENT, Status.NORMAL.colour, Status.CAUTION.colour,
                Status.ALARM.colour, Status.INFO.colour};
        String[] textNames = {"TEXT_PRIMARY", "TEXT_SECONDARY", "TEXT_DISABLED", "ACCENT", "NORMAL", "CAUTION", "ALARM", "INFO"};
        for (int t = 0; t < texts.length; t++) {
            for (int s = 0; s < surfaces.length; s++) {
                pairs.add(new Pair(textNames[t] + " on " + surfaceNames[s], texts[t], surfaces[s]));
            }
        }
        // Hovered and pressed secondary controls carry primary and secondary text, and the status colours (a toggle that
        // shows its state in colour) but never disabled text.
        int[] liveTexts = {TEXT_PRIMARY, TEXT_SECONDARY, ACCENT, Status.NORMAL.colour, Status.CAUTION.colour,
                Status.ALARM.colour, Status.INFO.colour};
        String[] liveNames = {"TEXT_PRIMARY", "TEXT_SECONDARY", "ACCENT", "NORMAL", "CAUTION", "ALARM", "INFO"};
        for (int t = 0; t < liveTexts.length; t++) {
            pairs.add(new Pair(liveNames[t] + " on RAISED_HOVER", liveTexts[t], RAISED_HOVER));
            pairs.add(new Pair(liveNames[t] + " on RAISED_PRESSED", liveTexts[t], RAISED_PRESSED));
        }
        pairs.add(new Pair("ON_FILL on PRIMARY", ON_FILL, PRIMARY));
        pairs.add(new Pair("ON_FILL on PRIMARY_HOVER", ON_FILL, PRIMARY_HOVER));
        pairs.add(new Pair("ON_FILL on PRIMARY_PRESSED", ON_FILL, PRIMARY_PRESSED));
        pairs.add(new Pair("ON_FILL on DANGER", ON_FILL, DANGER));
        pairs.add(new Pair("ON_FILL on DANGER_HOVER", ON_FILL, DANGER_HOVER));
        pairs.add(new Pair("ON_FILL on DANGER_PRESSED", ON_FILL, DANGER_PRESSED));
        // Engraving: the legend of a nameplate, the numerals of a scale card, and the legends of annunciator windows,
        // dark and lit (a lit window is filled with its status colour and carries a black legend).
        pairs.add(new Pair("PLATE_INK on PLATE", PLATE_INK, PLATE));
        pairs.add(new Pair("INK on FACE", INK, FACE));
        pairs.add(new Pair("WINDOW_LEGEND on WINDOW_DARK", WINDOW_LEGEND, WINDOW_DARK));
        // the dark half of a flashing (unacknowledged) window: its legend in the status colour
        pairs.add(new Pair("CAUTION legend on WINDOW_DARK", Status.CAUTION.colour, WINDOW_DARK));
        pairs.add(new Pair("ALARM legend on WINDOW_DARK", Status.ALARM.colour, WINDOW_DARK));
        for (Status status : new Status[]{Status.NORMAL, Status.CAUTION, Status.ALARM, Status.INFO}) {
            pairs.add(new Pair("WINDOW_INK on a lit " + status + " window", WINDOW_INK, status.colour));
        }
        return pairs;
    }

    /** Non-text parts that must stay distinguishable from what they sit on (WCAG 1.4.11 asks 3:1). */
    public static List<Pair> graphicPairs() {
        List<Pair> pairs = new ArrayList<>();
        pairs.add(new Pair("FOCUS ring on PANEL", FOCUS, PANEL));
        pairs.add(new Pair("FOCUS ring on SURFACE", FOCUS, SURFACE));
        pairs.add(new Pair("BORDER_STRONG on PANEL", BORDER_STRONG, PANEL));
        pairs.add(new Pair("BORDER_STRONG on SURFACE", BORDER_STRONG, SURFACE));
        for (Status s : Status.values()) {
            if (s != Status.NONE) {
                pairs.add(new Pair("status icon " + s + " on SURFACE", s.colour, SURFACE));
                pairs.add(new Pair("status icon " + s + " on INSET", s.colour, INSET));
            }
        }
        pairs.add(new Pair("ACCENT meter fill on INSET", ACCENT, INSET));
        pairs.add(new Pair("POINTER on FACE", POINTER, FACE));
        pairs.add(new Pair("DEMAND bug on FACE", DEMAND, FACE));
        pairs.add(new Pair("ZONE_NORMAL band on FACE", ZONE_NORMAL, FACE));
        pairs.add(new Pair("ZONE_LIMIT band on FACE", ZONE_LIMIT, FACE));
        pairs.add(new Pair("FACE on BEZEL", FACE, BEZEL));
        pairs.add(new Pair("PLATE on TITLEBAR", PLATE, TITLEBAR));
        pairs.add(new Pair("BORDER_STRONG screw on TITLEBAR", BORDER_STRONG, TITLEBAR));
        pairs.add(new Pair("HAZARD on HAZARD_DARK", HAZARD, HAZARD_DARK));
        pairs.add(new Pair("SLOT_IN tag on SURFACE", SLOT_IN, SURFACE));
        pairs.add(new Pair("SLOT_OUT tag on SURFACE", SLOT_OUT, SURFACE));
        pairs.add(new Pair("lit LED on LED_OFF", ACCENT, LED_OFF));
        // phase 2: the fluid of a tank column and the pipes of a mimic line in their dark windows, the selector's pointer bar
        pairs.add(new Pair("WATER on INSET", WATER, INSET));
        pairs.add(new Pair("STEAM on INSET", STEAM, INSET));
        pairs.add(new Pair("OIL on INSET", OIL, INSET));
        pairs.add(new Pair("ENERGY on INSET", ENERGY, INSET));
        pairs.add(new Pair("idle pipe BORDER_STRONG on INSET", BORDER_STRONG, INSET));
        pairs.add(new Pair("selector bar ACCENT on RAISED", ACCENT, RAISED));
        return pairs;
    }

    /** Minimum for the {@link #graphicPairs()}. */
    public static final double MIN_GRAPHIC_CONTRAST = 3.0;
}
