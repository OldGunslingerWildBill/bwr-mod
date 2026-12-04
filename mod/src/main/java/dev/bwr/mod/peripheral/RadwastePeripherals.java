package dev.bwr.mod.peripheral;

import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import dev.bwr.core.radwaste.ActivityBank;
import dev.bwr.core.radwaste.WasteNuclides;
import dev.bwr.mod.radwaste.*;

import java.util.LinkedHashMap;
import java.util.Map;

/** ComputerCraft faces of the radwaste machines: readings, and the same orders the screen's buttons give. Nothing here decides anything. */
public final class RadwastePeripherals {
    private RadwastePeripherals() {}

    private static Map<String, Object> bank(ActivityBank b) {
        var m = new LinkedHashMap<String, Object>();
        for (int i = 0; i < WasteNuclides.COUNT; i++) m.put(WasteNuclides.NAME[i], b.get(i));
        return m;
    }

    private abstract static class Base<T extends RadwasteBlockEntity> implements IPeripheral {
        protected final T be;
        private final String type;
        Base(T be, String type) { this.be = be; this.type = type; }
        @Override public String getType() { return type; }
        @Override public boolean equals(IPeripheral o) { return o instanceof Base<?> p && p.be == be; }
    }

    public static final class Collector extends Base<CollectorTankBlockEntity> {
        public Collector(CollectorTankBlockEntity be) { super(be, "bwr_radwaste_collector_tank"); }
        @LuaFunction(mainThread = true) public Map<String, Object> getStatus() {
            be.catchUp(be.getLevel().getGameTime());
            var t = be.tank();
            var m = new LinkedHashMap<String, Object>();
            m.put("waterKg", t.kg()); m.put("capacityKg", t.capacityKg()); m.put("activityBq", t.bank().totalBq()); m.put("bqPerKg", t.bqPerKg());
            m.put("limitFraction", t.limitFraction()); m.put("conductivityUsPerCm", t.conductivityUsPerCm()); m.put("receivedKg", be.receivedKg());
            m.put("byNuclideBq", bank(t.bank()));
            return m;
        }
    }

    public static final class Skid extends Base<FilterSkidBlockEntity> {
        public Skid(FilterSkidBlockEntity be) { super(be, "bwr_radwaste_filter_demineralizer"); }
        @LuaFunction(mainThread = true) public Map<String, Object> getStatus() {
            be.catchUp(be.getLevel().getGameTime());
            var b = be.bed();
            var m = new LinkedHashMap<String, Object>();
            m.put("running", be.running()); m.put("status", be.statusText()); m.put("flowKgPerS", be.flowKgPerS()); m.put("resinCharges", b.charges());
            m.put("resinUsed", b.exhaustion()); m.put("cartridge", b.cartridge()); m.put("cartridgeKg", b.cartridgeKg());
            m.put("resinBq", b.resinBank().totalBq()); m.put("cartridgeBq", b.cartridgeBank().totalBq()); m.put("treatedKg", be.treatedKg());
            m.put("energyFE", be.energy().getEnergyStored());
            return m;
        }
        @LuaFunction(mainThread = true) public void setRunning(boolean on) { be.setRunning(on); }
        @LuaFunction(mainThread = true) public boolean sluice() { return be.sluice(null); }
    }

    public static final class Sample extends Base<SampleTankBlockEntity> {
        public Sample(SampleTankBlockEntity be) { super(be, "bwr_radwaste_sample_tank"); }
        @LuaFunction(mainThread = true) public Map<String, Object> getStatus() {
            be.catchUp(be.getLevel().getGameTime());
            be.flushLedger();
            var l = be.ledger();
            var m = new LinkedHashMap<String, Object>();
            m.put("waterKg", be.tank().kg()); m.put("recycling", be.recycling()); m.put("discharging", be.discharging());
            m.put("sampled", be.sampled()); m.put("sampleStale", be.sampleStale());
            if (be.sampled()) {
                m.put("sampleBqPerKg", be.sampleBqPerKg()); m.put("sampleLimitFraction", be.sampleFraction()); m.put("sampleConductivityUsPerCm", be.sampleConductivity());
                m.put("sampleTick", be.sampleTick());
            }
            m.put("releasedBq", l.totalBq()); m.put("releasedKg", l.totalKg()); m.put("releaseBatches", l.batches());
            m.put("overLimitBatches", l.overLimitBatches()); m.put("overLimitBq", l.overLimitBq()); m.put("worstLimitFraction", l.worstFraction());
            m.put("recycledBq", be.recycledBq());
            return m;
        }
        @LuaFunction(mainThread = true) public void takeSample() { be.takeSample(); }
        @LuaFunction(mainThread = true) public void setRecycling(boolean on) { be.setRecycling(on); }
        @LuaFunction(mainThread = true) public void setDischarging(boolean on) { be.setDischarging(on); }
    }

