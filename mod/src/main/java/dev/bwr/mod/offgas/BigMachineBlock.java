package dev.bwr.mod.offgas;

import dev.bwr.mod.eccs.TurbineAssemblyBlock;
import dev.bwr.mod.world.AssemblyAccess;
import dev.bwr.mod.world.LoadedWorld;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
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
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A real-size machine built from many blocks of one block id, no block entity in the parts. The machine's own block id is the controller:
 * property {@code formed} says whether the block is part of a full-size machine, {@code cell} which cell of the {@link BigLayout} it is.
 * {@code formed=false} (the default state) is the old compact one-block unit: it keeps its old model and behaviour, so a world saved before the
 * full-size machines loads and runs exactly as before. Right-clicking one with its own item rebuilds it in place at full size, when the cells are
 * free (the item is not used up). The controller block entity ticks and holds all the state; any cell forwards a click, a capability and a
 * peripheral lookup to it. Breaking any cell removes the whole machine and drops one item.
 */
public abstract class BigMachineBlock extends BaseEntityBlock implements AirPort, BigMachine {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty FORMED = BooleanProperty.create("formed");
    private static final ThreadLocal<Boolean> REMOVING = ThreadLocal.withInitial(() -> false);

    protected BigMachineBlock(Properties p) {
        super(p.noOcclusion().pushReaction(PushReaction.BLOCK));
    }

    protected abstract BigLayout layout();
    protected abstract IntegerProperty cellProperty();
    /** The compact legacy block's flange on a face, or null. */
    protected AirLineNetwork.Role legacyAirPort(BlockState s, Direction face) { return null; }
    /** What a click does, on the controller block entity (at {@code root}; the block itself for a compact unit). */
    protected abstract InteractionResult click(Level l, BlockPos root, BlockState rootState, Player player, BlockHitResult hit);

    protected BlockState formedState(BlockState base, Direction facing, int ordinal) {
        return base.setValue(FORMED, true).setValue(FACING, facing).setValue(cellProperty(), ordinal);
    }

    /** The controller cell's state for a full-size machine facing {@code facing} (what placing the item sets). */
    public final BlockState controllerState(Direction facing) { return formedState(defaultBlockState(), facing, layout().controllerOrdinal()); }
    @Override public final BigLayout layoutOf() { return layout(); }
    @Override public final BlockPos layoutSize() { return layout().size; }

    public final boolean isController(BlockState s) {
        return s.getValue(FORMED) && s.getValue(cellProperty()) == layout().controllerOrdinal();
    }

    /** The controller position of the machine this state at {@code pos} belongs to (the position itself for a compact unit). */
    public final BlockPos root(BlockPos pos, BlockState s) {
        if (!s.getValue(FORMED)) return pos;
        var layout = layout();
        return layout.rootOf(pos, s.getValue(FACING), layout.cell(s.getValue(cellProperty())));
    }

    /** The controller block entity for a block of this kind at {@code pos}, or null (an unloaded or broken machine). */
    public final BlockEntity controller(Level l, BlockPos pos, BlockState s) {
        BlockPos root = root(pos, s);
        if (!l.isLoaded(root)) return null;
        BlockState rs = l.getBlockState(root);
        if (rs.getBlock() != this || !(rs.getValue(FORMED) ? isController(rs) && rs.getValue(FACING) == s.getValue(FACING) : !s.getValue(FORMED))) return null;
        return l.getBlockEntity(root);
    }

    public static BlockEntity controllerOf(Level l, BlockPos pos, BlockState s) {
        return s.getBlock() instanceof BigMachineBlock b ? b.controller(l, pos, s) : null;
    }

    /** An outside face of a machine: the neighbouring position and the face of it that touches the machine. */
    public record OutFace(BlockPos neighbour, Direction facing, BlockPos cell) {}

