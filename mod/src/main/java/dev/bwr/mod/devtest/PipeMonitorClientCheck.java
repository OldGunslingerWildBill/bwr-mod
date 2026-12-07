package dev.bwr.mod.devtest;

import com.mojang.logging.LogUtils;
import dev.bwr.mod.BwrMod;
import dev.bwr.mod.eccs.CondensateStorageTankBlockEntity;
import dev.bwr.mod.gui.LubeOilPipeMonitorMenu;
import dev.bwr.mod.gui.PipeProcessMonitorMenu;
import dev.bwr.mod.power.LubeOilPipeMonitorBlock;
import dev.bwr.mod.power.LubeOilPipeMonitorBlockEntity;
import dev.bwr.mod.power.TurbineAuxBlock;
import dev.bwr.mod.power.TurbineAuxBlockEntity;
import dev.bwr.mod.radiation.RadiationSources;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.water.PipeProcessMonitorBlock;
import dev.bwr.mod.water.PipeProcessMonitorBlockEntity;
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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

/**
 * Disposable real-client check of the Pipe Process Monitor and the Lube Oil Pipe Monitor (batch id {@code pipemon}; stages 2 and 3 are the oil monitor in an oil line): a water line from one tank through the monitor to another
 * with hot water moving through it, pictured from outside and with its screen open. Not shipped: the devtest package is stripped from the release jar.
 */
@EventBusSubscriber(modid = BwrMod.MOD_ID, value = Dist.CLIENT)
public final class PipeMonitorClientCheck {
    private static final String[] NAMES = {"pipe-monitor-in-line", "pipe-monitor-gui", "oil-monitor-in-line", "oil-monitor-gui"};
    private static final BlockPos A = new BlockPos(140, 210, 140);
    private static final BlockPos AT = A.east(4);
    private static final BlockPos B = A.east(8);
    /** The lube oil pipe monitor's line (stages 2 and 3): the same layout 30 blocks south. */
    private static final BlockPos OA = new BlockPos(140, 210, 170);
    private static final BlockPos OAT = OA.east(4);
    private static boolean started, requested;
    private static int age, joined, stage, shown;

    private PipeMonitorClientCheck() {}

