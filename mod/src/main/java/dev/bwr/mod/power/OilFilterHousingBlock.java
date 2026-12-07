package dev.bwr.mod.power;

import com.mojang.serialization.MapCodec;
import dev.bwr.mod.offgas.BigLayout;
import dev.bwr.mod.offgas.BigMachine;
import dev.bwr.mod.offgas.BigMachineBlock;
import dev.bwr.mod.text.BwrText;
import dev.bwr.mod.world.AssemblyAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/**
 * The Oil Filter Housing at full size (TURBINE-AUX.md, <i>The full-size duplex filter</i>): a duplex turbine lube oil filter three blocks wide,
 * three high and one deep, built the way the mod's other full-size machines are ({@link BigMachineBlock}: the properties {@code formed} and
 * {@code cell}, a {@link BigLayout}, one controller cell with the block entity, the model drawn once by the controller, every cell answering
 * for it, break one and all go). It stays a {@link TurbineAuxBlock} of kind {@link Kind#OIL_FILTER} with the same block id and block entity,
 * so everything that knew the housing still does.
 * <ul>
 *   <li>{@code formed=false} (the default state) is the <b>one-block housing</b> every world saved before this had: it loads, filters, keeps
 *   its cartridges and its transfer valve and draws its old model, exactly as before. It can no longer be placed; right-clicking it with a
 *   housing item rebuilds it at full size in place when the eight other cells are free (the item is not used up, the block entity stays).</li>
 *   <li>{@code formed=true}: the controller is the <b>bottom middle</b> cell. It carries both oil flanges at its pipe centre, the inlet on
 *   its back and the outlet on its front, so the piping and the "back on the tank" rule are those of the one-block housing at that cell.</li>
 * </ul>
 */
public class OilFilterHousingBlock extends TurbineAuxBlock implements BigMachine {
    public static final BooleanProperty FORMED = BigMachineBlock.FORMED;
    public static final BigLayout LAYOUT = BigLayout.of("oil_filter_housing");
    public static final IntegerProperty CELL = IntegerProperty.create("cell", 0, LAYOUT.count() - 1);
    public static final MapCodec<OilFilterHousingBlock> CODEC = simpleCodec(OilFilterHousingBlock::new);
    private static final ThreadLocal<Boolean> REMOVING = ThreadLocal.withInitial(() -> false);

    public OilFilterHousingBlock(Properties properties) {
        super(properties.pushReaction(PushReaction.BLOCK), Kind.OIL_FILTER);
        registerDefaultState(defaultBlockState().setValue(FORMED, false).setValue(CELL, 0));
    }

