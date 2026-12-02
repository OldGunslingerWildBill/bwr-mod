package dev.bwr.mod.containment;

import dev.bwr.mod.registry.BwrBlockEntities;
import dev.bwr.mod.world.BlockScan;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Holds no state and has no ticker: it exists so the containment equipment scan can find the recombiner. */
public final class HydrogenRecombinerBlockEntity extends BlockEntity {
    public HydrogenRecombinerBlockEntity(BlockPos pos, BlockState state) {
        super(BwrBlockEntities.HYDROGEN_RECOMBINER.get(), pos, state);
    }

    /** Standing in the formed room, with the cell above clear for the chimney. */
    public boolean working(ContainmentControllerBlockEntity room) {
        return level != null && room != null && !isRemoved() && room.encloses(worldPosition)
                && BlockScan.clear(level.getBlockState(worldPosition.above()));
    }

    @Override public void setLevel(net.minecraft.world.level.Level level) {
        super.setLevel(level);
        if (level instanceof ServerLevel) ContainmentEquipmentRegistry.registerRecombiner(this);
    }
    @Override public void onLoad() { super.onLoad(); if (level instanceof ServerLevel) ContainmentEquipmentRegistry.registerRecombiner(this); }
    @Override public void setRemoved() { ContainmentEquipmentRegistry.unregisterRecombiner(this); super.setRemoved(); }
    @Override public void onChunkUnloaded() { ContainmentEquipmentRegistry.unregisterRecombiner(this); super.onChunkUnloaded(); }
}
