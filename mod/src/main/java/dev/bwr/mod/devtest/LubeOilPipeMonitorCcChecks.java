package dev.bwr.mod.devtest;

import dan200.computercraft.api.peripheral.PeripheralCapability;
import dev.bwr.mod.power.LubeOilPipeMonitorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;

import java.util.Map;

/** Optional CC API references stay behind the installed-mod guard (never loaded without CC:Tweaked). */
final class LubeOilPipeMonitorCcChecks {
    private LubeOilPipeMonitorCcChecks() {
    }

    static void verify(GameTestHelper h, BlockPos at, LubeOilPipeMonitorBlockEntity monitor, double oilC, double psig) throws Exception {
        monitor.invalidate();
        for (Direction side : Direction.values()) {
            var p = h.getLevel().getCapability(PeripheralCapability.get(), at, side);
            h.assertTrue(p != null && p.getType().equals("bwr_oil_pipe_monitor"), "no oil monitor peripheral on " + side);
        }
        var p = h.getLevel().getCapability(PeripheralCapability.get(), at, Direction.UP);
        double c = ((Number) PeripheralTestCalls.call(p, "getTemperatureC")[0]).doubleValue();
        double f = ((Number) PeripheralTestCalls.call(p, "getTemperatureF")[0]).doubleValue();
        h.assertTrue(Math.abs(c - oilC) < 1e-6 && Math.abs(f - (c * 9.0 / 5.0 + 32.0)) < 1.0e-6, "temperature in C and F: " + c + " " + f);
        h.assertTrue(PeripheralTestCalls.call(p, "getFluid")[0].equals("lube oil"), "getFluid");
        h.assertTrue(Math.abs(((Number) PeripheralTestCalls.call(p, "getPressure")[0]).doubleValue() - psig) < 1e-6, "getPressure");
        h.assertTrue(((Number) PeripheralTestCalls.call(p, "getFlow")[0]).doubleValue() > 1.0, "getFlow in rated bearing flows");
        var alarms = (Map<?, ?>) PeripheralTestCalls.call(p, "getAlarms")[0];
        h.assertTrue(alarms.containsKey("highTemperature") && alarms.containsKey("lowPressure")
                && alarms.get("highTemperature").equals(Boolean.FALSE) && alarms.get("lowPressure").equals(Boolean.FALSE), "getAlarms: " + alarms);
        h.assertTrue(PeripheralTestCalls.call(p, "setTemperatureSetpointC", 20.0)[0].equals(Boolean.TRUE)
                && Math.abs(monitor.highTemperatureSetpointC() - 20.0) < 1e-9, "setTemperatureSetpointC");
        monitor.invalidate();
        h.assertTrue(((Map<?, ?>) PeripheralTestCalls.call(p, "getAlarms")[0]).get("highTemperature").equals(Boolean.TRUE), "the oil is over a 20 C setpoint");
        h.assertTrue(PeripheralTestCalls.call(p, "setTemperatureSetpointF", 212.0)[0].equals(Boolean.TRUE) && Math.abs(monitor.highTemperatureSetpointC() - 100.0) < 1e-9, "setTemperatureSetpointF");
        h.assertTrue(PeripheralTestCalls.call(p, "setPressureSetpoint", 45.0)[0].equals(Boolean.TRUE) && ((Number) PeripheralTestCalls.call(p, "getPressureSetpoint")[0]).doubleValue() == 45.0, "pressure setpoint");
        monitor.invalidate();
        h.assertTrue(((Map<?, ?>) PeripheralTestCalls.call(p, "getAlarms")[0]).get("lowPressure").equals(Boolean.TRUE), "the header is under a 45 psig setpoint");
        h.assertTrue(PeripheralTestCalls.call(p, "setPressureSetpoint", -1.0)[0].equals(Boolean.FALSE), "a bad setpoint is refused");
        h.assertTrue(PeripheralTestCalls.call(p, "setTemperatureSetpointC", 500.0)[0].equals(Boolean.FALSE), "a bad temperature setpoint is refused");
        var status = (Map<?, ?>) PeripheralTestCalls.call(p, "getStatus")[0];
        for (String key : new String[] {"fluid", "temperatureC", "temperatureF", "pressureKnown", "pressurePsig", "flow", "tanks", "sections", "highTemperature", "lowPressure", "temperatureSetpointC", "pressureSetpoint"})
            h.assertTrue(status.containsKey(key), "status lacks " + key + ": " + status);
    }
}
