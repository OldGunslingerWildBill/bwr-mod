package dev.bwr.mod.signal.adapters;

import dev.bwr.core.turbine.SurfaceCondenser;
import dev.bwr.mod.condenser.CondenserBlockEntity;
import dev.bwr.mod.cooling.CoolingBlockEntity;
import dev.bwr.mod.eccs.CondensateStorageTankBlockEntity;
import dev.bwr.mod.power.PowerModuleBlockEntity;
import dev.bwr.mod.power.TurbineAuxBlockEntity;
import dev.bwr.mod.power.TurbineAuxTrain;
import dev.bwr.mod.signal.DeviceCommands;
import dev.bwr.mod.signal.Kind;
import dev.bwr.mod.signal.Schema;
import dev.bwr.mod.suppression.RhrHeatExchangerBlockEntity;
import dev.bwr.mod.suppression.SuppressionPoolBlockEntity;

/** Suppression pool, RHR heat exchanger, condenser, condensate tank, cooling units and power modules. */
final class PlantSignals {
    private PlantSignals() {}

    /**
     * What the train a Main Oil Tank serves reads for its bearing oil flow: 0 the flow ratio, 1 good, 2 low alarm, 3 very low alarm.
     * NaN (no signal) for a tank that is not on a lube-governed train, or none.
     */
    private static double tankFlow(TurbineAuxBlockEntity tank, int which) {
        var module = tank == null ? null : tank.module();
        if (module == null || !module.aux().lubeGoverned) return Double.NaN;
        var a = module.aux();
        return switch (which) {
            case 0 -> a.oilFlow;
            case 1 -> a.oilFlowGood ? 1 : 0;
            case 2 -> a.oilFlowLowAlarm ? 1 : 0;
            default -> a.oilFlowVeryLowAlarm ? 1 : 0;
        };
    }

    static final Schema<SuppressionPoolBlockEntity> POOL = new Schema<SuppressionPoolBlockEntity>()
            .bool("formed", "Pool formed", SuppressionPoolBlockEntity::isFormed)
            .number("temperature", "Pool temperature", "degC", 0, 200, be -> be.pool().getTemperatureC())
            .number("saturation_temperature", "Saturation temperature", "degC", 0, 200, be -> be.pool().getSaturationTemperatureC())
            .number("subcooling", "Subcooling", "degC", 0, 100, be -> be.pool().getSubcoolingC())
            .number("condensation_effectiveness", "Condensation effectiveness", "fraction", 0, 1, be -> be.pool().condensationEffectiveness())
            .number("uncondensed_steam", "Uncondensed steam", "kg/s", 0, 2500, be -> be.pool().getUncondensedSteamKgPerS())
            .bool("boiling", "Boiling", be -> be.pool().isBoiling())
            .number("remaining_heat_capacity", "Remaining heat capacity", "MJ", 0, 1e6, be -> be.pool().getRemainingHeatCapacityMJ())
            .number("mass", "Pool mass", "kg", 0, 1e7, be -> be.pool().getMassKg())
            .number("level", "Pool level", "fraction", 0, 1, be -> be.pool().getLevelFraction())
            .number("rhr_duty", "RHR duty demand", "fraction", 0, 1, SuppressionPoolBlockEntity::getRhrDuty)
            .number("rhr_duty_effective", "RHR duty effective", "fraction", 0, 1, SuppressionPoolBlockEntity::getEffectiveRhrDuty)
            .number("discharging_valves", "Discharging relief valves", "valves", 0, 64, SuppressionPoolBlockEntity::dischargingValveCount)
            .number("steam_in", "Steam inflow", "kg/s", 0, 2500, SuppressionPoolBlockEntity::steamInKgPerS)
            .number("passive_cooling", "Passive cooling", "MW", 0, 100, SuppressionPoolBlockEntity::passiveCoolingMW)
            .bool("spray_mode", "Spray mode", be -> be.pool().isSprayMode())
            .command("rhr_duty", "RHR duty demand", Kind.NUMBER, 0, 1, (be, v) -> { be.setRhrDuty(v); return true; })
            .toggle("drains_open", "Drain valves open", (be, v) -> { be.setDrainsOpen(v >= 0.5); return true; });

    static final Schema<RhrHeatExchangerBlockEntity> HEAT_EXCHANGER = new Schema<RhrHeatExchangerBlockEntity>()
            .bool("pool_connected", "Pool connected", be -> be.returnPool() != null)
            .number("cold_water", "Cold side water", "kg", 0, 1e6, be -> be.plant().cold())
            .number("hot_water", "Hot side water", "kg", 0, 1e6, be -> be.plant().hot())
            .number("heat_rejected", "Heat rejected", "MW", 0, 500, be -> be.plant().heatMW())
            .number("hot_water_temp", "Hot side temperature", "degC", 0, 200, be -> be.plant().hotTemperatureC())
            .number("cold_water_temp", "Cold side temperature", "degC", 0, 200, be -> be.plant().coldTemperatureC())
            .number("primary_flow", "Primary flow", "kg/s", 0, 2000, be -> be.plant().primaryFlow())
            .number("secondary_flow", "Secondary flow", "kg/s", 0, 2000, be -> be.plant().secondaryFlow())
            .number("primary_outlet_temp", "Primary outlet temperature", "degC", 0, 200, be -> be.plant().primaryOutC())
            .number("primary_inlet_temp", "Tube side inlet temperature", "degC", 0, 200, be -> be.plant().primaryInC())
            .number("secondary_inlet_temp", "Shell side inlet temperature", "degC", 0, 200, be -> be.plant().secondaryInC())
            .number("secondary_outlet_temp", "Shell side outlet temperature", "degC", 0, 200, be -> be.plant().secondaryOutC())
            .bool("shell_outlet_backed_up", "Shell outlet backed up", be -> be.plant().hotFill() >= 0.95);

