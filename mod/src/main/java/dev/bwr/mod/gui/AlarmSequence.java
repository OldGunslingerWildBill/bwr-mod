package dev.bwr.mod.gui;

/**
 * The memory behind a row of annunciator windows: which alarms a player has acknowledged. It is the plain annunciator
 * sequence of a control room (ISA-18.1 sequence A, without lock-in):
 *
 * <ul>
 *   <li>a condition comes in: its window <b>flashes</b>;</li>
 *   <li>a player presses Acknowledge while it is in: the window goes <b>steady</b>;</li>
 *   <li>the condition clears: the window goes <b>dark</b>, acknowledged or not, and the next time it comes in it is new
 *       again.</li>
 * </ul>
 *
 * A window has a level, 0 dark, 1 caution (amber) or 2 alarm (red). A window that was acknowledged at caution and then
 * rises to alarm is a new alarm and flashes again; one that falls from alarm to caution stays acknowledged.
 *
 * <p>The whole row is one {@code long}, three bits a window (two for the level it was last seen at, one for
 * "acknowledged"), so 0 is "nothing in, nothing acknowledged" and a machine that never alarmed saves nothing. It is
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
        DARK, FLASHING, STEADY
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

    private static boolean valid(int window) {
        return window >= 0 && window < MAX_WINDOWS;
    }

    /** The level that window was last seen at. */
    public static int level(long state, int window) {
        return valid(window) ? clamp((int) (state >>> 3 * window) & 3) : DARK;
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
        // cleared: dark and forgotten. Higher than it was acknowledged at: a new alarm. Otherwise the acknowledgement stands.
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

    /** A player presses Acknowledge: every window that is in goes steady. Windows that are dark stay as they are. */
    public static long acknowledge(long state) {
        for (int w = 0; w < MAX_WINDOWS; w++) {
            int level = level(state, w);
            if (level != DARK) {
                state = with(state, w, level, true);
            }
        }
        return state;
    }

    /** True while any window is in and not acknowledged: there is something for the Acknowledge button to do. */
    public static boolean anyUnacknowledged(long state) {
        for (int w = 0; w < MAX_WINDOWS; w++) {
            if (level(state, w) != DARK && !acknowledged(state, w)) {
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

    /** One bit per window: set for a window that was in at {@code before} and is dark at {@code after} (its alarm cleared, acknowledged or not). */
    public static int clearedMask(long before, long after) {
        int mask = 0;
        for (int w = 0; w < MAX_WINDOWS; w++) {
            if (level(before, w) != DARK && level(after, w) == DARK) {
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
            return Look.DARK;
        }
        return acknowledged(state, window) && level(state, window) >= shown ? Look.STEADY : Look.FLASHING;
    }
}
