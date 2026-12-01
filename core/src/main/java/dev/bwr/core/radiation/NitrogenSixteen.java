package dev.bwr.core.radiation;

import dev.bwr.core.PhysicalConstants;

/**
 * Activation of the water passing the core: nitrogen-16 and oxygen-19 in the steam. Pure arithmetic, no Minecraft.
 *
 * <p>Fast neutrons turn oxygen in the coolant into radioactive isotopes:
 * <ul>
 *   <li>O-16 (n,p) N-16: threshold above 10 MeV, so it follows the fast flux, which follows fission power.
 *       Half-life 7.13 s, and each decay gives a 6.13 MeV (69 %) or 7.12 MeV (5 %) gamma, the hardest
 *       radiation in a BWR plant. This is why the main steam lines and the turbine are a radiation area at
 *       power.</li>
 *   <li>O-18 (n,gamma) O-19: 0.2 % of oxygen is O-18, so it is weaker, half-life 26.9 s, gammas of 0.20 and
 *       1.37 MeV. It is a small tail, and because it lives longer it is what is left once the N-16 has gone.</li>
 * </ul>
 * N-16 mostly leaves the vessel in the steam, so the steam lines and the turbine carry it. By the time it reaches a
 * point it has decayed for as long as the steam took to get there, so the source depends on where you stand.
 *
 * <h2>Model</h2>
 * Steam is treated as plug flow. Every second the core records how much activity a unit of steam picks up
 * (<i>concentration</i>: fission power over steam flow, times pressure, since a kilogram of dense steam carries more
 * than a kilogram of thin steam's worth of line) and how far the steam has been carried since ({@code advected},
 * metres at {@link #LINE_SPEED_RATED_M_PER_S} scaled by steam flow). The steam at a point {@code x} metres from the
 * core left it when the advected distance had grown by {@code x}, and has decayed for the time since:
 * <pre>
 *   strength(x) = c(t0) x ( e^(-lambda_N16 age) + w_O19 e^(-lambda_O19 age) ),   age = now - t0
 * </pre>
 * Flow stopping (MSIVs shut, turbine tripped) stops the steam moving, so what is in the line simply decays in place.
 * A scram takes the fission power, and so the source, down on the delayed neutron timescale; a minute later the
 * N-16 is gone and a fraction of a percent of O-19 remains.
 *
 * <p>The result is a dimensionless fraction of the <i>rated-power, zero-age</i> strength. The world adapter
 * multiplies by a gamma power per block of steam line or per turbine and feeds the existing point-source dose path
 * (see RADIATION.md, "N-16 and O-19 in the steam"). Not saved: it is a minute of history, and a loaded reactor starts
 * as if it had been running at its present power.
 */
public final class NitrogenSixteen {

    /** N-16 half-life, seconds. */
    public static final double N16_HALF_LIFE_S = 7.13;

    /** O-19 half-life, seconds. */
    public static final double O19_HALF_LIFE_S = 26.9;

    /** Dose weight of O-19 against N-16 at zero age: a thousandth the oxygen, softer gammas, a harder-to-count origin. */
    public static final double O19_RELATIVE_WEIGHT = 0.02;

    public static final double N16_DECAY_PER_S = Math.log(2.0) / N16_HALF_LIFE_S;
    public static final double O19_DECAY_PER_S = Math.log(2.0) / O19_HALF_LIFE_S;

    /** Steam speed in the main steam line at rated flow, m/s. Real lines run 30 to 50. */
    public static final double LINE_SPEED_RATED_M_PER_S = 30.0;

    /** Path length from the core to the steam nozzle at rated flow, in metres of line: about 3 s of steam travel
     *  through the chimney, separators and dryers. */
    public static final double VESSEL_PATH_M = 90.0;

    /** Steam flow fraction below which the concentration stops rising: a slow trickle carries what the core makes, not infinitely more. */
    public static final double MIN_FLOW_FRACTION = 0.02;

    /** Concentration ceiling, in rated-power concentrations. */
    public static final double MAX_CONCENTRATION = 2.0;

    /** Seconds of history kept. Seven N-16 half-lives is under a percent. */
    public static final int HISTORY_SECONDS = 400;

    /** Rated steam flow, kg/s. */
    public static final double RATED_STEAM_FLOW_KG_PER_S =
            PhysicalConstants.RATED_STEAM_FLOW_LB_PER_HR * 0.45359237 / 3600.0;

    private static final double RATED_PRESSURE_PSIA = PhysicalConstants.RATED_DOME_PRESSURE_PSIG + 14.7;

