package dev.bwr.core.poison;

import dev.bwr.core.nodal.FluxSolution;
import dev.bwr.core.nodal.NodalFluxSolver;
import dev.bwr.core.nodal.NodalMesh;

/**
 * Iodine/xenon and promethium/samarium, kept per nodal cell. SPEC 1.5.
 *
 * <p>{@link Xenon} is the core-average model. This class runs the same
 * equations in every cell of the flux mesh, each cell at its own power, so the
 * inventories follow the flux shape: peak xenon where the flux was high, a
 * rod pattern leaves a xenon shadow where the flux was suppressed, and after a
 * trip the cells keep their own inventories while the shape moves on. The
 * post-trip peak, the burnout when the reactor is restarted and axial xenon
 * oscillations all come out of that without being written down anywhere.
 *
 * <h2>Chains, per cell (local power fraction {@code p}, {@code F}, {@code phi} as in {@link Xenon})</h2>
 * <pre>
 *   dI /dt = gamma_I  F - lambda_I I
 *   dXe/dt = gamma_Xe F + lambda_I I - lambda_Xe Xe - sigma_Xe phi Xe
 *   dPm/dt = gamma_Pm F - lambda_Pm Pm
 *   dSm/dt = lambda_Pm Pm - sigma_Sm phi Sm
 * </pre>
 * Nd-149 (1.7 h) is folded into the Pm-149 yield: next to a 53.1 hour parent its
 * delay is not visible. Pm-149 capture is ignored. Backward Euler throughout,
 * like {@link Xenon}: stable at any step, positive, exact at steady state.
 *
 * <p><b>Samarium.</b> Sm-149 is stable. At power it is destroyed by capture, so
 * its equilibrium {@code gamma_Pm F / (sigma_Sm phi)} does not depend on flux
 * level; after shutdown the promethium already in the fuel decays into it and
 * the worth rises for days; it never decays, and only burns out at power.
 *
 * <h2>What the rest of the model sees</h2>
 * <ul>
 *   <li>The reactivity balance takes the cell-average inventories, normalised so
 *       a core at rated-power equilibrium reads exactly 1.0 xenon, the
 *       calibration {@link Xenon} already has. Equilibrium numbers do not move.</li>
 *   <li>{@link Xenon} stays as the core-average readout: after every step its
 *       inventories are set to the cell averages.</li>
 *   <li>The flux solver sees the deviation of each cell from the rated-power
 *       equilibrium distribution as extra or missing absorption
 *       ({@link #absorptionFractionByNode}). A zero-mean shape effect only; the
 *       scalar reactivity is the balance's job.</li>
 * </ul>
 * Cell data is kept in a dense array over lattice position times axial node so
 * that loading or removing a bundle does not disturb the others. A bundle
 * loaded into a core that already holds poisons starts with none (fresh fuel).
 *
 * <p>Pure Java, no Minecraft. One instance per core, server thread only.
 */
public final class NodalPoisons implements NodalFluxSolver.NodeAbsorptionField {

    // ---------------------------------------------------------------
    // Nuclear data (samarium chain)
    // ---------------------------------------------------------------

    /** Pm-149 decay constant, per second. Half-life 53.1 hours. */
    public static final double PROMETHIUM_DECAY_PER_SECOND = Math.log(2.0) / (53.1 * 3600.0);

    /** Cumulative Nd-149/Pm-149 yield per fission. */
    public static final double PROMETHIUM_YIELD_PER_FISSION = 0.0108;

    /** Sm-149 thermal absorption cross-section, cm^2. 4.1e4 barns. */
    public static final double SAMARIUM_ABSORPTION_CROSS_SECTION_CM2 = 4.1e-20;

    /**
     * Equilibrium samarium worth at power, dk/k. Any flux above a few percent
     * gets there. Scaling the xenon calibration by the cross-section ratio gives
     * -0.54 percent; real cores run -0.6 to -0.8, because Sm-149 has a
     * resonance at 0.098 eV that the thermal-point cross-section undersells.
     */
    public static final double EQUILIBRIUM_SAMARIUM_WORTH_DK_K = -0.0070;

    /** Sm-149 at power equilibrium, atoms per cm^3. Independent of power. */
    public static final double EQUILIBRIUM_SAMARIUM_ATOMS_PER_CM3 =
            PROMETHIUM_YIELD_PER_FISSION * Xenon.RATED_FISSION_RATE_PER_CM3_S
                    / (SAMARIUM_ABSORPTION_CROSS_SECTION_CM2 * Xenon.RATED_THERMAL_FLUX_N_PER_CM2_S);

