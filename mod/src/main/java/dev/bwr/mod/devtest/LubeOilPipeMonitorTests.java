package dev.bwr.mod.devtest;

import dev.bwr.core.turbine.TurbineAux;
import dev.bwr.mod.piping.OilLineNetwork;
import dev.bwr.mod.piping.OilLineNetwork.Role;
import dev.bwr.mod.power.LubeOilPipeMonitorBlock;
import dev.bwr.mod.power.LubeOilPipeMonitorBlockEntity;
import dev.bwr.mod.power.LubeOilValveBlock;
import dev.bwr.mod.power.TurbineAuxBlock;
import dev.bwr.mod.power.TurbineAuxBlockEntity;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.signal.SignalProviders;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.PipeBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The Lube Oil Pipe Monitor: it sits in an oil line and passes oil exactly as a plain Lube Oil Pipe does (in every axis, with no change to
 * what the train gets), it reads the oil temperature, pressure and flow of the equipment its line reaches, its flags follow the setpoints
 * with hysteresis, its setpoints are saved, and it shows up as signals and as a CC peripheral. Namespace {@code bwroil}, on the generator
 * fixture of {@link TurbineAuxTests} and the piped layout of {@link OilPipingTests} (the generator faces east; its supply port is on the
 * north flank, its drain port on the south flank; the Main Oil Tank stands in another room at root+(0,0,8)).
 */
@GameTestHolder("bwroil")
@PrefixGameTestTemplate(false)
public final class LubeOilPipeMonitorTests {
    private LubeOilPipeMonitorTests() {}

    @FunctionalInterface
    private interface Body {
        void run(TurbineAuxTests.Fx f) throws Exception;
    }

    private static void run(GameTestHelper h, int x, Body body) {
        var l = h.getLevel();
        var root = new BlockPos(x, 245, 79600);
        EntityLookupProbe.runWhenLive(h, TurbineAuxTests.Fx.bounds(root), () -> {
            long time = l.getGameTime();
            TurbineAuxTests.Fx f = null;
            try {
                f = new TurbineAuxTests.Fx(l, root);
                body.run(f);
                h.succeed();
            } finally {
                if (f != null) f.finish(time);
                else ((net.minecraft.world.level.storage.ServerLevelData) l.getLevelData()).setGameTime(time);
            }
        });
    }

    // ------------------------------------------------------------------ layout helpers (the piped train of OilPipingTests)

    private static BlockPos at(TurbineAuxTests.Fx f, int dx, int dy, int dz) { return f.root.offset(dx, dy, dz); }

    private static void pipes(TurbineAuxTests.Fx f, BlockPos... points) {
        for (int i = 0; i + 1 < points.length; i++)
            for (var p : BlockPos.betweenClosed(points[i], points[i + 1])) f.l.setBlock(p, BwrBlocks.LUBE_OIL_PIPE.get().defaultBlockState(), 3);
        for (var p : points) f.l.setBlock(p, BwrBlocks.LUBE_OIL_PIPE.get().stateWithConnections(f.l, p), 3);
    }

    private static TurbineAuxBlockEntity roomTank(TurbineAuxTests.Fx f, int litres) {
        f.l.setBlock(at(f, 0, 0, 8), BwrBlocks.MAIN_OIL_TANK.get().defaultBlockState().setValue(TurbineAuxBlock.FACING, Direction.EAST), 3);
        TurbineAuxBlock.attach(f.l, at(f, 0, 0, 8));
        var tank = (TurbineAuxBlockEntity) f.l.getBlockEntity(at(f, 0, 0, 8));
        tank.addOil(litres);
        tank.setAcPump(true);
        tank.setDcPump(true);
        return tank;
    }

    private static void supplyRun(TurbineAuxTests.Fx f) { pipes(f, at(f, 0, 0, -3), at(f, 6, 0, -3), at(f, 6, 0, 8), at(f, 1, 0, 8)); }
    private static void drainRun(TurbineAuxTests.Fx f) { pipes(f, at(f, 0, 0, 3), at(f, -1, 0, 3), at(f, -1, 0, 8)); }

    private static void feed(TurbineAuxBlockEntity tank) {
        tank.acEnergy.receiveEnergy(TurbineAuxBlockEntity.AC_CAPACITY_FE, false);
        tank.dcEnergy.receiveEnergy(TurbineAuxBlockEntity.DC_CAPACITY_FE, false);
    }

