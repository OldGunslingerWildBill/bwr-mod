package dev.bwr.core.offgas;

/**
 * The off-gas system behind the condenser air removal: a catalytic recombiner (hydrogen and oxygen back to water) and
 * dry charcoal delay beds that hold the krypton and xenon back while the short-lived isotopes decay. What leaves the beds
 * waits in two outlet buffers (krypton, xenon) for something to draw it (Mekanism tanks); what the buffers cannot hold, and
 * everything that is not drawn, goes to the stack and is counted. Nothing here acts on the plant.
 *
 * <p>Hold-up times are game-scaled (real: krypton about 1.7 days, xenon about 40 days; here 20 min and 2 h). Separated krypton and
 * xenon are counted in game-scaled millibuckets: {@link #MB_PER_MOL_NOBLE} per mole, one figure for the off-gas bed and the
 * fission gas recovery station. It makes a high-burnup spent bundle worth about 8 buckets, while a leaking bundle's off-gas is a
 * trickle of about a millibucket an hour. Hydrogen and oxygen use {@link #MB_PER_MOL_PERMANENT}.
 */
public final class OffGasSystem {
    public static final double KRYPTON_HOLDUP_S = 1200, XENON_HOLDUP_S = 7200;
    public static final double MB_PER_MOL_NOBLE = 2.0e4, MB_PER_MOL_PERMANENT = 1000.0;
    public static final double RECOMBINER_EFFICIENCY = 0.99, O2_PER_H2_KG = 15.999 / 2.016;
    public static final double NOBLE_BUFFER_MB = 10_000, PERMANENT_BUFFER_KG = 50;
    public static final double BCI_PER_BQ = 1.0 / 3.7e10;

    private boolean recombiner = true;
    private final double[] bedBq = new double[NobleGas.COUNT];
    private final double[] outBq = new double[NobleGas.COUNT];
    private double h2Kg, o2Kg;
    private double inBq, stackBq, inBqRate, stackBqRate, inAirKg, stackAirKg, waterKg, ventedH2Kg, ventedO2Kg;
    private double totalIn, totalStack;

    public boolean recombiner() { return recombiner; }
    public void setRecombiner(boolean on) { recombiner = on; }

    /** What the SJAE or pump delivered this step. */
    public void accept(GasMix in) {
        if (in == null) return;
        GasMix m = new GasMix();
        m.add(in);
        inBq += m.totalBq();
        inAirKg += m.airKg;
        if (recombiner) {
            double react = RECOMBINER_EFFICIENCY * Math.min(m.h2Kg, m.o2Kg / O2_PER_H2_KG);
            m.h2Kg -= react; m.o2Kg -= react * O2_PER_H2_KG; waterKg += react * (1 + O2_PER_H2_KG);
        }
        h2Kg = fill(h2Kg, m.h2Kg, true);
        o2Kg = fill(o2Kg, m.o2Kg, false);
        stackAirKg += m.airKg;
        for (NobleGas g : NobleGas.ALL) bedBq[g.ordinal()] += m.bq[g.ordinal()];
    }

    private double fill(double have, double add, boolean h2) {
        double room = Math.max(0, PERMANENT_BUFFER_KG - have), take = Math.min(room, add);
        if (h2) ventedH2Kg += add - take; else ventedO2Kg += add - take;
        return have + take;
    }

    /**
     * Sends everything waiting at the outlet up the stack, to be counted there with the next step. For a plant with no chemical tank hook
     * (no Mekanism): the design says the gas is then released to the stack and only counted. With a hook the gas waits to be drawn into a tank
     * and only the overflow of the outlet buffer goes up the stack.
     */
    public void releaseOutletToStack() {
        for (NobleGas g : NobleGas.ALL) { stackBq += outBq[g.ordinal()]; outBq[g.ordinal()] = 0; }
    }

    /** Advances decay, hold-up and the stack count. */
    public void step(double dt) {
        if (!(dt > 0) || !Double.isFinite(dt)) return;
        for (NobleGas g : NobleGas.ALL) {
            int i = g.ordinal();
            double decay = Math.exp(-g.lambda() * dt);
            bedBq[i] *= decay; outBq[i] *= decay;
            double tau = switch (g.family) { case KRYPTON -> KRYPTON_HOLDUP_S; case XENON -> XENON_HOLDUP_S; default -> Double.POSITIVE_INFINITY; };
            if (Double.isFinite(tau)) {
                double moved = bedBq[i] * (1 - Math.exp(-dt / tau));
                bedBq[i] -= moved; outBq[i] += moved;
            }
        }
        for (NobleGas.Family f : new NobleGas.Family[]{NobleGas.Family.KRYPTON, NobleGas.Family.XENON}) {
            double mb = bufferMb(f);
            if (mb > NOBLE_BUFFER_MB) {
                double keep = NOBLE_BUFFER_MB / mb;
                for (NobleGas g : NobleGas.ALL) if (g.family == f) { stackBq += outBq[g.ordinal()] * (1 - keep); outBq[g.ordinal()] *= keep; }
            }
        }
        inBqRate = inBq / dt; totalIn += inBq; inBq = 0;
        stackBqRate = stackBq / dt; totalStack += stackBq; stackBq = 0;
        inAirKg = 0;
    }