    /** Reactivity per Sm-149 atom per cm^3, dk/k. Negative. */
    public static final double SAMARIUM_WORTH_PER_ATOM_PER_CM3 =
            EQUILIBRIUM_SAMARIUM_WORTH_DK_K / EQUILIBRIUM_SAMARIUM_ATOMS_PER_CM3;

    /** Pm-149 at rated-power equilibrium, atoms per cm^3. */
    public static final double EQUILIBRIUM_PROMETHIUM_AT_RATED_ATOMS_PER_CM3 =
            PROMETHIUM_YIELD_PER_FISSION * Xenon.RATED_FISSION_RATE_PER_CM3_S
                    / PROMETHIUM_DECAY_PER_SECOND;

    /**
     * Power fraction below which {@link #setToEquilibrium} treats the core as a
     * plant that has not been operating: the equilibrium samarium is scaled by
     * {@code power / 0.01}, so a hot start at a source-range power begins with
     * (almost) no samarium instead of three weeks' worth. Above it, samarium
     * equilibrium does not depend on power at all.
     */
    public static final double SAMARIUM_OPERATING_POWER_FRACTION = 0.01;

    /** Strength of the shape feedback onto the flux solve. 1.0 is the physical size. */
    public static final double SHAPE_FEEDBACK_GAIN = 1.0;

    // ---------------------------------------------------------------
    // State
    // ---------------------------------------------------------------

    private final Xenon lumped;
    private double lumpedPromethium;
    private double lumpedSamarium;

    private int positions;
    private int axials;
    private double[] iodine = new double[0];
    private double[] xenon = new double[0];
    private double[] promethium = new double[0];
    private double[] samarium = new double[0];
    private double[] share = new double[0];
    private boolean[] known = new boolean[0];
    private int knownCount;

    /** Calibration against the lumped model at the shape last attached; 1.0 until then. */
    private double calibration = 1.0;
    private FluxSolution attached;
    private int[] attachedDense = new int[0];

    /** Equilibrium power for cells created next, or NaN. */
    private double pendingEquilibriumPower = Double.NaN;

    private double pendingSeconds;
    private double pendingPowerSeconds;
    private double integrationIntervalSeconds = Xenon.DEFAULT_INTEGRATION_INTERVAL_SECONDS;

    public NodalPoisons(Xenon lumped) {
        this.lumped = lumped;
    }

    // ---------------------------------------------------------------
    // Integration
    // ---------------------------------------------------------------

    /** Feed a game tick in. Same buffering as {@link Xenon#tick}. */
    public void tick(double powerFraction, double dtSeconds, FluxSolution shape) {
        if (!(dtSeconds > 0.0)) {
            return;
        }
        pendingSeconds += dtSeconds;
        pendingPowerSeconds += Math.max(0.0, powerFraction) * dtSeconds;
        if (pendingSeconds >= integrationIntervalSeconds) {
            flush(shape);
        }
    }

    /** Integrate whatever is buffered. A flush with nothing buffered does nothing at all. */
    public void flush(FluxSolution shape) {
        if (!(pendingSeconds > 0.0)) {
            return;
        }
        double averagePower = pendingPowerSeconds / pendingSeconds;
        double seconds = pendingSeconds;
        pendingSeconds = 0.0;
        pendingPowerSeconds = 0.0;
        step(averagePower, seconds, shape);
    }

