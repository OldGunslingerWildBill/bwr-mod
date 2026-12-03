package dev.bwr.mod.cask;

import dev.bwr.mod.fuel.BwrDataComponents;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.text.BwrText;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;

import java.util.List;

/** The dry storage cask as an item (what is dropped when one is broken, and what the crane or the transporter hands back). Used on a cask pad it stands there. */
public class CaskItem extends Item {
    public CaskItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        var level = context.getLevel();
        BlockPos pad = context.getClickedPos();
        if (level.getBlockState(pad).is(BwrBlocks.CASK_PAD.get())) {
            pad = CaskPadBlock.centreOf(level.getBlockState(pad), pad);
        } else {
            if (!level.isClientSide() && context.getPlayer() != null) {
                context.getPlayer().displayClientMessage(BwrText.tr("status.bwr.cask.no_pad", "A cask is set down on a cask pad."), true);
            }
            return InteractionResult.FAIL;
        }
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        Component why = Casks.siteProblem(level, pad);
        if (why != null) {
            if (context.getPlayer() != null) {
                context.getPlayer().displayClientMessage(why, true);
            }
            return InteractionResult.FAIL;
        }
        CaskPayload load = context.getItemInHand().getOrDefault(BwrDataComponents.CASK_PAYLOAD.get(), CaskPayload.EMPTY);
        if (Casks.place(level, pad, load) == null) {
            return InteractionResult.FAIL;
        }
        if (context.getPlayer() == null || !context.getPlayer().getAbilities().instabuild) {
            context.getItemInHand().shrink(1);
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        CaskPayload p = stack.get(BwrDataComponents.CASK_PAYLOAD.get());
        tooltip.add(BwrText.tr("tooltip.bwr.cask.size", "3 m across, 5.6 m tall. Holds %s assemblies. Set it on a cask pad.", CaskLayout.CAPACITY));
        if (p != null && p.count() > 0) {
            tooltip.add(BwrText.tr("tooltip.bwr.cask.loaded", "Holds %s assemblies, canister %s.", p.count(), p.sealed()
                    ? BwrText.tr("tooltip.bwr.cask.sealed", "sealed").getString() : BwrText.tr("tooltip.bwr.cask.open", "open").getString()));
        }
    }
}
