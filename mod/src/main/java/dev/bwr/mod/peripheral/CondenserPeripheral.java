package dev.bwr.mod.peripheral;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import dev.bwr.mod.condenser.CondenserBlockEntity;
import java.util.*;
public final class CondenserPeripheral implements IPeripheral {
    /** The vacuum below which the readout shows its alarm, inHg. Annunciation only: nothing trips. */
    public static final double VACUUM_ALARM_INHG=20;
    private final CondenserBlockEntity be;
    public CondenserPeripheral(CondenserBlockEntity be){this.be=be;}
    public String getType(){return "bwr_condenser";}
    public boolean equals(IPeripheral other){return other instanceof CondenserPeripheral p&&p.be==be;}
    @LuaFunction(mainThread=true) public Map<String,Object> getStatus(){
        var p=be.plant();var m=new LinkedHashMap<String,Object>();m.put("ready",be.ready());
        m.put("coldWaterKg",p.cold());m.put("hotWaterKg",p.hot());m.put("condensateKg",p.condensate());m.put("steamKg",p.steam.mass());
        m.put("hotwellKg",p.condensate());m.put("hotwellC",p.condensateC());m.put("makeupSpaceKg",dev.bwr.core.turbine.SurfaceCondenser.CONDENSATE_CAPACITY-p.condensate());
        m.put("steamKgPerS",p.steamRate());m.put("coolingKgPerS",p.coolingRate());m.put("heatRejectedMW",p.rejectedMW());m.put("coldWaterC",p.coldC());m.put("hotWaterC",p.hotC());m.put("condensateC",p.condensateC());m.put("backpressurePsia",p.backpressurePsia());m.put("vacuumInHg",p.vacuumInHg());
        m.put("heaterDrainKgPerS",be.heaterDrainKgPerS());m.put("heaterDrainTemperatureC",be.heaterDrainC());m.put("heaterDrainInlets",be.drainInletCount());
        m.put("vacuumModelled",p.airModelled());
        if(p.airModelled()){m.put("airKg",p.gas.airKg);m.put("nonCondensablePsia",p.nonCondensablePsia());m.put("vacuumAlarm",p.vacuumInHg()<VACUUM_ALARM_INHG);
            m.put("airRemovedKgPerS",p.lastRemovedAirKgPerS());m.put("hydrogenKg",p.gas.h2Kg);m.put("oxygenKg",p.gas.o2Kg);m.put("fissionGasBq",p.gas.totalBq());}
        return m;
    }
}
