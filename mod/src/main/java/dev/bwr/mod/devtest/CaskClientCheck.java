package dev.bwr.mod.devtest;

import com.mojang.logging.LogUtils;
import dev.bwr.core.refuelling.BridgeMotion.Phase;
import dev.bwr.mod.BwrMod;
import dev.bwr.mod.cask.CaskBlockEntity;
import dev.bwr.mod.cask.CaskPadBlock;
import dev.bwr.mod.cask.CaskPayload;
import dev.bwr.mod.cask.CaskTransporterEntity;
import dev.bwr.mod.cask.Casks;
import dev.bwr.mod.gui.CaskMenu;
import dev.bwr.mod.refuelling.BuildingCraneBlockEntity;
import dev.bwr.mod.refuelling.CraneRunwayRailBlock;
import dev.bwr.mod.registry.BwrBlocks;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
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

import java.util.ArrayList;
import java.util.List;

/**
 * Dry storage cask pictures in a disposable flat world (BatchCheck id {@code drycask}): the cask on its pad under the water of a deep spent fuel pool
 * next to racks of fuel, the cask hanging on the crane's hook going down the shaft onto the transporter, the cask on the transporter with a villager
 * beside it for scale, the cask on its storage pad (vents, lid, data plate) and the cask screen. Pictures land in {@code cask-check/} of the run directory.
 */
@EventBusSubscriber(modid = BwrMod.MOD_ID, value = Dist.CLIENT)
public final class CaskClientCheck {

    private static final BlockPos POOL = new BlockPos(140, 200, 140);
    private static final BlockPos HALL = new BlockPos(240, 200, 140);
    private static final BlockPos YARD = new BlockPos(340, 200, 140);
    private static final String[] NAMES = {"cask-in-pool", "cask-in-pool-overview", "cask-lowered-down-shaft", "cask-on-transporter", "cask-transporter-side",
            "cask-on-storage-pad", "cask-screen", "cask-screen-blocked"};
    /** x, y, z, yaw, pitch */
    private static final double[][] CAMERAS = {
            {147.6, 215.2, 148.6, 140, 50}, {150, 219, 131, 38, 48}, {HALL.getX() + 0.5, HALL.getY() + 6, HALL.getZ() + 22.5, 180, 0},
            {YARD.getX() - 8, YARD.getY() + 5, YARD.getZ() - 9, -50, 12}, {YARD.getX() + 2, YARD.getY() + 3.5, YARD.getZ() - 12, 10, 4},
            {YARD.getX() + 8.5 + 6.5, YARD.getY() + 3.2, YARD.getZ() + 8.5 + 7.5, 139, 8}, {0, 0, 0, 0, 0}, {0, 0, 0, 0, 0}};
    private static boolean started;
    private static boolean requested;
    private static int age;
    private static int joined;
    private static int stage;
    private static int shown;

    private static boolean enabled() {
        return Boolean.getBoolean("bwr.caskClientCheck");
    }

