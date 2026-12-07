package dev.bwr.mod.devtest;

import dev.bwr.core.feedwater.RftLube;
import dev.bwr.core.turbine.TurbineAux;
import dev.bwr.mod.eccs.AssemblyPort;
import dev.bwr.mod.eccs.ModernPumpAssemblyBlock;
import dev.bwr.mod.eccs.PumpAssemblyBlock;
import dev.bwr.mod.feedwater.FeedwaterPumpBlockEntity;
import dev.bwr.mod.piping.OilLineNetwork;
import dev.bwr.mod.piping.OilLineNetwork.Role;
import dev.bwr.mod.power.LubeOilValveBlock;
import dev.bwr.mod.power.TurbineAuxBlock;
import dev.bwr.mod.power.TurbineAuxBlockEntity;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.signal.SignalProviders;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The feed pump turbine's lube oil, bearings and low-pressure steam admission (TURBINE-DRIVEN-PUMPS.md). Namespace {@code bwroil}.
 *
 * <p>The layout (the turbine faces north, root is its controller): the oil supply connection is on the south face of the console at
 * root+(0,0,1) and the drain two cells east of it; the auxiliary oil pump stands at root+(0,0,4) facing north (discharge toward the
 * turbine), a Main Oil Tank at root+(0,1,7) facing east with its suction outlet piped down to the pump's back; the drain run goes round
 * the south to the tank's return inlet on its west face. The turbine is stepped by hand, with its shaft held at the speed a test wants.
 */
@GameTestHolder("bwroil")
@PrefixGameTestTemplate(false)
public final class RftOilTests {
    private RftOilTests() {}

    private static final double DT = 0.05;

    static final class Fx {
        final ServerLevel l;
        final BlockPos root;
        final ModernPumpAssemblyBlock block = (ModernPumpAssemblyBlock) BwrBlocks.TURBINE_FEED_PUMP.get();
        final BlockState state;
        final FeedwaterPumpBlockEntity rft;
        TurbineAuxBlockEntity pump, tank;

        Fx(ServerLevel l, BlockPos root) {
            this.l = l;
            this.root = root;
            clear();
            state = block.placementState();
            l.setBlock(root, state, 2);
            block.setPlacedBy(l, root, state, null, new ItemStack(block));
            rft = (FeedwaterPumpBlockEntity) l.getBlockEntity(root);
        }

        static AABB bounds(BlockPos root) { return new AABB(root.getX() - 12, root.getY() - 2, root.getZ() - 22, root.getX() + 12, root.getY() + 10, root.getZ() + 12); }

        void clear() {
            for (var p : BlockPos.betweenClosed(root.offset(-10, -1, -20), root.offset(10, 9, 11))) l.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
        }

        BlockPos at(int dx, int dy, int dz) { return root.offset(dx, dy, dz); }

        void pipes(BlockPos... points) {
            for (int i = 0; i + 1 < points.length; i++)
                for (var p : BlockPos.betweenClosed(points[i], points[i + 1])) l.setBlock(p, BwrBlocks.LUBE_OIL_PIPE.get().defaultBlockState(), 3);
            for (var p : points) l.setBlock(p, BwrBlocks.LUBE_OIL_PIPE.get().stateWithConnections(l, p), 3);
        }

        /** The auxiliary oil pump and its discharge run to the turbine's supply connection. */
        void supply() {
            l.setBlock(at(0, 0, 4), BwrBlocks.RFT_AUX_OIL_PUMP.get().defaultBlockState().setValue(TurbineAuxBlock.FACING, Direction.NORTH), 3);
            pump = (TurbineAuxBlockEntity) l.getBlockEntity(at(0, 0, 4));
            pipes(at(0, 0, 2), at(0, 0, 3));
        }

        /** The tank, with its suction outlet piped to the pump's back. */
        void tank(double litres) {
            l.setBlock(at(0, 1, 7), BwrBlocks.MAIN_OIL_TANK.get().defaultBlockState().setValue(TurbineAuxBlock.FACING, Direction.EAST), 3);
            tank = (TurbineAuxBlockEntity) l.getBlockEntity(at(0, 1, 7));
            tank.addOil(litres);
            pipes(at(0, 0, 5), at(0, 0, 7));
        }

        /** The drain run: the turbine's drain connection, round the south, to the tank's return inlet. */
        void drain() {
            pipes(at(2, 0, 2), at(2, 0, 9), at(-2, 0, 9), at(-2, 0, 7), at(-2, 1, 7), at(-1, 1, 7));
        }

        void loop(double litres) { supply(); tank(litres); drain(); }

        void feed() { pump.acEnergy.receiveEnergy(TurbineAuxBlockEntity.AC_CAPACITY_FE, false); }

        /** Steps the turbine {@code ticks} ticks with its shaft held at {@code speed} (no steam is piped: the speed is the test's). */
        void run(double speed, int ticks) {
            for (int i = 0; i < ticks; i++) {
                ((net.minecraft.world.level.storage.ServerLevelData) l.getLevelData()).setGameTime(l.getGameTime() + 1);
                rft.pump().fromArray(new double[] {1, 1, speed, 1});
                if (pump != null && i % 40 == 0) feed();
                FeedwaterPumpBlockEntity.serverTick(l, root, state, rft);
            }
        }
    }

    @FunctionalInterface
    private interface Body { void run(Fx f) throws Exception; }

    private static void run(GameTestHelper h, int x, Body body) {
        var l = h.getLevel();
        var root = new BlockPos(x, 245, 79300);
        EntityLookupProbe.runWhenLive(h, Fx.bounds(root), () -> {
            long time = l.getGameTime();
            Fx f = null;
            try {
                f = new Fx(l, root);
                body.run(f);
                h.succeed();
            } finally {
                if (f != null) f.clear();
                ((net.minecraft.world.level.storage.ServerLevelData) l.getLevelData()).setGameTime(time);
            }
        });
    }

    private static double sig(Object be, String key) {
        return SignalProviders.of((net.minecraft.world.level.block.entity.BlockEntity) be).read(key).orElse(Double.NaN);
    }

