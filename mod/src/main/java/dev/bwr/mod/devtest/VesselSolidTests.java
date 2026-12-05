package dev.bwr.mod.devtest;

import dev.bwr.core.thermal.PressureVessel;
import dev.bwr.mod.reactor.ReactorControllerBlockEntity;
import dev.bwr.mod.reactor.VesselInternal;
import dev.bwr.mod.reactor.VesselProfile;
import dev.bwr.mod.reactor.VesselSolid;
import dev.bwr.mod.reactor.VesselState;
import dev.bwr.mod.registry.BwrBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The formed vessel as a solid thing (VesselSolid), through real blocks and real entity movement: the shell collides where the
 * round vessel is and nowhere else; a block goes into a clear shell cell and the reactor stays formed, through a save and a
 * reload; with the head off the dryer, the separators and the top guide carry a player-sized body and the wall holds it in; the
 * open, flooded vessel and its well are water to the game, and a closed or drained one is not. Own fixture origins. No CC types.
 */
@GameTestHolder("bwrsolid")
@PrefixGameTestTemplate(false)
public final class VesselSolidTests {

    private VesselSolidTests() {
    }

    private static BlockPos origin(int i) {
        return new BlockPos(131000 + 160 * i, 190, 131000);
    }

    private static void check(GameTestHelper h, boolean ok, String what) {
        h.assertTrue(ok, what);
    }

    /** A body the size of a player (0.6 wide; a zombie is 1.95 tall), not added to the world: moved by hand, as a player's own client moves it. */
    private static Entity body(ServerLevel level, double x, double y, double z) {
        var e = EntityType.ZOMBIE.create(level);
        e.setPos(x, y, z);
        return e;
    }

    private static double fall(Entity e, double by) {
        // in steps, as a falling body moves: one long move would only prove the first thing in the way
        for (int i = 0; i < Math.ceil(by / .5); i++) e.move(MoverType.SELF, new Vec3(0, -.5, 0));
        return e.getY();
    }

    // ---------------------------------------------------------------
    // 1. The shell follows the round vessel, at every size
    // ---------------------------------------------------------------

    /** The clear-cell rule from the envelope alone: the four sizes the vessel checks draw (7, 17 and 23 wide, and a rectangular one). */
    @GameTest(template = "empty", templateNamespace = "bwrsolid", timeoutTicks = 100)
    public static void clearCellsAreTheBoxCornersAtEverySize(GameTestHelper h) {
        int[][] sizes = {{7, 7, 10}, {17, 17, 28}, {23, 23, 40}, {11, 17, 20}};
        for (int[] s : sizes) {
            var min = new BlockPos(0, 0, 0);
            var max = new BlockPos(s[0] - 1, s[2] - 1, s[1] - 1);
            var clear = VesselSolid.clearCells(min, max);
            String size = s[0] + "x" + s[1] + "x" + s[2];
            int mid = s[2] / 2;
            // the middle of every side wall, of the roof and of the floor is steel
            check(h, !clear.test(new BlockPos(0, mid, s[1] / 2)), size + ": the west wall's middle is steel");
            check(h, !clear.test(new BlockPos(s[0] - 1, mid, s[1] / 2)), size + ": the east wall's middle is steel");
            check(h, !clear.test(new BlockPos(s[0] / 2, mid, 0)), size + ": the north wall's middle is steel");
            check(h, !clear.test(new BlockPos(s[0] / 2, mid, s[1] - 1)), size + ": the south wall's middle is steel");
            check(h, !clear.test(new BlockPos(s[0] / 2, s[2] - 1, s[1] / 2)), size + ": the crown of the head is steel");
            check(h, !clear.test(new BlockPos(s[0] / 2, 0, s[1] / 2)), size + ": the bottom of the bottom head is steel");
            // the box's upright edges and its roof's and floor's corners are never reached by the round vessel
            check(h, clear.test(new BlockPos(0, mid, 0)), size + ": an upright edge of the box is clear");
            check(h, clear.test(new BlockPos(s[0] - 1, mid, s[1] - 1)), size + ": the opposite edge is clear");
            check(h, clear.test(new BlockPos(0, s[2] - 1, 0)), size + ": the roof's corner is clear");
            check(h, clear.test(new BlockPos(0, 0, s[1] - 1)), size + ": the floor's corner is clear");
            // from 11 wide on the ends of each wall row are clear too (a 7-wide vessel fills its box but for the edges)
            if (s[0] >= 11) {
                check(h, clear.test(new BlockPos(0, mid, 1)), size + ": the end of a wall row is clear");
                check(h, clear.test(new BlockPos(s[0] - 2, mid, s[1] - 1)), size + ": the end of the opposite wall row is clear");
                check(h, clear.test(new BlockPos(1, s[2] - 1, 1)), size + ": the roof's inner corner is clear");
                check(h, clear.test(new BlockPos(1, 0, s[1] - 2)), size + ": the floor's inner corner is clear");
            }
            // an interior cell is never a shell cell
            check(h, !clear.test(new BlockPos(1, mid, 1)), size + ": an interior cell is not a shell cell");
            int clearCells = 0, wall = 0;
            for (int z = 0; z < s[1]; z++) {
                wall++;
                if (clear.test(new BlockPos(0, mid, z))) clearCells++;
            }
            check(h, clearCells >= (s[0] >= 17 ? wall / 2 : 2), size + ": too little of a wall row is clear (" + clearCells + " of " + wall + ")");
        }
        h.succeed();
    }