    /** Krypton or xenon waiting at the outlet, mB. */
    public double bufferMb(NobleGas.Family f) {
        double mol = 0;
        for (NobleGas g : NobleGas.ALL) if (g.family == f) mol += g.molesForBq(outBq[g.ordinal()]);
        return mol * MB_PER_MOL_NOBLE;
    }

    /** Draws up to {@code mb} of krypton or xenon (what a tank accepted); returns what left. */
    public double drawNoble(NobleGas.Family f, double mb) {
        double have = bufferMb(f);
        if (!(mb > 0) || have <= 0) return 0;
        double q = Math.min(1, mb / have);
        for (NobleGas g : NobleGas.ALL) if (g.family == f) outBq[g.ordinal()] *= 1 - q;
        return have * q;
    }

    public double hydrogenKg() { return h2Kg; }
    public double oxygenKg() { return o2Kg; }

    /** Draws hydrogen/oxygen in mB (whole-number tanks); returns what left. */
    public double drawHydrogen(double mb) { double kg = Math.min(h2Kg, Math.max(0, mb) / MB_PER_MOL_PERMANENT * GasMix.M_H2 * 1.0); h2Kg -= kg; return kg / GasMix.M_H2 * MB_PER_MOL_PERMANENT; }
    public double drawOxygen(double mb) { double kg = Math.min(o2Kg, Math.max(0, mb) / MB_PER_MOL_PERMANENT * GasMix.M_O2); o2Kg -= kg; return kg / GasMix.M_O2 * MB_PER_MOL_PERMANENT; }

    /** Activity now sitting in the delay beds, Bq. */
    public double heldBq() { double t = 0; for (double b : bedBq) t += b; return t; }
    /** Activity entering over the last step, Bq/s: the early warning of a leaking bundle. */
    public double inletBqPerS() { return inBqRate; }
    /** Activity going up the stack over the last step, Bq/s. */
    public double stackBqPerS() { return stackBqRate; }
    public double inletMicroCiPerS() { return inBqRate * BCI_PER_BQ * 1.0e6; }
    public double totalInletBq() { return totalIn; }
    public double totalStackBq() { return totalStack; }
    public double waterKg() { return waterKg; }
    public double airPassedKg() { return stackAirKg; }

    /** Activity of one isotope in the beds, Bq. */
    public double held(NobleGas g) { return bedBq[g.ordinal()]; }

    public boolean idle() { return heldBq() <= 0 && h2Kg <= 0 && o2Kg <= 0 && bufferMb(NobleGas.Family.KRYPTON) <= 0 && bufferMb(NobleGas.Family.XENON) <= 0; }

    // ---- persistence: only when something is in the system
    public double[] toArray() {
        double[] a = new double[NobleGas.COUNT * 2 + 5];
        System.arraycopy(bedBq, 0, a, 0, NobleGas.COUNT);
        System.arraycopy(outBq, 0, a, NobleGas.COUNT, NobleGas.COUNT);
        int k = NobleGas.COUNT * 2;
        a[k] = h2Kg; a[k + 1] = o2Kg; a[k + 2] = totalIn; a[k + 3] = totalStack; a[k + 4] = recombiner ? 1 : 0;
        return a;
    }

    public void fromArray(double[] a) {
        if (a == null || a.length < NobleGas.COUNT * 2 + 5) return;
        for (double d : a) if (!Double.isFinite(d) || d < 0) return;
        System.arraycopy(a, 0, bedBq, 0, NobleGas.COUNT);
        System.arraycopy(a, NobleGas.COUNT, outBq, 0, NobleGas.COUNT);
        int k = NobleGas.COUNT * 2;
        h2Kg = a[k]; o2Kg = a[k + 1]; totalIn = a[k + 2]; totalStack = a[k + 3]; recombiner = a[k + 4] != 0;
    }
}
