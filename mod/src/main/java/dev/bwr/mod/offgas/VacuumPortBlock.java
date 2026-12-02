package dev.bwr.mod.offgas;

import com.mojang.serialization.MapCodec;
import dev.bwr.mod.condenser.CondenserBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.List;

/**
 * The vacuum port: a flange fixed against any part of a condenser, with an Air Line flange on its outer face. Placing it switches
 * the condenser's vacuum model on (a condenser without one keeps behaving as if its air removal were always adequate). The
 * flange does nothing by itself: the ejector and pump connected to it pull the gas out.
 */
public class VacuumPortBlock extends Block implements AirPort {
    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    public static final MapCodec<VacuumPortBlock> CODEC = simpleCodec(VacuumPortBlock::new);

    public VacuumPortBlock(Properties p) {
        super(p.noOcclusion());
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override protected MapCodec<? extends Block> codec() { return CODEC; }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }

    /** Faces away from the block it is placed against (the condenser). */
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getClickedFace());
    }

    @Override public AirLineNetwork.Role airPortAt(BlockState s, Direction face) {
        return face == s.getValue(FACING) ? AirLineNetwork.Role.VACUUM_PORT : null;
    }

    /** The ready condenser this port is fixed to, or null. */
    public static CondenserBlockEntity condenser(Level l, BlockPos portPos) {
        if (!l.isLoaded(portPos)) return null;
        BlockState s = l.getBlockState(portPos);
        if (!(s.getBlock() instanceof VacuumPortBlock)) return null;
        BlockPos behind = portPos.relative(s.getValue(FACING).getOpposite());
        if (!l.isLoaded(behind) || !(l.getBlockEntity(behind) instanceof CondenserBlockEntity part)) return null;
        var owner = part.owner();
        return owner != null && owner.ready() ? owner : null;
    }

    @Override public void setPlacedBy(Level l, BlockPos pos, BlockState state, LivingEntity who, ItemStack stack) {
        super.setPlacedBy(l, pos, state, who, stack);
        if (l.isClientSide()) return;
        var owner = condenser(l, pos);
        if (owner != null && !owner.plant().airModelled()) { owner.plant().enableAirModel(); owner.setChanged(); }
    }

    @Override public void appendHoverText(ItemStack stack, Item.TooltipContext c, List<Component> lines, TooltipFlag f) {
        lines.add(Component.translatable("tooltip.bwr.vacuum_port.1"));
        lines.add(Component.translatable("tooltip.bwr.vacuum_port.2"));
    }
}
