package dev.bwr.mod.containment;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Passive autocatalytic recombiner: a steel housing with louvres over a catalyst plate. It takes no power and no command;
 * inside a formed containment room it removes hydrogen with oxygen into steam (physics in {@code ContainmentAtmosphere}).
 * It needs a clear cell above for its chimney.
 */
public final class HydrogenRecombinerBlock extends BaseEntityBlock {
    private static final MapCodec<HydrogenRecombinerBlock> CODEC = simpleCodec(HydrogenRecombinerBlock::new);

    public HydrogenRecombinerBlock(Properties properties) { super(properties); }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override public HydrogenRecombinerBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new HydrogenRecombinerBlockEntity(pos, state);
    }

    /** A click opens its screen: whether this unit counts, and the room's hydrogen and the recombiners' work. It has nothing to switch. */
    @Override protected net.minecraft.world.InteractionResult useWithoutItem(BlockState state, net.minecraft.world.level.Level level, BlockPos pos,
            net.minecraft.world.entity.player.Player player, net.minecraft.world.phys.BlockHitResult hit) {
        if (player instanceof net.minecraft.server.level.ServerPlayer sp) {
            dev.bwr.mod.gui.MachineMenu.open(sp, dev.bwr.mod.gui.MachineMenu.Panel.HYDROGEN_RECOMBINER, pos, pos);
        }
        return net.minecraft.world.InteractionResult.sidedSuccess(level.isClientSide());
    }
}
