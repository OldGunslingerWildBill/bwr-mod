package dev.bwr.mod.heating;

import com.mojang.serialization.MapCodec;
import dev.bwr.core.feedwater.FeedwaterHeaterString;
import dev.bwr.mod.offgas.BigLayout;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/** The low-pressure feedwater heater: on the condensate side of the feed pumps, heated by LP extraction steam. 2 wide x 6 long x 2 high (provisional). */
public class LpFeedwaterHeaterBlock extends FeedwaterHeaterBlock {
    public static final IntegerProperty CELL = IntegerProperty.create("cell", 0, BigLayout.LP_HEATER.count() - 1);
    public static final MapCodec<LpFeedwaterHeaterBlock> CODEC = simpleCodec(LpFeedwaterHeaterBlock::new);

    public LpFeedwaterHeaterBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(FORMED, false).setValue(CELL, 0));
    }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, FORMED, CELL); }
    @Override protected BigLayout layout() { return BigLayout.LP_HEATER; }
    @Override protected IntegerProperty cellProperty() { return CELL; }
    @Override public FeedwaterHeaterString.Kind kind() { return FeedwaterHeaterString.Kind.LP; }
}
