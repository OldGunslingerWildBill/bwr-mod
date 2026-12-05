package dev.bwr.mod.devtest;

import com.mojang.authlib.GameProfile;
import dev.bwr.core.turbine.ShaftDynamics;
import dev.bwr.mod.BwrMod;
import dev.bwr.mod.fuel.BwrDataComponents;
import dev.bwr.mod.panel.PanelBlock;
import dev.bwr.mod.panel.PanelBlockEntity;
import dev.bwr.mod.panel.PanelOps;
import dev.bwr.mod.panel.component.ComponentItem;
import dev.bwr.mod.panel.component.ComponentTypes;
import dev.bwr.mod.panel.component.Footprint;
import dev.bwr.mod.panel.component.OperateAction;
import dev.bwr.mod.panel.component.OutputSink;
import dev.bwr.mod.panel.component.PanelComponent;
import dev.bwr.mod.panel.component.RelayData;
import dev.bwr.mod.panel.component.RelayFace;
import dev.bwr.mod.panel.component.RelayLogic;
import dev.bwr.mod.panel.component.RelayType;
import dev.bwr.mod.panel.net.PanelPayloads;
import dev.bwr.mod.panel.wiring.PanelSampler;
import dev.bwr.mod.panel.wiring.PanelWiring;
import dev.bwr.mod.panel.wiring.PlantSink;
import dev.bwr.mod.panel.wiring.WiringOps;
import dev.bwr.mod.panel.wiring.WiringOps.BindKind;
import dev.bwr.mod.panel.wiring.WiringOps.Result;
import dev.bwr.mod.reactor.ReactorControllerBlockEntity;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.registry.BwrItems;
import dev.bwr.mod.signal.SignalProviders;
import dev.bwr.mod.steam.MainSteamIsolationValveBlock;
import dev.bwr.mod.steam.MainSteamIsolationValveBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * The interlock relay ({@code bwr:interlock_relay}, CONTROL-PANELS.md "Interlock relay"): it trips on a plant signal and fires
 * its command once, a delay holds it off, a trip seals in and a reset works only once the condition has cleared, a bypass
 * holds it off, K of N voting, relays feeding relays (one out of two taken twice, on the real reactor's scram channel
 * commands), a turbine overspeed closing real MSIVs, and nothing firing when the world loads or an input is re-read.
 * Namespace {@code bwrrelay}.
 *
 * <p>Every test builds at its own far-away fixture and releases it in every outcome (the same fixture shape as
 * {@code PanelWiringTests}).
 */
@GameTestHolder("bwrrelay")
@PrefixGameTestTemplate(false)
public final class RelayTests {
    private RelayTests() {
    }

    private static final Direction FACING = Direction.NORTH;

    /** A sink that only counts how often the relay fired it (a real device can only show the end result). */
    static final class Count implements OutputSink {
        /** How many times a non-zero value reached it (a trip); a reset's 0 is counted apart, as a momentary sink ignores it. */
        int fired;
        int zeros;
        double last = Double.NaN;

        @Override
        public String kind() {
            return "test_count";
        }

        @Override
        public void save(CompoundTag tag) {
        }

        @Override
        public void fire(FireContext context, double value) {
            if (value != 0.0) {
                fired++;
            } else {
                zeros++;
            }
            last = value;
        }
    }

    // ---- fixture

    private static final class Stage {
        final GameTestHelper helper;
        final ServerLevel level;
        final BlockPos origin;
        final FakePlayer player;
        final int slot;
        final List<Runnable> steps = new ArrayList<>();
        final List<Integer> delays = new ArrayList<>();
        boolean released;

        private Stage(GameTestHelper helper, int slot, BlockPos origin) {
            this.helper = helper;
            this.level = helper.getLevel();
            this.slot = slot;
            this.origin = origin;
            hold(true);
            player = FakePlayerFactory.get(level, new GameProfile(
                    UUID.nameUUIDFromBytes(("relay-test-" + slot).getBytes(java.nio.charset.StandardCharsets.UTF_8)), "relay-" + slot));
        }

        static void run(GameTestHelper helper, int slot, Consumer<Stage> body) {
            run(helper, slot, new BlockPos(131_000 + slot * 64, 110, 131_000), body);
        }

