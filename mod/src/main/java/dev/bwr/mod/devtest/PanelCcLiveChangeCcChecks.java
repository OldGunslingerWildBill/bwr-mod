package dev.bwr.mod.devtest;

import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.peripheral.IComputerAccess;
import dan200.computercraft.api.peripheral.IPeripheral;
import dan200.computercraft.api.peripheral.PeripheralCapability;
import dev.bwr.mod.devtest.PanelCcLiveChangeTests.Fx;
import dev.bwr.mod.panel.PanelOps;
import dev.bwr.mod.panel.component.ComponentTypes;
import dev.bwr.mod.panel.component.Footprint;
import dev.bwr.mod.panel.component.OperateAction;
import dev.bwr.mod.panel.component.PanelComponent;
import dev.bwr.mod.registry.BwrBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The CC side of {@link PanelCcLiveChangeTests}. The peripheral is obtained once through the capability a modem asks for,
 * and the same object (and the same attached computer) is used for the whole test, so every answer is what a running
 * program would get from a panel that changed under it. Calls go through {@code IDynamicPeripheral.callMethod} like a
 * computer's, not through {@link PanelPeripheral} directly.
 */
final class PanelCcLiveChangeCcChecks {
    private PanelCcLiveChangeCcChecks() {
    }

    /** The peripheral a modem holds, and the computer attached to it. */
    private static final class Held {
        final GameTestHelper h;
        final IPeripheral peripheral;
        final BlockPos pos;
        final List<Object[]> events = new ArrayList<>();
        final IComputerAccess computer;
        private final net.minecraft.server.level.ServerLevel level;

        Held(GameTestHelper h, Fx f, BlockPos pos) {
            this.h = h;
            this.pos = pos;
            this.level = f.level;
            this.peripheral = level.getCapability(PeripheralCapability.get(), pos, Direction.NORTH);
            h.assertTrue(peripheral != null, "no peripheral on the panel block at " + pos);
            h.assertTrue("bwr_panel".equals(peripheral.getType()), "peripheral type " + peripheral.getType());
            computer = (IComputerAccess) Proxy.newProxyInstance(PanelCcLiveChangeCcChecks.class.getClassLoader(),
                    new Class<?>[] {IComputerAccess.class}, (proxy, method, args) -> {
                        switch (method.getName()) {
                            case "queueEvent" -> {
                                Object[] rest = (Object[]) args[1];
                                Object[] event = new Object[1 + rest.length];
                                event[0] = args[0];
                                System.arraycopy(rest, 0, event, 1, rest.length);
                                events.add(event);
                            }
                            case "getAttachmentName" -> {
                                return "top";
                            }
                            case "getID" -> {
                                return 1;
                            }
                            case "equals" -> {
                                return proxy == args[0];
                            }
                            case "hashCode" -> {
                                return System.identityHashCode(proxy);
                            }
                            default -> {
                            }
                        }
                        return null;
                    });
            peripheral.attach(computer);
        }

        void detach() {
            peripheral.detach(computer);
        }

        Object[] call(String method, Object... args) throws LuaException {
            return PeripheralTestCalls.call(level.getServer(), peripheral, method, args);
        }

        @SuppressWarnings("unchecked")
        Map<String, Object> list() throws LuaException {
            return (Map<String, Object>) call("list")[0];
        }

        @SuppressWarnings("unchecked")
        Map<String, Object> inputs() throws LuaException {
            return (Map<String, Object>) call("getInputs")[0];
        }

        @SuppressWarnings("unchecked")
        Map<String, Object> get(String label) throws LuaException {
            return (Map<String, Object>) call("get", label)[0];
        }

        /** The error a call raises, or null when it answered. */
        String error(String method, Object... args) {
            try {
                call(method, args);
                return null;
            } catch (LuaException e) {
                return String.valueOf(e.getMessage());
            }
        }

        void expectNoComponent(String label) {
            String error = error("get", label);
            h.assertTrue(error != null && error.contains("No component labelled " + label),
                    "get(" + label + ") should say 'No component labelled', got: " + error);
        }

