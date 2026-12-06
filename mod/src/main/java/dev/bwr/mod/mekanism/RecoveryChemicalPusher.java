package dev.bwr.mod.mekanism;

import dev.bwr.mod.recovery.FissionGasStationBlockEntity;
import dev.bwr.mod.recovery.RecoveryOutput;
import mekanism.api.Action;
import mekanism.api.chemical.ChemicalStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

/** Offers the recovered krypton and xenon to Mekanism tanks beside the station, once a second. */
public final class RecoveryChemicalPusher implements RecoveryOutput {
    @Override public void push(Level level, BlockPos pos, FissionGasStationBlockEntity station) {
        var handler = new RecoveryChemicalHandler(station);
        var state = station.getBlockState();
        var faces = ((dev.bwr.mod.offgas.BigMachineBlock) state.getBlock()).outerFaces(level, pos, state);
        for (int tank = 0; tank < 2; tank++) {
            var holder = RecoveryChemicalHandler.chemical(tank);
            for (var face : faces) {
                long have = handler.available(tank);
                if (have <= 0 || holder == null) break;
                BlockPos next = face.neighbour();
                if (!level.isLoaded(next)) continue;
                var target = level.getCapability(MekanismSteam.CHEMICAL_HANDLER, next, face.facing());
                if (target == null) continue;
                var rest = target.insertChemical(new ChemicalStack(holder, have), Action.SIMULATE);
                long accepted = have - rest.getAmount();
                if (accepted <= 0) continue;
                var left = target.insertChemical(new ChemicalStack(holder, accepted), Action.EXECUTE);
                long moved = accepted - left.getAmount(); // what the target really took, which can be less than it promised
                if (moved > 0) station.draw(tank == 1, moved);
            }
        }
    }
}
