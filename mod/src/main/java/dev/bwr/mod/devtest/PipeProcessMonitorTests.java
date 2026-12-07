package dev.bwr.mod.devtest;

import dev.bwr.core.radiation.DoseModel;
import dev.bwr.mod.piping.PipeTopology;
import dev.bwr.mod.radiation.RadiationSources;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.signal.SignalProviders;
import dev.bwr.mod.water.PipeProcessMonitorBlock;
import dev.bwr.mod.water.PipeProcessMonitorBlockEntity;
import dev.bwr.mod.water.ThermalWater;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The Pipe Process Monitor: it sits in a water line and the line works as before, it reads the temperature and flow of the water and the
 * radiation at the pipe, its flags follow the setpoints with hysteresis, and it shows up as signals and as a CC peripheral.
 */
@GameTestHolder("bwrcavity")
@PrefixGameTestTemplate(false)
public final class PipeProcessMonitorTests {
    private PipeProcessMonitorTests() {
    }

    private static final int X = 412_000;

    private static void pipes(ServerLevel l, BlockPos a, BlockPos b) {
        for (var p : BlockPos.betweenClosed(a, b)) l.setBlock(p.immutable(), BwrBlocks.HIGH_PRESSURE_WATER_PIPE.get().defaultBlockState(), 3);
    }

    private static PipeProcessMonitorBlockEntity monitorAt(ServerLevel l, BlockPos at, Direction.Axis axis) {
        l.removeBlock(at, false);
        l.setBlock(at, BwrBlocks.PIPE_PROCESS_MONITOR.get().defaultBlockState().setValue(PipeProcessMonitorBlock.AXIS, axis), 3);
        return (PipeProcessMonitorBlockEntity) l.getBlockEntity(at);
    }

    private static void clear(ServerLevel l, BlockPos a, BlockPos b) {
        for (var p : BlockPos.betweenClosed(a, b)) l.removeBlock(p.immutable(), false);
    }

    private static void near(GameTestHelper h, double actual, double expected, double tolerance, String what) {
        h.assertTrue(Math.abs(actual - expected) <= tolerance, what + ": " + actual + " (expected " + expected + " +- " + tolerance + ")");
    }

    /** tank A - pipes - monitor - pipes - tank B along +X, the monitor in the middle. */
    private record Line(ServerLevel l, BlockPos a, BlockPos at, BlockPos b, PipeProcessMonitorBlockEntity monitor,
                        dev.bwr.mod.eccs.CondensateStorageTankBlockEntity tankA, dev.bwr.mod.eccs.CondensateStorageTankBlockEntity tankB) {
        static Line build(GameTestHelper h, int z) {
            var l = h.getLevel();
            var a = new BlockPos(X + 400, 200, X + z);
            // the chunks the line stands in stay loaded while the test waits (the blocks are far from the test structure)
            for (int dx : new int[] {0, 8, 14}) l.setChunkForced((a.getX() + dx) >> 4, a.getZ() >> 4, true);
            clear(l, a.offset(-2, -2, -2), a.offset(14, 3, 2));
            l.setBlock(a, BwrBlocks.CONDENSATE_STORAGE_TANK.get().defaultBlockState(), 3);
            pipes(l, a.east(1), a.east(3));
            var at = a.east(4);
            var m = monitorAt(l, at, Direction.Axis.X);
            pipes(l, a.east(5), a.east(7));
            var b = a.east(8);
            l.setBlock(b, BwrBlocks.CONDENSATE_STORAGE_TANK.get().defaultBlockState(), 3);
            return new Line(l, a, at, b, m, (dev.bwr.mod.eccs.CondensateStorageTankBlockEntity) l.getBlockEntity(a),
                    (dev.bwr.mod.eccs.CondensateStorageTankBlockEntity) l.getBlockEntity(b));
        }

        void remove() {
            clear(l, a, b);
            for (int dx : new int[] {0, 8, 14}) l.setChunkForced((a.getX() + dx) >> 4, a.getZ() >> 4, false);
        }
    }

    // ---------------------------------------------------------------------------------------------------- in the line

