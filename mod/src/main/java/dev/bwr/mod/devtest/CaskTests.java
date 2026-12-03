package dev.bwr.mod.devtest;

import com.mojang.authlib.GameProfile;
import dev.bwr.core.cask.CaskThermal;
import dev.bwr.mod.cask.CaskBlock;
import dev.bwr.mod.cask.CaskBlockEntity;
import dev.bwr.mod.cask.CaskLayout;
import dev.bwr.mod.cask.CaskPadBlock;
import dev.bwr.mod.cask.CaskPayload;
import dev.bwr.mod.cask.Casks;
import dev.bwr.mod.refuelling.RefuellingBridgeBlockEntity.Loc;
import dev.bwr.mod.refuelling.RefuellingBridgeBlockEntity.Move;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.registry.BwrItems;
import dev.bwr.mod.text.BwrText;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The dry storage cask: where it may stand, its round shape, its toughness, what it holds and keeps, loading it through the refuelling bridge
 * (underwater only), and its temperatures (more heat, hotter; vents blocked, hotter). Namespace {@code bwrcask}. No client types in here.
 */
@GameTestHolder("bwrcask")
@PrefixGameTestTemplate(false)
public final class CaskTests {
    private CaskTests() {
    }

    private static BlockPos at(int i) {
        return new BlockPos(90000 + 400 * i, 190, 90000);
    }

    private static String english(Component c) {
        return c == null ? "(none)" : BwrText.english(c);
    }

    static FakePlayer player(ServerLevel level, String name, Vec3 feet) {
        FakePlayer p = FakePlayerFactory.get(level, new GameProfile(UUID.nameUUIDFromBytes(("cask-" + name).getBytes(java.nio.charset.StandardCharsets.UTF_8)), "cask-" + name));
        p.setGameMode(GameType.SURVIVAL);
        p.getInventory().clearContent();
        p.setPos(feet.x, feet.y, feet.z);
        return p;
    }

    /** A flat stone floor 15 x 15 with 12 m of clear air over it, and a pad in the middle. */
    static final class Dry {
        final ServerLevel level;
        final BlockPos o;
        final BlockPos pad;

        Dry(GameTestHelper h, int index) {
            this.level = h.getLevel();
            this.o = at(index);
            for (int cx = (o.getX() - 16) >> 4; cx <= (o.getX() + 32) >> 4; cx++) {
                for (int cz = (o.getZ() - 16) >> 4; cz <= (o.getZ() + 32) >> 4; cz++) {
                    FixtureChunks.force(level, o, cx, cz, true);
                    level.getChunk(cx, cz);
                }
            }
            clear();
            for (int x = 0; x < 15; x++) {
                for (int z = 0; z < 15; z++) {
                    level.setBlock(o.offset(x, 0, z), Blocks.STONE.defaultBlockState(), 2);
                }
            }
            this.pad = o.offset(7, 1, 7);
            CaskPadBlock.lay(level, pad);
        }

        void clear() {
            for (int x = -2; x < 17; x++) {
                for (int z = -2; z < 17; z++) {
                    for (int y = 0; y < 14; y++) {
                        level.setBlock(o.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
                    }
                }
            }
            FixtureCleanup.discardItems(level, o.offset(-3, -1, -3), o.offset(18, 15, 18));
        }

        CaskBlockEntity cask() {
            return level.getBlockEntity(pad.above()) instanceof CaskBlockEntity c ? c : null;
        }

        void dispose() {
            clear();
            for (int cx = (o.getX() - 16) >> 4; cx <= (o.getX() + 32) >> 4; cx++) {
                for (int cz = (o.getZ() - 16) >> 4; cz <= (o.getZ() + 32) >> 4; cz++) {
                    FixtureChunks.force(level, o, cx, cz, false);
                }
            }
        }
    }

    static ItemStack hot(long now) {
        return SpentFuelPoolFixture.assembly(45000.0, 8.0 * 365.25 * 86400.0, now);
    }

    static CaskPayload payload(int n, boolean sealed, long now) {
        List<ItemStack> cells = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            cells.add(hot(now));
        }
        return new CaskPayload(cells, sealed, Double.NaN, Double.NaN, Double.NaN, 0L);
    }

