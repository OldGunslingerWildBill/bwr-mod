package dev.bwr.mod.devtest;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import dev.bwr.mod.BwrMod;
import dev.bwr.mod.client.BwrKeys;
import dev.bwr.mod.power.LubeOilValveBlock;
import dev.bwr.mod.power.LubeOilValveBlockEntity;
import dev.bwr.mod.power.client.LubeOilValveRenderer;
import dev.bwr.mod.registry.BwrBlocks;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Path;

/**
 * The Lube Oil Valve on a real client (TURBINE-AUX.md): its handwheel turned by the mouse wheel the way a player does it, the
 * animation of the handwheel, the scale's pointer and the dome indicator, and the pictures. {@code -PbwrOilValveShots} (or {@code -PbwrCheckBatch=oilvalve}); it writes
 * {@code run/turbineModelCheck/oil-valve-shots/}: {@code oil-valve-positions.png} (five valves at steps 0, 3, 6, 9 and 11),
 * {@code oil-valve-post-indicator.png} (the one at step 6, close up) and {@code frames/frame-NNN.png}, one a tick while a valve is
 * scrolled from shut to wide open (an mp4 is made of them outside the game).
 *
 * <p>What it requires: the body, wheel, pointer, dome and item models are baked and the renderer is the valve's; a scroll with no wheel
 * key held leaves the valve alone and is the hotbar's; with the key held each notch up is one step on the server, the event is
 * taken (the hotbar stays), and the client's block state follows; while a step is under way the drawn position is between the two
 * steps (the animation); a twelfth notch at step 11 moves nothing; a notch down shuts one step; the wheel key's press on the
 * valve is not a Pick Block.
 */
@EventBusSubscriber(modid = BwrMod.MOD_ID, value = Dist.CLIENT)
public final class OilValveShots {
    private static final int FY = 120;
    private static final int[] STEPS = {0, 3, 6, 9, 11};
    /** The row of five, flange to flange (x 206 to 210), and the one that is scrolled, all facing west: the pipe runs along X, the scale looks south (at the camera) and the handwheel is on the north side. */
    private static final BlockPos ROW = new BlockPos(206, FY, 200), SCROLLED = new BlockPos(220, FY, 200);
    private static final InputConstants.Key MIDDLE = InputConstants.Type.MOUSE.getOrCreate(GLFW.GLFW_MOUSE_BUTTON_MIDDLE);
    private static final int TICKS_PER_NOTCH = 8;

    private record View(Vec3 centre, Vec3 dir, double distance) {
        Vec3 camera() { return centre.add(dir.normalize().scale(distance)); }
    }

    private static final View POSITIONS = new View(new Vec3(208.5, FY + .6, 200.5), new Vec3(0, .3, 1), 3.3);
    private static final View CLOSE_UP = new View(new Vec3(208.5, FY + .8, 200.5), new Vec3(.45, .5, 1), 1.2);
    private static final View SCROLL = new View(new Vec3(220.5, FY + .72, 200.5), new Vec3(.5, .55, 1), 1.6);

    private static boolean started, built;
    private static int age, joined, phase, t, notch, frame, slotBefore;
    private static boolean sawBetween;

    private OilValveShots() {}

    private static boolean on() { return System.getProperty("bwr.oilValveShots") != null; }

    private static void require(boolean ok, String what) {
        if (!ok) throw new IllegalStateException("OIL VALVE CLIENT CHECK FAIL: " + what);
    }

    private static Path dir(Minecraft mc) { return mc.gameDirectory.toPath().resolve("oil-valve-shots"); }

