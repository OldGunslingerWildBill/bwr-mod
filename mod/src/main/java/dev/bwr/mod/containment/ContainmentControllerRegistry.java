package dev.bwr.mod.containment;

import dev.bwr.mod.BwrMod;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** Loaded controller index. Edits visit one chunk's controllers, not every room. */
@EventBusSubscriber(modid = BwrMod.MOD_ID)
public final class ContainmentControllerRegistry {
    private ContainmentControllerRegistry() {}

    private static final Map<Level, Set<BlockPos>> ACTIVE = new WeakHashMap<>();
    private static final Map<Level, Map<Long, Set<BlockPos>>> BY_CHUNK = new WeakHashMap<>();
    /** Reactor position to the controller that linked it last (not saved: a fresh session has no memory). */
    private static final Map<Level, Map<BlockPos, BlockPos>> LAST_LINK = new WeakHashMap<>();

    static void register(ContainmentControllerBlockEntity controller) {
        Level level = controller.getLevel();
        if (level != null && !level.isClientSide())
            ACTIVE.computeIfAbsent(level, unused -> new HashSet<>())
                    .add(controller.getBlockPos().immutable());
    }

    static void unregister(ContainmentControllerBlockEntity controller) {
        Level level = controller.getLevel();
        if (level == null) return;
        Set<BlockPos> active = ACTIVE.get(level);
        if (active != null) active.remove(controller.getBlockPos());
        unindex(controller);
    }

    static void index(ContainmentControllerBlockEntity controller) {
        register(controller);
        unindex(controller);
        Level level = controller.getLevel();
        if (level == null || controller.interiorMin() == null || controller.interiorMax() == null) return;
        Map<Long, Set<BlockPos>> chunks = BY_CHUNK.computeIfAbsent(level, unused -> new HashMap<>());
        int depth = ContainmentConfig.STRENGTH_SCAN_DEPTH.get();
        BlockPos min = controller.interiorMin();
        BlockPos max = controller.interiorMax();
        for (int cx = (min.getX() - depth) >> 4; cx <= (max.getX() + depth) >> 4; cx++)
            for (int cz = (min.getZ() - depth) >> 4; cz <= (max.getZ() + depth) >> 4; cz++) {
                long chunk = ChunkPos.asLong(cx, cz);
                chunks.computeIfAbsent(chunk, unused -> new HashSet<>()).add(controller.getBlockPos().immutable());
                controller.indexedChunks().add(chunk);
            }
    }

    private static void unindex(ContainmentControllerBlockEntity controller) {
        Level level = controller.getLevel();
        Map<Long, Set<BlockPos>> chunks = level == null ? null : BY_CHUNK.get(level);
        if (chunks != null) for (long chunk : controller.indexedChunks()) {
            Set<BlockPos> positions = chunks.get(chunk);
            if (positions == null) continue;
            positions.remove(controller.getBlockPos());
            if (positions.isEmpty()) chunks.remove(chunk);
        }
        controller.indexedChunks().clear();
    }

    /**
     * At most the controllers whose bounds cover this chunk are examined. A
     * rating recompute keeps the previous weakest spot, so a sealed room stays
     * linked through it; only a survey that finds a leak, or removing the
     * controller, makes the reactor uncontained. The saved link list covers the
     * ticks after a reload before the interior cells have been surveyed again;
     * the live check covers a reactor formed since the last survey.
     */
    public static ContainmentControllerBlockEntity linkedReactor(Level level, BlockPos reactorPos) {
        var found = findLinked(level, reactorPos);
        if (found != null && !level.isClientSide())
            LAST_LINK.computeIfAbsent(level, unused -> new HashMap<>()).put(reactorPos.immutable(), found.getBlockPos().immutable());
        return found;
    }

    /**
     * The controller that linked this reactor the last time one did, if its chunk is unloaded or it has not registered yet:
     * then "no linked room" means "not available right now", not "no containment" and not "the wall is open", and the reactor
     * keeps the containment state it had. False once that controller is loaded (a loaded controller that is not sealed is an open
     * wall) or gone.
     */
    public static boolean linkUnavailable(Level level, BlockPos reactorPos) {
        Map<BlockPos, BlockPos> links = LAST_LINK.get(level);
        BlockPos controller = links == null ? null : links.get(reactorPos);
        if (controller == null) return false;
        if (!level.isLoaded(controller)) return true;
        Set<BlockPos> active = ACTIVE.get(level);
        return level.getBlockEntity(controller) instanceof ContainmentControllerBlockEntity room && !room.isRemoved()
                && (active == null || !active.contains(controller));
    }

