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

    /** The recovery station's tanks: 0 krypton, 1 xenon, on every face; returns an error text or null. */
    public static String runStation(Level level, BlockPos station) {
        var be = (dev.bwr.mod.recovery.FissionGasStationBlockEntity) level.getBlockEntity(station);
        for (Direction d : Direction.values()) {
            var h = level.getCapability(MekanismSteam.CHEMICAL_HANDLER, station, d);
            if (h == null || h.getChemicalTanks() != 2) return "no two-tank chemical handler on " + d;
        }
        var handler = level.getCapability(MekanismSteam.CHEMICAL_HANDLER, station, Direction.UP);
        double before = be.xenonMb();
        if (before < 100) return "no xenon in the station buffer: " + before;
        var peek = handler.extractChemical(1, 100, Action.SIMULATE);
        if (peek.isEmpty() || !peek.getChemicalHolder().is(OffGasChemicals.XENON.getId())) return "tank 1 is not bwr:xenon";
        var kr = handler.extractChemical(0, 1, Action.SIMULATE);
        if (kr.isEmpty() || !kr.getChemicalHolder().is(OffGasChemicals.KRYPTON.getId())) return "tank 0 is not bwr:krypton";
        if (Math.abs(be.xenonMb() - before) > 1e-9) return "simulate drew gas";
        if (handler.extractChemical(1, 100, Action.EXECUTE).getAmount() != 100 || before - be.xenonMb() < 99.9) return "extract did not leave the buffer";
        if (!handler.insertChemical(peek, Action.EXECUTE).equals(peek)) return "the station accepted gas";
        return null;
    }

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
