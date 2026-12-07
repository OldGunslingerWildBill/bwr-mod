package dev.bwr.mod.rwcu;

import dev.bwr.core.chemistry.CoolantChemistry;
import dev.bwr.core.chemistry.RwcuLoop;
import dev.bwr.core.chemistry.RwcuPumpDesign;
import dev.bwr.core.eccs.EccsPump;
import dev.bwr.mod.eccs.EccsPower;
import dev.bwr.mod.eccs.MachineEnergy;
import dev.bwr.mod.eccs.PlantActuators;
import dev.bwr.mod.reactor.ReactorControllerBlockEntity;
import dev.bwr.mod.reactor.ReactorStateNbt;
import dev.bwr.mod.registry.BwrBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.minecraft.world.level.material.Fluids;

/**
 * The RWCU pump, and the driver of the whole cleanup skid. When it runs it resolves the circuit the pipes make
 * ({@link RwcuCircuit}), draws reactor water from the vessel, and steps the regenerative exchanger and the cooler (when the
 * loop has them) and the stainless steel nanofilter with that flow, then tells the core what the loop cost the vessel: the heat
 * it took (net of the regeneration; none at all without the exchangers) and the water it rejected. The water it draws and
 * returns is no flow of the vessel's: it leaves and comes back. The nanofilter's pressure drop, which grows as it loads with
 * crud, is part of the loop's system curve, so a loaded element lowers the flow.
 *
 * <p>It never starts itself and nothing isolates it: a redstone signal, the panel or a computer starts it, and it keeps
 * running through a spent element or a low level until the player stops it (it draws nothing once the
 * water falls to its suction port, which is geometry, not a trip).
 */
public class RwcuPumpBlockEntity extends BlockEntity {
    private static final double DT = 0.05;
    private final EccsPump pump = new EccsPump(RwcuPumpDesign.INSTANCE);
    private final MachineEnergy energy = new MachineEnergy(EccsPower.fePerTickFromWatts(RwcuPumpDesign.INSTANCE.motorRatingWatts()));
    private volatile boolean computerControlled;
    private boolean panelControlled;
    private volatile String status = "Awaiting pipe survey";
    private volatile double flowKgPerS, rejectKgPerS, demineraliserKgPerS, drawKgPerS;
    private volatile double demineraliserC, returnC, heatLossMW, coolerDutyMW, regenDutyMW, filterDropPsi;
    private volatile boolean valid;
    private double rejectCarryKg, rejectBqPerKg, rejectIonGPerKg;
    private boolean rejectBlocked;
    private static final double REJECT_CARRY_CAP_KG = 5.0;
    /** Water drawn for the reject path that the sink has not taken yet, kg (tests, diagnostics). */
    public double getRejectCarryKg() { return rejectCarryKg; }
    public boolean isRejectBlocked() { return rejectBlocked; }
    private int tickCounter;
    private BlockPos reactorPos;

