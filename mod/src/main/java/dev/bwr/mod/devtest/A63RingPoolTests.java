package dev.bwr.mod.devtest;

import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.suppression.SuppressionPoolBlockEntity;
import dev.bwr.mod.suppression.SuppressionPoolPortBlock;
import dev.bwr.mod.suppression.SuppressionPoolWallBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The ring-shaped (hollow rectangle) suppression pool: outer walls, an inner wall loop round a dry pit, water in the ring.
 * Fixture: outer 15 x 15, height 6 (y 0..5), inner wall x/z 4..10 (pit 5..9), ring 3 wide, so 120 ring columns x 4 layers.
 */
@GameTestHolder("bwra63")
@PrefixGameTestTemplate(false)
public final class A63RingPoolTests {
    private A63RingPoolTests() {}
    // The server reuses its world; every run needs basin cells nothing has metered before.
    private static final int RUN_SHIFT = Math.floorMod(java.util.UUID.randomUUID().hashCode(), 100_000) * 64;
    private static final int RING_CELLS = (13 * 13 - 7 * 7) * 4;

    private static BlockState wall(int y, int top) {
        return BwrBlocks.SUPPRESSION_POOL_WALL.get().defaultBlockState().setValue(SuppressionPoolWallBlock.RIM, y == top);
    }

