package dev.bwr.mod.devtest;

import dev.bwr.mod.containment.ContainmentControllerBlockEntity;
import dev.bwr.mod.containment.ContainmentEquipmentBlockEntity;
import dev.bwr.mod.containment.ContainmentEquipmentRegistry;
import dev.bwr.mod.containment.HydrogenRecombinerBlockEntity;
import dev.bwr.mod.reactor.ReactorControllerBlockEntity;
import dev.bwr.mod.registry.BwrBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Alpha.63 containment: nitrogen gas for the inerting supply, and passive hydrogen recombiners. */
/** Alpha.63: passive hydrogen recombiners in a formed containment room. */
@GameTestHolder("bwra63")
@PrefixGameTestTemplate(false)
public final class A63RecombinerTests {
    private A63RecombinerTests() {}
    // The test server keeps its world between runs; fresh positions each run keep old block entities out of the way.
    private static final int RUN_SHIFT = Math.floorMod(java.util.UUID.randomUUID().hashCode(), 100_000) * 64;

    private static void survey(ServerLevel level, ContainmentControllerBlockEntity controller) {
        controller.markDirty();
        for (int i = 0; i < 64; i++) {
            ContainmentControllerBlockEntity.serverTick(level, controller.getBlockPos(), controller.getBlockState(), controller);
            if (!controller.isScanning() && (controller.strengthReady() || !controller.isSealed())) return;
        }
        throw new AssertionError("recombiner room survey unfinished: " + controller.statusLines());
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void recombinersWorkOnlyInsideTheFormedRoom(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel();
        BlockPos origin = new BlockPos(47212 + RUN_SHIFT, 190, 47212);
        for (int cx = (origin.getX() - 8) >> 4; cx <= (origin.getX() + 24) >> 4; cx++)
            for (int cz = (origin.getZ() - 8) >> 4; cz <= (origin.getZ() + 24) >> 4; cz++)
                FixtureChunks.force(level, cx, cz, true);
        for (int x = -4; x <= 14; x++) for (int z = -4; z <= 14; z++) {
            level.getChunk((origin.getX() + x) >> 4, (origin.getZ() + z) >> 4);
            for (int y = -4; y <= 11; y++) {
                boolean shell = x == -4 || x == 14 || z == -4 || z == 14 || y == -4 || y == 11;
                level.setBlock(origin.offset(x, y, z), (shell ? Blocks.OBSIDIAN : Blocks.AIR).defaultBlockState(), 2);
            }
        }
        ReactorControllerBlockEntity reactor = CompactCoreRegressionTests.build(level, origin, 11, 11, 8, false);
        helper.assertTrue(reactor.isFormed(), "recombiner reactor did not form");
        BlockPos controllerPos = origin.offset(-2, 0, -2);
        level.setBlock(controllerPos, BwrBlocks.CONTAINMENT_CONTROLLER.get().defaultBlockState(), 3);
        var room = (ContainmentControllerBlockEntity) level.getBlockEntity(controllerPos);
        survey(level, room);
        helper.assertTrue(room.isSealed() && room.linkedReactors().contains(reactor.getBlockPos()),
                "room did not seal around the reactor: " + room.statusLines());
        var atmosphere = reactor.core().getContainment();
        helper.assertTrue(ContainmentEquipmentRegistry.recombinerCount(room) == 0, "a recombiner counted before any was placed");

        BlockPos inside = origin.offset(-3, -3, 12);          // on the floor, inside the room
        BlockPos outside = origin.offset(30, 5, 30);          // in the open
        level.setBlock(inside, BwrBlocks.HYDROGEN_RECOMBINER.get().defaultBlockState(), 3);
        level.getChunk(outside);
        level.setBlock(outside, BwrBlocks.HYDROGEN_RECOMBINER.get().defaultBlockState(), 3);
        helper.assertTrue(level.getBlockEntity(inside) instanceof HydrogenRecombinerBlockEntity
                        && level.getBlockEntity(outside) instanceof HydrogenRecombinerBlockEntity,
                "recombiner block entities missing");
        helper.assertTrue(ContainmentEquipmentRegistry.recombinerCount(room) == 1,
                "only the recombiner inside the room counts, got " + ContainmentEquipmentRegistry.recombinerCount(room)
                        + " encloses=" + room.encloses(inside) + " sealed=" + room.isSealed()
                        + " working=" + ((HydrogenRecombinerBlockEntity) level.getBlockEntity(inside)).working(room)
                        + " removed=" + level.getBlockEntity(inside).isRemoved()
                        + " above=" + level.getBlockState(inside.above())
                        + " registered=" + ContainmentEquipmentRegistry.registeredRecombiners(level));
        var insideStatus = ((HydrogenRecombinerBlockEntity) level.getBlockEntity(inside)).status();
        var outsideStatus = ((HydrogenRecombinerBlockEntity) level.getBlockEntity(outside)).status();
        helper.assertTrue(Boolean.TRUE.equals(insideStatus.get("inFormedRoom")) && Boolean.TRUE.equals(insideStatus.get("working")),
                "the computer readout of a working recombiner: " + insideStatus);
        helper.assertTrue(Boolean.FALSE.equals(outsideStatus.get("inFormedRoom")) && Boolean.FALSE.equals(outsideStatus.get("working")),
                "the computer readout of a recombiner in the open: " + outsideStatus);
        level.setBlock(inside.above(), Blocks.STONE.defaultBlockState(), 3);
        helper.assertTrue(ContainmentEquipmentRegistry.recombinerCount(room) == 0, "a blocked chimney still counted");
        level.setBlock(inside.above(), Blocks.AIR.defaultBlockState(), 3);
        ContainmentEquipmentRegistry.apply(reactor, room);
        helper.assertTrue(atmosphere.getRecombinerCount() == 1, "the equipment scan did not reach the atmosphere");

        // The nitrogen supply is found by the same scan the moment it is placed (not only after a chunk reload).
        BlockPos nitrogenPos = origin.offset(-3, -2, 8);
        level.setBlock(nitrogenPos, BwrBlocks.CONTAINMENT_NITROGEN_SUPPLY.get().defaultBlockState(), 3);
        var nitrogen = (ContainmentEquipmentBlockEntity) level.getBlockEntity(nitrogenPos);
        nitrogen.energy().receiveEnergy(20_000, false);
        nitrogen.acceptGasMb(100, false);
        helper.assertTrue(ContainmentEquipmentRegistry.find(room, false) == nitrogen,
                "a freshly placed nitrogen supply was not found by the equipment scan");
        level.setBlock(nitrogenPos, Blocks.AIR.defaultBlockState(), 3);

        // Physics through the scan: above 2 % the recombiner removes hydrogen and makes steam.
        for (int i = 0; i < 4000 && atmosphere.getDrywellHydrogenPercent() < 3.0; i++) atmosphere.step(0.05, 0, 0, 1.0);
        helper.assertTrue(atmosphere.getDrywellHydrogenPercent() >= 3.0, "could not raise hydrogen for the test");
        double steam = atmosphere.getSteamKg(), h2 = atmosphere.getHydrogenKg();
        for (int i = 0; i < 600; i++) atmosphere.step(0, 0, 0, 1.0);
        helper.assertTrue(atmosphere.getRecombinerRateKgPerH() > 0.5 && atmosphere.getRecombinedKg() > 0.1,
                "the recombiner did not run above 2 % hydrogen: rate=" + atmosphere.getRecombinerRateKgPerH());
        helper.assertTrue(atmosphere.getHydrogenKg() < h2 && atmosphere.getSteamKg() > steam,
                "hydrogen did not fall into steam");
        // Taking the block away takes the effect away on the next scan.
        level.setBlock(inside, Blocks.AIR.defaultBlockState(), 3);
        ContainmentEquipmentRegistry.apply(reactor, room);
        helper.assertTrue(atmosphere.getRecombinerCount() == 0, "a removed recombiner still counted");
        for (int cx = (origin.getX() - 8) >> 4; cx <= (origin.getX() + 24) >> 4; cx++)
            for (int cz = (origin.getZ() - 8) >> 4; cz <= (origin.getZ() + 24) >> 4; cz++)
                FixtureChunks.force(level, cx, cz, false);
        level.setBlock(outside, Blocks.AIR.defaultBlockState(), 3);
        helper.succeed();
    }
}
