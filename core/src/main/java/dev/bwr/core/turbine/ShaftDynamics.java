package dev.bwr.core.turbine;

/** Energy form of the shaft torque balance. Parameters are game calibration;
 * see GRID-TIE-SPEC section 4.3. No governor, speed clamp or protective action. */
public final class ShaftDynamics {
    /** Rated speed: a four-pole 60 Hz machine, 120 x 60 / 4 = 1,800 rpm (the US BWR fleet). Saves written before alpha.64 used {@link #LEGACY_RATED_RPM}. */
    public static final double RATED_RPM = 1800;
    /** Electrical frequency at rated speed, Hz. */
    public static final double RATED_HZ = 60;
    /** The 50 Hz rated speed of saves written before the 60 Hz turbine: a saved rpm without a rated-speed key is relative to it. */
    public static final double LEGACY_RATED_RPM = 1500;
    public static final double H_SECONDS = 5;
    public static final double BASE_WATTS = 1.5e9;
    public static final double RATED_ENERGY_KJ = H_SECONDS * BASE_WATTS / 1000;
    public static final double REFERENCE_INERTIA = 2 * RATED_ENERGY_KJ * 1000 / Math.pow(RATED_RPM * Math.PI / 30, 2);
    /** The overspeed limit, rpm: 110 % of rated (the integer arithmetic keeps it exactly 1,980). */
    public static final double OVERSPEED_RPM = RATED_RPM * 11 / 10;

    public record Step(double rpm, double energyKJ, double generatorWorkKJ, double lossKJ) {}
    public record Coupling(double rpm, double lossKJ) {}
    private ShaftDynamics() {}

    /** Electrical frequency of the shaft, Hz: {@link #RATED_HZ} at {@link #RATED_RPM}. */
    public static double frequencyHz(double rpm) {
        return RATED_HZ * Math.max(0, rpm) / RATED_RPM;
    }
    /** The shaft speed that makes this electrical frequency, rpm. */
    public static double rpmForHz(double hz) {
        return RATED_RPM * Math.max(0, hz) / RATED_HZ;
    }
    private static double nonnegative(double value) {
        if (!Double.isFinite(value) || value < 0) throw new IllegalArgumentException("Nonfinite or negative shaft state");
        return value;
    }
    public static double energyKJ(double inertia, double rpm) {
        return .5 * nonnegative(inertia) * Math.pow(nonnegative(rpm) * Math.PI / 30, 2) / 1000;
    }
    public static double rpm(double inertia, double energyKJ) {
        if (!(inertia > 0) || !Double.isFinite(inertia)) throw new IllegalArgumentException("Invalid inertia");
        return Math.sqrt(2 * nonnegative(energyKJ) * 1000 / inertia) * 30 / Math.PI;
    }
    /** Mechanical coupling conserves angular momentum; speed mismatch becomes heat. */
    public static Coupling couple(double[] inertias, double[] speeds) {
        if (inertias.length != speeds.length || inertias.length == 0) throw new IllegalArgumentException("Empty or mismatched shaft");
        double inertia = 0, momentum = 0, energy = 0;
        for (int i = 0; i < inertias.length; i++) {
            inertia += nonnegative(inertias[i]);
            momentum += inertias[i] * nonnegative(speeds[i]);
            energy += energyKJ(inertias[i], speeds[i]);
        }
        if (!(inertia > 0)) throw new IllegalArgumentException("Zero inertia");
        double speed = momentum / inertia;
        return new Coupling(speed, Math.max(0, energy - energyKJ(inertia, speed)));
    }
    public static Step step(double inertia, double speed, double steamWorkKJ, double requestedGeneratorWorkKJ, double dt) {
        double energy = energyKJ(inertia, speed) + nonnegative(steamWorkKJ);
        nonnegative(dt);
        double loss = Math.min(energy, energyKJ(inertia, speed) / H_SECONDS * .005 * dt);
        double work = Math.min(nonnegative(requestedGeneratorWorkKJ), energy - loss);
        double remaining = Math.max(0, energy - loss - work);
        return new Step(rpm(inertia, remaining), remaining, work, loss);
    }
    public static double damage(double previous, double speed, double dt) {
        return Math.min(1, nonnegative(previous) + .1 * Math.max(0, nonnegative(speed) / OVERSPEED_RPM - 1) * nonnegative(dt));
    }
}
