package dev.bwr.mod.converter;

import dev.bwr.mod.registry.BwrBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The latched state of a {@link RedstoneConverterBlock}: ON or OFF, nothing else. No ticker. Only {@link #setOn} changes it, and
 * only a player's switch or button (through the panel's sinks) or a program the player wrote calls that.
 */
public final class RedstoneConverterBlockEntity extends BlockEntity {
    private boolean on;

    public RedstoneConverterBlockEntity(BlockPos pos, BlockState state) {
        super(BwrBlockEntities.REDSTONE_CONVERTER.get(), pos, state);
        on = state.getValue(RedstoneConverterBlock.POWERED);
    }

    public boolean isOn() {
        return on;
    }

    /** Latches ON or OFF and puts the redstone signal out. Server only. */
    public void setOn(boolean value) {
        if (level == null || level.isClientSide() || isRemoved() || !(level.getBlockState(worldPosition).getBlock() instanceof RedstoneConverterBlock)) {
            return; // a program's queued call can arrive after the converter was broken: it must not put the block back
        }
        boolean changed = on != value;
        on = value;
        if (changed) {
            setChanged();
        }
        RedstoneConverterBlock.setPowered(level, worldPosition, getBlockState(), value);
    }

    public void toggle() {
        setOn(!on);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (on) {
            tag.putBoolean("On", true);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        on = tag.getBoolean("On");
    }
}
