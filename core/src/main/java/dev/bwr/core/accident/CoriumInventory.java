package dev.bwr.core.accident;

/**
 * How much corium a melted core makes when the vessel is broken open: fuel mass to blocks.
 *
 * <p>Melted fraction times the loaded fuel mass gives the melted mass. The fuel mass is uranium dioxide: the bundle's
 * heavy metal plus the oxygen bound to it. Corium is about 8 tonnes per cubic metre (UO2 melts and mixes with zirconium
 * and steel to a density a little under pure UO2's 10.4), and one world block is one cubic metre, so
 * {@code blocks = ceil(mass / 8000)}, never fewer than one when anything melted, never more than the interior holds.
 */
public final class CoriumInventory {

    private CoriumInventory() {
    }

    /** Corium density, kg per cubic metre. */
    public static final double DENSITY_KG_PER_M3 = 8000.0;

    /** Cubic metres in one block. */
    public static final double M3_PER_BLOCK = 1.0;

    /** Mass of UO2 per mass of uranium (270.03 / 238.03). */
    public static final double UO2_PER_HEAVY_METAL = 270.03 / 238.03;

    /** Fuel mass, kg, of a load with this much heavy metal. */
    public static double fuelMassKg(double heavyMetalKg) {
        return heavyMetalKg > 0.0 && Double.isFinite(heavyMetalKg) ? heavyMetalKg * UO2_PER_HEAVY_METAL : 0.0;
    }

    /** Melted mass, kg: the melted fraction of the loaded fuel mass. */
    public static double meltedMassKg(double fuelMassKg, double meltedFraction) {
        if (!(fuelMassKg > 0.0) || !(meltedFraction > 0.0)) return 0.0;
        return fuelMassKg * Math.min(1.0, meltedFraction);
    }

    /**
     * Blocks of corium for a melted mass: rounded up, at least one when any mass melted, at most {@code capacity}.
     * No mass, or no room, is zero.
     */
    public static int blocks(double meltedMassKg, int capacity) {
        if (!(meltedMassKg > 0.0) || capacity <= 0) return 0;
        double volume = meltedMassKg / DENSITY_KG_PER_M3;
        int n = (int) Math.ceil(volume / M3_PER_BLOCK - 1.0e-9);
        return Math.max(1, Math.min(capacity, n));
    }

    // ---------------------------------------------------------------
    // Cooling of molten corium left by a break while the core was still making power
    // ---------------------------------------------------------------

    /**
     * Decay heat follows the Way-Wigner form, {@code P/P0 = 0.066 t^-0.2}. Corium is cool enough to freeze when its decay
     * heat per cubic metre falls to what its surface can reject, and a pile's surface per volume falls as {@code n^(-1/3)}.
     * Solving {@code 0.066 t^-0.2 = f_ref n^(-1/3)} gives {@code t = t_ref n^(5/3)}. One block takes
     * {@link #REFERENCE_COOLING_S} (one day) of real time, scaled down by {@link #DECAY_TIME_SCALE} for the game, and the
     * wait is capped at {@link #MAX_COOLING_S}.
     */
    public static final double REFERENCE_COOLING_S = 86400.0;

    /** Real decay time per game time: one real day passes in 72 game seconds. */
    public static final double DECAY_TIME_SCALE = 1200.0;

    /** Longest wait, game seconds (30 minutes). */
    public static final double MAX_COOLING_S = 1800.0;

    /** Game seconds before a molten pile of this many blocks has cooled and freezes. 72 s for one block; 30 min from 7 blocks up. */
    public static double coolingSeconds(int blocks) {
        if (blocks <= 0) return 0.0;
        return Math.min(MAX_COOLING_S, REFERENCE_COOLING_S / DECAY_TIME_SCALE * Math.pow(blocks, 5.0 / 3.0));
    }

    /** {@link #coolingSeconds} in ticks. */
    public static long coolingTicks(int blocks) {
        return Math.round(coolingSeconds(blocks) * 20.0);
    }
}
