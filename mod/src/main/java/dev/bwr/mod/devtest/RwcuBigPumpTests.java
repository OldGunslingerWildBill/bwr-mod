package dev.bwr.mod.devtest;

import dev.bwr.core.chemistry.CoolantChemistry;
import dev.bwr.mod.eccs.AssemblyPort;
import dev.bwr.mod.offgas.BigMachineBlock;
import dev.bwr.mod.reactor.RpvWaterInjectionPortBlock;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.registry.BwrItems;
import dev.bwr.mod.rwcu.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The full-size RWCU pump (a 2 x 5 x 2 multiblock on the old block id): it forms with both flanges on the model and breaks as one, an old compact pump
 * rebuilds in place and keeps its state, any block answers for the controller (FE, redstone, the screen), and the whole cleanup loop runs through its real flanges.
 * Namespace {@code bwrrwcu}. No client types here.
 */
@GameTestHolder("bwrrwcu") @PrefixGameTestTemplate(false)
public final class RwcuBigPumpTests {
    private RwcuBigPumpTests() {}

    private static void clear(ServerLevel l, BlockPos a, BlockPos b) {
        for (BlockPos p : BlockPos.betweenClosed(a, b))
            if (!l.getBlockState(p).isAir()) l.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
    }

    private static void load(ServerLevel l, BlockPos at) {
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) l.getChunk((at.getX() >> 4) + x, (at.getZ() >> 4) + z);
    }

    private static int cellsOf(ServerLevel l, RwcuPumpBlock b, BlockPos root, Direction facing) {
        int n = 0;
        for (var c : b.layoutOf().cells) if (l.getBlockState(b.layoutOf().world(root, facing, c)).is(b)) n++;
        return n;
    }

    static BlockPos placeBig(ServerLevel l, BlockPos root, Direction facing) {
        var b = BwrBlocks.RWCU_PUMP.get();
        var s = b.controllerState(facing);
        l.setBlock(root, s, 3);
        b.setPlacedBy(l, root, s, null, new ItemStack(b));
        return root;
    }

    private static void pipe(ServerLevel l, BlockPos p) {
        l.setBlock(p, BwrBlocks.HIGH_PRESSURE_WATER_PIPE.get().stateWithConnections(l, p), 3);
    }

    // ---------------------------------------------------------------------------------------------------- forming

    @GameTest(template = "empty", templateNamespace = "bwrrwcu", timeoutTicks = 300)
    public static void theFullSizePumpFormsWithBothFlangesOnTheModelAndBreaksAsOne(GameTestHelper h) {
        var l = h.getLevel();
        var b = BwrBlocks.RWCU_PUMP.get();
        int at = 0;
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            var root = new BlockPos(150_000 + 40 * at++, 210, 150_000);
            load(l, root);
            clear(l, root.offset(-10, -2, -10), root.offset(10, 6, 10));
            placeBig(l, root, facing);
            var lay = b.layoutOf();
            h.assertTrue(lay.size.getX() == 2 && lay.size.getY() == 2 && lay.size.getZ() == 5, "the layout is not 2 x 2 x 5: " + lay.size);
            h.assertTrue(cellsOf(l, b, root, facing) == lay.count(), facing + ": not every cell was placed: " + cellsOf(l, b, root, facing) + " of " + lay.count());
            int withBe = 0;
            for (var c : lay.cells) if (l.getBlockEntity(lay.world(root, facing, c)) != null) withBe++;
            h.assertTrue(withBe == 1 && l.getBlockEntity(root) instanceof RwcuPumpBlockEntity, "only the controller may carry a block entity, found " + withBe);
            for (var c : lay.cells) {
                var p = lay.world(root, facing, c);
                var s = l.getBlockState(p);
                h.assertTrue(!s.getShape(l, p).isEmpty() && b.controller(l, p, s) == l.getBlockEntity(root), "a cell does not lead back to the controller at " + c.local());
            }
            var suction = lay.port("PUMP_SUCTION");
            var discharge = lay.port("PUMP_DISCHARGE");
            var sp = lay.portPos(root, facing, suction);
            var dp = lay.portPos(root, facing, discharge);
            h.assertTrue(lay.portFace(suction, facing) == facing.getOpposite() && lay.portFace(discharge, facing) == facing, "the flanges are not on the back and the front");
            h.assertTrue(dp.getY() == sp.getY() + 1, "the discharge is not one block above the suction");
            for (var port : lay.ports) {
                var p = lay.portPos(root, facing, port);
                var face = lay.portFace(port, facing);
                var s = l.getBlockState(p);
                var shape = s.getShape(l, p);
                double edge = face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? shape.max(face.getAxis()) : shape.min(face.getAxis());
                h.assertTrue(Math.abs(edge - (face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 : 0)) < 1e-3, port.role() + " flange cell does not reach its face: " + edge);
                var want = port.role().equals("PUMP_DISCHARGE") ? AssemblyPort.WATER_DISCHARGE : AssemblyPort.WATER_SUCTION;
                h.assertTrue(b.portAt(s, face) == want && b.portAt(s, face.getOpposite()) == null, port.role() + " flange role is wrong on " + face);
                h.assertTrue(dev.bwr.mod.water.WaterLineNetwork.acceptsLineOn(s, face) && !dev.bwr.mod.water.WaterLineNetwork.acceptsLineOn(s, face.getOpposite()), "a water line is not accepted on exactly the flange face");
            }
            // a pipe at each flange connects to it
            var pipeS = sp.relative(facing.getOpposite());
            var pipeD = dp.relative(facing);
            pipe(l, pipeS);
            pipe(l, pipeD);
            h.assertTrue(l.getBlockState(pipeS).getValue(net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION.get(facing)), "the suction pipe does not connect to the flange");
            h.assertTrue(l.getBlockState(pipeD).getValue(net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION.get(facing.getOpposite())), "the discharge pipe does not connect to the flange");
            var other = lay.world(root, facing, lay.cells.stream().filter(c -> c.ordinal() != lay.controllerOrdinal()).findFirst().orElseThrow());
            l.removeBlock(other, false);
            h.assertTrue(cellsOf(l, b, root, facing) == 0 && l.getBlockEntity(root) == null, "breaking one cell left " + cellsOf(l, b, root, facing) + " blocks");
        }
        h.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "bwrrwcu", timeoutTicks = 300)
    public static void anOldCompactPumpRebuildsAtFullSizeInPlaceAndKeepsItsState(GameTestHelper h) {
        var l = h.getLevel();
        var root = new BlockPos(150_200, 210, 150_200);
        load(l, root);
        clear(l, root.offset(-10, -2, -10), root.offset(10, 6, 10));
        var b = BwrBlocks.RWCU_PUMP.get();
        // exactly the state an old world has: no formed, cell or running property saved
        l.setBlock(root, b.defaultBlockState().setValue(RwcuUnitBlock.FACING, Direction.EAST), 3);
        var old = l.getBlockState(root);
        h.assertTrue(!old.getValue(BigMachineBlock.FORMED) && !old.getValue(RwcuPumpBlock.RUNNING) && old.getValue(RwcuPumpBlock.CELL) == 0, "the default state is not the old compact pump");
        var be = (RwcuPumpBlockEntity) l.getBlockEntity(root);
        be.setSpeedDemandFraction(0.6);
        be.setRunning(true);
        h.assertTrue(b.roleAt(old, Direction.EAST) == RwcuUnitBlock.Role.PUMP_DISCHARGE && b.roleAt(old, Direction.WEST) == RwcuUnitBlock.Role.PUMP_SUCTION
                && b.portAt(old, Direction.EAST) == AssemblyPort.WATER_DISCHARGE, "the compact pump's flanges moved");
        var lay = b.layoutOf();
        var blocker = lay.world(root, Direction.EAST, lay.cells.get(lay.cells.size() - 1));
        l.setBlock(blocker, Blocks.STONE.defaultBlockState(), 3);
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        var stack = new ItemStack(BwrItems.RWCU_PUMP.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        var hit = new BlockHitResult(Vec3.atCenterOf(root), Direction.UP, root, false);
        l.getBlockState(root).useItemOn(stack, l, player, InteractionHand.MAIN_HAND, hit);
        h.assertTrue(!l.getBlockState(root).getValue(BigMachineBlock.FORMED) && l.getBlockState(blocker).is(Blocks.STONE) && cellsOf(l, b, root, Direction.EAST) == 1,
                "a blocked rebuild changed the world");
        l.setBlock(blocker, Blocks.AIR.defaultBlockState(), 3);
        l.getBlockState(root).useItemOn(stack, l, player, InteractionHand.MAIN_HAND, hit);
        var state = l.getBlockState(root);
        h.assertTrue(state.getValue(BigMachineBlock.FORMED) && state.getValue(RwcuUnitBlock.FACING) == Direction.EAST && b.isController(state), "the compact pump did not rebuild");
        h.assertTrue(cellsOf(l, b, root, Direction.EAST) == lay.count(), "the rebuilt pump is not complete");
        h.assertTrue(l.getBlockEntity(root) == be && be.pump().getSpeedDemandFraction() > 0.59 && stack.getCount() == 1, "the rebuilt pump lost its state or used the item up");
        h.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "bwrrwcu", timeoutTicks = 300)
    public static void anyBlockOfTheFullSizePumpTakesPowerAnswersTheScreenAndStartsOnRedstone(GameTestHelper h) {
        var l = h.getLevel();
        var root = new BlockPos(150_400, 210, 150_400);
        load(l, root);
        clear(l, root.offset(-10, -2, -10), root.offset(10, 6, 10));
        var b = BwrBlocks.RWCU_PUMP.get();
        placeBig(l, root, Direction.SOUTH);
        var be = (RwcuPumpBlockEntity) l.getBlockEntity(root);
        var lay = b.layoutOf();
        for (var c : lay.cells) {
            var p = lay.world(root, Direction.SOUTH, c);
            for (var side : new Direction[]{Direction.UP, Direction.NORTH, Direction.WEST}) {
                var cap = l.getCapability(Capabilities.EnergyStorage.BLOCK, p, side);
                h.assertTrue(cap == be.energy(), "cell " + c.local() + " does not offer the controller's energy on " + side);
            }
            h.assertTrue(dev.bwr.mod.signal.DeviceResolver.resolve(l, p) == be, "cell " + c.local() + " does not resolve to the controller");
        }
        // redstone against the farthest cell starts it (no panel or computer has the control), and removing it stops it
        var far = lay.world(root, Direction.SOUTH, lay.cell(lay.count() - 1));
        h.assertTrue(!be.isRunning(), "running before it was told to");
        BlockPos power = null;
        for (var d : Direction.values()) {
            var q = far.relative(d);
            if (l.getBlockState(q).isAir()) { power = q; break; }
        }
        l.setBlock(power, Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
        h.assertTrue(be.isRunning(), "a redstone signal on a non-controller cell did not start the pump");
        be.pump(); // keep the reference alive
        l.setBlock(power, Blocks.AIR.defaultBlockState(), 3);
        h.assertTrue(!be.isRunning(), "removing the signal did not stop the pump");
        // the panel taking the control makes redstone irrelevant
        be.setPanelControlled(true);
        l.setBlock(power, Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
        h.assertTrue(!be.isRunning(), "redstone overrode the panel");
        l.setBlock(power, Blocks.AIR.defaultBlockState(), 3);
        // the running lamp follows the pump
        be.setPanelControlled(false);
        be.setRunning(true);
        RwcuPumpBlockEntity.serverTick(l, root, l.getBlockState(root), be);
        h.assertTrue(l.getBlockState(root).getValue(RwcuPumpBlock.RUNNING), "the model's running lamp did not come on");
        be.setRunning(false);
        RwcuPumpBlockEntity.serverTick(l, root, l.getBlockState(root), be);
        h.assertTrue(!l.getBlockState(root).getValue(RwcuPumpBlock.RUNNING), "the model's running lamp did not go out");
        h.succeed();
    }

    // ---------------------------------------------------------------------------------------------------- the loop

    /**
     * The skid of {@link RwcuTests}, with the full-size pump: vessel outlet -> pipe -> valve -> pipe -> pump suction flange; the discharge flange (one block up)
     * -> regenerative exchanger -> cooler -> pipe -> nanofilter; the return over the top to the exchanger's cold side and on to a feedwater port.
     */
    static RwcuTests.Skid bigSkid(ServerLevel l, int x0) throws Exception {
        var s = new RwcuTests.Skid();
        s.l = l;
        s.min = new BlockPos(x0, 190, x0);
        for (int x = -2; x <= 10; x++) for (int y = 0; y <= 12; y++) for (int z = -20; z <= -2; z++) {
            var cell = s.at(x, y, z);
            if (!l.getBlockState(cell).isAir()) l.removeBlock(cell, false);
        }
        l.removeBlock(s.at(-1, 3, 4), false);
        s.be = CompactCoreRegressionTests.build(l, s.min, 9, 9, 12, false);
        int y = 6;
        s.port = s.at(5, y, -1);
        l.setBlock(s.port, BwrBlocks.RECIRCULATION_OUTLET.get().defaultBlockState().setValue(RpvWaterInjectionPortBlock.FACING, Direction.NORTH), 3);
        s.feed = s.at(2, y, -1);
        l.setBlock(s.feed, BwrBlocks.RPV_WATER_INJECTION_PORT.get().defaultBlockState().setValue(RpvWaterInjectionPortBlock.FACING, Direction.NORTH), 3);
        s.suctionPipe = s.at(5, y, -2);
        pipe(l, s.suctionPipe);
        s.suctionValve = WaterValveTests.valveAt(l, s.at(5, y, -3), Direction.NORTH);
        WaterValveTests.power(s.suctionValve, dev.bwr.mod.water.MotorOperatedWaterValveBlockEntity.ENERGY_CAPACITY_FE);
        s.suctionValve.setTarget(1.0);
        WaterValveTests.pass(l, s.suctionValve, 400);
        pipe(l, s.at(5, y, -4));
        // the pump faces north: its suction flange cell is (5, y, -5), the machine runs north from there, the discharge flange cell is (5, y + 1, -9)
        var pump = BwrBlocks.RWCU_PUMP.get();
        var lay = pump.layoutOf();
        BlockPos root = s.at(5, y, -5).subtract(lay.portPos(BlockPos.ZERO, Direction.NORTH, lay.port("PUMP_SUCTION")));
        placeBig(l, root, Direction.NORTH);
        s.pumpPos = root;
        int Y = y + 1;
        l.setBlock(s.at(5, Y, -10), BwrBlocks.RWCU_REGENERATIVE_HEAT_EXCHANGER.get().defaultBlockState().setValue(RwcuUnitBlock.FACING, Direction.SOUTH), 3);
        l.setBlock(s.at(5, Y, -11), BwrBlocks.RWCU_NONREGENERATIVE_HEAT_EXCHANGER.get().defaultBlockState().setValue(RwcuUnitBlock.FACING, Direction.SOUTH), 3);
        pipe(l, s.at(5, Y, -12));
        // the reject path off the tee: a pipe, a valve (closed until a test or the picture opens it) and a Condensate Storage Tank
        pipe(l, s.at(4, Y, -12));
        s.rejectValve = WaterValveTests.valveAt(l, s.at(3, Y, -12), Direction.WEST);
        l.setBlock(s.at(2, Y, -12), BwrBlocks.CONDENSATE_STORAGE_TANK.get().defaultBlockState(), 3);
        s.cst = (dev.bwr.mod.eccs.CondensateStorageTankBlockEntity) l.getBlockEntity(s.at(2, Y, -12));
        l.setBlock(s.at(5, Y, -13), BwrBlocks.RWCU_FILTER_DEMINERALIZER.get().defaultBlockState().setValue(RwcuUnitBlock.FACING, Direction.SOUTH), 3);
        for (var p : new int[][]{{5, 0, -14}, {6, 0, -14}, {6, 1, -14}, {6, 1, -13}, {6, 1, -12}, {6, 1, -11}, {6, 1, -10}, {6, 0, -10}}) pipe(l, s.at(p[0], Y + p[1], p[2]));
        for (var p : new int[][]{{4, Y, -10}, {3, Y, -10}, {2, Y, -10}}) pipe(l, s.at(p[0], p[1], p[2]));
        for (int z = -9; z <= -3; z++) pipe(l, s.at(2, Y + 1, z));
        pipe(l, s.at(2, Y + 1, -10));
        pipe(l, s.at(2, Y + 1, -2));
        pipe(l, s.at(2, Y, -2));
        pipe(l, s.at(2, y, -2));
        s.pump = (RwcuPumpBlockEntity) l.getBlockEntity(root);
        s.regen = (RwcuRegenBlockEntity) l.getBlockEntity(s.at(5, Y, -10));
        s.cooler = (RwcuCoolerBlockEntity) l.getBlockEntity(s.at(5, Y, -11));
        s.demin = (RwcuDeminBlockEntity) l.getBlockEntity(s.at(5, Y, -13));
        SpargerRegressionTests.validate(s.be);
        ReactorTick.tick(s.be);
        return s;
    }

    private static final class ReactorTick {
        static void tick(dev.bwr.mod.reactor.ReactorControllerBlockEntity be) {
            dev.bwr.mod.reactor.ReactorControllerBlockEntity.serverTick(be.getLevel(), be.getBlockPos(), be.getBlockState(), be);
        }
    }

    @GameTest(template = "empty", templateNamespace = "bwrrwcu", timeoutTicks = 4000)
    public static void theFullSizePumpRunsTheWholeCleanupLoopThroughItsRealFlanges(GameTestHelper h) throws Exception {
        var s = bigSkid(h.getLevel(), 152_000);
        var c = s.core().getChemistry();
        c.addIons(Math.max(0, CoolantChemistry.ionicGramsFor(3.0, s.core().getLiquidMassKg()) - c.getIonicG()));
        double before = s.core().getConductivityUsPerCm();
        s.tick(200);
        h.assertTrue(s.pump.getFlowKgPerS() == 0, "nothing starts it: no flow without a start command");
        s.start();
        s.tick(1200);
        h.assertTrue(s.pump.circuitValid(), "the circuit through the full-size pump's flanges is not complete: " + s.pump.connectionStatus());
        h.assertTrue(s.pump.getFlowKgPerS() > 20, "the pump moves reactor water: " + s.pump.getFlowKgPerS() + " (" + s.pump.connectionStatus() + ")");
        h.assertTrue(s.core().getConductivityUsPerCm() < before - 0.02, "running, it removes impurity: " + before + " -> " + s.core().getConductivityUsPerCm());
        h.assertTrue(s.demin.bed().ionLoadG() > 0.1, "into the nanofilter element");
        // a valve closed on the suction line throttles it like any other pump: the loop stops moving water
        s.suctionValve.setTarget(0.0);
        WaterValveTests.power(s.suctionValve, dev.bwr.mod.water.MotorOperatedWaterValveBlockEntity.ENERGY_CAPACITY_FE);
        WaterValveTests.pass(s.l, s.suctionValve, 400);
        s.tick(200);
        h.assertTrue(s.pump.getFlowKgPerS() < 1, "a closed suction valve did not stop the flow: " + s.pump.getFlowKgPerS());
        h.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "bwrrwcu", timeoutTicks = 600)
    public static void aCrossedLineAtTheFullSizePumpIsNotACircuit(GameTestHelper h) throws Exception {
        var s = bigSkid(h.getLevel(), 152_400);
        // break the process line between the pump's discharge flange and the exchanger: the circuit is invalid, nothing moves
        var lay = BwrBlocks.RWCU_PUMP.get().layoutOf();
        var discharge = lay.portPos(s.pumpPos, Direction.NORTH, lay.port("PUMP_DISCHARGE"));
        s.l.removeBlock(discharge.north(), false);
        pipe(s.l, discharge.north());
        s.start();
        s.tick(100);
        h.assertTrue(!s.pump.circuitValid() && s.pump.getFlowKgPerS() == 0, "a pipe where the exchanger should be is a circuit: " + s.pump.connectionStatus());
        h.succeed();
    }
}
