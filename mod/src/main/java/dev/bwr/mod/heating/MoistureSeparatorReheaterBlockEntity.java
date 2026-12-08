package dev.bwr.mod.heating;

import dev.bwr.core.feedwater.ExtractionSteam;
import dev.bwr.core.feedwater.MoistureSeparatorReheater;
import dev.bwr.core.thermal.Saturation;
import dev.bwr.core.turbine.SteamInventory;
import dev.bwr.mod.power.PowerModuleBlockEntity;
import dev.bwr.mod.reactor.ReactorControllerBlockEntity;
import dev.bwr.mod.reactor.RpvSteamOutletBlockEntity;
import dev.bwr.mod.registry.BwrBlockEntities;
import dev.bwr.mod.steam.SteamValveRouting;
import dev.bwr.mod.world.LoadedWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The moisture separator reheater. The LP turbine that draws the HP exhaust through it asks it to treat each batch
 * ({@link #treat}): in service it separates the water, reheats with the heating steam piped to it (live steam from a vessel nozzle,
 * or extraction steam from the HP turbine) and passes dry superheated steam on; out of service it passes the HP exhaust as it is,
 * wet, and the turbine's wet-steam work loss and blade erosion apply.
 *
 * <p>Two streams leave it besides the steam for the LP, each down its own steam line: the <b>separator outlet</b>
 * (SEPARATOR_DRAIN_OUT: what the separator took out of the HP exhaust, at the exhaust's saturated-water enthalpy) and the
 * <b>reheater outlet</b> (REHEATER_DRAIN_OUT: the heating steam after it has given up its heat, at the saturated-water enthalpy of
 * the heating steam's pressure). Piped to the DRAIN_IN of the hottest high-pressure feedwater heater they start the cascade: each
 * heater takes heat from what comes in and passes the mass on. Only mass and enthalpy are followed. An outlet that is not piped
 * goes with the other one; with neither piped the mass is counted as lost.
 */
public class MoistureSeparatorReheaterBlockEntity extends HeatingEquipmentBlockEntity {
    /** Pressure of the HP extraction an MSR reheats with when it is piped to the HP turbine rather than to live steam, psia. */
    public static final double EXTRACTION_TAP_PSIA = 400.0;

    private BlockPos nozzlePos, hpPos;
    private long treatedAt = Long.MIN_VALUE;
    private double inletQuality = 1, outletQuality = 1, outletMoisture, outletC, inletC, separatedKgPerS, reheatSteamKgPerS, reheatMW;
    private boolean heatingSteamConnected, liveSteam;
    /** What has left the reheater and waits to go down its line, kg and kJ. (The separator's is the base class's hold.) */
    private double reheaterHoldKg, reheaterHoldKJ;
    /** Where the reheater outlet is piped to, by the last survey. (The separator outlet's is the base class's route.) */
    private HeatingPlumbing.DrainRoute reheaterRoute = HeatingPlumbing.DrainRoute.UNPIPED;
    // outlet readouts of the last tick with flow
    private double separatorDrainKgPerS, separatorKJPerKg, reheaterOutletKgPerS, reheaterOutletKJPerKg, reheaterOutletPsia;

    public MoistureSeparatorReheaterBlockEntity(BlockPos p, BlockState s) { super(BwrBlockEntities.MOISTURE_SEPARATOR_REHEATER.get(), p, s); }

    public double inletQuality() { return inletQuality; }
    public double outletQuality() { return outletQuality; }
    public double outletC() { return outletC; }
    public double inletC() { return inletC; }
    public double separatedKgPerS() { return separatedKgPerS; }
    public double reheatSteamKgPerS() { return reheatSteamKgPerS; }
    public double reheatMW() { return reheatMW; }
    public boolean heatingSteamConnected() { return heatingSteamConnected; }
    public boolean liveHeatingSteam() { return liveSteam; }
    /** Separator outlet: what the separator took out of the HP exhaust, kg/s, and its enthalpy, kJ/kg. */
    public double separatorDrainKgPerS() { return working() ? separatorDrainKgPerS : 0; }
    public double separatorKJPerKg() { return working() ? separatorKJPerKg : 0; }
    /** Reheater outlet: the heating steam after the reheater, kg/s; its enthalpy, kJ/kg; the heating steam's pressure, psia. */
    public double reheaterOutletKgPerS() { return working() ? reheaterOutletKgPerS : 0; }
    public double reheaterOutletKJPerKg() { return working() ? reheaterOutletKJPerKg : 0; }
    public double reheaterOutletPsia() { return working() ? reheaterOutletPsia : 0; }
    /** The reheater outlet's own line reaches a heater or a condenser. */
    public boolean reheaterOutletConnected() { return reheaterRoute.heater() || reheaterRoute.condenser(); }
    public HeatingPlumbing.DrainRoute reheaterRoute() { return reheaterRoute; }
    /** The narrower of the two outlet lines' valve openings (1 with no valve). */
    @Override public double valveOpening() { return Math.min(super.valveOpening(), reheaterRoute.piped() ? reheaterRoute.opening() : 1.0); }
    public boolean working() { return level != null && treatedAt != Long.MIN_VALUE && level.getGameTime() - treatedAt <= 3; }

    private void survey(Level l, BlockPos p, BlockState s) {
        var ends = new java.util.ArrayList<HeatingPlumbing.End>();
        String reaching = null;
        for (String role : new String[] {HeatingEquipmentBlock.HEATING_STEAM_1, HeatingEquipmentBlock.HEATING_STEAM_2}) {
            var heating = machine().spot(p, s, role);
            if (heating == null) continue;
            var roleEnds = HeatingPlumbing.ends(l, heating.pos(), heating.face(), true, p);
            ends.addAll(roleEnds);
            // The two flanges are separate cells with separate pipe runs: the live steam has to be claimed through the one whose run reaches the nozzle.
            if (reaching == null && HeatingPlumbing.nozzle(l, roleEnds) != null) reaching = role;
        }
        liveRole = reaching != null ? reaching : HeatingEquipmentBlock.HEATING_STEAM_2;
        var nozzle = HeatingPlumbing.nozzle(l, ends);
        var hp = HeatingPlumbing.hpTurbine(l, ends);
        nozzlePos = nozzle == null ? null : nozzle.getBlockPos();
        hpPos = hp == null ? null : hp.getBlockPos();
        heatingSteamConnected = nozzle != null || hp != null;
        drainRoute = surveyDrain(l, p, s, HeatingEquipmentBlock.SEPARATOR_DRAIN);
        reheaterRoute = surveyDrain(l, p, s, HeatingEquipmentBlock.REHEATER_DRAIN);
    }

    private static boolean takes(HeatingPlumbing.DrainRoute route) { return route.heater() || route.condenser(); }

    @Override public void serverTick(Level l, BlockPos p, BlockState s) {
        long t = l.getGameTime();
        if (dueForSurvey(t)) { survey(l, p, s); surveyAt = t; }
        else {
            // a steam valve in an outlet line moves between surveys
            if (drainRoute.piped()) drainRoute = surveyDrain(l, p, s, HeatingEquipmentBlock.SEPARATOR_DRAIN);
            if (reheaterRoute.piped()) reheaterRoute = surveyDrain(l, p, s, HeatingEquipmentBlock.REHEATER_DRAIN);
        }
        resetFlowReadout();
        if (!working()) { inletQuality = outletQuality = 1; separatedKgPerS = reheatSteamKgPerS = reheatMW = outletC = inletC = 0; }
        // Each outlet down its own line; an outlet that is not piped goes with the other (one line for both is how the plant was piped before a66).
        if (reheaterHoldKg > 0) {
            double taken = deliverThrottled(l, takes(reheaterRoute) || !takes(drainRoute) ? reheaterRoute : drainRoute, reheaterHoldKg, reheaterHoldKJ);
            lostKg += reheaterHoldKg - taken;
            reheaterHoldKg = reheaterHoldKJ = 0;
        }
        double kg = drainHoldKg;
        if (kg > 0) {
            double taken = deliverThrottled(l, takes(drainRoute) || !takes(reheaterRoute) ? drainRoute : reheaterRoute, kg, drainHoldKJ);
            lostKg += kg - taken;
            drainHoldKg = drainHoldKJ = 0;
        }
    }

    /**
     * Treat one batch of HP exhaust for the LP turbine {@code lp}: {@code claimedKg} is what the LP took from the header (the packet's
     * mass). Returns the batch the LP is to be given. Heating steam is claimed from the vessel (live) or the HP exhaust (extraction)
     * here, and the reheat's shaft work is credited to the LP.
     */
    public SteamInventory.Packet treat(PowerModuleBlockEntity lp, SteamInventory.Packet in) {
        Level l = level;
        if (l == null || !(in.mass() > 0) || !getBlockState().getValue(HeatingEquipmentBlock.FORMED)) return in; // the compact unit has no flanges
        long t = l.getGameTime();
        double psia = in.pressurePsia();
        inletC = Saturation.temperatureCelsiusFromPsia(psia);
        if (!inService) {
            var out = MoistureSeparatorReheater.bypassed(in.mass(), in.enthalpy(), psia);
            note(t, out, in.mass(), 0);
            return new SteamInventory.Packet(out.massOutKg(), out.enthalpyOut(), psia, out.moistureOut());
        }
        // The heating steam the full reheat would want, then what could be had.
        double hHeat, pHeat;
        RpvSteamOutletBlockEntity nozzle = nozzlePos != null && LoadedWorld.blockEntity(l, nozzlePos) instanceof RpvSteamOutletBlockEntity n && n.isPartOfFormedReactor() ? n : null;
        PowerModuleBlockEntity hp = hpPos != null && LoadedWorld.blockEntity(l, hpPos) instanceof PowerModuleBlockEntity m ? m : null;
        ReactorControllerBlockEntity vessel = null;
        if (nozzle != null && nozzle.getControllerPos() != null && LoadedWorld.blockEntity(l, nozzle.getControllerPos()) instanceof ReactorControllerBlockEntity c && c.isFormed()) vessel = c;
        liveSteam = vessel != null;
        if (liveSteam) {
            pHeat = Saturation.psiaFromPsig(vessel.core().getPressurePsig());
            hHeat = Saturation.vapourEnthalpyKJPerKg(pHeat);
        } else {
            pHeat = EXTRACTION_TAP_PSIA;
            hHeat = Saturation.vapourEnthalpyKJPerKg(pHeat) - dev.bwr.core.feedwater.FeedwaterHeaterString.HP_TAP_MOISTURE * Saturation.latentHeatKJPerKg(pHeat);
        }
        double wantKg = MoistureSeparatorReheater.separateAndReheat(in.mass(), in.enthalpy(), psia, Double.MAX_VALUE, hHeat, pHeat).reheatSteamKg();
        double gotKg = 0;
        if (wantKg > 0) {
            if (liveSteam) {
                var spot = machine().spot(getBlockPos(), getBlockState(), liveSpot());
                gotKg = SteamValveRouting.claim(l, spot.pos(), nozzle, wantKg * 20) / 20;
            } else if (hp != null) {
                // Extraction steam is part of the exhaust flow the LP has just claimed: it comes out of that batch (the LP loses its work), and the
                // tap it is drawn at is mid-HP, so the work it would still have done in the HP is booked against the train.
                gotKg = Math.min(wantKg, 0.25 * in.mass());
                lp.addWorkAdjustment(gotKg * (ExtractionSteam.workAdjustmentKJPerKg(pHeat)));
            }
        }
        double passing = in.mass() - (liveSteam ? 0 : gotKg);
        var out = MoistureSeparatorReheater.separateAndReheat(passing, in.enthalpy(), psia, gotKg, hHeat, pHeat);
        lp.addWorkAdjustment(out.workCreditKJ());
        drainHoldKg += out.separatedKg();
        drainHoldKJ += out.separatedKg() * out.separatedEnthalpy();
        reheaterHoldKg += gotKg;
        reheaterHoldKJ += gotKg * out.drainEnthalpy();
        note(t, out, in.mass(), gotKg);
        separatorKJPerKg = out.separatedEnthalpy();
        reheaterOutletKJPerKg = out.drainEnthalpy();
        reheaterOutletPsia = pHeat;
        return new SteamInventory.Packet(out.massOutKg(), out.enthalpyOut(), psia, out.moistureOut());
    }

    /** The heating flange the live steam is claimed through: the one whose line reaches the vessel nozzle (main steam: whichever of the two heating flanges the pipe run to the nozzle is on). */
    private String liveSpot() {
        return liveRole;
    }
    /** The heating steam flange whose pipe run reaches the vessel nozzle, found by the last survey. */
    private String liveRole = HeatingEquipmentBlock.HEATING_STEAM_2;

    private void note(long t, MoistureSeparatorReheater.Treatment out, double massIn, double heatingKg) {
        if (t != treatedAt) separatedKgPerS = reheatSteamKgPerS = reheatMW = separatorDrainKgPerS = reheaterOutletKgPerS = 0; // each LP of the train brings its own batch in a tick: they add up
        treatedAt = t;
        separatorDrainKgPerS += out.separatedKg() * 20;
        reheaterOutletKgPerS += heatingKg * 20;
        inletQuality = out.qualityIn();
        outletQuality = 1 - out.moistureOut();
        outletMoisture = out.moistureOut();
        separatedKgPerS += out.separatedKg() * 20;
        reheatSteamKgPerS += heatingKg * 20;
        reheatMW += out.reheatDutyKJ() * 20 / 1000;
        // superheated steam leaves hotter than it came in: saturation temperature plus what the reheat added
        double superheat = out.reheatDutyKJ() > 0 && out.massOutKg() > 0 && outletMoisture <= 0
                ? Math.max(0, (out.enthalpyOut() - Saturation.vapourEnthalpyKJPerKg(Saturation.pressurePsiaFromTemperatureCelsius(inletC))) / MoistureSeparatorReheater.STEAM_CP_KJ_PER_KG_K) : 0;
        outletC = inletC + superheat;
    }

    @Override protected boolean drainConnectedAny() { return takes(drainRoute) || takes(reheaterRoute); }

    @Override public Component drainStatus() {
        if (!working()) return null;
        var separatorTo = destination(level, takes(drainRoute) || !takes(reheaterRoute) ? drainRoute : reheaterRoute);
        var reheaterTo = destination(level, takes(reheaterRoute) || !takes(drainRoute) ? reheaterRoute : drainRoute);
        var line = Component.translatable("status.bwr.msr.drain", f(separatorDrainKgPerS, 1), f(separatorKJPerKg, 0), separatorTo,
                f(reheaterOutletKgPerS, 1), f(reheaterOutletKJPerKg, 0), f(reheaterOutletPsia, 0), reheaterTo);
        return valveOpening() >= 1.0 && !(bypassKgPerS > 0) ? line
                : line.append(Component.translatable("status.bwr.heating.valve", f(100 * valveOpening(), 0), f(passedKgPerS, 1), f(bypassKgPerS, 1)));
    }

    @Override protected void saveAdditional(net.minecraft.nbt.CompoundTag t, net.minecraft.core.HolderLookup.Provider r) {
        super.saveAdditional(t, r);
        // Absent (and so 0) in every older save.
        if (reheaterHoldKg > 0) { t.putDouble("ReheaterHoldKg", reheaterHoldKg); t.putDouble("ReheaterHoldKJ", reheaterHoldKJ); }
    }

    @Override protected void loadAdditional(net.minecraft.nbt.CompoundTag t, net.minecraft.core.HolderLookup.Provider r) {
        super.loadAdditional(t, r);
        reheaterHoldKg = t.contains("ReheaterHoldKg") ? Math.max(0.0, t.getDouble("ReheaterHoldKg")) : 0.0;
        reheaterHoldKJ = t.contains("ReheaterHoldKJ") ? Math.max(0.0, t.getDouble("ReheaterHoldKJ")) : 0.0;
    }

    @Override public Component status() {
        var service = Component.translatable(inService ? "status.bwr.heating.in_service" : "status.bwr.heating.out_of_service");
        if (!working())
            return Component.translatable("status.bwr.msr.idle", service);
        return Component.translatable("status.bwr.msr", service, f(100 * inletQuality, 1), f(100 * outletQuality, 2), f(inletC, 0), f(outletC, 0),
                f(reheatSteamKgPerS, 1), f(separatedKgPerS, 1),
                Component.translatable(!heatingSteamConnected ? "status.bwr.msr.no_heating" : liveSteam ? "status.bwr.msr.live" : "status.bwr.msr.extraction"));
    }
}