        void expectLabels(String what, String... labels) throws LuaException {
            Map<String, Object> list = list();
            boolean same = list.size() == labels.length;
            for (String label : labels) {
                same &= list.containsKey(label);
            }
            h.assertTrue(same, what + ": list() should be " + java.util.Arrays.toString(labels) + " but is " + list.keySet());
        }

        void expectEvents(int count, String what) {
            h.assertTrue(events.size() == count, what + ": expected " + count + " events, have " + events.size() + " " + describe());
        }

        /** The latest event is bwr_panel_input(top, label, value, port). */
        void expectLast(String label, double value, String what) {
            h.assertTrue(!events.isEmpty(), what + ": no event at all");
            Object[] e = events.get(events.size() - 1);
            h.assertTrue(e.length == 5 && "bwr_panel_input".equals(e[0]) && "top".equals(e[1]) && label.equals(e[2])
                            && e[3] instanceof Double d && d == value && "state".equals(e[4]),
                    what + ": last event should be bwr_panel_input(top, " + label + ", " + value + ", state) but is " + describe());
        }

        private String describe() {
            StringBuilder out = new StringBuilder("[");
            for (Object[] e : events) {
                out.append(java.util.Arrays.toString(e));
            }
            return out.append(']').toString();
        }
    }

    private static PanelComponent mount(GameTestHelper h, Fx f, BlockPos block, int cx, int cy, int size) {
        PanelComponent component = PanelOps.placeDirect(f.level, block, cx, cy, ComponentTypes.PUSHBUTTON, Footprint.of(size, size));
        h.assertTrue(component != null, "pushbutton " + size + "x" + size + " did not fit at " + cx + "," + cy + " of " + block);
        return component;
    }

    /** Presses and releases a button the way a player's click does; two events when the computer sees both changes. */
    private static void click(GameTestHelper h, Fx f, BlockPos block, PanelComponent button) {
        f.standNear(block);
        h.assertTrue(PanelOps.operate(f.player, block, button.id(), OperateAction.PRESS, 0), "press refused for " + button.label());
        h.assertTrue(PanelOps.operate(f.player, block, button.id(), OperateAction.RELEASE, 0), "release refused for " + button.label());
    }

    private static void done(String name) {
        System.out.println("PANEL CC LIVE CHANGE PASSED: " + name);
    }

    // ---------------------------------------------------------------- 1 to 3

