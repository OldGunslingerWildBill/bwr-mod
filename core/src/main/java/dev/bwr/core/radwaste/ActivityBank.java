package dev.bwr.core.radwaste;

import dev.bwr.core.chemistry.CoolantChemistry;

import java.util.Arrays;

/** Becquerels in each of the {@link WasteNuclides} groups: the activity inventory of a tank, a resin bed, a drum. */
public final class ActivityBank {
    private final double[] bq = new double[WasteNuclides.COUNT];

    public static ActivityBank crud(double totalBq) {
        ActivityBank b = new ActivityBank();
        b.addCrud(totalBq);
        return b;
    }

    public ActivityBank copy() {
        ActivityBank b = new ActivityBank();
        System.arraycopy(bq, 0, b.bq, 0, bq.length);
        return b;
    }

    public double get(int i) { return bq[i]; }
    public void set(int i, double v) { bq[i] = Double.isFinite(v) ? Math.max(0, v) : 0; }

    public void addCrud(double totalBq) {
        if (!(totalBq > 0) || !Double.isFinite(totalBq)) return;
        for (int i = 0; i < bq.length; i++) bq[i] += totalBq * WasteNuclides.CRUD_MIX[i];
    }

    public void add(ActivityBank o) { for (int i = 0; i < bq.length; i++) bq[i] += o.bq[i]; }

    /** Removes and returns {@code fraction} (0..1) of every group. */
    public ActivityBank take(double fraction) {
        double f = Math.max(0, Math.min(1, fraction));
        ActivityBank out = new ActivityBank();
        for (int i = 0; i < bq.length; i++) { out.bq[i] = bq[i] * f; bq[i] -= out.bq[i]; }
        return out;
    }

    /** Decays every group over {@code seconds} of decay time. */
    public void decay(double seconds) {
        if (!(seconds > 0) || !Double.isFinite(seconds)) return;
        for (int i = 0; i < bq.length; i++) bq[i] *= Math.exp(-WasteNuclides.lambdaPerS(i) * seconds);
    }

    /** Decays by game ticks (one game day is one day of decay). */
    public void decayTicks(long ticks) { decay(ticks * WasteNuclides.DECAY_SECONDS_PER_TICK); }

    public double totalBq() { double t = 0; for (double v : bq) t += v; return t; }
    public double curies() { return totalBq() / WasteNuclides.BQ_PER_CI; }
    public boolean isEmpty() { return totalBq() <= 0; }

    /** Gamma power, W: the mod's W per Bq at the fresh mix, weighted by each group's gamma energy as the mix ages. */
    public double gammaWatts() {
        double e = 0;
        for (int i = 0; i < bq.length; i++) e += bq[i] * WasteNuclides.GAMMA_MEV[i];
        return CoolantChemistry.GAMMA_WATTS_PER_BQ * e / WasteNuclides.CRUD_MEAN_MEV;
    }

    /** Sum of concentration / limit over the groups for this activity spread over {@code kg} of water (1 kg = 1 L). 1 is the limit. */
    public double limitFraction(double kg) {
        if (!(kg > 0)) return 0;
        double s = 0;
        for (int i = 0; i < bq.length; i++) s += bq[i] / kg / WasteNuclides.LIMIT_BQ_PER_L[i];
        return s;
    }

    public double[] toArray() { return bq.clone(); }
    public void fromArray(double[] a) {
        Arrays.fill(bq, 0);
        if (a == null) return;
        for (int i = 0; i < Math.min(a.length, bq.length); i++) set(i, a[i]);
    }

    public void clear() { Arrays.fill(bq, 0); }
}
