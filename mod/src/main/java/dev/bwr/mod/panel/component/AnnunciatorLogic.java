package dev.bwr.mod.panel.component;

/**
 * The annunciator state machine (ISA-18.1 sequence R, ring-back), with no Minecraft types
 * so it can be tested directly.
 *
 * <pre>
 *   NORMAL   --condition-->  ALARM (fast flash)  --acknowledge-->  ACKED (steady)
 *   ALARM or ACKED  --condition clears-->  RINGBACK (slow flash, a soft bell rings)
 *   RINGBACK --acknowledge-->  NORMAL (off)        [automatic reset]
 *   RINGBACK --condition returns-->  ALARM (a new alarm)
 * </pre>
 * <ul>
 *   <li>Whether a cleared alarm was acknowledged or not, it rings back until a player acknowledges it, and acknowledging then
 *       turns it off at once.</li>
 *   <li>With {@code manualReset} acknowledging a ringing-back window leaves it steady (ACKED, its condition gone) until RESET.</li>
 *   <li>RESET only affects an acknowledged alarm whose condition has cleared;
 *       it never silences an alarm nobody has acknowledged.</li>
 *   <li>No signal ({@code NaN}) holds the current state.</li>
 * </ul>
 *
 * <p>A window set as a plain <em>indicator</em> ({@link #setIndicator}) has no sequence at all: it is steady while its condition is
 * true and dark while it is false, its state is always NORMAL, and ACK and RESET do nothing to it.
 */
public final class AnnunciatorLogic {
    public enum State { NORMAL, ALARM, ACKED, RINGBACK }

    public enum Display { OFF, FLASH, STEADY, RINGBACK }

    public static final String ABOVE = "above";
    public static final String BELOW = "below";
    public static final String EQUALS = "equals";

    private State state = State.NORMAL;
    private boolean condition;
    private boolean manualReset;
    private boolean indicator;

    /** Whether this window is a plain ON/OFF indicator with no alarm sequence. */
    public boolean indicator() {
        return indicator;
    }

    /** Makes the window a plain indicator (or an alarm window again); an indicator holds no latched state, so whatever was latched is dropped. */
    public void setIndicator(boolean indicator) {
        this.indicator = indicator;
        if (indicator) {
            state = State.NORMAL;
        }
    }

    public State state() {
        return state;
    }

    /** Whether the alarm condition was true at the last update. */
    public boolean condition() {
        return condition;
    }

    public boolean manualReset() {
        return manualReset;
    }

    public void setManualReset(boolean manualReset) {
        this.manualReset = manualReset;
    }

    /** What the window shows. */
    public Display display() {
        if (indicator) {
            return condition ? Display.STEADY : Display.OFF;
        }
        return switch (state) {
            case NORMAL -> Display.OFF;
            case ALARM -> Display.FLASH;
            case ACKED -> Display.STEADY;
            case RINGBACK -> Display.RINGBACK;
        };
    }

    /**
     * Evaluates an alarm condition. Anything unknown, or a signal that is not a number, is false.
     *
     * @param mode {@link #ABOVE} (input &gt; setpoint), {@link #BELOW} (input &lt; setpoint) or
     *             {@link #EQUALS} (input == setpoint)
     */
    public static boolean evaluate(String mode, double input, double setpoint) {
        if (Double.isNaN(input) || Double.isNaN(setpoint)) {
            return false;
        }
        return switch (mode) {
            case ABOVE -> input > setpoint;
            case BELOW -> input < setpoint;
            case EQUALS -> Math.abs(input - setpoint) <= 1.0e-9 * Math.max(1.0, Math.abs(setpoint));
            default -> false;
        };
    }

    /** The condition changed (or was re-evaluated). Returns whether the state changed. */
    public boolean update(boolean now) {
        State before = state;
        boolean wasCondition = condition;
        condition = now;
        if (indicator) {
            return now != wasCondition; // lit or dark with its condition, nothing latched
        }
        if (now && (state == State.NORMAL || state == State.RINGBACK)) {
            state = State.ALARM; // in again, even while ringing back: a new alarm
        } else if (!now && (state == State.ALARM || state == State.ACKED) && !(state == State.ACKED && manualReset && !wasCondition)) {
            // Only a true -> false change rings back: a manual-reset window that was acknowledged after it cleared stays steady until RESET.
            state = State.RINGBACK; // cleared, acknowledged or not: it rings back until it is acknowledged
        }
        return state != before;
    }

    /** The input was unlinked: the window goes back to normal at once. Returns whether the state changed. */
    public boolean clear() {
        boolean changed = state != State.NORMAL || condition;
        state = State.NORMAL;
        condition = false;
        return changed;
    }

    /** ACK pressed. Returns whether the state changed. */
    public boolean acknowledge() {
        if (indicator || state != State.ALARM && state != State.RINGBACK) {
            return false;
        }
        state = condition || manualReset ? State.ACKED : State.NORMAL;
        return true;
    }

    /** RESET pressed. Returns whether the state changed. */
    public boolean reset() {
        return reset(false);
    }

    /** RESET pressed; {@code noSignal} (the input reads nothing) lets it clear an acknowledged window whose last condition is unknown. */
    public boolean reset(boolean noSignal) {
        if (!indicator && state == State.ACKED && (!condition || noSignal)) {
            condition = false;
            state = State.NORMAL;
            return true;
        }
        return false;
    }

    // ---- persistence (plain ints so this class needs no NBT)

    public int stateId() {
        return state.ordinal();
    }

    public void restore(int stateId, boolean condition) {
        State[] all = State.values();
        this.state = !indicator && stateId >= 0 && stateId < all.length ? all[stateId] : State.NORMAL;
        this.condition = condition;
    }
}
