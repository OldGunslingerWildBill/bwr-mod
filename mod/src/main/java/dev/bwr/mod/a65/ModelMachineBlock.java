package dev.bwr.mod.a65;

import com.mojang.serialization.MapCodec;
import dev.bwr.mod.offgas.BigLayout;
import dev.bwr.mod.offgas.BigMachineBlock;
import dev.bwr.mod.steam.SteamLinePort;
import dev.bwr.mod.water.WaterLinePort;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * A full-size a65 model with no behaviour (docs/A65-MODELS-SPEC.md): the feedwater heaters, the moisture separator reheater and the radwaste
 * equipment as {@link BigMachineBlock} machines, so the models can be placed, walked round and piped up. The layout's ports say which pipe each
 * flange takes; water and steam pipes join exactly those faces. PROVISIONAL: the feedwater-heating and radwaste work replaces each of these with
 * its own block class under the same id (see {@link A65Models}).
 */
public class ModelMachineBlock extends BigMachineBlock implements SteamLinePort, WaterLinePort {
    /** A second model (a container in the dewatering station, a drum in the compactor). Only on the blocks made with {@code variants}. */
    public static final BooleanProperty LOADED = BooleanProperty.create("loaded");
    public static final MapCodec<ModelMachineBlock> CODEC = simpleCodec(p -> { throw new UnsupportedOperationException("a65 model blocks are not data-driven"); });
    private static final ThreadLocal<Object[]> PENDING = new ThreadLocal<>();

    // Set in createBlockStateDefinition, which the Block constructor calls before this class's own constructor body runs.
    private BigLayout layout;
    private IntegerProperty cell;
    private boolean variants;

    public static ModelMachineBlock create(String layoutName, boolean variants, Properties p) {
        PENDING.set(new Object[] {BigLayout.of(layoutName), variants});
        try {
            return new ModelMachineBlock(p);
        } finally {
            PENDING.remove();
        }
    }

    private ModelMachineBlock(Properties p) {
        super(p);
        var s = stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(FORMED, false).setValue(cell, 0);
        registerDefaultState(variants ? s.setValue(LOADED, false) : s);
    }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        Object[] pending = PENDING.get();
        layout = (BigLayout) pending[0];
        variants = (Boolean) pending[1];
        cell = IntegerProperty.create("cell", 0, Math.max(1, layout.count() - 1));
        b.add(FACING, FORMED, cell);
        if (variants) b.add(LOADED);
    }

    @Override protected BigLayout layout() { return layout; }
    @Override protected IntegerProperty cellProperty() { return cell; }
    public boolean hasVariants() { return variants; }

    /** The pipe type of the flange on {@code face} of this cell ({@code water}, {@code steam}, {@code air}, {@code item}), or null. */
    public String pipeAt(BlockState s, Direction face) {
        if (!s.getValue(FORMED)) return null;
        var port = layout.portAt(s.getValue(cell));
        return port != null && layout.portFace(port, s.getValue(FACING)) == face ? port.pipe() : null;
    }

    @Override public boolean acceptsSteamLineOn(BlockState s, Direction face) { return "steam".equals(pipeAt(s, face)); }
    @Override public boolean acceptsWaterLineOn(BlockState s, Direction face) { return "water".equals(pipeAt(s, face)); }

    @Override protected BlockEntity createController(BlockPos p, BlockState s) { return new ModelMachineBlockEntity(p, s); }

    @Override protected InteractionResult click(Level l, BlockPos root, BlockState rootState, Player player, BlockHitResult hit) {
        return InteractionResult.PASS;
    }
}