    static final Schema<dev.bwr.mod.water.WaterOutletChuteBlockEntity> WATER_OUTLET_CHUTE = new Schema<dev.bwr.mod.water.WaterOutletChuteBlockEntity>()
            .bool("facing_water", "Facing open water", dev.bwr.mod.water.WaterOutletChuteBlockEntity::clearMouth)
            .bool("enabled", "Chute open", dev.bwr.mod.water.WaterOutletChuteBlockEntity::enabled)
            .number("flow", "Discharge flow", "kg/s", 0, 60000, dev.bwr.mod.water.WaterOutletChuteBlockEntity::flowKgPerS)
            .number("discharge_temp", "Discharge temperature", "degC", 0, 200, dev.bwr.mod.water.WaterOutletChuteBlockEntity::temperatureC)
            .number("heat_to_river", "Heat returned to the river", "MW", 0, 500, dev.bwr.mod.water.WaterOutletChuteBlockEntity::heatToRiverMW)
            .number("returned", "Water returned", "kg", 0, 1e12, dev.bwr.mod.water.WaterOutletChuteBlockEntity::totalKg)
            .toggle("enabled", "Chute open", (be, v) -> { be.setEnabled(v >= 0.5); return true; });

    static final Schema<CondenserBlockEntity> CONDENSER = new Schema<CondenserBlockEntity>()
            .bool("ready", "Ready", CondenserBlockEntity::ready)
            .number("cold_water", "Cold water", "kg", 0, SurfaceCondenser.COOLING_CAPACITY, be -> be.plant().cold())
            .number("hot_water", "Hot water", "kg", 0, SurfaceCondenser.COOLING_CAPACITY, be -> be.plant().hot())
            .number("condensate", "Hotwell condensate", "kg", 0, SurfaceCondenser.CONDENSATE_CAPACITY, be -> be.plant().condensate())
            .number("hotwell_level", "Hotwell level", "fraction", 0, 1, be -> be.plant().condensate() / SurfaceCondenser.CONDENSATE_CAPACITY)
            .number("steam", "Steam in condenser", "kg", 0, 1e6, be -> be.plant().steam.mass())
            .number("hotwell_temp", "Hotwell temperature", "degC", 0, 150, be -> be.plant().condensateC())
            .number("makeup_space", "Hotwell makeup space", "kg", 0, SurfaceCondenser.CONDENSATE_CAPACITY,
                    be -> SurfaceCondenser.CONDENSATE_CAPACITY - be.plant().condensate())
            .number("steam_rate", "Steam inflow", "kg/s", 0, 2500, be -> be.plant().steamRate())
            .number("cooling_rate", "Cooling water flow", "kg/s", 0, 20000, be -> be.plant().coolingRate())
            .number("heat_rejected", "Heat rejected", "MW", 0, 4000, be -> be.plant().rejectedMW())
            .number("cold_water_temp", "Cold water temperature", "degC", 0, 100, be -> be.plant().coldC())
            .number("hot_water_temp", "Hot water temperature", "degC", 0, 100, be -> be.plant().hotC())
            .number("backpressure", "Backpressure", "psia", 0, 30, be -> be.plant().backpressurePsia())
            .number("vacuum", "Vacuum", "inHg", 0, 30, be -> be.plant().vacuumInHg());

    static final Schema<CondensateStorageTankBlockEntity> CONDENSATE_TANK = new Schema<CondensateStorageTankBlockEntity>()
            .number("stored", "Stored water", "kg", 0, 1e7, CondensateStorageTankBlockEntity::storedKg)
            .number("capacity", "Capacity", "kg", 0, 1e7, CondensateStorageTankBlockEntity::capacityKg)
            .number("level", "Level", "fraction", 0, 1, CondensateStorageTankBlockEntity::levelFraction)
            .number("temperature", "Temperature", "degC", 0, 150, CondensateStorageTankBlockEntity::temperatureC)
            .bool("ready", "Ready", CondensateStorageTankBlockEntity::ready);

