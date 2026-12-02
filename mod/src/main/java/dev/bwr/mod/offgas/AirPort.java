package dev.bwr.mod.offgas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/** A block with a flange for an Air Line: answers which role the flange on a face plays, or null when that face has none. */
public interface AirPort {
    AirLineNetwork.Role airPortAt(BlockState state, Direction face);
}
