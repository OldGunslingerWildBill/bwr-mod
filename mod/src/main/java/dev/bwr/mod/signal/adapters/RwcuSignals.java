package dev.bwr.mod.signal.adapters;

import dev.bwr.core.chemistry.FilterDemineralizer;
import dev.bwr.mod.eccs.EccsPower;
import dev.bwr.mod.eccs.PlantActuators;
import dev.bwr.mod.rwcu.RwcuCoolerBlockEntity;
import dev.bwr.mod.rwcu.RwcuDeminBlockEntity;
import dev.bwr.mod.rwcu.RwcuPumpBlockEntity;
import dev.bwr.mod.rwcu.RwcuRegenBlockEntity;
import dev.bwr.mod.signal.Kind;
import dev.bwr.mod.signal.Schema;

/**
 * The RWCU stainless steel nanofilter: what its element holds, how much of its life is used, the pressure drop across it, the
 * water through it and the activity it carries. Read only: changing the element is a player's action with an item. The pump and
 * the two heat exchangers have their own tables below; the pump is what starts the water.
 */
final class RwcuSignals {
    private RwcuSignals() {}

    static final Schema<RwcuDeminBlockEntity> NANOFILTER = new Schema<RwcuDeminBlockEntity>()
            .number("element_used", "Element used", "%", 0, 100, be -> 100.0 * be.bed().exhaustion())
            .number("crud_held", "Crud held", "g", 0, FilterDemineralizer.CRUD_CAPACITY_G, be -> be.bed().crudLoadG())
            .number("ions_held", "Dissolved ions held", "g", 0, FilterDemineralizer.ION_CAPACITY_G, be -> be.bed().ionLoadG())
            .number("pressure_drop", "Pressure drop", "psi", 0, FilterDemineralizer.DP_SPENT_PSI * 1.5,
                    be -> be.bed().pressureDropPsi(be.flowKgPerS()))
            .number("flow", "Water through the element", "kg/s", 0, 100, RwcuDeminBlockEntity::flowKgPerS)
            .number("water_temperature", "Water temperature", "degC", 0, 350, RwcuDeminBlockEntity::inletC)
            .number("activity", "Radioactivity held", "Bq", 0, 1.0e15, be -> be.bed().activityBq())
            .number("gamma_power", "Gamma power", "W", 0, 100, be -> be.bed().gammaWatts())
            .bool("element_present", "Element fitted", be -> be.bed().bedPresent())
            .bool("spent", "Element spent", be -> be.bed().bedPresent() && be.bed().exhaustion() >= 1.0)
            .bool("filtering", "Filtering", RwcuDeminBlockEntity::flowing);

