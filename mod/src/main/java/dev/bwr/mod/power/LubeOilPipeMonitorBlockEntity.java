package dev.bwr.mod.power;

import dev.bwr.mod.piping.OilLineNetwork;
import dev.bwr.mod.piping.OilLineNetwork.Role;
import dev.bwr.mod.registry.BwrBlockEntities;
import dev.bwr.mod.water.PipeProcessMonitorBlockEntity;
import dev.bwr.mod.world.LoadedWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * The Lube Oil Pipe Monitor's instrument: the temperature, pressure and flow of the oil in the line it sits in, two setpoints and the
 * two flags they raise (high oil temperature, low oil pressure). It only reports: nothing here trips, isolates, throttles or alarms
 * anything else, and the block passes oil exactly as a plain Lube Oil Pipe does.
 *
 * <h2>What it reads, and where each value comes from</h2>
 * Oil in this mod is not carried through the pipes: the oil sits in the Main Oil Tanks, and a pipe run (surveyed by
 * {@link OilLineNetwork}) says which pumps, tanks and sections it joins. The train step ({@link TurbineAuxTrain}) works out one header
 * pressure and one delivered flow per section and one oil temperature per tank. So the monitor surveys the run on each flange and reads
 * the equipment the run reaches (valves taken as they are, a shut one cuts the run):
 * <ul>
 *   <li><b>Pressure</b> (psig) is the header pressure of the supply the line is on: the bearing supply of each section it reaches
 *       ({@code Readout.oilPsig}) and the discharge of each Main Oil Tank it reaches ({@link TurbineAuxBlockEntity#psig()}), the highest of
 *       them. It is a reading of the supply, <i>inferred</i> from the equipment the line reaches, not measured along the pipe: a pipe
 *       has no pressure drop in this plant. A line that joins a supply but is cut off from it (a shut valve) reads 0. A return, suction or
 *       fill line has no pressure in this plant (the pressure law is the header's alone), so it reads none, and the pressure flag stays down.</li>
 *   <li><b>Flow</b> is the delivered flow of the same equipment ({@code Readout.pumpFlow}, {@link TurbineAuxBlockEntity#pumpFlow()}), in units
 *       of the flow the bearings need at rated speed (1.0 is just enough); the highest of the supplies the line reaches. Inferred likewise.</li>
 *   <li><b>Temperature</b> is that of the oil in the Main Oil Tanks the line reaches (a tank with oil in it), else the oil the reached sections'
 *       bearings sit in. The plant has one oil temperature per tank (the bearing heat goes into the tank), so the oil returning from the
 *       bearings is not hotter than the tank in this model: this is the tank's temperature, <i>inferred</i>, not a thermometer in the pipe.</li>
 * </ul>
 * Setpoints are saved ({@code HighTemperature}, {@code LowPressure}). The temperature flag holds until 90 % of its setpoint, the pressure
 * flag until the pressure is back over its setpoint over 90 %. A stopped plant has no oil pressure, so the pressure flag is up whenever
 * the pumps are off; the train's own alarm is only raised while the shaft turns, this one is the plain reading against your setpoint.
 */
public final class LubeOilPipeMonitorBlockEntity extends BlockEntity {
    /** The train's own alarm levels are the defaults. */
    public static final double DEFAULT_HIGH_TEMPERATURE_C = TurbineAuxTrain.ALARM_OIL_C;
    public static final double MIN_HIGH_TEMPERATURE_C = 0.0;
    public static final double MAX_HIGH_TEMPERATURE_C = 150.0;
    public static final double DEFAULT_LOW_PRESSURE_PSIG = TurbineAuxTrain.ALARM_OIL_PSIG;
    public static final double MIN_LOW_PRESSURE_PSIG = 0.0;
    public static final double MAX_LOW_PRESSURE_PSIG = 50.0;
    public static final double HYSTERESIS = PipeProcessMonitorBlockEntity.HYSTERESIS;
    public static final long SAMPLE_TICKS = PipeProcessMonitorBlockEntity.SAMPLE_TICKS;
    public static final long IDLE_SAMPLE_TICKS = PipeProcessMonitorBlockEntity.IDLE_SAMPLE_TICKS;
    public static final long WATCHED_TICKS = PipeProcessMonitorBlockEntity.WATCHED_TICKS;

    /**
     * One sample. {@code temperatureC} is NaN when the line reaches no oil; {@code pressureKnown} is false on a line that joins no supply
     * (then {@code psig} and {@code flow} are NaN); {@code flow} is in rated bearing flows.
     */
    public record Reading(boolean hasOil, double temperatureC, boolean pressureKnown, double psig, double flow, int tanks, int sections, long at) {
        public static final Reading NONE = new Reading(false, Double.NaN, false, Double.NaN, Double.NaN, 0, 0, Long.MIN_VALUE);
        public double temperatureF() { return Double.isFinite(temperatureC) ? temperatureC * 9.0 / 5.0 + 32.0 : Double.NaN; }
    }

    private double highTemperatureC = DEFAULT_HIGH_TEMPERATURE_C;
    private double lowPressurePsig = DEFAULT_LOW_PRESSURE_PSIG;
    private boolean temperatureFlag, pressureFlag;

    private Reading reading = Reading.NONE;
    private long sampledAt = Long.MIN_VALUE;
    private long watchedAt = Long.MIN_VALUE;

    public LubeOilPipeMonitorBlockEntity(BlockPos pos, BlockState state) {
        super(BwrBlockEntities.LUBE_OIL_PIPE_MONITOR.get(), pos, state);
    }

    // ---- setpoints and flags

    public double highTemperatureSetpointC() { return highTemperatureC; }
    public double highTemperatureSetpointF() { return highTemperatureC * 9.0 / 5.0 + 32.0; }
    public double lowPressureSetpointPsig() { return lowPressurePsig; }

    public boolean setHighTemperatureSetpointC(double celsius) {
        if (!(celsius >= MIN_HIGH_TEMPERATURE_C) || celsius > MAX_HIGH_TEMPERATURE_C) return false;
        if (celsius != highTemperatureC) { highTemperatureC = celsius; setChanged(); evaluate(reading); }
        return true;
    }

    public boolean setHighTemperatureSetpointF(double fahrenheit) {
        return Double.isFinite(fahrenheit) && setHighTemperatureSetpointC((fahrenheit - 32.0) * 5.0 / 9.0);
    }

    public boolean setLowPressureSetpointPsig(double psig) {
        if (!(psig >= MIN_LOW_PRESSURE_PSIG) || psig > MAX_LOW_PRESSURE_PSIG) return false;
        if (psig != lowPressurePsig) { lowPressurePsig = psig; setChanged(); evaluate(reading); }
        return true;
    }

    /** The high oil temperature flag: the oil is at or above its setpoint (with hysteresis). A signal only. */
    public boolean isHighTemperature() { reading(); return temperatureFlag; }

    /** The low oil pressure flag: the pressure of a supply line is under its setpoint (with hysteresis). Never up on a line with no pressure reading. A signal only. */
    public boolean isLowPressure() { reading(); return pressureFlag; }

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

    public boolean hasOil() { return reading().hasOil(); }
    /** The oil temperature, degrees C; NaN when the line reaches no oil. */
    public double temperatureC() { return reading().temperatureC(); }
    public double temperatureF() { return reading().temperatureF(); }
    /** The line pressure, psig; NaN on a line with none (return, suction, fill) or no supply. */
    public double pressurePsig() { return reading().psig(); }
    /** The delivered flow, in rated bearing flows (1.0 is just enough for the bearings at rated speed); NaN on a line with none. */
    public double flow() { return reading().flow(); }
    public String fluid() { return reading().hasOil() ? "lube oil" : "none"; }

    public void invalidate() { sampledAt = Long.MIN_VALUE; }
    /** The game tick of the latest sample, for tests; Long.MIN_VALUE before the first. */
    public long sampledAtTick() { return sampledAt; }

    public void serverTick() {
        if (level == null) return;
        long now = level.getGameTime();
        // never read: watchedAt is the sentinel, and now - MIN_VALUE overflows to look like a fresh read
        long every = watchedAt != Long.MIN_VALUE && now - watchedAt <= WATCHED_TICKS ? SAMPLE_TICKS : IDLE_SAMPLE_TICKS;
        if (sampledAt == Long.MIN_VALUE || now - sampledAt >= every || now < sampledAt) sample(now);
    }

    // ---- sampling

    private static boolean supplyRole(Role r) { return r == Role.TANK_DISCHARGE || r == Role.SECTION_SUPPLY; }
    private static boolean tankRole(Role r) { return r == Role.TANK_DISCHARGE || r == Role.TANK_RETURN || r == Role.TANK_SUCTION || r == Role.TANK_FILL; }

    private TurbineAuxBlockEntity tankAt(BlockPos p) {
        return LoadedWorld.blockEntity(level, p) instanceof TurbineAuxBlockEntity t && !t.isRemoved() && t.kind() == TurbineAuxBlock.Kind.LUBE_OIL ? t : null;
    }

    private PowerModuleBlockEntity sectionAt(BlockPos p) {
        BlockState s = LoadedWorld.state(level, p);
        return s != null && s.getBlock() instanceof PowerModuleBlock b && b.controller(level, p, s) instanceof PowerModuleBlockEntity m && !m.isRemoved() ? m : null;
    }

    private void sample(long now) {
        sampledAt = now;
        BlockState state = getBlockState();
        if (!(state.getBlock() instanceof LubeOilPipeMonitorBlock) || !level.isLoaded(worldPosition)) return;
        Direction.Axis axis = state.getValue(LubeOilPipeMonitorBlock.AXIS);
        Direction toNegative = Direction.get(Direction.AxisDirection.NEGATIVE, axis);
        var a = OilLineNetwork.survey(level, worldPosition, toNegative);
        var b = OilLineNetwork.survey(level, worldPosition, toNegative.getOpposite());
        List<OilLineNetwork.End> topo = new ArrayList<>(a.topo), live = new ArrayList<>(a.live);
        for (var e : b.topo) if (!topo.contains(e)) topo.add(e);
        for (var e : b.live) if (!live.contains(e)) live.add(e);

        boolean joinsSupply = false;
        for (var e : topo) joinsSupply |= supplyRole(e.role());
        double psig = Double.NaN, flow = Double.NaN;
        if (joinsSupply) {
            // joined to a supply: the highest the reachable supplies give, and nothing at all when a shut valve cuts them off
            psig = 0;
            flow = 0;
            for (var e : live) {
                if (!supplyRole(e.role())) continue;
                if (e.role() == Role.TANK_DISCHARGE) {
                    var t = tankAt(e.pos());
                    if (t == null) continue;
                    psig = Math.max(psig, t.psig());
                    flow = Math.max(flow, t.pumpFlow());
                } else {
                    var m = sectionAt(e.pos());
                    if (m == null) continue;
                    psig = Math.max(psig, m.aux().oilPsig);
                    flow = Math.max(flow, m.aux().pumpFlow);
                }
            }
        }

        // temperature: the tanks the line reaches (with oil in them), else the oil the reached sections' bearings sit in
        List<TurbineAuxBlockEntity> tanks = new ArrayList<>();
        List<PowerModuleBlockEntity> sections = new ArrayList<>();
        for (var e : live) {
            if (tankRole(e.role())) {
                var t = tankAt(e.pos());
                if (t != null && t.oilLitres() > 0 && !tanks.contains(t)) tanks.add(t);
            } else if (e.role() == Role.SECTION_SUPPLY || e.role() == Role.SECTION_DRAIN) {
                var m = sectionAt(e.pos());
                if (m != null && m.aux().oilFed && Double.isFinite(m.aux().oilC) && !sections.contains(m)) sections.add(m);
            }
        }
        double t = Double.NaN, sum = 0;
        if (!tanks.isEmpty()) {
            for (var tank : tanks) sum += tank.oilC();
            t = sum / tanks.size();
        } else if (!sections.isEmpty()) {
            for (var m : sections) sum += m.aux().oilC;
            t = sum / sections.size();
        }
        reading = new Reading(Double.isFinite(t), t, joinsSupply, psig, flow, tanks.size(), sections.size(), now);
        evaluate(reading);
    }

    /** A low flag is up under its setpoint, and holds up to the setpoint over {@link #HYSTERESIS} once up. */
    public static boolean lowFlagFor(double value, double setpoint, boolean raised) {
        return value < setpoint || raised && value < setpoint / HYSTERESIS;
    }

    private void evaluate(Reading r) {
        if (r == Reading.NONE || level == null || level.isClientSide()) return;
        double t = r.temperatureC();
        temperatureFlag = Double.isFinite(t) && PipeProcessMonitorBlockEntity.flagFor(t, highTemperatureC, temperatureFlag);
        pressureFlag = r.pressureKnown() && Double.isFinite(r.psig()) && lowFlagFor(r.psig(), lowPressurePsig, pressureFlag);
        BlockState state = getBlockState();
        boolean alarm = temperatureFlag || pressureFlag;
        if (state.getBlock() instanceof LubeOilPipeMonitorBlock && state.getValue(LubeOilPipeMonitorBlock.ALARM) != alarm)
            level.setBlock(worldPosition, state.setValue(LubeOilPipeMonitorBlock.ALARM, alarm), 3);
    }

    // ---- saving

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (highTemperatureC != DEFAULT_HIGH_TEMPERATURE_C) tag.putDouble("HighTemperature", highTemperatureC);
        if (lowPressurePsig != DEFAULT_LOW_PRESSURE_PSIG) tag.putDouble("LowPressure", lowPressurePsig);
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        highTemperatureC = DEFAULT_HIGH_TEMPERATURE_C;
        lowPressurePsig = DEFAULT_LOW_PRESSURE_PSIG;
        if (tag.contains("HighTemperature", Tag.TAG_ANY_NUMERIC)) {
            double v = tag.getDouble("HighTemperature");
            if (v >= MIN_HIGH_TEMPERATURE_C && v <= MAX_HIGH_TEMPERATURE_C) highTemperatureC = v;
        }
        if (tag.contains("LowPressure", Tag.TAG_ANY_NUMERIC)) {
            double v = tag.getDouble("LowPressure");
            if (v >= MIN_LOW_PRESSURE_PSIG && v <= MAX_LOW_PRESSURE_PSIG) lowPressurePsig = v;
        }
        sampledAt = Long.MIN_VALUE;
    }
}
