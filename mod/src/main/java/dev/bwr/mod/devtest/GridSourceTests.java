package dev.bwr.mod.devtest;

import dev.bwr.api.grid.GridSource;
import dev.bwr.api.grid.GridSourceCapability;
import dev.bwr.core.grid.EnergyUnits;
import dev.bwr.core.turbine.PowerTurbine;
import dev.bwr.core.turbine.ShaftDynamics;
import dev.bwr.core.turbine.TurbineBlades;
import dev.bwr.mod.grid.GridTieBlockEntity;
import dev.bwr.mod.power.PowerModuleBlock;
import dev.bwr.mod.power.PowerModuleBlockEntity;
import dev.bwr.mod.power.PowerTrain;
import dev.bwr.mod.signal.DeviceCommands;
import dev.bwr.mod.signal.SignalProviders;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.function.Consumer;

/**
 * The 60 Hz turbine, the generator's frequency and breaker for player-built interlocks, and the {@code bwr:grid_source} capability
 * (GRID-SOURCE-API.md): a fake consumer reports its load and the shaft slows, the unit goes off line with the breaker, nothing is
 * delivered twice through FE, an open breaker with steam still flowing overspeeds. Each test builds an LP turbine with a condenser and a
 * generator on one shaft at its own far-away origin and steps the real {@link PowerTrain} a tick at a time. Namespace {@code bwrgrid}.
 */
@GameTestHolder("bwrgrid")
@PrefixGameTestTemplate(false)
public final class GridSourceTests {
    private GridSourceTests() {
    }

    private static BlockPos at(int i) {
        return new BlockPos(96000 + 160 * i, 180, 96000);
    }

    /** The hall (an LP, its condenser and a generator on one shaft; a Grid Tie bound to the generator) and a steam supply that is the same every tick. */
    static final class Rig {
        final TurbineMaintenanceTests.Hall f;
        final dev.bwr.mod.condenser.CondenserBlockEntity condenser;
        final BlockPos terminal;
        final net.minecraft.core.Direction face;
        double steamKg;

        Rig(ServerLevel l, BlockPos root) {
            f = new TurbineMaintenanceTests.Hall(l, root);
            condenser = PowerModuleRuntimeCheck.attachCondenser(f.lp);
            f.tie();
            var state = f.gen.getBlockState();
            var block = (PowerModuleBlock) state.getBlock();
            terminal = block.terminal(f.gen.getBlockPos(), state);
            face = block.terminalFace(state);
        }

        GridSource source() {
            return f.l.getCapability(GridSourceCapability.BLOCK, terminal, face);
        }

        /** The speed of both modules (the saved tag carries the rated speed it is relative to). */
        void rpm(double rpm) {
            f.rpm(rpm);
        }

        void seedSteam() {
            if (steamKg <= 0) return;
            f.edit(f.lp, t -> {
                var steam = new CompoundTag();
                steam.putDouble("Mass", steamKg);
                steam.putDouble("Enthalpy", 2770);
                steam.putDouble("Pressure", 1015);
                t.put("Inlet", steam);
            });
        }

        /** One server tick: the steam, the consumer's report (before the train steps, as a block entity ticking earlier would), the train, the tie. */
        void tick(Consumer<GridSource> consumer) {
            ((net.minecraft.world.level.storage.ServerLevelData) f.l.getLevelData()).setGameTime(++f.t);
            seedSteam();
            condenser.plant().steam.take(condenser.plant().steam.mass());
            if (consumer != null) consumer.accept(source());
            PowerTrain.tick(f.gen);
            f.tie.tickDevice();
        }

        void tick(int n, Consumer<GridSource> consumer) {
            for (int i = 0; i < n; i++) tick(consumer);
        }

        /** The train's steam work now, W (what the steam does on the shaft before the generator). */
        double steamW() {
            return f.gen.trainMW * 1e6;
        }
    }

    @FunctionalInterface
    private interface Body {
        void run(Rig r) throws Exception;
    }

