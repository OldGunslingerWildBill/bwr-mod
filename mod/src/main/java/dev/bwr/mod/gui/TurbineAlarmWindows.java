package dev.bwr.mod.gui;

/**
 * The alarm windows of a turbine section's AUXILIARIES tab, lit from the alarm bits its menu already carries
 * ({@link PowerModuleMenu#alarms}). The screen lights its windows from these and the section runs the same levels
 * through {@link AlarmSequence} to remember which have been acknowledged. Lamps only: nothing trips the turbine.
 *
 * <p>Pure (no Minecraft class).
 */
public final class TurbineAlarmWindows {
    private TurbineAlarmWindows() {
    }

    /** The windows, in the order they sit on the screen. (The turning gear window after them is a state, not an alarm.) */
    public static final int OIL_PRESS = 0, OIL_LEVEL = 1, OIL_TEMP = 2, OIL_FLOW = 3, OIL_FILTER = 4, BRG_TEMP = 5, SHAFT_VIBR = 6,
            STATOR_TEMP = 7, H2_PRESS = 8, COUNT = 9;

    /** The alarm bits of {@link PowerModuleMenu#alarms}. */
    public static final int BIT_OIL_PRESSURE = 1, BIT_OIL_LEVEL = 2, BIT_OIL_TEMP = 4, BIT_BEARING = 8, BIT_VIBRATION = 16, BIT_WINDING = 32,
            BIT_H2 = 64, BIT_FILTER = 128, BIT_FLOW_LOW = 256, BIT_FLOW_VERY_LOW = 512;

    private static int lit(int alarms, int bit, int level) {
        return (alarms & bit) != 0 ? level : AlarmSequence.DARK;
    }

    /** The level of one window for those alarm bits. */
    public static int level(int window, int alarms) {
        return switch (window) {
            case OIL_PRESS -> lit(alarms, BIT_OIL_PRESSURE, AlarmSequence.ALARM);
            case OIL_LEVEL -> lit(alarms, BIT_OIL_LEVEL, AlarmSequence.ALARM);
            case OIL_TEMP -> lit(alarms, BIT_OIL_TEMP, AlarmSequence.CAUTION);
            case OIL_FLOW -> (alarms & BIT_FLOW_VERY_LOW) != 0 ? AlarmSequence.ALARM : lit(alarms, BIT_FLOW_LOW, AlarmSequence.CAUTION);
            case OIL_FILTER -> lit(alarms, BIT_FILTER, AlarmSequence.CAUTION);
            case BRG_TEMP -> lit(alarms, BIT_BEARING, AlarmSequence.CAUTION);
            case SHAFT_VIBR -> lit(alarms, BIT_VIBRATION, AlarmSequence.CAUTION);
            case STATOR_TEMP -> lit(alarms, BIT_WINDING, AlarmSequence.CAUTION);
            case H2_PRESS -> lit(alarms, BIT_H2, AlarmSequence.CAUTION);
            default -> AlarmSequence.DARK;
        };
    }

    /** The level of every window, indexed by the window constants. */
    public static int[] levels(int alarms) {
        int[] out = new int[COUNT];
        for (int w = 0; w < COUNT; w++) {
            out[w] = level(w, alarms);
        }
        return out;
    }
}