    /** One backward Euler step over every cell. */
    public void step(double powerFraction, double dtSeconds, FluxSolution shape) {
        if (!(dtSeconds > 0.0)) {
            return;
        }
        attach(shape);
        double power = Math.max(0.0, powerFraction);
        if (knownCount == 0) {
            lumpedStep(power, dtSeconds);
            return;
        }
        int total = known.length;
        for (int d = 0; d < total; d++) {
            if (!known[d]) {
                continue;
            }
            double p = power * share[d];
            double fission = Xenon.RATED_FISSION_RATE_PER_CM3_S * p;
            double flux = Xenon.RATED_THERMAL_FLUX_N_PER_CM2_S * p;
            double i1 = (iodine[d] + dtSeconds * Xenon.IODINE_YIELD_PER_FISSION * fission)
                    / (1.0 + dtSeconds * Xenon.IODINE_DECAY_PER_SECOND);
            double removal = Xenon.XENON_DECAY_PER_SECOND
                    + Xenon.XENON_ABSORPTION_CROSS_SECTION_CM2 * flux;
            double x1 = (xenon[d] + dtSeconds * (Xenon.XENON_DIRECT_YIELD_PER_FISSION * fission
                    + Xenon.IODINE_DECAY_PER_SECOND * i1)) / (1.0 + dtSeconds * removal);
            double pm1 = (promethium[d] + dtSeconds * PROMETHIUM_YIELD_PER_FISSION * fission)
                    / (1.0 + dtSeconds * PROMETHIUM_DECAY_PER_SECOND);
            double sm1 = (samarium[d] + dtSeconds * PROMETHIUM_DECAY_PER_SECOND * pm1)
                    / (1.0 + dtSeconds * SAMARIUM_ABSORPTION_CROSS_SECTION_CM2 * flux);
            iodine[d] = Math.max(0.0, i1);
            xenon[d] = Math.max(0.0, x1);
            promethium[d] = Math.max(0.0, pm1);
            samarium[d] = Math.max(0.0, sm1);
        }
        mirrorAverages();
    }

    private void lumpedStep(double power, double dt) {
        lumped.step(power, dt);
        double fission = Xenon.RATED_FISSION_RATE_PER_CM3_S * power;
        double flux = Xenon.RATED_THERMAL_FLUX_N_PER_CM2_S * power;
        double pm1 = (lumpedPromethium + dt * PROMETHIUM_YIELD_PER_FISSION * fission)
                / (1.0 + dt * PROMETHIUM_DECAY_PER_SECOND);
        double sm1 = (lumpedSamarium + dt * PROMETHIUM_DECAY_PER_SECOND * pm1)
                / (1.0 + dt * SAMARIUM_ABSORPTION_CROSS_SECTION_CM2 * flux);
        lumpedPromethium = Math.max(0.0, pm1);
        lumpedSamarium = Math.max(0.0, sm1);
    }

    /** Set the lumped readouts to the cell averages. */
    private void mirrorAverages() {
        double si = 0, sx = 0, sp = 0, ss = 0;
        for (int d = 0; d < known.length; d++) {
            if (known[d]) {
                si += iodine[d];
                sx += xenon[d];
                sp += promethium[d];
                ss += samarium[d];
            }
        }
        double n = Math.max(1, knownCount);
        // Xenon saturates, so cells at different power do not average to the lumped
        // model at the same mean power: the calibration puts the average back on the
        // lumped scale (a rated equilibrium core reads exactly its lumped inventory).
        lumped.setInventoriesAtomsPerCm3(si / n, calibration * sx / n);
        lumpedPromethium = sp / n;
        lumpedSamarium = ss / n;
    }

    // ---------------------------------------------------------------
    // Following the mesh
    // ---------------------------------------------------------------

