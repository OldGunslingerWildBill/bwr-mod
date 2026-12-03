package dev.bwr.api.grid;

import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.capabilities.BlockCapability;

/** The {@code bwr:grid_source} block capability: query it on the block (and side) that hands out a generator's FE. */
public final class GridSourceCapability {
    private GridSourceCapability() {}

    /** Sided like the FE capability: the generator's terminal cell answers on its terminal face and nowhere else. */
    public static final BlockCapability<GridSource, Direction> BLOCK =
            BlockCapability.createSided(ResourceLocation.fromNamespaceAndPath("bwr", "grid_source"), GridSource.class);
}
