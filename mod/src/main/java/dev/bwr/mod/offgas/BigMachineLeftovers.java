package dev.bwr.mod.offgas;

import dev.bwr.mod.BwrMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The cells of a dismantled {@link BigMachineBlock} that were in a chunk that was not available when the machine came down. Dismantling
 * never loads a chunk, so such a cell cannot be removed then; it waits here, saved with the level and grouped by chunk, and is removed
 * when its chunk is back.
 *
 * <p>Each entry remembers what the cell was: the block, the facing, the cell number and the machine's controller position. A cell is
 * removed only if it still is exactly that (same block, formed, same facing and cell number, and the same controller position it
 * computes for itself); anything else there now (a block a player put in its place, a cell of a machine built since) is left alone
 * and the entry is dropped. The machine's own removal ({@link BigMachineBlock#removeOthers}) drops the entries of the cells it handles,
 * so a cell is in the queue or has been handled, never both.
 *
 * <p>When a chunk with waiting cells loads, {@link ChunkEvent.Load} only marks it (touching the world inside a chunk load can deadlock
 * the chunk system); at the end of that tick the marked chunks that are loaded are processed. A chunk that only dropped below full
 * and came back fires no load event, so every {@link #SWEEP_TICKS} the queued chunks are looked up as well (only while any are queued).
 * The file is written only once something has been queued.
 */
@EventBusSubscriber(modid = BwrMod.MOD_ID)
public final class BigMachineLeftovers extends SavedData {
    public static final String NAME = "bwr_big_machine_leftovers";
    private static final SavedData.Factory<BigMachineLeftovers> FACTORY = new SavedData.Factory<>(BigMachineLeftovers::new, BigMachineLeftovers::load);
    /** Ticks between two sweeps of the queued chunks: 5 seconds. */
    public static final int SWEEP_TICKS = 100;

    /** What a waiting cell was: the block, the facing (horizontal index), the cell number, and the controller position. */
    record Cell(ResourceLocation block, int facing, int ordinal, long root) {}

    private final Map<Long, Map<Long, Cell>> byChunk = new HashMap<>();
    private final Set<Long> ready = ConcurrentHashMap.newKeySet();
    private static volatile boolean anyReady;
    private static final java.util.concurrent.atomic.AtomicLong REMOVED = new java.util.concurrent.atomic.AtomicLong();

    public static BigMachineLeftovers get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    /** Cells removed from the queue's chunks since the server started (tests, diagnostics). */
    public static long removedTotal() {
        return REMOVED.get();
    }

    public int size() {
        int n = 0;
        for (var cells : byChunk.values()) {
            n += cells.size();
        }
        return n;
    }

    public boolean contains(BlockPos pos) {
        var cells = byChunk.get(ChunkPos.asLong(pos));
        return cells != null && cells.containsKey(pos.asLong());
    }

    /** Queues a cell of a machine taken down while its chunk was not available. */
    public void add(BlockPos pos, BigMachineBlock block, net.minecraft.core.Direction facing, int ordinal, BlockPos root) {
        byChunk.computeIfAbsent(ChunkPos.asLong(pos), k -> new HashMap<>())
                .put(pos.asLong(), new Cell(BuiltInRegistries.BLOCK.getKey(block), facing.get2DDataValue(), ordinal, root.asLong()));
        setDirty();
    }

    /** Drops a queued cell: the machine's removal reached it itself, or somebody else owns the position now. */
    void forget(BlockPos pos) {
        long chunk = ChunkPos.asLong(pos);
        var cells = byChunk.get(chunk);
        if (cells != null && cells.remove(pos.asLong()) != null) {
            if (cells.isEmpty()) {
                byChunk.remove(chunk);
            }
            setDirty();
        }
    }

    /**
     * Handles the waiting cells of every loaded chunk among {@code chunks} and drops their entries; returns how many cells it removed.
     * Cells of a chunk that is not loaded stay queued. Never loads a chunk: a chunk counts as loaded only when the chunk object is there.
     */
    public int process(ServerLevel level, Iterable<Long> chunks) {
        int removed = 0;
        for (long chunkKey : chunks) {
            Map<Long, Cell> cells = byChunk.get(chunkKey);
            LevelChunk chunk = cells == null ? null : level.getChunkSource().getChunkNow(ChunkPos.getX(chunkKey), ChunkPos.getZ(chunkKey));
            if (chunk == null) {
                continue;
            }
            for (var entry : cells.entrySet()) {
                BlockPos pos = BlockPos.of(entry.getKey());
                BlockState now = chunk.getBlockState(pos);
                if (BigMachineBlock.removeLeftover(level, pos, now, entry.getValue())) {
                    removed++;
                    REMOVED.incrementAndGet();
                }
            }
            byChunk.remove(chunkKey);
            setDirty();
        }
        return removed;
    }

    /** Processes every queued chunk that is loaded now (tests). */
    public int processLoaded(ServerLevel level) {
        return process(level, new ArrayList<>(byChunk.keySet()));
    }

    @SubscribeEvent
    public static void chunkLoaded(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level && event.getChunk() instanceof LevelChunk) {
            BigMachineLeftovers data = get(level);
            long chunk = event.getChunk().getPos().toLong();
            if (data.byChunk.containsKey(chunk)) {
                data.ready.add(chunk);
                anyReady = true;
            }
        }
    }

    @SubscribeEvent
    public static void serverTick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % SWEEP_TICKS == 0) {
            for (ServerLevel level : event.getServer().getAllLevels()) {
                BigMachineLeftovers data = get(level);
                if (!data.byChunk.isEmpty()) {
                    data.processLoaded(level);
                }
            }
        }
        if (!anyReady) {
            return;
        }
        anyReady = false;
        for (ServerLevel level : event.getServer().getAllLevels()) {
            BigMachineLeftovers data = get(level);
            if (data.ready.isEmpty()) {
                continue;
            }
            var chunks = new ArrayList<>(data.ready);
            data.ready.removeAll(chunks);
            for (long chunk : chunks) {
                if (level.getChunkSource().getChunkNow(ChunkPos.getX(chunk), ChunkPos.getZ(chunk)) == null) {
                    data.ready.add(chunk); // marked as it loaded, not full yet: look again next tick
                    anyReady = true;
                }
            }
            data.process(level, chunks);
        }
    }

    @SubscribeEvent
    public static void chunkUnloaded(ChunkEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level && anyReady) {
            get(level).ready.remove(event.getChunk().getPos().toLong());
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (var cells : byChunk.values()) {
            for (var entry : cells.entrySet()) {
                CompoundTag t = new CompoundTag();
                t.putLong("Pos", entry.getKey());
                t.putString("Block", entry.getValue().block().toString());
                t.putByte("Facing", (byte) entry.getValue().facing());
                t.putInt("Cell", entry.getValue().ordinal());
                t.putLong("Root", entry.getValue().root());
                list.add(t);
            }
        }
        tag.put("Cells", list);
        return tag;
    }

    public static BigMachineLeftovers load(CompoundTag tag, HolderLookup.Provider registries) {
        BigMachineLeftovers data = new BigMachineLeftovers();
        for (Tag value : tag.getList("Cells", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) value;
            ResourceLocation block = ResourceLocation.tryParse(t.getString("Block"));
            if (block == null) {
                continue;
            }
            long pos = t.getLong("Pos");
            data.byChunk.computeIfAbsent(ChunkPos.asLong(BlockPos.of(pos)), k -> new HashMap<>())
                    .put(pos, new Cell(block, t.getByte("Facing") & 3, t.getInt("Cell"), t.getLong("Root")));
        }
        return data;
    }
}
