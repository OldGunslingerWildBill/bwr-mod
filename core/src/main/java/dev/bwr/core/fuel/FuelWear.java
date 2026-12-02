package dev.bwr.core.fuel;

import dev.bwr.core.offgas.NobleGas;

/**
 * Fuel rod wear: fission gas released into the rod plenum, the internal pressure that gives, the chance that a rod
 * develops a leak, and the fission gas a leaking bundle puts into the coolant. Pure functions; the numbers and their
 * sources are in docs/A63-FUEL-OFFGAS-DESIGN.md. Gameplay calibration with real orders of magnitude.
 */
public final class FuelWear {
    private FuelWear() {}

    /** Licensed peak bundle burnup, MWd per tonne of heavy metal (60 GWd/tU). */
    public static final double LICENSED_BURNUP = 60_000.0;
    /** Noble-gas atoms made per fission. */
    public static final double GAS_ATOMS_PER_FISSION = 0.30;
    public static final double FISSIONS_PER_MWD = 86.4e9 / 3.2e-11;
    public static final double RODS_PER_BUNDLE = 80;
    public static final double FILL_PRESSURE_PA = 0.4e6, PLENUM_VOLUME_M3 = 30e-6, PLENUM_KELVIN = 600;
    /** Bundle hazard per second with nothing wrong with it (1 bundle in 10,000 a year). */
    public static final double BASE_HAZARD_PER_S = 3.0e-12;
    public static final double BURNUP_HAZARD_GAIN = 1.0e4, CLADDING_HAZARD_GAIN = 1.0e4;
    /** Escape fraction and rate for the gap gas of a leaking bundle (see the design note). */
    public static final double ESCAPE_FRACTION = 2.0e-6, ESCAPE_RATE_PER_S = 1.0e-6;
    /** Fraction of the gas through steam that is iodine-like: volatile iodine carry is in {@link NobleGas#steamCarry}. */
    public static final double SECONDS_PER_DAY = 86_400.0;

    /** Fraction of the fission gas released from the pellet to the plenum, 0..0.4. */
    public static double fissionGasReleaseFraction(double burnupMwdPerTonne, double fuelTempC) {
        double b = Math.max(0, burnupMwdPerTonne) / LICENSED_BURNUP;
        double t = Double.isFinite(fuelTempC) ? fuelTempC : 0;
        double f = 0.003 + 0.04 * b * b * Math.exp((t - 1000.0) / 400.0);
        return Math.max(0, Math.min(0.4, f));
    }

    /** Fission gas made in a bundle so far, mol. */
    public static double gasProducedMol(double burnupMwdPerTonne, double heavyMetalKg) {
        double mwd = Math.max(0, burnupMwdPerTonne) * heavyMetalKg / 1000.0;
        return mwd * FISSIONS_PER_MWD * GAS_ATOMS_PER_FISSION / NobleGas.AVOGADRO;
    }

    /** Rod internal pressure, Pa (the fill gas plus the released fission gas, per rod). */
    public static double rodPressurePa(double burnupMwdPerTonne, double heavyMetalKg, double fuelTempC) {
        double perRod = gasProducedMol(burnupMwdPerTonne, heavyMetalKg) / RODS_PER_BUNDLE
                * fissionGasReleaseFraction(burnupMwdPerTonne, fuelTempC);
        return FILL_PRESSURE_PA + perRod * 8.314462618 * PLENUM_KELVIN / PLENUM_VOLUME_M3;
    }

    /** Leak hazard of one bundle, per second. {@code claddingWear} is the coolant chemistry counter. */
    public static double hazardPerS(double burnupMwdPerTonne, double claddingWear) {
        double b = Math.max(0, burnupMwdPerTonne) / LICENSED_BURNUP;
        double w = Double.isFinite(claddingWear) ? Math.max(0, claddingWear) : 0;
        return BASE_HAZARD_PER_S * (1.0 + BURNUP_HAZARD_GAIN * Math.pow(b, 6) + CLADDING_HAZARD_GAIN * w);
    }

    /** Probability that a bundle starts leaking during dt. */
    public static double leakProbability(double burnupMwdPerTonne, double claddingWear, double dt) {
        if (!(dt > 0)) return 0;
        return 1.0 - Math.exp(-hazardPerS(burnupMwdPerTonne, claddingWear) * dt);
    }

    /** Share of the plenum gas a leaking bundle still holds (the rest went into the coolant). */
    public static final double LEAKER_RETENTION = 0.05;
    /** Share of recovered gas that is xenon (the rest krypton): fission yields of about 0.25 to 0.03. */
    public static final double XENON_SHARE = 0.88;

    /** Plenum gas a recovery station can draw off, mol. */
    public static double recoverableGasMol(double burnupMwdPerTonne, double heavyMetalKg, double gasReleasedFraction, boolean leaking) {
        double f = Double.isFinite(gasReleasedFraction) ? Math.max(0, gasReleasedFraction) : 0;
        return gasProducedMol(burnupMwdPerTonne, heavyMetalKg) * f * (leaking ? LEAKER_RETENTION : 1.0);
    }

    /** Does a hot rod burst when the coolant is below its internal pressure (a depressurised, hot-clad core)? */
    public static boolean ballooningBurst(double rodPressurePa, double coolantPressurePa, double cladC) {
        return cladC > 800.0 && rodPressurePa > coolantPressurePa;
    }

    /**
     * Activity a leaking bundle puts into the coolant, Bq/s per isotope, at {@code bundleFissionsPerS}.
     * Written into {@code out} (length {@link NobleGas#COUNT}); returns the sum.
     */
    public static double releaseBqPerS(double bundleFissionsPerS, double burnupMwdPerTonne, double fuelTempC, double[] out) {
        double fgr = fissionGasReleaseFraction(burnupMwdPerTonne, fuelTempC);
        double sum = 0;
        for (NobleGas g : NobleGas.ALL) {
            double s = bundleFissionsPerS * g.yield * ESCAPE_FRACTION * (1.0 + fgr / 0.01)
                    * ESCAPE_RATE_PER_S / (ESCAPE_RATE_PER_S + g.lambda()) * g.steamCarry;
            out[g.ordinal()] = s;
            sum += s;
        }
        return sum;
    }
}
