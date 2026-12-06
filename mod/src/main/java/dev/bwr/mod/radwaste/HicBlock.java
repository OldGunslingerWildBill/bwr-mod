package dev.bwr.mod.radwaste;

import com.mojang.serialization.MapCodec;
import dev.bwr.core.radwaste.WastePackage;
import dev.bwr.mod.offgas.BigLayout;
import dev.bwr.mod.offgas.BigMachineBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import dev.bwr.mod.fuel.BwrDataComponents;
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

    /** Breaking a cell other than the controller: the item carries the load held by the controller, which is then emptied so that nothing drops twice. */
    @Override protected ItemStack wholeDrop(Level l, BlockPos p, BlockState s) {
        ItemStack out = new ItemStack(asItem());
        if (l.getBlockEntity(root(p, s)) instanceof WasteContainerBlockEntity be) {
            if (!be.pack().isEmpty()) out.set(BwrDataComponents.WASTE_LOAD.get(), WasteLoadData.of(be.pack()));
            be.setPack(new WastePackage());
        }
        return out;
    }

    @Override public BlockState playerWillDestroy(Level l, BlockPos p, BlockState s, Player player) {
        // creative mining drops nothing, and the load goes with the container (as it does at the controller)
        if (!l.isClientSide() && s.getValue(FORMED) && !isController(s) && (player.isCreative() || !player.hasCorrectToolForDrops(s))
                && l.getBlockEntity(root(p, s)) instanceof WasteContainerBlockEntity be) be.setPack(new WastePackage());
        return super.playerWillDestroy(l, p, s, player);
    }

    /** A cell destroyed by an explosion or a command (no player): the load still comes out, as one container item. */
    @Override protected void onRemove(BlockState s, Level l, BlockPos p, BlockState replacement, boolean moving) {
        if (!l.isClientSide() && !replacement.is(this) && s.getValue(FORMED) && !isController(s)
                && l.getBlockEntity(root(p, s)) instanceof WasteContainerBlockEntity be && !be.pack().isEmpty()) {
            net.minecraft.world.Containers.dropItemStack(l, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, wholeDrop(l, p, s));
        }
        super.onRemove(s, l, p, replacement, moving);
    }

    @Override protected InteractionResult click(Level l, BlockPos root, BlockState rootState, Player player, BlockHitResult hit) {
        if (!l.isClientSide() && l.getBlockEntity(root) instanceof WasteContainerBlockEntity be)
            for (Component line : WasteText.lines(be.pack(), l.getGameTime(), true)) player.displayClientMessage(line, false);
        return InteractionResult.sidedSuccess(l.isClientSide());
    }

    public static double transmission() { return WastePackage.HIC_TRANSMISSION; }
}
