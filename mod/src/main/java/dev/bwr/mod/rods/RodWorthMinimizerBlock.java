package dev.bwr.mod.rods;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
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
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The rod worth minimizer: a small box for a control room wall, the back of a panel or a desk, with its face and lamp
 * looking out. Below the low power setpoint it refuses withdrawals that break the programmed rod sequence and lights ROD
 * BLOCK; it never moves a rod. Without one in the room nothing about rod control changes.
 *
 * <ul>
 *   <li><b>Right-click</b> (empty hand): its screen, with the state, power, setpoint, the last refusal, the switch and the setpoint field.</li>
 *   <li><b>Sneak-right-click</b> (empty hand): switch it on or off.</li>
 *   <li><b>Right-click with a panel key</b>: the keylock bypass, on or off. Bypassed, it refuses nothing.</li>
 *   <li><b>LAMP</b>: 0 dark (off), 1 green (on), 2 red (rod block, for a few seconds after a refusal), 3 amber
 *       (bypassed). It is also the redstone output (0, 0, 15, 0) and glows a little.</li>
 * </ul>
 * With a wrench or linker in hand the click goes to the tool, so it wires like any other device.
 */
public final class RodWorthMinimizerBlock extends BaseEntityBlock {
    public static final MapCodec<RodWorthMinimizerBlock> CODEC = simpleCodec(RodWorthMinimizerBlock::new);
    /** The way the face looks; the back is against what it is mounted on. */
    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    public static final IntegerProperty LAMP = IntegerProperty.create("lamp", 0, 3);

    private static final VoxelShape[] SHAPES = new VoxelShape[6];

    static {
        for (Direction facing : Direction.values()) {
            // The box of a north-facing minimizer: 12 wide, 8 high, 5 deep against the south side of the block.
            double[] a = {2, 4, 11};
            double[] b = {14, 12, 16};
            double[] lo = rotate(a, facing);
            double[] hi = rotate(b, facing);
            SHAPES[facing.get3DDataValue()] = Block.box(Math.min(lo[0], hi[0]), Math.min(lo[1], hi[1]),
                    Math.min(lo[2], hi[2]), Math.max(lo[0], hi[0]), Math.max(lo[1], hi[1]), Math.max(lo[2], hi[2]));
        }
    }

    /** A point of the north-facing model turned to face {@code facing} (the same turns as the blockstate file). */
    private static double[] rotate(double[] p, Direction facing) {
        double x = p[0];
        double y = p[1];
        double z = p[2];
        return switch (facing) {
            case NORTH -> new double[] {x, y, z};
            case SOUTH -> new double[] {16 - x, y, 16 - z};
            case EAST -> new double[] {16 - z, y, x};
            case WEST -> new double[] {z, y, 16 - x};
            case UP -> new double[] {x, 16 - z, y};
            case DOWN -> new double[] {x, z, 16 - y};
        };
    }

    public RodWorthMinimizerBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(LAMP, 1));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LAMP);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getClickedFace());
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
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[state.getValue(FACING).get3DDataValue()];
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new RodWorthMinimizerBlockEntity(pos, state);
    }

    @Override
    protected boolean isSignalSource(BlockState state) {
        return true;
    }

    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return state.getValue(LAMP) == 2 ? 15 : 0;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        if (stack.getItem() instanceof dev.bwr.mod.panel.NetworkingWrenchItem
                || stack.getItem() instanceof dev.bwr.mod.panel.PanelLinkerItem
                || stack.getItem() instanceof dev.bwr.mod.panel.PanelWrenchItem) {
            return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        }
        if (stack.getItem() instanceof dev.bwr.mod.panel.component.PanelKeyItem) {
            if (level.isClientSide()) {
                return ItemInteractionResult.SUCCESS;
            }
            if (level.getBlockEntity(pos) instanceof RodWorthMinimizerBlockEntity rwm) {
                if (!player.getAbilities().mayBuild || !dev.bwr.mod.world.AssemblyAccess.permitted(level, player, pos)) {
                    player.displayClientMessage(Component.translatable("message.bwr.rwm.not_permitted"), true);
                } else {
                    rwm.setBypassed(!rwm.isBypassed());
                    player.displayClientMessage(Component.translatable(rwm.isBypassed()
                            ? "message.bwr.rwm.bypass_on" : "message.bwr.rwm.bypass_off"), true);
                }
            }
            return ItemInteractionResult.CONSUME;
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (!(level.getBlockEntity(pos) instanceof RodWorthMinimizerBlockEntity rwm)) {
            return InteractionResult.PASS;
        }
        if (player.isShiftKeyDown() && player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty()) {
            if (!player.getAbilities().mayBuild || !dev.bwr.mod.world.AssemblyAccess.permitted(level, player, pos)) {
                player.displayClientMessage(Component.translatable("message.bwr.rwm.not_permitted"), true);
                return InteractionResult.CONSUME;
            }
            rwm.setEnabled(!rwm.isEnabled());
            player.displayClientMessage(Component.translatable(rwm.isEnabled() ? "message.bwr.rwm.on" : "message.bwr.rwm.off"), true);
            return InteractionResult.CONSUME;
        }
        // A plain click opens the minimizer's screen: what the one-line readout said, the switch and the low power setpoint.
        if (player instanceof net.minecraft.server.level.ServerPlayer sp) {
            dev.bwr.mod.gui.MachineMenu.open(sp, dev.bwr.mod.gui.MachineMenu.Panel.ROD_WORTH_MINIMIZER, pos, pos);
        }
        return InteractionResult.CONSUME;
    }

    /** The action bar line for a minimizer: its state, the power it sees, the setpoint, and the last refusal if it is lit. */
    public static Component status(RodWorthMinimizerBlockEntity rwm) {
        String state = !rwm.isEnabled() ? "off" : rwm.isBypassed() ? "bypassed" : rwm.isEnforcing() ? "enforcing" : "idle";
        Component line = Component.translatable("message.bwr.rwm.status", Component.translatable("message.bwr.rwm.state." + state),
                String.format(java.util.Locale.ROOT, "%.1f", rwm.power() * 100.0),
                String.format(java.util.Locale.ROOT, "%.1f", rwm.lowPowerSetpoint() * 100.0));
        return rwm.isRodBlock() ? Component.empty().append(line).append(" | ").append(rwm.message()) : line;
    }
}
