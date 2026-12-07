package dev.bwr.mod.power;

import com.mojang.serialization.MapCodec;
import dev.bwr.mod.piping.OilLineNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/**
 * The Lube Oil Pipe Monitor: a short flanged spool of Lube Oil Pipe with a small instrument enclosure and a pressure gauge, set <i>in</i>
 * a lube oil line. Like the Lube Oil Valve it is a conduit of the oil survey ({@link OilLineNetwork}), with its two flanges as the ports,
 * but it never throttles: the oil routes through it exactly as through plain pipe. It measures, reports and raises two flags (high oil
 * temperature, low oil pressure). It never acts on the plant. It lies along any axis, as the pipe runs.
 */
public final class LubeOilPipeMonitorBlock extends BaseEntityBlock implements SimpleWaterloggedBlock {
    public static final MapCodec<LubeOilPipeMonitorBlock> CODEC = simpleCodec(LubeOilPipeMonitorBlock::new);
    /** The way the line runs through it. */
    public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.AXIS;
    /** Either alarm flag is up (the lamp on the enclosure). Cosmetic; the flags themselves are on the block entity. */
    public static final BooleanProperty ALARM = BooleanProperty.create("alarm");
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    private static final VoxelShape ALONG_Z = Shapes.or(box(3.5, 3.5, 0, 12.5, 12.5, 16), box(5.5, 10.5, 6, 10.5, 14, 10),
            box(11.8, 6.4, 6.4, 13, 9.6, 9.6), box(3, 6.8, 6.8, 4.2, 9.2, 9.2));
    /** The model turned a quarter turn about Y (the blockstate's y=90), then the same for X and Y as the blockstate turns them. */
    private static final VoxelShape ALONG_X = Shapes.or(box(0, 3.5, 3.5, 16, 12.5, 12.5), box(6, 10.5, 5.5, 10, 14, 10.5),
            box(6.4, 6.4, 11.8, 9.6, 9.6, 13), box(6.8, 6.8, 3, 9.2, 9.2, 4.2));
    private static final VoxelShape ALONG_Y = Shapes.or(box(3.5, 0, 3.5, 12.5, 16, 12.5), box(5.5, 6, 2, 10.5, 10, 5.5),
            box(11.8, 6.4, 6.4, 13, 9.6, 9.6), box(3, 6.8, 6.8, 4.2, 9.2, 9.2));

    public LubeOilPipeMonitorBlock(Properties properties) {
        super(properties.noOcclusion());
        registerDefaultState(stateDefinition.any().setValue(AXIS, Direction.Axis.Z).setValue(ALARM, false).setValue(WATERLOGGED, false));
    }

    @Override protected MapCodec<LubeOilPipeMonitorBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(AXIS, ALARM, WATERLOGGED); }

    /** Against the end of an oil line the monitor continues that line; anywhere else it lies along the way the player faces. */
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        Direction face = c.getClickedFace();
        BlockState behind = c.getLevel().getBlockState(c.getClickedPos().relative(face.getOpposite()));
        Direction.Axis axis = OilLineNetwork.acceptsLineOn(behind, face) ? face.getAxis() : c.getHorizontalDirection().getAxis();
        return defaultBlockState().setValue(AXIS, axis).setValue(WATERLOGGED, c.getLevel().getFluidState(c.getClickedPos()).getType() == Fluids.WATER);
    }

    /** The two flanges are the oil ports; the sides are not. */
    public boolean acceptsOilLineOn(BlockState state, Direction face) {
        return face != null && face.getAxis() == state.getValue(AXIS);
    }

    @Override protected BlockState updateShape(BlockState state, Direction d, BlockState neighbour, LevelAccessor level, BlockPos pos, BlockPos neighbourPos) {
        if (state.getValue(WATERLOGGED)) level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        return super.updateShape(state, d, neighbour, level, pos, neighbourPos);
    }

    @Override protected FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.MODEL; }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        return switch (s.getValue(AXIS)) { case X -> ALONG_X; case Y -> ALONG_Y; default -> ALONG_Z; };
    }
    @Override protected BlockState rotate(BlockState s, Rotation r) {
        return r == Rotation.CLOCKWISE_90 || r == Rotation.COUNTERCLOCKWISE_90 ? switch (s.getValue(AXIS)) {
            case X -> s.setValue(AXIS, Direction.Axis.Z);
            case Z -> s.setValue(AXIS, Direction.Axis.X);
            default -> s;
        } : s;
    }

    @Override public BlockEntity newBlockEntity(BlockPos p, BlockState s) { return new LubeOilPipeMonitorBlockEntity(p, s); }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide()) return null;
        return dev.bwr.mod.TickProbe.wrap(createTickerHelper(type, dev.bwr.mod.registry.BwrBlockEntities.LUBE_OIL_PIPE_MONITOR.get(),
                (l, p, st, be) -> be.serverTick()));
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (!old.is(this)) OilLineNetwork.changed(level, pos);
    }

    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        super.onRemove(state, level, pos, replacement, moving);
        if (!replacement.is(this)) OilLineNetwork.changed(level, pos);
    }

    @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                                       net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
        // A wiring tool is the item's business (select the monitor, open its Networking screen), not the block's.
        if (stack.getItem() instanceof dev.bwr.mod.panel.NetworkingWrenchItem
                || stack.getItem() instanceof dev.bwr.mod.panel.PanelLinkerItem
                || stack.getItem() instanceof dev.bwr.mod.panel.PanelWrenchItem) {
            return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        if (player instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof LubeOilPipeMonitorBlockEntity be) {
            be.observe();
            dev.bwr.mod.gui.LubeOilPipeMonitorMenu.open(sp, be);
        }
        return InteractionResult.CONSUME;
    }

    @Override public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.bwr.oil_monitor.placing"));
        lines.add(Component.translatable("tooltip.bwr.oil_monitor.reads"));
        lines.add(Component.translatable("tooltip.bwr.oil_monitor.flags"));
        super.appendHoverText(stack, context, lines, flag);
    }
}