    @GameTest(template = "empty", templateNamespace = "bwrcavity", timeoutTicks = 200)
    public static void theMonitorIsInTheLineAndTheLineWorksAsBefore(GameTestHelper h) {
        var l = h.getLevel();
        var start = new BlockPos(X + 400, 200, X + 40);
        clear(l, start.offset(-1, -2, -2), start.offset(12, 3, 2));
        pipes(l, start, start.east(3));
        var end = start.east(9);
        pipes(l, start.east(4), start.east(8));
        l.setBlock(end, BwrBlocks.CONDENSATE_STORAGE_TANK.get().defaultBlockState(), 3);
        var plain = PipeTopology.get(l, start, null, false, false);
        h.assertTrue(plain.ends().stream().anyMatch(n -> n.pos().equals(end)), "the plain line reaches the tank");
        var plainRoute = PipeTopology.routes(l, plain).stream().filter(r -> r.node().pos().equals(end)).findFirst().orElseThrow();
        // now the middle pipe becomes a monitor
        var at = start.east(5);
        var m = monitorAt(l, at, Direction.Axis.X);
        var graph = PipeTopology.get(l, start, null, false, false);
        h.assertTrue(graph != plain && !graph.truncated(), "placing it rebuilds the survey");
        h.assertTrue(graph.ends().stream().anyMatch(n -> n.pos().equals(end)), "the line still reaches the tank through the monitor");
        h.assertTrue(graph.edges().keySet().stream().anyMatch(n -> n.kind() == PipeTopology.Kind.VALVE && n.pos().equals(at)), "the monitor is a node of the water graph");
        var route = PipeTopology.routes(l, graph).stream().filter(r -> r.node().pos().equals(end)).findFirst().orElseThrow();
        near(h, route.opening(), plainRoute.opening(), 1.0e-12, "it never throttles: the same opening as plain pipe");
        h.assertTrue(route.waterValves().isEmpty() && route.valves().isEmpty(), "it is not a controlled route (no valve on it)");
        // the pipes beside it draw an arm to it, and it takes water on its flanges only
        h.assertTrue(l.getBlockState(at.west()).getValue(net.minecraft.world.level.block.PipeBlock.EAST)
                && l.getBlockState(at.east()).getValue(net.minecraft.world.level.block.PipeBlock.WEST), "the pipes join it");
        var state = l.getBlockState(at);
        h.assertTrue(((PipeProcessMonitorBlock) state.getBlock()).acceptsWaterLineOn(state, Direction.EAST)
                && ((PipeProcessMonitorBlock) state.getBlock()).acceptsWaterLineOn(state, Direction.WEST)
                && !((PipeProcessMonitorBlock) state.getBlock()).acceptsWaterLineOn(state, Direction.UP)
                && !((PipeProcessMonitorBlock) state.getBlock()).acceptsWaterLineOn(state, Direction.NORTH), "two flanges, no side ports");
        h.assertTrue(!dev.bwr.mod.steam.SteamLineNetwork.acceptsLineOn(state, Direction.EAST), "it is not steam hardware");
        // taken out again, the line breaks, and put back it joins
        l.removeBlock(at, false);
        h.assertTrue(PipeTopology.get(l, start, null, false, false).ends().stream().noneMatch(n -> n.pos().equals(end)), "removed, the line is open");
        clear(l, start, end);
        h.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "bwrcavity", timeoutTicks = 200)
    public static void aMonitorLiesAlongTheWayItIsPlacedAndSavesItsSetpoints(GameTestHelper h) {
        var l = h.getLevel();
        var at = new BlockPos(X + 400, 200, X + 60);
        var m = monitorAt(l, at, Direction.Axis.Z);
        h.assertTrue(m.setHighRadiationSetpoint(2.5) && m.setHighTemperatureSetpointC(120), "setpoints accepted");
        h.assertTrue(!m.setHighRadiationSetpoint(0) && !m.setHighRadiationSetpoint(Double.NaN) && !m.setHighTemperatureSetpointC(500)
                && !m.setHighTemperatureSetpointC(-1) && !m.setHighTemperatureSetpointF(Double.NaN), "out of range or not a number is refused");
        near(h, m.highTemperatureSetpointF(), 248.0, 1.0e-9, "120 C is 248 F");
        CompoundTag tag = m.saveWithFullMetadata(l.registryAccess());
        h.assertTrue(tag.getDouble("HighRadiation") == 2.5 && tag.getDouble("HighTemperature") == 120.0, "saved: " + tag);
        var again = new PipeProcessMonitorBlockEntity(at, l.getBlockState(at));
        again.loadWithComponents(tag, l.registryAccess());
        h.assertTrue(again.highRadiationSetpoint() == 2.5 && again.highTemperatureSetpointC() == 120.0, "loaded back");
        var old = new PipeProcessMonitorBlockEntity(at, l.getBlockState(at));
        old.loadWithComponents(new CompoundTag(), l.registryAccess());
        h.assertTrue(old.highRadiationSetpoint() == PipeProcessMonitorBlockEntity.DEFAULT_HIGH_RADIATION
                && old.highTemperatureSetpointC() == PipeProcessMonitorBlockEntity.DEFAULT_HIGH_TEMPERATURE_C, "no tag: the defaults");
        var state = l.getBlockState(at);
        h.assertTrue(((PipeProcessMonitorBlock) state.getBlock()).acceptsWaterLineOn(state, Direction.NORTH)
                && !((PipeProcessMonitorBlock) state.getBlock()).acceptsWaterLineOn(state, Direction.EAST), "along Z");
        l.removeBlock(at, false);
        h.succeed();
    }

