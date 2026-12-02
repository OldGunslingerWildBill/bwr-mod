package dev.bwr.mod.devtest;

import dev.bwr.mod.BwrMod;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.suppression.SuppressionPoolBlockEntity;
import net.minecraft.client.CameraType;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockModelShaper;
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
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.model.data.ModelData;

/**
 * Alpha.63 containment pictures: the ring-shaped suppression pool (open and roofed, from above and at an angle, and with
 * part of the roof cut away to see the water) and the hydrogen recombiner beside a player. Test harness only; BatchCheck id
 * "containment" (-Dbwr.containmentClientCheck=true). Pictures go to suppression-check-style folder "containment-check".
 */
@EventBusSubscriber(modid = BwrMod.MOD_ID, value = Dist.CLIENT)
public final class ContainmentClientCheck {
    private ContainmentClientCheck() {}

    private static final BlockPos OPEN = new BlockPos(160, 190, 160), ROOFED = new BlockPos(200, 190, 160),
            PAR = new BlockPos(160, 190, 230);
    private static final String[] NAMES = { "ring-open-top", "ring-open-angle", "ring-roofed-top", "ring-roofed-angle",
            "ring-roofed-cutaway", "recombiner-with-player", "recombiner-closeup" };
    private static boolean started, requested, warming;
    private static int age, joined, stage, shown, warmTicks;