    static final Schema<CoolingBlockEntity> COOLING = new Schema<CoolingBlockEntity>()
            .bool("ready", "Ready", CoolingBlockEntity::ready)
            .number("speed_demand", "Speed demand", "fraction", 0, 1, CoolingBlockEntity::target)
            .number("speed", "Actual speed", "fraction", 0, 1, CoolingBlockEntity::actual)
            .number("input", "Inlet water", "kg", 0, 1e6, be -> be.plant().input())
            .number("output", "Outlet water", "kg", 0, 1e6, be -> be.plant().output())
            .number("flow", "Water flow", "kg/s", 0, 20000, be -> be.plant().flow())
            .number("rated_flow", "Rated flow", "kg/s", 0, 20000, be -> be.design().flow)
            .number("makeup", "Makeup rate", "kg/s", 0, 1000, be -> be.plant().loss())
            .number("heat_rejected", "Heat rejected", "MW", 0, 4000, be -> be.plant().heatMW())
            .number("energy_fe", "Stored energy", "FE", 0, 1e7, CoolingBlockEntity::storedFE)
            .number("draw_fe_per_tick", "Electrical draw", "FE/t", 0, 1e5, CoolingBlockEntity::draw)
            .number("inlet_temp", "Inlet temperature", "degC", 0, 100, be -> be.plant().inputC())
            .number("outlet_temp", "Outlet temperature", "degC", 0, 100, be -> be.plant().outputC())
            .command("speed", "Speed demand", Kind.NUMBER, 0, 1, DeviceCommands::coolingSpeed);