    @SubscribeEvent
    public static void tick(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
        if (!enabled()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (++age > 12000) {
            throw new IllegalStateException("Cask client check timeout at stage " + stage);
        }
        if (!started && mc.screen != null && mc.getOverlay() == null) {
            started = true;
            mc.options.pauseOnLostFocus = false;
            mc.options.cloudStatus().set(CloudStatus.OFF);
            mc.options.fov().set(60);
            mc.createWorldOpenFlows().createFreshLevel("bwr-cask-check-" + System.currentTimeMillis(),
                    new LevelSettings("Cask check", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                    new WorldOptions(0, false, false),
                    r -> r.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).createWorldDimensions(), mc.screen);
            return;
        }
        if (mc.player == null || mc.level == null || mc.getSingleplayerServer() == null || ++joined < 40) {
            return;
        }
        var server = mc.getSingleplayerServer();
        RenderEnvironment.log("cask");
        boolean screens = stage >= 6;
        if (!requested) {
            requested = true;
            shown = 0;
            int selected = stage;
            var uuid = mc.player.getUUID();
            server.execute(() -> {
                var p = server.getPlayerList().getPlayer(uuid);
                var l = p.serverLevel();
                p.getAbilities().flying = true;
                p.setNoGravity(true);
                p.onUpdateAbilities();
                if (selected < 6) {
                    p.connection.teleport(CAMERAS[selected][0], CAMERAS[selected][1], CAMERAS[selected][2], (float) CAMERAS[selected][3], (float) CAMERAS[selected][4]);
                }
                if (selected == 0) {
                    build(l);
                }
                if (selected == 2) {
                    var crane = (BuildingCraneBlockEntity) l.getBlockEntity(HALL.offset(-15, 24, -12));
                    var why = crane.queueCask(null, null);
                    if (why != null) {
                        throw new AssertionError("the crane refused: " + dev.bwr.mod.text.BwrText.english(why));
                    }
                    int n = 0;
                    Phase last = null;
                    while (crane.busy() && n++ < 80_000) {
                        crane.scheduledTick(l);
                        if (crane.phase() != last) {
                            last = crane.phase();
                            LogUtils.getLogger().info("CASK CLIENT CHECK server: phase {} at step {} tip {} move {}", last, n, crane.tip(), crane.currentMove());
                        }
                        if (crane.phase() == Phase.LOWER_LOADED && crane.progress() >= 0.5) {
                            break;
                        }
                        if (n % 5000 == 0) {
                            LogUtils.getLogger().info("CASK CLIENT CHECK server: step {} phase {} tip {}", n, crane.phase(), crane.tip());
                        }
                    }
                    // send the hook's real state to the client now: it draws it from the synced leg and the clock
                    l.sendBlockUpdated(crane.getBlockPos(), crane.getBlockState(), crane.getBlockState(), 2);
                    LogUtils.getLogger().info("CASK CLIENT CHECK server: hook at {} in {}", crane.tip(), crane.phase());
                }
                if (selected == 6 || selected == 7) {
                    var cask = (CaskBlockEntity) l.getBlockEntity(YARD.offset(8, 1, 8));
                    if (selected == 7) {
                        for (Direction d : Direction.Plane.HORIZONTAL) {
                            l.setBlock(YARD.offset(8, 1, 8).relative(d, 2), Blocks.STONE_BRICKS.defaultBlockState(), 3);
                        }
                        cask.simulateSeconds(2 * 86400.0);
                    }
                    p.connection.teleport(YARD.getX() + 8.5, YARD.getY() + 4, YARD.getZ() + 14.5, 180, 15);
                    CaskMenu.open(p, cask);
                }
                l.setDayTime(6000);
                l.setWeatherParameters(6000, 0, false, false);
            });
        }
        if (screens ? !(mc.player.containerMenu instanceof CaskMenu m && m.present) : mc.screen != null) {
            return;
        }
        if (!screens) {
            var c = CAMERAS[stage];
            mc.player.getAbilities().flying = true;
            mc.player.setDeltaMovement(Vec3.ZERO);
            mc.player.setPos(c[0], c[1], c[2]);
            mc.player.setYRot((float) c[3]);
            mc.player.setXRot((float) c[4]);
        }
        shown++;
        int need = stage == 2 ? 40 : 100;
        if (shown < need) {
            return;
        }
        mc.options.hideGui = !screens;
        mc.getToasts().clear();
        if (shown < need + 6) {
            return;
        }
        try {
            var dir = mc.gameDirectory.toPath().resolve("cask-check");
            java.nio.file.Files.createDirectories(dir);
            CheckShots.save(mc, dir.resolve(NAMES[stage] + ".png"));
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
        LogUtils.getLogger().info("CASK CLIENT CHECK: captured {}", NAMES[stage]);
        requested = false;
        mc.options.hideGui = false;
        if (screens) {
            mc.player.closeContainer();
        }
        if (++stage == NAMES.length) {
            LogUtils.getLogger().info("CASK CLIENT CHECK PASS: the cask in the pool, on the hook in the shaft, on the transporter, on its pad and its screen");
            BatchCheck.stop(mc);
        }
    }

    private static void platform(net.minecraft.server.level.ServerLevel l, BlockPos from, BlockPos to) {
        for (var at : BlockPos.betweenClosed(from, to)) {
            l.setBlock(at, Blocks.SMOOTH_STONE.defaultBlockState(), 2);
        }
    }

    private static ItemStack spent(long now, double ageYears) {
        return SpentFuelPoolFixture.assembly(45000.0, ageYears * 365.25 * 86400.0, now);
    }

    private static void build(net.minecraft.server.level.ServerLevel l) {
        for (int cx = 6; cx <= 23; cx++) {
            for (int cz = 6; cz <= 12; cz++) {
                l.setChunkForced(cx, cz, true);
                l.getChunk(cx, cz);
            }
        }
        long now = l.getGameTime();
        // ---- the pool, deep enough for a cask: 11 high outside, 10 m of interior
        platform(l, new BlockPos(128, 199, 124), new BlockPos(160, 199, 160));
        var f = SpentFuelPoolFixture.build(l, POOL, 9, 9, 11, 10);
        f.be.pool().restore(10 * 49_000.0, 27.0);
        f.be.simulateSeconds(1, now);
        var handler = f.be.itemHandler();
        for (int slot = 0; slot < 24; slot++) {
            handler.insertItem(slot, spent(now, slot < 12 ? 0.05 : 9.0), false);
        }
        BlockPos pad = POOL.offset(4, 1, 3);
        CaskPadBlock.lay(l, pad);
        List<ItemStack> cells = new ArrayList<>();
        for (int i = 0; i < 31; i++) {
            cells.add(spent(now, 9.0));
        }
        Casks.place(l, pad, new CaskPayload(cells, false, Double.NaN, Double.NaN, Double.NaN, 0L));
        // ---- the hall: a shaft, a transporter under it, a cask pad on the top floor and the crane over all of it
        platform(l, HALL.offset(-6, -1, -8), HALL.offset(24, -1, 24));
        for (int x = -5; x <= 7; x++) {
            for (int z = -9; z <= 6; z++) {
                for (int y = 0; y <= 12; y++) {
                    boolean wall = (x == -5 || x == 7 || z == -9) && y <= 12;
                    boolean floor = y == 12 && z >= -7 && !(x >= -3 && x <= 3 && z <= -3);
                    boolean door = x == 7 && z >= -2 && z <= 3 && y <= 4;
                    if ((wall && !door) || floor) {
                        l.setBlock(HALL.offset(x, y, z), Blocks.STONE_BRICKS.defaultBlockState(), 2);
                    }
                }
            }
        }
        for (int x = -14; x <= 14; x++) {
            for (int z : new int[]{-12, 12}) {
                l.setBlock(HALL.offset(x, 24, z), BwrBlocks.CRANE_RUNWAY_RAIL.get().defaultBlockState().setValue(CraneRunwayRailBlock.AXIS, Direction.Axis.X), 2);
            }
        }
        l.setBlock(HALL.offset(-15, 24, -12), BwrBlocks.BUILDING_CRANE_CONSOLE.get().defaultBlockState(), 2);
        BlockPos padTop = HALL.offset(0, 13, 1);
        CaskPadBlock.lay(l, padTop);
        Casks.place(l, padTop, new CaskPayload(cells.subList(0, 12), true, 180.0, 90.0, 40.0, now));
        // the transporter at the bottom of the shaft, centred under the hatch
        CaskTransporterEntity.spawn(l, new Vec3(HALL.getX() + 0.5, HALL.getY(), HALL.getZ() - 5.5), Direction.EAST);
        var crane = (BuildingCraneBlockEntity) l.getBlockEntity(HALL.offset(-15, 24, -12));
        crane.refreshSite();
        // ---- the yard: a transporter with a cask and a villager beside it, and a cask on a storage pad
        platform(l, YARD.offset(-10, -1, -14), YARD.offset(30, -1, 16));
        BlockPos storage = YARD.offset(8, 0, 8);
        CaskPadBlock.lay(l, storage);
        List<ItemStack> full = new ArrayList<>();
        for (int i = 0; i < 68; i++) {
            full.add(spent(now, 9.0));
        }
        var cask = Casks.place(l, storage, new CaskPayload(full, true, Double.NaN, Double.NaN, Double.NaN, 0L));
        if (cask != null) {
            cask.simulateSeconds(60 * 86400.0);
        }
        var t = CaskTransporterEntity.spawn(l, new Vec3(YARD.getX() + 0.5, YARD.getY(), YARD.getZ() + 0.5 - 6), Direction.EAST);
        t.loadCask(new CaskPayload(full, true, Double.NaN, Double.NaN, Double.NaN, 0L));
        var v = EntityType.VILLAGER.create(l);
        v.setPos(YARD.getX() - 6.5, YARD.getY(), YARD.getZ() - 6.0);
        v.setNoAi(true);
        l.addFreshEntity(v);
        var v2 = EntityType.VILLAGER.create(l);
        v2.setPos(YARD.getX() + 8.5 + 3.2, YARD.getY(), YARD.getZ() + 8.5);
        v2.setNoAi(true);
        l.addFreshEntity(v2);
    }
}
