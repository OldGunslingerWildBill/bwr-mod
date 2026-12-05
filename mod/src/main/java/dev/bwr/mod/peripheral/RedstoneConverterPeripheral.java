package dev.bwr.mod.peripheral;

import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import dev.bwr.mod.converter.RedstoneConverterBlockEntity;

import javax.annotation.Nullable;

/**
 * CC:Tweaked peripheral {@code bwr_redstone_converter}: reads and sets the converter's latched state, the same on / off a linked panel
 * switch sets. It never acts by itself; a program's {@code setOn} is the program's own choice. Loaded only when CC:Tweaked is present
 * ({@link BwrPeripheralSupport} is the guard).
 */
public class RedstoneConverterPeripheral implements IPeripheral {
    private final RedstoneConverterBlockEntity be;

    public RedstoneConverterPeripheral(RedstoneConverterBlockEntity be) {
        this.be = be;
    }

    @Override
    public String getType() {
        return "bwr_redstone_converter";
    }

    @Override
    public boolean equals(@Nullable IPeripheral other) {
        return other instanceof RedstoneConverterPeripheral p && p.be == this.be;
    }

    @Override
    public Object getTarget() {
        return be;
    }

    /** Whether the converter is on (giving redstone strength 15 to the block it faces). */
    @LuaFunction(mainThread = true)
    public final boolean isOn() {
        return be.isOn();
    }

    /** Switches the converter on or off and leaves it there. */
    @LuaFunction(mainThread = true)
    public final void setOn(boolean on) {
        be.setOn(on);
    }

    /** Switches the converter to the other state and returns the new one. */
    @LuaFunction(mainThread = true)
    public final boolean toggle() {
        be.toggle();
        return be.isOn();
    }
}
