package dev.bwr.mod.offgas;

import com.mojang.serialization.MapCodec;
import dev.bwr.mod.registry.BwrBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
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
 * Condenser air removal (CAR) pump: an electric two-stage liquid-ring vacuum pump package, 3 m wide, 5 m long, 3 m high (motor, pump, seal-water
 * separator and cooler on a skid), for hogging at start-up and for when there is no steam. Suction on the back flange, discharge on the front
 * flange; FE on any block of it. Right-click opens its screen (readings and the start/stop switch); sneak-right-click starts or stops it. An old compact one-block unit ({@code formed=false}) works as before.
 */
public class CarPumpBlock extends BigMachineBlock {
    public static final DirectionProperty FACING = BigMachineBlock.FACING;
    public static final BooleanProperty RUNNING = BooleanProperty.create("running");
    public static final IntegerProperty CELL = IntegerProperty.create("cell", 0, BigLayout.CAR.count() - 1);
    public static final MapCodec<CarPumpBlock> CODEC = simpleCodec(CarPumpBlock::new);

    public CarPumpBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(RUNNING, false).setValue(FORMED, false).setValue(CELL, 0));
    }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, RUNNING, FORMED, CELL); }
    @Override protected BigLayout layout() { return BigLayout.CAR; }
    @Override protected IntegerProperty cellProperty() { return CELL; }

    @Override protected AirLineNetwork.Role legacyAirPort(BlockState s, Direction face) {
        Direction f = s.getValue(FACING);
        return face == f ? AirLineNetwork.Role.CAR_DISCHARGE : face == f.getOpposite() ? AirLineNetwork.Role.CAR_SUCTION : null;
    }

    @Override protected BlockEntity createController(BlockPos p, BlockState s) { return new CarPumpBlockEntity(p, s); }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
        return l.isClientSide() ? null : dev.bwr.mod.TickProbe.wrap(createTickerHelper(t, BwrBlockEntities.CAR_PUMP.get(), CarPumpBlockEntity::serverTick));
    }

    @Override protected InteractionResult click(Level l, BlockPos root, BlockState rs, Player player, BlockHitResult hit) {
        if (!l.isClientSide() && player instanceof ServerPlayer sp && l.getBlockEntity(root) instanceof CarPumpBlockEntity be) {
            // A click opens the pump's screen; a sneak-click is the quick start/stop a click used to be.
            if (!sp.isShiftKeyDown()) {
                dev.bwr.mod.gui.MachineMenu.open(sp, dev.bwr.mod.gui.MachineMenu.Panel.CAR_PUMP, root, hit.getBlockPos());
            } else {
                be.setRunning(!be.running());
                sp.displayClientMessage(be.status(), true);
            }
        }
        return InteractionResult.sidedSuccess(l.isClientSide());
    }

    @Override public void appendHoverText(ItemStack stack, Item.TooltipContext c, List<Component> lines, TooltipFlag f) {
        lines.add(Component.translatable("tooltip.bwr.car_pump.1"));
        lines.add(Component.translatable("tooltip.bwr.car_pump.2"));
        lines.add(Component.translatable("tooltip.bwr.car_pump.3"));
    }
}