    /** A formed vessel's blocks: steel where the cylinder is, nothing in the corners; unformed they are cubes again. */
    @GameTest(template = "empty", templateNamespace = "bwrsolid", timeoutTicks = 300)
    public static void formedShellCollidesOnlyWhereTheVesselIs(GameTestHelper h) throws Exception {
        var l = h.getLevel();
        var min = origin(0);
        var be = CompactCoreRegressionTests.build(l, min, 15, 15, 20, false);
        check(h, be.isFormed(), "fixture did not form: " + be.statusLines());
        var corner = min.offset(-1, 5, 0);
        var middle = min.offset(-1, 5, 7);
        var cornerState = l.getBlockState(corner);
        check(h, cornerState.is(BwrBlocks.REACTOR_VESSEL.get()), "wrong fixture");
        check(h, cornerState.getCollisionShape(l, corner).isEmpty() && cornerState.getShape(l, corner).isEmpty(),
                "a wall cell the round vessel never reaches still collides or is picked");
        var shape = l.getBlockState(middle).getCollisionShape(l, middle);
        check(h, !shape.isEmpty(), "the middle of the wall lost its collision");
        // the west wall's steel is the outer 0.46 x 17 = 7.82 blocks from the axis: the outer part of the cell is free
        check(h, shape.min(Direction.Axis.X) >= .45 && shape.max(Direction.Axis.X) == 1.0,
                "the wall's collision does not hug the cylinder: x " + shape.min(Direction.Axis.X) + " .. " + shape.max(Direction.Axis.X));
        // a body walks through the corner cell and is stopped by the steel in the middle cell
        var walker = body(l, corner.getX() - 1.5, corner.getY(), corner.getZ() + .5);
        walker.move(MoverType.SELF, new Vec3(2, 0, 0));
        check(h, walker.getX() > corner.getX() + .4, "the empty corner cell still stops a body: x " + walker.getX());
        var blocked = body(l, middle.getX() - 1.5, middle.getY(), middle.getZ() + .5);
        blocked.move(MoverType.SELF, new Vec3(3, 0, 0));
        check(h, blocked.getX() < middle.getX() + .5, "a body walked through the vessel wall: x " + blocked.getX());
        check(h, blocked.getX() > middle.getX() - .2, "the wall stops a body well short of the drawn steel: x " + blocked.getX());
        // round the corner the wall is inside the box, in air cells: still solid there
        var diagonal = body(l, min.getX() - 1.5, min.getY() + 5, min.getZ() - 1.5);
        for (int i = 0; i < 40; i++) diagonal.move(MoverType.SELF, new Vec3(.25, 0, .25));
        double cx = min.getX() + 7.5, cz = min.getZ() + 7.5;
        double r = Math.hypot(diagonal.getX() - cx, diagonal.getZ() - cz);
        check(h, r > .448 * 17, "a body walked in through the wall on the diagonal: r " + r);
        check(h, r < .46 * 17 + 1.0, "the diagonal wall stops a body far outside the drawn steel: r " + r);
        // unforming gives the cubes back
        l.removeBlock(min.offset(7, 3, -1), false);
        SpargerRegressionTests.validate(be);
        check(h, !be.isFormed(), "a hole in the wall left the vessel formed");
        check(h, cornerState.getCollisionShape(l, corner) == net.minecraft.world.phys.shapes.Shapes.block(), "an unformed vessel block is not a cube");
        h.succeed();
    }

    // ---------------------------------------------------------------
    // 2. A block goes right against the vessel
    // ---------------------------------------------------------------

    private static net.minecraft.world.InteractionResult place(ServerLevel l, ItemStack stack, BlockPos against, Direction face) {
        var player = net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(l);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        var hit = new BlockHitResult(Vec3.atCenterOf(against).relative(face, .5), face, against, false);
        try {
            return stack.useOn(new UseOnContext(l, player, InteractionHand.MAIN_HAND, stack, hit));
        } finally {
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        }
    }

