package dev.bwr.core.turbine;

/**
 * The arithmetic of an islanded generator: an add-on consumer takes watts straight from the generator (the {@code bwr:grid_source}
 * capability), and the shaft carries exactly that. Nothing here holds the shaft at synchronous speed, limits its speed or acts on
 * the plant: steam work minus the generator's work moves the shaft ({@link ShaftDynamics#step}), so a load above the steam power
 * slows it and the frequency falls with it.
 */
public final class ExternalLoad {
    /** Server ticks without a report after which the unit is no longer islanded. */
    public static final int HOLD_TICKS = 4;
    private ExternalLoad() {}

    /** The generator's passive conversion limit at this shaft speed, W: the rating at rated speed, falling with its square (as the grid-connected generator does). */
    public static double ratingW(double rpm) {
        double s = Math.min(1, Math.pow(Math.max(0, rpm) / ShaftDynamics.RATED_RPM, 2));
        return PowerTurbine.GENERATOR_RATING_W * s;
    }

    /** The shaft work, kJ, that supplies a reported electrical load for one step, limited to what the generator can convert at this speed. */
    public static double workRequestKJ(double reportedW, double rpm, double dt) {
        double w = Math.min(Math.max(0, finite(reportedW)), ratingW(rpm));
        return w * dt / 1000 / PowerTurbine.GENERATOR_EFFICIENCY;
    }

    /**
     * What the unit can deliver this step, W: the steam's power and the shaft's stored energy over the step (after the generator's
     * efficiency), limited by {@link #ratingW}. Zero when the unit is not online.
     */
    public static double availableW(boolean online, double rpm, double steamW, double kineticKJ, double dt) {
        if (!online || !(dt > 0)) return 0;
        double fromShaft = PowerTurbine.GENERATOR_EFFICIENCY * (Math.max(0, finite(steamW)) + Math.max(0, finite(kineticKJ)) * 1000 / dt);
        return Math.min(ratingW(rpm), fromShaft);
    }

    private static double finite(double v) { return Double.isFinite(v) ? v : 0; }
}
