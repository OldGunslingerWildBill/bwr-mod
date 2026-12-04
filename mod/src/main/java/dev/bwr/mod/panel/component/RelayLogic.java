package dev.bwr.mod.panel.component;

/**
 * The interlock relay's state machine, with no Minecraft types so it can be tested directly.
 *
 * <p>The relay is hardware: it has no setpoint, delay or judgement of its own. Every number here (the comparison, the
 * setpoint, the deadband, the delay, how many channels must agree) is a setting a player typed.
 *
 * <pre>
 *   each enabled channel:  condition  --(held for its delay)-->  active
 *   NORMAL  --(K of the N channels active, not bypassed)-->  TRIPPED  (seals in)
 *   TRIPPED --(reset, once fewer than K conditions hold)-->  NORMAL
 * </pre>
 * <ul>
 *   <li>A condition is a comparison of the channel's input with the channel's setpoint: above, below, true or false.
 *       Above and below clear only past the deadband (above clears when the input is below setpoint minus deadband).
 *       No signal ({@code NaN}) is never a condition.</li>
 *   <li>A channel is active once its condition has held without a break for its delay; delay 0 is instant.</li>
 *   <li>The relay trips when at least {@code required} (K) of the {@code channels} (N) are active: K = 1 is OR, K = N is
 *       AND. Once tripped it stays tripped (seal-in) until reset. A channel that is active when the relay trips, or
 *       becomes active while it is tripped, is remembered (first-out) until the reset.</li>
 *   <li>While bypassed the relay never trips (the test button included) and no delay runs; a trip that is already in
 *       stays until reset. A condition that is already there when the bypass is lifted trips it (after its delay).</li>
 *   <li>Reset is the rising edge of the reset input or a face button press. It works only when fewer than K conditions
 *       hold (the demand has cleared), or while the relay is bypassed; otherwise it is refused and the relay stays tripped. Auto-reset, when switched
 *       on, does the same by itself once the demand has cleared (a trip made with the test button is not auto-reset).</li>
 *   <li>A <em>quiet</em> evaluation (the world loaded, a source was bound, a setting was edited) only follows the inputs:
 *       it never trips and never resets. A channel whose condition is already true during a quiet evaluation is
 *       <em>blocked</em> until its condition has cleared once, so loading a world, wiring or editing never fires anything.</li>
 * </ul>
 */
public final class RelayLogic {
    public static final int CHANNELS = 4;
    public static final String ABOVE = "above";
    public static final String BELOW = "below";
    public static final String TRUE = "true";
    public static final String FALSE = "false";

    // ---- settings

    public int channels = 1;
    public int required = 1;
    public boolean autoReset;
    public final String[] mode = {ABOVE, ABOVE, ABOVE, ABOVE};
    public final double[] setpoint = new double[CHANNELS];
    public final double[] deadband = new double[CHANNELS];
    public final double[] delaySeconds = new double[CHANNELS];

    // ---- saved state

    private boolean tripped;
    private boolean byTest;
    private final boolean[] first = new boolean[CHANNELS];

    // ---- live state, never saved

    private final boolean[] condition = new boolean[CHANNELS];
    private final boolean[] blocked = new boolean[CHANNELS];
    private final long[] since = {-1L, -1L, -1L, -1L};
    /** Whether the input was a number at the last evaluation (a signal that was there). */
    private final boolean[] seen = new boolean[CHANNELS];
    private boolean resetHigh;
    private boolean bypassed;

    /** What one evaluation did. */
    public static final class Result {
        public boolean tripped;
        public boolean reset;
        public boolean firstOutChanged;
        /** A reset input edge came while the demand was still there (and no bypass): refused. */
        public boolean resetRefused;
        /** Game tick at which the earliest pending delay runs out, or -1 when none is pending. */
        public long due = -1L;

        public boolean changed() {
            return tripped || reset || firstOutChanged;
        }
    }

    public boolean isTripped() {
        return tripped;
    }

    public boolean isByTest() {
        return byTest;
    }

    public boolean isFirstOut(int channel) {
        return channel >= 0 && channel < CHANNELS && first[channel];
    }

    public int firstOutMask() {
        int mask = 0;
        for (int i = 0; i < CHANNELS; i++) {
            mask |= first[i] ? 1 << i : 0;
        }
        return mask;
    }

    public boolean isBypassed() {
        return bypassed;
    }

    public boolean condition(int channel) {
        return channel >= 0 && channel < CHANNELS && condition[channel];
    }

    public boolean blocked(int channel) {
        return channel >= 0 && channel < CHANNELS && blocked[channel];
    }

    /** K, never more than the number of enabled channels and never less than 1. */
    public int effectiveRequired() {
        return Math.max(1, Math.min(required, Math.max(1, channels)));
    }

    /** How many enabled channels have their condition true now (before delays). */
    public int conditionCount() {
        int n = 0;
        for (int i = 0; i < Math.min(channels, CHANNELS); i++) {
            n += condition[i] ? 1 : 0;
        }
        return n;
    }

    /** Whether the demand to trip is still there: K or more conditions hold. A reset is refused while it is. */
    public boolean demand() {
        return conditionCount() >= effectiveRequired();
    }

    /** Whether a reset is refused now: the demand is still there and the relay is not bypassed (a bypassed relay can be reset, as in a real plant). */
    public boolean resetBlocked() {
        return demand() && !bypassed;
    }

    /** Whether channel {@code channel} is counted and its condition has held for its delay at game tick {@code now}. */
    public boolean isActive(int channel, long now) {
        return channel >= 0 && channel < Math.min(channels, CHANNELS) && since[channel] >= 0
                && now - since[channel] >= delayTicks(delaySeconds[channel]);
    }

