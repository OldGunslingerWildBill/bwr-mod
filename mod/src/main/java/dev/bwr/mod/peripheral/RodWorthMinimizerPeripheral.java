package dev.bwr.mod.peripheral;

import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import dev.bwr.mod.rods.RodWorthMinimizerBlockEntity;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * CC:Tweaked peripheral {@code bwr_rod_worth_minimizer}: whether the minimizer is on, bypassed or enforcing, whether the rod
 * block lamp is lit and why. The setters are its own switches and setpoint. Nothing here moves a rod; a refused
 * {@code setRodPosition} on the reactor returns false.
 */
public final class RodWorthMinimizerPeripheral implements IPeripheral {
    private final RodWorthMinimizerBlockEntity rwm;

    public RodWorthMinimizerPeripheral(RodWorthMinimizerBlockEntity rwm) {
        this.rwm = rwm;
    }

    @Override
    public String getType() {
        return "bwr_rod_worth_minimizer";
    }

    @Override
    public boolean equals(IPeripheral other) {
        return other instanceof RodWorthMinimizerPeripheral p && p.rwm == rwm;
    }

    @Override
    public Object getTarget() {
        return rwm;
    }

    /** Whether the minimizer is switched on. */
    @LuaFunction(mainThread = true)
    public boolean isEnabled() {
        return rwm.isEnabled();
    }

    /** Switches the minimizer on or off. */
    @LuaFunction(mainThread = true)
    public void setEnabled(boolean on) {
        rwm.setEnabled(on);
    }

    /** Whether the keylock bypass is on (a bypassed minimizer refuses nothing). */
    @LuaFunction(mainThread = true)
    public boolean isBypassed() {
        return rwm.isBypassed();
    }

    /** Sets the keylock bypass. */
    @LuaFunction(mainThread = true)
    public void setBypass(boolean on) {
        rwm.setBypassed(on);
    }

    /** Whether it would refuse an out-of-sequence withdrawal now: on, not bypassed, and below the low power setpoint. */
    @LuaFunction(mainThread = true)
    public boolean isEnforcing() {
        return rwm.isEnforcing();
    }

    /** Whether the rod block lamp is lit: a withdrawal was refused in the last five seconds. */
    @LuaFunction(mainThread = true)
    public boolean isRodBlock() {
        return rwm.isRodBlock();
    }

    /** Why the last withdrawal was refused, while the rod block lamp is lit; an empty string otherwise. */
    @LuaFunction(mainThread = true)
    public String getMessage() {
        return rwm.message();
    }

    /** The low power setpoint, percent of rated fission power. */
    @LuaFunction(mainThread = true)
    public double getLowPowerSetpoint() {
        return rwm.lowPowerSetpoint() * 100.0;
    }

    /** Sets the low power setpoint, percent of rated (1 to 30); false if out of range. */
    @LuaFunction(mainThread = true)
    public boolean setLowPowerSetpoint(double percent) {
        return rwm.setLowPowerSetpoint(percent / 100.0);
    }

    /** Everything at once. */
    @LuaFunction(mainThread = true)
    public Map<String, Object> getStatus() {
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("enabled", rwm.isEnabled());
        status.put("bypassed", rwm.isBypassed());
        status.put("enforcing", rwm.isEnforcing());
        status.put("rodBlock", rwm.isRodBlock());
        status.put("message", rwm.message());
        status.put("lamp", rwm.desiredLamp());
        status.put("power", rwm.power() * 100.0);
        status.put("lowPowerSetpoint", rwm.lowPowerSetpoint() * 100.0);
        status.put("refusals", rwm.refusalCount());
        return status;
    }
}
