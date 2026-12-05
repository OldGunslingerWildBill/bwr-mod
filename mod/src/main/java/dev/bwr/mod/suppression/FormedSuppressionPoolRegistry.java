package dev.bwr.mod.suppression;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** Server-thread membership index, updated when pool formation changes. */
public final class FormedSuppressionPoolRegistry {
    private FormedSuppressionPoolRegistry() {}
    private static final Map<Level, Set<BlockPos>> FORMED = new WeakHashMap<>();

    public static void update(SuppressionPoolBlockEntity pool) {
        Level level = pool.getLevel();
        if (level == null || level.isClientSide()) return;
        Set<BlockPos> positions = FORMED.computeIfAbsent(level, unused -> new HashSet<>());
        boolean formed = !pool.isRemoved() && pool.isFormed();
        boolean changed = formed ? positions.add(pool.getBlockPos().immutable()) : positions.remove(pool.getBlockPos());
        if (changed) pool.invalidateShellCapabilities();
    }

    /**
     * The formed pool a shell block (wall, roof, floor, inner wall) or a quencher belongs to, or null. Server side,
     * loaded blocks only: it never loads a chunk. Unformed shell blocks have no pool.
     */
    public static SuppressionPoolBlockEntity ownerOf(Level level, BlockPos pos) {
        if (level == null || level.isClientSide() || !level.isLoaded(pos)) return null;
        var state = level.getBlockState(pos);
        boolean quencher = state.is(dev.bwr.mod.registry.BwrBlocks.SUPPRESSION_POOL_QUENCHER.get());
        if (!quencher && !ConcreteBasin.shell(state)) return null;
        for (var pool : controllers(level))
            if (quencher ? pool.ownsQuencherSpace(pos) : pool.ownsShell(pos)) return pool;
        return null;
    }

    public static void remove(SuppressionPoolBlockEntity pool) {
        Set<BlockPos> positions = FORMED.get(pool.getLevel());
        if (positions != null && positions.remove(pool.getBlockPos())) pool.invalidateShellCapabilities();
    }

    public static List<SuppressionPoolBlockEntity> controllers(Level level) {
        Set<BlockPos> positions = FORMED.get(level);
        if (positions == null) return List.of();
        List<SuppressionPoolBlockEntity> result = new ArrayList<>();
        var iterator = positions.iterator();
        while (iterator.hasNext()) {
            BlockPos pos = iterator.next();
            if (!level.isLoaded(pos)) continue;
            if (level.getBlockEntity(pos) instanceof SuppressionPoolBlockEntity pool
                    && !pool.isRemoved() && pool.isFormed()) result.add(pool);
            else iterator.remove();
        }
        return result;
    }
}
