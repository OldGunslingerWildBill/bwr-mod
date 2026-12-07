package dev.bwr.mod.peripheral;

import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import dev.bwr.mod.power.LubeOilPipeMonitorBlockEntity;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * CC:Tweaked peripheral {@code bwr_oil_pipe_monitor}: the temperature, pressure and flow of the lube oil line the monitor sits in (inferred
 * from the oil equipment the line reaches), and its two alarm flags. It only reports; the setters move the monitor's own setpoints, which
 * do nothing but raise its flags. Values with no reading on this line (no oil, no supply) are nil.
 */
public final class LubeOilPipeMonitorPeripheral implements IPeripheral {
    private final LubeOilPipeMonitorBlockEntity monitor;

    public LubeOilPipeMonitorPeripheral(LubeOilPipeMonitorBlockEntity monitor) { this.monitor = monitor; }

    @Override public String getType() { return "bwr_oil_pipe_monitor"; }
    @Override public boolean equals(IPeripheral other) { return other instanceof LubeOilPipeMonitorPeripheral p && p.monitor == monitor; }
    @Override public Object getTarget() { return monitor; }

    private static Double finite(double v) { return Double.isFinite(v) ? v : null; }

    /** The oil temperature, degrees Celsius; nil when the line reaches no oil. */
    @LuaFunction(mainThread = true) public Double getTemperatureC() { return finite(monitor.temperatureC()); }
    /** The oil temperature, degrees Fahrenheit; nil when the line reaches no oil. */
    @LuaFunction(mainThread = true) public Double getTemperatureF() { return finite(monitor.temperatureF()); }
    /** The oil pressure of the supply the line is on, psig; nil on a line with none (return, suction, fill) or no supply. 0 when cut off from its supply. */
    @LuaFunction(mainThread = true) public Double getPressure() { return finite(monitor.pressurePsig()); }
    /** The delivered oil flow in rated bearing flows (1.0 is just enough for the bearings at rated speed); nil on a line with none. */
    @LuaFunction(mainThread = true) public Double getFlow() { return finite(monitor.flow()); }
    /** "lube oil", or "none" when the line reaches no oil. */
    @LuaFunction(mainThread = true) public String getFluid() { return monitor.fluid(); }

    /** The two flags: highTemperature and lowPressure (never up on a line with no pressure reading). */
    @LuaFunction(mainThread = true) public Map<String, Object> getAlarms() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("highTemperature", monitor.isHighTemperature());
        m.put("lowPressure", monitor.isLowPressure());
        return m;
    }

    @LuaFunction(mainThread = true) public double getTemperatureSetpointC() { return monitor.highTemperatureSetpointC(); }
    @LuaFunction(mainThread = true) public double getPressureSetpoint() { return monitor.lowPressureSetpointPsig(); }
    /** Sets the high temperature setpoint, degrees Celsius (0 to 150); false if out of range. */
    @LuaFunction(mainThread = true) public boolean setTemperatureSetpointC(double celsius) { return monitor.setHighTemperatureSetpointC(celsius); }
    /** Sets the high temperature setpoint, degrees Fahrenheit (32 to 302); false if out of range. */
    @LuaFunction(mainThread = true) public boolean setTemperatureSetpointF(double fahrenheit) { return monitor.setHighTemperatureSetpointF(fahrenheit); }
    /** Sets the low pressure setpoint, psig (0 to 50); false if out of range. */
    @LuaFunction(mainThread = true) public boolean setPressureSetpoint(double psig) { return monitor.setLowPressureSetpointPsig(psig); }

    /** Everything at once. */
    @LuaFunction(mainThread = true) public Map<String, Object> getStatus() {
        var r = monitor.reading();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("fluid", monitor.fluid());
        if (r.hasOil()) { m.put("temperatureC", r.temperatureC()); m.put("temperatureF", r.temperatureF()); }
        m.put("pressureKnown", r.pressureKnown());
        if (r.pressureKnown() && Double.isFinite(r.psig())) m.put("pressurePsig", r.psig());
        if (r.pressureKnown() && Double.isFinite(r.flow())) m.put("flow", r.flow());
        m.put("tanks", r.tanks());
        m.put("sections", r.sections());
        m.put("highTemperature", monitor.isHighTemperature());
        m.put("lowPressure", monitor.isLowPressure());
        m.put("temperatureSetpointC", monitor.highTemperatureSetpointC());
        m.put("pressureSetpoint", monitor.lowPressureSetpointPsig());
        return m;
    }
}
