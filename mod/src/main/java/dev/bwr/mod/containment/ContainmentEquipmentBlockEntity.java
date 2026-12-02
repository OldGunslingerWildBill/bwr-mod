package dev.bwr.mod.containment;

import dev.bwr.mod.registry.BwrBlockEntities;
import dev.bwr.mod.suppression.FormedSuppressionPoolRegistry;
import dev.bwr.mod.suppression.SuppressionPoolBlockEntity;
import net.minecraft.core.BlockPos;
import dev.bwr.mod.registry.BwrBlocks;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.IEnergyStorage;

/**
 * 20 kFE buffer; one nitrogen canister provides 72,000 running ticks.
 *
 * <p>The nitrogen supply also takes nitrogen gas piped from Mekanism (the capability is attached in
 * {@code dev.bwr.mod.mekanism}, only when Mekanism is loaded). 1 mB of gas runs the supply for
 * {@link #TICKS_PER_GAS_MB} ticks, so a canister is worth 18,000 mB: a quarter of a basic Mekanism chemical
 * tank, which keeps a canister and a tank in the same order of cost. The buffer holds 8,000 mB (32,000 ticks, 27
 * minutes of running) so pipes keep working through short supply gaps without turning this block into a tank.
 * Gas is burned before canister ticks, so a piped supply spares the canister.
 */
public final class ContainmentEquipmentBlockEntity extends BlockEntity {
    private static final int CAPACITY_FE = 20_000, RUN_FE = 4, CANISTER_TICKS = 72_000;
    public static final int TICKS_PER_GAS_MB = 4, GAS_CAPACITY_MB = 8_000;
    private int energyFe, nitrogenTicks, gasMb, gasTickCredit;
    private boolean computerDemand;
    private final IEnergyStorage energy = new IEnergyStorage() {
        @Override public int receiveEnergy(int amount, boolean simulate) {
            int accepted = Math.min(Math.max(0, amount), CAPACITY_FE - energyFe);
            if (!simulate && accepted > 0) { energyFe += accepted; setChanged(); }
            return accepted;
        }
        @Override public int extractEnergy(int amount, boolean simulate) { return 0; }
        @Override public int getEnergyStored() { return energyFe; }
        @Override public int getMaxEnergyStored() { return CAPACITY_FE; }
        @Override public boolean canExtract() { return false; }
        @Override public boolean canReceive() { return true; }
    };