        static void run(GameTestHelper helper, int slot, BlockPos origin, Consumer<Stage> body) {
            Stage s = new Stage(helper, slot, origin);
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
                s.next();
            });
        }

        void then(int delay, Runnable step) {
            delays.add(delay);
            steps.add(step);
        }

        private void next() {
            if (steps.isEmpty()) {
                release();
                helper.succeed();
                return;
            }
            int delay = delays.remove(0);
            Runnable step = steps.remove(0);
            helper.runAfterDelay(delay, () -> {
                try {
                    step.run();
                } catch (RuntimeException | Error e) {
                    release();
                    throw e;
                }
                next();
            });
        }

        void hold(boolean force) {
            for (int x = (origin.getX() - 40) >> 4; x <= (origin.getX() + 40) >> 4; x++) {
                for (int z = (origin.getZ() - 16) >> 4; z <= (origin.getZ() + 16) >> 4; z++) {
                    FixtureChunks.force(level, origin, x, z, force);
                    if (force) {
                        level.getChunk(x, z);
                    }
                }
            }
        }

        void clear() {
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
            for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, new AABB(origin).inflate(24, 12, 12))) {
                item.discard();
            }
        }

        void release() {
            if (released) {
                return;
            }
            released = true;
            clear();
            hold(false);
        }

        BlockPos at(int column) {
            return origin.relative(FACING.getCounterClockWise(), column);
        }

        void wall(int columns) {
            for (int c = 0; c < columns; c++) {
                level.setBlock(at(c), BwrBlocks.CONTROL_PANEL_VERTICAL.get().defaultBlockState().setValue(PanelBlock.FACING, FACING), 3);
            }
        }

        PanelBlockEntity be(int column) {
            return (PanelBlockEntity) level.getBlockEntity(at(column));
        }

        PanelComponent relay(int column) {
            PanelComponent placed = PanelOps.placeDirect(level, at(column), 0, 0, ComponentTypes.INTERLOCK_RELAY, Footprint.of(16, 12));
            helper.assertTrue(placed != null, "the relay did not fit in column " + column);
            return placed;
        }

        void linker(BlockPos device) {
            ItemStack stack = new ItemStack(BwrItems.PANEL_LINKER.get());
            if (device != null) {
                stack.set(BwrDataComponents.LINKED_DEVICE.get(), GlobalPos.of(level.dimension(), device));
            }
            player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        }

        void configure(PanelBlockEntity block, PanelComponent component, CompoundTag config) {
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(BwrItems.PANEL_WRENCH.get()));
            CompoundTag edit = new CompoundTag();
            edit.put("Config", config);
            helper.assertTrue(PanelOps.configure(player, block.getBlockPos(), component.id(), edit), "configure refused");
        }

        /** Binds input {@code port} to a constant-like CC value; {@link #cc} then sets it. */
        void bindCc(PanelBlockEntity block, PanelComponent component, int port) {
            linker(null);
            helper.assertTrue(bind(block, component, false, port, BindKind.CC, null, null) == Result.OK, "CC bind refused");
        }

        Result bind(PanelBlockEntity block, PanelComponent component, boolean output, int port, BindKind kind, BlockPos device, String key) {
            linker(device);
            return WiringOps.bind(player, new PanelPayloads.Bind(block.getBlockPos(), component.id(), output, port, kind.ordinal(),
                    device == null ? BlockPos.ZERO : device, key == null ? "" : key, BlockPos.ZERO, 0, 0, 1.0));
        }

        Result bindSink(PanelBlockEntity block, PanelComponent component, int port, BlockPos device, String key, double fixed) {
            linker(device);
            return WiringOps.bind(player, new PanelPayloads.Bind(block.getBlockPos(), component.id(), true, port,
                    BindKind.PLANT.ordinal(), device, key, BlockPos.ZERO, 0, 0, 1.0, PlantSink.Mode.MOMENTARY.ordinal(), fixed));
        }

        void bindComponent(PanelBlockEntity block, PanelComponent component, int port, PanelBlockEntity refBlock, PanelComponent ref, int refOutput) {
            linker(null);
            helper.assertTrue(WiringOps.bind(player, new PanelPayloads.Bind(block.getBlockPos(), component.id(), false, port,
                    BindKind.COMPONENT.ordinal(), BlockPos.ZERO, "", refBlock.getBlockPos(), ref.id(), refOutput, 1.0)) == Result.OK,
                    "component bind refused");
        }

        void cc(PanelBlockEntity block, PanelComponent component, int port, double value) {
            helper.assertTrue(PanelWiring.setCc(block, component, port, value), "CC set refused on port " + port);
        }

        boolean press(PanelBlockEntity block, PanelComponent relay, int button) {
            return PanelOps.operate(player, block.getBlockPos(), relay.id(), OperateAction.PRESS, button);
        }

        MainSteamIsolationValveBlockEntity msiv(BlockPos root, boolean open) {
            var block = BwrBlocks.MSIV.get();
            var state = block.placementState().setValue(MainSteamIsolationValveBlock.FACING, Direction.NORTH);
            level.setBlock(root, state, 3);
            block.setPlacedBy(level, root, state, null, new ItemStack(block));
            var valve = (MainSteamIsolationValveBlockEntity) level.getBlockEntity(root);
            valve.energy().receiveEnergy(20_000, false);
            valve.setDemandOpen(open);
            valve.tickValve(5);
            return valve;
        }
    }

    private static int sampleWait() {
        return dev.bwr.mod.panel.PanelConfig.sampleTicks() + 3;
    }

    private static void check(GameTestHelper helper, boolean condition, String message) {
        helper.assertTrue(condition, message);
    }

    private static CompoundTag config(Object... pairs) {
        CompoundTag tag = new CompoundTag();
        for (int i = 0; i < pairs.length; i += 2) {
            String key = (String) pairs[i];
            Object value = pairs[i + 1];
            if (value instanceof Double d) {
                tag.putDouble(key, d);
            } else if (value instanceof Integer n) {
                tag.putInt(key, n);
            } else if (value instanceof Boolean b) {
                tag.putBoolean(key, b);
            } else {
                tag.putString(key, (String) value);
            }
        }
        return tag;
    }

    private static boolean tripped(PanelComponent relay) {
        return ((RelayData) relay.data()).logic.isTripped();
    }

    // ---- registration

    @GameTest(template = "empty")
    public static void relayIsRegisteredWithItsPortsAndItsItemPlacesIt(GameTestHelper helper) {
        var type = ComponentTypes.INTERLOCK_RELAY;
        check(helper, ComponentTypes.get(type.id()) == type && type.id().getPath().equals("interlock_relay"), "registered as interlock_relay");
        check(helper, BwrItems.INTERLOCK_RELAY.get() instanceof ComponentItem item && item.type() == type, "its item places it");
        var inputs = type.inputPorts(type.createData());
        var outputs = type.outputPorts(type.createData());
        check(helper, inputs.size() == 6 && inputs.get(4).key().equals("reset") && inputs.get(5).key().equals("bypass")
                && inputs.get(0).key().equals("trip1") && inputs.get(3).key().equals("trip4"), "four trip inputs, reset and bypass");
        check(helper, outputs.size() == 5 && outputs.get(0).key().equals("state") && outputs.get(1).key().equals("tripped1")
                && outputs.get(4).key().equals("tripped4"), "the state and one first-out output per channel");
        check(helper, type.isInteractive() && !type.holdable(), "the face buttons are clicked, not held");
        var probe = new PanelComponent(1, type, 0, 0, Footprint.of(16, 12), "RLY-1");
        check(helper, type.clickValue(probe, 2, 11) == RelayFace.RESET && type.clickValue(probe, 13, 11) == RelayFace.TEST
                && type.clickValue(probe, 8, 3) < 0, "the lower left of the face is RESET, the lower right TEST, the rest nothing");
        // The defaults mean nothing: one channel, above 0, nothing wired.
        var data = (RelayData) type.createData();
        check(helper, data.logic.channels == 1 && data.logic.required == 1 && !data.logic.autoReset && data.logic.setpoint[0] == 0.0
                && data.logic.delaySeconds[0] == 0.0 && !data.logic.isTripped(), "a new relay has no setpoint of its own and is not tripped");
        helper.succeed();
    }

    // ---- the pure state machine

    @GameTest(template = "empty")
    public static void logicConditionsDeadbandAndNoSignal(GameTestHelper helper) {
        check(helper, RelayLogic.compare("above", 5, 4, 0, false) && !RelayLogic.compare("above", 4, 4, 0, false), "above is strict");
        check(helper, RelayLogic.compare("above", 3, 4, 2, true) && !RelayLogic.compare("above", 1.9, 4, 2, true),
                "once above, it clears only below setpoint minus the deadband");
        check(helper, !RelayLogic.compare("above", 3, 4, 2, false), "the deadband does not delay the trip");
        check(helper, RelayLogic.compare("below", 3, 4, 0, false) && !RelayLogic.compare("below", 4, 4, 0, false), "below is strict");
        check(helper, RelayLogic.compare("below", 5, 4, 2, true) && !RelayLogic.compare("below", 6.1, 4, 2, true),
                "once below, it clears only above setpoint plus the deadband");
        check(helper, RelayLogic.compare("true", 1, 0, 0, false) && !RelayLogic.compare("true", 0, 0, 0, false)
                && RelayLogic.compare("false", 0, 0, 0, false) && !RelayLogic.compare("false", 1, 0, 0, false), "true and false");
        check(helper, !RelayLogic.compare("above", Double.NaN, 4, 0, false) && !RelayLogic.compare("false", Double.NaN, 0, 0, false)
                && !RelayLogic.compare("below", Double.NaN, 4, 0, true), "no signal is never a condition");
        helper.succeed();
    }

    // ---- trip on a plant signal, fire once

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void tripsOnAPlantSignalCrossingTheSetpointAndFiresItsCommandOnce(GameTestHelper helper) {
        Stage.run(helper, 0, s -> {
            s.wall(1);
            PanelBlockEntity block = s.be(0);
            PanelComponent relay = s.relay(0);
            BlockPos sensorPos = s.origin.offset(-12, -8, 0);
            BlockPos targetPos = s.origin.offset(-12, -8, 6);
            var sensor = s.msiv(sensorPos, false);
            var target = s.msiv(targetPos, true);
            Count count = new Count();
            relay.addSink(RelayType.STATE_OUTPUT, count);
            s.configure(block, relay, config("C1Mode", "above", "C1Setpoint", 0.5));
            // the devices have had a few ticks to settle before the relay is wired to them
            s.then(4, () -> {
                check(helper, s.bind(block, relay, false, 0, BindKind.PLANT, sensorPos, "position") == Result.OK, "valve position bound to channel 1");
                check(helper, s.bindSink(block, relay, RelayType.STATE_OUTPUT, targetPos, "open", 0.0) == Result.OK, "momentary open = 0 bound to the state");
                check(helper, PanelSampler.isTracked(block), "a relay with a plant input is sampled");
                check(helper, relay.input(0) == 0.0 && !((RelayData) relay.data()).logic.condition(0),
                        "bound at once, the closed valve reads 0: " + relay.input(0) + " position " + sensor.getPosition());
                check(helper, !tripped(relay) && count.fired == 0 && target.isDemandOpen(), "wiring it did nothing");
                sensor.setDemandOpen(true);
                for (int i = 0; i < 100; i++) {
                    sensor.tickValve(.05); // opens the sensor valve: its position crosses 0.5 on the way to 1
                }
            });
            s.then(sampleWait(), () -> {
                check(helper, sensor.getPosition() > 0.5, "the sensor valve is open: " + sensor.getPosition());
                check(helper, tripped(relay), "the relay tripped when the signal crossed the setpoint: input " + relay.input(0) + " condition "
                        + ((RelayData) relay.data()).logic.condition(0) + " blocked " + ((RelayData) relay.data()).logic.blocked(0)
                        + " tracked " + PanelSampler.isTracked(block));
                check(helper, relay.output(RelayType.STATE_OUTPUT) == 1.0 && relay.output(1) == 1.0 && relay.output(2) == 0.0,
                        "state 1 and the first-out of channel 1 only");
                check(helper, count.fired == 1 && count.last == 1.0, "the state sink fired exactly once: " + count.fired);
                check(helper, !target.isDemandOpen(), "the momentary command closed the target valve");
                target.setDemandOpen(true);
            });
            s.then(sampleWait(), () -> {
                check(helper, count.fired == 1 && target.isDemandOpen(), "the signal staying above does not fire again, the relay sealed in");
                sensor.setDemandOpen(false);
                for (int i = 0; i < 150; i++) {
                    sensor.tickValve(.05);
                }
            });
            s.then(sampleWait(), () -> {
                check(helper, sensor.getPosition() < 0.5 && tripped(relay), "the signal fell back and the relay is still tripped");
                check(helper, count.fired == 1 && target.isDemandOpen(), "nothing fired on the way back");
            });
        });
    }

    // ---- time delay

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void theTimeDelayHoldsItOffAndOnlyAnUnbrokenConditionTrips(GameTestHelper helper) {
        Stage.run(helper, 1, s -> {
            s.wall(1);
            PanelBlockEntity block = s.be(0);
            PanelComponent relay = s.relay(0);
            Count count = new Count();
            relay.addSink(RelayType.STATE_OUTPUT, count);
            s.configure(block, relay, config("C1Setpoint", 0.5, "C1Delay", 1.0));
            s.bindCc(block, relay, 0);
            s.cc(block, relay, 0, 1.0);
            s.then(10, () -> {
                check(helper, !tripped(relay) && count.fired == 0, "half way through the 1 s delay: not tripped");
                s.cc(block, relay, 0, 0.0); // a break restarts the delay
            });
            s.then(30, () -> {
                check(helper, !tripped(relay), "the condition broke before the delay ran out: no trip, however long we wait");
                s.cc(block, relay, 0, 1.0);
            });
            s.then(14, () -> check(helper, !tripped(relay), "14 ticks into a fresh delay: not yet"));
            s.then(12, () -> {
                check(helper, tripped(relay) && count.fired == 1, "the delay ran out with the condition held: tripped once");
            });
        });
    }

    // ---- seal-in and reset

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void sealInHoldsAndResetOnlyWorksOnceTheConditionHasCleared(GameTestHelper helper) {
        Stage.run(helper, 2, s -> {
            s.wall(1);
            PanelBlockEntity block = s.be(0);
            PanelComponent relay = s.relay(0);
            Count count = new Count();
            relay.addSink(RelayType.STATE_OUTPUT, count);
            s.configure(block, relay, config("C1Setpoint", 0.5));
            s.bindCc(block, relay, 0);
            s.bindCc(block, relay, RelayType.RESET_INPUT);
            s.cc(block, relay, 0, 1.0);
            check(helper, tripped(relay) && count.fired == 1, "tripped");
            // The face button while the condition is still there.
            check(helper, s.press(block, relay, RelayFace.RESET), "the press was handled");
            check(helper, tripped(relay) && relay.output(0) == 1.0, "RESET refused while the condition holds");
            // The wired reset input, rising edge, still refused.
            s.cc(block, relay, RelayType.RESET_INPUT, 1.0);
            check(helper, tripped(relay), "a reset pulse while the condition holds does nothing");
            s.cc(block, relay, RelayType.RESET_INPUT, 0.0);
            // The condition clears: the relay is still tripped (seal-in).
            s.cc(block, relay, 0, 0.0);
            check(helper, tripped(relay) && relay.output(0) == 1.0, "the condition cleared and the relay stays sealed in");
            // Auto-reset is off by default.
            check(helper, !((RelayData) relay.data()).logic.autoReset, "auto reset is off by default");
            // A reset pulse now works, once per edge.
            s.cc(block, relay, RelayType.RESET_INPUT, 1.0);
            check(helper, !tripped(relay) && relay.output(0) == 0.0 && relay.output(1) == 0.0, "the reset input reset it");
            check(helper, count.fired == 1 && count.zeros == 1, "a reset is not a trip: the sink saw a 0 and no second trip");
            s.cc(block, relay, RelayType.RESET_INPUT, 0.0);
            // And again with the face button.
            s.cc(block, relay, 0, 1.0);
            check(helper, tripped(relay) && count.fired == 2, "it trips again");
            s.cc(block, relay, 0, 0.0);
            check(helper, s.press(block, relay, RelayFace.RESET) && !tripped(relay), "the face button resets once it has cleared");
            // Auto-reset, when the player switches it on.
            s.configure(block, relay, config("AutoReset", true));
            s.cc(block, relay, 0, 1.0);
            check(helper, tripped(relay), "tripped with auto reset on");
            s.cc(block, relay, 0, 0.0);
            check(helper, !tripped(relay), "auto reset reset it once the condition cleared");
        });
    }

    // ---- bypass and test

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void aBypassPreventsATripAndTheTestButtonTripsForChecking(GameTestHelper helper) {
        Stage.run(helper, 3, s -> {
            s.wall(1);
            PanelBlockEntity block = s.be(0);
            PanelComponent relay = s.relay(0);
            Count count = new Count();
            relay.addSink(RelayType.STATE_OUTPUT, count);
            s.configure(block, relay, config("C1Setpoint", 0.5));
            s.bindCc(block, relay, 0);
            s.bindCc(block, relay, RelayType.BYPASS_INPUT);
            s.cc(block, relay, RelayType.BYPASS_INPUT, 1.0);
            s.cc(block, relay, 0, 1.0);
            check(helper, !tripped(relay) && count.fired == 0, "bypassed: the condition does not trip it");
            check(helper, ((RelayData) relay.data()).logic.isBypassed(), "the relay knows it is bypassed (the face shows BYPASSED)");
            check(helper, s.press(block, relay, RelayFace.TEST) && !tripped(relay), "the test button does not trip a bypassed relay");
            // Lifting the bypass with the condition still there trips it, live, once.
            s.cc(block, relay, RelayType.BYPASS_INPUT, 0.0);
            check(helper, tripped(relay) && count.fired == 1, "the bypass was lifted with the condition present: tripped once");
            s.cc(block, relay, RelayType.BYPASS_INPUT, 1.0);
            check(helper, tripped(relay), "a bypass does not undo a trip that is already in");
            s.cc(block, relay, 0, 0.0);
            check(helper, s.press(block, relay, RelayFace.RESET) && !tripped(relay), "it can be reset under bypass once the condition has cleared");
            // TEST, not bypassed.
            s.cc(block, relay, RelayType.BYPASS_INPUT, 0.0);
            check(helper, s.press(block, relay, RelayFace.TEST) && tripped(relay) && count.fired == 2 && relay.output(1) == 0.0,
                    "the test button trips it and fires the sink, with no channel's first-out lit");
            check(helper, s.press(block, relay, RelayFace.RESET) && !tripped(relay), "and it resets");
        });
    }

    // ---- voting

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void twoOfThreeNeedsTwoChannelsAndRemembersWhichTrippedFirst(GameTestHelper helper) {
        Stage.run(helper, 4, s -> {
            s.wall(1);
            PanelBlockEntity block = s.be(0);
            PanelComponent relay = s.relay(0);
            s.configure(block, relay, config("Channels", 3, "Required", 2, "C1Setpoint", 0.5, "C2Setpoint", 0.5, "C3Setpoint", 0.5));
            for (int i = 0; i < 3; i++) {
                s.bindCc(block, relay, i);
            }
            Count count = new Count();
            relay.addSink(RelayType.STATE_OUTPUT, count);
            s.cc(block, relay, 0, 1.0);
            check(helper, !tripped(relay), "one of three is not enough for 2 of 3");
            s.cc(block, relay, 2, 1.0);
            check(helper, tripped(relay) && count.fired == 1, "channels 1 and 3 trip it");
            check(helper, relay.output(1) == 1.0 && relay.output(2) == 0.0 && relay.output(3) == 1.0 && relay.output(4) == 0.0,
                    "first-out lamps 1 and 3");
            s.cc(block, relay, 1, 1.0);
            check(helper, relay.output(2) == 1.0 && count.fired == 1, "a channel that comes in later lights its lamp; the state does not fire again");
            // all clear, reset, then AND (3 of 3) and OR (1 of 3)
            for (int i = 0; i < 3; i++) {
                s.cc(block, relay, i, 0.0);
            }
            check(helper, s.press(block, relay, RelayFace.RESET) && !tripped(relay) && relay.output(1) == 0.0 && relay.output(3) == 0.0,
                    "reset clears the state and every first-out lamp");
            s.configure(block, relay, config("Required", 3));
            s.cc(block, relay, 0, 1.0);
            s.cc(block, relay, 1, 1.0);
            check(helper, !tripped(relay), "AND: two of three do not trip");
            s.cc(block, relay, 2, 1.0);
            check(helper, tripped(relay), "AND: all three trip");
            for (int i = 0; i < 3; i++) {
                s.cc(block, relay, i, 0.0);
            }
            s.press(block, relay, RelayFace.RESET);
            s.configure(block, relay, config("Required", 1));
            s.cc(block, relay, 1, 1.0);
            check(helper, tripped(relay) && relay.output(2) == 1.0, "OR: any one channel trips");
            // K can never exceed N: Required 4 with 3 channels in use means 3.
            for (int i = 0; i < 3; i++) {
                s.cc(block, relay, i, 0.0);
            }
            s.press(block, relay, RelayFace.RESET);
            s.configure(block, relay, config("Required", 4));
            for (int i = 0; i < 3; i++) {
                s.cc(block, relay, i, 1.0);
            }
            check(helper, tripped(relay), "K above N counts as N");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void aDeadbandKeepsTheConditionUntilTheSignalIsWellClear(GameTestHelper helper) {
        Stage.run(helper, 5, s -> {
            s.wall(1);
            PanelBlockEntity block = s.be(0);
            PanelComponent relay = s.relay(0);
            s.configure(block, relay, config("C1Setpoint", 10.0, "C1Deadband", 2.0));
            s.bindCc(block, relay, 0);
            s.cc(block, relay, 0, 11.0);
            check(helper, tripped(relay), "11 is above 10");
            s.cc(block, relay, 0, 9.0);
            check(helper, s.press(block, relay, RelayFace.RESET) && tripped(relay), "9 is inside the deadband: the condition still holds, reset refused");
            s.cc(block, relay, 0, 7.5);
            check(helper, s.press(block, relay, RelayFace.RESET) && !tripped(relay), "7.5 is below setpoint minus deadband: cleared, reset works");
        });
    }

    // ---- relays feeding relays: one out of two taken twice on the real reactor

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void chainedRelaysBuildOneOutOfTwoTakenTwiceAndScramOnlyOnBothChannels(GameTestHelper helper) {
        BlockPos reactorMin = new BlockPos(140_000, 190, 140_000);
        Stage.run(helper, 6, new BlockPos(140_000 - 40, 196, 140_000), s -> {
            ReactorControllerBlockEntity reactor;
            try {
                reactor = CompactCoreRegressionTests.build(s.level, reactorMin, 5, 5, 8, false);
            } catch (Exception e) {
                throw new AssertionError("could not build the reactor fixture: " + e);
            }
            check(helper, reactor.isFormed() && reactor.core() != null, "the fixture reactor formed");
            reactor.resetScram();
            BlockPos reactorPos = reactor.getBlockPos();
            s.wall(5);
            // Sensor relays (two per channel), a trip system relay for A and one for B, each driving its scram channel.
            PanelBlockEntity b0 = s.be(0), b1 = s.be(1), b2 = s.be(2), b3 = s.be(3), b4 = s.be(4);
            PanelComponent sa1 = s.relay(0), sa2 = s.relay(1), sb1 = s.relay(2), sb2 = s.relay(3);
            PanelComponent tripA = PanelOps.placeDirect(s.level, s.at(4), 0, 0, ComponentTypes.INTERLOCK_RELAY, Footprint.of(8, 6));
            PanelComponent tripB = PanelOps.placeDirect(s.level, s.at(4), 8, 0, ComponentTypes.INTERLOCK_RELAY, Footprint.of(8, 6));
            check(helper, tripA != null && tripB != null, "the trip system relays fit");
            for (PanelComponent sensor : new PanelComponent[] {sa1, sa2, sb1, sb2}) {
                PanelBlockEntity owner = sensor == sa1 ? b0 : sensor == sa2 ? b1 : sensor == sb1 ? b2 : b3;
                s.configure(owner, sensor, config("C1Setpoint", 0.5));
                s.bindCc(owner, sensor, 0);
            }
            // trip system A: any of its two sensor relays (OR); B likewise
            s.configure(b4, tripA, config("Channels", 2, "Required", 1, "C1Mode", "true", "C2Mode", "true"));
            s.configure(b4, tripB, config("Channels", 2, "Required", 1, "C1Mode", "true", "C2Mode", "true"));
            s.bindComponent(b4, tripA, 0, b0, sa1, RelayType.STATE_OUTPUT);
            s.bindComponent(b4, tripA, 1, b1, sa2, RelayType.STATE_OUTPUT);
            s.bindComponent(b4, tripB, 0, b2, sb1, RelayType.STATE_OUTPUT);
            s.bindComponent(b4, tripB, 1, b3, sb2, RelayType.STATE_OUTPUT);
            check(helper, s.bindSink(b4, tripA, RelayType.STATE_OUTPUT, reactorPos, "scram_channel_a", 1.0) == Result.OK
                    && s.bindSink(b4, tripB, RelayType.STATE_OUTPUT, reactorPos, "scram_channel_b", 1.0) == Result.OK,
                    "each trip system relay drives its scram channel command");
            var provider = SignalProviders.at(s.level, reactorPos);
            check(helper, provider != null && provider.commands().stream().anyMatch(c -> c.key().equals("scram_channel_a"))
                    && provider.signals().stream().anyMatch(c -> c.key().equals("scram_channel_b")), "the reactor offers the channel commands and signals");
            check(helper, !reactor.manualScramChannelTripped(0) && !reactor.manualScramChannelTripped(1) && !reactor.core().isScramActive(),
                    "wiring did nothing");

            s.cc(b0, sa1, 0, 1.0); // one channel A sensor: half a scram
            check(helper, tripped(sa1) && tripped(tripA) && !tripped(tripB), "sensor 1 tripped trip system A only");
            check(helper, reactor.manualScramChannelTripped(ReactorControllerBlockEntity.SCRAM_CHANNEL_A)
                    && !reactor.manualScramChannelTripped(ReactorControllerBlockEntity.SCRAM_CHANNEL_B), "scram channel A is tripped, B is not");
            check(helper, !reactor.core().isScramActive(), "half a scram: the reactor has not scrammed");
            s.cc(b0, sa1, 0, 1.0);
            s.cc(b1, sa2, 0, 1.0); // the other channel A sensor too: still only channel A
            check(helper, !reactor.manualScramChannelTripped(1) && !reactor.core().isScramActive(), "two channel A sensors are still a half scram");
            s.cc(b3, sb2, 0, 1.0); // a channel B sensor: full scram
            check(helper, tripped(tripB) && reactor.manualScramChannelTripped(1), "a channel B sensor trips trip system B and scram channel B");
            check(helper, reactor.core().isScramActive(), "channels A and B together scram the reactor");
            // Reset: sensors clear, relays reset (their own reset), and the reactor's own reset clears the channels.
            s.cc(b0, sa1, 0, 0.0);
            s.cc(b1, sa2, 0, 0.0);
            s.cc(b3, sb2, 0, 0.0);
            check(helper, tripped(tripA) && tripped(tripB), "the relays stay sealed in until reset");
            for (var pair : new Object[][] {{b0, sa1}, {b1, sa2}, {b3, sb2}, {b4, tripA}, {b4, tripB}}) {
                check(helper, s.press((PanelBlockEntity) pair[0], (PanelComponent) pair[1], RelayFace.RESET), "reset pressed");
            }
            check(helper, !tripped(sa1) && !tripped(sa2) && !tripped(sb2) && !tripped(tripA) && !tripped(tripB), "every relay reset");
            check(helper, reactor.core().isScramActive(), "the reactor's scram is the reactor's: it stays until its own reset");
            check(helper, provider.command("reset_scram", 1) && !reactor.manualScramChannelTripped(0) && !reactor.manualScramChannelTripped(1)
                    && !reactor.core().isScramActive(), "the reactor's reset_scram clears both channels and the scram");
        });
    }

    // ---- a real turbine overspeed closing real MSIVs

    @GameTest(template = "empty", timeoutTicks = 500)
    public static void turbineOverspeedClosesTheMsivsEndToEnd(GameTestHelper helper) {
        BlockPos genRoot = new BlockPos(150_000, 245, 150_000);
        Stage.run(helper, 7, new BlockPos(150_000, 250, 150_000 + 30), s -> {
            s.wall(1);
            PanelBlockEntity block = s.be(0);
            PanelComponent relay = s.relay(0);
            // clear and place a real generator (the same placement the power module checks use)
            for (BlockPos p : BlockPos.betweenClosed(genRoot.offset(-4, -4, -4), genRoot.offset(12, 8, 8))) {
                s.level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
            }
            var gen = PowerModuleRuntimeCheck.place(s.level, BwrBlocks.NUCLEAR_GENERATOR.get(), genRoot, Direction.EAST);
            BlockPos msivA = s.origin.offset(-8, -8, -2);
            BlockPos msivB = s.origin.offset(-14, -8, -2);
            var valveA = s.msiv(msivA, true);
            var valveB = s.msiv(msivB, true);
            double setpoint = 110.0; // percent of rated speed: the player's number, the relay has none
            s.configure(block, relay, config("C1Mode", "above", "C1Setpoint", setpoint, "C1Name", "OSPD", "Legend", "TURBINE"));
            check(helper, s.bind(block, relay, false, 0, BindKind.PLANT, gen.getBlockPos(), "speed_percent") == Result.OK, "the generator's speed bound");
            check(helper, s.bindSink(block, relay, RelayType.STATE_OUTPUT, msivA, "open", 0.0) == Result.OK
                    && s.bindSink(block, relay, RelayType.STATE_OUTPUT, msivB, "open", 0.0) == Result.OK, "both MSIVs' open command, momentary 0, on the state");
            gen.rpm = ShaftDynamics.RATED_RPM; // at rated speed: nothing
            s.then(sampleWait() + 2, () -> {
                check(helper, !tripped(relay) && valveA.isDemandOpen() && valveB.isDemandOpen(), "at rated speed the MSIVs stay open");
                gen.rpm = ShaftDynamics.RATED_RPM * 1.2;
            });
            s.then(sampleWait() + 2, () -> {
                check(helper, tripped(relay), "120 percent speed tripped the relay: " + gen.speedPercent());
                check(helper, !valveA.isDemandOpen() && !valveB.isDemandOpen(), "both MSIVs were told to close");
                valveA.setDemandOpen(true);
                gen.rpm = ShaftDynamics.RATED_RPM * 1.3;
            });
            s.then(sampleWait() + 2, () -> check(helper, tripped(relay) && valveA.isDemandOpen(),
                    "still above: sealed in, and it does not command again"));
        });
    }

    // ---- no fire on load, resample or rebind; saves

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void nothingFiresWhenAnInputIsBoundReReadOrEdited(GameTestHelper helper) {
        Stage.run(helper, 8, s -> {
            s.wall(1);
            PanelBlockEntity block = s.be(0);
            PanelComponent relay = s.relay(0);
            BlockPos sensorPos = s.origin.offset(-12, -8, 0);
            var sensor = s.msiv(sensorPos, true); // demand_open reads 1 from the start
            Count count = new Count();
            relay.addSink(RelayType.STATE_OUTPUT, count);
            s.configure(block, relay, config("C1Mode", "true"));
            check(helper, s.bind(block, relay, false, 0, BindKind.PLANT, sensorPos, "demand_open") == Result.OK, "bound to a signal that is already true");
            check(helper, relay.input(0) == 1.0, "the relay reads 1");
            check(helper, !tripped(relay) && count.fired == 0, "binding to a signal that is already in its condition fires nothing");
            s.configure(block, relay, config("Legend", "RE-READ"));
            block.resample(relay, true);
            check(helper, !tripped(relay) && count.fired == 0, "editing a setting and re-reading the inputs fire nothing");
            s.then(sampleWait() * 2, () -> check(helper, !tripped(relay) && count.fired == 0,
                    "the sampler running over a condition that was already there does not trip it either"));
            s.then(1, () -> sensor.setDemandOpen(false));
            s.then(sampleWait(), () -> {
                check(helper, !tripped(relay), "the condition cleared");
                sensor.setDemandOpen(true);
            });
            s.then(sampleWait(), () -> check(helper, tripped(relay) && count.fired == 1,
                    "once it has cleared, a fresh crossing trips it live, once"));
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void settingsAndTheLatchedStateSurviveSaveAndLoad(GameTestHelper helper) {
        Stage.run(helper, 9, s -> {
            s.wall(1);
            PanelBlockEntity block = s.be(0);
            PanelComponent relay = s.relay(0);
            s.configure(block, relay, config("Legend", "RPS A", "Channels", 3, "Required", 2, "AutoReset", true,
                    "C1Name", "PRESS", "C1Mode", "below", "C1Setpoint", -12.5, "C1Deadband", 1.5, "C1Delay", 2.5,
                    "C2Mode", "false", "C3Name", "FLUX", "C3Setpoint", 118.0));
            s.bindCc(block, relay, 0);
            s.bindCc(block, relay, 1);
            CompoundTag clean = relay.data().toTag();
            check(helper, !clean.contains("Tripped") && !clean.contains("FirstOut") && !clean.contains("ByTest"),
                    "an untripped relay saves no state keys");
            s.configure(block, relay, config("AutoReset", false));
            s.cc(block, relay, 0, -20.0);
            s.cc(block, relay, 1, 0.0);
            check(helper, !tripped(relay), "2 of 3 needs two channels");
            // channel 2 is in 'false' mode with no delay: its input 0 is a condition; channel 1 (below -12.5, 2.5 s delay) is the other
            helper.assertTrue(((RelayData) relay.data()).logic.condition(1), "channel 2 reads 0 as false");
            s.then(sampleWait() + 60, () -> {
                // channel 1 has a 2.5 s delay: after 3 s both channels are active and the relay trips
                check(helper, tripped(relay), "after the delay the two channels trip it");
                CompoundTag saved = block.savePanel(false);
                PanelBlockEntity copy = (PanelBlockEntity) BlockEntity.loadStatic(block.getBlockPos(), block.getBlockState(),
                        block.saveWithFullMetadata(s.level.registryAccess()), s.level.registryAccess());
                copy.setLevel(s.level);
                copy.loadPanel(saved);
                PanelComponent reloaded = copy.component(relay.id());
                RelayData data = (RelayData) reloaded.data();
                check(helper, data.legend.equals("RPS A") && data.logic.channels == 3 && data.logic.required == 2
                        && data.names[0].equals("PRESS") && data.logic.mode[0].equals("below") && data.logic.setpoint[0] == -12.5
                        && data.logic.deadband[0] == 1.5 && data.logic.delaySeconds[0] == 2.5 && data.logic.mode[1].equals("false")
                        && data.names[2].equals("FLUX") && data.logic.setpoint[2] == 118.0 && !data.logic.autoReset, "every setting survived");
                check(helper, data.logic.isTripped() && data.logic.isFirstOut(0) && data.logic.isFirstOut(1) && !data.logic.isFirstOut(2),
                        "the seal-in and the first-out lamps survived");
                check(helper, reloaded.output(RelayType.STATE_OUTPUT) == 1.0 && reloaded.output(1) == 1.0 && reloaded.output(3) == 0.0,
                        "and the outputs show them");
                check(helper, copy.savePanel(false).equals(saved), "the panel save is a fixed point");
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = 500)
    public static void nothingFiresWhenTheChunkReloads(GameTestHelper helper) {
        BlockPos origin = new BlockPos(160_000, 110, 160_000);
        Stage.run(helper, 10, origin, s -> {
            s.wall(2);
            PanelBlockEntity block = s.be(0);
            PanelComponent relay = s.relay(0);
            PanelComponent idle = PanelOps.placeDirect(s.level, s.at(0), 0, 12, ComponentTypes.INTERLOCK_RELAY, Footprint.of(8, 4));
            check(helper, idle != null, "a second relay fits");
            BlockPos valvePos = origin.offset(-4, -8, 0);
            var valve = s.msiv(valvePos, true);
            // A third relay reads a second valve's demand (already true) and drives the first valve: it is not tripped
            // (a condition that is already there when it is wired is blocked), and it must still not trip when the world loads.
            BlockPos watchedPos = origin.offset(-4, -8, 4);
            s.msiv(watchedPos, true);
            PanelComponent watcher = PanelOps.placeDirect(s.level, s.at(0), 8, 12, ComponentTypes.INTERLOCK_RELAY, Footprint.of(8, 4));
            check(helper, watcher != null, "a third relay fits");
            s.configure(block, watcher, config("C1Mode", "true"));
            check(helper, s.bind(block, watcher, false, 0, BindKind.PLANT, watchedPos, "demand_open") == Result.OK
                    && s.bindSink(block, watcher, RelayType.STATE_OUTPUT, valvePos, "open", 0.0) == Result.OK, "the third relay is wired");
            check(helper, !tripped(watcher), "wired to a signal that is already true: not tripped");
            // A fourth relay, bypassed, with its condition present: not tripped, and not blocked (the condition came in live).
            PanelBlockEntity block1 = s.be(1);
            PanelComponent held = s.relay(1);
            s.configure(block1, held, config("C1Setpoint", 0.5));
            s.bindCc(block1, held, 0);
            s.bindCc(block1, held, RelayType.BYPASS_INPUT);
            check(helper, s.bindSink(block1, held, RelayType.STATE_OUTPUT, valvePos, "open", 0.0) == Result.OK, "the bypassed relay drives the valve");
            s.cc(block1, held, RelayType.BYPASS_INPUT, 1.0);
            s.cc(block1, held, 0, 1.0);
            check(helper, !tripped(held) && ((RelayData) held.data()).logic.condition(0), "bypassed with the condition present: not tripped");
            s.configure(block, relay, config("C1Setpoint", 0.5));
            s.bindCc(block, relay, 0);
            s.configure(block, idle, config("C1Setpoint", 0.5));
            s.bindCc(block, idle, 0);
            check(helper, s.bindSink(block, relay, RelayType.STATE_OUTPUT, valvePos, "open", 0.0) == Result.OK
                    && s.bindSink(block, idle, RelayType.STATE_OUTPUT, valvePos, "open", 0.0) == Result.OK, "both relays drive the MSIV");
            s.cc(block, relay, 0, 1.0);
            check(helper, tripped(relay) && !valve.isDemandOpen(), "the first relay tripped and closed the valve");
            valve.setDemandOpen(true); // the player (or something) opens it again
            int cx = origin.getX() >> 4, cz = origin.getZ() >> 4;
            s.then(2, () -> s.hold(false));
            s.then(120, () -> {
                boolean unloaded = !s.level.hasChunk(cx, cz);
                s.hold(true);
                check(helper, unloaded, "the fixture chunk unloaded");
                PanelBlockEntity back = (PanelBlockEntity) s.level.getBlockEntity(s.at(0));
                check(helper, back != null, "the panel is back");
                PanelComponent a = back.component(relay.id());
                PanelComponent b = back.component(idle.id());
                check(helper, tripped(a) && a.output(RelayType.STATE_OUTPUT) == 1.0, "the tripped relay is still tripped after the reload");
                check(helper, !tripped(b) && b.output(RelayType.STATE_OUTPUT) == 0.0, "the other relay is still normal");
                check(helper, !tripped(back.component(watcher.id())), "the relay whose condition was already true at the reload is not tripped");
                PanelBlockEntity back1 = (PanelBlockEntity) s.level.getBlockEntity(s.at(1));
                PanelComponent heldBack = back1.component(held.id());
                check(helper, !tripped(heldBack), "the bypassed relay is still not tripped");
                s.cc(back1, heldBack, RelayType.BYPASS_INPUT, 0.0); // the bypass is lifted with the condition that was there at the load
                var valveBack = (MainSteamIsolationValveBlockEntity) s.level.getBlockEntity(valvePos);
                check(helper, valveBack != null && valveBack.isDemandOpen() && !tripped(heldBack),
                        "loading fired nothing, and a condition that was there at the load does not trip when its bypass is lifted: the MSIV is still open");
            });
            s.then(sampleWait() * 4, () -> {
                PanelBlockEntity back = (PanelBlockEntity) s.level.getBlockEntity(s.at(0));
                var valveBack = (MainSteamIsolationValveBlockEntity) s.level.getBlockEntity(valvePos);
                check(helper, valveBack.isDemandOpen() && tripped(back.component(relay.id())) && !tripped(back.component(watcher.id())),
                        "and nothing fired in the ticks after it either, whichever of the panel and the device loaded first");
                // The relay is alive: once the condition has cleared, a fresh crossing trips it.
                PanelBlockEntity back1 = (PanelBlockEntity) s.level.getBlockEntity(s.at(1));
                PanelComponent heldBack = back1.component(held.id());
                s.cc(back1, heldBack, 0, 0.0);
                s.cc(back1, heldBack, 0, 1.0);
                check(helper, tripped(heldBack) && !valveBack.isDemandOpen(), "after the condition cleared once, the relay trips live and closes the valve");
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void aMachineSignalThatComesBackInItsConditionDoesNotTripUntilItHasCleared(GameTestHelper helper) {
        Stage.run(helper, 13, s -> {
            s.wall(1);
            PanelBlockEntity block = s.be(0);
            PanelComponent relay = s.relay(0);
            BlockPos sensorPos = s.origin.offset(-12, -8, 0);
            s.msiv(sensorPos, false);
            Count count = new Count();
            relay.addSink(RelayType.STATE_OUTPUT, count);
            s.configure(block, relay, config("C1Mode", "true"));
            check(helper, s.bind(block, relay, false, 0, BindKind.PLANT, sensorPos, "demand_open") == Result.OK, "bound to the sensor, which reads 0");
            s.then(sampleWait(), () -> {
                for (int dy = 0; dy <= 2; dy++) {
                    s.level.removeBlock(sensorPos.above(2 - dy), false); // the device goes: the relay reads no signal
                }
            });
            s.then(sampleWait(), () -> {
                check(helper, Double.isNaN(relay.input(0)), "no signal while the device is gone");
                s.msiv(sensorPos, true); // a rebuilt device whose demand is already in the condition
            });
            s.then(sampleWait() * 2, () -> {
                check(helper, relay.input(0) == 1.0, "the signal is back, true");
                check(helper, !tripped(relay) && count.fired == 0, "a signal that appears with its condition already true is not a crossing");
                ((MainSteamIsolationValveBlockEntity) s.level.getBlockEntity(sensorPos)).setDemandOpen(false);
            });
            s.then(sampleWait() * 2, () -> {
                var again = (MainSteamIsolationValveBlockEntity) s.level.getBlockEntity(sensorPos);
                again.setDemandOpen(true);
            });
            s.then(sampleWait() * 2, () -> check(helper, tripped(relay) && count.fired == 1, "once it has cleared, the next crossing trips it"));
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void aRelayWithNoPlantOrRedstoneInputCostsNothing(GameTestHelper helper) {
        Stage.run(helper, 11, s -> {
            s.wall(1);
            PanelBlockEntity block = s.be(0);
            PanelComponent relay = s.relay(0);
            check(helper, !PanelSampler.isTracked(block), "an unwired relay is not sampled");
            s.bindCc(block, relay, 0);
            s.bindCc(block, relay, RelayType.BYPASS_INPUT);
            check(helper, !PanelSampler.isTracked(block), "a relay fed by CC and other components is not sampled either");
            check(helper, s.bind(block, relay, false, 1, BindKind.REDSTONE, null, null) == Result.OK && PanelSampler.isTracked(block),
                    "a redstone input is sampled");
            check(helper, s.bind(block, relay, false, 1, BindKind.NONE, null, null) == Result.OK && !PanelSampler.isTracked(block),
                    "and not once it is unwired");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void theCcCallsReadTheStateAndResetTheRelay(GameTestHelper helper) {
        if (!BwrMod.isComputerCraftPresent()) {
            helper.succeed();
            return;
        }
        Stage.run(helper, 12, s -> {
            s.wall(1);
            PanelBlockEntity block = s.be(0);
            PanelComponent relay = s.relay(0);
            s.configure(block, relay, config("Channels", 2, "Required", 2, "C1Setpoint", 4.0, "C2Mode", "below", "C2Setpoint", 9.0, "C2Delay", 0.0));
            s.bindCc(block, relay, 0);
            s.bindCc(block, relay, 1);
            RelayCcChecks.run(helper, block, relay, (port, value) -> s.cc(block, relay, port, value));
        });
    }

    // ---- linking fix round: channels in use, reset under bypass, live status, refused wired reset

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void aChannelWiredAboveChannelsInUseRaisesTheCountAndTheWarningShowsOnlyWhenOutside(GameTestHelper helper) {
        Stage.run(helper, 40, s -> {
            s.wall(1);
            PanelBlockEntity block = s.be(0);
            PanelComponent relay = s.relay(0);
            RelayData data = (RelayData) relay.data();
            check(helper, data.logic.channels == 1, "a new relay uses one channel");
            s.bindCc(block, relay, 1);
            check(helper, data.logic.channels == 2, "wiring channel 2 raises Channels in use to cover it");
            check(helper, !data.wiredOutsideCount(1) && !data.anyWiredOutsideCount(), "and nothing is outside the count");
            s.configure(block, relay, config("Channels", 1));
            check(helper, data.logic.channels == 1, "the setting can still be lowered afterwards");
            check(helper, data.wiredOutsideCount(1) && data.anyWiredOutsideCount(), "a wired channel outside the count is flagged for the face");
            s.cc(block, relay, 1, 1.0);
            check(helper, data.logic.channels == 1 && !tripped(relay), "later readings do not raise it again, and the ignored channel trips nothing");
            RelayData copy = new RelayData();
            net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
            data.save(tag);
            copy.load(tag);
            check(helper, copy.wiredOutsideCount(1), "the flag reaches the client in the data tag");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void aBypassedRelayCanBeResetWhileItsConditionHoldsAndAWiredResetRefusalMakesASound(GameTestHelper helper) {
        Stage.run(helper, 41, s -> {
            s.wall(1);
            PanelBlockEntity block = s.be(0);
            PanelComponent relay = s.relay(0);
            RelayData data = (RelayData) relay.data();
            s.configure(block, relay, config("C1Setpoint", 0.5));
            s.bindCc(block, relay, 0);
            s.bindCc(block, relay, RelayType.RESET_INPUT);
            s.bindCc(block, relay, RelayType.BYPASS_INPUT);
            s.cc(block, relay, 0, 1.0);
            check(helper, tripped(relay) && data.conditionPresent(0) && data.active(0), "tripped, with the condition present and the channel active");
            check(helper, !data.resetReady() && !data.byTest(), "reset is not ready while the condition holds, and it is a real trip");
            int[] clicks = new int[1];
            dev.bwr.mod.alarm.AlarmSounds.setObserver((sound, pos) -> {
                if (sound == dev.bwr.mod.registry.BwrSounds.RELAY_CLICK.get()) {
                    clicks[0]++;
                }
            });
            try {
                s.cc(block, relay, RelayType.RESET_INPUT, 1.0);
                check(helper, tripped(relay) && clicks[0] == 1, "a wired reset refused while the condition holds gives a click");
                s.cc(block, relay, RelayType.RESET_INPUT, 0.0);
            } finally {
                dev.bwr.mod.alarm.AlarmSounds.setObserver(null);
            }
            s.cc(block, relay, RelayType.BYPASS_INPUT, 1.0);
            check(helper, data.resetReady(), "under bypass a reset is ready");
            check(helper, s.press(block, relay, RelayFace.RESET) && !tripped(relay), "a bypassed relay is reset while its condition holds");
            s.cc(block, relay, RelayType.BYPASS_INPUT, 0.0);
            check(helper, tripped(relay), "lifting the bypass with the condition present trips it again");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void theRelayStatusShowsBlockedTimingAndTestAndReachesTheClientTag(GameTestHelper helper) {
        Stage.run(helper, 42, s -> {
            s.wall(1);
            PanelBlockEntity block = s.be(0);
            PanelComponent relay = s.relay(0);
            RelayData data = (RelayData) relay.data();
            s.configure(block, relay, config("C1Setpoint", 0.5, "C1Delay", 5.0));
            s.bindCc(block, relay, 0);
            s.cc(block, relay, 0, 1.0);
            check(helper, data.conditionPresent(0) && data.timing(0) && !data.active(0) && !tripped(relay), "a delayed channel is timing");
            check(helper, data.timingRemainingSeconds(0) > 3.0 && data.timingRemainingSeconds(0) <= 5.0, "with its seconds left");
            net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
            data.save(tag);
            RelayData copy = new RelayData();
            copy.load(tag);
            check(helper, copy.conditionPresent(0) && copy.timing(0) && !copy.blocked(0), "the status survives the data tag");
            s.cc(block, relay, 0, 0.0);
            check(helper, !data.conditionPresent(0) && !data.timing(0), "cleared: neither");
            // a condition already there while a setting is edited is blocked until it clears
            s.cc(block, relay, 0, 1.0);
            s.cc(block, relay, 0, 0.0);
            s.configure(block, relay, config("C1Delay", 0.0));
            s.cc(block, relay, 0, 1.0);
            check(helper, tripped(relay), "a live crossing trips");
            s.cc(block, relay, 0, 0.0);
            s.press(block, relay, RelayFace.RESET);
            check(helper, s.press(block, relay, RelayFace.TEST) && data.byTest() && data.resetReady(), "a TEST trip is marked and can be reset");
        });
    }
}