    @GameTest(template = "empty", templateNamespace = "bwrsolid", timeoutTicks = 300)
    public static void blockPlacedInAClearCellKeepsTheReactorFormed(GameTestHelper h) throws Exception {
        var l = h.getLevel();
        var min = origin(1);
        for (int y = 0; y < 8; y++) for (int z = -3; z < 18; z++) l.setBlock(min.offset(-2, y, z), Blocks.AIR.defaultBlockState(), 2);
        var be = CompactCoreRegressionTests.build(l, min, 15, 15, 20, false);
        var root = be.getBlockPos();
        check(h, be.isFormed() && be.structure().releasedShellCells() == 0, "fixture did not form whole: " + be.statusLines());
        check(h, !be.saveWithFullMetadata(l.registryAccess()).contains("ShellHint"), "a vessel as built writes the new key");
        // the player's own wall, one block outside the box; then a block against it, into the box's clear wall cell
        var corner = min.offset(-1, 5, 0);
        var outside = min.offset(-2, 5, 0);
        l.setBlock(outside, Blocks.STONE.defaultBlockState(), 3);
        check(h, VesselSolid.clear(l, corner), "the wall's end cell is not clear");
        var result = place(l, new ItemStack(Items.STONE_BRICKS), outside, Direction.EAST);
        check(h, result.consumesAction() && l.getBlockState(corner).is(Blocks.STONE_BRICKS), "no block went into the clear cell: " + result + " " + l.getBlockState(corner));
        SpargerRegressionTests.validate(be);
        check(h, be.isFormed(), "the reactor unformed when a clear cell took a block: " + be.statusLines());
        check(h, be.structure().releasedShellCells() == 1, "released cells: " + be.structure().releasedShellCells());
        // the same against the vessel's own steel: click the wall cell next to the steel's cell, the block lands in the clear cell beside it
        var steel = min.offset(-1, 6, 5);
        var beside = min.offset(-1, 6, 4);
        check(h, !l.getBlockState(steel).getShape(l, steel).isEmpty() && VesselSolid.clear(l, beside), "fixture: steel at z 5, clear at z 4");
        result = place(l, new ItemStack(Items.STONE_BRICKS), steel, Direction.NORTH);
        check(h, l.getBlockState(beside).is(Blocks.STONE_BRICKS) && l.getBlockState(steel).is(BwrBlocks.REACTOR_VESSEL.get()),
                "a block against the vessel's steel did not land beside it: " + result);
        // a cell with steel in it never gives way
        var middle = min.offset(-1, 5, 7);
        l.setBlock(min.offset(-2, 5, 7), Blocks.STONE.defaultBlockState(), 3);
        place(l, new ItemStack(Items.STONE_BRICKS), min.offset(-2, 5, 7), Direction.EAST);
        check(h, l.getBlockState(middle).is(BwrBlocks.REACTOR_VESSEL.get()), "a block replaced the vessel's wall");
        // nor does the roof with the head off (empty then, but not clear)
        var roof = min.offset(7, 20, 7);
        check(h, be.setVesselState(VesselState.REFUELING) == null, "cold head cannot open");
        check(h, l.getBlockState(roof).getShape(l, roof).isEmpty() && !VesselSolid.clear(l, roof), "the open roof is empty but must not be clear");
        check(h, be.setVesselState(VesselState.SHUTDOWN) == null, "head cannot close");
        SpargerRegressionTests.validate(be);
        check(h, be.isFormed() && be.structure().releasedShellCells() == 2, "after the second block: " + be.statusLines());
        // save and reload: the walk from the controller would call the stone a hole; the saved box says otherwise
        var saved = be.saveWithFullMetadata(l.registryAccess());
        check(h, saved.contains("ShellHint"), "the box of a vessel with released cells is not saved");
        l.removeBlockEntity(root);
        be = (ReactorControllerBlockEntity) BlockEntity.loadStatic(root, l.getBlockState(root), saved, l.registryAccess());
        l.setBlockEntity(be);
        SpargerRegressionTests.validate(be);
        check(h, be.isFormed() && be.structure().releasedShellCells() == 2, "the reloaded reactor did not form: " + be.statusLines());
        // a real hole still unforms it, and says where
        var hole = min.offset(7, 3, -1);
        l.removeBlock(hole, false);
        SpargerRegressionTests.validate(be);
        check(h, !be.isFormed(), "a hole in the steel left the vessel formed");
        l.setBlock(hole, BwrBlocks.REACTOR_VESSEL.get().defaultBlockState(), 3);
        SpargerRegressionTests.validate(be);
        check(h, be.isFormed(), "mending the hole did not form it again: " + be.statusLines());
        // taking the stone out again leaves a hole, as breaking any shell block does; a vessel block back in mends it
        l.removeBlock(corner, false);
        SpargerRegressionTests.validate(be);
        check(h, !be.isFormed(), "an empty clear cell left the vessel formed");
        l.setBlock(corner, BwrBlocks.REACTOR_VESSEL.get().defaultBlockState(), 3);
        SpargerRegressionTests.validate(be);
        check(h, be.isFormed() && be.structure().releasedShellCells() == 1, "the vessel block back in the corner did not form it: " + be.statusLines());
        h.succeed();
    }

