package dev.bwr.mod.recovery;

import dev.bwr.mod.fuel.FuelAssemblies;
import dev.bwr.mod.fuel.FuelAssemblyItem;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * The plenum valve kit: hold it in one hand and a fuel assembly in the other, right-click, and one assembly gets a valve fitting on its
 * top tie plate (a flag on the assembly's data, saved only when set). A valved bundle can be degassed once it is spent. The valve changes
 * nothing else about the assembly.
 */
public class PlenumValveKitItem extends Item {
    public PlenumValveKitItem(Properties properties) { super(properties); }

    /** A copy of the assembly with the valve fitted (nothing else changes). */
    public static ItemStack valved(ItemStack assembly) {
        ItemStack out = assembly.copy();
        var data = FuelAssemblies.dataOf(out);
        FuelAssemblies.setData(out, new dev.bwr.mod.fuel.FuelAssemblyData(data.fuelTypeName(), data.enrichmentWeightFraction(),
                data.heavyMetalMassKg(), data.burnupMwdPerTonne(), data.gadoliniaRemainingFraction(), data.leaking(), true,
                data.degassed(), data.gasReleasedFraction()));
        return out;
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack kit = player.getItemInHand(hand);
        ItemStack target = player.getItemInHand(hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        if (!(target.getItem() instanceof FuelAssemblyItem)) {
            if (!level.isClientSide()) player.displayClientMessage(Component.translatable("status.bwr.valve_kit.need_assembly"), true);
            return InteractionResultHolder.fail(kit);
        }
        var data = FuelAssemblies.dataOf(target);
        if (data.valved()) {
            if (!level.isClientSide()) player.displayClientMessage(Component.translatable("status.bwr.valve_kit.already"), true);
            return InteractionResultHolder.fail(kit);
        }
        if (!level.isClientSide()) {
            ItemStack one = valved(target.split(1));
            if (!player.getInventory().add(one)) player.drop(one, false);
            if (!player.getAbilities().instabuild) kit.shrink(1);
            player.displayClientMessage(Component.translatable("status.bwr.valve_kit.fitted"), true);
        }
        return InteractionResultHolder.sidedSuccess(kit, level.isClientSide());
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.bwr.valve_kit.1"));
        lines.add(Component.translatable("tooltip.bwr.valve_kit.2"));
    }
}
