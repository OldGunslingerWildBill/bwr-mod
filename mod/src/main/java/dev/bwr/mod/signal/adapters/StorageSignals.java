package dev.bwr.mod.signal.adapters;

import dev.bwr.core.eccs.BoronSolution;
import dev.bwr.mod.cask.CaskBlockEntity;
import dev.bwr.mod.containment.HydrogenRecombinerBlockEntity;
import dev.bwr.mod.eccs.SlcTankBlockEntity;
import dev.bwr.mod.reactor.CavityDrainPortBlockEntity;
import dev.bwr.mod.reactor.CavityFillPortBlockEntity;
import dev.bwr.mod.signal.Schema;
import dev.bwr.mod.spentfuel.SpentFuelPoolBlockEntity;
import dev.bwr.mod.text.BwrText;
import dev.bwr.mod.water.WaterDischargeBlockEntity;

import java.util.Map;
import java.util.function.ToDoubleFunction;

/**
 * Spent fuel storage and the odd single machines: the dry cask, the spent fuel pool, the SLC tank, the water discharge, the cavity
 * drain and fill ports and the hydrogen recombiner. The readings and orders are those of their computer faces. A "-1" in a time
 * means it never happens at the present heat and cooling, as on the computer face.
 */
final class StorageSignals {
    private StorageSignals() {}

    private static ToDoubleFunction<CaskBlockEntity> cask(java.util.function.ToDoubleFunction<CaskBlockEntity.Status> f) {
        return be -> f.applyAsDouble(be.status());
    }

    static final Schema<CaskBlockEntity> CASK = new Schema<CaskBlockEntity>()
            .bool("sealed", "Canister sealed", CaskBlockEntity::sealed)
            .bool("in_water", "Standing in the pool", be -> be.status().inWater())
            .number("assemblies", "Fuel assemblies loaded", "assemblies", 0, 68, cask(CaskBlockEntity.Status::assemblies))
            .number("heat", "Decay heat", "kW", 0, 100, cask(CaskBlockEntity.Status::heatKw))
            .number("cladding_temperature", "Hottest fuel cladding", "degC", 0, 500, cask(CaskBlockEntity.Status::claddingC))
            .number("cladding_limit", "Cladding temperature limit", "degC", 0, 500, cask(CaskBlockEntity.Status::limitC))
            .number("shell_temperature", "Canister shell", "degC", 0, 400, cask(CaskBlockEntity.Status::shellC))
            .number("surface_temperature", "Outer surface", "degC", 0, 400, cask(CaskBlockEntity.Status::surfaceC))
            .number("air_in_temperature", "Cooling air in", "degC", 0, 100, cask(CaskBlockEntity.Status::airInC))
            .number("air_out_temperature", "Cooling air out", "degC", 0, 300, cask(CaskBlockEntity.Status::airOutC))
            .number("air_flow", "Cooling air flow", "kg/s", 0, 10, cask(CaskBlockEntity.Status::airKgPerS))
            .number("inlets_open", "Air inlets open (of 4)", "vents", 0, 4, cask(CaskBlockEntity.Status::inletsOpen))
            .number("outlets_open", "Air outlets open (of 4)", "vents", 0, 4, cask(CaskBlockEntity.Status::outletsOpen))
            .number("water_over_fuel", "Water over the fuel", "m", 0, 10, cask(CaskBlockEntity.Status::waterCoverM))
            .number("seconds_to_limit", "Seconds until the cladding limit (-1 = never)", "s", -1, 1e7,
                    be -> { double s = be.status().secondsToLimit(); return Double.isInfinite(s) ? -1.0 : s; })
            .toggle("sealed", "Seal / unseal the canister (as the screen's button)", (be, v) -> be.setSealed(v >= 0.5) == null);

