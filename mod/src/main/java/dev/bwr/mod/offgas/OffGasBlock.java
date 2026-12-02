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
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;

import java.util.List;

/**
 * Off-gas holdup bed: a recombiner and a charcoal delay bed. The air line from the ejector and pump discharge comes in on the back.
 * Right-click reads the off-gas activity; sneak right-click switches the recombiner. Separated gases leave through the other faces
 * to Mekanism tanks when Mekanism is installed.
 */
public class OffGasBlock extends BaseEntityBlock implements AirPort {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final MapCodec<OffGasBlock> CODEC = simpleCodec(OffGasBlock::new);

    public OffGasBlock(Properties p) {
        super(p.noOcclusion());
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()); }

    @Override public AirLineNetwork.Role airPortAt(BlockState s, Direction face) {
        return face == s.getValue(FACING).getOpposite() ? AirLineNetwork.Role.OFFGAS_INLET : null;
    }

    /** A block entity block is invisible unless it says it has a model. */
    @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.MODEL; }

    @Override public BlockEntity newBlockEntity(BlockPos p, BlockState s) { return new OffGasBlockEntity(p, s); }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
        return l.isClientSide() ? null : createTickerHelper(t, BwrBlockEntities.OFF_GAS.get(), OffGasBlockEntity::serverTick);
    }

    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player player, BlockHitResult hit) {
        if (!l.isClientSide() && player instanceof ServerPlayer sp && l.getBlockEntity(p) instanceof OffGasBlockEntity be) {
            if (sp.isShiftKeyDown()) be.system().setRecombiner(!be.system().recombiner());
            be.setChanged();
            sp.displayClientMessage(be.status(), true);
        }
        return InteractionResult.sidedSuccess(l.isClientSide());
    }

    @Override public void appendHoverText(ItemStack stack, Item.TooltipContext c, List<Component> lines, TooltipFlag f) {
        lines.add(Component.translatable("tooltip.bwr.off_gas.1"));
        lines.add(Component.translatable("tooltip.bwr.off_gas.2"));
    }
}