    // ---------------------------------------------------------------
    // 3. With the head off, the internals carry you
    // ---------------------------------------------------------------

    @GameTest(template = "empty", templateNamespace = "bwrsolid", timeoutTicks = 300)
    public static void openVesselInternalsCarryABody(GameTestHelper h) throws Exception {
        var l = h.getLevel();
        var min = origin(2);
        var be = CompactCoreRegressionTests.build(l, min, 15, 15, 20, false);
        check(h, be.isFormed(), "fixture did not form: " + be.statusLines());
        check(h, be.setVesselState(VesselState.REFUELING) == null, "cold head cannot open");
        var p = VesselProfile.of(be.vesselEnvelope(), false);
        double bottom = min.getY() - 1, cx = min.getX() + 7.5, cz = min.getZ() + 7.5, top = bottom + 22;
        // 1. the dryer is in: a body dropped in at the middle lands on it, under the flange and above its support ring
        double y = fall(body(l, cx + .3, top + 1, cz + .2), 30);
        check(h, y < bottom + p.flangeFace + .6 && y > bottom + p.up(VesselProfile.IN_DRYER_RING),
                "with the dryer in a body rests at " + (y - bottom) + ", dryer " + p.up(VesselProfile.IN_DRYER_RING) + " .. " + p.flangeFace);
        // 2. the dryer is out: it lands on the separators
        be.internalOut(VesselInternal.DRYER, be.getBlockPos().above(40));
        SpargerRegressionTests.validate(be);
        y = fall(body(l, cx + .3, top + 1, cz + .2), 30);
        double sepTop = bottom + p.up(VesselProfile.IN_SEP_TOP);
        check(h, Math.abs(y - sepTop) < .05, "with the dryer out a body rests at " + (y - bottom) + ", separator tops at " + (sepTop - bottom));
        // 3. both out: it stands on the top guide, well above the bottom head; it does not drop to the bottom
        be.internalOut(VesselInternal.SEPARATOR, be.getBlockPos().above(44));
        SpargerRegressionTests.validate(be);
        var diver = body(l, cx + .3, top + 1, cz + .2);
        y = fall(diver, 30);
        double guide = bottom + p.topGuide();
        check(h, Math.abs(y - guide) < 1e-6, "a body does not stand on the top guide: " + (y - bottom) + ", top guide " + p.topGuide());
        check(h, y > bottom + p.knuckle + 1, "a body dropped to the bottom head: " + (y - bottom));
        check(h, diver.onGround(), "the body on the top guide is not on the ground");
        // the bare box of a player (0.6 x 1.8) set down there has nowhere to go but sideways
        var box = new net.minecraft.world.phys.AABB(cx - .3, guide, cz - .3, cx + .3, guide + 1.8, cz + .3);
        var down = Entity.collideBoundingBox(null, new Vec3(0, -5, 0), box, l, VesselSolid.withCollisions(l, box.expandTowards(0, -5, 0), java.util.List.of()));
        check(h, down.y == 0, "a player-sized box sinks through the top guide by " + down.y);
        // 4. the wall holds it in: walking outward along the top guide ends at the shroud, inside the vessel
        for (int i = 0; i < 80; i++) diver.move(MoverType.SELF, new Vec3(.25, 0, 0));
        check(h, diver.getX() - cx < .448 * 17, "a body walked out through the vessel wall: " + (diver.getX() - cx));
        check(h, diver.getX() - cx > .25 * 17, "a body is stopped in the middle of the top guide: " + (diver.getX() - cx));
        // 5. the annulus beside the shroud: its floor is the shroud support plate, not the bottom head
        var annulus = body(l, cx, bottom + p.topGuide() + 3, cz + (.448 + p.upperShroud) / 2 * 17);
        y = fall(annulus, 30);
        check(h, y > bottom + 1.6, "a body in the annulus dropped under the shroud support plate: " + (y - bottom));
        // 6. unformed, nothing of it is left in the air
        l.removeBlock(min.offset(7, 3, -1), false);
        SpargerRegressionTests.validate(be);
        y = fall(body(l, cx + .3, bottom + 12, cz + .2), 30);
        check(h, y < bottom + 1.01, "an unformed vessel still holds a body up at " + (y - bottom));
        h.succeed();
    }

