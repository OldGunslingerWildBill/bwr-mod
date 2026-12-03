package dev.bwr.mod.devtest;

import dev.bwr.core.accident.CoriumInventory;
import dev.bwr.mod.accident.CoriumBlock;
import dev.bwr.mod.reactor.ReactorControllerBlockEntity;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.registry.BwrItems;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A melted core ruins the reactor, and breaking a ruined vessel puts the melt that is still inside it on the vessel floor
 * as corium. Each test builds the 15x15 reference vessel (interior 15 x 8 x 15 at {@code min}, bottom head one block
 * below), loads it with fuel, forces the melt through the severe accident snapshot, and breaks the vessel.
 */
@GameTestHolder("bwrcorium")
@PrefixGameTestTemplate(false)
public final class CoriumRuinTests {
    private CoriumRuinTests() {
    }

    /** Snapshot slots: 2 molten in core, 3 lower plenum debris, 4 ex-vessel. */
    private static void melt(ReactorControllerBlockEntity be, double inCore, double plenum, double exVessel) {
        var accident = be.core().getSevereAccident();
        double[] a = accident.toArray();
        a[2] = inCore;
        a[3] = plenum;
        a[4] = exVessel;
        accident.fromArray(a);
    }

    private static ReactorControllerBlockEntity loaded(GameTestHelper h, BlockPos min, int bundles) throws Exception {
        var be = CompactCoreRegressionTests.build(h.getLevel(), min, 15, 15, false);
        h.assertTrue(be.isFormed(), "reference reactor did not form");
        int n = 0;
        for (int pos : be.corePositions()) {
            if (n == bundles) break;
            if (be.loadAssembly(pos, new ItemStack(BwrItems.FUEL_ASSEMBLY.get()))) n++;
        }
        h.assertTrue(n == bundles, "loaded " + n + " of " + bundles);
        return be;
    }

    private static double heavyMetalKg(ReactorControllerBlockEntity be) {
        double hm = 0;
        var l = be.core().getCoreLoading();
        for (int i = 0; i < l.positionCount(); i++) if (l.assemblyAt(i) != null) hm += l.assemblyAt(i).heavyMetalMassKg();
        return hm;
    }

    private static int expectedBlocks(double hm, double fraction) {
        return CoriumInventory.blocks(CoriumInventory.meltedMassKg(CoriumInventory.fuelMassKg(hm), fraction), 15 * 15 * 8);
    }

    private static int coriumBlocks(ServerLevel level, BlockPos min, int yLow, int yHigh) {
        int n = 0;
        for (int y = yLow; y <= yHigh; y++)
            for (int x = -1; x <= 15; x++)
                for (int z = -1; z <= 15; z++)
                    if (level.getBlockState(min.offset(x, y, z)).is(BwrBlocks.CORIUM.get())) n++;
        return n;
    }

    private static int count(java.util.List<ItemEntity> entities, Item item) {
        int n = 0;
        for (var e : entities) if (e.getItem().is(item)) n += e.getItem().getCount();
        return n;
    }

