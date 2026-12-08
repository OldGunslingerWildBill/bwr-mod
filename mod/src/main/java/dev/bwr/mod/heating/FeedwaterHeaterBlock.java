package dev.bwr.mod.heating;

import dev.bwr.core.feedwater.FeedwaterHeaterString;
import dev.bwr.mod.registry.BwrBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

import java.util.List;

/** The two feedwater heater blocks: a horizontal shell-and-tube heater, low pressure or high pressure. Flanges: FEEDWATER_IN, FEEDWATER_OUT, EXTRACTION_STEAM_IN, DRAIN_OUT, DRAIN_IN. */
public abstract class FeedwaterHeaterBlock extends HeatingEquipmentBlock {
    protected FeedwaterHeaterBlock(Properties p) { super(p); }

    public abstract FeedwaterHeaterString.Kind kind();

    // The cascade is steam line throughout (a66): DRAIN_IN takes it from the heater above (or the MSR), DRAIN_OUT sends it to the next heater or the condenser.
    @Override protected String[] steamRoles() { return new String[] {STEAM, DRAIN_OUT, DRAIN_IN}; }
    @Override protected String[] waterRoles() { return new String[] {FW_IN, FW_OUT}; }
    @Override protected String through(String role) { return FW_IN.equals(role) ? FW_OUT : FW_OUT.equals(role) ? FW_IN : null; }

    @Override protected BlockEntity createController(BlockPos p, BlockState s) { return new FeedwaterHeaterBlockEntity(p, s); }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
        return dev.bwr.mod.TickProbe.wrap(ticker(l, t, BwrBlockEntities.FEEDWATER_HEATER.get()));
    }

    @Override protected InteractionResult click(Level l, BlockPos root, BlockState rs, Player player, BlockHitResult hit) {
        return clickMachine(l, root, player, hit);
    }

    @Override public void appendHoverText(ItemStack stack, Item.TooltipContext c, List<Component> lines, TooltipFlag f) {
        String k = kind() == FeedwaterHeaterString.Kind.HP ? "hp" : "lp";
        lines.add(Component.translatable("tooltip.bwr." + k + "_feedwater_heater.1"));
        lines.add(Component.translatable("tooltip.bwr.feedwater_heater.2"));
        lines.add(Component.translatable("tooltip.bwr.feedwater_heater.3"));
    }
}