    /** The smallest and a rectangular vessel: the same stack, at their own proportions. */
    @GameTest(template = "empty", templateNamespace = "bwrsolid", timeoutTicks = 300)
    public static void smallestAndRectangularVesselsCarryABodyToo(GameTestHelper h) throws Exception {
        var l = h.getLevel();
        int[][] interiors = {{5, 5, 8}, {9, 15, 18}, {21, 21, 38}};
        for (int i = 0; i < interiors.length; i++) {
            int[] s = interiors[i];
            var min = origin(3).offset(0, 0, 60 * i);
            var be = CompactCoreRegressionTests.build(l, min, s[0], s[1], s[2], false);
            String size = (s[0] + 2) + "x" + (s[1] + 2) + "x" + (s[2] + 2);
            check(h, be.isFormed(), size + " did not form: " + be.statusLines());
            check(h, be.setVesselState(VesselState.REFUELING) == null, size + ": cold head cannot open");
            be.internalOut(VesselInternal.DRYER, be.getBlockPos().above(60));
            be.internalOut(VesselInternal.SEPARATOR, be.getBlockPos().above(64));
            SpargerRegressionTests.validate(be);
            var p = VesselProfile.of(be.vesselEnvelope(), false);
            double bottom = min.getY() - 1, cx = min.getX() + s[0] / 2.0, cz = min.getZ() + s[1] / 2.0;
            double y = fall(body(l, cx + .1, bottom + s[2] + 3, cz + .1), s[2] + 6);
            check(h, Math.abs(y - bottom - p.topGuide()) < 1e-6, size + ": a body does not stand on the top guide: " + (y - bottom) + ", top guide " + p.topGuide());
            // the wall cell in the middle of each side is steel, the end of each wall row is not
            var middle = min.offset(-1, 3, s[1] / 2 - 1);
            check(h, !l.getBlockState(middle).getCollisionShape(l, middle).isEmpty(), size + ": no steel in the middle of the wall");
            // (a 7-wide vessel fills its box but for the upright edges)
            var end = min.offset(-1, 3, s[0] >= 9 ? 0 : -1);
            check(h, VesselSolid.clear(l, end) && l.getBlockState(end).getCollisionShape(l, end).isEmpty(), size + ": the end of the wall row collides");
            FixtureCleanup.drainAt(l, be.getBlockPos());
        }
        h.succeed();
    }

    // ---------------------------------------------------------------
    // 4. The open, flooded vessel is water
    // ---------------------------------------------------------------