    /** One power-module schema per kind: a generator lists no rotor or casing-wreck signals, a turbine section no winding, gear or grid output. */
    private static Schema<PowerModuleBlockEntity> buildPowerModule(boolean gen) {
        var s = new Schema<PowerModuleBlockEntity>();
        s.bool("running", "Running", be -> be.running);
        s.number("rpm", "Shaft speed", "rpm", 0, 4000, be -> be.rpm);
        s.number("frequency_hz", "Electrical frequency", "Hz", 0, 100, be -> dev.bwr.core.turbine.ShaftDynamics.frequencyHz(be.rpm));
        s.number("speed_percent", "Rated shaft speed", "%", 0, 300, PowerModuleBlockEntity::speedPercent);
        s.bool("overspeed", "Shaft overspeed", PowerModuleBlockEntity::overspeed);
        s.number("kinetic_energy_mj", "Module rotor energy", "MJ", 0, 1e6, be -> be.kineticEnergyKJ()/1000);
        s.number("shaft_loss_mw", "Train mechanical losses", "MW", 0, 1e5, be -> be.trainLossKJ*20/1000);
        s.number("damage", "Shaft damage", "fraction", 0, 1, PowerModuleBlockEntity::damage);
        s.bool("failed", "Generator failed", PowerModuleBlockEntity::failed);
        if (gen)
            s.number("delivered_mw_now", "Delivered power", "MW", 0, 1e6, be -> dev.bwr.core.grid.EnergyUnits.mw(be.delivered().lastTickFE()));
        if (gen)
            s.number("delivered_mw_1s", "Delivered power 1 second", "MW", 0, 1e6, be -> dev.bwr.core.grid.EnergyUnits.mw(be.delivered().averageFE(20)));
        if (gen)
            s.number("delivered_mw_1min", "Delivered power 1 minute", "MW", 0, 1e6, be -> dev.bwr.core.grid.EnergyUnits.mw(be.delivered().averageFE(1200)));
        if (gen)
            s.number("delivered_mwh", "Energy delivered (running total)", "MWh", 0, 1e6, be -> dev.bwr.core.grid.EnergyUnits.mwh(be.delivered().totalFE()));
        if (gen)
            s.number("generated_mw_1s", "Generated power 1 second", "MW", 0, 1500, PowerModuleBlockEntity::generatedMW1s);
        if (gen)
            s.number("generated_fe_tick", "Generated FE last tick", "FE/t", 0, 1.2e8, PowerModuleBlockEntity::generatedFELastTick);
        if (gen)
            s.number("delivered_fe_tick", "Delivered FE last tick", "FE/t", 0, 1.2e8, be -> be.delivered().lastTickFE());
        if (gen)
            s.number("buffer_delta_fe_tick", "Buffer change last tick", "FE/t", -2e9, 2e9, PowerModuleBlockEntity::bufferDeltaFELastTick);
        if (gen)
            s.number("sample_ticks", "Completed samples", "ticks", 0, 1200, be -> be.delivered().sampleTicks());
        if (gen)
            s.bool("window_ready_1s", "One second window ready", be -> be.delivered().sampleTicks()>=20);
        if (gen)
            s.bool("window_ready_1min", "One minute window ready", be -> be.delivered().sampleTicks()>=1200);
        if (gen)
            s.bool("counter_saturated", "Energy counter saturated", be -> be.delivered().saturated());
        if (gen)
            s.bool("on_line", "Generator on line", PowerModuleBlockEntity::onLine);
        if (gen)
            s.number("external_load_mw", "Load reported by an add-on", "MW", 0, 1e6, PowerModuleBlockEntity::externalLoadMW);
        s.number("flow", "Steam flow", "kg/s", 0, 2500, be -> be.flowKgPerS);
        s.number("shaft_mw", "Shaft power", "MW", 0, 1500, be -> be.shaftMW);
        if (gen)
            s.number("electric_mw", "Electrical output", "MW", -1500, 1500, PowerModuleBlockEntity::signedElectricMW);
        s.number("train_mw", "Train power", "MW", 0, 1500, be -> be.trainMW);
        s.number("inlet_pressure", "Inlet pressure", "psia", 0, 1200, be -> be.inletPsia);
        s.number("outlet_pressure", "Outlet pressure", "psia", 0, 1200, be -> be.outletPsia);
        s.number("inlet_temp", "Inlet temperature", "degC", 0, 350, be -> be.inletC);
        s.number("outlet_temp", "Outlet temperature", "degC", 0, 350, be -> be.outletC);
        s.number("water", "Water stored", "kg", 0, PowerModuleBlockEntity.WATER_CAPACITY, PowerModuleBlockEntity::waterStored);
        s.number("stored_fe", "Stored energy", "FE", 0, PowerModuleBlockEntity.ENERGY_CAPACITY, PowerModuleBlockEntity::energyStored);
        s.text("status", "Status", be -> be.status);
            // Turbine auxiliaries (TURBINE-AUX.md). A system the train does not have reads "no signal"; the alarms are readings, nothing trips.
        s.bool("aux_governed", "Auxiliaries govern this train", be -> be.aux().lubeGoverned || be.aux().bowGoverned || be.aux().genGoverned);
        s.number("oil_pressure", "Lube oil pressure", "psig", 0, 40, be -> be.aux().lubeGoverned ? be.aux().oilPsig : Double.NaN);
        s.number("oil_temp", "Lube oil temperature", "degC", 0, 120, be -> be.aux().lubeGoverned ? be.aux().oilC : Double.NaN);
        s.number("oil_level", "Lube oil level", "fraction", 0, 1, be -> be.aux().lubeGoverned ? be.aux().oilLevel : Double.NaN);
        s.number("oil_film", "Bearing oil film", "fraction", 0, 1, be -> be.aux().lubeGoverned ? be.aux().oilFilm : Double.NaN);
            // The lube oil lines (TURBINE-AUX.md, Piping): whether oil reaches THIS section, and (on a piped train) whether its two runs are connected.
        s.boolOrNone("oil_fed", "Lube oil reaches this section's bearings", be -> be.aux().lubeGoverned ? (be.aux().oilFed ? 1 : 0) : Double.NaN);
        s.boolOrNone("oil_supply_piped", "Supply run joins a pump discharge (piped train)", be -> be.aux().lubeGoverned && be.aux().oilPiped ? (be.aux().oilSupplyPiped ? 1 : 0) : Double.NaN);
        s.boolOrNone("oil_drain_piped", "Drain run joins a tank return (piped train)", be -> be.aux().lubeGoverned && be.aux().oilPiped ? (be.aux().oilDrainPiped ? 1 : 0) : Double.NaN);
        s.number("bearing_temp", "Bearing temperature", "degC", 0, 200, be -> be.aux().lubeGoverned ? be.bearingC : Double.NaN);
        s.number("vibration", "Shaft vibration", "mm/s", 0, 30, be -> be.aux().bowGoverned ? be.vibration : Double.NaN);
        if (!gen)
            s.number("rotor_temp", "Rotor temperature", "degC", 0, 400, be -> be.aux().bowGoverned && !be.block().generator() ? be.rotorC : Double.NaN);
        if (!gen)
            s.number("rotor_bow", "Rotor bow", "fraction", 0, 1, be -> be.aux().bowGoverned && !be.block().generator() ? be.bow() : Double.NaN);
        if (gen)
            s.boolOrNone("turning_gear", "Turning gear engaged", be -> be.block().generator() ? (be.turningGear() ? 1 : 0) : Double.NaN);
        if (gen)
            s.boolOrNone("turning_gear_rolling", "Turning gear rolling the shaft", be -> be.block().generator() ? (be.aux().gearRolling ? 1 : 0) : Double.NaN);
        if (gen)
            s.number("winding_temp", "Generator winding temperature", "degC", 0, 250, be -> be.block().generator() && be.aux().genGoverned ? be.windingC : Double.NaN);
        if (gen)
            s.number("stator_flow", "Stator water flow", "fraction", 0, 1, be -> be.block().generator() && be.aux().genGoverned ? be.aux().statorFlow : Double.NaN);
        if (gen)
            s.number("h2_pressure", "Hydrogen pressure", "psig", 0, 40, be -> be.block().generator() && be.aux().genGoverned ? be.aux().h2Psig : Double.NaN);
        if (gen)
            s.number("coolant_temp", "Generator coolant temperature", "degC", 0, 150, be -> be.block().generator() && be.aux().genGoverned ? be.aux().coolantC : Double.NaN);
        s.boolOrNone("oil_pressure_alarm", "Oil pressure alarm", be -> be.aux().lubeGoverned ? (be.aux().oilPressureAlarm ? 1 : 0) : Double.NaN);
            // The bearing oil flow (delivered over what the speed needs) and its alarms, annunciator-ready like the pressure alarm (TURBINE-AUX.md, Bearing oil flow).
        s.number("oil_flow", "Bearing oil flow (delivered over needed; 1 is just enough)", "fraction", 0, 1.5, be -> be.aux().lubeGoverned ? be.aux().oilFlow : Double.NaN);
        s.boolOrNone("oil_flow_good", "Bearing oil flow good (100 % or more)", be -> be.aux().lubeGoverned ? (be.aux().oilFlowGood ? 1 : 0) : Double.NaN);
        s.boolOrNone("oil_flow_low_alarm", "Bearing oil flow low alarm (under 90 %)", be -> be.aux().lubeGoverned ? (be.aux().oilFlowLowAlarm ? 1 : 0) : Double.NaN);
        s.boolOrNone("oil_flow_very_low_alarm", "Bearing oil flow very low alarm (70 % or under)", be -> be.aux().lubeGoverned ? (be.aux().oilFlowVeryLowAlarm ? 1 : 0) : Double.NaN);
        s.boolOrNone("oil_flow_restricted", "The filter housings hold the pumps back", be -> be.aux().lubeGoverned && be.aux().oilTank ? (be.aux().oilFlowRestricted ? 1 : 0) : Double.NaN);
        s.number("oil_cleanliness", "Lube oil cleanliness (particulate index; 0.2 is the oil the plant has always run)", "fraction", 0, 1, be -> be.aux().lubeGoverned && be.aux().oilTank ? be.aux().oilCleanliness : Double.NaN);
        s.boolOrNone("oil_level_alarm", "Oil level alarm", be -> be.aux().lubeGoverned ? (be.aux().oilLevelAlarm ? 1 : 0) : Double.NaN);
        s.boolOrNone("oil_temp_alarm", "Oil temperature alarm", be -> be.aux().lubeGoverned ? (be.aux().oilTempAlarm ? 1 : 0) : Double.NaN);
        s.boolOrNone("bearing_alarm", "Bearing temperature alarm", be -> be.aux().lubeGoverned ? (be.aux().bearingAlarm ? 1 : 0) : Double.NaN);
        s.boolOrNone("vibration_alarm", "Vibration alarm", be -> be.aux().bowGoverned ? (be.aux().vibrationAlarm ? 1 : 0) : Double.NaN);
        if (gen)
            s.boolOrNone("winding_alarm", "Winding temperature alarm", be -> be.block().generator() && be.aux().genGoverned ? (be.aux().windingAlarm ? 1 : 0) : Double.NaN);
        if (gen)
            s.boolOrNone("h2_alarm", "Hydrogen pressure alarm", be -> be.block().generator() && be.aux().genGoverned ? (be.aux().h2Alarm ? 1 : 0) : Double.NaN);
            // The Oil Filter Housing on the train's Main Oil Tank (TURBINE-AUX.md): "no signal" on a train whose tank has none.
        s.boolOrNone("oil_conditioner_running", "A Lube Oil Conditioner serves the tank and is running (no signal without one)", be -> be.aux().lubeGoverned && be.aux().conditioner ? (be.aux().conditionerRunning ? 1 : 0) : Double.NaN);
        s.number("oil_filter_life", "Oil filter cartridge life left", "fraction", 0, 1, be -> be.aux().lubeGoverned && be.aux().filterHousing ? be.aux().filterLife : Double.NaN);
        s.number("oil_filter_dp", "Oil filter pressure drop", "psi", 0, 25, be -> be.aux().lubeGoverned && be.aux().filterHousing ? be.aux().filterDpPsi : Double.NaN);
        s.boolOrNone("oil_filter_bypass", "Oil filter bypass open (slot empty or cartridge full)", be -> be.aux().lubeGoverned && be.aux().filterHousing ? (be.aux().filterBypass ? 1 : 0) : Double.NaN);
        s.boolOrNone("oil_filter_alarm", "Oil filter change due", be -> be.aux().lubeGoverned && be.aux().filterHousing ? (be.aux().filterAlarm ? 1 : 0) : Double.NaN);
            // A wrecked casing and a fire (TURBINE-MAINTENANCE.md): readings for a panel or a program; nothing acts on them.
        s.bool("fire", "Turbine fire", PowerModuleBlockEntity::burning);
        s.number("fire_fuel", "Fire fuel left (oil L, hydrogen kg)", "", 0, 20_000, PowerModuleBlockEntity::fireFuel);
        if (!gen)
            s.bool("wrecked", "Casing wrecked (burst or shaft out)", PowerModuleBlockEntity::wrecked);
        if (!gen)
            s.number("wreck", "Wreck: 0 sound, 1 holed, 2 burst, 3 shaft out", "", 0, 3, PowerModuleBlockEntity::wreck);
        if (gen)
            s.toggle("turning_gear", "Turning gear on / off", (be, v) -> be.setTurningGear(v >= 0.5));
        return s;
    }

