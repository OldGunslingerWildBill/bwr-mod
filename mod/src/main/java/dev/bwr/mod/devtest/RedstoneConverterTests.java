package dev.bwr.mod.devtest;

import com.mojang.authlib.GameProfile;
import dev.bwr.mod.converter.ConverterLinkOps;
import dev.bwr.mod.converter.ConverterSignals;
import dev.bwr.mod.converter.RedstoneConverterBlock;
import dev.bwr.mod.converter.RedstoneConverterBlockEntity;
import dev.bwr.mod.fuel.BwrDataComponents;
import dev.bwr.mod.panel.PanelBlock;
import dev.bwr.mod.panel.PanelBlockEntity;
import dev.bwr.mod.panel.PanelConfig;
import dev.bwr.mod.panel.PanelOps;
import dev.bwr.mod.panel.component.ComponentType;
import dev.bwr.mod.panel.component.ComponentTypes;
import dev.bwr.mod.panel.component.InputSources;
import dev.bwr.mod.panel.component.OperateAction;
import dev.bwr.mod.panel.component.OutputSink;
import dev.bwr.mod.panel.component.PanelComponent;
import dev.bwr.mod.panel.net.PanelPayloads;
import dev.bwr.mod.panel.wiring.PlantSink;
import dev.bwr.mod.panel.wiring.PlantSource;
import dev.bwr.mod.panel.wiring.WiringOps;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.registry.BwrItems;
import dev.bwr.mod.signal.SignalProvider;
import dev.bwr.mod.signal.SignalProviders;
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
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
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
 * The Redstone Converter ({@code bwr:redstone_converter}, CONTROL-PANELS.md "Redstone Converter"): it latches ON and OFF from a
 * panel switch or button linked with the Networking Wrench and gives redstone strength 15 to the block it faces and nothing else.
 * Latching (right on, left off, NORMAL changes nothing), each driver kind, the pushbutton roles, the lamps wired only where empty,
 * Unlink taking away only what the link added, range, save and load, a vanilla redstone lamp and a piston really powered, and no
 * path to this mod's own machines.
 */
@GameTestHolder("bwr")
@PrefixGameTestTemplate(false)
public final class RedstoneConverterTests {
    private RedstoneConverterTests() {
    }

    private static final Direction FACING = Direction.NORTH;

    private static final class Stage {
        final GameTestHelper helper;
        final ServerLevel level;
        final BlockPos origin;
        final FakePlayer player;
        final List<Runnable> steps = new ArrayList<>();
        final List<Integer> delays = new ArrayList<>();
        final List<int[]> extraChunks = new ArrayList<>();
        boolean released;

        private Stage(GameTestHelper helper, int slot) {
            this.helper = helper;
            this.level = helper.getLevel();
            this.origin = new BlockPos(151_000 + slot * 64, 110, 151_000);
            hold(true);
            player = FakePlayerFactory.get(level, new GameProfile(
                    UUID.nameUUIDFromBytes(("converter-test-" + slot).getBytes(java.nio.charset.StandardCharsets.UTF_8)), "converter-" + slot));
        }

