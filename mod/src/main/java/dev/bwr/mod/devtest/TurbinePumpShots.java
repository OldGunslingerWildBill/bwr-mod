package dev.bwr.mod.devtest;

import com.mojang.logging.LogUtils;
import dev.bwr.mod.eccs.AssemblyPort;
import dev.bwr.mod.eccs.PumpAssemblyBlock;
import dev.bwr.mod.eccs.TurbineAssemblyBlock;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Pictures of the three turbine-driven pumps (feed pump turbine, RCIC, HPCI) in a real world, each with short steam and
 * water pipes on all four ports, from three angles. Test harness only:
 * {@code :mod:runTurbineModelCheck -PbwrTurbinePumpShots=<label>} saves run/turbineModelCheck/turbine-pump-shots/<label>/.
 * The check also fails if a port's first pipe does not connect to its flange face.
 */
@EventBusSubscriber(modid = "bwr", value = Dist.CLIENT)
public final class TurbinePumpShots {
    private static final BlockPos TFP = new BlockPos(200, 120, 200), RCIC = new BlockPos(200, 120, 214), HPCI = new BlockPos(200, 120, 228);
    private static final String[] MACHINES = {"rfpt", "rcic", "hpci"};
    private static final String[] VIEWS = {"nw", "se", "n"};
    private static boolean started, built, requested;
    private static int age, joined, stage, shown;

    private TurbinePumpShots() {}

