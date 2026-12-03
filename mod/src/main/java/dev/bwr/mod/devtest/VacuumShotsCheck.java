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
 * condenser, then each full-size machine (SJAE from the front and the back, CAR pump, off-gas bed, fission gas recovery station) with a player model
 * beside it for scale, the whole chain condenser, vacuum port, air line, SJAE or CAR pump, air line, off-gas bed, an air line run close up, and the
 * condenser screen with the air and gas rows. Pictures go to {@code vacuum-shots/} in the game directory. Client check only; no server logic.
 */
@EventBusSubscriber(modid = BwrMod.MOD_ID, value = Dist.CLIENT)
public final class VacuumShotsCheck {
    private VacuumShotsCheck() {}

    private static final BlockPos ROOT = new BlockPos(144, 210, 144);
    private static final String[] NAMES = {"vacuum-port", "sjae-front", "sjae-rear", "car-pump-front", "car-pump-rear", "off-gas-bed-front", "off-gas-bed-rear",
            "gas-station", "chain-overview", "chain-air-line", "condenser-screen"};
    private static final int SCREEN = NAMES.length - 1;

    /** A placed machine: where the controller is, how it faces, and the metres of the model. */
    private record Placed(BlockPos root, Direction facing, BigLayout layout, BlockPos stand, BlockPos stand2) {
        Vec3 center() { return layout.bounds(root, facing).getCenter(); }
        double radius() { var s = layout.size; return .5 * Math.sqrt(s.getX() * s.getX() + s.getY() * s.getY() + s.getZ() * s.getZ()); }
    }

    private static volatile Placed sjae, car, bed, station;
    private static volatile BlockPos port1;
    private static volatile boolean built;
    private static boolean started, requested;
    private static int age, joined, stage, shown;

    private static boolean enabled() { return Boolean.getBoolean("bwr.vacuumShotsCheck"); }