    static void componentChanges(GameTestHelper h, Fx f) throws LuaException {
        BlockPos p = f.origin;
        f.panel(p, Direction.NORTH);
        PanelComponent plate = PanelOps.placeDirect(f.level, p, 1, 1, ComponentTypes.NAMEPLATE, Footprint.of(4, 1));
        h.assertTrue(plate != null, "nameplate did not fit");

        Held held = new Held(h, f, p);
        try {
            held.expectLabels("before anything is added", plate.label());
            h.assertTrue(held.inputs().isEmpty(), "a nameplate has no outputs, getInputs is empty: " + held.inputs());

            // 1: mounted after the peripheral was obtained
            PanelComponent button = mount(h, f, p, 1, 4, 3);
            String label = button.label();
            held.expectLabels("after mounting a pushbutton", plate.label(), label);
            Map<String, Object> got = held.get(label);
            h.assertTrue("bwr:pushbutton".equals(got.get("type")) && got.get("width").equals(3), "get(" + label + "): " + got);
            h.assertTrue(held.inputs().containsKey(label), "getInputs lists the new button: " + held.inputs());
            click(h, f, p, button);
            held.expectEvents(2, "pressing and releasing the new button");
            h.assertTrue(held.events.get(0)[3].equals(1.0) && held.events.get(1)[3].equals(0.0)
                    && label.equals(held.events.get(0)[2]), "press then release events: " + held.events.size());
            held.expectLast(label, 0.0, "release of the new button");
            done("1 mounted after the peripheral was obtained: listed, gettable, raises events");

            // 2: removed
            h.assertTrue(PanelOps.remove(f.player, p, button.id()), "the wrench did not remove the button");
            held.expectLabels("after removing the pushbutton", plate.label());
            held.expectNoComponent(label);
            h.assertTrue(!held.inputs().containsKey(label) && held.inputs().isEmpty(), "no stale getInputs entry: " + held.inputs());
            String setError = held.error("set", label, 1.0);
            h.assertTrue(setError != null && setError.contains("No component labelled"), "set on a removed label is an error: " + setError);
            held.expectEvents(2, "a removed button raises nothing");
            done("2 removed: gone from list, get() throws 'No component labelled', no stale getInputs entry");

            // 3: removed, then mounted again under the same label (the first free label is the freed one), bigger this time
            PanelComponent again = mount(h, f, p, 1, 4, 4);
            h.assertTrue(label.equals(again.label()), "the freed label is handed out again: " + again.label() + " vs " + label);
            Map<String, Object> second = held.get(label);
            h.assertTrue(second.get("width").equals(4) && second.get("height").equals(4), "get() describes the new 4x4 button: " + second);
            h.assertTrue(((Map<?, ?>) held.list().get(label)).get("width").equals(4), "list() shows the new size: " + held.list());
            h.assertTrue(((Map<?, ?>) second.get("outputs")).get("state").equals(0.0), "the new button starts released: " + second);
            click(h, f, p, again);
            held.expectEvents(4, "pressing and releasing the re-mounted button");
            held.expectLast(label, 0.0, "re-mounted button");
            h.assertTrue(held.events.get(2)[3].equals(1.0), "the re-mounted button's press is event 3");
            done("3 removed then re-added under the same label: seen again with the new component's values and events");
        } finally {
            held.detach();
        }
    }

    // ---------------------------------------------------------------- 4 to 6

    static void groupChanges(GameTestHelper h, Fx f) throws LuaException {
        BlockPos p = f.origin;
        BlockPos q = p.west(); // the next column of a north-facing panel
        f.panel(p, Direction.NORTH);
        PanelComponent first = mount(h, f, p, 1, 1, 3);
        Held held = new Held(h, f, p);
        try {
            held.expectLabels("one block", first.label());

            // 4: a second block placed next to it afterwards joins
            f.panel(q, Direction.NORTH);
            held.expectLabels("an empty block joined, nothing new listed", first.label());
            PanelComponent joined = mount(h, f, q, 1, 1, 3);
            h.assertTrue(!joined.label().equals(first.label()), "the group gives the new button its own label: " + joined.label());
            held.expectLabels("after a component on the new block", first.label(), joined.label());
            h.assertTrue(held.get(joined.label()).get("type").equals("bwr:pushbutton"), "get() reaches the component on the new block");
            h.assertTrue(held.inputs().containsKey(joined.label()) && held.inputs().containsKey(first.label()), "getInputs has both: " + held.inputs());
            click(h, f, q, joined);
            held.expectEvents(2, "operating the button on the second block");
            held.expectLast(joined.label(), 0.0, "button on the second block");
            h.assertTrue(joined.label().equals(held.events.get(0)[2]) && held.events.get(0)[3].equals(1.0), "its press event reached the computer attached on the first block");
            done("4 a block placed later joins: its component is listed, gettable and raises events to the computer on the first block");

            // 5: the second block removed again
            f.level.destroyBlock(q, false);
            held.expectLabels("second block broken", first.label());
            held.expectNoComponent(joined.label());
            h.assertTrue(held.inputs().containsKey(first.label()) && !held.inputs().containsKey(joined.label()), "getInputs: " + held.inputs());
            h.assertTrue(held.get(first.label()).get("width").equals(3), "the first block's component is still there");
            int before = held.events.size();
            click(h, f, p, first);
            held.expectEvents(before + 2, "the first block still raises events");
            done("5 the second block removed: its components leave, the first block's stay, nothing throws");

            // 6a: other facing next to it: not a member
            f.panel(q, Direction.SOUTH);
            PanelComponent south = mount(h, f, q, 1, 1, 4);
            held.expectLabels("a south-facing block beside a north-facing one", first.label());
            h.assertTrue(held.get(first.label()).get("width").equals(3), "get(" + first.label() + ") is still the first block's, not the foreign block's same label");
            h.assertTrue(held.inputs().size() == 1, "getInputs has only the first group: " + held.inputs());
            int mark = held.events.size();
            click(h, f, q, south);
            held.expectEvents(mark, "a control of the other facing raises nothing for this computer");
            f.level.destroyBlock(q, false);

            // 6b: other panel type, same facing: not a member either
            f.panel(q, BwrBlocks.CONTROL_PANEL_BENCHBOARD.get().defaultBlockState(), Direction.NORTH);
            PanelComponent bench = mount(h, f, q, 1, 1, 4);
            held.expectLabels("a benchboard beside a vertical panel", first.label());
            h.assertTrue(held.get(first.label()).get("width").equals(3), "get() is still the vertical block's component");
            click(h, f, q, bench);
            held.expectEvents(mark, "a control of the other panel type raises nothing for this computer");
            f.level.destroyBlock(q, false);
            held.expectLabels("and gone again", first.label());
            done("6 a block of another facing or another panel type placed beside does not join (list, get, getInputs and events all stay with the first group)");
        } finally {
            held.detach();
        }
    }