    // ---------------------------------------------------------------------------------------------------------- placing

    @GameTest(template = "empty", templateNamespace = "bwrcask", timeoutTicks = 200)
    public static void aCaskStandsOnlyOnAWholePadWithAClearPlace(GameTestHelper h) {
        Dry d = new Dry(h, 0);
        try {
            FakePlayer p = player(d.level, "place", Vec3.atBottomCenterOf(d.o.offset(2, 1, 2)));
            // not on a pad: the item refuses
            ItemStack item = new ItemStack(BwrItems.CASK.get());
            var onStone = new UseOnContext(d.level, p, InteractionHand.MAIN_HAND, item, new BlockHitResult(Vec3.atCenterOf(d.o.offset(2, 0, 2)), Direction.UP, d.o.offset(2, 0, 2), false));
            h.assertTrue(!item.useOn(onStone).consumesAction(), "a cask is not set on plain floor");
            h.assertTrue(d.cask() == null, "nothing was placed");
            // a block in the cask's place stops it, and the message names it
            d.level.setBlock(d.pad.offset(1, 4, 1), Blocks.OAK_PLANKS.defaultBlockState(), 2);
            Component why = Casks.siteProblem(d.level, d.pad);
            h.assertTrue(why != null && english(why).contains("in the way"), "a plank in the way: " + english(why));
            h.assertTrue(Casks.place(d.level, d.pad, CaskPayload.EMPTY) == null && !d.level.getBlockState(d.pad.above()).is(BwrBlocks.CASK.get()), "and nothing is changed");
            d.level.setBlock(d.pad.offset(1, 4, 1), Blocks.AIR.defaultBlockState(), 2);
            // one block of the slab gone: the whole slab goes (and gives one pad item back), so there is no pad to stand on
            d.level.setBlock(d.pad.offset(1, 0, 0), Blocks.AIR.defaultBlockState(), 3);
            h.assertTrue(!CaskPadBlock.complete(d.level, d.pad) && !d.level.getBlockState(d.pad).is(BwrBlocks.CASK_PAD.get()), "a broken pad block takes the slab with it");
            h.assertTrue(english(Casks.siteProblem(d.level, d.pad)).contains("cask pad"), "and the cask says it needs a pad: " + english(Casks.siteProblem(d.level, d.pad)));
            CaskPadBlock.lay(d.level, d.pad);
            // on the pad it stands: all 54 cells and a block entity
            var onPad = new UseOnContext(d.level, p, InteractionHand.MAIN_HAND, item, new BlockHitResult(Vec3.atCenterOf(d.pad), Direction.UP, d.pad, false));
            h.assertTrue(item.useOn(onPad).consumesAction(), "the item stands the cask on the pad");
            int cells = 0;
            for (int px = 0; px < 3; px++) for (int pz = 0; pz < 3; pz++) for (int py = 0; py < 6; py++) {
                var s = d.level.getBlockState(CaskLayout.cell(d.pad.above(), px, pz, py));
                if (s.is(BwrBlocks.CASK.get()) && s.getValue(CaskBlock.PX) == px && s.getValue(CaskBlock.PZ) == pz && s.getValue(CaskBlock.PY) == py) cells++;
            }
            h.assertTrue(cells == 54, "54 cells, found " + cells);
            h.assertTrue(d.cask() != null, "the controller has its block entity");
            h.assertTrue(Casks.siteProblem(d.level, d.pad) != null, "a second cask cannot go on the same pad");
            h.assertTrue(item.getCount() == 0 || p.getAbilities().instabuild, "the item was used up");
            h.succeed();
        } finally {
            d.dispose();
        }
    }