    /**
     * Every outside face of the machine whose controller is at {@code root} (compact unit: its six faces), the flange faces named in
     * {@code skipRoles} left out. Used to offer gas to the tanks and pipes that touch any part of a full-size machine.
     */
    public final java.util.List<OutFace> outerFaces(Level l, BlockPos root, BlockState rootState, String... skipRoles) {
        var out = new java.util.ArrayList<OutFace>();
        if (!rootState.getValue(FORMED)) {
            for (Direction d : Direction.values()) out.add(new OutFace(root.relative(d), d.getOpposite(), root));
            return out;
        }
        var layout = layout();
        Direction facing = rootState.getValue(FACING);
        for (var cell : layout.cells) {
            var at = layout.world(root, facing, cell);
            var port = layout.portAt(cell.ordinal());
            for (Direction d : Direction.values()) {
                var next = at.relative(d);
                if (port != null && layout.portFace(port, facing) == d && java.util.Arrays.asList(skipRoles).contains(port.role())) continue;
                if (l.isLoaded(next)) {
                    BlockState ns = l.getBlockState(next);
                    if (ns.getBlock() == this && ns.getValue(FORMED) && ns.getValue(FACING) == facing) continue;
                }
                out.add(new OutFace(next, d.getOpposite(), at));
            }
        }
        return out;
    }