    @GameTest(template = "empty", templateNamespace = "bwrsolid", timeoutTicks = 300)
    public static void openFloodedVesselIsWaterToTheGame(GameTestHelper h) throws Exception {
        var l = h.getLevel();
        var min = origin(6);
        var be = CompactCoreRegressionTests.build(l, min, 15, 15, 20, false);
        check(h, be.isFormed(), "fixture did not form: " + be.statusLines());
        var p = VesselProfile.of(be.vesselEnvelope(), false);
        int bottom = min.getY() - 1;
        double cx = min.getX() + 7.5, cz = min.getZ() + 7.5;
        var vessel = be.core().getPressureVessel();
        double massBefore;
        vessel.setCollapsedLevelIn(PressureVessel.FLANGE_LEVEL_IN - 0.5);
        SpargerRegressionTests.validate(be);
        // over the top guide, in the middle of the vessel
        var inside = BlockPos.containing(cx, bottom + p.topGuide() + 2.5, cz);
        // closed: full of water or not, it is a pressure vessel, not a pool
        check(h, l.getFluidState(inside).isEmpty(), "a closed vessel is water to the game");
        check(h, be.setVesselState(VesselState.REFUELING) == null, "cold head cannot open");
        be.internalOut(VesselInternal.DRYER, be.getBlockPos().above(40));
        be.internalOut(VesselInternal.SEPARATOR, be.getBlockPos().above(44));
        SpargerRegressionTests.validate(be);
        massBefore = vessel.getLiquidMassKg();
        double surface = be.drawnWaterSurfaceY();
        check(h, surface > inside.getY() + 2, "fixture: the drawn surface is over the probe: " + (surface - bottom));
        var fluid = l.getFluidState(inside);
        check(h, fluid.is(FluidTags.WATER) && fluid.isSource(), "the flooded open vessel is not water at " + inside + ": " + fluid);
        check(h, l.getBlockState(inside).isAir(), "a water block was written into the vessel");
        // the cell the surface is in is part full; the one above is dry
        var top = BlockPos.containing(cx, surface - 1e-3, cz);
        check(h, l.getFluidState(top).is(FluidTags.WATER) || surface - top.getY() < .06, "the surface cell is dry: " + (surface - top.getY()));
        check(h, l.getFluidState(top.above()).isEmpty(), "water above the drawn surface");
        check(h, l.getFluidState(top).getHeight(l, top) <= surface - top.getY() + .12, "the water stands higher than it is drawn");
        // outside the wall, in the box's corner, there is none
        check(h, l.getFluidState(min.offset(0, inside.getY() - min.getY(), 0)).isEmpty(), "water outside the vessel wall");
        // a body in it: in water, eyes under, losing air; and it sinks slowly instead of falling
        var pig = EntityType.PIG.create(l);
        pig.setPos(cx, inside.getY(), cz);
        pig.baseTick();
        pig.baseTick();
        check(h, pig.isInWater() && pig.isUnderWater(), "a body in the flooded vessel is not in water: " + pig.isInWater() + " " + pig.isUnderWater());
        check(h, pig.getAirSupply() < pig.getMaxAirSupply(), "a body under the vessel's water loses no air");
        check(h, pig.getFluidTypeHeight(net.neoforged.neoforge.common.NeoForgeMod.WATER_TYPE.value()) > .5, "no water height on the body");
        pig.fallDistance = 12;
        pig.baseTick();
        check(h, pig.fallDistance == 0, "water did not break the fall");
        // a block placed in it is not waterlogged (it would leave a real source behind), and the cell is then the block's own
        var slabAt = inside.above();
        l.setBlock(slabAt.west(), Blocks.STONE.defaultBlockState(), 3);
        var result = place(l, new ItemStack(Items.STONE_SLAB), slabAt.west(), Direction.EAST);
        var slab = l.getBlockState(slabAt);
        check(h, slab.is(Blocks.STONE_SLAB), "fixture: the slab was not placed: " + result + " " + slab);
        check(h, !slab.getValue(BlockStateProperties.WATERLOGGED), "a slab placed in the vessel's water is waterlogged");
        l.destroyBlock(slabAt, false);
        l.destroyBlock(slabAt.west(), false);
        check(h, l.getBlockState(slabAt).isAir() && l.getBlockState(slabAt.west()).isAir(), "breaking a block under the vessel's water left a water block");
        check(h, l.getFluidState(slabAt).is(FluidTags.WATER), "the cell is not water again");
        // the reactor's own water is untouched by all of it
        check(h, vessel.getLiquidMassKg() == massBefore, "the vessel's inventory changed: " + massBefore + " -> " + vessel.getLiquidMassKg());
        // drained below the probe: no water there
        vessel.setCollapsedLevelIn(dev.bwr.core.PhysicalConstants.TAF_ON_INSTRUMENT_SCALE_IN - 40);
        SpargerRegressionTests.validate(be);
        check(h, l.getFluidState(inside).isEmpty(), "a drained vessel is still water over the core");
        // refilled and the head back on: closed again
        vessel.setCollapsedLevelIn(PressureVessel.FLANGE_LEVEL_IN - 0.5);
        be.internalIn(VesselInternal.SEPARATOR);
        be.internalIn(VesselInternal.DRYER);
        check(h, be.setVesselState(VesselState.SHUTDOWN) == null, "head cannot close");
        SpargerRegressionTests.validate(be);
        check(h, l.getFluidState(inside).isEmpty(), "the closed vessel is water again");
        // unloading the controller takes the water with it
        check(h, be.setVesselState(VesselState.REFUELING) == null, "cold head cannot open again");
        SpargerRegressionTests.validate(be);
        check(h, l.getFluidState(inside).is(FluidTags.WATER), "the reopened vessel is not water");
        l.removeBlock(min.offset(7, 3, -1), false);
        SpargerRegressionTests.validate(be);
        check(h, l.getFluidState(inside).isEmpty() && !VesselSolid.wet(l, inside), "an unformed vessel left water behind");
        h.succeed();
    }