    /**
     * Adopt the power shape of a flux solution: which cells exist, the relative
     * power of each (mean 1.0), and the calibration against the lumped model.
     * Cells that are new start from the equilibrium if one is pending, from the
     * core average if no cell holds data yet, and empty otherwise.
     */
    private void attach(FluxSolution shape) {
        if (shape == null || shape == attached) {
            return;
        }
        NodalMesh mesh = shape.mesh();
        int n = mesh.nodeCount();
        if (n == 0) {
            attached = shape;
            attachedDense = new int[0];
            return;
        }
        if (mesh.positionCount() != positions || mesh.axialNodes() != axials) {
            positions = mesh.positionCount();
            axials = mesh.axialNodes();
            int size = positions * axials;
            iodine = new double[size];
            xenon = new double[size];
            promethium = new double[size];
            samarium = new double[size];
            share = new double[size];
            known = new boolean[size];
            knownCount = 0;
        }
        boolean[] inMesh = new boolean[known.length];
        int[] dense = new int[n];
        for (int node = 0; node < n; node++) {
            int d = mesh.positionOfNode(node) * axials + mesh.axialOfNode(node);
            dense[node] = d;
            inMesh[d] = true;
            share[d] = shape.nodeFissionShareAt(node) * n;
        }
        for (int d = 0; d < known.length; d++) {
            if (known[d] && !inMesh[d]) {
                known[d] = false;
                iodine[d] = xenon[d] = promethium[d] = samarium[d] = 0.0;
                knownCount--;
            }
        }
        double sum = 0.0;
        for (int node = 0; node < n; node++) {
            sum += Xenon.equilibriumXenon(share[dense[node]]);
        }
        double meanEquilibrium = sum / n;
        calibration = meanEquilibrium > 0.0
                ? Xenon.EQUILIBRIUM_XENON_AT_RATED_ATOMS_PER_CM3 / meanEquilibrium : 1.0;
        boolean seedFromLumped = knownCount == 0;
        for (int node = 0; node < n; node++) {
            int d = dense[node];
            if (known[d]) {
                continue;
            }
            known[d] = true;
            knownCount++;
            if (!Double.isNaN(pendingEquilibriumPower)) {
                double p = pendingEquilibriumPower * share[d];
                iodine[d] = Xenon.equilibriumIodine(p);
                xenon[d] = Xenon.equilibriumXenon(p);
                double operating = operatingFactor(pendingEquilibriumPower);
                promethium[d] = PROMETHIUM_YIELD_PER_FISSION * Xenon.RATED_FISSION_RATE_PER_CM3_S * p
                        / PROMETHIUM_DECAY_PER_SECOND;
                samarium[d] = EQUILIBRIUM_SAMARIUM_ATOMS_PER_CM3 * operating;
            } else if (seedFromLumped) {
                iodine[d] = lumped.iodineAtomsPerCm3();
                xenon[d] = lumped.xenonAtomsPerCm3() / calibration;
                promethium[d] = lumpedPromethium;
                samarium[d] = lumpedSamarium;
            }
        }
        pendingEquilibriumPower = Double.NaN;
        attached = shape;
        attachedDense = dense;

        mirrorAverages();
    }

    // ---------------------------------------------------------------
    // Readouts
    // ---------------------------------------------------------------

    /**
     * Xenon as the reactivity balance takes it: a multiple of the lumped
     * rated-power equilibrium, so rated equilibrium reads 1.0.
     */
    public double xenonFractionForBalance() {
        return lumped.fractionOfRatedEquilibrium();
    }

    /** Sm-149 as a multiple of its power-equilibrium inventory; 1.0 is the equilibrium worth. */
    public double samariumFractionOfEquilibrium() {
        return averageSamarium() / EQUILIBRIUM_SAMARIUM_ATOMS_PER_CM3;
    }

    public double samariumDkOverK() {
        return SAMARIUM_WORTH_PER_ATOM_PER_CM3 * averageSamarium() + 0.0;
    }

    public double averageSamarium() {
        return knownCount == 0 ? lumpedSamarium : averageOf(samarium);
    }

    public double averagePromethium() {
        return knownCount == 0 ? lumpedPromethium : averageOf(promethium);
    }

    /** Peak cell xenon over the cell average, a measure of how uneven the distribution is. */
    public double xenonPeakingFactor() {
        if (knownCount == 0) {
            return 1.0;
        }
        double mean = averageOf(xenon);
        if (!(mean > 0.0)) {
            return 1.0;
        }
        double max = 0.0;
        for (int d = 0; d < known.length; d++) {
            if (known[d]) {
                max = Math.max(max, xenon[d]);
            }
        }
        return max / mean;
    }

    /**
     * Axial xenon profile: the average over the lattice of each axial node,
     * normalised to mean 1.0. One entry per axial node, or an empty array before
     * a shape has been attached. An axial xenon oscillation is this moving.
     */
    public double[] axialXenonProfile() {
        if (knownCount == 0 || axials == 0) {
            return new double[0];
        }
        double[] sum = new double[axials];
        int[] count = new int[axials];
        for (int d = 0; d < known.length; d++) {
            if (known[d]) {
                sum[d % axials] += xenon[d];
                count[d % axials]++;
            }
        }
        double total = 0.0;
        for (int a = 0; a < axials; a++) {
            sum[a] = count[a] == 0 ? 0.0 : sum[a] / count[a];
            total += sum[a];
        }
        double mean = total / axials;
        if (mean > 0.0) {
            for (int a = 0; a < axials; a++) {
                sum[a] /= mean;
            }
        }
        return sum;
    }

    private double averageOf(double[] array) {
        double s = 0.0;
        for (int d = 0; d < known.length; d++) {
            if (known[d]) {
                s += array[d];
            }
        }
        return s / Math.max(1, knownCount);
    }

    // ---------------------------------------------------------------
    // Feedback on the flux solve
    // ---------------------------------------------------------------