    @GameTest(template = "empty", templateNamespace = "bwroil", batch = "rftoil1", timeoutTicks = 200)
    public static void theFeedPumpTurbineHasOilConnectionsAndASecondSteamInlet(GameTestHelper h) {
        run(h, 4000, f -> {
            var b = f.block;
            var s = f.state;
            var supply = b.oilPortPosition(f.root, s, Role.RFT_SUPPLY);
            var drain = b.oilPortPosition(f.root, s, Role.RFT_DRAIN);
            h.assertTrue(f.at(0, 0, 1).equals(supply) && b.oilPortFace(s, Role.RFT_SUPPLY) == Direction.SOUTH, "oil supply on the console's south face: " + supply);
            h.assertTrue(f.at(2, 0, 1).equals(drain) && b.oilPortFace(s, Role.RFT_DRAIN) == Direction.SOUTH, "oil drain two cells east of it: " + drain);
            h.assertTrue(Math.abs(supply.getX() - drain.getX()) >= 2, "the two connections are not side by side (neighbouring Lube Oil Pipes join)");
            h.assertTrue(OilLineNetwork.roleAt(f.l.getBlockState(supply), Direction.SOUTH) == Role.RFT_SUPPLY, "the network reads the supply connection");
            h.assertTrue(OilLineNetwork.roleAt(f.l.getBlockState(drain), Direction.SOUTH) == Role.RFT_DRAIN, "and the drain connection");
            int oil = 0;
            for (int i = 0; i < b.cellCount(s); i++) {
                var cell = f.l.getBlockState(f.root.offset(b.cellOffset(s, i)));
                for (Direction d : Direction.values()) {
                    if (b.oilPortAt(cell, d) == null) continue;
                    oil++;
                    h.assertTrue(b.portAt(cell, d) == null, "no face is both an oil connection and a process flange");
                }
            }
            h.assertTrue(oil == 2, "exactly two oil connections: " + oil);
            // A Lube Oil Pipe joins them; a water pipe and a steam line do not.
            f.pipes(f.at(0, 0, 2), f.at(0, 0, 3));
            h.assertTrue(OilLineNetwork.acceptsLineOn(f.l.getBlockState(supply), Direction.SOUTH), "a Lube Oil Pipe is taken on the supply connection");
            h.assertTrue(!dev.bwr.mod.water.WaterLineNetwork.acceptsLineOn(f.l.getBlockState(supply), Direction.SOUTH)
                    && !dev.bwr.mod.steam.SteamLineNetwork.acceptsLineOn(f.l.getBlockState(supply), Direction.SOUTH), "no water pipe or steam line joins an oil connection");
            // The second steam inlet, for low-pressure steam: on the north side, not beside the first.
            h.assertTrue(b.hasPort(s, AssemblyPort.STEAM_INLET_LP), "the current model has a low-pressure steam inlet");
            var lp = b.portPosition(f.root, s, AssemblyPort.STEAM_INLET_LP);
            var hp = b.portPosition(f.root, s, AssemblyPort.STEAM_INLET);
            h.assertTrue(b.portFace(s, AssemblyPort.STEAM_INLET_LP) == Direction.NORTH && b.portFace(s, AssemblyPort.STEAM_INLET) == Direction.UP, "LP inlet north, main inlet up");
            h.assertTrue(lp.relative(Direction.NORTH).distManhattan(hp.relative(Direction.UP)) > 1, "steam lines on the two inlets do not join");
            h.assertTrue(dev.bwr.mod.steam.SteamLineNetwork.acceptsLineOn(f.l.getBlockState(lp), Direction.NORTH), "a steam line is taken on the LP inlet");
            // The older footprint (a save from before the remodel) has neither: it keeps its four flanges and its own console.
            var old = s.setValue(ModernPumpAssemblyBlock.MODERN, false).setValue(PumpAssemblyBlock.CELL, 0);
            h.assertTrue(b.oilPorts(old).isEmpty() && !b.hasPort(old, AssemblyPort.STEAM_INLET_LP), "the older footprint has no oil connection and no second inlet");
            // The auxiliary oil pump: suction on its back, discharge on its front, FE on the other faces.
            var ps = BwrBlocks.RFT_AUX_OIL_PUMP.get().defaultBlockState().setValue(TurbineAuxBlock.FACING, Direction.NORTH);
            var pb = BwrBlocks.RFT_AUX_OIL_PUMP.get();
            h.assertTrue(pb.oilPortAt(ps, Direction.SOUTH) == Role.RFT_PUMP_SUCTION && pb.oilPortAt(ps, Direction.NORTH) == Role.RFT_PUMP_DISCHARGE, "pump suction back, discharge front");
            h.assertTrue(pb.acFace(ps, Direction.UP) && pb.acFace(ps, Direction.EAST) && !pb.acFace(ps, Direction.NORTH) && !pb.acFace(ps, Direction.SOUTH), "FE on any face but the two flanges");
        });
    }

    @GameTest(template = "empty", templateNamespace = "bwroil", batch = "rftoil2", timeoutTicks = 200)
    public static void aTurbineWithNoOilPipeRunsOnItsOwnConsoleAndSavesNothingNew(GameTestHelper h) {
        run(h, 4040, f -> {
            f.run(1.0, 1200);
            h.assertTrue(!f.rft.isOilPiped(), "not piped: its own console");
            h.assertTrue(f.rft.getBearingDamage() == 0 && !f.rft.isSeized(), "a minute at speed with no oil pipe harms nothing: " + f.rft.getBearingDamage());
            h.assertTrue(Double.isNaN(f.rft.getOilPressurePsig()) && Double.isNaN(f.rft.getBearingTemperatureC()), "the console is not modelled: no readings");
            h.assertTrue(Double.isNaN(sig(f.rft, "oil_pressure")) && sig(f.rft, "oil_piped") == 0 && sig(f.rft, "bearing_alarm") == 0, "the signals say so");
            h.assertTrue("console".equals(f.rft.oilPumpWord()), "pump word: " + f.rft.oilPumpWord());
            var tag = f.rft.saveWithoutMetadata(f.l.registryAccess());
            for (String key : new String[] {"BearingC", "BearingDamage", "LpSteamKg"}) h.assertTrue(!tag.contains(key), "a turbine never piped saves no " + key);
            // An auxiliary pump that feeds no turbine draws nothing and saves nothing but its switch.
            f.supply();
            f.l.setBlock(f.at(0, 0, 2), Blocks.AIR.defaultBlockState(), 3);
            f.l.setBlock(f.at(0, 0, 3), Blocks.AIR.defaultBlockState(), 3);
            var ptag = f.pump.saveWithoutMetadata(f.l.registryAccess());
            h.assertTrue(!ptag.contains("RftOn") && !ptag.contains("Powered") && !ptag.contains("AcFe"), "a new pump saves no key: " + ptag);
        });
    }