    private static java.util.List<ItemEntity> dropsAround(ServerLevel level, BlockPos pos) {
        return level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(4));
    }

    private static void validate(ReactorControllerBlockEntity be) throws Exception {
        var method = ReactorControllerBlockEntity.class.getDeclaredMethod("revalidate", Level.class);
        method.setAccessible(true);
        method.invoke(be, be.getLevel());
    }

    /** Fixture hygiene: the controller must go without handing out anything a later test would count. */
    private static void clear(ServerLevel level, BlockPos min) {
        for (var e : level.getEntitiesOfClass(ItemEntity.class, new AABB(min).inflate(30))) e.discard();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void ruinedReactorCannotRestartOrBeRefuelled(GameTestHelper h) throws Exception {
        var min = new BlockPos(26000, 190, 26000);
        var be = loaded(h, min, 6);
        // Control: a sound reactor takes a withdrawal.
        h.assertTrue(!be.isRuined(), "a fresh reactor reads as ruined");
        h.assertTrue(be.rods().setNotchDemand(0, 4), "a sound reactor refused a rod withdrawal");
        be.rods().setNotchDemand(0, 0);
        // A melt past the melt-event fraction ruins it.
        melt(be, 0.0, 5.0e-5, 0.0);
        h.assertTrue(!be.isRuined(), "melt below the melt event ruined the reactor");
        melt(be, 0.05, 0.0, 0.0);
        h.assertTrue(be.isRuined(), "a melted core did not ruin the reactor");
        h.assertTrue(!be.rods().setNotchDemand(0, 4), "a ruined reactor accepted a rod withdrawal");
        h.assertTrue(be.rods().setNotchDemand(0, 0), "inserting a rod must stay possible on a ruined reactor");
        int free = -1;
        for (int pos : be.corePositions()) if (!be.core().getCoreLoading().isOccupied(pos)) { free = pos; break; }
        h.assertTrue(free >= 0 && !be.loadAssembly(free, new ItemStack(BwrItems.FUEL_ASSEMBLY.get())),
                "a ruined reactor took new fuel");
        h.assertTrue(be.statusLines().stream().anyMatch(s -> s.contains("REACTOR RUINED")),
                "the controller does not say the reactor is ruined: " + be.statusLines());
        h.assertTrue(be.internalsSummary().getString().contains("REACTOR RUINED"),
                "the panel and computer summary does not say so: " + be.internalsSummary().getString());
        // Reform with the same core does not heal it.
        validate(be);
        h.assertTrue(be.isRuined() && !be.rods().setNotchDemand(0, 4), "re-forming the vessel un-ruined it");
        FixtureCleanup.drainAt(h.getLevel(), be.getBlockPos());
        h.getLevel().removeBlock(be.getBlockPos(), false);
        clear(h.getLevel(), min);
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void breakingRuinedShutDownVesselLeavesColdCoriumAtTheBottom(GameTestHelper h) throws Exception {
        var level = h.getLevel();
        var min = new BlockPos(26400, 190, 26000);
        var be = loaded(h, min, 400);
        double hm = heavyMetalKg(be);
        melt(be, 0.0, 0.5, 0.0);
        h.assertTrue(be.isRuined() && be.isShutDown(), "test needs a ruined, shut down reactor");
        int expected = expectedBlocks(hm, 0.5);
        h.assertTrue(expected >= 3, "test wants a meaningful block count, got " + expected);
        var pos = be.getBlockPos();
        level.removeBlock(pos, false);
        int bottom = coriumBlocks(level, min, 0, 0);
        h.assertTrue(bottom == Math.min(expected, 15 * 15) && coriumBlocks(level, min, -2, 8) == expected,
                "expected " + expected + " corium blocks on the vessel floor, found " + bottom + " on the bottom level and "
                        + coriumBlocks(level, min, -2, 8) + " in all");
        h.assertTrue(coriumBlocks(level, min, 1, 8) == 0 && coriumBlocks(level, min, -2, -1) == 0,
                "corium outside the lowest interior level");
        var centre = min.offset(7, 0, 7);
        h.assertTrue(level.getBlockState(centre).is(BwrBlocks.CORIUM.get()), "no corium at the bottom centre");
        for (int x = 0; x < 15; x++) for (int z = 0; z < 15; z++) {
            var s = level.getBlockState(min.offset(x, 0, z));
            if (s.is(BwrBlocks.CORIUM.get()))
                h.assertTrue(!s.getValue(CoriumBlock.HOT), "corium after shutdown is not cold");
        }
        // Filled from the centre out: the farthest corner is empty unless the level is full.
        h.assertTrue(expected >= 225 || !level.getBlockState(min.offset(0, 0, 0)).is(BwrBlocks.CORIUM.get()),
                "filled the corner before the middle");
        // The shell is intact, the bundles that melted left no items, the others came back as fuel.
        h.assertTrue(level.getBlockState(min.offset(0, -1, 0)).is(BwrBlocks.REACTOR_VESSEL.get()), "lower head disturbed");
        var drops = dropsAround(level, pos);
        h.assertTrue(count(drops, BwrItems.CORIUM.get()) == 0, "melt that became blocks also dropped as items");
        h.assertTrue(count(drops, BwrItems.FUEL_ASSEMBLY.get()) == 200, "unmelted bundles: " + count(drops, BwrItems.FUEL_ASSEMBLY.get()));
        clear(level, min);
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void noMeltMeansNoCoriumAndNormalDrops(GameTestHelper h) throws Exception {
        var level = h.getLevel();
        var min = new BlockPos(26800, 190, 26000);
        var be = loaded(h, min, 5);
        h.assertTrue(!be.isRuined(), "an unmelted reactor reads as ruined");
        var pos = be.getBlockPos();
        level.removeBlock(pos, false);
        h.assertTrue(coriumBlocks(level, min, -2, 8) == 0, "corium from a reactor that never melted");
        var drops = dropsAround(level, pos);
        h.assertTrue(count(drops, BwrItems.FUEL_ASSEMBLY.get()) == 5 && count(drops, BwrItems.CORIUM.get()) == 0,
                "normal drops changed");
        clear(level, min);
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void partialMeltMakesFewerBlocks(GameTestHelper h) throws Exception {
        var level = h.getLevel();
        var a = new BlockPos(27200, 190, 26000);
        var b = new BlockPos(27600, 190, 26000);
        var small = loaded(h, a, 400);
        var large = loaded(h, b, 400);
        double hm = heavyMetalKg(small);
        melt(small, 0.0, 0.2, 0.0);
        melt(large, 0.0, 0.8, 0.0);
        level.removeBlock(small.getBlockPos(), false);
        level.removeBlock(large.getBlockPos(), false);
        int nSmall = coriumBlocks(level, a, -2, 8), nLarge = coriumBlocks(level, b, -2, 8);
        h.assertTrue(nSmall == expectedBlocks(hm, 0.2) && nLarge == expectedBlocks(hm, 0.8) && nSmall > 0 && nSmall < nLarge,
                "20% melt made " + nSmall + " blocks (expected " + expectedBlocks(hm, 0.2) + "), 80% made " + nLarge
                        + " (expected " + expectedBlocks(hm, 0.8) + ")");
        // The smallest melt is still one block.
        var c = new BlockPos(28000, 190, 26000);
        var tiny = loaded(h, c, 3);
        melt(tiny, 0.01, 0.0, 0.0);
        level.removeBlock(tiny.getBlockPos(), false);
        h.assertTrue(coriumBlocks(level, c, -2, 8) == 1, "a small melt did not make exactly one block");
        clear(level, a);
        clear(level, b);
        clear(level, c);
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void meltThatLeftThroughTheLowerHeadIsNotCountedAgain(GameTestHelper h) throws Exception {
        var level = h.getLevel();
        var a = new BlockPos(28400, 190, 26000);
        var b = new BlockPos(28800, 190, 26000);
        var c = new BlockPos(29200, 190, 26000);
        var both = loaded(h, a, 400);
        var onlyOut = loaded(h, b, 400);
        var inOnly = loaded(h, c, 400);
        double hm = heavyMetalKg(both);
        melt(both, 0.0, 0.2, 0.6);   // 60% already on the drywell floor, 20% still in the vessel
        melt(onlyOut, 0.0, 0.0, 0.8); // all of it already out
        melt(inOnly, 0.0, 0.2, 0.0);
        h.assertTrue(onlyOut.isRuined(), "melt that left the vessel still ruins the reactor");
        level.removeBlock(both.getBlockPos(), false);
        level.removeBlock(onlyOut.getBlockPos(), false);
        level.removeBlock(inOnly.getBlockPos(), false);
        int nBoth = coriumBlocks(level, a, -2, 8), nOut = coriumBlocks(level, b, -2, 8), nIn = coriumBlocks(level, c, -2, 8);
        h.assertTrue(nOut == 0, "melt already outside the vessel made " + nOut + " blocks inside it");
        h.assertTrue(nBoth == nIn && nIn == expectedBlocks(hm, 0.2),
                "in-vessel 20% with 60% already out made " + nBoth + " blocks, the same melt alone " + nIn
                        + ", expected " + expectedBlocks(hm, 0.2));
        clear(level, a);
        clear(level, b);
        clear(level, c);
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void ruinedStateAndSpawnSurviveSaveAndLoad(GameTestHelper h) throws Exception {
        var level = h.getLevel();
        var min = new BlockPos(29600, 190, 26000);
        var be = loaded(h, min, 400);
        double hm = heavyMetalKg(be);
        melt(be, 0.0, 0.5, 0.0);
        var key = "CoreRuined";
        var snapshot = be.saveWithFullMetadata(level.registryAccess());
        h.assertTrue(snapshot.getCompound("SevereAccident") != null && snapshot.getBoolean(key),
                "the ruined state was not saved");
        // Reload: still ruined, still refuses a withdrawal.
        level.removeBlockEntity(be.getBlockPos());
        var reloaded = (ReactorControllerBlockEntity) BlockEntity.loadStatic(be.getBlockPos(),
                level.getBlockState(be.getBlockPos()), snapshot, level.registryAccess());
        level.setBlockEntity(reloaded);
        validate(reloaded);
        h.assertTrue(reloaded.isFormed() && reloaded.isRuined() && !reloaded.rods().setNotchDemand(0, 4),
                "a reloaded ruined reactor is not ruined");
        // Breaking it spawns once; the spawned flag is saved and a second break places nothing.
        int expected = expectedBlocks(hm, 0.5);
        int first = reloaded.coriumOnBreak();
        h.assertTrue(first == expected && coriumBlocks(level, min, -2, 8) == expected,
                "reloaded ruined reactor spawned " + first + " of " + expected);
        var after = reloaded.saveWithFullMetadata(level.registryAccess());
        h.assertTrue(after.getBoolean("VesselCoriumSpawned"), "the spawn was not saved");
        level.setBlock(min.offset(7, 0, 7), Blocks.AIR.defaultBlockState(), 2);
        h.assertTrue(reloaded.coriumOnBreak() == 0 && coriumBlocks(level, min, -2, 8) == expected - 1,
                "the same vessel spawned corium twice");
        // A sound reactor writes neither key.
        var sound = loaded(h, new BlockPos(30000, 190, 26000), 2);
        var tag = sound.saveWithFullMetadata(level.registryAccess());
        h.assertTrue(!tag.contains(key) && !tag.contains("VesselCoriumSpawned") && !tag.contains("VesselCoriumBlocks"),
                "new keys written for a reactor that never melted");
        FixtureCleanup.drainAt(level, sound.getBlockPos());
        level.removeBlock(sound.getBlockPos(), false);
        FixtureCleanup.drainAt(level, reloaded.getBlockPos());
        level.removeBlock(reloaded.getBlockPos(), false);
        clear(level, min);
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void breakingTheShellOfARuinedVesselDropsTheMeltToo(GameTestHelper h) throws Exception {
        var level = h.getLevel();
        var min = new BlockPos(30400, 190, 26000);
        var be = loaded(h, min, 400);
        double hm = heavyMetalKg(be);
        melt(be, 0.3, 0.0, 0.0);
        level.removeBlock(min.offset(3, 8, 3), false); // a dome shell block
        validate(be);
        h.assertTrue(!be.isFormed(), "the vessel still reads as formed with a shell block missing");
        int expected = expectedBlocks(hm, 0.3);
        h.assertTrue(coriumBlocks(level, min, -2, 8) == expected && be.severeEffects().vesselCoriumSpawned(),
                "breaking the vessel shell spawned " + coriumBlocks(level, min, -2, 8) + " of " + expected);
        // Breaking the controller afterwards neither doubles the melt nor hands it out as items.
        var pos = be.getBlockPos();
        level.removeBlock(pos, false);
        h.assertTrue(coriumBlocks(level, min, -2, 8) == expected, "the second break added corium");
        h.assertTrue(count(dropsAround(level, pos), BwrItems.CORIUM.get()) == 0, "melt dropped as items after becoming blocks");
        clear(level, min);
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 800)
    public static void breakingWhileNotShutDownLeavesMoltenCorium(GameTestHelper h) throws Exception {
        var level = h.getLevel();
        var min = new BlockPos(30800, 190, 26000);
        var be = loaded(h, min, 400);
        melt(be, 0.0, 0.5, 0.0);
        var core = be.core();
        core.setCrdPowered(true);
        core.setAllRodNotchDemand(8);
        for (int i = 0; i < 400 && be.isShutDown(); i++) core.step();
        h.assertTrue(!be.isShutDown(), "test could not move a rod out");
        level.removeBlock(be.getBlockPos(), false);
        int n = coriumBlocks(level, min, -2, 8);
        h.assertTrue(n > 0, "no corium from a ruined reactor that was not shut down");
        for (int x = 0; x < 15; x++) for (int z = 0; z < 15; z++) {
            var s = level.getBlockState(min.offset(x, 0, z));
            if (s.is(BwrBlocks.CORIUM.get())) h.assertTrue(s.getValue(CoriumBlock.HOT), "not shut down but the corium is cold");
        }
        clear(level, min);
        h.succeed();
    }

    private static int hotCount(ServerLevel level, BlockPos min) {
        int n = 0;
        for (int x = 0; x < 15; x++) for (int z = 0; z < 15; z++) {
            var st = level.getBlockState(min.offset(x, 0, z));
            if (st.is(BwrBlocks.CORIUM.get()) && st.getValue(CoriumBlock.HOT)) n++;
        }
        return n;
    }

    @GameTest(template = "empty", timeoutTicks = 800)
    public static void moltenCoriumCoolsByItselfAndSurvivesSaveLoad(GameTestHelper h) throws Exception {
        var level = h.getLevel();
        var min = new BlockPos(31200, 190, 26000);
        var be = loaded(h, min, 400);
        melt(be, 0.0, 0.5, 0.0);
        var core = be.core();
        core.setCrdPowered(true);
        core.setAllRodNotchDemand(8);
        for (int i = 0; i < 400 && be.isShutDown(); i++) core.step();
        h.assertTrue(!be.isShutDown(), "test could not move a rod out");
        var data = dev.bwr.mod.accident.MoltenCorium.get(level);
        long before = data.size();
        long t0 = level.getGameTime();
        level.removeBlock(be.getBlockPos(), false);
        int n = hotCount(level, min);
        h.assertTrue(n > 0 && data.size() - before == n, "molten blocks not tracked: " + n + " hot, " + (data.size() - before) + " tracked");
        long wait = dev.bwr.core.accident.CoriumInventory.coolingTicks(n);
        h.assertTrue(wait > 0 && data.earliestCoolAt() <= t0 + wait + 2, "cooling time not recorded as " + wait);
        // Half way: a save and load of the level data keeps the list and the time.
        data.sweep(level, t0 + wait / 2);
        h.assertTrue(hotCount(level, min) == n, "corium cooled before its time");
        var saved = data.save(new CompoundTag(), level.registryAccess());
        var reloaded = dev.bwr.mod.accident.MoltenCorium.load(saved, level.registryAccess());
        h.assertTrue(reloaded.size() == data.size(), "save/load lost tracked blocks");
        reloaded.sweep(level, t0 + wait / 2);
        h.assertTrue(hotCount(level, min) == n, "reloaded list cooled corium early");
        // After the cooling time the reloaded list freezes every block.
        reloaded.sweep(level, t0 + wait + 5);
        h.assertTrue(hotCount(level, min) == 0 && coriumBlocks(level, min, -2, 8) == n,
                "corium did not turn cold after its cooling time: " + hotCount(level, min) + " still hot");
        h.assertTrue(reloaded.size() == 0 || reloaded.size() == data.size() - n, "cooled blocks still tracked");
        data.sweep(level, t0 + wait + 5); // leave the shared list tidy
        clear(level, min);
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void shutDownBreakTracksNothingToCool(GameTestHelper h) throws Exception {
        var level = h.getLevel();
        var min = new BlockPos(31600, 190, 26000);
        var be = loaded(h, min, 400);
        melt(be, 0.0, 0.5, 0.0);
        h.assertTrue(be.isShutDown(), "test needs a shut down reactor");
        var data = dev.bwr.mod.accident.MoltenCorium.get(level);
        int before = data.size();
        level.removeBlock(be.getBlockPos(), false);
        h.assertTrue(coriumBlocks(level, min, -2, 8) > 0 && hotCount(level, min) == 0, "shut down break was not cold corium");
        h.assertTrue(data.size() == before, "a shut down break queued cold corium for cooling");
        clear(level, min);
        h.succeed();
    }
}