    private static ContainmentControllerBlockEntity findLinked(Level level, BlockPos reactorPos) {
        Map<Long, Set<BlockPos>> chunks = BY_CHUNK.get(level);
        if (chunks == null) return null;
        Set<BlockPos> candidates = chunks.get(ChunkPos.asLong(reactorPos));
        if (candidates == null) return null;
        Set<BlockPos> active = ACTIVE.get(level);
        if (active == null) return null;
        for (BlockPos pos : candidates) {
            if (!active.contains(pos) || !level.isLoaded(pos)) continue;
            ContainmentControllerBlockEntity controller = level.getBlockEntity(pos)
                    instanceof ContainmentControllerBlockEntity found ? found : null;
            if (controller != null && !controller.isRemoved() && level.isLoaded(pos)
                    && controller.isSealed() && controller.weakestSpot() != null
                    && (controller.linkedReactors().contains(reactorPos)
                        || controller.encloses(reactorPos))) return controller;
        }
        return null;
    }

    /** The sealed room whose surveyed interior holds or touches this position, or null. */
    public static ContainmentControllerBlockEntity roomAt(Level level, BlockPos pos) {
        Map<Long, Set<BlockPos>> chunks = BY_CHUNK.get(level);
        if (chunks == null) return null;
        Set<BlockPos> candidates = chunks.get(ChunkPos.asLong(pos));
        Set<BlockPos> active = ACTIVE.get(level);
        if (candidates == null || active == null) return null;
        for (BlockPos at : candidates) {
            if (!active.contains(at) || !level.isLoaded(at)) continue;
            if (level.getBlockEntity(at) instanceof ContainmentControllerBlockEntity room
                    && !room.isRemoved() && room.isSealed() && room.encloses(pos)) return room;
        }
        return null;
    }

    /** Retain the surveyed room's smaller aperture when its sole reported breach is a forced airlock. */
    public static ContainmentControllerBlockEntity forcedAirlockFor(Level level, BlockPos reactorPos) {
        Map<Long, Set<BlockPos>> chunks = BY_CHUNK.get(level);
        if (chunks == null) return null;
        Set<BlockPos> candidates = chunks.get(ChunkPos.asLong(reactorPos));
        Set<BlockPos> active = ACTIVE.get(level);
        if (candidates == null || active == null) return null;
        for (BlockPos pos : candidates) {
            if (!active.contains(pos) || !level.isLoaded(pos)) continue;
            if (level.getBlockEntity(pos) instanceof ContainmentControllerBlockEntity controller
                    && !controller.isRemoved() && controller.isForcedAirlockLeak()
                    && (controller.linkedReactors().contains(reactorPos)
                        || controller.encloses(reactorPos))) return controller;
        }
        return null;
    }

    public static void changed(Level level, BlockPos edited) {
        if (level.isClientSide()) return;
        Map<Long, Set<BlockPos>> chunks = BY_CHUNK.get(level);
        if (chunks == null) return;
        Set<BlockPos> candidates = chunks.get(ChunkPos.asLong(edited));
        if (candidates == null) return;
        Set<BlockPos> active = ACTIVE.get(level);
        if (active == null) return;
        for (BlockPos pos : candidates) {
            if (!active.contains(pos) || !level.isLoaded(pos)) continue;
            ContainmentControllerBlockEntity controller = level.getBlockEntity(pos)
                    instanceof ContainmentControllerBlockEntity found ? found : null;
            if (controller != null && controller.watches(edited)) controller.blockChanged(edited);
        }
    }

    /** A datapack strength change invalidates ratings without rebuilding room geometry. */
    static void strengthsReloaded() {
        for (var entry : ACTIVE.entrySet()) {
            Level level = entry.getKey();
            for (BlockPos pos : entry.getValue())
                if (level.isLoaded(pos)
                        && level.getBlockEntity(pos) instanceof ContainmentControllerBlockEntity controller)
                    controller.markStrengthDirty();
        }
    }

    @SubscribeEvent
    public static void placed(BlockEvent.EntityPlaceEvent event) {
        if (event.getLevel() instanceof Level level) changed(level, event.getPos());
    }

    @SubscribeEvent
    public static void broken(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof Level level) changed(level, event.getPos());
    }
}
