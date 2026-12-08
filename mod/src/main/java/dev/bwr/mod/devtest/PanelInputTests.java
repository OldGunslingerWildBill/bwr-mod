package dev.bwr.mod.devtest;

import com.mojang.authlib.GameProfile;
import dev.bwr.mod.panel.PanelBlock;
import dev.bwr.mod.panel.PanelBlockEntity;
import dev.bwr.mod.panel.PanelGroup;
import dev.bwr.mod.panel.PanelOps;
import dev.bwr.mod.panel.PanelType;
import dev.bwr.mod.panel.component.AnnunciatorData;
import dev.bwr.mod.panel.component.AnnunciatorLogic;
import dev.bwr.mod.panel.component.BarGraphData;
import dev.bwr.mod.panel.component.BarGraphLogic;
import dev.bwr.mod.panel.component.ComponentType;
import dev.bwr.mod.panel.component.ComponentTypes;
import dev.bwr.mod.panel.component.ControlSwitchData;
import dev.bwr.mod.panel.component.Footprint;
import dev.bwr.mod.panel.component.KeySwitchData;
import dev.bwr.mod.panel.component.OperateAction;
import dev.bwr.mod.panel.component.PanelComponent;
import dev.bwr.mod.panel.component.PanelKeyItem;
import dev.bwr.mod.panel.component.PushbuttonData;
import dev.bwr.mod.panel.component.RotarySelectorData;
import dev.bwr.mod.panel.component.SetpointKnobData;
import dev.bwr.mod.panel.component.ThumbwheelData;
import dev.bwr.mod.panel.component.ToggleSwitchData;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.registry.BwrItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/**
 * Control panel inputs, indicators and annunciators (spec 2.1, first two
 * tables): placement and operation of each type, spring return, key refusal,
 * the annunciator sequence with group ACK and RESET, and the save / network
 * round trip of every one.
 *
 * <p>Same discipline as {@link PanelFoundationTests}: each test builds at its own
 * far-away fixture, force-loads the chunks it needs, empties the volume first
 * (a second run on a persistent world starts clean) and releases the chunks in
 * every outcome. Tests that wait for a timer (spring return, fail-safe) run
 * their checks a fixed number of ticks later.
 */
@GameTestHolder("bwr")
@PrefixGameTestTemplate(false)
public final class PanelInputTests {
    private PanelInputTests() {
    }

    private static final Direction FACING = Direction.NORTH;

    /** A cleared, force-loaded stage with a survival fake player standing in front of the panels. */
    private static final class Stage {
        final ServerLevel level;
        final BlockPos origin;
        final FakePlayer player;
        private Runnable afterCheck;

        private Stage(GameTestHelper helper, int slot) {
            level = helper.getLevel();
            origin = new BlockPos(44_900 + slot * 64, 110, 47_300);
            hold(true);
            player = FakePlayerFactory.get(level, new GameProfile(
                    UUID.nameUUIDFromBytes(("panel-input-test-" + slot).getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                    "panel-input-test-" + slot));
        }

        /**
         * Runs {@code body} on a clean, force-loaded fixture two ticks after forcing the chunks. If the body
         * registered an {@link #after} check it runs {@code afterTicks} later, and the chunks are released in
         * every outcome, including a failure in either phase.
         */
        static void run(GameTestHelper helper, int slot, int afterTicks, java.util.function.Consumer<Stage> body) {
            Stage s = new Stage(helper, slot);
            helper.runAfterDelay(2, () -> {
                try {
                    s.clear();
                    s.player.setGameMode(GameType.SURVIVAL);
                    s.player.getInventory().clearContent();
                    s.player.setShiftKeyDown(false);
                    s.player.setPos(s.origin.getX() - 1.5, s.origin.getY() - 1.0, s.origin.getZ() - 2.5);
                    body.accept(s);
                } catch (RuntimeException | Error e) {
                    s.release();
                    throw e;
                }
                if (s.afterCheck == null) {
                    s.release();
                    helper.succeed();
                } else {
                    helper.runAfterDelay(afterTicks, () -> {
                        try {
                            s.afterCheck.run();
                        } finally {
                            s.release();
                        }
                        helper.succeed();
                    });
                }
            });
        }

        static void run(GameTestHelper helper, int slot, java.util.function.Consumer<Stage> body) {
            run(helper, slot, 3, body);
        }

        void after(Runnable check) {
            afterCheck = check;
        }

        private AABB area() {
            return new AABB(origin).inflate(24, 12, 12);
        }

        private void hold(boolean force) {
            for (int x = (origin.getX() - 40) >> 4; x <= (origin.getX() + 40) >> 4; x++) {
                for (int z = (origin.getZ() - 16) >> 4; z <= (origin.getZ() + 16) >> 4; z++) {
                    FixtureChunks.force(level, origin, x, z, force);
                    if (force) {
                        level.getChunk(x, z);
                    }
                }
            }
        }

        private void clear() {
            for (int x = -24; x <= 4; x++) {
                for (int y = -12; y <= 12; y++) {
                    for (int z = -6; z <= 6; z++) {
                        BlockPos pos = origin.offset(x, y, z);
                        if (!level.getBlockState(pos).isAir()) {
                            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
                        }
                    }
                }
            }
            for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, area())) {
                item.discard();
            }
        }

        BlockPos col(int column) {
            return origin.relative(FACING.getCounterClockWise(), column);
        }

        BlockPos at(int column, int row) {
            return col(column).below(row);
        }

        void wall(int columns, int rows) {
            for (int r = 0; r < rows; r++) {
                for (int c = 0; c < columns; c++) {
                    level.setBlock(at(c, r), BwrBlocks.CONTROL_PANEL_VERTICAL.get().defaultBlockState()
                            .setValue(PanelBlock.FACING, FACING), 3);
                }
            }
        }

        PanelBlockEntity be(BlockPos pos) {
            return (PanelBlockEntity) level.getBlockEntity(pos);
        }

        PanelGroup.Result place(Item item, int variant, BlockPos pos, int cx, int cy) {
            ItemStack stack = new ItemStack(item);
            if (variant >= 0) { // The fixture explicitly requests a footprint, including index zero.
                stack.set(dev.bwr.mod.fuel.BwrDataComponents.COMPONENT_VARIANT.get(), variant);
            }
            player.setItemInHand(InteractionHand.MAIN_HAND, stack);
            return PanelOps.place(player, InteractionHand.MAIN_HAND, pos, cx, cy);
        }

        /** Places an item that must fit and returns the new component (the last one the block owns). */
        PanelComponent put(GameTestHelper helper, Item item, int variant, BlockPos pos, int cx, int cy) {
            PanelGroup.Result result = place(item, variant, pos, cx, cy);
            helper.assertTrue(result == PanelGroup.Result.OK, item + " at " + cx + "," + cy + ": " + result);
            List<PanelComponent> owned = be(pos).owned();
            return owned.get(owned.size() - 1);
        }

