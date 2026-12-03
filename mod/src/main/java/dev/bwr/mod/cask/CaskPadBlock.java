package dev.bwr.mod.cask;

import com.mojang.serialization.MapCodec;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.text.BwrText;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * One block of a cask pad: a 3 x 3 m slab, a metre thick, of reinforced concrete and steel plate (nine blocks, placed as one item). In the spent
 * fuel pool it tells the crane where a cask may be set down; on dry ground it is the storage pad. The crane sets a cask only on a pad whose
 * place above it is clear. The middle block is the pad's position for the crane and the bridge.
 */
public class CaskPadBlock extends Block {
    public static final MapCodec<CaskPadBlock> CODEC = simpleCodec(CaskPadBlock::new);
    public static final IntegerProperty PX = IntegerProperty.create("px", 0, 2);
    public static final IntegerProperty PZ = IntegerProperty.create("pz", 0, 2);

    public CaskPadBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(PX, 1).setValue(PZ, 1));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PX, PZ);
    }

    /** The middle block of the pad this block belongs to. */
    public static BlockPos centreOf(BlockState state, BlockPos pos) {
        return pos.offset(1 - state.getValue(PX), 0, 1 - state.getValue(PZ));
    }

    /** True when the nine blocks of the pad centred at {@code centre} are all there. */
    public static boolean complete(BlockGetter level, BlockPos centre) {
        for (int px = 0; px < 3; px++) {
            for (int pz = 0; pz < 3; pz++) {
                BlockState s = level.getBlockState(centre.offset(px - 1, 0, pz - 1));
                if (!s.is(BwrBlocks.CASK_PAD.get()) || s.getValue(PX) != px || s.getValue(PZ) != pz) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Lays a pad centred at {@code centre}; the caller has checked the nine places are clear. */
    public static void lay(Level level, BlockPos centre) {
        for (int px = 0; px < 3; px++) {
            for (int pz = 0; pz < 3; pz++) {
                level.setBlock(centre.offset(px - 1, 0, pz - 1), BwrBlocks.CASK_PAD.get().defaultBlockState().setValue(PX, px).setValue(PZ, pz), Block.UPDATE_ALL);
            }
        }
    }

    @Override
    protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        if (level.getBlockState(centreOf(state, pos).above()).is(BwrBlocks.CASK.get())) {
            return 0.0F; // a pad with a cask on it is not broken by hand: lift the cask off first
        }
        return super.getDestroyProgress(state, player, level, pos);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!level.isClientSide() && !state.is(newState.getBlock())) {
            // one block of the slab went: the whole slab goes, and one pad item is given back
            BlockPos centre = centreOf(state, pos);
            boolean any = false;
            for (int px = 0; px < 3; px++) {
                for (int pz = 0; pz < 3; pz++) {
                    BlockPos at = centre.offset(px - 1, 0, pz - 1);
                    BlockState s = level.getBlockState(at);
                    if (!at.equals(pos) && s.is(this) && centreOf(s, at).equals(centre)) {
                        level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | 64);
                        any = true;
                    }
                }
            }
            if (any && !level.isClientSide()) {
                Block.popResource(level, centre.above(), new net.minecraft.world.item.ItemStack(dev.bwr.mod.registry.BwrItems.CASK_PAD.get()));
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide()) {
            var why = Casks.siteProblem(level, centreOf(state, pos));
            player.displayClientMessage(why == null
                    ? BwrText.tr("status.bwr.cask_pad.ready", "Cask pad: the place is clear (3 x 3 m, 6 m high). A dry storage cask can be set here.")
                    : BwrText.tr("status.bwr.cask_pad.blocked", "Cask pad: a cask cannot be set here. %s", why), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide());
    }
}
