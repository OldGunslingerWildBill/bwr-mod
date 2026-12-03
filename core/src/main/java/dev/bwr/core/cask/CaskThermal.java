package dev.bwr.core.cask;

/**
 * Heat balance of one dry storage cask (a welded canister of up to {@link #CAPACITY} BWR assemblies inside a ventilated
 * concrete overpack), as a readout. Pure Java, no Minecraft.
 *
 * <h2>Nodes</h2>
 * Three lumped masses and the chimney air:
 * <ul>
 *   <li><b>F</b> fuel and basket, the hot spot. Its temperature is the <em>peak cladding temperature</em> (the licence limit is
 *   {@link #CLADDING_LIMIT_C}, 400 C for normal storage, NRC ISG-11 rev. 3).</li>
 *   <li><b>S</b> the canister shell.</li>
 *   <li><b>O</b> the overpack (concrete and its steel liner); its temperature is the outer surface the player can touch.</li>
 *   <li><b>air</b> in the annulus between canister and overpack. It enters the low vents at ambient, rises by buoyancy and leaves the
 *   high vents: {@code m = M0 * open * sqrt(dT_out / 70 K)}, {@code Q_air = eps m cp (Ts - Ta)} with {@code eps = 1 - exp(-hA / m cp)}.
 *   {@code open} is the open fraction of the smaller of the inlet and outlet rows (flow area), zero when a row is shut.</li>
 * </ul>
 * Heat in is the decay power of the loaded assemblies. Heat leaves by the air, and a little by conduction through the concrete.
 * With every vent blocked there is no air flow, the heat can only go through the concrete, and the cask warms by hours.
 *
 * <p>In water (a cask standing in the spent fuel pool) the shell and the overpack are tied to the pool water by {@link #G_WATER_W_PER_K};
 * a canister that is not yet sealed is flooded and its fuel is tied to the shell by water, not by helium.
 *
 * <h2>Calibration</h2>
 * Tuned to the Holtec HI-STORM 100 FSAR (NRC docket 72-1014) figures for an MPC-68 at its design load of 36.9 kW and 25 C ambient: peak
 * cladding about 350 C, shell about 190 C, outlet air about 95 C, outer surface about 70 C, and for a total blockage the limit reached
 * after a day or two (FSAR ch. 11, blocked vents). The integrator is backward Euler (stable for any step), so a gap of a year is cheap.
 */
public final class CaskThermal {
    private CaskThermal() {
    }

    /** Assemblies in one canister (a BWR MPC-68). */
    public static final int CAPACITY = 68;
    /** Peak cladding limit, normal storage, C. */
    public static final double CLADDING_LIMIT_C = 400.0;
    /** Short-term limit (accident), C. */
    public static final double CLADDING_SHORT_TERM_C = 570.0;
    /** Design heat load of a 68-assembly canister, W. */
    public static final double DESIGN_HEAT_W = 36_900.0;
    public static final double AMBIENT_C = 25.0;

    public static final double C_FUEL_J_PER_K = 2.0e7;
    public static final double C_SHELL_J_PER_K = 1.2e7;
    public static final double C_OVERPACK_J_PER_K = 1.0e8;
    /** Fuel to shell through helium and the basket (sealed canister), W/K. */
    public static final double G_FUEL_SHELL_DRY_W_PER_K = 230.0;
    /** Fuel to shell through water (an unsealed canister in the pool), W/K. */
    public static final double G_FUEL_SHELL_WET_W_PER_K = 3000.0;
    /** Shell to the annulus air, hA, W/K. */
    public static final double HA_SHELL_AIR_W_PER_K = 270.0;
    /** Shell to overpack through the annulus (radiation), W/K. */
    public static final double G_SHELL_OVERPACK_W_PER_K = 22.0;
    /** Overpack outer surface to ambient air (convection and radiation), W/K. */
    public static final double G_OVERPACK_AMBIENT_W_PER_K = 58.0;
    /** Shell and overpack to the pool water, each, W/K. */
    public static final double G_WATER_W_PER_K = 2000.0;
    /** Air mass flow at full vents and a 70 K outlet rise, kg/s. */
    public static final double AIR_FLOW_FULL_KG_PER_S = 0.5;
    public static final double AIR_RISE_REF_K = 70.0;
    public static final double AIR_CP_J_PER_KG_K = 1005.0;
    /** Longest backward-Euler step, s. */
    public static final double MAX_STEP_S = 600.0;
    private static final int MAX_STEPS = 5000;

    /** What the cask's surroundings are doing. */
    public record Boundary(double ambientC, boolean inWater, double waterC, boolean sealed, double inletOpen, double outletOpen) {
        /** Open air, vents clear. */
        public static Boundary openAir(double ambientC) {
            return new Boundary(ambientC, false, ambientC, true, 1.0, 1.0);
        }

        public double openFraction() {
            return Math.max(0.0, Math.min(1.0, Math.min(inletOpen, outletOpen)));
        }
    }

    /** The temperatures, C. */
    public static final class State {
        /** Peak cladding (fuel and basket node). */
        public double fuelC;
        public double shellC;
        /** Overpack outer surface. */
        public double surfaceC;
        /** Air leaving the high vents (equals the ambient with no flow). */
        public double outletC;
        /** Air flow through the annulus, kg/s. */
        public double airKgPerS;
        /** Heat the air carries away, W. */
        public double airW;