    public static final class ResinTank extends Base<SpentResinTankBlockEntity> {
        public ResinTank(SpentResinTankBlockEntity be) { super(be, "bwr_spent_resin_tank"); }
        @LuaFunction(mainThread = true) public Map<String, Object> getStatus() {
            be.catchUp(be.getLevel().getGameTime());
            var m = new LinkedHashMap<String, Object>();
            m.put("litres", be.litres()); m.put("capacityLitres", SpentResinTankBlockEntity.CAPACITY_L); m.put("activityBq", be.bank().totalBq());
            m.put("gammaWatts", be.bank().gammaWatts()); m.put("byNuclideBq", bank(be.bank()));
            return m;
        }
    }

    public static final class Hic extends Base<HicStationBlockEntity> {
        public Hic(HicStationBlockEntity be) { super(be, "bwr_hic_dewatering_station"); }
        @LuaFunction(mainThread = true) public Map<String, Object> getStatus() {
            var b = be.hic().bankAt(be.getLevel().getGameTime());
            var m = new LinkedHashMap<String, Object>();
            m.put("present", be.present()); m.put("job", be.job().name()); m.put("status", be.statusText()); m.put("resinLitres", be.hic().litres);
            m.put("freeWaterKg", be.hic().freeWaterKg); m.put("dewatered", be.hic().dewatered); m.put("activityBq", b.totalBq()); m.put("gammaWatts", b.gammaWatts());
            m.put("fillTick", be.hic().fillTick);
            return m;
        }
        @LuaFunction(mainThread = true) public boolean fill() { return be.startFill(); }
        @LuaFunction(mainThread = true) public boolean dewater() { return be.startDewater(); }
        @LuaFunction(mainThread = true) public void stop() { be.stop(); }
    }

    public static final class Compactor extends Base<DrumCompactorBlockEntity> {
        public Compactor(DrumCompactorBlockEntity be) { super(be, "bwr_waste_drum_compactor"); }
        @LuaFunction(mainThread = true) public Map<String, Object> getStatus() {
            var b = be.drum().bankAt(be.getLevel().getGameTime());
            var m = new LinkedHashMap<String, Object>();
            m.put("running", be.running()); m.put("status", be.statusText()); m.put("hasDrum", be.hasDrum()); m.put("packs", be.drum().packs);
            m.put("activityBq", b.totalBq()); m.put("gammaWatts", b.gammaWatts()); m.put("energyFE", be.energy().getEnergyStored());
            return m;
        }
        @LuaFunction(mainThread = true) public void setRunning(boolean on) throws LuaException { be.setRunning(on); }
    }

    /** A placed waste drum or HIC: what it carries. */
    public static final class Container implements IPeripheral {
        private final WasteContainerBlockEntity be;
        public Container(WasteContainerBlockEntity be) { this.be = be; }
        @Override public String getType() { return "bwr_waste_container"; }
        @Override public boolean equals(IPeripheral o) { return o instanceof Container p && p.be == be; }
        @LuaFunction(mainThread = true) public Map<String, Object> getStatus() {
            var p = be.pack();
            var b = p.bankAt(be.getLevel().getGameTime());
            var m = new LinkedHashMap<String, Object>();
            m.put("empty", p.isEmpty()); m.put("activityBq", b.totalBq()); m.put("gammaWatts", b.gammaWatts()); m.put("litres", p.litres);
            m.put("packs", p.packs); m.put("dewatered", p.dewatered); m.put("fillTick", p.fillTick); m.put("byNuclideBq", bank(b));
            return m;
        }
    }
}