    private final double[] time = new double[HISTORY_SECONDS + 2];
    private final double[] advected = new double[HISTORY_SECONDS + 2];
    private final double[] concentration = new double[HISTORY_SECONDS + 2];
    private int head = -1;
    private int count;

    private double now;
    private double advectedNow;
    private double secondAccumulator;
    private double powerSeconds;
    private double flowSeconds;
    private double pressureSeconds;

    /**
     * Advances the record.
     *
     * @param fissionPowerFraction neutron (fission) power, fraction of rated; decay heat makes no N-16
     * @param steamFlowFraction    steam leaving the vessel, fraction of rated flow
     * @param pressurePsia         dome pressure, psia
     * @param dtSeconds            elapsed time
     */
    public void record(double fissionPowerFraction, double steamFlowFraction, double pressurePsia, double dtSeconds) {
        if (!(dtSeconds > 0.0)) {
            return;
        }
        double power = Math.max(0.0, fissionPowerFraction);
        double flow = Math.max(0.0, steamFlowFraction);
        double pressure = Math.max(0.0, pressurePsia / RATED_PRESSURE_PSIA);
        if (count == 0) {
            seedSteady(power, flow, pressure);
        }
        now += dtSeconds;
        advectedNow += LINE_SPEED_RATED_M_PER_S * flow * dtSeconds;
        secondAccumulator += dtSeconds;
        powerSeconds += power * dtSeconds;
        flowSeconds += flow * dtSeconds;
        pressureSeconds += pressure * dtSeconds;
        if (secondAccumulator >= 1.0) {
            double p = powerSeconds / secondAccumulator;
            double f = flowSeconds / secondAccumulator;
            double pr = pressureSeconds / secondAccumulator;
            push(now, advectedNow, concentrationOf(p, f, pr));
            secondAccumulator = 0.0;
            powerSeconds = 0.0;
            flowSeconds = 0.0;
            pressureSeconds = 0.0;
        }
    }

    private static double concentrationOf(double power, double flow, double pressure) {
        return Math.min(MAX_CONCENTRATION, power / Math.max(flow, MIN_FLOW_FRACTION)) * Math.min(1.5, pressure);
    }

    private void seedSteady(double power, double flow, double pressure) {
        double c = concentrationOf(power, flow, pressure);
        double speed = LINE_SPEED_RATED_M_PER_S * Math.max(flow, MIN_FLOW_FRACTION);
        for (int i = HISTORY_SECONDS; i >= 0; i--) {
            push(-i, -i * speed, c);
        }
        now = 0.0;
        advectedNow = 0.0;
    }

    private void push(double t, double a, double c) {
        head = (head + 1) % time.length;
        time[head] = t;
        advected[head] = a;
        concentration[head] = c;
        count = Math.min(count + 1, time.length);
    }

    /**
     * Strength of the steam {@code metresFromCore} along the steam path (vessel path included), as a fraction of
     * the rated-power zero-age strength. Zero before anything has been recorded.
     */
    public double strengthAtPathMetres(double metresFromCore) {
        if (count == 0) {
            return 0.0;
        }
        double x = Math.max(0.0, metresFromCore);
        for (int k = 0; k < count; k++) {
            int i = Math.floorMod(head - k, time.length);
            if (advectedNow - advected[i] >= x) {
                double age = now - time[i];
                return concentration[i] * (Math.exp(-N16_DECAY_PER_S * age)
                        + O19_RELATIVE_WEIGHT * Math.exp(-O19_DECAY_PER_S * age));
            }
        }
        return 0.0;
    }

    /** Strength at a point {@code lineMetres} down the line from the steam nozzle. */
    public double strengthAtLineMetres(double lineMetres) {
        return strengthAtPathMetres(VESSEL_PATH_M + Math.max(0.0, lineMetres));
    }

    /** Seconds since the steam at that point left the core, or NaN if older than the history. */
    public double ageAtPathMetres(double metresFromCore) {
        double x = Math.max(0.0, metresFromCore);
        for (int k = 0; k < count; k++) {
            int i = Math.floorMod(head - k, time.length);
            if (advectedNow - advected[i] >= x) {
                return now - time[i];
            }
        }
        return Double.NaN;
    }

    /** Back to nothing recorded; the next record seeds from its own power. */
    public void clear() {
        head = -1;
        count = 0;
        now = 0.0;
        advectedNow = 0.0;
        secondAccumulator = 0.0;
        powerSeconds = 0.0;
        flowSeconds = 0.0;
        pressureSeconds = 0.0;
    }
}
