package dev.bwr.mod.devtest;

import com.mojang.logging.LogUtils;
import dev.bwr.mod.BwrMod;
import dev.bwr.mod.condenser.CondenserBlock;
import dev.bwr.mod.condenser.CondenserBlockEntity;
import dev.bwr.mod.offgas.*;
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

/**
 * Pictures of the condenser vacuum equipment (id {@code vacuum} in BatchCheck, property {@code bwr.vacuumShotsCheck}): the vacuum port on a
 * condenser, an air line run, the SJAE, the CAR pump, the off-gas bed, each with an armour stand for scale, and the condenser screen with
 * the air and gas rows. Pictures go to {@code vacuum-shots/} in the game directory. Client check only; no server logic.
 */
@EventBusSubscriber(modid = BwrMod.MOD_ID, value = Dist.CLIENT)
public final class VacuumShotsCheck {
    private VacuumShotsCheck() {}

    private static final BlockPos ROOT = new BlockPos(144, 210, 144);
    private static final String[] NAMES = {"vacuum-port", "air-line-run", "sjae", "car-pump", "off-gas-bed", "gas-station", "condenser-screen"};
    private static volatile BlockPos[] focus; // port, sjae, car, bed, scale-sjae
    private static boolean started, requested;
    private static int age, joined, stage, shown;

    private static boolean enabled() { return Boolean.getBoolean("bwr.vacuumShotsCheck"); }

