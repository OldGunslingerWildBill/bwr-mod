package dev.bwr.mod.radwaste;

import dev.bwr.mod.eccs.AssemblyPort;
import dev.bwr.mod.eccs.ProcessAssembly;
import dev.bwr.mod.offgas.BigLayout;
import dev.bwr.mod.offgas.BigMachineBlock;
import dev.bwr.mod.text.BwrText;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

import java.util.List;

/**
 * A radwaste machine: a {@link BigMachineBlock} multiblock whose flanges are water ports (role names in the layout end in {@code _IN}, a
 * suction, or {@code _OUT}, a discharge). The controller block entity ({@link RadwasteBlockEntity}) holds everything; any cell forwards clicks.
 * Provisional layouts (hand-written, full-block collision, a plain block per cell) until the models agent's layouts are adopted.
 */
public abstract class RadwasteBlock extends BigMachineBlock implements ProcessAssembly {
    protected RadwasteBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(FORMED, false).setValue(cellProperty(), 0));
    }

    protected abstract BlockEntityType<?> type();
    protected abstract RadwasteBlockEntity newController(BlockPos p, BlockState s);
    /** The translation key stem for the tooltip lines. */
    protected abstract String stem();

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, FORMED, cellProperty()); }
    @Override protected final BlockEntity createController(BlockPos p, BlockState s) { return newController(p, s); }

    @SuppressWarnings("unchecked")
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
        if (l.isClientSide() || t != type()) return null;
        return dev.bwr.mod.TickProbe.wrap((lv, p, st, be) -> { if (be instanceof RadwasteBlockEntity r && r.ticks()) r.serverTick(lv); });
    }

    // ---- ProcessAssembly: water flanges for the pipe survey
    private static boolean suction(String role) { return role.equals("INLET") || role.endsWith("_IN"); }
    private static boolean water(BigLayout.Port port) { return "water".equals(port.pipe()); }

    @Override public BlockPos origin(BlockPos p, BlockState s) { return root(p, s); }
    @Override public boolean hasPort(AssemblyPort role) {
        if (role.isSteam()) return false;
        for (var port : layout().ports) if (water(port) && suction(port.role()) == (role == AssemblyPort.WATER_SUCTION)) return true;
        return false;
    }
    private BigLayout.Port first(AssemblyPort role) {
        for (var port : layout().ports) if (water(port) && suction(port.role()) == (role == AssemblyPort.WATER_SUCTION)) return port;
        return null;
    }
    @Override public BlockPos portPosition(BlockPos root, BlockState s, AssemblyPort role) {
        var port = first(role);
        return port == null || !s.getValue(FORMED) ? root : layout().portPos(root, s.getValue(FACING), port);
    }
    @Override public Direction portFace(BlockState s, AssemblyPort role) {
        var port = first(role);
        return port == null || !s.getValue(FORMED) ? s.getValue(FACING) : layout().portFace(port, s.getValue(FACING));
    }
    @Override public AssemblyPort portAt(BlockState s, Direction face) {
        if (!s.getValue(FORMED)) return null;
        var layout = layout();
        var port = layout.portAt(s.getValue(cellProperty()));
        if (port == null || !water(port) || layout.portFace(port, s.getValue(FACING)) != face) return null;
        return suction(port.role()) ? AssemblyPort.WATER_SUCTION : AssemblyPort.WATER_DISCHARGE;
    }
    @Override public boolean complete(Level l, BlockPos root, BlockState s) {
        if (!l.isLoaded(root)) return false;
        BlockState rs = l.getBlockState(root);
        return rs.getBlock() == this && rs.getValue(FORMED) && isController(rs) && rs.getValue(FACING) == s.getValue(FACING);
    }

    /** The cell holding the flange of {@code role} for the machine whose controller is at {@code root}, or null. */
    public BlockPos portPos(BlockPos root, BlockState s, String role) {
        var port = layout().port(role);
        return port == null || !s.getValue(FORMED) ? null : layout().portPos(root, s.getValue(FACING), port);
    }

    public Direction portFace(BlockState s, String role) {
        var port = layout().port(role);
        return port == null || !s.getValue(FORMED) ? null : layout().portFace(port, s.getValue(FACING));
    }

    /** Breaking any cell drops what the machine holds as items first (the controller's own block entity is still there for its own cell). */
    @Override protected void onRemove(BlockState s, Level l, BlockPos p, BlockState replacement, boolean moving) {
        if (!l.isClientSide() && !replacement.is(this)) {
            BlockPos root = root(p, s);
            BlockEntity be = root.equals(p) ? l.getBlockEntity(p) : l.isLoaded(root) ? l.getBlockEntity(root) : null;
            if (be instanceof RadwasteBlockEntity rb) {
                for (ItemStack drop : rb.removalDrops()) if (!drop.isEmpty()) net.minecraft.world.Containers.dropItemStack(l, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, drop);
            }
        }
        super.onRemove(s, l, p, replacement, moving);
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (state != old) dev.bwr.mod.piping.PipeTopology.changed(level, pos);
    }

    @Override protected InteractionResult click(Level l, BlockPos root, BlockState rootState, Player player, BlockHitResult hit) {
        if (!l.isClientSide() && player instanceof net.minecraft.server.level.ServerPlayer sp) dev.bwr.mod.gui.RadwasteMenu.open(sp, root);
        return InteractionResult.sidedSuccess(l.isClientSide());
    }

    @Override protected ItemInteractionResult itemOn(ItemStack held, BlockState s, Level l, BlockPos p, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!s.getValue(FORMED)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (controller(l, p, s) instanceof RadwasteBlockEntity be && be.useItem(player, held, hand)) return ItemInteractionResult.sidedSuccess(l.isClientSide());
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override public void appendHoverText(ItemStack stack, Item.TooltipContext c, List<Component> lines, TooltipFlag f) {
        for (int i = 1; i <= 3; i++) lines.add(Component.translatable("tooltip.bwr." + stem() + "." + i));
    }
}