    /** The game tick at which channel {@code channel}'s delay runs out, or -1 when it is not timing. */
    public long dueTick(int channel, long now) {
        if (channel < 0 || channel >= Math.min(channels, CHANNELS) || since[channel] < 0 || isActive(channel, now) || bypassed) {
            return -1L;
        }
        return since[channel] + delayTicks(delaySeconds[channel]);
    }

    public static long delayTicks(double seconds) {
        return seconds <= 0.0 ? 0L : Math.round(seconds * 20.0);
    }

    /**
     * One channel's condition. {@code was} is the condition at the last evaluation, for the deadband. Anything that is
     * not a number is false.
     */
    public static boolean compare(String mode, double input, double setpoint, double deadband, boolean was) {
        if (Double.isNaN(input)) {
            return false;
        }
        double band = Math.max(0.0, Double.isNaN(deadband) ? 0.0 : deadband);
        return switch (mode) {
            case ABOVE -> was ? input > setpoint - band : input > setpoint;
            case BELOW -> was ? input < setpoint + band : input < setpoint;
            case TRUE -> input >= 0.5;
            case FALSE -> input < 0.5;
            default -> false;
        };
    }

    /**
     * Follows the inputs and, unless {@code quiet}, trips and resets. {@code channelInputs} holds the first
     * {@link #CHANNELS} inputs; {@code reset} and {@code bypass} are the two control inputs (NaN when unwired).
     */
    public Result evaluate(double[] channelInputs, double reset, double bypass, long now, boolean quiet) {
        return evaluate(channelInputs, null, reset, bypass, now, quiet);
    }

    /**
     * {@link #evaluate(double[], double, double, long, boolean)} that also knows which channels read a machine
     * ({@code machineInput[i]}: a plant signal or a CC port, which read no signal while the machine is not loaded). A
     * machine's signal that comes back with its condition already true (the chunk just loaded, the device was rebuilt) is
     * blocked until it has cleared once, like one that was there when the world loaded: a signal appearing is not a crossing.
     */
    public Result evaluate(double[] channelInputs, boolean[] machineInput, double reset, double bypass, long now, boolean quiet) {
        Result result = new Result();
        bypassed = !Double.isNaN(bypass) && bypass >= 0.5;
        int enabled = Math.min(channels, CHANNELS);
        for (int i = 0; i < CHANNELS; i++) {
            double input = i < channelInputs.length ? channelInputs[i] : Double.NaN;
            boolean valid = !Double.isNaN(input);
            boolean appeared = valid && !seen[i] && machineInput != null && i < machineInput.length && machineInput[i];
            seen[i] = valid;
            boolean next = i < enabled && compare(mode[i], input, setpoint[i], deadband[i], condition[i]);
            if (!next) {
                condition[i] = false;
                blocked[i] = false;
                since[i] = -1L;
            } else if (!condition[i]) {
                condition[i] = true;
                blocked[i] = quiet || appeared; // already there while only following, or just appeared: it must clear before it counts
            }
            if (bypassed || blocked[i] || !condition[i]) {
                since[i] = -1L;
            } else if (since[i] < 0) {
                since[i] = now;
            }
        }
        boolean resetEdge = !resetHigh && !Double.isNaN(reset) && reset >= 0.5;
        resetHigh = !Double.isNaN(reset) && reset >= 0.5;

        int active = 0;
        boolean[] activeNow = new boolean[CHANNELS];
        for (int i = 0; i < enabled; i++) {
            if (since[i] >= 0 && now - since[i] >= delayTicks(delaySeconds[i])) {
                activeNow[i] = true;
                active++;
            }
        }
        if (!quiet) {
            if (tripped) {
                for (int i = 0; i < enabled; i++) {
                    if (activeNow[i] && !first[i]) {
                        first[i] = true;
                        result.firstOutChanged = true;
                    }
                }
                if (resetEdge && resetBlocked()) {
                    result.resetRefused = true;
                } else if (resetEdge || autoReset && !byTest && !demand()) {
                    clearTrip();
                    result.reset = true;
                }
            } else if (!bypassed && active >= effectiveRequired()) {
                tripped = true;
                byTest = false;
                result.tripped = true;
                for (int i = 0; i < enabled; i++) {
                    if (activeNow[i]) {
                        first[i] = true;
                    }
                }
            }
        }
        for (int i = 0; i < enabled; i++) {
            if (since[i] >= 0 && !activeNow[i] && !bypassed) {
                long due = since[i] + delayTicks(delaySeconds[i]);
                if (result.due < 0 || due < result.due) {
                    result.due = due;
                }
            }
        }
        return result;
    }

    /** The face's TEST button: trips the relay for checking the wiring. Refused while bypassed or already tripped. */
    public boolean test() {
        if (bypassed || tripped) {
            return false;
        }
        tripped = true;
        byTest = true;
        return true;
    }

    /** The face's RESET button. Refused when the relay is not tripped or the demand is still there (a bypassed relay resets anyway). */
    public boolean resetPressed() {
        if (!tripped || resetBlocked()) {
            return false;
        }
        clearTrip();
        return true;
    }

    private void clearTrip() {
        tripped = false;
        byTest = false;
        java.util.Arrays.fill(first, false);
    }

    // ---- persistence (plain values so this class needs no NBT)

    public void restore(boolean tripped, boolean byTest, int firstMask) {
        this.tripped = tripped;
        this.byTest = tripped && byTest;
        for (int i = 0; i < CHANNELS; i++) {
            first[i] = tripped && (firstMask >> i & 1) != 0;
        }
    }
}
