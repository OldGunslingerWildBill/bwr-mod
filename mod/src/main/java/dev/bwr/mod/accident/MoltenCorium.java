package dev.bwr.mod.accident;

import dev.bwr.mod.BwrMod;
import dev.bwr.mod.registry.BwrBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Molten corium that came out of a broken ruined vessel, waiting to cool. The controller that placed it is gone, so the
 * list lives in the level's saved data, one batch per break: the game time it has cooled by (see
 * {@code CoriumInventory.coolingTicks}) and the positions. No block ticks. Every {@link #SWEEP_TICKS} a level that has
 * batches looks at them; a batch that is due turns each of its blocks that is still hot corium cold. A position in an
 * unloaded chunk is kept and cools when it is next seen. Nothing here loads a chunk. The file is written only once a batch
 * exists.
 */
@EventBusSubscriber(modid = BwrMod.MOD_ID)
public final class MoltenCorium extends SavedData {
    private static final String NAME = "bwr_molten_corium";
    private static final SavedData.Factory<MoltenCorium> FACTORY = new SavedData.Factory<>(MoltenCorium::new, MoltenCorium::load);

    /** Ticks between sweeps (5 seconds). */
    public static final int SWEEP_TICKS = 100;

    private record Batch(long coolAt, List<Long> positions) {
    }

    private final List<Batch> batches = new ArrayList<>();

    public static MoltenCorium get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    /** Blocks still waiting to cool. */
    public int size() {
        int n = 0;
        for (var b : batches) n += b.positions.size();
        return n;
    }

    /** Game time the earliest batch cools, or -1 with none. */
    public long earliestCoolAt() {
        long t = -1;
        for (var b : batches) if (t < 0 || b.coolAt < t) t = b.coolAt;
        return t;
    }

    public void track(long coolAt, List<BlockPos> positions) {
        if (positions.isEmpty()) return;
        List<Long> list = new ArrayList<>(positions.size());
        for (var p : positions) list.add(p.asLong());
        batches.add(new Batch(coolAt, list));
        setDirty();
    }

    /** Cool every due batch now ({@code now} is game time). Returns blocks turned cold. */
    public int sweep(ServerLevel level, long now) {
        int cooled = 0;
        for (var it = batches.iterator(); it.hasNext(); ) {
            var batch = it.next();
            if (batch.coolAt > now) continue;
            for (var pi = batch.positions.iterator(); pi.hasNext(); ) {
                BlockPos pos = BlockPos.of(pi.next());
                if (!level.isLoaded(pos)) continue; // cools when next seen
                BlockState s = level.getBlockState(pos);
                if (s.is(BwrBlocks.CORIUM.get()) && s.getValue(CoriumBlock.HOT)) {
                    level.setBlock(pos, s.setValue(CoriumBlock.HOT, false), Block.UPDATE_ALL);
                    cooled++;
                }
                pi.remove();
                setDirty();
            }
            if (batch.positions.isEmpty()) {
                it.remove();
                setDirty();
            }
        }
        return cooled;
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        var server = event.getServer();
        if (server.getTickCount() % SWEEP_TICKS != 0) return;
        for (ServerLevel level : server.getAllLevels()) {
            MoltenCorium data = level.getDataStorage().get(FACTORY, NAME); // never creates the file
            if (data != null && !data.batches.isEmpty()) data.sweep(level, level.getGameTime());
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (var b : batches) {
            CompoundTag t = new CompoundTag();
            t.putLong("CoolAt", b.coolAt);
            t.putLongArray("Positions", b.positions.stream().mapToLong(Long::longValue).toArray());
            list.add(t);
        }
        tag.put("Batches", list);
        return tag;
    }

    public static MoltenCorium load(CompoundTag tag, HolderLookup.Provider registries) {
        MoltenCorium data = new MoltenCorium();
        for (Tag raw : tag.getList("Batches", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) raw;
            List<Long> positions = new ArrayList<>();
            for (long p : t.getLongArray("Positions")) positions.add(p);
            if (!positions.isEmpty()) data.batches.add(new Batch(t.getLong("CoolAt"), positions));
        }
        return data;
    }
}
