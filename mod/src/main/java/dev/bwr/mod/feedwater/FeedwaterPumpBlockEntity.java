package dev.bwr.mod.feedwater;

import dev.bwr.core.ReactorCore;
import dev.bwr.mod.eccs.*;
import dev.bwr.mod.steam.TurbineSteamOutletBlockEntity;
import dev.bwr.core.eccs.EccsPump;
import dev.bwr.core.eccs.PumpDesign;
import dev.bwr.core.feedwater.FeedwaterDesign;
import dev.bwr.core.feedwater.FeedwaterHeating;
import dev.bwr.core.feedwater.RftLube;
import dev.bwr.core.feedwater.RftSteam;
import dev.bwr.core.turbine.TurbineAux;
import dev.bwr.mod.piping.OilLineNetwork;
import dev.bwr.core.thermal.Saturation;
import dev.bwr.mod.eccs.CondensateStorageTankBlockEntity;
import dev.bwr.mod.eccs.EccsNetwork;
import dev.bwr.mod.eccs.EccsPower;
import dev.bwr.mod.eccs.MachineEnergy;
import dev.bwr.mod.reactor.ReactorControllerBlockEntity;
import dev.bwr.mod.reactor.ReactorStateNbt;
import dev.bwr.mod.registry.BwrBlockEntities;
import dev.bwr.mod.registry.BwrBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The block entity behind a reactor feed pump — {@code SPEC.md} section 15.
 *
 * <p>Thin, in the same way {@code EccsPumpBlockEntity} is thin: all the pump
 * behaviour is {@link EccsPump} in the physics module, which has no Minecraft on
 * its classpath and which is a general two-drive centrifugal pump rather than
 * anything to do with emergency cooling. This class finds the reactor, finds
 * water, moves energy and mass across the boundary, and posts what it delivered
 * to the reactor's bus.
 *
 * <h2>Where the water comes from</h2>
 * A feed pump takes condensate, and in this mod condensate is whatever the
 * player pipes in. There is no condenser block and there is not going to be one:
 * the Mekanism turbine <b>is</b> the condenser, it already receives this plant's
 * steam through the turbine steam outlet, and the water it gives back is exactly
 * the water that belongs in the feedwater line. So the pump exposes a plain
 * NeoForge fluid tank at the model's suction flange. Saved compact machines
 * retain their original all-face access.
 *
 * <p>A condensate storage tank within reach is used as well, after the pump's
 * own buffer runs dry. That is not a fallback bolted on for convenience — it is
 * how a real plant starts up, with the feed pumps on CST suction before there is
 * any steam to condense.
 *
 * <h2>What it does not do</h2>
 * It never starts itself, never stops itself, and has no idea what the vessel
 * level is. There is no level element, no steam flow element, no three-element
 * controller, no minimum flow protection and no trip. {@link #setRunning} and
 * {@link #setFlowDemandFraction} are driven by a redstone signal or by the
 * player's Lua and by nothing else. If nobody wrote the control program, the
 * level goes wherever boil-off and a fixed demand take it.
 *
 * <h2>The couplings that make the choice of pump matter</h2>
 * All of these fall out of the physics rather than being written as rules: a
 * motor drive stops dead without a bus and it is the largest electrical load in
 * the plant; a turbine drive costs no electricity but takes steam out of the
 * vessel to run, so it cannot start on a cold plant and it fades away as the
 * vessel depressurises; and the shutoff head means neither of them puts a drop
 * into an over-pressurised vessel however hard it turns.
 */
public class FeedwaterPumpBlockEntity extends BlockEntity {

    /** How far a pump looks for its reactor and for a condensate storage tank. */
    private static final int SEARCH_RADIUS = 24;

    /** Shortest interval between full neighbourhood scans, ticks. */
    private static final int REBIND_INTERVAL_TICKS = 40;

    /**
     * Interval between rescans once the pump has its reactor, ticks. Thirty
     * seconds, matching the ECCS machines, and it is what eventually finds a
     * condensate storage tank built after the pump was.
     */
    private static final int BOUND_REBIND_INTERVAL_TICKS = 600;

    /**
     * Suction buffer, millibuckets — and therefore kilograms, on the same
     * one-mB-is-one-kg identity {@code CondensateStorageTankBlockEntity}
     * explains.
     *
     * <p>Sized at roughly two seconds of one pump's rated flow. Big enough that
     * an ordinary pipe delivering in lumps does not make the pump stutter, and
     * far too small to be a water supply in its own right: a pump whose
     * condensate return has stopped runs this dry in a couple of seconds and
     * then delivers what the pipe delivers, which is the honest behaviour.
     */
    public static final int SUCTION_BUFFER_MB = 2_000;

    private final FeedwaterDesign design;
    private final EccsPump pump;
    private final MachineEnergy energy;
    private final AssemblyPlumbing.Cache plumbing = new AssemblyPlumbing.Cache();

    /**
     * The pump's own suction buffer. Water only — a feed pump is not a place to
     * put lava, and refusing it here is cheaper than explaining it later.
     */
    private final FluidTank suction = new dev.bwr.mod.water.ThermalWaterTank(SUCTION_BUFFER_MB,32,this::bufferDebt) {
        @Override
        protected void onContentsChanged() {
            setChanged();
        }
    };

    // Commands and published measurements are volatile because Lua reads them
    // from a CC computer thread. Writes are marshalled onto the server thread by
    // PlantActuators; these give the reads the matching visibility guarantee.

    /** When true, redstone is ignored and Lua owns the start command. */
    private volatile boolean computerControlled;
    private boolean panelControlled;
    public boolean isPanelControlled() { return panelControlled; }
    public void setPanelControlled(boolean enabled) {
        panelControlled = enabled;
        if (enabled) computerControlled = false;
        setChanged();
    }
    public void setSpeedDemandFraction(double fraction) {
        pump.setSpeedDemandFraction(fraction); setChanged();
    }


    private BlockPos reactorPos;
    private BlockPos tankPos;
    private boolean bindingDirty = true;
    private int ticksSinceRebind = REBIND_INTERVAL_TICKS;

    /**
     * Sub-kilogram remainder already handed to the pump but not yet taken out of
     * {@link #suction}, carried between ticks.
     *
     * <p>The same device {@code CondensateStorageTankBlockEntity.drawKg} uses and
     * for the same reason, which is sharper here than it is there. A fluid tank
     * counts in whole millibuckets and a tick is a twentieth of a second, so a
     * pump delivering 10 kg/s wants half a kilogram per tick — and flooring that
     * to whole units delivers <b>nothing, ever</b>. Feedwater would work at full
     * demand and silently not work at low demand, which is precisely the state a
     * plant is in during a startup.
     *
     * <p>It is a debt against the buffer contents, so it is subtracted from what
     * is available and it survives a save.
     */
    private double pendingBufferDrawKg;
    private double bufferDebt(){return pendingBufferDrawKg;}
    private double deliveredTemperatureC=32;

    /** Last tick's figures, kept for the panel, the peripheral and the chat readout. */
    private volatile double deliveredFlowKgPerS;
    private volatile double suctionShortfallKgPerS;
    private volatile double steamDrawKgPerS;
    private volatile String assemblyConnections = "Awaiting pipe survey";

    public FeedwaterPumpBlockEntity(BlockPos pos, BlockState state) {
        super(BwrBlockEntities.FEEDWATER_PUMP.get(), pos, state);
        this.design = FeedwaterPumpBlock.designOf(state);
        this.pump = new EccsPump(design);
        this.energy = new MachineEnergy(EccsPower.fePerTickFromWatts(design.motorRatingWatts()));
        EccsNetwork.ensureListenerRegistered();
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state,
                                  FeedwaterPumpBlockEntity be) {
        be.tick(level);
    }

    // -----------------------------------------------------------------
    // The tick
    // -----------------------------------------------------------------

    private void tick(Level level) {
        if(getBlockState().getBlock() instanceof PumpAssemblyBlock assembly && assembly.isFull(getBlockState())) {
            tickAssembly(level,assembly);
            return;
        }
        maybeRebind(level);

        final double dt = 0.05;
        ReactorControllerBlockEntity reactor = reactor(level);
        ReactorCore core = reactor != null ? reactor.core() : null;
        CondensateStorageTankBlockEntity tankBe = tank(level);

        double vesselPsig = core != null ? core.getPressurePsig() : 0.0;

        // What the pump is pushing into, and what it is pushing from. Suction is
        // effectively atmospheric: the buffer is a pipe run, not a pressurised
        // feed train, so the pump does the entire lift from zero to dome
        // pressure on its own. That is why its shaft rating is what it is.
        pump.setVesselPressurePsig(vesselPsig);
        pump.setSuctionPressurePsig(0.0);
        pump.setExhaustPressurePsig(
                Saturation.psigFromPsia(FeedwaterDesign.DRIVE_EXHAUST_PSIA));

        double suctionTemperatureC = dev.bwr.mod.water.ThermalWater.temperature(suction.getFluid(),32);
        pump.setSuctionTemperatureC(suctionTemperatureC);
        pump.setSuctionFlowLimitKgPerS(availableSuctionKg(tankBe) / dt);

        pump.setElectricalPowerAvailableWatts(Math.min(
                EccsPower.wattsFromFePerTick(energy.getEnergyStored()),
                design.motorRatingWatts()));

        pump.step(dt);

        // Spend what the motor actually drew. A turbine pump draws nothing and
        // its buffer never moves, which is the whole reason it survives a
        // blackout — and the reason a cable run to one visibly does nothing.
        int spend = EccsPower.fePerTickFromWatts(pump.getElectricalDemandWatts());
        if (spend > 0) {
            energy.drain(spend);
        }

        // No reactor to feed means no water leaves the suction. A pump running
        // on nothing is recirculating through its own minimum flow line.
        double wantedKgPerS = (reactor != null && reactor.isFormed() && core != null) ? pump.getFlowKgPerS() : 0.0; // an unformed vessel steps no core: water sent to it would go nowhere
        double gotKg = drawSuction(tankBe, wantedKgPerS, dt);
        deliveredFlowKgPerS = dt > 0.0 ? gotKg / dt : 0.0;
        suctionShortfallKgPerS = Math.max(0.0, wantedKgPerS - deliveredFlowKgPerS);
        steamDrawKgPerS = pump.getSteamDemandKgPerS();

        if (reactor != null && core != null) {
            // The relief claim is the drive type, not the current steam flow.
            // See reportFeedwater: a claim that switches off when the pump stops
            // latches the core's last relief figure in place.
            EccsNetwork.busFor(level, reactorPos).reportFeedwater(getBlockPos(),
                    level.getGameTime(), deliveredFlowKgPerS, deliveredTemperatureC,
                    steamDrawKgPerS, design.drive() == PumpDesign.Drive.STEAM_TURBINE);
        }

        setChanged();
    }

    private void tickAssembly(Level level, PumpAssemblyBlock assembly) {
        final double dt=.05;
        var state=getBlockState();
        boolean complete=assembly.complete(level,getBlockPos(),state);
        var inlet=plumbing.trace(level,getBlockPos(),state,AssemblyPort.WATER_SUCTION);
        var discharge=plumbing.trace(level,getBlockPos(),state,AssemblyPort.WATER_DISCHARGE);
        var tank=complete ? AssemblyPlumbing.endpoint(level,inlet,CondensateStorageTankBlockEntity.class) : null;
        var delivery=complete ? AssemblyPlumbing.waterReceiver(level,discharge) : null;
        if(delivery!=null && !delivery.isFormed()) delivery=null;
        BlockPos next=delivery==null?null:delivery.getBlockPos();
        if(reactorPos!=null && !reactorPos.equals(next)) EccsNetwork.withdraw(level,reactorPos,getBlockPos());
        reactorPos=next; tankPos=tank==null?null:tank.getBlockPos();
        pump.setVesselPressurePsig(delivery==null?0:delivery.core().getPressurePsig());
        pump.setSuctionPressurePsig(0);
        double temperature=dev.bwr.mod.water.ThermalWater.temperature(suction.getFluid(),32);
        pump.setSuctionTemperatureC(temperature);
        pump.setSuctionFlowLimitKgPerS(delivery==null || !inlet.valid()?0:
                Math.min(availableSuctionKg(tank)/dt,design.ratedFlowKgPerS()*Math.min(inlet.opening(),discharge.opening())));
        pump.setElectricalPowerAvailableWatts(Math.min(EccsPower.wattsFromFePerTick(energy.getEnergyStored()),design.motorRatingWatts()));
        steamDrawKgPerS=0;
        if(design.drive()==PumpDesign.Drive.STEAM_TURBINE) {
            var admission=plumbing.trace(level,getBlockPos(),state,AssemblyPort.STEAM_INLET);
            var exhaust=plumbing.trace(level,getBlockPos(),state,AssemblyPort.STEAM_EXHAUST);
            var nozzles=AssemblyPlumbing.nozzles(level,admission);
            var steamPort=((ProcessAssembly)state.getBlock()).portPosition(getBlockPos(),state,AssemblyPort.STEAM_INLET);
            var source=AssemblyPlumbing.source(level,nozzles);
            var sink=complete?AssemblyPlumbing.endpoint(level,exhaust,TurbineSteamOutletBlockEntity.class):null;
            if(sink!=null) sink.connectPumpExhaust();
            long now=level.getGameTime();
            surveyAdmission(level,assembly,state,now);
            // Where the exhaust goes: the receiver it has always had, or (TURBINE-DRIVEN-PUMPS.md, Exhaust) a line into the heater cascade or
            // onto a condenser's shell. Through the cascade it leaves by a small hold that is emptied every tick.
            boolean cascade=sink==null&&complete&&exhaustRoute.target()!=null&&(exhaustRoute.heater()||exhaustRoute.condenser());
            final boolean exhaustOk=sink!=null||cascade;
            final double exhaustOpening=sink!=null?exhaust.opening():cascade?Math.max(0,Math.min(1,exhaustRoute.opening())):0;
            final double exhaustRoom=sink!=null?sink.pumpExhaustCapacityKgPerS(now):cascade?Math.max(0,(EXHAUST_HOLD_KG-exhaustHoldKg)/dt):0;
            exhaustToCascade=cascade;
            stepLube(level,assembly,state,now,dt);
            boolean seized=bearingDamage>=RftLube.SEIZED;
            var lp=lpSource(level);
            // Steam the low-pressure line delivered since the last tick (asked for then) waits in the LP chest.
            if(lp!=null) lpHoldKg+=lp.collectExtraction(getBlockPos());
            lpSteamKgPerS=hpSteamKgPerS=0;
            if(lp==null && lpNozzles.isEmpty()) {
                // No low-pressure line: the turbine on main steam through its first inlet, exactly as it always was.
                lpPsia=Double.NaN;
                double available=complete && source!=null && exhaustOk && pump.isRunning() && !seized
                        ? Math.min(nozzles.stream().mapToDouble(n -> dev.bwr.mod.steam.SteamValveRouting.available(level,steamPort,n)).sum(),
                             Math.min(design.maximumSteamKgPerS()*exhaustOpening,exhaustRoom)) : 0;
                pump.setSteamInletPressurePsig(source==null?0:source.core().getPressurePsig());
                pump.setExhaustPressurePsig(Saturation.psigFromPsia(FeedwaterDesign.DRIVE_EXHAUST_PSIA));
                pump.setSteamSupplyLimitKgPerS(available);
                double[] before=pump.toArray(); pump.step(dt);
                double wanted=pump.getSteamDemandKgPerS();
                for(var nozzle:nozzles) if(steamDrawKgPerS<wanted)
                    steamDrawKgPerS+=dev.bwr.mod.steam.SteamValveRouting.claim(level,steamPort,nozzle,wanted-steamDrawKgPerS);
                if(steamDrawKgPerS+1e-12<wanted) { pump.fromArray(before); pump.setSteamSupplyLimitKgPerS(steamDrawKgPerS); pump.step(dt); }
                hpSteamKgPerS=steamDrawKgPerS;
                exhaustKJPerKg=RftSteam.exhaustEnthalpyKJPerKg(0,0,hpSteamKgPerS,source==null?0:Saturation.psiaFromPsig(source.core().getPressurePsig()),FeedwaterDesign.DRIVE_EXHAUST_PSIA,design.turbineEfficiency());
            } else {
                // Dual admission (TURBINE-DRIVEN-PUMPS.md, Steam sources): low-pressure steam first, main steam for the rest. Each line gives
                // what its valves pass; nothing here chooses a source.
                var lpPort=assembly.portPosition(getBlockPos(),state,AssemblyPort.STEAM_INLET_LP);
                var hpSource=source!=null?source:AssemblyPlumbing.source(level,lpNozzles);
                double exhaustPsia=FeedwaterDesign.DRIVE_EXHAUST_PSIA;
                boolean go=complete && exhaustOk && pump.isRunning() && !seized;
                // The hot reheat line's pressure: the HP turbine's exhaust pressure, lower in proportion to the turbine's load (its steam flow
                // over the rated flow), as the heaters' shell pressures are.
                lpPsia=lp==null?Double.NaN:Math.max(0,lp.outletPsia)*Math.max(0,Math.min(1,lp.flowKgPerS/FeedwaterDesign.RATED_FEEDWATER_FLOW_KG_PER_S));
                double hpPsia=hpSource==null?0:Saturation.psiaFromPsig(hpSource.core().getPressurePsig());
                double lpP=lp==null?0:lpPsia;
                double ref=RftSteam.referencePsia(hpSource!=null,hpPsia,lpP);
                double wl=lp==null?0:RftSteam.worth(lpP,ref,exhaustPsia), wh=hpSource==null?0:RftSteam.worth(hpPsia,ref,exhaustPsia);
                double room=go?Math.min(RftSteam.LP_ADMISSION_MAX_KG_PER_S*exhaustOpening,exhaustRoom):0;
                double lpAvail=go&&lp!=null?Math.min(room,Math.min(lpHoldKg/dt,RftSteam.LP_ADMISSION_MAX_KG_PER_S*lpOpening)):0;
                double hpAvail=0;
                if(go&&hpSource!=null) {
                    for(var n:nozzles) hpAvail+=dev.bwr.mod.steam.SteamValveRouting.available(level,steamPort,n);
                    for(var n:lpNozzles) hpAvail+=dev.bwr.mod.steam.SteamValveRouting.available(level,lpPort,n);
                    hpAvail=Math.min(hpAvail,Math.min(design.maximumSteamKgPerS()*exhaustOpening,Math.max(0,room-lpAvail)));
                }
                pump.setSteamInletPressurePsig(Saturation.psigFromPsia(ref));
                pump.setExhaustPressurePsig(Saturation.psigFromPsia(exhaustPsia));
                pump.setSteamSupplyLimitKgPerS(RftSteam.equivalentSupply(lpAvail,wl,hpAvail,wh));
                double[] before=pump.toArray(); pump.step(dt);
                double[] take=RftSteam.split(pump.getSteamDemandKgPerS(),lpAvail,wl,hpAvail,wh);
                double hpGot=0;
                for(var nozzle:nozzles) if(hpGot<take[1]) hpGot+=dev.bwr.mod.steam.SteamValveRouting.claim(level,steamPort,nozzle,take[1]-hpGot);
                for(var nozzle:lpNozzles) if(hpGot<take[1]) hpGot+=dev.bwr.mod.steam.SteamValveRouting.claim(level,lpPort,nozzle,take[1]-hpGot);
                if(hpGot+1e-12<take[1]) {
                    // The main steam line gave less than it offered: the turbine makes what the steam it got is worth.
                    pump.fromArray(before); pump.setSteamSupplyLimitKgPerS(RftSteam.equivalentSupply(take[0],wl,hpGot,wh)); pump.step(dt);
                    take=RftSteam.split(pump.getSteamDemandKgPerS(),take[0],wl,hpGot,wh);
                }
                lpSteamKgPerS=Math.min(take[0],lpHoldKg/dt);
                lpHoldKg=Math.max(0,lpHoldKg-lpSteamKgPerS*dt);
                hpSteamKgPerS=hpGot;
                steamDrawKgPerS=lpSteamKgPerS+hpSteamKgPerS;
                exhaustKJPerKg=RftSteam.exhaustEnthalpyKJPerKg(lpSteamKgPerS,lpP,hpSteamKgPerS,hpPsia,exhaustPsia,design.turbineEfficiency());
                // Keep the LP chest topped up from the HP turbine's exhaust (the hot reheat line) while the turbine is in service; the steam
                // never reaches the LP turbine, so it does no work there (a tap at the HP exhaust: no further adjustment).
                if(lp!=null) {
                    double want=go?Math.max(0,LP_CHEST_S*RftSteam.LP_ADMISSION_MAX_KG_PER_S*lpOpening-lpHoldKg):0;
                    if(want>0) lp.requestExtraction(getBlockPos(),want,dev.bwr.core.feedwater.ExtractionSteam.HP_EXHAUST_PSIA,now);
                    else lp.dropExtraction(getBlockPos());
                }
            }
            if(sink!=null) sink.receivePumpExhaustKgPerS(level.getGameTime(),steamDrawKgPerS);
            else exhaustToCascade(level,steamDrawKgPerS*dt);
            lubeEffects(level,now);
        } else pump.step(dt);
        energy.drain(EccsPower.fePerTickFromWatts(pump.getElectricalDemandWatts()));
        double wanted=delivery==null?0:pump.getFlowKgPerS();
        deliveredFlowKgPerS=drawSuction(tank,wanted,dt)/dt;
        suctionShortfallKgPerS=Math.max(0,wanted-deliveredFlowKgPerS);
        if(delivery!=null) EccsNetwork.busFor(level,reactorPos).reportFeedwater(getBlockPos(),level.getGameTime(),deliveredFlowKgPerS,deliveredTemperatureC,0,false);
        assemblyConnections="Discharge: "+(delivery==null?"no connected reactor":"connected")
                +"; water: "+(tank==null?"suction buffer":"connected storage tank and suction buffer");
        setChanged();
    }

    // -----------------------------------------------------------------
    // The feed pump turbine's lube oil, bearings and steam admission (TURBINE-DRIVEN-PUMPS.md)
    // -----------------------------------------------------------------

    /** Seconds of full low-pressure admission the LP chest is kept at. */
    private static final double LP_CHEST_S = 0.15;
    /** The readings that raise a flag (the main turbine's): facts for a panel or a program, nothing acts on them. */
    public static final double ALARM_OIL_PSIG = dev.bwr.mod.power.TurbineAuxTrain.ALARM_OIL_PSIG, ALARM_BEARING_C = dev.bwr.mod.power.TurbineAuxTrain.ALARM_BEARING_C;

    /**
     * Whether the turbine's oil is piped (a Lube Oil Pipe on its supply or its drain connection). Not piped, it runs on the console it has
     * always had: no oil model, no bearing temperature, nothing new in its save. Decided by the pipework at the two flanges, so a shut valve
     * or a cut line starves a piped turbine and never puts it back on its own console.
     */
    private volatile boolean oilPiped;
    private volatile boolean oilSupplyPiped, oilDrainPiped, oilReturnFiltered, auxOilPumpRunning, shaftOilPumpRunning;
    private volatile double oilPsig, oilFilm = 1, oilFlow, oilC = TurbineAux.AMBIENT_C;
    private volatile double bearingC = TurbineAux.AMBIENT_C, bearingDamage;
    /** Low-pressure steam delivered by the hot reheat line and not yet used, kg; what each line gave last tick, kg/s; the LP line's pressure. */
    private double lpHoldKg;
    private volatile double lpSteamKgPerS, hpSteamKgPerS, lpPsia = Double.NaN, lpOpening;
    private BlockPos lpTurbinePos;
    private List<dev.bwr.mod.reactor.RpvSteamOutletBlockEntity> lpNozzles = List.of();
    private long admissionSurveyAt = Long.MIN_VALUE;
    private volatile boolean lpInletPiped, hpInletPiped;

    public boolean isOilPiped() { return oilPiped; }
    public boolean isOilSupplyPiped() { return oilSupplyPiped; }
    public boolean isOilDrainPiped() { return oilDrainPiped; }
    public boolean isOilReturnFiltered() { return oilReturnFiltered; }
    public boolean isAuxOilPumpRunning() { return auxOilPumpRunning; }
    public boolean isShaftOilPumpRunning() { return shaftOilPumpRunning; }
    /** Bearing oil header pressure, psig; NaN on a turbine whose oil is not piped (its own console is not modelled). */
    public double getOilPressurePsig() { return oilPiped ? oilPsig : Double.NaN; }
    public double getOilFilm() { return oilPiped ? oilFilm : Double.NaN; }
    public double getOilFlow() { return oilPiped ? oilFlow : Double.NaN; }
    public double getOilTemperatureC() { return oilPiped ? oilC : Double.NaN; }
    public double getBearingTemperatureC() { return oilPiped ? bearingC : Double.NaN; }
    /** Bearing damage, 0 to 1; at 1 the journals have wiped and the shaft is seized until the bearings are renewed (a Turbine Rebuild Kit). */
    public double getBearingDamage() { return bearingDamage; }
    public boolean isSeized() { return bearingDamage >= RftLube.SEIZED; }
    public boolean oilPressureAlarm() { return oilPiped && pump.getSpeedFraction() > 0.01 && oilPsig < ALARM_OIL_PSIG; }
    public boolean bearingAlarm() { return oilPiped && bearingC > ALARM_BEARING_C; }
    public double getLpSteamKgPerS() { return lpSteamKgPerS; }
    public double getHpSteamKgPerS() { return hpSteamKgPerS; }
    /** Pressure of the low-pressure admission line (the HP turbine's exhaust), psia; NaN with none piped. */
    public double getLpSteamPsia() { return lpPsia; }
    public boolean isLpSteamPiped() { return lpInletPiped; }
    public boolean isHpSteamPiped() { return hpInletPiped; }
    /** Which oil pump carries the bearings: "console" (not piped), "none", "aux", "shaft" or "both". */
    public String oilPumpWord() {
        if (!oilPiped) return "console";
        return auxOilPumpRunning ? (shaftOilPumpRunning ? "both" : "aux") : shaftOilPumpRunning ? "shaft" : "none";
    }

    // ---- exhaust into the feedwater heater cascade (TURBINE-DRIVEN-PUMPS.md, Exhaust; FEEDWATER-HEATING.md): mass and enthalpy only

    /** The most exhaust waiting to leave by a cascade line, kg: a tenth of a second of the largest flow. Full, the turbine gets no more steam. */
    private static final double EXHAUST_HOLD_KG = 5;
    private dev.bwr.mod.heating.HeatingPlumbing.DrainRoute exhaustRoute = dev.bwr.mod.heating.HeatingPlumbing.DrainRoute.UNPIPED;
    private double exhaustHoldKg, exhaustHoldKJ;
    private volatile double exhaustKJPerKg, exhaustToHeaterKgPerS, exhaustToCondenserKgPerS, exhaustShellC = Double.NaN;
    private volatile boolean exhaustToCascade, exhaustRejected, exhaustBlocked;
    private volatile String exhaustHeaterName = "";

    /** The exhaust's temperature: saturation at the exhaust pressure (the exhaust of a condensing turbine is wet steam), C. */
    public static double exhaustTemperatureC() { return Saturation.temperatureCelsiusFromPsia(FeedwaterDesign.DRIVE_EXHAUST_PSIA); }
    /** The exhaust leaves by a line into the heater cascade or onto a condenser's shell (not by the receiver it has always had). */
    public boolean isExhaustToCascade() { return exhaustToCascade; }
    /** The heater the exhaust line leads to did not take the exhaust last tick (its shell is hotter than the exhaust): it went on to the condenser. */
    public boolean isExhaustRejected() { return exhaustRejected; }
    /** The exhaust had nowhere to go last tick (a heater that does not take it and no condenser at the end of its cascade): the turbine is held back. */
    public boolean isExhaustBlocked() { return exhaustBlocked; }
    public double getExhaustToHeaterKgPerS() { return exhaustToHeaterKgPerS; }
    public double getExhaustToCondenserKgPerS() { return exhaustToCondenserKgPerS; }
    public double getExhaustEnthalpyKJPerKg() { return exhaustKJPerKg; }
    /** Saturation temperature of the shell of the heater the exhaust line leads to, C; NaN with none. */
    public double getExhaustHeaterShellC() { return exhaustShellC; }
    /** Exhaust waiting in the cascade line, kg (it is never thrown away). */
    public double getExhaustHoldKg() { return exhaustHoldKg; }

    /**
     * Send this tick's exhaust down the cascade line. A heater takes it only when the exhaust is hotter than the saturation temperature of
     * its shell (it could not give heat to a hotter shell); otherwise the heater is passed by and the exhaust goes to the condenser its
     * cascade ends at. A line straight onto a condenser's shell goes into the hotwell. What nothing takes stays in the line, and a full
     * line holds the turbine back: no mass is lost.
     */
    private void exhaustToCascade(Level level, double kg) {
        exhaustToHeaterKgPerS = exhaustToCondenserKgPerS = 0;
        exhaustRejected = false;
        exhaustShellC = Double.NaN;
        if (kg > 0) { exhaustHoldKg += kg; exhaustHoldKJ += kg * exhaustKJPerKg; }
        if (!exhaustToCascade) { exhaustBlocked = exhaustHoldKg > 0; return; }
        dev.bwr.mod.condenser.CondenserBlockEntity condenser = null;
        if (exhaustRoute.heater()) {
            if (!(dev.bwr.mod.world.LoadedWorld.blockEntity(level, exhaustRoute.target()) instanceof dev.bwr.mod.heating.FeedwaterHeaterBlockEntity heater)) { exhaustBlocked = exhaustHoldKg > 0; return; }
            exhaustHeaterName = heater.nameForDrain().getString();
            double shellPsia = heater.shellPsia();
            exhaustShellC = shellPsia > 0 ? Saturation.temperatureCelsiusFromPsia(shellPsia) : Double.NaN;
            if (!(shellPsia > 0) || exhaustTemperatureC() > exhaustShellC) {
                if (exhaustHoldKg > 0) {
                    heater.acceptDrain(exhaustHoldKg, exhaustHoldKJ, null);
                    exhaustToHeaterKgPerS = exhaustHoldKg * 20;
                    exhaustHoldKg = exhaustHoldKJ = 0;
                }
                exhaustBlocked = false;
                return;
            }
            exhaustRejected = true;
            condenser = heater.cascadeEnd(level);
        } else if (dev.bwr.mod.world.LoadedWorld.blockEntity(level, exhaustRoute.target()) instanceof dev.bwr.mod.condenser.CondenserBlockEntity c && c.ready()) {
            condenser = c;
        }
        if (exhaustHoldKg > 0 && condenser != null) {
            double taken = dev.bwr.mod.heating.HeatingEquipmentBlockEntity.sendToCondenser(condenser, exhaustHoldKg, exhaustHoldKJ);
            if (taken > 0) {
                exhaustHoldKJ *= Math.max(0, 1 - taken / exhaustHoldKg);
                exhaustHoldKg = Math.max(0, exhaustHoldKg - taken);
                if (exhaustHoldKg < 1e-9) exhaustHoldKg = exhaustHoldKJ = 0;
                exhaustToCondenserKgPerS = taken * 20;
            }
        }
        exhaustBlocked = exhaustHoldKg > EXHAUST_HOLD_KG - 1e-9;
    }

    /** New bearings (a Turbine Rebuild Kit on a stopped turbine). Returns whether there was anything to renew. */
    public boolean renewBearings() {
        if (!(bearingDamage > 0)) return false;
        bearingDamage = 0;
        bearingC = TurbineAux.AMBIENT_C;
        setChanged();
        return true;
    }

    /** Test and tooling hook: the bearing state. */
    public void setBearingState(double temperatureC, double damage) {
        bearingC = temperatureC; bearingDamage = Math.max(0, damage); setChanged();
    }

    private static boolean lineOn(Level level, BlockPos cell, net.minecraft.core.Direction face) {
        if (cell == null || face == null) return false;
        var s = dev.bwr.mod.world.LoadedWorld.state(level, cell.relative(face));
        return s != null && OilLineNetwork.acceptsLineOn(s, face.getOpposite());
    }

    /**
     * One tick of the oil system and the bearings. The oil comes through the supply connection from the auxiliary oil pumps its line
     * reaches (each on a Main Oil Tank's suction outlet); the turbine's own shaft-driven pump draws through the same line and the same
     * pumps' casings, so it needs the line open and a tank with oil but not a pump running. It goes back through the drain connection,
     * which must lead to the return inlet of a tank the oil came from: with no way back the bearings get none. The bearing laws are the main
     * turbine's ({@link RftLube}); the oil is at the tank's temperature (the console's own cooler takes the bearing heat).
     */
    private void stepLube(Level level, PumpAssemblyBlock assembly, BlockState state, long now, double dt) {
        var supplyCell = assembly.oilPortPosition(getBlockPos(), state, OilLineNetwork.Role.RFT_SUPPLY);
        var supplyFace = assembly.oilPortFace(state, OilLineNetwork.Role.RFT_SUPPLY);
        var drainCell = assembly.oilPortPosition(getBlockPos(), state, OilLineNetwork.Role.RFT_DRAIN);
        var drainFace = assembly.oilPortFace(state, OilLineNetwork.Role.RFT_DRAIN);
        boolean piped = lineOn(level, supplyCell, supplyFace) || lineOn(level, drainCell, drainFace);
        if (!piped) {
            if (oilPiped) { oilPiped = oilSupplyPiped = oilDrainPiped = oilReturnFiltered = auxOilPumpRunning = shaftOilPumpRunning = false; bearingC = TurbineAux.AMBIENT_C; }
            return;
        }
        oilPiped = true;
        var supply = OilLineNetwork.survey(level, supplyCell, supplyFace);
        var drain = OilLineNetwork.survey(level, drainCell, drainFace);
        oilSupplyPiped = supply.joins(OilLineNetwork.Role.RFT_PUMP_DISCHARGE);
        oilDrainPiped = drain.joins(OilLineNetwork.Role.TANK_RETURN);
        double speed = pump.getSpeedFraction();
        double auxFlow = 0, suction = 0, oilSum = 0;
        int tanks = 0;
        boolean aux = false, filtered = !drain.filters.isEmpty();
        for (var e : supply.live) {
            if (e.role() != OilLineNetwork.Role.RFT_PUMP_DISCHARGE
                    || !(dev.bwr.mod.world.LoadedWorld.blockEntity(level, e.pos()) instanceof dev.bwr.mod.power.TurbineAuxBlockEntity skid) || skid.isRemoved()
                    || skid.kind() != dev.bwr.mod.power.TurbineAuxBlock.Kind.RFT_OIL_PUMP) continue;
            boolean ran = skid.rftPumpStep(now);
            // Oil out by the supply, back by the drain: only the tanks the drain leads back to count.
            double s = 0;
            int n = 0;
            double through = supply.opening(e);   // the supply run's valves (a Lube Oil Valve part open passes its step over 11)
            for (var t : skid.rftTanks(true)) {
                double back = drain.opening(OilLineNetwork.Role.TANK_RETURN, t.getBlockPos());
                if (back <= 0) continue;
                // The loop through this tank: the tightest valve of the pump's suction run, the supply run and the drain run.
                s += TurbineAux.suction(t.oilLitres()) * Math.min(through, Math.min(back, skid.rftSuctionOpening(t)));
                oilSum += t.oilC();
                tanks++;
                n++;
                filtered |= t.oilFilter() != null;
            }
            if (n == 0) continue;
            s /= n;
            suction = Math.max(suction, s);
            if (ran && s > 0) { aux = true; auxFlow += RftLube.AUX_PUMP_FLOW * s; }
        }
        double shaftFlow = RftLube.shaftPumpFlow(speed) * suction;
        double flow = auxFlow + shaftFlow;
        oilFlow = flow;
        oilPsig = RftLube.psig(flow);
        oilFilm = RftLube.film(flow, speed);
        oilC = tanks == 0 ? TurbineAux.AMBIENT_C : oilSum / tanks;
        auxOilPumpRunning = aux;
        shaftOilPumpRunning = shaftFlow >= RftLube.SHAFT_PUMP_RUNNING_FLOW;
        oilReturnFiltered = oilDrainPiped && filtered;
        bearingC = RftLube.bearingStepC(bearingC, oilFilm, oilC, speed, dt);
        if (bearingDamage < RftLube.SEIZED) bearingDamage = Math.min(RftLube.SEIZED, bearingDamage + RftLube.damage(bearingC, dt));
    }

    /** Once a second: the wail of a bearing run dry while the shaft turns, and its smoke (the main turbine's sounds and laws). Effects only. */
    private void lubeEffects(Level level, long now) {
        if (!oilPiped || !(level instanceof net.minecraft.server.level.ServerLevel server)) return;
        var p = getBlockPos();
        dev.bwr.mod.power.TurbineSounds.bearing(server, new net.minecraft.world.phys.Vec3(p.getX() + 0.5, p.getY() + 1.4, p.getZ() + 0.5),
                bearingC, bearingDamage, RftLube.equivalentRpm(pump.getSpeedFraction()), now);
    }

    /** Where the two admission flanges lead, looked at once a second (a valve moved shows within that): the HP turbine whose exhaust (the hot reheat line, through an MSR or not) a line reaches, and main steam on the second flange. */
    private void surveyAdmission(Level level, PumpAssemblyBlock assembly, BlockState state, long now) {
        if (admissionSurveyAt != Long.MIN_VALUE && now - admissionSurveyAt < 20 && now >= admissionSurveyAt) return;
        admissionSurveyAt = now;
        BlockPos found = null;
        double opening = 0;
        var nozzles = new ArrayList<dev.bwr.mod.reactor.RpvSteamOutletBlockEntity>();
        boolean lpPiped = false, hpPiped = false;
        for (var role : new AssemblyPort[] {AssemblyPort.STEAM_INLET_LP, AssemblyPort.STEAM_INLET}) {
            if (!assembly.hasPort(state, role)) continue;
            var ends = dev.bwr.mod.heating.HeatingPlumbing.ends(level, assembly.portPosition(getBlockPos(), state, role), assembly.portFace(state, role), true, null);
            for (var e : ends) {
                if (e.state().getBlock() instanceof dev.bwr.mod.power.PowerModuleBlock b && b.highPressure() && b.portAt(e.state(), e.face()) == AssemblyPort.STEAM_EXHAUST
                        && b.controller(level, e.pos(), e.state()) instanceof dev.bwr.mod.power.PowerModuleBlockEntity hp && b.complete(level, hp.getBlockPos(), e.state())) {
                    lpPiped = true;
                    if (found == null || e.opening() > opening) { found = hp.getBlockPos(); opening = e.opening(); }
                } else if (dev.bwr.mod.world.LoadedWorld.blockEntity(level, e.pos()) instanceof dev.bwr.mod.reactor.RpvSteamOutletBlockEntity n && n.isPartOfFormedReactor() && n.getPosition() > 0) {
                    hpPiped = true;
                    if (role == AssemblyPort.STEAM_INLET_LP && !nozzles.contains(n)) nozzles.add(n);
                }
            }
        }
        if (lpTurbinePos != null && !lpTurbinePos.equals(found) && dev.bwr.mod.world.LoadedWorld.blockEntity(level, lpTurbinePos) instanceof dev.bwr.mod.power.PowerModuleBlockEntity old)
            old.dropExtraction(getBlockPos());
        lpTurbinePos = found;
        lpOpening = found == null ? 0 : Math.max(0, Math.min(1, opening));
        lpNozzles = List.copyOf(nozzles);
        lpInletPiped = lpPiped;
        hpInletPiped = hpPiped;
        exhaustRoute = assembly.hasPort(state, AssemblyPort.STEAM_EXHAUST)
                ? dev.bwr.mod.heating.HeatingPlumbing.drainRoute(level, assembly.portPosition(getBlockPos(), state, AssemblyPort.STEAM_EXHAUST), assembly.portFace(state, AssemblyPort.STEAM_EXHAUST), getBlockPos())
                : dev.bwr.mod.heating.HeatingPlumbing.DrainRoute.UNPIPED;
    }

    private dev.bwr.mod.power.PowerModuleBlockEntity lpSource(Level level) {
        return lpTurbinePos != null && dev.bwr.mod.world.LoadedWorld.blockEntity(level, lpTurbinePos) instanceof dev.bwr.mod.power.PowerModuleBlockEntity hp && !hp.isRemoved() ? hp : null;
    }

    @Override public void setRemoved() {
        if(level!=null && !level.isClientSide() && reactorPos!=null) EccsNetwork.withdraw(level,reactorPos,getBlockPos());
        if(level!=null && !level.isClientSide()) { var lp=lpSource(level); if(lp!=null) lp.dropExtraction(getBlockPos()); }
        super.setRemoved();
    }

    /** Water the pump could take this tick from every source it has, kg. */
    private double availableSuctionKg(CondensateStorageTankBlockEntity tankBe) {
        double own = Math.max(0.0, suction.getFluidAmount() - pendingBufferDrawKg);
        double tank = tankBe != null ? tankBe.storedKg() : 0.0;
        return own + tank;
    }

    /**
     * Take water for the suction: the pump's own buffer first, then a condensate
     * storage tank if one is bound.
     *
     * <p>Own buffer first on purpose. It is the pipe from the condenser, it
     * refills continuously while the plant is running, and draining it before
     * the tank means the finite, deliberately-scarce CST inventory is only spent
     * when the return has actually failed — which is the state a player wants to
     * be able to see in the tank level rather than have quietly papered over.
     *
     * @return kilograms actually supplied, less than asked for once the sources
     *         are running out
     */
    private double drawSuction(CondensateStorageTankBlockEntity tankBe, double kgPerS, double dt) {
        if (!(kgPerS > 0.0)) {
            return 0.0;
        }
        double bufferH=dev.bwr.mod.water.ThermalWater.enthalpy(suction.getFluid(),32);
        double tankH=tankBe==null?bufferH:dev.bwr.mod.water.ThermalWater.enthalpy(tankBe.tank().getFluid(),32);
        double wantedKg = kgPerS * dt;

        // The buffer counts in whole millibuckets and a tick's draw is usually
        // not a whole number of them, so the remainder is carried rather than
        // rounded away. See pendingBufferDrawKg: flooring here delivers nothing
        // at all below 20 kg/s.
        double bufferAvailable = suction.getFluidAmount() - pendingBufferDrawKg;
        double fromBuffer = Math.max(0.0, Math.min(wantedKg, bufferAvailable));
        if (fromBuffer > 0.0) {
            pendingBufferDrawKg += fromBuffer;
            int whole = (int) Math.floor(pendingBufferDrawKg);
            if (whole > 0) {
                FluidStack drained = suction.drain(whole, IFluidHandler.FluidAction.EXECUTE);
                // Anything the buffer could not honour stays on the books, so the
                // next call sees less than it thinks it has. That under-delivers
                // by strictly less than a kilogram and repays itself as soon as
                // the condensate return refills — the conservative direction.
                pendingBufferDrawKg -= drained.getAmount();
            }
        }

        double remaining = wantedKg - fromBuffer;
        double fromTank = (remaining > 0.0 && tankBe != null) ? tankBe.drawKg(remaining) : 0.0;
        if(fromBuffer+fromTank>0)deliveredTemperatureC=dev.bwr.core.thermal.WaterInventory.temperature((fromBuffer*bufferH+fromTank*tankH)/(fromBuffer+fromTank));
        pump.setSuctionTemperatureC(deliveredTemperatureC);
        return fromBuffer + fromTank;
    }

    // -----------------------------------------------------------------
    // Binding
    // -----------------------------------------------------------------

    public void markBindingDirty() {
        bindingDirty = true;
    }

    /**
     * Re-find the reactor and the condensate storage tank, but not often.
     *
     * <p>Two intervals, for the reason the ECCS machines have two: a 49-cube
     * scan on every redstone edge would be tens of thousands of block reads a
     * tick for a pump whose neighbours merely blinked, while never rescanning at
     * all leaves a pump bound to a tank that was broken and rebuilt one block
     * over, drawing from a position with nothing in it and reporting that it is
     * running the whole time.
     */
    private void maybeRebind(Level level) {
        if (ticksSinceRebind < Integer.MAX_VALUE) {
            ticksSinceRebind++;
        }
        boolean reactorMissing = reactorPos == null
                || !(dev.bwr.mod.world.LoadedWorld.blockEntity(level, reactorPos) instanceof ReactorControllerBlockEntity);
        int interval = (bindingDirty || reactorMissing)
                ? REBIND_INTERVAL_TICKS : BOUND_REBIND_INTERVAL_TICKS;
        if (ticksSinceRebind < interval) {
            return;
        }
        ticksSinceRebind = 0;
        bindingDirty = false;

        BlockPos here = getBlockPos();
        BlockPos[] found = new BlockPos[2];
        // Section by section (see BlockScan), not 117,649 block reads.
        dev.bwr.mod.world.BlockScan.scan(level,
                here.offset(-SEARCH_RADIUS, -SEARCH_RADIUS, -SEARCH_RADIUS),
                here.offset(SEARCH_RADIUS, SEARCH_RADIUS, SEARCH_RADIUS),
                s -> s.is(BwrBlocks.REACTOR_CONTROLLER.get()) || s.is(BwrBlocks.CONDENSATE_STORAGE_TANK.get()),
                (p, s) -> {
                    if (found[0] == null && s.is(BwrBlocks.REACTOR_CONTROLLER.get())) {
                        found[0] = p.immutable();
                    } else if (found[1] == null && s.is(BwrBlocks.CONDENSATE_STORAGE_TANK.get())) {
                        found[1] = p.immutable();
                    }
                    return found[0] == null || found[1] == null;
                });
        BlockPos foundReactor = found[0];
        BlockPos foundTank = found[1];
        // A reactor that is merely out of a loaded chunk has not gone away, so
        // an unsuccessful scan only clears a binding it actually replaced.
        if (foundReactor != null) {
            reactorPos = foundReactor;
        }
        tankPos = foundTank != null ? foundTank : tankPos;
    }

    private ReactorControllerBlockEntity reactor(Level level) {
        if (reactorPos == null) {
            return null;
        }
        return dev.bwr.mod.world.LoadedWorld.blockEntity(level, reactorPos) instanceof ReactorControllerBlockEntity c ? c : null;
    }

    private CondensateStorageTankBlockEntity tank(Level level) {
        if (tankPos == null) {
            return null;
        }
        return dev.bwr.mod.world.LoadedWorld.blockEntity(level, tankPos) instanceof CondensateStorageTankBlockEntity t
                ? t : null;
    }

    /**
     * Drop this pump's contribution the moment the block stops existing, rather
     * than waiting for it to go stale. Losing a feed pump should show up in
     * vessel level on the next tick, not three ticks later.
     */
    public void detach() {
        if (level != null && reactorPos != null) {
            EccsNetwork.withdraw(level, reactorPos, getBlockPos());
        }
    }

    // -----------------------------------------------------------------
    // Commands. Every one of these is an actuator and none of them is a decision
    // -----------------------------------------------------------------

    public void setRunning(boolean running) {
        pump.setRunning(running);
        setChanged();
    }

    public boolean isRunning() {
        return pump.isRunning();
    }

    /**
     * Commanded flow, as a fraction of this pump's rated capacity. This is the
     * throttle: the player's level control program writes it, and the pump
     * delivers what the curve and the drive allow against the pressure it is
     * actually pushing into, which is generally less.
     */
    public void setFlowDemandFraction(double fraction) {
        pump.setFlowDemandFraction(fraction);
        setChanged();
    }

    public double getFlowDemandFraction() {
        return pump.getFlowDemandFraction();
    }

    public boolean isComputerControlled() {
        return computerControlled;
    }

    public void setComputerControlled(boolean computerControlled) {
        this.computerControlled = computerControlled;
            if (computerControlled) panelControlled = false;
        setChanged();
    }

    // -----------------------------------------------------------------
    // Measurements
    // -----------------------------------------------------------------

    public FeedwaterDesign design() {
        return design;
    }

    public EccsPump pump() {
        return pump;
    }

    public MachineEnergy energy() {
        return energy;
    }

    /** The suction buffer, for the fluid capability and for pipes. */
    public FluidTank suction() {
        return suction;
    }

    /** Water this pump actually put into the vessel, kg/s. */
    public double getDeliveredFlowKgPerS() {
        return deliveredFlowKgPerS;
    }

    /**
     * How much of what the pump developed could not be supplied, kg/s. A
     * measurement of the condensate return against the demand, not a permissive:
     * nothing throttles the pump on its behalf.
     */
    public double getSuctionShortfallKgPerS() {
        return suctionShortfallKgPerS;
    }

    /** Steam the turbine drive is taking out of the vessel, kg/s. Zero on a motor. */
    public double getSteamDrawKgPerS() {
        return steamDrawKgPerS;
    }

    /** Water in the pump's own suction buffer, kg. */
    public double getSuctionBufferKg() {
        return suction.getFluidAmount();
    }

    /** True when this pump has a live reactor controller to deliver into. */
    public boolean isAttached() {
        if (reactorPos == null) {
            return false;
        }
        if (level == null || !level.isLoaded(reactorPos)) {
            // Out of a loaded chunk is not the same as gone, the same
            // distinction the rebind draws before it drops a binding.
            return true;
        }
        return level.getBlockEntity(reactorPos) instanceof ReactorControllerBlockEntity;
    }

    public BlockPos getReactorPos() {
        return reactorPos;
    }

    /** Actual delivered water temperature; pumps do not imply a feedwater heater. */
    public double getIndicatedFeedwaterTemperatureC() { return deliveredTemperatureC; }

    public List<String> statusLines() {
        List<String> out = new ArrayList<>();
        if(getBlockState().getBlock() instanceof PumpAssemblyBlock b && b.isFull(getBlockState())) out.add(assemblyConnections);
        out.add(String.format(Locale.ROOT, "%s: %s, demand %.0f%%, delivering %.1f kg/s of %.0f rated",
                design.displayName(), pump.isRunning() ? "running" : "stopped",
                pump.getFlowDemandFraction() * 100.0, deliveredFlowKgPerS,
                design.ratedFlowKgPerS()));
        out.add(String.format(Locale.ROOT, "Shaft %.0f%%, developing %.0f psi against %.0f psi",
                pump.getSpeedFraction() * 100.0, pump.getDevelopedHeadPsi(),
                pump.differentialPressurePsi()));
        if (design.drive() == PumpDesign.Drive.STEAM_TURBINE) {
            out.add(String.format(Locale.ROOT, "Drive steam %.2f kg/s, exhausting to the condenser",
                    steamDrawKgPerS));
            if (exhaustToCascade || exhaustHoldKg > 0) out.add(String.format(Locale.ROOT, "Exhaust %.0f C, %.0f kJ/kg: %s", exhaustTemperatureC(), exhaustKJPerKg,
                    exhaustBlocked ? "NOWHERE TO GO (" + (exhaustRejected ? exhaustHeaterName + " is hotter and its cascade reaches no condenser" : "line not connected") + "), turbine held back"
                    : exhaustRejected ? String.format(Locale.ROOT, "NOT TAKEN by %s (shell %.0f C): %.2f kg/s on to the condenser", exhaustHeaterName, exhaustShellC, exhaustToCondenserKgPerS)
                    : exhaustRoute.heater() ? String.format(Locale.ROOT, "%.2f kg/s into %s", exhaustToHeaterKgPerS, exhaustHeaterName)
                    : String.format(Locale.ROOT, "%.2f kg/s onto the condenser shell", exhaustToCondenserKgPerS)));
            if (lpInletPiped) out.add(String.format(Locale.ROOT, "Admission: low-pressure %.2f kg/s at %.0f psia, main steam %.2f kg/s%s",
                    lpSteamKgPerS, Double.isNaN(lpPsia) ? 0 : lpPsia, hpSteamKgPerS, hpInletPiped ? "" : " (no main steam line)"));
            if (oilPiped) {
                out.add(String.format(Locale.ROOT, "Lube oil %.1f psig, film %.0f%%, oil %.0f C; pump: %s; supply %s, drain %s%s",
                        oilPsig, oilFilm * 100, oilC, oilPumpWord(), oilSupplyPiped ? "piped" : "NOT PIPED to an auxiliary oil pump",
                        oilDrainPiped ? "piped" : "NOT PIPED to a tank return", oilDrainPiped ? (oilReturnFiltered ? " (filtered)" : " (no filter on the return)") : ""));
                out.add(String.format(Locale.ROOT, "Bearings %.0f C%s, damage %.1f%%%s", bearingC, bearingAlarm() ? " HIGH" : "", bearingDamage * 100, isSeized() ? ": SEIZED, renew the bearings (Turbine Rebuild Kit)" : ""));
            } else if (bearingDamage > 0) {
                out.add(String.format(Locale.ROOT, "Bearing damage %.1f%%%s", bearingDamage * 100, isSeized() ? ": SEIZED, renew the bearings (Turbine Rebuild Kit)" : ""));
            } else if (getBlockState().getBlock() instanceof PumpAssemblyBlock b && !b.oilPorts(getBlockState()).isEmpty()) {
                out.add("Lube oil: its own console (no Lube Oil Pipe on the oil connections)");
            }
        } else {
            out.add(String.format(Locale.ROOT, "Motor buffer %,d / %,d FE, %,d FE/t at full load",
                    energy.getEnergyStored(), energy.getMaxEnergyStored(),
                    EccsPower.fePerTickFromWatts(design.motorRatingWatts())));
        }
        out.add(String.format(Locale.ROOT, "Suction buffer %,.0f / %d kg%s",
                getSuctionBufferKg(), SUCTION_BUFFER_MB,
                tankPos != null ? ", condensate storage tank behind it" : ", no storage tank found"));
        if (suctionShortfallKgPerS > 0.01) {
            out.add(String.format(Locale.ROOT,
                    "Short of suction by %.1f kg/s — the condensate return is not keeping up.",
                    suctionShortfallKgPerS));
        }
        if (pump.isAboveShutoffHead()) {
            out.add("Vessel pressure is above this pump's shutoff head. No water is entering.");
        }
        if (!isAttached()) {
            out.add(getBlockState().getBlock() instanceof PumpAssemblyBlock b && b.isFull(getBlockState())
                    ? "No formed reactor connected to the water discharge port."
                    : "No reactor controller within " + SEARCH_RADIUS + " blocks. Delivering nothing.");
        }
        return out;
    }

    // -----------------------------------------------------------------
    // Persistence
    // -----------------------------------------------------------------

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        // The pump's own state includes the shaft speed, so a pump unloaded
        // mid-coastdown resumes mid-coastdown rather than restarting from rest.
        ReactorStateNbt.putDoubles(tag, "Pump", pump.toArray());
        tag.putBoolean("ComputerControlled", computerControlled);
        tag.putBoolean("PanelControlled", panelControlled);
        tag.putInt("Energy", energy.getEnergyStored());
        tag.put("Suction", suction.writeToNBT(registries, new CompoundTag()));
        // A real debt against the buffer, so forgiving it on reload would create
        // water. Same reasoning as the condensate storage tank's PendingDraw.
        tag.putDouble("PendingDraw", pendingBufferDrawKg);
        // Feed pump turbine lube oil and steam admission: each key only when it is not its default, so a turbine never piped saves nothing new.
        if (oilPiped && Math.abs(bearingC - TurbineAux.AMBIENT_C) > 1e-9) tag.putDouble("BearingC", bearingC);
        if (bearingDamage > 0) tag.putDouble("BearingDamage", bearingDamage);
        if (lpHoldKg > 0) tag.putDouble("LpSteamKg", lpHoldKg);
        if (exhaustHoldKg > 0) { tag.putDouble("ExhaustHoldKg", exhaustHoldKg); tag.putDouble("ExhaustHoldKJ", exhaustHoldKJ); }
        if (reactorPos != null) {
            tag.putLong("Reactor", reactorPos.asLong());
        }
        if (tankPos != null) {
            tag.putLong("Tank", tankPos.asLong());
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("Pump")) {
            pump.fromArray(ReactorStateNbt.getDoubles(tag, "Pump"));
        }
        computerControlled = tag.getBoolean("ComputerControlled");
        panelControlled = !computerControlled && tag.getBoolean("PanelControlled");
        energy.setStored(tag.getInt("Energy"));
        if (tag.contains("Suction")) {
            suction.readFromNBT(registries, tag.getCompound("Suction"));
        }
        double pending = tag.getDouble("PendingDraw");
        pendingBufferDrawKg = Double.isFinite(pending) ? Math.max(0.0, pending) : 0.0;
        reactorPos = tag.contains("Reactor") ? BlockPos.of(tag.getLong("Reactor")) : null;
        tankPos = tag.contains("Tank") ? BlockPos.of(tag.getLong("Tank")) : null;
        bindingDirty = true;
        double b = tag.contains("BearingC") ? tag.getDouble("BearingC") : TurbineAux.AMBIENT_C;
        bearingC = Double.isFinite(b) ? Math.max(-50, Math.min(600, b)) : TurbineAux.AMBIENT_C;
        oilPiped = tag.contains("BearingC");
        double d = tag.getDouble("BearingDamage");
        bearingDamage = Double.isFinite(d) ? Math.max(0, Math.min(RftLube.SEIZED, d)) : 0;
        double hold = tag.getDouble("LpSteamKg");
        lpHoldKg = Double.isFinite(hold) ? Math.max(0, Math.min(100, hold)) : 0;
        admissionSurveyAt = Long.MIN_VALUE;
        double ek = tag.getDouble("ExhaustHoldKg"), ej = tag.getDouble("ExhaustHoldKJ");
        exhaustHoldKg = Double.isFinite(ek) ? Math.max(0, Math.min(100, ek)) : 0;
        exhaustHoldKJ = exhaustHoldKg > 0 && Double.isFinite(ej) ? Math.max(0, ej) : 0;
    }
}