        static void run(GameTestHelper helper, int slot, Consumer<Stage> body) {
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
                    FixtureChunks.force(level, x, z, force);
                    if (force) {
                        level.getChunk(x, z);
                    }
                }
            }
        }

        /** Also holds the chunk of a far position (the range test). */
        void holdAt(BlockPos pos) {
            int[] chunk = {pos.getX() >> 4, pos.getZ() >> 4};
            extraChunks.add(chunk);
            FixtureChunks.force(level, chunk[0], chunk[1], true);
            level.getChunk(chunk[0], chunk[1]);
        }

        void clear() {
            for (int x = -24; x <= 4; x++) {
                for (int y = -12; y <= 12; y++) {
                    for (int z = -6; z <= 8; z++) {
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
            for (int[] chunk : extraChunks) {
                FixtureChunks.force(level, chunk[0], chunk[1], false);
            }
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

        PanelComponent part(int column, ComponentType type) {
            PanelComponent placed = PanelOps.placeDirect(level, at(column), 0, 0, type, type.footprints().get(0));
            helper.assertTrue(placed != null, type.id() + " did not fit in column " + column);
            return placed;
        }

        /** A converter at {@code pos} facing {@code facing}, off. */
        RedstoneConverterBlockEntity converter(BlockPos pos, Direction facing) {
            level.setBlock(pos, BwrBlocks.REDSTONE_CONVERTER.get().defaultBlockState().setValue(RedstoneConverterBlock.FACING, facing), 3);
            return (RedstoneConverterBlockEntity) level.getBlockEntity(pos);
        }

        void wrench(BlockPos device) {
            ItemStack stack = new ItemStack(BwrItems.NETWORKING_WRENCH.get());
            if (device != null) {
                stack.set(BwrDataComponents.LINKED_DEVICE.get(), GlobalPos.of(level.dimension(), device));
            }
            player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        }

        ConverterLinkOps.Result link(int column, PanelComponent component, BlockPos converter) {
            wrench(converter);
            ConverterLinkOps.Result result = ConverterLinkOps.link(player, at(column), component.id());
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            return result;
        }

        boolean operate(int column, PanelComponent component, OperateAction action, double value) {
            return PanelOps.operate(player, at(column), component.id(), action, value);
        }

        /** The Networking screen's Unlink of the command sink {@code key} of output {@code port}. */
        WiringOps.Result unlinkSink(int column, PanelComponent component, int port, BlockPos converter, String key, PlantSink.Mode mode) {
            wrench(converter);
            return WiringOps.bind(player, new PanelPayloads.Bind(at(column), component.id(), true, port,
                    WiringOps.BindKind.REMOVE_SINK.ordinal(), converter, key, BlockPos.ZERO, 0, 0, 1.0, mode.ordinal(), 0.0));
        }
    }

    private static int sampleWait() {
        return PanelConfig.sampleTicks() + 3;
    }

    private static void check(GameTestHelper helper, boolean condition, String message) {
        helper.assertTrue(condition, message);
    }

    private static boolean sinkTo(PanelComponent component, int port, BlockPos converter, String key) {
        for (OutputSink sink : component.sinks(port)) {
            if (sink instanceof PlantSink plant && plant.device().equals(converter) && plant.key().equals(key)) {
                return true;
            }
        }
        return false;
    }

    private static int sinkCount(PanelComponent component) {
        int n = 0;
        for (int i = 0; i < component.outputCount(); i++) {
            n += component.sinks(i).size();
        }
        return n;
    }

    private static boolean autoLamp(PanelComponent component, int port, BlockPos converter, String key) {
        return component.source(port) instanceof PlantSource plant && plant.auto() && plant.device().equals(converter) && plant.key().equals(key);
    }

    // ---- the block

    @GameTest(template = "empty")
    public static void converterGivesFifteenOnlyToTheBlockItFacesAndOnlyWhileOn(GameTestHelper helper) {
        Stage.run(helper, 0, s -> {
            BlockPos at = s.origin.offset(-4, 0, 4);
            var converter = s.converter(at, Direction.EAST);
            BlockPos target = at.east();
            s.level.setBlock(target, Blocks.REDSTONE_LAMP.defaultBlockState(), 3);
            check(helper, !converter.isOn() && s.level.getSignal(at, Direction.WEST) == 0, "a new converter is off and gives nothing");
            converter.setOn(true);
            check(helper, converter.isOn() && s.level.getBlockState(at).getValue(RedstoneConverterBlock.POWERED), "on: the state shows it");
            check(helper, s.level.getSignal(at, Direction.WEST) == 15 && s.level.getDirectSignal(at, Direction.WEST) == 15,
                    "on: strength 15, strong, toward the block it faces");
            for (Direction other : new Direction[]{Direction.EAST, Direction.NORTH, Direction.SOUTH, Direction.UP, Direction.DOWN}) {
                check(helper, s.level.getSignal(at, other) == 0 && s.level.getDirectSignal(at, other) == 0, "nothing to the " + other + " side");
            }
            check(helper, s.level.getBlockState(target).getValue(RedstoneLampBlock.LIT), "a vanilla redstone lamp it faces lights");
            converter.setOn(false);
            check(helper, s.level.getSignal(at, Direction.WEST) == 0 && !s.level.getBlockState(at).getValue(RedstoneConverterBlock.POWERED),
                    "off: nothing");
            s.then(6, () -> check(helper, !s.level.getBlockState(target).getValue(RedstoneLampBlock.LIT), "and the lamp goes out"));
        });
    }

    @GameTest(template = "empty")
    public static void aPistonItIsPlacedAgainstExtends(GameTestHelper helper) {
        Stage.run(helper, 1, s -> {
            BlockPos piston = s.origin.offset(-4, 0, 4);
            s.level.setBlock(piston, Blocks.PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING, Direction.UP), 3);
            BlockPos at = piston.west();
            var converter = s.converter(at, Direction.EAST);
            check(helper, !s.level.getBlockState(piston).getValue(PistonBaseBlock.EXTENDED), "off: the piston is in");
            converter.setOn(true);
            s.then(4, () -> {
                check(helper, s.level.getBlockState(piston).getValue(PistonBaseBlock.EXTENDED)
                        && s.level.getBlockState(piston.above()).is(Blocks.PISTON_HEAD), "on: the piston is out");
                converter.setOn(false);
            });
            s.then(6, () -> check(helper, !s.level.getBlockState(piston).getValue(PistonBaseBlock.EXTENDED), "off again: the piston is back"));
        });
    }

    @GameTest(template = "empty")
    public static void itNeverPowersThePlantsOwnBlocksNorOneThatReachesThem(GameTestHelper helper) {
        Stage.run(helper, 2, s -> {
            BlockPos at = s.origin.offset(-4, 0, 4);
            var converter = s.converter(at, Direction.EAST);
            converter.setOn(true);
            // facing a plant block (a panel here): nothing at all
            s.level.setBlock(at.east(), BwrBlocks.CONTROL_PANEL_VERTICAL.get().defaultBlockState(), 3);
            check(helper, s.level.getSignal(at, Direction.WEST) == 0 && s.level.getDirectSignal(at, Direction.WEST) == 0,
                    "a plant block it faces gets nothing");
            // facing a plain block that touches a plant block: the block itself is powered, but passes nothing on
            s.level.setBlock(at.east(), Blocks.STONE.defaultBlockState(), 3);
            check(helper, s.level.getSignal(at, Direction.WEST) == 15 && s.level.getDirectSignal(at, Direction.WEST) == 15,
                    "a plain block alone: strong power");
            s.level.setBlock(at.east().south(), BwrBlocks.FE_METER.get().defaultBlockState(), 3);
            check(helper, s.level.getSignal(at, Direction.WEST) == 15 && s.level.getDirectSignal(at, Direction.WEST) == 0,
                    "a plain block that touches a plant block: no strong power, so nothing is passed through it");
        });
    }

    @GameTest(template = "empty")
    public static void theConverterReportsAndTakesCommandsAsADevice(GameTestHelper helper) {
        Stage.run(helper, 3, s -> {
            BlockPos at = s.origin.offset(-4, 0, 4);
            var converter = s.converter(at, Direction.EAST);
            SignalProvider provider = SignalProviders.at(s.level, at);
            check(helper, provider != null && provider.read("on").orElse(-1) == 0 && provider.read("off").orElse(-1) == 1, "reads off");
            check(helper, provider.command(ConverterSignals.TURN_ON, 1) && converter.isOn() && provider.read("on").orElse(-1) == 1, "turn_on");
            check(helper, provider.command(ConverterSignals.TURN_ON, 1) && converter.isOn(), "turning on again changes nothing");
            check(helper, provider.command(ConverterSignals.TOGGLE, 1) && !converter.isOn(), "toggle");
            check(helper, provider.command(ConverterSignals.FOLLOW, 1) && converter.isOn() && provider.command(ConverterSignals.FOLLOW, 0)
                    && !converter.isOn(), "follow");
            provider.command(ConverterSignals.TURN_ON, 1);
            check(helper, provider.command(ConverterSignals.TURN_OFF, 1) && !converter.isOn(), "turn_off");
        });
    }

    @GameTest(template = "empty")
    public static void itSavesOnlyWhenOnAndLoadsBackOn(GameTestHelper helper) {
        Stage.run(helper, 4, s -> {
            BlockPos at = s.origin.offset(-4, 0, 4);
            var converter = s.converter(at, Direction.EAST);
            check(helper, !converter.saveWithFullMetadata(s.level.registryAccess()).contains("On"), "off: no key saved");
            converter.setOn(true);
            CompoundTag saved = converter.saveWithFullMetadata(s.level.registryAccess());
            check(helper, saved.getBoolean("On"), "on: saved");
            var copy = new RedstoneConverterBlockEntity(at, BwrBlocks.REDSTONE_CONVERTER.get().defaultBlockState());
            copy.loadWithComponents(saved, s.level.registryAccess());
            check(helper, copy.isOn(), "loads back on");
            var off = new RedstoneConverterBlockEntity(at, BwrBlocks.REDSTONE_CONVERTER.get().defaultBlockState());
            off.loadWithComponents(new CompoundTag(), s.level.registryAccess());
            check(helper, !off.isOn(), "no key: off");
        });
    }

    // ---- the control switch: latching, lamps

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void aControlSwitchLatchesOnRightOffLeftAndNormalChangesNothing(GameTestHelper helper) {
        Stage.run(helper, 5, s -> {
            s.wall(1);
            PanelComponent sw = s.part(0, ComponentTypes.CONTROL_SWITCH);
            BlockPos at = s.origin.offset(-2, 0, 5);
            var converter = s.converter(at, Direction.EAST);
            s.level.setBlock(at.east(), Blocks.REDSTONE_LAMP.defaultBlockState(), 3);
            check(helper, s.link(0, sw, at) == ConverterLinkOps.Result.OK, "linked");
            check(helper, sinkTo(sw, 1, at, ConverterSignals.TURN_ON) && sinkTo(sw, 2, at, ConverterSignals.TURN_OFF) && sinkCount(sw) == 2,
                    "right (open) sends on, left (close) sends off, nothing else");
            check(helper, !converter.isOn(), "linking changed nothing: the converter is still off");
            // spring-return: turn right and let go
            check(helper, s.operate(0, sw, OperateAction.SET, 1.0), "turned right");
            check(helper, converter.isOn(), "START: on");
            check(helper, s.operate(0, sw, OperateAction.RELEASE, 0.0), "let go: the spring takes it back to NORMAL");
            check(helper, converter.isOn(), "NORMAL changes nothing: it stays on");
            s.then(1, () -> check(helper, s.level.getBlockState(at.east()).getValue(RedstoneLampBlock.LIT), "the lamp is lit"));
            s.then(1, () -> {
                check(helper, s.operate(0, sw, OperateAction.SET, 0.0), "set to NORMAL by hand");
                check(helper, converter.isOn(), "AUTO keeps it on");
                check(helper, s.operate(0, sw, OperateAction.SET, -1.0), "turned left");
                check(helper, !converter.isOn(), "STOP: off");
                s.operate(0, sw, OperateAction.RELEASE, 0.0);
                check(helper, !converter.isOn(), "and it stays off");
                s.operate(0, sw, OperateAction.SET, -1.0);
                s.operate(0, sw, OperateAction.RELEASE, 0.0);
                check(helper, !converter.isOn(), "TRIP again: still off");
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void theRedAndGreenLampsShowTheConvertersRealState(GameTestHelper helper) {
        Stage.run(helper, 6, s -> {
            s.wall(1);
            PanelComponent sw = s.part(0, ComponentTypes.CONTROL_SWITCH);
            BlockPos at = s.origin.offset(-2, 0, 5);
            var converter = s.converter(at, Direction.EAST);
            check(helper, s.link(0, sw, at) == ConverterLinkOps.Result.OK, "linked");
            check(helper, autoLamp(sw, 0, at, ConverterSignals.ON) && autoLamp(sw, 1, at, ConverterSignals.OFF), "red reads on, green reads off");
            s.then(sampleWait(), () -> {
                check(helper, sw.input(0) == 0.0 && sw.input(1) == 1.0, "off: green lit, red dark: " + sw.input(0) + " " + sw.input(1));
                // the converter is switched from elsewhere (a computer): the lamps show the real state, not the handle
                converter.setOn(true);
            });
            s.then(sampleWait(), () -> check(helper, sw.input(0) == 1.0 && sw.input(1) == 0.0,
                    "on, whatever the handle did: red lit, green dark: " + sw.input(0) + " " + sw.input(1)));
        });
    }

    @GameTest(template = "empty")
    public static void aLampTheyAlreadyWiredIsLeftAloneAndUnlinkTakesOnlyWhatTheLinkAdded(GameTestHelper helper) {
        Stage.run(helper, 7, s -> {
            s.wall(1);
            PanelComponent sw = s.part(0, ComponentTypes.CONTROL_SWITCH);
            BlockPos at = s.origin.offset(-2, 0, 5);
            BlockPos other = s.origin.offset(-3, 0, 5);
            s.converter(at, Direction.EAST);
            s.converter(other, Direction.EAST);
            // the player's own wiring: a constant on the red lamp, and a sink to another converter on the same output
            sw.setSource(0, InputSources.constant(1.0));
            sw.addSink(1, new PlantSink(other, ConverterSignals.TURN_ON, 1.0, PlantSink.Mode.MOMENTARY, 1.0));
            check(helper, s.link(0, sw, at) == ConverterLinkOps.Result.OK, "linked");
            check(helper, sw.source(0).kind().equals(InputSources.KIND_CONSTANT), "the red lamp's own wire was not overwritten");
            check(helper, autoLamp(sw, 1, at, ConverterSignals.OFF), "the empty green lamp was wired");
            check(helper, sinkCount(sw) == 3, "two sinks added to the one they had");
            // the Networking screen's Unlink of one of the converter's commands
            check(helper, s.unlinkSink(0, sw, 1, at, ConverterSignals.TURN_ON, PlantSink.Mode.MOMENTARY) == WiringOps.Result.OK, "unlinked");
            check(helper, !ConverterLinkOps.linked(sw, at) && sinkCount(sw) == 1 && sinkTo(sw, 1, other, ConverterSignals.TURN_ON),
                    "both commands to this converter are gone, the other converter's stays");
            check(helper, sw.source(1).kind().equals(InputSources.KIND_NONE), "the lamp the link wired is empty again");
            check(helper, sw.source(0).kind().equals(InputSources.KIND_CONSTANT), "the player's own lamp wire is still there");
        });
    }

    @GameTest(template = "empty")
    public static void unlinkingFromALampRowTakesTheWholeLink(GameTestHelper helper) {
        Stage.run(helper, 8, s -> {
            s.wall(1);
            PanelComponent sw = s.part(0, ComponentTypes.CONTROL_SWITCH);
            BlockPos at = s.origin.offset(-2, 0, 5);
            s.converter(at, Direction.EAST);
            s.link(0, sw, at);
            s.wrench(at);
            check(helper, WiringOps.bind(s.player, new PanelPayloads.Bind(s.at(0), sw.id(), false, 0, WiringOps.BindKind.NONE.ordinal(), BlockPos.ZERO,
                    "", BlockPos.ZERO, 0, 0, 1.0)) == WiringOps.Result.OK, "the lamp row unlinked");
            check(helper, !ConverterLinkOps.linked(sw, at) && sinkCount(sw) == 0 && sw.source(0).kind().equals(InputSources.KIND_NONE)
                    && sw.source(1).kind().equals(InputSources.KIND_NONE), "no sinks and no lamp wires left");
        });
    }

    // ---- the other drivers

    @GameTest(template = "empty")
    public static void aToggleSwitchAndAKeySwitchAreFollowed(GameTestHelper helper) {
        Stage.run(helper, 9, s -> {
            s.wall(2);
            PanelComponent toggle = s.part(0, ComponentTypes.TOGGLE_SWITCH);
            PanelComponent key = s.part(1, ComponentTypes.KEY_SWITCH);
            ((dev.bwr.mod.panel.component.KeySwitchData) key.data()).requireKey = false; // the test has no key in hand
            BlockPos at = s.origin.offset(-2, 0, 5);
            var converter = s.converter(at, Direction.EAST);
            check(helper, s.link(0, toggle, at) == ConverterLinkOps.Result.OK && s.link(1, key, at) == ConverterLinkOps.Result.OK, "both linked");
            check(helper, sinkTo(toggle, 0, at, ConverterSignals.FOLLOW) && sinkTo(key, 0, at, ConverterSignals.FOLLOW), "each follows");
            s.operate(0, toggle, OperateAction.SET, 1.0);
            check(helper, converter.isOn(), "toggle on: on");
            s.operate(0, toggle, OperateAction.SET, 0.0);
            check(helper, !converter.isOn(), "toggle off: off");
            s.operate(1, key, OperateAction.SET, 1.0);
            check(helper, converter.isOn(), "key on: on");
            s.operate(1, key, OperateAction.PRESS, 0.0);
            check(helper, !converter.isOn(), "key off: off");
        });
    }

    @GameTest(template = "empty")
    public static void aPushTurnSwitchArmIsOnAndAutoIsOff(GameTestHelper helper) {
        Stage.run(helper, 10, s -> {
            s.wall(1);
            PanelComponent pt = s.part(0, ComponentTypes.PUSH_TURN_SWITCH);
            BlockPos at = s.origin.offset(-2, 0, 5);
            var converter = s.converter(at, Direction.EAST);
            check(helper, s.link(0, pt, at) == ConverterLinkOps.Result.OK && sinkTo(pt, 0, at, ConverterSignals.FOLLOW), "linked, follows the position");
            s.operate(0, pt, OperateAction.PRESS, 0.0);
            s.operate(0, pt, OperateAction.SET, 1.0);
            s.operate(0, pt, OperateAction.RELEASE, 0.0);
            check(helper, converter.isOn(), "ARM: on");
            s.operate(0, pt, OperateAction.PRESS, 0.0);
            s.operate(0, pt, OperateAction.SET, 0.0);
            s.operate(0, pt, OperateAction.RELEASE, 0.0);
            check(helper, !converter.isOn(), "AUTO: off");
        });
    }

    @GameTest(template = "empty")
    public static void aPushbuttonHasARoleChosenWhenLinkedAndLinkingAgainChangesIt(GameTestHelper helper) {
        Stage.run(helper, 11, s -> {
            s.wall(1);
            PanelComponent button = s.part(0, ComponentTypes.PUSHBUTTON);
            BlockPos at = s.origin.offset(-2, 0, 5);
            var converter = s.converter(at, Direction.EAST);
            check(helper, s.link(0, button, at) == ConverterLinkOps.Result.OK
                    && ConverterLinkOps.roleOf(button, at) == ConverterLinkOps.Role.ON, "first link: turns on");
            s.operate(0, button, OperateAction.PRESS, 0.0);
            s.operate(0, button, OperateAction.RELEASE, 0.0);
            check(helper, converter.isOn(), "a press turned it on");
            s.operate(0, button, OperateAction.PRESS, 0.0);
            s.operate(0, button, OperateAction.RELEASE, 0.0);
            check(helper, converter.isOn(), "pressing again does not turn it off");
            check(helper, s.link(0, button, at) == ConverterLinkOps.Result.ROLE_CHANGED
                    && ConverterLinkOps.roleOf(button, at) == ConverterLinkOps.Role.OFF && sinkCount(button) == 1, "linked again: turns off, one sink");
            s.operate(0, button, OperateAction.PRESS, 0.0);
            s.operate(0, button, OperateAction.RELEASE, 0.0);
            check(helper, !converter.isOn(), "a press turned it off");
            check(helper, s.link(0, button, at) == ConverterLinkOps.Result.ROLE_CHANGED
                    && ConverterLinkOps.roleOf(button, at) == ConverterLinkOps.Role.EACH_PRESS, "third: on and off each press");
            s.operate(0, button, OperateAction.PRESS, 0.0);
            s.operate(0, button, OperateAction.RELEASE, 0.0);
            check(helper, converter.isOn(), "press: on");
            s.operate(0, button, OperateAction.PRESS, 0.0);
            s.operate(0, button, OperateAction.RELEASE, 0.0);
            check(helper, !converter.isOn(), "press: off");
            check(helper, s.link(0, button, at) == ConverterLinkOps.Result.ROLE_CHANGED
                    && ConverterLinkOps.roleOf(button, at) == ConverterLinkOps.Role.ON, "the roles go round");
        });
    }

    @GameTest(template = "empty")
    public static void relaysAndOtherPartsAreNotDriversAndNothingIsChanged(GameTestHelper helper) {
        Stage.run(helper, 12, s -> {
            s.wall(1);
            PanelComponent relay = s.part(0, ComponentTypes.INTERLOCK_RELAY);
            BlockPos at = s.origin.offset(-2, 0, 5);
            s.converter(at, Direction.EAST);
            check(helper, s.link(0, relay, at) == ConverterLinkOps.Result.NOT_A_DRIVER && sinkCount(relay) == 0, "a relay is refused and gets no sink");
            // no converter selected: the normal binding screen carries on
            s.wrench(null);
            check(helper, ConverterLinkOps.link(s.player, s.at(0), relay.id()) == ConverterLinkOps.Result.NOT_CONVERTER, "no converter selected: not ours");
        });
    }

    @GameTest(template = "empty")
    public static void aConverterBeyondTheLinkRangeIsRefused(GameTestHelper helper) {
        Stage.run(helper, 13, s -> {
            s.wall(1);
            PanelComponent sw = s.part(0, ComponentTypes.CONTROL_SWITCH);
            BlockPos far = s.origin.offset((int) PanelConfig.linkRange() + 8, 0, 5);
            s.holdAt(far);
            s.converter(far, Direction.EAST);
            check(helper, s.link(0, sw, far) == ConverterLinkOps.Result.OUT_OF_RANGE && sinkCount(sw) == 0
                    && sw.source(0).kind().equals(InputSources.KIND_NONE), "out of range: refused, nothing wired");
            BlockPos near = s.origin.offset(-2, 0, 5);
            s.converter(near, Direction.EAST);
            check(helper, s.link(0, sw, near) == ConverterLinkOps.Result.OK, "in range: linked");
        });
    }

    @GameTest(template = "empty")
    public static void theLinkSurvivesSaveAndLoadAndLoadingFiresNothing(GameTestHelper helper) {
        Stage.run(helper, 14, s -> {
            s.wall(1);
            PanelComponent sw = s.part(0, ComponentTypes.CONTROL_SWITCH);
            BlockPos at = s.origin.offset(-2, 0, 5);
            var converter = s.converter(at, Direction.EAST);
            s.link(0, sw, at);
            PanelComponent loaded = PanelComponent.load(sw.save());
            check(helper, sinkTo(loaded, 1, at, ConverterSignals.TURN_ON) && sinkTo(loaded, 2, at, ConverterSignals.TURN_OFF)
                    && autoLamp(loaded, 0, at, ConverterSignals.ON) && autoLamp(loaded, 1, at, ConverterSignals.OFF), "sinks and auto lamps load back");
            check(helper, !converter.isOn(), "loading and sampling did not switch anything");
            // a player's own plant wire to the same signal is not marked auto, and unlinking leaves it
            PanelComponent byHand = PanelComponent.load(sw.save());
            byHand.setSource(0, new PlantSource(at, ConverterSignals.ON, 1.0, 0.0));
            check(helper, !((PlantSource) PanelComponent.load(byHand.save()).source(0)).auto(), "a hand-made wire stays hand-made");
            ConverterLinkOps.removeLink(byHand, at);
            check(helper, byHand.source(0) instanceof PlantSource, "unlinking leaves the hand-made wire");
        });
    }

    @GameTest(template = "empty")
    public static void breakingAPoweredConverterLetsGoOfWhatTheBlockItFacedPowered(GameTestHelper helper) {
        Stage.run(helper, 15, s -> {
            BlockPos at = s.origin.offset(-4, 0, 4);
            var converter = s.converter(at, Direction.EAST);
            s.level.setBlock(at.east(), Blocks.STONE.defaultBlockState(), 3);
            BlockPos lamp = at.east(2);
            s.level.setBlock(lamp, Blocks.REDSTONE_LAMP.defaultBlockState(), 3);
            converter.setOn(true);
            s.then(6, () -> {
                check(helper, s.level.getBlockState(lamp).getValue(RedstoneLampBlock.LIT), "the lamp beyond the stone is lit by strong power");
                s.level.removeBlock(at, false);
            });
            s.then(8, () -> check(helper, !s.level.getBlockState(lamp).getValue(RedstoneLampBlock.LIT), "breaking the converter lets the lamp go out"));
        });
    }

    @GameTest(template = "empty")
    public static void theConverterIsNotAFullOpaqueCubeAndAStaleCallCannotPutItBack(GameTestHelper helper) {
        Stage.run(helper, 16, s -> {
            BlockPos at = s.origin.offset(-4, 0, 4);
            var converter = s.converter(at, Direction.EAST);
            var state = s.level.getBlockState(at);
            var bounds = state.getShape(s.level, at).bounds();
            check(helper, bounds.maxX - bounds.minX < 1.0 && bounds.minX > 0.5 && bounds.maxX == 1.0 && bounds.maxY < 1.0 && bounds.minY > 0.0,
                    "the shape is the small box against the faced (east) block: " + bounds);
            check(helper, !state.canOcclude() && !state.isRedstoneConductor(s.level, at) && !state.isSuffocating(s.level, at),
                    "not an occluding, conducting or suffocating cube");
            s.level.removeBlock(at, false);
            converter.setOn(true); // a queued program call arriving after the block was broken
            check(helper, s.level.getBlockState(at).isAir(), "setOn on a removed converter does not place the block again");
        });
    }

    @GameTest(template = "empty")
    public static void linkingASwitchThatIsAlreadyOnSwitchesTheConverterOn(GameTestHelper helper) {
        Stage.run(helper, 17, s -> {
            s.wall(1);
            PanelComponent toggle = s.part(0, ComponentTypes.TOGGLE_SWITCH);
            BlockPos at = s.origin.offset(-2, 0, 5);
            var converter = s.converter(at, Direction.EAST);
            s.operate(0, toggle, OperateAction.SET, 1.0);
            check(helper, !converter.isOn(), "the switch is on and the converter is not linked yet");
            check(helper, s.link(0, toggle, at) == ConverterLinkOps.Result.OK && converter.isOn(), "linked: the converter takes the switch's position at once");
        });
    }
}