    static final Schema<SpentFuelPoolBlockEntity> SPENT_FUEL_POOL = new Schema<SpentFuelPoolBlockEntity>()
            .bool("formed", "Pool formed", SpentFuelPoolBlockEntity::isFormed)
            .number("level", "Pool level", "fraction", 0, 1, be -> { var v = be.summary(); return v.formed() && v.capacityKg() > 0 ? v.massKg() / v.capacityKg() : Double.NaN; })
            .number("level_m", "Water depth", "m", 0, 30, be -> be.summary().levelM())
            .number("temperature", "Pool temperature", "degC", 0, 150, be -> be.summary().temperatureC())
            .number("water_above_fuel", "Water above the fuel", "m", -10, 30, be -> be.summary().waterAboveFuelM())
            .number("assemblies", "Fuel assemblies stored", "assemblies", 0, 8192, be -> be.summary().assemblies())
            .number("decay_heat", "Decay heat", "kW", 0, 50000, be -> be.summary().decayW() / 1000.0)
            .number("cooling_power", "Cooling", "kW", 0, 50000, be -> be.summary().coolingW() / 1000.0)
            .number("evaporation", "Evaporation", "kg/s", 0, 50, be -> be.summary().evaporationKgPerS())
            .number("boil_off", "Boil off", "kg/s", 0, 100, be -> be.summary().boilKgPerS())
            .number("seconds_to_boil", "Seconds until boiling (-1 = never)", "s", -1, 1e7, be -> never(be.summary().secondsToBoil()))
            .number("seconds_to_uncover", "Seconds until the fuel is uncovered (-1 = never)", "s", -1, 1e7, be -> never(be.summary().secondsToUncover()))
            .bool("boiling", "Boiling", be -> be.summary().temperatureC() >= 99.9)
            .bool("fuel_uncovered", "Fuel uncovered", be -> be.summary().uncoveredDecayW() > 0.0)
            .bool("cooling_switched_on", "Cooling pump switched on", SpentFuelPoolBlockEntity::coolingEnabled)
            .bool("cooling_running", "Cooling pump running", SpentFuelPoolBlockEntity::coolingRunning)
            .number("damaged_assemblies", "Damaged assemblies", "assemblies", 0, 8192, be -> be.summary().damaged())
            .number("burning_assemblies", "Burning assemblies", "assemblies", 0, 8192, be -> be.summary().burning())
            .toggle("cooling", "Cooling pump on / off", (be, v) -> { be.setCoolingEnabled(v >= 0.5); return true; });

    private static double never(double seconds) { return Double.isInfinite(seconds) || Double.isNaN(seconds) ? -1.0 : seconds; }

    static final Schema<SlcTankBlockEntity> SLC = new Schema<SlcTankBlockEntity>()
            .bool("ready", "Tank complete", SlcTankBlockEntity::ready)
            .number("solution_kg", "Solution held", "kg", 0, BoronSolution.CAPACITY_KG, be -> be.solution().massKg())
            .number("level", "Tank level", "fraction", 0, 1, be -> be.solution().massKg() / BoronSolution.CAPACITY_KG)
            .number("borate", "Borate in the solution", "kg", 0, BoronSolution.CAPACITY_KG * BoronSolution.MAX_BORATE_FRACTION, be -> be.solution().borateKg())
            .number("boron", "Boron concentration", "ppm", 0, 25_000, be -> be.solution().boronFraction() * 1e6)
            .number("temperature", "Solution temperature", "degC", 0, 100, be -> be.solution().temperatureC());

