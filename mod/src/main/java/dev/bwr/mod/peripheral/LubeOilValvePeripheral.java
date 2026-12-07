package dev.bwr.mod.peripheral;

import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import dev.bwr.mod.power.LubeOilValveBlock;
import dev.bwr.mod.power.LubeOilValveBlockEntity;

import java.util.LinkedHashMap;
import java.util.Map;

/** CC face of the Lube Oil Valve (TURBINE-AUX.md): set its position (12 steps, 0 shut to 11 wide open), and read it and its limit switches. Nothing else ever moves the valve. */
public final class LubeOilValvePeripheral implements IPeripheral {
    private final LubeOilValveBlockEntity valve;

    public LubeOilValvePeripheral(LubeOilValveBlockEntity valve) { this.valve = valve; }

    @Override public String getType() { return "bwr_lube_oil_valve"; }
    @Override public boolean equals(IPeripheral other) { return other instanceof LubeOilValvePeripheral p && p.valve == valve; }
    @Override public Object getTarget() { return valve; }

    @LuaFunction(mainThread = true) public void open() { valve.setOpen(true); }
    @LuaFunction(mainThread = true) public void close() { valve.setOpen(false); }
    @LuaFunction(mainThread = true) public void setOpen(boolean open) { valve.setOpen(open); }
    /** Sets the stem to a step, 0 (shut) to 11 (wide open); a number outside that is an error. Returns the step. */
    @LuaFunction(mainThread = true) public int setPosition(int step) throws dan200.computercraft.api.lua.LuaException {
        if (step < 0 || step > LubeOilValveBlock.MAX_STEP) throw new dan200.computercraft.api.lua.LuaException("position must be 0 to " + LubeOilValveBlock.MAX_STEP);
        valve.setStep(step);
        return valve.step();
    }
    /** The stem position in steps: 0 shut to 11 wide open. */
    @LuaFunction(mainThread = true) public int getStep() { return valve.step(); }
    /** True while the valve is wide open (the open limit switch is made: step 11). */
    @LuaFunction(mainThread = true) public boolean isOpen() { return valve.limitOpen(); }
    /** True while the valve is shut (the closed limit switch is made: step 0). */
    @LuaFunction(mainThread = true) public boolean isClosed() { return valve.limitClosed(); }
    /** The fraction open, 0 to 1: the step over 11. */
    @LuaFunction(mainThread = true) public double getPosition() { return valve.position(); }

    @LuaFunction(mainThread = true) public Map<String, Object> getStatus() {
        var m = new LinkedHashMap<String, Object>();
        m.put("open", valve.limitOpen());
        m.put("closed", valve.limitClosed());
        m.put("limitOpen", valve.limitOpen());
        m.put("limitClosed", valve.limitClosed());
        m.put("position", valve.position());
        m.put("step", valve.step());
        m.put("steps", LubeOilValveBlock.MAX_STEP);
        m.put("passing", valve.isOpen());
        return m;
    }
}
