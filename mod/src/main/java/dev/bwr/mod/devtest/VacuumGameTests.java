package dev.bwr.mod.devtest;

import dev.bwr.core.CoreConfig;
import dev.bwr.core.ReactorCore;
import dev.bwr.core.offgas.GasMix;
import dev.bwr.core.offgas.NobleGas;
import dev.bwr.mod.BwrMod;
import dev.bwr.mod.condenser.CondenserBlock;
import dev.bwr.mod.condenser.CondenserBlockEntity;
import dev.bwr.mod.offgas.*;
import dev.bwr.mod.reactor.RpvSteamOutletBlockEntity;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.core.turbine.SurfaceCondenser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The condenser vacuum and off-gas equipment in a world: a condenser with a vacuum port and no air removal loses vacuum, the SJAE with
 * motive steam and the CAR pump with power restore it, a leaking bundle's gas shows up at the off-gas bed, and (with Mekanism) the bed's
 * krypton/xenon/hydrogen/oxygen tanks. Namespace {@code bwrvacuum}. The SJAE test uses a real reactor, nozzle and steam tube run.
 * No client types here.
 */
@GameTestHolder("bwrvacuum")
@PrefixGameTestTemplate(false)
public final class VacuumGameTests {
    private VacuumGameTests() {}

    /** A condenser, its top-row vacuum port facing up, and the first air line pipe above that port. */
    private record Fx(ServerLevel l, BlockPos root, CondenserBlockEntity owner, BlockPos port, BlockPos pipe) {}

    private static Fx condenser(GameTestHelper h, int x, boolean withPort) {
        return condenser(h, new BlockPos(x, 210, 13000), withPort);
    }

