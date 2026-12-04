package dev.bwr.mod.peripheral;

import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import dev.bwr.core.feedwater.FeedwaterHeaterString;
import dev.bwr.mod.heating.FeedwaterHeaterBlockEntity;
import dev.bwr.mod.heating.MoistureSeparatorReheaterBlockEntity;

import java.util.LinkedHashMap;
import java.util.Map;

/** ComputerCraft faces of the feedwater heaters and the moisture separator reheater: readouts, and the one switch, in or out of service. */
public final class HeatingPeripherals {
    private HeatingPeripherals() {}

    public static final class Heater implements IPeripheral {
        private final FeedwaterHeaterBlockEntity be;
        public Heater(FeedwaterHeaterBlockEntity be) { this.be = be; }
        @Override public String getType() { return be.kind() == FeedwaterHeaterString.Kind.HP ? "bwr_hp_feedwater_heater" : "bwr_lp_feedwater_heater"; }
        @Override public boolean equals(IPeripheral o) { return o instanceof Heater p && p.be == be; }
        @LuaFunction(mainThread = true) public Map<String, Object> getStatus() {
            var m = new LinkedHashMap<String, Object>();
            m.put("inService", be.inService());
            m.put("inletTemperatureC", be.inletC()); m.put("outletTemperatureC", be.outletC());
            m.put("terminalTemperatureDifferenceC", be.ttdC()); m.put("drainCoolerApproachC", be.dcaC());
            m.put("shellPressurePsia", be.shellPsia()); m.put("level", be.level());
            m.put("extractionSteamKgPerS", be.extractionKgPerS()); m.put("steamSupply", be.steamSupply()); m.put("drainKgPerS", be.drainKgPerS());
            m.put("waterPiped", be.feedwaterConnected()); m.put("steamPiped", be.steamConnected());
            m.put("drainPiped", be.drainConnected()); m.put("ventPiped", be.ventConnected());
            m.put("problem", be.problem());
            return m;
        }
        @LuaFunction(mainThread = true) public boolean isInService() { return be.inService(); }
        /** Takes the heater in service (extraction steam admitted, water through the tubes) or out (steam isolated, water bypassed). */
        @LuaFunction(mainThread = true) public void setInService(boolean on) { be.setInService(on); }
    }

    public static final class Msr implements IPeripheral {
        private final MoistureSeparatorReheaterBlockEntity be;
        public Msr(MoistureSeparatorReheaterBlockEntity be) { this.be = be; }
        @Override public String getType() { return "bwr_moisture_separator_reheater"; }
        @Override public boolean equals(IPeripheral o) { return o instanceof Msr p && p.be == be; }
        @LuaFunction(mainThread = true) public Map<String, Object> getStatus() {
            var m = new LinkedHashMap<String, Object>();
            m.put("inService", be.inService()); m.put("working", be.working());
            m.put("inletQualityPercent", 100 * be.inletQuality()); m.put("outletQualityPercent", 100 * be.outletQuality());
            m.put("inletTemperatureC", be.inletC()); m.put("outletTemperatureC", be.outletC());
            m.put("heatingSteamKgPerS", be.reheatSteamKgPerS()); m.put("waterRemovedKgPerS", be.separatedKgPerS()); m.put("reheatMW", be.reheatMW());
            m.put("heatingSteamPiped", be.heatingSteamConnected()); m.put("liveSteam", be.liveHeatingSteam());
            m.put("drainPiped", be.drainConnected()); m.put("ventPiped", be.ventConnected());
            return m;
        }
        @LuaFunction(mainThread = true) public boolean isInService() { return be.inService(); }
        /** In service: the HP exhaust is dried and reheated. Out: it goes to the LP as it is, wet. */
        @LuaFunction(mainThread = true) public void setInService(boolean on) { be.setInService(on); }
    }
}
