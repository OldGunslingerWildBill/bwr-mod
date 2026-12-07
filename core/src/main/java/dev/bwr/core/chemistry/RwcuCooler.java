package dev.bwr.core.chemistry;

import dev.bwr.core.thermal.Saturation;
import dev.bwr.core.thermal.WaterInventory;

/**
 * The cooling-water side of the non-regenerative exchanger: a finite inventory of cold water and a finite one of the
 * heated water waiting to be drained, like the RHR exchanger. The cooling water must be piped in; with none, the exchanger
 * removes nothing. Pure Java.
 */
public final class RwcuCooler {
    public static final int CAPACITY_KG = 3_000;
    public static final double RATING_MW = 8.0;
    public static final double SECONDARY_FLOW = 150.0;
    /** The most the cooling water is allowed to warm on one pass, K. */
    public static final double MAX_RISE_K = 20.0;
    public static final double COLD_C = 13.0;
    /**
     * Flow-based duty (what the owner asked for, in place of the fixed rating): a counterflow exchanger from the process flow and its inlet
     * temperature and the cooling water actually passing. No plant's RWCU non-regenerative exchanger duty or flows were found in public
     * UFSARs (NRC ADAMS searches gave only the layout: two tube-and-shell exchangers in series, RWCU water in the tubes, closed cooling water
     * on the shell, ahead of the filter-demineralizers), so the design point is an ESTIMATE: 60 kg/s (about 950 gpm, the RWCU pump's rated flow) of process water, 150 kg/s
     * (2,400 gpm) of cooling water, UA 780 kW/K, which cools 80 C process water to the 49 C resin limit with 35 C water.
     */
    public static final double PROCESS_DESIGN_KG_PER_S = 60.0;
    public static final dev.bwr.core.thermal.CounterflowHx HX = new dev.bwr.core.thermal.CounterflowHx(780, PROCESS_DESIGN_KG_PER_S, SECONDARY_FLOW);
    /** Top of the duty display range: the duty at the design flows with 285 C process water (a loop without a regenerator) and 13 C cooling water, rounded up to 5 MW. */
    public static final double MAX_DISPLAY_DUTY_MW = Math.ceil(HXD(285) / 5.0) * 5.0;
    private static double HXD(double processC) { return HX.dutyMW(processC, COLD_C, PROCESS_DESIGN_KG_PER_S, SECONDARY_FLOW); }

    private final WaterInventory cold = new WaterInventory(CAPACITY_KG, COLD_C);
    private final WaterInventory hot = new WaterInventory(CAPACITY_KG, COLD_C);
    private double dutyMW;
    private double coolingFlow;
    private double outletC;

    public double cold() { return cold.mass(); }
    public double hot() { return hot.mass(); }
    public double coldH() { return cold.enthalpy(); }
    public double hotH() { return hot.enthalpy(); }
    public double coldTemperatureC() { return cold.temperatureC(); }
    public double hotTemperatureC() { return hot.temperatureC(); }
    public double dutyMW() { return dutyMW; }
    public double coolingFlowKgPerS() { return coolingFlow; }
    public double outletC() { return outletC; }
    public double fillCold(double kg, double h, boolean simulate) { return cold.fill(kg, h, simulate); }
    public double drainHot(double kg, boolean simulate) { return hot.drain(kg, simulate); }
    public void clearReadouts() { dutyMW = 0; coolingFlow = 0; outletC = 0; }

    private double riseKJPerKg() {
        double c = cold.temperatureC();
        return Saturation.subcooledLiquidEnthalpyKJPerKg(c + MAX_RISE_K) - Saturation.subcooledLiquidEnthalpyKJPerKg(c);
    }

    /** The most it can remove over {@code dt}, MW: the rating, the cooling water it holds and the room for it to go. */
    public double maxDutyMW(double dt) {
        if (!(dt > 0)) return 0;
        double kg = Math.min(cold.mass(), Math.min(SECONDARY_FLOW * dt, hot.space()));
        return Math.min(RATING_MW, kg * riseKJPerKg() / 1000.0 / dt);
    }

    private double passingKg(double dt) {
        return Math.min(cold.mass(), Math.min(SECONDARY_FLOW * dt, hot.space()));
    }

    /** The most it can remove over {@code dt}, MW, for process water at {@code processKgS} entering at {@code processInC}: set by the flows and temperatures, no rating. */
    public double maxDutyMW(double dt, double processKgS, double processInC) {
        if (!(dt > 0)) return 0;
        double kg = passingKg(dt);
        return kg > 0 ? HX.dutyMW(processInC, cold.temperatureC(), processKgS, kg / dt) : 0;
    }

    /** Removes {@code dutyMW} (at most {@link #maxDutyMW(double, double, double)}) for {@code dt}, passing the share of the cooling water the duty needs. Returns the duty taken. */
    public double commit(double dutyMW, double dt, double processKgS, double processInC) {
        clearReadouts();
        if (!(dutyMW > 0) || !(dt > 0)) return 0;
        double limit = maxDutyMW(dt, processKgS, processInC);
        double duty = Math.min(dutyMW, limit);
        if (!(duty > 0)) return 0;
        double kg = passingKg(dt) * duty / limit;
        double inH = cold.enthalpy();
        double outH = inH + duty * 1000.0 * dt / kg;
        cold.drain(kg, false);
        hot.fill(kg, outH, false);
        this.dutyMW = duty;
        this.coolingFlow = kg / dt;
        this.outletC = WaterInventory.temperature(outH);
        return duty;
    }

    /** Removes {@code dutyMW} for {@code dt}: cooling water passes and warms. Returns the duty actually taken. */
    public double commit(double dutyMW, double dt) {
        clearReadouts();
        if (!(dutyMW > 0) || !(dt > 0)) return 0;
        double duty = Math.min(dutyMW, maxDutyMW(dt));
        if (!(duty > 0)) return 0;
        double rise = riseKJPerKg();
        double kg = Math.min(cold.mass(), duty * 1000.0 * dt / rise);
        double inH = cold.enthalpy();
        double outH = inH + duty * 1000.0 * dt / kg;
        cold.drain(kg, false);
        hot.fill(kg, outH, false);
        this.dutyMW = duty;
        this.coolingFlow = kg / dt;
        this.outletC = WaterInventory.temperature(outH);
        return duty;
    }

    public void restore(double coldKg, double hotKg, double coldH, double hotH) {
        cold.restore(coldKg, coldH);
        hot.restore(hotKg, hotH);
        clearReadouts();
    }
}
