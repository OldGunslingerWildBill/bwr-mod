package dev.bwr.mod.devtest;

import com.mojang.logging.LogUtils;
import dev.bwr.mod.BwrMod;
import dev.bwr.mod.a65.A65Models;
import dev.bwr.mod.a65.ModelMachineBlock;
import dev.bwr.mod.radwaste.WasteContainerBlock;
import dev.bwr.mod.offgas.BigLayout;
import dev.bwr.mod.offgas.BigMachineBlock;
import dev.bwr.mod.registry.BwrBlocks;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

import java.util.ArrayList;
import java.util.List;

/**
 * Pictures of the a65 models (id {@code a65models} in BatchCheck, property {@code bwr.a65ModelsCheck}): the feedwater heaters, the moisture
 * separator reheater and the radwaste equipment, each placed the way its item places it, with a water or steam pipe stub on every pipe flange and a
 * player model beside it for scale, from the front and from the rear; then the drums and the container, and an overview of each row. It also checks
 * what the pictures cannot: every cell of every machine is there, every stub's pipe has grown its arm onto the flange (the pipe and the port agree on
 * the face and the pipe type), and a pipe against a face with no flange stays unjoined. Pictures go to {@code a65-models-shots/} in the game
 * directory. Client check only; it registers nothing at startup, so in a BatchCheck launch it is inert until its turn.
 */
@EventBusSubscriber(modid = BwrMod.MOD_ID, value = Dist.CLIENT)
public final class A65ModelsCheck {
    private A65ModelsCheck() {}

    private static final BlockPos ROOT = new BlockPos(160, 210, 160);

    /** Something to photograph: its middle, its size, which way its front looks, where the scale figure stands for the front and the rear picture. */
    private record Subject(String name, Vec3 center, double radius, double height, Direction facing, Vec3 stand, Vec3 standRear) {}
    private record Shot(String name, Subject subject, boolean rear, double azimuth, double elevation, double fill) {}

    private static final List<Shot> SHOTS = new ArrayList<>();
    private static volatile boolean built;
    private static volatile String problem;
    private static volatile int ports, machines;
    private static boolean started, requested;
    private static int age, joined, stage, shown;

    private static boolean enabled() { return Boolean.getBoolean("bwr.a65ModelsCheck"); }

