package dev.bwr.mod.peripheral;

import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import dev.bwr.mod.BwrMod;
import dev.bwr.mod.fuel.FuelAssemblies;
import dev.bwr.mod.recovery.FissionGasStationBlockEntity;

import java.util.LinkedHashMap;
import java.util.Map;

public final class FissionGasStationPeripheral implements IPeripheral {
    private final FissionGasStationBlockEntity be;
    public FissionGasStationPeripheral(FissionGasStationBlockEntity be) { this.be = be; }
    @Override public String getType() { return "bwr_fission_gas_station"; }
    @Override public boolean equals(IPeripheral o) { return o instanceof FissionGasStationPeripheral p && p.be == be; }
    @LuaFunction(mainThread = true) public Map<String, Object> getStatus() {
        var m = new LinkedHashMap<String, Object>();
        var s = be.inventory().getStackInSlot(0);
        m.put("mekanism", BwrMod.isMekanismPresent());
        m.put("hasBundle", !s.isEmpty());
        m.put("bundleAcceptable", FissionGasStationBlockEntity.acceptable(s));
        if (!s.isEmpty() && s.getItem() instanceof dev.bwr.mod.fuel.FuelAssemblyItem) {
            var d = FuelAssemblies.dataOf(s);
            m.put("valved", d.valved()); m.put("degassed", d.degassed()); m.put("leaking", d.leaking()); m.put("burnupMwdPerTonne", d.burnupMwdPerTonne());
        }
        m.put("progress", be.progress()); m.put("energyFE", be.storedFE()); m.put("kryptonMb", be.kryptonMb()); m.put("xenonMb", be.xenonMb());
        return m;
    }
}
