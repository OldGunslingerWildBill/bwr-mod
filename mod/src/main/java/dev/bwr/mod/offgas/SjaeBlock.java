package dev.bwr.mod.offgas;

import com.mojang.serialization.MapCodec;
import dev.bwr.mod.registry.BwrBlockEntities;
import dev.bwr.mod.steam.SteamLinePort;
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
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

import java.util.List;

/**
 * Steam jet air ejector: the two-stage skid, 4 m wide, 10 m long, 4 m tall (twin first- and second-stage ejectors, an inter-condenser and an
 * after-condenser, motive steam header). Steam line on the top flange (motive steam), Air Line suction on the back flange, discharge on the front
 * flange (the way it faces). With motive steam it pulls the non-condensable gas from the condensers its suction run reaches; no steam, no ejection.
 * An old compact one-block unit ({@code formed=false}) works as before and rebuilds at full size when right-clicked with this item.
 */
public class SjaeBlock extends BigMachineBlock implements SteamLinePort {
    public static final DirectionProperty FACING = BigMachineBlock.FACING;
    public static final IntegerProperty CELL = IntegerProperty.create("cell", 0, BigLayout.SJAE.count() - 1);
    public static final MapCodec<SjaeBlock> CODEC = simpleCodec(SjaeBlock::new);

    public SjaeBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(FORMED, false).setValue(CELL, 0));
    }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, FORMED, CELL); }
    @Override protected BigLayout layout() { return BigLayout.SJAE; }
    @Override protected IntegerProperty cellProperty() { return CELL; }

    @Override public boolean acceptsSteamLineOn(BlockState s, Direction face) {
        return s.getValue(FORMED) ? hasPort(s, face, "STEAM") : face == Direction.UP;
    }

    @Override protected AirLineNetwork.Role legacyAirPort(BlockState s, Direction face) {
        Direction f = s.getValue(FACING);
        return face == f ? AirLineNetwork.Role.SJAE_DISCHARGE : face == f.getOpposite() ? AirLineNetwork.Role.SJAE_SUCTION : null;
    }

    @Override protected BlockEntity createController(BlockPos p, BlockState s) { return new SjaeBlockEntity(p, s); }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
        return l.isClientSide() ? null : dev.bwr.mod.TickProbe.wrap(createTickerHelper(t, BwrBlockEntities.SJAE.get(), SjaeBlockEntity::serverTick));
    }

    @Override protected InteractionResult click(Level l, BlockPos root, BlockState rs, Player player, BlockHitResult hit) {
        if (!l.isClientSide() && player instanceof ServerPlayer sp && l.getBlockEntity(root) instanceof SjaeBlockEntity be) {
            // A click opens the ejector's screen; a sneak-click is the one-line readout a click used to give.
            if (!sp.isShiftKeyDown()) dev.bwr.mod.gui.MachineMenu.open(sp, dev.bwr.mod.gui.MachineMenu.Panel.SJAE, root, hit.getBlockPos());
            else sp.displayClientMessage(be.status(), true);
        }
        return InteractionResult.sidedSuccess(l.isClientSide());
    }

    @Override public void appendHoverText(ItemStack stack, Item.TooltipContext c, List<Component> lines, TooltipFlag f) {
        lines.add(Component.translatable("tooltip.bwr.sjae.1"));
        lines.add(Component.translatable("tooltip.bwr.sjae.2"));
        lines.add(Component.translatable("tooltip.bwr.sjae.3"));
    }
}
