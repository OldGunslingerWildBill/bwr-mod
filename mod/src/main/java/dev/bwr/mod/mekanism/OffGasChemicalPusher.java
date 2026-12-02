package dev.bwr.mod.mekanism;

import dev.bwr.core.offgas.OffGasSystem;
import dev.bwr.mod.offgas.OffGasBlock;
import dev.bwr.mod.offgas.OffGasOutput;
import mekanism.api.Action;
import mekanism.api.chemical.ChemicalStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** Offers the separated gases to Mekanism tanks beside the bed, once a second (a tank or machine that fills; pipes may pull too). */
public final class OffGasChemicalPusher implements OffGasOutput {
    @Override public void push(Level level, BlockPos pos, BlockState state, OffGasSystem system) {
        Direction inlet = state.getValue(OffGasBlock.FACING).getOpposite();
        for (int tank = 0; tank < 4; tank++) {
            var holder = OffGasChemicalHandler.chemical(tank);
            if (holder == null) continue;
            for (Direction d : Direction.values()) {
                if (d == inlet) continue;
                long have = OffGasChemicalHandler.available(system, tank);
                if (have <= 0) break;
                BlockPos next = pos.relative(d);
                if (!level.isLoaded(next)) continue;
                var target = level.getCapability(MekanismSteam.CHEMICAL_HANDLER, next, d.getOpposite());
                if (target == null) continue;
                var offer = new ChemicalStack(holder, have);
                var rest = target.insertChemical(offer, Action.SIMULATE);
                long accepted = have - rest.getAmount();
                if (accepted <= 0) continue;
                target.insertChemical(new ChemicalStack(holder, accepted), Action.EXECUTE);
                OffGasChemicalHandler.draw(system, tank, accepted);
            }
        }
    }
}
