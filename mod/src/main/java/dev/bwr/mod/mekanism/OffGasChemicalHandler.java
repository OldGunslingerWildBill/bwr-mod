package dev.bwr.mod.mekanism;

import dev.bwr.core.offgas.GasMix;
import dev.bwr.core.offgas.NobleGas;
import dev.bwr.core.offgas.OffGasSystem;
import dev.bwr.mod.offgas.OffGasBlockEntity;
import mekanism.api.Action;
import mekanism.api.chemical.Chemical;
import mekanism.api.chemical.ChemicalStack;
import mekanism.api.chemical.IChemicalHandler;
import net.minecraft.core.Holder;

/** Output-only tanks of an off-gas bed: 0 krypton, 1 xenon, 2 hydrogen, 3 oxygen, in mB. Whatever is drawn leaves the bed's buffer. */
public final class OffGasChemicalHandler implements IChemicalHandler {
    private final OffGasSystem system;

    private final OffGasBlockEntity owner;
    public OffGasChemicalHandler(OffGasBlockEntity be) { this.system = be.system(); this.owner = be; }

    static long available(OffGasSystem s, int tank) {
        return (long) Math.floor(switch (tank) {
            case 0 -> s.bufferMb(NobleGas.Family.KRYPTON);
            case 1 -> s.bufferMb(NobleGas.Family.XENON);
            case 2 -> s.hydrogenKg() / GasMix.M_H2 * OffGasSystem.MB_PER_MOL_PERMANENT;
            case 3 -> s.oxygenKg() / GasMix.M_O2 * OffGasSystem.MB_PER_MOL_PERMANENT;
            default -> 0;
        });
    }

    static Holder<Chemical> chemical(int tank) {
        return switch (tank) {
            case 0 -> OffGasChemicals.KRYPTON;
            case 1 -> OffGasChemicals.XENON;
            case 2 -> OffGasChemicals.hydrogen();
            case 3 -> OffGasChemicals.oxygen();
            default -> null;
        };
    }

    static void draw(OffGasSystem s, int tank, long mb) {
        switch (tank) {
            case 0 -> s.drawNoble(NobleGas.Family.KRYPTON, mb);
            case 1 -> s.drawNoble(NobleGas.Family.XENON, mb);
            case 2 -> s.drawHydrogen(mb);
            case 3 -> s.drawOxygen(mb);
            default -> { }
        }
    }

    @Override public int getChemicalTanks() { return 4; }

    @Override public ChemicalStack getChemicalInTank(int tank) {
        long n = available(system, tank);
        Holder<Chemical> c = chemical(tank);
        return n <= 0 || c == null ? ChemicalStack.EMPTY : new ChemicalStack(c, n);
    }

    @Override public void setChemicalInTank(int tank, ChemicalStack stack) { }

    @Override public long getChemicalTankCapacity(int tank) {
        return tank < 2 ? (long) OffGasSystem.NOBLE_BUFFER_MB : (tank < 4 ? 50_000L : 0L);
    }

    @Override public boolean isValid(int tank, ChemicalStack stack) { return false; }

    @Override public ChemicalStack insertChemical(int tank, ChemicalStack stack, Action action) { return stack; }

    @Override public ChemicalStack extractChemical(int tank, long amount, Action action) {
        Holder<Chemical> c = chemical(tank);
        long n = Math.min(amount, available(system, tank));
        if (c == null || n <= 0) return ChemicalStack.EMPTY;
        if (action.execute()) { draw(system, tank, n); owner.setChanged(); }
        return new ChemicalStack(c, n);
    }
}