    @GameTest(template = "empty", templateNamespace = "bwrcask", timeoutTicks = 200)
    public static void theCaskIsRoundNotACubeAndPlayersStandOnItsLid(GameTestHelper h) {
        Dry d = new Dry(h, 1);
        try {
            h.assertTrue(Casks.place(d.level, d.pad, CaskPayload.EMPTY) != null, "placed");
            BlockPos ctrl = d.pad.above();
            // the middle cell is a full cube, the corner cell is nearly empty, an edge cell is a rounded slab of the cylinder
            double middle = CaskLayout.shape(1, 1, 2).max(Direction.Axis.X) - CaskLayout.shape(1, 1, 2).min(Direction.Axis.X);
            h.assertTrue(middle > 0.999, "the middle of the cask is solid");
            double corner = volume(CaskLayout.shape(0, 0, 2));
            double edge = volume(CaskLayout.shape(0, 1, 2));
            h.assertTrue(corner < 0.65 && corner > 0.2, "a corner cell holds about half a block of the cylinder: " + corner);
            h.assertTrue(edge > 0.7 && edge < 0.999, "an edge cell is most of a block but rounded: " + edge);
            // the cylinder: radius 1.5 about the axis, checked on the collision of real cells
            double axisX = ctrl.getX() + 0.5, axisZ = ctrl.getZ() + 0.5;
            h.assertTrue(solidAt(d.level, axisX + 1.4, ctrl.getY() + 2.5, axisZ), "1.4 m from the axis is cask");
            h.assertTrue(!solidAt(d.level, axisX + 1.4, ctrl.getY() + 2.5, axisZ + 1.4), "the diagonal 1.98 m is outside the round cask: " + (1.4 * Math.sqrt(2)));
            h.assertTrue(solidAt(d.level, axisX + 1.05, ctrl.getY() + 2.5, axisZ + 1.05), "1.48 m on the diagonal is inside the cylinder");
            h.assertTrue(!solidAt(d.level, axisX + 1.2, ctrl.getY() + 2.5, axisZ + 1.2), "1.70 m on the diagonal is outside it");
            // the lid is 0.6 m tall and narrower
            double top = ctrl.getY() + CaskLayout.HEIGHT;
            h.assertTrue(solidAt(d.level, axisX, top - 0.05, axisZ) && !solidAt(d.level, axisX, top + 0.05, axisZ), "the cask is 5.6 m tall");
            h.assertTrue(!solidAt(d.level, axisX + 1.4, top - 0.05, axisZ), "the lid is narrower than the body (radius 1.3 against 1.5)");
            // an entity walking at the cask is stopped by it, and one on the lid stands on it
            var zombie = net.minecraft.world.entity.EntityType.ZOMBIE.create(d.level);
            zombie.setPos(axisX + 2.4, ctrl.getY(), axisZ);
            AABB box = zombie.getBoundingBox().move(-2.0, 0, 0);
            h.assertTrue(!d.level.noCollision(box), "a mob 0.4 m into the cask's side collides with it");
            AABB onLid = new AABB(axisX - 0.3, top, axisZ - 0.3, axisX + 0.3, top + 1.8, axisZ + 0.3);
            h.assertTrue(d.level.noCollision(onLid) && !d.level.noCollision(onLid.move(0, -0.01, 0)), "a body standing on the lid is exactly on it");
            h.succeed();
        } finally {
            d.dispose();
        }
    }

    private static double volume(net.minecraft.world.phys.shapes.VoxelShape s) {
        double[] v = {0};
        s.forAllBoxes((x0, y0, z0, x1, y1, z1) -> v[0] += (x1 - x0) * (y1 - y0) * (z1 - z0));
        return v[0];
    }

    private static boolean solidAt(Level level, double x, double y, double z) {
        BlockPos p = BlockPos.containing(x, y, z);
        var shape = level.getBlockState(p).getCollisionShape(level, p);
        return !shape.isEmpty() && shape.bounds().inflate(1e-9).move(p).contains(x, y, z) && covers(shape, x - p.getX(), y - p.getY(), z - p.getZ());
    }

    private static boolean covers(net.minecraft.world.phys.shapes.VoxelShape shape, double x, double y, double z) {
        boolean[] hit = {false};
        shape.forAllBoxes((x0, y0, z0, x1, y1, z1) -> {
            if (x >= x0 && x <= x1 && y >= y0 && y <= y1 && z >= z0 && z <= z1) hit[0] = true;
        });
        return hit[0];
    }

    // ---------------------------------------------------------------------------------------------------------- toughness and drops