    @Override
    public double[] absorptionFractionByNode(NodalMesh mesh) {
        if (knownCount == 0 || mesh.positionCount() != positions || mesh.axialNodes() != axials) {
            return null;
        }
        int n = mesh.nodeCount();
        double[] out = new double[n];
        double mean = 0.0;
        boolean any = false;
        for (int node = 0; node < n; node++) {
            int d = mesh.positionOfNode(node) * axials + mesh.axialOfNode(node);
            if (!known[d]) {
                continue;
            }
            double reference = Xenon.equilibriumXenon(share[d] > 0.0 ? share[d] : 1.0);
            double worth = Xenon.WORTH_PER_ATOM_PER_CM3 * (xenon[d] - reference)
                    + SAMARIUM_WORTH_PER_ATOM_PER_CM3
                    * (samarium[d] - EQUILIBRIUM_SAMARIUM_ATOMS_PER_CM3);
            out[node] = -worth * SHAPE_FEEDBACK_GAIN;
            mean += out[node];
            any = true;
        }
        if (!any) {
            return null;
        }
        mean /= n;
        for (int node = 0; node < n; node++) {
            out[node] -= mean;
        }
        return out;
    }

    // ---------------------------------------------------------------
    // Initial states and persistence
    // ---------------------------------------------------------------

    /**
     * Empty inventories: a clean core that has never run. Zero power equilibrium
     * of every chain is nothing at all, samarium included.
     */
    public void clear() {
        lumped.clear();
        lumpedPromethium = 0.0;
        lumpedSamarium = 0.0;
        dropCells();
        pendingEquilibriumPower = Double.NaN;
        pendingSeconds = 0.0;
        pendingPowerSeconds = 0.0;
    }

    /**
     * A core that has run long enough to be in equilibrium at this power. Cells
     * are set the next time a shape is attached, each at its own local power.
     */
    public void setToEquilibrium(double powerFraction) {
        double p = Math.max(0.0, powerFraction);
        lumped.setToEquilibrium(p);
        lumpedPromethium = p > 0.0 ? PROMETHIUM_YIELD_PER_FISSION * Xenon.RATED_FISSION_RATE_PER_CM3_S * p
                / PROMETHIUM_DECAY_PER_SECOND : 0.0;
        lumpedSamarium = EQUILIBRIUM_SAMARIUM_ATOMS_PER_CM3 * operatingFactor(p);
        dropCells();
        pendingEquilibriumPower = p;
        pendingSeconds = 0.0;
        pendingPowerSeconds = 0.0;
    }

    /**
     * Restore from a save that has no cell data: only the core-average iodine
     * and xenon. Samarium has no saved value, so a core with burnup gets the full
     * equilibrium samarium, one holding only iodine gets it scaled by the power
     * that iodine implies (see {@link #SAMARIUM_OPERATING_POWER_FRACTION}), and
     * a clean core none; promethium is the equilibrium at the implied power.
     * Cells are seeded uniformly from the averages at the next step.
     */
    public void restoreLegacy(double iodine, double xenon, boolean coreHasRun) {
        restoredRefreshPhase = 0.0;
        lumped.setInventoriesAtomsPerCm3(iodine, xenon);
        double impliedPower = iodine > 0.0 ? iodine / Xenon.equilibriumIodine(1.0) : 0.0;
        double operating = coreHasRun ? 1.0 : operatingFactor(impliedPower);
        lumpedSamarium = EQUILIBRIUM_SAMARIUM_ATOMS_PER_CM3 * operating;
        lumpedPromethium = coreHasRun ? PROMETHIUM_YIELD_PER_FISSION * Xenon.RATED_FISSION_RATE_PER_CM3_S
                * impliedPower / PROMETHIUM_DECAY_PER_SECOND : 0.0;
        dropCells();
        pendingEquilibriumPower = Double.NaN;
        pendingSeconds = 0.0;
        pendingPowerSeconds = 0.0;
    }

    private static double operatingFactor(double powerFraction) {
        return Math.min(1.0, Math.max(0.0, powerFraction) / SAMARIUM_OPERATING_POWER_FRACTION);
    }

    private void dropCells() {
        positions = 0;
        axials = 0;
        iodine = new double[0];
        xenon = new double[0];
        promethium = new double[0];
        samarium = new double[0];
        share = new double[0];
        known = new boolean[0];
        knownCount = 0;
        calibration = 1.0;
        attached = null;
        attachedDense = new int[0];
    }

