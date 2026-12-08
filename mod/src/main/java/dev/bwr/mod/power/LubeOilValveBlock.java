package dev.bwr.mod.power;

import com.mojang.serialization.MapCodec;
import dev.bwr.mod.panel.PanelOps;
import dev.bwr.mod.piping.OilLineNetwork;
import dev.bwr.mod.text.BwrText;
import dev.bwr.mod.world.AssemblyAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/**
 * The Lube Oil Valve (TURBINE-AUX.md): a <b>gear-operated quarter-turn valve</b> in a lube oil line. A worm gear operator is bolted on
 * the valve body, with a handwheel on its side (its shaft across the pipe) and, on top, on a bracket, a valve limit switch box whose
 * indicator drum turns with the stem under a clear dome and reads SHUT or OPEN (the valve's only position display). A worm gear because
 * it is what lets a hand valve throttle: the gear is self-locking, so the valve stays at whatever part-open position it is left in
 * (a lever-operated ball valve would be pushed round by the flow), and it gives the fine movement a throttling valve needs.
 *
 * <p>Two opposed flanges (the facing axis) take Lube Oil Pipe; the gearbox, the handwheel and the switch box are not ports. The valve has twelve
 * positions, {@link #POSITION} 0 (shut) to {@value #MAX_STEP} (wide open); the oil it passes is the step over {@value #MAX_STEP}
 * ({@link dev.bwr.mod.piping.OilLineNetwork}). {@link #OPEN} is the block state of the valve this replaced (a quarter-turn ball valve,
 * open or shut) and is kept so that every saved valve loads: it is true whenever oil passes (step 1 or more). A state saved before the
 * positions existed has no {@code position}, which loads as {@value #MAX_STEP}: with {@code open=true} that is the open valve it was,
 * and with {@code open=false} {@link #step} reads it as 0, shut, and the block entity writes the position down when it loads.
 *
 * <p>Operated by hand (the wheel key held and the mouse wheel: one step a notch; a right-click runs it right open or right shut), by
 * redstone (power opens it fully, losing the power shuts it; only a change counts, so a new valve is open) and by a computer or a panel.
 * Nothing else ever moves it: no alarm or trip closes it. The moving parts are drawn by
 * {@code dev.bwr.mod.power.client.LubeOilValveRenderer}.
 */
public class LubeOilValveBlock extends BaseEntityBlock {
    public static final MapCodec<LubeOilValveBlock> CODEC = simpleCodec(LubeOilValveBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    /** The last step: wide open. */
    public static final int MAX_STEP = 11;
    /** Oil passes (step 1 or more). The whole position of a valve saved before the twelve positions. A valve placed new is open. */
    public static final BooleanProperty OPEN = BooleanProperty.create("open");
    /** The stem position in steps, 0 shut to {@value #MAX_STEP} wide open. Read it through {@link #step}. */
    public static final IntegerProperty POSITION = IntegerProperty.create("position", 0, MAX_STEP);

    public LubeOilValveBlock(Properties properties) {
        super(properties.noOcclusion());
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(OPEN, true).setValue(POSITION, MAX_STEP));
    }

    /**
     * The step a state stands for, 0 to {@value #MAX_STEP}: shut whenever {@link #OPEN} is false (so an old shut valve reads 0).
     * {@code open=true} with {@code position=0} is what flipping {@link #OPEN} alone on a shut valve gives (the way the valve was
     * opened before it had positions, and the way structures and commands still may): it reads wide open.
     */
    public static int step(BlockState state) {
        if (!state.getValue(OPEN)) return 0;
        int position = state.getValue(POSITION);
        return position == 0 ? MAX_STEP : position;
    }

    /** The state at a step (clamped), with {@link #OPEN} and {@link #POSITION} in agreement. */
    public static BlockState withStep(BlockState state, int step) {
        int s = Math.max(0, Math.min(MAX_STEP, step));
        return state.setValue(OPEN, s > 0).setValue(POSITION, s);
    }

    /** The share of the full flow a state passes: the step over {@value #MAX_STEP} (the valve's trim is taken as linear). */
    public static double opening(BlockState state) { return step(state) / (double) MAX_STEP; }

    /** The action bar line for a step, e.g. "Lube oil valve: 7/11 (64 % open)". */
    public static Component positionLine(int step) {
        return BwrText.tr("status.bwr.lube_oil_valve.position", "Lube oil valve: %s/%s (%s %% open)", step, MAX_STEP, Math.round(step * 100.0 / MAX_STEP));
    }