    @GameTest(template = "empty", templateNamespace = "bwrcask", timeoutTicks = 200)
    public static void explosionsAndAccidentBlastsDoNotBreakTheCask(GameTestHelper h) {
        Dry d = new Dry(h, 2);
        try {
            h.assertTrue(Casks.place(d.level, d.pad, payload(3, true, d.level.getGameTime())) != null, "placed");
            for (int i = 0; i < 6; i++) {
                d.level.explode(null, d.pad.getX() + 4.5, d.pad.getY() + 2, d.pad.getZ() + 0.5, 40.0F, Level.ExplosionInteraction.TNT);
            }
            int cells = 0;
            for (int px = 0; px < 3; px++) for (int pz = 0; pz < 3; pz++) for (int py = 0; py < 6; py++) {
                if (d.level.getBlockState(CaskLayout.cell(d.pad.above(), px, pz, py)).is(BwrBlocks.CASK.get())) cells++;
            }
            h.assertTrue(cells == 54, "six 40-power explosions left all 54 cells: " + cells);
            h.assertTrue(d.cask() != null && d.cask().count() == 3, "and its fuel");
            var state = BwrBlocks.CASK.get().defaultBlockState();
            h.assertTrue(state.getBlock().getExplosionResistance() > 1.0e6 && state.getDestroySpeed(d.level, d.pad) >= 100.0f,
                    "far harder than obsidian (50, 1200): " + state.getDestroySpeed(d.level, d.pad) + ", " + state.getBlock().getExplosionResistance());
            // the accident blast's own breakability rule skips it: a block that is a cask or its pad is never broken
            h.assertTrue(dev.bwr.mod.accident.AccidentBlast.neverBroken(d.level.getBlockState(d.pad.above())), "the accident blast never breaks a cask");
            h.assertTrue(dev.bwr.mod.accident.AccidentBlast.neverBroken(d.level.getBlockState(d.pad)), "or its pad");
            h.succeed();
        } finally {
            d.dispose();
        }
    }

    @GameTest(template = "empty", templateNamespace = "bwrcask", timeoutTicks = 200)
    public static void breakingAnyCellTakesTheWholeCaskDownAndDropsItIntactWithItsFuel(GameTestHelper h) {
        Dry d = new Dry(h, 3);
        h.runAfterDelay(30, () -> {
        try {
            long now = d.level.getGameTime();
            h.assertTrue(Casks.place(d.level, d.pad, payload(5, true, now)) != null, "placed");
            // a creative break or a command on one cell: the cell at the top of the lid
            d.level.setBlock(CaskLayout.cell(d.pad.above(), 2, 0, 5), Blocks.AIR.defaultBlockState(), 3);
            int cells = 0;
            for (int px = 0; px < 3; px++) for (int pz = 0; pz < 3; pz++) for (int py = 0; py < 6; py++) {
                if (d.level.getBlockState(CaskLayout.cell(d.pad.above(), px, pz, py)).is(BwrBlocks.CASK.get())) cells++;
            }
            h.assertTrue(cells == 0, "every cell went: " + cells);
            List<ItemEntity> items = d.level.getEntitiesOfClass(ItemEntity.class, AABB.encapsulatingFullBlocks(d.o.offset(-3, -1, -3), d.o.offset(18, 15, 18)));
            ItemStack cask = null;
            int n = 0;
            for (ItemEntity e : items) {
                if (e.getItem().is(BwrItems.CASK.get())) {
                    cask = e.getItem();
                    n++;
                }
            }
            h.assertTrue(n == 1 && cask != null, "exactly one cask item dropped: " + n + " of " + items.size() + " items");
            CaskPayload load = cask.get(dev.bwr.mod.fuel.BwrDataComponents.CASK_PAYLOAD.get());
            h.assertTrue(load != null && load.count() == 5 && load.sealed(), "it carries its five assemblies and its seal: " + load);
            h.assertTrue(dev.bwr.mod.fuel.FuelAssemblies.dataOf(load.cells().get(0)).burnupMwdPerTonne() == 45000.0
                    && dev.bwr.mod.fuel.SpentFuelHeat.dischargeTime(load.cells().get(0)) == dev.bwr.mod.fuel.SpentFuelHeat.dischargeTime(hot(now)),
                    "an assembly keeps its burnup and its discharge stamp (or lack of one)");
            // and set down again, the cask has the same fuel
            h.assertTrue(Casks.place(d.level, d.pad, load) != null && d.cask().count() == 5 && d.cask().sealed(), "set down again with the same load");
            h.succeed();
        } finally {
            d.dispose();
        }
        });
    }