    /** The well over the flange: sealed and flooded, its cells are water up to the drawn surface. */
    @GameTest(template = "empty", templateNamespace = "bwrsolid", timeoutTicks = 600)
    public static void floodedWellIsWaterToTheGame(GameTestHelper h) throws Exception {
        var l = h.getLevel();
        var s = new CavitySealTests.Site(l, origin(7), 5, 5, 8);
        try {
            // the wall one block off the box: the seal plate bridges the gap
            s.ring(2, 3, 16);
            s.survey();
            check(h, s.be.setVesselState(VesselState.REFUELING) == null, "cold head cannot open");
            var vessel = s.be.core().getPressureVessel();
            vessel.setCollapsedLevelIn(PressureVessel.FLANGE_LEVEL_IN + 2.0 / PressureVessel.METRES_PER_INCH);
            s.survey();
            double surface = s.be.wellSurfaceLocal();
            var e = s.env();
            double lip = dev.bwr.mod.reactor.VesselWaterGeometry.rim(e);
            check(h, surface > lip + 1, "fixture: the well is not flooded: " + surface + " over a lip at " + lip);
            int bottom = s.bottom();
            double cx = e.min().getX() + e.width() / 2.0, cz = e.min().getZ() + e.depth() / 2.0;
            // over the middle of the open vessel, above the lip: the head's old cells are hidden vessel blocks there
            var over = BlockPos.containing(cx, bottom + lip + .5, cz);
            check(h, l.getFluidState(over).is(FluidTags.WATER), "no water over the flange at " + over + " (surface " + surface + ")");
            // beside the vessel, in the well between the box and the wall
            var beside = new BlockPos(e.min().getX() - 1, (int) Math.floor(bottom + surface - .5), e.min().getZ() + 3);
            check(h, l.getBlockState(beside).isAir() && l.getFluidState(beside).is(FluidTags.WATER), "no water in the well beside the vessel at " + beside);
            // above the surface, and in the wall, none
            check(h, l.getFluidState(BlockPos.containing(cx, bottom + surface + 1.2, cz)).isEmpty(), "water above the well's surface");
            check(h, l.getFluidState(new BlockPos(e.min().getX() - 2, beside.getY(), e.min().getZ() + 3)).isEmpty(), "the well's wall is water");
            // the seal plate is the well's floor: a body in the gap beside the vessel stands on it, and the box corner it
            // crosses is not a free cell at that row (one row up it is)
            double plateTop = bottom + e.cavity().plateTop();
            double rest = fall(body(l, e.min().getX() - .5, plateTop + 1.5, e.min().getZ() + 3.5), 12);
            check(h, Math.abs(rest - plateTop) < 1e-6, "a body in the gap does not stand on the seal plate: " + rest + ", plate top " + plateTop);
            var corner = new BlockPos(e.min().getX(), (int) Math.floor(plateTop - .01), e.min().getZ());
            check(h, !VesselSolid.clear(l, corner) && !l.getBlockState(corner).getCollisionShape(l, corner).isEmpty(),
                    "the box corner the seal plate crosses is an empty, free cell at " + corner);
            rest = fall(body(l, corner.getX() + .5, plateTop + 1.5, corner.getZ() + .5), 12);
            // (a block's shape is cut to eighths of a block, rounded outward)
            check(h, rest > plateTop - 1e-6 && rest < plateTop + .126, "a body at the box corner does not stand on the well floor: " + rest + ", plate top " + plateTop);
            // a hidden vessel cell under the water, removed through the level, leaves air and no water block
            var hidden = BlockPos.containing(cx, e.max().getY(), cz);
            check(h, l.getBlockState(hidden).is(BwrBlocks.REACTOR_VESSEL.get()) && l.getFluidState(hidden).is(FluidTags.WATER),
                    "fixture: no flooded vessel cell at " + hidden + " (surface " + surface + ", top row " + (e.max().getY() - bottom) + ")");
            l.removeBlock(hidden, false);
            check(h, l.getBlockState(hidden).isAir(), "removing a vessel cell under the well's water left " + l.getBlockState(hidden));
            l.setBlock(hidden, BwrBlocks.REACTOR_VESSEL.get().defaultBlockState(), 3);
            var pig = EntityType.PIG.create(l);
            pig.setPos(cx, bottom + lip + .2, cz);
            pig.baseTick();
            check(h, pig.isInWater(), "a body over the flooded flange is not in water");
        } finally {
            s.clear();
        }
        h.succeed();
    }

    // ---------------------------------------------------------------
    // 5. The suppression pool's metered water is water too
    // ---------------------------------------------------------------

    private static void tickPool(ServerLevel l, dev.bwr.mod.suppression.SuppressionPoolBlockEntity pool) {
        dev.bwr.mod.suppression.SuppressionPoolBlockEntity.serverTick(l, pool.getBlockPos(), pool.getBlockState(), pool);
    }

