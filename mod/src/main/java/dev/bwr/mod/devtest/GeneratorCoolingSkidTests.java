package dev.bwr.mod.devtest;

import dev.bwr.core.turbine.TurbineAux;
import dev.bwr.mod.power.GeneratorCoolingSkidBlock;
import dev.bwr.mod.power.TurbineAuxBlock;
import dev.bwr.mod.power.TurbineAuxBlockEntity;
import dev.bwr.mod.power.TurbineAuxTrain;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.registry.BwrItems;
import dev.bwr.mod.water.ThermalWater;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The Generator Cooling Skid at full size (TURBINE-AUX.md, <i>The full-size Generator Cooling Skid</i>): 5 wide, 3 deep and 2 high against the
 * free end of the generator. It cools the winding as the one-block skid did, every one of its cells answers for it, breaking any cell gives
 * the hydrogen back as cylinders, and the one-block skid of an old save loads, works and is rebuilt in place. Namespace {@code bwraux}, on
 * the generator fixture of {@link TurbineAuxTests}.
 */
@GameTestHolder("bwraux")
@PrefixGameTestTemplate(false)
public final class GeneratorCoolingSkidTests {
    private GeneratorCoolingSkidTests() {}

    @FunctionalInterface
    private interface Body {
        void run(TurbineAuxTests.Fx f) throws Exception;
    }

    private static void run(GameTestHelper h, int x, Body body) {
        var l = h.getLevel();
        var root = new BlockPos(x, 245, 78000);
        EntityLookupProbe.runWhenLive(h, TurbineAuxTests.Fx.bounds(root), () -> {
            long time = l.getGameTime();
            TurbineAuxTests.Fx f = null;
            try {
                f = new TurbineAuxTests.Fx(l, root);
                body.run(f);
                h.succeed();
            } finally {
                if (f != null) f.finish(time);
                else ((net.minecraft.world.level.storage.ServerLevelData) l.getLevelData()).setGameTime(time);
            }
        });
    }

    private static GeneratorCoolingSkidBlock big() { return (GeneratorCoolingSkidBlock) BwrBlocks.GENERATOR_COOLING_SKID.get(); }

    /**
     * The controller cell of a skid across the free (east) end of the fixture's generator, its back row against the end face and its pipe
     * chase under the shaft end: the generator is 5 wide (z -2 to 2) and ends at x 4, so the skid fills x 5 to 7, z -2 to 2.
     */
    private static BlockPos endRoot(TurbineAuxTests.Fx f) { return f.root.offset(5, 0, -1); }

    private static int formedCells(TurbineAuxTests.Fx f, BlockPos root) {
        int n = 0;
        for (var p : big().cells(root, f.l.getBlockState(root))) {
            var s = f.l.getBlockState(p);
            if (s.is(big()) && s.getValue(GeneratorCoolingSkidBlock.FORMED)) n++;
        }
        return n;
    }

