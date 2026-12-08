package dev.bwr.mod.heating;

import com.mojang.serialization.MapCodec;
import dev.bwr.mod.offgas.BigLayout;
import dev.bwr.mod.registry.BwrBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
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
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

import java.util.List;

/**
 * The moisture separator reheater: a long horizontal vessel between the HP and LP turbines (chevron separator over a reheater tube
 * bundle). Cold reheat steam from the HP exhaust enters at STEAM_IN and the dried, reheated steam leaves at STEAM_OUT for the LP
 * (a machine in the line: the LP finds the HP through it), or the machine is teed onto the line at either flange. HEATING_STEAM takes
 * live steam or HP extraction steam for the reheater. SEPARATOR_DRAIN_OUT and REHEATER_DRAIN_OUT (steam line) are the two streams that
 * start the heater cascade: pipe them to the DRAIN_IN of the hottest high-pressure feedwater heater.
 */
public class MoistureSeparatorReheaterBlock extends HeatingEquipmentBlock {
    public static final IntegerProperty CELL = IntegerProperty.create("cell", 0, BigLayout.MSR.count() - 1);
    public static final MapCodec<MoistureSeparatorReheaterBlock> CODEC = simpleCodec(MoistureSeparatorReheaterBlock::new);

    public MoistureSeparatorReheaterBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(FORMED, false).setValue(CELL, 0));
    }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, FORMED, CELL); }
    @Override protected BigLayout layout() { return BigLayout.MSR; }
    @Override protected IntegerProperty cellProperty() { return CELL; }
    // The two outlets feed the heater cascade and are steam line (a66; they were water flanges). The roles keep their names for the models and saves.
    @Override protected String[] steamRoles() { return new String[] {STEAM_IN, STEAM_IN_2, STEAM_OUT, STEAM_OUT_2, HEATING_STEAM_1, HEATING_STEAM_2, SEPARATOR_DRAIN, REHEATER_DRAIN}; }
    @Override protected String[] waterRoles() { return new String[0]; }
    @Override protected String through(String role) {
        return role.startsWith("COLD_REHEAT_IN") ? STEAM_OUT : role.startsWith("HOT_REHEAT_OUT") ? STEAM_IN : null;
    }

    /** Either flange on the other side: the twin nozzles are one node each and either (or both) may be piped. */
    @Override protected String[] throughAll(String role) {
        return role.startsWith("COLD_REHEAT_IN") ? new String[] {STEAM_OUT, STEAM_OUT_2} : role.startsWith("HOT_REHEAT_OUT") ? new String[] {STEAM_IN, STEAM_IN_2} : new String[0];
    }

    /** The flange on {@code face} of this cell is one of the cold reheat inlets or the hot reheat outlets: the only flanges that treat steam in a header's line. */
    public boolean isReheatFlange(BlockState s, Direction face) {
        String role = roleAt(s, face);
        return role != null && (role.startsWith("COLD_REHEAT_IN") || role.startsWith("HOT_REHEAT_OUT"));
    }

    @Override protected BlockEntity createController(BlockPos p, BlockState s) { return new MoistureSeparatorReheaterBlockEntity(p, s); }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
        return dev.bwr.mod.TickProbe.wrap(ticker(l, t, BwrBlockEntities.MOISTURE_SEPARATOR_REHEATER.get()));
    }

    @Override protected InteractionResult click(Level l, BlockPos root, BlockState rs, Player player, BlockHitResult hit) {
        return clickMachine(l, root, player, hit);
    }

    @Override public void appendHoverText(ItemStack stack, Item.TooltipContext c, List<Component> lines, TooltipFlag f) {
        lines.add(Component.translatable("tooltip.bwr.moisture_separator_reheater.1"));
        lines.add(Component.translatable("tooltip.bwr.moisture_separator_reheater.2"));
        lines.add(Component.translatable("tooltip.bwr.moisture_separator_reheater.3"));
    }
}
