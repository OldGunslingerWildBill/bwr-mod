package dev.bwr.mod.radwaste;

import dev.bwr.mod.fuel.BwrDataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/** A used radwaste prefilter cartridge: dry active waste carrying the activity it caught. */
public final class SpentCartridgeItem extends Item {
    public SpentCartridgeItem(Properties p) { super(p); }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.bwr.spent_prefilter_cartridge"));
        var data = stack.get(BwrDataComponents.WASTE_LOAD.get());
        if (data != null) lines.addAll(WasteText.lines(data.toPackage(), context.level() == null ? data.stamp() : context.level().getGameTime(), false));
        super.appendHoverText(stack, context, lines, flag);
    }
}