    @Override protected MapCodec<LubeOilValveBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, OPEN, POSITION); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite());
    }

    /** The two flanges are the oil ports; the sides, the gear operator and the switch box are not. */
    public boolean acceptsOilLineOn(BlockState state, Direction face) {
        return face != null && face.getAxis() == state.getValue(FACING).getAxis();
    }

    @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.MODEL; }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        return s.getValue(FACING).getAxis() == Direction.Axis.Z ? box(3, 3, 0, 13, 16, 16) : box(0, 3, 3, 16, 16, 13);
    }
    @Override protected BlockState rotate(BlockState s, Rotation r) { return s.setValue(FACING, r.rotate(s.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState s, Mirror m) { return s.rotate(m.getRotation(s.getValue(FACING))); }
    @Override public BlockEntity newBlockEntity(BlockPos p, BlockState s) { return new LubeOilValveBlockEntity(p, s); }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (state == old) return;
        OilLineNetwork.changed(level, pos);
        if (!level.isClientSide() && !old.is(this) && level.getBlockEntity(pos) instanceof LubeOilValveBlockEntity valve)
            valve.redstone(level.getBestNeighborSignal(pos) > 0);
    }

    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        super.onRemove(state, level, pos, replacement, moving);
        if (!replacement.is(this)) OilLineNetwork.changed(level, pos);
    }

    /** Redstone: power opens, losing it shuts. Only a change of the power is a command. */
    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, BlockPos changed, boolean moving) {
        super.neighborChanged(state, level, pos, neighbor, changed, moving);
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof LubeOilValveBlockEntity valve)
            valve.redstone(level.getBestNeighborSignal(pos) > 0);
    }

    /** By hand: a click runs the handwheel right round, wide open from shut and shut from anywhere else. The steps between are the wheel's ({@link #wheel}). */
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        if (!(level.getBlockEntity(pos) instanceof LubeOilValveBlockEntity valve)) return InteractionResult.PASS;
        // The click turns the valve, so its screen (position, limit switches, the step orders) opens on a sneak-click with empty hands.
        if (player.isShiftKeyDown() && player instanceof ServerPlayer sp) {
            dev.bwr.mod.gui.MachineMenu.open(sp, dev.bwr.mod.gui.MachineMenu.Panel.LUBE_OIL_VALVE, pos, pos);
            return InteractionResult.CONSUME;
        }
        boolean open = step(state) == 0;
        valve.setOpen(open);
        level.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.7F, open ? 1.2F : 0.8F);
        player.displayClientMessage(positionLine(valve.step()), true);
        return InteractionResult.CONSUME;
    }

    /**
     * The handwheel turned by a player's mouse wheel (the wheel key held; {@code LubeOilValveWheel} on the client, the
     * {@code HandwheelTurn} packet): one step a notch, up opens, down shuts, stopping at 0 and {@value #MAX_STEP}. Validated like a
     * panel control ({@link PanelOps}): not a spectator, in reach, permitted at the block, the chunk loaded, no panel tool in hand.
     * Returns whether the packet was accepted (an accepted turn against a stop moves nothing and says where the valve is).
     */
    public static boolean wheel(ServerPlayer player, BlockPos pos, int notches) {
        var level = player.serverLevel();
        if (notches == 0 || !AssemblyAccess.mayOperate(player) || !PanelOps.inReach(player, pos) || !level.isLoaded(pos)
                || !AssemblyAccess.permitted(level, player, pos) || PanelOps.holdsTool(player)
                || !(level.getBlockEntity(pos) instanceof LubeOilValveBlockEntity valve)) return false;
        int before = valve.step();
        if (valve.setStep(before + (notches > 0 ? 1 : -1)))
            level.playSound(null, pos, SoundEvents.CHAIN_STEP, SoundSource.BLOCKS, 0.5F, 0.9F + 0.03F * valve.step());
        player.displayClientMessage(positionLine(valve.step()), true);
        return true;
    }

    @Override public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(BwrText.tr("tooltip.bwr.lube_oil_valve.1", "A gear-operated hand valve for a Lube Oil Pipe run, 12 positions from shut to wide open: it throttles the oil. The valve limit switch box on top shows the position: the drum under its clear dome turns from SHUT to OPEN with the valve."));
        lines.add(BwrText.tr("tooltip.bwr.lube_oil_valve.2", "Hold the wheel key and scroll to turn the handwheel one step; right-click runs it fully open or shut; sneak-right-click with empty hands opens its screen. Redstone power opens it and losing the power shuts it; also a panel, the Networking Wrench or a computer."));
        super.appendHoverText(stack, context, lines, flag);
    }
}
