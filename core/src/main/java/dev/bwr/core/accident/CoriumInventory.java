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
}
