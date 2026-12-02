package dev.bwr.mod.devtest;

import dev.bwr.core.CoreConfig;
import dev.bwr.core.ReactorCore;
import dev.bwr.core.offgas.GasMix;
import dev.bwr.core.offgas.NobleGas;
import dev.bwr.mod.BwrMod;
import dev.bwr.mod.condenser.CondenserBlock;
import dev.bwr.mod.condenser.CondenserBlockEntity;
import dev.bwr.mod.offgas.*;
import dev.bwr.mod.registry.BwrBlocks;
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
 * krypton/xenon/hydrogen/oxygen tanks. Namespace {@code bwrvacuum}. The steam line itself is stood in for by the SJAE's test seam.
 * No client types here.
 */
@GameTestHolder("bwrvacuum")
@PrefixGameTestTemplate(false)
public final class VacuumGameTests {
    private VacuumGameTests() {}

    /** A condenser, its top-row vacuum port facing up, and the first air line pipe above that port. */
    private record Fx(ServerLevel l, BlockPos root, CondenserBlockEntity owner, BlockPos port, BlockPos pipe) {}

    private static Fx condenser(GameTestHelper h, int x, boolean withPort) {
        var l = h.getLevel();
        var root = new BlockPos(x, 210, 13000);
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

    @GameTest(template = "empty", templateNamespace = "bwrvacuum", batch = "vacuumbatch", timeoutTicks = 400)
    public static void sjaeWithSteamRestoresVacuumAndNoSteamDoesNothing(GameTestHelper h) {
        var f = condenser(h, 13100, true);
        var l = f.l;
        var plant = f.owner.plant();
        plant.fillCold(500000, false);
        var b = BwrBlocks.STEAM_JET_AIR_EJECTOR.get();
        BlockPos at = machine(l, f, b.defaultBlockState().setValue(SjaeBlock.FACING, Direction.EAST));
        BlockPos bedPos = at.east();
        l.setBlock(bedPos, BwrBlocks.OFF_GAS_HOLDUP_BED.get().defaultBlockState().setValue(OffGasBlock.FACING, Direction.EAST), 3);
        var sjae = (SjaeBlockEntity) l.getBlockEntity(at);
        var bed = (OffGasBlockEntity) l.getBlockEntity(bedPos);
        GasMix flooded = new GasMix();
        flooded.airKg = 300;
        plant.restoreGas(flooded);
        double bad = plant.vacuumInHg();
        run(f, sjae, at, null, null, 2000);
        h.assertTrue(Math.abs(plant.gas.airKg - 300) < 1.5, "an ejector with no steam moved air: " + plant.gas.airKg);
        sjae.setMotiveForTest(900.0);
        run(f, sjae, at, null, null, 20 * 8000);
        h.assertTrue(plant.gas.airKg < 15, "the ejector did not pull the air down: " + plant.gas.airKg);
        h.assertTrue(plant.vacuumInHg() > bad + 1.5 && plant.vacuumInHg() > 28, "vacuum did not recover: " + bad + " -> " + plant.vacuumInHg());
        h.assertTrue(sjae.dischargingToOffGas() && bed.system().airPassedKg() > 100, "the ejector's discharge did not reach the off-gas bed");
        sjae.setMotiveForTest(null);
        run(f, sjae, at, null, null, 1);
        h.assertTrue(sjae.motiveKgPerS() == 0 && sjae.ejectedAirKgPerS() == 0, "no steam line, yet the ejector reports flow");
        h.succeed();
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

    @GameTest(template = "empty", templateNamespace = "bwrvacuum", batch = "vacuumbatch", timeoutTicks = 400)
    public static void leakingBundlesGasRaisesOffGasActivityAndFeedsMekanism(GameTestHelper h) {
        var f = condenser(h, 13300, true);
        var l = f.l;
        var plant = f.owner.plant();
        plant.fillCold(500000, false);
        BlockPos at = machine(l, f, BwrBlocks.STEAM_JET_AIR_EJECTOR.get().defaultBlockState().setValue(SjaeBlock.FACING, Direction.EAST));
        BlockPos bedPos = at.east();
        l.setBlock(bedPos, BwrBlocks.OFF_GAS_HOLDUP_BED.get().defaultBlockState().setValue(OffGasBlock.FACING, Direction.EAST), 3);
        var sjae = (SjaeBlockEntity) l.getBlockEntity(at);
        var bed = (OffGasBlockEntity) l.getBlockEntity(bedPos);
        sjae.setMotiveForTest(900.0);
        var core = new ReactorCore(new CoreConfig());
        // A sound core: steam carries nothing but radiolysis gas to the off-gas bed.
        for (int i = 0; i < 400; i++) {
            plant.addSteamBorneGas(1.0, core.drawSteamBorneGas(1.0));
            run(f, sjae, at, null, null, 20);
        }
        bed.system().step(1);
        h.assertTrue(bed.system().totalInletBq() == 0, "a sound core showed fission gas at the off-gas bed: " + bed.system().totalInletBq());
        // A leaking bundle's gas in the vessel, swept out with the steam.
        core.addFuelGasBq(NobleGas.XE133.ordinal(), 5.0e13);
        core.addFuelGasBq(NobleGas.KR87.ordinal(), 5.0e12);
        for (int i = 0; i < 400; i++) {
            plant.addSteamBorneGas(5.0, core.drawSteamBorneGas(5.0));
            run(f, sjae, at, null, null, 20);
            if (i % 20 == 19) bed.system().step(1);
        }
        h.assertTrue(bed.system().totalInletBq() > 1.0e11, "the leaking bundle's gas did not show at the off-gas bed: " + bed.system().totalInletBq());
        for (int i = 0; i < 40; i++) bed.system().step(600);
        h.assertTrue(bed.system().bufferMb(NobleGas.Family.XENON) > 1, "no xenon came off the delay bed");
        if (BwrMod.isMekanismPresent()) {
            String err = dev.bwr.mod.mekanism.OffGasMekanismCheck.run(l, bedPos);
            h.assertTrue(err == null, "Mekanism output: " + err);
        }
        h.succeed();
    }
}