        public State(double c) {
            fuelC = shellC = surfaceC = outletC = c;
        }

        public State copy() {
            State s = new State(fuelC);
            s.shellC = shellC;
            s.surfaceC = surfaceC;
            s.outletC = outletC;
            s.airKgPerS = airKgPerS;
            s.airW = airW;
            return s;
        }
    }

    /** Advances the temperatures by {@code seconds} at the decay power {@code heatW} with the boundary held. */
    public static void advance(State s, double heatW, Boundary b, double seconds) {
        if (!(seconds > 0.0)) {
            return;
        }
        int n = (int) Math.min(MAX_STEPS, Math.ceil(seconds / MAX_STEP_S));
        double dt = seconds / n;
        for (int i = 0; i < n; i++) {
            step(s, heatW, b, dt);
        }
    }

    /** The temperatures after a long time at this heat and boundary (iterated to rest). */
    public static State steady(double heatW, Boundary b) {
        State s = new State(b.inWater() ? b.waterC() : b.ambientC());
        for (int i = 0; i < 400; i++) {
            step(s, heatW, b, 1.0e6);
        }
        return s;
    }

    /**
     * Seconds until the peak cladding reaches the limit at this heat with this boundary, from the state given: 0 if it is over,
     * {@code +infinity} if it never gets there within ten years.
     */
    public static double secondsToLimit(State from, double heatW, Boundary b) {
        if (from.fuelC >= CLADDING_LIMIT_C) {
            return 0.0;
        }
        State s = from.copy();
        double t = 0.0;
        double dt = 600.0;
        double end = 10.0 * 365.25 * 86_400.0;
        double last = s.fuelC;
        while (t < end) {
            step(s, heatW, b, dt);
            t += dt;
            if (s.fuelC >= CLADDING_LIMIT_C) {
                double frac = (CLADDING_LIMIT_C - last) / Math.max(1e-9, s.fuelC - last);
                return t - dt + dt * frac;
            }
            if (Math.abs(s.fuelC - last) < 1e-6 && t > 7200.0) {
                return Double.POSITIVE_INFINITY;
            }
            last = s.fuelC;
            if (t > 86_400.0 * 30) {
                dt = 86_400.0;
            }
        }
        return Double.POSITIVE_INFINITY;
    }

    private static void step(State s, double q, Boundary b, double dt) {
        double ta = b.ambientC();
        double sink = b.inWater() ? b.waterC() : ta;
        double gfs = b.inWater() && !b.sealed() ? G_FUEL_SHELL_WET_W_PER_K : G_FUEL_SHELL_DRY_W_PER_K;
        double gsa;
        double goa;
        double m = 0.0;
        if (b.inWater()) {
            gsa = G_WATER_W_PER_K;
            goa = G_WATER_W_PER_K;
        } else {
            double open = b.openFraction();
            double rise = Math.max(3.0, s.outletC - ta);
            m = AIR_FLOW_FULL_KG_PER_S * open * Math.sqrt(rise / AIR_RISE_REF_K);
            double mcp = m * AIR_CP_J_PER_KG_K;
            gsa = mcp <= 1e-9 ? 0.0 : mcp * (1.0 - Math.exp(-HA_SHELL_AIR_W_PER_K / mcp));
            goa = G_OVERPACK_AMBIENT_W_PER_K;
        }
        double gso = G_SHELL_OVERPACK_W_PER_K;
        double kf = C_FUEL_J_PER_K / dt;
        double ks = C_SHELL_J_PER_K / dt;
        double ko = C_OVERPACK_J_PER_K / dt;
        // (kf + gfs) Tf - gfs Ts                          = kf Tf0 + q
        // -gfs Tf + (ks + gfs + gsa + gso) Ts - gso To    = ks Ts0 + gsa sink
        // -gso Ts + (ko + gso + goa) To                   = ko To0 + goa sink
        double a11 = kf + gfs, a12 = -gfs;
        double a21 = -gfs, a22 = ks + gfs + gsa + gso, a23 = -gso;
        double a32 = -gso, a33 = ko + gso + goa;
        double r1 = kf * s.fuelC + q;
        double r2 = ks * s.shellC + gsa * sink;
        double r3 = ko * s.surfaceC + goa * sink;
        // Thomas algorithm for the tridiagonal system.
        double c1 = a12 / a11;
        double d1 = r1 / a11;
        double b2 = a22 - a21 * c1;
        double c2 = a23 / b2;
        double d2 = (r2 - a21 * d1) / b2;
        double b3 = a33 - a32 * c2;
        double to = (r3 - a32 * d2) / b3;
        double ts = d2 - c2 * to;
        double tf = d1 - c1 * ts;
        s.fuelC = tf;
        s.shellC = ts;
        s.surfaceC = to;
        double airW = gsa * (ts - (b.inWater() ? sink : ta));
        s.airW = b.inWater() ? 0.0 : airW;
        s.airKgPerS = m;
        s.outletC = b.inWater() || m * AIR_CP_J_PER_KG_K <= 1e-9 ? ta : ta + airW / (m * AIR_CP_J_PER_KG_K);
    }
}
