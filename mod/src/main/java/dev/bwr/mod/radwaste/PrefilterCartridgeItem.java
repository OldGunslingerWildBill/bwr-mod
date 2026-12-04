package dev.bwr.mod.radwaste;

import dev.bwr.mod.fuel.BwrDataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/** A radwaste prefilter cartridge: fresh, or (carrying a {@code bwr:waste_load}) used and dry active waste with the activity it caught. */
public final class PrefilterCartridgeItem extends Item {
    public PrefilterCartridgeItem(Properties p) { super(p); }

    public static boolean used(ItemStack stack) { return stack.has(BwrDataComponents.WASTE_LOAD.get()); }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        var data = stack.get(BwrDataComponents.WASTE_LOAD.get());
        if (data == null) { lines.add(Component.translatable("tooltip.bwr.radwaste_prefilter_cartridge")); return; }
        lines.add(Component.translatable("tooltip.bwr.radwaste_prefilter_cartridge.used"));
        lines.addAll(WasteText.lines(data.toPackage(), context.level() == null ? data.stamp() : context.level().getGameTime(), false));
        super.appendHoverText(stack, context, lines, flag);
    }
}
