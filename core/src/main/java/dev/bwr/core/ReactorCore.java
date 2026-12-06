package dev.bwr.core;

import dev.bwr.core.boundary.BoundaryStress;
import dev.bwr.core.fuel.CoreLoading;
import dev.bwr.core.fuel.FuelAssembly;
import dev.bwr.core.fuel.FuelType;
import dev.bwr.core.instrument.AveragePowerRangeMonitor;
import dev.bwr.core.instrument.IntermediateRangeMonitor;
import dev.bwr.core.instrument.NeutronDetector;
import dev.bwr.core.instrument.PeriodMeter;
import dev.bwr.core.instrument.SourceRangeMonitor;
import dev.bwr.core.kinetics.DelayedNeutronData;
import dev.bwr.core.kinetics.PointKinetics;
import dev.bwr.core.kinetics.ReactivityBalance;
import dev.bwr.core.kinetics.RodWorth;
import dev.bwr.core.nodal.FluxSolution;
import dev.bwr.core.nodal.NodalFluxSolver;
import dev.bwr.core.poison.NodalPoisons;
import dev.bwr.core.radiation.NitrogenSixteen;
import dev.bwr.core.poison.Xenon;
import dev.bwr.core.thermal.DecayHeat;
import dev.bwr.core.thermal.FuelThermal;
import dev.bwr.core.thermal.PressureVessel;
import dev.bwr.core.thermal.Saturation;
import dev.bwr.core.thermal.SteamSeparation;
import dev.bwr.core.thermal.VesselBuild;
import dev.bwr.core.thermal.VoidModel;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The whole reactor: neutronics, thermal hydraulics, fuel, poisons, control rod
 * drives and nuclear instrumentation, assembled into one object that advances by
 * one game tick per {@link #step()}.
 *
 * <p>Pure Java, doubles only, zero Minecraft imports — {@code SPEC.md} section 0.
 * The block entity owns NBT, structure validation and client sync; it calls
 * {@link #step()} once per tick and moves state across the boundary through
 * {@link #toState()} and {@link #fromState(ReactorState)}.
 *
 * <h2>What this class exposes, and what it refuses to</h2>
 * Measurements and actuators. Nothing else.
 *
 * <p>There is no scram logic here. {@link #scram()} is a bare actuator: it fires
 * the accumulators and drives every rod it can move to the bottom, and it does
 * not look at power, period, pressure, level or anything else first. There are no
 * trip setpoints, no protection system, no automatic ECCS actuation and no
 * interlocks anywhere in this codebase. The player writes all of that in
 * CC:Tweaked, against the getters below. That is the entire design premise
 * (README principle 1, {@code SPEC.md} section 9): the mod provides hardware and
 * physics, the player provides control logic.
 *
 * <p>Consequently no method here decides whether a number is acceptable. The
 * relief valves do not open by themselves; {@link #setReliefSteamFlowKgPerS} is
 * an actuator the player drives. Feedwater does not chase level. Rods do not
 * insert on a period. If a reader ever wants a method called
 * {@code shouldScram()} or {@code checkTrips()}, the answer is that it belongs in
 * Lua, in the player's control room, where they can get it wrong.
 *
 * <h2>Order of operations inside a tick, and why it is what it is</h2>
 * <ol>
 *   <li>Control rod drives step — mechanical motion and accumulator bookkeeping.</li>
 *   <li>Rod worth, then void fraction, at <b>last tick's pressure</b>.</li>
 *   <li>The reactivity balance is closed once, producing a single scalar rho.</li>
 *   <li>Point kinetics is sub-stepped across the tick <b>at that frozen rho</b>.</li>
 *   <li>Decay heat, then fuel and clad temperature.</li>
 *   <li>The pressure vessel steps <b>once</b>, producing next tick's pressure.</li>
 *   <li>Xenon, burnup, instruments.</li>
 *   <li>Overpressure wear on the pressure boundary, at the pressure step 6
 *       just produced — {@link BoundaryStress}.</li>
 * </ol>
 *
 * <p>That last step is the <b>only</b> thing in this model that happens to a
 * player without a player asking. It is damage, not protection: it accumulates
 * wear and eventually breaks a pipe. It does not warn, trip, relieve or
 * prevent, and it is the one place in the physics that draws a random number.
 *
 * <p><b>Pressure is deliberately held constant across the sub-stepped kinetics
 * and updated exactly once per tick. Do not "fix" this by moving the pressure
 * solve inside the sub-step loop.</b> Pressure raises saturation temperature,
 * which collapses voids, which adds positive reactivity, which raises power,
 * which makes more steam, which raises pressure. That loop is fast and
 * positive-feedback-capable ({@code SPEC.md} section 6.3), and the void and
 * pressure models carry tick-resolution transport lags — a recirculation transit
 * and a channel transit — that are physically meaningful at tick scale and
 * meaningless at 20-microsecond sub-step scale. Integrating the loop at sub-step
 * resolution against models that only have tick resolution manufactures an
 * oscillation that is a numerical artefact and not reactor behaviour. The
 * timescale separation is load bearing.
 *
 * <p>The nodal-shape refresh ({@code SPEC.md} section 1.3) is slower still: fuel
 * aggregates, effective beta, prompt lifetime and burnup are updated every
 * {@link CoreConfig#nodalSolveIntervalTicks} ticks, because flux <i>shape</i>
 * changes slowly while flux <i>level</i> changes fast.
 *
 * <h2>Fission power versus total power</h2>
 * {@code n} is fission power as a fraction of rated. Decay heat is a separate
 * additive fraction. Total thermal power is their sum, and it is total power that
 * boils water, heats fuel and makes void — a scrammed core is still a steam
 * source. Rated thermal power is a <i>total</i>, so a core in equilibrium at
 * rated sits at about 93.8% fission and 6.6% decay heat, not 100% and 6.6%. See
 * {@link #initialiseAtTotalPowerFraction}.
 *
 * <p>{@code n} is strictly a fission <i>rate</i>, and turning a rate into a power
 * takes the loaded fuel's recoverable energy per fission. That multiplication
 * happens in exactly two methods, {@link #getNeutronPowerFraction()} and
 * {@link #getDecayHeatFraction()}, which every thermal consumer inside and
 * outside this class reads through; the neutron instruments and the fission
 * product inventories deliberately see the unscaled rate instead. Read
 * {@link #getNeutronPowerFraction()} before moving any of it.
 *
 * <p>Not thread safe. One instance per reactor, stepped from the server thread.
 */
public final class ReactorCore {

    // ---------------------------------------------------------------
    // Control rod drive hardware [TTC 2.3, SPEC 3.3]
    // ---------------------------------------------------------------

    /** Notch spans between the 25 discrete positions. */
    public static final int NOTCH_SPANS = PhysicalConstants.ROD_NOTCH_POSITIONS - 1; // 24

    /** Travel of one notch, inches — active fuel height divided by the notch spans. */
    public static final double INCHES_PER_NOTCH = PressureVessel.ACTIVE_FUEL_HEIGHT_IN / NOTCH_SPANS;

    /** Seconds a powered drive takes to index one notch at the normal drive speed. */
    public static final double NORMAL_SECONDS_PER_NOTCH =
            INCHES_PER_NOTCH / PhysicalConstants.ROD_DRIVE_SPEED_IN_PER_SEC; // 2.083 s

    /** Full-stroke scram insertion time from a charged accumulator, seconds. */
    public static final double SCRAM_FULL_STROKE_SECONDS = 3.0;

    /**
     * Dome pressure above which reactor pressure alone can complete a scram
     * stroke after the accumulator is spent, psig.
     *
     * <p>Hardware capability, not a setpoint: the scram piston is driven by the
     * difference between the accumulator or reactor pressure below it and the
     * scram discharge volume above it. With the vessel at power there is plenty
     * of head to insert a rod without any stored charge at all, just more slowly.
     * A cold depressurised vessel has none, which is precisely why an uncharged
     * accumulator on a shut-down plant is a stuck rod.
     */
    public static final double SCRAM_PRESSURE_ASSIST_PSIG = 600.0;

    /** Fraction of scram speed available on reactor pressure alone. */
    public static final double PRESSURE_ASSIST_SPEED_FRACTION = 0.5;

    /**
     * Accumulator charge consumed per notch of scram travel. One full stroke
     * spends one full charge, so a charged accumulator buys exactly one scram —
     * {@code SPEC.md} section 3.3.
     */
    public static final double ACCUMULATOR_CHARGE_PER_NOTCH = 1.0 / NOTCH_SPANS;

    /**
     * Default accumulator recharge rate, fraction per second.
     *
     * <p>Derived from plant data rather than chosen: one CRD hydraulic pump of
     * {@link PhysicalConstants#CRD_PUMP_CAPACITY_GPM} gallons per minute refilling
     * {@link CoreConfig#controlRodCount} accumulators of
     * {@link PhysicalConstants#ACCUMULATOR_VOLUME_GAL} gallons each. That is the
     * pessimistic bound — every accumulator empty and charging at once — and it
     * works out at about 39 minutes to recover full scram capability after a full
     * scram. {@code SPEC.md} section 3.3 names this the main balance knob, so it
     * is settable per core; nothing in normal operation gates on it, and that is
     * the property to preserve if it is retuned.
     */
    public static final double DEFAULT_ACCUMULATOR_RECHARGE_PER_SECOND =
            PhysicalConstants.CRD_PUMP_CAPACITY_GPM
                    / (PhysicalConstants.CONTROL_RODS * PhysicalConstants.ACCUMULATOR_VOLUME_GAL)
                    / 60.0;

    // ---------------------------------------------------------------
    // Recirculation [SPEC 4.2]
    // ---------------------------------------------------------------

    /** Recirculation flow lag on acceleration, seconds. */
    public static final double FLOW_ACCELERATION_TIME_CONSTANT_S = 5.0;

    /**
     * Recirculation flow lag on deceleration, seconds. Longer than the
     * acceleration constant because the pump has a flywheel: coastdown is the
     * most recognisable behaviour in a loss-of-power event and it is what turns
     * an instant flow loss into a survivable flow decay.
     */
    public static final double FLOW_COASTDOWN_TIME_CONSTANT_S = 15.0;

    // ---------------------------------------------------------------
    // Natural circulation [SPEC 4.5]
    // ---------------------------------------------------------------

    /**
     * Natural circulation flow coefficient: core flow fraction at rated power
     * with no pump running. Buoyancy-driven flow in a heated loop scales with
     * the cube root of the heat input, so {@code W = K * P^(1/3)}.
     *
     * <p>Calibrated to the familiar point on a jet-pump BWR power/flow map —
     * the natural circulation line reaches roughly 30% flow near 55% power —
     * giving {@code K = 0.30 / 0.55^(1/3) ~= 0.366}. At 2% decay heat that is
     * about 10% flow: enough to keep a covered core cooled after a pump trip,
     * nowhere near enough to run the plant at full power without pumps. These
     * are gameplay calibration values anchored to the published map shape, not
     * a validated two-phase loop solution for any particular vessel.
     */
    public static final double NATURAL_CIRCULATION_COEFFICIENT = 0.366;

    /**
     * Collapsed level, instrument scale, at and above which the natural
     * circulation path is complete, inches. Buoyant flow needs liquid above the
     * shroud head and separator inlets to return down the downcomer.
     */
    public static final double NATURAL_CIRCULATION_FULL_LEVEL_IN = -60.0;

    /**
     * Collapsed level, instrument scale, below which the natural circulation
     * path is broken and only steam cooling remains, inches: 20 inches above
     * the top of active fuel.
     */
    public static final double NATURAL_CIRCULATION_LOST_LEVEL_IN =
            PhysicalConstants.TAF_ON_INSTRUMENT_SCALE_IN + 20.0;

    /** Game calibration: open containment lines carry this share of fuel release per rated flow. */
    public static final double BYPASS_CARRYOVER = 0.5;

    // ---------------------------------------------------------------
    // Instrument complement [TTC 3.2]
    // ---------------------------------------------------------------

    /** Source range monitor channels. */
    public static final int SOURCE_RANGE_CHANNELS = 4;

    /** Intermediate range monitor channels. */
    public static final int INTERMEDIATE_RANGE_CHANNELS = 8;

    /** Average power range monitor channels. */
    public static final int AVERAGE_POWER_RANGE_CHANNELS = 6;

    /** Lattice width used by {@link #defaultCoreLoading}, giving room for 748 assemblies. */
    public static final int DEFAULT_LATTICE_WIDTH = 31;

    // ---------------------------------------------------------------
    // Components
    // ---------------------------------------------------------------

    private final CoreConfig config;
    private final CoreLoading loading;
    private final NodalFluxSolver nodalFlux;

    private final PointKinetics kinetics;
    private final ReactivityBalance reactivity;
    private final RodWorth rodWorth;
    private final VoidModel voidModel;
    private final PressureVessel vessel;
    private final FuelThermal fuelThermal;
    private final DecayHeat decayHeat;
    private final Xenon xenon;
    private final NodalPoisons poisons;
    private final NitrogenSixteen nitrogen16 = new NitrogenSixteen();
    private final BoundaryStress boundary;
    private final dev.bwr.core.accident.SevereAccident severeAccident = new dev.bwr.core.accident.SevereAccident();
    private final dev.bwr.core.accident.ContainmentAtmosphere containment = new dev.bwr.core.accident.ContainmentAtmosphere();
    private double containmentBypassFlowFraction;

    private final SourceRangeMonitor[] sourceRangeMonitors;
    private final IntermediateRangeMonitor[] intermediateRangeMonitors;
    private final AveragePowerRangeMonitor[] averagePowerRangeMonitors;
    private final PeriodMeter[] sourceRangePeriodMeters;
    private final PeriodMeter[] intermediateRangePeriodMeters;
    private final PeriodMeter[] averagePowerRangePeriodMeters;

    // ---------------------------------------------------------------
    // Control rod drive state
    // ---------------------------------------------------------------

    private final int controlRodCount;
    private final int[] rodNotchIndex;
    private final int[] rodNotchDemand;
    private final double[] rodPositionNotches;
    private final boolean[] rodNormalMotionAvailable;
    private final boolean[] rodDemandKnown;
    private final double[] accumulatorCharge;

    private final dev.bwr.core.kinetics.RodLatchDrift rodLatchDrift;
    private boolean savedRodCommands;
    private final int[] restoredRodCommands; // -1: no pending network restore, 0/1: saved command state
    private boolean crdPowered = true;
    private boolean crdWaterSupplied = true;
    private boolean scramActive = false;
    private double accumulatorRechargePerSecond = DEFAULT_ACCUMULATOR_RECHARGE_PER_SECOND;

    // ---------------------------------------------------------------
    // Commanded actuator state
    // ---------------------------------------------------------------

    private double recirculationFlowFractionDemand = 1.0;
    private double coreFlowFraction = 1.0;
    private boolean naturalCirculationEnabled = true;
    /** The height of the vessel this core sits in; null for a bare core. See {@link #applyVesselBuild}. */
    private VesselBuild vesselBuild;
    private boolean domeFollowsBuild;
    private double lastNaturalCirculationFlowFraction;

    private double turbineSteamFlowKgPerS;
    private double bypassSteamFlowKgPerS;
    private double reliefSteamFlowKgPerS;

    private double feedwaterFlowKgPerS;
    private double feedwaterTemperatureC = PhysicalConstants.RATED_FEEDWATER_TEMPERATURE_C;
    private double injectionFlowKgPerS;
    private double coreSprayFlowKgPerS;

    /**
     * Leakage the caller has staged by hand, kept separate from the leakage the
     * overpressure damage model has caused so that the two add rather than
     * clobber one another.
     */
    private double manualLiquidLeakKgPerS;
    private double manualSteamLeakKgPerS;

    /** What the boundary breaks actually discharged on the last tick, kg/s. */
    private double lastBreakLiquidFlowKgPerS;
    private double lastBreakSteamFlowKgPerS;
    private double pendingShutdownCoolingMW;
    /** The reactor water cleanup loop: heat it takes net of its own regeneration, and the water it rejects, per tick. */
    private final dev.bwr.core.chemistry.CoolantChemistry chemistry = new dev.bwr.core.chemistry.CoolantChemistry();
    private double pendingCleanupHeatMW;
    private double pendingCleanupBlowdownKgPerS;
    private double lastCleanupBlowdownKgPerS;
    private double lastCleanupHeatMW;
    private double lastShutdownCoolingMW;

    private double boronInjectionPpmPerMinute;
    private double boronPpm;

    // ---------------------------------------------------------------
    // Bookkeeping
    // ---------------------------------------------------------------

    private double elapsedSeconds;
    private long tickCount;
    private double secondsSinceAggregateRefresh;
    /** Fuel wear: the seeded draw for leaking bundles, the gas they put in the coolant now, and what is in the vessel. */
    private final java.util.Random wearRandom = new java.util.Random(63L);
    private final double[] fuelGasBqPerS = new double[dev.bwr.core.offgas.NobleGas.COUNT];
    private final double[] fuelGasInVesselBq = new double[dev.bwr.core.offgas.NobleGas.COUNT];
    private int bundlesLeakedThisSession;
    private boolean burnupEnabled = true;

    /**
     * How the once-per-interval nodal refresh runs. Every solve's answer is the same in all
     * modes; what differs is the tick it is applied on and the thread that iterates.
     */
    public enum NodalRefresh {
        /** Solve and apply in the refresh tick, on the stepping thread. The default, and what the core tests run. */
        IMMEDIATE,
        /**
         * Assemble and iterate in the refresh tick, on the stepping thread, and apply
         * {@link #DEFERRED_NODAL_APPLY_TICKS} ticks later. Identical, bit for bit, to
         * {@link #DEFERRED_ASYNC}; it exists so that the two can be compared.
         */
        DEFERRED_INLINE,
        /**
         * Assemble in the refresh tick, iterate on {@link dev.bwr.core.nodal.FluxSolveExecutor},
         * apply {@link #DEFERRED_NODAL_APPLY_TICKS} ticks later, waiting then if the worker
         * has not finished. The tick of the apply never depends on the worker.
         */
        DEFERRED_ASYNC,
        /**
         * {@link #DEFERRED_ASYNC}, and each solve iterated a second time on the stepping thread; the apply counts
         * whether the pool's answer and that one are identical ({@link #getNodalRefreshChecks()}). For tests.
         */
        DEFERRED_ASYNC_CHECKED
    }

    /** Ticks between the start of a deferred nodal refresh and its apply (or the interval, if that is shorter). */
    public static final int DEFERRED_NODAL_APPLY_TICKS = 20;

    private NodalRefresh nodalRefresh = NodalRefresh.IMMEDIATE;
    private NodalFluxSolver.Deferred pendingNodal;
    private java.util.concurrent.CompletableFuture<Void> pendingNodalTask;
    private long pendingNodalApplyTick;
    private long pendingNodalWeightsRevision;
    private FluxSolution pendingNodalCheck;
    private long nodalChecks;
    private long nodalCheckMismatches;
    private long nodalBeginNanos;
    private long nodalWaitNanos;
    private double cachedAggregateBeta = Double.NaN;

    /**
     * Thermal power per unit fission rate, relative to the
     * {@value CoreLoading#EMPTY_CORE_HEAT_PER_FISSION_MEV} MeV the plant's rated
     * thermal power is quoted against. Exactly 1.0 for any core of ordinary
     * uranium fuel, which is every shipped default.
     *
     * <p>This is the one number that separates <i>fission rate</i> from
     * <i>thermal power</i> in this model, and it is cached rather than read
     * because it is a fission-rate-weighted average over the assemblies and so is
     * an output of the nodal solve, exactly like {@code beta_eff} and the prompt
     * lifetime beside it. {@link #refreshFuelAggregates()} refreshes all of them
     * together, once per {@link CoreConfig#nodalSolveIntervalTicks}; between
     * refreshes it is a frozen constant, which is what lets the tick multiply by
     * it without paying for a solve.
     */
    private double heatPerFissionScale = 1.0;

    // ---------------------------------------------------------------
    // Construction
    // ---------------------------------------------------------------

    /** A core with the default 748-assembly LEU loading. */
    public ReactorCore(CoreConfig config) {
        this(config, defaultCoreLoading(config, FuelType.LEU));
    }

    /**
     * <p>A newly constructed core is left at <b>hot shutdown</b>, and that is a
     * default rather than a claim about where a reactor starts. The constructor
     * has to leave every component in some self-consistent state, and every real
     * caller immediately says which one it wants: the harness and the acceptance
     * suite call {@link #initialiseHotShutdown()} or
     * {@link #initialiseAtTotalPowerFraction} because they are staging a plant
     * that is already running, and the mod calls {@link #initialiseCold()} on
     * formation and {@link #fromState} on a chunk load, either of which overwrites
     * all of this. Nothing is meant to read a core between construction and one of
     * those calls; if anything ever does, it is looking at a placeholder.
     *
     * @param config  tunables and core sizing; the reference is retained, so
     *                retuning it takes effect on the next tick
     * @param loading the fuel actually in the core. Supplies the aggregate
     *                k-infinity, effective beta, prompt lifetime and Doppler
     *                coefficient the kinetics runs on. {@code ReactorCore} never
     *                sees a fuel name.
     */
    public ReactorCore(CoreConfig config, CoreLoading loading) {
        if (config == null) {
            throw new IllegalArgumentException("config must not be null");
        }
        if (loading == null) {
            throw new IllegalArgumentException("loading must not be null");
        }
        this.config = config;
        this.loading = loading;
        this.controlRodCount = Math.max(1, config.controlRodCount);
        this.rodLatchDrift = new dev.bwr.core.kinetics.RodLatchDrift(controlRodCount);

        this.kinetics = new PointKinetics(config, delayedDataFor(loading.effectiveBeta()));
        this.reactivity = new ReactivityBalance(config);
        this.rodWorth = new RodWorth(config);
        this.voidModel = new VoidModel(config);
        this.vessel = new PressureVessel(config);
        this.fuelThermal = new FuelThermal(config);
        this.decayHeat = new DecayHeat();
        this.xenon = new Xenon();
        this.poisons = new NodalPoisons(xenon);
        this.boundary = new BoundaryStress();
        double sizeScale = config.ratedThermalMW > 0.0
                ? config.ratedThermalMW / PhysicalConstants.RATED_THERMAL_MW : 1.0;
        severeAccident.setSizeScale(sizeScale);
        containment.setSizeScale(sizeScale);

        this.rodNotchIndex = new int[controlRodCount];
        this.rodNotchDemand = new int[controlRodCount];
        this.rodPositionNotches = new double[controlRodCount];
        this.rodNormalMotionAvailable = new boolean[controlRodCount];
        Arrays.fill(rodNormalMotionAvailable,true);
        this.rodDemandKnown = new boolean[controlRodCount];
        this.restoredRodCommands = new int[controlRodCount];
        Arrays.fill(restoredRodCommands,-1);
        Arrays.fill(rodDemandKnown,true);
        this.accumulatorCharge = new double[controlRodCount];
        Arrays.fill(accumulatorCharge, 1.0);

        this.sourceRangeMonitors = new SourceRangeMonitor[SOURCE_RANGE_CHANNELS];
        this.sourceRangePeriodMeters = new PeriodMeter[SOURCE_RANGE_CHANNELS];
        for (int i = 0; i < SOURCE_RANGE_CHANNELS; i++) {
            sourceRangeMonitors[i] = new SourceRangeMonitor("SRM " + (char) ('A' + i), config);
            sourceRangePeriodMeters[i] =
                    new PeriodMeter("PERIOD SRM " + (char) ('A' + i), sourceRangeMonitors[i]);
        }
        this.intermediateRangeMonitors = new IntermediateRangeMonitor[INTERMEDIATE_RANGE_CHANNELS];
        this.intermediateRangePeriodMeters = new PeriodMeter[INTERMEDIATE_RANGE_CHANNELS];
        for (int i = 0; i < INTERMEDIATE_RANGE_CHANNELS; i++) {
            intermediateRangeMonitors[i] = new IntermediateRangeMonitor("IRM " + (char) ('A' + i));
            intermediateRangePeriodMeters[i] =
                    new PeriodMeter("PERIOD IRM " + (char) ('A' + i), intermediateRangeMonitors[i]);
        }
        this.averagePowerRangeMonitors = new AveragePowerRangeMonitor[AVERAGE_POWER_RANGE_CHANNELS];
        this.averagePowerRangePeriodMeters = new PeriodMeter[AVERAGE_POWER_RANGE_CHANNELS];
        for (int i = 0; i < AVERAGE_POWER_RANGE_CHANNELS; i++) {
            averagePowerRangeMonitors[i] = new AveragePowerRangeMonitor("APRM " + (i + 1));
            // A period meter on every power range channel, for the same reason
            // the source and intermediate ranges have one: above IRM range there
            // was no rate-of-change indication anywhere, which is the whole of
            // the operating band. See getAveragePowerRangePeriodMeter for why
            // the same instrument is the right one on a percent-of-rated channel.
            averagePowerRangePeriodMeters[i] =
                    new PeriodMeter("PERIOD APRM " + (i + 1), averagePowerRangeMonitors[i]);
        }

        // The spatial half of the neutronics ({@code SPEC.md} section 1.3).
        // Installed before the first aggregate refresh, because every aggregate
        // below is a fission-rate-weighted average and these are the weights.
        this.nodalFlux = new NodalFluxSolver(config, loading);
        loading.setPowerWeightSource(nodalFlux);
        nodalFlux.setPoisonField(poisons);
        installLprmLayout(dev.bwr.core.instrument.LprmLayout.defaultLayout(loading,nodalFlux.rodLatticeMap()));

        refreshFuelAggregates();
        this.feedwaterTemperatureC = PhysicalConstants.RATED_FEEDWATER_TEMPERATURE_C;
        applyFeedwaterTemperature();
        initialiseHotShutdown();
    }

    /**
     * A full core of fresh assemblies of one fuel type, loaded centre-outward
     * into a square lattice — a real core is a circle inscribed in that square
     * and the corners simply hold nothing ({@code CoreLoading} allows empty
     * positions for exactly this reason).
     */
    public static CoreLoading defaultCoreLoading(CoreConfig config, FuelType fuelType) {
        int width = DEFAULT_LATTICE_WIDTH;
        CoreLoading loading = new CoreLoading(width);
        int wanted = Math.min(config.assemblyCount, width * width);

        Integer[] order = new Integer[width * width];
        for (int i = 0; i < order.length; i++) {
            order[i] = i;
        }
        double centre = (width - 1) / 2.0;
        Arrays.sort(order, (a, b) -> Double.compare(
                radiusSquared(a, width, centre), radiusSquared(b, width, centre)));
        for (int i = 0; i < wanted; i++) {
            loading.load(order[i], new FuelAssembly(fuelType));
        }
        return loading;
    }

    private static double radiusSquared(int index, int width, double centre) {
        double x = (index % width) - centre;
        double y = (index / width) - centre;
        return x * x + y * y;
    }

    // ---------------------------------------------------------------
    // Initialisation
    // ---------------------------------------------------------------

    /**
     * Hot shutdown: rated dome pressure, every rod fully inserted, accumulators
     * charged, no irradiation history, and the neutron flux at the source-driven
     * subcritical equilibrium {@code n = Lambda*S/|rho|}.
     *
     * <p>That last part is what puts a finite count rate on the source range
     * monitors before the first rod moves, and it is the starting condition an
     * approach to critical is run from.
     *
     * <p><b>This is a state an operator achieves, not a state a plant is in.</b>
     * A vessel at 1025 psig is holding 190 GJ that something had to put there, so
     * this is the right starting point for a scenario that begins with the plant
     * already hot — the acceptance suite and {@code TransientHarness} both want
     * exactly that, and get it — and the wrong one for a reactor that has just
     * been built. Use {@link #initialiseCold()} for that.
     */
    public void initialiseHotShutdown() {
        vessel.initialiseToNormalLevel();
        initialiseShutdownAtVesselConditions();
    }

    /**
     * Cold shutdown: atmospheric dome pressure, water and fuel at the boiling
     * point for it, every rod fully inserted, accumulators charged, no irradiation
     * history — a reactor as it comes out of the shipyard, before anybody has
     * heated it.
     *
     * <p>Identical to {@link #initialiseHotShutdown()} in every respect except
     * where the vessel is put, which is the only difference there should be
     * between the two: both are shut-down plants with a full complement of charged
     * accumulators, an empty fission product inventory and the flux sitting at the
     * source-driven subcritical equilibrium. See
     * {@link PressureVessel#initialiseCold()} for what "cold" can and cannot mean
     * in a vessel model whose temperature <i>is</i> its pressure, and for why the
     * water stands 127 in below where it will sit once the plant is hot.
     *
     * <p><b>Nothing here heats the plant, and nothing may be added that does.</b>
     * The heat-up is the player's to run, with the actuators that already exist:
     * withdraw rods until the core is critical, hold the turbine, bypass and
     * relief valves shut, and the pressure capacity term in
     * {@link PressureVessel#step} turns core power into dome pressure at exactly
     * the rate the inventory's sensible heat allows. An automatic warm-up would be
     * the model deciding on the player's behalf what condition the plant ought to
     * be in, which is the one thing this codebase does not do.
     *
     * <h2>What a freshly built plant therefore reads</h2>
     * 0 psig, 99 degC, no power, no decay heat, no pressure rise, and — on a
     * vessel with no fuel in it — a reactivity of many dollars negative, because
     * an empty lattice has no k-infinity to be reactive with. Those are all
     * measurements of a plant in which nothing has happened yet, which is the
     * point: the first playtest formed an unfuelled core and found it at 1025 psig
     * and 287 degC, hot standby with no candidate heat source anywhere in the
     * model, because formation ran the hot initialiser.
     *
     * <p>The recirculation pumps are left on their low-speed detent exactly as
     * hot shutdown leaves them, and that is a deliberate choice rather than a
     * copied line. Real BWR practice is to run recirculation in slow speed
     * <i>through</i> the startup, and this model has a stronger reason:
     * {@code SPEC.md} section 4.5 defers natural circulation, so
     * {@link VoidModel#MINIMUM_FLOW_FRACTION} — one per cent of rated — is all a
     * core with its pumps stopped gets, and one per cent of flow against any real
     * power drives quality to one and void to its ceiling. Handing a player a
     * plant parked in the least physical corner of the flow model would be a trap
     * with no exit; the low-speed detent is both the real lineup and out of it.
     */
    public void initialiseCold() {
        vessel.initialiseCold();
        initialiseShutdownAtVesselConditions();
    }

    /**
     * Everything a shut-down plant is, given a vessel that has already been put
     * where it belongs. Shared by {@link #initialiseHotShutdown()} and
     * {@link #initialiseCold()} so the two cannot drift apart: the difference
     * between a hot plant and a cold one is the dome pressure and the water
     * standing in the vessel, and nothing else about a shut-down reactor has any
     * business differing between them.
     */
    private void initialiseShutdownAtVesselConditions() {
        Arrays.fill(rodNotchIndex, RodWorth.NOTCH_INDEX_FULLY_INSERTED);
        Arrays.fill(rodNotchDemand, RodWorth.NOTCH_INDEX_FULLY_INSERTED);
        syncPhysicalRodPositions();
        Arrays.fill(accumulatorCharge, 1.0);
        scramActive = false;

        double pressurePsig = vessel.getPressurePsig();
        double saturationC = Saturation.temperatureCelsiusFromPsig(pressurePsig);

        decayHeat.clearInventory();
        poisons.clear();
        boronPpm = 0.0;
        fuelThermal.initialiseToSteadyState(0.0, pressurePsig);
        fuelThermal.restoreTemperatures(saturationC, saturationC);
        // The fuel damage record is history too, and this method is describing a
        // plant that has none — the decay heat inventory, the xenon and the
        // pressure boundary's accumulated wear are all cleared within a few lines
        // of here for exactly the same reason.
        //
        // It has to be cleared explicitly because peak clad and peak fuel
        // temperature are monotonic and initialiseToSteadyState above can only
        // raise them. So a core initialised twice kept the hotter of the two
        // conditions: constructed at hot shutdown and then initialised cold, it
        // sat at 99 degC reporting a peak clad temperature of 287.44 — the rated
        // saturation temperature, on a vessel that had never been within 900 psi
        // of rated pressure. That is the same 287 degC the first in-world playtest
        // found on the panel of an unfuelled core, arriving by a second route, and
        // fixing only the vessel would have left it there.
        //
        // Bit-identical for every existing caller. All three of them — this
        // class's own constructor, TransientHarness.shutdownCore() and the mod's
        // formation path — call an initialiser on a core built moments earlier,
        // whose record is pristine anyway, and at zero power the two temperatures
        // written here are the same doubles initialiseToSteadyState just derived
        // from the same pressure.
        fuelThermal.restoreDamageState(saturationC, saturationC, 0.0, 0.0);

        recirculationFlowFractionDemand = PhysicalConstants.RECIRC_LOW_SPEED_FRACTION;
        coreFlowFraction = PhysicalConstants.RECIRC_LOW_SPEED_FRACTION;
        voidModel.initialiseToSteadyState(0.0, coreFlowFraction, pressurePsig);

        turbineSteamFlowKgPerS = 0.0;
        bypassSteamFlowKgPerS = 0.0;
        reliefSteamFlowKgPerS = 0.0;
        feedwaterFlowKgPerS = 0.0;
        injectionFlowKgPerS = 0.0;
        coreSprayFlowKgPerS = 0.0;
        boronInjectionPpmPerMinute = 0.0;
        manualLiquidLeakKgPerS = 0.0;
        manualSteamLeakKgPerS = 0.0;
        lastBreakLiquidFlowKgPerS = 0.0;
        lastBreakSteamFlowKgPerS = 0.0;
        vessel.setLiquidLeakKgPerS(0.0);
        vessel.setSteamLeakKgPerS(0.0);
        boundary.reset();
        chemistry.reset(vessel.getLiquidMassKg());
        pendingCleanupHeatMW = 0.0;
        pendingCleanupBlowdownKgPerS = 0.0;
        lastCleanupBlowdownKgPerS = 0.0;

        refreshNodalShape();
        double rho = closeReactivityBalance();
        // Math.min(NaN, x) is NaN, and initialiseSubcritical throws on one. This
        // method runs on the mod's multiblock formation path, where an exception
        // means a vessel that will not weld rather than a plant that reads oddly,
        // so a non-finite balance is floored to the same negligible negative
        // reactivity a zero balance would be. Bit-identical for every finite rho,
        // which is every rho a real core produces — the only routes to NaN here
        // are a datapack or a config with a NaN in it, and refusing to build the
        // reactor is the worst of the available answers to that.
        double subcriticalRho = Double.isFinite(rho) ? Math.min(rho, -1.0e-9) : -1.0e-9;
        kinetics.initialiseSubcritical(subcriticalRho);

        elapsedSeconds = 0.0;
        tickCount = 0L;
        secondsSinceAggregateRefresh = 0.0;
        commissionShutdownLprms();
        settleInstruments();
    }

    /**
     * Steady state at a given <b>total</b> thermal power, fission plus decay heat.
     *
     * <p>Rated thermal power is a total, so this splits the requested figure
     * between fission and a saturated decay heat inventory rather than stacking
     * 6.6% of decay heat on top of 100% of fission. Void, fuel temperature,
     * xenon and vessel inventory are all put at their equilibria for that point,
     * turbine steam flow and feedwater are set to the flow the core actually
     * boils, and a rod pattern is searched for that brings net reactivity to
     * approximately zero.
     *
     * <p>Approximately, not exactly: rods are notched, so the achievable
     * reactivities are quantised at roughly a cent apiece and the core is left
     * within one rod-notch of critical. A real plant has the same problem and
     * answers it the same way, by trimming.
     *
     * <p>The figure asked for is <b>thermal</b> power, so on fuel that does not
     * release {@value CoreLoading#EMPTY_CORE_HEAT_PER_FISSION_MEV} MeV per fission
     * the fission rate this settles at is not the same number. Dividing by
     * {@link #getHeatPerFissionScaleFactor()} is what makes "rated" mean rated
     * megawatts rather than rated fissions: a core of plutonium fuel reaches the
     * same 3579 MW at about 4% less flux, and its APRMs say so.
     *
     * @param totalPowerFractionOfRated total core thermal power, fraction of rated
     */
    public void initialiseAtTotalPowerFraction(double totalPowerFractionOfRated) {
        double total = Math.max(0.0, totalPowerFractionOfRated);
        // The requested figure is thermal; the kinetics, the decay heat inventory
        // and the xenon inventory all want the fission rate that produces it.
        double heatScale = (heatPerFissionScale > 0.0 && Double.isFinite(heatPerFissionScale))
                ? heatPerFissionScale : 1.0;
        double fission = total / heatScale / (1.0 + DecayHeat.SATURATED_FRACTION_OF_RATED);

        scramActive = false;
        Arrays.fill(accumulatorCharge, 1.0);
        syncPhysicalRodPositions();

        vessel.initialiseToNormalLevel();
        double pressurePsig = vessel.getPressurePsig();

        decayHeat.setToSaturatedInventory(fission);
        poisons.setToEquilibrium(fission);
        nitrogen16.clear();
        boronPpm = 0.0;

        recirculationFlowFractionDemand = 1.0;
        coreFlowFraction = 1.0;
        voidModel.initialiseToSteadyState(total, coreFlowFraction, pressurePsig);
        fuelThermal.initialiseToSteadyState(total, pressurePsig);

        // Steady state boils exactly what feedwater puts in, so the two flows are
        // equal and the balance closes on the vapour enthalpy rise from feedwater.
        double psia = Saturation.psiaFromPsig(pressurePsig);
        double enthalpyRise = Saturation.vapourEnthalpyKJPerKg(psia)
                - Saturation.subcooledLiquidEnthalpyKJPerKg(feedwaterTemperatureC);
        double steamFlow = (enthalpyRise > 0.0)
                ? total * config.ratedThermalMW * 1000.0 / enthalpyRise : 0.0;
        turbineSteamFlowKgPerS = steamFlow;
        bypassSteamFlowKgPerS = 0.0;
        reliefSteamFlowKgPerS = 0.0;
        feedwaterFlowKgPerS = steamFlow;
        injectionFlowKgPerS = 0.0;
        coreSprayFlowKgPerS = 0.0;
        boronInjectionPpmPerMinute = 0.0;
        manualLiquidLeakKgPerS = 0.0;
        manualSteamLeakKgPerS = 0.0;
        lastBreakLiquidFlowKgPerS = 0.0;
        lastBreakSteamFlowKgPerS = 0.0;
        vessel.setLiquidLeakKgPerS(0.0);
        vessel.setSteamLeakKgPerS(0.0);
        boundary.reset();
        chemistry.reset(vessel.getLiquidMassKg());
        pendingCleanupHeatMW = 0.0;
        pendingCleanupBlowdownKgPerS = 0.0;
        lastCleanupBlowdownKgPerS = 0.0;
        applyFeedwaterTemperature();

        // Two passes over the shape and the rod pattern. Solve the flux for the
        // rods as they stand, trim the rods against the aggregates that fall out
        // of it, then re-solve because the rods just moved. The second correction
        // is small — a rod pattern change of a notch or two barely shifts a
        // fission-rate-weighted average — so two passes settles it and iterating
        // to a fixed point would buy nothing.
        refreshNodalShape();
        positionRodsForReactivity(0.0);
        refreshNodalShape();
        positionRodsForReactivity(0.0);
        // A third solve, with no rod movement after it, so that the shape the
        // core is left holding belongs to the rod pattern the core is left in.
        // Every pass above ends by moving rods, which leaves the per-rod flux
        // weights one pass stale — and per-rod weights are not a detail that
        // averages out, because the pattern is uniform-plus-a-few-withdrawn and
        // the worth of that pattern is the worth of exactly those few rods. A
        // core restored from a snapshot re-solves at the final pattern, so
        // without this an initialised core and a reloaded one holding the same
        // rods disagree about reactivity by about 1e-5 dk/k, and drift apart
        // from there.
        //
        // It costs the last fraction of a notch of trim: the balance is closed
        // below against weights the rod search did not see, so the core comes up
        // a fifth of a notch off critical instead of a hundredth. The method
        // contract already promises only "within one rod-notch of critical", and
        // a self-consistent shape is worth more than that fifth of a notch.
        refreshNodalShape();
        Arrays.fill(rodNotchDemand, 0);
        System.arraycopy(rodNotchIndex, 0, rodNotchDemand, 0, controlRodCount);

        closeReactivityBalance();
        kinetics.initialiseToEquilibrium(fission);

        elapsedSeconds = 0.0;
        tickCount = 0L;
        secondsSinceAggregateRefresh = 0.0;
        calibrateLprmReference();
        settleInstruments();
    }

    /**
     * Search for the rod pattern whose worth brings net reactivity closest to a
     * target, and apply it.
     *
     * <p>Every other term in the balance is taken as it currently stands, so this
     * must be called after the void, fuel temperature and xenon states are set.
     * The pattern is uniform at some notch with a number of rods one notch
     * further out — which is a rod pattern, and is how notched drives produce a
     * fractional-notch answer.
     *
     * @param targetDkOverK net reactivity wanted, dk/k. Zero for critical.
     * @return the net reactivity actually achieved, dk/k
     */
    public double positionRodsForReactivity(double targetDkOverK) {
        double withoutRods = reactivityWithRodWorth(0.0);
        double neededRodWorth = targetDkOverK - withoutRods;

        int[] pattern = new int[controlRodCount];
        int uniform = RodWorth.NOTCH_INDEX_FULLY_INSERTED;
        for (int k = RodWorth.NOTCH_INDEX_FULLY_INSERTED; k <= RodWorth.NOTCH_INDEX_FULLY_WITHDRAWN; k++) {
            Arrays.fill(pattern, k);
            if (rodWorth.totalInsertedWorthDkOverK(pattern) <= neededRodWorth) {
                uniform = k;
            } else {
                break;
            }
        }

        Arrays.fill(pattern, uniform);
        double bestError = Math.abs(rodWorth.totalInsertedWorthDkOverK(pattern) - neededRodWorth);
        int bestWithdrawn = 0;
        if (uniform < RodWorth.NOTCH_INDEX_FULLY_WITHDRAWN) {
            for (int r = 0; r < controlRodCount; r++) {
                pattern[r] = uniform + 1;
                double error = Math.abs(rodWorth.totalInsertedWorthDkOverK(pattern) - neededRodWorth);
                if (error < bestError) {
                    bestError = error;
                    bestWithdrawn = r + 1;
                } else {
                    break;
                }
            }
        }

        Arrays.fill(pattern, uniform);
        for (int r = 0; r < bestWithdrawn; r++) {
            pattern[r] = uniform + 1;
        }
        System.arraycopy(pattern, 0, rodNotchIndex, 0, controlRodCount);
        System.arraycopy(pattern, 0, rodNotchDemand, 0, controlRodCount);
        syncPhysicalRodPositions();
        return closeReactivityBalance();
    }

    /** Net reactivity the balance would report with a given total rod worth, dk/k. */
    private double reactivityWithRodWorth(double rodWorthDkOverK) {
        reactivity.setRodWorthDkOverK(rodWorthDkOverK);
        reactivity.setVoidFraction(voidModel.getCoreAverageVoidFraction());
        reactivity.setFuelTemperatureC(fuelThermal.getFuelTemperatureC());
        reactivity.setXenonConcentration(poisons.xenonFractionForBalance());
        reactivity.setSamariumConcentration(poisons.samariumFractionOfEquilibrium());
        reactivity.setPressurePsig(vessel.getPressurePsig());
        reactivity.setBoronPpm(boronPpm);
        return reactivity.update();
    }

    private double closeReactivityBalance() {
        return reactivityWithRodWorth(rodWorth.totalInsertedWorthDkOverK(rodPositionNotches));
    }

    // ---------------------------------------------------------------
    // The tick
    // ---------------------------------------------------------------

    /** Advance the whole model one game tick, {@link CoreConfig#tickSeconds}. */
    public void step() {
        step(config.tickSeconds);
    }

    /**
     * Advance the whole model by an arbitrary interval. Callers in the mod should
     * use {@link #step()}; this exists for the standalone harness and for tests
     * that want a coarser or finer clock.
     *
     * @param dtSeconds interval, seconds; non-positive is a no-op
     */
    public void step(double dtSeconds) {
        if (!(dtSeconds > 0.0) || !Double.isFinite(dtSeconds)) {
            return;
        }
        nodalBeginNanos = 0L;
        nodalWaitNanos = 0L;

        // --- 1. Hardware. Rod drives move, accumulators drain or recharge, the
        //        recirculation loop answers its demand through the pump lag.
        stepControlRodDrives(dtSeconds);
        stepRecirculationFlow(dtSeconds);
        stepBoronInjection(dtSeconds);

        // --- 2. Void fraction, computed at LAST tick's pressure and last tick's
        //        power. Together with step 6 this is the timescale separation the
        //        class comment insists on.
        double previousTotalPower = getTotalPowerFractionOfRated();
        if (vesselBuild != null) {
            voidModel.setSubcoolingAdjustmentKJPerKg(carryunderSubcoolingAdjustmentKJPerKg(previousTotalPower));
        }
        voidModel.update(previousTotalPower, coreFlowFraction, vessel.getPressurePsig(), dtSeconds);

        // --- 3. Close the reactivity balance once. One scalar rho for this tick.
        double rho = closeReactivityBalance();

        // --- 4. Point kinetics, sub-stepped internally at that frozen rho.
        //        PointKinetics sub-divides further on its own if the implicit
        //        denominator says the step is under-resolved, which only happens
        //        above prompt critical.
        kinetics.setInstalledSourcePerSecond(loading.installedSourcePerSecond());
        double fissionPower = kinetics.step(rho, dtSeconds);
        // Only fission flux irradiates targets; decay heat and source-only empty cores do not.
        if (loading.loadedAssemblyCount() > 0 && loading.insertCount() > 0) {
            var solution = nodalFlux.lastSolution();
            double referenceFlux = 0;
            int fuelCount = 0;
            if (solution != null) for (int i = 0; i < loading.positionCount(); i++) {
                if (loading.assemblyAt(i) != null) { referenceFlux += solution.assemblyFlux(i); fuelCount++; }
            }
            referenceFlux = fuelCount > 0 ? referenceFlux / fuelCount : 0;
            if (referenceFlux > 0) for (int i = 0; i < loading.positionCount(); i++) {
                var insert = loading.insertAt(i);
                if (insert != null) insert.irradiate(fissionPower * solution.assemblyFlux(i) / referenceFlux, dtSeconds);
            }
        }

        // --- 5. Decay heat from fission power alone (feeding total power back
        //        into it would make the inventory chase itself), then the fuel
        //        and clad nodes, which see both.
        //
        //        DecayHeat is handed the raw fission rate, not the scaled heat:
        //        its correlation is a fraction of the operating fission power and
        //        its inventory is a fission product inventory. The scale factor
        //        goes on afterwards, once, on the way out — see
        //        getNeutronPowerFraction() for why this is the only place fission
        //        rate becomes thermal power.
        double decayFraction = decayHeat.step(fissionPower, dtSeconds);
        double heatScale = heatPerFissionScale;
        double fissionHeatFraction = fissionPower * heatScale;
        double decayHeatFraction = decayFraction * heatScale;
        // Fuel that has slumped out of its channels takes its heat with it: the
        // lumped fuel node only heats with the share still in the core region,
        // and the debris carries the rest (SevereAccident below). With an
        // intact core this is exactly 1 and nothing changes.
        double inCoreFraction = Math.max(0.0, 1.0 - severeAccident.getRelocatedFraction());
        fuelThermal.setCoveredFuelFraction(vessel.getCoveredFuelFraction());
        fuelThermal.setSteamCoolingFlowKgPerS(vessel.getSteamGenerationKgPerS());
        fuelThermal.setSteamSupplyKgPerS(Math.max(0.0, vessel.getSteamGenerationKgPerS())
                + fuelThermal.getSprayEvaporationKgPerS());
        fuelThermal.setCoreSprayFlowKgPerS(coreSprayFlowKgPerS);
        double hydrogenBeforeKg = fuelThermal.getHydrogenGeneratedKg();
        fuelThermal.step(fissionHeatFraction * inCoreFraction, decayHeatFraction * inCoreFraction,
                vessel.getPressurePsig(), dtSeconds);

        // --- 5b. Severe accident progression past oxidation (SPEC 8.1 stages 4-7)
        //         and the containment atmosphere it fills (SPEC 8.3). Water on
        //         the drywell floor is what last tick's breaks discharged.
        severeAccident.step(fuelThermal.getFuelTemperatureC(), fuelThermal.getCladTemperatureC(),
                fuelThermal.getFuelHeatCapacityMJPerC(),
                decayHeatFraction * config.ratedThermalMW,
                vessel.getPressurePsig(), vessel.getCollapsedLevelIn(),
                vessel.getUncoveredFuelFraction(),
                lastBreakLiquidFlowKgPerS + manualLiquidLeakKgPerS, dtSeconds);
        fuelThermal.removeFuelEnergyMJ(severeAccident.getFuelEnergyToRemoveMJ());
        double hydrogenToContainmentKg = Math.max(0.0, fuelThermal.getHydrogenGeneratedKg() - hydrogenBeforeKg);
        double released = severeAccident.getLastReleasedFraction();
        double bypassShare = boundary.isInterfacingSystemsLoca() ? 1.0 : severeAccident.getStage().number()
                >= dev.bwr.core.accident.SevereAccident.Stage.CLADDING_FAILURE.number()
                && containment.getLeakArea() < 1.0
                ? Math.min(1.0, BYPASS_CARRYOVER * containmentBypassFlowFraction) : 0.0;
        double bypassed = released * bypassShare;
        containment.releaseDirectToEnvironment(bypassed);
        containment.step(hydrogenToContainmentKg / dtSeconds + severeAccident.getConcreteHydrogenKgPerS(),
                severeAccident.getConcreteGasMolPerS(), released - bypassed, dtSeconds);
        if (severeAccident.isBasematFailed()) {
            containment.failByMeltThrough();
        }

        // --- 6. Pressure and inventory, ONCE per tick. This is what produces the
        //        pressure the next tick's void solve will see.
        //
        //        Breaks in the pressure boundary are applied here, at the start
        //        of the vessel solve, using the damage state as it stood at the
        //        end of the last tick. A component that fails in step 8 below
        //        therefore starts discharging on the following tick, which is
        //        50 ms of latency and keeps the vessel solve consistent with the
        //        boundary state it was handed.
        double totalPower = fissionHeatFraction + decayHeatFraction;
        vessel.setFeedwaterFlowKgPerS(feedwaterFlowKgPerS * boundary.feedwaterDeliveredFraction());

        // Core spray is liquid makeup only for the part of it that survives the
        // trip past the fuel. FuelThermal has just told us how much of it boiled
        // off cooling the clad, and that steam has already been handed back as
        // reactant for the zirconium reaction — crediting the same kilograms to
        // the vessel as liquid would count them twice. Above a few hundred
        // degrees of clad superheat the evaporated fraction is essentially 1.0,
        // so without the deduction a 200 kg/s spray onto a dry core refloods the
        // vessel at 12 tonnes a minute of water that has already been spent, and
        // the core re-covers on inventory that does not exist.
        double sprayEvaporationKgPerS = fuelThermal.getSprayEvaporationKgPerS();
        vessel.setInjectionFlowKgPerS(Math.max(0.0,
                injectionFlowKgPerS + coreSprayFlowKgPerS - sprayEvaporationKgPerS));
        // The spray that boiled on the clad did not vanish: it is steam in the dome (the zirconium reaction's share of it is
        // taken out again below as a steam sink).
        vessel.setSteamSourceKgPerS(sprayEvaporationKgPerS);
        // The spray that survived the trip past the fuel is water at the spray's own temperature, not the injection's.
        double injectionEnthalpyBefore = vessel.getInjectionEnthalpyKJPerKg();
        double sprayLiquidKgPerS = Math.max(0.0, coreSprayFlowKgPerS - sprayEvaporationKgPerS);
        double liquidInKgPerS = vessel.getInjectionFlowKgPerS();
        if (sprayLiquidKgPerS > 0.0 && liquidInKgPerS > 0.0) {
            double sprayEnthalpy = Saturation.subcooledLiquidEnthalpyKJPerKg(fuelThermal.getSprayTemperatureC());
            vessel.setInjectionEnthalpyKJPerKg(
                    (injectionFlowKgPerS * injectionEnthalpyBefore + sprayLiquidKgPerS * sprayEnthalpy) / liquidInKgPerS);
        }
        if (boundary.hasFailed() || severeAccident.isLowerHeadFailed()) {
            boundary.initialiseRuptureVolume(vessel.getOccupiedVolumeM3());
        }
        vessel.setBoundaryOpenings(activeVesselOpenings(), boundary.getRuptureVolumeM3());
        // Water the cleanup loop rejects leaves as saturated liquid, like any other liquid sink; it is not water on the
        // drywell floor, so the severe-accident floor term above does not see it.
        lastCleanupBlowdownKgPerS = pendingCleanupBlowdownKgPerS;
        lastCleanupHeatMW = pendingCleanupHeatMW;
        pendingCleanupBlowdownKgPerS = 0.0;
        pendingCleanupHeatMW = 0.0;
        vessel.setLiquidLeakKgPerS(manualLiquidLeakKgPerS + lastCleanupBlowdownKgPerS);
        // Steam the zirconium-water reaction eats never reaches a valve, but it
        // does leave the steam space, so it belongs with the other sinks. The
        // reaction is limited by the steam available to it (FuelThermal caps its
        // rate on setSteamSupplyKgPerS), and a limit that consumes nothing is not
        // a limit: without this the model lets a runaway oxidation burn steam it
        // never removes from the vessel.
        vessel.setSteamLeakKgPerS(manualSteamLeakKgPerS
                + fuelThermal.getSteamConsumptionKgPerS());
        // The vessel is fed the heat SOURCES, not the clad-to-coolant conduction
        // path — that decoupling is deliberate. The zirconium-water reaction is a
        // third source alongside fission and decay heat, and at 1800 degC it is
        // the largest of the three (roughly 400 MW against 50 MW of decay heat).
        // FuelThermal deposits it in the clad node and nowhere else, so until it
        // is added here the biggest heat source in a severe accident boils no
        // water, raises no pressure and drains no inventory.
        // Relocated fuel's decay heat reaches the water only as fast as the debris
        // bed gives it up; corium outside the vessel heats the floor, not the vessel.
        lastShutdownCoolingMW = pendingShutdownCoolingMW;
        pendingShutdownCoolingMW = 0.0;
        vessel.setShutdownCoolingMW(lastShutdownCoolingMW + lastCleanupHeatMW);
        // The part of the fuel that is out of the water does not boil it: its heat is stored in the fuel (FuelThermal, which
        // heats adiabatically) and reaches the vessel only as what the passing steam carries off.
        double coveredShare = Math.max(0.0, Math.min(1.0, vessel.getCoveredFuelFraction()));
        vessel.step(totalPower * config.ratedThermalMW * inCoreFraction * coveredShare
                        + fuelThermal.getSteamCoolingHeatMW()
                        + fuelThermal.getZirconiumReactionPowerMW()
                        + severeAccident.getDebrisHeatToVesselMW(),
                voidModel.getCoreAverageVoidFraction(),
                turbineSteamFlowKgPerS,
                bypassSteamFlowKgPerS,
                reliefSteamFlowKgPerS,
                dtSeconds);
        vessel.setInjectionEnthalpyKJPerKg(injectionEnthalpyBefore);
        vessel.setSteamSourceKgPerS(0.0);

        lastBreakLiquidFlowKgPerS = vessel.getBoundaryLiquidFlowKgPerS();
        lastBreakSteamFlowKgPerS = vessel.getBoundarySteamFlowKgPerS();
        vessel.setShutdownCoolingMW(0.0);
        // Coolant chemistry: what feedwater, the condenser and corrosion add, and what cleanup took out (the loop acts
        // on it directly). Conductivity above the action level wears the pipe a little; nothing acts on the plant.
        chemistry.step(vessel.getLiquidMassKg(), getDeliveredFeedwaterFlowKgPerS(),
                turbineSteamFlowKgPerS + bypassSteamFlowKgPerS, fissionHeatFraction, dtSeconds);
        boundary.addCorrosionStress(chemistry.lastStructuralWearIncrement());
        for (dev.bwr.core.offgas.NobleGas g : dev.bwr.core.offgas.NobleGas.ALL) {
            int gi = g.ordinal();
            fuelGasInVesselBq[gi] = fuelGasInVesselBq[gi] * Math.exp(-g.lambda() * dtSeconds) + fuelGasBqPerS[gi] * dtSeconds;
        }

        // --- 7. Slow states and instruments. Both take the RAW fission rate:
        //        xenon is bred per fission and a fission chamber measures flux, so
        //        neither has any business seeing how much energy each fission
        //        happened to release. Burnup does — MWd/tonne is an energy — so
        //        the aggregate refresh gets the scaled total.
        poisons.tick(fissionPower, dtSeconds, nodalFlux.lastSolution());
        nitrogen16.record(fissionPower, getCommandedSteamFlowKgPerS() / NitrogenSixteen.RATED_STEAM_FLOW_KG_PER_S,
                vessel.getPressurePsig() + 14.7, dtSeconds);
        stepAggregateRefresh(totalPower, dtSeconds);
        stepInstruments(fissionPower, dtSeconds);

        // --- 8. Overpressure wear, against the pressure this tick just produced.
        //        The only automatic consequence in the plant, and the only place
        //        anything is drawn at random. It accumulates damage; it does not
        //        warn, trip or relieve, and it never touches a valve.
        boundary.setIrradiatedFuelPresent(
                decayHeat.getFractionOfRated() > 0.0 || loading.averageBurnupMwdPerTonne() > 0.0);
        boundary.recordCoolantDrop(vessel.getCooldownRateCPerHour() * dtSeconds / 3600.0, dtSeconds);
        boundary.step(vessel.getPressurePsig(), dtSeconds);

        elapsedSeconds += dtSeconds;
        tickCount++;
    }

    /** Commands remain discrete; absorbers move continuously between notch latches. */
    private void stepControlRodDrives(double dtSeconds) {
        // A saved command is only pending until the network reconnects before the first step.
        Arrays.fill(restoredRodCommands,-1);
        boolean pressureAssist = vessel.getPressurePsig() >= SCRAM_PRESSURE_ASSIST_PSIG;
        for (int r = 0; r < controlRodCount; r++) {
            double previous = rodPositionNotches[r];
            int target = scramActive ? 0 : rodNotchDemand[r];
            double travel = 0.0;
            if (scramActive) {
                double rate = NOTCH_SPANS / SCRAM_FULL_STROKE_SECONDS;
                double powered = Math.min(previous, Math.min(rate * dtSeconds,
                        accumulatorCharge[r] / ACCUMULATOR_CHARGE_PER_NOTCH));
                accumulatorCharge[r] = Math.max(0,
                        accumulatorCharge[r] - powered * ACCUMULATOR_CHARGE_PER_NOTCH);
                if (accumulatorCharge[r] < 1e-12) {
                    accumulatorCharge[r] = 0;
                }
                travel = powered;
                if (pressureAssist) {
                    travel += rate * PRESSURE_ASSIST_SPEED_FRACTION
                            * Math.max(0, dtSeconds - powered / rate);
                }
            } else if (crdPowered && crdWaterSupplied && rodNormalMotionAvailable[r] && rodDemandKnown[r]) {
                travel = dtSeconds / NORMAL_SECONDS_PER_NOTCH;
            }
            double next = previous + Math.copySign(Math.min(Math.abs(target - previous), travel),
                    target - previous);
            if (Math.abs(next - target) < 1e-12) {
                next = target;
            }
            boolean driven = travel > 0 && previous != target;
            if (next == target && !scramActive) rodDemandKnown[r] = false;
            double loose = rodLatchDrift.advance(r, next, driven, scramActive,
                    config.rodColletFailureHazardPerSecond, config.rodDriftNotchesPerSecond, dtSeconds);
            if (loose != next) rodDemandKnown[r] = false;
            next = loose;
            rodPositionNotches[r] = next;
            // The panel retains the last notch actually crossed, including on reversal.
            if (next == target) {
                rodNotchIndex[r] = target;
            } else if (next > previous && Math.floor(next + 1e-10) > Math.floor(previous + 1e-10)) {
                rodNotchIndex[r] = (int) Math.floor(next + 1e-10);
            } else if (next < previous && Math.ceil(next - 1e-10) < Math.ceil(previous - 1e-10)) {
                rodNotchIndex[r] = (int) Math.ceil(next - 1e-10);
            }
        }
        if (!scramActive && crdPowered && crdWaterSupplied) {
            double gain = accumulatorRechargePerSecond * dtSeconds;
            for (int r = 0; r < controlRodCount; r++) {
                accumulatorCharge[r] = Math.min(1, accumulatorCharge[r] + gain);
            }
        }
    }

    private void syncPhysicalRodPositions() {
        for (int r = 0; r < controlRodCount; r++) {
            rodPositionNotches[r] = rodNotchIndex[r];
            rodDemandKnown[r] = true;
        }
    }

    public double getRodPositionNotches(int rod) {
        checkRodIndex(rod);
        return rodPositionNotches[rod];
    }

    public double[] getRodPositions() {
        return rodPositionNotches.clone();
    }

    public void setRodColletFailed(int rod, boolean failed) { checkRodIndex(rod); rodLatchDrift.setFailed(rod,failed); }
    public boolean isRodColletFailed(int rod) { checkRodIndex(rod); return rodLatchDrift.failed(rod); }
    public void seedRodColletFailures(long seed) { rodLatchDrift.seed(seed); }
    public boolean hasSavedRodCommands() { return savedRodCommands; }
    public boolean isRodMotionCommanded(int rod) {
        checkRodIndex(rod);
        return scramActive || (rodDemandKnown[rod] && rodPositionNotches[rod] != rodNotchDemand[rod]);
    }
    /** Physical position relative to the discrete collet notches. */
    public boolean isRodBetweenNotches(int rod) {
        checkRodIndex(rod);
        return Math.abs(rodPositionNotches[rod]-Math.rint(rodPositionNotches[rod]))>1e-6;
    }
    /** Whether a normal hydraulic stroke is commanded and its drive supplies are available. */
    public boolean isRodBeingDriven(int rod) {
        checkRodIndex(rod);
        return isRodMotionCommanded(rod) && crdPowered && crdWaterSupplied && rodNormalMotionAvailable[rod];
    }
    /** Copy a standing setpoint without treating every network tick as a fresh operator command. */
    public void refreshRodNotchDemand(int rod,int demand) {
        checkRodIndex(rod);
        if(rodNotchDemand[rod]!=demand)setRodNotchDemand(rod,demand);
    }
    /** Only the drive network reconnects saved demands; core restoration alone never issues motion. */
    public void restoreRodNotchDemand(int rod,int demand) {
        checkRodIndex(rod);
        boolean active = restoredRodCommands[rod] != 0 || rodNotchDemand[rod] != demand;
        setRodNotchDemand(rod,demand);
        rodDemandKnown[rod] = active;
    }
    private int[] rodLatchState() {
        int[] mechanics=rodLatchDrift.snapshot();int[] out=java.util.Arrays.copyOf(mechanics,3+3*controlRodCount);
        for(int r=0;r<controlRodCount;r++) {out[3+controlRodCount+r]=restoredRodCommands[r]>=0?restoredRodCommands[r]:(rodDemandKnown[r] && rodPositionNotches[r]!=rodNotchDemand[r]?1:0);out[3+2*controlRodCount+r]=rodNotchDemand[r];}
        return out;
    }
    private void restoreRodLatchState(int[] saved) {
        savedRodCommands=saved.length!=0;
        Arrays.fill(restoredRodCommands,-1);
        if(!savedRodCommands){rodLatchDrift.restore(saved);return;}
        if(saved.length!=3+3*controlRodCount)throw new IllegalArgumentException("invalid rod latch/command snapshot");
        rodLatchDrift.restore(java.util.Arrays.copyOf(saved,3+controlRodCount));
        for(int r=0;r<controlRodCount;r++) {
            int demand=saved[3+2*controlRodCount+r];if(demand<0||demand>NOTCH_SPANS)throw new IllegalArgumentException("invalid saved rod demand");
            restoredRodCommands[r]=saved[3+controlRodCount+r]!=0?1:0;rodNotchDemand[r]=demand;
        }
    }

    /** A failed individual drive holds its current physical position, without changing demand. */
    public void setRodNormalMotionAvailable(int rod, boolean available) {
        checkRodIndex(rod);
        rodNormalMotionAvailable[rod] = available;
    }

    private void stepRecirculationFlow(double dtSeconds) {
        // A broken recirculation line delivers nothing however hard the pumps
        // are driven, but the coastdown lag still applies: the flywheels are
        // still turning, they are just pushing water onto the drywell floor.
        double pumped = recirculationFlowFractionDemand * boundary.coreFlowDeliveredFraction();
        // Natural circulation is a floor, not an addition: a running pump sets
        // the loop's flow and buoyancy rides inside it. With the pumps tripped
        // or absent, the driving head is the density difference between the
        // voided core and the downcomer, so flow follows power and level.
        lastNaturalCirculationFlowFraction = naturalCirculationEnabled
                ? naturalCirculationFlowFraction() : 0.0;
        double target = Math.max(pumped, lastNaturalCirculationFlowFraction);
        double tau = (target >= coreFlowFraction)
                ? FLOW_ACCELERATION_TIME_CONSTANT_S : FLOW_COASTDOWN_TIME_CONSTANT_S;
        double alpha = (tau > 0.0) ? 1.0 - Math.exp(-dtSeconds / tau) : 1.0;
        coreFlowFraction += (target - coreFlowFraction) * alpha;
    }

    /**
     * Buoyancy-driven core flow the vessel would establish on its own, fraction
     * of rated: {@link #NATURAL_CIRCULATION_COEFFICIENT} times the cube root of
     * last tick's total thermal power, scaled down as the collapsed level falls
     * from {@link #NATURAL_CIRCULATION_FULL_LEVEL_IN} to
     * {@link #NATURAL_CIRCULATION_LOST_LEVEL_IN}, and down again by the fraction
     * of the core that has slumped out of its channels into the lower plenum.
     *
     * <p>Power is taken from the previous tick, the same timescale separation the
     * void model uses. Flow therefore lags power through the ordinary flow time
     * constants, which is what keeps the power-void-flow loop from being solved
     * as an algebraic identity every tick.
     */
    public double naturalCirculationFlowFraction() {
        double power = Math.max(0.0, getTotalPowerFractionOfRated());
        if (!(power > 0.0) || !Double.isFinite(power)) {
            return 0.0;
        }
        double level = vessel.getCollapsedLevelIn();
        double levelFactor = (level - NATURAL_CIRCULATION_LOST_LEVEL_IN)
                / (NATURAL_CIRCULATION_FULL_LEVEL_IN - NATURAL_CIRCULATION_LOST_LEVEL_IN);
        levelFactor = Math.max(0.0, Math.min(1.0, levelFactor));
        double geometry = Math.max(0.0, 1.0 - severeAccident.getRelocatedFraction());
        // A broken recirculation line or a breached lower head short-circuits
        // the loop: water coming down the downcomer leaves through the hole
        // instead of turning up through the core. SPEC 7: the recirculation
        // break loses core flow and inventory together.
        double path = severeAccident.isLowerHeadFailed() ? 0.0 : boundary.coreFlowDeliveredFraction();
        double flow = NATURAL_CIRCULATION_COEFFICIENT * Math.cbrt(power) * levelFactor * geometry * path;
        if (vesselBuild != null) {
            flow *= getChimneyFactor() * carryunderDriveFactor();
        }
        return flow;
    }

    // ---------------------------------------------------------------
    // Vessel height: separators, carryover, carryunder, chimney (VESSEL-HEIGHT.md)
    // ---------------------------------------------------------------

    /**
     * Tells the core how tall the vessel it sits in is built, in the terms the physics needs ({@link VesselBuild}), or
     * {@code null} for a bare core with no build, which keeps every calibrated behaviour exactly (a core in a unit test
     * is the reference vessel with a design-quality separator at its design level).
     *
     * <p>With a build installed: the steam dome and the water inventory scale to it (at the same level, so no level
     * moves), natural circulation follows the chimney and the carryunder, and core inlet subcooling loses what the
     * carryunder carries. The steam moisture is read by the turbine side ({@link #getSteamMoistureFraction()}). Calling
     * it again with an equal build does nothing; with a different one it rescales in place and conserves the level.
     */
    public void applyVesselBuild(VesselBuild build) {
        installBuild(build, false);
    }

    /**
     * The vessel is rebuilt while it runs: its dome and its capacity change to the new build's, and the water in it stays
     * the water in it (none is made or lost), so the level moves to where that water now stands. A taller vessel with the
     * same water reads lower.
     */
    public void resizeVesselBuild(VesselBuild build) {
        installBuild(build, true);
    }

    private void installBuild(VesselBuild build, boolean keepWater) {
        this.vesselBuild = build;
        double wantedScale = build == null ? 1.0 : build.waterMassFactor();
        double liquidBefore = vessel.getLiquidMassKg();
        vessel.rescaleInventory(wantedScale / vessel.getInventoryScale(), keepWater);
        // A vessel made larger or smaller around fresh water holds the same concentration of what is in it.
        if (!keepWater && liquidBefore > 0.0) chemistry.scale(vessel.getLiquidMassKg() / liquidBefore);
        vessel.setSteamDomeVolumeM3(config.steamDomeVolumeM3
                * (build == null || !domeFollowsBuild ? 1.0 : build.domeRatio()));
        if (build == null) {
            voidModel.setSubcoolingAdjustmentKJPerKg(0.0);
        }
    }

    /**
     * Whether the steam dome follows the build ({@link VesselBuild#domeRatio()}). Off by default: the calibrated dome (180 m3)
     * is what the head missile and its tests were calibrated on in every size of vessel, and moving it moves them (see
     * VESSEL-HEIGHT.md). The pressure vessel responds to whatever dome it is given (see {@code PressureVessel}).
     */
    public void setDomeFollowsBuild(boolean follows) {
        this.domeFollowsBuild = follows;
        installBuild(vesselBuild, true);
    }

    public boolean isDomeFollowingBuild() {
        return domeFollowsBuild;
    }

    /** The build installed by {@link #applyVesselBuild}, or null. */
    public VesselBuild getVesselBuild() {
        return vesselBuild;
    }

    /** Separator height over true scale, 0..1; 1 with no build. */
    public double getSeparatorHeightRatio() {
        return vesselBuild == null ? 1.0 : vesselBuild.separatorRatio();
    }

    /** The physical water level the separators see, inches above vessel zero. */
    public double getSeparatorLevelVesselIn() {
        return SteamSeparation.vesselInchesFromInstrument(vessel.getTwoPhaseLevelIn());
    }

    /**
     * Where the water stands in the separators' band: 0 at L3 (540.5 in), 1 at L8 (582 in). Below 0 the separators
     * carry steam under; above 1 they carry water over.
     */
    public double getSeparatorBandPosition() {
        return SteamSeparation.bandPosition(getSeparatorLevelVesselIn());
    }

    /**
     * Mass fraction of liquid in the steam leaving the vessel (carryover): 0.001 at true scale in the band, more for a
     * squashed vessel, sharply more above L8.
     */
    public double getSteamMoistureFraction() {
        return SteamSeparation.moisture(getSeparatorHeightRatio(), getSeparatorLevelVesselIn());
    }

    /** Mass fraction of steam in the water the separators return to the downcomer. */
    public double getCarryunderFraction() {
        return SteamSeparation.carryunder(getSeparatorHeightRatio(), getSeparatorLevelVesselIn());
    }

    /** Natural circulation flow over its calibrated value for this chimney: 1 at the reference build and with none. */
    public double getChimneyFactor() {
        return vesselBuild == null ? 1.0 : SteamSeparation.chimneyFactor(vesselBuild.chimneyRatio());
    }

    /**
     * Carryunder over the reference build's, mass fraction, signed. The reactor side of the model (rated core inlet
     * subcooling, the natural circulation line) is calibrated with the reference vessel's separators, so what acts on it
     * is the difference from them: zero at the reference build at any level inside the band, positive for a more
     * squashed vessel or a low level, negative (a benefit) for a taller one.
     */
    public double getCarryunderOverReference() {
        return getCarryunderFraction() - SteamSeparation.bandCarryunder(VesselBuild.REFERENCE.separatorRatio());
    }

    /**
     * Flow factor from the head carryunder adds to or takes off the downcomer, relative to the reference build: exactly
     * 1 at the reference. Scaled by the separators' loading (power), because carryunder is a share of the steam made.
     */
    public double carryunderDriveFactor() {
        double psia = vessel.getPressurePsia();
        return SteamSeparation.carryunderDriveFactor(
                getCarryunderOverReference() * Math.min(1.0, Math.max(0.0, getTotalPowerFractionOfRated())),
                Saturation.vapourDensityKgPerM3(psia) / Saturation.liquidDensityKgPerM3(psia));
    }

    /**
     * Core inlet subcooling the carryunder (over the reference build's) takes away, kJ/kg: zero at the reference,
     * negative for more carryunder, positive for less. The steam arrives at the inlet as enthalpy the feedwater must
     * condense: {@code x * h_fg}, scaled by the separators' loading.
     */
    private double carryunderSubcoolingAdjustmentKJPerKg(double powerFraction) {
        double delta = getCarryunderOverReference() * Math.min(1.0, Math.max(0.0, powerFraction));
        if (delta == 0.0) {
            return 0.0;
        }
        return -delta * Saturation.latentHeatKJPerKg(vessel.getPressurePsia());
    }

    /**
     * Pressure the water above the core adds at the foot of the fuel, psi: {@code rho g h} for the water standing from
     * the physical level down to the bottom of active fuel, with the build's stretched or squashed column taken in
     * equivalent real inches. Read-out only.
     */
    public double getCoreInletHydrostaticRisePsi() {
        double levelAboveBaf = getSeparatorLevelVesselIn() - (PhysicalConstants.TAF_ABOVE_VESSEL_ZERO_IN - PressureVessel.ACTIVE_FUEL_HEIGHT_IN);
        double columnChange = vesselBuild == null ? 0.0
                : vesselBuild.waterColumnIn() - SteamSeparation.NORMAL_VESSEL_IN
                        + PhysicalConstants.TAF_ABOVE_VESSEL_ZERO_IN;
        return SteamSeparation.hydrostaticRisePsi(Math.max(0.0, levelAboveBaf + columnChange),
                Saturation.liquidDensityKgPerM3(vessel.getPressurePsia()));
    }

    /** The saturation temperature at the foot of the core over the dome's, kelvin. */
    public double getCoreInletSaturationRiseK() {
        double psig = vessel.getPressurePsig();
        return Saturation.temperatureCelsiusFromPsig(psig + getCoreInletHydrostaticRisePsi())
                - Saturation.temperatureCelsiusFromPsig(psig);
    }

    /** The natural circulation flow the last tick established, fraction of rated. */
    public double getNaturalCirculationFlowFraction() {
        return lastNaturalCirculationFlowFraction;
    }

    /** True when core flow is currently set by buoyancy rather than by the pumps. */
    public boolean isNaturalCirculationDominant() {
        return lastNaturalCirculationFlowFraction > 0.0
                && lastNaturalCirculationFlowFraction
                >= recirculationFlowFractionDemand * boundary.coreFlowDeliveredFraction();
    }

    /** Enables or disables the natural circulation floor. On by default; tests use the switch. */
    public void setNaturalCirculationEnabled(boolean enabled) {
        this.naturalCirculationEnabled = enabled;
    }

    public boolean isNaturalCirculationEnabled() {
        return naturalCirculationEnabled;
    }

    private void stepBoronInjection(double dtSeconds) {
        if (boronInjectionPpmPerMinute > 0.0) {
            boronPpm = Math.min(PhysicalConstants.SLC_DESIGN_BORON_PPM,
                    boronPpm + boronInjectionPpmPerMinute * dtSeconds / 60.0);
        }
        // Boron leaves with the water that leaves the vessel (a break below the water line, a drain, the cleanup loop's
        // reject), and clean makeup replaces it: the dissolved boron is diluted by that turnover of the liquid inventory.
        double liquidMass = vessel.getLiquidMassKg();
        double liquidOut = lastBreakLiquidFlowKgPerS + manualLiquidLeakKgPerS + lastCleanupBlowdownKgPerS;
        if (boronPpm > 0.0 && liquidOut > 0.0 && liquidMass > 0.0) {
            boronPpm *= 1.0 - Math.min(1.0, liquidOut * dtSeconds / liquidMass);
        }
    }

    /**
     * The slow loop: fuel aggregates and burnup, refreshed on the nodal-solve
     * interval rather than every tick. Flux shape changes slowly, flux level
     * changes fast — {@code SPEC.md} section 1.3.
     */
    private void stepAggregateRefresh(double totalPowerFraction, double dtSeconds) {
        if (pendingNodal != null && tickCount >= pendingNodalApplyTick) {
            applyPendingNodalRefresh();
        }
        secondsSinceAggregateRefresh += dtSeconds;
        double interval = Math.max(1, config.nodalSolveIntervalTicks) * config.tickSeconds;
        if (secondsSinceAggregateRefresh < interval) {
            return;
        }
        // Deferred only while the weights are the nodal solve's: it is that solve's
        // answer the apply installs as the weights.
        boolean deferred = nodalRefresh != NodalRefresh.IMMEDIATE && loading.powerWeightSource() == nodalFlux;
        if (burnupEnabled) {
            bundlesLeakedThisSession += loading.advanceWear(wearRandom, totalPowerFraction * config.ratedThermalMW,
                    secondsSinceAggregateRefresh, chemistry.getCladdingWear(), fuelThermal.getFuelTemperatureC(), fuelGasBqPerS);
            // Overheat damage (cladding oxidation, burst, melt) leaves leaking bundles whatever the wear draw said.
            double damaged = Math.max(severeAccident.getFailedCladFraction(), 1.0 - severeAccident.getIntactFraction());
            if (damaged > 0.0) bundlesLeakedThisSession += loading.markFailedCladding(damaged);
            // A deferred refresh keeps the weights this burnup step used until its
            // apply installs the next ones, so nothing in between re-solves.
            loading.advanceBurnup(totalPowerFraction * config.ratedThermalMW,
                    secondsSinceAggregateRefresh, deferred);
        }
        secondsSinceAggregateRefresh = 0.0;
        if (deferred) {
            beginNodalRefresh();
        } else {
            refreshNodalShape();
        }
    }

    /**
     * Choose how the nodal refresh runs; see {@link NodalRefresh}. Going back to
     * {@code IMMEDIATE} drops a refresh in flight, exactly as a save and reload does.
     */
    public void setNodalRefresh(NodalRefresh mode) {
        this.nodalRefresh = java.util.Objects.requireNonNull(mode, "mode");
        if (mode == NodalRefresh.IMMEDIATE) {
            discardPendingNodalRefresh();
        }
    }

    public NodalRefresh getNodalRefresh() {
        return nodalRefresh;
    }

    /** True between the start of a deferred nodal refresh and its apply. */
    public boolean hasPendingNodalRefresh() {
        return pendingNodal != null;
    }

    /**
     * Drop a deferred nodal refresh that has not been applied: its worker task is cancelled
     * if it has not started, and its answer is thrown away if it has. For a reactor that is
     * unloaded or removed; nothing waits and nothing is thrown. The core keeps the shape it
     * had, as a core restored from a save does until its next refresh.
     */
    public void discardPendingNodalRefresh() {
        if (pendingNodalTask != null) {
            pendingNodalTask.cancel(false);
        }
        pendingNodal = null;
        pendingNodalTask = null;
        pendingNodalCheck = null;
    }

    /**
     * The first half of {@link #refreshNodalShape()} for a deferred refresh: push the rods
     * and void in and assemble the problem, here and now, then iterate it here or hand it to
     * the pool. Nothing the core reports changes until the apply.
     */
    private void beginNodalRefresh() {
        if (pendingNodal != null) {
            applyPendingNodalRefresh();
        }
        long beginStart = System.nanoTime();
        nodalFlux.setRodPositions(rodPositionNotches);
        nodalFlux.setVoidProfile(voidModel.getBoilingBoundaryFraction(),
                voidModel.getExitVoidFraction());
        NodalFluxSolver.Deferred deferred = loading.withWeightLock(nodalFlux::beginSolve);
        pendingNodal = deferred;
        pendingNodalWeightsRevision = loading.weightsRevision();
        pendingNodalApplyTick = tickCount
                + Math.min(DEFERRED_NODAL_APPLY_TICKS, Math.max(1, config.nodalSolveIntervalTicks));
        if (!deferred.isDone()) {
            if (nodalRefresh == NodalRefresh.DEFERRED_ASYNC_CHECKED) {
                pendingNodalCheck = deferred.iterateCopy();
            }
            if (nodalRefresh != NodalRefresh.DEFERRED_INLINE) {
                pendingNodalTask = java.util.concurrent.CompletableFuture.runAsync(deferred::run,
                        dev.bwr.core.nodal.FluxSolveExecutor.shared());
            } else {
                deferred.run();
            }
        }
        nodalBeginNanos += System.nanoTime() - beginStart;
    }

    /** Deferred solves whose pool answer was compared with an inline one ({@link NodalRefresh#DEFERRED_ASYNC_CHECKED}). */
    public long getNodalRefreshChecks() {
        return nodalChecks;
    }

    /** Of {@link #getNodalRefreshChecks()}, how many differed in any bit. */
    public long getNodalRefreshCheckMismatches() {
        return nodalCheckMismatches;
    }

    /**
     * Wall time the last {@link #step()} spent starting a deferred nodal refresh (assembling, and iterating too when
     * inline) and waiting for the pool at an apply, nanoseconds; for profiling. Measured, never used.
     */
    public long getLastStepNodalBeginNanos() {
        return nodalBeginNanos;
    }

    public long getLastStepNodalWaitNanos() {
        return nodalWaitNanos;
    }

    /**
     * The second half of {@link #refreshNodalShape()}: the solve's answer becomes the
     * weights, the rod flux weights, the LPRM readings and the aggregates. Dropped,
     * changing nothing, when the loading or the solver changed in between (a refuel, a
     * forced refresh), because those did their own refresh.
     */
    private void applyPendingNodalRefresh() {
        NodalFluxSolver.Deferred deferred = pendingNodal;
        java.util.concurrent.CompletableFuture<Void> task = pendingNodalTask;
        FluxSolution check = pendingNodalCheck;
        pendingNodal = null;
        pendingNodalTask = null;
        pendingNodalCheck = null;
        if (task != null) {
            long waitStart = System.nanoTime();
            try {
                task.join();
            } catch (java.util.concurrent.CompletionException failed) {
                Throwable cause = failed.getCause();
                if (cause instanceof RuntimeException runtime) {
                    throw runtime;
                }
                if (cause instanceof Error error) {
                    throw error;
                }
                throw failed;
            } finally {
                nodalWaitNanos += System.nanoTime() - waitStart;
            }
        }
        if (check != null) {
            nodalChecks++;
            if (!NodalFluxSolver.Deferred.identical(check, deferred.solution())) {
                nodalCheckMismatches++;
            }
        }
        boolean adopted = loading.withWeightLock(() -> {
            if (loading.weightsRevision() != pendingNodalWeightsRevision || !nodalFlux.adopt(deferred)) {
                return false;
            }
            loading.installWeights(deferred.solution().assemblyWeights());
            return true;
        });
        if (!adopted) {
            return;
        }
        installRodFluxWeights();
        sampleLprms();
        refreshFuelAggregates();
    }

    /**
     * Re-solve the spatial flux shape and push what falls out of it into the
     * scalar model: per-assembly power weights, and through them the
     * fission-rate-weighted effective beta, prompt lifetime, Doppler coefficient
     * and excess reactivity.
     *
     * <p><b>This is the only place the shape changes, and that is the invariant
     * the whole neutronics rests on.</b> Between calls — every
     * {@link CoreConfig#nodalSolveIntervalTicks} ticks, 1 Hz by default — the
     * point kinetics treats {@code beta_eff} and the power weights as frozen
     * constants. Flux <i>shape</i> is driven by rod motion, void, burnup and
     * xenon, which move over seconds to hours; flux <i>level</i> is driven by
     * prompt neutrons on a 4e-5 s lifetime. Re-solving the shape inside the
     * kinetics sub-step would couple those two timescales at 20-microsecond
     * resolution and hand the integrator back exactly the stiffness it exists to
     * avoid — against inputs that only have tick resolution to begin with. The
     * separation is load bearing. Solve more often if you must; do not solve
     * deeper.
     */
    /** Recompute derived fuel constants after a definition reload, preserving the transient. */
    public void refreshFuelDefinitions() { refreshNodalShape(); }

    private void refreshNodalShape() {
        // A refresh now supersedes one still in flight.
        discardPendingNodalRefresh();
        nodalFlux.setRodPositions(rodPositionNotches);
        nodalFlux.setVoidProfile(voidModel.getBoilingBoundaryFraction(),
                voidModel.getExitVoidFraction());
        loading.invalidateWeights();

        // Force the one solve this interval is allowed, here, before anything
        // reads a quantity derived from it.
        //
        // This is not belt and braces. CoreLoading.weightedAverage short-circuits
        // a property that has the same value in every assembly — deliberately, to
        // keep a single-fuel core's aggregates independent of the solver's
        // convergence path — so on a fresh uniform core refreshFuelAggregates()
        // below asks the solver for nothing at all, and the shape would never be
        // re-solved. It works out on a burning core only because advanceBurnup()
        // happens to call powerWeights() first. Asking for the weights here makes
        // the solve happen exactly once per refresh in every case, at the rod
        // positions and void profile just pushed in, and it costs nothing extra:
        // CoreLoading caches what comes back, so the aggregate reads below and
        // next second's burnup step both hit that cache instead of re-solving.
        loading.powerWeights();

        // The radial half of rod worth. The solve knows which rods sit in peak
        // flux and which sit in the reflector; without this the reactivity
        // balance does not, and every rod ends up worth totalRodWorth/count.
        installRodFluxWeights();
        sampleLprms();

        refreshFuelAggregates();
    }

    /**
     * Push the per-rod relative flux weights from the last spatial solve into
     * {@link RodWorth}, so that a central rod is worth several times a peripheral
     * one ({@code SPEC.md} section 1.3, {@code REFERENCE-DATA.md} section 10).
     *
     * <p>This is the consumer {@code FluxSolution.rodFluxWeights()} exists for.
     * Without it the nodal solve computes the number and the reactivity balance
     * throws it away: rod worth is uniform, a stuck central rod costs the same
     * shutdown margin as a stuck peripheral one, and
     * {@link #positionRodsForReactivity} cannot tell the difference between
     * withdrawing one and withdrawing the other. <b>Do not remove this call
     * because rod worth "looks like it already works" — it works numerically and
     * is wrong spatially.</b>
     *
     * <p>Called from {@link #refreshNodalShape()}, which is the only place the
     * shape is established, so rod worth changes on the same 1 Hz cadence as
     * beta_eff and the power weights and stays a frozen constant inside the
     * kinetics sub-step like everything else the solve produces.
     *
     * <p>{@link #fromState} calls it only as a <b>fallback</b>, for a record that
     * carries no weights of its own. A record that does carry them installs those
     * instead, verbatim, because a restored core has to resume on the weighting it
     * was suspended on and this method by definition produces the one solved a
     * moment ago — see {@code restorePersistedRodFluxWeights}.
     *
     * <p>Every degenerate case is skipped rather than forced, because
     * {@code setRodFluxWeights} throws on a bad array and a solve that produced
     * one is not a reason to fail a tick: an unsolvable core keeps whatever
     * weighting it last had.
     */
    private void installRodFluxWeights() {
        FluxSolution solution = nodalFlux.lastSolution();
        if (solution == null) {
            return;
        }
        double[] weights = solution.rodFluxWeights();
        if (weights == null || weights.length != controlRodCount) {
            return;
        }
        double sum = 0.0;
        for (double weight : weights) {
            if (!(weight >= 0.0) || !Double.isFinite(weight)) {
                return;
            }
            sum += weight;
        }
        if (!(sum > 0.0)) {
            return;
        }
        rodWorth.setRodFluxWeights(weights);
    }

    /**
     * Put persisted per-rod flux weights back exactly as they were recorded, for
     * {@link #fromState}.
     *
     * <p>Not a solve and not a normalisation — {@code RodWorth.restoreRodFluxWeights}
     * takes the array as given, which is the whole point: the reactivity balance
     * recorded in the snapshot was closed on these numbers and closing it again on
     * anything else, including a rescale of these numbers, does not reproduce it.
     *
     * <p>Every degenerate case is <em>reported</em> rather than thrown, mirroring
     * {@link #installRodFluxWeights()}: a record with no weights in it (one that
     * predates the component) or with the wrong number of them (one whose
     * multiblock has since changed size) is not a reason to fail a chunk load. The
     * caller falls back to the restore-time solve, which is what such a save
     * already got.
     *
     * @return true when the persisted weights were installed
     */
    private boolean restorePersistedRodFluxWeights(double[] weights) {
        if (weights == null || weights.length != controlRodCount) {
            return false;
        }
        double sum = 0.0;
        for (double weight : weights) {
            if (!(weight >= 0.0) || !Double.isFinite(weight)) {
                return false;
            }
            sum += weight;
        }
        if (!(sum > 0.0)) {
            return false;
        }
        rodWorth.restoreRodFluxWeights(weights);
        return true;
    }

    /**
     * Push the loaded fuel's aggregate constants into the kinetics and the
     * reactivity balance. Precursor inventories are deliberately carried across a
     * beta change rather than reset — they are physical inventories that exist
     * regardless of what the fission-rate weighting says this second.
     */
    private void refreshFuelAggregates() {
        double beta = loading.effectiveBeta();
        if (!(Math.abs(beta - cachedAggregateBeta) < 1.0e-9)) {
            kinetics.setDelayedNeutronData(delayedDataFor(beta));
            cachedAggregateBeta = beta;
        }
        kinetics.setPromptLifetimeSeconds(loading.effectivePromptLifetimeSeconds());
        reactivity.setFuelExcessReactivityDkOverK(loading.excessReactivityAllRodsOutDkK());
        reactivity.setDopplerCoefficientPerCAtAnchor(loading.effectiveDopplerCoeffPerC());
        // The fifth fission-rate-weighted aggregate, refreshed on the same cadence
        // as the four above and for the same reason: it is an output of the same
        // spatial solve. This is the multiplication SPEC 2.1 promises when it says
        // heat_per_fission_mev controls thermal output, and it is applied in
        // exactly one place — see getNeutronPowerFraction().
        heatPerFissionScale = loading.heatPerFissionScaleFactor();
    }

    /**
     * Delayed neutron data for a core whose flux-weighted total beta is the given
     * value. Where that total is achievable as a uranium/plutonium fission blend
     * — which covers every fuel in the registry and every mixture of them — the
     * group spectrum is the real blend of the two nuclides rather than uranium's
     * shape wearing someone else's magnitude.
     */
    private static DelayedNeutronData delayedDataFor(double betaTotalFraction) {
        double lower = DelayedNeutronData.PU239.betaTotalFraction();
        double upper = DelayedNeutronData.U235.betaTotalFraction();
        if (betaTotalFraction >= lower && betaTotalFraction <= upper) {
            return DelayedNeutronData.uraniumPlutoniumBlendWithTotalBeta(
                    "core", betaTotalFraction);
        }
        return DelayedNeutronData.U235.withTotalBetaFraction("core", Math.max(0.0, betaTotalFraction));
    }

    private dev.bwr.core.instrument.LprmLayout lprmLayout;
    private java.util.List<dev.bwr.core.instrument.StartupDetectorLocations.Detector> startupDetectors=java.util.List.of();
    public java.util.List<dev.bwr.core.instrument.StartupDetectorLocations.Detector> getStartupDetectorLocations() { return startupDetectors; }
    private final double[] lprmReferenceMean = {1,1,1,1,1,1};
    public dev.bwr.core.instrument.LprmLayout getLprmLayout() { return lprmLayout; }

    public void installLprmLayout(dev.bwr.core.instrument.LprmLayout layout) {
        if(lprmLayout!=null&&lprmLayout.strings().equals(layout.strings())) return;
        var oldFlags=new java.util.HashMap<String,Integer>();
        if(lprmLayout!=null) for(int s=0;s<lprmLayout.count();s++) for(int l=0;l<4;l++) {
            var location=lprmLayout.strings().get(s);var m=averagePowerRangeMonitors[lprmLayout.channel(s,l)];int i=lprmLayout.input(s,l);
            oldFlags.put(location.x()+":"+location.y()+":"+l,(m.isLprmBypassed(i)?1:0)|(m.isLprmFailed(i)?2:0));
        }
        lprmLayout=layout;
        startupDetectors=dev.bwr.core.instrument.StartupDetectorLocations.typical(layout);
        for(int c=0;c<averagePowerRangeMonitors.length;c++) {
            var m=averagePowerRangeMonitors[c];m.resizeInputs(layout.inputs(c));
            for(int i=0;i<m.getAssignedLprmInputCount();i++) {m.setLprmBypassed(i,false);m.setLprmFailed(i,false);m.setLprmLocalFluxWeight(i,0);}
        }
        for(int s=0;s<layout.count();s++) for(int l=0;l<4;l++) {
            var location=layout.strings().get(s);int flags=oldFlags.getOrDefault(location.x()+":"+location.y()+":"+l,0);
            var m=averagePowerRangeMonitors[layout.channel(s,l)];int i=layout.input(s,l);
            m.setLprmBypassed(i,(flags&1)!=0);m.setLprmFailed(i,(flags&2)!=0);
        }
        sampleLprms();
    }
    /** Cold commissioning uses an independent, unrodded flooded reference; the live shutdown shape is not a power-range calibration. */
    private void commissionShutdownLprms() {
        CoreLoading referenceLoading=loading;
        if(loading.loadedAssemblyCount()==0) {
            // Empty vessels still ship with a geometric factory calibration. This
            // LEU template is private to the reference solve; it adds no real fuel.
            referenceLoading=new CoreLoading(loading.latticeWidth());
            var map=nodalFlux.rodLatticeMap();
            for(int rod=0;rod<map.rodCount();rod++) for(int pos:map.positionsOfRod(rod))
                referenceLoading.load(pos,new FuelAssembly(FuelType.LEU));
        }
        var reference=new NodalFluxSolver(config,referenceLoading);
        reference.setRodLatticeMap(nodalFlux.rodLatticeMap());
        calibrateLprmReference(reference.solve());
    }
    /** Explicit initialization at a known power may commission against that measured reference. */
    private void calibrateLprmReference() { calibrateLprmReference(nodalFlux.lastSolution()); }
    private void calibrateLprmReference(dev.bwr.core.nodal.FluxSolution reference) {
        java.util.Arrays.fill(lprmReferenceMean,0);
        int nodes=reference.mesh().axialNodes();
        for(int s=0;s<lprmLayout.count();s++) for(int level=0;level<4;level++) {
            int z=Math.min(nodes-1,(int)(dev.bwr.core.instrument.LprmLayout.heightFraction(level)*nodes));
            lprmReferenceMean[lprmLayout.channel(s,level)]+=reference.flux(lprmLayout.strings().get(s).latticePosition(),z);
        }
        for(int c=0;c<6;c++) lprmReferenceMean[c]=lprmReferenceMean[c]>1e-12
                ? lprmReferenceMean[c]/lprmLayout.inputs(c):1;
        sampleLprms();
    }
    private dev.bwr.core.instrument.LprmState lprmState() {
        var flags=new java.util.ArrayList<Integer>();
        for(int s=0;s<lprmLayout.count();s++) for(int l=0;l<4;l++) {
            var m=averagePowerRangeMonitors[lprmLayout.channel(s,l)]; int i=lprmLayout.input(s,l);
            flags.add((m.isLprmBypassed(i)?1:0)|(m.isLprmFailed(i)?2:0));
        }
        var refs=new java.util.ArrayList<Double>();var gains=new java.util.ArrayList<Double>();var gamma=new java.util.ArrayList<Double>();
        for(int c=0;c<6;c++) { refs.add(lprmReferenceMean[c]);gains.add(averagePowerRangeMonitors[c].getGainAdjustmentFactor());gamma.add(averagePowerRangeMonitors[c].getGammaBackgroundPercent()); }
        return new dev.bwr.core.instrument.LprmState(lprmLayout.strings(),flags,refs,gains,gamma);
    }
    private void restoreLprms(dev.bwr.core.instrument.LprmState saved) {
        if(saved.strings().isEmpty()) { calibrateLprmReference(); return; }
        for(var string:saved.strings()) if(string.latticePosition()<0||string.latticePosition()>=loading.positionCount())
            throw new IllegalArgumentException("saved LPRM outside fuel lattice");
        installLprmLayout(new dev.bwr.core.instrument.LprmLayout(saved.strings()));
        for(int c=0;c<6;c++) {
            lprmReferenceMean[c]=saved.referenceMeans().get(c);
            averagePowerRangeMonitors[c].setGainAdjustmentFactor(saved.gains().get(c));
            averagePowerRangeMonitors[c].setGammaBackgroundPercent(saved.gamma().get(c));
        }
        for(int s=0;s<lprmLayout.count();s++) for(int l=0;l<4;l++) {
            int flags=saved.detectorFlags().get(s*4+l),i=lprmLayout.input(s,l);
            var m=averagePowerRangeMonitors[lprmLayout.channel(s,l)];m.setLprmBypassed(i,(flags&1)!=0);m.setLprmFailed(i,(flags&2)!=0);
        }
        sampleLprms();
    }

    private void sampleLprms() {
        if(lprmLayout==null) return;
        var solution=nodalFlux.lastSolution(); int nodes=solution.mesh().axialNodes();
        for(int s=0;s<lprmLayout.count();s++) for(int level=0;level<4;level++) {
            int c=lprmLayout.channel(s,level), input=lprmLayout.input(s,level);
            int axial=Math.min(nodes-1,(int)(dev.bwr.core.instrument.LprmLayout.heightFraction(level)*nodes));
            averagePowerRangeMonitors[c].setLprmLocalFluxWeight(input,
                    solution.flux(lprmLayout.strings().get(s).latticePosition(),axial)/lprmReferenceMean[c]);
        }
    }

    private void stepInstruments(double fissionPowerFraction, double dtSeconds) {
        for (int i = 0; i < sourceRangeMonitors.length; i++) {
            sourceRangeMonitors[i].update(fissionPowerFraction, dtSeconds);
            sourceRangePeriodMeters[i].update(dtSeconds);
        }
        for (int i = 0; i < intermediateRangeMonitors.length; i++) {
            intermediateRangeMonitors[i].update(fissionPowerFraction, dtSeconds);
            intermediateRangePeriodMeters[i].update(dtSeconds);
        }
        for (int i = 0; i < averagePowerRangeMonitors.length; i++) {
            averagePowerRangeMonitors[i].update(fissionPowerFraction, dtSeconds);
            averagePowerRangePeriodMeters[i].update(dtSeconds);
        }
    }

    /**
     * Drive every detector's conditioning lag to its settled value for the
     * current flux, and park the period meters at centre scale.
     *
     * <p>Used after an initialisation or a state restore. Detector signals are
     * not in {@link ReactorState} — a signal-conditioning lag is not plant state,
     * it is a filter — so on a chunk reload the channels re-settle rather than
     * resume, which takes well under a second of indication and is exactly what a
     * real instrument rack does when its power comes back.
     *
     * <p>Range switch positions <i>are</i> plant state and <i>are</i> in the
     * record, and {@link #fromState} puts them back before calling this. Order
     * matters: an IRM's indication is the flux divided by the full scale of the
     * selected detent, so a channel settled first and ranged afterwards is
     * showing the swing of a range change nobody made.
     */
    public void settleInstruments() {
        double n = kinetics.getNeutronPowerFraction();
        double settle = 60.0;
        for (int i = 0; i < sourceRangeMonitors.length; i++) {
            sourceRangeMonitors[i].update(n, settle);
            sourceRangePeriodMeters[i].reset();
        }
        for (int i = 0; i < intermediateRangeMonitors.length; i++) {
            intermediateRangeMonitors[i].update(n, settle);
            intermediateRangePeriodMeters[i].reset();
        }
        for (int i = 0; i < averagePowerRangeMonitors.length; i++) {
            averagePowerRangeMonitors[i].update(n, settle);
            averagePowerRangePeriodMeters[i].reset();
        }
    }

    // ---------------------------------------------------------------
    // Actuators — control rods
    // ---------------------------------------------------------------

    /**
     * <b>SCRAM.</b> Fire the accumulators and drive every rod that can move to
     * the bottom.
     *
     * <p>This checks nothing. It does not look at power, period, pressure, level,
     * flow or rod position first, and it will happily scram a core that is
     * already shut down or refuse nothing at all. Deciding <i>when</i> to call it
     * is the player's control logic, written in Lua, and the deliberate absence
     * of any condition here is the point of the whole project.
     *
     * <p>What it cannot do is move a rod whose accumulator is flat on a
     * depressurised vessel. That rod stays where it is.
     */
    public void scram() {
        scramActive = true;
        for (int r = 0; r < controlRodCount; r++) {
            rodNotchDemand[r] = RodWorth.NOTCH_INDEX_FULLY_INSERTED;
        }
    }

    /**
     * Clear the scram signal so the drives will answer withdrawal demands again.
     * An actuator, like {@link #scram()}: it makes no judgement about whether
     * clearing the signal is a sensible thing to do right now.
     */
    public void resetScram() {
        scramActive = false;
    }

    /** True while the scram signal is latched in. */
    public boolean isScramActive() {
        return scramActive;
    }

    /**
     * Command one rod to a notch position. 0 is fully inserted, 24 fully
     * withdrawn; the Full Core Display label is twice the index.
     *
     * <p>This sets a demand. The drive indexes toward it one notch at a time at
     * {@link #NORMAL_SECONDS_PER_NOTCH} per notch, and only while it has both
     * power and a water supply.
     */
    public void setRodNotchDemand(int rodIndex, int notchIndex) {
        checkRodIndex(rodIndex);
        if (notchIndex < RodWorth.NOTCH_INDEX_FULLY_INSERTED
                || notchIndex > RodWorth.NOTCH_INDEX_FULLY_WITHDRAWN) {
            throw new IllegalArgumentException("notch index out of range 0.."
                    + RodWorth.NOTCH_INDEX_FULLY_WITHDRAWN + ": " + notchIndex);
        }
        rodNotchDemand[rodIndex] = notchIndex;
        rodDemandKnown[rodIndex] = true;
        restoredRodCommands[rodIndex] = -1;
    }

    /** Command every rod to the same notch. Convenience; the drives are still individual. */
    public void setAllRodNotchDemand(int notchIndex) {
        for (int r = 0; r < controlRodCount; r++) {
            setRodNotchDemand(r, notchIndex);
        }
    }

    /** Command one rod by its Full Core Display label, 00 to 48 in steps of two. */
    public void setRodNotchLabelDemand(int rodIndex, int notchLabel) {
        setRodNotchDemand(rodIndex, RodWorth.notchIndexFromLabel(notchLabel));
    }

    /** Where a rod's drive is being asked to go, notch index. */
    public int getRodNotchDemand(int rodIndex) {
        checkRodIndex(rodIndex);
        return rodNotchDemand[rodIndex];
    }

    /** Where a rod actually is, notch index 0..24. */
    public int getRodNotchIndex(int rodIndex) {
        checkRodIndex(rodIndex);
        return rodNotchIndex[rodIndex];
    }

    /** Where a rod actually is, as the 00..48 Full Core Display label. */
    public int getRodNotchLabel(int rodIndex) {
        return RodWorth.notchLabel(getRodNotchIndex(rodIndex));
    }

    /** Copy of every rod's actual notch index. */
    public int[] getRodNotchIndices() {
        return rodNotchIndex.clone();
    }

    /** True when every drive has reached its demanded notch. */
    public boolean isRodMotionComplete() {
        for (int r = 0; r < controlRodCount; r++) {
            if ((scramActive || rodDemandKnown[r]) && rodPositionNotches[r] != rodNotchDemand[r]) {
                return false;
            }
        }
        return true;
    }

    /** Number of control rods, and therefore of control rod drives. */
    public int getControlRodCount() {
        return controlRodCount;
    }

    /** One CRD's accumulator charge, 0 to 1. */
    public double getAccumulatorCharge(int rodIndex) {
        checkRodIndex(rodIndex);
        return accumulatorCharge[rodIndex];
    }

    /** Copy of every CRD's accumulator charge. */
    public double[] getAccumulatorCharges() {
        return accumulatorCharge.clone();
    }

    /**
     * How many rods will actually insert if a scram is fired right now — the
     * panel readout {@code SPEC.md} section 3.3 requires. A count of hardware
     * capability, not a judgement about whether the count is adequate.
     */
    public int getChargedAccumulatorCount() {
        int count = 0;
        for (double charge : accumulatorCharge) {
            if (charge > 0.0) {
                count++;
            }
        }
        return count;
    }

    /** Whether the control rod drive bus is energised. */
    public boolean isCrdPowered() {
        return crdPowered;
    }

    /** @see #isCrdPowered() */
    public void setCrdPowered(boolean crdPowered) {
        this.crdPowered = crdPowered;
    }

    /**
     * Whether the CRD hydraulic system has its demineralised water supply.
     * Without it accumulators cannot recharge, so scram capability decays even
     * with the bus energised.
     */
    public boolean isCrdWaterSupplied() {
        return crdWaterSupplied;
    }

    /** @see #isCrdWaterSupplied() */
    public void setCrdWaterSupplied(boolean crdWaterSupplied) {
        this.crdWaterSupplied = crdWaterSupplied;
    }

    /** Accumulator recharge rate, fraction of full charge per second. */
    public double getAccumulatorRechargePerSecond() {
        return accumulatorRechargePerSecond;
    }

    /** @see #getAccumulatorRechargePerSecond() */
    public void setAccumulatorRechargePerSecond(double rate) {
        if (!(rate >= 0.0) || !Double.isFinite(rate)) {
            throw new IllegalArgumentException("recharge rate must be finite and non-negative, got " + rate);
        }
        this.accumulatorRechargePerSecond = rate;
    }

    // ---------------------------------------------------------------
    // Actuators — flow, steam, water, boron
    // ---------------------------------------------------------------

    /**
     * Commanded recirculation flow, fraction of rated core flow. The actual flow
     * follows through the pump lag, slower on the way down than on the way up
     * because of the flywheel.
     *
     * <p>Along with rod position this is one of only two handles on power, and
     * the only one that moves power without moving a rod: less flow means more
     * void means less reactivity.
     */
    public void setRecirculationFlowFraction(double fraction) {
        if (!Double.isFinite(fraction)) {
            return;
        }
        this.recirculationFlowFractionDemand = Math.max(0.0, fraction);
    }

    /** Commanded recirculation flow, fraction of rated. */
    public double getRecirculationFlowFractionDemand() {
        return recirculationFlowFractionDemand;
    }

    /** Actual core flow, fraction of rated, after the pump lag. */
    public double getCoreFlowFraction() {
        return coreFlowFraction;
    }

    /** Actual core flow, kg/s. */
    public double getCoreFlowKgPerS() {
        return coreFlowFraction * voidModel.getRatedCoreFlowKgPerS();
    }

    /** Change a vessel's flow reference without instantly changing its actual
     * mass flow, command, water inventory, temperatures or lagged void states. */
    public void setRatedCoreFlowKgPerS(double ratedFlow) {
        double previous = voidModel.getRatedCoreFlowKgPerS();
        if (ratedFlow == previous) return;
        // The void model validates the reference before any operating state changes.
        voidModel.setRatedCoreFlowKgPerS(ratedFlow);
        coreFlowFraction *= previous / ratedFlow;
        recirculationFlowFractionDemand *= previous / ratedFlow;
    }

    /** Steam to the turbine control valves, kg/s. */
    public void setTurbineSteamFlowKgPerS(double flow) {
        this.turbineSteamFlowKgPerS = nonNegative(flow);
    }

    public double getTurbineSteamFlowKgPerS() {
        return turbineSteamFlowKgPerS;
    }

    /** Steam to the turbine bypass valves, kg/s. */
    public void setBypassSteamFlowKgPerS(double flow) {
        this.bypassSteamFlowKgPerS = nonNegative(flow);
    }

    public double getBypassSteamFlowKgPerS() {
        return bypassSteamFlowKgPerS;
    }

    /** Flow crossing open containment penetrations, divided by rated main-steam flow. */
    public void setContainmentBypassFlowFraction(double fraction) {
        containmentBypassFlowFraction = nonNegative(fraction);
    }

    public double getContainmentBypassFlowFraction() {
        return containmentBypassFlowFraction;
    }

    /**
     * Steam through safety and relief valves, kg/s.
     *
     * <p><b>Nothing in this model opens an SRV.</b> They are player-actuated
     * through CC:Tweaked or redstone. {@link PhysicalConstants#SRV_SPRING_SETTINGS_PSIG}
     * records what the real valves are rated at, and deciding when to lift them
     * is Lua's job.
     */
    public void setReliefSteamFlowKgPerS(double flow) {
        this.reliefSteamFlowKgPerS = nonNegative(flow);
    }

    public double getReliefSteamFlowKgPerS() {
        return reliefSteamFlowKgPerS;
    }

    /** Total steam leaving the vessel, kg/s: turbine plus bypass plus relief. */
    public double getCommandedSteamFlowKgPerS() {
        return turbineSteamFlowKgPerS + bypassSteamFlowKgPerS + reliefSteamFlowKgPerS;
    }

    /** Feedwater flow into the vessel, kg/s. The normal level control path. */
    public void setFeedwaterFlowKgPerS(double flow) {
        this.feedwaterFlowKgPerS = nonNegative(flow);
    }

    public double getFeedwaterFlowKgPerS() {
        return feedwaterFlowKgPerS;
    }

    /**
     * Final feedwater temperature, degrees C. Colder feedwater means more core
     * inlet subcooling, a higher boiling boundary and less void, so this is a
     * genuine reactivity handle and not just a heat balance detail. Applied to
     * both the vessel energy balance and the void model, which each need it.
     */
    public void setFeedwaterTemperatureC(double temperatureC) {
        if (!Double.isFinite(temperatureC)) {
            return;
        }
        this.feedwaterTemperatureC = temperatureC;
        applyFeedwaterTemperature();
    }

    public double getFeedwaterTemperatureC() {
        return feedwaterTemperatureC;
    }

    private void applyFeedwaterTemperature() {
        vessel.setFeedwaterTemperatureC(feedwaterTemperatureC);
        voidModel.setFeedwaterTemperatureC(feedwaterTemperatureC);
    }

    /**
     * Emergency injection flow into the vessel, kg/s — RCIC, HPCI, HPCS, LPCI,
     * CRD purge, whatever the player has running, summed. This model does not
     * know which system it came from and has no opinion about whether it should
     * be running.
     */
    public void setInjectionFlowKgPerS(double flow) {
        this.injectionFlowKgPerS = nonNegative(flow);
    }

    public double getInjectionFlowKgPerS() {
        return injectionFlowKgPerS;
    }

    /** Injection water temperature, degrees C. */
    public void setInjectionTemperatureC(double temperatureC) {
        vessel.setInjectionTemperatureC(temperatureC);
    }

    /**
     * Core spray flow, kg/s. Spray cools uncovered fuel directly; injection has
     * to refill the vessel first. They behave differently on purpose.
     */
    public void setCoreSprayFlowKgPerS(double flow) {
        this.coreSprayFlowKgPerS = nonNegative(flow);
    }

    public double getCoreSprayFlowKgPerS() {
        return coreSprayFlowKgPerS;
    }

    /** Core spray water temperature, degrees C. */
    public void setCoreSprayTemperatureC(double temperatureC) {
        fuelThermal.setSprayTemperatureC(temperatureC);
    }

    /**
     * Standby liquid control injection rate, ppm of boron per minute. The design
     * range is {@link PhysicalConstants#SLC_INJECTION_PPM_PER_MIN_MIN} to
     * {@link PhysicalConstants#SLC_INJECTION_PPM_PER_MIN_MAX}; nothing here
     * enforces it, and nothing here decides that boron is called for.
     */
    public void setBoronInjectionPpmPerMinute(double ppmPerMinute) {
        this.boronInjectionPpmPerMinute = nonNegative(ppmPerMinute);
    }

    public double getBoronInjectionPpmPerMinute() {
        return boronInjectionPpmPerMinute;
    }

    /** Dissolved boron in the coolant, ppm. */
    public double getBoronPpm() {
        return boronPpm;
    }

    /** Set the dissolved boron inventory directly, ppm. For staging a scenario. */
    public void setBoronPpm(double ppm) {
        this.boronPpm = nonNegative(ppm);
    }

    /** Drywell temperature, degrees C — it distorts the vessel level indication. */
    public void setDrywellTemperatureC(double temperatureC) {
        vessel.setDrywellTemperatureC(temperatureC);
    }

    /**
     * Liquid leaving through a break below the water line, kg/s, staged by
     * hand. Added to whatever the overpressure damage model is discharging
     * through its own breaks, so setting this to zero does not plug a hole the
     * plant tore in itself.
     */
    public void setLiquidLeakKgPerS(double flow) {
        this.manualLiquidLeakKgPerS = nonNegative(flow);
    }

    /** @see #setLiquidLeakKgPerS(double) */
    public double getLiquidLeakKgPerS() {
        return manualLiquidLeakKgPerS;
    }

    /** Steam leaving through a break in the steam space, kg/s, staged by hand. */
    public void setSteamLeakKgPerS(double flow) {
        this.manualSteamLeakKgPerS = nonNegative(flow);
    }

    /** @see #setSteamLeakKgPerS(double) */
    public double getSteamLeakKgPerS() {
        return manualSteamLeakKgPerS;
    }

    /**
     * Startup neutron source strength, fraction-of-rated per second.
     *
     * <p>A real installed source decays over the cycle and an unfuelled core has
     * only spontaneous fission, so this is hardware state a source or fuel model
     * owns. It is also what sizes the count rate a shutdown core reads: the
     * subcritical equilibrium is {@code n = Lambda*S/|rho|}, so the source
     * strength and the shutdown margin between them decide the number on the SRM.
     */
    public void setNeutronSourceStrengthPerSecond(double sourceStrengthPerSecond) {
        kinetics.setSourceStrengthPerSecond(sourceStrengthPerSecond);
    }

    /** @see #setNeutronSourceStrengthPerSecond(double) */
    public double getNeutronSourceStrengthPerSecond() {
        return kinetics.getSourceStrengthPerSecond();
    }

    /** Whether fuel exposure accumulates. Off is for tests and for a frozen core. */
    public void setBurnupEnabled(boolean burnupEnabled) {
        this.burnupEnabled = burnupEnabled;
    }

    public boolean isBurnupEnabled() {
        return burnupEnabled;
    }

    // ---------------------------------------------------------------
    // Measurements — power and neutronics
    // ---------------------------------------------------------------

    /**
     * Fission <b>thermal power</b>, fraction of rated. Excludes decay heat.
     *
     * <h2>Where fission rate becomes heat</h2>
     * The point kinetics solve is scale free: {@code n} is a normalised fission
     * <i>rate</i>, and 1.0 means "the fission rate that makes rated thermal power
     * on the fuel the rating was quoted against" — 202.5 MeV per fission, U-235's
     * figure, {@link CoreLoading#EMPTY_CORE_HEAT_PER_FISSION_MEV}. Load fuel that
     * releases more energy per fission and the same fission rate makes
     * proportionally more heat, so <b>this getter and
     * {@link #getDecayHeatFraction()} are where {@code n} is multiplied by
     * {@link #getHeatPerFissionScaleFactor()} and nowhere else</b>. Everything
     * that consumes thermal power — the void model, the fuel and clad nodes, the
     * vessel energy balance, burnup, {@link #getThermalPowerMW()} and every
     * consumer in the mod layer — reaches it through these two, so the wiring is
     * one multiplication and not a scale factor sprinkled through five classes.
     *
     * <p>Two things deliberately do <b>not</b> get it, and both are correct.
     * <ul>
     *   <li><b>The neutron instruments.</b> {@link SourceRangeMonitor},
     *       {@link IntermediateRangeMonitor} and {@link AveragePowerRangeMonitor}
     *       are fed the raw {@code n} from the kinetics, because a fission chamber
     *       measures flux and flux follows fission rate, not energy release. So a
     *       core of high-energy fuel makes more heat than its APRMs indicate, and
     *       the cure is the one a real plant uses:
     *       {@link AveragePowerRangeMonitor#setGainAdjustmentFactor} is the
     *       calibration an operator sets from a heat balance, and refuelling to a
     *       different fuel is exactly when a heat balance stops agreeing with the
     *       chambers. Nothing recalibrates it here.</li>
     *   <li><b>Xenon and the delayed neutron precursors.</b> Both are produced per
     *       fission, so both are driven by the unscaled fission rate. Feeding them
     *       a thermal power would make a high-energy fuel breed fission products
     *       it never fissioned for.</li>
     * </ul>
     */
    public double getNeutronPowerFraction() {
        return kinetics.getNeutronPowerFraction() * heatPerFissionScale;
    }

    /**
     * Decay heat, fraction of rated. Carries the same
     * {@link #getHeatPerFissionScaleFactor()} as the fission term above: decay
     * heat is the delayed part of the recoverable energy per fission, so it is
     * quoted against the same denominator and scales with it.
     */
    public double getDecayHeatFraction() {
        return decayHeat.getFractionOfRated() * heatPerFissionScale;
    }

    /** Total thermal power, fraction of rated: fission plus decay heat. */
    public double getTotalPowerFractionOfRated() {
        return getNeutronPowerFraction() + getDecayHeatFraction();
    }

    /** Total thermal power, MW. */
    public double getThermalPowerMW() {
        return getTotalPowerFractionOfRated() * config.ratedThermalMW;
    }

    /** Decay heat, MW. */
    public double getDecayHeatMW() {
        return getDecayHeatFraction() * config.ratedThermalMW;
    }

    /**
     * Thermal power the loaded fuel makes per unit fission rate, relative to the
     * {@value CoreLoading#EMPTY_CORE_HEAT_PER_FISSION_MEV} MeV the plant's rated
     * thermal power is quoted against. Dimensionless, exactly 1.0 for a core of
     * ordinary uranium fuel.
     *
     * <p>A measurement of what is loaded, and the number that explains an APRM
     * disagreeing with a heat balance after a refuelling — 1.0444 for a full
     * plutonium core, 1.0173 for MOX, 0.9862 for thorium, and exactly 1 for both
     * uranium fuels. Published so a control program can see the discrepancy it is
     * looking at rather than having to infer it.
     *
     * <p>Frozen between nodal refreshes like {@link #getBetaEffective()}, for the
     * same reason: it is a fission-rate-weighted average over the assemblies.
     */
    public double getHeatPerFissionScaleFactor() {
        return heatPerFissionScale;
    }

    /** Net reactivity this tick, dk/k. */
    public double getReactivityDkOverK() {
        return reactivity.getTotalDkOverK();
    }

    /** Net reactivity in dollars: rho over beta. A unit conversion, not a judgement. */
    public double getReactivityDollars() {
        return kinetics.reactivityInDollars(reactivity.getTotalDkOverK());
    }

    /** Every reactivity component separately, dk/k. */
    public ReactivityBalance.Breakdown getReactivityBreakdown() {
        return reactivity.breakdown();
    }

    /** Flux-weighted effective delayed neutron fraction currently in use. */
    public double getBetaEffective() {
        return kinetics.getBetaTotalFraction();
    }

    /** Effective prompt neutron lifetime, seconds. */
    public double getPromptLifetimeSeconds() {
        return kinetics.getPromptLifetimeSeconds();
    }

    /** Delayed neutron source, fraction-of-rated per second. */
    public double getDelayedSourcePerSecond() {
        return kinetics.getDelayedSourcePerSecond();
    }

    /** Copy of the six precursor concentrations. */
    public double[] getPrecursorConcentrations() {
        return kinetics.getPrecursorConcentrations();
    }

    /**
     * The <b>true</b> reactor period of the physics, seconds.
     *
     * <p>This is not what a control room sees and must not be published to the
     * peripheral. Indicated period comes from a {@link PeriodMeter} watching a
     * detector's own signal, so a saturated or mis-ranged channel produces a
     * garbage period — which is a real startup hazard and is preserved on
     * purpose. For the model's own diagnostics and for tests.
     */
    public double getTruePeriodSeconds() {
        return kinetics.getPeriodSeconds();
    }

    /** Implicit solves the last kinetics step performed. Numerical diagnostic. */
    public long getLastKineticsSubStepCount() {
        return kinetics.getLastStepSubStepCount();
    }

    /** Implicit denominator the last kinetics step used. Numerical diagnostic. */
    public double getLastKineticsDenominator() {
        return kinetics.getLastStepDenominator();
    }

    // ---------------------------------------------------------------
    // Measurements — thermal hydraulics
    // ---------------------------------------------------------------

    /** Reactor steam dome pressure, psig. */
    public double getPressurePsig() {
        return vessel.getPressurePsig();
    }

    /** Reactor steam dome pressure, psia. */
    public double getPressurePsia() {
        return vessel.getPressurePsia();
    }

    /** Rate of change of dome pressure, psi per second. */
    public double getPressureRateOfChangePsiPerSecond() {
        return vessel.getPressureRateOfChangePsiPerSecond();
    }

    /** Bulk coolant temperature, degrees C — saturation at dome pressure. */
    public double getCoolantTemperatureC() {
        return vessel.getSaturationTemperatureC();
    }

    /** Volume-average fuel temperature, degrees C. Drives Doppler. */
    public double getFuelTemperatureC() {
        return fuelThermal.getFuelTemperatureC();
    }

    /** Average cladding temperature, degrees C. */
    public double getCladTemperatureC() {
        return fuelThermal.getCladTemperatureC();
    }

    /** Highest cladding temperature ever reached, degrees C. Monotonic. */
    public double getPeakCladTemperatureC() {
        return fuelThermal.getPeakCladTemperatureC();
    }

    /**
     * Highest fuel temperature ever reached, degrees C. Monotonic, and the only
     * input to {@code FuelThermal.getPeakFuelTemperatureFractionOfMelt()} — it is
     * the model's record of how close the fuel came to melting, so it is carried
     * in {@link ReactorState} rather than reconstructed.
     */
    public double getPeakFuelTemperatureC() {
        return fuelThermal.getPeakFuelTemperatureC();
    }

    /** Cumulative zirconium oxidation, 0 to 1 of the core inventory. Monotonic. */
    public double getOxidationFraction() {
        return fuelThermal.getOxidationFraction();
    }

    /** Hydrogen generated by zirconium oxidation, kg. Monotonic. */
    public double getHydrogenGeneratedKg() {
        return fuelThermal.getHydrogenGeneratedKg();
    }

    /** Heat the zirconium-water reaction is adding, MW. */
    public double getZirconiumReactionPowerMW() {
        return fuelThermal.getZirconiumReactionPowerMW();
    }

    /** Core-average void fraction, 0 to 1. */
    public double getVoidFraction() {
        return voidModel.getCoreAverageVoidFraction();
    }

    /** Void fraction at the core exit, 0 to 1. */
    public double getExitVoidFraction() {
        return voidModel.getExitVoidFraction();
    }

    /** Flow quality at the core exit, kg steam per kg of core flow. */
    public double getExitQuality() {
        return voidModel.getExitQuality();
    }

    /** Boiling boundary height, fraction of active fuel height. */
    public double getBoilingBoundaryFraction() {
        return voidModel.getBoilingBoundaryFraction();
    }

    /** Core inlet subcooling, kJ/kg. */
    public double getCoreInletSubcoolingKJPerKg() {
        return voidModel.getCoreInletSubcoolingKJPerKg();
    }

    /** Net steam generation, kg/s. Negative when cold injection is condensing steam. */
    public double getSteamGenerationKgPerS() {
        return vessel.getSteamGenerationKgPerS();
    }

    /** Water inventory in the vessel, kg. */
    public double getLiquidMassKg() {
        return vessel.getLiquidMassKg();
    }

    /**
     * What the vessel level instrument reads, inches on the instrument-zero
     * scale. This is the only level a control program should be given, and it is
     * wrong during pressure and drywell temperature transients in exactly the way
     * a real differential-pressure cell is wrong.
     */
    public double getIndicatedLevelIn() {
        return vessel.getIndicatedLevelIn();
    }

    /**
     * Shutdown range level, 0 to +400 in, inches on the instrument-zero scale. A differential-pressure cell calibrated cold
     * [Columbia FSAR Am. 67 7.5.1.1.1, 14.2.12.3.16]: true when the vessel is cold, low when it is hot and pressurised. It
     * keeps reading over the flange inside the closed head (flange plus the rise of the water) and pegs at the head top; with
     * the head off it has no upper tap and the plant reports no reading. An
     * indication only.
     */
    public double getShutdownRangeLevelIn() {
        return vessel.getShutdownRangeLevelIn();
    }

    /** Top of the shutdown range for this vessel's build, inches: +400 on Columbia's proportions, more on a taller vessel. */
    public double getShutdownRangeTopIn() {
        return vessel.getShutdownRangeTopIn();
    }

    /**
     * Upset range level, 0 to +180 in. Calibrated hot, like the wide-range cell; pegged at both ends
     * [Columbia FSAR Am. 67 7.5.1.1.1]. An indication only.
     */
    public double getUpsetRangeLevelIn() {
        return vessel.getIndicatedLevelIn(PressureVessel.UPSET_RANGE);
    }

    /**
     * Fuel zone level, uncompensated, -310 to -110 in: the raw cell, calibrated cold (saturated water at 0 psig) as the FSAR
     * has it [Columbia FSAR Am. 67 7.5.1.1.1, 7.7.1.1.2.2e, Fig 5.3-3 note 3A]. Pegged at both ends; reads low when the
     * vessel is hot and pressurised. An indication only.
     */
    public double getFuelZoneLevelUncompensatedIn() {
        return vessel.getIndicatedLevelIn(PressureVessel.FUEL_ZONE_RANGE);
    }

    /**
     * Fuel zone level, compensated, -310 to -110 in: the same cell corrected for the actual pressure and water density, so it
     * reads true at any pressure. The FSAR text does not describe a compensation for this range; this is the corrected
     * reading a plant computer would compute. An indication only.
     */
    public double getFuelZoneLevelIn() {
        return vessel.getCompensatedLevelIn(PressureVessel.FUEL_ZONE_RANGE);
    }

    /** The actual two-phase free surface, inches on the instrument-zero scale. */
    public double getTwoPhaseLevelIn() {
        return vessel.getTwoPhaseLevelIn();
    }

    /**
     * Collapsed water level, inches on the instrument-zero scale — every void
     * squeezed out. The honest number, and the one the fuel feels.
     */
    public double getCollapsedLevelIn() {
        return vessel.getCollapsedLevelIn();
    }

    /** Fraction of the active fuel height above the collapsed level, 0 to 1. */
    public double getUncoveredFuelFraction() {
        return vessel.getUncoveredFuelFraction();
    }

    // ---------------------------------------------------------------
    // Measurements — pressure boundary condition [SPEC 7]
    // ---------------------------------------------------------------

    /**
     * The overpressure damage model: accumulated stress per pressure boundary
     * component, what has broken, and the current failure hazard.
     *
     * <p>Published in full because it is the one thing in this plant that
     * happens without the player asking. Every number on it is a measurement —
     * how much life a pipe has used, how long the vessel has been over design
     * pressure, what the per-second failure rate currently is. None of them is
     * an opinion about whether that is alright, and nothing in the model reacts
     * to any of them. Writing the alarm is the player's job, in Lua, against
     * exactly these getters.
     */
    public BoundaryStress getBoundaryStress() {
        return boundary;
    }

    /**
     * Severe accident progression past oxidation: cladding failure, melt and
     * relocation, lower head failure and core-concrete interaction. Persisted
     * separately from {@link ReactorState}, like the boundary damage, through
     * {@code SevereAccident.toArray()}.
     */
    public dev.bwr.core.accident.SevereAccident getSevereAccident() {
        return severeAccident;
    }

    /**
     * Primary containment atmosphere: hydrogen, oxygen, pressure, inerting,
     * venting and fission product releases. Persisted separately through
     * {@code ContainmentAtmosphere.toArray()}.
     */
    public dev.bwr.core.accident.ContainmentAtmosphere getContainment() {
        return containment;
    }

    /**
     * Every opening in the vessel this tick: the pressure-boundary breaks, plus
     * a breach at the bottom of the vessel once the lower head has failed.
     */
    private java.util.List<dev.bwr.core.boundary.BoundaryOpening> activeVesselOpenings() {
        var openings = boundary.activeOpenings();
        if (!severeAccident.isLowerHeadFailed()) {
            return openings;
        }
        var all = new java.util.ArrayList<>(openings);
        // The component tag is only a label inside the vessel solver; elevation
        // and ratings are what drive the discharge.
        all.add(new dev.bwr.core.boundary.BoundaryOpening(
                dev.bwr.core.boundary.BoundaryComponent.REACTOR_VESSEL_HEAD,
                dev.bwr.core.accident.SevereAccident.LOWER_HEAD_BREACH_ELEVATION_IN,
                dev.bwr.core.accident.SevereAccident.LOWER_HEAD_BREACH_LIQUID_FRACTION
                        * BoundaryStress.RATED_CORE_FLOW_KG_PER_S,
                dev.bwr.core.accident.SevereAccident.LOWER_HEAD_BREACH_STEAM_FRACTION
                        * BoundaryStress.RATED_STEAM_FLOW_KG_PER_S));
        return java.util.List.copyOf(all);
    }

    /** Steam that actually left through breaks in the pressure boundary last tick, kg/s. */
    public double getBreakSteamFlowKgPerS() {
        return lastBreakSteamFlowKgPerS;
    }

    /**
     * Water that actually left through breaks in the pressure boundary last
     * tick, kg/s. Falls to zero once the vessel is dry — the hole is still
     * there, there is simply nothing left to push through it.
     */
    public double getBreakLiquidFlowKgPerS() {
        return lastBreakLiquidFlowKgPerS;
    }

    /** Add measured heat rejected by a running RHR shutdown loop for the next vessel step. */
    public void addShutdownCoolingMW(double mw) {
        if (Double.isFinite(mw) && mw > 0.0) pendingShutdownCoolingMW += mw;
    }

    public double getShutdownCoolingMW() { return lastShutdownCoolingMW; }

    /**
     * The reactor water cleanup loop's effect on the vessel for the next tick: the heat it takes from the vessel net of
     * what its regenerative exchanger returns (MW, a sink like shutdown cooling), and the water it rejects (kg/s, a liquid
     * sink at the vessel's own enthalpy). Both accumulate over callers until the step consumes them. The water that
     * is drawn and returned is not a flow here: it leaves and comes back.
     */
    public void addCleanupLoop(double heatLossMW, double blowdownKgPerS) {
        if (Double.isFinite(heatLossMW) && heatLossMW > 0.0) pendingCleanupHeatMW += heatLossMW;
        if (Double.isFinite(blowdownKgPerS) && blowdownKgPerS > 0.0) pendingCleanupBlowdownKgPerS += blowdownKgPerS;
    }

    public double getCleanupBlowdownKgPerS() { return lastCleanupBlowdownKgPerS; }
    public double getCleanupHeatLossMW() { return lastCleanupHeatMW; }

    /** Fission gas a leaking bundle is putting into the coolant now, Bq/s per isotope (a copy). */
    public double[] getFuelGasSourceBqPerS() { return fuelGasBqPerS.clone(); }

    /** Bundles that started leaking since this core object was made (a seeded draw). */
    public int getBundlesLeaked() { return bundlesLeakedThisSession; }

    /** Number of loaded bundles that are leaking. */
    public int getLeakingBundleCount() { return loading.leakingCount(); }

    /** Seeds the draw that decides which bundles start leaking (the mod mixes the world seed and the controller position; tests give their own). */
    public void seedFuelWear(long seed) { wearRandom.setSeed(seed); }

    /** The in-vessel fission gas per isotope, Bq (a copy), for saving. */
    public double[] getFuelGasInVesselArray() { return fuelGasInVesselBq.clone(); }

    /** Restores the in-vessel fission gas from a save; ignores a bad record. */
    public void restoreFuelGas(double[] a) {
        if (a == null || a.length < fuelGasInVesselBq.length) return;
        for (int i = 0; i < fuelGasInVesselBq.length; i++) if (!Double.isFinite(a[i]) || a[i] < 0) return;
        System.arraycopy(a, 0, fuelGasInVesselBq, 0, fuelGasInVesselBq.length);
    }

    /** Fission gas now in the vessel's steam space, Bq. */
    public double getFuelGasInVesselBq() { double t = 0; for (double b : fuelGasInVesselBq) t += b; return t; }

    /**
     * The condenser took {@code steamKg} of steam: it carries away its share of the gas in the steam space. The share
     * is {@code 1 - exp(-steamKg / steam mass in the dome)}. Returns the gas, which is no longer in the vessel.
     */
    public dev.bwr.core.offgas.GasMix drawSteamBorneGas(double steamKg) {
        var out = new dev.bwr.core.offgas.GasMix();
        if (!(steamKg > 0) || !Double.isFinite(steamKg)) return out;
        double f = 1.0 - Math.exp(-steamKg / Math.max(100.0, vessel.getSteamMassKg()));
        for (int i = 0; i < fuelGasInVesselBq.length; i++) { out.bq[i] = fuelGasInVesselBq[i] * f; fuelGasInVesselBq[i] -= out.bq[i]; }
        return out;
    }

    /** Puts fission gas straight into the vessel (a test, or an operator-side tool). */
    public void addFuelGasBq(int isotope, double bq) {
        if (isotope >= 0 && isotope < fuelGasInVesselBq.length && Double.isFinite(bq) && bq > 0) fuelGasInVesselBq[isotope] += bq;
    }

    /** Coolant chemistry: conductivity, crud and the corrosion wear they cause. */
    public dev.bwr.core.chemistry.CoolantChemistry getChemistry() { return chemistry; }

    /** Conductivity of the reactor water, uS/cm. */
    public double getConductivityUsPerCm() { return chemistry.conductivityUsPerCm(vessel.getLiquidMassKg()); }

    /**
     * Feedwater actually reaching the vessel, kg/s. Differs from
     * {@link #getFeedwaterFlowKgPerS()} — which is what was commanded — once
     * the feedwater line has broken.
     */
    public double getDeliveredFeedwaterFlowKgPerS() {
        return feedwaterFlowKgPerS * boundary.feedwaterDeliveredFraction();
    }

    // ---------------------------------------------------------------
    // Measurements — poisons and fuel
    // ---------------------------------------------------------------

    /** Xe-135 inventory, atoms per cm3. */
    public double getXenonAtomsPerCm3() {
        return xenon.xenonAtomsPerCm3();
    }

    /** I-135 inventory, atoms per cm3. */
    public double getIodineAtomsPerCm3() {
        return xenon.iodineAtomsPerCm3();
    }

    /** Xenon inventory as a multiple of rated-power equilibrium. */
    public double getXenonFractionOfRatedEquilibrium() {
        return xenon.fractionOfRatedEquilibrium();
    }

    /** Core-average burnup, MWd per tonne of heavy metal. */
    public double getAverageBurnupMwdPerTonne() {
        return loading.averageBurnupMwdPerTonne();
    }

    /** Flux-weighted core k-infinity. */
    public double getAggregateKInfinity() {
        return loading.aggregateKInf();
    }

    /**
     * Multiplication factor of the loaded fuel with every rod withdrawn, cold
     * and clean: aggregate k-infinity times non-leakage.
     *
     * <p>Excludes rods, voids, Doppler, xenon and boron by construction — those
     * are reactivity terms the running plant adds on top. This is the narrower
     * question "is there anything left in the fuel", and it is the quantity
     * {@link #isEndOfCycle()} is defined against.
     */
    public double getKEffectiveAllRodsOut() {
        return loading.kEffAllRodsOut();
    }

    /**
     * End of cycle: the loaded fuel can no longer reach criticality with every
     * rod withdrawn (SPEC 2.3).
     *
     * <p>A measurement, not a judgement and not an instruction. It does not say
     * the plant should shut down, and it is not a trip: an operating core runs
     * out of usable margin well before this, because xenon, voids and fuel
     * temperature each subtract reactivity this figure ignores. Watching
     * {@link #getKEffectiveAllRodsOut()} approach 1 and planning an outage is the
     * player's job, in their own Lua.
     */
    public boolean isEndOfCycle() {
        return loading.isEndOfCycle();
    }

    /** The fuel actually loaded. The refuelling GUI and the burnup map read this. */
    public CoreLoading getCoreLoading() {
        return loading;
    }

    /** The tunables this core was built with. */
    public CoreConfig getConfig() {
        return config;
    }

    /** Simulated seconds since this core was created or last initialised. */
    public double getElapsedSeconds() {
        return elapsedSeconds;
    }

    /** Ticks stepped since this core was created or last initialised. */
    public long getTickCount() {
        return tickCount;
    }

    // ---------------------------------------------------------------
    // Measurements — nuclear instrumentation
    // ---------------------------------------------------------------

    /** Source range monitor channels, in panel order. */
    public List<SourceRangeMonitor> getSourceRangeMonitors() {
        return Collections.unmodifiableList(new ArrayList<>(Arrays.asList(sourceRangeMonitors)));
    }

    /** One source range monitor channel. */
    public SourceRangeMonitor getSourceRangeMonitor(int channel) {
        return sourceRangeMonitors[channel];
    }

    /** Indicated count rate on one source range monitor, counts per second. */
    public double getSourceRangeCountsPerSecond(int channel) {
        return sourceRangeMonitors[channel].getCountsPerSecond();
    }

    /** Intermediate range monitor channels, in panel order. */
    public List<IntermediateRangeMonitor> getIntermediateRangeMonitors() {
        return Collections.unmodifiableList(new ArrayList<>(Arrays.asList(intermediateRangeMonitors)));
    }

    /** One intermediate range monitor channel. */
    public IntermediateRangeMonitor getIntermediateRangeMonitor(int channel) {
        return intermediateRangeMonitors[channel];
    }

    /**
     * Move one IRM's range switch, 1 to 10.
     *
     * <p>Manual, always. Leaving an IRM on a low range while withdrawing rods is
     * a classic startup error and auto-ranging would delete the skill of avoiding
     * it along with the hazard. A control program is of course free to drive this
     * itself — that is the player writing their own auto-ranger, which is exactly
     * the intended division of labour.
     */
    public void setIntermediateRangeMonitorRange(int channel, int range) {
        intermediateRangeMonitors[channel].setRange(range);
    }

    /** Move every IRM's range switch at once. Still a manual actuator. */
    public void setAllIntermediateRangeMonitorRanges(int range) {
        for (IntermediateRangeMonitor irm : intermediateRangeMonitors) {
            irm.setRange(range);
        }
    }

    /**
     * Where every IRM's range switch is sitting, one detent number 1..10 per
     * channel in panel order.
     *
     * <p>Hardware state rather than a reading, which is why it is in
     * {@link ReactorState}: nothing in the plant puts a switch back where the
     * operator left it, so a reload that rebuilt the channels on their most
     * sensitive detent would be silently auto-ranging the whole rack.
     */
    public int[] getIntermediateRangeMonitorRanges() {
        int[] ranges = new int[intermediateRangeMonitors.length];
        for (int i = 0; i < ranges.length; i++) {
            ranges[i] = intermediateRangeMonitors[i].getRange();
        }
        return ranges;
    }

    /** Meter indication on one IRM, 0 to 125 divisions within its selected range. */
    public double getIntermediateRangeDivisions(int channel) {
        return intermediateRangeMonitors[channel].getScaleDivisions();
    }

    /** Average power range monitor channels, in panel order. */
    public List<AveragePowerRangeMonitor> getAveragePowerRangeMonitors() {
        return Collections.unmodifiableList(new ArrayList<>(Arrays.asList(averagePowerRangeMonitors)));
    }

    /** One average power range monitor channel. */
    public AveragePowerRangeMonitor getAveragePowerRangeMonitor(int channel) {
        return averagePowerRangeMonitors[channel];
    }

    /** Indicated power on one APRM, percent of rated. */
    public double getAveragePowerRangePercent(int channel) {
        return averagePowerRangeMonitors[channel].getPercentOfRated();
    }

    /**
     * Heat-balance thermal power, MW: the steam that actually left the vessel over the last step times the
     * enthalpy it carried away above feedwater, {@code m_steam * (h_steam(P) - h_feedwater)}.
     *
     * <h2>What this is, and is not</h2>
     * It is the plant calculation a reactor engineer does by hand to calibrate the APRMs, built only from
     * quantities a player can also read: steam flow leaving the vessel, dome pressure (for the saturated
     * steam enthalpy) and the feedwater temperature. It is <b>not</b> {@link #getThermalPowerMW()}, which is
     * the simulation's own bookkeeping of fission plus decay heat and which no real plant can read.
     *
     * <p>The two agree only when the plant is <b>steady</b>: steam out equals feedwater in and dome pressure
     * is not moving. During a transient the vessel stores or releases energy, so the heat balance lags or
     * leads the true power, exactly as a real one does, and a calibration made then is wrong. With no steam
     * leaving (no outlet, closed MSIVs) the heat balance reads zero whatever the core is doing. It also does
     * not count decay heat removed by shutdown cooling or heat lost to metal, and it knows nothing of a
     * breached boundary. Deciding when it can be trusted is the operator's job.
     */
    public double getHeatBalanceThermalPowerMW() {
        double steamKgPerS = vessel.getSteamRemovalKgPerS();
        double rise = Saturation.vapourEnthalpyKJPerKg(vessel.getPressurePsia())
                - vessel.getFeedwaterEnthalpyKJPerKg();
        if (!(steamKgPerS > 0.0) || !(rise > 0.0)) {
            return 0.0;
        }
        return steamKgPerS * rise / 1000.0;
    }

    /** {@link #getHeatBalanceThermalPowerMW()} as percent of rated thermal power, the units an APRM reads in. */
    public double getHeatBalancePercentOfRated() {
        return 100.0 * getHeatBalanceThermalPowerMW() / config.ratedThermalMW;
    }

    /**
     * Indicated minus heat balance for one APRM, percentage points of rated thermal power. Positive means
     * the channel reads high. A reading, not a verdict: it is meaningful only while
     * {@link #getHeatBalanceThermalPowerMW()} is.
     */
    public double getAveragePowerRangeHeatBalanceErrorPercent(int channel) {
        return getAveragePowerRangePercent(channel) - getHeatBalancePercentOfRated();
    }

    /** Gain adjustment factor of one APRM, 1.0 as built. */
    public double getAveragePowerRangeGain(int channel) {
        return averagePowerRangeMonitors[channel].getGainAdjustmentFactor();
    }

    /**
     * Sets one APRM's gain: the manual calibration step. Refuses a gain outside
     * [{@link AveragePowerRangeMonitor#MIN_OPERATOR_GAIN}, {@link AveragePowerRangeMonitor#MAX_OPERATOR_GAIN}]
     * or a channel that does not exist, and changes nothing. Nothing in the core ever calls this.
     *
     * @return whether the gain was applied
     */
    public boolean setAveragePowerRangeGain(int channel, double gain) {
        if (channel < 0 || channel >= averagePowerRangeMonitors.length) {
            return false;
        }
        return averagePowerRangeMonitors[channel].setOperatorGain(gain);
    }

    /** Period meter watching one source range monitor. */
    public PeriodMeter getSourceRangePeriodMeter(int channel) {
        return sourceRangePeriodMeters[channel];
    }

    /** Period meter watching one intermediate range monitor. */
    public PeriodMeter getIntermediateRangePeriodMeter(int channel) {
        return intermediateRangePeriodMeters[channel];
    }

    /** Indicated period from one source range channel, seconds. */
    public double getSourceRangePeriodSeconds(int channel) {
        return sourceRangePeriodMeters[channel].getPeriodSeconds();
    }

    /** Indicated period from one intermediate range channel, seconds. */
    public double getIntermediateRangePeriodSeconds(int channel) {
        return intermediateRangePeriodMeters[channel].getPeriodSeconds();
    }

    /** Indicated startup rate from one source range channel, decades per minute. */
    public double getSourceRangeStartupRateDecadesPerMinute(int channel) {
        return sourceRangePeriodMeters[channel].getStartupRateDecadesPerMinute();
    }

    /**
     * Period meter watching one average power range monitor — the rate-of-change
     * indication for the whole operating band.
     *
     * <p><b>Why the same instrument works on a percent-of-rated channel.</b> A
     * {@link PeriodMeter} is a log-derivative amplifier: it forms
     * {@code d(ln S)/dt} of whatever signal it is handed, and a logarithmic
     * derivative is blind to the units and to any constant multiplier. An APRM's
     * signal is {@code 100 * gain * (mean local flux) * n + gamma}, so the gain and
     * the percent scaling cancel in the ratio and the meter reads the same period
     * a count-rate channel would. Nothing about it needed rewriting for power
     * range, and building a second class would have been building the same
     * amplifier twice.
     *
     * <p>What does <i>not</i> cancel is the additive gamma background, and that is
     * a feature rather than a rounding error. A constant term in the numerator's
     * denominator drags the indicated inverse period down by a factor of
     * {@code (S - gamma)/S}: negligible at power, total at a few per cent of
     * rated, where the fission signal is smaller than the fission-product gamma
     * the chambers see. So an APRM period meter reads a period that is too long
     * exactly where {@link AveragePowerRangeMonitor} already documents itself as
     * worthless, and reads true where the channel is trustworthy. That is what
     * the real instrument does, for the same physical reason, and it is why the
     * intermediate range exists.
     *
     * <p>Two failure modes come with it, both preserved on purpose and neither
     * signalled. A channel pegged at
     * {@link AveragePowerRangeMonitor#METER_PEG_PERCENT} has a constant
     * indication, so its period meter reads <b>infinity while the core is
     * doubling</b> — the same lie a pegged IRM tells, arriving in the band where a
     * player is most likely to be flying on one channel. And an APRM whose LPRM
     * inputs have all been bypassed produces no signal at all, which shows up here
     * as {@link NeutronDetector.DetectorStatus#INOPERATIVE} rather than as a calm
     * infinite period. Cross-checking channels is the player's job, as everywhere
     * else in this package.
     *
     * <p>No setpoints, no short-period rod block, no thermal-hydraulic stability
     * detector. This is a number on a panel.
     */
    public PeriodMeter getAveragePowerRangePeriodMeter(int channel) {
        return averagePowerRangePeriodMeters[channel];
    }

    /**
     * Indicated period from one average power range channel, seconds. Positive
     * while indicated power is rising, negative while it is falling, and
     * {@link Double#POSITIVE_INFINITY} when it is steady — including when it is
     * steady because the movement is against its peg.
     */
    public double getAveragePowerRangePeriodSeconds(int channel) {
        return averagePowerRangePeriodMeters[channel].getPeriodSeconds();
    }

    /**
     * Indicated startup rate from one average power range channel, decades per
     * minute. Finite and continuous through the steady-flux centre of the scale,
     * which the period itself is not.
     */
    public double getAveragePowerRangeStartupRateDecadesPerMinute(int channel) {
        return averagePowerRangePeriodMeters[channel].getStartupRateDecadesPerMinute();
    }

    // ---------------------------------------------------------------
    // Component access, for the mod layer and for tests
    // ---------------------------------------------------------------

    public PointKinetics getKinetics() {
        return kinetics;
    }

    public ReactivityBalance getReactivityBalance() {
        return reactivity;
    }

    public RodWorth getRodWorth() {
        return rodWorth;
    }

    public VoidModel getVoidModel() {
        return voidModel;
    }

    public PressureVessel getPressureVessel() {
        return vessel;
    }

    public FuelThermal getFuelThermal() {
        return fuelThermal;
    }

    public DecayHeat getDecayHeat() {
        return decayHeat;
    }

    /** Activation of the water passing the core, for the radiation model of the steam lines and turbine. */
    public NitrogenSixteen getNitrogen16() {
        return nitrogen16;
    }

    public NodalPoisons getPoisons() {
        return poisons;
    }

    public Xenon getXenon() {
        return xenon;
    }

    /**
     * The nodal diffusion solve. Exposed so the multiblock can hand it the real
     * rod-to-lattice mapping from structure validation, and so a tritium rod can
     * declare its absorption.
     */
    public NodalFluxSolver getNodalFluxSolver() {
        return nodalFlux;
    }

    /**
     * The flux map as of the last spatial solve — per-assembly flux and fission
     * share, the axial shape, the eigenvalue and the peaking factors.
     *
     * <p>Deliberately <i>not</i> re-solved on read. This is the frozen shape the
     * kinetics has been running on since the last refresh, and reporting anything
     * else would be reporting a number the model is not using.
     *
     * <p>The <i>map</i> is not in {@link ReactorState} — it is a large derived
     * object over fuel, rods and void, all of which are persisted, so a reload
     * re-solves it rather than storing it. The handful of <i>scalars</i> the
     * kinetics actually runs on between refreshes are a different matter and are
     * all components of the record: effective beta, prompt lifetime, the per-rod
     * flux weights, the fuel excess reactivity and the Doppler coefficient. Those
     * are frozen values a restore must resume on rather than recompute, and this
     * accessor is the reason the distinction is easy to miss — a re-solved map is
     * fine, a re-solved constant is a snapshot that cannot reproduce itself.
     */
    public FluxSolution getFluxSolution() {
        return nodalFlux.lastSolution();
    }

    // ---------------------------------------------------------------
    // Persistence, client sync and the peripheral snapshot
    // ---------------------------------------------------------------

    /**
     * Immutable snapshot of everything the model holds. One record serves NBT
     * persistence, client sync and the CC:Tweaked readout — {@code SPEC.md}
     * section 0. The core never touches NBT.
     *
     * <p>Two things are brought up to date before the snapshot is taken, so that
     * the record is <b>self-consistent</b> rather than a mixture of quantities
     * from different points in the tick. The xenon integrator is flushed, since
     * it runs on a coarse interval of its own. And the reactivity balance is
     * re-closed, because the rho left over from {@link #step} was deliberately
     * evaluated at the <i>start</i> of the tick — before the pressure and fuel
     * temperature updates that this snapshot reports — and a rho that cannot be
     * reproduced from the state alongside it is a rho that changes when the world
     * is saved and loaded. Neither call alters the trajectory: the next
     * {@link #step} re-closes the balance from scratch regardless.
     */
    public ReactorState toState() {
        // No poison flush here, unlike the old lumped xenon: the spatial poisons feed the
        // flux solve, so a snapshot that integrated them would differ from the core it
        // was taken from. Their unintegrated buffer is part of the record instead.
        closeReactivityBalance();
        return new ReactorState(
                kinetics.getNeutronPowerFraction(),
                kinetics.getPrecursorConcentrations(),
                kinetics.getSourceStrengthPerSecond(),
                decayHeat.getFractionOfRated(),
                decayHeat.getGroupInventories(),
                fuelThermal.getFuelTemperatureC(),
                fuelThermal.getCladTemperatureC(),
                fuelThermal.getPeakCladTemperatureC(),
                fuelThermal.getPeakFuelTemperatureC(),
                fuelThermal.getOxidationFraction(),
                fuelThermal.getHydrogenGeneratedKg(),
                fuelThermal.getProtectiveArealMassKgPerM2(),
                vessel.getSaturationTemperatureC(),
                vessel.getPressurePsig(),
                voidModel.getCoreAverageVoidFraction(),
                // The void model's second lagged state, beside the void fraction
                // above. Recomputing it on restore could only put it at the
                // equilibrium for the restored operating point, which is exactly
                // where a core mid-transient is not.
                voidModel.getCoreInletEnthalpyKJPerKg(),
                coreFlowFraction,
                vessel.getCollapsedLevelIn(),
                xenon.xenonAtomsPerCm3(),
                xenon.iodineAtomsPerCm3(),
                boronPpm,
                loading.averageBurnupMwdPerTonne(),
                rodNotchIndex,
                accumulatorCharge,
                reactivity.getTotalDkOverK(),
                kinetics.getBetaTotalFraction(),
                kinetics.getPromptLifetimeSeconds(),
                // The third frozen output of the nodal solve, beside the effective
                // beta and prompt lifetime above. The rho recorded on the line
                // above was closed on exactly these weights, up to a second old;
                // re-solving for them on restore closes it on this second's
                // instead, and the record stops reproducing itself.
                rodWorth.getRodFluxWeights(),
                // The other two aggregates refreshFuelAggregates() freezes, and the
                // other two terms rho was closed on. Both are fission-rate-weighted
                // averages over the assemblies, so both are outputs of the same
                // solve as the three above and both go stale with it.
                reactivity.getFuelExcessReactivityDkOverK(),
                reactivity.getDopplerCoefficientPerCAtAnchor(),
                elapsedSeconds,
                scramActive,
                // Range switch positions, not readings. The detector signals are
                // deliberately absent from the record — a conditioning lag is a
                // filter, not plant state — but where the operator left the
                // switches is hardware, and nothing will put it back.
                getIntermediateRangeMonitorRanges(), rodPositionNotches,
                vessel.getMetalTemperatureC(), lprmState().encode(), rodLatchState(),
                poisons.toArray(secondsSinceAggregateRefresh));
    }

    /**
     * Restore a snapshot verbatim. A reactor mid-transient resumes mid-transient
     * — walking away suspends an accident, it does not cancel it
     * ({@code SPEC.md} section 11).
     *
     * <p>Two things are deliberately not restored from here.
     * <b>Fuel exposure</b> is item-side state: burnup and remaining gadolinia
     * live on the assembly items as data components ({@code SPEC.md} section 2.3)
     * so that shuffling works, and the block entity reloads them into the
     * {@link CoreLoading} before calling this. {@code burnupMwdPerTonne} in the
     * record is a readout of that, not the authority for it.
     * <b>Detector signals</b> are not restored because a signal-conditioning lag
     * is a filter, not plant state; the channels re-settle instantly here through
     * {@link #settleInstruments()}. Their <b>range switches</b> are a different
     * thing entirely and <i>are</i> restored — see below.
     *
     * <p>The <b>scram latch</b> is restored, and that is not a detail. It is what
     * selects the scram insertion path — accumulator charge or reactor-pressure
     * assist, ungated by CRD power and water — and it latches until
     * {@link #resetScram()}. Clearing it here used to make a save cancel a scram
     * in progress; a reactor mid-transient has to resume mid-transient.
     *
     * <p>The <b>peak fuel temperature</b> is restored from the record rather than
     * reconstructed. It cannot be reconstructed: heat flows fuel to clad, so peak
     * fuel is always above peak clad, and flooring it at the peak clad
     * temperature always understates it. A core that touched 2400 degC and cooled
     * came back reporting a peak near the saturation temperature, so every save
     * quietly un-melted the fuel and
     * {@code FuelThermal.getPeakFuelTemperatureFractionOfMelt()} — which is
     * computed from this and nothing else — forgot the accident had happened.
     *
     * <p>The <b>core inlet enthalpy</b> is restored rather than reconstructed,
     * and it is the second of the void model's two lagged states — the void
     * fraction is the other, and both now come back verbatim. A reconstruction
     * can only put a lag at its <em>equilibrium</em> for the restored operating
     * point, which is by definition where a core caught mid-transient is not:
     * the recirculation transit has not finished. Doing that gave a restored
     * core a boiling boundary of 0.66 where the original was running on 0.19,
     * and the axial void profile is what drives the nodal flux solve, so the
     * per-rod flux weights and with them {@code reactivityTotal} came back
     * differing from the record they were restored from — a snapshot that could
     * not reproduce itself. A record carrying zero predates this component and
     * falls back to the old equilibrium reconstruction, which is the behaviour
     * that save already had.
     *
     * <p>The <b>per-rod flux weights</b> are restored rather than re-solved, and
     * they are the third frozen output of the nodal solve to be put back verbatim
     * — {@code betaEff} and {@code promptLifetime} are the other two, and the
     * argument is identical for all three. That solve runs once every
     * {@link CoreConfig#nodalSolveIntervalTicks} ticks, 1 Hz by default, so
     * {@link #toState()} closes the reactivity balance it records on weights up to
     * a second old, while the re-solve below produces this second's. Those are not
     * the same numbers: on a core drifting after a scram all 177 of 177 rods
     * differed, by up to a part in 250, and
     * {@code RodWorth.totalInsertedWorthDkOverK} sums that difference over every
     * rod into a {@code reactivityTotal} an ulp or two away from the one recorded
     * beside it. A re-solve cannot fix that by being more accurate, because it is
     * not an approximation of the frozen weighting — it is a different, later one,
     * and a suspended core has to resume on the one it was suspended on. A record
     * that carries no weights predates the component and falls back to installing
     * the restore-time solve's own, which is the behaviour that save already had.
     *
     * <p>The <b>fuel excess reactivity</b> and the <b>Doppler coefficient</b> are
     * restored for the same reason, which completes the set: those two and the
     * three above are exactly the five things {@link #refreshNodalShape()} freezes,
     * and persisting three of five was the inconsistency. Both are
     * fission-rate-weighted averages over the assemblies, so both move with the
     * weighting, and {@code CoreLoading.weightedAverage} short-circuits a property
     * that is identical in every assembly — which hides the whole problem on a
     * fresh single-fuel core and only there. A core with a burnup gradient does not
     * qualify: at 1039 MWd/t the recomputed excess reactivity came back 5.6e-09
     * dk/k from the recorded one and carried all of it into
     * {@code reactivityTotal}; a mixed-fuel core was out by 5.0e-06 dk/k. The
     * Doppler coefficient is strictly negative for any fuel that exists, so a zero
     * is a record that predates the pair and both are recomputed from the loaded
     * fuel instead — the behaviour that save already had. The fuel itself stays
     * item-side authority throughout: these are readouts of it, restored so the
     * balance closes where it closed, not a second opinion about what is loaded.
     *
     * <p>The <b>IRM range switches</b> are restored for the same reason: ranging
     * is manual by design ({@code SPEC.md} section 9), so nothing in the plant
     * will put a switch back where the operator left it. The block entity builds
     * a fresh core on every chunk load, and a fresh core's channels sit on their
     * most sensitive detent — so not restoring them was <em>silent
     * auto-ranging</em>, and a mid-startup core came back with eight pegged
     * channels reading an infinite period. A record that carries no ranges at all
     * — a save that predates the component — leaves the switches wherever they
     * are rather than moving them.
     *
     * <p>Collet state also remembers the standing setpoint and whether a stroke
     * was still active. Restoring core physics alone does not energise a drive:
     * the mod reconnects its authoritative RodDemand through the drive network,
     * preserving completed versus in-flight commands. This prevents a reload
     * from silently driving an unlatched rod back to an old completed setpoint.
     *
     * @throws IllegalArgumentException if the rod or accumulator arrays do not
     *                                  match this core's rod count
     */
    public void fromState(ReactorState state) {
        if (state == null) {
            throw new IllegalArgumentException("state must not be null");
        }
        int[] notches = state.rodNotches();
        double[] charges = state.accumulatorCharge();
        if (notches.length != controlRodCount || charges.length != controlRodCount) {
            throw new IllegalArgumentException("state has " + notches.length + " rods and "
                    + charges.length + " accumulators, this core has " + controlRodCount
                    + "; reconcile the multiblock size before restoring");
        }

        kinetics.setSourceStrengthPerSecond(state.sourceStrength());
        kinetics.setPromptLifetimeSeconds(state.promptLifetime());
        if (!(Math.abs(state.betaEff() - kinetics.getBetaTotalFraction()) < 1.0e-15)) {
            kinetics.setDelayedNeutronData(delayedDataFor(state.betaEff()));
        }
        cachedAggregateBeta = kinetics.getBetaTotalFraction();
        kinetics.restoreState(state.neutronPower(), state.precursors());

        decayHeat.restoreGroupInventories(state.decayGroups());

        vessel.restorePressurePsig(state.pressurePsig());
        vessel.restoreMetalTemperatureC(state.metalTemperatureC());
        restoreCollapsedLevelExactly(state.waterLevelIn());
        // Chemistry is not part of ReactorState: an old save, or a state restored with no chemistry record beside it,
        // comes back clean for the water it holds (the mod then reads its own record over this).
        chemistry.reset(vessel.getLiquidMassKg());

        // Core inlet enthalpy is the void model's other lagged state and it comes
        // back verbatim, exactly like the void fraction below. It used to be
        // reconstructed as the equilibrium for the restored operating point,
        // which is the one place a core mid-transient is guaranteed not to be:
        // the recirculation transit had not finished, so the restored core got a
        // different subcooling, a different boiling boundary and exit void, a
        // different nodal flux shape and therefore per-rod flux weights and a
        // reactivityTotal that no longer matched the record it came from.
        //
        // Zero means a record written before this component existed. There is
        // nothing in such a save to restore, so it falls back to the old
        // equilibrium reconstruction — which is not an invented value, it is
        // precisely the behaviour that save already had. Zero is also not a
        // reachable enthalpy for water in a hot vessel, so it cannot collide
        // with a genuine persisted value.
        double persistedInletEnthalpyKJPerKg = state.coreInletEnthalpyKJPerKg();
        voidModel.restoreCoreInletEnthalpyKJPerKg(
                persistedInletEnthalpyKJPerKg > 0.0
                        ? persistedInletEnthalpyKJPerKg
                        : Saturation.liquidEnthalpyKJPerKg(
                                Saturation.psiaFromPsig(state.pressurePsig()))
                                - voidModel.equilibriumSubcooling(
                                        state.neutronPower() + state.decayHeatFraction(),
                                        state.coreFlowFraction(), state.pressurePsig()));
        // The two restore calls set the two LAGGED states and nothing else. The
        // axial geometry that hangs off them — boiling boundary, exit quality,
        // exit void, enthalpy rise — is algebraic and derived, and until it is
        // recomputed it is still whatever the constructor's hot-shutdown
        // initialisation left: boiling boundary 1.0 and exit void 0.0, which is
        // "no boiling anywhere". A zero-length update recomputes exactly that
        // geometry without advancing either lag, so the restore-time nodal solve
        // a few lines down sees the axial profile the core was actually running
        // on rather than a flooded one, and a Lua program polling immediately
        // after a reload does not read exit quality 0.0 on a core making
        // 1941 kg/s of steam.
        //
        // update() with dt = 0 snaps the core-average void onto the quasi-static
        // answer, so the exact persisted value has to be put back afterwards —
        // it is a lagged state and must survive the trip bit for bit.
        voidModel.update(state.neutronPower() + state.decayHeatFraction(),
                state.coreFlowFraction(), state.pressurePsig(), 0.0);
        voidModel.restoreCoreAverageVoidFraction(state.voidFraction());

        fuelThermal.restoreTemperatures(state.fuelTempC(), state.cladTempC());
        restoreOxidationExactly(state.peakCladTempC(), state.oxidationFraction(),
                state.hydrogenKg());
        // Must follow restoreOxidationExactly: restoreDamageState recomputes the
        // protective film from the reacted mass, which is right for a core that
        // has only ever grown oxide and wrong for one caught mid quench spike.
        fuelThermal.restoreProtectiveArealMassKgPerM2(state.protectiveOxideArealKgPerM2());
        // Also after restoreOxidationExactly, and for a related reason: every
        // restoreDamageState call in that search floors peak fuel at peak clad,
        // so a peak fuel temperature installed first would be raised and left
        // there. Installed afterwards it is an assignment, floored only at the
        // peak clad temperature that is now final — which is a genuine physical
        // floor, heat flowing fuel to clad. A record from before this component
        // existed carries 0.0 and therefore restores to exactly the old
        // reconstruction, no worse than it was.
        fuelThermal.restorePeakFuelTemperatureC(state.peakFuelTempC());

        // Spatial xenon and samarium. The average iodine and xenon always restore the
        // lumped readout; the cells and the samarium chain come from the poison state,
        // or, for a save without it, are rebuilt from the averages (see ReactorState).
        poisons.restoreLegacy(state.iodine(), state.xenon(), state.burnupMwdPerTonne() > 0.0);
        poisons.restoreArray(state.poisonState());
        nitrogen16.clear();
        boronPpm = state.boronPpm();

        coreFlowFraction = state.coreFlowFraction();
        recirculationFlowFractionDemand = state.coreFlowFraction();

        System.arraycopy(notches, 0, rodNotchIndex, 0, controlRodCount);
        System.arraycopy(charges, 0, accumulatorCharge, 0, controlRodCount);
        syncPhysicalRodPositions();
        double[] positions=state.rodPositionsNotches();
        if(positions.length!=0 && positions.length!=controlRodCount)
            throw new IllegalArgumentException("physical rod position array has wrong length");
        for(int r=0;r<positions.length;r++) {
            double value=positions[r];
            if(!Double.isFinite(value) || value<0 || value>NOTCH_SPANS)
                throw new IllegalArgumentException("physical rod position out of range: "+value);
            rodPositionNotches[r]=value;
        }
        Arrays.fill(rodNormalMotionAvailable,true);
        // The mod restores its standing command separately. Until it does, hold
        // between notches rather than inventing a reverse move to the last latch.
        Arrays.fill(rodDemandKnown,false);
        restoreRodLatchState(state.rodLatchState());


        // The scram latch is plant state and comes back latched. It used to be
        // cleared unconditionally here, which meant saving cancelled a scram: the
        // drives resumed unlatched at whatever notch they had reached, and with
        // the CRD bus de-energised — the ATWS case, where the scram path is the
        // only thing that could still move a rod — they stopped there for good
        // while the half-spent accumulators recharged over the evidence.
        //
        // Legacy snapshots reconstruct a holding setpoint; current snapshots keep
        // their saved setpoint dormant until the drive network reconnects it.
        scramActive = state.scramActive();
        if (scramActive) {
            Arrays.fill(rodNotchDemand, RodWorth.NOTCH_INDEX_FULLY_INSERTED);
        } else if (!savedRodCommands) {
            System.arraycopy(notches, 0, rodNotchDemand, 0, controlRodCount);
        }

        elapsedSeconds = state.elapsedSeconds();
        tickCount = 0L;
        // Resume the nodal refresh on the phase the saved core was on (carried in the poison state), so the spatial poisons, which
        // follow the flux shape, see the same shape at the same instants as the core they came from. Without it a restored core
        // integrated its xenon on a shape a tick out of step, and a slow state that remembers that never reconverges.
        secondsSinceAggregateRefresh = poisons.restoredRefreshPhase();
        discardPendingNodalRefresh();

        // The spatial flux map is derived, not persisted, so it is re-solved here
        // from the rods and void that were. Only the map: the scalars the solve
        // produced come back from the record verbatim above, because a restored
        // core must resume on the beta it was suspended on rather than on one
        // recomputed from a slightly different weighting.
        nodalFlux.setRodPositions(rodPositionNotches);
        nodalFlux.setVoidProfile(voidModel.getBoilingBoundaryFraction(),
                voidModel.getExitVoidFraction());
        loading.invalidateWeights();
        // Same reasoning as refreshNodalShape(): force the solve here rather than
        // leaving it to whichever aggregate read happens to want weights. Without
        // it a restored core has no flux map at all until the first aggregate
        // refresh a second later.
        loading.powerWeights();
        // The per-rod flux weights are the third frozen output of that solve, and
        // they come back from the record for the same reason the beta does. The
        // solve runs at 1 Hz, so toState() closed the recorded reactivity balance
        // on weights up to a second old while the re-solve just above has this
        // second's: on a core drifting after a scram all 177 of 177 differed, by
        // up to a part in 250, and totalInsertedWorthDkOverK sums that over every
        // rod into a reactivityTotal an ulp or two off the recorded one. Verbatim,
        // through restoreRodFluxWeights rather than setRodFluxWeights, because the
        // latter renormalises and that rescale is not the identity.
        //
        // A record carrying no weights predates the component. There is nothing in
        // it to restore, so the re-solve's own answer is installed instead —
        // precisely the behaviour that save already had, never an invented one.
        if (!restorePersistedRodFluxWeights(state.rodFluxWeights())) {
            installRodFluxWeights();
        }

        // The heat-per-fission scale is the fifth frozen aggregate and the one
        // that is recomputed here rather than restored, because {@link ReactorState}
        // has no component for it and adding one would change a canonical record
        // constructor the mod layer's NBT reader is compiled against. Recomputing
        // is exact for any core of one fuel — CoreLoading.weightedAverage
        // short-circuits a property identical in every assembly, so the answer does
        // not depend on the solve at all — which covers every shipped loading and
        // every core in the acceptance suite. A genuinely mixed core can come back
        // an ulp or two out, the same class of thing the excess reactivity and
        // Doppler components were made components to fix, and it is worth recording
        // that it is the remaining one. It cannot compound: unlike those two it
        // does not enter the reactivity balance, it only scales the heat, and
        // stepAggregateRefresh re-derives it from the loaded fuel a second later.
        heatPerFissionScale = loading.heatPerFissionScaleFactor();

        // The last two frozen aggregates, restored verbatim for the same reason as
        // the three above rather than recomputed from the fuel. Both are
        // fission-rate-weighted averages, so both depend on the flux weighting the
        // solve produced, and the restore-time solve produces a later one.
        //
        // CoreLoading.weightedAverage short-circuits a property with the same value
        // in every assembly, which hides this completely on a fresh single-fuel
        // core — and only there. A core that has run long enough to grow a burnup
        // gradient no longer qualifies: at 1039 MWd/t the recomputed excess
        // reactivity landed 5.6e-09 dk/k from the recorded one and put all of it
        // into reactivityTotal; a mixed-fuel core was out by 5.0e-06 dk/k.
        //
        // The Doppler coefficient is strictly negative — FuelType refuses a fuel
        // whose coefficient is not — so zero is unambiguously "no such key", and it
        // is the discriminator for the pair, which is written and read together.
        // Such a record predates the components and both are recomputed from the
        // loaded fuel, which is exactly what that save already got. NaN takes the
        // same branch, since it is not less than zero.
        //
        // The record stays a READOUT of the fuel and never the authority for it.
        // The assemblies are item-side state and the block entity reloads them
        // before this runs, so if the fuel in the core is somehow not the fuel the
        // record was written against, these two values are wrong for at most one
        // nodal interval: stepAggregateRefresh re-derives both from the fuel
        // actually loaded a second later, exactly as it does for the beta.
        if (state.dopplerCoefficientPerCAtAnchor() < 0.0) {
            reactivity.setFuelExcessReactivityDkOverK(state.fuelExcessReactivityDkOverK());
            reactivity.setDopplerCoefficientPerCAtAnchor(state.dopplerCoefficientPerCAtAnchor());
        } else {
            reactivity.setFuelExcessReactivityDkOverK(loading.excessReactivityAllRodsOutDkK());
            reactivity.setDopplerCoefficientPerCAtAnchor(loading.effectiveDopplerCoeffPerC());
        }
        closeReactivityBalance();

        // Before settleInstruments(), because the range switch decides what the
        // channel is settling onto: an IRM's indication is the flux divided by
        // the full scale of the selected detent, so settling first and ranging
        // afterwards would leave every channel showing the swing of a range
        // change nobody made.
        restoreIntermediateRangeMonitorRanges(state.intermediateRangeMonitorRanges());
        restoreLprms(dev.bwr.core.instrument.LprmState.decode(state.lprmState()));
        settleInstruments();
    }

    /**
     * Put the IRM range switches back where the operator left them.
     *
     * <p>Not an auto-ranger and not a decision: it copies persisted switch
     * positions back onto the switches, which is the opposite of ranging on the
     * plant's behalf. Ranging is manual by design and the absence of this call is
     * what made a reload move every switch to detent 1.
     *
     * <p>A shorter array than there are channels — a save from a smaller
     * instrument complement, or one that predates the component and carries none
     * — leaves the remaining switches wherever they are, which is the only
     * honest answer for a channel the record says nothing about. Detents outside
     * the switch's travel clamp, in {@link IntermediateRangeMonitor#setRange},
     * because a physical switch has nowhere else to go.
     */
    private void restoreIntermediateRangeMonitorRanges(int[] ranges) {
        int channels = Math.min(ranges.length, intermediateRangeMonitors.length);
        for (int i = 0; i < channels; i++) {
            intermediateRangeMonitors[i].setRange(ranges[i]);
        }
    }

    /**
     * Set the water inventory so the collapsed level reads exactly the persisted
     * figure.
     *
     * <p>Level and inventory are related by three multiplications, so a plain
     * round trip through them can land an ulp away from where it started. That is
     * invisible once and a slow drift after a hundred chunk reloads, so the
     * inversion is closed by iteration instead of trusted. Same reasoning as
     * {@link #restoreOxidationExactly}.
     */
    private void restoreCollapsedLevelExactly(double targetLevelIn) {
        vessel.setCollapsedLevelIn(targetLevelIn);
        double massPerInch = PressureVessel.METRES_PER_INCH * vessel.getLevelAreaM2()
                * Saturation.liquidDensityKgPerM3(vessel.getPressurePsia());
        if (!(massPerInch > 0.0)) {
            return;
        }
        double bestMass = vessel.getLiquidMassKg();
        double bestError = Math.abs(targetLevelIn - vessel.getCollapsedLevelIn());
        for (int i = 0; i < 8 && bestError != 0.0; i++) {
            double corrected =
                    vessel.getLiquidMassKg() + (targetLevelIn - vessel.getCollapsedLevelIn()) * massPerInch;
            if (!(corrected >= 0.0) || corrected == vessel.getLiquidMassKg()) {
                break;
            }
            vessel.restoreLiquidMassKg(corrected);
            double error = Math.abs(targetLevelIn - vessel.getCollapsedLevelIn());
            if (error < bestError) {
                bestError = error;
                bestMass = vessel.getLiquidMassKg();
            }
        }

        // The correction above is a Newton step against an approximate
        // derivative, and it lands within a few representable masses of the
        // answer rather than on it. Close the last few by walking the inventory
        // one double at a time: the persisted level came from some exact mass, so
        // that mass exists and reproduces the level bit for bit, and level is
        // monotonic in inventory so the walk knows which way to go and stops the
        // moment it stops improving. Without this the restored level lands a
        // handful of ulps out for some targets and exactly right for others,
        // which is the worst kind of nearly-correct: it survives most tests and
        // drifts across a hundred chunk reloads.
        vessel.restoreLiquidMassKg(bestMass);
        for (int i = 0; i < 64 && bestError != 0.0; i++) {
            double towards = (targetLevelIn > vessel.getCollapsedLevelIn()) ? Double.MAX_VALUE : 0.0;
            double stepped = Math.nextAfter(vessel.getLiquidMassKg(), towards);
            if (stepped == vessel.getLiquidMassKg() || !(stepped >= 0.0)) {
                break;
            }
            vessel.restoreLiquidMassKg(stepped);
            double error = Math.abs(targetLevelIn - vessel.getCollapsedLevelIn());
            if (!(error < bestError)) {
                break;
            }
            bestError = error;
            bestMass = stepped;
        }

        // The inversion is ambiguous by an inventory ulp or two, and it has to be
        // resolved deterministically or it is not an inversion.
        //
        // The level scale reads from an instrument zero 352 inches below the
        // water, so the reported figure is a ten-inch number computed by
        // subtracting a 352-inch offset from a 362-inch height. The bottom of the
        // mantissa goes with it: several consecutive representable inventories
        // produce the identical level, and the search above stops at whichever
        // one it happened to reach first. Walking down to the smallest inventory
        // that still reproduces the level exactly makes the choice a property of
        // the recorded number rather than of the search path — and in practice it
        // lands on the inventory the level came from, so a saved and reloaded
        // plant carries on with the same water in it rather than a few
        // femtogrammes more.
        for (int i = 0; i < 64 && bestError == 0.0; i++) {
            double lower = Math.nextAfter(bestMass, 0.0);
            if (!(lower > 0.0)) {
                break;
            }
            vessel.restoreLiquidMassKg(lower);
            if (targetLevelIn != vessel.getCollapsedLevelIn()) {
                break;
            }
            bestMass = lower;
        }
        vessel.restoreLiquidMassKg(bestMass);
    }

    /**
     * Restore the oxidation state so the reported fraction reads exactly the
     * persisted figure. {@code FuelThermal} stores reacted zirconium per unit
     * area and reports a fraction of the inventory, and that multiply-then-divide
     * is not exactly the identity in binary floating point. Damage state must
     * survive a reload unchanged, so the inversion is iterated.
     */
    private void restoreOxidationExactly(double peakCladTemperatureC,
                                         double targetFraction,
                                         double hydrogenKg) {
        double request = Math.max(0.0, Math.min(1.0, targetFraction));
        fuelThermal.restoreDamageState(peakCladTemperatureC, request, hydrogenKg);
        double bestRequest = request;
        double bestError = Math.abs(targetFraction - fuelThermal.getOxidationFraction());
        for (int i = 0; i < 8 && bestError != 0.0; i++) {
            double next = request + (targetFraction - fuelThermal.getOxidationFraction());
            if (next == request || !(next >= 0.0) || next > 1.0) {
                break;
            }
            request = next;
            fuelThermal.restoreDamageState(peakCladTemperatureC, request, hydrogenKg);
            double error = Math.abs(targetFraction - fuelThermal.getOxidationFraction());
            if (error < bestError) {
                bestError = error;
                bestRequest = request;
            }
        }
        fuelThermal.restoreDamageState(peakCladTemperatureC, bestRequest, hydrogenKg);
    }

    // ---------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------

    private void checkRodIndex(int rodIndex) {
        if (rodIndex < 0 || rodIndex >= controlRodCount) {
            throw new IllegalArgumentException(
                    "rod index out of range 0.." + (controlRodCount - 1) + ": " + rodIndex);
        }
    }

    private static double nonNegative(double value) {
        return (Double.isFinite(value) && value > 0.0) ? value : 0.0;
    }

    @Override
    public String toString() {
        return String.format(
                "ReactorCore[t=%.1fs n=%.4e (%.2f%% rated total) rho=%+.5f dk/k (%.2f$) "
                        + "P=%.1f psig / %.1f degC void=%.3f flow=%.2f level=%.1f in rods=%d]",
                elapsedSeconds, getNeutronPowerFraction(), 100.0 * getTotalPowerFractionOfRated(),
                getReactivityDkOverK(), getReactivityDollars(), getPressurePsig(),
                getCoolantTemperatureC(), getVoidFraction(), getCoreFlowFraction(),
                getIndicatedLevelIn(), rodNotchIndex[0]);
    }
}
