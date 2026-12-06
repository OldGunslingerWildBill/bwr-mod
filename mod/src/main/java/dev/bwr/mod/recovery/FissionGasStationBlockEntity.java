package dev.bwr.mod.recovery;

import dev.bwr.core.fuel.FuelWear;
import dev.bwr.core.offgas.OffGasSystem;
import dev.bwr.mod.BwrMod;
import dev.bwr.mod.eccs.EccsPower;
import dev.bwr.mod.eccs.MachineEnergy;
import dev.bwr.mod.fuel.FuelAssemblies;
import dev.bwr.mod.fuel.FuelAssemblyData;
import dev.bwr.mod.fuel.FuelAssemblyItem;
import dev.bwr.mod.registry.BwrBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

/**
 * Draws the plenum gas out of one spent valved bundle: {@link #DURATION_TICKS} ticks at {@link #WATTS}, then the recovered krypton and xenon
 * wait in two buffers for a Mekanism tank or pipe, and the bundle in the slot is marked degassed. Nothing starts unless a valid bundle is
 * in the slot (the player put it there) and, with Mekanism absent, nothing starts at all.
 */
public class FissionGasStationBlockEntity extends BlockEntity {
    public static final int DURATION_TICKS = 600;
    public static final double WATTS = 50_000, BUFFER_MB = 20_000;
    public static final int FE_PER_TICK = EccsPower.fePerTickFromWatts(WATTS);

    private final MachineEnergy energy = new MachineEnergy(FE_PER_TICK);
    private double progress, kryptonMb, xenonMb;
    private final ItemStackHandler inv = new ItemStackHandler(1) {
        @Override public boolean isItemValid(int slot, ItemStack stack) { return acceptable(stack); }
        @Override public int getSlotLimit(int slot) { return 1; }
        @Override protected void onContentsChanged(int slot) { setChanged(); }
    };

    public FissionGasStationBlockEntity(BlockPos p, BlockState s) { super(BwrBlockEntities.FISSION_GAS_STATION.get(), p, s); }

    /** A spent, valved bundle that has not been degassed. */
    public static boolean acceptable(ItemStack stack) {
        if (!(stack.getItem() instanceof FuelAssemblyItem)) return false;
        FuelAssemblyData d = FuelAssemblies.dataOf(stack);
        return d.valved() && !d.degassed() && d.isIrradiated();
    }

    public ItemStackHandler inventory() { return inv; }
    public MachineEnergy energy() { return energy; }
    public IEnergyStorage power() { return energy; }
    public double progress() { return progress; }
    public double kryptonMb() { return kryptonMb; }
    public double xenonMb() { return xenonMb; }
    public int storedFE() { return energy.getEnergyStored(); }

    /** Item access for hoppers and pipes: any acceptable bundle in; a bundle out unless it is being degassed. */
    public IItemHandler items() {
        return new IItemHandler() {
            public int getSlots() { return 1; }
            public ItemStack getStackInSlot(int s) { return inv.getStackInSlot(s); }
            public ItemStack insertItem(int s, ItemStack st, boolean sim) { return inv.insertItem(s, st, sim); }
            public ItemStack extractItem(int s, int n, boolean sim) { return working() ? ItemStack.EMPTY : inv.extractItem(s, n, sim); }
            public int getSlotLimit(int s) { return 1; }
            public boolean isItemValid(int s, ItemStack st) { return acceptable(st); }
        };
    }

    /** True while a bundle that still has gas to give is in the slot, the draw has started and there is power to go on with it (without power the bundle may come out, and the draw starts again). */
    public boolean working() { return progress > 0 && energy.getEnergyStored() >= FE_PER_TICK && acceptable(inv.getStackInSlot(0)); }

    public ItemStack takeBundle() {
        if (working()) return ItemStack.EMPTY;
        ItemStack out = inv.extractItem(0, 1, false);
        progress = 0;
        setChanged();
        return out;
    }