    // ---------------------------------------------------------------- 7

    static void anchorRemoved(GameTestHelper h, Fx f) throws LuaException {
        BlockPos p = f.origin;
        BlockPos q = p.west();
        f.panel(p, Direction.NORTH);
        f.panel(q, Direction.NORTH);
        PanelComponent onP = mount(h, f, p, 1, 1, 3);
        PanelComponent onQ = mount(h, f, q, 1, 1, 3);
        Held held = new Held(h, f, p);
        try {
            held.expectLabels("two blocks", onP.label(), onQ.label());
            f.level.destroyBlock(p, false);

            String list = held.error("list");
            String get = held.error("get", onQ.label());
            String inputs = held.error("getInputs");
            String set = held.error("set", onQ.label(), 1.0);
            h.assertTrue(list != null && get != null && inputs != null && set != null,
                    "every call on the held peripheral of a broken block raises a Lua error: list=" + list + " get=" + get + " getInputs=" + inputs + " set=" + set);
            h.assertTrue("bwr_panel".equals(held.peripheral.getType()), "getType still answers");
            for (Direction side : Direction.values()) {
                h.assertTrue(f.level.getCapability(PeripheralCapability.get(), p, side) == null, "the broken block still offers a peripheral on " + side);
            }
            // the block next to it is a panel of its own now and its fresh peripheral sees only its own component
            Held other = new Held(h, f, q);
            try {
                other.expectLabels("the surviving block", onQ.label());
            } finally {
                other.detach();
            }
            // the computer attached on the broken block hears nothing from the survivor (the broken block is in no group)
            f.standNear(q);
            h.assertTrue(PanelOps.operate(f.player, q, onQ.id(), OperateAction.PRESS, 0), "press on the survivor");
            held.expectEvents(0, "the computer attached to the broken block");
            System.out.println("PANEL CC LIVE CHANGE RECORD: broken anchor block -> calls raise LuaException: list='" + list + "' get='" + get + "'; capability null on all sides; no events to the stale attachment");
            done("7 the block the peripheral was obtained on is broken: calls fail with a Lua error, the capability is gone, nothing crashes");
        } finally {
            held.detach();
        }
    }

    // ---------------------------------------------------------------- 8

