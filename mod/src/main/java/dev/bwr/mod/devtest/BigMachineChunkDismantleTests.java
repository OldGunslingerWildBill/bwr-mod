package dev.bwr.mod.devtest;

import dev.bwr.mod.offgas.BigMachineBlock;
import dev.bwr.mod.offgas.BigMachineLeftovers;
import dev.bwr.mod.registry.BwrBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * Review finding 5: dismantling a multiblock machine across a chunk border. A cell in a chunk that is not available cannot be removed
 * without loading the chunk; it used to be skipped for good and came back as a formed block that obstructed a replacement. It is queued
 * ({@link BigMachineLeftovers}, saved with the level) and removed, if it still is that cell, when its chunk is back.
 */
@GameTestHolder("bwrtick")
@PrefixGameTestTemplate(false)
public final class BigMachineChunkDismantleTests {
    private BigMachineChunkDismantleTests() {
    }

    private static final int X0 = ChunkLinkTests.X0;
    private static final int Y = ChunkLinkTests.Y;

    private static int cells(ServerLevel l, BigMachineBlock b, BlockPos root, Direction facing, boolean formedOnly) {
        int n = 0;
        for (var c : b.layoutOf().cells) {
            BlockPos p = b.layoutOf().world(root, facing, c);
            if (l.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null) continue;
            BlockState s = l.getBlockState(p);
            if (s.is(b) && (!formedOnly || s.getValue(BigMachineBlock.FORMED))) n++;
        }
        return n;
    }

    private static int machineItems(ServerLevel l, BigMachineBlock b, BlockPos near) {
        int n = 0;
        for (ItemEntity e : l.getEntitiesOfClass(ItemEntity.class, new AABB(near).inflate(24))) {
            if (e.getItem().is(b.asItem())) n += e.getItem().getCount();
        }
        return n;
    }

