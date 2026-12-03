package dev.bwr.mod.rwcu;

import com.mojang.serialization.MapCodec;
import dev.bwr.mod.eccs.AssemblyPort;
import dev.bwr.mod.eccs.ProcessAssembly;
import dev.bwr.mod.offgas.BigLayout;
import dev.bwr.mod.offgas.BigMachineBlock;
import dev.bwr.mod.registry.BwrBlockEntities;
import dev.bwr.mod.text.BwrText;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

import java.util.List;

/**
 * The RWCU pump: an electric horizontal centrifugal pump with its seal-water cooler on one baseplate, 2 m wide, 5 m long and 2 m high
 * ({@code docs/RWCU-PUMP-MODEL.md}). Suction on the back flange (at the shaft height), discharge on the front flange (one metre higher); FE on any block of it.
 * A full-size pump is a {@link BigMachineBlock} multiblock like the vacuum machines: {@code formed}, {@code cell}, one controller block entity, the model drawn once,
 * break one block and all go. An old compact one-block pump ({@code formed=false}, what every pump placed before the full-size model is) works exactly as it did, with its
 * flanges on the back and front faces; right-clicking it with the pump item rebuilds it at full size in place when the space is free.
 * Redstone on any block of the machine starts it, unless the panel or a computer has taken the control.
 */
public class RwcuPumpBlock extends BigMachineBlock implements ProcessAssembly {
    public static final DirectionProperty FACING = BigMachineBlock.FACING;
    public static final BooleanProperty RUNNING = BooleanProperty.create("running");
    public static final IntegerProperty CELL = IntegerProperty.create("cell", 0, BigLayout.RWCU_PUMP.count() - 1);
    public static final MapCodec<RwcuPumpBlock> CODEC = simpleCodec(RwcuPumpBlock::new);

