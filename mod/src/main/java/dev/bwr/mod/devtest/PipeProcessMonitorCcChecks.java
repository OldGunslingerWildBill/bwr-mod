package dev.bwr.mod.devtest;

import dan200.computercraft.api.peripheral.PeripheralCapability;
import dev.bwr.mod.water.PipeProcessMonitorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;

import java.util.Map;

/** Optional CC API references stay behind the installed-mod guard (never loaded without CC:Tweaked). */
final class PipeProcessMonitorCcChecks {
    private PipeProcessMonitorCcChecks() {
    }

    static void verify(GameTestHelper h, BlockPos at, PipeProcessMonitorBlockEntity monitor) throws Exception {
        monitor.invalidate();
        for (Direction side : Direction.values()) {
            var p = h.getLevel().getCapability(PeripheralCapability.get(), at, side);
            h.assertTrue(p != null && p.getType().equals("bwr_pipe_monitor"), "no monitor peripheral on " + side);
        }
        var p = h.getLevel().getCapability(PeripheralCapability.get(), at, Direction.UP);
        double c = ((Number) PeripheralTestCalls.call(p, "getTemperatureC")[0]).doubleValue();
        double f = ((Number) PeripheralTestCalls.call(p, "getTemperatureF")[0]).doubleValue();
        h.assertTrue(Math.abs(c - 60.0) < 2.0 && Math.abs(f - (c * 9.0 / 5.0 + 32.0)) < 1.0e-6, "temperature in C and F: " + c + " " + f);
        h.assertTrue(PeripheralTestCalls.call(p, "getFluid")[0].equals("water"), "getFluid");
        h.assertTrue(((Number) PeripheralTestCalls.call(p, "getRadiation")[0]).doubleValue() >= 0, "getRadiation");
        h.assertTrue(PeripheralTestCalls.call(p, "getFlow")[0] instanceof Number && PeripheralTestCalls.call(p, "getFlowGpm")[0] instanceof Number, "flow in kg/s and gpm");
        var alarms = (Map<?, ?>) PeripheralTestCalls.call(p, "getAlarms")[0];
        h.assertTrue(alarms.containsKey("highRadiation") && alarms.containsKey("highTemperature") && alarms.get("highTemperature").equals(Boolean.FALSE), "getAlarms: " + alarms);
        h.assertTrue(PeripheralTestCalls.call(p, "setTemperatureSetpointC", 50.0)[0].equals(Boolean.TRUE)
                && Math.abs(monitor.highTemperatureSetpointC() - 50.0) < 1e-9, "setTemperatureSetpointC");
        monitor.invalidate();
        h.assertTrue(((Map<?, ?>) PeripheralTestCalls.call(p, "getAlarms")[0]).get("highTemperature").equals(Boolean.TRUE), "60 C is over a 50 C setpoint");
        h.assertTrue(PeripheralTestCalls.call(p, "setTemperatureSetpointF", 212.0)[0].equals(Boolean.TRUE) && Math.abs(monitor.highTemperatureSetpointC() - 100.0) < 1e-9, "setTemperatureSetpointF");
        h.assertTrue(PeripheralTestCalls.call(p, "setRadiationSetpoint", 3.0)[0].equals(Boolean.TRUE) && ((Number) PeripheralTestCalls.call(p, "getRadiationSetpoint")[0]).doubleValue() == 3.0, "radiation setpoint");
        h.assertTrue(PeripheralTestCalls.call(p, "setRadiationSetpoint", -1.0)[0].equals(Boolean.FALSE), "a bad setpoint is refused");
        var status = (Map<?, ?>) PeripheralTestCalls.call(p, "getStatus")[0];
        for (String key : new String[] {"fluid", "radiation", "lineRadiation", "fieldRadiation", "temperatureC", "temperatureF", "flowing", "flowKgPerS", "flowGpm", "highRadiation", "highTemperature", "radiationSetpoint", "temperatureSetpointC"})
            h.assertTrue(status.containsKey(key), "status lacks " + key + ": " + status);
    }
}