    public ContainmentEquipmentBlockEntity(BlockPos pos, BlockState state) {
        super(BwrBlockEntities.CONTAINMENT_EQUIPMENT.get(), pos, state);
    }
    public boolean isVent() { return ((ContainmentEquipmentBlock) getBlockState().getBlock()).isVent(); }
    public IEnergyStorage energy() { return energy; }
    public int nitrogenTicks() { return nitrogenTicks; }
    public int gasMb() { return gasMb; }
    /** Running ticks held as gas, including the part-used millibucket. */
    public int gasTicks() { return gasMb * TICKS_PER_GAS_MB + gasTickCredit; }
    /** Offer nitrogen gas, in mB; returns how much was taken. The vent takes none. */
    public int acceptGasMb(int amount, boolean simulate) {
        if (isVent() || amount <= 0) return 0;
        int accepted = Math.min(amount, GAS_CAPACITY_MB - gasMb);
        if (accepted > 0 && !simulate) { gasMb += accepted; setChanged(); }
        return Math.max(0, accepted);
    }
    public boolean demand() { return computerDemand; }
    public void setDemand(boolean demand) { computerDemand = demand; setChanged(); }
    public boolean refill() {
        if (isVent() || nitrogenTicks > CANISTER_TICKS - 1) return false;
        nitrogenTicks = Math.min(CANISTER_TICKS, nitrogenTicks + CANISTER_TICKS);
        setChanged();
        return true;
    }
    public boolean supplied() { return energyFe >= RUN_FE && (isVent() || nitrogenTicks > 0 || gasTicks() > 0); }
    public boolean outletClear(ContainmentControllerBlockEntity room) {
        if (level == null || !isVent()) return false;
        var facing = getBlockState().getValue(ContainmentEquipmentBlock.FACING);
        BlockPos next = worldPosition.relative(facing);
        // A straight stack may cross the wall; the final discharge must be outside.
        for (int i = 0; i < 32 && level.isLoaded(next); i++, next = next.relative(facing)) {
            var state = level.getBlockState(next);
            if (state.is(BwrBlocks.PRESSURISED_TUBE.get())) continue;
            if (state.getBlock() instanceof ContainmentPenetrationBlock penetration
                    && penetration.service() == ContainmentPenetrationBlock.Service.STEAM
                    && !state.getValue(ContainmentPenetrationBlock.RUPTURED)
                    && ContainmentPenetrationBlock.axial(state, facing)
                    && level.getBlockEntity(next) instanceof ContainmentPenetrationBlockEntity valve
                    && valve.position() > 0) continue;
            return dev.bwr.mod.world.BlockScan.clear(state) && !room.encloses(next);
        }
        return false;
    }
    public SuppressionPoolBlockEntity mountedPool() {
        if (level == null || !isVent()) return null;
        for (SuppressionPoolBlockEntity pool : FormedSuppressionPoolRegistry.controllers(level)) {
            if (!pool.isFormed()) continue;
            // Both concrete basins and enclosed tanks expose this surveyed boundary.
            if ((pool.isConcreteBasin() || pool.isEnclosedTank())
                    && pool.touchesConcreteBounds(worldPosition)) return pool;
        }
        return null;
    }
    public boolean ready(ContainmentControllerBlockEntity room) {
        if (level == null || room == null || !supplied() || !room.encloses(worldPosition)) return false;
        if (!isVent()) return true;
        SuppressionPoolBlockEntity pool = mountedPool();
        return pool != null && room.linkedPools().contains(pool.getBlockPos()) && outletClear(room);
    }
    public boolean active(ContainmentControllerBlockEntity room) {
        return ready(room) && (computerDemand || isVent() && level.hasNeighborSignal(worldPosition));
    }
    public void spendTick() {
        if (energyFe < RUN_FE) return;
        energyFe -= RUN_FE;
        if (!isVent()) {
            if (gasTickCredit == 0 && gasMb > 0) { gasMb--; gasTickCredit = TICKS_PER_GAS_MB; }
            if (gasTickCredit > 0) gasTickCredit--;
            else if (nitrogenTicks > 0) nitrogenTicks--;
        }
        setChanged();
    }
    // A block entity added by a placement gets its level here; onLoad alone left a freshly placed unit invisible to the scan.
    @Override public void setLevel(net.minecraft.world.level.Level level) {
        super.setLevel(level);
        if (level instanceof ServerLevel) ContainmentEquipmentRegistry.register(this);
    }
    @Override public void onLoad() { super.onLoad(); if (level instanceof ServerLevel) ContainmentEquipmentRegistry.register(this); }
    @Override public void setRemoved() { ContainmentEquipmentRegistry.unregister(this); super.setRemoved(); }
    @Override public void onChunkUnloaded() { ContainmentEquipmentRegistry.unregister(this); super.onChunkUnloaded(); }
    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("EnergyFe", energyFe); tag.putInt("NitrogenTicks", nitrogenTicks);
        tag.putBoolean("ComputerDemand", computerDemand);
        if (gasMb > 0) tag.putInt("GasMb", gasMb);
        if (gasTickCredit > 0) tag.putInt("GasTickCredit", gasTickCredit);
    }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        energyFe = Math.clamp(tag.getInt("EnergyFe"), 0, CAPACITY_FE);
        nitrogenTicks = Math.clamp(tag.getInt("NitrogenTicks"), 0, CANISTER_TICKS);
        computerDemand = tag.getBoolean("ComputerDemand");
        gasMb = Math.clamp(tag.getInt("GasMb"), 0, GAS_CAPACITY_MB);
        gasTickCredit = Math.clamp(tag.getInt("GasTickCredit"), 0, TICKS_PER_GAS_MB);
    }
}