    private static void run(GameTestHelper h, BlockPos root, Body body) {
        var l = h.getLevel();
        var bounds = TurbineMaintenanceTests.Hall.bounds(root);
        EntityLookupProbe.runWhenLive(h, bounds, () -> {
            long time = l.getGameTime();
            Rig r = null;
            try {
                r = new Rig(l, root);
                body.run(r);
                h.succeed();
            } finally {
                if (r != null) r.f.finish(time);
                else ((net.minecraft.world.level.storage.ServerLevelData) l.getLevelData()).setGameTime(time);
            }
        });
    }

    // ------------------------------------------------------------------------------------------------ 60 Hz

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void theTurbineIsA60HzMachineAndItsFrequencyFollowsTheShaft(GameTestHelper h) {
        run(h, at(0), r -> {
            h.assertTrue(ShaftDynamics.RATED_RPM == 1800 && ShaftDynamics.OVERSPEED_RPM == 1980, "rated 1,800, overspeed 1,980");
            var provider = SignalProviders.at(r.f.l, r.f.gen.getBlockPos());
            var tieSignals = SignalProviders.at(r.f.l, r.f.tiePos);
            for (double rpm : new double[]{0, 900, 1710, 1800, 1980}) {
                r.rpm(rpm);
                double hz = 60 * rpm / 1800;
                h.assertTrue(Math.abs(r.source().frequencyHz() - hz) < 1e-9, "the API reads " + hz + " Hz at " + rpm + " rpm: " + r.source().frequencyHz());
                h.assertTrue(Math.abs(provider.read("frequency_hz").getAsDouble() - hz) < 1e-9, "the turbine signal reads " + hz + " Hz at " + rpm + " rpm");
                h.assertTrue(Math.abs(tieSignals.read("shaft_frequency_hz").getAsDouble() - hz) < 1e-9
                        && Math.abs(tieSignals.read("frequency_hz").getAsDouble() - hz) < 1e-9, "the Grid Tie reads it too");
            }
            r.rpm(ShaftDynamics.RATED_RPM);
            h.assertTrue(Math.abs(r.f.tie.slip()) < 1e-9 || !r.f.tie.syncValid(), "no slip at rated speed");
            h.assertTrue(Math.abs(dev.bwr.core.grid.Synchronizer.slip(ShaftDynamics.RATED_RPM + TurbineBlades.SYNC_HOLD_RPM) - 1) < 1e-9, "30 rpm is 1 Hz of slip");
            h.assertTrue(r.source().ratedPowerW() == PowerTurbine.GENERATOR_RATING_W, "the rated power is the 1,500 MW rating");
        });
    }

