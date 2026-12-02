package dev.bwr.mod.devtest;

import dev.bwr.mod.eccs.EccsPumpBlockEntity;
import dev.bwr.mod.eccs.PumpAssemblyBlock;
import dev.bwr.mod.reactor.ReactorControllerBlockEntity;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.registry.BwrItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Alpha 62 owner decisions: pump redstone from any cell, and what a melted core gives back. */
@GameTestHolder("bwr")
@PrefixGameTestTemplate(false)
public final class A62DecisionTests {
    private A62DecisionTests() {
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void pumpRunsFromRedstoneOnANonControllerCell(GameTestHelper h) {
        var l = h.getLevel();
        var root = new BlockPos(12400, 200, 12400);
        AlphaRegressionTests.load(l, root);
        for (var p : BlockPos.betweenClosed(root.offset(-6, -6, -6), root.offset(6, 6, 6))) l.removeBlock(p, false);
        AlphaRegressionTests.place(l, BwrBlocks.SLC_PUMP.get(), root, Direction.SOUTH);
        var pump = (EccsPumpBlockEntity) l.getBlockEntity(root);
        h.assertTrue(pump != null && !pump.isRunning(), "pump missing or running before any signal");
        // An outer face of a cell that is not the controller and not next to it.
        BlockPos lever = null, cell = null;
        Direction face = null;
        search:
        for (var c : BlockPos.betweenClosed(root.offset(-5, -5, -5), root.offset(5, 5, 5))) {
            var s = l.getBlockState(c);
            if (!s.is(BwrBlocks.SLC_PUMP.get()) || c.equals(root)) continue;
            for (var d : Direction.Plane.HORIZONTAL) {
                var n = c.relative(d);
                if (l.getBlockState(n).isAir() && n.distManhattan(root) > 1) {
                    cell = c.immutable();
                    lever = n.immutable();
                    face = d;
                    break search;
                }
            }
        }
        h.assertTrue(lever != null, "no free outer face on a non-controller cell");
        l.setBlock(lever, Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.WALL)
                .setValue(LeverBlock.FACING, face).setValue(LeverBlock.POWERED, true), 3);
        h.assertTrue(pump.isRunning(), "a lever on a non-controller cell " + cell + " did not start the pump");
        l.removeBlock(lever, false);
        h.assertTrue(!pump.isRunning(), "removing the lever did not stop the pump");
        for (var p : BlockPos.betweenClosed(root.offset(-6, -6, -6), root.offset(6, 6, 6))) l.removeBlock(p, false);
        h.succeed();
    }

    private static ReactorControllerBlockEntity loadedReactor(GameTestHelper h, BlockPos min, int bundles) throws Exception {
        var be = CompactCoreRegressionTests.build(h.getLevel(), min, 15, 15, false);
        h.assertTrue(be.isFormed(), "reference reactor did not form");
        int loaded = 0;
        for (int pos : be.corePositions()) {
            if (loaded == bundles) break;
            if (be.loadAssembly(pos, new ItemStack(BwrItems.FUEL_ASSEMBLY.get()))) loaded++;
        }
        h.assertTrue(loaded == bundles, "loaded " + loaded + " of " + bundles + " bundles");
        return be;
    }

    private static void melt(ReactorControllerBlockEntity be, double fraction) {
        var accident = be.core().getSevereAccident();
        double[] a = accident.toArray();
        a[4] = fraction; // ex-vessel melted fraction
        accident.fromArray(a);
    }

    private static int count(java.util.List<ItemStack> stacks, net.minecraft.world.item.Item item) {
        int n = 0;
        for (var s : stacks) if (s.is(item)) n += s.getCount();
        return n;
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void meltedBundlesComeBackAsCoriumNotFuel(GameTestHelper h) throws Exception {
        // Nothing melted: every bundle returns as fuel.
        var be = loadedReactor(h, new BlockPos(12600, 190, 12600), 4);
        var back = be.takeFuelForRemoval();
        h.assertTrue(count(back, BwrItems.FUEL_ASSEMBLY.get()) == 4 && count(back, BwrItems.CORIUM.get()) == 0,
                "an intact core did not return four fuel bundles: " + back);
        // Half the core melted: the hottest half is slag, the rest is fuel.
        be = loadedReactor(h, new BlockPos(12800, 190, 12600), 4);
        melt(be, 0.5);
        back = be.takeFuelForRemoval();
        h.assertTrue(count(back, BwrItems.FUEL_ASSEMBLY.get()) == 2 && count(back, BwrItems.CORIUM.get()) == 2,
                "a half-melted core returned " + back);
        // Fully melted, broken as a block: no intact fuel on the ground at all.
        var min = new BlockPos(13000, 190, 12600);
        be = loadedReactor(h, min, 3);
        melt(be, 1.0);
        var pos = be.getBlockPos();
        var level = h.getLevel();
        level.removeBlock(pos, false);
        var items = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(3)).stream()
                .map(ItemEntity::getItem).toList();
        h.assertTrue(count(items, BwrItems.FUEL_ASSEMBLY.get()) == 0 && count(items, BwrItems.CORIUM.get()) == 3,
                "a fully melted core dropped " + items);
        h.succeed();
    }
}
