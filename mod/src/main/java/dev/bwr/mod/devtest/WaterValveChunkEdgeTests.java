package dev.bwr.mod.devtest;

import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.water.MotorOperatedWaterValveBlock;
import dev.bwr.mod.water.MotorOperatedWaterValveBlockEntity;
import dev.bwr.mod.world.LoadedRedstone;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Review finding 7: placing a Motor-Operated Water Valve read the redstone of its neighbours with a plain block read, which loads a chunk
 * that is not there. The valve now reads loaded neighbours only (also the neighbours of a conducting block), reads again when the missing
 * chunk is back, and takes the same initial powered state as before when everything is loaded.
 */
@GameTestHolder("bwrtick")
@PrefixGameTestTemplate(false)
public final class WaterValveChunkEdgeTests {
    private WaterValveChunkEdgeTests() {
    }

    private static final int X0 = ChunkLinkTests.X0;
    private static final int Y = ChunkLinkTests.Y;

    private static MotorOperatedWaterValveBlockEntity place(ServerLevel l, BlockPos at) {
        return place(l, at, 3);
    }

    /**
     * {@code flags} 3 is an ordinary placement. The engine's own neighbour update of a placement reads the block next to it, in a chunk
     * that is not there too, and loads it whatever the block does; flags 18 (clients, no neighbour or shape update) leave only the block's own reads.
     */
    private static MotorOperatedWaterValveBlockEntity place(ServerLevel l, BlockPos at, int flags) {
        l.setBlock(at, BwrBlocks.MOTOR_OPERATED_WATER_VALVE.get().defaultBlockState().setValue(MotorOperatedWaterValveBlock.FACING, Direction.NORTH), flags);
        return (MotorOperatedWaterValveBlockEntity) l.getBlockEntity(at);
    }

