package dev.bwr.mod.radwaste;

import dev.bwr.mod.fuel.BwrDataComponents;
import dev.bwr.mod.offgas.BigMachineItem;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/** The high-integrity container item: empty, or carrying a {@code bwr:waste_load}; it places the 2 x 2 x 2 machine like the other big machines. */
public final class HicItem extends BigMachineItem {
    public HicItem(HicBlock block, Properties p) { super(block, p); }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        var data = stack.get(BwrDataComponents.WASTE_LOAD.get());
        if (data == null) lines.add(Component.translatable("tooltip.bwr.high_integrity_container"));
        else lines.addAll(WasteText.lines(data.toPackage(), context.level() == null ? data.stamp() : context.level().getGameTime(), true));
        super.appendHoverText(stack, context, lines, flag);
    }
}