    @Override protected RenderShape getRenderShape(BlockState s) {
        return !s.getValue(FORMED) ? RenderShape.MODEL : isController(s) ? RenderShape.ENTITYBLOCK_ANIMATED : RenderShape.INVISIBLE;
    }

    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        return s.getValue(FORMED) ? layout().cell(s.getValue(cellProperty())).shape(s.getValue(FACING)) : Shapes.block();
    }

    @Override public final BlockEntity newBlockEntity(BlockPos p, BlockState s) {
        return !s.getValue(FORMED) || isController(s) ? createController(p, s) : null;
    }

    protected abstract BlockEntity createController(BlockPos p, BlockState s);

    @Override public final AirLineNetwork.Role airPortAt(BlockState s, Direction face) {
        if (!s.getValue(FORMED)) return legacyAirPort(s, face);
        var layout = layout();
        var port = layout.portAt(s.getValue(cellProperty()));
        if (port == null || layout.portFace(port, s.getValue(FACING)) != face) return null;
        try { return AirLineNetwork.Role.valueOf(port.role()); } catch (IllegalArgumentException e) { return null; }
    }

    /** True when the cell at {@code pos} (in {@code s}) has a flange of role {@code role} on {@code face} (the steam inlet is not an air role). */
    public final boolean hasPort(BlockState s, Direction face, String role) {
        if (!s.getValue(FORMED)) return false;
        var layout = layout();
        var port = layout.portAt(s.getValue(cellProperty()));
        return port != null && port.role().equals(role) && layout.portFace(port, s.getValue(FACING)) == face;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction facing = ctx.getHorizontalDirection().getOpposite();
        var level = ctx.getLevel();
        return canPlaceAt(level, ctx.getPlayer(), ctx.getClickedPos(), facing)
                ? formedState(defaultBlockState(), facing, layout().controllerOrdinal()) : null;
    }

    @Override public boolean canPlaceAt(Level level, Player player, BlockPos root, Direction facing) {
        if (!level.isUnobstructed(null, Shapes.block().move(root.getX(), root.getY(), root.getZ()))) return false;
        var layout = layout();
        for (var cell : layout.cells) {
            var p = layout.world(root, facing, cell);
            if (p.equals(root)) continue;
            if (!level.isLoaded(p) || !AssemblyAccess.permitted(level, player, p) || level.isOutsideBuildHeight(p) || !level.getWorldBorder().isWithinBounds(p)
                    || !level.getBlockState(p).canBeReplaced() || !level.isUnobstructed(null, cell.shape(facing).move(p.getX(), p.getY(), p.getZ()))) return false;
        }
        return true;
    }

    /** Fills the other cells of the machine whose controller is already at {@code root}. False (nothing changed beyond the cells set so far, which are removed) on failure. */
    protected final boolean fill(Level l, BlockPos root, BlockState rootState, LivingEntity who) {
        var layout = layout();
        Direction facing = rootState.getValue(FACING);
        for (var cell : layout.cells) {
            var p = layout.world(root, facing, cell);
            if (p.equals(root)) continue;
            if (!AssemblyAccess.permitted(l, who, p) || !l.isLoaded(p) || !l.getBlockState(p).canBeReplaced()) return false;
        }
        for (var cell : layout.cells) {
            var p = layout.world(root, facing, cell);
            if (p.equals(root)) continue;
            if (!l.setBlock(p, formedState(rootState, facing, cell.ordinal()), Block.UPDATE_ALL)) return false;
        }
        for (var port : layout.ports) {
            var p = layout.portPos(root, facing, port);
            l.invalidateCapabilities(p);
        }
        l.invalidateCapabilities(root);
        return true;
    }

    @Override public void setPlacedBy(Level l, BlockPos root, BlockState state, LivingEntity who, ItemStack stack) {
        if (l.isClientSide() || !state.getValue(FORMED) || !isController(state)) return;
        // Re-checked before any write; a failed placement never removes another block.
        if (!fill(l, root, state, who)) {
            removeOthers(l, root, state);
            AssemblyAccess.refusePlacement(l, root, who, stack);
        }
    }

    @Override protected ItemInteractionResult useItemOn(ItemStack held, BlockState s, Level l, BlockPos p, Player player, InteractionHand hand, BlockHitResult hit) {
        // A compact unit rebuilt at full size, in place, with the item held.
        if (!s.getValue(FORMED) && held.is(asItem())) {
            if (!l.isClientSide()) {
                Direction facing = s.getValue(FACING);
                var formed = formedState(s, facing, layout().controllerOrdinal());
                if (canPlaceAt(l, player, p, facing)) {
                    l.setBlock(p, formed, Block.UPDATE_ALL);
                    if (!fill(l, p, formed, player)) {
                        removeOthers(l, p, formed);
                        l.setBlock(p, s, Block.UPDATE_ALL);
                        player.displayClientMessage(dev.bwr.mod.text.BwrText.tr("status.bwr.big_machine.no_room", "Not enough room for the full-size machine here"), true);
                    } else {
                        player.displayClientMessage(dev.bwr.mod.text.BwrText.tr("status.bwr.big_machine.rebuilt", "Rebuilt at full size"), true);
                    }
                } else {
                    player.displayClientMessage(dev.bwr.mod.text.BwrText.tr("status.bwr.big_machine.no_room", "Not enough room for the full-size machine here"), true);
                }
            }
            return ItemInteractionResult.sidedSuccess(l.isClientSide());
        }
        return itemOn(held, s, l, p, player, hand, hit);
    }

    /** Items the machine takes itself (the recovery station takes a fuel assembly). The default passes on to a normal click. */
    protected ItemInteractionResult itemOn(ItemStack held, BlockState s, Level l, BlockPos p, Player player, InteractionHand hand, BlockHitResult hit) {
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player player, BlockHitResult hit) {
        BlockPos root = root(p, s);
        if (!l.isLoaded(root)) return InteractionResult.PASS;
        BlockState rs = l.getBlockState(root);
        if (rs.getBlock() != this) return InteractionResult.sidedSuccess(l.isClientSide());
        return click(l, root, rs, player, hit);
    }

    @Override protected BlockState rotate(BlockState s, Rotation r) {
        return s.getValue(FORMED) ? s : s.setValue(FACING, r.rotate(s.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState s, Mirror m) {
        return s.getValue(FORMED) ? s : s.rotate(m.getRotation(s.getValue(FACING)));
    }

    @Override public BlockState playerWillDestroy(Level l, BlockPos p, BlockState s, Player player) {
        if (!l.isClientSide() && s.getValue(FORMED) && !isController(s) && !player.isCreative() && player.hasCorrectToolForDrops(s))
            popResource(l, p, wholeDrop(l, p, s));
        return super.playerWillDestroy(l, p, s, player);
    }

    /** What breaking a non-controller cell drops: the machine item. A machine whose item carries its contents builds it from the controller's block entity. */
    protected ItemStack wholeDrop(Level l, BlockPos p, BlockState s) {
        return new ItemStack(asItem());
    }

    @Override protected void onRemove(BlockState s, Level l, BlockPos p, BlockState replacement, boolean moving) {
        super.onRemove(s, l, p, replacement, moving);
        if (l.isClientSide() || replacement.is(this) || !s.getValue(FORMED) || REMOVING.get()) return;
        removeOthers(l, root(p, s), s);
    }

    /**
     * Removes every other cell of the machine with the controller at {@code root} (never the controller's own drop: that is the loot table's).
     * Nothing here loads a chunk. A cell in a chunk that is not available cannot be removed now: it is queued with {@link BigMachineLeftovers}
     * and goes when its chunk is back. A cell is removed only if it still is a cell of this machine (same block, formed, facing and cell number).
     */
    protected final void removeOthers(Level l, BlockPos root, BlockState s) {
        REMOVING.set(true);
        try {
            var layout = layout();
            Direction facing = s.getValue(FACING);
            var leftovers = l instanceof net.minecraft.server.level.ServerLevel server ? BigMachineLeftovers.get(server) : null;
            for (var cell : layout.cells) {
                var other = layout.world(root, facing, cell);
                if (l.isOutsideBuildHeight(other)) continue;
                BlockState os = LoadedWorld.state(l, other);
                if (os == null) {
                    if (leftovers != null) leftovers.add(other, this, facing, cell.ordinal(), root);
                    continue;
                }
                if (leftovers != null) leftovers.forget(other);
                if (os.getBlock() == this && os.getValue(FORMED) && os.getValue(FACING) == facing && os.getValue(cellProperty()) == cell.ordinal()) removeCell(l, other, os);
            }
        } finally {
            REMOVING.set(false);
        }
    }

    /**
     * Removes one cell without loading a chunk. With every neighbour available this is the ordinary removal (neighbours updated). Next to a
     * chunk that is not available, the block update would read it and load it, so the cell is set to air without neighbour or shape updates;
     * the neighbours that are available are told, and the capabilities of the cell are dropped.
     */
    private static void removeCell(Level l, BlockPos p, BlockState old) {
        boolean sealed = true;
        for (Direction d : Direction.values()) {
            if (LoadedWorld.state(l, p.relative(d)) == null) {
                sealed = false;
                break;
            }
        }
        if (sealed) {
            l.removeBlock(p, false);
            return;
        }
        l.setBlock(p, old.getFluidState().createLegacyBlock(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        l.invalidateCapabilities(p);
        for (Direction d : Direction.values()) {
            BlockPos n = p.relative(d);
            if (LoadedWorld.state(l, n) != null) l.neighborChanged(n, old.getBlock(), p);
        }
    }

    /**
     * Removes a cell {@link BigMachineLeftovers} kept for a chunk that was not available, if the position still holds exactly that cell.
     * Returns whether it removed it. Called with the chunk loaded; never loads one.
     */
    static boolean removeLeftover(Level l, BlockPos p, BlockState now, BigMachineLeftovers.Cell was) {
        if (!(now.getBlock() instanceof BigMachineBlock block) || !BuiltInRegistries.BLOCK.getKey(block).equals(was.block()) || !now.getValue(FORMED)
                || now.getValue(FACING).get2DDataValue() != was.facing() || now.getValue(block.cellProperty()) != was.ordinal()
                || block.root(p, now).asLong() != was.root()) {
            return false;
        }
        boolean outer = REMOVING.get();
        REMOVING.set(true);
        try {
            removeCell(l, p, now);
        } finally {
            REMOVING.set(outer);
        }
        return true;
    }
}