    private static java.util.List<net.minecraft.world.entity.item.ItemEntity> drops(TurbineAuxTests.Fx f, BlockPos root, net.minecraft.world.item.Item item) {
        return f.l.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(root).inflate(6), e -> e.getItem().is(item));
    }

    @GameTest(template = "empty", templateNamespace = "bwraux", timeoutTicks = 200)
    public static void theFullSizeSkidAgainstTheGeneratorEndCoolsTheWindingAndEveryCellAnswers(GameTestHelper h) {
        run(h, 83300, f -> {
            var root = endRoot(f);
            h.assertTrue(big().build(f.l, root, Direction.EAST), "the skid fits across the generator end");
            var rs = f.l.getBlockState(root);
            var cells = big().cells(root, rs);
            h.assertTrue(cells.size() == 28 && formedCells(f, root) == 28, "28 formed cells: " + formedCells(f, root));
            int entities = 0;
            for (var p : cells) if (f.l.getBlockEntity(p) != null) entities++;
            var skid = (TurbineAuxBlockEntity) f.l.getBlockEntity(root);
            h.assertTrue(entities == 1 && skid != null && big().isController(rs), "one block entity, in the controller cell: " + entities);
            // It fills x 5 to 7, z -2 to 2, two high, and leaves the pipe chase under the shaft end free (where the shaft pump's suction comes up).
            for (var p : cells) {
                var o = p.subtract(f.root);
                h.assertTrue(o.getX() >= 5 && o.getX() <= 7 && o.getZ() >= -2 && o.getZ() <= 2 && o.getY() >= 0 && o.getY() <= 1, "a cell outside the footprint: " + o);
            }
            for (int y = 0; y <= 2; y++) h.assertTrue(f.l.getBlockState(f.root.offset(5, y, 0)).isAir(), "the pipe chase under the shaft end is free at y " + y);
            h.assertTrue(f.shaftPumpAt().equals(f.root.offset(5, 2, 0)), "and the shaft end is right above it: " + f.shaftPumpAt());
            var pump = f.shaftPump();
            h.assertTrue(pump.module() == f.gen, "the Shaft-Driven Main Oil Pump still bolts on the shaft end over the skid");
            // Off again: this test runs the generator's cooling alone, with no oil system on the train.
            f.l.removeBlock(f.shaftPumpAt(), false);
            // Against the generator: attached, as the train detection finds the one-block skid.
            h.assertTrue(skid.module() == f.gen && f.gen.genCoolingSkids().size() == 1 && f.gen.genCoolingSkids().get(0) == skid, "the skid is the generator's");

            // Hydrogen Cylinders on any cell: four on four different cells fill it, a fifth is kept.
            var player = h.makeMockPlayer(GameType.SURVIVAL);
            var stack = new ItemStack(BwrItems.HYDROGEN_CYLINDER.get(), 5);
            BlockPos[] aim = {f.root.offset(7, 0, -2), f.root.offset(6, 1, 2), f.root.offset(5, 1, 1), f.root.offset(7, 1, 0), root};
            for (var p : aim) {
                h.assertTrue(f.l.getBlockState(p).is(big()), "a cell of the skid: " + p.subtract(f.root));
                f.l.getBlockState(p).useItemOn(stack, f.l, player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(p), Direction.UP, p, false));
            }
            h.assertTrue(skid.h2Kg() == 20 && stack.getCount() == 1, "four cylinders on four cells fill 20 kg and the fifth is kept: " + skid.h2Kg() + " kg, " + stack.getCount() + " left");

            // Every cell answers for it: the signal and computer lookup, and FE on any face but the two flange faces.
            for (var p : cells) h.assertTrue(dev.bwr.mod.signal.DeviceResolver.resolve(f.l, p) == skid, "cell " + p.subtract(f.root) + " is the skid for panels and computers");
            var coldCell = big().coldInPos(root, rs);
            var hotCell = big().hotOutPos(root, rs);
            Direction flange = big().coldInFace(rs);
            h.assertTrue(coldCell.equals(f.root.offset(5, 0, 2)) && hotCell.equals(f.root.offset(7, 0, 2)) && flange == Direction.SOUTH && big().hotOutFace(rs) == Direction.SOUTH,
                    "the flanges are on the left end: cold in on the back cell, warmed out on the front cell: " + coldCell.subtract(f.root) + " " + hotCell.subtract(f.root) + " " + flange);
            int feFaces = 0;
            for (var p : cells)
                for (Direction d : Direction.values()) {
                    var fe = f.l.getCapability(Capabilities.EnergyStorage.BLOCK, p, d);
                    boolean flangeFace = d == flange && (p.equals(coldCell) || p.equals(hotCell));
                    h.assertTrue(flangeFace == (fe == null), "FE on " + d + " of " + p.subtract(f.root) + ": " + (fe != null));
                    if (fe != null) feFaces++;
                    var water = f.l.getCapability(Capabilities.FluidHandler.BLOCK, p, d);
                    h.assertTrue(flangeFace == (water != null), "cooling water on " + d + " of " + p.subtract(f.root) + ": " + (water != null));
                }
            h.assertTrue(feFaces == 28 * 6 - 2, "FE faces: " + feFaces);
            var bus = f.l.getCapability(Capabilities.EnergyStorage.BLOCK, f.root.offset(7, 1, -2), Direction.UP);
            int took = bus.receiveEnergy(40_000, false);
            h.assertTrue(took == 40_000 && skid.acFe() == 40_000, "FE put in on a far cell is on the skid's bus: " + skid.acFe());

            // Cooling water: a pipe on each flange meets it exactly; cold goes in at the back cell, the warmed water leaves the front cell
            // through its pipe into the cold flange of a Main Oil Tank that stands clear of the train.
            var pipes = BwrBlocks.HIGH_PRESSURE_WATER_PIPE.get();
            var inPipe = coldCell.relative(flange);
            BlockPos[] out = {hotCell.relative(flange), hotCell.relative(flange, 2)};
            for (var p : new BlockPos[] {inPipe, out[0], out[1]}) f.l.setBlock(p, pipes.defaultBlockState(), 3);
            var sink = f.skid(BwrBlocks.MAIN_OIL_TANK.get(), hotCell.relative(flange, 3), Direction.EAST);
            for (var p : new BlockPos[] {inPipe, out[0], out[1]}) f.l.setBlock(p, pipes.stateWithConnections(f.l, p), 3);
            var arm = net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION.get(flange.getOpposite());
            h.assertTrue(f.l.getBlockState(inPipe).getValue(arm) && f.l.getBlockState(out[0]).getValue(arm), "a pipe joins each flange");
            // A pipe against any other cell on that side does not join the skid.
            var stray = f.root.offset(6, 0, 3);
            f.l.setBlock(stray, pipes.defaultBlockState(), 3);
            f.l.setBlock(stray, pipes.stateWithConnections(f.l, stray), 3);
            h.assertTrue(!f.l.getBlockState(stray).getValue(arm), "the cell between the flanges takes no pipe");
            f.l.setBlock(stray, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
            for (var p : new BlockPos[] {inPipe, out[0], out[1]}) f.l.setBlock(p, pipes.stateWithConnections(f.l, p), 3);
            var supply = dev.bwr.mod.water.WaterLineNetwork.inlet(f.l, inPipe);
            int in = supply.fill(ThermalWater.atTemperature(40, 13), IFluidHandler.FluidAction.EXECUTE);
            h.assertTrue(in == 40 && skid.coldKg() == 40, "the pipe delivers cooling water into the cold flange: " + in + " / " + skid.coldKg());
            var hotFlange = f.l.getCapability(Capabilities.FluidHandler.BLOCK, hotCell, flange);
            h.assertTrue(hotFlange.fill(ThermalWater.atTemperature(10, 13), IFluidHandler.FluidAction.SIMULATE) == 0, "the outlet flange takes no water");

            // It cools the winding: rated load, stator pumps on and fed, hydrogen full, cooling water through the two flanges.
            var coldFlange = f.l.getCapability(Capabilities.FluidHandler.BLOCK, coldCell, flange);
            f.gen.rpm = dev.bwr.core.turbine.ShaftDynamics.RATED_RPM;
            f.edit(f.gen, t -> t.putDouble("WindingC", 102));
            f.edit(skid, t -> t.putDouble("CoolantC", 46));
            skid.setStatorPumps(true);
            f.tickAux(f.gen, 40, 1500, () -> { coldFlange.fill(ThermalWater.atTemperature(30, 13), IFluidHandler.FluidAction.EXECUTE); bus.receiveEnergy(100_000, false); });
            h.assertTrue(sink.coldKg() > 0 && sink.coldC() > 13.5, "the warmed water leaves the front flange through the pipe: " + sink.coldKg() + " kg at " + sink.coldC() + " C");
            // The long run: the outlet pipe off, the warmed water taken at the outlet flange itself.
            f.l.setBlock(out[0], net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
            f.tickAux(f.gen, 9000, 1500, () -> {
                coldFlange.fill(ThermalWater.atTemperature(30, 13), IFluidHandler.FluidAction.EXECUTE);
                hotFlange.drain(5000, IFluidHandler.FluidAction.EXECUTE);
                bus.receiveEnergy(100_000, false);
            });
            double cooled = f.gen.windingC;
            h.assertTrue(cooled < TurbineAuxTrain.ALARM_WINDING_C && f.gen.damage() == 0, "the full-size skid holds the winding at rated load: " + cooled);
            h.assertTrue(skid.statorRunning() && f.gen.aux().statorFlow > 0.95 && skid.coolerKw() > 0 && !f.gen.aux().h2Alarm, "pumps running, coolers working, hydrogen up: " + skid.coolerKw());
            // And it is the skid that does it: with its pumps switched off the same load takes the winding past its limit.
            skid.setStatorPumps(false);
            f.tickAux(f.gen, 9000, 1500, () -> {
                coldFlange.fill(ThermalWater.atTemperature(30, 13), IFluidHandler.FluidAction.EXECUTE);
                hotFlange.drain(5000, IFluidHandler.FluidAction.EXECUTE);
            });
            h.assertTrue(f.gen.windingC > TurbineAux.WINDING_LIMIT_C && f.gen.windingC > cooled + 10, "with the stator pumps off the winding passes its limit: " + f.gen.windingC);
        });
    }

    @GameTest(template = "empty", templateNamespace = "bwraux", timeoutTicks = 200)
    public static void breakingAnyCellOfTheFullSizeSkidDropsItsHydrogenAsCylinders(GameTestHelper h) {
        run(h, 83400, f -> {
            var root = endRoot(f);
            var player = h.makeMockPlayer(GameType.SURVIVAL);
            var pick = new ItemStack(net.minecraft.world.item.Items.DIAMOND_PICKAXE);
            player.setItemInHand(InteractionHand.MAIN_HAND, pick);
            // The controller cell, both flange cells, a far corner, an upper cell and the cell beside the pipe chase: the same comes out.
            for (var cell : new BlockPos[] {root, f.root.offset(5, 0, 2), f.root.offset(7, 0, 2), f.root.offset(7, 1, -2), f.root.offset(6, 1, 0), f.root.offset(5, 1, 1)}) {
                h.assertTrue(big().build(f.l, root, Direction.EAST), "built");
                var cells = big().cells(root, f.l.getBlockState(root));
                var skid = (TurbineAuxBlockEntity) f.l.getBlockEntity(root);
                // 17 kg: three whole cylinders, the part cylinder is lost (as the one-block skid does).
                skid.addHydrogen(17);
                h.assertTrue(skid.module() == f.gen && f.gen.genCoolingSkids().size() == 1, "attached");
                // What a survival player's break does (ServerPlayerGameMode.destroyBlock): playerWillDestroy, the removal, then the loot table.
                var state = f.l.getBlockState(cell);
                h.assertTrue(state.is(big()), "a cell: " + cell.subtract(f.root));
                state.getBlock().playerWillDestroy(f.l, cell, state, player);
                h.assertTrue(f.l.removeBlock(cell, false), "the cell broke");
                net.minecraft.world.level.block.Block.dropResources(state, f.l, cell, null, player, pick);
                for (var p : cells) h.assertTrue(f.l.getBlockState(p).isAir(), "breaking " + cell.subtract(f.root) + " removed every cell: " + p.subtract(f.root) + " is " + f.l.getBlockState(p));
                h.assertTrue(f.gen.genCoolingSkids().isEmpty(), "the generator has no cooling skid any more");
                var items = drops(f, root, BwrItems.GENERATOR_COOLING_SKID.get());
                var bottles = drops(f, root, BwrItems.HYDROGEN_CYLINDER.get());
                int skids = items.stream().mapToInt(e -> e.getItem().getCount()).sum();
                int cylinders = bottles.stream().mapToInt(e -> e.getItem().getCount()).sum();
                h.assertTrue(skids == 1, "breaking " + cell.subtract(f.root) + " dropped one skid: " + skids);
                h.assertTrue(cylinders == 3, "and its 17 kg of hydrogen as three cylinders: " + cylinders);
                items.forEach(net.minecraft.world.entity.Entity::discard);
                bottles.forEach(net.minecraft.world.entity.Entity::discard);
            }
            // With a block in the way nothing is placed and nothing is left behind.
            f.l.setBlock(f.root.offset(7, 1, 2), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 3);
            h.assertTrue(!big().build(f.l, root, Direction.EAST), "no room: not built");
            for (var p : BlockPos.betweenClosed(f.root.offset(5, 0, -2), f.root.offset(7, 1, 2)))
                h.assertTrue(!f.l.getBlockState(p).is(big()), "nothing left behind at " + p.subtract(f.root));
        });
    }

    @GameTest(template = "empty", templateNamespace = "bwraux", timeoutTicks = 200)
    public static void anOldOneBlockSkidLoadsCoolsKeepsItsHydrogenAndRebuildsInPlace(GameTestHelper h) {
        run(h, 83500, f -> {
            // The block state as a world saved before the full-size skid wrote it: no formed, no cell.
            var saved = new net.minecraft.nbt.CompoundTag();
            saved.putString("Name", "bwr:generator_cooling_skid");
            var props = new net.minecraft.nbt.CompoundTag();
            props.putString("facing", "west");
            props.putString("side_b", "false");
            props.putString("off_open", "false");
            props.putString("lit", "false");
            saved.put("Properties", props);
            var state = net.minecraft.world.level.block.state.BlockState.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, saved).getOrThrow();
            h.assertTrue(state.is(big()) && !state.getValue(GeneratorCoolingSkidBlock.FORMED) && state.getValue(TurbineAuxBlock.FACING) == Direction.WEST,
                    "an old save's block state loads as the one-block skid: " + state);
            h.assertTrue(!big().defaultBlockState().getValue(GeneratorCoolingSkidBlock.FORMED), "and the one-block form is the default state");
            // Its block entity as saved: 15 kg of hydrogen, the pumps switched on, FE on the bus, a warm coolant, water in both tanks.
            var donor = f.cooling();
            var at = donor.getBlockPos();
            donor.addHydrogen(15);
            donor.setStatorPumps(true);
            donor.acEnergy.receiveEnergy(54_321, false);
            donor.coldInlet().fill(ThermalWater.atTemperature(700, 13), IFluidHandler.FluidAction.EXECUTE);
            f.edit(donor, t -> { t.putDouble("CoolantC", 41.5); t.putDouble("StatorFlow", 0.75); });
            var tag = donor.saveWithoutMetadata(f.l.registryAccess());
            var keys = new java.util.TreeSet<>(tag.getAllKeys());
            h.assertTrue(keys.equals(new java.util.TreeSet<>(java.util.List.of("Host", "StatorOn", "AcFe", "H2Kg", "CoolantC", "StatorFlow", "ColdKg", "ColdH"))), "the old keys: " + keys);
            // What a one-block skid ever wrote (TURBINE-AUX.md, Saves): the full-size one writes these and no other.
            var legacyKeys = java.util.Set.of("Host", "StatorOn", "AcFe", "H2Kg", "CoolantC", "StatorFlow", "ColdKg", "ColdH", "HotKg", "HotH");
            donor.ventHydrogen(100);
            f.l.removeBlock(at, false);
            h.assertTrue(f.gen.genCoolingSkids().isEmpty(), "the donor is gone");
            f.l.setBlock(at, state, 3);
            var skid = (TurbineAuxBlockEntity) f.l.getBlockEntity(at);
            skid.loadWithComponents(tag, f.l.registryAccess());
            TurbineAuxBlock.attach(f.l, at);
            h.assertTrue(skid.h2Kg() == 15 && skid.statorPumpsOn() && skid.acFe() == 54_321 && Math.abs(skid.coolantC() - 41.5) < 1e-9 && skid.coldKg() == 700,
                    "loaded: hydrogen, switch, FE, coolant and water as saved: " + skid.h2Kg() + " kg " + skid.acFe() + " FE " + skid.coldKg() + " kg");
            h.assertTrue(skid.module() == f.gen && f.gen.genCoolingSkids().size() == 1, "the one-block skid is still the generator's");
            // It draws its old model, takes water on its two side flanges and FE as before, and still takes a cylinder.
            h.assertTrue(state.getRenderShape() == net.minecraft.world.level.block.RenderShape.MODEL, "it draws its block model");
            h.assertTrue(f.l.getCapability(Capabilities.FluidHandler.BLOCK, at, big().coldInFace(state)) != null && f.l.getCapability(Capabilities.FluidHandler.BLOCK, at, big().hotOutFace(state)) != null
                    && big().coldInFace(state) == Direction.SOUTH && big().hotOutFace(state) == Direction.NORTH, "its flanges are on its two sides");
            h.assertTrue(f.l.getCapability(Capabilities.EnergyStorage.BLOCK, at, Direction.DOWN) != null && f.l.getCapability(Capabilities.EnergyStorage.BLOCK, at, Direction.UP) == null
                    && f.l.getCapability(Capabilities.EnergyStorage.BLOCK, at, Direction.SOUTH) == null, "FE on any face but the top and the flanges");
            var player = h.makeMockPlayer(GameType.SURVIVAL);
            var bottle = new ItemStack(BwrItems.HYDROGEN_CYLINDER.get(), 2);
            var hit = new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false);
            for (int i = 0; i < 2; i++) f.l.getBlockState(at).useItemOn(bottle, f.l, player, InteractionHand.MAIN_HAND, hit);
            h.assertTrue(skid.h2Kg() == 20 && bottle.getCount() == 1, "one cylinder tops it up to 20 kg and the next is kept: " + skid.h2Kg());
            // And it cools: rated load held under the alarm.
            f.gen.rpm = dev.bwr.core.turbine.ShaftDynamics.RATED_RPM;
            Runnable supply = () -> {
                var be = (TurbineAuxBlockEntity) f.l.getBlockEntity(at);
                be.coldInlet().fill(ThermalWater.atTemperature(30, 13), IFluidHandler.FluidAction.EXECUTE);
                be.hotOutlet().drain(5000, IFluidHandler.FluidAction.EXECUTE);
                be.acEnergy.receiveEnergy(100_000, false);
            };
            f.edit(f.gen, t -> t.putDouble("WindingC", 102));
            f.edit(skid, t -> t.putDouble("CoolantC", 46));
            f.tickAux(f.gen, 9000, 1500, supply);
            h.assertTrue(f.gen.windingC < TurbineAuxTrain.ALARM_WINDING_C && f.gen.damage() == 0 && skid.statorRunning(), "the one-block skid holds the winding at rated load: " + f.gen.windingC);

            // Rebuilt at full size in place with the skid item: first with something in the way (it stays as it is), then with room.
            var stack = new ItemStack(BwrItems.GENERATOR_COOLING_SKID.get(), 1);
            double h2 = skid.h2Kg();
            int fe = skid.acFe();
            f.l.setBlock(at.offset(2, 1, -2), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 3);
            f.l.getBlockState(at).useItemOn(stack, f.l, player, InteractionHand.MAIN_HAND, hit);
            h.assertTrue(f.l.getBlockState(at) == state && f.l.getBlockEntity(at) == skid && skid.h2Kg() == h2 && skid.module() == f.gen,
                    "with no room it stays the working one-block skid: " + f.l.getBlockState(at));
            for (var p : BlockPos.betweenClosed(at.offset(-4, 0, -4), at.offset(4, 1, 0)))
                h.assertTrue(p.equals(at) || !f.l.getBlockState(p).is(big()), "and nothing of a full-size skid is left at " + p.subtract(at));
            f.l.setBlock(at.offset(2, 1, -2), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
            f.l.getBlockState(at).useItemOn(stack, f.l, player, InteractionHand.MAIN_HAND, hit);
            var rs = f.l.getBlockState(at);
            var rebuilt = (TurbineAuxBlockEntity) f.l.getBlockEntity(at);
            // The generator is south of the old block: the skid's back turns to it, so it faces north and builds out to the north.
            h.assertTrue(big().isController(rs) && rs.getValue(TurbineAuxBlock.FACING) == Direction.NORTH && formedCells(f, at) == 28,
                    "with room it is the full-size skid, its old block the controller cell in the back row, its back to the generator: " + rs);
            for (var p : big().cells(at, rs)) {
                var o = p.subtract(at);
                h.assertTrue(o.getX() >= -1 && o.getX() <= 3 && o.getZ() >= -2 && o.getZ() <= 0 && o.getY() >= 0 && o.getY() <= 1, "a cell outside the footprint: " + o);
            }
            h.assertTrue(rebuilt == skid && rebuilt.h2Kg() == h2 && rebuilt.acFe() == fe && rebuilt.statorPumpsOn(), "the same block entity: hydrogen, FE and the switch kept");
            h.assertTrue(stack.getCount() == 1, "the item is not used up");
            h.assertTrue(drops(f, at, BwrItems.HYDROGEN_CYLINDER.get()).isEmpty() && drops(f, at, BwrItems.GENERATOR_COOLING_SKID.get()).isEmpty(), "nothing was dropped on the way");
            h.assertTrue(rebuilt.module() == f.gen && f.gen.genCoolingSkids().size() == 1 && f.gen.genCoolingSkids().get(0) == rebuilt, "and it is still the generator's, once");
            // It saves the keys the one-block skid saved and no other.
            var after = new java.util.TreeSet<>(rebuilt.saveWithoutMetadata(f.l.registryAccess()).getAllKeys());
            h.assertTrue(legacyKeys.containsAll(after) && after.containsAll(java.util.List.of("Host", "StatorOn", "AcFe", "H2Kg")), "no new key in the save: " + after);
            f.edit(f.gen, t -> t.putDouble("WindingC", 102));
            f.edit(rebuilt, t -> t.putDouble("CoolantC", 46));
            f.tickAux(f.gen, 9000, 1500, supply);
            h.assertTrue(f.gen.windingC < TurbineAuxTrain.ALARM_WINDING_C && f.gen.damage() == 0 && rebuilt.statorRunning(), "and it cools as before: " + f.gen.windingC);
            // A reload of the full-size skid keeps it all.
            double left = rebuilt.h2Kg();
            f.edit(rebuilt, t -> { });
            // 18,000 ticks of the casing's slow leak have gone by: about 1.5 kg.
            h.assertTrue(left > 18 && left < 20 && rebuilt.h2Kg() == left && rebuilt.statorPumpsOn() && rebuilt.module() == f.gen, "and a reload keeps it: " + left + " / " + rebuilt.h2Kg());
        });
    }
}
