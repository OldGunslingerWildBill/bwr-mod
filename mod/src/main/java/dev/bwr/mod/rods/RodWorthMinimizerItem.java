package dev.bwr.mod.rods;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;

import java.util.List;

/** The minimizer's item: a block item with a tooltip that says what it does and how to wire it. */
public final class RodWorthMinimizerItem extends BlockItem {
    public RodWorthMinimizerItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.bwr.rwm.what").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.bwr.rwm.use").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.bwr.rwm.wire").withStyle(ChatFormatting.DARK_GRAY));
    }
}
