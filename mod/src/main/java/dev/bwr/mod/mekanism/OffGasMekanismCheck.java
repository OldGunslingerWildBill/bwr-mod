package dev.bwr.mod.mekanism;

import dev.bwr.mod.offgas.OffGasBlock;
import dev.bwr.mod.offgas.OffGasBlockEntity;
import mekanism.api.Action;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

/** GameTest helper that names Mekanism types: only called when Mekanism is loaded. Returns an error text, or null when the output works. */
public final class OffGasMekanismCheck {
    private OffGasMekanismCheck() {}

    public static String run(Level level, BlockPos bed) {
        var be = (OffGasBlockEntity) level.getBlockEntity(bed);
        Direction inlet = be.getBlockState().getValue(OffGasBlock.FACING).getOpposite();
        if (level.getCapability(MekanismSteam.CHEMICAL_HANDLER, bed, inlet) != null) return "the inlet face offers a chemical handler";
        var handler = level.getCapability(MekanismSteam.CHEMICAL_HANDLER, bed, Direction.UP);
        if (handler == null) return "no chemical handler on the top face";
        if (handler.getChemicalTanks() != 4) return "expected krypton, xenon, hydrogen, oxygen tanks";
        double before = be.system().bufferMb(dev.bwr.core.offgas.NobleGas.Family.XENON);
        if (before < 1) return "no xenon waiting at the outlet: " + before;
        var peek = handler.extractChemical(1, 1, Action.SIMULATE);
        if (peek.isEmpty() || !peek.getChemicalHolder().is(OffGasChemicals.XENON.getId())) return "tank 1 is not bwr:xenon";
        if (Math.abs(be.system().bufferMb(dev.bwr.core.offgas.NobleGas.Family.XENON) - before) > 1e-9) return "simulate drew gas";
        var taken = handler.extractChemical(1, 1, Action.EXECUTE);
        if (taken.getAmount() != 1) return "extract returned " + taken.getAmount();
        if (before - be.system().bufferMb(dev.bwr.core.offgas.NobleGas.Family.XENON) < 0.99) return "extract did not leave the buffer";
        if (OffGasChemicals.hydrogen() == null || OffGasChemicals.oxygen() == null) return "Mekanism hydrogen/oxygen not found";
        return null;
    }
}