    private static void build(ServerLevel l) {
        for (var p : BlockPos.betweenClosed(new BlockPos(198, FY - 1, 194), new BlockPos(226, FY - 1, 206))) l.setBlock(p, Blocks.SMOOTH_STONE.defaultBlockState(), 3);
        for (var p : BlockPos.betweenClosed(new BlockPos(198, FY, 194), new BlockPos(226, FY + 4, 206))) l.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
        // A light wall behind the valves so the handwheels stand out.
        for (var p : BlockPos.betweenClosed(new BlockPos(198, FY, 197), new BlockPos(226, FY + 3, 197))) l.setBlock(p, Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState(), 3);
        var valve = BwrBlocks.LUBE_OIL_VALVE.get().defaultBlockState().setValue(LubeOilValveBlock.FACING, Direction.WEST);
        for (int i = 0; i < STEPS.length; i++) l.setBlock(ROW.east(i), LubeOilValveBlock.withStep(valve, STEPS[i]), 3);
        l.setBlock(SCROLLED, LubeOilValveBlock.withStep(valve, 0), 3);
        for (int x : new int[] {ROW.getX() - 2, ROW.getX() - 1, ROW.getX() + 5, ROW.getX() + 6, SCROLLED.getX() - 2, SCROLLED.getX() - 1, SCROLLED.getX() + 1, SCROLLED.getX() + 2}) l.setBlock(new BlockPos(x, FY, 200), BwrBlocks.LUBE_OIL_PIPE.get().defaultBlockState(), 3);
        for (int x = ROW.getX() - 2; x <= SCROLLED.getX() + 2; x++) {
            var p = new BlockPos(x, FY, 200);
            if (l.getBlockState(p).is(BwrBlocks.LUBE_OIL_PIPE.get())) l.setBlock(p, BwrBlocks.LUBE_OIL_PIPE.get().stateWithConnections(l, p), 3);
        }
    }

    private static void place(Minecraft mc, View view, boolean teleport) {
        Vec3 camera = view.camera();
        var delta = view.centre().subtract(camera);
        float yaw = (float) (Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90);
        float pitch = (float) -Math.toDegrees(Math.atan2(delta.y, Math.hypot(delta.x, delta.z)));
        if (teleport) {
            var server = mc.getSingleplayerServer();
            var uuid = mc.player.getUUID();
            boolean build = !built;
            built = true;
            server.execute(() -> {
                var player = server.getPlayerList().getPlayer(uuid);
                var l = player.serverLevel();
                player.setNoGravity(true);
                player.getAbilities().flying = true;
                player.onUpdateAbilities();
                player.getInventory().clearContent();
                if (build) {
                    build(l);
                    l.setDayTime(6000);
                    l.setWeatherParameters(6000, 0, false, false);
                    l.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
                }
                player.connection.teleport(camera.x, camera.y - player.getEyeHeight(), camera.z, yaw, pitch);
            });
        }
        mc.player.getAbilities().flying = true;
        mc.player.setPos(camera.x, camera.y - mc.player.getEyeHeight(), camera.z);
        mc.player.setYRot(yaw);
        mc.player.setXRot(pitch);
        mc.player.yRotO = yaw;
        mc.player.xRotO = pitch;
        mc.player.yHeadRot = yaw;
        mc.player.setDeltaMovement(Vec3.ZERO);
        mc.getToasts().clear();
    }

    private static int serverStep(Minecraft mc, BlockPos pos) {
        var server = mc.getSingleplayerServer();
        return server.submit(() -> LubeOilValveBlock.step(server.overworld().getBlockState(pos))).join();
    }

    private static LubeOilValveBlockEntity valve(Minecraft mc, BlockPos pos) {
        require(mc.level.getBlockEntity(pos) instanceof LubeOilValveBlockEntity, "the client has no valve at " + pos + ": " + mc.level.getBlockState(pos));
        return (LubeOilValveBlockEntity) mc.level.getBlockEntity(pos);
    }

    /** The mouse wheel the way the game takes it: MouseHandler.onScroll fires the NeoForge event, then scrolls the hotbar unless it was cancelled. */
    private static void wheel(Minecraft mc, double delta) throws Exception {
        var onScroll = MouseHandler.class.getDeclaredMethod("onScroll", long.class, double.class, double.class);
        onScroll.setAccessible(true);
        onScroll.invoke(mc.mouseHandler, mc.getWindow().getWindow(), 0.0, delta);
    }

    private static void keyedWheel(Minecraft mc, double delta) throws Exception {
        KeyMapping.set(MIDDLE, true);
        wheel(mc, delta);
        KeyMapping.set(MIDDLE, false);
    }