    @GameTest(template = "empty", templateNamespace = "bwroil", batch = "rftoil3", timeoutTicks = 200)
    public static void theAuxiliaryPumpCarriesAStartAndThePlayerChangesOverToTheShaftPump(GameTestHelper h) {
        run(h, 4080, f -> {
            f.loop(10_000);
            f.feed();
            f.pump.setRftPump(true);
            // Start-up: 30 % speed on the auxiliary pump.
            int fe = f.pump.acFe();
            f.run(0.3, 20);
            h.assertTrue(f.rft.isOilPiped() && f.rft.isOilSupplyPiped() && f.rft.isOilDrainPiped(), "piped to the pump and back to the tank: " + f.rft.statusLines());
            h.assertTrue(f.rft.isAuxOilPumpRunning() && f.pump.rftPumpRunning(), "the auxiliary pump runs");
            h.assertTrue(fe - f.pump.acFe() == 20 * TurbineAuxBlockEntity.RFT_PUMP_FE_PER_TICK, "and draws 15 kW: " + (fe - f.pump.acFe()));
            h.assertTrue(f.rft.getOilFilm() == 1.0 && f.rft.getOilPressurePsig() >= TurbineAux.OIL_PSIG_NOMINAL, "a full film on the auxiliary pump: " + f.rft.getOilPressurePsig());
            h.assertTrue(!f.rft.isShaftOilPumpRunning() || RftLube.shaftPumpFlow(0.3) >= RftLube.SHAFT_PUMP_RUNNING_FLOW, "the shaft pump gives a trickle at 30 %");
            // At speed both deliver; nothing has stopped the auxiliary pump.
            f.run(1.0, 200);
            h.assertTrue("both".equals(f.rft.oilPumpWord()) && f.pump.rftPumpOn(), "at speed both pumps deliver and the auxiliary pump is still on: " + f.rft.oilPumpWord());
            h.assertTrue(Math.abs(f.rft.getOilPressurePsig() - 30) < 1e-9, "both pumps: 30 psig: " + f.rft.getOilPressurePsig());
            // The changeover is the player stopping the auxiliary pump: the shaft pump carries the bearings and no FE is drawn.
            f.pump.setRftPump(false);
            fe = f.pump.acFe();
            f.run(1.0, 9000);
            h.assertTrue("shaft".equals(f.rft.oilPumpWord()) && !f.pump.rftPumpRunning(), "on the shaft pump: " + f.rft.oilPumpWord());
            h.assertTrue(f.pump.acFe() >= fe, "the stopped pump draws nothing");
            h.assertTrue(Math.abs(f.rft.getOilPressurePsig() - 25) < 1e-9 && f.rft.getOilFilm() == 1.0, "25 psig and a full film on the shaft pump: " + f.rft.getOilPressurePsig());
            h.assertTrue(Math.abs(f.rft.getBearingTemperatureC() - (TurbineAux.AMBIENT_C + TurbineAux.BEARING_RISE_RATED_K)) < 0.5 && f.rft.getBearingDamage() == 0,
                    "bearings settle 28 K over the tank's oil (25 C here), undamaged: " + f.rft.getBearingTemperatureC());
            h.assertTrue(f.rft.getOilTemperatureC() == f.tank.oilC(), "the oil is at the tank's temperature");
            h.assertTrue(sig(f.rft, "shaft_oil_pump_running") == 1 && sig(f.rft, "aux_oil_pump_running") == 0 && Math.abs(sig(f.rft, "oil_pressure") - 25) < 1e-9, "the signals read it");
            // Slowing down with the auxiliary pump off: nothing starts it, the film goes and the bearings wear.
            f.run(0.5, 1200);
            h.assertTrue(!f.pump.rftPumpOn(), "nothing started the auxiliary pump");
            h.assertTrue(f.rft.getOilFilm() < 0.6 && f.rft.getBearingTemperatureC() > TurbineAux.BEARING_DAMAGE_C && f.rft.getBearingDamage() > 0,
                    "half speed on the shaft pump alone wears the bearings: film " + f.rft.getOilFilm() + ", " + f.rft.getBearingTemperatureC() + " C");
            h.assertTrue(sig(f.rft, "bearing_alarm") == 1, "the bearing alarm reads");
            // The oil the turbine uses is the tank's: the same oil, and none is made or lost by the turbine.
            h.assertTrue(f.tank.oilLitres() == 10_000, "the tank's oil is untouched by the turbine's circulation: " + f.tank.oilLitres());
        });
    }

    @GameTest(template = "empty", templateNamespace = "bwroil", batch = "rftoil9", timeoutTicks = 200)
    public static void aThrottledOilValveGivesTheFeedPumpTurbineThatShareOfItsOil(GameTestHelper h) {
        run(h, 4360, f -> {
            f.loop(10_000);
            f.feed();
            f.pump.setRftPump(true);
            f.run(1.0, 40);
            double full = f.rft.getOilFlow();
            h.assertTrue(full > 0 && f.rft.getOilFilm() == 1.0, "no valve: the full flow, " + full);
            // A Lube Oil Valve in the supply line, wide open: nothing changes.
            var pos = f.at(0, 0, 3);
            f.l.setBlock(pos, BwrBlocks.LUBE_OIL_VALVE.get().defaultBlockState().setValue(LubeOilValveBlock.FACING, Direction.NORTH), 3);
            var valve = (dev.bwr.mod.power.LubeOilValveBlockEntity) f.l.getBlockEntity(pos);
            f.run(1.0, 5);
            h.assertTrue(Math.abs(f.rft.getOilFlow() - full) < 1e-9, "a wide open valve passes everything: " + f.rft.getOilFlow());
            // Each step passes its share, of the auxiliary pump's oil and of the shaft pump's (it draws through the same line).
            for (int step = 11; step >= 0; step--) {
                valve.setStep(step);
                f.run(1.0, 5);
                h.assertTrue(Math.abs(f.rft.getOilFlow() - full * step / 11.0) < 1e-9, "step " + step + " passes " + step + "/11: " + f.rft.getOilFlow() + " of " + full);
            }
            h.assertTrue(f.rft.getOilPressurePsig() == 0 && f.rft.isOilPiped(), "shut starves it, as before");
            h.assertTrue(f.pump.rftPumpOn(), "and nothing switched the pump");
        });
    }