    @SubscribeEvent
    public static void tick(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
        if (!enabled()) return;
        var mc = Minecraft.getInstance();
        if (++age > 4000) throw new IllegalStateException("Vacuum shots check timed out, stage " + stage);
        if (!started && mc.screen != null && mc.getOverlay() == null) {
            started = true;
            mc.options.pauseOnLostFocus = false;
            mc.options.cloudStatus().set(CloudStatus.OFF);
            mc.options.fov().set(55);
            mc.createWorldOpenFlows().createFreshLevel("bwr-vacuum-check-" + System.currentTimeMillis(),
                    new LevelSettings("Vacuum shots", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                    new WorldOptions(0, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).createWorldDimensions(), mc.screen);
            return;
        }
        if (mc.player == null || mc.level == null || mc.getSingleplayerServer() == null || ++joined < 40) return;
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
                l.setDayTime(6000);
                l.setWeatherParameters(6000, 0, false, false);
                if (selected == 0) build(l);
                if (selected == 6) {
                    var owner = (CondenserBlockEntity) l.getBlockEntity(ROOT);
                    owner.plant().gas.airKg = 150;
                    owner.plant().gas.h2Kg = 0.4;
                    player.connection.teleport(ROOT.getX() + .5, ROOT.getY() + 1, ROOT.getZ() - 4, 0, 0);
                    dev.bwr.mod.gui.CondenserMenu.open(player, ROOT, ROOT);
                }
            });
        }
        if (stage == 6 ? !(mc.player.containerMenu instanceof dev.bwr.mod.gui.CondenserMenu m && m.present && m.airModelled) : (mc.screen != null || focus == null)) return;
        var f = focus;
        if (stage < 6) {
            if (f == null) return;
            camera(mc, stage, f);
        }
        if (++shown < 60) return;
        mc.options.hideGui = stage < 6;
        mc.getToasts().clear();
        if (shown < 65) return;
        try {
            var dir = mc.gameDirectory.toPath().resolve("vacuum-shots");
            java.nio.file.Files.createDirectories(dir);
            CheckShots.save(mc, dir.resolve(NAMES[stage] + ".png"));
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
        LogUtils.getLogger().info("VACUUM SHOTS CHECK: captured {}", NAMES[stage]);
        requested = false;
        if (++stage == NAMES.length) {
            LogUtils.getLogger().info("VACUUM SHOTS CHECK PASS: port, air line run, SJAE, CAR pump, off-gas bed, condenser screen");
            BatchCheck.stop(mc);
        }
    }

    /** {@code look}: where the camera stands (offset from the focus) and what it looks at. */
    private static void camera(Minecraft mc, int stage, BlockPos[] f) {
        BlockPos focusPos = switch (stage) { case 0 -> f[0]; case 1 -> f[1].west(); case 2 -> f[1]; case 3 -> f[2]; case 4 -> f[3]; default -> f[4]; };
        double[] off = switch (stage) { case 0 -> new double[]{2.5, 2, -3.5}; case 1 -> new double[]{1, 3, -7}; case 2 -> new double[]{2, 1.5, -3.5};
            case 3 -> new double[]{-2, 1.5, -3.5}; case 4 -> new double[]{2.5, 1.5, -3.5}; default -> new double[]{2.5, 2, -4}; };
        Vec3 cam = Vec3.atCenterOf(focusPos).add(off[0], off[1], off[2]);
        Vec3 look = Vec3.atCenterOf(focusPos).subtract(cam);
        float yaw = (float) Math.toDegrees(Math.atan2(-look.x, look.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(look.y, Math.hypot(look.x, look.z)));
        mc.player.getAbilities().flying = true;
        mc.player.setDeltaMovement(Vec3.ZERO);
        mc.player.setPos(cam.x, cam.y, cam.z);
        mc.player.setYRot(yaw);
        mc.player.setXRot(pitch);
    }

    private static void build(net.minecraft.server.level.ServerLevel l) {
        for (int x = 7; x <= 10; x++) for (int z = 7; z <= 10; z++) { l.setChunkForced(x, z, true); l.getChunk(x, z); }
        for (var p : BlockPos.betweenClosed(ROOT.offset(-14, -1, -14), ROOT.offset(14, -1, 14))) l.setBlock(p, Blocks.SMOOTH_STONE.defaultBlockState(), 3);
        var b = BwrBlocks.ARABELLE_CONDENSER.get();
        var state = b.defaultBlockState().setValue(CondenserBlock.FACING, Direction.NORTH);
        l.setBlock(ROOT, state, 3);
        b.setPlacedBy(l, ROOT, state, null, new ItemStack(b));
        var owner = (CondenserBlockEntity) l.getBlockEntity(ROOT);
        BlockPos east = null, west = null;
        int top = Integer.MIN_VALUE;
        for (var c : owner.layout().cells) top = Math.max(top, owner.layout().world(ROOT, Direction.NORTH, c).getY());
        for (var c : owner.layout().cells) {
            var p = owner.layout().world(ROOT, Direction.NORTH, c);
            if (p.getY() != top) continue;
            if (east == null || p.getX() > east.getX()) east = p;
            if (west == null || p.getX() < west.getX()) west = p;
        }
        BlockPos port1 = east.above(), port2 = west.above();
        placePort(l, port1);
        placePort(l, port2);
        BlockPos pipe1 = port1.above(), pipe2 = port2.above();
        air(l, pipe1);
        air(l, pipe2);
        // SJAE east of the first pipe, the bed east of that; the CAR pump west of the second pipe; steam tube stub on the SJAE.
        BlockPos sjae = pipe1.east(), bed = sjae.east(), car = pipe2.west();
        l.setBlock(sjae, BwrBlocks.STEAM_JET_AIR_EJECTOR.get().defaultBlockState().setValue(SjaeBlock.FACING, Direction.EAST), 3);
        l.setBlock(bed, BwrBlocks.OFF_GAS_HOLDUP_BED.get().defaultBlockState().setValue(OffGasBlock.FACING, Direction.EAST), 3);
        l.setBlock(car, BwrBlocks.CAR_PUMP.get().defaultBlockState().setValue(CarPumpBlock.FACING, Direction.WEST), 3);
        for (int i = 1; i <= 3; i++) { var at = sjae.above(i); l.setBlock(at, BwrBlocks.PRESSURISED_TUBE.get().stateWithConnections(l, at), 3); }
        // Walkways, so the scale figures stand level with the equipment.
        for (var p : BlockPos.betweenClosed(sjae.offset(-1, -1, -2), sjae.offset(4, -1, 2))) if (l.getBlockState(p).isAir()) l.setBlock(p, Blocks.STONE_BRICKS.defaultBlockState(), 3);
        for (var p : BlockPos.betweenClosed(car.offset(-3, -1, -2), car.offset(1, -1, 2))) if (l.getBlockState(p).isAir()) l.setBlock(p, Blocks.STONE_BRICKS.defaultBlockState(), 3);
        for (var at : new BlockPos[]{sjae.offset(4, 0, -1), car.offset(-2, 0, -1), port1.offset(0, 0, 0)}) {
            if (at.equals(port1)) continue;
            var stand = EntityType.ARMOR_STAND.create(l);
            stand.setPos(at.getX() + .5, at.getY(), at.getZ() + .5);
            stand.setNoGravity(true);
            l.addFreshEntity(stand);
        }
        // Scale beside the port: the stand on the condenser roof.
        var roofStand = EntityType.ARMOR_STAND.create(l);
        roofStand.setPos(port1.getX() + 1.5, port1.getY(), port1.getZ() + .5);
        roofStand.setNoGravity(true);
        l.addFreshEntity(roofStand);
        BlockPos station = sjae.offset(3, 0, 0);
        l.setBlock(station, BwrBlocks.FISSION_GAS_STATION.get().defaultBlockState(), 3);
        owner.plant().enableAirModel();
        focus = new BlockPos[]{port1, sjae, car, bed, station};
    }

    private static void placePort(net.minecraft.server.level.ServerLevel l, BlockPos at) {
        var b = BwrBlocks.VACUUM_PORT.get();
        var s = b.defaultBlockState().setValue(VacuumPortBlock.FACING, Direction.UP);
        l.setBlock(at, s, 3);
        b.setPlacedBy(l, at, s, null, new ItemStack(b));
    }

    private static void air(net.minecraft.server.level.ServerLevel l, BlockPos at) {
        l.setBlock(at, BwrBlocks.AIR_LINE.get().stateWithConnections(l, at), 3);
    }
}
