package dev.bwr.mod.reactor;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Reactor pressure vessel shell.
 *
 * <p>Structural only — it carries no block entity and no state. The shell's job
 * is to be present in the right places when the controller validates, and to be
 * the thing that fails when the overpressure model picks a component to break.
 *
 * <p>Unformed it is a plain cube. In a formed reactor it collides and is picked only where the drawn vessel's steel passes
 * through its cell ({@link VesselSolid}): the box's corners, which the round vessel never reaches, are empty, and a block may be
 * placed in such a cell (it replaces this one; the reactor stays formed, see {@link ReactorStructure}).
 */
public class ReactorVesselBlock extends Block {

    public ReactorVesselBlock(Properties properties) {
        // The assembled skin is rendered by the controller. Invisible build
        // cells must not occlude nozzles or cast a rectangular self-shadow.
        super(properties.noOcclusion().dynamicShape());
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        VoxelShape formed = VesselSolid.cellShape(world, pos);
        return formed != null ? formed : Shapes.block();
    }
    @Override protected VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return getShape(state, world, pos, context);
    }
    @Override protected VoxelShape getVisualShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return getShape(state, world, pos, context);
    }
    /** The vessel's water is not a block: a broken shell cell under it leaves air, not a water source. */
    @Override public boolean onDestroyedByPlayer(BlockState state, net.minecraft.world.level.Level level, BlockPos pos,
            net.minecraft.world.entity.player.Player player, boolean willHarvest, net.minecraft.world.level.material.FluidState fluid) {
        return super.onDestroyedByPlayer(state, level, pos, player, willHarvest,
                state.getFluidState().isEmpty() ? net.minecraft.world.level.material.Fluids.EMPTY.defaultFluidState() : fluid);
    }
    /** The same for anything else that removes the block through the level (which leaves the cell's fluid behind). */
    @Override protected void onRemove(BlockState state, net.minecraft.world.level.Level level, BlockPos pos, BlockState next, boolean moved) {
        super.onRemove(state, level, pos, next, moved);
        if (!level.isClientSide && next.is(net.minecraft.world.level.block.Blocks.WATER) && VesselSolid.flooded(level, pos)) {
            level.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
        }
    }
    /** A clear cell of a formed vessel gives way to the block being placed. (The context names the cell asked about either way.) */
    @Override protected boolean canBeReplaced(BlockState state, BlockPlaceContext context) {
        return VesselSolid.clear(context.getLevel(), context.getClickedPos())
                && context.getLevel().getBlockState(context.getClickedPos()) == state
                && !context.getItemInHand().is(asItem());
    }
}