    /**
     * The RWCU pump: its readings and the same start, stop and speed orders as its computer face. An order from a panel takes the
     * pump from redstone (the pump's "panel controlled" state, saved with it), exactly as a program's order takes it for the computer.
     */
    static final Schema<RwcuPumpBlockEntity> PUMP = new Schema<RwcuPumpBlockEntity>()
            .bool("running", "Switched on", RwcuPumpBlockEntity::isRunning)
            .bool("circuit_complete", "Loop complete", RwcuPumpBlockEntity::circuitValid)
            .text("status", "Status", RwcuPumpBlockEntity::connectionStatus)
            .number("speed", "Actual speed", "fraction", 0, 1, be -> be.pump().getSpeedFraction())
            .number("speed_demand", "Speed demand", "fraction", 0, 1, be -> be.pump().getSpeedDemandFraction())
            .number("flow", "Loop flow", "kg/s", 0, 100, RwcuPumpBlockEntity::getFlowKgPerS)
            .number("filter_flow", "Flow through the nanofilter", "kg/s", 0, 100, RwcuPumpBlockEntity::getDemineraliserKgPerS)
            .number("blowdown_flow", "Blowdown flow", "kg/s", 0, 100, RwcuPumpBlockEntity::getRejectKgPerS)
            .number("filter_temperature", "Water temperature at the nanofilter", "degC", 0, 350, RwcuPumpBlockEntity::getDemineraliserC)
            .number("return_temperature", "Return water temperature", "degC", 0, 350, RwcuPumpBlockEntity::getReturnC)
            .number("vessel_heat_loss", "Heat taken from the vessel", "MW", 0, 20, RwcuPumpBlockEntity::getHeatLossMW)
            .number("cooler_duty", "Heat removed by the cooler", "MW", 0, 8, RwcuPumpBlockEntity::getCoolerDutyMW)
            .number("regen_duty", "Heat recovered by the regenerative exchanger", "MW", 0, 20, RwcuPumpBlockEntity::getRegenDutyMW)
            .number("filter_pressure_drop", "Pressure drop across the nanofilter", "psi", 0, 100, RwcuPumpBlockEntity::getFilterPressureDropPsi)
            .number("energy_fe", "Stored energy", "FE", 0, EccsPower.fePerTickFromWatts(120_000.0) * 20.0, be -> be.energy().getEnergyStored())
            .number("draw_fe_per_tick", "Electrical draw", "FE/t", 0, EccsPower.fePerTickFromWatts(120_000.0), be -> EccsPower.fePerTickFromWatts(be.pump().getElectricalDemandWatts()))
            .bool("taken_from_redstone", "Controlled from a panel or computer (redstone ignored)", be -> be.isPanelControlled() || be.isComputerControlled())
            .toggle("run", "Start / stop", (be, v) -> { claim(be); be.setRunning(v >= 0.5); return true; })
            .command("speed", "Speed demand (0 to 1)", Kind.NUMBER, 0, 1, (be, v) -> { claim(be); be.setSpeedDemandFraction(v); return true; });

    private static void claim(RwcuPumpBlockEntity be) { PlantActuators.run(be, () -> be.setPanelControlled(true)); }

    /** The regenerative heat exchanger: it holds no water; these are what the pump reports through it. Read only. */
    static final Schema<RwcuRegenBlockEntity> REGEN = new Schema<RwcuRegenBlockEntity>()
            .bool("active", "Recovering heat", RwcuRegenBlockEntity::active)
            .number("hot_in", "Reactor water in (hot side)", "degC", 0, 350, RwcuRegenBlockEntity::hotInC)
            .number("hot_out", "Reactor water out (onward)", "degC", 0, 350, RwcuRegenBlockEntity::hotOutC)
            .number("cold_in", "Cleaned water in (from the nanofilter)", "degC", 0, 350, RwcuRegenBlockEntity::coldInC)
            .number("return_temperature", "Water back to feedwater", "degC", 0, 350, RwcuRegenBlockEntity::coldOutC)
            .number("duty", "Heat recovered", "MW", 0, 20, RwcuRegenBlockEntity::dutyMW);

    /** The non-regenerative (cooling water) heat exchanger. Read only. */
    static final Schema<RwcuCoolerBlockEntity> COOLER = new Schema<RwcuCoolerBlockEntity>()
            .bool("active", "Cooling the process water", be -> be.dutyMW() > 0)
            .bool("no_cooling_water", "No cooling water", be -> be.plant().cold() < 1 && be.dutyMW() <= 0)
            .number("duty", "Heat removed", "MW", 0, dev.bwr.core.chemistry.RwcuCooler.MAX_DISPLAY_DUTY_MW, RwcuCoolerBlockEntity::dutyMW)
            .number("cold_water", "Cooling water held", "kg", 0, dev.bwr.core.chemistry.RwcuCooler.CAPACITY_KG, be -> be.plant().cold())
            .number("hot_water", "Heated water waiting", "kg", 0, dev.bwr.core.chemistry.RwcuCooler.CAPACITY_KG, be -> be.plant().hot())
            .number("cooling_in", "Cooling water in", "degC", 0, 100, be -> be.plant().coldTemperatureC())
            .number("cooling_out", "Cooling water out", "degC", 0, 100, be -> be.plant().outletC())
            .number("cooling_flow", "Cooling water flow", "kg/s", 0, 100, be -> be.plant().coolingFlowKgPerS());
}