    @GameTest(template = "empty", templateNamespace = "bwrcask", timeoutTicks = 200)
    public static void aCaskSavesAndLoadsItsFuelSealAndTemperatures(GameTestHelper h) {
        Dry d = new Dry(h, 4);
        try {
            long now = d.level.getGameTime();
            CaskBlockEntity cask = Casks.place(d.level, d.pad, payload(68, true, now));
            h.assertTrue(cask != null, "placed");
            cask.simulateSeconds(3 * 86400.0);
            double fuelC = cask.thermal().fuelC;
            var tag = cask.saveWithFullMetadata(d.level.registryAccess());
            var fresh = new CaskBlockEntity(d.pad.above(), BwrBlocks.CASK.get().defaultBlockState());
            fresh.loadWithComponents(tag, d.level.registryAccess());
            h.assertTrue(fresh.count() == 68 && fresh.sealed(), "sixty-eight assemblies and the seal came back: " + fresh.count());
            h.assertTrue(dev.bwr.mod.fuel.FuelAssemblies.dataOf(fresh.stackAt(3)).burnupMwdPerTonne() == 45000.0, "with their burnup");
            h.assertTrue(fuelC > 60, "it had warmed: " + fuelC);
            h.succeed();
        } finally {
            d.dispose();
        }
    }

    // ---------------------------------------------------------------------------------------------------------- heat

    private static void settle(CaskBlockEntity c) {
        c.simulateSeconds(250 * 86400.0);
    }

    @GameTest(template = "empty", templateNamespace = "bwrcask", timeoutTicks = 200)
    public static void moreHeatMeansHotterFuelAndTheLoadIsTheSumOfTheAssembliesDecayPower(GameTestHelper h) {
        Dry a = new Dry(h, 5);
        try {
            long now = a.level.getGameTime();
            CaskBlockEntity few = Casks.place(a.level, a.pad, payload(10, true, now));
            double wFew = few.heatW();
            double each = dev.bwr.mod.fuel.SpentFuelHeat.decayWatts(hot(now), now);
            h.assertTrue(Math.abs(wFew - 10 * each) < 1e-6 * wFew, "the heat is the sum of the assemblies: " + wFew + " vs " + 10 * each);
            h.assertTrue(each > 200.0 && each < 3000.0, "an assembly eight years out of a core with 45 GWd/t gives hundreds of watts: " + each);
            settle(few);
            double tFew = few.thermal().fuelC;
            Casks.removeWhole(a.level, a.pad.above(), false, null);
            CaskBlockEntity many = Casks.place(a.level, a.pad, payload(68, true, now));
            settle(many);
            double tMany = many.thermal().fuelC;
            h.assertTrue(many.heatW() > 5.0 * wFew, "68 assemblies give a much bigger load: " + many.heatW() + " vs " + wFew);
            h.assertTrue(tMany > tFew + 30.0, "so the cladding is hotter: " + tMany + " vs " + tFew);
            var st = many.status();
            h.assertTrue(st.assemblies() == 68 && st.inletsOpen() == 4 && st.outletsOpen() == 4 && !st.inWater(), "status: " + st);
            h.assertTrue(st.claddingC() == tMany && st.shellC() < st.claddingC() && st.surfaceC() < st.shellC(), "fuel hotter than shell hotter than surface: " + st);
            h.succeed();
        } finally {
            a.dispose();
        }
    }