    public RwcuPumpBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(RUNNING, false).setValue(FORMED, false).setValue(CELL, 0));
    }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, RUNNING, FORMED, CELL); }
    @Override protected BigLayout layout() { return BigLayout.RWCU_PUMP; }
    @Override protected IntegerProperty cellProperty() { return CELL; }

    // ---- the flanges: on the model's two nozzle cells when formed, on the back and front faces of the one block when compact
    private static String roleName(RwcuUnitBlock.Role role) { return role == RwcuUnitBlock.Role.PUMP_DISCHARGE ? "PUMP_DISCHARGE" : "PUMP_SUCTION"; }

    /** The flange of {@code role} for the pump whose controller is at {@code root}: the cell it is in. */
    public BlockPos flangePos(BlockPos root, BlockState s, RwcuUnitBlock.Role role) {
        if (!s.getValue(FORMED)) return root;
        var layout = layout();
        return layout.portPos(root, s.getValue(FACING), layout.port(roleName(role)));
    }

    /** The face of that cell the flange is on (pointing out of the pump). */
    public Direction flangeFace(BlockState s, RwcuUnitBlock.Role role) {
        Direction front = s.getValue(FACING);
        if (!s.getValue(FORMED)) return role == RwcuUnitBlock.Role.PUMP_DISCHARGE ? front : role == RwcuUnitBlock.Role.PUMP_SUCTION ? front.getOpposite() : null;
        if (role != RwcuUnitBlock.Role.PUMP_DISCHARGE && role != RwcuUnitBlock.Role.PUMP_SUCTION) return null;
        var layout = layout();
        return layout.portFace(layout.port(roleName(role)), front);
    }

    /** The role of the flange on {@code face} of this block (a cell of a full-size pump, or the compact block), or null. */
    public RwcuUnitBlock.Role roleAt(BlockState s, Direction face) {
        if (!s.getValue(FORMED)) {
            Direction front = s.getValue(FACING);
            return face == front ? RwcuUnitBlock.Role.PUMP_DISCHARGE : face == front.getOpposite() ? RwcuUnitBlock.Role.PUMP_SUCTION : null;
        }
        var layout = layout();
        var port = layout.portAt(s.getValue(CELL));
        if (port == null || layout.portFace(port, s.getValue(FACING)) != face) return null;
        return port.role().equals("PUMP_DISCHARGE") ? RwcuUnitBlock.Role.PUMP_DISCHARGE : RwcuUnitBlock.Role.PUMP_SUCTION;
    }

    // ---- ProcessAssembly: water flanges for the pipe survey and the signal layer
    @Override public BlockPos origin(BlockPos p, BlockState s) { return root(p, s); }
    @Override public boolean hasPort(AssemblyPort role) { return !role.isSteam(); }
    @Override public BlockPos portPosition(BlockPos root, BlockState s, AssemblyPort role) {
        return flangePos(root, s, role == AssemblyPort.WATER_DISCHARGE ? RwcuUnitBlock.Role.PUMP_DISCHARGE : RwcuUnitBlock.Role.PUMP_SUCTION);
    }
    @Override public Direction portFace(BlockState s, AssemblyPort role) {
        return flangeFace(s, role == AssemblyPort.WATER_DISCHARGE ? RwcuUnitBlock.Role.PUMP_DISCHARGE : RwcuUnitBlock.Role.PUMP_SUCTION);
    }
    @Override public AssemblyPort portAt(BlockState s, Direction face) {
        var r = roleAt(s, face);
        return r == null ? null : r.outlet() ? AssemblyPort.WATER_DISCHARGE : AssemblyPort.WATER_SUCTION;
    }
    @Override public boolean complete(Level l, BlockPos root, BlockState s) {
        if (!l.isLoaded(root)) return false;
        BlockState rs = l.getBlockState(root);
        if (rs.getBlock() != this) return false;
        return !s.getValue(FORMED) ? !rs.getValue(FORMED) : rs.getValue(FORMED) && isController(rs) && rs.getValue(FACING) == s.getValue(FACING);
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (state != old) dev.bwr.mod.piping.PipeTopology.changed(level, pos);
    }

    /** Whether any block of the pump touches a redstone signal. */
    private boolean anyCellPowered(Level level, BlockPos pos, BlockState s) {
        if (!s.getValue(FORMED)) return level.hasNeighborSignal(pos);
        var layout = layout();
        Direction facing = s.getValue(FACING);
        BlockPos root = root(pos, s);
        for (var cell : layout.cells) if (level.hasNeighborSignal(layout.world(root, facing, cell))) return true;
        return false;
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, BlockPos neighborPos, boolean movedByPiston) {
        super.neighborChanged(state, level, pos, neighbor, neighborPos, movedByPiston);
        if (!level.isClientSide() && controller(level, pos, state) instanceof RwcuPumpBlockEntity be
                && !be.isComputerControlled() && !be.isPanelControlled()) {
            boolean powered = anyCellPowered(level, pos, state);
            if (powered != be.isRunning()) be.setRunning(powered);
        }
    }

    @Override protected BlockEntity createController(BlockPos pos, BlockState state) { return new RwcuPumpBlockEntity(pos, state); }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
        return l.isClientSide() ? null : dev.bwr.mod.TickProbe.wrap(createTickerHelper(t, BwrBlockEntities.RWCU_PUMP.get(), RwcuPumpBlockEntity::serverTick));
    }

    @Override protected InteractionResult click(Level l, BlockPos root, BlockState rootState, Player player, BlockHitResult hit) {
        if (!l.isClientSide() && player instanceof net.minecraft.server.level.ServerPlayer sp) dev.bwr.mod.gui.PumpControlMenu.open(sp, root, hit.getBlockPos());
        return InteractionResult.sidedSuccess(l.isClientSide());
    }

    @Override public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(BwrText.tr("tooltip.bwr.rwcu_pump.line1", "Suction: back. Discharge: front. Draws reactor water from a recirculation outlet or the bottom drain port."));
        lines.add(BwrText.tr("tooltip.bwr.rwcu_pump.line2", "Electric: 60 kg/s at 130 psid, 120 kW. Starts only when you tell it to."));
        lines.add(BwrText.tr("tooltip.bwr.rwcu_pump.line3", "Full-size package with its seal-water cooler on one baseplate. Suction flange on the back at floor height, discharge flange on the front, one block higher. Energy (FE) and redstone on any block. Right-click an old compact pump with this item to rebuild it at full size."));
        super.appendHoverText(stack, context, lines, flag);
    }
}
