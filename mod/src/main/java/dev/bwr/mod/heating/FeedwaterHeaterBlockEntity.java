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
 * with), keeps the condensed steam, and sends it on with whatever drain water came in: into the heater its DRAIN_OUT is piped to
 * (that heater's DRAIN_IN), into the condenser its drain is piped to (a heater drain inlet anywhere on the shell, or a make-up flange),
 * or, not piped, down to the next lower heater of the string. That is the cascade. Water from outside the string (the moisture
 * separator reheater's separator drain and reheater outlet) comes in the same way, and the heat it brings is steam the heater does
 * not draw.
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
    private int stage = -1;
    /** Drain water that came in this tick, all of it and the part from outside the string, kg and kJ; and the same decayed, for steady rates. */
    private double inKgTick, inKJTick, outsideKgTick, outsideKJTick, inKgAcc, inKJAcc, outsideKgAcc, outsideKJAcc;
    private double drainOutC, drainOutKJPerKg;
    /** Where the last drain water went: the heater below, or null (the condenser, or nowhere). */
    private BlockPos sentTo;
    private boolean sentByOrder;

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
    /** Drain water coming in (the heater above, the MSR), kg/s, and the temperature it would have as liquid, degC. */
    public double drainInKgPerS() { return inKgAcc * 2; }
    public double drainInC() { return inKgAcc > 1e-9 ? FeedwaterHeaterString.liquidTemperatureC(inKJAcc / inKgAcc) : 0; }
    /** The part of the drain coming in that is from outside the heater string (the MSR's separator drain and reheater outlet), kg/s. */
    public double outsideDrainKgPerS() { return outsideKgAcc * 2; }
    /** Temperature of the drain leaving, degC, and its enthalpy, kJ/kg; enthalpy of what comes in, kJ/kg. */
    public double drainOutC() { return drainKgPerS > 0 ? drainOutC : 0; }
    public double drainOutKJPerKg() { return drainKgPerS > 0 ? drainOutKJPerKg : 0; }
    public double drainInKJPerKg() { return inKgAcc > 1e-9 ? inKJAcc / inKgAcc : 0; }
    /** This heater's stage in its string (0 the coldest LP heater, 4 the hottest HP heater), or -1 while it has none. */
    public int stage() { return staged ? stage : -1; }
    /** "HP heater 1" (the hottest) to "LP heater 1" (the coldest), or the kind alone while the heater has no stage. */
    public Component nameForDrain() {
        return staged ? Component.literal(stageName(stage)) : Component.translatable(kind() == FeedwaterHeaterString.Kind.HP ? "status.bwr.fw_heater.hp" : "status.bwr.fw_heater.lp");
    }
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
        drainRoute = surveyDrain(l, p, s, HeatingEquipmentBlock.DRAIN_OUT);
    }

    /**
     * The compact (unformed) state has no flanges, so there is nothing to survey: the heater reports "unformed", holds no connection to a
     * reactor or an HP turbine, takes no stage in the string and asks for no steam. Whatever a formed heater had told the plant is withdrawn,
     * and the next survey is taken at once when the machine is formed again (BigMachineBlock: a compact unit is rebuilt in place at full size).
     */
    private void unformed(Level l, BlockPos p, BlockState s) {
        if (reactorPos != null) EccsNetwork.withdraw(l, reactorPos, p);
        if (hpPos != null && LoadedWorld.blockEntity(l, hpPos) instanceof PowerModuleBlockEntity hp) hp.dropExtraction(p);
        reactorPos = null;
        hpPos = null;
        rank = 0;
        fwConnected = false;
        drainRoute = HeatingPlumbing.DrainRoute.UNPIPED;
        lowerPos = null;
        sentTo = null;
        sentByOrder = false;
        staged = false;
        stage = -1;
        supply = 1;
        drainBlocked = false;
        wantedAcc = grantedAcc = wantedTick = 0;
        inKgTick = inKJTick = outsideKgTick = outsideKJTick = inKgAcc = inKJAcc = outsideKgAcc = outsideKJAcc = 0;
        problem = "unformed";
        zero();
        surveyAt = Long.MIN_VALUE;
        sendDrain(l, p, s, null, null);
    }

    @Override public void serverTick(Level l, BlockPos p, BlockState s) {
        if (!s.getValue(HeatingEquipmentBlock.FORMED)) { unformed(l, p, s); return; }
        long t = l.getGameTime();
        if (dueForSurvey(t)) { survey(l, p, s); surveyAt = t; }
        else if (drainRoute.piped()) drainRoute = surveyDrain(l, p, s, HeatingEquipmentBlock.DRAIN_OUT); // a steam valve in the line moves between surveys
        var reactor = reactorPos == null ? null : LoadedWorld.blockEntity(l, reactorPos) instanceof ReactorControllerBlockEntity r && r.isFormed() ? r : null;
        PowerModuleBlockEntity hp = hpPos == null ? null : LoadedWorld.blockEntity(l, hpPos) instanceof PowerModuleBlockEntity m ? m : null;
        // Condensed steam is kept whatever else is true of the machine.
        double granted = hp == null ? 0 : hp.collectExtraction(p);
        drainHoldKg += granted;
        drainHoldKJ += granted * dev.bwr.core.thermal.Saturation.subcooledLiquidEnthalpyKJPerKg(DEFAULT_DRAIN_C);
        inKgAcc = inKgAcc * .9 + inKgTick;
        inKJAcc = inKJAcc * .9 + inKJTick;
        outsideKgAcc = outsideKgAcc * .9 + outsideKgTick;
        outsideKJAcc = outsideKJAcc * .9 + outsideKJTick;
        inKgTick = inKJTick = outsideKgTick = outsideKJTick = 0;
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
        // A steam valve in the drain line passes its opening of the cascade; the string is told, so the heaters below count only the heat that arrives.
        boolean outsideWater = outsideKgAcc > 1e-9;
        bus.reportHeater(p, t, kind(), rank, inService, supply, load, drainRoute.condenser(),
                drainRoute.heater() ? drainRoute.target() : null, outsideWater ? outsideKgAcc * 2 : 0, outsideWater ? outsideKJAcc / outsideKgAcc : 0, drainRoute.passFraction());
        var result = bus.heaterResult(p);
        staged = result != null;
        if (staged) stage = result.stage();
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

    /**
     * Pass on the water that has collected. A heater in service sends it at the temperature its drain cooler leaves it (the string's
     * answer); one that is out of service, or has no stage, passes it on as hot as it came. It goes where the string says the drain
     * goes (the heater its DRAIN_OUT is piped to, or the next lower one in service), else to the condenser the drain is piped to, else it is lost.
     */
    private void sendDrain(Level l, BlockPos p, BlockState s, dev.bwr.mod.eccs.ReactorEccsBus bus, FeedwaterHeaterString.Heater result) {
        double kg = drainHoldKg, kJ = drainHoldKJ;
        drainKgPerS = kg * 20;
        resetFlowReadout();
        if (!(kg > 0)) { drainBlocked = false; return; }
        drainHoldKg = drainHoldKJ = 0;
        double h = result != null && result.inService() && result.drainC() > 0
                ? dev.bwr.core.thermal.Saturation.subcooledLiquidEnthalpyKJPerKg(result.drainC()) : kJ / kg;
        drainOutC = FeedwaterHeaterString.liquidTemperatureC(h);
        drainOutKJPerKg = h;
        // With a stage the string decides (it knows which heaters are lower); without one the pipe does.
        BlockPos lower = result != null && bus != null ? bus.lowerHeaterOf(p) : drainRoute.heater() ? drainRoute.target() : null;
        lowerPos = lower;
        if (lower != null && LoadedWorld.blockEntity(l, lower) instanceof FeedwaterHeaterBlockEntity next && next != this) {
            // A steam valve in the DRAIN_OUT line passes its opening of the drain down to the heater below; the rest goes to the condenser.
            double a = drainRoute.passFraction();
            double passKg = kg * a;
            if (passKg > 0) next.acceptDrain(passKg, passKg * h, this);
            passedKgPerS = passKg * 20;
            double held = kg - passKg;
            double bypassed = 0;
            if (held > 1e-12) {
                bypassed = bypass(l, new HeatingPlumbing.DrainRoute(HeatingPlumbing.DrainKind.HEATER, lower), held, held * h);
                lostKg += held - bypassed;
            }
            drainBlocked = held - bypassed > 1e-9;
            sentTo = lower;
            sentByOrder = !(drainRoute.heater() && lower.equals(drainRoute.target()));
            return;
        }
        sentTo = null;
        double taken = drainRoute.condenser() ? deliver(l, drainRoute, kg, kg * h) : 0;
        passedKgPerS = taken * 20;
        lostKg += kg - taken;
        drainBlocked = taken + 1e-9 < kg;
    }

    private BlockPos lowerPos;

    /** The condenser this heater's cascade ends at: its own line's, or the line of the heater below it (piped, or by the string order). */
    @Override protected dev.bwr.mod.condenser.CondenserBlockEntity cascadeCondenser(Level l, int depth) {
        if (depth > 8) return null;
        var c = super.cascadeCondenser(l, depth);
        if (c != null || drainRoute.piped()) return c;
        return lowerPos != null && LoadedWorld.blockEntity(l, lowerPos) instanceof FeedwaterHeaterBlockEntity h && h != this ? h.cascadeCondenser(l, depth + 1) : null;
    }

    /**
     * Drain water coming in, with its heat: from the heater above (the cascade), or from a machine outside this heater's string (the
     * MSR's separator drain and reheater outlet), which the string is then told about so that it counts the heat.
     */
    public void acceptDrain(double kg, double kJ, HeatingEquipmentBlockEntity from) {
        if (!(kg > 0) || !Double.isFinite(kJ)) return;
        drainHoldKg += kg;
        drainHoldKJ += Math.max(0, kJ);
        inKgTick += kg;
        inKJTick += Math.max(0, kJ);
        boolean sameString = from instanceof FeedwaterHeaterBlockEntity other && other.staged && staged && java.util.Objects.equals(other.reactorPos, reactorPos);
        if (!sameString) { outsideKgTick += kg; outsideKJTick += Math.max(0, kJ); }
    }

    @Override public Component drainStatus() {
        Component to;
        if (!(drainKgPerS > 0)) to = destination(level, drainRoute);
        else if (sentTo != null && level != null && LoadedWorld.blockEntity(level, sentTo) instanceof FeedwaterHeaterBlockEntity next)
            to = sentByOrder ? Component.translatable("status.bwr.heating.drain.to.by_order", next.nameForDrain()) : next.nameForDrain();
        else to = destination(level, drainRoute.condenser() ? drainRoute : HeatingPlumbing.DrainRoute.UNPIPED);
        return Component.translatable("status.bwr.heating.drain", nameForDrain(), f(drainInKgPerS(), 1), f(drainInKJPerKg(), 0), f(drainKgPerS, 1), f(drainOutKJPerKg(), 0), f(drainOutC(), 0), to)
                .append(valveStatus());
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