    private static LubeOilPipeMonitorBlockEntity monitorAt(TurbineAuxTests.Fx f, BlockPos at, Direction.Axis axis) {
        f.l.setBlock(at, BwrBlocks.LUBE_OIL_PIPE_MONITOR.get().defaultBlockState().setValue(LubeOilPipeMonitorBlock.AXIS, axis), 3);
        return (LubeOilPipeMonitorBlockEntity) f.l.getBlockEntity(at);
    }

    private static void near(GameTestHelper h, double actual, double expected, double tolerance, String what) {
        h.assertTrue(Math.abs(actual - expected) <= tolerance, what + ": " + actual + " (expected " + expected + " +- " + tolerance + ")");
    }

    /** The piped train at rated speed with the room tank's AC and DC pumps running, steady. */
    private static TurbineAuxBlockEntity runningTrain(TurbineAuxTests.Fx f) {
        var tank = roomTank(f, 10_000);
        f.gen.rpm = dev.bwr.core.turbine.ShaftDynamics.RATED_RPM;
        supplyRun(f);
        drainRun(f);
        f.gen.bearingC = 25;
        f.tick(f.gen, 100, () -> feed(tank));
        return tank;
    }

    // ------------------------------------------------------------------ in the line, every axis

    /** Tank A, five cells of oil pipe, tank B, along {@code axis}: the survey from A's port with a plain pipe in the middle cell and with the monitor. */
    private static void inLine(GameTestHelper h, TurbineAuxTests.Fx f, Direction.Axis axis) {
        Direction.AxisDirection positive = Direction.AxisDirection.POSITIVE;
        // X: A's discharge (east) to B's return (west). Z: A faces north, B's return is its south face. Y: A's fill (up) to B's suction (down).
        Direction toward = axis == Direction.Axis.X ? Direction.EAST : axis == Direction.Axis.Z ? Direction.NORTH : Direction.UP;
        Direction facing = axis == Direction.Axis.Y ? Direction.EAST : toward;
        BlockPos a = at(f, -12, axis == Direction.Axis.Y ? 0 : 1, axis == Direction.Axis.X ? -12 : axis == Direction.Axis.Z ? -4 : -12);
        BlockPos b = a.relative(toward, 6);
        BlockPos mid = a.relative(toward, 3);
        f.l.setBlock(a, BwrBlocks.MAIN_OIL_TANK.get().defaultBlockState().setValue(TurbineAuxBlock.FACING, facing), 3);
        f.l.setBlock(b, BwrBlocks.MAIN_OIL_TANK.get().defaultBlockState().setValue(TurbineAuxBlock.FACING, facing), 3);
        for (int i = 1; i <= 5; i++) f.l.setBlock(a.relative(toward, i), BwrBlocks.LUBE_OIL_PIPE.get().defaultBlockState(), 3);
        for (int i = 1; i <= 5; i++) f.l.setBlock(a.relative(toward, i), BwrBlocks.LUBE_OIL_PIPE.get().stateWithConnections(f.l, a.relative(toward, i)), 3);
        var plain = OilLineNetwork.survey(f.l, a, toward);
        h.assertTrue(!plain.live.isEmpty() && plain.opening(plain.live.get(0)) == 1.0, axis + ": the plain line reaches the far tank: " + plain.live);
        var m = monitorAt(f, mid, axis);
        var through = OilLineNetwork.survey(f.l, a, toward);
        h.assertTrue(through != plain, axis + ": placing it rebuilds the survey");
        h.assertTrue(through.live.equals(plain.live) && through.topo.equals(plain.topo), axis + ": the same ends as plain pipe: " + through.live + " vs " + plain.live);
        near(h, through.opening(through.live.get(0)), 1.0, 1e-12, axis + ": it never throttles");
        h.assertTrue(!through.truncated, axis + ": not truncated");
        // the pipes beside it draw an arm to it, it takes oil on its flanges only
        var state = f.l.getBlockState(mid);
        var block = (LubeOilPipeMonitorBlock) state.getBlock();
        for (Direction d : Direction.values())
            h.assertTrue(block.acceptsOilLineOn(state, d) == (d.getAxis() == axis) && OilLineNetwork.acceptsLineOn(state, d) == (d.getAxis() == axis), axis + ": port on " + d);
        h.assertTrue(f.l.getBlockState(mid.relative(toward.getOpposite())).getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(toward))
                && f.l.getBlockState(mid.relative(toward)).getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(toward.getOpposite())), axis + ": the pipes join it");
        h.assertTrue(!dev.bwr.mod.steam.SteamLineNetwork.acceptsLineOn(state, toward) && !dev.bwr.mod.water.WaterLineNetwork.acceptsLineOn(state, toward), axis + ": it is not steam or water hardware");
        // the oil in it: only the near tank holds oil, so the reading is that tank's
        var tankA = (TurbineAuxBlockEntity) f.l.getBlockEntity(a);
        tankA.addOil(5_000);
        m.invalidate();
        var r = m.reading();
        h.assertTrue(r.hasOil() && r.tanks() == 1 && Math.abs(r.temperatureC() - tankA.oilC()) < 1e-9, axis + ": reads the tank's oil: " + r);
        // out again: the run is cut
        f.l.removeBlock(mid, false);
        h.assertTrue(OilLineNetwork.survey(f.l, a, toward).live.isEmpty(), axis + ": taken out, the line is open");
        for (var p : BlockPos.betweenClosed(a, b)) f.l.setBlock(p.immutable(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
    }

    @GameTest(template = "empty", templateNamespace = "bwroil", batch = "oilbatch", timeoutTicks = 200)
    public static void theMonitorIsInAnOilLineAndPassesOilLikePlainPipeInEveryAxis(GameTestHelper h) {
        run(h, 84000, f -> {
            for (var axis : Direction.Axis.values()) inLine(h, f, axis);
        });
    }

    @GameTest(template = "empty", templateNamespace = "bwroil", batch = "oilbatch", timeoutTicks = 200)
    public static void aPipeBesideItsSideDoesNotJoinAndTheLineKeepsToItsAxis(GameTestHelper h) {
        run(h, 84100, f -> {
            var mid = at(f, -10, 1, -10);
            monitorAt(f, mid, Direction.Axis.X);
            f.l.setBlock(mid.north(), BwrBlocks.LUBE_OIL_PIPE.get().defaultBlockState(), 3);
            f.l.setBlock(mid.north(), BwrBlocks.LUBE_OIL_PIPE.get().stateWithConnections(f.l, mid.north()), 3);
            f.l.setBlock(mid.west(), BwrBlocks.LUBE_OIL_PIPE.get().stateWithConnections(f.l, mid.west()), 3);
            h.assertTrue(!f.l.getBlockState(mid.north()).getValue(PipeBlock.SOUTH), "a pipe at its side draws no arm to it");
            h.assertTrue(f.l.getBlockState(mid.west()).getValue(PipeBlock.EAST), "a pipe at its flange does");
            f.l.removeBlock(mid.north(), false);
            f.l.removeBlock(mid.west(), false);
            f.l.removeBlock(mid, false);
        });
    }

    // ------------------------------------------------------------------ what it reads

    @GameTest(template = "empty", templateNamespace = "bwroil", batch = "oilbatch", timeoutTicks = 300)
    public static void itReadsTheOilOfTheSupplyAndTheDrainAndChangesNothingInTheTrain(GameTestHelper h) {
        run(h, 84200, f -> {
            var tank = runningTrain(f);
            var aux = f.gen.aux();
            double psigBefore = aux.oilPsig, filmBefore = aux.oilFilm, flowBefore = aux.pumpFlow, bearingBefore = f.gen.bearingC;
            h.assertTrue(aux.oilFed && psigBefore > 15, "the train is running on its piped oil: " + psigBefore + " psig");
            // the monitor takes the place of a pipe of the supply run
            var supply = monitorAt(f, at(f, 3, 0, -3), Direction.Axis.X);
            f.tick(f.gen, 100, () -> feed(tank));
            near(h, f.gen.aux().oilPsig, psigBefore, 1e-9, "the same header pressure with the monitor in the supply (no pressure drop)");
            near(h, f.gen.aux().oilFilm, filmBefore, 1e-9, "the same film");
            near(h, f.gen.aux().pumpFlow, flowBefore, 1e-9, "the same flow");
            h.assertTrue(f.gen.aux().oilFed && f.gen.bearingC < 60, "still fed, bearings cool: " + f.gen.bearingC + " (was " + bearingBefore + ")");
            supply.invalidate();
            var r = supply.reading();
            h.assertTrue(r.hasOil() && r.pressureKnown(), "the supply line has oil and a pressure: " + r);
            near(h, r.psig(), f.gen.aux().oilPsig, 1e-9, "the pressure is the section's header pressure");
            near(h, r.psig(), TurbineAux.oilPsig(TurbineAux.AC_PUMP_FLOW + TurbineAux.DC_PUMP_FLOW), 1e-6, "which is the pumps' flow by the plant's law");
            near(h, r.flow(), f.gen.aux().pumpFlow, 1e-9, "the flow is what the pumps deliver");
            near(h, r.temperatureC(), tank.oilC(), 1e-9, "the temperature is the tank's oil");
            h.assertTrue(supply.fluid().equals("lube oil") && r.tanks() == 1, "lube oil, one tank: " + r);
            near(h, supply.temperatureF(), tank.oilC() * 9.0 / 5.0 + 32.0, 1e-9, "in Fahrenheit");
            // a monitor on the drain (return) line: oil, but no pressure in the plant on a return line
            var drain = monitorAt(f, at(f, -1, 0, 5), Direction.Axis.Z);
            drain.invalidate();
            var d = drain.reading();
            h.assertTrue(d.hasOil() && !d.pressureKnown() && Double.isNaN(d.psig()) && Double.isNaN(d.flow()), "a return line has oil and no pressure reading: " + d);
            near(h, d.temperatureC(), tank.oilC(), 1e-9, "its temperature is the tank's");
            // a line with nothing on it
            var lone = monitorAt(f, at(f, -10, 1, -10), Direction.Axis.X);
            lone.invalidate();
            h.assertTrue(!lone.reading().hasOil() && lone.fluid().equals("none") && Double.isNaN(lone.temperatureC()) && !lone.isHighTemperature() && !lone.isLowPressure(),
                    "an unconnected monitor reads nothing and flags nothing: " + lone.reading());
            f.l.removeBlock(at(f, -10, 1, -10), false);
        });
    }

    @GameTest(template = "empty", templateNamespace = "bwroil", batch = "oilbatch", timeoutTicks = 500)
    public static void aShutValveCutsTheOilTheMonitorSees(GameTestHelper h) {
        run(h, 84300, f -> {
            var tank = runningTrain(f);
            var valvePos = at(f, 4, 0, -3);
            f.l.setBlock(valvePos, BwrBlocks.LUBE_OIL_VALVE.get().defaultBlockState().setValue(LubeOilValveBlock.FACING, Direction.EAST), 3);
            var onSection = monitorAt(f, at(f, 2, 0, -3), Direction.Axis.X);
            var onTank = monitorAt(f, at(f, 6, 0, 2), Direction.Axis.Z);
            f.tick(f.gen, 60, () -> feed(tank));
            onSection.invalidate();
            onTank.invalidate();
            h.assertTrue(onSection.reading().pressureKnown() && onSection.pressurePsig() > 25 && onTank.pressurePsig() > 25, "valve open: both read the header: "
                    + onSection.pressurePsig() + " " + onTank.pressurePsig());
            h.assertTrue(!onSection.isLowPressure() && !onTank.isLowPressure(), "no flag at normal pressure");
            ((dev.bwr.mod.power.LubeOilValveBlockEntity) f.l.getBlockEntity(valvePos)).setOpen(false);
            f.tick(f.gen, 100, () -> feed(tank));
            onSection.invalidate();
            var r = onSection.reading();
            h.assertTrue(r.pressureKnown() && r.psig() == 0.0 && r.flow() == 0.0, "the line is joined to its supply but cut off by the valve: 0 psig, no flow: " + r);
            h.assertTrue(onSection.isLowPressure() && f.l.getBlockState(at(f, 2, 0, -3)).getValue(LubeOilPipeMonitorBlock.ALARM), "the low pressure flag and the lamp");
            onTank.invalidate();
            h.assertTrue(onTank.reading().pressureKnown(), "the tank side of the valve still knows it is on a supply");
        });
    }

    // ------------------------------------------------------------------ flags

    @GameTest(template = "empty", templateNamespace = "bwroil", batch = "oilbatch", timeoutTicks = 300)
    public static void theFlagsFollowTheirSetpointsWithHysteresis(GameTestHelper h) {
        run(h, 84400, f -> {
            var tank = runningTrain(f);
            var m = monitorAt(f, at(f, 3, 0, -3), Direction.Axis.X);
            f.tick(f.gen, 20, () -> feed(tank));
            m.invalidate();
            double psig = m.pressurePsig(), t = m.temperatureC();
            h.assertTrue(psig > 28 && t > 20, "steady supply: " + psig + " psig, " + t + " C");
            // the flag laws
            h.assertTrue(LubeOilPipeMonitorBlockEntity.lowFlagFor(14.9, 15, false) && !LubeOilPipeMonitorBlockEntity.lowFlagFor(15.0, 15, false)
                    && LubeOilPipeMonitorBlockEntity.lowFlagFor(16.0, 15, true) && !LubeOilPipeMonitorBlockEntity.lowFlagFor(17.0, 15, true), "low flag law with hysteresis");
            // defaults are the train's own alarm levels
            h.assertTrue(m.highTemperatureSetpointC() == dev.bwr.mod.power.TurbineAuxTrain.ALARM_OIL_C && m.lowPressureSetpointPsig() == dev.bwr.mod.power.TurbineAuxTrain.ALARM_OIL_PSIG, "the defaults are the train's alarm levels");
            h.assertTrue(!m.isHighTemperature() && !m.isLowPressure() && !f.l.getBlockState(at(f, 3, 0, -3)).getValue(LubeOilPipeMonitorBlock.ALARM), "no flag, lamp off");
            // low pressure: a setpoint above the pressure raises it, and holds while the pressure is over 90 % of... the setpoint
            h.assertTrue(m.setLowPressureSetpointPsig(psig + 1.0) && m.isLowPressure() && f.l.getBlockState(at(f, 3, 0, -3)).getValue(LubeOilPipeMonitorBlock.ALARM), "setpoint over the pressure: flag and lamp");
            h.assertTrue(m.setLowPressureSetpointPsig(psig * 0.95) && m.isLowPressure(), "setpoint just under the pressure: the raised flag holds (the pressure is under 1/0.9 of it)");
            h.assertTrue(m.setLowPressureSetpointPsig(psig * 0.8) && !m.isLowPressure() && !f.l.getBlockState(at(f, 3, 0, -3)).getValue(LubeOilPipeMonitorBlock.ALARM), "well under: the flag drops, the lamp goes out");
            // high temperature
            h.assertTrue(m.setHighTemperatureSetpointC(t - 1) && m.isHighTemperature() && f.l.getBlockState(at(f, 3, 0, -3)).getValue(LubeOilPipeMonitorBlock.ALARM), "setpoint under the oil: flag and lamp");
            h.assertTrue(m.setHighTemperatureSetpointC(t * 1.05) && m.isHighTemperature(), "setpoint 5 % over: the raised flag holds");
            h.assertTrue(m.setHighTemperatureSetpointC(t * 1.2) && !m.isHighTemperature(), "setpoint 20 % over: it drops");
            // a return line has no pressure and so never a low pressure flag, even with the highest setpoint
            var drain = monitorAt(f, at(f, -1, 0, 5), Direction.Axis.Z);
            drain.setLowPressureSetpointPsig(50);
            drain.invalidate();
            h.assertTrue(!drain.isLowPressure(), "no pressure reading, no low pressure flag");
        });
    }

    // ------------------------------------------------------------------ saving

    @GameTest(template = "empty", templateNamespace = "bwroil", batch = "oilbatch", timeoutTicks = 200)
    public static void theSetpointsAreSavedAndAnOldTagLoadsTheDefaults(GameTestHelper h) {
        run(h, 84500, f -> {
            var at = at(f, -10, 1, -10);
            var m = monitorAt(f, at, Direction.Axis.Y);
            h.assertTrue(m.setHighTemperatureSetpointC(80) && m.setLowPressureSetpointPsig(22.5), "setpoints accepted");
            h.assertTrue(!m.setHighTemperatureSetpointC(151) && !m.setHighTemperatureSetpointC(-1) && !m.setHighTemperatureSetpointC(Double.NaN)
                    && !m.setLowPressureSetpointPsig(-0.1) && !m.setLowPressureSetpointPsig(51) && !m.setLowPressureSetpointPsig(Double.NaN)
                    && !m.setHighTemperatureSetpointF(Double.NaN), "out of range or not a number is refused");
            near(h, m.highTemperatureSetpointF(), 176.0, 1e-9, "80 C is 176 F");
            CompoundTag tag = m.saveWithFullMetadata(f.l.registryAccess());
            h.assertTrue(tag.getDouble("HighTemperature") == 80.0 && tag.getDouble("LowPressure") == 22.5, "saved: " + tag);
            var again = new LubeOilPipeMonitorBlockEntity(at, f.l.getBlockState(at));
            again.loadWithComponents(tag, f.l.registryAccess());
            h.assertTrue(again.highTemperatureSetpointC() == 80.0 && again.lowPressureSetpointPsig() == 22.5, "loaded back");
            var old = new LubeOilPipeMonitorBlockEntity(at, f.l.getBlockState(at));
            old.loadWithComponents(new CompoundTag(), f.l.registryAccess());
            h.assertTrue(old.highTemperatureSetpointC() == LubeOilPipeMonitorBlockEntity.DEFAULT_HIGH_TEMPERATURE_C
                    && old.lowPressureSetpointPsig() == LubeOilPipeMonitorBlockEntity.DEFAULT_LOW_PRESSURE_PSIG, "no tag: the defaults");
            var bad = new CompoundTag();
            bad.putDouble("HighTemperature", 9999);
            bad.putDouble("LowPressure", -4);
            old.loadWithComponents(bad, f.l.registryAccess());
            h.assertTrue(old.highTemperatureSetpointC() == LubeOilPipeMonitorBlockEntity.DEFAULT_HIGH_TEMPERATURE_C
                    && old.lowPressureSetpointPsig() == LubeOilPipeMonitorBlockEntity.DEFAULT_LOW_PRESSURE_PSIG, "out of range in a tag: the defaults");
            f.l.removeBlock(at, false);
        });
    }

    // ------------------------------------------------------------------ signals and CC

    @GameTest(template = "empty", templateNamespace = "bwroil", batch = "oilbatch", timeoutTicks = 300)
    public static void itOffersSignalsFlagsAndSetpointCommandsToTheWrench(GameTestHelper h) {
        run(h, 84600, f -> {
            var tank = runningTrain(f);
            var m = monitorAt(f, at(f, 3, 0, -3), Direction.Axis.X);
            f.tick(f.gen, 20, () -> feed(tank));
            m.invalidate();
            var signals = SignalProviders.of(m);
            h.assertTrue(signals != null, "the monitor is a signal device");
            for (String key : new String[] {"temperature", "pressure", "flow", "high_temperature", "low_pressure", "temperature_setpoint", "pressure_setpoint"})
                h.assertTrue(signals.read(key).isPresent(), "signal " + key);
            near(h, signals.read("temperature").getAsDouble(), tank.oilC(), 1e-9, "the temperature signal");
            near(h, signals.read("pressure").getAsDouble(), f.gen.aux().oilPsig, 1e-9, "the pressure signal");
            h.assertTrue(signals.read("high_temperature").getAsDouble() == 0.0 && signals.read("low_pressure").getAsDouble() == 0.0, "the flags are booleans, down");
            h.assertTrue(signals.commands().stream().anyMatch(c -> c.key().equals("temperature_setpoint")) && signals.commands().stream().anyMatch(c -> c.key().equals("pressure_setpoint")),
                    "the setpoints are commands");
            h.assertTrue(signals.command("pressure_setpoint", 31) && m.lowPressureSetpointPsig() == 31.0 && m.isLowPressure() && signals.read("low_pressure").getAsDouble() == 1.0,
                    "a command moves the setpoint and the flag follows");
            h.assertTrue(signals.signals().stream().filter(s -> s.key().equals("temperature")).findFirst().map(s -> dev.bwr.mod.signal.Quantity.of(s)).isPresent(), "temperature has a quantity");
            var drain = monitorAt(f, at(f, -1, 0, 5), Direction.Axis.Z);
            drain.invalidate();
            h.assertTrue(SignalProviders.of(drain).read("pressure").isEmpty() && SignalProviders.of(drain).read("temperature").isPresent(), "a return line has a temperature and no pressure signal");
        });
    }

    @GameTest(template = "empty", templateNamespace = "bwroil", batch = "oilbatch", timeoutTicks = 300)
    public static void aComputerReadsTheOilMonitor(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("computercraft")) {
            h.succeed();
            return;
        }
        run(h, 84700, f -> {
            var tank = runningTrain(f);
            var at = at(f, 3, 0, -3);
            var m = monitorAt(f, at, Direction.Axis.X);
            f.tick(f.gen, 20, () -> feed(tank));
            LubeOilPipeMonitorCcChecks.verify(h, at, m, tank.oilC(), f.gen.aux().oilPsig);
        });
    }
}
