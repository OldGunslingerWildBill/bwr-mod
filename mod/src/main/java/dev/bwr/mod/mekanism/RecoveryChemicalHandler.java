package dev.bwr.mod.mekanism;

import dev.bwr.mod.recovery.FissionGasStationBlockEntity;
import mekanism.api.Action;
import mekanism.api.chemical.Chemical;
import mekanism.api.chemical.ChemicalStack;
import mekanism.api.chemical.IChemicalHandler;
import net.minecraft.core.Holder;

/** Output-only tanks of a fission gas recovery station: 0 krypton, 1 xenon, in mB. */
public final class RecoveryChemicalHandler implements IChemicalHandler {
    private final FissionGasStationBlockEntity station;

    public RecoveryChemicalHandler(FissionGasStationBlockEntity station) { this.station = station; }

    static Holder<Chemical> chemical(int tank) { return tank == 0 ? OffGasChemicals.KRYPTON : tank == 1 ? OffGasChemicals.XENON : null; }

    long available(int tank) { return (long) Math.floor(tank == 0 ? station.kryptonMb() : tank == 1 ? station.xenonMb() : 0); }

    @Override public int getChemicalTanks() { return 2; }

    @Override public ChemicalStack getChemicalInTank(int tank) {
        long n = available(tank);
        Holder<Chemical> c = chemical(tank);
        return n <= 0 || c == null ? ChemicalStack.EMPTY : new ChemicalStack(c, n);
    }

    @Override public void setChemicalInTank(int tank, ChemicalStack stack) { }
    @Override public long getChemicalTankCapacity(int tank) { return tank < 2 ? (long) FissionGasStationBlockEntity.BUFFER_MB : 0L; }
    @Override public boolean isValid(int tank, ChemicalStack stack) { return false; }
    @Override public ChemicalStack insertChemical(int tank, ChemicalStack stack, Action action) { return stack; }

    @Override public ChemicalStack extractChemical(int tank, long amount, Action action) {
        Holder<Chemical> c = chemical(tank);
        long n = Math.min(amount, available(tank));
        if (c == null || n <= 0) return ChemicalStack.EMPTY;
        if (action.execute()) station.draw(tank == 1, n);
        return new ChemicalStack(c, n);
    }
}
