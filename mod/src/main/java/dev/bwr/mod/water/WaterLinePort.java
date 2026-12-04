package dev.bwr.mod.water;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Marks a block as having High-Pressure Water Pipe flanges, the water-side twin of {@link dev.bwr.mod.steam.SteamLinePort}: a water pipe laid
 * against a face grows an arm (and its bolted machine flange) only where this answers true. It is a statement about geometry, not about flow.
 */
public interface WaterLinePort {
    boolean acceptsWaterLineOn(BlockState state, Direction face);
}