    @GameTest(template = "empty", templateNamespace = "bwrtick", batch = "chunklink", timeoutTicks = 2000)
    public static void aMachineDismantledAcrossAChunkBorderLeavesNoOrphansWhenTheOtherChunkIsBack(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ChunkLab lab = new ChunkLab(level);
        BigMachineBlock block = BwrBlocks.CAR_PUMP.get();
        int z0 = ChunkLinkTests.Z0 + 32 * ChunkLinkTests.SLOT_Z;
        int row = z0 >> 4, cx0 = X0 >> 4;
        Direction facing = Direction.NORTH;
        BlockPos root = new BlockPos(X0 + 16, Y, z0 + 8);   // the machine is one column wide in chunk 0 and two in chunk 1
        BlockPos replacementRoot = root.east(2);          // overlaps the old cells of chunk 1, never the ones of chunk 0
        FakePlayer player = FakePlayerFactory.getMinecraft(level);
        List<BlockPos> inChunk0 = new ArrayList<>();
        int[] tank = {0};
        Script script = new Script(h, 2000, () -> { }, () -> {
            try {
                lab.request(cx0, row);
                lab.request(cx0 + 1, row);
                for (BlockPos p : BlockPos.betweenClosed(root.offset(-4, -3, -4), replacementRoot.offset(5, 3, 4))) {
                    if (level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) != null && !level.getBlockState(p).isAir()) {
                        level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
                    }
                }
                for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(root).inflate(24))) e.discard();
            } finally {
                lab.close();
            }
        });
        script.then(1, () -> {
            lab.force(cx0, row);
            lab.force(cx0 + 1, row);
            lab.force(cx0 + 3, row);
            for (BlockPos p : BlockPos.betweenClosed(root.offset(-4, -3, -4), replacementRoot.offset(5, 3, 4))) {
                if (!level.getBlockState(p).isAir()) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
            }
            for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(root).inflate(24))) e.discard();
            var state = block.controllerState(facing);
            level.setBlock(root, state, 3);
            block.setPlacedBy(level, root, state, null, new ItemStack(block));
            tank[0] = cells(level, block, root, facing, true);
            for (var c : block.layoutOf().cells) {
                BlockPos p = block.layoutOf().world(root, facing, c);
                if ((p.getX() >> 4) == cx0) inChunk0.add(p);
            }
            h.assertTrue(tank[0] == block.layoutOf().cells.size(), "the machine formed: " + tank[0] + " of " + block.layoutOf().cells.size());
            h.assertTrue(!inChunk0.isEmpty(), "the machine reaches into chunk 0");
            lab.unforce(cx0, row);
            lab.unforce(cx0 + 1, row);
        });
        script.await(() -> "chunk 0 to unload while chunk 1 stays: " + lab.describe(cx0, row), 500, () -> !lab.loaded(cx0, row) && lab.loaded(cx0 + 1, row));
        script.then(1, () -> {
            lab.syncLoads.clear();
            player.setGameMode(GameType.SURVIVAL);
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
            player.setPos(root.getX() + 0.5, root.getY(), root.getZ() + 6.5);
            // a player breaks a cell on the loaded side that is not beside the border and is not the controller
            BlockPos broken = null;
            for (var c : block.layoutOf().cells) {
                BlockPos p = block.layoutOf().world(root, facing, c);
                if (p.getX() == root.getX() + 1 && c.ordinal() != block.layoutOf().controllerOrdinal()) { broken = p; break; }
            }
            h.assertTrue(broken != null, "a cell to break");
            h.assertTrue(player.gameMode.destroyBlock(broken), "the player broke the cell");
            h.assertTrue(lab.syncLoads.isEmpty(), "dismantling loaded a chunk: " + lab.syncLoads);
            h.assertTrue(!lab.loaded(cx0, row), "chunk 0 was loaded by the dismantling");
            h.assertTrue(cells(level, block, root, facing, false) == 0, "the loaded side is gone: " + cells(level, block, root, facing, false) + " cells left");
            var leftovers = BigMachineLeftovers.get(level);
            h.assertTrue(leftovers.size() == inChunk0.size(), "the cells of chunk 0 wait: " + leftovers.size() + " of " + inChunk0.size());
            h.assertTrue(machineItems(level, block, root) == 1, "exactly one machine item dropped: " + machineItems(level, block, root));
            // the pending state survives a restart: written out and read back in place of the live one
            var saved = leftovers.save(new CompoundTag(), level.registryAccess());
            var restored = BigMachineLeftovers.load(saved, level.registryAccess());
            h.assertTrue(restored.size() == inChunk0.size() && inChunk0.stream().allMatch(restored::contains), "the saved queue reads back whole");
            level.getDataStorage().set(BigMachineLeftovers.NAME, restored);
            // a replacement machine built meanwhile on the loaded side, over old cells, is not in the queue and must stay
            var state = block.controllerState(facing);
            h.assertTrue(block.canPlaceAt(level, null, replacementRoot, facing), "the replacement fits on the loaded side");
            level.setBlock(replacementRoot, state, 3);
            block.setPlacedBy(level, replacementRoot, state, null, new ItemStack(block));
            h.assertTrue(cells(level, block, replacementRoot, facing, true) == block.layoutOf().cells.size(), "the replacement formed");
        });
        script.then(1, () -> lab.request(cx0, row)); // chunk 0 comes back through a ticket
        script.await(() -> "chunk 0 to load: " + lab.describe(cx0, row), 500, () -> lab.loaded(cx0, row));
        script.await(() -> "the waiting cells to be taken down: " + BigMachineLeftovers.get(level).size(), 400, () -> BigMachineLeftovers.get(level).size() == 0);
        script.then(1, () -> {
            for (BlockPos p : inChunk0) {
                h.assertTrue(level.getBlockState(p).isAir() || !level.getBlockState(p).is(block), "an old cell is still at " + p + ": " + level.getBlockState(p));
            }
            h.assertTrue(cells(level, block, replacementRoot, facing, true) == block.layoutOf().cells.size(),
                    "the replacement survived: " + cells(level, block, replacementRoot, facing, true));
            h.assertTrue(machineItems(level, block, root) == 1, "still exactly one machine item: " + machineItems(level, block, root));
            h.assertTrue(lab.syncLoads.isEmpty(), "something loaded a chunk: " + lab.syncLoads);
        });
        script.start();
    }

    @GameTest(template = "empty", templateNamespace = "bwrtick", batch = "chunklink", timeoutTicks = 300)
    public static void aWaitingCellIsRemovedOnlyIfItStillIsThatCell(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ChunkLab lab = new ChunkLab(level);
        BigMachineBlock block = BwrBlocks.CAR_PUMP.get();
        int z0 = ChunkLinkTests.Z0 + 33 * ChunkLinkTests.SLOT_Z;
        int row = z0 >> 4, cx0 = X0 >> 4;
        Direction facing = Direction.NORTH;
        BlockPos root = new BlockPos(X0 + 16, Y, z0 + 8);
        Script script = new Script(h, 300, () -> { }, () -> {
            try {
                for (BlockPos p : BlockPos.betweenClosed(root.offset(-4, -3, -4), root.offset(13, 5, 4))) {
                    if (level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) != null && !level.getBlockState(p).isAir()) {
                        level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
                    }
                }
            } finally {
                lab.close();
            }
        });
        script.then(1, () -> {
            lab.force(cx0, row);
            lab.force(cx0 + 1, row);
            for (BlockPos p : BlockPos.betweenClosed(root.offset(-4, -3, -4), root.offset(13, 5, 4))) {
                if (!level.getBlockState(p).isAir()) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
            }
            var state = block.controllerState(facing);
            level.setBlock(root, state, 3);
            block.setPlacedBy(level, root, state, null, new ItemStack(block));
            var lay = block.layoutOf();
            BlockPos genuine = null;
            int genuineOrdinal = -1;
            for (var c : lay.cells) {
                if (c.ordinal() != lay.controllerOrdinal()) {
                    genuine = lay.world(root, facing, c);
                    genuineOrdinal = c.ordinal();
                    break;
                }
            }
            // queue entries as removeOthers makes them, for three cells: one position now holds a stone, one holds a cell of a machine
            // facing another way, one still is exactly the cell that was queued
            BlockPos stonePos = root.offset(10, 4, 0), otherFacing = root.offset(12, 4, 0);
            level.setBlock(stonePos, Blocks.STONE.defaultBlockState(), 2 | 16);
            level.setBlock(otherFacing, block.controllerState(Direction.EAST), 2 | 16);
            BigMachineLeftovers q = BigMachineLeftovers.get(level);
            q.add(stonePos, block, facing, genuineOrdinal, root);
            q.add(otherFacing, block, facing, genuineOrdinal, root);
            q.add(genuine, block, facing, genuineOrdinal, root);
            h.assertTrue(q.contains(stonePos) && q.contains(otherFacing) && q.contains(genuine), "all three are queued");
            h.assertTrue(level.getBlockState(genuine).is(block), "the genuine cell is there");
            q.processLoaded(level);
            h.assertTrue(!q.contains(stonePos) && !q.contains(otherFacing) && !q.contains(genuine), "the entries are handled and dropped");
            h.assertTrue(level.getBlockState(stonePos).is(Blocks.STONE), "a block put in place of the cell is left alone");
            h.assertTrue(level.getBlockState(otherFacing).is(block), "a cell of another machine is left alone");
            h.assertTrue(level.getBlockState(genuine).isAir(), "the cell that still was that cell is removed: " + level.getBlockState(genuine));
            h.assertTrue(level.getBlockState(root).is(block), "and only that cell: the rest of the machine stands");
        });
        script.start();
    }
}
