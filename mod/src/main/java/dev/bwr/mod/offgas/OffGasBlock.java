package dev.bwr.mod.offgas;

import com.mojang.serialization.MapCodec;
import dev.bwr.mod.registry.BwrBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

import java.util.List;

/**
 * Off-gas holdup bed: a recombiner skid and four charcoal delay vessels, 8 m wide, 6 m deep, 9 m high. The air line from the ejector and pump
 * discharge comes in on the back flange. Right-click reads the off-gas activity; sneak right-click switches the recombiner. Separated gases leave
 * through the outside faces to Mekanism tanks when Mekanism is installed. An old compact one-block unit ({@code formed=false}) works as before.
 */
public class OffGasBlock extends BigMachineBlock {
    public static final DirectionProperty FACING = BigMachineBlock.FACING;
    public static final IntegerProperty CELL = IntegerProperty.create("cell", 0, BigLayout.BED.count() - 1);
    public static final MapCodec<OffGasBlock> CODEC = simpleCodec(OffGasBlock::new);

    public OffGasBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(FORMED, false).setValue(CELL, 0));
    }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, FORMED, CELL); }
    @Override protected BigLayout layout() { return BigLayout.BED; }
    @Override protected IntegerProperty cellProperty() { return CELL; }

    @Override protected AirLineNetwork.Role legacyAirPort(BlockState s, Direction face) {
        return face == s.getValue(FACING).getOpposite() ? AirLineNetwork.Role.OFFGAS_INLET : null;
    }

    @Override protected BlockEntity createController(BlockPos p, BlockState s) { return new OffGasBlockEntity(p, s); }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
        return l.isClientSide() ? null : dev.bwr.mod.TickProbe.wrap(createTickerHelper(t, BwrBlockEntities.OFF_GAS.get(), OffGasBlockEntity::serverTick));
    }

    @Override protected InteractionResult click(Level l, BlockPos root, BlockState rs, Player player, BlockHitResult hit) {
        if (!l.isClientSide() && player instanceof ServerPlayer sp && l.getBlockEntity(root) instanceof OffGasBlockEntity be) {
            // A click opens the bed's screen; a sneak-click switches the recombiner and says so, as before.
            if (!sp.isShiftKeyDown()) {
                dev.bwr.mod.gui.MachineMenu.open(sp, dev.bwr.mod.gui.MachineMenu.Panel.OFF_GAS, root, hit.getBlockPos());
            } else {
                be.system().setRecombiner(!be.system().recombiner());
                be.setChanged();
                sp.displayClientMessage(be.status(), true);
            }
        }
        return InteractionResult.sidedSuccess(l.isClientSide());
    }

    @Override public void appendHoverText(ItemStack stack, Item.TooltipContext c, List<Component> lines, TooltipFlag f) {
        lines.add(Component.translatable("tooltip.bwr.off_gas.1"));
        lines.add(Component.translatable("tooltip.bwr.off_gas.2"));
        lines.add(Component.translatable("tooltip.bwr.off_gas.3"));
    }
}