    /**
     * Everything needed to restore this exactly, so that a snapshot never has to
     * integrate (and so change) the state it is recording:
     * {@code [format, positions, axials, calibration, avgPm, avgSm, pendingSeconds,
     * pendingPowerSeconds, pendingEquilibriumPower or -1, count, then count *
     * (denseIndex, I, Xe, Pm, Sm, share)]}, with the nodal refresh phase of the core as the last header entry. Empty when there is nothing beyond the
     * lumped numbers.
     */
    public double[] toArray(double refreshPhaseSeconds) {
        boolean pending = !Double.isNaN(pendingEquilibriumPower);
        if (knownCount == 0 && !pending && lumpedSamarium == 0.0 && lumpedPromethium == 0.0
                && pendingSeconds == 0.0) {
            return new double[0];
        }
        double[] a = new double[HEADER + knownCount * 6];
        a[0] = 1;
        a[1] = positions;
        a[2] = axials;
        a[3] = calibration;
        a[4] = averagePromethium();
        a[5] = averageSamarium();
        a[6] = pendingSeconds;
        a[7] = pendingPowerSeconds;
        a[8] = pending ? pendingEquilibriumPower : -1.0;
        a[9] = knownCount;
        a[10] = refreshPhaseSeconds;
        int k = HEADER;
        for (int d = 0; d < known.length; d++) {
            if (known[d]) {
                a[k++] = d;
                a[k++] = iodine[d];
                a[k++] = xenon[d];
                a[k++] = promethium[d];
                a[k++] = samarium[d];
                a[k++] = share[d];
            }
        }
        return a;
    }

    private static final int HEADER = 11;

    private double restoredRefreshPhase;

    /** Seconds into the nodal refresh interval the restored core was at (0 when the save has none). */
    public double restoredRefreshPhase() {
        return restoredRefreshPhase;
    }

    /**
     * Restore from {@link #toArray(double)}. The lumped iodine and xenon must already
     * have been restored. Returns false, leaving the lumped state, when the array is
     * empty or unreadable.
     */
    public boolean restoreArray(double[] a) {
        if (a == null || a.length < HEADER || a[0] != 1) {
            return false;
        }
        int count = (int) a[9];
        if (count < 0 || a.length != HEADER + count * 6L) {
            return false;
        }
        lumpedPromethium = Math.max(0.0, a[4]);
        lumpedSamarium = Math.max(0.0, a[5]);
        restoredRefreshPhase = a[10] >= 0.0 && Double.isFinite(a[10]) ? a[10] : 0.0;
        dropCells();
        pendingSeconds = Math.max(0.0, a[6]);
        pendingPowerSeconds = Math.max(0.0, a[7]);
        pendingEquilibriumPower = a[8] >= 0.0 ? a[8] : Double.NaN;
        if (count == 0) {
            return true;
        }
        int pos = (int) a[1];
        int ax = (int) a[2];
        long size = (long) pos * ax;
        if (pos < 1 || ax < 1 || size > 4_000_000L) {
            return false;
        }
        positions = pos;
        axials = ax;
        iodine = new double[(int) size];
        xenon = new double[(int) size];
        promethium = new double[(int) size];
        samarium = new double[(int) size];
        share = new double[(int) size];
        known = new boolean[(int) size];
        int k = HEADER;
        for (int c = 0; c < count; c++) {
            int d = (int) a[k++];
            if (d < 0 || d >= size) {
                dropCells();
                return false;
            }
            iodine[d] = Math.max(0.0, a[k++]);
            xenon[d] = Math.max(0.0, a[k++]);
            promethium[d] = Math.max(0.0, a[k++]);
            samarium[d] = Math.max(0.0, a[k++]);
            share[d] = a[k++];
            known[d] = true;
        }
        knownCount = count;
        calibration = a[3] > 0.0 ? a[3] : 1.0;
        return true;
    }

    public double integrationIntervalSeconds() {
        return integrationIntervalSeconds;
    }

    public void setIntegrationIntervalSeconds(double seconds) {
        if (!(seconds > 0.0)) {
            throw new IllegalArgumentException("integrationIntervalSeconds must be positive, was " + seconds);
        }
        this.integrationIntervalSeconds = seconds;
    }

    /** Core-average samarium inventory as stored, for tests and the panel. */
    public int cellCount() {
        return knownCount;
    }
}