    // ------------------------------------------------------------------------------------------------ the breaker

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void theUnitIsOnlineOnlyWithTheBreakerClosedAndTheBreakerHasATripCommand(GameTestHelper h) {
        run(h, at(1), r -> {
            r.rpm(ShaftDynamics.RATED_RPM);
            r.tick(20, null);
            h.assertTrue(!r.source().online() && r.source().availablePowerW() == 0, "breaker open: offline, nothing available");
            h.assertTrue(r.source().frequencyHz() > 59, "the shaft still has its frequency");
            r.source().reportLoadW(100e6);
            r.tick(2, null);
            h.assertTrue(!r.f.gen.islanded() && r.f.gen.externalLoadMW() == 0, "a report with the breaker open is ignored");
            r.f.setPhase(0);
            h.assertTrue(r.f.tie.closeBreaker(), "an in-phase close");
            r.tick(5, null);
            h.assertTrue(r.source().online(), "breaker closed: online");
            h.assertTrue(r.source().availablePowerW() > 0, "and it has power to give: " + r.source().availablePowerW());
            // the command a panel sink or a computer sends
            var tie = SignalProviders.at(r.f.l, r.f.tiePos);
            h.assertTrue(tie.commands().stream().anyMatch(c -> c.key().equals("trip_breaker")), "trip_breaker is a command of the Grid Tie");
            h.assertTrue(tie.command("trip_breaker", 1), "the command is accepted");
            h.assertTrue(!r.f.tie.closed(), "the breaker is open");
            r.tick(2, null);
            h.assertTrue(!r.source().online() && r.source().availablePowerW() == 0, "and the unit is off line with nothing available");
            h.assertTrue(r.f.tie.closeBreaker(), "closed again by the player");
            r.tick(2, null);
            h.assertTrue(r.source().online(), "online again");
            h.assertTrue(DeviceCommands.grid(r.f.tie, "trip_breaker", 1) && !r.f.tie.closed(), "the same command is what Lua's tripBreaker() runs");
            h.assertTrue(DeviceCommands.grid(r.f.tie, "trip_breaker", 0) && !r.f.tie.closed(), "a 0 does nothing");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void theCapabilityIsOnlyOnTheTerminalFace(GameTestHelper h) {
        run(h, at(2), r -> {
            h.assertTrue(r.source() != null, "the generator's terminal cell answers bwr:grid_source on its terminal face");
            h.assertTrue(r.f.l.getCapability(GridSourceCapability.BLOCK, r.terminal, r.face.getOpposite()) == null, "not on the other faces");
            h.assertTrue(r.f.l.getCapability(GridSourceCapability.BLOCK, r.f.gen.getBlockPos(), r.face) == null
                    || r.f.gen.getBlockPos().equals(r.terminal), "not on a cell that is not the terminal");
            h.assertTrue(r.f.l.getCapability(GridSourceCapability.BLOCK, r.f.lp.getBlockPos(), r.face) == null, "a turbine has none");
            h.assertTrue(r.f.l.getCapability(net.neoforged.neoforge.capabilities.Capabilities.EnergyStorage.BLOCK, r.terminal, r.face) != null,
                    "the FE capability is where it was");
        });
    }

    // ------------------------------------------------------------------------------------------------ the shaft

    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void aReportedLoadAboveTheSteamSlowsTheShaftAndABelowItSpeedsItUp(GameTestHelper h) {
        run(h, at(3), r -> {
            r.rpm(ShaftDynamics.RATED_RPM);
            r.steamKg = 20;
            r.f.setPhase(0);
            h.assertTrue(r.f.tie.closeBreaker(), "an in-phase close");
            r.tick(10, null);
            double steam = r.steamW();
            h.assertTrue(steam > 100e6, "the fixture's steam does work: " + steam / 1e6 + " MW");
            double[] last = {r.f.gen.rpm};
            // a load 30 % over the steam power: the shaft falls and keeps falling
            r.tick(200, s -> s.reportLoadW(Math.min(1.3 * steam * PowerTurbine.GENERATOR_EFFICIENCY, s.availablePowerW())));
            double slow = r.f.gen.rpm;
            h.assertTrue(slow < ShaftDynamics.RATED_RPM - 20, "an overload slows the shaft: " + slow + " rpm");
            h.assertTrue(r.source().frequencyHz() < 59.4 && r.source().frequencyHz() == ShaftDynamics.frequencyHz(slow), "and the frequency falls with it: " + r.source().frequencyHz() + " Hz");
            h.assertTrue(r.f.gen.islanded() && r.f.tie.closed(), "islanded, the breaker never opened by itself: nothing acted");
            r.tick(40, s -> s.reportLoadW(Math.min(1.3 * steam * PowerTurbine.GENERATOR_EFFICIENCY, s.availablePowerW())));
            h.assertTrue(r.f.gen.rpm < slow, "still falling: " + r.f.gen.rpm);
            // a small load: the same steam speeds the islanded shaft up (nothing holds it at 60 Hz)
            r.rpm(ShaftDynamics.RATED_RPM);
            r.tick(100, s -> s.reportLoadW(0.1 * steam));
            h.assertTrue(r.f.gen.rpm > ShaftDynamics.RATED_RPM + 20, "a light load lets the shaft run up: " + r.f.gen.rpm + " rpm");
            h.assertTrue(r.source().frequencyHz() > 60.5, "and the frequency rises: " + r.source().frequencyHz());
        });
    }

    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void anOpenBreakerWithSteamStillFlowingOverspeedsTheShaft(GameTestHelper h) {
        run(h, at(4), r -> {
            r.rpm(ShaftDynamics.RATED_RPM);
            r.steamKg = 20;
            // breaker open, as it is after the player trips it: the generator buffer is full and nothing takes the power
            int n = 0;
            while (r.f.gen.rpm <= ShaftDynamics.OVERSPEED_RPM + 20 && n++ < 1000) r.tick(1, s -> s.reportLoadW(500e6));
            r.tick(10, s -> s.reportLoadW(500e6));
            h.assertTrue(r.f.gen.rpm < TurbineBlades.BURST_RPM, "(short of the disc burst speed: " + r.f.gen.rpm + ")");
            h.assertTrue(!r.f.gen.islanded(), "reports are ignored with the breaker open");
            h.assertTrue(r.f.gen.rpm > ShaftDynamics.OVERSPEED_RPM, "the shaft is past the overspeed limit: " + r.f.gen.rpm);
            h.assertTrue(r.f.gen.overspeed() && r.f.gen.shaftDamage() > 0, "the existing overspeed model took over: damage " + r.f.gen.shaftDamage());
            h.assertTrue(r.source().frequencyHz() > 66, "the frequency is over 66 Hz: " + r.source().frequencyHz());
        });
    }

    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void aClosedBreakerOnAStiffGridHoldsTheShaftAtSynchronousSpeed(GameTestHelper h) {
        run(h, at(5), r -> {
            r.rpm(ShaftDynamics.RATED_RPM);
            r.f.setPhase(0);
            h.assertTrue(r.f.tie.closeBreaker(), "an in-phase close");
            r.tick(400, null);
            h.assertTrue(Math.abs(r.f.gen.rpm - ShaftDynamics.RATED_RPM) < 0.01, "the grid holds it: " + r.f.gen.rpm);
            h.assertTrue(r.f.gen.motoring && Math.abs(r.source().frequencyHz() - 60) < 1e-3, "at 60 Hz, motored by the grid for its own losses");
            r.f.tie.tripBreaker();
            r.tick(100, null);
            h.assertTrue(r.f.gen.rpm < ShaftDynamics.RATED_RPM - 0.01, "with the breaker open the same shaft coasts down: " + r.f.gen.rpm);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void aClosedBreakerLocksTheShaftWhateverTheSteamAndOutputRisesToTheLimit(GameTestHelper h) {
        run(h, at(9), r -> {
            r.rpm(ShaftDynamics.RATED_RPM);
            r.f.setPhase(0);
            h.assertTrue(r.f.tie.closeBreaker(), "an in-phase close");
            r.steamKg = 8;
            r.tick(200, null);
            h.assertTrue(r.f.gen.rpm == ShaftDynamics.RATED_RPM, "a little steam surplus: locked at " + r.f.gen.rpm);
            double small = r.f.gen.electricMW;
            h.assertTrue(small > 0 && !r.f.gen.motoring, "it makes power, not motoring: " + small + " MW");
            r.steamKg = 37.5;
            r.tick(400, null);
            h.assertTrue(r.f.gen.rpm == ShaftDynamics.RATED_RPM && r.source().frequencyHz() == 60, "a big surplus: still 1,800 rpm, 60 Hz: " + r.f.gen.rpm);
            h.assertTrue(r.f.gen.electricMW > small, "and the output rose: " + small + " -> " + r.f.gen.electricMW + " MW");
            h.assertTrue(r.f.gen.electricMW <= PowerTurbine.GENERATOR_RATING_W / 1e6 + 1e-6, "never past the generator's limit: " + r.f.gen.electricMW);
            h.assertTrue(r.f.gen.shaftDamage() == 0, "no overspeed damage while on line");
            r.steamKg = 0;
            r.tick(100, null);
            h.assertTrue(r.f.gen.rpm == ShaftDynamics.RATED_RPM && r.f.gen.motoring && r.f.gen.electricMW == 0, "no steam: held at 1,800 and motoring (reverse power)");
            // the breaker opened with steam flowing: unlocked, into the overspeed model
            r.steamKg = 20;
            r.tick(5, null);
            r.f.tie.tripBreaker();
            int n = 0;
            while (r.f.gen.rpm <= ShaftDynamics.OVERSPEED_RPM + 20 && n++ < 1000) r.tick(1, null);
            h.assertTrue(r.f.gen.rpm > ShaftDynamics.OVERSPEED_RPM, "open with steam flowing: past the overspeed limit " + r.f.gen.rpm);
        });
    }

    // ------------------------------------------------------------------------------------------------ the FE path

    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void aReportedLoadIsNeverDeliveredASecondTimeThroughFE(GameTestHelper h) {
        run(h, at(6), r -> {
            r.rpm(ShaftDynamics.RATED_RPM);
            r.steamKg = 20;
            r.f.setPhase(0);
            var settings = r.f.tie.settings();
            DeviceCommands.grid(r.f.tie, "fixed_mw", 300);
            h.assertTrue(r.f.tie.closeBreaker(), "an in-phase close");
            r.tick(40, null);
            h.assertTrue(r.f.tie.demandMW() == 300, "without a consumer the Grid Tie asks for its 300 MW");
            double stored = r.f.gen.energyStored();
            long deliveredBefore = r.f.gen.delivered().totalFE();
            long tieBefore = r.f.tie.ledger().totalFE();
            double load = 200e6;
            int ticks = 100;
            long[] fe = {0};
            r.tick(ticks, s -> {
                s.reportLoadW(load);
                // a stock FE puller on the same block gets nothing while the unit is islanded
                fe[0] += r.f.gen.energy.extractEnergy(Integer.MAX_VALUE, false);
            });
            h.assertTrue(fe[0] == 0, "FE pulled from the generator while islanded: " + fe[0]);
            h.assertTrue(r.f.gen.energy.getEnergyStored() == 0 && r.f.gen.energy.extractEnergy(1000, true) == 0, "the FE capability offers nothing");
            h.assertTrue(r.f.gen.energyStored() == stored, "the buffer neither fills nor drains: " + stored + " -> " + r.f.gen.energyStored());
            h.assertTrue(r.f.tie.ledger().totalFE() == tieBefore, "the Grid Tie took nothing");
            h.assertTrue(r.f.tie.demandMW() == 0 && "external_load".equals(dev.bwr.mod.grid.GridTelemetry.tie(r.f.tie).get("status")), "its demand is replaced by the reported load");
            double expectedFE = load / EnergyUnits.WATTS_PER_FE_PER_TICK * ticks;
            double deliveredFE = r.f.gen.delivered().totalFE() - deliveredBefore;
            // the first ticks lag a tick or two behind the report (the consumer may report after the generator ticked)
            h.assertTrue(deliveredFE > expectedFE * 0.97 && deliveredFE <= expectedFE * 1.01,
                    "the generator's counters show the reported power once: " + deliveredFE + " FE against " + expectedFE);
            h.assertTrue(Math.abs(r.f.gen.electricMW - 200) < 1, "the generator's output is the reported 200 MW: " + r.f.gen.electricMW);
            // a consumer that stops reporting: after a few ticks the unit goes back to its Grid Tie and the FE path
            r.tick(2, null);
            h.assertTrue(r.f.gen.islanded(), "two silent ticks do not end it");
            r.tick(6, null);
            h.assertTrue(!r.f.gen.islanded(), "after about four silent ticks the unit is no longer islanded");
            r.tick(5, null);
            h.assertTrue(r.f.tie.demandMW() == 300, "the Grid Tie's 300 MW demand is back");
            h.assertTrue(r.f.gen.energy.getEnergyStored() > 0, "and the FE path hands out power again");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void availablePowerIsZeroOfflineAndLimitedByWhatTheShaftHas(GameTestHelper h) {
        run(h, at(7), r -> {
            r.rpm(ShaftDynamics.RATED_RPM);
            r.tick(5, null);
            h.assertTrue(r.source().availablePowerW() == 0, "offline: 0");
            r.f.setPhase(0);
            h.assertTrue(r.f.tie.closeBreaker(), "an in-phase close");
            r.tick(5, null);
            double spinning = r.source().availablePowerW();
            h.assertTrue(spinning > 0.9 * PowerTurbine.GENERATOR_RATING_W, "no steam but a shaft at speed: it can give up its stored energy (" + spinning / 1e6 + " MW)");
            r.rpm(ShaftDynamics.RATED_RPM / 2);
            r.tick(2, null);
            double slow = r.source().availablePowerW();
            h.assertTrue(slow < 0.3 * PowerTurbine.GENERATOR_RATING_W && slow > 0, "at half speed the generator converts a quarter of its rating: " + slow / 1e6 + " MW");
            r.rpm(0);
            r.tick(2, null);
            h.assertTrue(r.source().availablePowerW() == 0, "a stopped shaft gives nothing");
        });
    }

    // ------------------------------------------------------------------------------------------------ saves

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void aSaveFromThe50HzTurbineLoadsAtTheSameFractionOfRatedSpeed(GameTestHelper h) {
        run(h, at(8), r -> {
            var tag = r.f.gen.saveWithoutMetadata(r.f.l.registryAccess());
            h.assertTrue(tag.getDouble("RatedRpm") == ShaftDynamics.RATED_RPM, "a save names the rated speed it is relative to");
            // what the 50 Hz version wrote: a generator turning at its 1,500 rpm, no rated-speed key
            tag.remove("RatedRpm");
            tag.putDouble("RPM", 1500);
            tag.putDouble("DestructRpm", 1200);
            r.f.gen.loadWithComponents(tag, r.f.l.registryAccess());
            h.assertTrue(Math.abs(r.f.gen.rpm - 1800) < 1e-9, "1,500 rpm of the old rated speed is 1,800 now: " + r.f.gen.rpm);
            h.assertTrue(Math.abs(r.f.gen.destructRpm() - 1440) < 1e-9, "and an armed destruct speed scales the same: " + r.f.gen.destructRpm());
            h.assertTrue(Math.abs(r.f.gen.kineticEnergyKJ() - ShaftDynamics.energyKJ(r.f.gen.shaftInertia(), 1800)) < 1e-6, "its kinetic energy is the rated energy");
            // saving and loading again does not scale it twice
            var again = r.f.gen.saveWithoutMetadata(r.f.l.registryAccess());
            r.f.gen.loadWithComponents(again, r.f.l.registryAccess());
            h.assertTrue(Math.abs(r.f.gen.rpm - 1800) < 1e-9, "a second round trip leaves it: " + r.f.gen.rpm);
            // a stopped unit stays stopped
            var stopped = r.f.lp.saveWithoutMetadata(r.f.l.registryAccess());
            stopped.remove("RatedRpm");
            stopped.putDouble("RPM", 0);
            r.f.lp.loadWithComponents(stopped, r.f.l.registryAccess());
            h.assertTrue(r.f.lp.rpm == 0, "a stopped old unit is still stopped");
            // a fast old shaft keeps its overspeed
            var fast = r.f.gen.saveWithoutMetadata(r.f.l.registryAccess());
            fast.remove("RatedRpm");
            fast.putDouble("RPM", 1700);
            r.f.gen.loadWithComponents(fast, r.f.l.registryAccess());
            h.assertTrue(Math.abs(r.f.gen.rpm - 2040) < 1e-9 && r.f.gen.rpm > ShaftDynamics.OVERSPEED_RPM, "an old 1,700 rpm (113 % of its rated) is 113 % of today's: " + r.f.gen.rpm);
        });
    }
}
