package dev.bwr.mod.gui;

/**
 * The memory behind a row of annunciator windows: which alarms a player has acknowledged. It is the plain annunciator
 * sequence of a control room (ISA-18.1 sequence A, without lock-in):
 *
 * <ul>
 *   <li>a condition comes in: its window <b>flashes</b>;</li>
 *   <li>a player presses Acknowledge while it is in: the window goes <b>steady</b>;</li>
 *   <li>the condition clears: the window goes to <b>ring-back</b>, whether it was acknowledged or not (ISA-18.1 sequence R): it
 *       flashes slowly, and the machine rings a softer bell, until a player presses Acknowledge, which takes it <b>dark</b>;</li>
 *   <li>the condition comes back while in ring-back: that is a new alarm, and it flashes (fast) again.</li>
 * </ul>
 *
 * A window has a level, 0 dark, 1 caution (amber) or 2 alarm (red). A window that was acknowledged at caution and then
 * rises to alarm is a new alarm and flashes again; one that falls from alarm to caution stays acknowledged.
 *
 * <p>The whole row is one {@code long}, three bits a window (two for the level it was last seen at, one for
 * "acknowledged"; the level code 3 is ring-back, and its third bit then says the alarm that cleared was red), so 0 is "nothing in, nothing acknowledged" and a machine that never alarmed saves nothing. It is
 * kept on the machine, on the server, so every player sees the same windows flashing and one press steadies them for
 * all of them.
 *
 * <p>This is lamp memory and nothing else. Nothing in the plant reads it, and acknowledging changes no machine.
 *
 * <p>Pure (no Minecraft class).
 */
public final class AlarmSequence {
    private AlarmSequence() {
    }

    /** The levels a window can be lit at. */
    public static final int DARK = 0, CAUTION = 1, ALARM = 2;
    /** How many windows one state holds. */
    public static final int MAX_WINDOWS = 21;
    /** Every window acknowledged at the highest level: whatever comes in shows steady. For a screen with no machine behind it. */
    public static final long ALL_ACKNOWLEDGED = allAcknowledged();

    /** What a window looks like. */
    public enum Look {
        DARK, FLASHING, STEADY, RINGBACK
    }

    private static long allAcknowledged() {
        long state = 0;
        for (int w = 0; w < MAX_WINDOWS; w++) {
            state = with(state, w, ALARM, true);
        }
        return state;
    }

    private static int clamp(int level) {
        return level <= DARK ? DARK : level >= ALARM ? ALARM : CAUTION;
    }

    private static long with(long state, int window, int level, boolean acknowledged) {
        int shift = 3 * window;
        long bits = clamp(level) | (acknowledged ? 4L : 0L);
        return state & ~(7L << shift) | bits << shift;
    }

    /** The two-bit code of a window in ring-back. */
    private static final int RINGBACK_CODE = 3;

    private static long withRingback(long state, int window, boolean wasAlarm) {
        int shift = 3 * window;
        return state & ~(7L << shift) | (RINGBACK_CODE | (wasAlarm ? 4L : 0L)) << shift;
    }

    private static boolean valid(int window) {
        return window >= 0 && window < MAX_WINDOWS;
    }

    /** The level that window was last seen at. */
    public static int level(long state, int window) {
        if (!valid(window)) {
            return DARK;
        }
        int code = (int) (state >>> 3 * window) & 3;
        return code == RINGBACK_CODE ? DARK : code;
    }

    /** True if that window's condition has cleared and nobody has acknowledged it yet: it is ringing back. */
    public static boolean ringback(long state, int window) {
        return valid(window) && ((int) (state >>> 3 * window) & 3) == RINGBACK_CODE;
    }

    /** The level a ringing-back window lit at when it was in (CAUTION or ALARM); DARK if it is not ringing back. */
    public static int ringbackLevel(long state, int window) {
        return !ringback(state, window) ? DARK : (state >>> 3 * window & 4L) != 0 ? ALARM : CAUTION;
    }

    /** True if that window is in and has been acknowledged. */
    public static boolean acknowledged(long state, int window) {
        return valid(window) && (state >>> 3 * window & 4L) != 0 && level(state, window) != DARK;
    }

    /** One window sees its condition at {@code levelNow}: the state afterwards. */
    public static long step(long state, int window, int levelNow) {
        if (!valid(window)) {
            return state;
        }
        int now = clamp(levelNow);
        if (now == DARK) {
            // cleared: a window that was in rings back (and stays ringing back, or dark, as it is)
            int was = level(state, window);
            return was != DARK ? withRingback(state, window, was == ALARM) : state;
        }
        // in again while ringing back, or higher than it was acknowledged at: a new alarm. Otherwise the acknowledgement stands.
        boolean keep = now != DARK && now <= level(state, window) && acknowledged(state, window);
        return with(state, window, now, keep);
    }

    /** Every window sees its condition ({@code levelsNow[window]}): the state afterwards. Windows past the array are dark. */
    public static long step(long state, int[] levelsNow) {
        for (int w = 0; w < MAX_WINDOWS; w++) {
            state = step(state, w, w < levelsNow.length ? levelsNow[w] : DARK);
        }
        return state;
    }

    /** A player presses Acknowledge: every window that is in goes steady, every window that is ringing back goes dark. */
    public static long acknowledge(long state) {
        for (int w = 0; w < MAX_WINDOWS; w++) {
            int level = level(state, w);
            if (level != DARK) {
                state = with(state, w, level, true);
            } else if (ringback(state, w)) {
                state = with(state, w, DARK, false);
            }
        }
        return state;
    }

    /** True while any window is in and not acknowledged, or ringing back: there is something for the Acknowledge button to do. */
    public static boolean anyUnacknowledged(long state) {
        for (int w = 0; w < MAX_WINDOWS; w++) {
            if (level(state, w) != DARK && !acknowledged(state, w) || ringback(state, w)) {
                return true;
            }
        }
        return false;
    }

    /** One bit per window (bit w is window w): set while that window is in and not acknowledged. The horn starts when this gains a bit and stops when it is 0. */
    public static int unacknowledgedMask(long state) {
        int mask = 0;
        for (int w = 0; w < MAX_WINDOWS; w++) {
            if (level(state, w) != DARK && !acknowledged(state, w)) {
                mask |= 1 << w;
            }
        }
        return mask;
    }

    /** One bit per window: set while that window is ringing back (its condition cleared and nobody has acknowledged it). The ring-back bell runs while this is not 0. */
    public static int ringbackMask(long state) {
        int mask = 0;
        for (int w = 0; w < MAX_WINDOWS; w++) {
            if (ringback(state, w)) {
                mask |= 1 << w;
            }
        }
        return mask;
    }

    /**
     * How a window that the screen lights at {@code shownLevel} looks: dark when it is not lit, steady when the machine
     * has it acknowledged at that level or a higher one, flashing otherwise (so a window the machine has not seen yet
     * starts out flashing, not steady).
     */
    public static Look look(long state, int window, int shownLevel) {
        int shown = clamp(shownLevel);
        if (shown == DARK) {
            return ringback(state, window) ? Look.RINGBACK : Look.DARK;
        }
        return acknowledged(state, window) && level(state, window) >= shown ? Look.STEADY : Look.FLASHING;
    }
}
