package dev.bwr.mod.panel.client;

import dev.bwr.mod.signal.DeviceResolver;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * The box around a whole machine, for the linking outlines: every cell of a big machine, a pump or turbine assembly, a
 * door or a valve body, not only the block that was clicked. The cells are found the way the machine itself knows them:
 * neighbours of the same block that {@link DeviceResolver} gives the same owner. A plain one-block machine is its own box.
 * Looked up at most once a second per position, never per frame.
 */
public final class MachineBounds {
    private MachineBounds() {
    }

    /** No machine is larger than this in any direction, so the search stops there. */
    private static final int REACH = 12;
    private static final int MAX_CELLS = 2048;
    private static final long KEEP_TICKS = 20L;

    /** What the outline of one position is: its box, and whether a machine that reports signals is there. */
    public record Found(AABB box, boolean present, long at) {
    }

    private static final Map<BlockPos, Found> CACHE = new HashMap<>();
    private static Level cachedLevel;

    public static Found of(Level level, BlockPos pos) {
        if (level != cachedLevel || CACHE.size() > 512) {
            CACHE.clear();
            cachedLevel = level;
        }
        long now = level.getGameTime();
        Found found = CACHE.get(pos);
        if (found == null || now - found.at() >= KEEP_TICKS || now < found.at()) {
            found = find(level, pos.immutable(), now);
            CACHE.put(pos.immutable(), found);
        }
        return found;
    }

    public static AABB box(Level level, BlockPos pos) {
        return of(level, pos).box();
    }

    private static Found find(Level level, BlockPos pos, long now) {
        AABB single = new AABB(pos);
        if (!level.isLoaded(pos)) {
            return new Found(single, true, now); // not loaded here: nothing is known, so nothing is called broken
        }
        BlockEntity owner;
        try {
            owner = DeviceResolver.resolve(level, pos);
        } catch (RuntimeException e) {
            owner = null;
        }
        if (owner == null) {
            return new Found(single, false, now);
        }
        boolean present = dev.bwr.mod.signal.SignalProviders.of(owner) != null;
        Block block = level.getBlockState(pos).getBlock();
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> open = new ArrayDeque<>();
        seen.add(pos);
        open.add(pos);
        int minX = pos.getX(), minY = pos.getY(), minZ = pos.getZ();
        int maxX = minX, maxY = minY, maxZ = minZ;
        while (!open.isEmpty() && seen.size() < MAX_CELLS) {
            BlockPos at = open.poll();
            minX = Math.min(minX, at.getX());
            minY = Math.min(minY, at.getY());
            minZ = Math.min(minZ, at.getZ());
            maxX = Math.max(maxX, at.getX());
            maxY = Math.max(maxY, at.getY());
            maxZ = Math.max(maxZ, at.getZ());
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        BlockPos next = at.offset(dx, dy, dz);
                        if (seen.contains(next) || Math.abs(next.getX() - pos.getX()) > REACH
                                || Math.abs(next.getY() - pos.getY()) > REACH || Math.abs(next.getZ() - pos.getZ()) > REACH
                                || !level.isLoaded(next)) {
                            continue;
                        }
                        BlockState state = level.getBlockState(next);
                        if (state.getBlock() != block) {
                            continue;
                        }
                        BlockEntity other;
                        try {
                            other = DeviceResolver.resolve(level, next);
                        } catch (RuntimeException e) {
                            other = null;
                        }
                        if (other == owner) {
                            seen.add(next);
                            open.add(next);
                        }
                    }
                }
            }
        }
        return new Found(new AABB(minX, minY, minZ, maxX + 1.0, maxY + 1.0, maxZ + 1.0), present, now);
    }
}
