package dev.bwr.mod.gui;

/**
 * The reactor panel's annunciator windows and what lights each: the same figures that colour the reading the window
 * belongs to. The screen lights its windows from these, and the controller runs the same levels through
 * {@link AlarmSequence} so it can remember which have been acknowledged. They are lamps: nothing in the plant reads
 * them and nothing trips on them.
 *
 * <p>Pure (no Minecraft class).
 */
public final class ReactorAlarmWindows {
    private ReactorAlarmWindows() {
    }

    /** The windows, in the order they sit on the panel. */
    public static final int SCRAM = 0, POWER = 1, PRESS = 2, LEVEL = 3, PERIOD = 4, CLAD = 5, ACCUM = 6, COUNT = 7;

    /** Power as a share of rated: amber from 105 %, red from 120 %. */
    public static final double POWER_CAUTION = 1.05, POWER_ALARM = 1.20;
    /** Dome pressure, psig: amber from the design limit, red from the code limit. */
    public static final double PRESSURE_CAUTION_PSIG = 1250.0, PRESSURE_ALARM_PSIG = 1375.0;
    /** Peak cladding temperature, C: amber from 1000, red from 1200 (the zirconium-water reaction's onset). */
    public static final double CLAD_CAUTION_C = 1000.0, CLAD_ALARM_C = 1200.0;
    /**
     * Typical short-period alarm figures of a BWR's startup instrumentation: a period alarm in the region of 30 s, and a
     * short-period trip setting in the region of 10 s. Here they only colour a window.
     */
    public static final double PERIOD_CAUTION_SECONDS = 30.0, PERIOD_ALARM_SECONDS = 10.0;
    /** Reactivity at which the core is prompt critical, in dollars. */
    public static final double PROMPT_CRITICAL_DOLLARS = 1.0;

    private static int above(double value, double caution, double alarm) {
        return value >= alarm ? AlarmSequence.ALARM : value >= caution ? AlarmSequence.CAUTION : AlarmSequence.DARK;
    }

    /** Red for a scram, amber for a half scram (one manual channel tripped, nothing moved). */
    public static int scram(boolean scramActive, boolean channelA, boolean channelB) {
        return scramActive ? AlarmSequence.ALARM : channelA != channelB ? AlarmSequence.CAUTION : AlarmSequence.DARK;
    }

    public static int power(double fractionOfRated) {
        return above(fractionOfRated, POWER_CAUTION, POWER_ALARM);
    }

    public static int pressure(double psig) {
        return above(psig, PRESSURE_CAUTION_PSIG, PRESSURE_ALARM_PSIG);
    }

    /** Red while any fuel is uncovered. */
    public static int level(double uncoveredFuelFraction) {
        return uncoveredFuelFraction > 0.0 ? AlarmSequence.ALARM : AlarmSequence.DARK;
    }

    /** A period indication counts when it is a positive, finite number of seconds. */
    public static boolean rising(double seconds) {
        return Double.isFinite(seconds) && seconds > 0.0;
    }

    /** The shorter positive period of the two channels, or NaN when neither shows the flux rising. */
    public static double shortestPositivePeriod(double srmSeconds, double irmSeconds) {
        boolean srm = rising(srmSeconds);
        boolean irm = rising(irmSeconds);
        return srm && irm ? Math.min(srmSeconds, irmSeconds) : srm ? srmSeconds : irm ? irmSeconds : Double.NaN;
    }

    /** Amber for a positive period under 30 s on either channel; red under 10 s, or at prompt criticality. */
    public static int period(double srmSeconds, double irmSeconds, double reactivityDollars) {
        double period = shortestPositivePeriod(srmSeconds, irmSeconds);
        if (reactivityDollars >= PROMPT_CRITICAL_DOLLARS || period < PERIOD_ALARM_SECONDS) {
            return AlarmSequence.ALARM;
        }
        return period < PERIOD_CAUTION_SECONDS ? AlarmSequence.CAUTION : AlarmSequence.DARK;
    }

    public static int clad(double peakCelsius) {
        return above(peakCelsius, CLAD_CAUTION_C, CLAD_ALARM_C);
    }

    /** Amber while any control rod drive accumulator is not charged. */
    public static int accumulators(int charged, int rods) {
        return charged < rods ? AlarmSequence.CAUTION : AlarmSequence.DARK;
    }

    /** The level of every window, indexed by the window constants. */
    public static int[] levels(boolean scramActive, boolean channelA, boolean channelB, double powerFractionOfRated, double pressurePsig,
                               double uncoveredFuelFraction, double srmPeriodSeconds, double irmPeriodSeconds, double reactivityDollars,
                               double peakCladC, int chargedAccumulators, int rods) {
        int[] out = new int[COUNT];
        out[SCRAM] = scram(scramActive, channelA, channelB);
        out[POWER] = power(powerFractionOfRated);
        out[PRESS] = pressure(pressurePsig);
        out[LEVEL] = level(uncoveredFuelFraction);
        out[PERIOD] = period(srmPeriodSeconds, irmPeriodSeconds, reactivityDollars);
        out[CLAD] = clad(peakCladC);
        out[ACCUM] = accumulators(chargedAccumulators, rods);
        return out;
    }
}