    @SubscribeEvent
    public static void tick(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
        if (!enabled()) return;
        var mc = Minecraft.getInstance();
        if (++age > 6000) throw new IllegalStateException("Vacuum shots check timed out, stage " + stage);
        if (!started && mc.screen != null && mc.getOverlay() == null) {
            started = true;
            mc.options.pauseOnLostFocus = false;
            mc.options.cloudStatus().set(CloudStatus.OFF);
            mc.options.fov().set(55);
            mc.options.renderDistance().set(12);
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
                if (selected == 0) { build(l); built = true; }
                if (selected == SCREEN) {
                    var owner = (CondenserBlockEntity) l.getBlockEntity(ROOT);
                    owner.plant().gas.airKg = 150;
                    owner.plant().gas.h2Kg = 0.4;
                    player.connection.teleport(ROOT.getX() + .5, ROOT.getY() + 1, ROOT.getZ() - 4, 0, 0);
                    dev.bwr.mod.gui.CondenserMenu.open(player, ROOT, ROOT);
                }
            });
        }
        if (stage == SCREEN ? !(mc.player.containerMenu instanceof dev.bwr.mod.gui.CondenserMenu m && m.present && m.airModelled) : (mc.screen != null || !built)) return;
        if (stage < SCREEN) ScaleFigure.camera(mc, stage);
        if (++shown < 70) return;
        mc.options.hideGui = stage < SCREEN;
        mc.getToasts().clear();
        if (shown < 75) return;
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
            LogUtils.getLogger().info("VACUUM SHOTS CHECK PASS: port, SJAE, CAR pump, off-gas bed, gas station, chain, air line, condenser screen");
            BatchCheck.stop(mc);
        }
    }

    /** The camera and the player-model scale figure (client side only; a nested class so nothing client-only is loaded earlier). */
    private static final class ScaleFigure {
        private static net.minecraft.client.player.RemotePlayer figure;

        /** Where the camera stands (an offset from the focus, by an azimuth from the machine's front, an elevation and a fill) and what it looks at. */
        static void camera(Minecraft mc, int stage) {
            Placed m = switch (stage) { case 1, 2 -> sjae; case 3, 4 -> car; case 5, 6 -> bed; case 7 -> station; default -> null; };
            Vec3 focus, cam;
            double fov = Math.toRadians(55);
            if (m != null) {
                double az = Math.toRadians(stage == 2 || stage == 4 || stage == 6 ? 148 : 36), el = Math.toRadians(stage == 5 || stage == 6 ? 12 : 22);
                double d = m.radius() / Math.tan(fov / 2) * (stage == 7 ? .95 : 1.0);
                Vec3 f = new Vec3(m.facing.getStepX(), 0, m.facing.getStepZ()), r = new Vec3(-f.z, 0, f.x);
                focus = m.center().add(0, -m.layout.size.getY() * (stage == 5 || stage == 6 ? .02 : .12), 0);
                cam = focus.add(f.scale(Math.cos(az) * d * Math.cos(el)).add(r.scale(Math.sin(az) * d * Math.cos(el))).add(0, Math.sin(el) * d, 0));
                placeFigure(mc, m, cam, stage == 2 || stage == 4 || stage == 6);
            } else if (stage == 0) {
                focus = Vec3.atCenterOf(port1).add(.8, .4, 0);
                cam = focus.add(3.2, 2.2, -6.0);
                placeFigureAt(mc, new Vec3(port1.getX() + 2.6, port1.getY(), port1.getZ() + 1.6), cam);
            } else if (stage == 8) {
                focus = new Vec3(ROOT.getX() + 9, ROOT.getY() + 3.5, ROOT.getZ() + 3);
                cam = focus.add(-2, 14, -29);
                hideFigure();
            } else {
                focus = new Vec3(ROOT.getX() + 9, ROOT.getY() + 4.2, ROOT.getZ() + .5);
                cam = focus.add(-6, 4.5, -11);
                hideFigure();
            }
            Vec3 look = focus.subtract(cam);
            float yaw = (float) Math.toDegrees(Math.atan2(-look.x, look.z));
            float pitch = (float) -Math.toDegrees(Math.atan2(look.y, Math.hypot(look.x, look.z)));
            mc.player.getAbilities().flying = true;
            mc.player.setDeltaMovement(Vec3.ZERO);
            mc.player.setPos(cam.x, cam.y, cam.z);
            mc.player.setYRot(yaw);
            mc.player.setXRot(pitch);
        }

        private static void placeFigure(Minecraft mc, Placed m, Vec3 cam, boolean rear) {
            var p = rear ? m.stand2 : m.stand;
            placeFigureAt(mc, new Vec3(p.getX() + .5, p.getY(), p.getZ() + .5), cam);
        }

        private static void placeFigureAt(Minecraft mc, Vec3 at, Vec3 cam) {
            if (figure == null || figure.isRemoved()) {
                figure = new net.minecraft.client.player.RemotePlayer(mc.level, new com.mojang.authlib.GameProfile(java.util.UUID.fromString("00000000-0000-0000-0000-00000000cafe"), ""));
                figure.setNoGravity(true);
                mc.level.addEntity(figure);
            }
            double dx = cam.x - at.x, dz = cam.z - at.z;
            float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
            figure.moveTo(at.x, at.y, at.z, yaw, 0);
            figure.setYHeadRot(yaw);
            figure.yBodyRot = yaw;
            figure.yBodyRotO = yaw;
            figure.yHeadRotO = yaw;
        }

        private static void hideFigure() {
            if (figure != null && !figure.isRemoved()) figure.moveTo(ROOT.getX(), ROOT.getY() - 80, ROOT.getZ(), 0, 0);
        }
    }

    /** A machine placed the way its item places it, its stand position (metres in the model's own frame, in front of it) turned for the facing. */
    private static Placed machine(net.minecraft.server.level.ServerLevel l, BigMachineBlock b, BlockPos root, Direction facing, double sx, double sz, double rx, double rz) {
        var s = b.controllerState(facing);
        l.setBlock(root, s, 3);
        b.setPlacedBy(l, root, s, null, new ItemStack(b));
        var layout = b.layoutOf();
        // the stand is given relative to the controller cell's south-west-bottom corner in the north-facing frame
        return new Placed(root, facing, layout, standAt(root, facing, layout, sx, sz), standAt(root, facing, layout, rx, rz));
    }

    private static BlockPos standAt(BlockPos root, Direction facing, BigLayout layout, double sx, double sz) {
        double lx = sx - layout.controller.getX() - .5, lz = sz - layout.controller.getZ() - .5;
        double wx = switch (facing) { case EAST -> -lz; case SOUTH -> -lx; case WEST -> lz; default -> lx; };
        double wz = switch (facing) { case EAST -> lx; case SOUTH -> -lz; case WEST -> -lx; default -> lz; };
        return BlockPos.containing(root.getX() + .5 + wx, root.getY(), root.getZ() + .5 + wz);
    }

    private static BlockPos rootFor(BigMachineBlock b, Direction facing, String role, BlockPos target) {
        var lay = b.layoutOf();
        return target.subtract(lay.portPos(BlockPos.ZERO, facing, lay.port(role)));
    }

    private static void build(net.minecraft.server.level.ServerLevel l) {
        for (int x = 5; x <= 13; x++) for (int z = 5; z <= 12; z++) { l.setChunkForced(x, z, true); l.getChunk(x, z); }
        for (var p : BlockPos.betweenClosed(ROOT.offset(-40, -1, -30), ROOT.offset(60, -1, 40))) l.setBlock(p, Blocks.SMOOTH_STONE.defaultBlockState(), 3);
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
        BlockPos p1 = east.above(), p2 = west.above();
        placePort(l, p1);
        placePort(l, p2);
        BlockPos pipe1 = p1.above(), pipe2 = p2.above();
        var sj = BwrBlocks.STEAM_JET_AIR_EJECTOR.get();
        var cp = BwrBlocks.CAR_PUMP.get();
        var og = BwrBlocks.OFF_GAS_HOLDUP_BED.get();
        var gs = BwrBlocks.FISSION_GAS_STATION.get();
        // SJAE east of the condenser, on the floor, its suction flange (west face, 2.5 m up) 9 m east of the port's pipe; air line over and down.
        int floor = ROOT.getY();
        BlockPos sjSuction = new BlockPos(pipe1.getX() + 6, floor + 2, pipe1.getZ());
        Placed sjP = machine(l, sj, rootFor(sj, Direction.EAST, "SJAE_SUCTION", sjSuction), Direction.EAST, 4.9, 1.2, 4.9, 6.0);
        // the bed beyond it, its inlet flange (west face) 3 m past the ejector's discharge flange
        var sjl = sj.layoutOf();
        BlockPos sjDischarge = sjl.portPos(sjP.root, Direction.EAST, sjl.port("SJAE_DISCHARGE"));
        BlockPos inlet = new BlockPos(sjDischarge.getX() + 3, floor + 1, sjDischarge.getZ());
        Placed bedP = machine(l, og, rootFor(og, Direction.EAST, "OFFGAS_INLET", inlet), Direction.EAST, -1.1, -.8, 8.9, 3.2);
        // the CAR pump west of the condenser (facing west: its suction flange faces east), 9 m from the second port
        BlockPos carSuction = new BlockPos(pipe2.getX() - 6, floor + 2, pipe2.getZ());
        Placed carP = machine(l, cp, rootFor(cp, Direction.WEST, "CAR_SUCTION", carSuction), Direction.WEST, 3.9, 1.0, 3.9, 3.5);
        // the recovery station, south of the whole row, facing the camera
        Placed stP = machine(l, gs, new BlockPos(ROOT.getX() + 12, floor, ROOT.getZ() + 24), Direction.NORTH, 2.6, -1.0, 2.6, -1.0);
        sjae = sjP; car = carP; bed = bedP; station = stP; port1 = p1;
        // air line runs: along x at the port's height, down to the flange's height, along to the flange
        run(l, pipe1, new BlockPos(sjSuction.getX() - 1, pipe1.getY(), pipe1.getZ()), new BlockPos(sjSuction.getX() - 1, sjSuction.getY(), sjSuction.getZ()));
        run(l, pipe2, new BlockPos(carSuction.getX() + 1, pipe2.getY(), pipe2.getZ()), new BlockPos(carSuction.getX() + 1, carSuction.getY(), carSuction.getZ()));
        for (int x = sjDischarge.getX() + 1; x < inlet.getX(); x++) air(l, new BlockPos(x, sjDischarge.getY(), sjDischarge.getZ()));
        // a steam line stub up and away from the ejector's top flange
        BlockPos steam = sjl.portPos(sjP.root, Direction.EAST, sjl.port("STEAM")).above();
        for (int i = 0; i < 3; i++) tube(l, steam.above(i));
        for (int i = 1; i <= 3; i++) tube(l, steam.above(2).north(i));
        owner.plant().enableAirModel();
        // a worn pad of floor, so the scale figures stand level with the equipment
    }

    private static void run(net.minecraft.server.level.ServerLevel l, BlockPos from, BlockPos corner, BlockPos to) {
        for (var p : BlockPos.betweenClosed(from, corner)) air(l, p);
        for (var p : BlockPos.betweenClosed(corner, to)) air(l, p);
    }

    private static void tube(net.minecraft.server.level.ServerLevel l, BlockPos at) {
        l.setBlock(at, BwrBlocks.PRESSURISED_TUBE.get().stateWithConnections(l, at), 3);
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
