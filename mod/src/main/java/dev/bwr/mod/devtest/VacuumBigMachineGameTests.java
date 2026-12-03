package dev.bwr.mod.devtest;

import dev.bwr.core.offgas.GasMix;
import dev.bwr.core.turbine.SurfaceCondenser;
import dev.bwr.mod.BwrMod;
import dev.bwr.mod.condenser.CondenserBlockEntity;
import dev.bwr.mod.offgas.*;
import dev.bwr.mod.reactor.RpvSteamOutletBlockEntity;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.registry.BwrItems;
import dev.bwr.mod.steam.SteamLineNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The full-size (multiblock) condenser vacuum machines: they form from their item with every flange on the model, break as one, answer for the
 * controller on any block, an old compact unit rebuilds in place, and the chain condenser, vacuum port, air line, CAR pump, air line, off-gas bed
 * works through the real flanges. Namespace {@code bwrvacuum}. No client types here.
 */
@GameTestHolder("bwrvacuum")
@PrefixGameTestTemplate(false)
public final class VacuumBigMachineGameTests {
    private VacuumBigMachineGameTests() {}

    private static void clear(ServerLevel l, BlockPos a, BlockPos b) {
        for (BlockPos p : BlockPos.betweenClosed(a, b))
            if (!l.getBlockState(p).isAir()) l.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
    }

