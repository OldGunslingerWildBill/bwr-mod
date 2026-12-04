package dev.bwr.mod.radwaste;

import dev.bwr.core.radwaste.WastePackage;
import dev.bwr.mod.fuel.BwrDataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;

import java.util.List;

/** The waste drum as an item: empty, or carrying a {@code bwr:waste_load}. (The HIC is {@link HicItem}.) */
public final class WasteContainerItem extends BlockItem {
    public WasteContainerItem(Block block, Properties p) { super(block, p); }

    public double transmission() { return WastePackage.DRUM_TRANSMISSION; }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        var data = stack.get(BwrDataComponents.WASTE_LOAD.get());
        if (data == null) {
            lines.add(Component.translatable("tooltip.bwr.waste_drum"));
            return;
        }
        long now = context.level() == null ? data.stamp() : context.level().getGameTime();
        lines.addAll(WasteText.lines(data.toPackage(), now, false));
        super.appendHoverText(stack, context, lines, flag);
    }
}