    /** Chunk x of block A is {@code origin >> 4}; block B is one block west, in the chunk before it. */
    static void chunkUnload(GameTestHelper h, Fx f) {
        BlockPos a = f.origin;
        BlockPos b = a.west();
        int cz = a.getZ() >> 4;
        int chunkA = a.getX() >> 4;
        int chunkB = b.getX() >> 4;
        int keep = chunkA + 2; // two chunks east of A, three from B
        h.assertTrue(chunkB == chunkA - 1 && (a.getX() & 15) == 0, "fixture: A must be the westmost block of its chunk");
        final Held[] held = new Held[1];
        final PanelComponent[] onA = new PanelComponent[1];
        final PanelComponent[] onB = new PanelComponent[1];
        Runnable cleanup = () -> {
            if (held[0] != null) {
                held[0].detach();
            }
            f.force(chunkA, cz);
            f.force(chunkB, cz);
            f.close();
        };
        try {
            f.force(chunkB, cz);
            f.force(chunkA, cz);
            f.force(keep, cz);
            f.clear();
            f.panel(a, Direction.NORTH);
            f.panel(b, Direction.NORTH);
            onA[0] = mount(h, f, a, 1, 1, 3);
            onB[0] = mount(h, f, b, 1, 1, 3);
            held[0] = new Held(h, f, a);
            held[0].expectLabels("both blocks loaded", onA[0].label(), onB[0].label());
            f.unforce(chunkB, cz);
            f.unforce(chunkA, cz);
        } catch (RuntimeException | Error e) {
            cleanup.run();
            throw e;
        } catch (LuaException e) {
            cleanup.run();
            throw new AssertionError("unexpected LuaException: " + e.getMessage(), e);
        }
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(f.level.getChunkSource().getChunkNow(chunkB, cz) == null
                                && f.level.getChunkSource().getChunkNow(chunkA, cz) != null,
                        "waiting for B's chunk to unload while A's stays loaded: A="
                                + (f.level.getChunkSource().getChunkNow(chunkA, cz) != null) + " B=" + (f.level.getChunkSource().getChunkNow(chunkB, cz) != null)))
                .thenExecute(() -> {
                    try {
                        held[0].expectLabels("B's chunk unloaded", onA[0].label());
                        held[0].expectNoComponent(onB[0].label());
                        h.assertTrue(held[0].inputs().size() == 1 && held[0].inputs().containsKey(onA[0].label()), "getInputs: " + held[0].inputs());
                        h.assertTrue(f.level.getChunkSource().getChunkNow(chunkB, cz) == null, "calling the peripheral did not reload B's chunk");
                        click(h, f, a, onA[0]);
                        held[0].expectEvents(2, "A's own button while B is unloaded");
                        done("8a a member whose chunk is unloaded drops out of list, get and getInputs, and the loaded member still works");
                    } catch (RuntimeException | Error e) {
                        cleanup.run();
                        throw e;
                    } catch (LuaException e) {
                        cleanup.run();
                        throw new AssertionError("unexpected LuaException: " + e.getMessage(), e);
                    }
                })
                .thenExecute(() -> {
                    try {
                        f.force(chunkB, cz); // loads it again
                        PanelComponent reloaded = null;
                        if (f.level.getBlockEntity(b) instanceof dev.bwr.mod.panel.PanelBlockEntity be) {
                            for (PanelComponent component : be.owned()) {
                                reloaded = component;
                            }
                        }
                        h.assertTrue(reloaded != null, "B's component was saved and loaded again");
                        String label = onB[0].label();
                        held[0].expectLabels("B's chunk loaded again", onA[0].label(), label);
                        h.assertTrue(held[0].get(label).get("type").equals("bwr:pushbutton"), "get() reaches B's reloaded component");
                        h.assertTrue(held[0].inputs().size() == 2, "getInputs has both again: " + held[0].inputs());
                        int mark = held[0].events.size();
                        click(h, f, b, reloaded);
                        held[0].expectEvents(mark + 2, "the reloaded button of B");
                        h.assertTrue(label.equals(held[0].events.get(mark)[2]), "its events reached the computer attached on A");
                        done("8b the member comes back after its chunk reloads: listed again, operable, events reach the computer on the other block");
                    } catch (LuaException e) {
                        throw new AssertionError("unexpected LuaException: " + e.getMessage(), e);
                    } finally {
                        cleanup.run();
                    }
                })
                .thenSucceed();
    }
}
