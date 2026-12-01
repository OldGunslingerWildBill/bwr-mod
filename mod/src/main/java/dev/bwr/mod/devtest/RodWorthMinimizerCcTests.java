package dev.bwr.mod.devtest;

import dev.bwr.mod.BwrMod;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The rod worth minimizer's CC:Tweaked peripheral. This holder names no CC type; the checks run only when CC is present. */
@GameTestHolder("bwr")
@PrefixGameTestTemplate(false)
public final class RodWorthMinimizerCcTests {
    private RodWorthMinimizerCcTests() {
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void theMinimizersPeripheralReportsAndSwitches(GameTestHelper helper) {
        if (!BwrMod.isComputerCraftPresent()) {
            helper.succeed();
            return;
        }
        RodWorthMinimizerCcChecks.run(helper);
    }
}