    public RwcuPumpBlockEntity(BlockPos pos, BlockState state) {
        super(BwrBlockEntities.RWCU_PUMP.get(), pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, RwcuPumpBlockEntity be) { be.tick(level); }

    public EccsPump pump() { return pump; }
    public MachineEnergy energy() { return energy; }
    public boolean isComputerControlled() { return computerControlled; }
    public void setComputerControlled(boolean on) { computerControlled = on; if (on) panelControlled = false; setChanged(); }
    public boolean isPanelControlled() { return panelControlled; }
    public void setPanelControlled(boolean on) { panelControlled = on; if (on) computerControlled = false; setChanged(); }
    public void setRunning(boolean running) { PlantActuators.run(this, () -> { pump.setRunning(running); setChanged(); }); }
    public boolean isRunning() { return pump.isRunning(); }
    public void setSpeedDemandFraction(double fraction) { PlantActuators.run(this, () -> { pump.setSpeedDemandFraction(fraction); setChanged(); }); }
    public String connectionStatus() { return status; }
    public boolean circuitValid() { return valid; }
    public double getFlowKgPerS() { return flowKgPerS; }
    public double getRejectKgPerS() { return rejectKgPerS; }
    public double getDemineraliserKgPerS() { return demineraliserKgPerS; }
    public double getDemineraliserC() { return demineraliserC; }
    public double getReturnC() { return returnC; }
    public double getHeatLossMW() { return heatLossMW; }
    public double getCoolerDutyMW() { return coolerDutyMW; }
    public double getRegenDutyMW() { return regenDutyMW; }
    /** Pressure drop across the nanofilter at the flow through it, psid. */
    public double getFilterPressureDropPsi() { return filterDropPsi; }
    public BlockPos reactorPos() { return reactorPos; }

    private void idle(String why) {
        valid = false;
        status = why;
        flowKgPerS = rejectKgPerS = demineraliserKgPerS = 0;
        heatLossMW = coolerDutyMW = regenDutyMW = filterDropPsi = 0;
    }

    /** The running lamp on the model follows the pump's run state (no neighbour update: only the picture changes). */
    private void showRunning(Level level) {
        var state = getBlockState();
        if (state.hasProperty(RwcuPumpBlock.RUNNING) && state.getValue(RwcuPumpBlock.RUNNING) != pump.isRunning())
            level.setBlock(worldPosition, state.setValue(RwcuPumpBlock.RUNNING, pump.isRunning()), net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
    }

    private void tick(Level level) {
        showRunning(level);
        tickCounter++;
        boolean running = pump.isRunning() || pump.getSpeedFraction() > 1e-6;
        if (!running && tickCounter % 20 != 0) return;
        var circuit = RwcuCircuit.resolve(level, worldPosition, getBlockState());
        valid = circuit.valid;
        var reactor = circuit.valid ? circuit.reactor : null;
        var core = reactor == null ? null : reactor.core();
        reactorPos = reactor == null ? null : reactor.getBlockPos();
        double suction = 0;
        if (core != null) {
            for (int i = 0; i < circuit.suctionPorts.size(); i++)
                if (RwcuCircuit.covered(reactor, circuit.suctionPorts.get(i).getBlockPos()))
                    suction = Math.max(suction, circuit.suctionOpenings.get(i));
        }
        double main = core == null ? 0 : Math.min(suction, circuit.mainBeyondSuction);
        double od = circuit.valid ? circuit.beddedOpening : 0;
        // No more is drawn while a sink that would not take it still has water of the last draw waiting in the line.
        double or = circuit.valid && !rejectBlocked && rejectCarryKg < REJECT_CARRY_CAP_KG ? circuit.rejectOpening : 0;
        double throttle = Math.min(1.0, od + or);
        // The pump's own work: the loop is a system curve, differential growing with flow squared.
        var design = RwcuPumpDesign.INSTANCE;
        double rated = design.ratedFlowKgPerS();
        // The nanofilter's pressure drop (rated-flow figure, scaled to the share of the flow that goes through it) adds to the
        // loop's system curve: a loaded element lowers the flow.
        double bedShare = od + or > 0 ? od / (od + or) : 1.0;
        double extraPsi = circuit.valid && circuit.demin != null ? circuit.demin.bed().pressureDropAtRatedPsi() * bedShare * bedShare : 0;
        double c = RwcuPumpDesign.systemCoefficient(extraPsi);
        double s = Math.min(1.0, Math.max(0.0, pump.getSpeedFraction()));
        double qStar = RwcuPumpDesign.loopFlowKgPerS(s, extraPsi);
        pump.setVesselPressurePsig(c * qStar * qStar);
        pump.setSuctionPressurePsig(0.0);
        pump.setSuctionTemperatureC(core == null ? 32 : core.getCoolantTemperatureC());
        double vesselKg = core == null ? 0 : core.getLiquidMassKg();
        pump.setSuctionFlowLimitKgPerS(core == null ? 0 : Math.min(rated * main * throttle, vesselKg * 0.2 / DT));
        pump.setElectricalPowerAvailableWatts(Math.min(EccsPower.wattsFromFePerTick(energy.getEnergyStored()), design.motorRatingWatts()));
        pump.step(DT);
        int spend = EccsPower.fePerTickFromWatts(pump.getElectricalDemandWatts());
        if (spend > 0) energy.drain(spend);
        double flow = core == null ? 0 : pump.getFlowKgPerS() * (od + or > 0 ? 1 : 0);
        if (!circuit.valid) {
            idle(circuit.status);
            drawKgPerS = 0;
            setChanged();
            return;
        }
        if (!(flow > 1e-9)) {
            flowKgPerS = rejectKgPerS = demineraliserKgPerS = 0;
            heatLossMW = coolerDutyMW = regenDutyMW = filterDropPsi = 0;
            status = pump.isRunning() ? (main <= 0 ? "No water at the suction ports (level, or a closed valve)" : "Pump starting")
                    : "Pump stopped";
            if (circuit.regen != null) circuit.regen.report(0, 0, 0, 0, 0);
            circuit.demin.idle();
            setChanged();
            return;
        }
        // Where the water goes: the demineraliser and the reject path split by their openings.
        double reject = or > 0 ? flow * or / (od + or) : 0;
        double vesselC = core.getCoolantTemperatureC();
        // The process water reaches the cooler cooled by the regenerative exchanger, if there is one; the cooler can take only what its flows allow.
        double hvIn = RwcuLoop.enthalpy(vesselC), htIn = RwcuLoop.enthalpy(RwcuLoop.TARGET_C);
        double effIn = circuit.regen == null ? 0 : RwcuLoop.REGEN_EFFECTIVENESS;
        double processInC = RwcuLoop.temperature(hvIn - effIn * (flow - reject) * Math.max(0, hvIn - htIn) / flow);
        double limit = circuit.cooler == null ? 0 : circuit.cooler.maxDutyMW(DT, flow, processInC);
        var loop = RwcuLoop.solve(vesselC, flow, reject, limit, circuit.regen == null ? 0 : RwcuLoop.REGEN_EFFECTIVENESS);
        if (circuit.cooler != null) circuit.cooler.commit(loop.coolerDutyMW(), DT, flow, processInC);
        // The reject sink takes whole millibuckets, at the temperature the water has at the tee (hot when the loop has no
        // cooler; the tank does not flash it, the mod keeps no steam in a tank - see RWCU.md). The remainder is carried. A sink
        // that is full blocks it.
        {
            var ch = core.getChemistry();
            double lq = core.getLiquidMassKg();
            rejectBqPerKg = ch.crudConcentrationGPerKg(lq) * ch.specificActivityBqPerG();
            rejectIonGPerKg = ch.ionicConcentrationGPerKg(lq);
        }
        double wantedKg = reject * DT;
        if (wantedKg > 0 && !circuit.rejectEnds.isEmpty()) {
            rejectCarryKg += wantedKg;
        }
        if (!circuit.rejectEnds.isEmpty() && !rejectBlocked && rejectCarryKg >= 1.0) {
            int whole = (int) Math.floor(rejectCarryKg);
            int taken = deliverReject(level, circuit, whole, loop.rejectC());
            rejectCarryKg -= taken;
            // A sink that took nothing is full: stop sending at once (the water already carried stays in the line and goes
            // when the sink is tried again; it is not thrown away, and no more is drawn from the vessel meanwhile).
            rejectBlocked = taken == 0;
        } else if (circuit.rejectEnds.isEmpty() || (wantedKg <= 0 && !rejectBlocked && rejectCarryKg < 1.0)) {
            rejectCarryKg = 0;
        }
        if (rejectBlocked && tickCounter % 40 == 0) rejectBlocked = false; // try the sink again now and then
        double bedFlow = Math.max(0, flow - reject);
        var chemistry = core.getChemistry();
        double liquid = core.getLiquidMassKg();
        double ionConc = chemistry.ionicConcentrationGPerKg(liquid), crudConc = chemistry.crudConcentrationGPerKg(liquid);
        double bq = chemistry.specificActivityBqPerG();
        var removed = circuit.demin.process(bedFlow, loop.demineraliserC(), ionConc, crudConc, bq, DT);
        chemistry.removeIons(removed.removedIonG());
        chemistry.removeCrud(removed.removedCrudG());
        // What leaves with the reject goes with it, to the sink.
        if (reject > 0) {
            chemistry.removeIons(reject * DT * ionConc);
            chemistry.removeCrud(reject * DT * crudConc);
        }
        core.addCleanupLoop(loop.vesselHeatLossMW(), reject);
        if (circuit.regen != null) circuit.regen.report(vesselC, loop.hotSideOutC(), loop.demineraliserC(), loop.returnC(), loop.regenDutyMW());
        filterDropPsi = circuit.demin.bed().pressureDropPsi(bedFlow);
        flowKgPerS = flow;
        rejectKgPerS = reject;
        demineraliserKgPerS = bedFlow;
        demineraliserC = loop.demineraliserC();
        returnC = loop.returnC();
        heatLossMW = loop.vesselHeatLossMW();
        coolerDutyMW = loop.coolerDutyMW();
        regenDutyMW = loop.regenDutyMW();
        String note = !circuit.demin.hasBed() ? "no filter element"
                : circuit.demin.bed().exhaustion() >= 1.0 ? "filter element is spent: replace it" : "circuit complete";
        status = "Running: " + note;
        setChanged();
    }

    private int deliverReject(Level level, RwcuCircuit circuit, int kg, double temperatureC) {
        double h = RwcuLoop.enthalpy(temperatureC);
        for (var end : circuit.rejectEnds) {
            if (end.opening() <= 0 || !dev.bwr.mod.world.LoadedWorld.available(level, end.pos())) continue;
            IFluidHandler sink = level.getCapability(Capabilities.FluidHandler.BLOCK, end.pos(), end.face());
            if (sink == null) continue;
            var stack = dev.bwr.mod.water.ThermalWater.stack(kg, h);
            // Only a radwaste collector tank is told what the reject carries: any other sink is handed plain water, as always.
            if (end.state().getBlock() instanceof dev.bwr.mod.radwaste.RadwasteBlocks.Collector)
                stack.set(dev.bwr.mod.fuel.BwrDataComponents.WATER_ACTIVITY.get(), new dev.bwr.mod.radwaste.WaterActivity(rejectBqPerKg, rejectIonGPerKg));
            int filled = sink.fill(stack, IFluidHandler.FluidAction.EXECUTE);
            if (filled > 0) return filled;
        }
        return 0;
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ReactorStateNbt.putDoubles(tag, "Pump", pump.toArray());
        tag.putBoolean("ComputerControlled", computerControlled);
        tag.putBoolean("PanelControlled", panelControlled);
        tag.putInt("Energy", energy.getEnergyStored());
        if (rejectCarryKg > 0) tag.putDouble("RejectCarryKg", rejectCarryKg);
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("Pump")) pump.fromArray(ReactorStateNbt.getDoubles(tag, "Pump"));
        computerControlled = tag.getBoolean("ComputerControlled");
        panelControlled = !computerControlled && tag.getBoolean("PanelControlled");
        energy.setStored(tag.getInt("Energy"));
        rejectCarryKg = tag.getDouble("RejectCarryKg");
    }
}
