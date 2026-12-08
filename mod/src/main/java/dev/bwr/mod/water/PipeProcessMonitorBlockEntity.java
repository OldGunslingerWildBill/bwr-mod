package dev.bwr.mod.water;

import dev.bwr.core.chemistry.CoolantChemistry;
import dev.bwr.core.radiation.DoseModel;
import dev.bwr.mod.piping.PipeTopology;
import dev.bwr.mod.radiation.RadiationField;
import dev.bwr.mod.reactor.FormedReactorRegistry;
import dev.bwr.mod.registry.BwrBlockEntities;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.rwcu.CoolantCrudRadiation;
import dev.bwr.mod.world.LiveCapabilities;
import dev.bwr.mod.world.LoadedWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * The Pipe Process Monitor's instrument: radiation and temperature of the water in the line it sits in, two setpoints and
 * the two flags they raise. It only reports. Nothing here trips, isolates, throttles or alarms anything else.
 *
 * <h2>What it measures, and how (PIPE-MONITOR in the guide)</h2>
 * Water in this mod is not carried through pipes: a pump drains a tank or machine and fills another, and the pipe survey
 * ({@link PipeTopology}) says which. So the monitor reads the two sides of the line it sits in. Each flange is surveyed
 * with the cached pipe graph out to the machines at its far ends (tanks, pumps, exchangers: whatever holds water and offers a
 * fluid handler). It samples them every {@link #SAMPLE_TICKS} ticks, and every {@link #IDLE_SAMPLE_TICKS} when nobody is
 * looking:
 * <ul>
 *   <li><b>Flow</b> is inferred as water that leaves the machines on one side while the same amount arrives on the other
 *       (so it sees tank-to-tank transfers and pumped lines, and no flow in a line that is merely full). The side water leaves
 *       is upstream. kg/s and gpm.</li>
 *   <li><b>Temperature</b> is that of the water leaving the upstream machines (ThermalWater enthalpy, mixed by mass), which is what
 *       is in the pipe. With no flow it is the mass-weighted temperature of the water on both sides, shown as stagnant.</li>
 *   <li><b>Radiation</b> is what a detector strapped to the pipe would see: the water in the line (the activated crud of the
 *       reactor coolant, from {@link CoolantChemistry}, when the line is joined to a vessel water port and the water is not
 *       flowing into the vessel) plus the local field from everything else ({@link RadiationField}). Water carries no
 *       activity of its own in this mod, and the N-16 of the steam is in the steam lines; so a clean line (river water,
 *       condensate) reads the local field only.</li>
 * </ul>
 * Setpoints are saved ({@code HighRadiation}, {@code HighTemperature}); the flags hold until 90 % of their setpoint.
 */
public final class PipeProcessMonitorBlockEntity extends BlockEntity {
    public static final double DEFAULT_HIGH_RADIATION = 1.0;
    public static final double MIN_HIGH_RADIATION = 0.001;
    public static final double MAX_HIGH_RADIATION = 1.0e6;
    public static final double DEFAULT_HIGH_TEMPERATURE_C = 90.0;
    public static final double MIN_HIGH_TEMPERATURE_C = 0.0;
    public static final double MAX_HIGH_TEMPERATURE_C = 400.0;
    public static final double HYSTERESIS = 0.9;
    public static final long SAMPLE_TICKS = 10L;
    public static final long IDLE_SAMPLE_TICKS = 40L;
    /** A reading counts as watched for this long after a read, ticks. */
    public static final long WATCHED_TICKS = 100L;
    /** Water in one block of the line, kg (a bore of about half a metre). */
    public static final double LINE_WATER_KG_PER_BLOCK = 200.0;
    /** The detector's distance from the water, metres. */
    public static final double DETECTOR_DISTANCE_M = 0.5;
    /** Flow seen this recently still counts, ticks (a transfer comes in bursts). */
    private static final long FLOW_HOLD_TICKS = 60L;
    /** Water density used to turn kg/s into gpm, kg/m3 (a litre of water is a kilogram). */
    private static final double KG_PER_S_TO_GPM = 15.850323;

    /** One sample. {@code temperatureC} is NaN when the line holds no water on either side. */
    public record Reading(boolean hasWater, double temperatureC, boolean flowing, double flowKgPerS, Direction towards,
                          double lineDose, double fieldDose, boolean reactorLine, long at) {
        public static final Reading NONE = new Reading(false, Double.NaN, false, 0, null, 0, 0, false, Long.MIN_VALUE);
        public double totalDose() { return lineDose + fieldDose; }
        public double temperatureF() { return Double.isFinite(temperatureC) ? temperatureC * 9.0 / 5.0 + 32.0 : Double.NaN; }
        public double flowGpm() { return flowKgPerS * KG_PER_S_TO_GPM; }
    }

    private double highRadiation = DEFAULT_HIGH_RADIATION;
    private double highTemperatureC = DEFAULT_HIGH_TEMPERATURE_C;
    private boolean radiationFlag;
    private boolean temperatureFlag;

    private Reading reading = Reading.NONE;
    private long sampledAt = Long.MIN_VALUE;
    private long watchedAt = Long.MIN_VALUE;
    private Map<Long, Double> previousMass = Map.of();
    private long previousAt = Long.MIN_VALUE;
    private double lastFlow;
    private long lastFlowAt = Long.MIN_VALUE;
    private Direction lastDirection;
    private double lastUpstreamC = Double.NaN;

    public PipeProcessMonitorBlockEntity(BlockPos pos, BlockState state) {
        super(BwrBlockEntities.PIPE_PROCESS_MONITOR.get(), pos, state);
    }

    // ---- setpoints and flags

    public double highRadiationSetpoint() { return highRadiation; }
    public double highTemperatureSetpointC() { return highTemperatureC; }
    public double highTemperatureSetpointF() { return highTemperatureC * 9.0 / 5.0 + 32.0; }

    public boolean setHighRadiationSetpoint(double msvPerH) {
        if (!(msvPerH >= MIN_HIGH_RADIATION) || msvPerH > MAX_HIGH_RADIATION) return false;
        if (msvPerH != highRadiation) { highRadiation = msvPerH; setChanged(); evaluate(reading); }
        return true;
    }

    public boolean setHighTemperatureSetpointC(double celsius) {
        if (!(celsius >= MIN_HIGH_TEMPERATURE_C) || celsius > MAX_HIGH_TEMPERATURE_C) return false;
        if (celsius != highTemperatureC) { highTemperatureC = celsius; setChanged(); evaluate(reading); }
        return true;
    }

    public boolean setHighTemperatureSetpointF(double fahrenheit) {
        return Double.isFinite(fahrenheit) && setHighTemperatureSetpointC((fahrenheit - 32.0) * 5.0 / 9.0);
    }

    /** The high radiation flag: the dose rate from the water in the line (not the local field) is at or above its setpoint (with hysteresis). A signal only. */
    public boolean isHighRadiation() { reading(); return radiationFlag; }

    /** The high temperature flag: the line water is at or above its setpoint (with hysteresis). A signal only. */
    public boolean isHighTemperature() { reading(); return temperatureFlag; }

    // ---- readings

    /** Marks the monitor as being looked at, so it samples at the quick rate for a while. */
    public void observe() {
        if (level != null) watchedAt = level.getGameTime();
    }

    /** The latest sample, at most {@link #SAMPLE_TICKS} old; a read counts as looking. Empty on a client. */
    public Reading reading() {
        if (level == null || level.isClientSide()) return Reading.NONE;
        long now = level.getGameTime();
        watchedAt = now;
        if (sampledAt == Long.MIN_VALUE || now - sampledAt >= SAMPLE_TICKS || now < sampledAt) sample(now);
        return reading;
    }

    public double radiation() { return reading().totalDose(); }
    public double lineRadiation() { return reading().lineDose(); }
    public double fieldRadiation() { return reading().fieldDose(); }
    public double temperatureC() { double t = reading().temperatureC(); return Double.isFinite(t) ? t : 0.0; }
    public double temperatureF() { double t = reading().temperatureF(); return Double.isFinite(t) ? t : 32.0; }
    public boolean hasWater() { return reading().hasWater(); }
    public boolean flowing() { return reading().flowing(); }
    public double flowKgPerS() { return reading().flowKgPerS(); }
    public double flowGpm() { return reading().flowKgPerS() * KG_PER_S_TO_GPM; }
    public String fluid() { return reading().hasWater() ? "water" : "none"; }

    public void invalidate() { sampledAt = Long.MIN_VALUE; }
    /** The game tick of the latest sample, for tests; Long.MIN_VALUE before the first. */
    public long sampledAtTick() { return sampledAt; }
    /** What the flow inference remembers, for test messages. */
    public String debugState() { return "previousMass=" + previousMass + " previousAt=" + previousAt + " sampledAt=" + sampledAt + " lastFlow=" + lastFlow + " lastFlowAt=" + lastFlowAt; }

    public void serverTick() {
        if (level == null) return;
        long now = level.getGameTime();
        // never read: watchedAt is the sentinel, and now - MIN_VALUE overflows to look like a fresh read
        long every = watchedAt != Long.MIN_VALUE && now - watchedAt <= WATCHED_TICKS ? SAMPLE_TICKS : IDLE_SAMPLE_TICKS;
        if (sampledAt == Long.MIN_VALUE || now - sampledAt >= every || now < sampledAt) sample(now);
    }

    // ---- sampling

    private record Held(long key, IFluidHandler handler, double massKg, double temperatureC) {}

    private record Side(List<Held> held, List<BlockPos> reactorPorts) {
        double mass() { double m = 0; for (Held h : held) m += h.massKg; return m; }
    }

    private Side survey(Direction face) {
        List<Held> held = new ArrayList<>();
        List<BlockPos> ports = new ArrayList<>();
        var graph = PipeTopology.get(level, worldPosition, face, false, true);
        if (graph.truncated()) return new Side(held, ports);
        var unique = Collections.newSetFromMap(new IdentityHashMap<IFluidHandler, Boolean>());
        for (var route : PipeTopology.routes(level, graph)) {
            var end = route.node();
            if (end.kind() != PipeTopology.Kind.END || route.opening() <= 0) continue;
            BlockPos p = end.pos();
            BlockState s = LoadedWorld.state(level, p);
            if (s == null) continue;
            if (s.is(BwrBlocks.RPV_WATER_INJECTION_PORT.get())) ports.add(p.immutable());
            var handler = Capabilities.FluidHandler.BLOCK.getCapability(level, p, s, LoadedWorld.blockEntity(level, p), end.face());
            var identity = LiveCapabilities.fluidIdentity(handler);
            if (identity == null || !unique.add(identity)) continue;
            double kg = 0, energy = 0;
            for (int i = 0; i < identity.getTanks(); i++) {
                var stack = identity.getFluidInTank(i);
                if (stack.isEmpty() || !stack.is(Fluids.WATER)) continue;
                kg += stack.getAmount();
                energy += stack.getAmount() * ThermalWater.enthalpy(stack);
            }
            double c = kg > 0 ? dev.bwr.core.thermal.WaterInventory.temperature(energy / kg) : Double.NaN;
            held.add(new Held(p.asLong(), identity, kg, c));
        }
        return new Side(held, ports);
    }

    private void sample(long now) {
        sampledAt = now;
        BlockState state = getBlockState();
        if (!(state.getBlock() instanceof PipeProcessMonitorBlock) || !level.isLoaded(worldPosition)) return;
        Direction.Axis axis = state.getValue(PipeProcessMonitorBlock.AXIS);
        Direction toNegative = Direction.get(Direction.AxisDirection.NEGATIVE, axis);
        Direction toPositive = toNegative.getOpposite();
        Side a = survey(toNegative), b = survey(toPositive);

        // flow: what the machines on one side lost is what the other gained
        double dt = previousAt == Long.MIN_VALUE ? 0 : (now - previousAt) / 20.0;
        double lossA = 0, lossB = 0, gainA = 0, gainB = 0;
        Map<Long, Double> mass = new HashMap<>();
        Map<Long, Double> lost = new HashMap<>();
        if (dt > 0 && dt <= 5.0) {
            for (Side side : List.of(a, b)) {
                boolean isA = side == a;
                for (Held h : side.held) {
                    Double before = previousMass.get(h.key);
                    if (before == null) continue;
                    double delta = h.massKg - before;
                    if (delta < 0) { lost.merge(h.key, -delta, Double::sum); if (isA) lossA -= delta; else lossB -= delta; }
                    else if (isA) gainA += delta; else gainB += delta;
                }
            }
        }
        for (Side side : List.of(a, b)) for (Held h : side.held) mass.put(h.key, h.massKg);
        previousMass = mass;
        previousAt = now;
        double toward = Math.min(lossA, gainB), back = Math.min(lossB, gainA);
        if (dt > 0 && Math.max(toward, back) > 0.5) {
            boolean forward = toward >= back;
            lastFlow = Math.max(toward, back) / dt;
            lastFlowAt = now;
            lastDirection = forward ? toPositive : toNegative;
            Side upstream = forward ? a : b;
            double w = 0, t = 0;
            for (Held h : upstream.held) {
                double l = lost.getOrDefault(h.key, 0.0);
                if (l > 0 && Double.isFinite(h.temperatureC)) { w += l; t += l * h.temperatureC; }
            }
            if (w > 0) lastUpstreamC = t / w;
        }
        boolean flowing = lastFlowAt != Long.MIN_VALUE && now - lastFlowAt <= FLOW_HOLD_TICKS;

        boolean hasWater = a.mass() + b.mass() > 0;
        double temperature;
        if (flowing && Double.isFinite(lastUpstreamC)) temperature = lastUpstreamC;
        else {
            double w = 0, t = 0;
            for (Side side : List.of(a, b)) for (Held h : side.held) if (h.massKg > 0 && Double.isFinite(h.temperatureC)) { w += h.massKg; t += h.massKg * h.temperatureC; }
            temperature = w > 0 ? t / w : Double.NaN;
        }

        // radiation: the crud in a reactor coolant line, plus the field
        List<BlockPos> ports = new ArrayList<>(a.reactorPorts);
        ports.addAll(b.reactorPorts);
        boolean intoVessel = flowing && lastDirection != null && (lastDirection == toNegative ? !a.reactorPorts.isEmpty() : !b.reactorPorts.isEmpty());
        double line = 0;
        boolean reactorLine = !ports.isEmpty() && !intoVessel;
        if (reactorLine) line = crudDose(ports);
        double field = RadiationField.read(level, Vec3.atCenterOf(worldPosition)).total();
        reading = new Reading(hasWater, temperature, flowing, flowing ? lastFlow : 0, flowing ? lastDirection : null, line, field, reactorLine, now);
        if (!flowing) lastFlow = 0;
        evaluate(reading);
    }

    /** What a detector at the pipe reads from reactor coolant of this activity (Bq in the whole vessel inventory of water), mSv/h. */
    public static double crudDoseMsvPerH(double activityBq, double liquidKg) {
        double bqPerKg = activityBq / Math.max(liquidKg, 1.0e3);
        double watts = bqPerKg * LINE_WATER_KG_PER_BLOCK * CoolantChemistry.GAMMA_WATTS_PER_BQ;
        return DoseModel.pointSourceMsvPerH(watts, DETECTOR_DISTANCE_M, CoolantCrudRadiation.TRANSMISSION);
    }

    /** The dose of the circulating crud's gamma in the water of this block of line, mSv/h, at the detector. */
    private double crudDose(List<BlockPos> ports) {
        for (var reactor : FormedReactorRegistry.controllers(level)) {
            var structure = reactor.structure();
            var core = reactor.core();
            if (structure == null || core == null) continue;
            boolean mine = false;
            for (BlockPos port : ports) if (structure.waterInjectionPositions().contains(port)) { mine = true; break; }
            if (!mine) continue;
            return crudDoseMsvPerH(core.getChemistry().getActivityBq(), core.getLiquidMassKg());
        }
        return 0;
    }

    /** A flag is up at or above its setpoint, and holds down to {@link #HYSTERESIS} of it once up. */
    public static boolean flagFor(double value, double setpoint, boolean raised) {
        return value >= setpoint || raised && value >= setpoint * HYSTERESIS;
    }

    private void evaluate(Reading r) {
        if (r == Reading.NONE || level == null || level.isClientSide()) return;
        // the radiation flag follows the water in the line only; the field and the total are readings
        radiationFlag = flagFor(r.lineDose(), highRadiation, radiationFlag);
        double t = r.temperatureC();
        temperatureFlag = Double.isFinite(t) && flagFor(t, highTemperatureC, temperatureFlag);
        BlockState state = getBlockState();
        boolean alarm = radiationFlag || temperatureFlag;
        if (state.getBlock() instanceof PipeProcessMonitorBlock && state.getValue(PipeProcessMonitorBlock.ALARM) != alarm)
            level.setBlock(worldPosition, state.setValue(PipeProcessMonitorBlock.ALARM, alarm), 3);
    }

    // ---- saving

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (highRadiation != DEFAULT_HIGH_RADIATION) tag.putDouble("HighRadiation", highRadiation);
        if (highTemperatureC != DEFAULT_HIGH_TEMPERATURE_C) tag.putDouble("HighTemperature", highTemperatureC);
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        highRadiation = DEFAULT_HIGH_RADIATION;
        highTemperatureC = DEFAULT_HIGH_TEMPERATURE_C;
        if (tag.contains("HighRadiation", Tag.TAG_ANY_NUMERIC)) {
            double v = tag.getDouble("HighRadiation");
            if (v >= MIN_HIGH_RADIATION && v <= MAX_HIGH_RADIATION) highRadiation = v;
        }
        if (tag.contains("HighTemperature", Tag.TAG_ANY_NUMERIC)) {
            double v = tag.getDouble("HighTemperature");
            if (v >= MIN_HIGH_TEMPERATURE_C && v <= MAX_HIGH_TEMPERATURE_C) highTemperatureC = v;
        }
        sampledAt = Long.MIN_VALUE;
        previousAt = Long.MIN_VALUE;
        previousMass = Map.of();
    }
}
