package dev.bwr.mod.devtest;

import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.peripheral.IComputerAccess;
import dev.bwr.mod.panel.PanelBlockEntity;
import dev.bwr.mod.panel.component.PanelComponent;
import dev.bwr.mod.peripheral.LivePeripheral;
import dev.bwr.mod.peripheral.PanelPeripheral;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/** {@code bwr_panel} against the real CC:Tweaked classes, for the Reactor Mode Switch. Callers must be behind {@code BwrMod.isComputerCraftPresent()}. */
final class ModeSwitchCcChecks {
    private ModeSwitchCcChecks() {
    }

    static void run(GameTestHelper helper, ServerLevel level, PanelBlockEntity block, PanelComponent sw, BooleanSupplier playerTurnsIt) {
        try {
            PanelPeripheral panel = new PanelPeripheral(block);
            String label = sw.label();
            Map<?, ?> listed = (Map<?, ?>) panel.list().get(label);
            helper.assertTrue(listed != null && "bwr:reactor_mode_switch".equals(listed.get("type")), "list shows the switch: " + panel.list());
            Map<String, Object> got = panel.get(label);
            Map<?, ?> outputs = (Map<?, ?>) got.get("outputs");
            helper.assertTrue(outputs != null && outputs.get("position").equals(0.0) && outputs.get("shutdown").equals(1.0)
                    && outputs.get("run").equals(0.0), "get shows its outputs: " + got);
            Map<?, ?> controls = panel.getInputs();
            helper.assertTrue(controls.get(label) instanceof Map<?, ?> ports && ports.get("startup").equals(0.0), "getInputs lists it: " + controls);
            // a computer has no way to turn it: set writes inputs and this switch has none
            boolean refused = false;
            try {
                panel.set(label, 2);
            } catch (LuaException e) {
                refused = true;
            }
            helper.assertTrue(refused && sw.output(0) == 0.0, "set is refused and the switch did not move");
            refused = false;
            try {
                panel.setPort(label, "position", 2);
            } catch (LuaException e) {
                refused = true;
            }
            helper.assertTrue(refused && sw.output(0) == 0.0, "setPort too");
            List<Object[]> events = new ArrayList<>();
            IComputerAccess computer = (IComputerAccess) Proxy.newProxyInstance(ModeSwitchCcChecks.class.getClassLoader(),
                    new Class<?>[] {IComputerAccess.class}, (proxy, method, args) -> {
                        if (method.getName().equals("queueEvent")) {
                            Object[] event = new Object[1 + ((Object[]) args[1]).length];
                            event[0] = args[0];
                            System.arraycopy((Object[]) args[1], 0, event, 1, event.length - 1);
                            events.add(event);
                        } else if (method.getName().equals("getAttachmentName")) {
                            return "top";
                        } else if (method.getName().equals("getID")) {
                            return 1;
                        } else if (method.getName().equals("equals")) {
                            return proxy == args[0];
                        } else if (method.getName().equals("hashCode")) {
                            return System.identityHashCode(proxy);
                        }
                        return null;
                    });
            PanelPeripheral.install();
            LivePeripheral live = new LivePeripheral(level, block.getBlockPos(), block.getBlockState().getBlock(), "bwr_panel",
                    PanelPeripheral.class, () -> new PanelPeripheral(block));
            live.attach(computer);
            try {
                helper.assertTrue(playerTurnsIt.getAsBoolean() && sw.output(0) == 1.0, "a player with the key turns it");
                boolean position = false;
                boolean refuel = false;
                for (Object[] event : events) {
                    position |= event[0].equals("bwr_panel_input") && event[2].equals(label) && event[3].equals(1.0) && event[4].equals("position");
                    refuel |= event[4].equals("refuel") && event[3].equals(1.0);
                }
                helper.assertTrue(position && refuel, "bwr_panel_input events for position and refuel: " + events.size());
            } finally {
                live.detach(computer);
            }
        } catch (LuaException e) {
            helper.fail("unexpected LuaException: " + e.getMessage());
        }
    }
}
