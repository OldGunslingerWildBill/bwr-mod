package dev.bwr.mod.radwaste;

import dev.bwr.core.radwaste.ActivityBank;
import dev.bwr.core.radwaste.LiquidWaste;
import dev.bwr.core.radwaste.WasteNuclides;
import dev.bwr.mod.fuel.BwrDataComponents;
import dev.bwr.mod.registry.BwrBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

import java.util.List;

/**
 * The equipment-drain and floor-drain collector tank, 40 m3. Water arrives through its inlet flange (a pipe, or any fluid handler): carrying a
 * {@code bwr:water_activity} component (the RWCU reject does) it brings that contamination, otherwise it is drain water at the standing figure
 * ({@link LiquidWaste#DRAIN_BQ_PER_KG}). It never ticks. The filter skid draws from the outlet flange.
 */
public class CollectorTankBlockEntity extends RadwasteBlockEntity {
    public static final double CAPACITY_KG = 40_000;
    private final LiquidWaste tank = new LiquidWaste(CAPACITY_KG);
    private double receivedKg, receivedBq;

    public CollectorTankBlockEntity(BlockPos p, BlockState s) { super(BwrBlockEntities.RW_COLLECTOR.get(), p, s, 0); }

    public LiquidWaste tank() { return tank; }
    @Override public boolean ticks() { return false; }
    public double receivedKg() { return receivedKg; }
    public double receivedBq() { return receivedBq; }

    /** Adds water of a given contamination; returns the kg that fitted. */
    public double accept(double kg, double ionG, ActivityBank bank) {
        catchUp(now());
        double bq0 = tank.bank().totalBq();
        double took = tank.fill(kg, ionG, bank);
        if (took > 0) { receivedKg += took; receivedBq += tank.bank().totalBq() - bq0; setChanged(); }
        return took;
    }

    /** What pipes and other mods' fluid handlers see on the inlet flange: it only takes water. */
    public IFluidHandler inlet() { return inletHandler; }
    private final IFluidHandler inletHandler = makeInlet();
    private IFluidHandler makeInlet() {
        return new IFluidHandler() {
            @Override public int getTanks() { return 1; }
            @Override public FluidStack getFluidInTank(int t) { return FluidStack.EMPTY; }
            @Override public int getTankCapacity(int t) { return (int) CAPACITY_KG; }
            @Override public boolean isFluidValid(int t, FluidStack s) { return s.getFluid() == Fluids.WATER; }
            @Override public int fill(FluidStack stack, FluidAction action) {
                if (stack.isEmpty() || stack.getFluid() != Fluids.WATER || level == null || level.isClientSide()) return 0;
                int amount = (int) Math.min(stack.getAmount(), Math.floor(tank.room()));
                if (amount <= 0) return 0;
                if (action.execute()) {
                    var wa = stack.get(BwrDataComponents.WATER_ACTIVITY.get());
                    double bq = wa == null ? LiquidWaste.DRAIN_BQ_PER_KG : wa.bqPerKg(), ion = wa == null ? LiquidWaste.DRAIN_ION_G_PER_KG : wa.ionGPerKg();
                    accept(amount, amount * ion, ActivityBank.crud(amount * bq));
                }
                return amount;
            }
            @Override public FluidStack drain(FluidStack s, FluidAction a) { return FluidStack.EMPTY; }
            @Override public FluidStack drain(int amount, FluidAction a) { return FluidStack.EMPTY; }
        };
    }

    @Override protected void decayAll(long ticks) { tank.decay(ticks * WasteNuclides.DECAY_SECONDS_PER_TICK); }
    @Override protected double bankGammaWatts() { return tank.bank().gammaWatts(); }
    @Override protected double shield() { return 0.30; }

    @Override public Readout readout() {
        catchUp(now());
        double frac = tank.limitFraction();
        return new Readout(tank.kg() <= 0 ? "Empty" : "Holding contaminated water", tank.kg() <= 0 ? 0 : 1, List.of(
                line("Water held", n(tank.kg(), 0), "kg of " + (int) CAPACITY_KG, tank.room() < 2000 ? 2 : 0),
                line("Activity", e(tank.bank().totalBq()), "Bq", tank.bank().totalBq() > 0 ? 2 : 0),
                line("Activity", WasteText.curies(tank.bank().totalBq()), "", 0),
                line("Concentration", e(tank.bqPerKg()), "Bq/kg", 0),
                line("Times the discharge limit", n(frac, 1), "x", frac > 1 ? 2 : 0),
                line("Conductivity", n(tank.conductivityUsPerCm(), 2), "uS/cm", 0),
                line("Gamma power", n(tank.bank().gammaWatts(), 5), "W", 0),
                line("Received since built", n(receivedKg, 0), "kg", 0)));
    }

    @Override protected void saveState(CompoundTag tag) {
        if (tank.kg() > 0 || !tank.bank().isEmpty()) {
            double[] a = new double[2 + WasteNuclides.COUNT];
            a[0] = tank.kg(); a[1] = tank.ionG();
            System.arraycopy(tank.bank().toArray(), 0, a, 2, WasteNuclides.COUNT);
            putArray(tag, "Tank", a);
        }
        if (receivedKg > 0) putArray(tag, "Received", new double[]{receivedKg, receivedBq});
    }

    @Override protected void loadState(CompoundTag tag) {
        double[] a = getArray(tag, "Tank");
        if (a.length >= 2 + WasteNuclides.COUNT) tank.set(a[0], a[1], java.util.Arrays.copyOfRange(a, 2, a.length)); else tank.set(0, 0, null);
        double[] r = getArray(tag, "Received");
        receivedKg = r.length >= 2 ? r[0] : 0; receivedBq = r.length >= 2 ? r[1] : 0;
    }
}