    // ---------------------------------------------------------------------------------------------------- temperature and flow

    @GameTest(template = "empty", templateNamespace = "bwrcavity", timeoutTicks = 400)
    public static void itReadsTheTemperatureAndFlowOfWaterMovingThroughTheLine(GameTestHelper h) {
        var line = Line.build(h, 80);
        var a = line.tankA().tank();
        var b = line.tankB().tank();
        a.fill(ThermalWater.atTemperature(20_000, 80.0), IFluidHandler.FluidAction.EXECUTE);
        b.fill(ThermalWater.atTemperature(5_000, 20.0), IFluidHandler.FluidAction.EXECUTE);
        var m = line.monitor();
        var first = m.reading();
        h.assertTrue(first.hasWater() && !first.flowing(), "water on both sides, nothing moving: " + first);
        near(h, first.temperatureC(), (20_000 * 80.0 + 5_000 * 20.0) / 25_000, 3.0, "still water reads the mass-weighted temperature of both sides");
        h.runAfterDelay(4, () -> {
            var moved = a.drain(1_000, IFluidHandler.FluidAction.EXECUTE);
            b.fill(moved, IFluidHandler.FluidAction.EXECUTE);
        });
        h.runAfterDelay(14, () -> {
            var r = m.reading();
            h.assertTrue(r.flowing() && r.towards() == Direction.EAST, "water went from the west tank to the east tank: " + r + " A=" + a.getFluidAmount() + " B=" + b.getFluidAmount() + " " + m.debugState());
            near(h, r.temperatureC(), 80.0, 1.0, "the passing water is the hot water that left the west tank");
            near(h, r.temperatureF(), 176.0, 2.0, "in Fahrenheit");
            h.assertTrue(r.flowKgPerS() > 100 && Math.abs(r.flowGpm() - r.flowKgPerS() * 15.850323) < 1e-6, "a flow in kg/s and gpm: " + r.flowKgPerS());
            h.assertTrue(m.fluid().equals("water"), "the fluid is water");
        });
        h.runAfterDelay(100, () -> {
            var r = m.reading();
            h.assertTrue(!r.flowing() && r.flowKgPerS() == 0.0, "no more movement, no flow: " + r);
            h.assertTrue(r.temperatureC() > 40 && r.temperatureC() < 80, "stagnant: the water on both sides: " + r.temperatureC());
            line.remove();
            h.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = "bwrcavity", timeoutTicks = 200)
    public static void anEmptyLineHasNoFluidAndNoTemperature(GameTestHelper h) {
        var line = Line.build(h, 100);
        var r = line.monitor().reading();
        h.assertTrue(!r.hasWater() && Double.isNaN(r.temperatureC()) && line.monitor().fluid().equals("none") && !line.monitor().isHighTemperature(),
                "nothing in the tanks: " + r);
        line.remove();
        h.succeed();
    }

    // ---------------------------------------------------------------------------------------------------- radiation and flags

    @GameTest(template = "empty", templateNamespace = "bwrcavity", timeoutTicks = 200)
    public static void itReadsTheLocalFieldAndItsFlagsFollowTheSetpointsWithHysteresis(GameTestHelper h) {
        var line = Line.build(h, 120);
        var l = line.l();
        var m = line.monitor();
        Object owner = new Object();
        double perWatt = DoseModel.pointSourceMsvPerH(1.0, 2.0, 1.0);
        try {
            m.invalidate();
            double background = m.radiation();
            h.assertTrue(!m.isHighRadiation(), "no flag at background (" + background + " mSv/h)");
            h.assertTrue(m.lineRadiation() == 0.0 && !m.reading().reactorLine(), "a clean line has no activity of its own");
            RadiationSources.emit(l, owner, Vec3.atCenterOf(line.at()).add(2.0, 0.0, 0.0), 1.5 / perWatt, 1.0);
            m.invalidate();
            near(h, m.fieldRadiation(), 1.5, 0.05, "the field at the monitor");
            near(h, m.radiation(), 1.5, 0.05, "the total is the field on a clean line");
            h.assertTrue(m.isHighRadiation() && l.getBlockState(line.at()).getValue(PipeProcessMonitorBlock.ALARM), "above the 1 mSv/h setpoint: flag up, lamp on");
            RadiationSources.emit(l, owner, Vec3.atCenterOf(line.at()).add(2.0, 0.0, 0.0), 0.95 / perWatt, 1.0);
            m.invalidate();
            h.assertTrue(m.isHighRadiation(), "0.95 is under the setpoint but above 90 % of it: the flag holds");
            RadiationSources.emit(l, owner, Vec3.atCenterOf(line.at()).add(2.0, 0.0, 0.0), 0.8 / perWatt, 1.0);
            m.invalidate();
            h.assertTrue(!m.isHighRadiation() && !l.getBlockState(line.at()).getValue(PipeProcessMonitorBlock.ALARM), "0.8 is below 90 %: the flag drops");
            h.assertTrue(m.setHighRadiationSetpoint(0.5), "setpoint accepted");
            m.invalidate();
            h.assertTrue(m.isHighRadiation(), "moving the setpoint down raises the flag");
        } finally {
            RadiationSources.clear(l, owner);
        }
        // coolant activity: the crud dose of a reactor line is the pipe's own and scales with the activity
        double low = PipeProcessMonitorBlockEntity.crudDoseMsvPerH(1.0e12, 3.0e5), high = PipeProcessMonitorBlockEntity.crudDoseMsvPerH(1.0e13, 3.0e5);
        h.assertTrue(low > 0 && Math.abs(high / low - 10.0) < 1e-6, "ten times the activity, ten times the dose: " + low + " " + high);
        h.assertTrue(PipeProcessMonitorBlockEntity.crudDoseMsvPerH(0, 3.0e5) == 0.0, "no activity, no dose");
        line.remove();
        h.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "bwrcavity", timeoutTicks = 400)
    public static void theTemperatureFlagFollowsItsSetpointWithHysteresis(GameTestHelper h) {
        var line = Line.build(h, 140);
        var m = line.monitor();
        var a = line.tankA().tank();
        a.fill(ThermalWater.atTemperature(20_000, 95.0), IFluidHandler.FluidAction.EXECUTE);
        m.invalidate();
        h.assertTrue(m.isHighTemperature() && h.getLevel().getBlockState(line.at()).getValue(PipeProcessMonitorBlock.ALARM), "95 C against the 90 C default: flag and lamp");
        h.assertTrue(m.setHighTemperatureSetpointC(100) && m.isHighTemperature(), "setpoint 100 C: 95 is above 90 % of it, so the raised flag holds");
        h.assertTrue(m.setHighTemperatureSetpointC(120) && !m.isHighTemperature(), "setpoint 120 C: 95 is below 90 % of it, the flag drops");
        a.drain(20_000, IFluidHandler.FluidAction.EXECUTE);
        a.fill(ThermalWater.atTemperature(20_000, 40.0), IFluidHandler.FluidAction.EXECUTE);
        m.invalidate();
        h.assertTrue(!m.isHighTemperature() && !h.getLevel().getBlockState(line.at()).getValue(PipeProcessMonitorBlock.ALARM), "40 C: no flag, lamp off");
        line.remove();
        h.succeed();
    }

    // ---------------------------------------------------------------------------------------------------- signals and CC

    @GameTest(template = "empty", templateNamespace = "bwrcavity", timeoutTicks = 200)
    public static void itOffersAnalogSignalsFlagsAndSetpointCommandsToTheWrench(GameTestHelper h) {
        var line = Line.build(h, 160);
        var m = line.monitor();
        line.tankA().tank().fill(ThermalWater.atTemperature(20_000, 95.0), IFluidHandler.FluidAction.EXECUTE);
        m.invalidate();
        var signals = SignalProviders.of(m);
        h.assertTrue(signals != null, "the monitor is a signal device");
        for (String key : new String[] {"radiation", "line_radiation", "temperature", "flow", "high_radiation", "high_temperature", "flowing", "radiation_setpoint", "temperature_setpoint"})
            h.assertTrue(signals.read(key).isPresent(), "signal " + key);
        near(h, signals.read("temperature").getAsDouble(), 95.0, 2.0, "the temperature signal");
        h.assertTrue(signals.read("high_temperature").getAsDouble() == 1.0 && signals.read("high_radiation").getAsDouble() == 0.0, "the flags are booleans");
        h.assertTrue(signals.commands().stream().anyMatch(c -> c.key().equals("radiation_setpoint")) && signals.commands().stream().anyMatch(c -> c.key().equals("temperature_setpoint")),
                "the setpoints are commands");
        h.assertTrue(signals.signals().stream().filter(s -> s.key().equals("temperature")).findFirst().map(s -> dev.bwr.mod.signal.Quantity.of(s)).isPresent(), "temperature has a quantity");
        line.remove();
        h.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "bwrcavity", timeoutTicks = 200)
    public static void aComputerReadsTheMonitor(GameTestHelper h) throws Exception {
        if (!net.neoforged.fml.ModList.get().isLoaded("computercraft")) {
            h.succeed();
            return;
        }
        var line = Line.build(h, 180);
        line.tankA().tank().fill(ThermalWater.atTemperature(20_000, 60.0), IFluidHandler.FluidAction.EXECUTE);
        PipeProcessMonitorCcChecks.verify(h, line.at(), line.monitor());
        line.remove();
        h.succeed();
    }
}