        void wrench() {
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(BwrItems.PANEL_WRENCH.get()));
        }

        /** Applies a config edit with the wrench (which replaces whatever is in the main hand). */
        boolean configure(BlockPos pos, PanelComponent component, CompoundTag config) {
            wrench();
            CompoundTag edit = new CompoundTag();
            edit.put("Config", config);
            return PanelOps.configure(player, pos, component.id(), edit);
        }

        boolean operate(BlockPos pos, PanelComponent component, OperateAction action, double value) {
            return PanelOps.operate(player, pos, component.id(), action, value);
        }

        void release() {
            clear();
            hold(false);
        }
    }

    private static CompoundTag config(Object... pairs) {
        CompoundTag tag = new CompoundTag();
        for (int i = 0; i < pairs.length; i += 2) {
            String key = (String) pairs[i];
            Object value = pairs[i + 1];
            if (value instanceof Integer n) {
                tag.putInt(key, n);
            } else if (value instanceof Double d) {
                tag.putDouble(key, d);
            } else if (value instanceof Boolean b) {
                tag.putBoolean(key, b);
            } else {
                tag.putString(key, (String) value);
            }
        }
        return tag;
    }

    // ---- pure state machines (no world)

    @GameTest(template = "empty")
    public static void annunciatorLogicFollowsSequenceA(GameTestHelper helper) {
        AnnunciatorLogic logic = new AnnunciatorLogic();
        helper.assertTrue(logic.display() == AnnunciatorLogic.Display.OFF, "starts dark");
        helper.assertTrue(!logic.update(false) && logic.display() == AnnunciatorLogic.Display.OFF, "a clear condition changes nothing");
        helper.assertTrue(logic.update(true) && logic.display() == AnnunciatorLogic.Display.FLASH, "alarm flashes");
        helper.assertTrue(!logic.update(true) && logic.state() == AnnunciatorLogic.State.ALARM, "a persisting condition stays in alarm");
        helper.assertTrue(!logic.reset(), "reset never silences an unacknowledged alarm");
        helper.assertTrue(logic.acknowledge() && logic.display() == AnnunciatorLogic.Display.STEADY, "acknowledge goes steady");
        helper.assertTrue(!logic.acknowledge(), "acknowledging twice is a no-op");
        helper.assertTrue(!logic.reset(), "reset does nothing while the condition holds");
        helper.assertTrue(logic.update(false) && logic.display() == AnnunciatorLogic.Display.RINGBACK, "acknowledged and cleared rings back");
        helper.assertTrue(logic.acknowledge() && logic.display() == AnnunciatorLogic.Display.OFF, "acknowledging a ring-back window puts it out");

        // Cleared before it was acknowledged: keeps flashing until acknowledged, then goes out.
        logic.update(true);
        logic.update(false);
        helper.assertTrue(logic.display() == AnnunciatorLogic.Display.RINGBACK, "an unacknowledged cleared alarm rings back");
        helper.assertTrue(logic.acknowledge() && logic.display() == AnnunciatorLogic.Display.OFF, "acknowledging it puts it out");

        // Manual reset: acknowledged and cleared stays steady until RESET.
        AnnunciatorLogic manual = new AnnunciatorLogic();
        manual.setManualReset(true);
        manual.update(true);
        manual.acknowledge();
        manual.update(false);
        helper.assertTrue(manual.display() == AnnunciatorLogic.Display.RINGBACK, "manual mode: a cleared alarm rings back");
        helper.assertTrue(manual.acknowledge() && manual.display() == AnnunciatorLogic.Display.STEADY, "manual mode holds an acknowledged cleared alarm");
        helper.assertTrue(manual.reset() && manual.display() == AnnunciatorLogic.Display.OFF, "reset clears it");
        manual.update(true);
        manual.update(false);
        helper.assertTrue(manual.acknowledge() && manual.display() == AnnunciatorLogic.Display.STEADY,
                "manual mode: acknowledging a cleared alarm leaves it steady for reset");

        AnnunciatorLogic restored = new AnnunciatorLogic();
        logic.update(true);
        restored.restore(logic.stateId(), logic.condition());
        helper.assertTrue(restored.state() == logic.state() && restored.condition(), "state round trips");
        restored.restore(99, false);
        helper.assertTrue(restored.state() == AnnunciatorLogic.State.NORMAL, "a bad saved state means normal");

        helper.assertTrue(AnnunciatorLogic.evaluate(AnnunciatorLogic.ABOVE, 2, 1) && !AnnunciatorLogic.evaluate(AnnunciatorLogic.ABOVE, 1, 1),
                "above is strict");
        helper.assertTrue(AnnunciatorLogic.evaluate(AnnunciatorLogic.BELOW, 0, 1) && !AnnunciatorLogic.evaluate(AnnunciatorLogic.BELOW, 1, 1),
                "below is strict");
        helper.assertTrue(AnnunciatorLogic.evaluate(AnnunciatorLogic.EQUALS, 1.0, 1.0) && !AnnunciatorLogic.evaluate(AnnunciatorLogic.EQUALS, 1.1, 1.0),
                "equals");
        helper.assertTrue(!AnnunciatorLogic.evaluate(AnnunciatorLogic.ABOVE, Double.NaN, 1)
                && !AnnunciatorLogic.evaluate(AnnunciatorLogic.BELOW, Double.NaN, 1)
                && !AnnunciatorLogic.evaluate(AnnunciatorLogic.EQUALS, Double.NaN, Double.NaN), "no signal is never an alarm");
        helper.succeed();
    }

    /** The TEST button's simulated trip, on the state machine alone: TEST, ACK, RESET, and a real alarm over it. */
    @GameTest(template = "empty")
    public static void annunciatorLogicTestTripGoesThroughAckAndResetLikeARealAlarm(GameTestHelper helper) {
        AnnunciatorLogic.State alarm = AnnunciatorLogic.State.ALARM;
        AnnunciatorLogic logic = new AnnunciatorLogic();
        helper.assertTrue(logic.test() && logic.state() == alarm && logic.display() == AnnunciatorLogic.Display.FLASH && logic.tested() && !logic.condition(),
                "TEST puts a window at rest into a flashing alarm, its real condition still false");
        helper.assertTrue(!logic.update(false) && logic.state() == alarm, "a false reading does not clear a tripped window");
        helper.assertTrue(!logic.test(), "TEST on a window that is already in alarm changes nothing");
        helper.assertTrue(!logic.reset() && !logic.reset(true) && logic.state() == alarm, "RESET before ACK does nothing");
        helper.assertTrue(logic.acknowledge() && logic.display() == AnnunciatorLogic.Display.STEADY && logic.tested(), "ACK makes it steady, the trip stays in");
        helper.assertTrue(!logic.update(false) && logic.state() == AnnunciatorLogic.State.ACKED, "steady and tripped: a false reading does not ring it back");
        helper.assertTrue(logic.reset() && logic.state() == AnnunciatorLogic.State.NORMAL && !logic.tested() && logic.display() == AnnunciatorLogic.Display.OFF,
                "RESET takes the trip away and the window is dark at once");
        helper.assertTrue(!logic.reset() && !logic.update(false), "and nothing is left behind");

        // a real alarm arriving under an acknowledged test is a new alarm and survives RESET
        logic.test();
        logic.acknowledge();
        helper.assertTrue(logic.update(true) && logic.state() == alarm && logic.condition() && logic.tested(), "a real alarm over an acknowledged test flashes again");
        helper.assertTrue(logic.acknowledge() && logic.reset() && logic.state() == AnnunciatorLogic.State.ACKED && !logic.tested() && logic.condition(),
                "RESET removes the test; the real alarm stays acknowledged");
        helper.assertTrue(logic.update(false) && logic.state() == AnnunciatorLogic.State.RINGBACK, "and it rings back when it clears, as a real alarm");

        // a real alarm over an unacknowledged test, and one that comes and goes under a test
        AnnunciatorLogic b = new AnnunciatorLogic();
        b.test();
        helper.assertTrue(!b.update(true) && b.state() == alarm, "a real alarm over an unacknowledged test keeps flashing");
        b.acknowledge();
        helper.assertTrue(b.reset() && b.state() == AnnunciatorLogic.State.ACKED && !b.tested(), "after ACK, RESET leaves the real alarm steady");
        AnnunciatorLogic c = new AnnunciatorLogic();
        c.test();
        c.update(true);
        helper.assertTrue(!c.update(false) && c.state() == alarm && c.tested() && !c.condition(), "a real alarm that goes during a test leaves the test in");
        c.acknowledge();
        helper.assertTrue(c.reset() && c.state() == AnnunciatorLogic.State.NORMAL, "and RESET clears it");

        // windows that are not at rest, indicators
        AnnunciatorLogic real = new AnnunciatorLogic();
        real.update(true);
        helper.assertTrue(!real.test() && !real.tested() && real.state() == alarm, "a real alarm is not marked by TEST");
        real.acknowledge();
        helper.assertTrue(!real.test() && !real.tested() && real.state() == AnnunciatorLogic.State.ACKED, "an acknowledged real alarm is not marked");
        real.update(false);
        helper.assertTrue(!real.test() && !real.tested() && real.state() == AnnunciatorLogic.State.RINGBACK, "a window ringing back is not marked");
        AnnunciatorLogic lamp = new AnnunciatorLogic();
        lamp.setIndicator(true);
        helper.assertTrue(!lamp.test() && !lamp.tested() && lamp.display() == AnnunciatorLogic.Display.OFF, "an indicator latches nothing");
        AnnunciatorLogic made = new AnnunciatorLogic();
        made.test();
        made.setIndicator(true);
        helper.assertTrue(!made.tested() && made.state() == AnnunciatorLogic.State.NORMAL, "a window made an indicator drops its trip");

        // manual reset, no signal, unlink, restore
        AnnunciatorLogic manual = new AnnunciatorLogic();
        manual.setManualReset(true);
        manual.test();
        manual.acknowledge();
        helper.assertTrue(manual.state() == AnnunciatorLogic.State.ACKED && manual.reset() && manual.state() == AnnunciatorLogic.State.NORMAL, "manual reset: TEST, ACK, RESET");
        AnnunciatorLogic unlinked = new AnnunciatorLogic();
        unlinked.test();
        helper.assertTrue(unlinked.clear() && unlinked.state() == AnnunciatorLogic.State.NORMAL && !unlinked.tested(), "an unlinked window drops its trip");
        AnnunciatorLogic saved = new AnnunciatorLogic();
        saved.test();
        AnnunciatorLogic loaded = new AnnunciatorLogic();
        loaded.restore(saved.stateId(), saved.condition(), saved.tested());
        helper.assertTrue(loaded.tested() && loaded.state() == alarm && !loaded.update(false) && loaded.state() == alarm, "the trip round trips and holds");
        loaded.restore(AnnunciatorLogic.State.NORMAL.ordinal(), false, true);
        helper.assertTrue(!loaded.tested(), "a saved trip on a window at rest is dropped");
        loaded.restore(saved.stateId(), saved.condition());
        helper.assertTrue(!loaded.tested(), "the two argument restore never sets a trip");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void barGraphLogicLightsSegmentsAndBands(GameTestHelper helper) {
        helper.assertTrue(BarGraphLogic.lit(Double.NaN, 0, 100, 10) == 0, "no signal lights nothing");
        helper.assertTrue(BarGraphLogic.lit(0, 0, 100, 10) == 0 && BarGraphLogic.lit(100, 0, 100, 10) == 10, "ends of the scale");
        helper.assertTrue(BarGraphLogic.lit(50, 0, 100, 10) == 5 && BarGraphLogic.lit(54, 0, 100, 10) == 5, "rounds to the nearest segment");
        helper.assertTrue(BarGraphLogic.lit(-40, 0, 100, 10) == 0 && BarGraphLogic.lit(400, 0, 100, 10) == 10, "clamped");
        helper.assertTrue(BarGraphLogic.lit(5, 0, 0, 10) == 0 && BarGraphLogic.lit(5, 0, 100, 0) == 0, "a degenerate scale lights nothing");
        helper.assertTrue(BarGraphLogic.band(0, 0, 100, 10, 70, 90) == BarGraphLogic.NORMAL, "bottom is normal");
        helper.assertTrue(BarGraphLogic.band(7, 0, 100, 10, 70, 90) == BarGraphLogic.WARN, "75 is warn");
        helper.assertTrue(BarGraphLogic.band(9, 0, 100, 10, 70, 90) == BarGraphLogic.ALARM, "95 is alarm");
        helper.assertTrue(BarGraphLogic.band(9, 0, 100, 10, 30, 10) == BarGraphLogic.NORMAL
                && BarGraphLogic.band(2, 0, 100, 10, 30, 10) == BarGraphLogic.WARN
                && BarGraphLogic.band(0, 0, 100, 10, 30, 10) == BarGraphLogic.ALARM, "low side bands when alarm is below warn");
        helper.succeed();
    }

    // ---- placement

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void everyInputAndIndicatorPlacesAtEveryFootprint(GameTestHelper helper) {
        Stage.run(helper, 0, s -> {
            s.wall(4, 6);
            List<ComponentType> types = List.of(ComponentTypes.PUSHBUTTON, ComponentTypes.TOGGLE_SWITCH,
                    ComponentTypes.ROTARY_SELECTOR, ComponentTypes.CONTROL_SWITCH, ComponentTypes.KEY_SWITCH,
                    ComponentTypes.SETPOINT_KNOB, ComponentTypes.THUMBWHEEL, ComponentTypes.ANNUNCIATOR, ComponentTypes.BAR_GRAPH);
            for (ComponentType type : types) {
                for (int variant = 0; variant < type.footprints().size(); variant++) {
                    Footprint footprint = type.footprints().get(variant);
                    PanelComponent placed = null;
                    search:
                    for (int row = 0; row < 6; row++) {
                        for (int column = 0; column < 4; column++) {
                            for (int cy = 0; cy < 16; cy++) {
                                for (int cx = 0; cx < 16; cx++) {
                                    BlockPos pos = s.at(column, row);
                                    if (s.place(type.item(), variant, pos, cx, cy) == PanelGroup.Result.OK) {
                                        List<PanelComponent> owned = s.be(pos).owned();
                                        placed = owned.get(owned.size() - 1);
                                        break search;
                                    }
                                }
                            }
                        }
                    }
                    helper.assertTrue(placed != null, type.id() + " " + footprint + " found no room on a 4x6 wall");
                    helper.assertTrue(placed.type() == type && placed.w() == footprint.w() && placed.h() == footprint.h(),
                            type.id() + " keeps the footprint " + footprint);
                    helper.assertTrue(placed.label().startsWith(type.labelPrefix() + "-"), "label " + placed.label());
                    helper.assertTrue(placed.inputCount() == type.inputPorts(placed.data()).size()
                            && placed.outputCount() == type.outputPorts(placed.data()).size(), type.id() + " ports follow the type");
                }
            }
        });
    }

    // ---- inputs

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void pushbuttonIsOneWhileHeldAndLetsGoByItself(GameTestHelper helper) {
        Stage.run(helper, 1, 40, s -> {
            s.wall(2, 1);
            BlockPos pos = s.at(0, 0);
            PanelBlockEntity be = s.be(pos);
            PanelComponent held = s.put(helper, BwrItems.PUSHBUTTON.get(), 0, pos, 0, 0);
            PanelComponent clicked = s.put(helper, BwrItems.PUSHBUTTON.get(), 0, pos, 6, 0);
            PanelComponent abandoned = s.put(helper, BwrItems.PUSHBUTTON.get(), 0, pos, 12, 0);
            helper.assertTrue(held.w() == 6 && held.h() == 6 && held.outputCount() == 1 && held.output(0) == 0.0, "6x6, one output, idle");

            helper.assertTrue(s.operate(pos, held, OperateAction.PRESS, 0), "press is handled");
            helper.assertTrue(held.output(0) == 1.0, "1 while held");
            helper.assertTrue(s.operate(pos, held, OperateAction.PRESS, 0) && held.output(0) == 1.0, "the client's repeat keeps it at 1");
            helper.assertTrue(s.operate(pos, held, OperateAction.RELEASE, 0) && held.output(0) == 0.0, "0 on release");
            helper.assertTrue(!s.operate(pos, held, OperateAction.TURN, 1) && !s.operate(pos, held, OperateAction.SET, 1),
                    "a pushbutton ignores turning and setting");

            // The vanilla right-click fallback (no client hook): a short pulse that lets go by itself.
            helper.assertTrue(PanelOps.forwardUse(s.player, be, 6, 0, 6.5, 0.5).consumesAction(), "bare-handed click is consumed");
            helper.assertTrue(clicked.output(0) == 1.0, "the click pressed it");
            // A press whose release never comes (client gone) is let go by the fail-safe.
            s.operate(pos, abandoned, OperateAction.PRESS, 0);
            helper.assertTrue(abandoned.output(0) == 1.0, "abandoned press is down");
            s.after(() -> {
                helper.assertTrue(clicked.output(0) == 0.0, "the pulse ended by itself");
                helper.assertTrue(abandoned.output(0) == 0.0, "the fail-safe released the abandoned press");
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void toggleSwitchLatchesAndFollowsScroll(GameTestHelper helper) {
        Stage.run(helper, 2, s -> {
            s.wall(1, 1);
            BlockPos pos = s.at(0, 0);
            PanelComponent toggle = s.put(helper, BwrItems.TOGGLE_SWITCH.get(), 0, pos, 0, 0);
            helper.assertTrue(toggle.w() == 6 && toggle.h() == 8 && toggle.output(0) == 0.0, "6x8 and off");
            helper.assertTrue(s.operate(pos, toggle, OperateAction.PRESS, 0) && toggle.output(0) == 1.0, "click turns it on");
            helper.assertTrue(((ToggleSwitchData) toggle.data()).on, "the position is latched");
            helper.assertTrue(s.operate(pos, toggle, OperateAction.RELEASE, 0) == false && toggle.output(0) == 1.0,
                    "release does nothing to a maintained switch");
            helper.assertTrue(s.operate(pos, toggle, OperateAction.PRESS, 0) && toggle.output(0) == 0.0, "click again turns it off");
            helper.assertTrue(s.operate(pos, toggle, OperateAction.TURN, 3) && toggle.output(0) == 1.0, "scroll up switches on");
            helper.assertTrue(s.operate(pos, toggle, OperateAction.TURN, 1) && toggle.output(0) == 1.0, "scroll up again stays on");
            helper.assertTrue(s.operate(pos, toggle, OperateAction.TURN, -1) && toggle.output(0) == 0.0, "scroll down switches off");
            helper.assertTrue(s.operate(pos, toggle, OperateAction.SET, 1) && toggle.output(0) == 1.0, "set 1");
            helper.assertTrue(s.operate(pos, toggle, OperateAction.SET, 0.2) && toggle.output(0) == 0.0, "set below one half is off");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void rotarySelectorStopsAtItsEnds(GameTestHelper helper) {
        Stage.run(helper, 3, s -> {
            s.wall(1, 1);
            BlockPos pos = s.at(0, 0);
            PanelComponent rotary = s.put(helper, BwrItems.ROTARY_SELECTOR.get(), 0, pos, 0, 0);
            RotarySelectorData data = (RotarySelectorData) rotary.data();
            helper.assertTrue(rotary.w() == 8 && rotary.h() == 10 && data.positions == 3 && rotary.output(0) == 0.0, "8x10, three detents");
            helper.assertTrue(s.configure(pos, rotary, config("Positions", 4, "Names", "OFF, LOW,,HIGH")), "configure");
            helper.assertTrue(data.positions == 4 && data.nameAt(0).equals("OFF") && data.nameAt(1).equals("LOW")
                    && data.nameAt(2).equals("3") && data.nameAt(3).equals("HIGH") && data.nameAt(4).equals("5"),
                    "names: blank entries fall back to the position number");
            helper.assertTrue(s.operate(pos, rotary, OperateAction.TURN, 1) && rotary.output(0) == 1.0, "scroll up one");
            helper.assertTrue(s.operate(pos, rotary, OperateAction.PRESS, 1) && rotary.output(0) == 2.0, "click on the right half");
            helper.assertTrue(s.operate(pos, rotary, OperateAction.PRESS, 1) && s.operate(pos, rotary, OperateAction.PRESS, 1)
                    && rotary.output(0) == 3.0, "stops at the last detent");
            helper.assertTrue(s.operate(pos, rotary, OperateAction.PRESS, -1) && rotary.output(0) == 2.0, "left half goes down");
            helper.assertTrue(s.operate(pos, rotary, OperateAction.SET, 0) && rotary.output(0) == 0.0, "set 0");
            helper.assertTrue(s.operate(pos, rotary, OperateAction.TURN, -1) && rotary.output(0) == 0.0, "stops at the first detent");
            helper.assertTrue(s.operate(pos, rotary, OperateAction.SET, 99) && rotary.output(0) == 3.0, "set is clamped to the last detent");
            // Fewer positions than the current one: the output follows the config.
            helper.assertTrue(s.configure(pos, rotary, config("Positions", 2)) && data.position == 1 && rotary.output(0) == 1.0,
                    "shrinking the selector pulls the position (and the output) into range");
            helper.assertTrue(s.configure(pos, rotary, config("Positions", 50)) && data.positions == RotarySelectorData.MAX_POSITIONS,
                    "positions are clamped to six");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void controlSwitchSpringsBackToNormalAndShowsRealState(GameTestHelper helper) {
        Stage.run(helper, 4, 14, s -> {
            s.wall(1, 2);
            BlockPos pos = s.at(0, 0);
            PanelBlockEntity be = s.be(pos);
            PanelComponent sw = s.put(helper, BwrItems.CONTROL_SWITCH.get(), 0, pos, 0, 0);
            PanelComponent flicked = s.put(helper, BwrItems.CONTROL_SWITCH.get(), 0, pos, 8, 0);
            PanelComponent scrolled = s.put(helper, BwrItems.CONTROL_SWITCH.get(), 0, pos, 0, 12);
            helper.assertTrue(sw.w() == 8 && sw.h() == 12 && sw.outputCount() == 3 && sw.inputCount() == 2, "8x12, three outputs, two lamps");
            helper.assertTrue(((ControlSwitchData) sw.data()).spring, "spring return is the default");

            helper.assertTrue(s.operate(pos, sw, OperateAction.PRESS, -1), "hold at the left (OPEN)");
            helper.assertTrue(sw.output(0) == -1 && sw.output(1) == 1 && sw.output(2) == 0, "position -1, open=1, close=0");
            helper.assertTrue(s.operate(pos, sw, OperateAction.PRESS, -1) && sw.output(0) == -1, "the repeat keeps it there");
            helper.assertTrue(s.operate(pos, sw, OperateAction.RELEASE, 0), "let go");
            helper.assertTrue(sw.output(0) == 0 && sw.output(1) == 0 && sw.output(2) == 0, "the spring takes it back to NORMAL");
            helper.assertTrue(s.operate(pos, sw, OperateAction.PRESS, 1) && sw.output(0) == 1 && sw.output(1) == 0 && sw.output(2) == 1, "hold at the right (CLOSE)");
            helper.assertTrue(s.operate(pos, sw, OperateAction.PRESS, 0) && sw.output(0) == 0, "pressing the middle is NORMAL");
            s.operate(pos, sw, OperateAction.RELEASE, 0);

            // The lamps show whatever their inputs say, independent of the handle.
            helper.assertTrue(be.setInput(sw, 0, 1.0) && be.setInput(sw, 1, 0.0), "drive the lamps");
            helper.assertTrue(sw.input(0) == 1.0 && sw.input(1) == 0.0 && sw.output(0) == 0, "red lit, green dark, handle at NORMAL");
            helper.assertTrue(Double.isNaN(s.be(pos).component(flicked.id()).input(0)), "an unwired lamp has no signal");

            // The vanilla fallback on the right third: a pulse to OPEN, then the spring.
            helper.assertTrue(PanelOps.forwardUse(s.player, be, 8 + 6, 1, 14.5, 1.5).consumesAction(), "click consumed");
            helper.assertTrue(flicked.output(0) == 1, "right third opens");
            // A scroll flick springs back too.
            helper.assertTrue(s.operate(pos, scrolled, OperateAction.TURN, -1) && scrolled.output(0) == -1, "scroll down to CLOSE");
            helper.assertTrue(s.operate(pos, scrolled, OperateAction.TURN, -1) && scrolled.output(0) == -1, "and no further");
            s.after(() -> {
                helper.assertTrue(flicked.output(0) == 0 && flicked.output(1) == 0, "the clicked switch sprang back");
                helper.assertTrue(scrolled.output(0) == 0 && scrolled.output(2) == 0, "the scrolled switch sprang back");
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void controlSwitchWithoutSpringStaysWhereItIsPut(GameTestHelper helper) {
        Stage.run(helper, 5, s -> {
            s.wall(1, 1);
            BlockPos pos = s.at(0, 0);
            PanelBlockEntity be = s.be(pos);
            PanelComponent sw = s.put(helper, BwrItems.CONTROL_SWITCH.get(), 0, pos, 0, 0);
            helper.assertTrue(s.configure(pos, sw, config("Spring", false, "OpenText", "START", "RedText", "RUN")), "no spring");
            s.operate(pos, sw, OperateAction.PRESS, 1);
            s.operate(pos, sw, OperateAction.RELEASE, 0);
            helper.assertTrue(sw.output(0) == 1 && sw.output(2) == 1, "stays at the right (CLOSE) after release");
            var registries = s.level.registryAccess();
            PanelBlockEntity reloaded = new PanelBlockEntity(be.getBlockPos(), be.getBlockState());
            reloaded.loadWithComponents(be.saveWithoutMetadata(registries), registries);
            PanelComponent copy = reloaded.component(sw.id());
            helper.assertTrue(copy.output(0) == 1 && copy.output(1) == 0 && copy.output(2) == 1, "a latched handle comes back after a restart");
            ControlSwitchData data = (ControlSwitchData) copy.data();
            helper.assertTrue(!data.spring && data.openText.equals("START") && data.redText.equals("RUN"), "captions saved");
            // Turning the spring back on lands on NORMAL.
            helper.assertTrue(s.configure(pos, sw, config("Spring", true)) && sw.output(0) == 0 && sw.output(1) == 0,
                    "enabling the spring returns the handle to NORMAL");
            s.operate(pos, sw, OperateAction.PRESS, -1);
            var springy = new PanelBlockEntity(be.getBlockPos(), be.getBlockState());
            springy.loadWithComponents(be.saveWithoutMetadata(registries), registries);
            helper.assertTrue(springy.component(sw.id()).output(0) == 0, "a spring-return switch never reloads displaced");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void keySwitchRefusesWithoutTheKey(GameTestHelper helper) {
        Stage.run(helper, 6, s -> {
            s.wall(1, 1);
            BlockPos pos = s.at(0, 0);
            PanelBlockEntity be = s.be(pos);
            PanelComponent key = s.put(helper, BwrItems.KEY_SWITCH.get(), 0, pos, 0, 0);
            KeySwitchData data = (KeySwitchData) key.data();
            helper.assertTrue(key.w() == 6 && key.h() == 8 && data.requireKey && key.output(0) == 0.0, "6x8, key required, off");

            s.player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            helper.assertTrue(!s.operate(pos, key, OperateAction.PRESS, 0) && key.output(0) == 0.0, "bare-handed: refused");
            helper.assertTrue(PanelOps.forwardUse(s.player, be, 0, 0, 0.5, 0.5).consumesAction() && key.output(0) == 0.0,
                    "the vanilla click is refused too");
            s.player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(net.minecraft.world.item.Items.STICK));
            helper.assertTrue(!s.operate(pos, key, OperateAction.PRESS, 0) && key.output(0) == 0.0, "a stick is not a key");
            helper.assertTrue(!s.operate(pos, key, OperateAction.SET, 1) && !s.operate(pos, key, OperateAction.TURN, 1)
                    && key.output(0) == 0.0, "no other action gets round the lock");

            s.player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(BwrItems.PANEL_KEY.get()));
            helper.assertTrue(s.operate(pos, key, OperateAction.PRESS, 0) && key.output(0) == 1.0, "an unnamed key fits an unnamed lock");
            helper.assertTrue(s.operate(pos, key, OperateAction.PRESS, 0) && key.output(0) == 0.0, "and turns it back");

            // A coded lock.
            helper.assertTrue(s.configure(pos, key, config("KeyCode", "RX-1")) && data.keyCode.equals("RX-1"), "set the key code");
            s.player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(BwrItems.PANEL_KEY.get()));
            helper.assertTrue(!s.operate(pos, key, OperateAction.PRESS, 0) && key.output(0) == 0.0, "the unnamed key no longer fits");
            ItemStack wrong = new ItemStack(BwrItems.PANEL_KEY.get());
            wrong.set(DataComponents.CUSTOM_NAME, Component.literal("RX-2"));
            s.player.setItemInHand(InteractionHand.MAIN_HAND, wrong);
            helper.assertTrue(!s.operate(pos, key, OperateAction.PRESS, 0) && key.output(0) == 0.0, "the wrong key is refused");
            ItemStack right = new ItemStack(BwrItems.PANEL_KEY.get());
            right.set(DataComponents.CUSTOM_NAME, Component.literal("RX-1"));
            s.player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            s.player.setItemInHand(InteractionHand.OFF_HAND, right);
            helper.assertTrue(PanelKeyItem.holdsKey(s.player, "RX-1") && !PanelKeyItem.holdsKey(null, "RX-1"), "either hand counts");
            helper.assertTrue(s.operate(pos, key, OperateAction.PRESS, 0) && key.output(0) == 1.0, "the right key in the off hand works");

            // A lock that does not need a key.
            s.player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            helper.assertTrue(!s.operate(pos, key, OperateAction.PRESS, 0) && key.output(0) == 1.0, "refused again with the key gone");
            helper.assertTrue(s.configure(pos, key, config("RequireKey", false)), "drop the key requirement");
            s.player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            helper.assertTrue(s.operate(pos, key, OperateAction.PRESS, 0) && key.output(0) == 0.0, "bare hands work when no key is required");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void setpointKnobAndThumbwheelOperate(GameTestHelper helper) {
        Stage.run(helper, 7, s -> {
            s.wall(1, 1);
            BlockPos pos = s.at(0, 0);
            PanelComponent knob = s.put(helper, BwrItems.SETPOINT_KNOB.get(), 0, pos, 0, 0);
            helper.assertTrue(knob.w() == 8 && knob.h() == 8 && knob.output(0) == 0.0, "8x8 at 0 percent");
            helper.assertTrue(s.configure(pos, knob, config("Step", 2.5)), "step 2.5");
            helper.assertTrue(s.operate(pos, knob, OperateAction.TURN, 1) && knob.output(0) == 2.5, "one notch up");
            helper.assertTrue(s.operate(pos, knob, OperateAction.TURN, 4) && knob.output(0) == 12.5, "four notches");
            helper.assertTrue(s.operate(pos, knob, OperateAction.TURN, -100) && knob.output(0) == 0.0, "clamped at 0");
            helper.assertTrue(s.operate(pos, knob, OperateAction.SET, 150) && knob.output(0) == 100.0, "set is clamped at 100");
            helper.assertTrue(s.operate(pos, knob, OperateAction.PRESS, -1) && knob.output(0) == 87.5, "a click on the left half lowers by five steps");
            helper.assertTrue(s.operate(pos, knob, OperateAction.PRESS, 1) && knob.output(0) == 100.0, "right half raises");
            helper.assertTrue(((SetpointKnobData) knob.data()).value == 100.0, "latched");
            helper.assertTrue(s.configure(pos, knob, config("Step", 1000.0)) && ((SetpointKnobData) knob.data()).step == SetpointKnobData.MAX_STEP,
                    "the step is bounded");

            // Four digits: variant 3 of the footprint list.
            PanelComponent wheel = s.put(helper, BwrItems.THUMBWHEEL.get(), 3, pos, 0, 8);
            helper.assertTrue(wheel.w() == 12 && wheel.h() == 6 && wheel.output(0) == 0.0, "four digits, 12x6");
            helper.assertTrue(s.operate(pos, wheel, OperateAction.SET, 1234) && wheel.output(0) == 1234, "set 1234");
            helper.assertTrue(s.operate(pos, wheel, OperateAction.PRESS, 1) && wheel.output(0) == 2234, "top half of the first digit raises it");
            helper.assertTrue(s.operate(pos, wheel, OperateAction.PRESS, -4) && wheel.output(0) == 2233, "bottom half of the last digit lowers it");
            helper.assertTrue(s.operate(pos, wheel, OperateAction.PRESS, -1) && wheel.output(0) == 1233, "first digit down");
            helper.assertTrue(s.operate(pos, wheel, OperateAction.TURN, 3) && wheel.output(0) == 1243, "scroll up over the third digit");
            helper.assertTrue(s.operate(pos, wheel, OperateAction.SET, 9999) && s.operate(pos, wheel, OperateAction.PRESS, 1)
                    && wheel.output(0) == 999, "9 rolls to 0 without carrying");
            helper.assertTrue(s.operate(pos, wheel, OperateAction.PRESS, -1) && wheel.output(0) == 9999, "and 0 rolls back to 9");
            helper.assertTrue(!s.operate(pos, wheel, OperateAction.PRESS, 0) && !s.operate(pos, wheel, OperateAction.PRESS, 5)
                    && !s.operate(pos, wheel, OperateAction.TURN, -9) && wheel.output(0) == 9999, "a digit that does not exist is refused");
            helper.assertTrue(s.operate(pos, wheel, OperateAction.SET, 1.0e6) && wheel.output(0) == 9999, "set is limited to the digits");
            helper.assertTrue(s.operate(pos, wheel, OperateAction.SET, -5) && wheel.output(0) == 0, "and to zero");
            helper.assertTrue(((ThumbwheelData) wheel.data()).value == 0, "latched");
        });
    }

    // ---- annunciators

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void annunciatorsFollowTheSequenceWithGroupAckAndReset(GameTestHelper helper) {
        Stage.run(helper, 8, s -> {
            s.wall(2, 2);
            BlockPos left = s.at(0, 0);
            BlockPos right = s.at(1, 0);
            PanelBlockEntity leftBe = s.be(left);
            PanelBlockEntity rightBe = s.be(right);
            PanelComponent a1 = s.put(helper, BwrItems.ANNUNCIATOR.get(), 0, left, 0, 0);
            PanelComponent a2 = s.put(helper, BwrItems.ANNUNCIATOR.get(), 0, right, 4, 0);
            PanelComponent a3 = s.put(helper, BwrItems.ANNUNCIATOR.get(), 0, left, 0, 8);
            PanelComponent ack = s.put(helper, BwrItems.PUSHBUTTON.get(), 0, left, 12, 0);
            PanelComponent reset = s.put(helper, BwrItems.PUSHBUTTON.get(), 0, left, 12, 6);
            PanelComponent plain = s.put(helper, BwrItems.PUSHBUTTON.get(), 0, left, 12, 12);
            helper.assertTrue(a1.w() == 12 && a1.h() == 8 && a1.inputCount() == 1 && a1.outputCount() == 0, "12x8, one input, display only");

            helper.assertTrue(s.configure(left, a3, config("AnnGroup", 2, "Line1", "TURBINE", "Line2", "TRIP")), "group 2");
            helper.assertTrue(s.configure(left, ack, config("Role", PushbuttonData.ROLE_ACK, "AnnGroup", 1)), "ack button");
            helper.assertTrue(s.configure(left, reset, config("Role", PushbuttonData.ROLE_RESET)), "reset button");
            AnnunciatorData d1 = (AnnunciatorData) a1.data();
            AnnunciatorData d2 = (AnnunciatorData) a2.data();
            AnnunciatorData d3 = (AnnunciatorData) a3.data();
            helper.assertTrue(d3.group == 2 && d3.line1.equals("TURBINE") && d3.line2.equals("TRIP") && d1.group == 1, "config applied");
            helper.assertTrue(Double.isNaN(a1.input(0)) && d1.logic.display() == AnnunciatorLogic.Display.OFF, "no signal: dark");

            helper.assertTrue(s.configure(right, a2, config("Reset", AnnunciatorData.RESET_MANUAL)), "manual reset on the second window");

            leftBe.setInput(a1, 0, 0.0);
            rightBe.setInput(a2, 0, 0.0);
            leftBe.setInput(a3, 0, 0.0);
            helper.assertTrue(d1.logic.display() == AnnunciatorLogic.Display.OFF && d2.logic.display() == AnnunciatorLogic.Display.OFF,
                    "conditions clear: all dark");

            leftBe.setInput(a1, 0, 1.0);
            leftBe.setInput(a3, 0, 1.0);
            rightBe.setInput(a2, 0, 1.0);
            helper.assertTrue(d1.logic.display() == AnnunciatorLogic.Display.FLASH && d2.logic.display() == AnnunciatorLogic.Display.FLASH
                    && d3.logic.display() == AnnunciatorLogic.Display.FLASH, "alarm: all flash");

            // A pushbutton with no role does not acknowledge.
            s.operate(left, plain, OperateAction.PRESS, 0);
            s.operate(left, plain, OperateAction.RELEASE, 0);
            helper.assertTrue(d1.logic.display() == AnnunciatorLogic.Display.FLASH, "an unassigned button acknowledges nothing");

            // Group ACK reaches windows in other blocks of the same group, and only that group.
            helper.assertTrue(s.operate(left, ack, OperateAction.PRESS, 0) && ack.output(0) == 1.0, "press ACK");
            helper.assertTrue(d1.logic.display() == AnnunciatorLogic.Display.STEADY && d2.logic.display() == AnnunciatorLogic.Display.STEADY,
                    "group 1 acknowledged, across both blocks");
            helper.assertTrue(d3.logic.display() == AnnunciatorLogic.Display.FLASH, "group 2 is untouched");
            s.operate(left, ack, OperateAction.RELEASE, 0);

            // Automatic reset on the first window; manual on the second.
            leftBe.setInput(a1, 0, 0.0);
            helper.assertTrue(d1.logic.display() == AnnunciatorLogic.Display.RINGBACK, "acknowledged and cleared rings back");
            rightBe.setInput(a2, 0, 0.0);
            helper.assertTrue(d2.logic.display() == AnnunciatorLogic.Display.RINGBACK, "the manual window rings back too");
            s.operate(left, ack, OperateAction.PRESS, 0);
            s.operate(left, ack, OperateAction.RELEASE, 0);
            helper.assertTrue(d1.logic.display() == AnnunciatorLogic.Display.OFF && d2.logic.display() == AnnunciatorLogic.Display.STEADY, "ACK takes the ring-back window out; the manual window stays steady until RESET");
            helper.assertTrue(s.operate(left, reset, OperateAction.PRESS, 0), "press RESET");
            s.operate(left, reset, OperateAction.RELEASE, 0);
            helper.assertTrue(d2.logic.display() == AnnunciatorLogic.Display.OFF, "RESET clears it");
            helper.assertTrue(d3.logic.display() == AnnunciatorLogic.Display.FLASH, "group 2 still alarming and unacknowledged");

            // Cleared before anybody looked: keeps flashing until acknowledged.
            leftBe.setInput(a1, 0, 1.0);
            leftBe.setInput(a1, 0, 0.0);
            helper.assertTrue(d1.logic.display() == AnnunciatorLogic.Display.RINGBACK, "cleared but unacknowledged rings back");
            s.operate(left, ack, OperateAction.PRESS, 0);
            s.operate(left, ack, OperateAction.RELEASE, 0);
            helper.assertTrue(d1.logic.display() == AnnunciatorLogic.Display.OFF, "acknowledging puts it out");

            // Losing the signal holds the state; the window never invents an alarm.
            leftBe.setInput(a3, 0, Double.NaN);
            helper.assertTrue(d3.logic.display() == AnnunciatorLogic.Display.FLASH, "no signal holds the state");
            leftBe.setInput(a1, 0, Double.NaN);
            helper.assertTrue(d1.logic.display() == AnnunciatorLogic.Display.OFF, "no signal on a dark window stays dark");

            // The configured condition: below and equal-to a setpoint.
            helper.assertTrue(s.configure(left, a1, config("Condition", AnnunciatorLogic.BELOW, "Setpoint", 10.0)), "alarm below 10");
            leftBe.setInput(a1, 0, 12.0);
            helper.assertTrue(d1.logic.display() == AnnunciatorLogic.Display.OFF, "12 is not below 10");
            leftBe.setInput(a1, 0, 9.0);
            helper.assertTrue(d1.logic.display() == AnnunciatorLogic.Display.FLASH, "9 is below 10");
            helper.assertTrue(s.configure(left, a1, config("Condition", AnnunciatorLogic.EQUALS, "Setpoint", 9.0)), "alarm at exactly 9");
            helper.assertTrue(d1.logic.display() == AnnunciatorLogic.Display.FLASH, "state kept across the config edit");

            // The alarm state survives a save, unacknowledged state included.
            var registries = s.level.registryAccess();
            PanelBlockEntity reloaded = new PanelBlockEntity(left, leftBe.getBlockState());
            reloaded.loadWithComponents(leftBe.saveWithoutMetadata(registries), registries);
            AnnunciatorData reloaded3 = (AnnunciatorData) reloaded.component(a3.id()).data();
            helper.assertTrue(reloaded3.logic.display() == AnnunciatorLogic.Display.FLASH && reloaded3.group == 2
                    && reloaded3.line2.equals("TRIP"), "an unacknowledged alarm is still unacknowledged after a restart");
            helper.assertTrue(reloaded.savePanel(false).equals(leftBe.savePanel(false)), "save is a fixed point");
        });
    }

    // ---- annunciator horn (docs/ALARM-SOUNDS.md)

    @GameTest(template = "empty", batch = "alarm_horn_e", timeoutTicks = 300)
    public static void aPanelGroupHasOneAnnunciatorHornThatStopsOnAckAndSilenceAndSoundsNothingOnLoad(GameTestHelper helper) {
        Stage.run(helper, 30, s -> {
            s.wall(2, 2);
            BlockPos left = s.at(0, 0);
            BlockPos right = s.at(1, 0);
            PanelBlockEntity leftBe = s.be(left);
            PanelBlockEntity rightBe = s.be(right);
            PanelComponent a1 = s.put(helper, BwrItems.ANNUNCIATOR.get(), 0, left, 0, 0);
            PanelComponent a2 = s.put(helper, BwrItems.ANNUNCIATOR.get(), 0, right, 4, 0);
            PanelComponent ack = s.put(helper, BwrItems.PUSHBUTTON.get(), 0, left, 12, 0);
            PanelComponent module = s.put(helper, BwrItems.ANNUNCIATOR_CONTROL.get(), 3, left, 0, 8);
            helper.assertTrue(s.configure(left, ack, config("Role", PushbuttonData.ROLE_ACK, "AnnGroup", 1)), "ack button");
            AnnunciatorData d1 = (AnnunciatorData) a1.data();
            AnnunciatorData d2 = (AnnunciatorData) a2.data();
            BlockPos key = dev.bwr.mod.panel.component.AnnunciatorGroups.hornKey(leftBe);
            helper.assertTrue(key.equals(dev.bwr.mod.panel.component.AnnunciatorGroups.hornKey(rightBe)), "both blocks of the wall share one horn key");

            var sent = new java.util.ArrayList<dev.bwr.mod.alarm.AlarmHornPayload>();
            var acks = new int[1];
            dev.bwr.mod.alarm.AlarmHorns.clearAll();
            var oldSender = dev.bwr.mod.alarm.AlarmHorns.setSender((lvl, payload, range) -> {
                if (payload.key() == key.asLong()) {
                    sent.add(payload);
                }
            });
            dev.bwr.mod.alarm.AlarmSounds.setObserver((sound, pos) -> {
                if (sound == dev.bwr.mod.registry.BwrSounds.ALARM_ACKNOWLEDGE.get() && pos.equals(left)) {
                    acks[0]++;
                }
            });
            try {
                leftBe.setInput(a1, 0, 0.0);
                rightBe.setInput(a2, 0, 0.0);
                helper.assertTrue(!dev.bwr.mod.alarm.AlarmHorns.sounding(s.level, key) && sent.isEmpty(), "no alarm: no horn");

                leftBe.setInput(a1, 0, 1.0);
                helper.assertTrue(dev.bwr.mod.alarm.AlarmHorns.sounding(s.level, key) && sent.size() == 1 && sent.get(0).on(), "a window going into alarm sounds the group's horn");
                rightBe.setInput(a2, 0, 1.0);
                leftBe.setInput(a1, 0, 2.0);
                helper.assertTrue(sent.size() == 1, "a second window, in the other block of the group, and a changed reading are the same horn");

                // SILENCE on the annunciator module: the horn stops, nothing is acknowledged
                helper.assertTrue(s.operate(left, module, OperateAction.PRESS, dev.bwr.mod.panel.component.AnnunciatorControlType.SILENCE), "press SILENCE");
                s.operate(left, module, OperateAction.RELEASE, 0);
                helper.assertTrue(!dev.bwr.mod.alarm.AlarmHorns.sounding(s.level, key) && !sent.get(sent.size() - 1).on(), "SILENCE stops the horn");
                helper.assertTrue(d1.logic.display() == AnnunciatorLogic.Display.FLASH && d2.logic.display() == AnnunciatorLogic.Display.FLASH,
                        "and acknowledges nothing: both windows still flash");
                leftBe.setInput(a1, 0, 3.0);
                helper.assertTrue(!dev.bwr.mod.alarm.AlarmHorns.sounding(s.level, key), "a changed reading of an alarm already in does not sound it again");
                a1.type().inputsChanged(s.level, leftBe, a1, false);
                helper.assertTrue(!dev.bwr.mod.alarm.AlarmHorns.sounding(s.level, key), "neither does a load or a re-read of a panel whose alarm is in");

                // ACK: both windows steady, nothing to sound, the acknowledge sound once
                helper.assertTrue(s.operate(left, ack, OperateAction.PRESS, 0), "press ACK");
                s.operate(left, ack, OperateAction.RELEASE, 0);
                helper.assertTrue(d1.logic.display() == AnnunciatorLogic.Display.STEADY && acks[0] == 1, "ACK steadies the group and plays the acknowledge sound once");

                // a new alarm after the acknowledge sounds again; clearing it unacknowledged keeps the horn until it is acknowledged
                leftBe.setInput(a1, 0, 0.0);
                rightBe.setInput(a2, 0, 0.0);
                helper.assertTrue(d1.logic.display() == AnnunciatorLogic.Display.RINGBACK && !dev.bwr.mod.alarm.AlarmHorns.sounding(s.level, key), "acknowledged and cleared: rings back, no horn");
                leftBe.setInput(a1, 0, 1.0);
                helper.assertTrue(dev.bwr.mod.alarm.AlarmHorns.sounding(s.level, key) && sent.get(sent.size() - 1).on(), "in again: a new alarm, the horn sounds again");
                leftBe.setInput(a1, 0, 0.0);
                helper.assertTrue(!dev.bwr.mod.alarm.AlarmHorns.sounding(s.level, key) && dev.bwr.mod.alarm.AlarmHorns.ringing(s.level, key),
                        "cleared before anyone acknowledged it the window rings back: the horn stops and the bell rings");
                s.operate(left, ack, OperateAction.PRESS, 0);
                s.operate(left, ack, OperateAction.RELEASE, 0);
                helper.assertTrue(!dev.bwr.mod.alarm.AlarmHorns.sounding(s.level, key) && !dev.bwr.mod.alarm.AlarmHorns.ringing(s.level, key) && acks[0] == 2,
                        "acknowledging it puts the window out and stops the bell");

                // a horn whose panel is broken stops at the next repeat
                leftBe.setInput(a1, 0, 1.0);
                helper.assertTrue(dev.bwr.mod.alarm.AlarmHorns.sounding(s.level, key), "sounding again");
                s.level.setBlock(left, Blocks.AIR.defaultBlockState(), 3);
                dev.bwr.mod.alarm.AlarmHorns.step();
                helper.assertTrue(!dev.bwr.mod.alarm.AlarmHorns.sounding(s.level, key) && !sent.get(sent.size() - 1).on(), "breaking the panel stops its horn within a repeat");
            } finally {
                dev.bwr.mod.alarm.AlarmSounds.setObserver(null);
                dev.bwr.mod.alarm.AlarmHorns.setSender(oldSender);
                dev.bwr.mod.alarm.AlarmHorns.clearAll();
            }
        });
    }

    /** The annunciator buttons click (bwr:panel_button_click); an Acknowledge that changes something plays the acknowledge sound instead (it starts with the same click); other pushbuttons are silent. */
    @GameTest(template = "empty", batch = "alarm_horn_click", timeoutTicks = 300)
    public static void annunciatorButtonsClickAndAPlainPushbuttonDoesNot(GameTestHelper helper) {
        Stage.run(helper, 32, s -> {
            s.wall(2, 2);
            BlockPos left = s.at(0, 0);
            BlockPos right = s.at(1, 0);
            PanelBlockEntity leftBe = s.be(left);
            PanelComponent a1 = s.put(helper, BwrItems.ANNUNCIATOR.get(), 0, left, 0, 0);
            PanelComponent ack = s.put(helper, BwrItems.PUSHBUTTON.get(), 0, left, 12, 0);
            PanelComponent reset = s.put(helper, BwrItems.PUSHBUTTON.get(), 0, left, 0, 12);
            PanelComponent plain = s.put(helper, BwrItems.PUSHBUTTON.get(), 0, left, 12, 12);
            PanelComponent module = s.put(helper, BwrItems.ANNUNCIATOR_CONTROL.get(), 3, left, 0, 8);
            helper.assertTrue(s.configure(left, ack, config("Role", PushbuttonData.ROLE_ACK, "AnnGroup", 1)), "ack button");
            helper.assertTrue(s.configure(left, reset, config("Role", PushbuttonData.ROLE_RESET, "AnnGroup", 1)), "reset button");
            AnnunciatorData d1 = (AnnunciatorData) a1.data();
            var played = new java.util.ArrayList<String>();
            dev.bwr.mod.alarm.AlarmHorns.clearAll();
            var oldSender = dev.bwr.mod.alarm.AlarmHorns.setSender((lvl, payload, range) -> { });
            dev.bwr.mod.alarm.AlarmSounds.setObserver((sound, pos) -> {
                if (pos.equals(left) || pos.equals(right)) {
                    played.add(sound.getLocation().getPath());
                }
            });
            try {
                leftBe.setInput(a1, 0, 0.0);
                // nothing in alarm: every annunciator button still clicks, once per press, and only on the press
                for (int button : new int[] {dev.bwr.mod.panel.component.AnnunciatorControlType.ACK, dev.bwr.mod.panel.component.AnnunciatorControlType.RESET,
                        dev.bwr.mod.panel.component.AnnunciatorControlType.SILENCE, dev.bwr.mod.panel.component.AnnunciatorControlType.TEST}) {
                    played.clear();
                    helper.assertTrue(s.operate(left, module, OperateAction.PRESS, button), "press module button " + button);
                    helper.assertTrue(played.equals(List.of("panel_button_click")), "module button " + button + " clicks once: " + played);
                    s.operate(left, module, OperateAction.RELEASE, 0);
                    helper.assertTrue(played.size() == 1, "and the release is silent: " + played);
                }
                dev.bwr.mod.panel.component.AnnunciatorGroups.acknowledge(s.level, leftBe, 1); // the TEST press tripped the window: put it out again,
                dev.bwr.mod.panel.component.AnnunciatorGroups.reset(s.level, leftBe, 1); // so the pushbuttons below have nothing to do
                for (PanelComponent button : List.of(ack, reset)) {
                    BlockPos at = left;
                    played.clear();
                    helper.assertTrue(s.operate(at, button, OperateAction.PRESS, 0), "press a role pushbutton");
                    s.operate(at, button, OperateAction.RELEASE, 0);
                    helper.assertTrue(played.equals(List.of("panel_button_click")), "an ACK or RESET pushbutton with nothing to do clicks once: " + played);
                }
                played.clear();
                helper.assertTrue(s.operate(left, plain, OperateAction.PRESS, 0), "press the plain pushbutton");
                s.operate(left, plain, OperateAction.RELEASE, 0);
                helper.assertTrue(played.isEmpty(), "a pushbutton without an annunciator role plays no click: " + played);

                // an Acknowledge that changes something: the acknowledge sound (the click and the blip), not a second click
                leftBe.setInput(a1, 0, 1.0);
                helper.assertTrue(d1.logic.display() == AnnunciatorLogic.Display.FLASH, "in alarm");
                played.clear();
                helper.assertTrue(s.operate(left, module, OperateAction.PRESS, dev.bwr.mod.panel.component.AnnunciatorControlType.ACK), "press ACK on the module");
                s.operate(left, module, OperateAction.RELEASE, 0);
                helper.assertTrue(played.equals(List.of("alarm_acknowledge")), "the module's ACK that acknowledges plays the acknowledge sound alone: " + played);
                leftBe.setInput(a1, 0, 0.0);
                helper.assertTrue(d1.logic.display() == AnnunciatorLogic.Display.RINGBACK, "cleared: ring-back");
                played.clear();
                helper.assertTrue(s.operate(left, ack, OperateAction.PRESS, 0), "press the ACK pushbutton");
                s.operate(left, ack, OperateAction.RELEASE, 0);
                helper.assertTrue(played.equals(List.of("alarm_acknowledge")), "the ACK pushbutton that acknowledges plays the acknowledge sound alone: " + played);
            } finally {
                dev.bwr.mod.alarm.AlarmSounds.setObserver(null);
                dev.bwr.mod.alarm.AlarmHorns.setSender(oldSender);
                dev.bwr.mod.alarm.AlarmHorns.clearAll();
            }
        });
    }

    @GameTest(template = "empty", batch = "alarm_horn_g", timeoutTicks = 300)
    public static void aPanelGroupRingsBackOnceUntilAcknowledgedAndNotOnLoad(GameTestHelper helper) {
        Stage.run(helper, 31, s -> {
            s.wall(2, 2);
            BlockPos left = s.at(0, 0);
            BlockPos right = s.at(1, 0);
            PanelBlockEntity leftBe = s.be(left);
            PanelBlockEntity rightBe = s.be(right);
            PanelComponent a1 = s.put(helper, BwrItems.ANNUNCIATOR.get(), 0, left, 0, 0);
            PanelComponent a2 = s.put(helper, BwrItems.ANNUNCIATOR.get(), 0, right, 4, 0);
            PanelComponent ack = s.put(helper, BwrItems.PUSHBUTTON.get(), 0, left, 12, 0);
            helper.assertTrue(s.configure(left, ack, config("Role", PushbuttonData.ROLE_ACK, "AnnGroup", 1)), "ack button");
            AnnunciatorData d1 = (AnnunciatorData) a1.data();
            AnnunciatorData d2 = (AnnunciatorData) a2.data();
            BlockPos key = dev.bwr.mod.panel.component.AnnunciatorGroups.hornKey(leftBe);
            var sent = new java.util.ArrayList<dev.bwr.mod.alarm.AlarmHornPayload>();
            dev.bwr.mod.alarm.AlarmHorns.clearAll();
            var oldSender = dev.bwr.mod.alarm.AlarmHorns.setSender((lvl, payload, range) -> {
                if (payload.key() == key.asLong()) {
                    sent.add(payload);
                }
            });
            try {
                leftBe.setInput(a1, 0, 0.0);
                rightBe.setInput(a2, 0, 0.0);
                leftBe.setInput(a1, 0, 1.0);
                rightBe.setInput(a2, 0, 1.0);
                s.operate(left, ack, OperateAction.PRESS, 0);
                s.operate(left, ack, OperateAction.RELEASE, 0);
                helper.assertTrue(d1.logic.display() == AnnunciatorLogic.Display.STEADY && !dev.bwr.mod.alarm.AlarmHorns.ringing(s.level, key), "acknowledged and still in: steady, no bell");
                int before = sent.size();

                // two windows clear together: ring-back, slow flash, one bell for the group
                leftBe.setInput(a1, 0, 0.0);
                rightBe.setInput(a2, 0, 0.0);
                helper.assertTrue(d1.logic.display() == AnnunciatorLogic.Display.RINGBACK && d2.logic.display() == AnnunciatorLogic.Display.RINGBACK,
                        "cleared windows ring back, acknowledged or not");
                helper.assertTrue(dev.bwr.mod.alarm.AlarmHorns.ringing(s.level, key) && !dev.bwr.mod.alarm.AlarmHorns.sounding(s.level, key), "the group's bell rings");
                helper.assertTrue(sent.size() == before + 1 && sent.get(before).ringback() && sent.get(before).on(), "one bell for the group, however many windows ring back");
                dev.bwr.mod.alarm.AlarmHorns.step();
                helper.assertTrue(sent.size() == before + 2 && dev.bwr.mod.alarm.AlarmHorns.ringing(s.level, key), "it repeats every second while a window rings back");

                // the condition returns on one window: a new alarm (horn); the other still rings back, so the bell goes on
                leftBe.setInput(a1, 0, 1.0);
                helper.assertTrue(d1.logic.display() == AnnunciatorLogic.Display.FLASH && dev.bwr.mod.alarm.AlarmHorns.sounding(s.level, key)
                        && dev.bwr.mod.alarm.AlarmHorns.ringing(s.level, key), "in again while ringing back is a new alarm: the horn sounds, the other window's bell goes on");

                // ACK: the ring-back window goes dark, the alarm steadies, both sounds stop
                s.operate(left, ack, OperateAction.PRESS, 0);
                s.operate(left, ack, OperateAction.RELEASE, 0);
                helper.assertTrue(d2.logic.display() == AnnunciatorLogic.Display.OFF && d1.logic.display() == AnnunciatorLogic.Display.STEADY, "ACK: ring-back goes dark, the alarm steady");
                helper.assertTrue(!dev.bwr.mod.alarm.AlarmHorns.ringing(s.level, key) && !dev.bwr.mod.alarm.AlarmHorns.sounding(s.level, key), "and nothing sounds");

                // a load, a re-read or a rebind never starts the bell
                leftBe.setInput(a1, 0, 0.0);
                dev.bwr.mod.alarm.AlarmHorns.clearAll();
                int quietFrom = sent.size();
                a1.storeInput(0, 1.0);
                a1.type().onLoaded(a1);
                a1.type().inputsChanged(s.level, leftBe, a1, false);
                a1.storeInput(0, 0.0);
                a1.type().valuesChanged(a1);
                a1.type().inputsChanged(s.level, leftBe, a1, true);
                helper.assertTrue(!dev.bwr.mod.alarm.AlarmHorns.ringing(s.level, key) && sent.size() == quietFrom, "a load or a quiet re-read starts no bell");

                // ring-back is saved with the window
                var registries = s.level.registryAccess();
                PanelBlockEntity reloaded = new PanelBlockEntity(left, leftBe.getBlockState());
                reloaded.loadWithComponents(leftBe.saveWithoutMetadata(registries), registries);
                AnnunciatorLogic.Display saved = ((AnnunciatorData) reloaded.component(a1.id()).data()).logic.display();
                helper.assertTrue(saved == d1.logic.display(), "the window's state survives a save: " + saved);
            } finally {
                dev.bwr.mod.alarm.AlarmHorns.setSender(oldSender);
                dev.bwr.mod.alarm.AlarmHorns.clearAll();
            }
        });
    }

    // ---- bar graph and indicators

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void barGraphTakesAnyOrientationAndHasNoSignalState(GameTestHelper helper) {
        Stage.run(helper, 9, s -> {
            s.wall(2, 2);
            BlockPos pos = s.at(0, 0);
            PanelBlockEntity be = s.be(pos);
            PanelComponent vertical = s.put(helper, BwrItems.BAR_GRAPH.get(), 0, pos, 0, 0);
            PanelComponent horizontal = s.put(helper, BwrItems.BAR_GRAPH.get(), 4, pos, 4, 0);
            helper.assertTrue(vertical.w() == 3 && vertical.h() == 24 && horizontal.w() == 24 && horizontal.h() == 3, "3x24 and 24x3");
            helper.assertTrue(Double.isNaN(vertical.input(0)), "a bar graph with nothing wired has no signal");
            helper.assertTrue(s.configure(pos, vertical, config("Min", 0.0, "Max", 200.0, "Warn", 150.0, "Alarm", 180.0)), "scale");
            BarGraphData data = (BarGraphData) vertical.data();
            helper.assertTrue(data.max == 200.0 && data.warn == 150.0 && data.alarm == 180.0, "scale applied");
            helper.assertTrue(s.configure(pos, vertical, config("Min", 300.0, "Max", 100.0)) && data.max > data.min,
                    "an inverted scale is repaired rather than dividing by zero");
            be.setInput(vertical, 0, 120.0);
            helper.assertTrue(vertical.input(0) == 120.0, "a value arrives");
            be.setInput(vertical, 0, Double.NaN);
            helper.assertTrue(Double.isNaN(vertical.input(0)) && BarGraphLogic.lit(vertical.input(0), data.min, data.max, vertical.h()) == 0,
                    "no signal lights nothing");
        });
    }

    // ---- saves

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void everyInputAndIndicatorSurvivesSaveReloadAndNetworkSync(GameTestHelper helper) {
        Stage.run(helper, 10, s -> {
            // The components are 6 to 18 cells across, so each is anchored in a block of its own (ids are per block).
            s.wall(5, 3);
            BlockPos pPb = s.at(0, 0);
            BlockPos pTs = s.at(1, 0);
            BlockPos pRs = s.at(2, 0);
            BlockPos pCs = s.at(3, 0);
            BlockPos pKs = s.at(4, 0);
            BlockPos pSk = s.at(0, 1);
            BlockPos pTw = s.at(1, 1);
            BlockPos pAn = s.at(3, 1);
            BlockPos pBg = s.at(4, 1);
            BlockPos pStraddler = s.at(0, 2);
            PanelComponent pb = s.put(helper, BwrItems.PUSHBUTTON.get(), 1, pPb, 0, 0);
            PanelComponent ts = s.put(helper, BwrItems.TOGGLE_SWITCH.get(), 0, pTs, 0, 0);
            PanelComponent rs = s.put(helper, BwrItems.ROTARY_SELECTOR.get(), 0, pRs, 0, 0);
            PanelComponent cs = s.put(helper, BwrItems.CONTROL_SWITCH.get(), 0, pCs, 0, 0);
            PanelComponent ks = s.put(helper, BwrItems.KEY_SWITCH.get(), 0, pKs, 0, 0);
            PanelComponent sk = s.put(helper, BwrItems.SETPOINT_KNOB.get(), 0, pSk, 0, 0);
            PanelComponent tw = s.put(helper, BwrItems.THUMBWHEEL.get(), 5, pTw, 0, 0);
            PanelComponent an = s.put(helper, BwrItems.ANNUNCIATOR.get(), 1, pAn, 0, 0);
            PanelComponent bg = s.put(helper, BwrItems.BAR_GRAPH.get(), 1, pBg, 0, 0);
            PanelComponent straddler = s.put(helper, BwrItems.ANNUNCIATOR.get(), 0, pStraddler, 10, 0);
            helper.assertTrue(straddler.w() == 12 && s.be(s.at(1, 2)).claimAt(5, 0) != null, "one annunciator straddles into the next block");

            s.wrench();
            for (var edit : List.<Object[]>of(
                    new Object[] {pPb, pb, config("Color", 0x2040FF, "Role", "reset", "AnnGroup", 3)},
                    new Object[] {pTs, ts, config("Color", 0x112233)},
                    new Object[] {pRs, rs, config("Positions", 5, "Names", "A,B,C,D,E", "Color", 0x445566)},
                    new Object[] {pCs, cs, config("Spring", false, "CloseText", "STOP", "NormalText", "AUTO", "OpenText", "START",
                            "RedText", "RUNNING", "GreenText", "STOPPED")},
                    new Object[] {pKs, ks, config("KeyCode", "VAULT", "RequireKey", true)},
                    new Object[] {pSk, sk, config("Step", 0.5, "Color", 0x778899)},
                    new Object[] {pTw, tw, config("Color", 0xFFAA00)},
                    new Object[] {pAn, an, config("Line1", "HI PRESS", "Line2", "RPV", "Color", 0xFF3030, "Condition", "below",
                            "Setpoint", -2.5, "AnnGroup", 4, "Reset", "manual")},
                    new Object[] {pBg, bg, config("Min", -10.0, "Max", 90.0, "Warn", 60.0, "Alarm", 80.0, "Color", 0x3399FF)})) {
                helper.assertTrue(s.configure((BlockPos) edit[0], (PanelComponent) edit[1], (CompoundTag) edit[2]),
                        "configure " + ((PanelComponent) edit[1]).label());
            }

            // Operate the latched ones.
            ItemStack vaultKey = new ItemStack(BwrItems.PANEL_KEY.get());
            vaultKey.set(DataComponents.CUSTOM_NAME, Component.literal("VAULT"));
            s.operate(pTs, ts, OperateAction.PRESS, 0);
            s.operate(pRs, rs, OperateAction.SET, 3);
            s.operate(pCs, cs, OperateAction.PRESS, -1);
            s.operate(pCs, cs, OperateAction.RELEASE, 0);
            s.player.setItemInHand(InteractionHand.MAIN_HAND, vaultKey);
            s.operate(pKs, ks, OperateAction.PRESS, 0);
            s.operate(pSk, sk, OperateAction.SET, 42.5);
            s.operate(pTw, tw, OperateAction.SET, 3141);
            s.be(pAn).setInput(an, 0, -3.0);
            s.be(pBg).setInput(bg, 0, 55.0);
            s.be(pCs).setInput(cs, 0, 1.0);
            helper.assertTrue(ts.output(0) == 1 && rs.output(0) == 3 && cs.output(0) == -1 && ks.output(0) == 1
                    && sk.output(0) == 42.5 && tw.output(0) == 3141, "operated: " + ts.output(0) + " " + rs.output(0) + " " + cs.output(0)
                    + " " + ks.output(0) + " " + sk.output(0) + " " + tw.output(0));
            helper.assertTrue(((AnnunciatorData) an.data()).logic.display() == AnnunciatorLogic.Display.FLASH, "the annunciator is in alarm");

            var registries = s.level.registryAccess();
            java.util.Map<BlockPos, PanelBlockEntity> reloadedAt = new java.util.HashMap<>();
            for (BlockPos where : List.of(pPb, pTs, pRs, pCs, pKs, pSk, pTw, pAn, pBg, pStraddler)) {
                PanelBlockEntity owner = s.be(where);
                CompoundTag saved = owner.saveWithoutMetadata(registries);
                PanelBlockEntity copy = new PanelBlockEntity(owner.getBlockPos(), owner.getBlockState());
                copy.loadWithComponents(saved, registries);
                helper.assertTrue(copy.savePanel(false).equals(owner.savePanel(false)), "save is a fixed point of load");
                reloadedAt.put(where, copy);
            }

            PushbuttonData pbData = (PushbuttonData) reloadedAt.get(pPb).component(pb.id()).data();
            helper.assertTrue(reloadedAt.get(pPb).component(pb.id()).w() == 8 && pbData.color == 0x2040FF && pbData.role.equals("reset")
                    && pbData.group == 3, "pushbutton");
            helper.assertTrue(((ToggleSwitchData) reloadedAt.get(pTs).component(ts.id()).data()).color == 0x112233
                    && reloadedAt.get(pTs).component(ts.id()).output(0) == 1.0, "toggle: config and latched output");
            RotarySelectorData rsData = (RotarySelectorData) reloadedAt.get(pRs).component(rs.id()).data();
            helper.assertTrue(rsData.positions == 5 && rsData.names.equals("A,B,C,D,E")
                    && reloadedAt.get(pRs).component(rs.id()).output(0) == 3.0, "rotary");
            PanelComponent csCopy = reloadedAt.get(pCs).component(cs.id());
            ControlSwitchData csData = (ControlSwitchData) csCopy.data();
            helper.assertTrue(!csData.spring && csData.closeText.equals("STOP") && csData.greenText.equals("STOPPED")
                    && csCopy.output(0) == -1 && csCopy.output(1) == 1, "control switch");
            KeySwitchData ksData = (KeySwitchData) reloadedAt.get(pKs).component(ks.id()).data();
            helper.assertTrue(ksData.keyCode.equals("VAULT") && ksData.requireKey
                    && reloadedAt.get(pKs).component(ks.id()).output(0) == 1.0, "key switch");
            SetpointKnobData skData = (SetpointKnobData) reloadedAt.get(pSk).component(sk.id()).data();
            helper.assertTrue(skData.step == 0.5 && skData.value == 42.5 && reloadedAt.get(pSk).component(sk.id()).output(0) == 42.5, "knob");
            ThumbwheelData twData = (ThumbwheelData) reloadedAt.get(pTw).component(tw.id()).data();
            helper.assertTrue(reloadedAt.get(pTw).component(tw.id()).w() == 18 && twData.value == 3141
                    && reloadedAt.get(pTw).component(tw.id()).output(0) == 3141, "thumbwheel (six digits, 18 cells)");
            AnnunciatorData anData = (AnnunciatorData) reloadedAt.get(pAn).component(an.id()).data();
            helper.assertTrue(anData.line1.equals("HI PRESS") && anData.condition.equals("below") && anData.setpoint == -2.5
                    && anData.group == 4 && anData.resetMode.equals("manual") && anData.color == 0xFF3030
                    && anData.logic.display() == AnnunciatorLogic.Display.FLASH && anData.logic.manualReset(), "annunciator");
            BarGraphData bgData = (BarGraphData) reloadedAt.get(pBg).component(bg.id()).data();
            helper.assertTrue(bgData.min == -10.0 && bgData.max == 90.0 && bgData.warn == 60.0 && bgData.alarm == 80.0
                    && bgData.color == 0x3399FF && reloadedAt.get(pBg).component(bg.id()).h() == 12, "bar graph");

            // The network form carries live values and latched state to a client copy.
            java.util.function.Function<BlockPos, PanelBlockEntity> clientOf = where -> {
                PanelBlockEntity copy = new PanelBlockEntity(where, s.be(where).getBlockState());
                copy.applyNetworkState(s.be(where).savePanel(true));
                return copy;
            };
            PanelBlockEntity clientAn = clientOf.apply(pAn);
            PanelBlockEntity clientBg = clientOf.apply(pBg);
            PanelBlockEntity clientCs = clientOf.apply(pCs);
            PanelBlockEntity clientTs = clientOf.apply(pTs);
            PanelBlockEntity clientTw = clientOf.apply(pTw);
            helper.assertTrue(clientAn.component(an.id()).input(0) == -3.0 && clientBg.component(bg.id()).input(0) == 55.0
                    && clientCs.component(cs.id()).input(0) == 1.0, "client sees the live inputs");
            helper.assertTrue(clientTs.component(ts.id()).output(0) == 1.0 && clientTw.component(tw.id()).output(0) == 3141,
                    "client sees the operated outputs");
            AnnunciatorData clientAnData = (AnnunciatorData) clientAn.component(an.id()).data();
            helper.assertTrue(clientAnData.logic.display() == AnnunciatorLogic.Display.FLASH, "client sees the alarm state");
            // The client runs the same state machine from the same deltas.
            clientAn.applyDelta(new PanelBlockEntity.ValueDelta(an.id(), false, 0, 0.0));
            helper.assertTrue(clientAnData.logic.display() == AnnunciatorLogic.Display.RINGBACK, "cleared but unacknowledged rings back on the client");
            clientTs.applyDelta(new PanelBlockEntity.ValueDelta(ts.id(), true, 0, 0.0));
            helper.assertTrue(clientTs.component(ts.id()).output(0) == 0.0, "an output delta moves the toggle on the client");
        });
    }

    // ---- linking fix round: alarm reach across panel types, stuck windows

    private static final class Horn {
        final java.util.ArrayList<dev.bwr.mod.alarm.AlarmHornPayload> sent = new java.util.ArrayList<>();
    }

    @GameTest(template = "empty", batch = "alarm_reach_a", timeoutTicks = 300)
    public static void aControlModuleOnTheDeskReachesHeaderStripWindowsWithOneHorn(GameTestHelper helper) {
        Stage.run(helper, 40, 30, s -> {
            BlockPos deskPos = s.at(0, 0);
            BlockPos stripPos = s.at(0, 0).above();
            s.level.setBlock(deskPos, BwrBlocks.CONTROL_PANEL_DESK.get().defaultBlockState().setValue(PanelBlock.FACING, FACING), 3);
            s.level.setBlock(stripPos, BwrBlocks.CONTROL_PANEL_HEADER_STRIP.get().defaultBlockState().setValue(PanelBlock.FACING, FACING), 3);
            PanelBlockEntity deskBe = s.be(deskPos);
            PanelBlockEntity stripBe = s.be(stripPos);
            helper.assertTrue(deskBe.group() != stripBe.group(), "the desk and the strip are different panel groups");
            PanelComponent a1 = s.put(helper, BwrItems.ANNUNCIATOR.get(), 4, stripPos, 0, 0);
            PanelComponent a2 = s.put(helper, BwrItems.ANNUNCIATOR.get(), 4, stripPos, 8, 0);
            PanelComponent module = s.put(helper, BwrItems.ANNUNCIATOR_CONTROL.get(), 3, deskPos, 0, 0);
            AnnunciatorData d1 = (AnnunciatorData) a1.data();
            AnnunciatorData d2 = (AnnunciatorData) a2.data();
            BlockPos key = dev.bwr.mod.panel.component.AnnunciatorGroups.hornKey(stripBe);
            helper.assertTrue(key.equals(dev.bwr.mod.panel.component.AnnunciatorGroups.hornKey(deskBe)), "both panel types share one horn key");
            Horn horn = new Horn();
            dev.bwr.mod.alarm.AlarmHorns.clearAll();
            var oldSender = dev.bwr.mod.alarm.AlarmHorns.setSender((lvl, payload, range) -> {
                if (payload.key() == key.asLong()) {
                    horn.sent.add(payload);
                }
            });
            try {
                stripBe.setInput(a1, 0, 0.0);
                stripBe.setInput(a2, 0, 0.0);
                stripBe.setInput(a1, 0, 1.0);
                stripBe.setInput(a2, 0, 1.0);
                helper.assertTrue(dev.bwr.mod.alarm.AlarmHorns.sounding(s.level, key) && horn.sent.size() == 1 && horn.sent.get(0).on(),
                        "two windows alarming give one horn");
                helper.assertTrue(s.configure(stripPos, a2, config("AnnGroup", 2)), "window 2 is group 2");
                helper.assertTrue(s.operate(deskPos, module, OperateAction.PRESS, dev.bwr.mod.panel.component.AnnunciatorControlType.SILENCE), "SILENCE");
                s.operate(deskPos, module, OperateAction.RELEASE, 0);
                helper.assertTrue(!dev.bwr.mod.alarm.AlarmHorns.sounding(s.level, key) && d1.logic.display() == AnnunciatorLogic.Display.FLASH,
                        "SILENCE on the desk stops the strip's horn and acknowledges nothing");
                helper.assertTrue(s.operate(deskPos, module, OperateAction.PRESS, dev.bwr.mod.panel.component.AnnunciatorControlType.ACK), "ACK");
                s.operate(deskPos, module, OperateAction.RELEASE, 0);
                helper.assertTrue(d1.logic.display() == AnnunciatorLogic.Display.STEADY, "ACK on the desk module acknowledges the strip window of its group");
                helper.assertTrue(d2.logic.display() == AnnunciatorLogic.Display.FLASH, "a window of another group number is left alone");
                helper.assertTrue(s.configure(stripPos, a2, config("AnnGroup", 1)), "back to group 1");
                s.operate(deskPos, module, OperateAction.PRESS, dev.bwr.mod.panel.component.AnnunciatorControlType.ACK);
                s.operate(deskPos, module, OperateAction.RELEASE, 0);
                helper.assertTrue(d2.logic.display() == AnnunciatorLogic.Display.STEADY, "now it is acknowledged too");
                // clear and RESET (manual) from the desk
                helper.assertTrue(s.configure(stripPos, a1, config("Reset", AnnunciatorData.RESET_MANUAL)), "manual reset");
                stripBe.setInput(a1, 0, 0.0);
                s.operate(deskPos, module, OperateAction.PRESS, dev.bwr.mod.panel.component.AnnunciatorControlType.ACK);
                s.operate(deskPos, module, OperateAction.RELEASE, 0);
                helper.assertTrue(d1.logic.display() == AnnunciatorLogic.Display.STEADY, "manual: acknowledged and cleared holds steady");
                s.operate(deskPos, module, OperateAction.PRESS, dev.bwr.mod.panel.component.AnnunciatorControlType.RESET);
                s.operate(deskPos, module, OperateAction.RELEASE, 0);
                helper.assertTrue(d1.logic.display() == AnnunciatorLogic.Display.OFF, "RESET on the desk resets the strip window");
            } finally {
                dev.bwr.mod.alarm.AlarmHorns.setSender(oldSender);
                dev.bwr.mod.alarm.AlarmHorns.clearAll();
            }
        });
    }

    @GameTest(template = "empty", batch = "alarm_reach_b", timeoutTicks = 300)
    public static void anUnlinkedWindowGoesBackToNormalAndItsHornStopsAndNoSignalCanBeReset(GameTestHelper helper) {
        Stage.run(helper, 41, 30, s -> {
            s.wall(1, 1);
            BlockPos pos = s.at(0, 0);
            PanelBlockEntity be = s.be(pos);
            PanelComponent a1 = s.put(helper, BwrItems.ANNUNCIATOR.get(), 0, pos, 0, 0);
            PanelComponent module = s.put(helper, BwrItems.ANNUNCIATOR_CONTROL.get(), 3, pos, 0, 8);
            AnnunciatorData d1 = (AnnunciatorData) a1.data();
            BlockPos key = dev.bwr.mod.panel.component.AnnunciatorGroups.hornKey(be);
            dev.bwr.mod.alarm.AlarmHorns.clearAll();
            var oldSender = dev.bwr.mod.alarm.AlarmHorns.setSender((lvl, payload, range) -> { });
            try {
                a1.setSource(0, dev.bwr.mod.panel.wiring.RedstoneSource.INSTANCE);
                be.resample(a1, false);
                be.setInput(a1, 0, 0.0);
                be.setInput(a1, 0, 1.0);
                helper.assertTrue(d1.logic.display() == AnnunciatorLogic.Display.FLASH && dev.bwr.mod.alarm.AlarmHorns.sounding(s.level, key), "in alarm, horn sounding");
                be.setInput(a1, 0, Double.NaN);
                helper.assertTrue(d1.logic.display() == AnnunciatorLogic.Display.FLASH, "a wired window that reads nothing holds its state");
                // unlink: back to normal, horn stops
                a1.setSource(0, dev.bwr.mod.panel.component.InputSources.NONE);
                be.resample(a1, true);
                helper.assertTrue(d1.logic.display() == AnnunciatorLogic.Display.OFF, "unlinking puts the window back to normal");
                helper.assertTrue(!dev.bwr.mod.alarm.AlarmHorns.sounding(s.level, key), "and the horn stops, nothing else alarms");

                // acknowledged, then no signal: RESET clears it
                a1.setSource(0, dev.bwr.mod.panel.wiring.RedstoneSource.INSTANCE);
                be.resample(a1, false);
                be.setInput(a1, 0, 0.0);
                be.setInput(a1, 0, 1.0);
                s.operate(pos, module, OperateAction.PRESS, dev.bwr.mod.panel.component.AnnunciatorControlType.ACK);
                s.operate(pos, module, OperateAction.RELEASE, 0);
                be.setInput(a1, 0, Double.NaN);
                helper.assertTrue(d1.logic.display() == AnnunciatorLogic.Display.STEADY, "acknowledged and then no signal: steady");
                s.operate(pos, module, OperateAction.PRESS, dev.bwr.mod.panel.component.AnnunciatorControlType.RESET);
                s.operate(pos, module, OperateAction.RELEASE, 0);
                helper.assertTrue(d1.logic.display() == AnnunciatorLogic.Display.OFF, "RESET clears an acknowledged window that has no signal");

                // deadband: a hovering signal does not re-alarm
                be.setInput(a1, 0, 0.0);
                helper.assertTrue(s.configure(pos, a1, config("Setpoint", 10.0, "Deadband", 2.0)), "deadband 2");
                be.setInput(a1, 0, 11.0);
                s.operate(pos, module, OperateAction.PRESS, dev.bwr.mod.panel.component.AnnunciatorControlType.ACK);
                s.operate(pos, module, OperateAction.RELEASE, 0);
                be.setInput(a1, 0, 9.0);
                helper.assertTrue(d1.logic.display() == AnnunciatorLogic.Display.STEADY, "9 is within the deadband of 10: still in alarm");
                be.setInput(a1, 0, 7.0);
                helper.assertTrue(d1.logic.display() == AnnunciatorLogic.Display.RINGBACK, "7 is past the deadband: cleared");
            } finally {
                dev.bwr.mod.alarm.AlarmHorns.setSender(oldSender);
                dev.bwr.mod.alarm.AlarmHorns.clearAll();
            }
        });
    }

    // ---- alpha.66: the annunciator TEST tone

    private static long testTones(java.util.List<dev.bwr.mod.alarm.AlarmHornPayload> sent, boolean on) {
        return sent.stream().filter(p -> p.testTone() && p.on() == on).count();
    }

    /** One TEST tone per connected set while any TEST button of it is held; it stops with the last button and changes no window. */
    @GameTest(template = "empty", batch = "alarm_test_tone_a", timeoutTicks = 300)
    public static void testHeldSoundsOneToneForTheConnectedSetAndChangesNoWindow(GameTestHelper helper) {
        Stage.run(helper, 42, 30, s -> {
            BlockPos deskPos = s.at(0, 0);
            BlockPos stripPos = s.at(0, 0).above();
            s.level.setBlock(deskPos, BwrBlocks.CONTROL_PANEL_DESK.get().defaultBlockState().setValue(PanelBlock.FACING, FACING), 3);
            s.level.setBlock(stripPos, BwrBlocks.CONTROL_PANEL_HEADER_STRIP.get().defaultBlockState().setValue(PanelBlock.FACING, FACING), 3);
            PanelBlockEntity deskBe = s.be(deskPos);
            PanelBlockEntity stripBe = s.be(stripPos);
            PanelComponent alarming = s.put(helper, BwrItems.ANNUNCIATOR.get(), 4, stripPos, 0, 0);
            PanelComponent dark = s.put(helper, BwrItems.ANNUNCIATOR.get(), 4, stripPos, 8, 0);
            PanelComponent module = s.put(helper, BwrItems.ANNUNCIATOR_CONTROL.get(), 3, deskPos, 0, 0);
            PanelComponent second = s.put(helper, BwrItems.ANNUNCIATOR_CONTROL.get(), 3, deskPos, 0, 4);
            helper.assertTrue(s.configure(stripPos, dark, config("AnnGroup", 2)), "the second window is group 2");
            helper.assertTrue(s.configure(deskPos, second, config("AnnGroup", 5)), "the second module is group 5");
            AnnunciatorData dAlarming = (AnnunciatorData) alarming.data();
            AnnunciatorData dDark = (AnnunciatorData) dark.data();
            BlockPos key = dev.bwr.mod.panel.component.AnnunciatorGroups.hornKey(deskBe);
            int test = dev.bwr.mod.panel.component.AnnunciatorControlType.TEST;
            var sent = new java.util.ArrayList<dev.bwr.mod.alarm.AlarmHornPayload>();
            dev.bwr.mod.alarm.AlarmHorns.clearAll();
            var oldSender = dev.bwr.mod.alarm.AlarmHorns.setSender((lvl, payload, range) -> {
                if (payload.key() == key.asLong()) {
                    sent.add(payload);
                }
            });
            try {
                stripBe.setInput(alarming, 0, 0.0);
                stripBe.setInput(dark, 0, 0.0);
                stripBe.setInput(alarming, 0, 1.0);
                helper.assertTrue(dev.bwr.mod.alarm.AlarmHorns.sounding(s.level, key) && !dev.bwr.mod.alarm.AlarmHorns.testToneSounding(s.level, key)
                        && testTones(sent, true) == 0, "an alarm sounds the horn, not the TEST tone");

                helper.assertTrue(s.operate(deskPos, module, OperateAction.PRESS, test), "press TEST");
                helper.assertTrue(!dev.bwr.mod.alarm.AlarmHorns.testToneSounding(s.level, key) && testTones(sent, true) == 0,
                        "TEST held: no TEST tone sounds, the alarm horn does");
                var on = sent.get(sent.size() - 1);
                helper.assertTrue(!on.testTone() && on.kind() == dev.bwr.mod.alarm.AlarmHorns.HORN, "the last sound sent is the horn, not a TEST tone");
                helper.assertTrue(dev.bwr.mod.alarm.AlarmHorns.sounding(s.level, key) && !dev.bwr.mod.alarm.AlarmHorns.ringing(s.level, key),
                        "the horn of the alarm goes on under it and no bell starts");
                helper.assertTrue(dev.bwr.mod.alarm.AlarmHorns.count(s.level) == 1, "the tone is not counted as a horn");
                s.operate(deskPos, module, OperateAction.PRESS, test);
                helper.assertTrue(testTones(sent, true) == 0, "the repeated press of a held button starts no tone");
                helper.assertTrue(s.operate(deskPos, second, OperateAction.PRESS, test) && testTones(sent, true) == 0,
                        "a second module's TEST on the same set starts no tone either");
                dev.bwr.mod.alarm.AlarmHorns.step();
                helper.assertTrue(testTones(sent, true) == 0, "and no tone repeats every second");
                helper.assertTrue(dAlarming.logic.state() == AnnunciatorLogic.State.ALARM && dAlarming.logic.display() == AnnunciatorLogic.Display.FLASH
                        && dDark.logic.display() == AnnunciatorLogic.Display.FLASH, "TEST trips the dark window and leaves the alarming one in alarm");

                s.operate(deskPos, module, OperateAction.RELEASE, 0);
                helper.assertTrue(!dev.bwr.mod.alarm.AlarmHorns.testToneSounding(s.level, key) && testTones(sent, false) == 0,
                        "one button let go, the other still held: still no tone");
                s.operate(deskPos, second, OperateAction.RELEASE, 0);
                helper.assertTrue(!dev.bwr.mod.alarm.AlarmHorns.testToneSounding(s.level, key) && testTones(sent, false) == 0,
                        "the last TEST let go: no tone, none to stop");
                helper.assertTrue(dev.bwr.mod.alarm.AlarmHorns.sounding(s.level, key) && dAlarming.logic.state() == AnnunciatorLogic.State.ALARM
                        && dDark.logic.display() == AnnunciatorLogic.Display.FLASH, "after TEST the alarm is still unacknowledged, its horn still sounds, the tripped window still flashes");

                // an acknowledged window and a ring-back window are left as they are too
                s.operate(deskPos, module, OperateAction.PRESS, dev.bwr.mod.panel.component.AnnunciatorControlType.ACK);
                s.operate(deskPos, module, OperateAction.RELEASE, 0);
                s.operate(deskPos, module, OperateAction.PRESS, test);
                helper.assertTrue(dAlarming.logic.display() == AnnunciatorLogic.Display.STEADY, "TEST leaves an acknowledged window acknowledged");
                s.operate(deskPos, module, OperateAction.RELEASE, 0);
                stripBe.setInput(alarming, 0, 0.0);
                helper.assertTrue(dAlarming.logic.display() == AnnunciatorLogic.Display.RINGBACK && dev.bwr.mod.alarm.AlarmHorns.ringing(s.level, key), "cleared: rings back");
                s.operate(deskPos, module, OperateAction.PRESS, test);
                s.operate(deskPos, module, OperateAction.RELEASE, 0);
                helper.assertTrue(dAlarming.logic.display() == AnnunciatorLogic.Display.RINGBACK && dev.bwr.mod.alarm.AlarmHorns.ringing(s.level, key),
                        "TEST leaves a ring-back window ringing back and its bell ringing");

                // sliding from TEST to another button lets TEST go
                s.operate(deskPos, module, OperateAction.PRESS, test);
                helper.assertTrue(module.output(test) == 1.0, "held again");
                s.operate(deskPos, module, OperateAction.PRESS, dev.bwr.mod.panel.component.AnnunciatorControlType.RESET);
                helper.assertTrue(!dev.bwr.mod.alarm.AlarmHorns.testToneSounding(s.level, key), "sliding to another button stops the tone");
                s.operate(deskPos, module, OperateAction.RELEASE, 0);

                // the block with the held module is broken: the tone stops at the next repeat
                s.operate(deskPos, module, OperateAction.PRESS, test);
                helper.assertTrue(module.output(test) == 1.0, "held once more");
                long offs = testTones(sent, false);
                s.level.setBlock(deskPos, Blocks.AIR.defaultBlockState(), 3);
                dev.bwr.mod.alarm.AlarmHorns.step();
                helper.assertTrue(!dev.bwr.mod.alarm.AlarmHorns.testToneSounding(s.level, key) && testTones(sent, false) == offs,
                        "breaking the panel with the held module leaves no TEST tone");
            } finally {
                dev.bwr.mod.alarm.AlarmHorns.setSender(oldSender);
                dev.bwr.mod.alarm.AlarmHorns.clearAll();
            }
        });
    }

    /** A TEST button nobody holds any more (the player left, the client stopped repeating) lets go by itself, and the tone stops with it. */
    @GameTest(template = "empty", batch = "alarm_test_tone_b", timeoutTicks = 300)
    public static void aTestButtonNobodyHoldsLetsGoAndItsToneStops(GameTestHelper helper) {
        Stage.run(helper, 43, dev.bwr.mod.panel.component.PanelInputType.HOLD_FAILSAFE_TICKS + 10, s -> {
            s.wall(1, 1);
            BlockPos pos = s.at(0, 0);
            PanelComponent module = s.put(helper, BwrItems.ANNUNCIATOR_CONTROL.get(), 3, pos, 0, 8);
            BlockPos key = dev.bwr.mod.panel.component.AnnunciatorGroups.hornKey(s.be(pos));
            int test = dev.bwr.mod.panel.component.AnnunciatorControlType.TEST;
            dev.bwr.mod.alarm.AlarmHorns.clearAll();
            var oldSender = dev.bwr.mod.alarm.AlarmHorns.setSender((lvl, payload, range) -> { });
            boolean armed = false;
            try {
                helper.assertTrue(s.operate(pos, module, OperateAction.PRESS, test) && module.output(test) == 1.0
                        && !dev.bwr.mod.alarm.AlarmHorns.testToneSounding(s.level, key), "TEST held, no tone sounds");
                s.after(() -> {
                    try {
                        helper.assertTrue(module.output(test) == 0.0, "the hold fail-safe let the button go");
                        helper.assertTrue(!dev.bwr.mod.alarm.AlarmHorns.testToneSounding(s.level, key), "and still no tone");
                    } finally {
                        dev.bwr.mod.alarm.AlarmHorns.setSender(oldSender);
                        dev.bwr.mod.alarm.AlarmHorns.clearAll();
                    }
                });
                armed = true;
            } finally {
                if (!armed) {
                    dev.bwr.mod.alarm.AlarmHorns.setSender(oldSender);
                    dev.bwr.mod.alarm.AlarmHorns.clearAll();
                }
            }
        });
    }

    // ---- alpha.66: a control module or an ACK / RESET button linked to an annunciator panel with the Networking Wrench

    /** A desk at column 0 with a control module, and the Networking Wrench in the player's off hand (the main hand is used to place and configure). */
    private static final class Linked {
        final Stage s;
        final BlockPos deskPos;
        final PanelBlockEntity desk;
        final PanelComponent module;

        Linked(GameTestHelper helper, Stage s) {
            this.s = s;
            deskPos = s.at(0, 0);
            s.level.setBlock(deskPos, BwrBlocks.CONTROL_PANEL_DESK.get().defaultBlockState().setValue(PanelBlock.FACING, FACING), 3);
            desk = s.be(deskPos);
            module = s.put(helper, BwrItems.ANNUNCIATOR_CONTROL.get(), 3, deskPos, 0, 0);
            s.player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(BwrItems.NETWORKING_WRENCH.get()));
        }

        /** A vertical panel block at a column that touches nothing else. */
        PanelBlockEntity board(int column, int row) {
            s.level.setBlock(s.at(column, row), BwrBlocks.CONTROL_PANEL_VERTICAL.get().defaultBlockState().setValue(PanelBlock.FACING, FACING), 3);
            return s.be(s.at(column, row));
        }

        PanelComponent window(PanelBlockEntity be, int x, int y, int w, int h, int group) {
            PanelComponent c = PanelOps.placeDirect(s.level, be.getBlockPos(), x, y, ComponentTypes.ANNUNCIATOR, Footprint.of(w, h));
            if (c == null) {
                throw new IllegalStateException("window " + w + "x" + h + " refused at " + x + "," + y);
            }
            ((AnnunciatorData) c.data()).group = group;
            be.setInput(c, 0, 0.0);
            return c;
        }

        void stand(BlockPos pos) {
            s.player.setPos(pos.getX() + 0.5, pos.getY() - 1.0, pos.getZ() - 2.5);
        }

        /** Select the panel block the way the wrench's sneak-right-click does, then click the part on the desk. */
        dev.bwr.mod.panel.wiring.AlarmLinkOps.Result link(BlockPos panel, PanelComponent part) {
            stand(panel);
            // a second sneak-right-click on the selected panel deselects it, so a panel that is still selected is left selected
            if (!panel.equals(dev.bwr.mod.panel.wiring.AlarmLinkOps.selectedPanel(s.player)) && !dev.bwr.mod.panel.wiring.AlarmLinkOps.select(s.player, panel)) {
                throw new IllegalStateException("the panel at " + panel + " was not selected");
            }
            stand(deskPos);
            return dev.bwr.mod.panel.wiring.AlarmLinkOps.link(s.player, deskPos, part.id());
        }

        void press(PanelComponent part, int button) {
            stand(deskPos);
            s.operate(deskPos, part, OperateAction.PRESS, button);
            s.operate(deskPos, part, OperateAction.RELEASE, 0);
        }

        List<BlockPos> anchors(PanelComponent part) {
            return ((dev.bwr.mod.panel.component.BoardLinks.Holder) part.data()).boardLinks().anchors();
        }

        void done() {
            s.player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        }
    }

    private static AnnunciatorLogic.Display shown(PanelComponent window) {
        return ((AnnunciatorData) window.data()).logic.display();
    }

    /** A separate board gets ACK and RESET once linked and not before; an unlinked board never does; the linked set has one horn and SILENCE quiets it. */
    @GameTest(template = "empty", batch = "alarm_link_a", timeoutTicks = 300)
    public static void aLinkedAnnunciatorPanelGetsAckResetOneHornAndSilenceAndAnUnlinkedOneDoesNot(GameTestHelper helper) {
        Stage.run(helper, 44, 30, s -> {
            var horns = new java.util.ArrayList<dev.bwr.mod.alarm.AlarmHornPayload>();
            dev.bwr.mod.alarm.AlarmHorns.clearAll();
            var oldSender = dev.bwr.mod.alarm.AlarmHorns.setSender((lvl, payload, range) -> horns.add(payload));
            Linked f = new Linked(helper, s);
            try {
                int ack = dev.bwr.mod.panel.component.AnnunciatorControlType.ACK;
                PanelBlockEntity linked = f.board(4, 0);
                PanelBlockEntity apart = f.board(8, 0);
                PanelComponent w1 = f.window(linked, 0, 0, 8, 6, 1);
                PanelComponent w2 = f.window(linked, 8, 0, 8, 6, 2);
                PanelComponent u1 = f.window(apart, 0, 0, 8, 6, 1);
                PanelComponent own = PanelOps.placeDirect(s.level, f.deskPos, 0, 4, ComponentTypes.ANNUNCIATOR, Footprint.of(2, 2));
                helper.assertTrue(own != null, "a window on the module's own desk");
                f.desk.setInput(own, 0, 0.0);
                helper.assertTrue(dev.bwr.mod.panel.component.AnnunciatorGroups.linkedSet(s.level, f.deskPos)
                        .equals(dev.bwr.mod.panel.component.AnnunciatorGroups.connected(s.level, f.deskPos)), "with no link the alarm set is the touching set");

                // not linked yet: the module reaches neither separate board
                linked.setInput(w1, 0, 1.0);
                apart.setInput(u1, 0, 1.0);
                BlockPos keyLinked = dev.bwr.mod.panel.component.AnnunciatorGroups.hornKey(linked);
                BlockPos keyApart = dev.bwr.mod.panel.component.AnnunciatorGroups.hornKey(apart);
                helper.assertTrue(dev.bwr.mod.alarm.AlarmHorns.sounding(s.level, keyLinked) && dev.bwr.mod.alarm.AlarmHorns.sounding(s.level, keyApart)
                        && dev.bwr.mod.alarm.AlarmHorns.count(s.level) == 2, "two separate boards in alarm: two horns");
                f.press(f.module, ack);
                helper.assertTrue(shown(w1) == AnnunciatorLogic.Display.FLASH && shown(u1) == AnnunciatorLogic.Display.FLASH,
                        "before any link the module's ACK reaches neither separate board");

                // link the module to the first board: the click on a window of it selects the whole block
                helper.assertTrue(f.link(linked.getBlockPos(), f.module) == dev.bwr.mod.panel.wiring.AlarmLinkOps.Result.OK, "linked");
                helper.assertTrue(f.anchors(f.module).equals(List.of(linked.getBlockPos())), "the link is the panel block: " + f.anchors(f.module));
                BlockPos key = dev.bwr.mod.panel.component.AnnunciatorGroups.hornKey(f.desk);
                helper.assertTrue(key.equals(dev.bwr.mod.panel.component.AnnunciatorGroups.hornKey(linked))
                        && !key.equals(dev.bwr.mod.panel.component.AnnunciatorGroups.hornKey(apart)), "the desk and the linked board share one horn key; the other board keeps its own");
                helper.assertTrue(dev.bwr.mod.alarm.AlarmHorns.sounding(s.level, key) && dev.bwr.mod.alarm.AlarmHorns.count(s.level) == 2,
                        "the linked board's horn goes on as the set's one horn (and the other board's as its own)");
                helper.assertTrue(f.link(linked.getBlockPos(), f.module) == dev.bwr.mod.panel.wiring.AlarmLinkOps.Result.ALREADY
                        && f.anchors(f.module).size() == 1, "linking the same panel again adds nothing");

                // a second alarm, on the desk itself: still one horn for the set
                f.desk.setInput(own, 0, 1.0);
                helper.assertTrue(dev.bwr.mod.alarm.AlarmHorns.count(s.level) == 2, "an alarm on the module's own board is the same horn as the linked board's");

                // SILENCE quiets the set's horn and nothing else
                f.press(f.module, dev.bwr.mod.panel.component.AnnunciatorControlType.SILENCE);
                helper.assertTrue(!dev.bwr.mod.alarm.AlarmHorns.sounding(s.level, key) && dev.bwr.mod.alarm.AlarmHorns.sounding(s.level, keyApart),
                        "SILENCE on the module quiets the linked set's horn; the unlinked board's horn goes on");
                helper.assertTrue(shown(w1) == AnnunciatorLogic.Display.FLASH && shown(own) == AnnunciatorLogic.Display.FLASH, "and acknowledges nothing");
                linked.setInput(w2, 0, 1.0);
                helper.assertTrue(dev.bwr.mod.alarm.AlarmHorns.sounding(s.level, key), "a new alarm on the linked board sounds the set's horn again");

                // ACK reaches the linked board (its group only), and never the unlinked one
                f.press(f.module, ack);
                helper.assertTrue(shown(w1) == AnnunciatorLogic.Display.STEADY && shown(own) == AnnunciatorLogic.Display.STEADY,
                        "ACK on the module acknowledges its group on the linked board and on its own");
                helper.assertTrue(shown(w2) == AnnunciatorLogic.Display.FLASH, "a window of another group number on the linked board is left alone");
                helper.assertTrue(shown(u1) == AnnunciatorLogic.Display.FLASH, "the unlinked board is not acknowledged");
                helper.assertTrue(dev.bwr.mod.alarm.AlarmHorns.sounding(s.level, key), "the group 2 window still sounds the horn");

                // RESET reaches it too
                ((AnnunciatorData) w1.data()).resetMode = AnnunciatorData.RESET_MANUAL;
                ((AnnunciatorData) w1.data()).logic.setManualReset(true);
                linked.setInput(w1, 0, 0.0);
                f.press(f.module, ack);
                helper.assertTrue(shown(w1) == AnnunciatorLogic.Display.STEADY, "manual reset: acknowledged and cleared holds steady");
                f.press(f.module, dev.bwr.mod.panel.component.AnnunciatorControlType.RESET);
                helper.assertTrue(shown(w1) == AnnunciatorLogic.Display.OFF, "RESET on the module resets the linked board's window");

                // TEST: one tone for the whole linked set
                f.stand(f.deskPos);
                int before = (int) testTones(horns, true);
                s.operate(f.deskPos, f.module, OperateAction.PRESS, dev.bwr.mod.panel.component.AnnunciatorControlType.TEST);
                helper.assertTrue(!dev.bwr.mod.alarm.AlarmHorns.testToneSounding(s.level, key) && testTones(horns, true) == before
                        && dev.bwr.mod.panel.component.AnnunciatorGroups.testHeld(dev.bwr.mod.panel.component.AnnunciatorGroups.linkedSet(s.level, linked.getBlockPos())),
                        "TEST held: no tone, and the linked board is under the held-button test");
                helper.assertTrue(!dev.bwr.mod.panel.component.AnnunciatorGroups.testHeld(dev.bwr.mod.panel.component.AnnunciatorGroups.linkedSet(s.level, apart.getBlockPos())),
                        "the unlinked board is not under test");
                s.operate(f.deskPos, f.module, OperateAction.RELEASE, 0);
                helper.assertTrue(!dev.bwr.mod.alarm.AlarmHorns.testToneSounding(s.level, key), "released: still no tone");

                // an ACK pushbutton links the same way; a plain pushbutton and a gauge do not
                PanelComponent button = s.put(helper, BwrItems.PUSHBUTTON.get(), 0, f.deskPos, 8, 4);
                helper.assertTrue(f.link(apart.getBlockPos(), button) == dev.bwr.mod.panel.wiring.AlarmLinkOps.Result.NOT_LINKABLE,
                        "a pushbutton without the ACK or RESET role is not linked");
                helper.assertTrue(s.configure(f.deskPos, button, config("Role", PushbuttonData.ROLE_ACK, "AnnGroup", 1)), "ACK role");
                f.stand(f.deskPos);
                helper.assertTrue(dev.bwr.mod.panel.wiring.AlarmLinkOps.link(s.player, f.deskPos, button.id()) == dev.bwr.mod.panel.wiring.AlarmLinkOps.Result.OK,
                        "an ACK pushbutton links to the selected panel");
                s.operate(f.deskPos, button, OperateAction.PRESS, 0);
                s.operate(f.deskPos, button, OperateAction.RELEASE, 0);
                helper.assertTrue(shown(u1) == AnnunciatorLogic.Display.STEADY, "and its ACK now reaches that board");
                helper.assertTrue(dev.bwr.mod.panel.component.AnnunciatorGroups.hornKey(apart).equals(dev.bwr.mod.panel.component.AnnunciatorGroups.hornKey(f.desk)),
                        "all three boards are one set now");
            } finally {
                f.done();
                dev.bwr.mod.alarm.AlarmHorns.setSender(oldSender);
                dev.bwr.mod.alarm.AlarmHorns.clearAll();
            }
        });
    }

    /** Every window size on a linked panel block answers the module: 8x6, 8x8, 12x8, 16x12 and the retired 1x1 and 2x2. Clicking the bare face selects the block. */
    @GameTest(template = "empty", batch = "alarm_link_b", timeoutTicks = 300)
    public static void windowsOfEverySizeOnALinkedAnnunciatorPanelAnswerTheModule(GameTestHelper helper) {
        Stage.run(helper, 45, 30, s -> {
            dev.bwr.mod.alarm.AlarmHorns.clearAll();
            var oldSender = dev.bwr.mod.alarm.AlarmHorns.setSender((lvl, payload, range) -> { });
            Linked f = new Linked(helper, s);
            try {
                PanelBlockEntity a = f.board(4, 0);
                PanelBlockEntity b = f.board(5, 0);
                PanelBlockEntity c = f.board(4, 1);
                PanelBlockEntity bare = f.board(5, 1); // no window on this block: it is still part of the board
                List<PanelComponent> windows = List.of(f.window(a, 0, 0, 8, 6, 1), f.window(a, 8, 0, 8, 8, 1), f.window(a, 0, 8, 1, 1, 1),
                        f.window(a, 2, 8, 2, 2, 1), f.window(b, 0, 0, 12, 8, 1), f.window(c, 0, 0, 16, 12, 1));
                PanelBlockEntity[] owners = {a, a, a, a, b, c};
                for (int i = 0; i < windows.size(); i++) {
                    owners[i].setInput(windows.get(i), 0, 1.0);
                }
                helper.assertTrue(f.link(bare.getBlockPos(), f.module) == dev.bwr.mod.panel.wiring.AlarmLinkOps.Result.OK,
                        "a click on the bare face of a block of the board links the whole board");
                helper.assertTrue(dev.bwr.mod.panel.component.AnnunciatorGroups.windowCount(
                        dev.bwr.mod.panel.component.AnnunciatorGroups.connected(s.level, bare.getBlockPos())) == 6, "the board holds six alarm windows");
                f.press(f.module, dev.bwr.mod.panel.component.AnnunciatorControlType.ACK);
                for (PanelComponent w : windows) {
                    helper.assertTrue(shown(w) == AnnunciatorLogic.Display.STEADY, "a " + w.w() + "x" + w.h() + " window on the linked panel is acknowledged");
                }
                for (int i = 0; i < windows.size(); i++) {
                    owners[i].setInput(windows.get(i), 0, 0.0);
                }
                f.press(f.module, dev.bwr.mod.panel.component.AnnunciatorControlType.ACK);
                for (PanelComponent w : windows) {
                    helper.assertTrue(shown(w) == AnnunciatorLogic.Display.OFF, "a " + w.w() + "x" + w.h() + " window that rang back is put out by the module");
                }
            } finally {
                f.done();
                dev.bwr.mod.alarm.AlarmHorns.setSender(oldSender);
                dev.bwr.mod.alarm.AlarmHorns.clearAll();
            }
        });
    }

    /** The link is saved only when there is one, survives a save and load and a settings edit, reaches the client, can be removed, and drops out quietly when the panel is broken. */
    @GameTest(template = "empty", batch = "alarm_link_c", timeoutTicks = 300)
    public static void anAnnunciatorPanelLinkIsSavedSyncedRemovedAndDropsOutWhenThePanelIsBroken(GameTestHelper helper) {
        Stage.run(helper, 46, 30, s -> {
            dev.bwr.mod.alarm.AlarmHorns.clearAll();
            var oldSender = dev.bwr.mod.alarm.AlarmHorns.setSender((lvl, payload, range) -> { });
            Linked f = new Linked(helper, s);
            try {
                String key = dev.bwr.mod.panel.component.BoardLinks.KEY;
                int ack = dev.bwr.mod.panel.component.AnnunciatorControlType.ACK;
                PanelBlockEntity board = f.board(4, 0);
                PanelComponent w1 = f.window(board, 0, 0, 8, 6, 1);
                helper.assertTrue(!f.module.data().toTag().contains(key), "a module with no link saves no link key");
                helper.assertTrue(f.link(board.getBlockPos(), f.module) == dev.bwr.mod.panel.wiring.AlarmLinkOps.Result.OK, "linked");
                helper.assertTrue(f.module.data().toTag().contains(key), "a linked module saves its links");

                var registries = s.level.registryAccess();
                PanelBlockEntity copy = new PanelBlockEntity(f.deskPos, f.desk.getBlockState());
                copy.loadWithComponents(f.desk.saveWithoutMetadata(registries), registries);
                helper.assertTrue(copy.savePanel(false).equals(f.desk.savePanel(false)), "save is a fixed point of load");
                helper.assertTrue(((dev.bwr.mod.panel.component.BoardLinks.Holder) copy.component(f.module.id()).data()).boardLinks().anchors()
                        .equals(List.of(board.getBlockPos())), "the link survives a save and load");
                PanelBlockEntity client = new PanelBlockEntity(f.deskPos, f.desk.getBlockState());
                client.applyNetworkState(f.desk.savePanel(true));
                helper.assertTrue(((dev.bwr.mod.panel.component.BoardLinks.Holder) client.component(f.module.id()).data()).boardLinks().anchors()
                        .equals(List.of(board.getBlockPos())), "the link is sent to the client with the module's data");
                dev.bwr.mod.panel.component.AnnunciatorGroups.forget(copy);
                dev.bwr.mod.panel.component.AnnunciatorGroups.forget(client);
                helper.assertTrue(s.configure(f.deskPos, f.module, config("AnnGroup", 1)) && f.anchors(f.module).size() == 1, "a settings edit keeps the link");

                // the panel is broken: the link drops out quietly, the module still works on its own board
                board.setInput(w1, 0, 1.0);
                BlockPos boardPos = board.getBlockPos();
                s.level.setBlock(boardPos, Blocks.AIR.defaultBlockState(), 3);
                helper.assertTrue(dev.bwr.mod.panel.component.AnnunciatorGroups.linkedSet(s.level, f.deskPos)
                        .equals(dev.bwr.mod.panel.component.AnnunciatorGroups.connected(s.level, f.deskPos)), "a broken panel drops out of the alarm set");
                f.press(f.module, ack);
                helper.assertTrue(f.anchors(f.module).size() == 1, "the stored link is left alone (a panel put back there is linked again)");

                // a later link, to a new panel, takes the place of the broken one
                PanelBlockEntity fresh = f.board(8, 0);
                PanelComponent w2 = f.window(fresh, 0, 0, 8, 6, 1);
                fresh.setInput(w2, 0, 1.0);
                helper.assertTrue(f.link(fresh.getBlockPos(), f.module) == dev.bwr.mod.panel.wiring.AlarmLinkOps.Result.OK
                        && f.anchors(f.module).equals(List.of(fresh.getBlockPos())), "a later link fixes it and the broken link is dropped: " + f.anchors(f.module));
                f.press(f.module, ack);
                helper.assertTrue(shown(w2) == AnnunciatorLogic.Display.STEADY, "the new panel is acknowledged");

                // Remove, as the list of linked panels sends it
                f.stand(f.deskPos);
                s.player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                var remove = new dev.bwr.mod.panel.net.PanelPayloads.Bind(f.deskPos, f.module.id(), true, 0,
                        dev.bwr.mod.panel.wiring.WiringOps.BindKind.REMOVE_PANEL.ordinal(), fresh.getBlockPos(), "", BlockPos.ZERO, 0, 0, 1.0);
                helper.assertTrue(dev.bwr.mod.panel.wiring.WiringOps.bind(s.player, remove) == dev.bwr.mod.panel.wiring.WiringOps.Result.OK
                        && f.anchors(f.module).isEmpty() && !f.module.data().toTag().contains(key), "Remove takes the link away and the key with it");
                helper.assertTrue(dev.bwr.mod.panel.wiring.WiringOps.bind(s.player, remove) == dev.bwr.mod.panel.wiring.WiringOps.Result.LINK_CHANGED,
                        "removing it twice is refused");
                fresh.setInput(w2, 0, 0.0);
                fresh.setInput(w2, 0, 1.0);
                f.press(f.module, ack);
                helper.assertTrue(shown(w2) == AnnunciatorLogic.Display.FLASH, "unlinked again, the module no longer reaches it");
            } finally {
                f.done();
                dev.bwr.mod.alarm.AlarmHorns.setSender(oldSender);
                dev.bwr.mod.alarm.AlarmHorns.clearAll();
            }
        });
    }

    /** A panel beyond the Networking Wrench's link range is refused, and the message says the range. */
    @GameTest(template = "empty", batch = "alarm_link_d", timeoutTicks = 300)
    public static void anAnnunciatorPanelBeyondTheLinkRangeIsRefused(GameTestHelper helper) {
        Stage.run(helper, 47, 30, s -> {
            Linked f = new Linked(helper, s);
            int range = dev.bwr.mod.panel.PanelConfig.linkRange();
            BlockPos far = f.deskPos.offset(0, 0, -(range + 6)); // north of the stage: nothing else is built there
            int cx = far.getX() >> 4;
            int cz = far.getZ() >> 4;
            FixtureChunks.force(s.level, s.origin, cx, cz, true);
            try {
                s.level.getChunk(cx, cz);
                s.level.setBlock(far, BwrBlocks.CONTROL_PANEL_VERTICAL.get().defaultBlockState().setValue(PanelBlock.FACING, FACING), 3);
                helper.assertTrue(f.link(far, f.module) == dev.bwr.mod.panel.wiring.AlarmLinkOps.Result.OUT_OF_RANGE && f.anchors(f.module).isEmpty(),
                        "a panel " + (range + 6) + " blocks away is refused (the limit is " + range + ")");
                String said = net.minecraft.network.chat.Component.translatable("message.bwr.alarm_link.out_of_range", range + 6, range).getString();
                helper.assertTrue(said.contains(Integer.toString(range)), "the refusal says the range: " + said);
                BlockPos edge = f.deskPos.offset(0, 0, -(range - 14));
                FixtureChunks.force(s.level, s.origin, edge.getX() >> 4, edge.getZ() >> 4, true);
                try {
                    s.level.getChunk(edge.getX() >> 4, edge.getZ() >> 4);
                    s.level.setBlock(edge, BwrBlocks.CONTROL_PANEL_VERTICAL.get().defaultBlockState().setValue(PanelBlock.FACING, FACING), 3);
                    helper.assertTrue(f.link(edge, f.module) == dev.bwr.mod.panel.wiring.AlarmLinkOps.Result.OK, "a panel inside the range is linked");
                } finally {
                    s.level.setBlock(edge, Blocks.AIR.defaultBlockState(), 3);
                    FixtureChunks.force(s.level, s.origin, edge.getX() >> 4, edge.getZ() >> 4, false);
                }
            } finally {
                s.level.setBlock(far, Blocks.AIR.defaultBlockState(), 3);
                FixtureChunks.force(s.level, s.origin, cx, cz, false);
                f.done();
            }
        });
    }
}
