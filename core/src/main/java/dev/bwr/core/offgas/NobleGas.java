package dev.bwr.core.offgas;

/**
 * The fission-product gases the plant tracks, with the numbers that matter: half life, cumulative fission yield
 * (thermal U-235, percent of fissions), atomic mass, and the share that goes with steam instead of staying in the
 * water. Iodine is not a noble gas but travels the same way in small amounts, so it rides in the same table.
 */
public enum NobleGas {
    KR85M("Kr-85m", 4.48 * 3600, 0.013, 85, 1.0, Family.KRYPTON),
    KR87("Kr-87", 76.3 * 60, 0.025, 87, 1.0, Family.KRYPTON),
    KR88("Kr-88", 2.84 * 3600, 0.035, 88, 1.0, Family.KRYPTON),
    XE133("Xe-133", 5.243 * 86400, 0.067, 133, 1.0, Family.XENON),
    XE135("Xe-135", 9.14 * 3600, 0.066, 135, 1.0, Family.XENON),
    XE138("Xe-138", 14.1 * 60, 0.063, 138, 1.0, Family.XENON),
    I131("I-131", 8.02 * 86400, 0.029, 131, 0.02, Family.IODINE);

    public enum Family { KRYPTON, XENON, IODINE }

    public static final int COUNT = values().length;
    public static final NobleGas[] ALL = values();

    public final String label;
    public final double halfLifeS, yield, massU, steamCarry;
    public final Family family;

    NobleGas(String label, double halfLifeS, double yield, double massU, double steamCarry, Family family) {
        this.label = label; this.halfLifeS = halfLifeS; this.yield = yield; this.massU = massU;
        this.steamCarry = steamCarry; this.family = family;
    }

    /** Decay constant, 1/s. */
    public double lambda() { return Math.log(2.0) / halfLifeS; }

    public static final double AVOGADRO = 6.02214076e23;

    /** Moles of this isotope for an activity in Bq. */
    public double molesForBq(double bq) { return bq / lambda() / AVOGADRO; }
}
