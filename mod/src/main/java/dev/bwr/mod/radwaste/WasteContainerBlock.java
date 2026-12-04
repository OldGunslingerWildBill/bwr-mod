package dev.bwr.mod.radwaste;

import com.mojang.serialization.MapCodec;
import dev.bwr.core.radwaste.WastePackage;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A waste drum or a high-integrity container standing in the world, carrying its load and radiating through the radiation field. */
public class WasteContainerBlock extends BaseEntityBlock {
    private static final VoxelShape DRUM = box(3, 0, 3, 13, 14, 13), HIC = box(1, 0, 1, 15, 16, 15);
    private final boolean hic;

    public static final MapCodec<WasteContainerBlock> CODEC = simpleCodec(p -> new WasteContainerBlock(p, false));
    public WasteContainerBlock(Properties p, boolean hic) { super(p); this.hic = hic; }
    public boolean hic() { return hic; }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.MODEL; }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return hic ? HIC : DRUM; }
    @Override public BlockEntity newBlockEntity(BlockPos p, BlockState s) { return new WasteContainerBlockEntity(p, s); }

    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player player, BlockHitResult hit) {
        if (!l.isClientSide() && l.getBlockEntity(p) instanceof WasteContainerBlockEntity be) {
            for (Component line : WasteText.lines(be.pack(), l.getGameTime(), hic)) player.displayClientMessage(line, false);
        }
        return InteractionResult.sidedSuccess(l.isClientSide());
    }

    public double transmission() { return hic ? WastePackage.HIC_TRANSMISSION : WastePackage.DRUM_TRANSMISSION; }
}