    static final Schema<PowerModuleBlockEntity> GENERATOR = buildPowerModule(true);
    static final Schema<PowerModuleBlockEntity> TURBINE = buildPowerModule(false);

    static dev.bwr.mod.signal.SignalProvider powerModule(PowerModuleBlockEntity be) { return be.block().generator() ? GENERATOR.bind(be) : TURBINE.bind(be); }

    /** The Lube Oil Valve: its two limit switches, its position (12 steps) and the commands (TURBINE-AUX.md). */
    static final Schema<dev.bwr.mod.power.LubeOilValveBlockEntity> LUBE_OIL_VALVE = new Schema<dev.bwr.mod.power.LubeOilValveBlockEntity>()
            .bool("open", "Open limit switch made (valve open)", dev.bwr.mod.power.LubeOilValveBlockEntity::limitOpen)
            .bool("closed", "Closed limit switch made (valve shut)", dev.bwr.mod.power.LubeOilValveBlockEntity::limitClosed)
            .number("position", "Valve position", "fraction open", 0, 1, dev.bwr.mod.power.LubeOilValveBlockEntity::position)
            .level("step", "Valve step (0 shut to 11 wide open)", "notch", 0, dev.bwr.mod.power.LubeOilValveBlock.MAX_STEP, be -> (double) be.step())
            .toggle("open", "Open / close", (be, v) -> { be.setOpen(v >= 0.5); return true; })
            .command("step", "Set the step (0 shut to 11 wide open)", Kind.LEVEL, 0, dev.bwr.mod.power.LubeOilValveBlock.MAX_STEP,
                    (be, v) -> { be.setStep((int) Math.round(v)); return true; });

