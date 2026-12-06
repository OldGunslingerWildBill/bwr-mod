package dev.bwr.mod.mekanism;

import dev.bwr.core.offgas.OffGasSystem;
import dev.bwr.mod.offgas.BigMachineBlock;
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
        // A full-size bed offers its gas on every outside face except the inlet flange; the compact unit on its five faces.
        var faces = ((BigMachineBlock) state.getBlock()).outerFaces(level, pos, state, "OFFGAS_INLET");
        BlockPos inletNeighbour = state.getValue(BigMachineBlock.FORMED) ? null : pos.relative(state.getValue(OffGasBlock.FACING).getOpposite());
        for (int tank = 0; tank < 4; tank++) {
            var holder = OffGasChemicalHandler.chemical(tank);
            if (holder == null) continue;
            for (var face : faces) {
                long have = OffGasChemicalHandler.available(system, tank);
                if (have <= 0) break;
                BlockPos next = face.neighbour();
                if (next.equals(inletNeighbour) || !level.isLoaded(next)) continue;
                var target = level.getCapability(MekanismSteam.CHEMICAL_HANDLER, next, face.facing());
                if (target == null) continue;
                var offer = new ChemicalStack(holder, have);
                var rest = target.insertChemical(offer, Action.SIMULATE);
                long accepted = have - rest.getAmount();
                if (accepted <= 0) continue;
                var left = target.insertChemical(new ChemicalStack(holder, accepted), Action.EXECUTE);
                long moved = accepted - left.getAmount(); // what the target really took, which can be less than it promised
                if (moved > 0) OffGasChemicalHandler.draw(system, tank, moved);
            }
        }
    }
}