    private static Vec3 at(BlockPos o, double x, double y, double z) { return new Vec3(o.getX() + x, o.getY() + y, o.getZ() + z); }

    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        if (!Boolean.getBoolean("bwr.containmentClientCheck")) return;
        var mc = Minecraft.getInstance();
        if (++age > 4000) throw new IllegalStateException("Containment client timeout: stage " + stage);
        if (!started && mc.screen != null && mc.getOverlay() == null) {
            started = true;
            mc.options.pauseOnLostFocus = false; mc.options.cloudStatus().set(CloudStatus.OFF);
            mc.options.fov().set(60); mc.options.guiScale().set(2);
            mc.createWorldOpenFlows().createFreshLevel("bwr-containment-check-" + System.currentTimeMillis(),
                    new LevelSettings("Containment check", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(),
                            WorldDataConfiguration.DEFAULT), new WorldOptions(0, false, false),
                    r -> r.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).createWorldDimensions(), mc.screen);
            return;
        }
        if (mc.player == null || mc.level == null || mc.getSingleplayerServer() == null || ++joined < 40) return;
        if (!warming) {
            warming = true;
            mc.getSingleplayerServer().execute(() -> {
                var l = mc.getSingleplayerServer().overworld();
                for (int x = 6; x <= 16; x++) for (int z = 6; z <= 16; z++) { l.setChunkForced(x, z, true); l.getChunk(x, z); }
            });
            return;
        }
        if (++warmTicks < 100) return;

        Vec3 camera, target;
        switch (stage) {
            case 0 -> { camera = at(OPEN, 7.5, 30, 7.4); target = at(OPEN, 7.5, 0, 7.5); }
            case 1 -> { camera = at(OPEN, -9, 15, -9); target = at(OPEN, 7.5, 2, 7.5); }
            case 2 -> { camera = at(ROOFED, 7.5, 30, 7.4); target = at(ROOFED, 7.5, 0, 7.5); }
            case 3 -> { camera = at(ROOFED, -9, 15, -9); target = at(ROOFED, 7.5, 2, 7.5); }
            case 4 -> { camera = at(ROOFED, 7.5, 24, -10); target = at(ROOFED, 7.5, 3, 5); }
            case 5 -> { camera = at(PAR, 1.5, 3.2, -3.5); target = at(PAR, 2.2, 1.8, 1.5); }
            default -> { camera = at(PAR, 5.8, 2.3, 4.2); target = at(PAR, 3.0, 0.6, 1.5); }
        }
        var delta = target.subtract(camera);
        float yaw = (float) (Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90);
        float pitch = (float) -Math.toDegrees(Math.atan2(delta.y, Math.hypot(delta.x, delta.z)));
        // Stage 5 is third person: the player stands beside the unit and faces south.
        Vec3 playerPos = at(PAR, 0.5, 1, 0.5);
        if (!requested) {
            requested = true; shown = 0; int selected = stage;
            var server = mc.getSingleplayerServer(); var uuid = mc.player.getUUID();
            server.execute(() -> {
                var player = server.getPlayerList().getPlayer(uuid); var l = player.serverLevel();
                player.setNoGravity(true); player.getAbilities().flying = true; player.onUpdateAbilities();
                try {
                    if (selected == 0) {
                        for (var o : new BlockPos[] { OPEN, ROOFED }) {
                            var pool = A63RingPoolTests.buildRing(l, o, o == ROOFED, true);
                            if (!pool.isFormed()) throw new AssertionError("ring did not form: " + pool.statusLines());
                            // Something in the pit, so a drawing over the pit would show.
                            for (var p : BlockPos.betweenClosed(o.offset(6, 1, 6), o.offset(8, 3, 8)))
                                l.setBlock(p, Blocks.ORANGE_CONCRETE.defaultBlockState(), 3);
                            pool.pool().fromArray(new dev.bwr.core.pool.SuppressionPool(360_000, 40).toArray());
                            pool.pool().resizeCapacityKeepingInventory(480_000);
                            l.sendBlockUpdated(pool.getBlockPos(), pool.getBlockState(), pool.getBlockState(), 3);
                        }
                        for (var p : BlockPos.betweenClosed(PAR.offset(-6, -1, -6), PAR.offset(12, -1, 8)))
                            l.setBlock(p, Blocks.SMOOTH_STONE.defaultBlockState(), 3);
                        l.setBlock(PAR.offset(2, 0, 1), BwrBlocks.HYDROGEN_RECOMBINER.get().defaultBlockState(), 3);
                        l.setBlock(PAR.offset(3, 0, 1), BwrBlocks.HYDROGEN_RECOMBINER.get().defaultBlockState(), 3);
                    }
                    player.closeContainer();
                    if (selected == 5) player.connection.teleport(playerPos.x, playerPos.y, playerPos.z, 0f, 5f);
                    else player.connection.teleport(camera.x, camera.y, camera.z, yaw, pitch);
                    l.setDayTime(6000); l.setWeatherParameters(6000, 0, false, false);
                } catch (Exception ex) { throw new IllegalStateException(ex); }
            });
        }
        ++shown;
        if (stage == 4 && shown == 2) {
            // Cut a strip of roof away on the CLIENT only (breaking it on the server would un-form the pool, as it should).
            for (int x = 1; x <= 13; x++) for (int z = 1; z <= 3; z++)
                mc.level.setBlock(ROOFED.offset(x, 5, z), Blocks.AIR.defaultBlockState(), 2);
        }
        if (stage != 4 && shown == 30) {
            // The fixtures are built in bulk just before the camera moves; send the chunks again once their light has settled.
            var server = mc.getSingleplayerServer(); var uuid = mc.player.getUUID();
            server.execute(() -> {
                var player = server.getPlayerList().getPlayer(uuid); var l = player.serverLevel();
                for (int x = 9; x <= 14; x++) for (int z = 9; z <= 15; z++) {
                    player.connection.send(new net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket(
                            l.getChunk(x, z), l.getChunkSource().getLightEngine(), null, null));
                }
            });
        }
        if (stage == 5) mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        else mc.options.setCameraType(CameraType.FIRST_PERSON);
        if (shown < (stage == 4 ? 12 : 90)) return;
        if (stage <= 3) {
            var origin = stage < 2 ? OPEN : ROOFED;
            var pool = (SuppressionPoolBlockEntity) mc.level.getBlockEntity(origin.offset(7, 2, 0));
            if (pool == null || !pool.visualFormed || pool.visualInnerMin == null || pool.visualInnerMax == null)
                throw new AssertionError("ring visual state missing on the client at stage " + stage);
        }
        if (stage >= 5) {
            var state = BwrBlocks.HYDROGEN_RECOMBINER.get().defaultBlockState();
            var model = mc.getModelManager().getModel(BlockModelShaper.stateToModelLocation(state)); int count = 0;
            for (int i = 0; i < 7; i++) for (var q : model.getQuads(state, i == 6 ? null : Direction.values()[i],
                    net.minecraft.util.RandomSource.create(42), ModelData.EMPTY, null)) {
                count++;
                if (q.getSprite().contents().name().getPath().equals("missingno")) throw new AssertionError("recombiner model has a missing texture");
            }
            if (model == mc.getModelManager().getMissingModel() || count == 0) throw new AssertionError("recombiner model missing");
        }
        if (stage != 5) { mc.player.setPos(camera.x, camera.y, camera.z); mc.player.setYRot(yaw); mc.player.setXRot(pitch); }
        mc.player.setDeltaMovement(Vec3.ZERO); mc.options.hideGui = true; mc.getToasts().clear();
        if (stage == 5) { mc.player.setYRot(0f); mc.player.setXRot(5f); }
        if (shown < (stage == 4 ? 16 : 100)) return;
        try {
            var dir = mc.gameDirectory.toPath().resolve("containment-check");
            java.nio.file.Files.createDirectories(dir);
            CheckShots.save(mc, dir.resolve(NAMES[stage] + ".png"));
        } catch (java.io.IOException ex) { throw new IllegalStateException(ex); }
        com.mojang.logging.LogUtils.getLogger().info("CONTAINMENT CLIENT CHECK: {}", NAMES[stage]);
        requested = false;
        if (++stage == NAMES.length) {
            com.mojang.logging.LogUtils.getLogger().info("CONTAINMENT CLIENT CHECK PASS: ring pool open and roofed, recombiner model");
            BatchCheck.stop(mc);
        }
    }
}
