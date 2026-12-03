package dev.bwr.mod.offgas;

import dev.bwr.core.offgas.GasMix;
import dev.bwr.core.turbine.AirRemoval;
import dev.bwr.mod.eccs.EccsPower;
import dev.bwr.mod.eccs.MachineEnergy;
import dev.bwr.mod.registry.BwrBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.IEnergyStorage;

import java.util.List;

/** The pump draws {@link AirRemoval#CAR_WATTS} while running and pulls at full speed on full power, in proportion below that. */
public class CarPumpBlockEntity extends BlockEntity {
    public static final int FE_PER_TICK = EccsPower.fePerTickFromWatts(AirRemoval.CAR_WATTS);
    private final MachineEnergy energy = new MachineEnergy(FE_PER_TICK);
    private boolean running;
    private List<AirLineNetwork.End> suction = List.of(), discharge = List.of();
    private long surveyAt = Long.MIN_VALUE;
    private double speedFraction, pulledAirKgPerS, releasedBq;
    private boolean connected, discharging;

    public CarPumpBlockEntity(BlockPos p, BlockState s) { super(BwrBlockEntities.CAR_PUMP.get(), p, s); }

    public boolean running() { return running; }
    public double speedFraction() { return speedFraction; }
    public double pulledAirKgPerS() { return pulledAirKgPerS; }
    public double releasedBq() { return releasedBq; }
    public boolean connected() { return connected; }
    public boolean dischargingToOffGas() { return discharging; }
    public int storedFE() { return energy.getEnergyStored(); }
    public MachineEnergy energy() { return energy; }
    public IEnergyStorage power() { return energy; }

    public void setRunning(boolean on) {
        if (on == running) return;
        running = on;
        if (level != null && !level.isClientSide()) {
            BlockState s = getBlockState();
            if (s.hasProperty(CarPumpBlock.RUNNING)) level.setBlock(worldPosition, s.setValue(CarPumpBlock.RUNNING, on), 3);
        }
        setChanged();
    }

    public Component status() {
        return Component.translatable("status.bwr.car_pump", Component.translatable(running ? "status.bwr.on" : "status.bwr.off"),
                String.format("%.0f", speedFraction * 100), String.format("%.2f", pulledAirKgPerS * 1000.0),
                Component.translatable(connected ? "status.bwr.air.connected" : "status.bwr.air.not_connected"));
    }

    public static void serverTick(Level l, BlockPos p, BlockState s, CarPumpBlockEntity be) {
        be.speedFraction = 0; be.pulledAirKgPerS = 0;
        if (!be.running) return;
        long t = l.getGameTime();
        var facing = s.getValue(CarPumpBlock.FACING);
        if (be.surveyAt == Long.MIN_VALUE || t - be.surveyAt >= 20 || t < be.surveyAt) {
            if (s.getValue(CarPumpBlock.FORMED)) {
                var layout = BigLayout.CAR;
                var suctionPort = layout.port("CAR_SUCTION");
                var dischargePort = layout.port("CAR_DISCHARGE");
                be.suction = AirLineNetwork.survey(l, layout.portPos(p, facing, suctionPort), layout.portFace(suctionPort, facing));
                be.discharge = AirLineNetwork.survey(l, layout.portPos(p, facing, dischargePort), layout.portFace(dischargePort, facing));
            } else {
                be.suction = AirLineNetwork.survey(l, p, facing.getOpposite());
                be.discharge = AirLineNetwork.survey(l, p, facing);
            }
            be.surveyAt = t;
        }
        var condensers = AirRemovalSupport.condensers(l, be.suction);
        be.connected = !condensers.isEmpty();
        if (condensers.isEmpty()) return;
        int stored = be.energy.getEnergyStored();
        be.speedFraction = Math.min(1.0, stored / (double) FE_PER_TICK);
        if (be.speedFraction <= 0) return;
        be.energy.drain(Math.min(stored, FE_PER_TICK));
        GasMix mix = new GasMix();
        double speed = AirRemoval.carSpeed(be.speedFraction) / condensers.size();
        for (var c : condensers) { mix.add(c.plant().removeGas(speed, .05)); c.setChanged(); }
        be.pulledAirKgPerS = mix.airKg * 20;
        // Hogging gas is mostly air: with no off-gas bed on the discharge it goes to the atmosphere (counted here).
        be.discharging = AirRemovalSupport.deliver(l, be.discharge, mix);
        if (!be.discharging) { be.releasedBq += mix.totalBq(); be.setChanged(); }
    }

    @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.saveAdditional(t, r);
        if (running) t.putBoolean("Running", true);
        if (energy.getEnergyStored() > 0) t.putInt("Energy", energy.getEnergyStored());
        if (releasedBq > 0) t.putDouble("ReleasedBq", releasedBq);
    }

    @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.loadAdditional(t, r);
        running = t.getBoolean("Running");
        energy.setStored(t.contains("Energy") ? t.getInt("Energy") : 0);
        releasedBq = t.contains("ReleasedBq") ? Math.max(0, t.getDouble("ReleasedBq")) : 0;
    }
}
