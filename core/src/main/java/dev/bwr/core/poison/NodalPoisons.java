package dev.bwr.core.poison;

import dev.bwr.core.nodal.FluxSolution;
import dev.bwr.core.nodal.NodalFluxSolver;
import dev.bwr.core.nodal.NodalMesh;

/**
 * Iodine/xenon and promethium/samarium, kept per poison cell. SPEC 1.5.
 *
 * <p>{@link Xenon} is the core-average model. This class runs the same equations in every poison cell, each at its own
 * power, so the inventories follow the flux shape: peak xenon where the flux was high, a rod pattern leaves a xenon
 * shadow where the flux was suppressed, and after a trip the cells keep their own inventories while the shape moves
 * on. The post-trip peak, the burnout when the reactor is restarted and axial xenon oscillations come out of that.
 *
 * <p><b>Cells are coarse.</b> A cell is one fuel assembly position times one of {@link #AXIAL_ZONES} axial zones, not one
 * flux mesh node: xenon varies over hours and over assembly-sized distances, so four zones per assembly keep what
 * matters and make a save more than six times smaller. A cell's power is the mean of the flux mesh nodes it covers; the solver gets
 * the cells back interpolated to its nodes. Cell values are held in single precision, so a save (which stores them as
 * floats) restores exactly.
 *
 * <h2>Chains, per cell (local power fraction {@code p}, {@code F}, {@code phi} as in {@link Xenon})</h2>
 * <pre>
 *   dI /dt = gamma_I  F - lambda_I I
 *   dXe/dt = gamma_Xe F + lambda_I I - lambda_Xe Xe - sigma_Xe phi Xe
 *   dPm/dt = gamma_Pm F - lambda_Pm Pm
 *   dSm/dt = lambda_Pm Pm - sigma_Sm phi Sm
 * </pre>
 * Nd-149 (1.7 h) is folded into the Pm-149 yield: next to a 53.1 hour parent its delay is not visible. Pm-149 capture is
 * ignored. Backward Euler throughout, like {@link Xenon}: stable at any step, positive, exact at steady state.
 *
 * <p><b>Samarium.</b> Sm-149 is stable. At power it is destroyed by capture, so its equilibrium
 * {@code gamma_Pm F / (sigma_Sm phi)} does not depend on flux level; after shutdown the promethium already in the fuel
 * decays into it and the worth rises for days; it never decays, and only burns out at power.
 *
 * <h2>What the rest of the model sees</h2>
 * <ul>
 *   <li>The reactivity balance takes the cell-average xenon, normalised so a core at rated-power equilibrium reads exactly
 *       1.0 xenon, the calibration {@link Xenon} already has. Equilibrium numbers do not move.</li>
 *   <li>{@link Xenon} stays as the core-average readout: after every step its inventories are set to the cell
 *       averages.</li>
 *   <li>The flux solver sees each cell's deviation from the equilibrium distribution <i>at the present power</i> as extra
 *       or missing absorption ({@link #absorptionFractionByNode}), mean removed. So a core at any equilibrium solves
 *       exactly as it did without poisons, and only xenon that is out of equilibrium (after a power change, a trip, a
 *       restart) bends the shape. A shape effect only: the scalar reactivity is the balance's job.</li>
 * </ul>
 * A bundle loaded into a core that already holds poisons starts with none (fresh fuel).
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
     * Equilibrium samarium worth at power, dk/k. Any flux above a few percent gets there. Scaling the xenon calibration
     * by the cross-section ratio gives -0.54 percent; real cores run -0.6 to -0.8, because Sm-149 has a resonance at
     * 0.098 eV that the thermal-point cross-section undersells.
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
     * Power fraction below which {@link #setToEquilibrium} treats the core as a plant that has not been operating: the
     * equilibrium samarium is scaled by {@code power / 0.01}, so a hot start at a source-range power begins with (almost)
     * no samarium instead of three weeks' worth. Above it, samarium equilibrium does not depend on power at all.
     */
    public static final double SAMARIUM_OPERATING_POWER_FRACTION = 0.01;

    /**
     * Strength of the shape feedback onto the flux solve. The deviation is the xenon that is out of equilibrium at the
     * present power; the one-group flux solve is very sensitive to it (the full post-trip xenon flattens the radial peak
     * from 2.1 to 1.2), so only a quarter of the physical size is applied: enough to see the shift, not enough to take
     * the rods' worth away.
     */
    public static final double SHAPE_FEEDBACK_GAIN = 0.25;

    /** Axial zones per assembly position. */
    public static final int AXIAL_ZONES = 4;

    // ---------------------------------------------------------------
    // State
    // ---------------------------------------------------------------

    private final Xenon lumped;
    private double lumpedPromethium;
    private double lumpedSamarium;

    private int positions;
    private int axials;
    private int zones;
    private float[] iodine = new float[0];
    private float[] xenon = new float[0];
    private float[] promethium = new float[0];
    private float[] samarium = new float[0];
    /** Relative power of each cell, mean 1.0; zero means the cell holds no fuel. */
    private float[] share = new float[0];
    private int knownCount;

    /** Calibration against the lumped model at the shape last attached; 1.0 until then. */
    private double calibration = 1.0;
    /** Fission power of the last step (or the equilibrium power set), fraction of rated: the feedback's reference. */
    private double lastPower;
    private FluxSolution attached;

    /** Equilibrium power for cells created next, or NaN. */
    private double pendingEquilibriumPower = Double.NaN;

    private double pendingSeconds;
    private double pendingPowerSeconds;
    private double restoredRefreshPhase;
    private double integrationIntervalSeconds = Xenon.DEFAULT_INTEGRATION_INTERVAL_SECONDS;

    public NodalPoisons(Xenon lumped) {
        this.lumped = lumped;
    }

    // ---------------------------------------------------------------
    // Zones
    // ---------------------------------------------------------------

    private int zoneOf(int axial) {
        return axial * zones / axials;
    }

    /** Flux mesh nodes of one axial column that fall in a zone. */
    private int nodesInZone(int zone) {
        int n = 0;
        for (int a = 0; a < axials; a++) {
            if (zoneOf(a) == zone) {
                n++;
            }
        }
        return n;
    }

    private double weightOf(int cell) {
        return nodesInZone(cell % zones);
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
        double power = Math.max(0.0, powerFraction);
        lastPower = power;
        attach(shape);
        if (knownCount == 0) {
            lumpedStep(power, dtSeconds);
            return;
        }
        for (int d = 0; d < share.length; d++) {
            if (!(share[d] > 0f)) {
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
            iodine[d] = (float) Math.max(0.0, i1);
            xenon[d] = (float) Math.max(0.0, x1);
            promethium[d] = (float) Math.max(0.0, pm1);
            samarium[d] = (float) Math.max(0.0, sm1);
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

    /** Weighted mean of one species over the known cells. */
    private double mean(float[] species) {
        double sum = 0.0;
        double weight = 0.0;
        for (int d = 0; d < share.length; d++) {
            if (share[d] > 0f) {
                double w = weightOf(d);
                sum += w * species[d];
                weight += w;
            }
        }
        return weight > 0.0 ? sum / weight : 0.0;
    }

    /** Set the lumped readouts to the cell averages. */
    private void mirrorAverages() {
        // Xenon saturates, so cells at different power do not average to the lumped model at the same mean power: the
        // calibration puts the average back on the lumped scale (a rated equilibrium core reads exactly its lumped
        // inventory).
        lumped.setInventoriesAtomsPerCm3(mean(iodine), calibration * mean(xenon));
        lumpedPromethium = mean(promethium);
        lumpedSamarium = mean(samarium);
    }

    // ---------------------------------------------------------------
    // Following the mesh
    // ---------------------------------------------------------------

    /**
     * Adopt the power shape of a flux solution: which cells exist, the relative power of each (mean 1.0), and the
     * calibration against the lumped model. Cells that are new start from the equilibrium if one is pending, from the
     * core average if no cell holds data yet, and empty otherwise.
     */
    private void attach(FluxSolution shape) {
        if (shape == null || shape == attached) {
            return;
        }
        NodalMesh mesh = shape.mesh();
        int n = mesh.nodeCount();
        attached = shape;
        if (n == 0) {
            return;
        }
        int wantZones = Math.max(1, Math.min(AXIAL_ZONES, mesh.axialNodes()));
        if (mesh.positionCount() != positions || mesh.axialNodes() != axials || wantZones != zones) {
            positions = mesh.positionCount();
            axials = mesh.axialNodes();
            zones = wantZones;
            int size = positions * zones;
            iodine = new float[size];
            xenon = new float[size];
            promethium = new float[size];
            samarium = new float[size];
            share = new float[size];
            knownCount = 0;
        }
        boolean[] was = new boolean[share.length];
        for (int d = 0; d < share.length; d++) {
            was[d] = share[d] > 0f;
        }
        double[] sum = new double[share.length];
        int[] count = new int[share.length];
        for (int node = 0; node < n; node++) {
            int d = mesh.positionOfNode(node) * zones + zoneOf(mesh.axialOfNode(node));
            sum[d] += shape.nodeFissionShareAt(node) * n;
            count[d]++;
        }
        boolean[] inMesh = new boolean[share.length];
        for (int d = 0; d < share.length; d++) {
            inMesh[d] = count[d] > 0;
            if (was[d] && !inMesh[d]) {
                iodine[d] = xenon[d] = promethium[d] = samarium[d] = 0f;
                share[d] = 0f;
                knownCount--;
            } else if (inMesh[d]) {
                share[d] = (float) Math.max(1.0e-6, sum[d] / count[d]);
            }
        }
        double weighted = 0.0;
        double weights = 0.0;
        for (int d = 0; d < share.length; d++) {
            if (inMesh[d]) {
                double w = weightOf(d);
                weighted += w * Xenon.equilibriumXenon(share[d]);
                weights += w;
            }
        }
        double meanEquilibrium = weights > 0.0 ? weighted / weights : 0.0;
        calibration = meanEquilibrium > 0.0
                ? Xenon.EQUILIBRIUM_XENON_AT_RATED_ATOMS_PER_CM3 / meanEquilibrium : 1.0;
        boolean seedFromLumped = knownCount == 0;
        for (int d = 0; d < share.length; d++) {
            if (!inMesh[d] || was[d]) {
                continue;
            }
            knownCount++;
            if (!Double.isNaN(pendingEquilibriumPower)) {
                double p = pendingEquilibriumPower * share[d];
                iodine[d] = (float) Xenon.equilibriumIodine(p);
                xenon[d] = (float) Xenon.equilibriumXenon(p);
                promethium[d] = (float) (PROMETHIUM_YIELD_PER_FISSION * Xenon.RATED_FISSION_RATE_PER_CM3_S * p
                        / PROMETHIUM_DECAY_PER_SECOND);
                samarium[d] = (float) (EQUILIBRIUM_SAMARIUM_ATOMS_PER_CM3 * operatingFactor(pendingEquilibriumPower));
            } else if (seedFromLumped) {
                iodine[d] = (float) lumped.iodineAtomsPerCm3();
                xenon[d] = (float) (lumped.xenonAtomsPerCm3() / calibration);
                promethium[d] = (float) lumpedPromethium;
                samarium[d] = (float) lumpedSamarium;
            }
        }
        pendingEquilibriumPower = Double.NaN;
        mirrorAverages();
    }

    // ---------------------------------------------------------------
    // Readouts
    // ---------------------------------------------------------------

    /**
     * Xenon as the reactivity balance takes it: a multiple of the lumped rated-power equilibrium, so rated equilibrium
     * reads 1.0.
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
        return knownCount == 0 ? lumpedSamarium : mean(samarium);
    }

    public double averagePromethium() {
        return knownCount == 0 ? lumpedPromethium : mean(promethium);
    }

    /** Peak cell xenon over the cell average, a measure of how uneven the distribution is. */
    public double xenonPeakingFactor() {
        if (knownCount == 0) {
            return 1.0;
        }
        double mean = mean(xenon);
        if (!(mean > 0.0)) {
            return 1.0;
        }
        double max = 0.0;
        for (int d = 0; d < share.length; d++) {
            if (share[d] > 0f) {
                max = Math.max(max, xenon[d]);
            }
        }
        return max / mean;
    }

    /**
     * Axial xenon profile: the average over the lattice of each axial zone (bottom first), normalised to mean 1.0. Empty
     * before a shape has been attached. An axial xenon oscillation is this moving.
     */
    public double[] axialXenonProfile() {
        if (knownCount == 0 || zones == 0) {
            return new double[0];
        }
        double[] sum = new double[zones];
        int[] count = new int[zones];
        for (int d = 0; d < share.length; d++) {
            if (share[d] > 0f) {
                sum[d % zones] += xenon[d];
                count[d % zones]++;
            }
        }
        double total = 0.0;
        for (int z = 0; z < zones; z++) {
            sum[z] = count[z] == 0 ? 0.0 : sum[z] / count[z];
            total += sum[z];
        }
        double meanValue = total / zones;
        if (meanValue > 0.0) {
            for (int z = 0; z < zones; z++) {
                sum[z] /= meanValue;
            }
        }
        return sum;
    }

    // ---------------------------------------------------------------
    // Feedback on the flux solve
    // ---------------------------------------------------------------

    /** Deviation of one cell from the equilibrium at the present power, as worth (negative when poisoned). */
    private double deviationWorth(int d) {
        double reference = Xenon.equilibriumXenon(lastPower * share[d]);
        return Xenon.WORTH_PER_ATOM_PER_CM3 * (xenon[d] - reference)
                + SAMARIUM_WORTH_PER_ATOM_PER_CM3 * (samarium[d] - EQUILIBRIUM_SAMARIUM_ATOMS_PER_CM3);
    }

    @Override
    public double[] absorptionFractionByNode(NodalMesh mesh) {
        if (knownCount == 0 || mesh.positionCount() != positions || mesh.axialNodes() != axials) {
            return null;
        }
        int n = mesh.nodeCount();
        double[] out = new double[n];
        double[] cellDeviation = new double[share.length];
        for (int d = 0; d < share.length; d++) {
            cellDeviation[d] = share[d] > 0f ? -deviationWorth(d) * SHAPE_FEEDBACK_GAIN : 0.0;
        }
        double mean = 0.0;
        boolean any = false;
        for (int node = 0; node < n; node++) {
            int position = mesh.positionOfNode(node);
            double height = (mesh.axialOfNode(node) + 0.5) / axials * zones - 0.5;
            int low = (int) Math.floor(height);
            double w = height - low;
            int a = Math.max(0, Math.min(zones - 1, low));
            int b = Math.max(0, Math.min(zones - 1, low + 1));
            if (low < 0) {
                w = 0.0;
            }
            int da = position * zones + a;
            int db = position * zones + b;
            boolean ka = share[da] > 0f;
            boolean kb = share[db] > 0f;
            if (!ka && !kb) {
                continue;
            }
            double value = ka && kb ? cellDeviation[da] * (1.0 - w) + cellDeviation[db] * w
                    : ka ? cellDeviation[da] : cellDeviation[db];
            out[node] = value;
            mean += value;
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

    private static double operatingFactor(double powerFraction) {
        return Math.min(1.0, Math.max(0.0, powerFraction) / SAMARIUM_OPERATING_POWER_FRACTION);
    }

    /**
     * Empty inventories: a clean core that has never run. Zero power equilibrium of every chain is nothing at all,
     * samarium included.
     */
    public void clear() {
        lastPower = 0.0;
        lumped.clear();
        lumpedPromethium = 0.0;
        lumpedSamarium = 0.0;
        dropCells();
        pendingEquilibriumPower = Double.NaN;
        pendingSeconds = 0.0;
        pendingPowerSeconds = 0.0;
    }

    /**
     * A core that has run long enough to be in equilibrium at this power. Cells are set the next time a shape is
     * attached, each at its own local power.
     */
    public void setToEquilibrium(double powerFraction) {
        double p = Math.max(0.0, powerFraction);
        lumped.setToEquilibrium(p);
        lumpedPromethium = p > 0.0 ? PROMETHIUM_YIELD_PER_FISSION * Xenon.RATED_FISSION_RATE_PER_CM3_S * p
                / PROMETHIUM_DECAY_PER_SECOND : 0.0;
        lumpedSamarium = EQUILIBRIUM_SAMARIUM_ATOMS_PER_CM3 * operatingFactor(p);
        dropCells();
        lastPower = p;
        pendingEquilibriumPower = p;
        pendingSeconds = 0.0;
        pendingPowerSeconds = 0.0;
    }

    /**
     * Restore from a save that has no cell data: only the core-average iodine and xenon. Samarium has no saved value, so
     * a core with burnup gets the full equilibrium samarium, one holding only iodine gets it scaled by the power that
     * iodine implies (see {@link #SAMARIUM_OPERATING_POWER_FRACTION}), and a clean core none; promethium is the
     * equilibrium at the implied power. Cells are seeded uniformly from the averages at the next step.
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
        lastPower = impliedPower;
        pendingEquilibriumPower = Double.NaN;
        pendingSeconds = 0.0;
        pendingPowerSeconds = 0.0;
    }

    private void dropCells() {
        positions = 0;
        axials = 0;
        zones = 0;
        iodine = new float[0];
        xenon = new float[0];
        promethium = new float[0];
        samarium = new float[0];
        share = new float[0];
        knownCount = 0;
        calibration = 1.0;
        attached = null;
    }

    private static final int HEADER = 12;
    private static final int PER_CELL = 5;
    /** Positions per mask word: a double holds 48 bits exactly, with room to spare. */
    private static final int MASK_BITS = 48;

    /** Seconds into the nodal refresh interval the restored core was at (0 when the save has none). */
    public double restoredRefreshPhase() {
        return restoredRefreshPhase;
    }

    /**
     * Everything needed to restore this exactly, so that a snapshot never has to integrate (and so change) the state it
     * is recording: {@code [format 2, positions, axials, zones, avgPm, avgSm, pendingSeconds, pendingPowerSeconds,
     * pendingEquilibriumPower or -1, refreshPhase, lastPower, calibration]} and then, a mask of
     * the positions that hold fuel (48 per word) and, for each of those positions and each zone, {@code iodine, xenon,
     * promethium, samarium, share} (single precision, widened). Empty when there is nothing beyond the lumped numbers. The mod writes the cell part as an
     * int array of float bits: 20 bytes a cell, 60 KB for a 748 assembly core.
     */
    public double[] toArray(double refreshPhaseSeconds) {
        boolean pending = !Double.isNaN(pendingEquilibriumPower);
        if (knownCount == 0 && !pending && lumpedSamarium == 0.0 && lumpedPromethium == 0.0 && pendingSeconds == 0.0) {
            return new double[0];
        }
        int words = knownCount == 0 ? 0 : (positions + MASK_BITS - 1) / MASK_BITS;
        int fueled = 0;
        for (int pos = 0; pos < (knownCount == 0 ? 0 : positions); pos++) {
            if (share[pos * zones] > 0f) {
                fueled++;
            }
        }
        double[] a = new double[HEADER + words + fueled * zones * PER_CELL];
        a[0] = 2;
        a[1] = knownCount == 0 ? 0 : positions;
        a[2] = knownCount == 0 ? 0 : axials;
        a[3] = knownCount == 0 ? 0 : zones;
        a[4] = averagePromethium();
        a[5] = averageSamarium();
        a[6] = pendingSeconds;
        a[7] = pendingPowerSeconds;
        a[8] = pending ? pendingEquilibriumPower : -1.0;
        a[9] = refreshPhaseSeconds;
        a[10] = lastPower;
        a[11] = calibration;
        int k = HEADER + words;
        for (int pos = 0; pos < (knownCount == 0 ? 0 : positions); pos++) {
            if (!(share[pos * zones] > 0f)) {
                continue;
            }
            a[HEADER + pos / MASK_BITS] += (double) (1L << (pos % MASK_BITS));
            for (int z = 0; z < zones; z++) {
                int d = pos * zones + z;
                a[k++] = iodine[d];
                a[k++] = xenon[d];
                a[k++] = promethium[d];
                a[k++] = samarium[d];
                a[k++] = share[d];
            }
        }
        return a;
    }

    /** Number of header entries of {@link #toArray}; the rest is the cells. */
    public static int headerLength() {
        return HEADER;
    }

    /**
     * Restore from {@link #toArray}. The lumped iodine and xenon must already have been restored. Returns false, leaving
     * the lumped state, when the array is empty or unreadable.
     */
    public boolean restoreArray(double[] a) {
        if (a == null || a.length < HEADER || a[0] != 2) {
            return false;
        }
        int pos = (int) a[1];
        int ax = (int) a[2];
        int zn = (int) a[3];
        long size = (long) pos * zn;
        if (pos < 0 || zn < 0 || (pos > 0 && (ax < 1 || zn < 1)) || size > 4_000_000L) {
            return false;
        }
        int words = (pos + MASK_BITS - 1) / MASK_BITS;
        if (a.length < HEADER + words) {
            return false;
        }
        int fueled = 0;
        for (int q = 0; q < pos; q++) {
            if ((((long) a[HEADER + q / MASK_BITS]) >> (q % MASK_BITS) & 1L) != 0L) {
                fueled++;
            }
        }
        if (a.length != HEADER + words + (long) fueled * zn * PER_CELL) {
            return false;
        }
        lumpedPromethium = Math.max(0.0, a[4]);
        lumpedSamarium = Math.max(0.0, a[5]);
        restoredRefreshPhase = a[9] >= 0.0 && Double.isFinite(a[9]) ? a[9] : 0.0;
        dropCells();
        pendingSeconds = Math.max(0.0, a[6]);
        pendingPowerSeconds = Math.max(0.0, a[7]);
        pendingEquilibriumPower = a[8] >= 0.0 ? a[8] : Double.NaN;
        lastPower = a[10] >= 0.0 ? a[10] : 0.0;
        if (size == 0) {
            return true;
        }
        positions = pos;
        axials = ax;
        zones = zn;
        iodine = new float[(int) size];
        xenon = new float[(int) size];
        promethium = new float[(int) size];
        samarium = new float[(int) size];
        share = new float[(int) size];
        int k = HEADER + words;
        for (int q = 0; q < pos; q++) {
            if ((((long) a[HEADER + q / MASK_BITS]) >> (q % MASK_BITS) & 1L) == 0L) {
                continue;
            }
            for (int z = 0; z < zn; z++) {
                int d = q * zn + z;
                iodine[d] = (float) Math.max(0.0, a[k++]);
                xenon[d] = (float) Math.max(0.0, a[k++]);
                promethium[d] = (float) Math.max(0.0, a[k++]);
                samarium[d] = (float) Math.max(0.0, a[k++]);
                share[d] = (float) Math.max(0.0, a[k++]);
                if (share[d] > 0f) {
                    knownCount++;
                }
            }
        }
        calibration = a[11] > 0.0 ? a[11] : 1.0;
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

    /** Poison cells holding fuel. */
    public int cellCount() {
        return knownCount;
    }
}
