package dev.bwr.mod.cask;

import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.registry.BwrItems;
import dev.bwr.mod.text.BwrText;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;

/** Setting a dry storage cask down on a pad and taking it up again: the rules and the block work, shared by the item, the crane and the transporter. */
public final class Casks {
    private Casks() {
    }

    /** Positions removed by {@link #removeWhole} right now, so that the removal of one cell does not start another removal. */
    private static final ThreadLocal<Boolean> REMOVING = ThreadLocal.withInitial(() -> false);

    /** True when the block at {@code pos} lets a cask's cell be put there: air, or water (a source or flowing). */
    private static boolean clear(LevelReader level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        return s.isAir() || s.getBlock() instanceof LiquidBlock && s.getFluidState().is(FluidTags.WATER);
    }

    /**
     * Why a cask cannot be set down on the pad at {@code pad}, or null when it can. A cask is 3 x 3 m and 6 m tall: every cell above the pad
     * must be air or water (no rack, wall, ladder or fuel is ever clipped), and the pad under it must be whole.
     */
    @Nullable
    public static Component siteProblem(LevelReader level, BlockPos pad) {
        if (!level.getBlockState(pad).is(BwrBlocks.CASK_PAD.get())) {
            return BwrText.tr("status.bwr.cask.no_pad", "A cask is set down on a cask pad.");
        }
        if (!CaskPadBlock.complete(level, pad)) {
            return BwrText.tr("status.bwr.cask.pad_incomplete", "The pad is not whole: it is a 3 x 3 m slab and a block of it is missing.");
        }
        BlockPos ctrl = CaskLayout.controllerAbove(pad);
        for (int px = 0; px < 3; px++) {
            for (int pz = 0; pz < 3; pz++) {
                if (!level.hasChunkAt(ctrl.offset(px - 1, 0, pz - 1))) {
                    return BwrText.tr("status.bwr.cask.unloaded", "Part of the place is in an unloaded chunk.");
                }
                for (int py = 0; py < CaskLayout.CELLS_HIGH; py++) {
                    BlockPos at = CaskLayout.cell(ctrl, px, pz, py);
                    if (!clear(level, at)) {
                        return BwrText.tr("status.bwr.cask.in_the_way", "%s is in the way at %s: the cask's place must be clear (air or water), 3 x 3 m and 6 m high.",
                                level.getBlockState(at).getBlock().getName(), at.toShortString());
                    }
                }
            }
        }
        return null;
    }

    /** Sets a cask on the pad with this load. Returns the controller's block entity, or null if the place is not clear (nothing is changed). */
    @Nullable
    public static CaskBlockEntity place(Level level, BlockPos pad, CaskPayload load) {
        if (siteProblem(level, pad) != null) {
            return null;
        }
        BlockPos ctrl = CaskLayout.controllerAbove(pad);
        for (int py = 0; py < CaskLayout.CELLS_HIGH; py++) {
            for (int pz = 0; pz < 3; pz++) {
                for (int px = 0; px < 3; px++) {
                    BlockPos at = CaskLayout.cell(ctrl, px, pz, py);
                    boolean water = level.getFluidState(at).is(FluidTags.WATER);
                    BlockState state = BwrBlocks.CASK.get().defaultBlockState().setValue(CaskBlock.PX, px).setValue(CaskBlock.PZ, pz)
                            .setValue(CaskBlock.PY, py).setValue(CaskBlock.WATERLOGGED, water);
                    level.setBlock(at, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }
            }
        }
        if (level.getBlockEntity(ctrl) instanceof CaskBlockEntity be) {
            be.install(load);
            return be;
        }
        return null;
    }

    /**
     * Takes the whole cask down: every cell goes back to water or air, and the cask drops as one item with its contents (or is returned, for a
     * crane or transporter that wants it in hand). {@code except} is a cell already being removed by the caller.
     */
    @Nullable
    public static ItemStack removeWhole(Level level, BlockPos ctrl, boolean drop, @Nullable BlockPos except) {
        if (REMOVING.get()) {
            return null;
        }
        REMOVING.set(true);
        try {
            ItemStack item = null;
            if (level.getBlockEntity(ctrl) instanceof CaskBlockEntity be) {
                item = be.toItem();
            }
            for (int py = 0; py < CaskLayout.CELLS_HIGH; py++) {
                for (int pz = 0; pz < 3; pz++) {
                    for (int px = 0; px < 3; px++) {
                        BlockPos at = CaskLayout.cell(ctrl, px, pz, py);
                        BlockState s = level.getBlockState(at);
                        if (!(s.getBlock() instanceof CaskBlock) || at.equals(except)) {
                            continue;
                        }
                        level.setBlock(at, s.getValue(CaskBlock.WATERLOGGED) ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState(),
                                Block.UPDATE_CLIENTS);
                    }
                }
            }
            if (drop && item != null && !level.isClientSide()) {
                var e = new ItemEntity(level, ctrl.getX() + .5, ctrl.getY() + 1.0, ctrl.getZ() + .5, item);
                e.setUnlimitedLifetime();
                level.addFreshEntity(e);
            }
            return item;
        } finally {
            REMOVING.set(false);
        }
    }

    /** The cask item for an empty cask (what the crafting recipe makes). */
    public static ItemStack emptyItem() {
        return new ItemStack(BwrItems.CASK.get());
    }
}
