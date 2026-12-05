package dev.bwr.mod.devtest;

import dev.bwr.mod.suppression.SuppressionPoolBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;

/** CC side of A66SuppressionCcTests, kept out of the GameTest class so a server without CC can load it. */
final class A66SuppCcChecks {
    private A66SuppCcChecks() {}

    /** The peripheral a modem would see on {@code pos}, face {@code side}: the pool's, reaching this pool's controller. */
    static void offers(GameTestHelper h, ServerLevel l, BlockPos pos, SuppressionPoolBlockEntity pool, String what) throws Exception {
        for (Direction side : Direction.values()) {
            var p = l.getCapability(dan200.computercraft.api.peripheral.PeripheralCapability.get(), pos, side);
            h.assertTrue(p != null, what + " offers no computer face on " + side);
            h.assertTrue("bwr_suppression_pool".equals(p.getType()), what + " has type " + p.getType());
            var formed = PeripheralTestCalls.call(l.getServer(), p, "isFormed");
            h.assertTrue(formed.length == 1 && Boolean.TRUE.equals(formed[0]), what + " does not reach a formed pool");
            // The pool's own water temperature comes back through the face: it is this controller's pool.
            var temperature = PeripheralTestCalls.call(l.getServer(), p, "getTemperature");
            h.assertTrue(temperature.length == 1 && ((Number) temperature[0]).doubleValue() == pool.pool().getTemperatureC(),
                    what + " does not read this pool");
        }
    }

    static void offersNothing(GameTestHelper h, ServerLevel l, BlockPos pos, String what) {
        for (Direction side : Direction.values())
            h.assertTrue(l.getCapability(dan200.computercraft.api.peripheral.PeripheralCapability.get(), pos, side) == null,
                    what + " offers a computer face on " + side);
    }
}