    @GameTest(template = "empty", templateNamespace = "bwroil", batch = "rftoil4", timeoutTicks = 200)
    public static void lostOilWipesTheBearingsAndTheShaftSeizes(GameTestHelper h) {
        run(h, 4120, f -> {
            f.loop(10_000);
            f.feed();
            f.pump.setRftPump(true);
            f.run(1.0, 600);
            double warm = f.rft.getBearingTemperatureC();
            h.assertTrue(f.rft.getBearingDamage() == 0 && warm < 90, "healthy with oil: " + warm);
            // A valve shut in the supply line: no oil from either pump (the shaft pump draws through the same line).
            f.l.setBlock(f.at(0, 0, 3), BwrBlocks.LUBE_OIL_VALVE.get().defaultBlockState().setValue(LubeOilValveBlock.FACING, Direction.NORTH).setValue(LubeOilValveBlock.OPEN, false), 3);
            f.run(1.0, 400);
            h.assertTrue(f.rft.isOilPiped() && f.rft.getOilPressurePsig() == 0 && "none".equals(f.rft.oilPumpWord()), "a shut valve starves it and does not put it back on its console: " + f.rft.statusLines());
            h.assertTrue(f.rft.oilPressureAlarm() && f.rft.getBearingTemperatureC() > TurbineAux.BEARING_DAMAGE_C && f.rft.getBearingDamage() > 0,
                    "twenty seconds dry at speed: " + f.rft.getBearingTemperatureC() + " C, damage " + f.rft.getBearingDamage());
            h.assertTrue(f.pump.rftPumpOn(), "the switch is where the player left it");
            // Opened again, the oil is back and the bearings cool; the damage done stays.
            f.l.setBlock(f.at(0, 0, 3), f.l.getBlockState(f.at(0, 0, 3)).setValue(LubeOilValveBlock.OPEN, true), 3);
            double damage = f.rft.getBearingDamage();
            f.run(1.0, 6000);
            h.assertTrue(f.rft.getOilFilm() == 1.0 && f.rft.getBearingTemperatureC() < 90, "oil back, bearings cool: " + f.rft.getBearingTemperatureC());
            h.assertTrue(f.rft.getBearingDamage() >= damage && f.rft.getBearingDamage() < RftLube.SEIZED, "the damage stays: " + f.rft.getBearingDamage());
            // The drain cut: oil with no way back to the tank is no oil.
            f.l.setBlock(f.at(2, 0, 5), Blocks.AIR.defaultBlockState(), 3);
            f.run(1.0, 20);
            h.assertTrue(f.rft.getOilPressurePsig() == 0 && !f.rft.isOilDrainPiped(), "no return, no oil: " + f.rft.statusLines());
            f.pipes(f.at(2, 0, 4), f.at(2, 0, 6));
            f.run(1.0, 20);
            h.assertTrue(f.rft.getOilPressurePsig() > 0, "repaired, the oil is back");
            // An empty tank: nothing to pump. Run to the end: the shaft seizes and stays seized.
            f.tank.drainOil(1e9);
            f.run(1.0, 2400);
            h.assertTrue(f.rft.isSeized() && f.rft.getBearingDamage() == RftLube.SEIZED, "two minutes dry at speed wipes the bearings: " + f.rft.getBearingDamage());
            h.assertTrue(!f.pump.rftPumpRunning(), "a pump with no oil at its suction does not run");
            h.assertTrue(sig(f.rft, "bearing_seized") == 1, "the signal reads seized");
            var tag = f.rft.saveWithoutMetadata(f.l.registryAccess());
            h.assertTrue(tag.getDouble("BearingDamage") == 1.0 && tag.contains("BearingC"), "the damage and the bearing temperature are saved");
            var copy = new FeedwaterPumpBlockEntity(f.root, f.state);
            copy.loadWithComponents(tag, f.l.registryAccess());
            h.assertTrue(copy.isSeized() && copy.isOilPiped(), "and loaded");
            // New bearings (the Turbine Rebuild Kit's action).
            h.assertTrue(f.rft.renewBearings() && !f.rft.isSeized() && f.rft.getBearingDamage() == 0, "renewed");
            h.assertTrue(!f.rft.renewBearings(), "nothing to renew twice");
        });
    }