    private static String label() { return System.getProperty("bwr.turbinePumpShots", ""); }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) throws Exception {
        if (label().isEmpty()) return;
        var mc = Minecraft.getInstance();
        if (++age > 9000) throw new IllegalStateException("Turbine pump shots timed out at stage " + stage);
        if (!started && mc.screen != null && mc.getOverlay() == null) {
            started = true;
            mc.options.pauseOnLostFocus = false;
            mc.options.cloudStatus().set(CloudStatus.OFF);
            mc.options.fov().set(50);
            mc.createWorldOpenFlows().createFreshLevel("bwr-turbine-pump-shots-" + System.currentTimeMillis(),
                    new LevelSettings("Turbine pump shots", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                    new WorldOptions(0, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).createWorldDimensions(), mc.screen);
            return;
        }
        if (mc.player == null || mc.level == null || mc.getSingleplayerServer() == null || ++joined < 40) return;
        // After the nine pictures, one more of the feed pump turbine's oil piping (TURBINE-DRIVEN-PUMPS.md, Lube oil).
        // ...and one close on the auxiliary oil pump set, piped between the tank and the turbine.
        boolean oilShot = stage >= MACHINES.length * VIEWS.length, pumpShot = stage == MACHINES.length * VIEWS.length + 1;
        int machine = oilShot ? 0 : stage / VIEWS.length, view = oilShot ? 1 : stage % VIEWS.length;
        Vec3 centre = switch (machine) {
            case 0 -> new Vec3(TFP.getX() + .5, TFP.getY() + 1.4, TFP.getZ() + .5);
            case 1 -> new Vec3(RCIC.getX() + 2.5, RCIC.getY() + 1.6, RCIC.getZ() + 2.5);
            default -> new Vec3(HPCI.getX() + 3.5, HPCI.getY() + 1.9, HPCI.getZ() + 2.5);
        };
        double span = machine == 0 ? 9 : machine == 1 ? 5.5 : 7.5;
        Vec3 dir = switch (view) {
            case 0 -> new Vec3(-.75, .62, -1.0);
            case 1 -> new Vec3(.85, .5, 1.0);
            default -> new Vec3(.25, .2, -1.0);
        };
        if (oilShot) { centre = new Vec3(TFP.getX() + .5, TFP.getY() + .9, TFP.getZ() + 5.5); dir = new Vec3(.8, .75, 1.0); span = 8.5; }
        if (pumpShot) { centre = new Vec3(TFP.getX() + 1.0, TFP.getY() + .5, TFP.getZ() + 4.5); dir = new Vec3(1.0, .75, .6); span = 3.0; }
        Vec3 camera = centre.add(dir.normalize().scale(span * 1.25));
        var delta = centre.subtract(camera);
        float yaw = (float) (Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90);
        float pitch = (float) -Math.toDegrees(Math.atan2(delta.y, Math.hypot(delta.x, delta.z)));
        if (!requested) {
            requested = true;
            shown = 0;
            boolean build = !built;
            built = true;
            var server = mc.getSingleplayerServer();
            var uuid = mc.player.getUUID();
            server.execute(() -> {
                var player = server.getPlayerList().getPlayer(uuid);
                var l = player.serverLevel();
                player.setNoGravity(true);
                player.getAbilities().flying = true;
                player.onUpdateAbilities();
                if (build) {
                    for (int x = 11; x <= 13; x++) for (int z = 11; z <= 15; z++) l.setChunkForced(x, z, true);
                    for (var p : BlockPos.betweenClosed(185, 119, 190, 222, 119, 242)) l.setBlock(p, Blocks.SMOOTH_STONE.defaultBlockState(), 2);
                    var tfp = BwrBlocks.TURBINE_FEED_PUMP.get();
                    var ts = tfp.placementState().setValue(PumpAssemblyBlock.FACING, Direction.NORTH);
                    l.setBlock(TFP, ts, 3);
                    tfp.setPlacedBy(l, TFP, ts, null, new ItemStack(tfp));
                    if (!tfp.complete(l, TFP, ts)) throw new IllegalStateException("Feed pump turbine did not assemble");
                    for (var role : AssemblyPort.values()) if (tfp.hasPort(ts, role)) pipes(l, tfp.portPosition(TFP, ts, role), tfp.portFace(ts, role), role);
                    oilPiping(l, tfp, ts);
                    for (var pair : new Object[][]{{BwrBlocks.RCIC_TWL.get(), RCIC}, {BwrBlocks.HPCI_TURBINE.get(), HPCI}}) {
                        var block = (TurbineAssemblyBlock) pair[0];
                        var root = (BlockPos) pair[1];
                        var state = block.placementState();
                        l.setBlock(root, state, 3);
                        block.setPlacedBy(l, root, state, null, new ItemStack(block));
                        for (var role : AssemblyPort.values()) if (block.hasPort(role)) pipes(l, block.portPosition(root, state, role), block.portFace(state, role), role);
                    }
                }
                l.setDayTime(6000);
                l.setWeatherParameters(6000, 0, false, false);
                player.connection.teleport(camera.x, camera.y - player.getEyeHeight(), camera.z, yaw, pitch);
            });
        }
        mc.player.getAbilities().flying = true;
        mc.player.setPos(camera.x, camera.y - mc.player.getEyeHeight(), camera.z);
        mc.player.setYRot(yaw);
        mc.player.setXRot(pitch);
        mc.player.setDeltaMovement(Vec3.ZERO);
        mc.options.hideGui = true;
        mc.getToasts().clear();
        if (++shown < (stage == 0 ? 200 : 110)) return;
        var dir0 = mc.gameDirectory.toPath().resolve("turbine-pump-shots").resolve(label());
        java.nio.file.Files.createDirectories(dir0);
        var file = dir0.resolve(pumpShot ? "rfpt-aux-oil-pump.png" : oilShot ? "rfpt-oil-piping.png" : MACHINES[machine] + "-" + VIEWS[view] + ".png");
        CheckShots.save(mc, file);
        LogUtils.getLogger().info("TURBINE PUMP SHOT: {}", file.toAbsolutePath());
        requested = false;
        if (++stage == MACHINES.length * VIEWS.length + 2) {
            LogUtils.getLogger().info("TURBINE PUMP SHOTS PASS: {} pictures, every port's first pipe joined to its flange, the feed pump turbine's oil piped to the main oil tank and back", stage);
            mc.options.hideGui = false;
            mc.stop();
        }
    }

    /**
     * The feed pump turbine piped to the main turbine's oil system: a Main Oil Tank's suction outlet to the auxiliary oil pump, the pump to
     * the turbine's supply connection, and the turbine's drain into the tank's return line upstream of an Oil Filter Housing. Fails if a
     * pipe does not join its flange or the oil network does not read the loop.
     */
    private static void oilPiping(ServerLevel l, PumpAssemblyBlock tfp, BlockState ts) {
        var oil = BwrBlocks.LUBE_OIL_PIPE.get();
        java.util.function.BiConsumer<BlockPos, BlockPos> run = (a, b) -> { for (var p : BlockPos.betweenClosed(a, b)) l.setBlock(p, oil.defaultBlockState(), 3); };
        var aux = dev.bwr.mod.power.TurbineAuxBlock.FACING;
        dev.bwr.mod.power.RftAuxOilPumpBlock.place(l, TFP.offset(0, 0, 4), Direction.NORTH);   // the pump cell, its motor one block east
        l.setBlock(TFP.offset(0, 1, 8), BwrBlocks.MAIN_OIL_TANK.get().defaultBlockState().setValue(aux, Direction.EAST), 3);
        l.setBlock(TFP.offset(-2, 1, 8), BwrBlocks.OIL_FILTER_HOUSING.get().defaultBlockState().setValue(aux, Direction.EAST), 3);
        run.accept(TFP.offset(0, 0, 2), TFP.offset(0, 0, 3));                       // pump discharge to the supply connection
        run.accept(TFP.offset(0, 0, 5), TFP.offset(0, 0, 8));                       // tank suction outlet (below the tank) to the pump
        l.setBlock(TFP.offset(-1, 1, 8), oil.defaultBlockState(), 3);               // tank return inlet to the housing's outlet
        run.accept(TFP.offset(-3, 1, 8), TFP.offset(-6, 1, 8));                     // the main return line, coming from the turbine train's drains
        run.accept(TFP.offset(2, 0, 2), TFP.offset(2, 0, 10));                      // the turbine's drain, round the south...
        run.accept(TFP.offset(2, 0, 10), TFP.offset(-3, 0, 10));
        run.accept(TFP.offset(-3, 0, 10), TFP.offset(-3, 0, 9));
        l.setBlock(TFP.offset(-3, 1, 9), oil.defaultBlockState(), 3);               // ...into the return line upstream of the filter
        for (var p : BlockPos.betweenClosed(TFP.offset(-6, 0, 2), TFP.offset(2, 1, 10)))
            if (l.getBlockState(p).is(oil)) l.setBlock(p.immutable(), oil.stateWithConnections(l, p), 3);
        if (l.getBlockEntity(TFP.offset(0, 1, 8)) instanceof dev.bwr.mod.power.TurbineAuxBlockEntity tank) tank.addOil(15_000);
        for (var role : new dev.bwr.mod.piping.OilLineNetwork.Role[]{dev.bwr.mod.piping.OilLineNetwork.Role.RFT_SUPPLY, dev.bwr.mod.piping.OilLineNetwork.Role.RFT_DRAIN}) {
            var cell = tfp.oilPortPosition(TFP, ts, role);
            var face = tfp.oilPortFace(ts, role);
            var first = l.getBlockState(cell.relative(face));
            if (!first.is(oil) || !first.getValue(net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION.get(face.getOpposite())))
                throw new IllegalStateException("Lube Oil Pipe does not join the " + role + " connection at " + cell + " " + face + ": " + first);
        }
        var supply = dev.bwr.mod.piping.OilLineNetwork.survey(l, tfp.oilPortPosition(TFP, ts, dev.bwr.mod.piping.OilLineNetwork.Role.RFT_SUPPLY), tfp.oilPortFace(ts, dev.bwr.mod.piping.OilLineNetwork.Role.RFT_SUPPLY));
        var drain = dev.bwr.mod.piping.OilLineNetwork.survey(l, tfp.oilPortPosition(TFP, ts, dev.bwr.mod.piping.OilLineNetwork.Role.RFT_DRAIN), tfp.oilPortFace(ts, dev.bwr.mod.piping.OilLineNetwork.Role.RFT_DRAIN));
        if (!supply.reaches(dev.bwr.mod.piping.OilLineNetwork.Role.RFT_PUMP_DISCHARGE) || !drain.reaches(dev.bwr.mod.piping.OilLineNetwork.Role.TANK_RETURN, TFP.offset(0, 1, 8)) || drain.filters.isEmpty()
                || supply.reaches(dev.bwr.mod.piping.OilLineNetwork.Role.TANK_RETURN))
            throw new IllegalStateException("The feed pump turbine's oil loop is not what was piped: supply " + supply.live + ", drain " + drain.live + ", filters " + drain.filters);
    }

    /** Two pipe segments outward from a port; the first must connect back to the machine face. */
    private static void pipes(ServerLevel l, BlockPos port, Direction face, AssemblyPort role) {
        for (int n = 1; n <= 2; n++) {
            var p = port.relative(face, n);
            BlockState pipe = role.isSteam() ? BwrBlocks.PRESSURISED_TUBE.get().stateWithConnections(l, p)
                    : BwrBlocks.HIGH_PRESSURE_WATER_PIPE.get().stateWithConnections(l, p);
            l.setBlock(p, pipe, 3);
        }
        var first = l.getBlockState(port.relative(face));
        var property = switch (face.getOpposite()) {
            case DOWN -> net.minecraft.world.level.block.PipeBlock.DOWN;
            case UP -> net.minecraft.world.level.block.PipeBlock.UP;
            case NORTH -> net.minecraft.world.level.block.PipeBlock.NORTH;
            case SOUTH -> net.minecraft.world.level.block.PipeBlock.SOUTH;
            case WEST -> net.minecraft.world.level.block.PipeBlock.WEST;
            case EAST -> net.minecraft.world.level.block.PipeBlock.EAST;
        };
        if (!first.hasProperty(property) || !first.getValue(property))
            throw new IllegalStateException("Pipe does not join the " + role + " flange at " + port + " " + face + ": " + first);
    }
}