    private static void verifyModels(Minecraft mc) {
        require(BwrKeys.WHEEL_TURN.getKey().equals(MIDDLE), "the wheel key is not on the middle button by default");
        var missing = mc.getModelManager().getMissingModel();
        var random = RandomSource.create(0);
        for (var id : new net.minecraft.client.resources.model.ModelResourceLocation[] {LubeOilValveRenderer.WHEEL, LubeOilValveRenderer.POINTER, LubeOilValveRenderer.DOME}) {
            var model = mc.getModelManager().getModel(id);
            require(model != missing && !model.getQuads(null, null, random, ModelData.EMPTY, null).isEmpty(), "the moving part " + id + " is not baked");
        }
        boolean legends = mc.getModelManager().getModel(LubeOilValveRenderer.DOME).getQuads(null, null, random, ModelData.EMPTY, null).stream()
                .anyMatch(q -> q.getSprite().contents().name().getPath().equals("block/lube_oil_valve/dome"));
        require(legends, "the dome does not carry its SHUT/OPEN texture");
        require(mc.getBlockEntityRenderDispatcher().getRenderer(valve(mc, SCROLLED)) instanceof LubeOilValveRenderer, "the valve's block entity has no LubeOilValveRenderer");
        for (int i = 0; i < STEPS.length; i++) {
            var pos = ROW.east(i);
            var state = mc.level.getBlockState(pos);
            require(state.is(BwrBlocks.LUBE_OIL_VALVE.get()) && LubeOilValveBlock.step(state) == STEPS[i], "the valve at " + pos + " should be at step " + STEPS[i] + ": " + state);
            require(!mc.getBlockRenderer().getBlockModel(state).getQuads(state, null, random, ModelData.EMPTY, null).isEmpty(), "step " + STEPS[i] + " has no body model");
            var be = valve(mc, pos);
            require(be.shownStep(0) == STEPS[i] && !be.moving(), "a valve at rest is drawn at its step: " + be.shownStep(0) + " for " + STEPS[i]);
        }
        var item = mc.getItemRenderer().getModel(new ItemStack(BwrBlocks.LUBE_OIL_VALVE.get()), mc.level, null, 0);
        require(item != missing && !item.getQuads(null, null, random, ModelData.EMPTY, null).isEmpty(), "the valve's item has no model");
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) throws Exception {
        if (!on()) return;
        var mc = Minecraft.getInstance();
        if (++age > 6000) throw new IllegalStateException("Oil valve shots timed out in phase " + phase);
        if (!started && mc.screen != null && mc.getOverlay() == null) {
            started = true;
            mc.options.pauseOnLostFocus = false;
            mc.options.cloudStatus().set(CloudStatus.OFF);
            mc.options.fov().set(60);
            mc.options.renderDistance().set(8);
            mc.createWorldOpenFlows().createFreshLevel("bwr-oil-valve-shots-" + System.currentTimeMillis(),
                    new LevelSettings("Oil valve shots", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                    new WorldOptions(0, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).createWorldDimensions(), mc.screen);
            return;
        }
        if (mc.player == null || mc.level == null || mc.getSingleplayerServer() == null || ++joined < 40) return;
        View view = phase == 0 ? POSITIONS : phase == 1 ? CLOSE_UP : SCROLL;
        place(mc, view, t == 0);
        mc.options.hideGui = phase < 2;
        t++;
        switch (phase) {
            case 0 -> {
                if (t == 80) {
                    // Newly built sections far from spawn can reach the client before their sky light does (PipeShots): send them again.
                    var server = mc.getSingleplayerServer();
                    var uuid = mc.player.getUUID();
                    server.execute(() -> {
                        var player = server.getPlayerList().getPlayer(uuid);
                        var l = player.serverLevel();
                        for (int x = 12; x <= 14; x++)
                            for (int z = 11; z <= 13; z++)
                                player.connection.send(new net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket(
                                        l.getChunk(x, z), l.getChunkSource().getLightEngine(), null, null));
                    });
                }
                if (t < 220) return;
                verifyModels(mc);
                java.nio.file.Files.createDirectories(dir(mc).resolve("frames"));
                CheckShots.save(mc, dir(mc).resolve("oil-valve-positions.png"));
                next();
            }
            case 1 -> {
                if (t < 60) return;
                CheckShots.save(mc, dir(mc).resolve("oil-valve-post-indicator.png"));
                next();
            }
            case 2 -> {
                // Settle, then: a scroll with no wheel key is the hotbar's and leaves the valve alone.
                if (t < 60) return;
                mc.gameRenderer.pick(1.0f);
                require(mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(SCROLLED),
                        "the crosshair is not on the valve: " + mc.hitResult);
                slotBefore = mc.player.getInventory().selected;
                var plain = new InputEvent.MouseScrollingEvent(0.0, 1.0, false, false, false, 0.0, 0.0);
                NeoForge.EVENT_BUS.post(plain);
                require(!plain.isCanceled(), "a scroll over the valve with no wheel key held was taken");
                wheel(mc, 1.0);
                require(mc.player.getInventory().selected != slotBefore, "a scroll with no wheel key did not scroll the hotbar");
                slotBefore = mc.player.getInventory().selected;
                // The wheel key's press on the valve is not a Pick Block (the middle button is both).
                var pick = new InputEvent.InteractionKeyMappingTriggered(2, mc.options.keyPickItem, InteractionHand.MAIN_HAND);
                NeoForge.EVENT_BUS.post(pick);
                require(pick.isCanceled(), "the wheel key pressed on the valve picked the block");
                next();
            }
            case 3 -> {
                if (t == 10) require(serverStep(mc, SCROLLED) == 0, "the scroll with no wheel key turned the valve: " + serverStep(mc, SCROLLED));
                if (t < 12) return;
                // One notch up every TICKS_PER_NOTCH ticks, a frame saved every tick.
                int since = (t - 12) % TICKS_PER_NOTCH;
                if (since == 0 && notch <= LubeOilValveBlock.MAX_STEP) {
                    if (notch > 0) {
                        // The server has taken every notch; the client's block state follows within a tick or two (saving a frame every tick slows the client).
                        int step = LubeOilValveBlock.step(mc.level.getBlockState(SCROLLED));
                        require(serverStep(mc, SCROLLED) == notch && step >= notch - 1 && step <= notch,
                                "after " + notch + " notches the valve should be at step " + notch + ": client " + step + ", server " + serverStep(mc, SCROLLED));
                    }
                    if (notch < LubeOilValveBlock.MAX_STEP) {
                        keyedWheel(mc, 1.0);
                        require(mc.player.getInventory().selected == slotBefore, "a scroll with the wheel key held also scrolled the hotbar");
                    }
                    notch++;
                }
                var be = valve(mc, SCROLLED);
                float shown = be.shownStep(0.5f);
                int state = LubeOilValveBlock.step(mc.level.getBlockState(SCROLLED));
                if (be.moving() && shown > state - 1 + 1e-3f && shown < state - 1e-3f) sawBetween = true;
                require(shown >= -1e-3f && shown <= state + 1e-3f, "the drawn position is ahead of the valve: " + shown + " at step " + state);
                if (notch > LubeOilValveBlock.MAX_STEP && since == TICKS_PER_NOTCH - 1)
                    require(state == LubeOilValveBlock.MAX_STEP, "the client's valve did not reach step 11: " + state);
                CheckShots.save(mc, dir(mc).resolve("frames").resolve(String.format("frame-%03d.png", frame++)));
                if (notch <= LubeOilValveBlock.MAX_STEP || since < TICKS_PER_NOTCH - 1) return;
                require(sawBetween, "the drawn position was never between two steps while the valve was scrolled: no animation");
                require(be.shownStep(0) == LubeOilValveBlock.MAX_STEP, "at rest wide open the stem is drawn at 11: " + be.shownStep(0));
                next();
            }
            case 4 -> {
                // Against the open stop nothing moves; one notch down shuts one step.
                if (t == 1) keyedWheel(mc, 1.0);
                if (t == 12) {
                    require(serverStep(mc, SCROLLED) == 11, "a notch up at step 11 moved the valve: " + serverStep(mc, SCROLLED));
                    keyedWheel(mc, -1.0);
                }
                if (t < 24) return;
                require(serverStep(mc, SCROLLED) == 10 && LubeOilValveBlock.step(mc.level.getBlockState(SCROLLED)) == 10,
                        "a notch down from 11 should give 10: server " + serverStep(mc, SCROLLED) + ", client " + mc.level.getBlockState(SCROLLED));
                LogUtils.getLogger().info("OIL VALVE SHOTS: {}", dir(mc).toAbsolutePath());
                LogUtils.getLogger().info("OIL VALVE CLIENT CHECK PASS: models baked, no key = hotbar, key held = one step a notch 0 to 11 with the parts drawn between steps, stops at 11, down shuts, no pick block; {} frames", frame);
                mc.options.hideGui = false;
                phase = 99;
                BatchCheck.stop(mc);
            }
            default -> { }
        }
    }

    private static void next() {
        phase++;
        t = 0;
    }
}
