package dev.bwr.mod.offgas;

import com.mojang.serialization.MapCodec;
import dev.bwr.mod.registry.BwrBlockEntities;
import dev.bwr.mod.steam.SteamLinePort;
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
 * Steam jet air ejector. Steam line on top (motive steam), air line suction on the back, discharge on the front (the way it faces).
 * With motive steam it pulls the non-condensable gas from the condensers its suction run reaches; no steam, no ejection.
 */
public class SjaeBlock extends BaseEntityBlock implements SteamLinePort, AirPort {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final MapCodec<SjaeBlock> CODEC = simpleCodec(SjaeBlock::new);

    public SjaeBlock(Properties p) {
        super(p.noOcclusion());
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()); }
    @Override public boolean acceptsSteamLineOn(BlockState s, Direction face) { return face == Direction.UP; }

    @Override public AirLineNetwork.Role airPortAt(BlockState s, Direction face) {
        Direction f = s.getValue(FACING);
        return face == f ? AirLineNetwork.Role.SJAE_DISCHARGE : face == f.getOpposite() ? AirLineNetwork.Role.SJAE_SUCTION : null;
    }

    /** A block entity block is invisible unless it says it has a model. */
    @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.MODEL; }

    @Override public BlockEntity newBlockEntity(BlockPos p, BlockState s) { return new SjaeBlockEntity(p, s); }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
        return l.isClientSide() ? null : createTickerHelper(t, BwrBlockEntities.SJAE.get(), SjaeBlockEntity::serverTick);
    }

    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player player, BlockHitResult hit) {
        if (!l.isClientSide() && player instanceof ServerPlayer sp && l.getBlockEntity(p) instanceof SjaeBlockEntity be)
            sp.displayClientMessage(be.status(), true);
        return InteractionResult.sidedSuccess(l.isClientSide());
    }

    @Override public void appendHoverText(ItemStack stack, Item.TooltipContext c, List<Component> lines, TooltipFlag f) {
        lines.add(Component.translatable("tooltip.bwr.sjae.1"));
        lines.add(Component.translatable("tooltip.bwr.sjae.2"));
    }
}