    @Override protected MapCodec<OilFilterHousingBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        super.createBlockStateDefinition(b);
        b.add(FORMED, CELL);
    }

    // ---- the layout

    @Override public BigLayout layoutOf() { return LAYOUT; }
    @Override public BlockPos layoutSize() { return LAYOUT.size; }
    public boolean isController(BlockState s) { return s.getValue(FORMED) && s.getValue(CELL) == LAYOUT.controllerOrdinal(); }
    /** The controller cell's state of a full-size housing facing {@code facing}. */
    public BlockState controllerState(Direction facing) { return formedState(defaultBlockState(), facing, LAYOUT.controllerOrdinal()); }
    private static BlockState formedState(BlockState base, Direction facing, int ordinal) {
        return base.setValue(FORMED, true).setValue(FACING, facing).setValue(CELL, ordinal);
    }

    @Override public BlockPos rootOf(BlockPos pos, BlockState s) {
        return s.getValue(FORMED) ? LAYOUT.rootOf(pos, s.getValue(FACING), LAYOUT.cell(s.getValue(CELL))) : pos;
    }

    /** Of a full-size housing only the controller cell is in the pipe run: it has the two flanges. */
    @Override public boolean oilConduit(BlockState s) { return !s.getValue(FORMED) || isController(s); }
    @Override public boolean acceptsOilLineOn(BlockState s, Direction face) { return oilConduit(s) && super.acceptsOilLineOn(s, face); }

    @Override public List<BlockPos> touching(BlockPos root, BlockState s) {
        var out = super.touching(root, s);
        if (!s.getValue(FORMED)) return out;
        Direction facing = s.getValue(FACING);
        var own = new java.util.HashSet<BlockPos>();
        for (var cell : LAYOUT.cells) own.add(LAYOUT.world(root, facing, cell));
        out.removeIf(own::contains);
        for (var cell : LAYOUT.cells) {
            var at = LAYOUT.world(root, facing, cell);
            for (Direction d : Direction.values()) {
                var next = at.relative(d);
                if (!own.contains(next) && !out.contains(next)) out.add(next);
            }
        }
        return out;
    }

    @Override protected boolean housingPowered(Level level, BlockPos pos, BlockState s) {
        if (!s.getValue(FORMED)) return super.housingPowered(level, pos, s);
        BlockPos root = rootOf(pos, s);
        Direction facing = s.getValue(FACING);
        for (var cell : LAYOUT.cells) if (level.getBestNeighborSignal(LAYOUT.world(root, facing, cell)) > 0) return true;
        return false;
    }

    // ---- shape and drawing: the one-block housing is a block model, a full-size one is drawn by its controller (BigMachineRenderer)

    @Override protected RenderShape getRenderShape(BlockState s) {
        return !s.getValue(FORMED) ? RenderShape.MODEL : isController(s) ? RenderShape.ENTITYBLOCK_ANIMATED : RenderShape.INVISIBLE;
    }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        return s.getValue(FORMED) ? LAYOUT.cell(s.getValue(CELL)).shape(s.getValue(FACING)) : super.getShape(s, l, p, c);
    }
    @Override protected BlockState rotate(BlockState s, Rotation r) { return s.getValue(FORMED) ? s : super.rotate(s, r); }
    @Override protected BlockState mirror(BlockState s, Mirror m) { return s.getValue(FORMED) ? s : super.mirror(s, m); }
    @Override public BlockEntity newBlockEntity(BlockPos p, BlockState s) {
        return !s.getValue(FORMED) || isController(s) ? super.newBlockEntity(p, s) : null;
    }

    // ---- placement: always at full size

    /** Back to a Main Oil Tank the controller cell stands against (the inlet flange bolts on it); otherwise facing the player. */
    @Override public Direction placementFacing(BlockPlaceContext c) {
        for (Direction d : Direction.Plane.HORIZONTAL)
            if (tankAt(c.getLevel(), c.getClickedPos().relative(d))) return d.getOpposite();
        return c.getHorizontalDirection().getOpposite();
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        Direction facing = placementFacing(c);
        if (canPlaceAt(c.getLevel(), c.getPlayer(), c.getClickedPos(), facing)) return controllerState(facing);
        if (c.getPlayer() != null && !c.getLevel().isClientSide())
            c.getPlayer().displayClientMessage(BwrText.tr("status.bwr.oil_filter_housing.no_room",
                    "Not enough room: the Oil Filter Housing is 3 wide, 3 high and 1 deep, around the block you aim at (its bottom middle)"), true);
        return null;
    }

    @Override public boolean canPlaceAt(Level level, Player player, BlockPos root, Direction facing) {
        if (!level.isUnobstructed(null, Shapes.block().move(root.getX(), root.getY(), root.getZ()))) return false;
        for (var cell : LAYOUT.cells) {
            var p = LAYOUT.world(root, facing, cell);
            if (p.equals(root)) continue;
            if (!level.isLoaded(p) || !AssemblyAccess.permitted(level, player, p) || level.isOutsideBuildHeight(p) || !level.getWorldBorder().isWithinBounds(p)
                    || !level.getBlockState(p).canBeReplaced() || !level.isUnobstructed(null, cell.shape(facing).move(p.getX(), p.getY(), p.getZ()))) return false;
        }
        return true;
    }

    /** Fills the other cells of the housing whose controller is at {@code root}; false when one cannot be set (the caller takes back what was set). */
    private boolean fill(Level l, BlockPos root, BlockState rootState, LivingEntity who) {
        Direction facing = rootState.getValue(FACING);
        for (var cell : LAYOUT.cells) {
            var p = LAYOUT.world(root, facing, cell);
            if (p.equals(root)) continue;
            if (!AssemblyAccess.permitted(l, who, p) || !l.isLoaded(p) || !l.getBlockState(p).canBeReplaced()) return false;
        }
        for (var cell : LAYOUT.cells) {
            var p = LAYOUT.world(root, facing, cell);
            if (p.equals(root)) continue;
            if (!l.setBlock(p, formedState(defaultBlockState(), facing, cell.ordinal()), Block.UPDATE_ALL)) return false;
            l.invalidateCapabilities(p);
        }
        l.invalidateCapabilities(root);
        return true;
    }

    /**
     * Sets a whole full-size housing with its controller at {@code root} (tests and the client check; a player's placement goes through the
     * item). False, with nothing left behind, when a cell is taken.
     */
    public boolean build(Level l, BlockPos root, Direction facing) {
        if (!canPlaceAt(l, null, root, facing) || !l.getBlockState(root).canBeReplaced()) return false;
        var state = controllerState(facing);
        l.setBlock(root, state, Block.UPDATE_ALL);
        if (fill(l, root, state, null)) return true;
        removeOthers(l, root, state);
        l.removeBlock(root, false);
        return false;
    }

    @Override public void setPlacedBy(Level l, BlockPos root, BlockState state, LivingEntity who, ItemStack stack) {
        super.setPlacedBy(l, root, state, who, stack);
        if (l.isClientSide() || !isController(state)) return;
        // Re-checked before any write; a failed placement never removes another block.
        if (!fill(l, root, state, who)) {
            removeOthers(l, root, state);
            AssemblyAccess.refusePlacement(l, root, who, stack);
        }
    }

    /**
     * An old one-block housing rebuilt at full size in place: the block stays where it is and becomes the controller cell, so its block entity
     * (both cartridges with their loads, the transfer valve, the redstone reading), its tank and its pipes are untouched.
     */
    private void rebuild(Level l, BlockPos p, BlockState s, Player player) {
        Direction facing = s.getValue(FACING);
        var formed = formedState(s, facing, LAYOUT.controllerOrdinal());
        boolean done = canPlaceAt(l, player, p, facing);
        if (done) {
            l.setBlock(p, formed, Block.UPDATE_ALL);
            if (!fill(l, p, formed, player)) {
                removeOthers(l, p, formed);
                l.setBlock(p, s, Block.UPDATE_ALL);
                done = false;
            }
        }
        player.displayClientMessage(done ? BwrText.tr("status.bwr.oil_filter_housing.rebuilt", "Rebuilt at full size; the cartridges and the transfer valve are as they were")
                : BwrText.tr("status.bwr.oil_filter_housing.no_room_rebuild",
                "Not enough room to rebuild it at full size: it needs the block on each side of it and the two rows above, 3 wide, 3 high, 1 deep. It keeps working as it is"), true);
    }

    // ---- use: any cell is the housing

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer sp && housingAt(level, pos) instanceof TurbineAuxBlockEntity be) dev.bwr.mod.gui.OilFilterMenu.open(sp, be.getBlockPos());
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                                         InteractionHand hand, BlockHitResult hit) {
        if (!state.getValue(FORMED)) {
            if (!stack.is(asItem())) return super.useItemOn(stack, state, level, pos, player, hand, hit);
            if (!level.isClientSide()) rebuild(level, pos, state, player);
            return ItemInteractionResult.sidedSuccess(level.isClientSide());
        }
        BlockPos root = rootOf(pos, state);
        if (!level.isLoaded(root)) return ItemInteractionResult.FAIL;
        BlockState rs = level.getBlockState(root);
        if (rs.getBlock() != this || !isController(rs)) return ItemInteractionResult.FAIL;
        return super.useItemOn(stack, rs, level, root, player, hand, hit);
    }

    // ---- removal: break one cell and the housing goes, dropping one item and (from the controller cell) the cartridges

    @Override public BlockState playerWillDestroy(Level l, BlockPos p, BlockState s, Player player) {
        if (!l.isClientSide() && s.getValue(FORMED) && !isController(s) && !player.isCreative() && player.hasCorrectToolForDrops(s))
            popResource(l, p, new ItemStack(asItem()));
        return super.playerWillDestroy(l, p, s, player);
    }

    @Override protected void onRemove(BlockState s, Level l, BlockPos p, BlockState replacement, boolean moving) {
        super.onRemove(s, l, p, replacement, moving);
        if (l.isClientSide() || replacement.is(this) || !s.getValue(FORMED) || REMOVING.get()) return;
        removeOthers(l, rootOf(p, s), s);
    }

    /** Removes every other cell of the housing with the controller at {@code root}; the controller cell's own removal drops the cartridges. */
    private void removeOthers(Level l, BlockPos root, BlockState s) {
        REMOVING.set(true);
        try {
            Direction facing = s.getValue(FACING);
            for (var cell : LAYOUT.cells) {
                var other = LAYOUT.world(root, facing, cell);
                if (!l.isLoaded(other)) continue;
                BlockState os = l.getBlockState(other);
                if (os.getBlock() == this && os.getValue(FORMED) && os.getValue(FACING) == facing && os.getValue(CELL) == cell.ordinal()) l.removeBlock(other, false);
            }
        } finally {
            REMOVING.set(false);
        }
    }
}