    private static Fx condenser(GameTestHelper h, BlockPos root, boolean withPort) {
        var l = h.getLevel();
        ReleaseRegressionTests.load(l, root);
        // The test world persists between runs: clear whatever an earlier run left here.
        for (BlockPos p : BlockPos.betweenClosed(root.offset(-14, -2, -14), root.offset(14, 16, 14)))
            if (!l.getBlockState(p).isAir()) l.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16);
        var block = BwrBlocks.ARABELLE_CONDENSER.get();
        var state = block.defaultBlockState();
        l.setBlock(root, state, 3);
        block.setPlacedBy(l, root, state, null, new ItemStack(block));
        var owner = (CondenserBlockEntity) l.getBlockEntity(root);
        h.assertTrue(owner.ready(), "condenser fixture incomplete");
        BlockPos top = null;
        for (var c : owner.layout().cells) {
            var p = owner.layout().world(root, Direction.NORTH, c);
            if (top == null || p.getY() > top.getY()) top = p;
        }
        BlockPos port = top.above();
        if (withPort) placePort(l, port);
        return new Fx(l, root, owner, port, port.above());
    }

    private static void placePort(ServerLevel l, BlockPos port) {
        var b = BwrBlocks.VACUUM_PORT.get();
        var s = b.defaultBlockState().setValue(VacuumPortBlock.FACING, Direction.UP);
        l.setBlock(port, s, 3);
        b.setPlacedBy(l, port, s, null, new ItemStack(b));
    }

    private static void pipe(ServerLevel l, BlockPos at) {
        l.setBlock(at, BwrBlocks.AIR_LINE.get().stateWithConnections(l, at), 3);
    }

    /** SJAE or CAR pump east of the pipe, facing east: suction on its west face (the pipe), discharge east. */
    private static BlockPos machine(ServerLevel l, Fx f, BlockState s) {
        pipe(l, f.pipe);
        BlockPos at = f.pipe.east();
        l.setBlock(at, s, 3);
        return at;
    }

    private static void run(Fx f, SjaeBlockEntity sjae, BlockPos sjaePos, CarPumpBlockEntity car, BlockPos carPos, int ticks) {
        for (int i = 0; i < ticks; i++) {
            f.owner.plant().tick(.05);
            if (sjae != null) SjaeBlockEntity.serverTick(f.l, sjaePos, f.l.getBlockState(sjaePos), sjae);
            if (car != null) {
                car.energy().setStored(car.energy().getMaxEnergyStored());
                CarPumpBlockEntity.serverTick(f.l, carPos, f.l.getBlockState(carPos), car);
            }
        }
    }

    @GameTest(template = "empty", templateNamespace = "bwrvacuum", batch = "vacuumbatch", timeoutTicks = 400)
    public static void condenserWithNoAirRemovalLosesVacuum(GameTestHelper h) {
        var f = condenser(h, 13000, false);
        var plant = f.owner.plant();
        plant.fillCold(500000, false);
        run(f, null, null, null, null, 4000);
        h.assertTrue(!plant.airModelled() && plant.gas.mass() == 0, "a condenser without a vacuum port must behave as before (no gas kept)");
        placePort(f.l, f.port);
        h.assertTrue(plant.airModelled(), "fitting the vacuum port did not switch the model on");
        double v0 = plant.vacuumInHg(), air0 = plant.gas.airKg;
        h.assertTrue(Math.abs(air0 - dev.bwr.core.turbine.SurfaceCondenser.TYPICAL_AIR_KG) < 1e-9, "the switch-on should start from a healthy running condenser: " + air0);
        for (int i = 0; i < 20 * 3600 * 2; i++) plant.tick(1.0); // 40 hours at 1 s steps
        h.assertTrue(plant.gas.airKg > air0 + 30, "air did not build up: " + plant.gas.airKg);
        h.assertTrue(plant.vacuumInHg() < v0 - 2, "vacuum did not fall: " + v0 + " -> " + plant.vacuumInHg());
        var saved = f.owner.saveWithoutMetadata(f.l.registryAccess());
        f.owner.loadWithComponents(saved, f.l.registryAccess());
        h.assertTrue(f.owner.plant().airModelled() && Math.abs(f.owner.plant().gas.airKg - plant.gas.airKg) < 1e-6, "the vacuum model or its air did not survive a save");
        h.succeed();
    }

    private static void tube(ServerLevel l, BlockPos a, BlockPos b) {
        for (BlockPos p : BlockPos.betweenClosed(a, b)) l.setBlock(p, BwrBlocks.PRESSURISED_TUBE.get().stateWithConnections(l, p), 3);
    }

    /**
     * The real steam path: a formed reactor vessel (the fixture the condenser runtime check uses), its steam nozzle, a pressurised
     * tube run to the SJAE's steam inlet, and the real survey and claim. Step 1: no nozzle yet, so no motive steam and no ejection.
     * Step 2: the nozzle is fitted and the ejector pulls air and feeds the off-gas bed. Step 3: a leaking bundle's gas in the vessel
     * is swept out with the steam and shows at the off-gas bed (and, with Mekanism, in the bed's tanks).
     */
    @GameTest(template = "empty", templateNamespace = "bwrvacuum", batch = "vacuumbatch", timeoutTicks = 2600)
    public static void sjaeOnARealSteamLineRestoresVacuumAndALeakersGasReachesTheBed(GameTestHelper h) {
        var l = h.getLevel();
        var f = condenser(h, new BlockPos(164, 200, 100), true);
        var plant = f.owner.plant();
        plant.fillCold(500000, false);
        // Every chunk the vessel and its steam run touch must be fully available (the machines read nothing else).
        for (int cx = 9; cx <= 11; cx++) for (int cz = 5; cz <= 9; cz++) { l.setChunkForced(cx, cz, true); l.getChunk(cx, cz); }
        var reactor = PumpAssemblyRuntimeCheck.vessel(l);
        reactor.core().initialiseHotShutdown();
        BlockPos at = machine(l, f, BwrBlocks.STEAM_JET_AIR_EJECTOR.get().defaultBlockState().setValue(SjaeBlock.FACING, Direction.EAST));
        BlockPos bedPos = at.east();
        l.setBlock(bedPos, BwrBlocks.OFF_GAS_HOLDUP_BED.get().defaultBlockState().setValue(OffGasBlock.FACING, Direction.EAST), 3);
        BlockPos inlet = at.above(), np = new BlockPos(164, 201, 127);
        tube(l, new BlockPos(164, 201, 126), new BlockPos(164, inlet.getY(), 126));
        tube(l, new BlockPos(164, inlet.getY(), 126), new BlockPos(inlet.getX(), inlet.getY(), 126));
        tube(l, new BlockPos(inlet.getX(), inlet.getY(), 126), inlet);
        var sjae = (SjaeBlockEntity) l.getBlockEntity(at);
        var bed = (OffGasBlockEntity) l.getBlockEntity(bedPos);
        GasMix start = new GasMix();
        start.airKg = 60;
        plant.restoreGas(start);
        var core = reactor.core();
        int[] t = {0};
        double[] air = {0};
        h.onEachTick(() -> {
            int n = t[0]++;
            if (n < 1500 && n != 100 && l.getBlockEntity(np) instanceof RpvSteamOutletBlockEntity nz) nz.flowKgPerS(core.getPressurePsig());
            if (n >= 100) for (int i = 0; i < 19; i++) {
                plant.tick(.05);
                SjaeBlockEntity.serverTick(l, at, l.getBlockState(at), sjae);
            }
            if (n == 99) {
                h.assertTrue(Math.abs(plant.gas.airKg - (60 + SurfaceCondenser.AIR_INLEAK_KG_PER_S * 5)) < 3 && sjae.motiveKgPerS() == 0 && sjae.ejectedAirKgPerS() == 0,
                        "an ejector with no steam line moved air: " + plant.gas.airKg + " motive " + sjae.motiveKgPerS());
            }
            if (n == 100) {
                l.setBlock(np, BwrBlocks.RPV_STEAM_OUTLET.get().defaultBlockState(), 3);
                var nozzle = (RpvSteamOutletBlockEntity) l.getBlockEntity(np);
                nozzle.noteController(reactor.getBlockPos());
                nozzle.setPosition(1);
                nozzle.refreshAttachment(l);
                nozzle.refreshLine(l);
            }
            if (n == 1000) {
                h.assertTrue(sjae.motivePsig() > 50 && sjae.motiveKgPerS() > 0.1, "no motive steam from the real line: psig " + sjae.motivePsig() + " kg/s " + sjae.motiveKgPerS() + " connected " + sjae.connected()
                        + " nozzles " + dev.bwr.mod.steam.SteamLineNetwork.survey(l, at).nozzles() + " formed " + reactor.isFormed() + " inletState " + l.getBlockState(inlet) + " corePsig " + core.getPressurePsig()
                        + " lastFlow " + ((RpvSteamOutletBlockEntity) l.getBlockEntity(np)).getLastFlowKgPerS() + " formedNozzle " + ((RpvSteamOutletBlockEntity) l.getBlockEntity(np)).isPartOfFormedReactor()
                        + " avail " + dev.bwr.mod.steam.SteamValveRouting.available(l, at, (RpvSteamOutletBlockEntity) l.getBlockEntity(np)) + " open " + ((RpvSteamOutletBlockEntity) l.getBlockEntity(np)).getLineOpenFraction()
                        + " ctrl " + ((RpvSteamOutletBlockEntity) l.getBlockEntity(np)).getControllerPos() + " want " + dev.bwr.core.turbine.AirRemoval.sjaeMotiveKgPerS(core.getPressurePsig())
                        + " loadedBE " + dev.bwr.mod.world.LoadedWorld.blockEntity(l, np) + " claim " + dev.bwr.mod.steam.SteamValveRouting.claim(l, at, (RpvSteamOutletBlockEntity) l.getBlockEntity(np), 10.0));
                h.assertTrue(plant.gas.airKg < 45, "the ejector did not pull the air down on real steam: " + plant.gas.airKg);
                h.assertTrue(sjae.dischargingToOffGas() && bed.system().airPassedKg() > 5, "the discharge did not reach the off-gas bed");
                bed.system().step(1);
                air[0] = bed.system().totalInletBq();
                h.assertTrue(air[0] == 0, "a sound core showed fission gas at the bed: " + air[0]);
                core.addFuelGasBq(NobleGas.XE133.ordinal(), 5.0e16);
                core.addFuelGasBq(NobleGas.KR87.ordinal(), 5.0e15);
            }
            if (n >= 1000 && n < 1500) plant.addSteamBorneGas(0.5, core.drawSteamBorneGas(0.5 * 4));
            if (n == 1499) {
                for (int i = 0; i < 40; i++) bed.system().step(600);
                h.assertTrue(bed.system().totalInletBq() > 1.0e11, "a leaking bundle's gas did not show at the off-gas bed: " + bed.system().totalInletBq());
                h.assertTrue(bed.system().bufferMb(NobleGas.Family.XENON) > 1, "no xenon came off the delay bed");
                if (BwrMod.isMekanismPresent()) {
                    String err = dev.bwr.mod.mekanism.OffGasMekanismCheck.run(l, bedPos);
                    h.assertTrue(err == null, "Mekanism output: " + err);
                }
                h.succeed();
            }
        });
    }

    @GameTest(template = "empty", templateNamespace = "bwrvacuum", batch = "vacuumbatch", timeoutTicks = 400)
    public static void carPumpWithPowerPullsVacuumAtStartup(GameTestHelper h) {
        var f = condenser(h, 13200, true);
        var l = f.l;
        var plant = f.owner.plant();
        GasMix atmosphere = new GasMix();
        atmosphere.airKg = 4500;
        plant.restoreGas(atmosphere);
        h.assertTrue(plant.backpressurePsia() > 14, "fixture is not at atmospheric pressure: " + plant.backpressurePsia());
        BlockPos at = machine(l, f, BwrBlocks.CAR_PUMP.get().defaultBlockState().setValue(CarPumpBlock.FACING, Direction.EAST));
        var car = (CarPumpBlockEntity) l.getBlockEntity(at);
        run(f, null, null, car, at, 2000);
        h.assertTrue(plant.gas.airKg == 4500 || Math.abs(plant.gas.airKg - 4500) < 30, "a pump that was not started moved air");
        car.setRunning(true);
        h.assertTrue(l.getBlockState(at).getValue(CarPumpBlock.RUNNING), "running state not shown");
        run(f, null, null, car, at, 20 * 900);
        h.assertTrue(plant.backpressurePsia() < 3, "hogging did not pull the condenser down: " + plant.backpressurePsia());
        h.assertTrue(car.pulledAirKgPerS() >= 0 && car.connected(), "pump is not connected to the condenser");
        car.setRunning(false);
        double now = plant.gas.airKg;
        run(f, null, null, car, at, 2000);
        h.assertTrue(plant.gas.airKg >= now, "a stopped pump kept pulling");
        // no power: running but empty
        car.setRunning(true);
        for (int i = 0; i < 2000; i++) { f.owner.plant().tick(.05); car.energy().setStored(0); CarPumpBlockEntity.serverTick(l, at, l.getBlockState(at), car); }
        h.assertTrue(plant.gas.airKg >= now, "an unpowered pump pulled air");
        h.succeed();
    }

    private static net.minecraft.world.item.ItemStack bundle(double burnup, boolean leaking, boolean valved, boolean degassed) {
        return dev.bwr.mod.fuel.FuelAssemblyItem.stackOf(dev.bwr.mod.registry.BwrItems.FUEL_ASSEMBLY.get(),
                new dev.bwr.mod.fuel.FuelAssemblyData("leu", 0.035, 180.0, burnup, 1.0, leaking, valved, degassed, 0.0273));
    }

    private static double degas(dev.bwr.mod.recovery.FissionGasStationBlockEntity be) {
        for (int i = 0; i < dev.bwr.mod.recovery.FissionGasStationBlockEntity.DURATION_TICKS + 5; i++) {
            be.energy().setStored(be.energy().getMaxEnergyStored());
            be.advance(1);
        }
        return be.kryptonMb() + be.xenonMb();
    }

    @GameTest(template = "empty", templateNamespace = "bwrvacuum", batch = "vacuumbatch", timeoutTicks = 400)
    public static void fissionGasStationDegassesOnlyValvedSpentBundlesOnce(GameTestHelper h) {
        var l = h.getLevel();
        var at = new BlockPos(13400, 210, 13000);
        ReleaseRegressionTests.load(l, at);
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-3, -1, -3), at.offset(3, 3, 3)))
            if (!l.getBlockState(p).isAir()) l.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16);
        l.setBlock(at, BwrBlocks.FISSION_GAS_STATION.get().defaultBlockState(), 3);
        var be = (dev.bwr.mod.recovery.FissionGasStationBlockEntity) l.getBlockEntity(at);
        // The valve kit's fitting: only the valved flag changes.
        var plain = bundle(60000, false, false, false);
        var fitted = dev.bwr.mod.recovery.PlenumValveKitItem.valved(plain);
        var before = dev.bwr.mod.fuel.FuelAssemblies.dataOf(plain);
        var after = dev.bwr.mod.fuel.FuelAssemblies.dataOf(fitted);
        h.assertTrue(after.valved() && !before.valved() && after.burnupMwdPerTonne() == before.burnupMwdPerTonne()
                && after.leaking() == before.leaking() && after.gasReleasedFraction() == before.gasReleasedFraction(), "the valve kit changed more than the valve flag");
        if (!BwrMod.isMekanismPresent()) {
            be.inventory().setStackInSlot(0, bundle(60000, false, true, false));
            h.assertTrue(degas(be) == 0 && be.progress() == 0, "the station worked without Mekanism");
            h.assertTrue(be.status().getString().contains("Mekanism"), "without Mekanism the station should say it needs it: " + be.status().getString());
            h.succeed();
            return;
        }
        h.assertTrue(!be.inventory().insertItem(0, bundle(60000, false, false, false), false).isEmpty(), "an unvalved bundle was accepted");
        h.assertTrue(!be.inventory().insertItem(0, bundle(60000, false, true, true), false).isEmpty(), "a degassed bundle was accepted");
        h.assertTrue(!be.inventory().insertItem(0, bundle(0, false, true, false), false).isEmpty(), "a fresh bundle was accepted");
        h.assertTrue(be.items().insertItem(0, bundle(60000, false, true, false), false).isEmpty(), "the hopper side refused a valved spent bundle");
        // no power, no draw
        be.energy().setStored(0);
        be.advance(100);
        h.assertTrue(be.progress() == 0 && be.xenonMb() == 0, "the station drew gas without power");
        double mb = degas(be);
        h.assertTrue(mb > 3000 && mb < 12000, "a 60 GWd/tU valved bundle should give a few to ten buckets: " + mb);
        h.assertTrue(be.xenonMb() > 6 * be.kryptonMb() && be.kryptonMb() > 0, "xenon should dominate the recovered gas: " + be.xenonMb() + " / " + be.kryptonMb());
        var out = be.inventory().getStackInSlot(0);
        h.assertTrue(dev.bwr.mod.fuel.FuelAssemblies.dataOf(out).degassed(), "the bundle was not marked degassed");
        double again = degas(be);
        h.assertTrue(Math.abs(again - mb) < 1e-9, "a degassed bundle gave gas a second time");
        h.assertTrue(!be.items().extractItem(0, 1, true).isEmpty(), "the hopper side cannot take the degassed bundle out");
        String err = dev.bwr.mod.mekanism.OffGasMekanismCheck.runStation(l, at);
        h.assertTrue(err == null, "Mekanism output: " + err);
        // a leaker keeps only a little of its plenum gas
        be.inventory().setStackInSlot(0, bundle(60000, true, true, false));
        double had = be.kryptonMb() + be.xenonMb();
        double leaker = degas(be) - had;
        h.assertTrue(leaker > 0 && leaker < mb * 0.1, "a leaking bundle should yield much less: " + leaker + " vs " + mb);
        h.succeed();
    }
}