    /** The Main Oil Tank. Its pumps are the player's switches. */
    static final Schema<TurbineAuxBlockEntity> OIL_TANK = new Schema<TurbineAuxBlockEntity>()
            .bool("attached", "Attached to a train", be -> be.module() != null)
            .bool("discharge_piped", "Discharge piped to a bearing header", TurbineAuxBlockEntity::dischargePiped)
            .bool("ac_pump", "AC pump switched on", TurbineAuxBlockEntity::acPumpOn)
            .bool("dc_pump", "DC pump switched on", TurbineAuxBlockEntity::dcPumpOn)
            .bool("ac_running", "AC pump running", TurbineAuxBlockEntity::acRunning)
            .bool("dc_running", "DC pump running", TurbineAuxBlockEntity::dcRunning)
            .number("oil_level", "Oil level", "fraction", 0, 1, TurbineAuxBlockEntity::oilFraction)
            .number("oil_litres", "Oil in the tank", "L", 0, dev.bwr.core.turbine.TurbineAux.OIL_TANK_L, TurbineAuxBlockEntity::oilLitres)
            .number("oil_temp", "Oil temperature", "degC", 0, 120, TurbineAuxBlockEntity::oilC)
            .number("oil_pressure", "Header pressure", "psig", 0, 40, TurbineAuxBlockEntity::psig)
            .number("oil_film", "Bearing oil film", "fraction", 0, 1, TurbineAuxBlockEntity::film)
            .number("cooler_duty", "Oil cooler duty", "kW", 0, 5000, TurbineAuxBlockEntity::coolerKw)
            .number("cold_water", "Cold cooling water", "kg", 0, TurbineAuxBlockEntity.WATER_CAPACITY, TurbineAuxBlockEntity::coldKg)
            .number("hot_water", "Warmed cooling water", "kg", 0, TurbineAuxBlockEntity.WATER_CAPACITY, TurbineAuxBlockEntity::hotKg)
            .number("ac_fe", "AC bus stored", "FE", 0, TurbineAuxBlockEntity.AC_CAPACITY_FE, TurbineAuxBlockEntity::acFe)
            .number("dc_fe", "DC bus stored", "FE", 0, TurbineAuxBlockEntity.DC_CAPACITY_FE, TurbineAuxBlockEntity::dcFe)
            // The housing against this tank, if it has one: "no signal" otherwise (TURBINE-AUX.md).
            .bool("filter_housing", "Oil filter housing fitted", be -> be.oilFilter() != null)
            .number("filter_life", "Oil filter cartridge life left", "fraction", 0, 1, be -> be.oilFilter() != null ? be.oilFilter().filterLife() : Double.NaN)
            .number("filter_dp", "Oil filter pressure drop", "psi", 0, 25, be -> be.oilFilter() != null ? be.oilFilter().filterDpPsi() : Double.NaN)
            .boolOrNone("filter_bypass", "Oil filter bypass open (slot empty or cartridge full)", be -> be.oilFilter() != null ? (be.oilFilter().filterBypass() ? 1 : 0) : Double.NaN)
            .number("oil_cleanliness", "Lube oil cleanliness (particulate index; 0.2 is the oil the plant has always run)", "fraction", 0, 1, TurbineAuxBlockEntity::cleanliness)
            .boolOrNone("flow_limited", "The filter housings hold the pumps back", be -> be.flowLimited() ? 1 : 0)
            .number("filter_flow_limit", "Flow the filter housings in the discharge run pass (of a train's rated flow; no signal when nothing limits it)", "fraction", 0, 3,
                    be -> Double.isFinite(be.filterCapacity()) ? be.filterCapacity() : Double.NaN)
            .number("oil_flow", "Bearing oil flow of the train (delivered over needed)", "fraction", 0, 1.5, be -> tankFlow(be, 0))
            .boolOrNone("oil_flow_good", "Bearing oil flow good (100 % or more)", be -> tankFlow(be, 1))
            .boolOrNone("oil_flow_low_alarm", "Bearing oil flow low alarm (under 90 %)", be -> tankFlow(be, 2))
            .boolOrNone("oil_flow_very_low_alarm", "Bearing oil flow very low alarm (70 % or under)", be -> tankFlow(be, 3))
            .bool("conditioner", "A Lube Oil Conditioner serves this tank", be -> be.conditioner() != null)
            .boolOrNone("conditioner_running", "The conditioner is running", be -> be.conditioner() != null ? (be.conditioner().conditionerRunning() ? 1 : 0) : Double.NaN)
            .toggle("ac_pump", "AC pump on / off", (be, v) -> { be.setAcPump(v >= 0.5); return true; })
            .toggle("dc_pump", "DC pump on / off", (be, v) -> { be.setDcPump(v >= 0.5); return true; });

