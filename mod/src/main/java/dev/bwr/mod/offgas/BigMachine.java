package dev.bwr.mod.offgas;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;

/**
 * What the item and the placement outline of a full-size machine need of its block ({@link BigMachineItem}, the client's BigMachinePreview):
 * its {@link BigLayout} and whether it fits. {@link BigMachineBlock} is one; so is a full-size machine whose block has another parent
 * (the Oil Filter Housing is a turbine auxiliary).
 */
public interface BigMachine {
    BigLayout layoutOf();
    BlockPos layoutSize();
    boolean canPlaceAt(Level level, Player player, BlockPos root, Direction facing);
    /** The way the machine would face if it were placed with this click (the outline is drawn for it). */
    default Direction placementFacing(BlockPlaceContext ctx) { return ctx.getHorizontalDirection().getOpposite(); }
}
