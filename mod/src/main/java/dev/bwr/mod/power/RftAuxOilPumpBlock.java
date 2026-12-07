package dev.bwr.mod.power;

import dev.bwr.mod.world.AssemblyAccess;
import dev.bwr.mod.world.LoadedWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.energy.IEnergyStorage;

/**
 * The Feed Pump Turbine Auxiliary Oil Pump at its real size (TURBINE-DRIVEN-PUMPS.md, "The auxiliary oil pump set"): a pump set two blocks
 * wide and one deep, one block id. It follows the full-size machines' contract ({@link dev.bwr.mod.offgas.BigMachineBlock}: one controller
 * with the block entity, every cell answers for it, breaking one cell removes the machine and drops one item) but stays a
 * {@link TurbineAuxBlock}, because the oil network, the screen, the peripheral and the signal layer all know the pump as one.
 * <ul>
 *   <li>{@code cell=0}, the <b>pump cell</b>: the controller, with the block entity and the two oil flanges (suction on its back, discharge
 *   on its front), exactly where the one-block pump of the first builds had them;</li>
 *   <li>{@code cell=1}, the <b>motor cell</b>: on the pump cell's {@link #motorSide} (the left of someone looking at the front), no block
 *   entity. FE goes in on any free face of it (the terminal box), and still on the pump cell's top, bottom and free side.</li>
 * </ul>
 * A pump saved by a build from before the two-block model loads as a pump cell alone and works as it did; right-clicking it sets its
 * motor when that cell is free.
 */
public class RftAuxOilPumpBlock extends TurbineAuxBlock {
    public static final IntegerProperty CELL = IntegerProperty.create("cell", 0, 1);
    /** Collision as authored facing north: [cell][box]{x0, y0, z0, x1, y1, z1}. The plinth and the set, the nozzle run, the control station. */
    private static final double[][][] BOXES = {
            {{.10, 0, .20, 1, .72, .80}, {.25, .25, 0, .75, .75, 1}},
            {{0, 0, .20, .56, .72, .80}, {.66, 0, .235, .82, .99, .36}}};
    private static final VoxelShape[][] SHAPES = new VoxelShape[2][4];
    static {
        for (int cell = 0; cell < 2; cell++)
            for (Direction d : Direction.Plane.HORIZONTAL) {
                VoxelShape shape = Shapes.empty();
                for (double[] b : BOXES[cell]) {
                    double x = b[0], y = b[1], z = b[2], X = b[3], Y = b[4], Z = b[5];
                    shape = Shapes.or(shape, switch (d) {   // the turns of BigLayout
                        case EAST -> Shapes.box(1 - Z, y, x, 1 - z, Y, X);
                        case SOUTH -> Shapes.box(1 - X, y, 1 - Z, 1 - x, Y, 1 - z);
                        case WEST -> Shapes.box(z, y, 1 - X, Z, Y, 1 - x);
                        default -> Shapes.box(x, y, z, X, Y, Z);
                    });
                }
                SHAPES[cell][d.get2DDataValue()] = shape;
            }
    }

    public RftAuxOilPumpBlock(Properties properties) {
        // The codec stays TurbineAuxBlock's (kind): nothing builds this block from data.
        super(properties.pushReaction(PushReaction.BLOCK), Kind.RFT_OIL_PUMP);
        registerDefaultState(defaultBlockState().setValue(CELL, 0));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        super.createBlockStateDefinition(b);
        b.add(CELL);
    }

    public static boolean isMotor(BlockState s) { return s.getValue(CELL) == 1; }
    /** Where the motor cell lies from the pump cell: the model's +X turned with the facing (east of a pump facing north). */
    public static Direction motorSide(Direction facing) { return facing.getClockWise(); }
    public static BlockPos motorPos(BlockPos pump, Direction facing) { return pump.relative(motorSide(facing)); }

    /** The pump cell (the controller) of the set this cell belongs to. */
    public BlockPos root(BlockPos pos, BlockState s) {
        return isMotor(s) ? pos.relative(motorSide(s.getValue(FACING)).getOpposite()) : pos;
    }

    /** The other cell of the set, if it stands there as it should; or null (a pump from before the two-block model has no motor cell). */
    private BlockPos partner(Level level, BlockPos pos, BlockState s) {
        Direction facing = s.getValue(FACING);
        BlockPos other = isMotor(s) ? root(pos, s) : motorPos(pos, facing);
        BlockState os = LoadedWorld.state(level, other);
        return os != null && os.is(this) && os.getValue(FACING) == facing && isMotor(os) != isMotor(s) ? other : null;
    }

    /** The controller block entity for any cell of the set, or null. */
    public TurbineAuxBlockEntity controller(Level level, BlockPos pos, BlockState s) {
        BlockPos root = isMotor(s) ? partner(level, pos, s) : pos;
        return root != null && LoadedWorld.blockEntity(level, root) instanceof TurbineAuxBlockEntity be && !be.isRemoved() ? be : null;
    }