    /** The enclosed tank (9 x 5 x 7 shell, roof on): empty it is air; filled, its cells are water up to the drawn surface. */
    @GameTest(template = "empty", templateNamespace = "bwrsolid", timeoutTicks = 400)
    public static void suppressionTankIsWaterUpToItsSurface(GameTestHelper h) throws Exception {
        var l = h.getLevel();
        var o = origin(8);
        var pool = SuppressionTankRegressionTests.build(l, o);
        var water = pool.pool();
        // empty: air
        water.drainWaterKg(water.getMassKg());
        tickPool(l, pool);
        var low = o.offset(3, 1, 3);
        check(h, pool.isFormed() && water.getLevelFraction() < 1e-9, "fixture: the tank is not formed and empty: " + water.getLevelFraction());
        check(h, l.getFluidState(low).isEmpty() && !VesselSolid.inPoolWater(l, low), "an empty tank is water to the game");
        // half full: the surface is drawn 1.5 blocks over the floor (three rows of water space)
        water.receiveWaterKg(water.getDesignMassKg() / 2, 30);
        tickPool(l, pool);
        double mass = water.getMassKg(), fraction = water.getLevelFraction();
        double surface = o.getY() + 1 + 3 * fraction;
        check(h, fraction > .3 && fraction < .7, "fixture: the tank is not about half full: " + fraction);
        check(h, l.getBlockState(low).isAir() && l.getFluidState(low).is(FluidTags.WATER) && l.getFluidState(low).isSource(),
                "the filled tank's bottom row is not water: " + l.getFluidState(low));
        var over = BlockPos.containing(o.getX() + 3.5, surface + 1.01, o.getZ() + 3.5);
        check(h, l.getFluidState(over).isEmpty(), "water above the tank's drawn surface at " + over + " (surface " + surface + ")");
        check(h, l.getFluidState(o.offset(0, 1, 3)).isEmpty() && l.getFluidState(o.offset(3, 0, 3)).isEmpty(), "the tank's wall or floor is water");
        check(h, l.getFluidState(o.offset(-1, 1, 3)).isEmpty(), "water outside the tank");
        var pig = EntityType.PIG.create(l);
        pig.setPos(low.getX() + .5, low.getY(), low.getZ() + .5);
        pig.baseTick();
        check(h, pig.isInWater(), "a body in the filled tank is not in water");
        // nothing was written, nothing was taken: no water block, the same inventory, and a survey still sees no sources
        SuppressionBasinRegressionTests.validate(pool);
        tickPool(l, pool);
        check(h, pool.isFormed() && l.getBlockState(low).isAir(), "a water block was written into the tank, or it unformed: " + pool.statusLines());
        check(h, Math.abs(water.getMassKg() - mass) < 1e-6, "the inventory changed: " + water.getMassKg() + " from " + mass);
        // a real water source put inside is the player's own block and adds nothing
        var bucket = o.offset(5, 3, 3);
        l.setBlock(bucket, Blocks.WATER.defaultBlockState(), 3);
        SuppressionBasinRegressionTests.validate(pool);
        tickPool(l, pool);
        check(h, Math.abs(water.getMassKg() - mass) < 1e-6, "a water source inside filled the inventory: " + water.getMassKg() + " from " + mass);
        l.setBlock(bucket, Blocks.AIR.defaultBlockState(), 3);
        // drained again: air again
        water.drainWaterKg(water.getMassKg());
        tickPool(l, pool);
        check(h, l.getFluidState(low).isEmpty(), "a drained tank is still water to the game");
        // gone with its controller
        water.receiveWaterKg(water.getDesignMassKg() / 2, 30);
        tickPool(l, pool);
        check(h, l.getFluidState(low).is(FluidTags.WATER), "refilled tank is not water");
        l.removeBlock(pool.getBlockPos(), false);
        check(h, l.getFluidState(low).isEmpty(), "the water outlived the pool's controller");
        h.succeed();
    }

    /** The ring pool: a section of the ring is water, the inner wall and the dry pit are not. */
    @GameTest(template = "empty", templateNamespace = "bwrsolid", timeoutTicks = 400)
    public static void ringPoolSectionIsWaterAndItsPitIsDry(GameTestHelper h) throws Exception {
        var l = h.getLevel();
        var o = origin(9);
        var pool = A63RingPoolTests.buildRing(l, o, false, true);
        check(h, pool.isFormed() && pool.isConcreteBasin(), "ring did not form: " + pool.statusLines());
        var water = pool.pool();
        water.drainWaterKg(water.getMassKg());
        tickPool(l, pool);
        check(h, l.getFluidState(o.offset(2, 2, 2)).isEmpty(), "an empty ring pool is water to the game");
        water.receiveWaterKg(water.getDesignMassKg(), 30);
        tickPool(l, pool);
        check(h, water.getLevelFraction() > .95, "fixture: the ring is not full: " + water.getLevelFraction());
        for (BlockPos cell : new BlockPos[]{o.offset(2, 2, 2), o.offset(12, 3, 7), o.offset(7, 1, 12), o.offset(1, 4, 13)}) {
            check(h, l.getBlockState(cell).isAir() && l.getFluidState(cell).is(FluidTags.WATER), "a ring section is not water at " + cell.subtract(o));
        }
        check(h, l.getFluidState(o.offset(7, 2, 7)).isEmpty() && l.getFluidState(o.offset(5, 1, 5)).isEmpty(), "the dry pit is water");
        check(h, l.getFluidState(o.offset(4, 2, 7)).isEmpty() && l.getFluidState(o.offset(10, 2, 4)).isEmpty(), "the inner wall is water");
        check(h, l.getFluidState(o.offset(2, 6, 2)).isEmpty() && l.getFluidState(o.offset(-1, 2, 2)).isEmpty(), "water over the rim or outside the wall");
        l.removeBlock(pool.getBlockPos(), false);
        h.succeed();
    }
}
