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
        for (int tank = 0; tank < 2; tank++) {
            var holder = RecoveryChemicalHandler.chemical(tank);
            for (Direction d : Direction.values()) {
                long have = handler.available(tank);
                if (have <= 0 || holder == null) break;
                BlockPos next = pos.relative(d);
                if (!level.isLoaded(next)) continue;
                var target = level.getCapability(MekanismSteam.CHEMICAL_HANDLER, next, d.getOpposite());
                if (target == null) continue;
                var rest = target.insertChemical(new ChemicalStack(holder, have), Action.SIMULATE);
                long accepted = have - rest.getAmount();
                if (accepted <= 0) continue;
                target.insertChemical(new ChemicalStack(holder, accepted), Action.EXECUTE);
                station.draw(tank == 1, accepted);
            }
        }
    }
}
