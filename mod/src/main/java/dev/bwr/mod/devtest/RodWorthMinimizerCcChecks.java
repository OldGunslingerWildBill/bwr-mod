package dev.bwr.mod.devtest;

import dan200.computercraft.api.peripheral.IPeripheral;
import dan200.computercraft.api.peripheral.PeripheralCapability;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.rods.RodWorthMinimizerBlock;
import dev.bwr.mod.rods.RodWorthMinimizerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;

import java.util.Map;

/** Drives the minimizer through the entry a computer calls, on a real block, and checks the Lua fields against the block. */
final class RodWorthMinimizerCcChecks {
    private RodWorthMinimizerCcChecks() {
    }

    static void run(GameTestHelper helper) {
        NetStage.run(helper, 131, s -> {
            BlockPos at = s.devices;
            s.level.setBlock(at, BwrBlocks.ROD_WORTH_MINIMIZER.get().defaultBlockState()
                    .setValue(RodWorthMinimizerBlock.FACING, Direction.NORTH), 3);
            var rwm = (RodWorthMinimizerBlockEntity) s.level.getBlockEntity(at);
            rwm.setEnabled(true);
            rwm.setBypassed(false);
            rwm.setLowPowerSetpoint(RodWorthMinimizerBlockEntity.DEFAULT_LPSP);
            s.then(1, () -> {
                IPeripheral peripheral = s.level.getCapability(PeripheralCapability.get(), at, Direction.NORTH);
                s.check(peripheral != null && peripheral.getType().equals("bwr_rod_worth_minimizer"),
                        "a computer sees a bwr_rod_worth_minimizer: " + (peripheral == null ? null : peripheral.getType()));
                try {
                    var names = java.util.Arrays.asList(((dan200.computercraft.api.peripheral.IDynamicPeripheral) peripheral).getMethodNames());
                    for (String name : new String[] {"isEnabled", "setEnabled", "isBypassed", "setBypass", "isEnforcing", "isRodBlock",
                            "getMessage", "getLowPowerSetpoint", "setLowPowerSetpoint", "getStatus", "getName", "setName"}) {
                        s.check(names.contains(name), "the peripheral has " + name + ": " + names);
                    }
                    s.check(call(peripheral, "isEnabled")[0].equals(true), "on when placed");
                    call(peripheral, "setBypass", true);
                    s.check(rwm.isBypassed() && call(peripheral, "isBypassed")[0].equals(true), "setBypass reaches the block");
                    call(peripheral, "setEnabled", false);
                    s.check(!rwm.isEnabled(), "setEnabled reaches the block");
                    s.check(call(peripheral, "setLowPowerSetpoint", 15.0)[0].equals(true) && call(peripheral, "getLowPowerSetpoint")[0].equals(15.0),
                            "the setpoint is in percent");
                    s.check(call(peripheral, "setLowPowerSetpoint", 99.0)[0].equals(false), "out of range refused");
                    @SuppressWarnings("unchecked")
                    Map<String, Object> status = (Map<String, Object>) call(peripheral, "getStatus")[0];
                    for (String key : new String[] {"enabled", "bypassed", "enforcing", "rodBlock", "message", "lamp", "power",
                            "lowPowerSetpoint", "refusals"}) {
                        s.check(status.containsKey(key), "getStatus has " + key + ": " + status);
                    }
                    s.check(status.get("lamp").equals(0) && status.get("lowPowerSetpoint").equals(15.0), "status matches: " + status);
                } catch (dan200.computercraft.api.lua.LuaException e) {
                    s.check(false, "a call failed: " + e);
                }
            });
        });
    }

    private static Object[] call(IPeripheral peripheral, String name, Object... args) throws dan200.computercraft.api.lua.LuaException {
        return PeripheralTestCalls.call(peripheral, name, args);
    }
}