    @SubscribeEvent
    public static void tick(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("bwr.pipeMonitorCheck")) return;
        var mc = Minecraft.getInstance();
        if (++age > 3000) throw new IllegalStateException("Pipe monitor client timeout, stage " + stage);
        if (!started && mc.screen != null && mc.getOverlay() == null) {
            started = true;
            mc.options.pauseOnLostFocus = false;
            mc.options.cloudStatus().set(CloudStatus.OFF);
            mc.options.fov().set(55);
            mc.createWorldOpenFlows().createFreshLevel("bwr-pipemon-check-" + System.currentTimeMillis(),
                    new LevelSettings("Pipe monitor check", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                    new WorldOptions(0, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).createWorldDimensions(), mc.screen);
            return;
        }
        if (mc.player == null || mc.level == null || mc.getSingleplayerServer() == null || ++joined < 40) return;
        var server = mc.getSingleplayerServer();
        var uuid = mc.player.getUUID();
        if (!requested) {
            requested = true;
            shown = 0;
            int selected = stage;
            if (selected == 0 || selected == 2) mc.setScreen(null);
            server.execute(() -> {
                var p = server.getPlayerList().getPlayer(uuid);
                var l = p.serverLevel();
                p.getAbilities().flying = true;
                p.setNoGravity(true);
                p.onUpdateAbilities();
                if (selected == 0) {
                    l.setChunkForced(8, 8, true);
                    l.setChunkForced(9, 8, true);
                    l.getChunk(8, 8);
                    l.getChunk(9, 8);
                    for (var at : BlockPos.betweenClosed(A.offset(-4, -1, -6), A.offset(12, -1, 6))) l.setBlock(at, Blocks.SMOOTH_STONE.defaultBlockState(), 3);
                    l.setBlock(A, BwrBlocks.CONDENSATE_STORAGE_TANK.get().defaultBlockState(), 3);
                    for (int i = 1; i <= 7; i++) {
                        var at = A.east(i);
                        if (i == 4) l.setBlock(at, BwrBlocks.PIPE_PROCESS_MONITOR.get().defaultBlockState().setValue(PipeProcessMonitorBlock.AXIS, Direction.Axis.X), 3);
                        else l.setBlock(at, BwrBlocks.HIGH_PRESSURE_WATER_PIPE.get().stateWithConnections(l, at), 3);
                    }
                    l.setBlock(B, BwrBlocks.CONDENSATE_STORAGE_TANK.get().defaultBlockState(), 3);
                    ((CondensateStorageTankBlockEntity) l.getBlockEntity(A)).tank().fill(ThermalWater.atTemperature(500_000, 82.0), IFluidHandler.FluidAction.EXECUTE);
                    ((CondensateStorageTankBlockEntity) l.getBlockEntity(B)).tank().fill(ThermalWater.atTemperature(100_000, 25.0), IFluidHandler.FluidAction.EXECUTE);
                    var m = (PipeProcessMonitorBlockEntity) l.getBlockEntity(AT);
                    m.setHighTemperatureSetpointC(70);
                    // a small source nearby, so the field reads above background
                    RadiationSources.emit(l, "pipe-monitor-check", Vec3.atCenterOf(AT).add(1.5, 0, 2.0), 0.4 / dev.bwr.core.radiation.DoseModel.pointSourceMsvPerH(1.0, 2.5, 1.0), 1.0);
                }
                if (selected == 2) {
                    l.setChunkForced(8, 10, true);
                    l.setChunkForced(9, 10, true);
                    l.getChunk(8, 10);
                    l.getChunk(9, 10);
                    for (var at : BlockPos.betweenClosed(OA.offset(-4, -1, -6), OA.offset(12, -1, 6))) l.setBlock(at, Blocks.SMOOTH_STONE.defaultBlockState(), 3);
                    var tankState = BwrBlocks.MAIN_OIL_TANK.get().defaultBlockState().setValue(TurbineAuxBlock.FACING, Direction.EAST);
                    l.setBlock(OA, tankState, 3);
                    l.setBlock(OA.east(8), tankState, 3);
                    for (int i = 1; i <= 7; i++) {
                        var at = OA.east(i);
                        if (i == 4) l.setBlock(at, BwrBlocks.LUBE_OIL_PIPE_MONITOR.get().defaultBlockState().setValue(LubeOilPipeMonitorBlock.AXIS, Direction.Axis.X), 3);
                        else l.setBlock(at, BwrBlocks.LUBE_OIL_PIPE.get().stateWithConnections(l, at), 3);
                    }
                    ((TurbineAuxBlockEntity) l.getBlockEntity(OA)).addOil(6_000);
                    // a tank discharge is a supply with no pump running: 0 psig, so the low pressure flag is up and the lamp lit
                }
                l.setDayTime(6000);
                l.setWeatherParameters(6000, 0, false, false);
                Vec3 stand = selected == 0 ? new Vec3(145.4, 211.2, 137.0) : selected == 1 ? new Vec3(146.5, 212.6, 138.0)
                        : selected == 2 ? new Vec3(145.4, 211.2, 167.0) : new Vec3(146.5, 212.6, 168.0);
                Vec3 target = Vec3.atCenterOf(selected >= 2 ? OAT : AT).add(0, 0.35, 0);
                Vec3 d = target.subtract(stand.add(0, p.getEyeHeight(), 0));
                float yaw = (float) (Math.toDegrees(Math.atan2(d.z, d.x)) - 90), pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z)));
                p.connection.teleport(stand.x, stand.y, stand.z, yaw, pitch);
                if (selected == 1) PipeProcessMonitorMenu.open(p, (PipeProcessMonitorBlockEntity) l.getBlockEntity(AT));
                if (selected == 3) LubeOilPipeMonitorMenu.open(p, (LubeOilPipeMonitorBlockEntity) l.getBlockEntity(OAT));
            });
        }
        if (stage < 2 && !(mc.level.getBlockEntity(AT) instanceof PipeProcessMonitorBlockEntity)) return;
        if (stage >= 2 && !(mc.level.getBlockEntity(OAT) instanceof LubeOilPipeMonitorBlockEntity)) return;
        if (stage == 3 && !(mc.player.containerMenu instanceof LubeOilPipeMonitorMenu m && m.present && m.hasOil && m.lowPressure)) return;
        if (stage == 1 && !(mc.player.containerMenu instanceof PipeProcessMonitorMenu m && m.present && m.flowing)) {
            // keep the water moving while the screen fills in
            server.execute(PipeMonitorClientCheck::move);
            return;
        }
        if (stage == 0 && ++shown % 4 == 0) server.execute(PipeMonitorClientCheck::move);
        if (stage == 1) server.execute(PipeMonitorClientCheck::move);
        shown++;
        if (shown < 90) return;
        mc.options.hideGui = stage == 0 || stage == 2;
        mc.getToasts().clear();
        if (shown < 95) return;
        try {
            var dir = mc.gameDirectory.toPath().resolve("pipe-monitor-check");
            java.nio.file.Files.createDirectories(dir);
            CheckShots.save(mc, dir.resolve(NAMES[stage] + ".png"));
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
        LogUtils.getLogger().info("PIPE MONITOR CLIENT CHECK: captured {}", NAMES[stage]);
        requested = false;
        if (++stage == NAMES.length) {
            LogUtils.getLogger().info("PIPE MONITOR CLIENT CHECK PASS: the monitor in a water line, from outside and with its screen, and the lube oil pipe monitor in an oil line the same way");
            BatchCheck.stop(mc);
        }
    }

    /** Server side: 200 kg of hot water leaves the west tank for the east one. */
    private static void move() {
        var server = Minecraft.getInstance().getSingleplayerServer();
        if (server == null) return;
        var l = server.overworld();
        if (!(l.getBlockEntity(A) instanceof CondensateStorageTankBlockEntity a) || !(l.getBlockEntity(B) instanceof CondensateStorageTankBlockEntity b)) return;
        var moved = a.tank().drain(200, IFluidHandler.FluidAction.EXECUTE);
        b.tank().fill(moved, IFluidHandler.FluidAction.EXECUTE);
    }
}