    private static void wipe(ServerLevel l, int x, int z) {
        for (BlockPos p : BlockPos.betweenClosed(new BlockPos(x - 3, Y - 3, z - 1), new BlockPos(x + 3, Y + 3, z + 1))) {
            if (l.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) != null && !l.getBlockState(p).isAir()) {
                l.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
            }
        }
    }

    @GameTest(template = "empty", templateNamespace = "bwrtick", batch = "chunklink", timeoutTicks = 1500)
    public static void aValveBesideAnUnavailableChunkLoadsNothingAndFollowsItsSignalWhenTheChunkIsBack(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ChunkLab lab = new ChunkLab(level);
        int z0 = ChunkLinkTests.Z0 + 30 * ChunkLinkTests.SLOT_Z;
        int row = z0 >> 4, cx0 = X0 >> 4;
        BlockPos source = new BlockPos(X0 + 15, Y, z0 + 8);      // last column of chunk 0
        BlockPos at = new BlockPos(X0 + 16, Y, z0 + 8);          // first column of chunk 1
        MotorOperatedWaterValveBlockEntity[] valve = new MotorOperatedWaterValveBlockEntity[1];
        Script script = new Script(h, 1500, () -> { }, () -> {
            try {
                lab.request(cx0 + 1, row);
                lab.request(cx0, row);
                wipe(level, X0 + 15, z0 + 8);
            } finally {
                lab.close();
            }
        });
        script.then(1, () -> {
            lab.force(cx0, row);
            lab.force(cx0 + 1, row);
            lab.force(cx0 + 3, row);
            wipe(level, X0 + 15, z0 + 8);
            level.setBlock(source, Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
            lab.unforce(cx0, row);
            lab.unforce(cx0 + 1, row);
        });
        script.await(() -> "chunk 0 to unload while chunk 1 stays: " + lab.describe(cx0, row) + " / " + lab.describe(cx0 + 1, row), 500,
                () -> !lab.loaded(cx0, row) && lab.loaded(cx0 + 1, row));
        script.then(1, () -> {
            lab.syncLoads.clear();
            valve[0] = place(level, at, 2 | 16);
            h.assertTrue(valve[0] != null, "the valve block entity exists");
            h.assertTrue(lab.syncLoads.isEmpty(), "placing the valve loaded a chunk: " + lab.syncLoads);
            h.assertTrue(!lab.loaded(cx0, row), "the neighbouring chunk was loaded by placing the valve");
            h.assertTrue(valve[0].target() == 0.0, "no signal could be read yet: target " + valve[0].target());
        });
        script.then(1, () -> lab.request(cx0 + 1, row)); // the valve's chunk starts ticking; the chunk beside it comes back through the ticket
        script.await(() -> "the powered neighbour to be taken into account: loaded=" + lab.loaded(cx0, row) + " ticking=" + lab.ticking(at)
                + " target=" + valve[0].target() + " syncLoads=" + lab.syncLoads, 600, () -> lab.loaded(cx0, row) && valve[0].target() == 1.0);
        script.then(1, () -> h.assertTrue(lab.syncLoads.isEmpty(), "the valve loaded a chunk while waiting: " + lab.syncLoads));
        script.start();
    }

    @GameTest(template = "empty", templateNamespace = "bwrtick", batch = "chunklink", timeoutTicks = 400)
    public static void aValveWithEveryNeighbourLoadedStartsPoweredAsBefore(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ChunkLab lab = new ChunkLab(level);
        int z0 = ChunkLinkTests.Z0 + 31 * ChunkLinkTests.SLOT_Z;
        int row = z0 >> 4, cx0 = X0 >> 4;
        Script script = new Script(h, 400, () -> { }, () -> {
            try {
                for (int dz : new int[] {4, 8, 12}) wipe(level, X0 + 15, z0 + dz);
                for (int dz : new int[] {4, 8, 12}) wipe(level, X0 + 17, z0 + dz);
            } finally {
                lab.close();
            }
        });
        script.then(1, () -> {
            lab.force(cx0, row);
            lab.force(cx0 + 1, row);
            for (int dz : new int[] {4, 8, 12}) { wipe(level, X0 + 15, z0 + dz); wipe(level, X0 + 17, z0 + dz); }
            lab.syncLoads.clear();
            // a redstone block beside the valve, across the chunk border
            level.setBlock(new BlockPos(X0 + 15, Y, z0 + 4), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
            var direct = place(level, new BlockPos(X0 + 16, Y, z0 + 4));
            // a conducting block powered from below by a redstone torch, across the border (indirect signal)
            level.setBlock(new BlockPos(X0 + 15, Y - 2, z0 + 12), Blocks.STONE.defaultBlockState(), 3);
            level.setBlock(new BlockPos(X0 + 15, Y - 1, z0 + 12), Blocks.REDSTONE_TORCH.defaultBlockState(), 3);
            level.setBlock(new BlockPos(X0 + 15, Y, z0 + 12), Blocks.STONE.defaultBlockState(), 3);
            var viaTorch = place(level, new BlockPos(X0 + 16, Y, z0 + 12));
            // a conducting block powered by a lever on top of it, in the valve's own chunk (indirect signal)
            level.setBlock(new BlockPos(X0 + 17, Y, z0 + 8), Blocks.STONE.defaultBlockState(), 3);
            level.setBlock(new BlockPos(X0 + 17, Y + 1, z0 + 8), Blocks.LEVER.defaultBlockState()
                    .setValue(LeverBlock.FACE, AttachFace.FLOOR).setValue(LeverBlock.POWERED, true), 3);
            var viaLever = place(level, new BlockPos(X0 + 16, Y, z0 + 8));
            for (var pair : new Object[][] {{direct, "a redstone block beside it"}, {viaTorch, "a conducting block over a torch"}, {viaLever, "a conducting block under a lever"}}) {
                var v = (MotorOperatedWaterValveBlockEntity) pair[0];
                BlockPos p = v.getBlockPos();
                int vanilla = level.getBestNeighborSignal(p);
                var read = LoadedRedstone.bestNeighborSignal(level, p);
                h.assertTrue(vanilla == 15 && read.strength() == vanilla && read.complete(), pair[1] + ": vanilla " + vanilla + ", loaded read " + read);
                h.assertTrue(v.target() == 1.0, pair[1] + ": the valve starts demanding open: " + v.target());
            }
            h.assertTrue(lab.syncLoads.isEmpty(), "nothing was loaded: " + lab.syncLoads);
            // taking the power away is a change a neighbour reports, as before
            level.setBlock(new BlockPos(X0 + 15, Y, z0 + 4), Blocks.AIR.defaultBlockState(), 3);
            h.assertTrue(direct.target() == 0.0, "the signal gone, the valve demands shut: " + direct.target());
        });
        script.start();
    }
}