    /** The Oil Filter Housing: readings only; the cartridge is changed by hand. */
    static final Schema<TurbineAuxBlockEntity> OIL_FILTER = new Schema<TurbineAuxBlockEntity>()
            .bool("attached", "Serves a Main Oil Tank (bolted on it, or on its return line)", be -> be.tank() != null)
            .bool("on_supply_line", "On a supply run: it passes oil and filters nothing (filters belong on the tank's return line)", TurbineAuxBlockEntity::onSupplyLine)
            // The duplex filter (TURBINE-AUX.md): the transfer valve, and each side's cartridge. The readings without a side are the side in service.
            .level("selected_side", "Transfer valve: side in service (0 side A, 1 side B)", "side", 0, 1, TurbineAuxBlockEntity::sideInService)
            .bool("a_cartridge", "Side A holds a cartridge", be -> be.hasCartridge(0))
            .number("a_life", "Side A cartridge life left", "fraction", 0, 1, be -> be.filterLife(0))
            .number("a_dp", "Side A pressure drop", "psi", 0, 25, be -> be.filterDpPsi(0))
            .bool("a_change_due", "Side A needs a change (empty, full or at the change pressure drop)", be -> be.filterChangeDue(0))
            .bool("b_cartridge", "Side B holds a cartridge", be -> be.hasCartridge(1))
            .number("b_life", "Side B cartridge life left", "fraction", 0, 1, be -> be.filterLife(1))
            .number("b_dp", "Side B pressure drop", "psi", 0, 25, be -> be.filterDpPsi(1))
            .bool("b_change_due", "Side B needs a change (empty, full or at the change pressure drop)", be -> be.filterChangeDue(1))
            .bool("cartridge", "The side in service holds a cartridge", TurbineAuxBlockEntity::hasCartridge)
            .number("filter_life", "Cartridge life left", "fraction", 0, 1, TurbineAuxBlockEntity::filterLife)
            .number("filter_dp", "Pressure drop across the cartridge", "psi", 0, 25, TurbineAuxBlockEntity::filterDpPsi)
            .bool("filter_bypass", "Bypass open (slot empty or cartridge full)", TurbineAuxBlockEntity::filterBypass)
            .bool("change_due", "The side in service needs a change", TurbineAuxBlockEntity::filterChangeDue)
            // Cartridge grades (TURBINE-AUX.md): 0 coarse, 1 standard, 2 fine; no signal with no cartridge.
            .number("grade", "Grade of the cartridge in service (0 coarse, 1 standard, 2 fine)", "grade", 0, 2, be -> be.hasCartridge() ? be.grade() : Double.NaN)
            .number("a_grade", "Grade of side A's cartridge", "grade", 0, 2, be -> be.hasCartridge(0) ? be.grade(0) : Double.NaN)
            .number("b_grade", "Grade of side B's cartridge", "grade", 0, 2, be -> be.hasCartridge(1) ? be.grade(1) : Double.NaN)
            .number("flow_capacity", "Flow the cartridge in service passes (of a train's rated flow; no signal when it does not limit)", "fraction", 0, 3,
                    be -> be.hasCartridge() && Double.isFinite(be.flowCapacity()) ? be.flowCapacity() : Double.NaN)
            .number("oil_flow", "Bearing oil flow of the train this housing's tank serves", "fraction", 0, 1.5, be -> tankFlow(be.tank(), 0))
            .boolOrNone("oil_flow_low_alarm", "Bearing oil flow low alarm (under 90 %)", be -> tankFlow(be.tank(), 2))
            .boolOrNone("oil_flow_very_low_alarm", "Bearing oil flow very low alarm (70 % or under)", be -> tankFlow(be.tank(), 3))
            .command("selected_side", "Transfer valve (0 side A, 1 side B)", Kind.LEVEL, 0, 1, (be, v) -> { be.selectSide(v >= 0.5); return true; });

