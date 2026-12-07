package dev.bwr.mod.devtest;

import com.mojang.logging.LogUtils;
import dev.bwr.mod.BwrMod;
import dev.bwr.mod.gui.PowerModuleMenu;
import dev.bwr.mod.gui.TurbineAuxMenu;
import dev.bwr.mod.gui.client.PowerModuleScreen;
import dev.bwr.mod.gui.client.TurbineAuxScreen;
import dev.bwr.mod.power.PowerModuleBlockEntity;
import dev.bwr.mod.power.TurbineAuxBlockEntity;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.water.ThermalWater;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

/**
 * Opt-in pictures of the turbine auxiliaries (-PbwrTurbineAuxCheck): a generator and an HP section with a Main Oil Tank, the
 * shaft-driven pump on the generator end and a Generator Cooling Skid, in the world and in their screens, in a fresh flat world.
 * Saves 1920 x 1080 pictures under run/.../turbine-aux-check and checks that the screens read the running machines.
 */
@EventBusSubscriber(modid = BwrMod.MOD_ID, value = Dist.CLIENT)
public final class TurbineAuxClientCheck {
    private TurbineAuxClientCheck() {}

    private static boolean started, requested;
    private static int age, stage, shown, joined;
    private static final BlockPos ROOT = new BlockPos(200, 200, 200);
    private static PowerModuleBlockEntity gen, hp;
    private static TurbineAuxBlockEntity tank, skid, pump;
    private static final String[] NAMES = {"aux-overview", "aux-oil-tank", "aux-shaft-pump", "aux-cooling-skid", "gui-generator-aux", "gui-hp-aux",
            "gui-oil-tank", "gui-cooling-skid", "gui-shaft-pump", "gui-generator-turning-gear", "oil-filter-3x3-front", "oil-filter-3x3-on-tank",
            "gen-cooling-skid", "gen-cooling-skid-on-generator"};
    /** x, y, z, yaw, pitch of the camera relative to the root for the four pictures of the world. */
    private static final double[][] CAMERA = {{13, 6, 13, 135, 18}, {4, 2.5, 7.5, 142, 16}, {8.5, 2.5, 3.5, 135, 14}, {4, 2.5, -7.5, 38, 16},
            // the full-size Oil Filter Housing: in a pipe run seen from the front, and bolted on a tank seen from the tank's side
            {-8, 2.1, 15.7, 180, 8}, {11.6, 2.9, 7.6, 51, 30},
            // the full-size Generator Cooling Skid: on its own seen from the front, and across the free end of a second train's generator, piped
            {-3.2, 3.0, -37.8, 203, 20}, {11.5, 4.2, -21.5, 133, 20}};
    /** The two full-size housings of the last two pictures: in-line (both covers shut, A in service) and on a tank (B in service, A open for a change). */
    private static final BlockPos BIG_LINE = ROOT.offset(-8, 0, 11), BIG_TANK = ROOT.offset(8, 0, 10);
    /** The two full-size cooling skids of the last two pictures: one on its own (facing south) and one across the east end of a second generator. */
    private static final BlockPos SKID_ALONE = ROOT.offset(0, 0, -44), TRAIN_2 = ROOT.offset(0, 0, -28), SKID_END = TRAIN_2.offset(5, 0, -1);
    private static TurbineAuxBlockEntity bigSkid;
    private static int camera(int stage) { return stage < 4 ? stage : stage - 6; }

