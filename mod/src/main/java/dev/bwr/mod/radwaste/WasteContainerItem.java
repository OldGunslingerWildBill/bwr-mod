package dev.bwr.mod.radwaste;

import dev.bwr.core.radwaste.WastePackage;
import dev.bwr.mod.fuel.BwrDataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;

import java.util.List;

/** The waste drum and the high-integrity container as items: empty, or carrying a {@code bwr:waste_load}. */
public final class WasteContainerItem extends BlockItem {
    private final boolean hic;

    public WasteContainerItem(Block block, boolean hic, Properties p) {
        super(block, p);
        this.hic = hic;
    }

    public boolean hic() { return hic; }
    public double transmission() { return hic ? WastePackage.HIC_TRANSMISSION : WastePackage.DRUM_TRANSMISSION; }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        var data = stack.get(BwrDataComponents.WASTE_LOAD.get());
        if (data == null) {
            lines.add(Component.translatable(hic ? "tooltip.bwr.high_integrity_container" : "tooltip.bwr.waste_drum"));
            return;
        }
        long now = context.level() == null ? data.stamp() : context.level().getGameTime();
        lines.addAll(WasteText.lines(data.toPackage(), now, hic));
        super.appendHoverText(stack, context, lines, flag);
    }
}