    /** Builds the fixture and forms it. {@code roof}: a roof over the ring (not the pit). */
    static SuppressionPoolBlockEntity buildRing(ServerLevel l, BlockPos o, boolean roof, boolean form) throws Exception {
        for (int x = (o.getX() - 40) >> 4; x <= (o.getX() + 56) >> 4; x++)
            for (int z = (o.getZ() - 40) >> 4; z <= (o.getZ() + 56) >> 4; z++) l.getChunk(x, z);
        for (var p : BlockPos.betweenClosed(o.offset(-2, -1, -2), o.offset(17, 8, 17))) l.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
        for (int x = 0; x <= 14; x++) for (int y = 0; y <= 5; y++) for (int z = 0; z <= 14; z++) {
            boolean outer = x == 0 || x == 14 || z == 0 || z == 14;
            boolean inRect = x >= 4 && x <= 10 && z >= 4 && z <= 10;
            boolean pit = x >= 5 && x <= 9 && z >= 5 && z <= 9;
            BlockState state = Blocks.AIR.defaultBlockState();
            if (outer || (y == 0 && !pit) || (inRect && !pit && y >= 1)) state = wall(y, 5);
            else if (roof && y == 5 && !inRect) state = wall(y, 5);
            if (!state.isAir()) l.setBlock(o.offset(x, y, z), state, 2);
        }
        var controller = o.offset(7, 2, 0);
        l.setBlock(controller, BwrBlocks.SUPPRESSION_POOL_CONTROLLER.get().defaultBlockState(), 2);
        l.setBlock(o.offset(14, 1, 7), BwrBlocks.SUPPRESSION_POOL_SUCTION.get().defaultBlockState()
                .setValue(SuppressionPoolPortBlock.FACING, Direction.EAST), 2);
        l.setBlock(o.offset(10, 1, 0), BwrBlocks.SUPPRESSION_POOL_RETURN.get().defaultBlockState(), 2);
        var pool = (SuppressionPoolBlockEntity) l.getBlockEntity(controller);
        if (form) for (int i = 0; i < 40; i++) SuppressionPoolBlockEntity.serverTick(l, controller, l.getBlockState(controller), pool);
        return pool;
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void ringFormsAndItsVolumeIsTheRingOnly(GameTestHelper h) throws Exception {
        var l = h.getLevel();
        var o = new BlockPos(48000 + RUN_SHIFT, 190, 48000);
        var pool = buildRing(l, o, false, true);
        h.assertTrue(pool.isFormed() && pool.isConcreteBasin(), "ring did not form: " + pool.statusLines());
        h.assertTrue(Math.abs(pool.structureMassKg() - RING_CELLS * 1000.0) < 1e-6,
                "water volume is not the ring only: " + pool.structureMassKg() + " vs " + RING_CELLS * 1000.0);
        h.assertTrue(pool.containsConcrete(o.offset(2, 2, 2)) && pool.containsConcrete(o.offset(12, 4, 7)),
                "ring cells are not part of the pool");
        h.assertTrue(!pool.containsConcrete(o.offset(7, 2, 7)) && !pool.containsConcrete(o.offset(5, 2, 5)),
                "pit cells counted as water");
        h.assertTrue(!pool.containsConcrete(o.offset(4, 2, 7)) && !pool.containsConcrete(o.offset(10, 2, 4)),
                "inner wall cells counted as water");
        h.assertTrue(!pool.containsConcrete(o.offset(2, 5, 2)), "the rim layer counted as water");
        // Filling through the return port fills the ring, and no more.
        var fill = l.getCapability(Capabilities.FluidHandler.BLOCK, o.offset(10, 1, 0), Direction.NORTH);
        h.assertTrue(fill != null && fill.fill(new FluidStack(Fluids.WATER, 2 * RING_CELLS * 1000), FluidAction.EXECUTE)
                == RING_CELLS * 1000, "the ring did not take exactly its own volume");
        h.assertTrue(pool.pool().getLevelFraction() > 0.999, "ring not full");
        // Surface and wetted area describe the ring, not the bounding box.
        var layout = ringLayoutAreas(pool);
        h.assertTrue(Math.abs(layout[0] - 120) < 1e-9 && Math.abs(layout[1] - (4 * 13 + 4 * 7)) < 1e-9,
                "ring areas wrong: surface " + layout[0] + " wetted perimeter " + layout[1]);
        h.succeed();
    }

    private static double[] ringLayoutAreas(SuppressionPoolBlockEntity pool) throws Exception {
        var f = SuppressionPoolBlockEntity.class.getDeclaredField("concreteLayout");
        f.setAccessible(true);
        var layout = (dev.bwr.mod.suppression.ConcreteBasin.Layout) f.get(pool);
        return new double[] { layout.surfaceArea(), layout.wettedPerimeter() };
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void ringWithRoofIsAnEnclosedTankOverTheRingOnly(GameTestHelper h) throws Exception {
        var l = h.getLevel();
        var o = new BlockPos(48200 + RUN_SHIFT, 190, 48200);
        var pool = buildRing(l, o, true, true);
        h.assertTrue(pool.isFormed() && pool.isEnclosedTank(), "roofed ring did not form as an enclosed tank: " + pool.statusLines());
        h.assertTrue(Math.abs(pool.structureMassKg() - RING_CELLS * 1000.0) < 1e-6, "roofed ring volume");
        // A hole in the roof over the ring is reported; the open pit is not a hole.
        l.setBlock(o.offset(2, 5, 2), Blocks.AIR.defaultBlockState(), 3);
        SuppressionBasinRegressionTests.validate(pool);
        h.assertTrue(!pool.isFormed() && String.join(" ", pool.statusLines()).contains("missing shell"),
                "a hole in the roof over the ring was not reported: " + pool.statusLines());
        l.setBlock(o.offset(2, 5, 2), wall(5, 5), 3);
        SuppressionBasinRegressionTests.validate(pool);
        h.assertTrue(pool.isFormed(), "repaired roof did not re-form: " + pool.statusLines());
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void gapInInnerWallIsReportedClearly(GameTestHelper h) throws Exception {
        var l = h.getLevel();
        var o = new BlockPos(48400 + RUN_SHIFT, 190, 48400);
        var pool = buildRing(l, o, false, true);
        h.assertTrue(pool.isFormed(), "ring did not form first: " + pool.statusLines());
        var gap = o.offset(4, 2, 7);
        l.removeBlock(gap, false);
        SuppressionBasinRegressionTests.validate(pool);
        String status = String.join(" | ", pool.statusLines());
        h.assertTrue(!pool.isFormed() && status.contains("inner wall") && status.contains(gap.toShortString()),
                "the gap was not named: " + status);
        l.setBlock(gap, wall(2, 5), 3);
        SuppressionBasinRegressionTests.validate(pool);
        h.assertTrue(pool.isFormed(), "closing the gap did not re-form the ring: " + pool.statusLines());
        // A wall block loose in the water makes the inner wall an incomplete loop around a bigger rectangle: reported, with a position.
        var stray = o.offset(2, 2, 2);
        l.setBlock(stray, wall(2, 5), 3);
        SuppressionBasinRegressionTests.validate(pool);
        status = String.join(" | ", pool.statusLines());
        h.assertTrue(!pool.isFormed() && status.contains("inner wall") && status.contains("missing wall at"),
                "a loose wall block in the ring was not reported: " + status);
        l.removeBlock(stray, false);
        // An inner wall too close to the outer wall leaves no ring.
        for (int z = 4; z <= 10; z++) for (int y = 1; y <= 5; y++) {
            l.setBlock(o.offset(4, y, z), Blocks.AIR.defaultBlockState(), 2);
            l.setBlock(o.offset(1, y, z), wall(y, 5), 2);
        }
        SuppressionBasinRegressionTests.validate(pool);
        status = String.join(" | ", pool.statusLines());
        h.assertTrue(!pool.isFormed(), "an inner wall against the outer wall formed: " + status);
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void ringPortsFaceOutwardOrIntoThePit(GameTestHelper h) throws Exception {
        var l = h.getLevel();
        var o = new BlockPos(48600 + RUN_SHIFT, 190, 48600);
        var pool = buildRing(l, o, false, true);
        h.assertTrue(pool.isFormed(), "ring did not form: " + pool.statusLines());
        // An inner-wall port facing the pit is allowed.
        var inner = o.offset(4, 2, 7);
        l.setBlock(inner, BwrBlocks.SUPPRESSION_POOL_SUCTION.get().defaultBlockState()
                .setValue(SuppressionPoolPortBlock.FACING, Direction.EAST), 3);
        SuppressionBasinRegressionTests.validate(pool);
        h.assertTrue(pool.isFormed() && pool.ownsPort(inner), "a pit-facing inner-wall port was refused: " + pool.statusLines());
        // One facing the water is not.
        l.setBlock(inner, BwrBlocks.SUPPRESSION_POOL_SUCTION.get().defaultBlockState()
                .setValue(SuppressionPoolPortBlock.FACING, Direction.WEST), 3);
        SuppressionBasinRegressionTests.validate(pool);
        h.assertTrue(!pool.isFormed() && String.join(" ", pool.statusLines()).contains("into the pit"),
                "a water-facing inner-wall port was accepted: " + pool.statusLines());
        l.setBlock(inner, wall(2, 5), 3);
        // An outer port facing inward is not allowed either.
        var outer = o.offset(14, 1, 7);
        l.setBlock(outer, BwrBlocks.SUPPRESSION_POOL_SUCTION.get().defaultBlockState()
                .setValue(SuppressionPoolPortBlock.FACING, Direction.WEST), 3);
        SuppressionBasinRegressionTests.validate(pool);
        h.assertTrue(!pool.isFormed(), "an inward-facing outer port was accepted");
        l.setBlock(outer, BwrBlocks.SUPPRESSION_POOL_SUCTION.get().defaultBlockState()
                .setValue(SuppressionPoolPortBlock.FACING, Direction.EAST), 3);
        SuppressionBasinRegressionTests.validate(pool);
        h.assertTrue(pool.isFormed(), "restored outer port did not re-form: " + pool.statusLines());
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void ringHardwareSavingAndSprayHeaders(GameTestHelper h) throws Exception {
        var l = h.getLevel();
        var o = new BlockPos(48800 + RUN_SHIFT, 190, 48800);
        var pool = buildRing(l, o, true, true);
        h.assertTrue(pool.isFormed(), "ring did not form: " + pool.statusLines());
        // A spray header over the ring serves the wetwell; one over the pit does not (it serves the drywell).
        h.assertTrue(pool.isWetwellSprayHeader(o.offset(2, 4, 2)), "a header over the ring was not recognised");
        h.assertTrue(!pool.isWetwellSprayHeader(o.offset(7, 4, 7)), "a header over the dry pit was taken for a wetwell header");
        // Passive cooling areas describe the ring: more wall than a solid box of the same outline, less free surface.
        pool.pool().fromArray(new dev.bwr.core.pool.SuppressionPool(RING_CELLS * 1000.0, 80).toArray());
        // Saving and loading keeps it a ring.
        var tag = pool.saveWithFullMetadata(l.registryAccess());
        var root = pool.getBlockPos();
        l.removeBlockEntity(root);
        l.setBlockEntity(net.minecraft.world.level.block.entity.BlockEntity.loadStatic(root, l.getBlockState(root), tag, l.registryAccess()));
        var replacement = (SuppressionPoolBlockEntity) l.getBlockEntity(root);
        SuppressionBasinRegressionTests.validate(replacement);
        h.assertTrue(replacement.isFormed() && Math.abs(replacement.structureMassKg() - RING_CELLS * 1000.0) < 1e-6,
                "a reloaded ring lost its shape: " + replacement.statusLines());
        h.assertTrue(replacement.getUpdateTag(l.registryAccess()).contains("VisualInnerMin"),
                "a ring's visual data does not carry its inner wall");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void solidBoxStillFormsAsBefore(GameTestHelper h) throws Exception {
        var l = h.getLevel();
        var o = new BlockPos(49000 + RUN_SHIFT, 190, 49000);
        var pool = SuppressionBasinRegressionTests.build(l, o);
        h.assertTrue(pool.isFormed() && pool.isConcreteBasin(), "the solid box no longer forms: " + pool.statusLines());
        h.assertTrue(Math.abs(pool.structureMassKg() - 105_000) < 1e-6, "solid box volume changed: " + pool.structureMassKg());
        // A lone block in the middle of a solid box is still just something to clear, not a ring.
        l.setBlock(o.offset(4, 2, 3), wall(2, 4), 3);
        SuppressionBasinRegressionTests.validate(pool);
        h.assertTrue(!pool.isFormed() && String.join(" ", pool.statusLines()).contains("Clear the basin interior"),
                "a lone interior block was not reported the old way: " + pool.statusLines());
        h.succeed();
    }
}
