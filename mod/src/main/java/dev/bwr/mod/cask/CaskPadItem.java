package dev.bwr.mod.cask;

import dev.bwr.mod.text.BwrText;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;

/** The cask pad as an item: the block clicked on its top face is the middle of a 3 x 3 m slab laid on the face above it. */
public class CaskPadItem extends Item {
    public CaskPadItem(Properties properties) {
        super(properties);
    }

    /** Why a pad cannot be laid with its middle at {@code centre}, or null. */
    public static Component problem(net.minecraft.world.level.Level level, BlockPos centre) {
        for (int px = 0; px < 3; px++) {
            for (int pz = 0; pz < 3; pz++) {
                BlockPos at = centre.offset(px - 1, 0, pz - 1);
                BlockPos below = at.below();
                if (!level.hasChunkAt(at)) {
                    return BwrText.tr("status.bwr.cask.unloaded", "Part of the place is in an unloaded chunk.");
                }
                BlockState s = level.getBlockState(at);
                if (!(s.isAir() || s.getBlock() instanceof LiquidBlock && s.getFluidState().is(FluidTags.WATER))) {
                    return BwrText.tr("status.bwr.cask_pad.not_clear", "%s is in the way at %s: a pad needs 3 x 3 m clear.", s.getBlock().getName(), at.toShortString());
                }
                if (!level.getBlockState(below).isFaceSturdy(level, below, net.minecraft.core.Direction.UP)) {
                    return BwrText.tr("status.bwr.cask.no_floor", "The floor at %s is not firm: the cask needs a solid floor under all of its 3 x 3 m.", below.toShortString());
                }
            }
        }
        return null;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        var level = context.getLevel();
        BlockPos centre = context.getClickedPos().relative(context.getClickedFace());
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        Component why = problem(level, centre);
        if (why != null) {
            if (context.getPlayer() != null) {
                context.getPlayer().displayClientMessage(why, true);
            }
            return InteractionResult.FAIL;
        }
        CaskPadBlock.lay(level, centre);
        if (context.getPlayer() == null || !context.getPlayer().getAbilities().instabuild) {
            context.getItemInHand().shrink(1);
        }
        return InteractionResult.CONSUME;
    }
}
