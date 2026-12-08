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
import dev.bwr.mod.offgas.BigLayout;
import dev.bwr.mod.offgas.BigMachineBlock;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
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
public class FissionGasStationBlock extends BigMachineBlock {
    public static final DirectionProperty FACING = BigMachineBlock.FACING;
    public static final IntegerProperty CELL = IntegerProperty.create("cell", 0, BigLayout.STATION.count() - 1);
    public static final MapCodec<FissionGasStationBlock> CODEC = simpleCodec(FissionGasStationBlock::new);

    public FissionGasStationBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(FORMED, false).setValue(CELL, 0));
    }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, FORMED, CELL); }
    @Override protected BigLayout layout() { return BigLayout.STATION; }
    @Override protected IntegerProperty cellProperty() { return CELL; }
    @Override protected BlockEntity createController(BlockPos p, BlockState s) { return new FissionGasStationBlockEntity(p, s); }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
        return l.isClientSide() ? null : dev.bwr.mod.TickProbe.wrap(createTickerHelper(t, BwrBlockEntities.FISSION_GAS_STATION.get(), FissionGasStationBlockEntity::serverTick));
    }

    @Override protected ItemInteractionResult itemOn(ItemStack held, BlockState s, Level l, BlockPos p, Player player,
                                                     InteractionHand hand, BlockHitResult hit) {
        if (!(held.getItem() instanceof FuelAssemblyItem)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!l.isClientSide() && controller(l, p, s) instanceof FissionGasStationBlockEntity be) {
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

    @Override protected InteractionResult click(Level l, BlockPos root, BlockState rs, Player player, BlockHitResult hit) {
        if (!l.isClientSide() && player instanceof ServerPlayer sp && l.getBlockEntity(root) instanceof FissionGasStationBlockEntity be) {
            // A click opens the station's screen; a sneak-click takes the assembly out and says where the station stands, as before.
            if (!sp.isShiftKeyDown()) {
                dev.bwr.mod.gui.MachineMenu.open(sp, dev.bwr.mod.gui.MachineMenu.Panel.FISSION_GAS, root, hit.getBlockPos());
            } else {
                ItemStack out = be.takeBundle();
                if (!out.isEmpty() && !sp.getInventory().add(out)) sp.drop(out, false);
                sp.displayClientMessage(be.status(), true);
            }
        }
        return InteractionResult.sidedSuccess(l.isClientSide());
    }

    @Override protected void onRemove(BlockState s, Level l, BlockPos p, BlockState n, boolean moving) {
        if (!s.is(n.getBlock()) && (!s.getValue(FORMED) || isController(s)) && l.getBlockEntity(p) instanceof FissionGasStationBlockEntity be)
            Containers.dropItemStack(l, p.getX(), p.getY(), p.getZ(), be.inventory().extractItem(0, 1, false));
        super.onRemove(s, l, p, n, moving);
    }

    @Override public void appendHoverText(ItemStack stack, Item.TooltipContext c, List<Component> lines, TooltipFlag f) {
        lines.add(Component.translatable("tooltip.bwr.gas_station.1"));
        lines.add(Component.translatable("tooltip.bwr.gas_station.2"));
        lines.add(Component.translatable("tooltip.bwr.gas_station.3"));
    }
}
