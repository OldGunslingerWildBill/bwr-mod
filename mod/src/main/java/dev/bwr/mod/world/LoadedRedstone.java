package dev.bwr.mod.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

/**
 * The redstone signal a block receives, read from loaded chunks only. {@link Level#getBestNeighborSignal} asks for every neighbour
 * (and, through a conducting block, for the neighbours of that block) with a plain {@code getBlockState}, which loads an unavailable
 * chunk on the calling thread. This is the same arithmetic over {@link LoadedWorld#state}: a cell whose chunk is not there reads as
 * no signal and the answer says it was incomplete, so the caller can read again when the chunk is back.
 */
public final class LoadedRedstone {
    private LoadedRedstone() {}

    /** The strongest signal found (0 to 15), and whether every cell that matters was available. */
    public record Signal(int strength, boolean complete) {}

    /** What every nested block read inside a block's own {@code getSignal} sees: air where the chunk is not available. */
    private static final class View implements BlockGetter {
        private final Level level;
        View(Level level) { this.level = level; }
        @Override public BlockEntity getBlockEntity(BlockPos pos) { return LoadedWorld.blockEntity(level, pos); }
        @Override public BlockState getBlockState(BlockPos pos) {
            BlockState state = LoadedWorld.state(level, pos);
            return state == null ? Blocks.AIR.defaultBlockState() : state;
        }
        @Override public FluidState getFluidState(BlockPos pos) {
            BlockState state = LoadedWorld.state(level, pos);
            return state == null ? Fluids.EMPTY.defaultFluidState() : state.getFluidState();
        }
        @Override public int getHeight() { return level.getHeight(); }
        @Override public int getMinBuildHeight() { return level.getMinBuildHeight(); }
    }

    /** As {@link Level#getBestNeighborSignal}, from loaded chunks only. */
    public static Signal bestNeighborSignal(Level level, BlockPos pos) {
        View view = new View(level);
        boolean complete = true;
        int best = 0;
        for (Direction dir : Direction.values()) {
            BlockPos at = pos.relative(dir);
            BlockState state = LoadedWorld.state(level, at);
            if (state == null) {
                complete = false;
                continue;
            }
            int signal = state.getSignal(view, at, dir);
            if (state.isRedstoneConductor(view, at)) {
                for (Direction around : Direction.values()) {
                    BlockPos from = at.relative(around);
                    BlockState source = LoadedWorld.state(level, from);
                    if (source == null) {
                        complete = false;
                        continue;
                    }
                    signal = Math.max(signal, source.getDirectSignal(view, from, around));
                }
            }
            if (signal >= 15) {
                return new Signal(15, complete);
            }
            best = Math.max(best, signal);
        }
        return new Signal(best, complete);
    }
}
