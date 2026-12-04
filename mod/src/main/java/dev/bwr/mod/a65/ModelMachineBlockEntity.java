package dev.bwr.mod.a65;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** The controller cell of a behaviour-less a65 model: holds nothing, it is only what the model is drawn from. */
public class ModelMachineBlockEntity extends BlockEntity {
    public ModelMachineBlockEntity(BlockPos p, BlockState s) { super(A65Models.MODEL_MACHINE.get(), p, s); }
}
