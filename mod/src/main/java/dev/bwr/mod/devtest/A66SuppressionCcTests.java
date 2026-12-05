package dev.bwr.mod.devtest;

import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.signal.DeviceResolver;
import dev.bwr.mod.signal.SignalProviders;
import dev.bwr.mod.suppression.SuppressionPoolBlockEntity;
import dev.bwr.mod.suppression.SuppressionPoolWallBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Any block of a formed suppression pool (wall, roof, inner wall, quencher, port) gives the pool's computer peripheral and
 * the pool's signal device; an unformed or foreign block gives nothing.
 */
@GameTestHolder("bwra63")
@PrefixGameTestTemplate(false)
public final class A66SuppressionCcTests {
    private A66SuppressionCcTests() {}
    private static final int RUN_SHIFT = Math.floorMod(java.util.UUID.randomUUID().hashCode(), 100_000) * 64;

    private static boolean cc() { return net.neoforged.fml.ModList.get().isLoaded("computercraft"); }

    private static net.minecraft.world.level.block.state.BlockState wall() {
        return BwrBlocks.SUPPRESSION_POOL_WALL.get().defaultBlockState().setValue(SuppressionPoolWallBlock.RIM, true);
    }

    /** The 9 x 5 x 7 tank with a roof and a quencher in the water space. */
    private static SuppressionPoolBlockEntity roofedTank(ServerLevel l, BlockPos o) throws Exception {
        var pool = SuppressionBasinRegressionTests.build(l, o);
        for (int x = 1; x <= 7; x++) for (int z = 1; z <= 5; z++) l.setBlock(o.offset(x, 4, z), wall(), 2);
        l.setBlock(o.offset(4, 2, 3), BwrBlocks.SUPPRESSION_POOL_QUENCHER.get().defaultBlockState(), 2);
        SuppressionBasinRegressionTests.validate(pool);
        if (!pool.isFormed()) throw new AssertionError("roofed tank did not form: " + pool.statusLines());
        return pool;
    }