    /** Draws kryptonMb and xenonMb out for a Mekanism pusher or handler; returns what left. */
    public double draw(boolean xenon, double mb) {
        double have = xenon ? xenonMb : kryptonMb;
        double n = Math.min(have, Math.max(0, mb));
        if (xenon) xenonMb -= n; else kryptonMb -= n;
        if (n > 0) setChanged();
        return n;
    }

    public Component status() {
        if (!BwrMod.isMekanismPresent()) return Component.translatable("status.bwr.gas_station.no_mekanism");
        ItemStack s = inv.getStackInSlot(0);
        String state = s.isEmpty() ? "empty" : acceptable(s) ? "drawing" : FuelAssemblies.dataOf(s).degassed() ? "degassed" : "refused";
        return Component.translatable("status.bwr.gas_station", Component.translatable("status.bwr.gas_station." + state),
                String.format("%.0f", progress * 100), String.format("%.0f", kryptonMb), String.format("%.0f", xenonMb));
    }

    public static void serverTick(Level l, BlockPos p, BlockState s, FissionGasStationBlockEntity be) {
        if (BwrMod.isMekanismPresent() && l.getGameTime() % 20 == 0) {
            var out = RecoveryOutput.Hook.get();
            if (out != null && (be.kryptonMb > 0 || be.xenonMb > 0)) out.push(l, p, be);
        }
        be.advance(1);
    }

    /** One step of the draw, {@code ticks} ticks long (also used by tests). */
    public void advance(int ticks) {
        if (!BwrMod.isMekanismPresent()) return;
        ItemStack stack = inv.getStackInSlot(0);
        if (!acceptable(stack)) { progress = 0; return; }
        for (int i = 0; i < ticks; i++) {
            int stored = energy.getEnergyStored();
            if (stored < FE_PER_TICK) return;
            FuelAssemblyData d = FuelAssemblies.dataOf(stack);
            double mb = FuelAssemblies.toCore(d).recoverableGasMol() * OffGasSystem.MB_PER_MOL_NOBLE;
            double xe = mb * FuelWear.XENON_SHARE, kr = mb - xe;
            if (progress + 1.0 / DURATION_TICKS >= 1.0 && (xenonMb + xe > BUFFER_MB || kryptonMb + kr > BUFFER_MB)) return; // wait for room
            energy.drain(FE_PER_TICK);
            progress += 1.0 / DURATION_TICKS;
            if (progress >= 1.0 - 1e-9) {
                xenonMb += xe;
                kryptonMb += kr;
                ItemStack done = stack.copy();
                FuelAssemblies.setData(done, new FuelAssemblyData(d.fuelTypeName(), d.enrichmentWeightFraction(), d.heavyMetalMassKg(),
                        d.burnupMwdPerTonne(), d.gadoliniaRemainingFraction(), d.leaking(), d.valved(), true, d.gasReleasedFraction()));
                inv.setStackInSlot(0, done);
                progress = 0;
                setChanged();
                return;
            }
        }
        setChanged();
    }

    @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.saveAdditional(t, r);
        if (!inv.getStackInSlot(0).isEmpty()) t.put("Bundle", inv.getStackInSlot(0).save(r));
        if (progress > 0) t.putDouble("Progress", progress);
        if (kryptonMb > 0) t.putDouble("Krypton", kryptonMb);
        if (xenonMb > 0) t.putDouble("Xenon", xenonMb);
        if (energy.getEnergyStored() > 0) t.putInt("Energy", energy.getEnergyStored());
    }

    @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.loadAdditional(t, r);
        inv.setStackInSlot(0, t.contains("Bundle") ? ItemStack.parseOptional(r, t.getCompound("Bundle")) : ItemStack.EMPTY);
        progress = Math.max(0, Math.min(1, t.getDouble("Progress")));
        kryptonMb = Math.max(0, t.getDouble("Krypton"));
        xenonMb = Math.max(0, t.getDouble("Xenon"));
        energy.setStored(t.contains("Energy") ? t.getInt("Energy") : 0);
    }
}
