package dev.bwr.mod.recovery;

import com.mojang.serialization.MapCodec;
import dev.bwr.mod.fuel.FuelAssemblyItem;
import dev.bwr.mod.registry.BwrBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.Containers;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

import java.util.List;

/**
 * Fission Gas Recovery Station. Put a spent, valved fuel assembly in (right-click with it, or a hopper); with power it draws the plenum gas off
 * over half a minute into krypton and xenon buffers, which Mekanism tanks and pipes take. Right-click with an empty hand reads it,
 * sneak right-click with an empty hand takes the bundle out. Without Mekanism it does nothing and says so.
 */
public class FissionGasStationBlock extends BaseEntityBlock {
    public static final MapCodec<FissionGasStationBlock> CODEC = simpleCodec(FissionGasStationBlock::new);

    public FissionGasStationBlock(Properties p) { super(p.noOcclusion()); }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.MODEL; }
    @Override public BlockEntity newBlockEntity(BlockPos p, BlockState s) { return new FissionGasStationBlockEntity(p, s); }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
        return l.isClientSide() ? null : createTickerHelper(t, BwrBlockEntities.FISSION_GAS_STATION.get(), FissionGasStationBlockEntity::serverTick);
    }

    @Override protected ItemInteractionResult useItemOn(ItemStack held, BlockState s, Level l, BlockPos p, Player player,
                                                        net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
        if (!(held.getItem() instanceof FuelAssemblyItem)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!l.isClientSide() && l.getBlockEntity(p) instanceof FissionGasStationBlockEntity be) {
            ItemStack one = held.copyWithCount(1);
            if (be.inventory().insertItem(0, one, true).isEmpty()) {
                be.inventory().insertItem(0, one, false);
                if (!player.getAbilities().instabuild) held.shrink(1);
                be.setChanged();
                player.displayClientMessage(be.status(), true);
            } else {
                player.displayClientMessage(Component.translatable("status.bwr.gas_station.refused"), true);
            }
        }
        return ItemInteractionResult.sidedSuccess(l.isClientSide());
    }

    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player player, BlockHitResult hit) {
        if (!l.isClientSide() && player instanceof ServerPlayer sp && l.getBlockEntity(p) instanceof FissionGasStationBlockEntity be) {
            if (sp.isShiftKeyDown()) {
                ItemStack out = be.takeBundle();
                if (!out.isEmpty() && !sp.getInventory().add(out)) sp.drop(out, false);
            }
            sp.displayClientMessage(be.status(), true);
        }
        return InteractionResult.sidedSuccess(l.isClientSide());
    }

    @Override protected void onRemove(BlockState s, Level l, BlockPos p, BlockState n, boolean moving) {
        if (!s.is(n.getBlock()) && l.getBlockEntity(p) instanceof FissionGasStationBlockEntity be)
            Containers.dropItemStack(l, p.getX(), p.getY(), p.getZ(), be.inventory().extractItem(0, 1, false));
        super.onRemove(s, l, p, n, moving);
    }

    @Override public void appendHoverText(ItemStack stack, Item.TooltipContext c, List<Component> lines, TooltipFlag f) {
        lines.add(Component.translatable("tooltip.bwr.gas_station.1"));
        lines.add(Component.translatable("tooltip.bwr.gas_station.2"));
    }
}
