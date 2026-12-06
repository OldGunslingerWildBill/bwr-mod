package dev.bwr.mod.panel.model;

/**
 * What a control switch's target flag shows. Red always means on / closed (running, breaker closed) and green
 * off / open, on every switch: the colours are not a setting. The two lamp inputs say what the plant is really doing and
 * win when exactly one of them is lit; with neither (or both) lit the flag shows the last operation: red after the
 * turn to the right (+1, the on action), green after the turn to the left (-1), as on a GE breaker control switch,
 * whose handle turns right to close the breaker (GE SB-1 data sheet). A switch nobody has operated shows a neutral
 * dark flag.
 */
public final class FlagState {
    private FlagState() {
    }

    public static final int RED = 0xE02020;
    public static final int GREEN = 0x30D060;
    public static final int NEUTRAL = 0x3A3F44;

    /**
     * @param redLit        the red lamp input is active
     * @param greenLit      the green lamp input is active
     * @param lastOperated  -1 the left, off turn (CLOSE), 0 never operated, +1 the right, on turn (OPEN)
     */
    public static int colour(boolean redLit, boolean greenLit, int lastOperated) {
        return colour(redLit, greenLit, lastOperated, false);
    }

    /**
     * {@link #colour(boolean, boolean, int)} for a switch whose Device is a {@code valve}: there red means the valve is OPEN, so
     * with no lamp to say otherwise the last turn to the left (-1, counterclockwise, which opens) shows red and the last turn to
     * the right (+1, which closes) green. A breaker switch is as above.
     */
    public static int colour(boolean redLit, boolean greenLit, int lastOperated, boolean valve) {
        if (redLit != greenLit) {
            return redLit ? RED : GREEN;
        }
        if (lastOperated == 0) {
            return NEUTRAL;
        }
        return (lastOperated > 0) != valve ? RED : GREEN;
    }
}
