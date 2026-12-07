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
 * The Generator Cooling Skid at full size (TURBINE-AUX.md, <i>The full-size Generator Cooling Skid</i>): a stator cooling water unit and a
 * hydrogen station on one skid, five blocks wide, three deep and two high less the pipe chase at the middle of its back, built the way the
 * Oil Filter Housing is ({@link OilFilterHousingBlock}: the properties {@code formed} and {@code cell}, a {@link BigLayout}, one controller
 * cell with the block entity, the model drawn once by the controller, every cell answering for it, break one and all go). It stays a
 * {@link TurbineAuxBlock} of kind {@link Kind#GEN_COOLING} with the same block id and block entity, so everything that knew the skid still does.
 * <ul>
 *   <li>{@code formed=false} (the default state) is the <b>one-block skid</b> every world saved before this had: it loads, cools, keeps its
 *   hydrogen, switches and water and draws its old model, exactly as before. It can no longer be placed; right-clicking it with a skid item
 *   rebuilds it at full size in place when the other cells are free (the item is not used up, the block entity stays).</li>
 *   <li>{@code formed=true}: the controller is a cell of the <b>back row</b>, the row that goes against the generator. A skid is the
 *   generator's when any of its cells stands against a generator block (the rule of the one-block skid, for every cell). The two cooling
 *   water flanges are on the left end seen from the front: cold in on the back cell, warmed out on the front cell, both on the floor row.
 *   FE goes in on any face of any cell but those two flange faces.</li>
 * </ul>
 */
public class GeneratorCoolingSkidBlock extends TurbineAuxBlock implements BigMachine {
    public static final BooleanProperty FORMED = BigMachineBlock.FORMED;
    public static final BigLayout LAYOUT = BigLayout.of("generator_cooling_skid");
    public static final IntegerProperty CELL = IntegerProperty.create("cell", 0, LAYOUT.count() - 1);
    public static final MapCodec<GeneratorCoolingSkidBlock> CODEC = simpleCodec(GeneratorCoolingSkidBlock::new);
    private static final BigLayout.Port COLD_IN = LAYOUT.port("COLD_IN"), HOT_OUT = LAYOUT.port("HOT_OUT");
    private static final ThreadLocal<Boolean> REMOVING = ThreadLocal.withInitial(() -> false);

    public GeneratorCoolingSkidBlock(Properties properties) {
        super(properties.pushReaction(PushReaction.BLOCK), Kind.GEN_COOLING);
        registerDefaultState(defaultBlockState().setValue(FORMED, false).setValue(CELL, 0));
    }

    @Override protected MapCodec<GeneratorCoolingSkidBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        super.createBlockStateDefinition(b);
        b.add(FORMED, CELL);
    }

    // ---- the layout

    @Override public BigLayout layoutOf() { return LAYOUT; }
    @Override public BlockPos layoutSize() { return LAYOUT.size; }
    public boolean isController(BlockState s) { return s.getValue(FORMED) && s.getValue(CELL) == LAYOUT.controllerOrdinal(); }
    /** The controller cell's state of a full-size skid facing {@code facing}. */
    public BlockState controllerState(Direction facing) { return formedState(defaultBlockState(), facing, LAYOUT.controllerOrdinal()); }
    private static BlockState formedState(BlockState base, Direction facing, int ordinal) {
        return base.setValue(FORMED, true).setValue(FACING, facing).setValue(CELL, ordinal);
    }

    @Override public BlockPos rootOf(BlockPos pos, BlockState s) {
        return s.getValue(FORMED) ? LAYOUT.rootOf(pos, s.getValue(FACING), LAYOUT.cell(s.getValue(CELL))) : pos;
    }

    /** Every cell of the full-size skid with its controller at {@code root} (the one-block skid: itself). */
    public List<BlockPos> cells(BlockPos root, BlockState s) {
        if (!s.getValue(FORMED)) return List.of(root);
        var out = new java.util.ArrayList<BlockPos>(LAYOUT.count());
        for (var cell : LAYOUT.cells) out.add(LAYOUT.world(root, s.getValue(FACING), cell));
        return out;
    }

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

    // ---- ports: the two cooling water flanges are each on one cell of a full-size skid; FE on every other face

    @Override public Direction coldInFace(BlockState s) { return s.getValue(FORMED) ? LAYOUT.portFace(COLD_IN, s.getValue(FACING)) : super.coldInFace(s); }
    @Override public Direction hotOutFace(BlockState s) { return s.getValue(FORMED) ? LAYOUT.portFace(HOT_OUT, s.getValue(FACING)) : super.hotOutFace(s); }
    @Override public int waterPort(BlockState s, Direction face) {
        if (!s.getValue(FORMED)) return super.waterPort(s, face);
        if (face == null) return 0;
        int cell = s.getValue(CELL);
        return cell == COLD_IN.ordinal() && face == coldInFace(s) ? 1 : cell == HOT_OUT.ordinal() && face == hotOutFace(s) ? 2 : 0;
    }
    @Override public BlockPos hotOutPos(BlockPos root, BlockState s) { return s.getValue(FORMED) ? LAYOUT.portPos(root, s.getValue(FACING), HOT_OUT) : root; }
    /** The cell of the full-size skid at {@code root} that carries the cold inlet flange. */
    public BlockPos coldInPos(BlockPos root, BlockState s) { return s.getValue(FORMED) ? LAYOUT.portPos(root, s.getValue(FACING), COLD_IN) : root; }
    @Override public boolean acFace(BlockState s, Direction side) {
        return s.getValue(FORMED) ? side != null && waterPort(s, side) == 0 : super.acFace(s, side);
    }

    // ---- shape and drawing: the one-block skid is a block model, a full-size one is drawn by its controller (BigMachineRenderer)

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

    /** The horizontal direction of a generator block against {@code pos}, or null. */
    private static Direction generatorBeside(Level level, BlockPos pos) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            var s = dev.bwr.mod.world.LoadedWorld.state(level, pos.relative(d));
            if (s != null && s.getBlock() instanceof PowerModuleBlock b && b.generator()) return d;
        }
        return null;
    }

    /** Back to the generator the block aimed at stands against (the skid builds out from it); otherwise facing the player. */
    @Override public Direction placementFacing(BlockPlaceContext c) {
        Direction d = generatorBeside(c.getLevel(), c.getClickedPos());
        return d != null ? d.getOpposite() : c.getHorizontalDirection().getOpposite();
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        Direction facing = placementFacing(c);
        if (canPlaceAt(c.getLevel(), c.getPlayer(), c.getClickedPos(), facing)) return controllerState(facing);
        if (c.getPlayer() != null && !c.getLevel().isClientSide())
            c.getPlayer().displayClientMessage(BwrText.tr("status.bwr.generator_cooling_skid.no_room",
                    "Not enough room: the Generator Cooling Skid is 5 wide, 3 deep and 2 high. From the block you aim at (its back row) it takes one block to the right, three to the left and two more rows toward you"), true);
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

    /** Fills the other cells of the skid whose controller is at {@code root}; false when one cannot be set (the caller takes back what was set). */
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
     * Sets a whole full-size skid with its controller at {@code root} (tests and the client check; a player's placement goes through the
     * item) and attaches it to the generator it stands against. False, with nothing left behind, when a cell is taken.
     */
    public boolean build(Level l, BlockPos root, Direction facing) {
        if (!canPlaceAt(l, null, root, facing) || !l.getBlockState(root).canBeReplaced()) return false;
        var state = controllerState(facing);
        l.setBlock(root, state, Block.UPDATE_ALL);
        if (fill(l, root, state, null)) {
            attach(l, root);
            return true;
        }
        removeOthers(l, root, state);
        l.removeBlock(root, false);
        return false;
    }

    @Override public void setPlacedBy(Level l, BlockPos root, BlockState state, LivingEntity who, ItemStack stack) {
        if (l.isClientSide() || !isController(state)) {
            super.setPlacedBy(l, root, state, who, stack);
            return;
        }
        // Re-checked before any write; a failed placement never removes another block. The cells first, so that the skid is whole when it
        // looks for its generator.
        if (!fill(l, root, state, who)) {
            removeOthers(l, root, state);
            AssemblyAccess.refusePlacement(l, root, who, stack);
            return;
        }
        super.setPlacedBy(l, root, state, who, stack);
        if (who instanceof Player player && l.getBlockEntity(root) instanceof TurbineAuxBlockEntity be && be.module() == null)
            player.displayClientMessage(BwrText.tr("status.bwr.generator_cooling_skid.not_against",
                    "Placed, but no block of the skid is against a generator: it cools nothing until one is"), true);
    }

    /**
     * An old one-block skid rebuilt at full size in place: the block stays where it is and becomes the controller cell, so its block entity
     * (the hydrogen, the pump switch, the FE, the coolant and the cooling water) and its link to the generator are untouched. Its back turns
     * to the generator it stands against.
     */
    private void rebuild(Level l, BlockPos p, BlockState s, Player player) {
        Direction beside = generatorBeside(l, p);
        Direction facing = beside != null ? beside.getOpposite() : s.getValue(FACING);
        var formed = formedState(s, facing, LAYOUT.controllerOrdinal());
        boolean done = canPlaceAt(l, player, p, facing);
        if (done) {
            l.setBlock(p, formed, Block.UPDATE_ALL);
            if (!fill(l, p, formed, player)) {
                removeOthers(l, p, formed);
                l.setBlock(p, s, Block.UPDATE_ALL);
                done = false;
            }
            attach(l, p);
        }
        player.displayClientMessage(done ? BwrText.tr("status.bwr.generator_cooling_skid.rebuilt", "Rebuilt at full size; its hydrogen, its switch and its water are as they were. Pipe the cooling water to the two flanges on its left end")
                : BwrText.tr("status.bwr.generator_cooling_skid.no_room_rebuild",
                "Not enough room to rebuild it at full size (5 wide, 3 deep, 2 high: this block becomes its back row; take the old water pipes off its sides first). It keeps working as it is"), true);
    }

    // ---- use: any cell is the skid

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer sp && skidAt(level, pos) instanceof TurbineAuxBlockEntity be) dev.bwr.mod.gui.TurbineAuxMenu.open(sp, be.getBlockPos());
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

    // ---- removal: break one cell and the skid goes, dropping one item and (from the controller cell) the hydrogen as whole cylinders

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

    /** Removes every other cell of the skid with the controller at {@code root}; the controller cell's own removal drops the hydrogen. */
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
