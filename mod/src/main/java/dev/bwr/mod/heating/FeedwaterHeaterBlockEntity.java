package dev.bwr.mod.heating;

import dev.bwr.core.feedwater.FeedwaterDesign;
import dev.bwr.core.feedwater.FeedwaterHeaterString;
import dev.bwr.mod.eccs.EccsNetwork;
import dev.bwr.mod.power.PowerModuleBlockEntity;
import dev.bwr.mod.reactor.ReactorControllerBlockEntity;
import dev.bwr.mod.registry.BwrBlockEntities;
import dev.bwr.mod.world.LoadedWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashSet;

/**
 * A closed feedwater heater (low pressure or high pressure, by its block). Once any heater stands on a reactor's feed path the plant
 * uses the real heater string ({@link FeedwaterHeaterString}) instead of the implicit heating: this heater tells the reactor's bus
 * where it stands, whether it is in service and how much of its extraction steam it is getting, and the bus works out what the string
 * does. Each tick the heater asks the HP turbine it is piped to for its extraction steam (steam the turbine then does not make power
 * with), keeps the condensed steam, and sends it on: to the condenser make-up flange its drain is piped to, or down to the next lower
 * heater of the string, which is the cascade.
 */
public class FeedwaterHeaterBlockEntity extends HeatingEquipmentBlockEntity {
    private BlockPos reactorPos, hpPos;
    private int rank;
    private boolean fwConnected;
    /** Steam wanted and steam delivered, decayed together so their ratio rides out the tick-to-tick order of the turbine and this machine. */
    private double wantedAcc, grantedAcc, wantedTick;
    // readouts of the last tick
    private double inletC, outletC, ttdC, dcaC, shellPsia, extractionKgPerS, supply = 1, drainKgPerS;
    private String problem = "";
    private boolean staged;

    public FeedwaterHeaterBlockEntity(BlockPos p, BlockState s) { super(BwrBlockEntities.FEEDWATER_HEATER.get(), p, s); }

    public FeedwaterHeaterString.Kind kind() {
        return ((FeedwaterHeaterBlock) getBlockState().getBlock()).kind();
    }

    public double inletC() { return inletC; }
    public double outletC() { return outletC; }
    public double ttdC() { return ttdC; }
    public double dcaC() { return dcaC; }
    public double shellPsia() { return shellPsia; }
    public double extractionKgPerS() { return extractionKgPerS; }
    public double steamSupply() { return supply; }
    public double drainKgPerS() { return drainKgPerS; }
    public boolean feedwaterConnected() { return fwConnected; }
    public boolean steamConnected() { return hpPos != null; }
    public BlockPos reactor() { return reactorPos; }
    /** Shell level as a fraction: 0.5 is the normal band, 1.0 a drain with nowhere to go, 0 when the heater is not working. */
    public double level() {
        if (!inService || !staged || extractionKgPerS <= 0) return 0;
        return drainBlocked ? 1.0 : 0.5;
    }
    private boolean drainBlocked;
    public String problem() { return problem; }

    private void survey(Level l, BlockPos p, BlockState s) {
        var m = machine();
        var in = m.spot(p, s, HeatingEquipmentBlock.FW_IN);
        var out = m.spot(p, s, HeatingEquipmentBlock.FW_OUT);
        var steam = m.spot(p, s, HeatingEquipmentBlock.STEAM);
        var inEnds = HeatingPlumbing.ends(l, in.pos(), in.face(), false, p);
        var outEnds = HeatingPlumbing.ends(l, out.pos(), out.face(), false, p);
        var all = new java.util.ArrayList<>(outEnds);
        all.addAll(inEnds);
        var reactor = HeatingPlumbing.reactor(l, all);
        reactorPos = reactor == null ? null : reactor.getBlockPos();
        fwConnected = !inEnds.isEmpty() || !outEnds.isEmpty();
        // The heaters downstream on this heater's water path make it a colder one: the string orders itself by the pipes.
        var downstream = new HashSet<BlockPos>();
        for (var e : outEnds)
            if (e.state().getBlock() == s.getBlock() && m.controller(l, e.pos(), e.state()) instanceof FeedwaterHeaterBlockEntity other && other != this) downstream.add(other.getBlockPos());
        rank = downstream.size();
        var steamEnds = HeatingPlumbing.ends(l, steam.pos(), steam.face(), true, p);
        var hp = HeatingPlumbing.hpTurbine(l, steamEnds);
        hpPos = hp == null ? null : hp.getBlockPos();
        surveyDrain(l, p, s, HeatingEquipmentBlock.DRAIN_OUT);
    }

