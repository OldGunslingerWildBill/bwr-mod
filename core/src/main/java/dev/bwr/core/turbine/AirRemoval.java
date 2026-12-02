package dev.bwr.core.turbine;

/**
 * The condenser air-removal equipment as pumping speeds. A removal step takes the fraction {@code 1 - exp(-S dt / V)} of
 * every non-condensable gas in the exhaust volume. The steam jet air ejector needs motive steam; the CAR pump needs power.
 */
public final class AirRemoval {
    private AirRemoval() {}

    /** SJAE suction speed at full motive steam, m3/s (game-scaled). */
    public static final double SJAE_SPEED_M3_PER_S = 3.0;
    /** Motive steam at full pressure, kg/s (a two-stage ejector set on a large unit uses about 0.5). */
    public static final double SJAE_MOTIVE_KG_PER_S = 0.5;
    public static final double SJAE_FULL_PSIG = 150, SJAE_MIN_PSIG = 50;
    /** The ejector cannot pull a condenser near atmospheric pressure: full speed below the first, none at the second (psia). */
    public static final double SJAE_FULL_BELOW_PSIA = 4, SJAE_NONE_ABOVE_PSIA = 9;
    /** CAR pump speed, m3/s (a game-scaled hogging set), and its power in watts at full speed. */
    public static final double CAR_SPEED_M3_PER_S = 12.0, CAR_WATTS = 150_000;

    /** Motive steam pressure factor, 0..1. */
    public static double motiveFactor(double motivePsig) {
        if (!(motivePsig > SJAE_MIN_PSIG)) return 0;
        return Math.min(1, (motivePsig - SJAE_MIN_PSIG) / (SJAE_FULL_PSIG - SJAE_MIN_PSIG));
    }

    public static double sjaeMotiveKgPerS(double motivePsig) { return SJAE_MOTIVE_KG_PER_S * motiveFactor(motivePsig); }

    /** Effective SJAE speed for the given motive pressure and condenser total pressure. */
    public static double sjaeSpeed(double motivePsig, double condenserPsia) {
        double load = condenserPsia <= SJAE_FULL_BELOW_PSIA ? 1
                : condenserPsia >= SJAE_NONE_ABOVE_PSIA ? 0
                : (SJAE_NONE_ABOVE_PSIA - condenserPsia) / (SJAE_NONE_ABOVE_PSIA - SJAE_FULL_BELOW_PSIA);
        return SJAE_SPEED_M3_PER_S * motiveFactor(motivePsig) * load;
    }

    public static double carSpeed(double speedFraction) {
        return CAR_SPEED_M3_PER_S * (Double.isFinite(speedFraction) ? Math.max(0, Math.min(1, speedFraction)) : 0);
    }
}
