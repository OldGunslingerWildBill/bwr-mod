package dev.bwr.mod.signal.adapters;

import dev.bwr.mod.radwaste.*;
import dev.bwr.mod.signal.Schema;

/** The radwaste machines on the signal layer: readings, and the same orders the screens' buttons give (SIGNALS.md). Nothing here acts by itself. */
final class RadwasteSignals {
    private RadwasteSignals() {}

    private static double now(net.minecraft.world.level.block.entity.BlockEntity be) { return be.getLevel() == null ? 0 : be.getLevel().getGameTime(); }

    static final Schema<CollectorTankBlockEntity> COLLECTOR = new Schema<CollectorTankBlockEntity>()
            .number("water", "Water held", "kg", 0, 40_000, be -> be.tank().kg())
            .number("level", "Tank level", "fraction", 0, 1, be -> be.tank().kg() / 40_000)
            .number("activity", "Activity", "Bq", 0, 1e15, be -> be.tank().bank().totalBq())
            .number("concentration", "Concentration", "Bq/kg", 0, 1e9, be -> be.tank().bqPerKg())
            .number("limit_fraction", "Times the discharge limit", "x", 0, 10, be -> be.tank().limitFraction())
            .number("conductivity", "Conductivity", "uS/cm", 0, 1e4, be -> be.tank().conductivityUsPerCm());

    static final Schema<FilterSkidBlockEntity> SKID = new Schema<FilterSkidBlockEntity>()
            .bool("running", "Switched on", FilterSkidBlockEntity::running)
            .number("flow", "Water through the skid", "kg/s", 0, 40, FilterSkidBlockEntity::flowKgPerS)
            .number("resin_charges", "Resin charges", "", 0, 8, be -> be.bed().charges())
            .number("resin_used", "Resin used", "%", 0, 100, be -> 100 * be.bed().exhaustion())
            .bool("cartridge_fitted", "Prefilter cartridge fitted", be -> be.bed().cartridge())
            .number("resin_activity", "Activity on the resin", "Bq", 0, 1e15, be -> be.bed().resinBank().totalBq())
            .number("cartridge_activity", "Activity on the cartridge", "Bq", 0, 1e15, be -> be.bed().cartridgeBank().totalBq())
            .number("energy_fe", "Stored energy", "FE", 0, 1e6, be -> be.energy().getEnergyStored())
            .toggle("run", "Start / stop", (be, v) -> { be.setRunning(v >= 0.5); return true; })
            .pulse("sluice", "Sluice the resin to the spent resin tank", (be, v) -> be.sluice(null));

    static final Schema<SampleTankBlockEntity> SAMPLE = new Schema<SampleTankBlockEntity>()
            .number("water", "Water held", "kg", 0, 25_000, be -> be.tank().kg())
            .number("level", "Tank level", "fraction", 0, 1, be -> be.tank().kg() / 25_000)
            .bool("recycling", "Recycling", SampleTankBlockEntity::recycling)
            .bool("discharging", "Discharging", SampleTankBlockEntity::discharging)
            .bool("sampled", "A sample has been taken", SampleTankBlockEntity::sampled)
            .bool("sample_stale", "The sample is stale", SampleTankBlockEntity::sampleStale)
            .number("sample_concentration", "Sample concentration", "Bq/kg", 0, 1e9, SampleTankBlockEntity::sampleBqPerKg)
            .number("sample_limit_fraction", "Sample against the discharge limit", "x", 0, 10, SampleTankBlockEntity::sampleFraction)
            .number("released_bq", "Released off site", "Bq", 0, 1e15, be -> be.ledger().totalBq() + be.pendingBq())
            .number("released_kg", "Released water", "kg", 0, 1e9, be -> be.ledger().totalKg() + be.pendingKg())
            .number("over_limit_batches", "Release batches over the limit", "", 0, 1000, be -> be.ledger().overLimitBatches())
            .number("over_limit_bq", "Released over the limit", "Bq", 0, 1e15, be -> be.ledger().overLimitBq())
            .pulse("sample", "Take a sample", (be, v) -> { be.takeSample(); return true; })
            .toggle("recycle", "Recycle to condensate", (be, v) -> { be.setRecycling(v >= 0.5); return true; })
            .toggle("discharge", "Discharge to the canal", (be, v) -> { be.setDischarging(v >= 0.5); return true; });

    static final Schema<SpentResinTankBlockEntity> RESIN_TANK = new Schema<SpentResinTankBlockEntity>()
            .number("resin", "Resin held", "L", 0, SpentResinTankBlockEntity.CAPACITY_L, SpentResinTankBlockEntity::litres)
            .number("activity", "Activity", "Bq", 0, 1e15, be -> be.bank().totalBq())
            .number("gamma_power", "Gamma power", "W", 0, 1e4, be -> be.bank().gammaWatts());

    static final Schema<HicStationBlockEntity> HIC = new Schema<HicStationBlockEntity>()
            .bool("container_present", "Container in the bay", HicStationBlockEntity::present)
            .text("status", "Status", HicStationBlockEntity::statusText)
            .bool("filling", "Filling", be -> be.job() == HicStationBlockEntity.Job.FILL)
            .bool("dewatering", "Dewatering", be -> be.job() == HicStationBlockEntity.Job.DEWATER)
            .bool("dewatered", "Dewatered", be -> be.hic().dewatered)
            .number("resin", "Resin in the container", "L", 0, 4000, be -> be.hic().litres)
            .number("free_water", "Free water", "kg", 0, 10_000, be -> be.hic().freeWaterKg)
            .number("activity", "Activity", "Bq", 0, 1e15, be -> be.hic().bankAt((long) now(be)).totalBq())
            .toggle("fill", "Fill from the spent resin tank (off stops the fill only)", (be, v) -> v >= 0.5 ? be.startFill() : stopped(be, HicStationBlockEntity.Job.FILL))
            .toggle("dewater", "Dewater (off stops the dewatering only)", (be, v) -> v >= 0.5 ? be.startDewater() : stopped(be, HicStationBlockEntity.Job.DEWATER));

    private static boolean stopped(HicStationBlockEntity be, HicStationBlockEntity.Job job) { if (be.job() == job) be.stop(); return true; }

    static final Schema<DrumCompactorBlockEntity> COMPACTOR = new Schema<DrumCompactorBlockEntity>()
            .bool("running", "Switched on", DrumCompactorBlockEntity::running)
            .bool("drum_present", "Drum in the bay", DrumCompactorBlockEntity::hasDrum)
            .number("packs", "Packs in the drum", "", 0, 32, be -> be.drum().packs)
            .number("activity", "Activity in the drum", "Bq", 0, 1e15, be -> be.drum().bankAt((long) now(be)).totalBq())
            .number("energy_fe", "Stored energy", "FE", 0, 1e6, be -> be.energy().getEnergyStored())
            .toggle("run", "Start / stop", (be, v) -> { be.setRunning(v >= 0.5); return true; });
}
