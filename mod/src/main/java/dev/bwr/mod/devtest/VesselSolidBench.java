package dev.bwr.mod.devtest;

import com.mojang.logging.LogUtils;
import dev.bwr.core.thermal.PressureVessel;
import dev.bwr.mod.reactor.VesselInternal;
import dev.bwr.mod.reactor.VesselProfile;
import dev.bwr.mod.reactor.VesselSolid;
import dev.bwr.mod.reactor.VesselState;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * What the two hot hooks of {@link VesselSolid} cost (Level.getFluidState, Entity.collide), in nanoseconds per call, logged as
 * "VESSEL SOLID BENCH" lines. Not part of any gate: run alone with {@code -PbwrGameTestNamespaces=bwrsolidbench}. For the base
 * figure run it once more with LevelMixin and EntityMixin taken out of bwr.mixins.json.
 */
@GameTestHolder("bwrsolidbench")
@PrefixGameTestTemplate(false)
public final class VesselSolidBench {
    private static final int CALLS = 10_000_000, MOVES = 1_000_000;

    private VesselSolidBench() {
    }

    /** Best of three runs of {@code CALLS} lookups over the 16 x 16 x 16 cells from {@code from}, after a warm-up. */
    private static double fluid(ServerLevel l, BlockPos from) {
        var p = new BlockPos.MutableBlockPos();
        long sink = 0;
        double best = Double.MAX_VALUE;
        for (int run = 0; run < 4; run++) {
            long t = System.nanoTime();
            for (int i = 0; i < CALLS; i++) {
                p.set(from.getX() + (i & 15), from.getY() + ((i >> 4) & 15), from.getZ() + ((i >> 8) & 15));
                sink += l.getFluidState(p).getAmount();
            }
            double ns = (System.nanoTime() - t) / (double) CALLS;
            if (run > 0) best = Math.min(best, ns);
        }
        LogUtils.getLogger().debug("sink {}", sink);
        return best;
    }

    /** Best of three runs of {@code MOVES} small moves of a player-sized body resting at the given place. */
    private static double move(ServerLevel l, double x, double y, double z) {
        var e = EntityType.ZOMBIE.create(l);
        e.setPos(x, y, z);
        for (int i = 0; i < 40; i++) e.move(MoverType.SELF, new Vec3(0, -.5, 0));
        double best = Double.MAX_VALUE;
        for (int run = 0; run < 4; run++) {
            long t = System.nanoTime();
            for (int i = 0; i < MOVES; i++) e.move(MoverType.SELF, new Vec3((i & 1) == 0 ? .01 : -.01, -.05, 0));
            double ns = (System.nanoTime() - t) / (double) MOVES;
            if (run > 0) best = Math.min(best, ns);
        }
        return best;
    }

    @GameTest(template = "empty", templateNamespace = "bwrsolidbench", timeoutTicks = 4000)
    public static void hookCost(GameTestHelper h) throws Exception {
        var l = h.getLevel();
        var log = LogUtils.getLogger();
        var here = h.absolutePos(new BlockPos(0, 3, 0));
        l.setBlock(here.below(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 2);
        log.info("VESSEL SOLID BENCH: no vessel anywhere ({}): getFluidState {} ns, entity move {} ns", VesselSolid.none() ? "none() is true" : "bodies exist",
                String.format("%.2f", fluid(l, here)), String.format("%.1f", move(l, here.getX() + .5, here.getY(), here.getZ() + .5)));
        var min = new BlockPos(141000, 190, 141000);
        var be = CompactCoreRegressionTests.build(l, min, 15, 15, 20, false);
        h.assertTrue(be.isFormed(), "fixture did not form");
        log.info("VESSEL SOLID BENCH: one closed vessel far away: getFluidState {} ns, entity move {} ns",
                String.format("%.2f", fluid(l, here)), String.format("%.1f", move(l, here.getX() + .5, here.getY(), here.getZ() + .5)));
        be.core().getPressureVessel().setCollapsedLevelIn(be.core().getPressureVessel().getFlangeLevelIn() - 0.5);
        h.assertTrue(be.setVesselState(VesselState.REFUELING) == null, "head off");
        be.internalOut(VesselInternal.DRYER, be.getBlockPos().above(40));
        be.internalOut(VesselInternal.SEPARATOR, be.getBlockPos().above(44));
        SpargerRegressionTests.validate(be);
        var p = VesselProfile.of(be.vesselEnvelope(), false);
        int bottom = min.getY() - 1;
        // a 16-cube of cells in the water over the top guide; one above the surface, still inside the box; one beside the box
        var wet = new BlockPos(min.getX(), (int) Math.ceil(bottom + p.topGuide()), min.getZ());
        var dry = new BlockPos(min.getX(), (int) Math.ceil(be.drawnWaterSurfaceY()) + 1, min.getZ());
        var beside = min.offset(-20, 0, 0);
        log.info("VESSEL SOLID BENCH: open flooded vessel: getFluidState in its water {} ns ({}), over its surface {} ns, 4 blocks beside its box {} ns, far away {} ns",
                String.format("%.2f", fluid(l, wet)), l.getFluidState(wet.offset(7, 1, 7)), String.format("%.2f", fluid(l, dry)),
                String.format("%.2f", fluid(l, beside)), String.format("%.2f", fluid(l, here)));
        log.info("VESSEL SOLID BENCH: open flooded vessel: entity move on its top guide {} ns, far away {} ns",
                String.format("%.1f", move(l, min.getX() + 7.8, bottom + p.topGuide() + 3, min.getZ() + 7.7)),
                String.format("%.1f", move(l, here.getX() + .5, here.getY(), here.getZ() + .5)));
        FixtureCleanup.drainAt(l, be.getBlockPos());
        // a filled suppression tank as well (9 x 5 x 7 shell): the lookups over its interior and walls, and far from everything
        var tank = SuppressionTankRegressionTests.build(l, new BlockPos(141400, 190, 141000));
        tank.pool().receiveWaterKg(tank.pool().getDesignMassKg(), 30);
        dev.bwr.mod.suppression.SuppressionPoolBlockEntity.serverTick(l, tank.getBlockPos(), tank.getBlockState(), tank);
        var inTank = new BlockPos(141400, 190, 141000);
        log.info("VESSEL SOLID BENCH: vessel and a filled suppression tank loaded: getFluidState in the tank {} ns ({}), far away {} ns, entity move far away {} ns",
                String.format("%.2f", fluid(l, inTank)), l.getFluidState(inTank.offset(3, 1, 3)), String.format("%.2f", fluid(l, here)),
                String.format("%.1f", move(l, here.getX() + .5, here.getY(), here.getZ() + .5)));
        h.succeed();
    }
}
