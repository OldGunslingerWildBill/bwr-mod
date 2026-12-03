package dev.bwr.mod.devtest;

import dan200.computercraft.api.lua.LuaException;
import dev.bwr.mod.panel.PanelBlockEntity;
import dev.bwr.mod.panel.component.PanelComponent;
import dev.bwr.mod.peripheral.PanelPeripheral;
import net.minecraft.gametest.framework.GameTestHelper;

import java.util.Map;
import java.util.function.BiConsumer;

/**
 * The interlock relay's calls on {@code bwr_panel} against the real CC:Tweaked classes. References CC types, so callers
 * must be behind {@code BwrMod.isComputerCraftPresent()}.
 */
final class RelayCcChecks {
    private RelayCcChecks() {
    }

    static void run(GameTestHelper helper, PanelBlockEntity block, PanelComponent relay, BiConsumer<Integer, Double> setCc) {
        try {
            PanelPeripheral panel = new PanelPeripheral(block);
            String label = relay.label();
            Map<String, Object> info = panel.relayInfo(label);
            helper.assertTrue(Boolean.FALSE.equals(info.get("tripped")) && ((Number) info.get("channels")).intValue() == 2
                    && ((Number) info.get("required")).intValue() == 2 && Boolean.FALSE.equals(info.get("autoReset")), "relayInfo reads the settings: " + info);
            Map<?, ?> channels = (Map<?, ?>) info.get("channel");
            Map<?, ?> second = (Map<?, ?>) channels.get(2);
            helper.assertTrue(((Map<?, ?>) channels.get(1)).get("mode").equals("above") && second.get("mode").equals("below")
                    && ((Number) second.get("setpoint")).doubleValue() == 9.0, "relayInfo lists each channel in use: " + channels);
            setCc.accept(0, 5.0);
            setCc.accept(1, 3.0);
            info = panel.relayInfo(label);
            Map<?, ?> first = (Map<?, ?>) info.get("firstOut");
            helper.assertTrue(Boolean.TRUE.equals(info.get("tripped")) && Boolean.TRUE.equals(first.get(1)) && Boolean.TRUE.equals(first.get(2))
                    && Boolean.FALSE.equals(first.get(3)) && Boolean.TRUE.equals(info.get("demand")), "relayInfo reads the trip and the first-out: " + info);
            Map<String, Object> outputs = castMap(panel.get(label).get("outputs"));
            helper.assertTrue(((Number) outputs.get("state")).doubleValue() == 1.0 && ((Number) outputs.get("tripped1")).doubleValue() == 1.0,
                    "get() shows the state and the channel outputs: " + outputs);
            helper.assertTrue(!panel.relayReset(label) && Boolean.TRUE.equals(panel.relayInfo(label).get("tripped")),
                    "relayReset is refused while the condition holds");
            setCc.accept(0, 0.0);
            helper.assertTrue(panel.relayReset(label) && Boolean.FALSE.equals(panel.relayInfo(label).get("tripped")), "relayReset works once it has cleared");
            boolean threw = false;
            try {
                panel.relayInfo("NO-SUCH");
            } catch (LuaException expected) {
                threw = true;
            }
            helper.assertTrue(threw, "an unknown label is an error");
        } catch (LuaException e) {
            helper.fail("unexpected " + e);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Object value) {
        return (Map<String, Object>) value;
    }
}
