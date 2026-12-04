package dev.bwr.core.radwaste;

/** What a sample tank has sent off site, the way the off-gas bed counts Bq up the stack. Counting only: nothing is stopped. */
public final class ReleaseLedger {
    public static final double LIMIT_FRACTION = 1.0;

    private double totalBq, totalKg, overBq, worstFraction;
    private int batches, overBatches;

    /** One discharge step: {@code kg} of water at the given activity. A step above the limit counts as over-limit. */
    public boolean record(double kg, ActivityBank bank) {
        if (!(kg > 0)) return false;
        double bq = bank.totalBq();
        double fraction = bank.limitFraction(kg);
        totalBq += bq; totalKg += kg; batches++;
        worstFraction = Math.max(worstFraction, fraction);
        boolean over = fraction > LIMIT_FRACTION;
        if (over) { overBq += bq; overBatches++; }
        return over;
    }

    public double totalBq() { return totalBq; }
    public double totalKg() { return totalKg; }
    public double overLimitBq() { return overBq; }
    public int batches() { return batches; }
    public int overLimitBatches() { return overBatches; }
    public double worstFraction() { return worstFraction; }
    public boolean any() { return batches > 0; }

    public double[] toArray() { return new double[]{totalBq, totalKg, overBq, worstFraction, batches, overBatches}; }
    public void fromArray(double[] a) {
        if (a == null || a.length < 6) return;
        totalBq = Math.max(0, a[0]); totalKg = Math.max(0, a[1]); overBq = Math.max(0, a[2]); worstFraction = Math.max(0, a[3]);
        batches = (int) Math.max(0, a[4]); overBatches = (int) Math.max(0, a[5]);
    }
}