    static final Schema<WaterDischargeBlockEntity> WATER_DISCHARGE = new Schema<WaterDischargeBlockEntity>()
            .bool("enabled", "Open", WaterDischargeBlockEntity::enabled)
            .bool("mouth_clear", "Facing open water", WaterDischargeBlockEntity::clearMouth)
            .number("flow", "Discharge flow", "kg/s", 0, WaterDischargeBlockEntity.KG_PER_TICK * 20.0, WaterDischargeBlockEntity::flowKgPerS)
            .number("temperature", "Discharge temperature", "degC", 0, 200, WaterDischargeBlockEntity::temperatureC)
            .number("discharged", "Water discharged (running total)", "kg", 0, 1e9, WaterDischargeBlockEntity::totalKg)
            .number("heat_discharged", "Heat discharged (running total)", "MJ", 0, 1e9, be -> be.heatKJ() / 1000.0)
            .toggle("enabled", "Open / close", (be, v) -> { be.setEnabled(v >= 0.5); return true; });

    static final Schema<CavityDrainPortBlockEntity> CAVITY_DRAIN = new Schema<CavityDrainPortBlockEntity>()
            .bool("draining", "Draining the well", be -> be.state() == CavityDrainPortBlockEntity.State.DRAINING)
            .text("state", "What the port is doing", be -> BwrText.english(be.state().text()))
            .number("flow", "Drain flow", "kg/s", 0, 5000, CavityDrainPortBlockEntity::flowKgPerS)
            .number("depth", "Water over the port", "m", 0, 30, CavityDrainPortBlockEntity::depthM)
            .number("head", "Head to the tank", "m", -50, 50, CavityDrainPortBlockEntity::headM)
            .number("valve_opening", "Line valve opening", "fraction open", 0, 1, CavityDrainPortBlockEntity::lineOpening)
            .number("valves", "Valves on the line", "valves", 0, 16, CavityDrainPortBlockEntity::valveCount)
            .number("drained", "Water drained (running total)", "kg", 0, 1e9, CavityDrainPortBlockEntity::totalKg);

    static final Schema<CavityFillPortBlockEntity> CAVITY_FILL = new Schema<CavityFillPortBlockEntity>()
            .bool("filling", "Filling the well", be -> be.state() == CavityFillPortBlockEntity.State.FILLING)
            .text("state", "What the port is doing", be -> BwrText.english(be.state().text()))
            .number("flow", "Fill flow", "kg/s", 0, 5000, CavityFillPortBlockEntity::flowKgPerS)
            .number("head", "Head from the tank", "m", -50, 50, CavityFillPortBlockEntity::headM)
            .number("valve_opening", "Line valve opening", "fraction open", 0, 1, CavityFillPortBlockEntity::lineOpening)
            .number("valves", "Valves on the line", "valves", 0, 16, CavityFillPortBlockEntity::valveCount)
            .number("filled", "Water supplied (running total)", "kg", 0, 1e9, CavityFillPortBlockEntity::totalKg);

    private static double status(HydrogenRecombinerBlockEntity be, String key) {
        Object v = be.status().get(key);
        return v instanceof Number n ? n.doubleValue() : v instanceof Boolean b ? (b ? 1 : 0) : Double.NaN;
    }

    static final Schema<HydrogenRecombinerBlockEntity> RECOMBINER = new Schema<HydrogenRecombinerBlockEntity>()
            .bool("working", "Working", be -> status(be, "working") == 1)
            .bool("in_formed_room", "In a formed containment room", be -> status(be, "inFormedRoom") == 1)
            .bool("chimney_clear", "Chimney clear above", be -> status(be, "chimneyClear") == 1)
            .number("start_hydrogen", "Starts at room hydrogen of", "%", 0, 100, be -> status(be, "startsAtHydrogenPercent"))
            .number("recombiners_in_room", "Recombiners working in the room", "recombiners", 0, 64, be -> status(be, "recombinersInRoom"))
            .number("room_removal", "Hydrogen removed by the room's recombiners", "kg/h", 0, 1000, be -> status(be, "roomRemovalKgPerHour"))
            .number("drywell_hydrogen", "Drywell hydrogen", "%", 0, 100, be -> status(be, "drywellHydrogenPercent"))
            .number("drywell_oxygen", "Drywell oxygen", "%", 0, 100, be -> status(be, "drywellOxygenPercent"));
}
