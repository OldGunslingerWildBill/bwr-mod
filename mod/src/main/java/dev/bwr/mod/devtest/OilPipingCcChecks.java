package dev.bwr.mod.devtest;

import dan200.computercraft.api.peripheral.PeripheralCapability;
import dev.bwr.mod.power.LubeOilValveBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;

import java.util.Map;

/** The computer faces of the Lube Oil Valve (TURBINE-AUX.md). Optional CC API references stay behind the installed-mod guard of the test that calls this. */
final class OilPipingCcChecks {
    private OilPipingCcChecks() {}

    static void valve(GameTestHelper h, ServerLevel l, BlockPos pos) throws Exception {
        for (Direction d : Direction.values())
            h.assertTrue(l.getCapability(PeripheralCapability.get(), pos, d) != null, "a computer face on " + d);
        var face = l.getCapability(PeripheralCapability.get(), pos, Direction.UP);
        h.assertTrue(face.getType().equals("bwr_lube_oil_valve"), "the valve's peripheral type: " + face.getType());
        PeripheralTestCalls.call(face, "close");
        h.assertTrue(!l.getBlockState(pos).getValue(LubeOilValveBlock.OPEN), "close() shuts the valve");
        h.assertTrue(Boolean.TRUE.equals(PeripheralTestCalls.call(face, "isClosed")[0]) && Boolean.FALSE.equals(PeripheralTestCalls.call(face, "isOpen")[0]), "and reads shut");
        var st = (Map<?, ?>) PeripheralTestCalls.call(face, "getStatus")[0];
        h.assertTrue(Boolean.TRUE.equals(st.get("limitClosed")) && Boolean.FALSE.equals(st.get("limitOpen")) && ((Number) st.get("position")).doubleValue() == 0, "the status reads shut: " + st);
        PeripheralTestCalls.call(face, "open");
        h.assertTrue(l.getBlockState(pos).getValue(LubeOilValveBlock.OPEN), "open() opens it");
        st = (Map<?, ?>) PeripheralTestCalls.call(face, "getStatus")[0];
        h.assertTrue(Boolean.TRUE.equals(st.get("limitOpen")) && Boolean.FALSE.equals(st.get("limitClosed")) && ((Number) st.get("position")).doubleValue() == 1
                && Boolean.TRUE.equals(st.get("open")), "the status reads open: " + st);
        PeripheralTestCalls.call(face, "setOpen", false);
        h.assertTrue(!l.getBlockState(pos).getValue(LubeOilValveBlock.OPEN), "setOpen(false) shuts it");
        PeripheralTestCalls.call(face, "setOpen", true);
    }

    /** The twelve positions over the computer face: setPosition and getStep go round, getPosition is the fraction, the limits are the ends. */
    static void valvePositions(GameTestHelper h, ServerLevel l, BlockPos pos) throws Exception {
        var face = l.getCapability(PeripheralCapability.get(), pos, Direction.UP);
        for (int n = 0; n <= LubeOilValveBlock.MAX_STEP; n++) {
            Object set = PeripheralTestCalls.call(face, "setPosition", n)[0];
            int step = ((Number) PeripheralTestCalls.call(face, "getStep")[0]).intValue();
            double fraction = ((Number) PeripheralTestCalls.call(face, "getPosition")[0]).doubleValue();
            h.assertTrue(((Number) set).intValue() == n && step == n && LubeOilValveBlock.step(l.getBlockState(pos)) == n, "setPosition(" + n + ") then getStep(): " + step);
            h.assertTrue(Math.abs(fraction - n / 11.0) < 1e-12, "getPosition() is the step over 11 at step " + n + ": " + fraction);
            h.assertTrue(Boolean.valueOf(n == 11).equals(PeripheralTestCalls.call(face, "isOpen")[0]) && Boolean.valueOf(n == 0).equals(PeripheralTestCalls.call(face, "isClosed")[0]),
                    "the open limit is made at 11 only and the closed limit at 0 only (step " + n + ")");
            var st = (Map<?, ?>) PeripheralTestCalls.call(face, "getStatus")[0];
            h.assertTrue(((Number) st.get("step")).intValue() == n && ((Number) st.get("steps")).intValue() == 11 && Boolean.valueOf(n > 0).equals(st.get("passing")), "the status at step " + n + ": " + st);
        }
        for (int bad : new int[] {-1, 12}) {
            boolean refused = false;
            try { PeripheralTestCalls.call(face, "setPosition", bad); } catch (dan200.computercraft.api.lua.LuaException e) { refused = true; }
            h.assertTrue(refused && LubeOilValveBlock.step(l.getBlockState(pos)) == 11, "setPosition(" + bad + ") is an error and moves nothing");
        }
        PeripheralTestCalls.call(face, "close");
        h.assertTrue(((Number) PeripheralTestCalls.call(face, "getStep")[0]).intValue() == 0, "close() is step 0");
        PeripheralTestCalls.call(face, "open");
        h.assertTrue(((Number) PeripheralTestCalls.call(face, "getStep")[0]).intValue() == 11, "open() is step 11");
    }
}
