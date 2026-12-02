package dev.bwr.mod.gui.client;

import dev.bwr.mod.gui.ReactorAlarmWindows;
import dev.bwr.mod.gui.client.style.BwrStyle.Status;

import java.util.Locale;

/**
 * What lights the reactor panel's PERIOD annunciator window. The period is the time the neutron flux takes to grow by
 * a factor of e: the shorter it is, the faster power is rising. The window reads the two period indications the panel
 * already shows, the source range (SRM) and the intermediate range (IRM) channel, and takes the shorter positive one.
 *
 * <ul>
 *   <li>amber: a positive period shorter than {@link #CAUTION_SECONDS};</li>
 *   <li>red: a positive period shorter than {@link #ALARM_SECONDS}, or reactivity at or above 1.00 $ (prompt critical, where
 *       the period is extremely short whatever a channel shows);</li>
 *   <li>dark: anything else, including the negative periods after a scram and a steady ("inf") flux.</li>
 * </ul>
 *
 * It is a lamp on a panel. Nothing in the plant reads it and nothing trips on it. The channels are instruments, not the
 * model: a saturated source range channel can show a negative period on a core that is climbing, and this window is
 * then lit only by the other channel, which is why both period rows stay on the panel uncoloured.
 *
 * <p>Pure (no Minecraft class), so a test on the dedicated server can check it.
 */
public final class ReactorPeriodAlarm {
    private ReactorPeriodAlarm() {
    }

    /**
     * Typical short-period alarm figures of a BWR's startup instrumentation: a period alarm in the region of 30 s, and a
     * short-period trip setting in the region of 10 s. Here they only colour a window.
     */
    public static final double CAUTION_SECONDS = ReactorAlarmWindows.PERIOD_CAUTION_SECONDS;
    public static final double ALARM_SECONDS = ReactorAlarmWindows.PERIOD_ALARM_SECONDS;
    /** Reactivity at which the core is prompt critical, in dollars. */
    public static final double PROMPT_CRITICAL_DOLLARS = ReactorAlarmWindows.PROMPT_CRITICAL_DOLLARS;

    /** A period indication counts when it is a positive, finite number of seconds. */
    private static boolean rising(double seconds) {
        return ReactorAlarmWindows.rising(seconds);
    }

    /** The shorter positive period of the two channels, or NaN when neither shows the flux rising. */
    public static double shortestPositive(double srmSeconds, double irmSeconds) {
        return ReactorAlarmWindows.shortestPositivePeriod(srmSeconds, irmSeconds);
    }

    /**
     * The status the PERIOD window is lit in; NONE for dark. The figures are {@link ReactorAlarmWindows#period}'s, which
     * the controller reads too (to remember which windows were acknowledged), so the two cannot drift apart.
     */
    public static Status status(double srmSeconds, double irmSeconds, double reactivityDollars) {
        return switch (ReactorAlarmWindows.period(srmSeconds, irmSeconds, reactivityDollars)) {
            case dev.bwr.mod.gui.AlarmSequence.ALARM -> Status.ALARM;
            case dev.bwr.mod.gui.AlarmSequence.CAUTION -> Status.CAUTION;
            default -> Status.NONE;
        };
    }

    /** The window's full wording: the period in seconds and which limit it is past. */
    public static String meaning(double srmSeconds, double irmSeconds, double reactivityDollars) {
        double period = shortestPositive(srmSeconds, irmSeconds);
        String channel = Double.isNaN(period) ? "" : rising(irmSeconds) && period == irmSeconds ? " on the IRM channel" : " on the SRM channel";
        String reading = Double.isNaN(period) ? "neither channel shows a positive period"
                : String.format(Locale.ROOT, "%.1f s%s", period, channel);
        if (reactivityDollars >= PROMPT_CRITICAL_DOLLARS) {
            return String.format(Locale.ROOT, "Period: prompt critical, the reactivity is %.2f $ (at or above %.2f $), so the period is extremely short. Reading: %s",
                    reactivityDollars, PROMPT_CRITICAL_DOLLARS, reading);
        }
        if (period < ALARM_SECONDS) {
            return String.format(Locale.ROOT, "Period: %s, shorter than the %.0f s short-period limit", reading, ALARM_SECONDS);
        }
        if (period < CAUTION_SECONDS) {
            return String.format(Locale.ROOT, "Period: %s, shorter than the %.0f s period alarm", reading, CAUTION_SECONDS);
        }
        return String.format(Locale.ROOT, "Period: %s. Amber under %.0f s, red under %.0f s or at %.2f $ of reactivity", reading,
                CAUTION_SECONDS, ALARM_SECONDS, PROMPT_CRITICAL_DOLLARS);
    }
}
