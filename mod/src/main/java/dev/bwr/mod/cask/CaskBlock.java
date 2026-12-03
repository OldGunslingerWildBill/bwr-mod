package dev.bwr.mod.cask;

import com.mojang.serialization.MapCodec;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.text.BwrText;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;

/**
 * One cell of a dry storage cask (3 x 3 x 6 of them make one). It has a round collision shape cut from the cask's cylinder, and is so hard that it is a
 * deliberate job to break: breaking any cell takes the whole cask down and drops it as one item with its fuel. Explosions do nothing to it.
 * The middle of the bottom layer is the controller and carries the block entity.
 */
public class CaskBlock extends BaseEntityBlock implements SimpleWaterloggedBlock {
    public static final MapCodec<CaskBlock> CODEC = simpleCodec(CaskBlock::new);
    public static final IntegerProperty PX = IntegerProperty.create("px", 0, CaskLayout.WIDTH - 1);
    public static final IntegerProperty PZ = IntegerProperty.create("pz", 0, CaskLayout.WIDTH - 1);
    public static final IntegerProperty PY = IntegerProperty.create("py", 0, CaskLayout.CELLS_HIGH - 1);
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    public CaskBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(PX, 1).setValue(PZ, 1).setValue(PY, 0).setValue(WATERLOGGED, false));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<net.minecraft.world.level.block.Block, BlockState> builder) {
        builder.add(PX, PZ, PY, WATERLOGGED);
    }

    public static boolean isController(BlockState state) {
        return state.getValue(PX) == 1 && state.getValue(PZ) == 1 && state.getValue(PY) == 0;
    }

    /** The controller's position for the cell of this state at {@code pos}. */
    public static BlockPos controllerOf(BlockState state, BlockPos pos) {
        return pos.offset(1 - state.getValue(PX), -state.getValue(PY), 1 - state.getValue(PZ));
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE; // the controller's renderer draws the whole cask
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return CaskLayout.shape(state.getValue(PX), state.getValue(PZ), state.getValue(PY));
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return getShape(state, level, pos, context);
    }

    @Override
    protected VoxelShape getVisualShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return net.minecraft.world.phys.shapes.Shapes.empty();
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return false;
    }

    @Override
    protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
        return 1.0F;
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction dir, BlockState neighbour, LevelAccessor level, BlockPos pos, BlockPos neighbourPos) {
        if (state.getValue(WATERLOGGED)) {
            level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        }
        return state;
    }

    @Override
    public boolean canPlaceLiquid(@Nullable Player player, BlockGetter level, BlockPos pos, BlockState state, net.minecraft.world.level.material.Fluid fluid) {
        return false;
    }

    @Override
    public boolean placeLiquid(LevelAccessor level, BlockPos pos, BlockState state, FluidState fluid) {
        return false;
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return null; // placed only by Casks.place
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return isController(state) ? new CaskBlockEntity(pos, state) : null;
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        return new ItemStack(dev.bwr.mod.registry.BwrItems.CASK.get());
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, net.minecraft.world.level.block.Block block, BlockPos from, boolean moved) {
        if (!level.isClientSide() && level.getBlockEntity(controllerOf(state, pos)) instanceof CaskBlockEntity cask) {
            cask.surroundingsChanged();
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!level.isClientSide() && !state.is(newState.getBlock())) {
            // a cell went (a creative player, a command, a piston): the whole cask comes down and drops intact with its contents
            Casks.removeWhole(level, controllerOf(state, pos), true, pos);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.getBlockEntity(controllerOf(state, pos)) instanceof CaskBlockEntity cask) {
            if (!level.isClientSide()) {
                CaskBlockEntity.openOrReport(cask, player);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide());
    }
}
