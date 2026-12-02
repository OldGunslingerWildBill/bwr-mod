package dev.bwr.core.offgas;

/**
 * A bag of the gases that do not condense: air, hydrogen, oxygen (kg) and the fission gases (Bq of each isotope).
 * Mutable, finite, conserved: whatever {@link #takeFraction} removes is returned as another mix.
 */
public final class GasMix {
    public static final double R = 8.314462618, M_AIR = 28.97e-3, M_H2 = 2.016e-3, M_O2 = 32.0e-3;
    public double airKg, h2Kg, o2Kg;
    public final double[] bq = new double[NobleGas.COUNT];

    public double mass() { return airKg + h2Kg + o2Kg; }
    public double totalBq() { double t = 0; for (double b : bq) t += b; return t; }

    /** Moles of permanent gas (fission gases are a trillionth of it and are ignored). */
    public double moles() { return airKg / M_AIR + h2Kg / M_H2 + o2Kg / M_O2; }

    /** Pressure of this gas alone in {@code volumeM3} at {@code kelvin}, Pa. */
    public double pressurePa(double volumeM3, double kelvin) { return moles() * R * kelvin / volumeM3; }

    public void add(GasMix o) {
        airKg += o.airKg; h2Kg += o.h2Kg; o2Kg += o.o2Kg;
        for (int i = 0; i < bq.length; i++) bq[i] += o.bq[i];
    }

    public void clear() { airKg = h2Kg = o2Kg = 0; java.util.Arrays.fill(bq, 0); }

    /** Removes a fraction of everything and returns it. */
    public GasMix takeFraction(double f) {
        f = Double.isFinite(f) ? Math.max(0, Math.min(1, f)) : 0;
        GasMix out = new GasMix();
        out.airKg = airKg * f; out.h2Kg = h2Kg * f; out.o2Kg = o2Kg * f;
        airKg -= out.airKg; h2Kg -= out.h2Kg; o2Kg -= out.o2Kg;
        for (int i = 0; i < bq.length; i++) { out.bq[i] = bq[i] * f; bq[i] -= out.bq[i]; }
        return out;
    }

    /** Radioactive decay over dt; returns nothing, the decayed activity is simply gone (the daughters are solids). */
    public void decay(double dt) {
        if (!(dt > 0)) return;
        for (NobleGas g : NobleGas.ALL) bq[g.ordinal()] *= Math.exp(-g.lambda() * dt);
    }
}