    /** Both cells of a set, the pump cell at {@code pos} (what placing the item does; tests and pictures use it). */
    public static void place(Level level, BlockPos pos, Direction facing) {
        var block = dev.bwr.mod.registry.BwrBlocks.RFT_AUX_OIL_PUMP.get();
        level.setBlock(pos, block.defaultBlockState().setValue(FACING, facing), Block.UPDATE_ALL);
        level.setBlock(motorPos(pos, facing), block.defaultBlockState().setValue(FACING, facing).setValue(CELL, 1), Block.UPDATE_ALL);
    }

    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        return SHAPES[s.getValue(CELL)][s.getValue(FACING).get2DDataValue()];
    }

    @Override public BlockEntity newBlockEntity(BlockPos p, BlockState s) { return isMotor(s) ? null : super.newBlockEntity(p, s); }

    // ---- ports: the oil flanges are the pump cell's; the motor cell has none

    @Override public dev.bwr.mod.piping.OilLineNetwork.Role oilPortAt(BlockState s, Direction face) {
        return isMotor(s) ? null : super.oilPortAt(s, face);
    }

    /** The pump cell takes FE as the one-block pump did (every face but its two flanges); the motor cell on every face but the coupling's. */
    @Override public boolean acFace(BlockState s, Direction side) {
        if (!isMotor(s)) return super.acFace(s, side);
        return side != null && side != motorSide(s.getValue(FACING)).getOpposite();
    }

    /** The FE bus as seen from the motor cell (the pump cell's is the block entity's own capability). */
    public IEnergyStorage motorEnergy(Level level, BlockPos pos, BlockState s, Direction side) {
        if (!isMotor(s) || side == null || !acFace(s, side)) return null;
        var be = controller(level, pos, s);
        return be == null ? null : be.acEnergy;
    }

    @Override protected boolean rftPowered(Level level, BlockPos pos, BlockState s) {
        var other = partner(level, pos, s);
        return level.hasNeighborSignal(pos) || other != null && level.hasNeighborSignal(other);
    }

    // ---- placement and removal

    private boolean motorFits(Level level, LivingEntity player, BlockPos motor) {
        return level.isLoaded(motor) && AssemblyAccess.permitted(level, player, motor) && !level.isOutsideBuildHeight(motor)
                && level.getWorldBorder().isWithinBounds(motor) && level.getBlockState(motor).canBeReplaced();
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        Direction facing = c.getHorizontalDirection().getOpposite();
        return motorFits(c.getLevel(), c.getPlayer(), motorPos(c.getClickedPos(), facing)) ? defaultBlockState().setValue(FACING, facing) : null;
    }

    private boolean setMotor(Level level, BlockPos pump, BlockState s, LivingEntity who) {
        BlockPos motor = motorPos(pump, s.getValue(FACING));
        if (!motorFits(level, who, motor)) return false;
        return level.setBlock(motor, s.setValue(CELL, 1), Block.UPDATE_ALL);
    }

    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level.isClientSide() || isMotor(state)) return;
        // Re-checked before the write; a refused placement never removes another block.
        if (!setMotor(level, pos, state, placer)) AssemblyAccess.refusePlacement(level, pos, placer, stack);
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (level.isClientSide() || old.is(this)) return;
        if (isMotor(state)) {
            level.invalidateCapabilities(pos);
            // a redstone signal already standing against the motor counts from the moment the motor is set
            if (controller(level, pos, state) instanceof TurbineAuxBlockEntity be) be.rftPumpRedstone(rftPowered(level, pos, state));
        }
    }

    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        // Looked up before the block entity goes: breaking either cell takes the other with it, without a second drop.
        BlockPos other = level.isClientSide() || replacement.is(this) ? null : partner(level, pos, state);
        super.onRemove(state, level, pos, replacement, moving);
        if (isMotor(state) && !level.isClientSide()) level.invalidateCapabilities(pos);
        if (other != null) level.removeBlock(other, false);
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, BlockPos changed, boolean moving) {
        super.neighborChanged(state, level, pos, neighbor, changed, moving);
        // Redstone against the motor cell is the pump's too (the pump cell's own change is the super's).
        if (isMotor(state) && !level.isClientSide() && controller(level, pos, state) instanceof TurbineAuxBlockEntity be)
            be.rftPumpRedstone(rftPowered(level, pos, state));
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer sp) {
            BlockPos root = root(pos, state);
            BlockState rs = LoadedWorld.state(level, root);
            if (rs != null && rs.is(this) && !isMotor(rs)) {
                // A pump from before the two-block model: its motor is set the first time it is used, when the cell is free.
                if (partner(level, root, rs) == null) setMotor(level, root, rs, sp);
                dev.bwr.mod.gui.TurbineAuxMenu.open(sp, root);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide());
    }
}
