package dev.bwr.mod.converter;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The Redstone Converter: a small adaptor that turns a switch or button on a panel into a redstone signal for vanilla and other
 * mods' machinery. It is placed against the block it should power, and gives that block, and only that block, strength 15
 * while it is ON and nothing while it is OFF. ON and OFF are set only by a player (or a computer program the player wrote)
 * through a linked switch or button; the block itself reads and decides nothing.
 *
 * <p>Only the facing side is powered, and strongly (like a lever on that block): a piston, lamp or door it is placed against
 * gets the signal, and so does redstone dust or a repeater leading away from that block, but the converter's other five sides
 * stay quiet so it cannot switch something the player did not put it against.
 *
 * <p>It never powers this mod's own blocks: a pump, valve, door or lamp of the plant takes its orders from panels, computers and
 * its own screens, and the converter must not be a side door to them. It gives nothing to a {@code bwr} block it faces, and
 * gives no strong power to a block that touches one, so the signal cannot reach a plant machine through a block between them.
 */
public final class RedstoneConverterBlock extends BaseEntityBlock {
    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    public static final BooleanProperty POWERED = BooleanProperty.create("powered");
    public static final MapCodec<RedstoneConverterBlock> CODEC = simpleCodec(RedstoneConverterBlock::new);

    public RedstoneConverterBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(POWERED, false));
    }

    @Override
    protected MapCodec<RedstoneConverterBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, POWERED);
    }

    /** Placed against a block, it faces that block: the face the player clicked is the converter's back. */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getClickedFace().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new RedstoneConverterBlockEntity(pos, state);
    }

    /** The model's body (12 x 12 x 5 pixels) and its lamp (to 6), against the faced block; the north shape turned to each facing. */
    private static final VoxelShape[] SHAPES = new VoxelShape[6];

    static {
        SHAPES[Direction.NORTH.ordinal()] = Block.box(2, 2, 0, 14, 14, 6);
        SHAPES[Direction.SOUTH.ordinal()] = Block.box(2, 2, 10, 14, 14, 16);
        SHAPES[Direction.EAST.ordinal()] = Block.box(10, 2, 2, 16, 14, 14);
        SHAPES[Direction.WEST.ordinal()] = Block.box(0, 2, 2, 6, 14, 14);
        SHAPES[Direction.UP.ordinal()] = Block.box(2, 10, 2, 14, 16, 14);
        SHAPES[Direction.DOWN.ordinal()] = Block.box(2, 0, 2, 14, 6, 14);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[state.getValue(FACING).ordinal()];
    }

    /** Taking a powered converter away tells what touched the block it powered (it was strong power through that block). */
    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && !level.isClientSide() && state.getValue(POWERED)) {
            notify(level, pos, this, state.getValue(FACING));
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    // ---- redstone: out of the facing side only

    @Override
    protected boolean isSignalSource(BlockState state) {
        return true;
    }

    /** Whether this block may give the block it faces a signal at all: never one of this mod's blocks. */
    static boolean mayPower(BlockGetter level, BlockPos pos, BlockState state) {
        return !isPlantBlock(level.getBlockState(pos.relative(state.getValue(FACING))));
    }

    static boolean isPlantBlock(BlockState state) {
        return "bwr".equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace());
    }

    /** `direction` points from the receiving block toward this one, so the block we face asks with our facing reversed. */
    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return state.getValue(POWERED) && direction == state.getValue(FACING).getOpposite() && mayPower(level, pos, state) ? 15 : 0;
    }

    @Override
    protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        if (getSignal(state, level, pos, direction) == 0) {
            return 0;
        }
        // Strong power makes the block we face pass the signal on to everything touching it; not if one of those is the plant's.
        BlockPos target = pos.relative(state.getValue(FACING));
        for (Direction side : Direction.values()) {
            BlockPos next = target.relative(side);
            if (!next.equals(pos) && isPlantBlock(level.getBlockState(next))) {
                return 0;
            }
        }
        return 15;
    }

    /** Sets the latched state on the block and tells the block it faces (and what touches that block) about it. */
    static void setPowered(Level level, BlockPos pos, BlockState state, boolean on) {
        if (state.getValue(POWERED) != on) {
            level.setBlock(pos, state.setValue(POWERED, on), 3);
        }
        notify(level, pos, state.getBlock(), state.getValue(FACING));
    }

    static void notify(Level level, BlockPos pos, Block block, Direction facing) {
        level.updateNeighborsAt(pos, block);
        level.updateNeighborsAt(pos.relative(facing), block);
    }
}
