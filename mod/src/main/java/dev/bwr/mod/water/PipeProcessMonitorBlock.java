package dev.bwr.mod.water;

import com.mojang.serialization.MapCodec;
import dev.bwr.mod.piping.PipeTopology;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/**
 * The Pipe Process Monitor: a short flanged spool of High-Pressure Water Pipe with a strap-on gamma detector and a small
 * instrument enclosure, set <i>in</i> a water line. Like the motor-operated valve it is a valve node of the pipe survey
 * ({@link PipeTopology}), always open and never throttling, so water routes through it exactly as through plain pipe.
 * It measures, reports and raises two flags (high radiation, high temperature). It never acts on the plant.
 */
public final class PipeProcessMonitorBlock extends BaseEntityBlock {
    public static final MapCodec<PipeProcessMonitorBlock> CODEC = simpleCodec(PipeProcessMonitorBlock::new);
    /** The way the line runs through it. */
    public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.AXIS;
    /** Either alarm flag is up (the lamp on the enclosure). Cosmetic; the flags themselves are on the block entity. */
    public static final BooleanProperty ALARM = BooleanProperty.create("alarm");

    private static final VoxelShape ALONG_Z = box(1.5, 0, 0, 14.5, 16, 16);
    private static final VoxelShape ALONG_X = box(0, 0, 1.5, 16, 16, 14.5);

    public PipeProcessMonitorBlock(Properties properties) {
        super(properties.noOcclusion());
        registerDefaultState(stateDefinition.any().setValue(AXIS, Direction.Axis.Z).setValue(ALARM, false));
    }

    @Override protected MapCodec<PipeProcessMonitorBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(AXIS, ALARM); }

    /** Against the end of a water line the monitor continues that line; anywhere else it lies along the way the player faces. */
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        Direction face = c.getClickedFace();
        BlockState behind = c.getLevel().getBlockState(c.getClickedPos().relative(face.getOpposite()));
        Direction.Axis axis = WaterLineNetwork.acceptsLineOn(behind, face) ? face.getAxis()
                : c.getHorizontalDirection().getAxis();
        return defaultBlockState().setValue(AXIS, axis);
    }

    /** The two flanges are the water ports; the sides are not. */
    public boolean acceptsWaterLineOn(BlockState state, Direction face) {
        return face != null && face.getAxis() == state.getValue(AXIS);
    }

    @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.MODEL; }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        return s.getValue(AXIS) == Direction.Axis.X ? ALONG_X : ALONG_Z;
    }
    @Override protected BlockState rotate(BlockState s, Rotation r) {
        return r == Rotation.CLOCKWISE_90 || r == Rotation.COUNTERCLOCKWISE_90 ? switch (s.getValue(AXIS)) {
            case X -> s.setValue(AXIS, Direction.Axis.Z);
            case Z -> s.setValue(AXIS, Direction.Axis.X);
            default -> s;
        } : s;
    }

    @Override public BlockEntity newBlockEntity(BlockPos p, BlockState s) { return new PipeProcessMonitorBlockEntity(p, s); }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide()) return null;
        return dev.bwr.mod.TickProbe.wrap(createTickerHelper(type, dev.bwr.mod.registry.BwrBlockEntities.PIPE_PROCESS_MONITOR.get(),
                (l, p, st, be) -> be.serverTick()));
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (!old.is(this)) PipeTopology.changed(level, pos);
    }

    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        super.onRemove(state, level, pos, replacement, moving);
        if (!replacement.is(this)) PipeTopology.changed(level, pos);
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
        if (player instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof PipeProcessMonitorBlockEntity be) {
            be.observe();
            dev.bwr.mod.gui.PipeProcessMonitorMenu.open(sp, be);
        }
        return InteractionResult.CONSUME;
    }

    @Override public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.bwr.water_pipe.rating"));
        lines.add(Component.translatable("tooltip.bwr.pipe_monitor.placing"));
        lines.add(Component.translatable("tooltip.bwr.pipe_monitor.reads"));
        lines.add(Component.translatable("tooltip.bwr.pipe_monitor.flags"));
        super.appendHoverText(stack, context, lines, flag);
    }
}