    @SubscribeEvent
    public static void tick(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
        if (!enabled()) return;
        var mc = Minecraft.getInstance();
        if (++age > 12000) throw new IllegalStateException("A65 models check timed out, stage " + stage);
        if (!started && mc.screen != null && mc.getOverlay() == null) {
            started = true;
            mc.options.pauseOnLostFocus = false;
            mc.options.cloudStatus().set(CloudStatus.OFF);
            mc.options.fov().set(55);
            mc.options.renderDistance().set(12);
            mc.createWorldOpenFlows().createFreshLevel("bwr-a65-models-check-" + System.currentTimeMillis(),
                    new LevelSettings("A65 models", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                    new WorldOptions(0, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).createWorldDimensions(), mc.screen);
            return;
        }
        if (mc.player == null || mc.level == null || mc.getSingleplayerServer() == null || ++joined < 40) return;
        if (!requested) {
            requested = true;
            shown = 0;
            var server = mc.getSingleplayerServer();
            var uuid = mc.player.getUUID();
            boolean first = stage == 0;
            server.execute(() -> {
                var player = server.getPlayerList().getPlayer(uuid);
                var l = player.serverLevel();
                player.getAbilities().flying = true;
                player.setNoGravity(true);
                player.onUpdateAbilities();
                l.setDayTime(6000);
                l.setWeatherParameters(6000, 0, false, false);
                if (first) {
                    try {
                        build(l);
                    } catch (RuntimeException e) {
                        problem = String.valueOf(e);
                    }
                    built = true;
                }
            });
        }
        if (mc.screen != null || !built) return;
        if (problem != null) throw new IllegalStateException("A65 models check: " + problem);
        Shot shot = SHOTS.get(stage);
        ScaleFigure.camera(mc, shot);
        if (++shown < 70) return;
        mc.options.hideGui = true;
        mc.getToasts().clear();
        if (shown < 75) return;
        try {
            var dir = mc.gameDirectory.toPath().resolve("a65-models-shots");
            java.nio.file.Files.createDirectories(dir);
            CheckShots.save(mc, dir.resolve(shot.name + ".png"));
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
        LogUtils.getLogger().info("A65 MODELS CHECK: captured {}", shot.name);
        requested = false;
        if (++stage == SHOTS.size()) {
            LogUtils.getLogger().info("A65 MODELS CHECK PASS: {} machines whole, {} pipe flanges joined by their pipe, {} pictures", machines, ports, SHOTS.size());
            BatchCheck.stop(mc);
        }
    }

    /** The camera and the player-model scale figure (client side only; a nested class so nothing client-only is loaded earlier). */
    private static final class ScaleFigure {
        private static net.minecraft.client.player.RemotePlayer figure;

        static void camera(Minecraft mc, Shot shot) {
            Subject m = shot.subject;
            double fov = Math.toRadians(55);
            double az = Math.toRadians(shot.azimuth), el = Math.toRadians(shot.elevation);
            double d = m.radius / Math.tan(fov / 2) * shot.fill;
            Vec3 f = new Vec3(m.facing.getStepX(), 0, m.facing.getStepZ()), r = new Vec3(-f.z, 0, f.x);
            Vec3 focus = m.center.add(0, -m.height * .08, 0);
            Vec3 cam = focus.add(f.scale(Math.cos(az) * d * Math.cos(el)).add(r.scale(Math.sin(az) * d * Math.cos(el))).add(0, Math.sin(el) * d, 0));
            Vec3 at = shot.rear ? m.standRear : m.stand;
            if (at != null) placeFigureAt(mc, at, cam);
            else if (figure != null && !figure.isRemoved()) figure.moveTo(ROOT.getX(), ROOT.getY() - 80, ROOT.getZ(), 0, 0);
            Vec3 look = focus.subtract(cam);
            float yaw = (float) Math.toDegrees(Math.atan2(-look.x, look.z));
            float pitch = (float) -Math.toDegrees(Math.atan2(look.y, Math.hypot(look.x, look.z)));
            mc.player.getAbilities().flying = true;
            mc.player.setDeltaMovement(Vec3.ZERO);
            mc.player.setPos(cam.x, cam.y - mc.player.getEyeHeight(), cam.z);   // cam is where the eye should be
            mc.player.setYRot(yaw);
            mc.player.setXRot(pitch);
        }

        private static void placeFigureAt(Minecraft mc, Vec3 at, Vec3 cam) {
            if (figure == null || figure.isRemoved() || figure.level() != mc.level) {
                figure = new net.minecraft.client.player.RemotePlayer(mc.level, new com.mojang.authlib.GameProfile(java.util.UUID.fromString("00000000-0000-0000-0000-00000000a065"), ""));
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
    }

    // ------------------------------------------------------------------ the scene (server side)
    private static void require(boolean ok, String what) {
        if (!ok) throw new IllegalStateException(what);
    }

    /** Places one machine facing north with its south-west-bottom corner cell at {@code corner}, pipes it up and checks it. */
    private static Subject machine(ServerLevel l, String id, BlockPos corner, boolean loaded, String shotName) {
        BigMachineBlock b = (BigMachineBlock) net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("bwr", id));
        BigLayout lay = b.layoutOf();
        Direction facing = Direction.NORTH;
        BlockPos root = corner.offset(lay.controller);
        var s = b.controllerState(facing);
        if (loaded && s.hasProperty(ModelMachineBlock.LOADED)) s = s.setValue(ModelMachineBlock.LOADED, true);
        require(b.canPlaceAt(l, null, root, facing), id + ": no room in the check world");
        l.setBlock(root, s, 3);
        b.setPlacedBy(l, root, s, null, new ItemStack(b));
        for (var cell : lay.cells) {
            var bs = l.getBlockState(lay.world(root, facing, cell));
            require(bs.getBlock() == b && bs.getValue(BigMachineBlock.FORMED), id + ": cell " + cell.local() + " is missing");
        }
        require(l.getBlockEntity(root) != null, id + ": no controller block entity");
        if (loaded && l.getBlockEntity(root) instanceof dev.bwr.mod.radwaste.HicStationBlockEntity station) station.load();
        if (loaded && l.getBlockEntity(root) instanceof dev.bwr.mod.radwaste.DrumCompactorBlockEntity press) press.loadDrum();
        machines++;
        // a stub of the right pipe, two blocks long, on every pipe flange
        for (var port : lay.ports) {
            if (port.pipe().equals("item")) continue;
            Direction face = lay.portFace(port, facing);
            BlockPos at = lay.portPos(root, facing, port);
            BlockPos p1 = at.relative(face), p2 = p1.relative(face);
            boolean steam = port.pipe().equals("steam");
            require(port.pipe().equals("water") || steam, id + ": port " + port.role() + " names an unknown pipe " + port.pipe());
            for (BlockPos p : new BlockPos[] {p2, p1}) {
                require(l.getBlockState(p).isAir(), id + ": port " + port.role() + " is blocked at " + p);
                place(l, p, steam);
            }
            place(l, p2, steam);
            var joined = l.getBlockState(p1);
            require(joined.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(face.getOpposite())), id + ": the " + port.pipe() + " pipe did not join port " + port.role());
            require(dev.bwr.mod.steam.SteamLineNetwork.acceptsLineOn(l.getBlockState(at), face) == steam && dev.bwr.mod.water.WaterLineNetwork.acceptsLineOn(l.getBlockState(at), face) == !steam,
                    id + ": port " + port.role() + " takes the wrong pipe");
            ports++;
        }
        // no cell takes a pipe on a face that has no flange
        for (var cell : lay.cells) {
            var pos = lay.world(root, facing, cell);
            var bs = l.getBlockState(pos);
            var port = lay.portAt(cell.ordinal());
            for (Direction d : Direction.values()) {
                boolean flange = port != null && !port.pipe().equals("item") && lay.portFace(port, facing) == d;
                require(flange == (dev.bwr.mod.steam.SteamLineNetwork.acceptsLineOn(bs, d) || dev.bwr.mod.water.WaterLineNetwork.acceptsLineOn(bs, d)), id + ": cell " + cell.local() + " face " + d + " disagrees with the layout");
            }
        }
        var size = lay.size;
        Vec3 center = lay.bounds(root, facing).getCenter();
        double radius = .5 * Math.sqrt(size.getX() * size.getX() + size.getY() * size.getY() + size.getZ() * size.getZ());
        // facing north: the front is the low-z side. The cameras stand to the east, so the figure stands off the west corners, where it is in view.
        // (the reheater hides its own west side and its front is full of steam pipe stubs: its figure stands by the east side, well back from the camera)
        Vec3 stand = id.equals("moisture_separator_reheater") ? new Vec3(corner.getX() + size.getX() + 1.5, corner.getY(), corner.getZ() + 4.5)
                : new Vec3(corner.getX() - 1.4, corner.getY(), corner.getZ() - .6);
        Vec3 standRear = new Vec3(corner.getX() - 1.4, corner.getY(), corner.getZ() + size.getZ() + .6);
        return new Subject(shotName, center, radius, size.getY(), facing, stand, standRear);
    }

    private static void place(ServerLevel l, BlockPos p, boolean steam) {
        l.setBlock(p, steam ? BwrBlocks.PRESSURISED_TUBE.get().stateWithConnections(l, p) : BwrBlocks.HIGH_PRESSURE_WATER_PIPE.get().stateWithConnections(l, p), 3);
    }

    private static void pair(Subject s, double elevation, double fill) {
        SHOTS.add(new Shot(s.name + "-front", s, false, 34, elevation, fill));
        SHOTS.add(new Shot(s.name + "-rear", s, true, 146, elevation, fill));
    }

    private static void build(ServerLevel l) {
        for (int x = 8; x <= 17; x++) for (int z = 8; z <= 17; z++) { l.setChunkForced(x, z, true); l.getChunk(x, z); }
        for (var p : BlockPos.betweenClosed(ROOT.offset(-24, -1, -24), ROOT.offset(112, -1, 100))) l.setBlock(p, Blocks.SMOOTH_STONE.defaultBlockState(), 3);
        int y = ROOT.getY();
        // ---- feedwater heating row
        int x = ROOT.getX();
        Subject lp = machine(l, "lp_feedwater_heater", new BlockPos(x, y, ROOT.getZ()), false, "lp-feedwater-heater");
        Subject hp = machine(l, "hp_feedwater_heater", new BlockPos(x + 16, y, ROOT.getZ()), false, "hp-feedwater-heater");
        Subject msr = machine(l, "moisture_separator_reheater", new BlockPos(x + 32, y, ROOT.getZ()), false, "moisture-separator-reheater");
        // ---- radwaste row, spaced so that no neighbour stands between a machine and its camera
        int z = ROOT.getZ() + 40;
        Subject collector = machine(l, "radwaste_collector_tank", new BlockPos(x, y, z), false, "radwaste-collector-tank");
        Subject demin = machine(l, "radwaste_filter_demineralizer", new BlockPos(x + 13, y, z), false, "radwaste-filter-demineralizer");
        Subject sample = machine(l, "radwaste_sample_tank", new BlockPos(x + 24, y, z), false, "radwaste-sample-tank");
        Subject resin = machine(l, "spent_resin_tank", new BlockPos(x + 34, y, z), false, "spent-resin-tank");
        Subject stationEmpty = machine(l, "hic_dewatering_station", new BlockPos(x + 47, y, z), false, "hic-dewatering-station-empty");
        Subject station = machine(l, "hic_dewatering_station", new BlockPos(x + 58, y, z), true, "hic-dewatering-station");
        Subject compactorEmpty = machine(l, "waste_drum_compactor", new BlockPos(x + 69, y, z), false, "waste-drum-compactor-empty");
        Subject compactor = machine(l, "waste_drum_compactor", new BlockPos(x + 78, y, z), true, "waste-drum-compactor");
        // ---- the container and the drums (a row of three with one stacked on top, one more turned behind)
        Subject hic = machine(l, "high_integrity_container", new BlockPos(x + 87, y, z), false, "high-integrity-container");
        BlockPos d0 = new BlockPos(x + 96, y, z);
        var drum = dev.bwr.mod.registry.BwrBlocks.WASTE_DRUM.get();
        for (BlockPos p : new BlockPos[] {d0, d0.east(), d0.east(2), d0.east().above()})
            l.setBlock(p, drum.defaultBlockState().setValue(WasteContainerBlock.FACING, Direction.NORTH), 3);
        l.setBlock(d0.east(2).south(), drum.defaultBlockState().setValue(WasteContainerBlock.FACING, Direction.EAST), 3);
        require(l.getBlockState(d0.east().above()).getBlock() == drum, "waste drum: a drum did not stack on a drum");
        Subject drums = new Subject("waste-drum", new Vec3(d0.getX() + 1.5, y + 1.0, d0.getZ() + .8), 2.3, 2, Direction.NORTH,
                new Vec3(d0.getX() - 1.0, y, d0.getZ() + .2), new Vec3(d0.getX() - 1.0, y, d0.getZ() + 1.4));
        pair(lp, 15, .95); pair(hp, 15, .95); pair(msr, 14, .9);
        pair(collector, 10, 1.05); pair(demin, 16, 1.1); pair(sample, 10, 1.05); pair(resin, 9, 1.05);
        SHOTS.add(new Shot(stationEmpty.name + "-front", stationEmpty, false, 30, 15, 1.1));
        pair(station, 15, 1.1);
        SHOTS.add(new Shot(compactorEmpty.name + "-front", compactorEmpty, false, 30, 12, 1.3));
        pair(compactor, 12, 1.3);
        pair(hic, 12, 1.6);
        pair(drums, 12, 1.5);
        // overviews: both rows from above their fronts, no figure
        Subject fw = new Subject("feedwater-overview", new Vec3(x + 18.5, y + 2.5, ROOT.getZ() + 9), 22, 6, Direction.NORTH, null, null);
        Subject rw = new Subject("radwaste-overview", new Vec3(x + 49.5, y + 3, z + 2.5), 51, 8, Direction.NORTH, null, null);
        SHOTS.add(new Shot(fw.name, fw, false, 50, 22, .9));
        SHOTS.add(new Shot(rw.name, rw, false, 10, 18, .58));
    }
}
