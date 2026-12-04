package dev.bwr.core.radwaste;

/**
 * The nuclides radioactive waste is made of, one row each (docs/A65-RADWASTE-DESIGN.md section 2). Corrosion-product waste is a mix of
 * them, so it decays with a mixed half-life. Pure Java.
 */
public final class WasteNuclides {
    private WasteNuclides() {}

    public static final int COUNT = 8;
    public static final String[] NAME = {"I-131", "Fe-59", "Co-58", "Zn-65", "Mn-54", "Cs-134", "Co-60", "Cs-137"};
    public static final double[] HALF_LIFE_DAYS = {8.02, 44.5, 70.86, 243.9, 312.2, 754.0, 1925.3, 11018.0};
    /** Gamma energy per decay, MeV. */
    public static final double[] GAMMA_MEV = {0.38, 1.18, 0.98, 0.58, 0.835, 1.55, 2.50, 0.56};
    /** Share of the activity of fresh corrosion-product (crud) waste. */
    public static final double[] CRUD_MIX = {0.02, 0.05, 0.10, 0.10, 0.20, 0.05, 0.38, 0.10};
    /** Rounded effluent concentration limit, Bq per litre (10 CFR 20 App. B table 2 order; a game input, not a licence). */
    public static final double[] LIMIT_BQ_PER_L = {37, 370, 740, 185, 1110, 33, 111, 37};
    /** Share of each group an ion exchange bed in good shape takes out. */
    public static final double[] RESIN_REMOVAL = {0.90, 0.99, 0.99, 0.99, 0.99, 0.90, 0.99, 0.90};
    /** Share of each group that travels as particulate (a prefilter cartridge can catch it). */
    public static final double[] PARTICULATE = {0, 1, 1, 1, 1, 0, 1, 0};

    public static final double BQ_PER_CI = 3.7e10;
    /** One Minecraft day (24000 ticks) is one day of decay: 72 decay seconds per game second. */
    public static final double DECAY_SECONDS_PER_TICK = 86400.0 / 24000.0;

    /** Mean gamma energy of fresh crud, MeV per decay (normalises the gamma power to the mod's existing W/Bq). */
    public static final double CRUD_MEAN_MEV;
    static {
        double e = 0;
        for (int i = 0; i < COUNT; i++) e += CRUD_MIX[i] * GAMMA_MEV[i];
        CRUD_MEAN_MEV = e;
    }

    public static double lambdaPerS(int i) { return Math.log(2.0) / (HALF_LIFE_DAYS[i] * 86400.0); }
}