    @Override public void serverTick(Level l, BlockPos p, BlockState s) {
        long t = l.getGameTime();
        if (dueForSurvey(t)) { survey(l, p, s); surveyAt = t; }
        var reactor = reactorPos == null ? null : LoadedWorld.blockEntity(l, reactorPos) instanceof ReactorControllerBlockEntity r && r.isFormed() ? r : null;
        PowerModuleBlockEntity hp = hpPos == null ? null : LoadedWorld.blockEntity(l, hpPos) instanceof PowerModuleBlockEntity m ? m : null;
        // Condensed steam is kept whatever else is true of the machine.
        double granted = hp == null ? 0 : hp.collectExtraction(p);
        drainHoldKg += granted;
        wantedAcc = wantedAcc * .9 + wantedTick;
        grantedAcc = grantedAcc * .9 + granted;
        wantedTick = 0;
        if (reactor == null) {
            staged = false;
            problem = "no_reactor";
            zero();
            sendDrain(l, p, s, null, null);
            return;
        }
        if (hp != null && inService) supply = wantedAcc > 1e-9 ? Math.min(1, Math.max(0, grantedAcc / wantedAcc)) : supply;
        else supply = inService ? 0 : 1;
        var bus = EccsNetwork.busFor(l, reactorPos);
        double load = hp == null ? 0 : Math.max(0, hp.flowKgPerS / FeedwaterDesign.RATED_FEEDWATER_FLOW_KG_PER_S);
        bus.reportHeater(p, t, kind(), rank, inService, supply, load, condenserPos != null);
        var result = bus.heaterResult(p);
        staged = result != null;
        if (result == null) {
            problem = bus.heaterCount() > FeedwaterHeaterString.STAGES ? "no_stage" : "";
            zero();
            sendDrain(l, p, s, bus, null);
            return;
        }
        inletC = result.inletC();
        outletC = result.outletC();
        ttdC = result.ttdC();
        dcaC = result.dcaC();
        shellPsia = result.shellPsia();
        extractionKgPerS = result.extractionKgPerS();
        problem = !inService ? "out_of_service" : hp == null ? "no_steam" : "";
        if (inService && hp != null && result.idealExtractionKgPerS() > 0) {
            wantedTick = result.idealExtractionKgPerS() * .05;
            hp.requestExtraction(p, wantedTick, result.shellPsia(), t);
        } else if (hp != null) hp.dropExtraction(p);
        sendDrain(l, p, s, bus, result);
    }

    private void zero() {
        inletC = outletC = ttdC = dcaC = shellPsia = extractionKgPerS = drainKgPerS = 0;
    }

    /** Pass on the water that has collected: to the condenser, or to the heater below. */
    private void sendDrain(Level l, BlockPos p, BlockState s, dev.bwr.mod.eccs.ReactorEccsBus bus, FeedwaterHeaterString.Heater result) {
        double kg = drainHoldKg;
        drainKgPerS = kg * 20;
        if (!(kg > 0)) { drainBlocked = false; return; }
        drainHoldKg = 0;
        double temperature = result != null && result.drainC() > 0 ? result.drainC() : 40;
        boolean terminal = result == null || result.drainToCondenser();
        if (!terminal && bus != null) {
            var lower = bus.lowerHeaterOf(p);
            if (lower != null && LoadedWorld.blockEntity(l, lower) instanceof FeedwaterHeaterBlockEntity next) {
                next.acceptDrain(kg);
                drainBlocked = false;
                return;
            }
        }
        double taken = returnToCondenser(l, kg, temperature);
        drainBlocked = taken + 1e-9 < kg;
    }

    /** Water draining down from the heater above (the cascade). */
    public void acceptDrain(double kg) {
        if (kg > 0) drainHoldKg += kg;
    }

    @Override public void setRemoved() {
        if (level != null && !level.isClientSide()) {
            if (reactorPos != null) EccsNetwork.withdraw(level, reactorPos, getBlockPos());
            if (hpPos != null && LoadedWorld.blockEntity(level, hpPos) instanceof PowerModuleBlockEntity hp) hp.dropExtraction(getBlockPos());
        }
        super.setRemoved();
    }

    @Override public void setInService(boolean on) {
        super.setInService(on);
        if (!on && level != null && !level.isClientSide() && hpPos != null && LoadedWorld.blockEntity(level, hpPos) instanceof PowerModuleBlockEntity hp) hp.dropExtraction(getBlockPos());
    }

    @Override public Component status() {
        var kindName = Component.translatable(kind() == FeedwaterHeaterString.Kind.HP ? "status.bwr.fw_heater.hp" : "status.bwr.fw_heater.lp");
        var service = Component.translatable(inService ? "status.bwr.heating.in_service" : "status.bwr.heating.out_of_service");
        if (!problem.isEmpty() && !problem.equals("out_of_service") && !staged)
            return Component.translatable("status.bwr.fw_heater.problem." + problem, kindName, service);
        var line = Component.translatable("status.bwr.fw_heater", kindName, service, f(inletC, 1), f(outletC, 1), f(ttdC, 1), f(dcaC, 1),
                f(shellPsia, 0), f(100 * level(), 0), f(extractionKgPerS, 1));
        return problem.isEmpty() || problem.equals("out_of_service") ? line
                : line.copy().append(" ").append(Component.translatable("status.bwr.fw_heater.problem." + problem, kindName, service));
    }
}
