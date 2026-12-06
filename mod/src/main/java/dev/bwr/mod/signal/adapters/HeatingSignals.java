package dev.bwr.mod.signal.adapters;

import dev.bwr.mod.heating.FeedwaterHeaterBlockEntity;
import dev.bwr.mod.heating.MoistureSeparatorReheaterBlockEntity;
import dev.bwr.mod.signal.Schema;

/**
 * The feedwater heaters and the moisture separator reheater: what the machine is doing, and the one switch the player has on it,
 * taking it in or out of service (isolating its extraction steam and bypassing its water or steam). Nothing here acts on its own.
 */
final class HeatingSignals {
    private HeatingSignals() {}

    static final Schema<FeedwaterHeaterBlockEntity> HEATER = new Schema<FeedwaterHeaterBlockEntity>()
            .number("inlet_temperature", "Feedwater in", "degC", 0, 250, FeedwaterHeaterBlockEntity::inletC)
            .number("outlet_temperature", "Feedwater out", "degC", 0, 250, FeedwaterHeaterBlockEntity::outletC)
            .number("ttd", "Terminal temperature difference", "degC", 0, 50, FeedwaterHeaterBlockEntity::ttdC)
            .number("dca", "Drain cooler approach", "degC", 0, 50, FeedwaterHeaterBlockEntity::dcaC)
            .number("shell_pressure", "Shell pressure", "psia", 0, 400, FeedwaterHeaterBlockEntity::shellPsia)
            .number("shell_level", "Shell level (0.5 is the normal band)", "fraction", 0, 1, FeedwaterHeaterBlockEntity::level)
            .number("extraction_flow", "Extraction steam", "kg/s", 0, 300, FeedwaterHeaterBlockEntity::extractionKgPerS)
            .number("steam_supply", "Share of the steam it wants that it gets", "fraction", 0, 1, FeedwaterHeaterBlockEntity::steamSupply)
            .number("drain_flow", "Cascade out", "kg/s", 0, 1000, FeedwaterHeaterBlockEntity::drainKgPerS)
            .number("drain_enthalpy", "Cascade out enthalpy", "kJ/kg", 0, 1500, FeedwaterHeaterBlockEntity::drainOutKJPerKg)
            .number("drain_temperature", "Cascade out temperature", "degC", 0, 300, FeedwaterHeaterBlockEntity::drainOutC)
            .number("drain_in_flow", "Cascade in (heater above and MSR)", "kg/s", 0, 1000, FeedwaterHeaterBlockEntity::drainInKgPerS)
            .number("drain_in_enthalpy", "Cascade in enthalpy", "kJ/kg", 0, 1500, FeedwaterHeaterBlockEntity::drainInKJPerKg)
            .number("valve_opening", "Steam valve in the cascade line (1 with none)", "fraction", 0, 1, FeedwaterHeaterBlockEntity::valveOpening)
            .number("valve_passed_flow", "Cascade passed on by the valve", "kg/s", 0, 1000, FeedwaterHeaterBlockEntity::passedKgPerS)
            .number("valve_bypass_flow", "Cascade held back by the valve, sent to the condenser", "kg/s", 0, 1000, FeedwaterHeaterBlockEntity::bypassKgPerS)
            .bool("in_service", "In service", FeedwaterHeaterBlockEntity::inService)
            .bool("water_piped", "Feedwater flanges piped", FeedwaterHeaterBlockEntity::feedwaterConnected)
            .bool("steam_piped", "Extraction steam piped to an HP turbine", FeedwaterHeaterBlockEntity::steamConnected)
            .bool("drain_piped", "Cascade out piped to a heater or a condenser", FeedwaterHeaterBlockEntity::drainConnected)
            .toggle("in_service", "Take in / out of service", (be, v) -> { be.setInService(v >= 0.5); return true; });

    static final Schema<MoistureSeparatorReheaterBlockEntity> MSR = new Schema<MoistureSeparatorReheaterBlockEntity>()
            .number("inlet_quality", "Steam quality in", "%", 0, 100, be -> 100 * be.inletQuality())
            .number("outlet_quality", "Steam quality out", "%", 0, 100, be -> 100 * be.outletQuality())
            .number("inlet_temperature", "Steam temperature in", "degC", 0, 350, MoistureSeparatorReheaterBlockEntity::inletC)
            .number("outlet_temperature", "Steam temperature out", "degC", 0, 350, MoistureSeparatorReheaterBlockEntity::outletC)
            .number("reheat_steam_flow", "Heating steam", "kg/s", 0, 200, MoistureSeparatorReheaterBlockEntity::reheatSteamKgPerS)
            .number("separated_flow", "Water removed", "kg/s", 0, 400, MoistureSeparatorReheaterBlockEntity::separatedKgPerS)
            .number("reheat_power", "Reheat duty", "MW", 0, 500, MoistureSeparatorReheaterBlockEntity::reheatMW)
            .number("valve_opening", "Narrowest steam valve in the outlet lines (1 with none)", "fraction", 0, 1, MoistureSeparatorReheaterBlockEntity::valveOpening)
            .number("valve_passed_flow", "Outlets passed on by the valves", "kg/s", 0, 1000, MoistureSeparatorReheaterBlockEntity::passedKgPerS)
            .number("valve_bypass_flow", "Outlets held back by the valves, sent to the condenser", "kg/s", 0, 1000, MoistureSeparatorReheaterBlockEntity::bypassKgPerS)
            .bool("in_service", "In service", MoistureSeparatorReheaterBlockEntity::inService)
            .bool("heating_steam_piped", "Heating steam piped", MoistureSeparatorReheaterBlockEntity::heatingSteamConnected)
            .bool("live_steam", "Heated with live steam", MoistureSeparatorReheaterBlockEntity::liveHeatingSteam)
            .number("separator_outlet_enthalpy", "Separator outlet enthalpy", "kJ/kg", 0, 1500, MoistureSeparatorReheaterBlockEntity::separatorKJPerKg)
            .number("reheater_outlet_flow", "Reheater outlet", "kg/s", 0, 200, MoistureSeparatorReheaterBlockEntity::reheaterOutletKgPerS)
            .number("reheater_outlet_pressure", "Reheater outlet pressure", "psia", 0, 1500, MoistureSeparatorReheaterBlockEntity::reheaterOutletPsia)
            .number("reheater_outlet_enthalpy", "Reheater outlet enthalpy", "kJ/kg", 0, 1500, MoistureSeparatorReheaterBlockEntity::reheaterOutletKJPerKg)
            .bool("drain_piped", "An outlet is piped to a heater or a condenser", MoistureSeparatorReheaterBlockEntity::drainConnected)
            .toggle("in_service", "Take in / out of service", (be, v) -> { be.setInService(v >= 0.5); return true; });
}