    /** The Lube Oil Conditioner: read-only readings and its start switch. */
    static final Schema<TurbineAuxBlockEntity> CONDITIONER = new Schema<TurbineAuxBlockEntity>()
            .bool("attached", "Serves a Main Oil Tank (bolted on it, or piped to its suction outlet and fill connection)", be -> be.tank() != null)
            .bool("on", "Switched on", TurbineAuxBlockEntity::conditionerOn)
            .bool("running", "Running (on, fed, oil passing)", TurbineAuxBlockEntity::conditionerRunning)
            .number("fe", "FE stored", "FE", 0, TurbineAuxBlockEntity.AC_CAPACITY_FE, TurbineAuxBlockEntity::acFe)
            .number("degradation_factor", "Share of the oil's degradation that remains", "fraction", 0, 1,
                    be -> dev.bwr.core.turbine.TurbineAux.conditionerFactor(be.conditionerRunning()))
            .toggle("on", "Start / stop", (be, v) -> { be.setConditioner(v >= 0.5); return true; });

    /** The feed pump turbine's AC auxiliary oil pump: readings and its start switch. */
    static final Schema<TurbineAuxBlockEntity> RFT_OIL_PUMP = new Schema<TurbineAuxBlockEntity>()
            .bool("attached", "Suction piped to a Main Oil Tank's suction outlet", be -> !be.rftTanks(false).isEmpty())
            .bool("on", "Switched on", TurbineAuxBlockEntity::rftPumpOn)
            .bool("running", "Running (on, fed, oil at its suction, a turbine on its discharge)", TurbineAuxBlockEntity::rftPumpRunning)
            .number("fe", "FE stored", "FE", 0, TurbineAuxBlockEntity.AC_CAPACITY_FE, TurbineAuxBlockEntity::acFe)
            .number("suction", "Suction (0 no oil or line shut, 1 full)", "fraction", 0, 1, TurbineAuxBlockEntity::rftSuction)
            .toggle("on", "Start / stop", (be, v) -> { be.setRftPump(v >= 0.5); return true; });

    /** The Shaft-Driven Main Oil Pump: no switch, it turns with the shaft. */
    static final Schema<TurbineAuxBlockEntity> SHAFT_PUMP = new Schema<TurbineAuxBlockEntity>()
            .bool("attached", "On a generator shaft end", be -> be.module() != null)
            .bool("suction_piped", "Suction piped to a tank", TurbineAuxBlockEntity::suctionPiped)
            .bool("discharge_piped", "Discharge piped to a bearing header", TurbineAuxBlockEntity::dischargePiped)
            .number("delivery", "Delivery", "fraction", 0, 1, be -> be.module() == null ? 0 : dev.bwr.core.turbine.TurbineAux.shaftPumpFlow(be.module().rpm));

    /** The Generator Cooling Skid. */
    static final Schema<TurbineAuxBlockEntity> GEN_COOLING = new Schema<TurbineAuxBlockEntity>()
            .bool("attached", "Attached to a generator", be -> be.module() != null)
            .bool("stator_pumps", "Stator pumps switched on", TurbineAuxBlockEntity::statorPumpsOn)
            .bool("stator_running", "Stator pumps running", TurbineAuxBlockEntity::statorRunning)
            .number("stator_flow", "Stator water flow", "fraction", 0, 1, TurbineAuxBlockEntity::statorFlow)
            .number("h2_pressure", "Hydrogen pressure", "psig", 0, 40, TurbineAuxBlockEntity::h2Psig)
            .number("h2_kg", "Hydrogen in the casing", "kg", 0, dev.bwr.core.turbine.TurbineAux.H2_FULL_KG, TurbineAuxBlockEntity::h2Kg)
            .number("coolant_temp", "Coolant temperature", "degC", 0, 150, TurbineAuxBlockEntity::coolantC)
            .number("winding_temp", "Winding temperature", "degC", 0, 250, be -> be.module() == null ? Double.NaN : be.module().windingC)
            .number("cooler_duty", "Cooler duty", "kW", 0, 30000, TurbineAuxBlockEntity::coolerKw)
            .number("cold_water", "Cold cooling water", "kg", 0, TurbineAuxBlockEntity.WATER_CAPACITY, TurbineAuxBlockEntity::coldKg)
            .number("hot_water", "Warmed cooling water", "kg", 0, TurbineAuxBlockEntity.WATER_CAPACITY, TurbineAuxBlockEntity::hotKg)
            .number("supply_fe", "Pump supply stored", "FE", 0, TurbineAuxBlockEntity.AC_CAPACITY_FE, TurbineAuxBlockEntity::acFe)
            .toggle("stator_pumps", "Stator pumps on / off", (be, v) -> { be.setStatorPumps(v >= 0.5); return true; });

    static dev.bwr.mod.signal.SignalProvider aux(TurbineAuxBlockEntity be) {
        return switch (be.kind()) {
            case LUBE_OIL -> OIL_TANK.bind(be);
            case SHAFT_PUMP -> SHAFT_PUMP.bind(be);
            case GEN_COOLING -> GEN_COOLING.bind(be);
            case OIL_FILTER -> OIL_FILTER.bind(be);
            case CONDITIONER -> CONDITIONER.bind(be);
            case RFT_OIL_PUMP -> RFT_OIL_PUMP.bind(be);
        };
    }
}
