package dev.bwr.mod.devtest;

import dev.bwr.mod.cask.CaskBlockEntity;
import dev.bwr.mod.cask.CaskPadBlock;
import dev.bwr.mod.cask.CaskPayload;
import dev.bwr.mod.cask.Casks;
import dev.bwr.mod.refuelling.RefuellingBridgeBlockEntity.Loc;
import dev.bwr.mod.refuelling.RefuellingBridgeBlockEntity.Move;
import dev.bwr.mod.text.BwrText;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Loading a dry storage cask in a real pool through the refuelling bridge (namespace {@code bwrcaskpool}): underwater only, sealed refused, back out again. */
@GameTestHolder("bwrcaskpool")
@PrefixGameTestTemplate(false)
public final class CaskLoadingTests {
    private CaskLoadingTests() {
    }

    private static BlockPos at(int i) {
        return new BlockPos(94000 + 400 * i, 190, 90000);
    }

    private static String english(Component c) {
        return c == null ? "(none)" : BwrText.english(c);
    }

    @GameTest(template = "empty", templateNamespace = "bwrcaskpool", timeoutTicks = 400)
    public static void theBridgeMovesFuelFromRackToCaskAndBackUnderwaterAndRefusesOtherwise(GameTestHelper h) throws Exception {
        RefuellingBridgeFixture f = RefuellingBridgeFixture.build(h.getLevel(), at(0), 4, 2);
        try {
            var level = f.level;
            h.assertTrue(f.bridge.refreshSite().ok(), "the bridge surveyed: " + english(f.bridge.refreshSite().problem));
            BlockPos floor = f.pool.min.offset(0, 1, 0);
            BlockPos pad = floor.offset(4, 0, 3);
            CaskPadBlock.lay(level, pad);
            h.assertTrue(Casks.siteProblem(level, pad) == null, "the pad's place in the pool is clear: " + english(Casks.siteProblem(level, pad)));
            CaskBlockEntity cask = Casks.place(level, pad, CaskPayload.EMPTY);
            h.assertTrue(cask != null && f.pool.be.isFormed(), "a cask stands in the pool and the pool is still formed: " + (f.pool.be.problem() == null ? "" : english(f.pool.be.problem())));
            BlockPos rack = f.pool.racks.get(0);
            long now = level.getGameTime();
            h.assertTrue(f.pool.be.insertAt(rack, 0, CaskTests.hot(now)) && f.pool.be.insertAt(rack, 1, CaskTests.hot(now)), "two assemblies in the rack");
            var toCask = new Move(Loc.rack(rack, 0), Loc.cask(pad, 0));
            // dry pool: refused, with the reason
            var why = f.bridge.queue(toCask);
            h.assertTrue(why != null && english(why).contains("underwater"), "no water in the pool: " + english(why));
            f.fillPool(9.0);
            h.assertTrue(cask.coverOverFuelM() > 1.5 && cask.inWater(), "the pool's water is over the cask: " + cask.coverOverFuelM());
            h.assertTrue(f.bridge.queue(toCask) == null, "with the pool full the move is queued");
            int n = 0;
            while (f.bridge.busy() && n++ < 40_000) {
                f.bridge.scheduledTick(level);
            }
            h.assertTrue(!f.bridge.busy() && f.bridge.haltMessage() == null, "finished: " + english(f.bridge.haltMessage()));
            h.assertTrue(cask.count() == 1 && !cask.stackAt(0).isEmpty(), "the assembly is in the cask's first cell");
            h.assertTrue(f.pool.be.stackAt(rack, 0).isEmpty() && !f.pool.be.stackAt(rack, 1).isEmpty(), "and left its rack cell, the other stayed");
            h.assertTrue(dev.bwr.mod.fuel.FuelAssemblies.dataOf(cask.stackAt(0)).burnupMwdPerTonne() == 45000.0, "burnup kept");
            // the cask in the pool is at the pool's temperature, not heating up in the air
            var st = cask.status();
            h.assertTrue(st.inWater() && st.assemblies() == 1, "in water: " + st);
            // sealed: no more fuel in or out
            cask.install(new CaskPayload(java.util.List.of(cask.stackAt(0)), true, Double.NaN, Double.NaN, Double.NaN, 0L));
            var sealedWhy = f.bridge.queue(new Move(Loc.rack(rack, 1), Loc.cask(pad, 1)));
            h.assertTrue(sealedWhy != null && english(sealedWhy).contains("sealed"), "a sealed canister is refused: " + english(sealedWhy));
            var outWhy = f.bridge.queue(new Move(Loc.cask(pad, 0), Loc.rack(rack, 2)));
            h.assertTrue(outWhy != null && english(outWhy).contains("sealed"), "and not unloaded either: " + english(outWhy));
            cask.install(new CaskPayload(java.util.List.of(cask.stackAt(0)), false, Double.NaN, Double.NaN, Double.NaN, 0L));
            // and back out
            h.assertTrue(f.bridge.queue(new Move(Loc.cask(pad, 0), Loc.rack(rack, 2))) == null, "unsealed, the assembly can come back");
            n = 0;
            while (f.bridge.busy() && n++ < 40_000) {
                f.bridge.scheduledTick(level);
            }
            h.assertTrue(cask.count() == 0 && !f.pool.be.stackAt(rack, 2).isEmpty(), "it is back in the pool rack");
            // an occupied destination and an empty source are refused
            var empty = f.bridge.queue(new Move(Loc.cask(pad, 5), Loc.rack(rack, 3)));
            h.assertTrue(empty != null && english(empty).contains("holds no assembly"), "an empty cask cell: " + english(empty));
            h.succeed();
        } finally {
            f.dispose();
        }
    }

    @GameTest(template = "empty", templateNamespace = "bwrcaskpool", timeoutTicks = 400)
    public static void aCaskUnderTheWaterGivesItsDecayHeatToThePool(GameTestHelper h) throws Exception {
        RefuellingBridgeFixture f = RefuellingBridgeFixture.build(h.getLevel(), at(1), 2, 2);
        try {
            var level = f.level;
            BlockPos pad = f.pool.min.offset(4, 1, 3);
            CaskPadBlock.lay(level, pad);
            long now = level.getGameTime();
            java.util.List<ItemStack> cells = new java.util.ArrayList<>();
            for (int i = 0; i < 20; i++) {
                cells.add(CaskTests.hot(now));
            }
            CaskBlockEntity cask = Casks.place(level, pad, new CaskPayload(cells, false, Double.NaN, Double.NaN, Double.NaN, 0L));
            h.assertTrue(cask != null, "the cask stands in the pool");
            f.fillPool(9.0);
            f.pool.be.simulateSeconds(2, now);
            double w = cask.heatW();
            h.assertTrue(cask.inWater() && w > 1000.0, "the cask is under water and gives " + w + " W");
            double covered = f.pool.be.pool().coveredDecayW();
            h.assertTrue(Math.abs(covered - w) < 0.02 * w, "the pool counts the cask's heat as covered decay power: " + covered + " vs " + w);
            double t0 = f.pool.be.pool().temperatureC();
            f.pool.be.simulateSeconds(600, now);
            h.assertTrue(f.pool.be.pool().temperatureC() > t0, "and warms: " + t0 + " to " + f.pool.be.pool().temperatureC());
            Casks.removeWhole(level, pad.above(), false, null);
            f.pool.be.simulateSeconds(2, now);
            h.assertTrue(f.pool.be.pool().coveredDecayW() < 1.0, "with the cask gone the heat is gone: " + f.pool.be.pool().coveredDecayW());
            h.succeed();
        } finally {
            f.dispose();
        }
    }
}