    /** The ring pool with a roof over the ring and a quencher in the ring. */
    private static SuppressionPoolBlockEntity roofedRing(ServerLevel l, BlockPos o) throws Exception {
        var pool = A63RingPoolTests.buildRing(l, o, true, false);
        l.setBlock(o.offset(2, 2, 7), BwrBlocks.SUPPRESSION_POOL_QUENCHER.get().defaultBlockState(), 2);
        SuppressionBasinRegressionTests.validate(pool);
        if (!pool.isFormed()) throw new AssertionError("roofed ring did not form: " + pool.statusLines());
        return pool;
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void tankWallRoofAndQuencherOfferThePoolPeripheral(GameTestHelper h) throws Exception {
        if (!cc()) { System.out.println("CC-ABSENT SKIP: tankWallRoofAndQuencherOfferThePoolPeripheral"); h.succeed(); return; }
        var l = h.getLevel();
        var o = new BlockPos(52000 + RUN_SHIFT, 190, 52000);
        var pool = roofedTank(l, o);
        A66SuppCcChecks.offers(h, l, o.offset(0, 2, 3), pool, "a tank wall block");
        A66SuppCcChecks.offers(h, l, o.offset(0, 0, 0), pool, "a tank floor corner");
        A66SuppCcChecks.offers(h, l, o.offset(3, 4, 2), pool, "a tank roof block");
        A66SuppCcChecks.offers(h, l, o.offset(4, 2, 3), pool, "a quencher");
        A66SuppCcChecks.offers(h, l, o.offset(8, 1, 3), pool, "a suction port");
        // Not part of the pool: open water space and air outside the shell.
        A66SuppCcChecks.offersNothing(h, l, o.offset(3, 2, 3), "the empty water space");
        A66SuppCcChecks.offersNothing(h, l, o.offset(-1, 2, 3), "air beside the wall");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void ringWallRoofInnerWallAndQuencherOfferThePoolPeripheral(GameTestHelper h) throws Exception {
        if (!cc()) { System.out.println("CC-ABSENT SKIP: ringWallRoofInnerWallAndQuencherOfferThePoolPeripheral"); h.succeed(); return; }
        var l = h.getLevel();
        var o = new BlockPos(52300 + RUN_SHIFT, 190, 52300);
        var pool = roofedRing(l, o);
        A66SuppCcChecks.offers(h, l, o.offset(0, 3, 5), pool, "a ring outer wall block");
        A66SuppCcChecks.offers(h, l, o.offset(2, 5, 2), pool, "a ring roof block");
        A66SuppCcChecks.offers(h, l, o.offset(4, 3, 7), pool, "a ring inner wall block");
        A66SuppCcChecks.offers(h, l, o.offset(2, 2, 7), pool, "a ring quencher");
        // A wall block standing in the dry pit is not the pool's.
        l.setBlock(o.offset(7, 2, 7), wall(), 2);
        A66SuppCcChecks.offersNothing(h, l, o.offset(7, 2, 7), "a wall block in the pit");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void unformedShellBlocksOfferNoPeripheral(GameTestHelper h) throws Exception {
        var l = h.getLevel();
        var o = new BlockPos(52600 + RUN_SHIFT, 190, 52600);
        for (int x = (o.getX() - 8) >> 4; x <= (o.getX() + 8) >> 4; x++) for (int z = (o.getZ() - 8) >> 4; z <= (o.getZ() + 8) >> 4; z++) l.getChunk(x, z);
        // A loose wall block and a loose quencher: no pool, nothing offered.
        l.setBlock(o, wall(), 2);
        l.setBlock(o.offset(3, 0, 0), BwrBlocks.SUPPRESSION_POOL_QUENCHER.get().defaultBlockState(), 2);
        h.assertTrue(DeviceResolver.resolve(l, o) == null && DeviceResolver.resolve(l, o.offset(3, 0, 0)) == null, "a loose pool block resolved to a device");
        if (cc()) {
            A66SuppCcChecks.offersNothing(h, l, o, "a loose wall block");
            A66SuppCcChecks.offersNothing(h, l, o.offset(3, 0, 0), "a loose quencher");
        } else System.out.println("CC-ABSENT SKIP: unformedShellBlocksOfferNoPeripheral (computer part)");
        // A real pool, then broken: its walls offer nothing again.
        var tankOrigin = new BlockPos(52900 + RUN_SHIFT, 190, 52900);
        var pool = roofedTank(l, tankOrigin);
        var wallPos = tankOrigin.offset(0, 2, 3);
        h.assertTrue(DeviceResolver.resolve(l, wallPos) == pool, "wall did not resolve while formed");
        l.setBlock(tankOrigin.offset(3, 4, 2), Blocks.AIR.defaultBlockState(), 3); // a hole in the roof
        SuppressionBasinRegressionTests.validate(pool);
        h.assertTrue(!pool.isFormed(), "the broken shell is still formed");
        h.assertTrue(DeviceResolver.resolve(l, wallPos) == null, "a wall of an unformed pool resolved to a device");
        if (cc()) A66SuppCcChecks.offersNothing(h, l, wallPos, "a wall block of an unformed pool");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void signalResolverFindsThePoolFromAnyPoolBlock(GameTestHelper h) throws Exception {
        var l = h.getLevel();
        var o = new BlockPos(53200 + RUN_SHIFT, 190, 53200);
        var pool = roofedTank(l, o);
        for (var p : new BlockPos[] { o.offset(0, 2, 3), o.offset(3, 4, 2), o.offset(4, 2, 3), o.offset(8, 1, 3), o.offset(6, 1, 0) }) {
            h.assertTrue(DeviceResolver.resolve(l, p) == pool, "device lookup of " + p.subtract(o) + " is not the pool controller");
        }
        h.assertTrue(SignalProviders.of(DeviceResolver.resolve(l, o.offset(0, 2, 3))) != null, "the pool has no signal provider through its wall");
        var ring = roofedRing(l, new BlockPos(53500 + RUN_SHIFT, 190, 53500));
        var r = ring.getBlockPos().offset(-7, -2, 0);
        for (var p : new BlockPos[] { r.offset(0, 3, 5), r.offset(2, 5, 2), r.offset(4, 3, 7), r.offset(2, 2, 7) })
            h.assertTrue(DeviceResolver.resolve(l, p) == ring, "ring device lookup of " + p.subtract(r) + " is not the pool controller");
        h.succeed();
    }
}
