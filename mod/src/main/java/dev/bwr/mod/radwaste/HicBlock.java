package dev.bwr.mod.radwaste;

import com.mojang.serialization.MapCodec;
import dev.bwr.core.radwaste.WastePackage;
import dev.bwr.mod.offgas.BigLayout;
import dev.bwr.mod.offgas.BigMachineBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * A filled (or empty) high-integrity container, 2 x 2 x 2 m: a {@link BigMachineBlock} with one controller block entity that holds the load
 * ({@link WasteContainerBlockEntity}). It has no flanges. Any cell answers a click with the contents.
 */
public final class HicBlock extends BigMachineBlock {
    public static final BigLayout LAYOUT = BigLayout.of("high_integrity_container");
    public static final IntegerProperty CELL = IntegerProperty.create("cell", 0, Math.max(1, LAYOUT.count() - 1));
    public static final MapCodec<HicBlock> CODEC = simpleCodec(HicBlock::new);

    public HicBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, net.minecraft.core.Direction.NORTH).setValue(FORMED, false).setValue(CELL, 0));
    }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<net.minecraft.world.level.block.Block, BlockState> b) { b.add(FACING, FORMED, CELL); }
    @Override protected BigLayout layout() { return LAYOUT; }
    @Override protected IntegerProperty cellProperty() { return CELL; }
    @Override protected BlockEntity createController(BlockPos p, BlockState s) { return new WasteContainerBlockEntity(p, s); }

    @Override protected InteractionResult click(Level l, BlockPos root, BlockState rootState, Player player, BlockHitResult hit) {
        if (!l.isClientSide() && l.getBlockEntity(root) instanceof WasteContainerBlockEntity be)
            for (Component line : WasteText.lines(be.pack(), l.getGameTime(), true)) player.displayClientMessage(line, false);
        return InteractionResult.sidedSuccess(l.isClientSide());
    }

    public static double transmission() { return WastePackage.HIC_TRANSMISSION; }
}