    @GameTest(template = "empty", templateNamespace = "bwroil", batch = "rftoil5", timeoutTicks = 200)
    public static void theAuxiliaryPumpBySwitchRedstoneAndSignalsAndTheReturnThroughTheFilter(GameTestHelper h) {
        run(h, 4160, f -> {
            f.loop(10_000);
            f.feed();
            var pos = f.at(0, 0, 4);
            // Redstone: power starts it, losing the power stops it, and only a change is a command.
            h.assertTrue(!f.pump.rftPumpOn(), "a pump placed new is off");
            f.l.setBlock(pos.east(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
            h.assertTrue(f.pump.rftPumpOn(), "power starts it");
            f.pump.setRftPump(false);
            f.l.neighborChanged(pos, Blocks.REDSTONE_BLOCK, pos.east());
            h.assertTrue(!f.pump.rftPumpOn(), "a standing signal does not start it again");
            f.pump.setRftPump(true);
            f.l.setBlock(pos.east(), Blocks.AIR.defaultBlockState(), 3);
            h.assertTrue(!f.pump.rftPumpOn(), "losing the power stops it");
            // Signals: the readings and the switch.
            var s = SignalProviders.of(f.pump);
            h.assertTrue(s != null && s.read("attached").getAsDouble() == 1 && s.read("on").getAsDouble() == 0, "the pump has signals");
            h.assertTrue(s.command("on", 1) && f.pump.rftPumpOn(), "the on command starts it");
            f.run(0.2, 5);
            h.assertTrue(s.read("running").getAsDouble() == 1 && s.read("suction").getAsDouble() == 1, "running, full suction");
            // No FE: switched on, not running; nothing else changes.
            var tag = f.pump.saveWithoutMetadata(f.l.registryAccess());
            h.assertTrue(tag.getBoolean("RftOn") && !tag.contains("Powered"), "the switch is saved: " + tag);
            tag.remove("AcFe");
            f.pump.loadWithComponents(tag, f.l.registryAccess());
            h.assertTrue(f.pump.rftPumpOn(), "and loaded");
            for (int i = 0; i < 5; i++) {
                ((net.minecraft.world.level.storage.ServerLevelData) f.l.getLevelData()).setGameTime(f.l.getGameTime() + 1);
                f.rft.pump().fromArray(new double[] {1, 1, 0.2, 1});
                FeedwaterPumpBlockEntity.serverTick(f.l, f.root, f.state, f.rft);
            }
            h.assertTrue(!f.pump.rftPumpRunning() && f.pump.rftPumpOn() && !f.rft.isAuxOilPumpRunning(), "no FE: on but not running");
            // The return: not filtered until a housing stands in the drain run (inlet toward the turbine) or on the tank.
            f.feed();
            f.run(0.2, 5);
            h.assertTrue(!f.rft.isOilReturnFiltered(), "no housing: not filtered");
            f.l.setBlock(f.at(-2, 0, 8), BwrBlocks.OIL_FILTER_HOUSING.get().defaultBlockState().setValue(TurbineAuxBlock.FACING, Direction.NORTH), 3);
            f.run(0.2, 5);
            h.assertTrue(f.rft.isOilDrainPiped() && f.rft.isOilReturnFiltered() && f.rft.getOilPressurePsig() > 0, "through the housing on the return line: " + f.rft.statusLines());
            h.assertTrue(sig(f.rft, "oil_return_filtered") == 1, "the signal reads it");
            var housing = (TurbineAuxBlockEntity) f.l.getBlockEntity(f.at(-2, 0, 8));
            h.assertTrue(housing.tank() == f.tank, "the housing is on the tank's return line");
            // Two turbines' worth of asking still steps the pump once a tick.
            f.feed();
            int fe = f.pump.acFe();
            f.run(0.2, 10);
            h.assertTrue(fe - f.pump.acFe() == 10 * TurbineAuxBlockEntity.RFT_PUMP_FE_PER_TICK, "one draw a tick");
        });
    }

    @GameTest(template = "empty", templateNamespace = "bwroil", batch = "rftoil6", timeoutTicks = 200)
    public static void lowPressureSteamFromTheHpExhaustDrivesTheTurbineAndIsAccountedFor(GameTestHelper h) {
        run(h, 4200, f -> {
            var l = f.l;
            var b = f.block;
            var s = f.state;
            // An HP turbine to the north; a steam line from its exhaust flange to the feed pump turbine's low-pressure inlet.
            var hp = PowerModuleRuntimeCheck.place(l, BwrBlocks.HP_TURBINE.get(), f.at(0, 0, -12), Direction.EAST);
            var hb = hp.block();
            var exPort = hb.portPosition(hp.getBlockPos(), hp.getBlockState(), AssemblyPort.STEAM_EXHAUST);
            var exFace = hb.portFace(hp.getBlockState(), AssemblyPort.STEAM_EXHAUST);
            var lpPort = b.portPosition(f.root, s, AssemblyPort.STEAM_INLET_LP);
            BlockPos a = lpPort.relative(Direction.NORTH), e = exPort.relative(exFace), e2 = exPort.relative(exFace, 3);
            int top = f.root.getY() + 8;
            steam(l, e, e2);
            steam(l, e2, new BlockPos(e2.getX(), top, e2.getZ()));
            steam(l, new BlockPos(e2.getX(), top, e2.getZ()), new BlockPos(a.getX(), top, e2.getZ()));
            steam(l, new BlockPos(a.getX(), top, e2.getZ()), new BlockPos(a.getX(), top, a.getZ()));
            steam(l, new BlockPos(a.getX(), top, a.getZ()), a);
            // The exhaust to a receiver, as a feed pump turbine has always had.
            BlockPos exhaust = b.portPosition(f.root, s, AssemblyPort.STEAM_EXHAUST).relative(b.portFace(s, AssemblyPort.STEAM_EXHAUST));
            steam(l, exhaust, exhaust.south(2));
            l.setBlock(exhaust.south(3), BwrBlocks.TURBINE_STEAM_OUTLET.get().defaultBlockState(), 3);
            var outlet = (dev.bwr.mod.steam.TurbineSteamOutletBlockEntity) l.getBlockEntity(exhaust.south(3));
            outlet.setCommandedFlowKgPerS(500);
            hp.outletPsia = 145;
                hp.flowKgPerS = dev.bwr.core.feedwater.FeedwaterDesign.RATED_FEEDWATER_FLOW_KG_PER_S; // the main turbine at rated load
            // 7 kg of reheat steam already in the LP chest (what the HP turbine's exhaust delivers to a standing request).
            var tag = f.rft.saveWithoutMetadata(l.registryAccess());
            tag.putDouble("LpSteamKg", 7);
            f.rft.loadWithComponents(tag, l.registryAccess());
            f.rft.setComputerControlled(true);
            f.rft.setRunning(true);
            double used = 0, peak = 0;
            long exported = 0;
            boolean asked = false;
            for (int i = 0; i < 100; i++) {
                ((net.minecraft.world.level.storage.ServerLevelData) l.getLevelData()).setGameTime(l.getGameTime() + 1);
                exported += outlet.drainMilliBuckets(Long.MAX_VALUE, false);
                FeedwaterPumpBlockEntity.serverTick(l, f.root, s, f.rft);
                used += f.rft.getLpSteamKgPerS() * DT;
                peak = Math.max(peak, f.rft.getLpSteamKgPerS());
                asked |= hp.extractionRequests() == 1;
                h.assertTrue(f.rft.getHpSteamKgPerS() == 0, "no main steam line: no main steam");
            }
            exported += outlet.drainMilliBuckets(Long.MAX_VALUE, false);
            h.assertTrue(f.rft.isLpSteamPiped() && !f.rft.isHpSteamPiped(), "the survey finds the hot reheat line and no main steam");
            h.assertTrue(Math.abs(f.rft.getLpSteamPsia() - 145) < 1e-9, "the line's pressure is the HP turbine's exhaust pressure at rated load");
            h.assertTrue(used > 0.05 && peak > 0 && f.rft.pump().getSpeedFraction() > 0.05, "the turbine runs up on low-pressure steam alone: " + used + " kg, speed " + f.rft.pump().getSpeedFraction());
            h.assertTrue(asked, "it keeps a standing request on the HP turbine's exhaust");
            double left = f.rft.saveWithoutMetadata(l.registryAccess()).getDouble("LpSteamKg");
            h.assertTrue(Math.abs(7 - used - left) < 1e-6, "steam used is steam taken from the chest: 7 - " + used + " != " + left);
            h.assertTrue(Math.abs(used * 1000 - exported) < 1.01, "and all of it leaves by the exhaust: " + used + " kg, " + exported + " mB");
            // Stopped, it asks for no more.
            f.rft.setRunning(false);
            for (int i = 0; i < 3; i++) {
                ((net.minecraft.world.level.storage.ServerLevelData) l.getLevelData()).setGameTime(l.getGameTime() + 1);
                FeedwaterPumpBlockEntity.serverTick(l, f.root, s, f.rft);
            }
            h.assertTrue(hp.extractionRequests() == 0, "a stopped turbine asks for no steam");
        });
    }

    /** Lays a steam line through the corners and returns nothing; the corners look at their neighbours again, as a player's pipe does. */
    private static void steamRun(ServerLevel l, java.util.List<BlockPos> placed, BlockPos... corners) {
        for (int i = 1; i < corners.length; i++)
            for (var p : BlockPos.betweenClosed(corners[i - 1], corners[i])) { l.setBlock(p, BwrBlocks.PRESSURISED_TUBE.get().defaultBlockState(), 3); placed.add(p.immutable()); }
        for (var p : java.util.List.copyOf(placed)) l.setBlock(p, BwrBlocks.PRESSURISED_TUBE.get().stateWithConnections(l, p), 3);
    }

    private static double field(Object o, Class<?> owner, String name) throws Exception {
        var f = owner.getDeclaredField(name);
        f.setAccessible(true);
        return f.getDouble(o);
    }

    private static void setField(Object o, Class<?> owner, String name, double v) throws Exception {
        var f = owner.getDeclaredField(name);
        f.setAccessible(true);
        f.setDouble(o, v);
    }

    /** Puts {@code kg} of reheat steam in the turbine's LP chest (what a standing request on the HP exhaust delivers), through its save. */
    private static void chest(Fx f, double kg) {
        var tag = f.rft.saveWithoutMetadata(f.l.registryAccess());
        tag.putDouble("LpSteamKg", kg);
        f.rft.loadWithComponents(tag, f.l.registryAccess());
    }

    /** Steps the running turbine and returns the low-pressure steam it used, kg. */
    private static double steamTicks(Fx f, int ticks) {
        double used = 0;
        for (int i = 0; i < ticks; i++) {
            ((net.minecraft.world.level.storage.ServerLevelData) f.l.getLevelData()).setGameTime(f.l.getGameTime() + 1);
            FeedwaterPumpBlockEntity.serverTick(f.l, f.root, f.state, f.rft);
            used += f.rft.getLpSteamKgPerS() * DT;
        }
        return used;
    }

    /**
     * Part 5 (TURBINE-DRIVEN-PUMPS.md, Exhaust): the exhaust piped to a heater's cascade inlet is taken only while it is hotter than the
     * heater's shell; a hotter shell passes it by and it goes on to the condenser the cascade ends at; with no condenser there it waits in
     * the line and the turbine is held back. No mass is lost in any of the three.
     */
    @GameTest(template = "empty", templateNamespace = "bwroil", batch = "rftoil7", timeoutTicks = 200)
    public static void theExhaustGoesIntoAHeaterOnlyWhenItIsHotterThanTheShell(GameTestHelper h) {
        run(h, 4280, f -> {
            var l = f.l;
            var b = f.block;
            var s = f.state;
            var placed = new java.util.ArrayList<BlockPos>();
            BlockPos heaterRoot = f.at(-14, 0, -4);
            dev.bwr.mod.condenser.CondenserBlockEntity condenser = null;
            try {
                // Low-pressure steam, as in the test above: an HP turbine whose exhaust flange the LP inlet's line reaches.
                var hp = PowerModuleRuntimeCheck.place(l, BwrBlocks.HP_TURBINE.get(), f.at(0, 0, -12), Direction.EAST);
                var hb = hp.block();
                var exPort = hb.portPosition(hp.getBlockPos(), hp.getBlockState(), AssemblyPort.STEAM_EXHAUST);
                var exFace = hb.portFace(hp.getBlockState(), AssemblyPort.STEAM_EXHAUST);
                BlockPos a = b.portPosition(f.root, s, AssemblyPort.STEAM_INLET_LP).relative(Direction.NORTH), e = exPort.relative(exFace), e2 = exPort.relative(exFace, 3);
                int top = f.root.getY() + 8;
                steamRun(l, placed, e, e2, new BlockPos(e2.getX(), top, e2.getZ()), new BlockPos(a.getX(), top, e2.getZ()), new BlockPos(a.getX(), top, a.getZ()), a);
                hp.outletPsia = 145;
                hp.flowKgPerS = dev.bwr.core.feedwater.FeedwaterDesign.RATED_FEEDWATER_FLOW_KG_PER_S; // the main turbine at rated load
                // An LP feedwater heater; the turbine's exhaust piped to its cascade inlet (DRAIN_IN).
                var heaterBlock = BwrBlocks.LP_FEEDWATER_HEATER.get();
                var hs = heaterBlock.controllerState(Direction.NORTH);
                l.setBlock(heaterRoot, hs, 3);
                heaterBlock.setPlacedBy(l, heaterRoot, hs, null, new ItemStack(heaterBlock));
                var heater = (dev.bwr.mod.heating.FeedwaterHeaterBlockEntity) l.getBlockEntity(heaterRoot);
                var in = heaterBlock.spot(heaterRoot, l.getBlockState(heaterRoot), dev.bwr.mod.heating.HeatingEquipmentBlock.DRAIN_IN);
                h.assertTrue(heater != null && in != null, "the heater formed");
                BlockPos x0 = b.portPosition(f.root, s, AssemblyPort.STEAM_EXHAUST).relative(b.portFace(s, AssemblyPort.STEAM_EXHAUST)), in0 = in.pos().relative(in.face());
                int y6 = f.root.getY() + 6;
                steamRun(l, placed, x0, x0.south(2), new BlockPos(x0.getX(), y6, x0.getZ() + 2), new BlockPos(in0.getX(), y6, x0.getZ() + 2), new BlockPos(in0.getX(), y6, in0.getZ()), in0);
                f.rft.setComputerControlled(true);
                f.rft.setRunning(true);
                Class<?> H = dev.bwr.mod.heating.HeatingEquipmentBlockEntity.class, F = dev.bwr.mod.heating.FeedwaterHeaterBlockEntity.class;
                double exhaustC = FeedwaterPumpBlockEntity.exhaustTemperatureC();
                h.assertTrue(exhaustC > 95 && exhaustC < 101, "the exhaust is saturated steam at the exhaust pressure: " + exhaustC);

                // A: a shell that is not hotter than the exhaust (here a heater with no pressure on its shell) takes it, mass and heat.
                chest(f, 7);
                double usedA = steamTicks(f, 60);
                h.assertTrue(f.rft.isExhaustToCascade() && !f.rft.isExhaustRejected() && !f.rft.isExhaustBlocked(), "the exhaust goes into the cascade: " + f.rft.statusLines());
                h.assertTrue(usedA > 0.05, "the turbine ran: " + usedA);
                h.assertTrue(Math.abs(field(heater, H, "drainHoldKg") - usedA) < 1e-9 && f.rft.getExhaustHoldKg() == 0, "all of it is in the heater: " + field(heater, H, "drainHoldKg") + " of " + usedA);
                double kJ = field(heater, H, "drainHoldKJ");
                h.assertTrue(kJ / usedA > 2300 && kJ / usedA < 2600, "with the exhaust's enthalpy (reheat steam less the shaft work): " + kJ / usedA);

                // B: a shell hotter than the exhaust (LP heater 2's 20.4 psia: 109 C) does not take it. This heater's cascade reaches no
                // condenser, so the exhaust waits in the line and the turbine is held back: nothing is thrown away.
                setField(heater, F, "shellPsia", 20.4);
                chest(f, 20);
                double usedB = steamTicks(f, 400);
                h.assertTrue(f.rft.isExhaustRejected() && f.rft.isExhaustBlocked(), "not taken, and nowhere to go: " + f.rft.statusLines());
                h.assertTrue(f.rft.getExhaustHeaterShellC() > exhaustC, "the shell is hotter than the exhaust: " + f.rft.getExhaustHeaterShellC());
                h.assertTrue(Math.abs(field(heater, H, "drainHoldKg") - usedA) < 1e-9, "the heater took none of it");
                h.assertTrue(Math.abs(f.rft.getExhaustHoldKg() - usedB) < 1e-9 && usedB <= 5 + 1e-9, "it waits in the line, at most the line's 5 kg: " + usedB);
                h.assertTrue(f.rft.getLpSteamKgPerS() == 0 && f.rft.getSteamDrawKgPerS() == 0, "and the turbine gets no more steam");
                h.assertTrue(sig(f.rft, "exhaust_not_taken") == 1 && sig(f.rft, "exhaust_blocked") == 1, "the signals flag it");
                var saved = f.rft.saveWithoutMetadata(l.registryAccess());
                h.assertTrue(Math.abs(saved.getDouble("ExhaustHoldKg") - usedB) < 1e-9, "the waiting exhaust is saved");

                // C: the heater's own cascade line piped to a condenser's shell. The exhaust the heater does not take goes on to that condenser.
                condenser = PowerModuleRuntimeCheck.attachCondenser(hp);
                var layout = condenser.layout();
                var facing = condenser.getBlockState().getValue(dev.bwr.mod.condenser.CondenserBlock.FACING);
                var cell = layout.cells.stream().filter(c -> c.local().equals(new BlockPos(5, 2, 8))).findFirst().orElseThrow();
                BlockPos shell = layout.world(condenser.getBlockPos(), facing, cell), end = shell.north();
                var out = heaterBlock.spot(heaterRoot, l.getBlockState(heaterRoot), dev.bwr.mod.heating.HeatingEquipmentBlock.DRAIN_OUT);
                BlockPos d0 = out.pos().relative(out.face());
                steamRun(l, placed, d0, new BlockPos(d0.getX(), end.getY(), d0.getZ()), new BlockPos(d0.getX(), end.getY(), end.getZ() - 2), new BlockPos(end.getX(), end.getY(), end.getZ() - 2), end);
                h.assertTrue(dev.bwr.mod.condenser.CondenserBlock.drainInlet(l.getBlockState(shell), Direction.NORTH), "the heater's cascade line ends on the condenser shell");
                // The heater looks at its pipes on its own tick (it also sends on what it holds, and with no reactor reads no shell pressure).
                ((net.minecraft.world.level.storage.ServerLevelData) l.getLevelData()).setGameTime(l.getGameTime() + 25);
                heater.serverTick(l, heaterRoot, l.getBlockState(heaterRoot));
                h.assertTrue(heater.drainRoute().condenser(), "the heater's cascade leads to the condenser: " + heater.drainRoute());
                setField(heater, F, "shellPsia", 20.4);
                double hotwell = condenser.plant().condensate(), waiting = f.rft.getExhaustHoldKg();
                chest(f, 20);
                double usedC = steamTicks(f, 80);
                h.assertTrue(f.rft.isExhaustRejected() && !f.rft.isExhaustBlocked() && f.rft.getExhaustToCondenserKgPerS() > 0 && f.rft.getExhaustToHeaterKgPerS() == 0,
                        "not taken by the heater, sent on to the condenser: " + f.rft.statusLines());
                h.assertTrue(usedC > 0.05 && f.rft.getExhaustHoldKg() == 0, "the turbine runs again and the line is empty: " + usedC);
                h.assertTrue(Math.abs(condenser.plant().condensate() - hotwell - waiting - usedC) < 1e-6,
                        "every kilogram is in the hotwell: " + (condenser.plant().condensate() - hotwell) + " of " + (waiting + usedC));
                h.assertTrue(field(heater, H, "drainHoldKg") == 0, "and none in the heater");

                // D: a cooler shell (LP heater 1's 4.4 psia: 69 C) takes it again.
                setField(heater, F, "shellPsia", 4.4);
                chest(f, 20);
                double usedD = steamTicks(f, 40);
                h.assertTrue(!f.rft.isExhaustRejected() && f.rft.getExhaustToHeaterKgPerS() > 0 && Math.abs(field(heater, H, "drainHoldKg") - usedD) < 1e-9,
                        "a shell cooler than the exhaust takes it: " + f.rft.statusLines());
                h.assertTrue(f.rft.getExhaustHeaterShellC() < exhaustC, "shell " + f.rft.getExhaustHeaterShellC());
            } finally {
                for (var p : placed) l.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
                l.removeBlock(heaterRoot, false);
                if (condenser != null) l.removeBlock(condenser.getBlockPos(), false);
            }
        });
    }

    /**
     * The auxiliary oil pump set at its real size: two blocks, one machine (TURBINE-DRIVEN-PUMPS.md, "The auxiliary oil pump set"). The
     * other tests place the pump cell alone, as a save from before the two-block model holds it, so they keep covering old saves.
     */
    @GameTest(template = "empty", templateNamespace = "bwroil", batch = "rftoil8", timeoutTicks = 200)
    public static void theAuxiliaryPumpSetIsTwoBlocksAndEitherCellAnswersForIt(GameTestHelper h) {
        run(h, 4320, f -> {
            var set = (dev.bwr.mod.power.RftAuxOilPumpBlock) BwrBlocks.RFT_AUX_OIL_PUMP.get();
            var pos = f.at(0, 0, 4);
            var motor = pos.east();
            h.assertTrue(dev.bwr.mod.power.RftAuxOilPumpBlock.motorPos(pos, Direction.NORTH).equals(motor)
                    && dev.bwr.mod.power.RftAuxOilPumpBlock.motorPos(pos, Direction.EAST).equals(pos.south())
                    && dev.bwr.mod.power.RftAuxOilPumpBlock.motorPos(pos, Direction.SOUTH).equals(pos.west())
                    && dev.bwr.mod.power.RftAuxOilPumpBlock.motorPos(pos, Direction.WEST).equals(pos.north()), "the motor cell is where the model's motor is, for every facing");
            // An old one-block pump, piped: it works alone, and using it sets its motor in the free cell beside it.
            f.loop(10_000);
            h.assertTrue(f.l.getBlockState(motor).isAir() && f.pump != null, "the pump cell alone, as an old save has it");
            var player = net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(f.l);
            f.l.getBlockState(pos).useWithoutItem(f.l, player, new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pos), Direction.UP, pos, false));
            player.closeContainer();
            var ms = f.l.getBlockState(motor);
            h.assertTrue(ms.is(set) && dev.bwr.mod.power.RftAuxOilPumpBlock.isMotor(ms) && ms.getValue(TurbineAuxBlock.FACING) == Direction.NORTH, "the motor is set beside it: " + ms);
            h.assertTrue(f.l.getBlockEntity(motor) == null && f.l.getBlockEntity(pos) == f.pump, "one block entity, in the pump cell");
            h.assertTrue(dev.bwr.mod.signal.DeviceResolver.resolve(f.l, motor) == f.pump && dev.bwr.mod.signal.DeviceResolver.resolve(f.l, pos) == f.pump, "either cell is the pump to a panel or a computer");
            // The oil flanges stay the pump cell's; the motor cell has none and no Lube Oil Pipe joins it.
            for (var d : Direction.values()) h.assertTrue(set.oilPortAt(ms, d) == null && OilLineNetwork.roleAt(ms, d) == null, "no oil port on the motor cell: " + d);
            h.assertTrue(set.oilPortAt(f.l.getBlockState(pos), Direction.SOUTH) == Role.RFT_PUMP_SUCTION && set.oilPortAt(f.l.getBlockState(pos), Direction.NORTH) == Role.RFT_PUMP_DISCHARGE, "suction back, discharge front, on the pump cell");
            // FE on the motor cell (the terminal box): any face but the coupling's, into the pump's one bus.
            var cap = net.neoforged.neoforge.capabilities.Capabilities.EnergyStorage.BLOCK;
            h.assertTrue(f.l.getCapability(cap, motor, Direction.WEST) == null, "no FE through the coupling face");
            for (var d : new Direction[] {Direction.UP, Direction.DOWN, Direction.EAST, Direction.NORTH, Direction.SOUTH})
                h.assertTrue(f.l.getCapability(cap, motor, d) == f.pump.acEnergy, "FE on the motor cell's " + d + " face is the pump's bus");
            h.assertTrue(f.l.getCapability(cap, pos, Direction.UP) == f.pump.acEnergy && f.l.getCapability(cap, pos, Direction.NORTH) == null, "the pump cell as before");
            double before = f.pump.acFe();
            int took = f.l.getCapability(cap, motor, Direction.UP).receiveEnergy(5000, false);
            h.assertTrue(took > 0 && Math.abs(f.pump.acFe() - before - took) < 1e-9, "FE given to the motor cell is in the pump: " + took);
            // Redstone on the motor cell starts and stops the pump; it runs the turbine's bearings as the one-block pump did.
            h.assertTrue(!f.pump.rftPumpOn(), "off");
            f.l.setBlock(motor.above(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
            h.assertTrue(f.pump.rftPumpOn(), "power on the motor cell starts it");
            f.feed();
            f.run(0.3, 20);
            h.assertTrue(f.pump.rftPumpRunning() && f.rft.isAuxOilPumpRunning() && f.rft.getOilFilm() == 1.0 && f.rft.getOilPressurePsig() >= TurbineAux.OIL_PSIG_NOMINAL, "it carries the bearings: " + f.rft.getOilPressurePsig());
            f.l.setBlock(motor.above(), Blocks.AIR.defaultBlockState(), 3);
            h.assertTrue(!f.pump.rftPumpOn(), "losing the power stops it");
            // Breaking either cell takes the whole set.
            f.l.removeBlock(motor, false);
            h.assertTrue(f.l.getBlockState(pos).isAir() && f.l.getBlockState(motor).isAir(), "the motor cell broken: the pump goes with it");
            dev.bwr.mod.power.RftAuxOilPumpBlock.place(f.l, pos, Direction.NORTH);
            h.assertTrue(f.l.getBlockState(pos).is(set) && f.l.getBlockState(motor).is(set) && f.l.getBlockEntity(pos) instanceof TurbineAuxBlockEntity, "a new set");
            f.l.removeBlock(pos, false);
            h.assertTrue(f.l.getBlockState(pos).isAir() && f.l.getBlockState(motor).isAir(), "the pump cell broken: the motor goes with it");
            // A set is refused where the motor cell is taken: the item places nothing.
            f.l.setBlock(motor, Blocks.STONE.defaultBlockState(), 3);
            var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pos.below()), Direction.UP, pos.below(), false);
            f.l.setBlock(pos.below(), Blocks.STONE.defaultBlockState(), 3);
            player.setPos(pos.getX() + .5, pos.getY(), pos.getZ() - 2.5);
            player.setYRot(0);   // looking south: the set faces north, its motor to the east
            var ctx = new net.minecraft.world.item.context.BlockPlaceContext(player, net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(set), hit);
            h.assertTrue(set.getStateForPlacement(ctx) == null, "no room for the motor: not placed");
            f.l.setBlock(motor, Blocks.AIR.defaultBlockState(), 3);
            var placed = set.getStateForPlacement(ctx);
            h.assertTrue(placed != null && placed.getValue(TurbineAuxBlock.FACING) == Direction.NORTH && !dev.bwr.mod.power.RftAuxOilPumpBlock.isMotor(placed), "with room it is placed, the pump cell where you aim: " + placed);
            f.l.setBlock(pos, placed, 3);
            set.setPlacedBy(f.l, pos, placed, player, new ItemStack(set));
            h.assertTrue(f.l.getBlockState(motor).is(set) && dev.bwr.mod.power.RftAuxOilPumpBlock.isMotor(f.l.getBlockState(motor)), "placing the item sets both cells");
        });
    }

    private static void steam(ServerLevel l, BlockPos a, BlockPos b) {
        for (var p : BlockPos.betweenClosed(a, b)) l.setBlock(p, BwrBlocks.PRESSURISED_TUBE.get().defaultBlockState(), 3);
    }
}