    private static void load(ServerLevel l, BlockPos at) {
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) l.getChunk((at.getX() >> 4) + x, (at.getZ() >> 4) + z);
    }

    private static BlockPos place(ServerLevel l, BigMachineBlock b, BlockPos root, Direction facing) {
        var s = b.controllerState(facing);
        l.setBlock(root, s, 3);
        b.setPlacedBy(l, root, s, null, new ItemStack(b));
        return root;
    }

    private static int cellsOf(ServerLevel l, BigMachineBlock b, BlockPos root, Direction facing) {
        int n = 0;
        for (var c : b.layoutOf().cells) if (l.getBlockState(b.layoutOf().world(root, facing, c)).is(b)) n++;
        return n;
    }

    /** The controller position that puts the flange of role {@code role} on {@code target}. */
    private static BlockPos rootFor(BigMachineBlock b, Direction facing, String role, BlockPos target) {
        var lay = b.layoutOf();
        return target.subtract(lay.portPos(BlockPos.ZERO, facing, lay.port(role)));
    }

    @GameTest(template = "empty", templateNamespace = "bwrvacuum", batch = "vacuumbatch", timeoutTicks = 300)
    public static void fullSizeMachinesFormWithEveryFlangeOnTheModelAndBreakAsOne(GameTestHelper h) {
        var l = h.getLevel();
        BigMachineBlock[] blocks = {BwrBlocks.STEAM_JET_AIR_EJECTOR.get(), BwrBlocks.CAR_PUMP.get(), BwrBlocks.OFF_GAS_HOLDUP_BED.get(), BwrBlocks.FISSION_GAS_STATION.get()};
        int at = 0;
        for (var b : blocks) {
            for (Direction facing : Direction.Plane.HORIZONTAL) {
                var root = new BlockPos(13600 + 40 * at++, 210, 13400);
                load(l, root);
                clear(l, root.offset(-14, -2, -14), root.offset(14, 12, 14));
                place(l, b, root, facing);
                var lay = b.layoutOf();
                h.assertTrue(cellsOf(l, b, root, facing) == lay.count(), b + " " + facing + ": not every cell was placed: " + cellsOf(l, b, root, facing) + " of " + lay.count());
                h.assertTrue(l.getBlockEntity(root) != null && b.controller(l, root, l.getBlockState(root)) == l.getBlockEntity(root), "no controller block entity");
                int withBe = 0;
                for (var c : lay.cells) if (l.getBlockEntity(lay.world(root, facing, c)) != null) withBe++;
                h.assertTrue(withBe == 1, "only the controller may carry a block entity, found " + withBe);
                for (var c : lay.cells) {
                    var p = lay.world(root, facing, c);
                    var s = l.getBlockState(p);
                    h.assertTrue(!s.getShape(l, p).isEmpty(), "an empty collision cell at " + c.local());
                    h.assertTrue(b.controller(l, p, s) == l.getBlockEntity(root), "a cell does not lead back to the controller at " + c.local());
                }
                for (var port : lay.ports) {
                    var p = lay.portPos(root, facing, port);
                    var face = lay.portFace(port, facing);
                    var s = l.getBlockState(p);
                    var shape = s.getShape(l, p);
                    double edge = face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? shape.max(face.getAxis()) : shape.min(face.getAxis());
                    h.assertTrue(Math.abs(edge - (face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 : 0)) < 1e-3,
                            port.role() + " flange cell does not reach its face " + face + ": " + edge);
                    if (port.role().equals("STEAM")) {
                        h.assertTrue(SteamLineNetwork.acceptsLineOn(s, face), "the steam flange does not take a steam line");
                        h.assertTrue(!SteamLineNetwork.acceptsLineOn(s, face.getOpposite()), "steam accepted on the wrong face");
                    } else {
                        h.assertTrue(AirLineNetwork.roleAt(s, face) == AirLineNetwork.Role.valueOf(port.role()), port.role() + " flange role on " + face + ": " + AirLineNetwork.roleAt(s, face));
                        h.assertTrue(AirLineNetwork.roleAt(s, face.getOpposite()) == null, port.role() + " flange also answers on its back face");
                    }
                }
                // breaking any cell but the controller removes all and the loot table drops the item once, from the controller only
                var other = lay.world(root, facing, lay.cells.stream().filter(c -> c.ordinal() != lay.controllerOrdinal()).findFirst().orElseThrow());
                l.removeBlock(other, false);
                h.assertTrue(cellsOf(l, b, root, facing) == 0 && l.getBlockEntity(root) == null, "breaking one cell left " + cellsOf(l, b, root, facing) + " blocks");
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "bwrvacuum", batch = "vacuumbatch", timeoutTicks = 300)
    public static void aCompactUnitRebuildsInPlaceAtFullSizeAndTheItemFormsOnlyWhereThereIsRoom(GameTestHelper h) {
        var l = h.getLevel();
        var root = new BlockPos(13600, 210, 13700);
        load(l, root);
        clear(l, root.offset(-14, -2, -14), root.offset(14, 12, 14));
        var b = BwrBlocks.CAR_PUMP.get();
        l.setBlock(root, b.defaultBlockState().setValue(CarPumpBlock.FACING, Direction.EAST), 3);
        var be = (CarPumpBlockEntity) l.getBlockEntity(root);
        h.assertTrue(be != null && !l.getBlockState(root).getValue(BigMachineBlock.FORMED), "the compact unit is not a compact unit");
        be.setRunning(true);
        // blocked: one cell is taken
        var lay = b.layoutOf();
        var blocker = lay.world(root, Direction.EAST, lay.cells.get(lay.cells.size() - 1));
        l.setBlock(blocker, Blocks.STONE.defaultBlockState(), 3);
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        var stack = new ItemStack(BwrItems.CAR_PUMP.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        var hit = new BlockHitResult(Vec3.atCenterOf(root), Direction.UP, root, false);
        l.getBlockState(root).useItemOn(stack, l, player, InteractionHand.MAIN_HAND, hit);
        h.assertTrue(!l.getBlockState(root).getValue(BigMachineBlock.FORMED) && l.getBlockState(blocker).is(Blocks.STONE), "it formed through a blocked cell");
        h.assertTrue(cellsOf(l, b, root, Direction.EAST) == 1 && stack.getCount() == 1, "a failed rebuild changed the world or used the item");
        l.setBlock(blocker, Blocks.AIR.defaultBlockState(), 3);
        l.getBlockState(root).useItemOn(stack, l, player, InteractionHand.MAIN_HAND, hit);
        var state = l.getBlockState(root);
        h.assertTrue(state.getValue(BigMachineBlock.FORMED) && state.getValue(CarPumpBlock.FACING) == Direction.EAST && b.isController(state), "the compact unit did not rebuild");
        h.assertTrue(cellsOf(l, b, root, Direction.EAST) == lay.count(), "the rebuilt machine is not complete");
        h.assertTrue(l.getBlockEntity(root) == be && be.running() && state.getValue(CarPumpBlock.RUNNING), "the rebuilt machine lost its state");
        h.assertTrue(stack.getCount() == 1, "the rebuild used the item up");
        // the pump's FE comes in on any cell
        var far = lay.world(root, Direction.EAST, lay.cell(lay.count() - 1));
        var cap = l.getCapability(Capabilities.EnergyStorage.BLOCK, far, Direction.UP);
        h.assertTrue(cap != null && cap == be.power(), "a non-controller cell does not offer the controller's energy");
        h.succeed();
    }

    /** Condenser, vacuum port, air line, full-size CAR pump (suction flange), air line, full-size off-gas bed (inlet flange). */
    @GameTest(template = "empty", templateNamespace = "bwrvacuum", batch = "vacuumbatch", timeoutTicks = 600)
    public static void fullSizeCarPumpHogsTheCondenserThroughItsFlangesIntoAFullSizeBed(GameTestHelper h) {
        var l = h.getLevel();
        var croot = new BlockPos(13600, 210, 14000);
        load(l, croot);
        clear(l, croot.offset(-14, -2, -14), croot.offset(40, 16, 14));
        var cb = BwrBlocks.ARABELLE_CONDENSER.get();
        var cs = cb.defaultBlockState();
        l.setBlock(croot, cs, 3);
        cb.setPlacedBy(l, croot, cs, null, new ItemStack(cb));
        var owner = (CondenserBlockEntity) l.getBlockEntity(croot);
        h.assertTrue(owner.ready(), "condenser fixture incomplete");
        BlockPos top = null;
        for (var c : owner.layout().cells) {
            var p = owner.layout().world(croot, Direction.NORTH, c);
            if (top == null || p.getY() > top.getY()) top = p;
        }
        BlockPos port = top.above();
        var vp = BwrBlocks.VACUUM_PORT.get();
        var ps = vp.defaultBlockState().setValue(VacuumPortBlock.FACING, Direction.UP);
        l.setBlock(port, ps, 3);
        vp.setPlacedBy(l, port, ps, null, new ItemStack(vp));
        BlockPos pipe0 = port.above();
        var car = BwrBlocks.CAR_PUMP.get();
        var bed = BwrBlocks.OFF_GAS_HOLDUP_BED.get();
        Direction f = Direction.EAST;
        // suction flange cell sits 4 east of the first pipe, same height; the pump faces east so its discharge faces east too
        BlockPos suctionCell = pipe0.east(9);
        BlockPos carRoot = rootFor(car, f, "CAR_SUCTION", suctionCell);
        h.assertTrue(car.layoutOf().portFace(car.layoutOf().port("CAR_SUCTION"), f) == Direction.WEST, "the suction flange should face the pipe (west)");
        var dischargeCell = car.layoutOf().portPos(carRoot, f, car.layoutOf().port("CAR_DISCHARGE"));
        BlockPos inletCell = dischargeCell.east(3);
        BlockPos bedRoot = rootFor(bed, f, "OFFGAS_INLET", inletCell);
        place(l, car, carRoot, f);
        place(l, bed, bedRoot, f);
        for (int i = 0; i < 9; i++) l.setBlock(pipe0.east(i), BwrBlocks.AIR_LINE.get().stateWithConnections(l, pipe0.east(i)), 3);
        for (int i = 1; i <= 2; i++) l.setBlock(dischargeCell.east(i), BwrBlocks.AIR_LINE.get().stateWithConnections(l, dischargeCell.east(i)), 3);
        var plant = owner.plant();
        GasMix atmosphere = new GasMix();
        atmosphere.airKg = 4500;
        plant.restoreGas(atmosphere);
        var pump = (CarPumpBlockEntity) l.getBlockEntity(carRoot);
        var bedBe = (OffGasBlockEntity) l.getBlockEntity(bedRoot);
        pump.setRunning(true);
        for (int i = 0; i < 20 * 900; i++) {
            plant.tick(.05);
            pump.energy().setStored(pump.energy().getMaxEnergyStored());
            CarPumpBlockEntity.serverTick(l, carRoot, l.getBlockState(carRoot), pump);
        }
        var lay = car.layoutOf();
        var sp = lay.portPos(carRoot, f, lay.port("CAR_SUCTION"));
        h.assertTrue(pump.connected(), "the pump's suction flange does not reach the condenser's vacuum port: ends " + AirLineNetwork.survey(l, sp, Direction.WEST)
                + " cell " + l.getBlockState(sp) + " pipeState " + l.getBlockState(sp.west()) + " port " + l.getBlockState(port) + " ready " + owner.ready() + " at " + sp + " pipe0 " + pipe0);
        h.assertTrue(plant.backpressurePsia() < 3, "hogging through the real flanges did not pull the condenser down: " + plant.backpressurePsia());
        h.assertTrue(pump.dischargingToOffGas() , "the pump's discharge flange does not reach the bed's inlet flange");
        h.assertTrue(bedBe.system().airPassedKg() > 100, "the bed did not receive the pump's air: " + bedBe.system().airPassedKg());
        h.succeed();
    }

    /** The full-size SJAE on a real steam line (the fixture of the compact test): steam into its top flange, suction and discharge on the model's flanges. */
    @GameTest(template = "empty", templateNamespace = "bwrvacuum", batch = "vacuumbatch2", timeoutTicks = 2600)
    public static void fullSizeSjaeOnARealSteamLineRestoresVacuumThroughItsFlanges(GameTestHelper h) {
        var l = h.getLevel();
        var croot = new BlockPos(176, 200, 100);
        load(l, croot);
        clear(l, croot.offset(-14, -2, -14), croot.offset(40, 16, 14));
        var cb = BwrBlocks.ARABELLE_CONDENSER.get();
        var cs = cb.defaultBlockState();
        l.setBlock(croot, cs, 3);
        cb.setPlacedBy(l, croot, cs, null, new ItemStack(cb));
        var owner = (CondenserBlockEntity) l.getBlockEntity(croot);
        h.assertTrue(owner.ready(), "condenser fixture incomplete");
        BlockPos top = null;
        for (var c : owner.layout().cells) {
            var p = owner.layout().world(croot, Direction.NORTH, c);
            if (top == null || p.getY() > top.getY()) top = p;
        }
        BlockPos port = top.above();
        var vp = BwrBlocks.VACUUM_PORT.get();
        var ps = vp.defaultBlockState().setValue(VacuumPortBlock.FACING, Direction.UP);
        l.setBlock(port, ps, 3);
        vp.setPlacedBy(l, port, ps, null, new ItemStack(vp));
        var plant = owner.plant();
        plant.fillCold(500000, false);
        for (int cx = 9; cx <= 12; cx++) for (int cz = 5; cz <= 9; cz++) { l.setChunkForced(cx, cz, true); l.getChunk(cx, cz); }
        var reactor = PumpAssemblyRuntimeCheck.vessel(l);
        reactor.core().initialiseHotShutdown();
        var sj = BwrBlocks.STEAM_JET_AIR_EJECTOR.get();
        Direction f = Direction.EAST;
        BlockPos pipe0 = port.above();
        BlockPos suctionCell = pipe0.east(9);
        BlockPos root = rootFor(sj, f, "SJAE_SUCTION", suctionCell);
        place(l, sj, root, f);
        for (int i = 0; i < 9; i++) l.setBlock(pipe0.east(i), BwrBlocks.AIR_LINE.get().stateWithConnections(l, pipe0.east(i)), 3);
        var lay = sj.layoutOf();
        var steamCell = lay.portPos(root, f, lay.port("STEAM"));
        BlockPos inlet = steamCell.above(), np = new BlockPos(164, 201, 127);
        h.assertTrue(lay.portFace(lay.port("STEAM"), f) == Direction.UP, "the steam flange should face up");
        for (BlockPos p : BlockPos.betweenClosed(new BlockPos(164, 201, 126), new BlockPos(164, inlet.getY(), 126))) l.setBlock(p, BwrBlocks.PRESSURISED_TUBE.get().stateWithConnections(l, p), 3);
        for (BlockPos p : BlockPos.betweenClosed(new BlockPos(164, inlet.getY(), 126), new BlockPos(inlet.getX(), inlet.getY(), 126))) l.setBlock(p, BwrBlocks.PRESSURISED_TUBE.get().stateWithConnections(l, p), 3);
        for (BlockPos p : BlockPos.betweenClosed(new BlockPos(inlet.getX(), inlet.getY(), 126), inlet)) l.setBlock(p, BwrBlocks.PRESSURISED_TUBE.get().stateWithConnections(l, p), 3);
        var sjae = (SjaeBlockEntity) l.getBlockEntity(root);
        GasMix start = new GasMix();
        start.airKg = 60;
        plant.restoreGas(start);
        var core = reactor.core();
        int[] t = {0};
        h.onEachTick(() -> {
            int n = t[0]++;
            if (n < 1500 && n != 100 && l.getBlockEntity(np) instanceof RpvSteamOutletBlockEntity nz) nz.flowKgPerS(core.getPressurePsig());
            if (n >= 100) for (int i = 0; i < 19; i++) {
                plant.tick(.05);
                SjaeBlockEntity.serverTick(l, root, l.getBlockState(root), sjae);
            }
            if (n == 100) {
                l.setBlock(np, BwrBlocks.RPV_STEAM_OUTLET.get().defaultBlockState(), 3);
                var nozzle = (RpvSteamOutletBlockEntity) l.getBlockEntity(np);
                nozzle.noteController(reactor.getBlockPos());
                nozzle.setPosition(1);
                nozzle.refreshAttachment(l);
                nozzle.refreshLine(l);
            }
            if (n == 1000) {
                h.assertTrue(sjae.connected(), "the ejector's suction flange does not reach the vacuum port");
                h.assertTrue(sjae.motivePsig() > 50 && sjae.motiveKgPerS() > 0.1, "no motive steam through the top flange: psig " + sjae.motivePsig() + " kg/s " + sjae.motiveKgPerS());
                h.assertTrue(plant.gas.airKg < 45, "the full-size ejector did not pull the air down: " + plant.gas.airKg);
                h.succeed();
            }
        });
    }
}
