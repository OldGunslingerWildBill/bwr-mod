package dev.bwr.mod.eccs;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;

/**
 * Remembers, for the rest of one game tick, whether a multi-block assembly is whole. Cables, panels, the turbine train and the
 * reactor all ask many times a tick and each ask reads every cell (up to 250). Any assembly cell placed or removed on the server
 * bumps {@link #changed()}, which drops every remembered answer, so a break in the middle of a tick is seen by the next caller.
 * Server thread only; the client and unloaded levels are never memoised. Nothing is saved.
 */
public final class AssemblyMemo {
    private record Entry(Level level, long tick, BlockState state, boolean whole) {}
    private static final HashMap<Long, Entry> ENTRIES = new HashMap<>();
    private static int epoch;
    private static int entriesEpoch;

    private AssemblyMemo() {}

    /** Changes whenever any assembly cell is placed or removed on the server; anything derived from the shape of machines is stale when it moves. */
    public static int epoch() { return epoch; }

    /** An assembly cell was placed, replaced or removed: every remembered answer is stale. */
    static void changed(Level level) {
        if (!level.isClientSide()) epoch++;
    }

    /** The remembered answer for this root this tick, or null when there is none. */
    static Boolean get(Level level, BlockPos root, BlockState s) {
        if (level.isClientSide()) return null;
        if (entriesEpoch != epoch) { ENTRIES.clear(); entriesEpoch = epoch; return null; }
        Entry e = ENTRIES.get(root.asLong());
        return e != null && e.level == level && e.state == s && e.tick == level.getGameTime() ? e.whole : null;
    }

    static boolean put(Level level, BlockPos root, BlockState s, boolean whole) {
        if (level.isClientSide()) return whole;
        if (entriesEpoch != epoch) { ENTRIES.clear(); entriesEpoch = epoch; }
        ENTRIES.put(root.asLong(), new Entry(level, level.getGameTime(), s, whole));
        return whole;
    }
}
