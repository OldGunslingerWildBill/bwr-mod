package dev.bwr.core.radwaste;

/** Contaminated water in a tank: mass, dissolved solids and the activity it carries. Draws take every part in proportion. */
public final class LiquidWaste {
    /** What a draw took. */
    public record Portion(double kg, double ionG, ActivityBank bank) {}

    public static final double DRAIN_BQ_PER_KG = 3.7e3;
    public static final double DRAIN_ION_G_PER_KG = 0.02;

    private final double capacityKg;
    private double kg, ionG;
    private final ActivityBank bank = new ActivityBank();

    public LiquidWaste(double capacityKg) { this.capacityKg = capacityKg; }

    public double kg() { return kg; }
    public double capacityKg() { return capacityKg; }
    public double room() { return Math.max(0, capacityKg - kg); }
    public double ionG() { return ionG; }
    public ActivityBank bank() { return bank; }
    public double bqPerKg() { return kg > 0 ? bank.totalBq() / kg : 0; }
    public double ionGPerKg() { return kg > 0 ? ionG / kg : 0; }
    /** Sum of fractions of the effluent limits, 1 = at the limit. */
    public double limitFraction() { return bank.limitFraction(kg); }
    public double conductivityUsPerCm() { return ionGPerKg() * 1000.0 * dev.bwr.core.chemistry.CoolantChemistry.US_PER_CM_PER_PPM + dev.bwr.core.chemistry.CoolantChemistry.PURE_WATER_US_PER_CM; }

    /** Adds water; returns what was accepted (kg). Activity and ions arrive in proportion to what fits. */
    public double fill(double inKg, double inIonG, ActivityBank inBank) {
        double take = Math.max(0, Math.min(inKg, room()));
        if (!(take > 0)) return 0;
        double f = take / inKg;
        kg += take;
        ionG += inIonG * f;
        if (inBank != null) { var b = inBank.copy(); bank.add(b.take(f)); }
        return take;
    }

    /** Water of the standing drain-water contamination. */
    public double fillDrain(double inKg) {
        return fill(inKg, inKg * DRAIN_ION_G_PER_KG, ActivityBank.crud(inKg * DRAIN_BQ_PER_KG));
    }

    public Portion draw(double wantKg) {
        double take = Math.max(0, Math.min(wantKg, kg));
        if (!(take > 0)) return new Portion(0, 0, new ActivityBank());
        double f = take / kg;
        double ion = ionG * f;
        kg -= take;
        ionG -= ion;
        if (kg < 1e-9) { kg = 0; ionG = 0; }
        return new Portion(take, ion, bank.take(f));
    }

    public void decay(double seconds) { bank.decay(seconds); }

    public void set(double kg, double ionG, double[] bankArray) {
        this.kg = Math.max(0, Math.min(capacityKg, kg));
        this.ionG = Math.max(0, ionG);
        bank.fromArray(bankArray);
    }
}