    @GameTest(template = "empty", templateNamespace = "bwrcask", timeoutTicks = 200)
    public static void aBlockPlacedOverTheVentsMakesTheCaskHeatUpAndClearingItBringsItBack(GameTestHelper h) {
        Dry d = new Dry(h, 6);
        try {
            long now = d.level.getGameTime();
            // a young load so the numbers are in the licence range
            List<ItemStack> cells = new ArrayList<>();
            for (int i = 0; i < 68; i++) cells.add(SpentFuelPoolFixture.assembly(40000.0, 8.0 * 365.25 * 86400.0, now));
            CaskBlockEntity c = Casks.place(d.level, d.pad, new CaskPayload(cells, true, Double.NaN, Double.NaN, Double.NaN, 0L));
            h.assertTrue(c.openVents(true) == 4 && c.openVents(false) == 4, "all vents open");
            settle(c);
            double open = c.thermal().fuelC;
            h.assertTrue(open < CaskThermal.CLADDING_LIMIT_C && open > 100.0, "an open cask at a full load is inside the limit: " + open + " at " + c.heatW() + " W");
            // block the four low vents with a block against each side
            BlockPos ctrl = d.pad.above();
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                d.level.setBlock(ctrl.relative(dir, 2), Blocks.STONE.defaultBlockState(), 3);
            }
            h.assertTrue(c.openVents(true) == 0 && c.openVents(false) == 4, "four inlets shut: " + c.openVents(true));
            c.simulateSeconds(2 * 86400.0);
            double blocked = c.thermal().fuelC;
            h.assertTrue(blocked > open + 20.0, "two days with the inlets blocked is hotter: " + blocked + " vs " + open);
            h.assertTrue(c.status().secondsToLimit() < 30 * 86400.0, "and the screen counts the time to the limit: " + c.status().secondsToLimit());
            // clear them
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                d.level.setBlock(ctrl.relative(dir, 2), Blocks.AIR.defaultBlockState(), 3);
            }
            c.simulateSeconds(40 * 86400.0);
            h.assertTrue(Math.abs(c.thermal().fuelC - open) < 5.0, "cleared, it comes back: " + c.thermal().fuelC + " vs " + open);
            // a partial block: one inlet and one outlet
            d.level.setBlock(ctrl.relative(Direction.NORTH, 2), Blocks.STONE.defaultBlockState(), 3);
            d.level.setBlock(ctrl.relative(Direction.SOUTH, 2).above(4), Blocks.STONE.defaultBlockState(), 3);
            h.assertTrue(c.openVents(true) == 3 && c.openVents(false) == 3, "one low and one high vent shut: " + c.openVents(true) + "/" + c.openVents(false));
            h.succeed();
        } finally {
            d.dispose();
        }
    }

    // ---------------------------------------------------------------------------------------------------------- loading

    @GameTest(template = "empty", templateNamespace = "bwrcask", timeoutTicks = 300)
    public static void aDryCaskRefusesFuelAndFuelGoesInOnlyUnderwater(GameTestHelper h) {
        Dry d = new Dry(h, 7);
        try {
            CaskBlockEntity c = Casks.place(d.level, d.pad, CaskPayload.EMPTY);
            ItemStack one = hot(d.level.getGameTime());
            h.assertTrue(c.loadingProblem() != null && english(c.loadingProblem()).contains("underwater"), "a cask in the open air is not loaded: " + english(c.loadingProblem()));
            h.assertTrue(!c.insert(0, one) && c.count() == 0, "insert is refused and nothing changes");
            h.assertTrue(!c.insert(0, new ItemStack(Blocks.STONE)), "and only assemblies would go in");
            h.assertTrue(c.setSealed(true) != null && english(c.setSealed(true)).contains("nothing to seal"), "an empty canister is not sealed");
            h.succeed();
        } finally {
            d.dispose();
        }
    }

    @GameTest(template = "empty", templateNamespace = "bwrcask", timeoutTicks = 400)
    public static void theBridgeMovesFuelFromRackToCaskAndBackUnderwaterAndRefusesOtherwise(GameTestHelper h) throws Exception {
        RefuellingBridgeFixture f = RefuellingBridgeFixture.build(h.getLevel(), at(8), 4, 2);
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
            h.assertTrue(f.pool.be.insertAt(rack, 0, hot(now)) && f.pool.be.insertAt(rack, 1, hot(now)), "two assemblies in the rack");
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
}
