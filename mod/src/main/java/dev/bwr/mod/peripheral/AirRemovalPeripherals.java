package dev.bwr.mod.peripheral;

import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import dev.bwr.core.offgas.NobleGas;
import dev.bwr.mod.offgas.CarPumpBlockEntity;
import dev.bwr.mod.offgas.OffGasBlockEntity;
import dev.bwr.mod.offgas.SjaeBlockEntity;

import java.util.LinkedHashMap;
import java.util.Map;

/** ComputerCraft faces of the condenser air-removal machines. Readouts, plus the two switches a player would reach for. */
public final class AirRemovalPeripherals {
    private AirRemovalPeripherals() {}

    public static final class Sjae implements IPeripheral {
        private final SjaeBlockEntity be;
        public Sjae(SjaeBlockEntity be) { this.be = be; }
        @Override public String getType() { return "bwr_steam_jet_air_ejector"; }
        @Override public boolean equals(IPeripheral o) { return o instanceof Sjae p && p.be == be; }
        @LuaFunction(mainThread = true) public Map<String, Object> getStatus() {
            var m = new LinkedHashMap<String, Object>();
            m.put("connected", be.connected()); m.put("motiveSteamPsig", be.motivePsig()); m.put("motiveSteamKgPerS", be.motiveKgPerS());
            m.put("ejectedAirKgPerS", be.ejectedAirKgPerS()); m.put("toOffGas", be.dischargingToOffGas()); m.put("ventedBq", be.releasedBq());
            return m;
        }
    }

    public static final class CarPump implements IPeripheral {
        private final CarPumpBlockEntity be;
        public CarPump(CarPumpBlockEntity be) { this.be = be; }
        @Override public String getType() { return "bwr_car_pump"; }
        @Override public boolean equals(IPeripheral o) { return o instanceof CarPump p && p.be == be; }
        @LuaFunction(mainThread = true) public Map<String, Object> getStatus() {
            var m = new LinkedHashMap<String, Object>();
            m.put("running", be.running()); m.put("connected", be.connected()); m.put("speedFraction", be.speedFraction());
            m.put("pulledAirKgPerS", be.pulledAirKgPerS()); m.put("energyFE", be.storedFE()); m.put("ventedBq", be.releasedBq());
            return m;
        }
        @LuaFunction(mainThread = true) public void setRunning(boolean on) { be.setRunning(on); }
    }

    public static final class OffGas implements IPeripheral {
        private final OffGasBlockEntity be;
        public OffGas(OffGasBlockEntity be) { this.be = be; }
        @Override public String getType() { return "bwr_off_gas_holdup_bed"; }
        @Override public boolean equals(IPeripheral o) { return o instanceof OffGas p && p.be == be; }
        @LuaFunction(mainThread = true) public Map<String, Object> getStatus() {
            var s = be.system();
            var m = new LinkedHashMap<String, Object>();
            m.put("inletBqPerS", s.inletBqPerS()); m.put("inletMicroCiPerS", s.inletMicroCiPerS()); m.put("heldBq", s.heldBq());
            m.put("stackBqPerS", s.stackBqPerS()); m.put("totalStackBq", s.totalStackBq()); m.put("recombiner", s.recombiner());
            m.put("hydrogenKg", s.hydrogenKg()); m.put("oxygenKg", s.oxygenKg());
            m.put("kryptonMb", s.bufferMb(NobleGas.Family.KRYPTON)); m.put("xenonMb", s.bufferMb(NobleGas.Family.XENON));
            var iso = new LinkedHashMap<String, Object>();
            for (NobleGas g : NobleGas.ALL) iso.put(g.label, s.held(g));
            m.put("heldByIsotopeBq", iso);
            return m;
        }
        @LuaFunction(mainThread = true) public void setRecombiner(boolean on) { be.system().setRecombiner(on); be.setChanged(); }
    }
}