    /** The test supplies what a plant would: FE on the buses and water at the flanges, and holds the train at the speed of the stage. */
    @SubscribeEvent
    public static void supply(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) {
        if (!Boolean.getBoolean("bwr.turbineAuxCheck") || gen == null || gen.isRemoved()) return;
        tank.acEnergy.receiveEnergy(100_000, false);
        tank.dcEnergy.receiveEnergy(1_000_000, false);
        skid.acEnergy.receiveEnergy(100_000, false);
        if (bigSkid != null && !bigSkid.isRemoved()) {
            bigSkid.acEnergy.receiveEnergy(100_000, false);
            bigSkid.coldInlet().fill(ThermalWater.atTemperature(30, 13), IFluidHandler.FluidAction.EXECUTE);
        }
        for (var s : new TurbineAuxBlockEntity[] {tank, skid}) s.coldInlet().fill(ThermalWater.atTemperature(30, 13), IFluidHandler.FluidAction.EXECUTE);
        if (stage < 9) {
            gen.rpm = dev.bwr.core.turbine.ShaftDynamics.RATED_RPM;
            hp.rpm = dev.bwr.core.turbine.ShaftDynamics.RATED_RPM;
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("bwr.turbineAuxCheck")) return;
        Minecraft mc = Minecraft.getInstance();
        if (++age > 4000) throw new IllegalStateException("Turbine auxiliary client check timeout, stage " + stage);
        if (!started && mc.screen != null && mc.getOverlay() == null) {
            started = true;
            mc.options.pauseOnLostFocus = false;
            mc.options.cloudStatus().set(CloudStatus.OFF);
            mc.options.fov().set(65);
            mc.createWorldOpenFlows().createFreshLevel("bwr-aux-check-" + System.currentTimeMillis(),
                    new LevelSettings("Turbine auxiliary check", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                    new WorldOptions(0, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).createWorldDimensions(), mc.screen);
            return;
        }
        if (mc.player == null || mc.level == null || mc.getSingleplayerServer() == null) return;
        if (++joined < 40) return;
        boolean world = stage < 4 || stage >= 10;
        if (!requested) {
            requested = true;
            shown = 0;
            var server = mc.getSingleplayerServer();
            var uuid = mc.player.getUUID();
            int selected = stage;
            server.execute(() -> {
                var player = server.getPlayerList().getPlayer(uuid);
                var l = player.serverLevel();
                player.getAbilities().flying = true;
                player.setNoGravity(true);
                player.onUpdateAbilities();
                if (selected == 0) {
                    for (int x = 8; x <= 17; x++) for (int z = 8; z <= 17; z++) { l.setChunkForced(x, z, true); l.getChunk(x, z); }
                    for (var p : BlockPos.betweenClosed(ROOT.offset(-20, -1, -16), ROOT.offset(20, -1, 16))) l.setBlock(p, net.minecraft.world.level.block.Blocks.SMOOTH_STONE.defaultBlockState(), 3);
                    gen = PowerModuleRuntimeCheck.place(l, BwrBlocks.NUCLEAR_GENERATOR.get(), ROOT, Direction.EAST);
                    hp = PowerModuleRuntimeCheck.place(l, BwrBlocks.HP_TURBINE.get(), ROOT.offset(-9, 0, 0), Direction.EAST);
                    gen.markAuxRequired();
                    hp.markAuxRequired();
                    var b = gen.block();
                    var s = gen.getBlockState();
                    var end = b.shaft(ROOT, s, true).relative(b.shaftFace(s, true));
                    l.setBlock(end, BwrBlocks.SHAFT_OIL_PUMP.get().defaultBlockState().setValue(dev.bwr.mod.power.TurbineAuxBlock.FACING, b.shaftFace(s, true)), 3);
                    var tankAt = ROOT.offset(0, 0, 3);
                    l.setBlock(tankAt, BwrBlocks.MAIN_OIL_TANK.get().defaultBlockState().setValue(dev.bwr.mod.power.TurbineAuxBlock.FACING, Direction.NORTH), 3);
                    var skidAt = ROOT.offset(0, 0, -3);
                    l.setBlock(skidAt, BwrBlocks.GENERATOR_COOLING_SKID.get().defaultBlockState().setValue(dev.bwr.mod.power.TurbineAuxBlock.FACING, Direction.SOUTH), 3);
                    for (var p : new BlockPos[] {end, tankAt, skidAt}) dev.bwr.mod.power.TurbineAuxBlock.attach(l, p);
                    pump = (TurbineAuxBlockEntity) l.getBlockEntity(end);
                    tank = (TurbineAuxBlockEntity) l.getBlockEntity(tankAt);
                    skid = (TurbineAuxBlockEntity) l.getBlockEntity(skidAt);
                    tank.addOil(13_000);
                    // the oil filter housing bolted on the back of the tank, with a cartridge half used
                    var filterAt = tankAt.relative(Direction.SOUTH);
                    l.setBlock(filterAt, BwrBlocks.OIL_FILTER_HOUSING.get().defaultBlockState().setValue(dev.bwr.mod.power.TurbineAuxBlock.FACING, Direction.SOUTH), 3);
                    var half = new net.minecraft.world.item.ItemStack(dev.bwr.mod.registry.BwrItems.OIL_FILTER_CARTRIDGE.get());
                    dev.bwr.mod.power.OilFilterCartridgeItem.setLoad(half, 0.5);
                    ((TurbineAuxBlockEntity) l.getBlockEntity(filterAt)).cartridgeSlot().setStackInSlot(0, half);
                    // The full-size housing twice: in a Lube Oil Pipe run, and with its inlet flange on a second tank.
                    var big = (dev.bwr.mod.power.OilFilterHousingBlock) BwrBlocks.OIL_FILTER_HOUSING.get();
                    if (!big.build(l, BIG_LINE, Direction.SOUTH) || !big.build(l, BIG_TANK.south(), Direction.SOUTH)) throw new IllegalStateException("The full-size Oil Filter Housing did not fit");
                    for (int d = 1; d <= 3; d++)
                        for (var at : new BlockPos[] {BIG_LINE.north(d), BIG_LINE.south(d)}) l.setBlock(at, BwrBlocks.LUBE_OIL_PIPE.get().defaultBlockState(), 3);
                    for (int d = 1; d <= 3; d++)
                        for (var at : new BlockPos[] {BIG_LINE.north(d), BIG_LINE.south(d)}) l.setBlock(at, BwrBlocks.LUBE_OIL_PIPE.get().stateWithConnections(l, at), 3);
                    var inLine = (TurbineAuxBlockEntity) l.getBlockEntity(BIG_LINE);
                    inLine.cartridgeSlot().setStackInSlot(0, half.copy());
                    inLine.cartridgeSlot().setStackInSlot(1, new net.minecraft.world.item.ItemStack(dev.bwr.mod.registry.BwrItems.OIL_FILTER_CARTRIDGE.get()));
                    l.setBlock(BIG_TANK, BwrBlocks.MAIN_OIL_TANK.get().defaultBlockState().setValue(dev.bwr.mod.power.TurbineAuxBlock.FACING, Direction.NORTH), 3);
                    var onTank = (TurbineAuxBlockEntity) l.getBlockEntity(BIG_TANK.south());
                    onTank.cartridgeSlot().setStackInSlot(1, half.copy());
                    onTank.selectSide(true);
                    if (onTank.tank() != l.getBlockEntity(BIG_TANK)) throw new IllegalStateException("The full-size Oil Filter Housing is not on its tank");
                    // The full-size Generator Cooling Skid twice: on its own, and across the free end of a second train's generator with its
                    // cooling water piped to the two flanges and the shaft pump's oil riser coming up through its pipe chase.
                    for (var p : BlockPos.betweenClosed(ROOT.offset(-20, -1, -52), ROOT.offset(20, -1, -17))) l.setBlock(p, net.minecraft.world.level.block.Blocks.SMOOTH_STONE.defaultBlockState(), 3);
                    var coolingSkid = (dev.bwr.mod.power.GeneratorCoolingSkidBlock) BwrBlocks.GENERATOR_COOLING_SKID.get();
                    var gen2 = PowerModuleRuntimeCheck.place(l, BwrBlocks.NUCLEAR_GENERATOR.get(), TRAIN_2, Direction.EAST);
                    PowerModuleRuntimeCheck.place(l, BwrBlocks.HP_TURBINE.get(), TRAIN_2.offset(-9, 0, 0), Direction.EAST);
                    if (!coolingSkid.build(l, SKID_ALONE, Direction.SOUTH) || !coolingSkid.build(l, SKID_END, Direction.EAST)) throw new IllegalStateException("The full-size Generator Cooling Skid did not fit");
                    bigSkid = (TurbineAuxBlockEntity) l.getBlockEntity(SKID_END);
                    if (bigSkid.module() != gen2) throw new IllegalStateException("The full-size Generator Cooling Skid is not on its generator");
                    bigSkid.addHydrogen(20);
                    bigSkid.setStatorPumps(true);
                    var end2 = gen2.block().shaft(TRAIN_2, gen2.getBlockState(), true).relative(gen2.block().shaftFace(gen2.getBlockState(), true));
                    l.setBlock(end2, BwrBlocks.SHAFT_OIL_PUMP.get().defaultBlockState().setValue(dev.bwr.mod.power.TurbineAuxBlock.FACING, gen2.block().shaftFace(gen2.getBlockState(), true)), 3);
                    dev.bwr.mod.power.TurbineAuxBlock.attach(l, end2);
                    for (int d = 1; d <= 2; d++) l.setBlock(end2.below(d), BwrBlocks.LUBE_OIL_PIPE.get().defaultBlockState(), 3);
                    for (int d = 1; d <= 2; d++) l.setBlock(end2.below(d), BwrBlocks.LUBE_OIL_PIPE.get().stateWithConnections(l, end2.below(d)), 3);
                    var skidState = l.getBlockState(SKID_END);
                    var flange = coolingSkid.coldInFace(skidState);
                    for (var from : new BlockPos[] {coolingSkid.coldInPos(SKID_END, skidState), coolingSkid.hotOutPos(SKID_END, skidState)})
                        for (int pass = 0; pass < 2; pass++)
                            for (int d = 1; d <= 6; d++) {
                                var at = from.relative(flange, d);
                                l.setBlock(at, pass == 0 ? BwrBlocks.HIGH_PRESSURE_WATER_PIPE.get().defaultBlockState() : BwrBlocks.HIGH_PRESSURE_WATER_PIPE.get().stateWithConnections(l, at), 3);
                            }
                    tank.setAcPump(true);
                    skid.addHydrogen(20);
                    skid.setStatorPumps(true);
                    // Cooling water pipes into the flanges of the tank (east-west) and of the skid (facing south: cold in on the east).
                    for (int d = 1; d <= 4; d++) {
                        var west = tankAt.offset(-d, 0, 0);
                        var east = tankAt.offset(d, 0, 0);
                        l.setBlock(west, BwrBlocks.HIGH_PRESSURE_WATER_PIPE.get().stateWithConnections(l, west), 3);
                        l.setBlock(east, BwrBlocks.HIGH_PRESSURE_WATER_PIPE.get().stateWithConnections(l, east), 3);
                        var sw = skidAt.offset(-d, 0, 0);
                        var se = skidAt.offset(d, 0, 0);
                        l.setBlock(sw, BwrBlocks.HIGH_PRESSURE_WATER_PIPE.get().stateWithConnections(l, sw), 3);
                        l.setBlock(se, BwrBlocks.HIGH_PRESSURE_WATER_PIPE.get().stateWithConnections(l, se), 3);
                    }
                    var tag = hp.saveWithoutMetadata(l.registryAccess());
                    tag.putDouble("RotorC", 268);
                    hp.loadWithComponents(tag, l.registryAccess());
                    l.setDayTime(6000);
                    l.setWeatherParameters(6000, 0, false, false);
                }
                if (selected == 9) {
                    gen.rpm = 5;
                    hp.rpm = 5;
                    gen.setTurningGear(true);
                }
                if (selected < 4 || selected >= 10) {
                    player.closeContainer();
                    var c = CAMERA[camera(selected)];
                    player.connection.teleport(ROOT.getX() + .5 + c[0], ROOT.getY() + c[1], ROOT.getZ() + .5 + c[2], (float) c[3], (float) c[4]);
                    return;
                }
                player.closeContainer();
                switch (selected) {
                    case 4, 9 -> { player.connection.teleport(ROOT.getX() + 5.5, ROOT.getY() + 3, ROOT.getZ() - 4.5, 0, 12); PowerModuleMenu.open(player, ROOT, ROOT); }
                    case 5 -> { player.connection.teleport(ROOT.getX() - 8.5, ROOT.getY() + 3, ROOT.getZ() - 4.5, 0, 12); PowerModuleMenu.open(player, ROOT.offset(-9, 0, 0), ROOT.offset(-9, 0, 0)); }
                    case 6 -> { player.connection.teleport(ROOT.getX() + .5, ROOT.getY() + 3, ROOT.getZ() + 8.5, 180, 12); TurbineAuxMenu.open(player, tank.getBlockPos()); }
                    case 7 -> { player.connection.teleport(ROOT.getX() + .5, ROOT.getY() + 3, ROOT.getZ() - 7.5, 0, 12); TurbineAuxMenu.open(player, skid.getBlockPos()); }
                    default -> { player.connection.teleport(ROOT.getX() + 9.5, ROOT.getY() + 3, ROOT.getZ() + .5, 90, 12); TurbineAuxMenu.open(player, pump.getBlockPos()); }
                }
            });
        }
        if (world && requested && mc.screen == null) {
            var c = CAMERA[camera(stage)];
            mc.player.getAbilities().flying = true;
            mc.player.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
            mc.player.setPos(ROOT.getX() + .5 + c[0], ROOT.getY() + c[1], ROOT.getZ() + .5 + c[2]);
            mc.player.setYRot((float) c[3]);
            mc.player.setXRot((float) c[4]);
        }
        boolean ready;
        if (world) {
            ready = mc.screen == null && mc.level.getBlockState(ROOT).is(BwrBlocks.NUCLEAR_GENERATOR.get())
                    && mc.level.getBlockState(ROOT.offset(0, 0, 3)).is(BwrBlocks.MAIN_OIL_TANK.get());
            if (ready && stage >= 12) {
                // The full-size skid on the client: 28 formed cells, the controller with its block entity and renderer, the body baked.
                var big = (dev.bwr.mod.power.GeneratorCoolingSkidBlock) BwrBlocks.GENERATOR_COOLING_SKID.get();
                var root = stage == 12 ? SKID_ALONE : SKID_END;
                var rs = mc.level.getBlockState(root);
                ready = rs.is(big) && big.isController(rs) && mc.level.getBlockEntity(root) instanceof TurbineAuxBlockEntity;
                if (ready) {
                    int formed = 0;
                    for (var p : big.cells(root, rs))
                        if (mc.level.getBlockState(p).is(big) && mc.level.getBlockState(p).getValue(dev.bwr.mod.power.GeneratorCoolingSkidBlock.FORMED)) formed++;
                    if (formed != 28) throw new IllegalStateException("The full-size Generator Cooling Skid is not 28 formed cells on the client: " + formed);
                    if (mc.getBlockEntityRenderDispatcher().getRenderer(mc.level.getBlockEntity(root)) == null) throw new IllegalStateException("The full-size Generator Cooling Skid has no renderer");
                    if (mc.getModelManager().getModel(dev.bwr.mod.offgas.client.BigMachineRenderer.COOLING_SKID) == mc.getModelManager().getMissingModel())
                        throw new IllegalStateException("Missing full-size Generator Cooling Skid model");
                    // The one-block skid of old saves is still there beside the first train, drawn as a block model.
                    var old = mc.level.getBlockState(ROOT.offset(0, 0, -3));
                    if (!old.is(big) || old.getValue(dev.bwr.mod.power.GeneratorCoolingSkidBlock.FORMED) || old.getRenderShape() != net.minecraft.world.level.block.RenderShape.MODEL)
                        throw new IllegalStateException("The one-block Generator Cooling Skid is not drawn as a block model: " + old);
                }
            } else if (ready && stage >= 10) {
                // The full-size housing on the client: nine formed cells, the controller with its block entity and renderer, the four bodies baked.
                var big = (dev.bwr.mod.power.OilFilterHousingBlock) BwrBlocks.OIL_FILTER_HOUSING.get();
                var root = stage == 10 ? BIG_LINE : BIG_TANK.south();
                var rs = mc.level.getBlockState(root);
                ready = rs.is(big) && big.isController(rs) && mc.level.getBlockEntity(root) instanceof TurbineAuxBlockEntity;
                if (ready) {
                    for (var p : BlockPos.betweenClosed(root.offset(-1, 0, 0), root.offset(1, 2, 0)))
                        if (!mc.level.getBlockState(p).is(big) || !mc.level.getBlockState(p).getValue(dev.bwr.mod.power.OilFilterHousingBlock.FORMED))
                            throw new IllegalStateException("The full-size Oil Filter Housing is not nine formed cells on the client: " + p);
                    if (mc.getBlockEntityRenderDispatcher().getRenderer(mc.level.getBlockEntity(root)) == null) throw new IllegalStateException("The full-size Oil Filter Housing has no renderer");
                    for (var m : dev.bwr.mod.offgas.client.BigMachineRenderer.OIL_FILTER)
                        if (mc.getModelManager().getModel(m) == mc.getModelManager().getMissingModel()) throw new IllegalStateException("Missing full-size Oil Filter Housing model " + m);
                    boolean sideB = stage == 11;
                    if (rs.getValue(dev.bwr.mod.power.TurbineAuxBlock.SIDE_B) != sideB || rs.getValue(dev.bwr.mod.power.TurbineAuxBlock.OFF_OPEN) != sideB)
                        throw new IllegalStateException("The full-size Oil Filter Housing does not show its transfer valve and cover: " + rs);
                }
            }
        } else if (stage == 4 || stage == 5 || stage == 9) {
            ready = mc.screen instanceof PowerModuleScreen && mc.player.containerMenu instanceof PowerModuleMenu m && m.present && m.lubeGov
                    && (stage == 9 ? m.gearRolling : m.oilPsig > 20 && (stage != 4 || m.statorFlow > 0.9));
        } else {
            ready = mc.screen instanceof TurbineAuxScreen && mc.player.containerMenu instanceof TurbineAuxMenu m && m.present && m.attached
                    && (stage == 6 ? m.psig > 20 : stage == 7 ? m.statorFlow > 0.9 : m.shaftFlow > 0.9);
        }
        if (!ready && age % 200 == 0) LogUtils.getLogger().info("AUX CLIENT waiting: stage={} screen={}", stage, mc.screen == null ? "world" : mc.screen.getClass().getSimpleName());
        if (ready && shown == 2 && mc.screen instanceof PowerModuleScreen) {
            for (var c : mc.screen.children())
                if (c instanceof net.minecraft.client.gui.components.Button b && b.getMessage().getString().equals("AUXILIARIES")) b.onPress();
        }
        if (!ready || ++shown < 80) return;
        mc.options.hideGui = world;
        mc.getToasts().clear();
        if (shown < 85) return;
        // The screens read the running machines.
        if (mc.player.containerMenu instanceof PowerModuleMenu m) {
            if (!m.lubeGov || (stage != 9 && m.oilPsig < 20) || m.bearingC < 30) throw new IllegalStateException("The power module screen does not read the oil system: " + m.oilPsig + " psig " + m.bearingC + " C");
            if (stage == 9 && (!m.gearOn || Math.abs(m.rpm - 3) > 0.5)) throw new IllegalStateException("The turning gear is not rolling the shaft: " + m.rpm);
        }
        if (mc.player.containerMenu instanceof TurbineAuxMenu m && stage == 6 && (!m.acRun || m.oilFraction < 0.5)) throw new IllegalStateException("The tank screen does not read the pumps");
        try {
            var dir = mc.gameDirectory.toPath().resolve("turbine-aux-check");
            java.nio.file.Files.createDirectories(dir);
            CheckShots.save(mc, dir.resolve(NAMES[stage] + ".png"));
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
        LogUtils.getLogger().info("AUX CLIENT CHECK: rendered {}", NAMES[stage]);
        mc.player.closeContainer();
        requested = false;
        mc.options.hideGui = false;
        if (++stage == NAMES.length) {
            LogUtils.getLogger().info("AUX CLIENT CHECK PASS: the oil tank, the shaft pump and the cooling skid in the world, and their screens reading the running machines");
            BatchCheck.stop(mc);
        }
    }
}
