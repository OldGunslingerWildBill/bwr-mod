package dev.bwr.mod.peripheral;

import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import dev.bwr.mod.water.PipeProcessMonitorBlockEntity;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * CC:Tweaked peripheral {@code bwr_pipe_monitor}: the radiation, temperature and flow of the water line the monitor sits in, and its two
 * alarm flags. It only reports; the setters move the monitor's own setpoints, which do nothing but raise its flags.
 */
public final class PipeProcessMonitorPeripheral implements IPeripheral {
    private final PipeProcessMonitorBlockEntity monitor;

    public PipeProcessMonitorPeripheral(PipeProcessMonitorBlockEntity monitor) { this.monitor = monitor; }

    @Override public String getType() { return "bwr_pipe_monitor"; }
    @Override public boolean equals(IPeripheral other) { return other instanceof PipeProcessMonitorPeripheral p && p.monitor == monitor; }
    @Override public Object getTarget() { return monitor; }

    /** Total dose rate at the pipe, mSv/h: the water in the line plus the local field. */
    @LuaFunction(mainThread = true) public double getRadiation() { return monitor.radiation(); }
    /** The dose rate from the activity in the water of the line alone, mSv/h (zero on a clean line). */
    @LuaFunction(mainThread = true) public double getLineRadiation() { return monitor.lineRadiation(); }
    /** The local field at the monitor from everything else, mSv/h. */
    @LuaFunction(mainThread = true) public double getFieldRadiation() { return monitor.fieldRadiation(); }
    /** The water temperature, degrees Celsius; nil when the line holds no water. */
    @LuaFunction(mainThread = true) public Double getTemperatureC() { return monitor.hasWater() ? monitor.temperatureC() : null; }
    /** The water temperature, degrees Fahrenheit; nil when the line holds no water. */
    @LuaFunction(mainThread = true) public Double getTemperatureF() { return monitor.hasWater() ? monitor.temperatureF() : null; }
    /** Water flow through the monitor, kg/s. */
    @LuaFunction(mainThread = true) public double getFlow() { return monitor.flowKgPerS(); }
    /** Water flow through the monitor, US gallons per minute. */
    @LuaFunction(mainThread = true) public double getFlowGpm() { return monitor.flowGpm(); }
    /** "water", or "none" when the line holds nothing. */
    @LuaFunction(mainThread = true) public String getFluid() { return monitor.fluid(); }

    /** The two flags: highRadiation (trips on the dose from the water in the line only, not the local field) and highTemperature. */
    @LuaFunction(mainThread = true) public Map<String, Object> getAlarms() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("highRadiation", monitor.isHighRadiation());
        m.put("highTemperature", monitor.isHighTemperature());
        return m;
    }

    @LuaFunction(mainThread = true) public double getRadiationSetpoint() { return monitor.highRadiationSetpoint(); }
    @LuaFunction(mainThread = true) public double getTemperatureSetpointC() { return monitor.highTemperatureSetpointC(); }
    /** Sets the high radiation setpoint, mSv/h (0.001 to 1000000); false if out of range. */
    @LuaFunction(mainThread = true) public boolean setRadiationSetpoint(double msvPerHour) { return monitor.setHighRadiationSetpoint(msvPerHour); }
    /** Sets the high temperature setpoint, degrees Celsius (0 to 400); false if out of range. */
    @LuaFunction(mainThread = true) public boolean setTemperatureSetpointC(double celsius) { return monitor.setHighTemperatureSetpointC(celsius); }
    /** Sets the high temperature setpoint, degrees Fahrenheit (32 to 752); false if out of range. */
    @LuaFunction(mainThread = true) public boolean setTemperatureSetpointF(double fahrenheit) { return monitor.setHighTemperatureSetpointF(fahrenheit); }

    /** Everything at once. */
    @LuaFunction(mainThread = true) public Map<String, Object> getStatus() {
        var r = monitor.reading();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("fluid", monitor.fluid());
        m.put("radiation", r.totalDose());
        m.put("lineRadiation", r.lineDose());
        m.put("fieldRadiation", r.fieldDose());
        m.put("radiationUnit", "mSv/h");
        m.put("reactorCoolantLine", r.reactorLine());
        if (r.hasWater()) { m.put("temperatureC", r.temperatureC()); m.put("temperatureF", r.temperatureF()); }
        m.put("flowing", r.flowing());
        m.put("flowKgPerS", r.flowKgPerS());
        m.put("flowGpm", r.flowGpm());
        if (r.towards() != null) m.put("flowTowards", r.towards().getName());
        m.put("highRadiation", monitor.isHighRadiation());
        m.put("highTemperature", monitor.isHighTemperature());
        m.put("radiationSetpoint", monitor.highRadiationSetpoint());
        m.put("temperatureSetpointC", monitor.highTemperatureSetpointC());
        return m;
    }
}
