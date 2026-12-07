package dev.bwr.mod.offgas;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/** The item of a full-size machine: places the whole machine around the block clicked (a green outline shows the space), and says how big it is. */
public class BigMachineItem extends BlockItem {
    private final BigMachine machine;

    public <B extends net.minecraft.world.level.block.Block & BigMachine> BigMachineItem(B block, Properties p) {
        super(block, p);
        machine = block;
    }

    public BigMachine machine() { return machine; }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        super.appendHoverText(stack, context, lines, flag);
        var s = machine.layoutSize();
        lines.add(Component.translatable("tooltip.bwr.big_machine.size", s.getX(), s.getZ(), s.getY()).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("tooltip.bwr.big_machine.place").withStyle(ChatFormatting.GRAY));
    }
}
