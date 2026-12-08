package dev.bwr.mod.devtest;

import dev.bwr.mod.alarm.AlarmHornPayload;
import dev.bwr.mod.alarm.AlarmHorns;
import dev.bwr.mod.panel.PanelBlock;
import dev.bwr.mod.panel.PanelBlockEntity;
import dev.bwr.mod.panel.PanelOps;
import dev.bwr.mod.panel.component.AnnunciatorControlType;
import dev.bwr.mod.panel.component.AnnunciatorData;
import dev.bwr.mod.panel.component.AnnunciatorGroups;
import dev.bwr.mod.panel.component.AnnunciatorLogic;
import dev.bwr.mod.panel.component.ComponentTypes;
import dev.bwr.mod.panel.component.Footprint;
import dev.bwr.mod.panel.component.OperateAction;
import dev.bwr.mod.panel.component.PanelComponent;
import dev.bwr.mod.registry.BwrBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * The TEST button of the annunciator control module (alpha.62, owner request 2026-12-08): one press is a simulated trip on every set-up
 * alarm window of the module's alarm set, of every group number, that then goes through the normal sequence: the window flashes and the
 * horn sounds, ACK makes it steady and stops the horn, RESET puts it out. Nothing has to be held; a real alarm is never hidden by a test.
 *
 * <p>World fixtures at 154_000 / 146_800 (see {@link HardwareStage}).
 */
@GameTestHolder("bwr")
@PrefixGameTestTemplate(false)
public final class AnnunciatorTestTripTests {
    private AnnunciatorTestTripTests() {
    }

    static final int ORIGIN_X = 154_000;
    static final int ORIGIN_Z = 146_800;
    private static final int TEST = AnnunciatorControlType.TEST;
    private static final int ACK = AnnunciatorControlType.ACK;
    private static final int RESET = AnnunciatorControlType.RESET;

    private static final AnnunciatorLogic.State NORMAL = AnnunciatorLogic.State.NORMAL;
    private static final AnnunciatorLogic.State ALARM = AnnunciatorLogic.State.ALARM;
    private static final AnnunciatorLogic.State ACKED = AnnunciatorLogic.State.ACKED;
    private static final AnnunciatorLogic.State RINGBACK = AnnunciatorLogic.State.RINGBACK;

    private static void wall(HardwareStage s) {
        for (int column = 0; column < 3; column++) {
            for (int row = 0; row < 2; row++) {
                s.level.setBlock(s.origin.relative(net.minecraft.core.Direction.WEST, column).below(row),
                        BwrBlocks.CONTROL_PANEL_VERTICAL.get().defaultBlockState().setValue(PanelBlock.FACING, HardwareStage.FACING), 3);
            }
        }
    }

    private static AnnunciatorData data(PanelComponent c) {
        return (AnnunciatorData) c.data();
    }

    private static AnnunciatorLogic logic(PanelComponent c, int tile) {
        return data(c).tile(tile).logic;
    }

    private static void setUp(PanelComponent c, int tile, String line, int group, String mode) {
        AnnunciatorData t = data(c).tile(tile);
        t.line1 = line;
        t.group = group;
        t.setMode(mode);
        c.touch();
    }

    /** One press and one release of a module's button. */
    private static void press(HardwareStage s, BlockPos at, PanelComponent module, int button) {
        s.helper.assertTrue(PanelOps.operate(s.player, at, module.id(), OperateAction.PRESS, button), "button " + button + " pressed");
        PanelOps.operate(s.player, at, module.id(), OperateAction.RELEASE, 0.0);
    }

    private static void press(HardwareStage s, PanelComponent module, int button) {
        press(s, s.origin, module, button);
    }

    private static int hornStarts(List<AlarmHornPayload> sent) {
        return (int) sent.stream().filter(p -> p.kind() == AlarmHorns.HORN && p.on()).count();
    }

    /** Runs {@code body} with the horn packets of {@code key} collected into {@code sent}; the sender is put back in every outcome. */
    private static void withHornLog(BlockPos key, List<AlarmHornPayload> sent, Runnable body) {
        AlarmHorns.clearAll();
        AlarmHorns.Sender old = AlarmHorns.setSender((lvl, payload, range) -> {
            if (payload.key() == key.asLong()) {
                sent.add(payload);
            }
        });
        try {
            body.run();
        } finally {
            AlarmHorns.setSender(old);
            AlarmHorns.clearAll();
        }
    }

    /**
     * One press, nothing held: every window of every group on the desk's header strip is tripped and the horn starts once; a board that does not
     * touch is not tripped; the release changes nothing, and no TEST tone sounds. ACK of each group steadies its window and the last one stops the
     * horn; RESET of each group puts its window out. The module's own {@code test} output is still 1 while the button is down.
     */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void onePressTripsEveryGroupOnTheConnectedStripOnceAndAckAndResetClearIt(GameTestHelper helper) {
        HardwareStage.run(helper, ORIGIN_X, ORIGIN_Z, "att-desk", s -> {
            BlockPos strip = s.origin.above();
            BlockPos apart = s.origin.east(3);
            s.level.setBlock(s.origin, BwrBlocks.CONTROL_PANEL_DESK.get().defaultBlockState().setValue(PanelBlock.FACING, HardwareStage.FACING), 3);
            s.level.setBlock(strip, BwrBlocks.CONTROL_PANEL_HEADER_STRIP.get().defaultBlockState().setValue(PanelBlock.FACING, HardwareStage.FACING), 3);
            s.level.setBlock(apart, BwrBlocks.CONTROL_PANEL_VERTICAL.get().defaultBlockState().setValue(PanelBlock.FACING, HardwareStage.FACING), 3);
            PanelBlockEntity deskBe = (PanelBlockEntity) s.level.getBlockEntity(s.origin);
            PanelBlockEntity stripBe = (PanelBlockEntity) s.level.getBlockEntity(strip);
            PanelComponent module = PanelOps.placeDirect(s.level, s.origin, 0, 0, ComponentTypes.ANNUNCIATOR_CONTROL, Footprint.of(16, 4));
            int[] groups = {1, 2, 8};
            PanelComponent[] windows = new PanelComponent[groups.length];
            for (int i = 0; i < windows.length; i++) {
                windows[i] = PanelOps.placeDirect(s.level, strip, i * 2, 0, ComponentTypes.ANNUNCIATOR, Footprint.of(1, 1));
                helper.assertTrue(windows[i] != null, "window " + i + " placed on the strip");
                data(windows[i]).group = groups[i];
                stripBe.setInput(windows[i], 0, 0.0);
            }
            PanelComponent far = PanelOps.placeDirect(s.level, apart, 0, 0, ComponentTypes.ANNUNCIATOR, Footprint.of(1, 1));
            PanelBlockEntity apartBe = (PanelBlockEntity) s.level.getBlockEntity(apart);
            apartBe.setInput(far, 0, 0.0);
            BlockPos key = AnnunciatorGroups.hornKey(deskBe);
            helper.assertTrue(!(ComponentTypes.ANNUNCIATOR.outputPorts(data(windows[0])).size() > 0), "an annunciator window has no output port at all");
            List<AlarmHornPayload> sent = new ArrayList<>();
            withHornLog(key, sent, () -> {
                helper.assertTrue(!AlarmHorns.sounding(s.level, key), "quiet before the test");
                // press and hold: the windows are tripped at the press
                helper.assertTrue(PanelOps.operate(s.player, s.origin, module.id(), OperateAction.PRESS, TEST), "TEST pressed");
                helper.assertTrue(module.output(TEST) == 1.0, "the module's test output is 1 while the button is down");
                for (int i = 0; i < windows.length; i++) {
                    helper.assertTrue(logic(windows[i], 0).state() == ALARM && logic(windows[i], 0).display() == AnnunciatorLogic.Display.FLASH
                            && logic(windows[i], 0).tested() && !logic(windows[i], 0).condition(),
                            "group " + groups[i] + " window flashes in a simulated alarm, its real condition is still false");
                }
                helper.assertTrue(logic(far, 0).state() == NORMAL && !logic(far, 0).tested(), "a board that does not touch is not tripped");
                helper.assertTrue(AlarmHorns.sounding(s.level, key) && hornStarts(sent) == 1 && AlarmHorns.count(s.level) == 1,
                        "the horn starts once for the set, however many windows tripped");
                helper.assertTrue(!AlarmHorns.testToneSounding(s.level, key), "no TEST tone: the alarm horn sounds instead");
                PanelOps.operate(s.player, s.origin, module.id(), OperateAction.PRESS, TEST); // the client repeats a held press
                helper.assertTrue(hornStarts(sent) == 1 && logic(windows[0], 0).state() == ALARM, "a held button does not trip or sound again");
                PanelOps.operate(s.player, s.origin, module.id(), OperateAction.RELEASE, 0.0);
                helper.assertTrue(module.output(TEST) == 0.0, "released: the test output is 0");
                for (int i = 0; i < windows.length; i++) {
                    helper.assertTrue(logic(windows[i], 0).state() == ALARM && logic(windows[i], 0).tested(), "release changes nothing: group " + groups[i] + " still flashes");
                }
                helper.assertTrue(AlarmHorns.sounding(s.level, key), "and the horn goes on after the button is let go");
                AlarmHorns.step();
                helper.assertTrue(AlarmHorns.sounding(s.level, key), "the horn's own check keeps it while a window is unacknowledged");

                // RESET before ACK does nothing
                press(s, module, RESET);
                helper.assertTrue(logic(windows[0], 0).state() == ALARM && logic(windows[0], 0).tested(), "RESET before ACK does nothing");
                // ACK group 1 (the module's group): its window is steady, the others still flash and the horn goes on
                press(s, module, ACK);
                helper.assertTrue(logic(windows[0], 0).state() == ACKED && logic(windows[0], 0).display() == AnnunciatorLogic.Display.STEADY
                        && logic(windows[1], 0).state() == ALARM && AlarmHorns.sounding(s.level, key), "ACK of group 1 makes its window steady only");
                helper.assertTrue(AnnunciatorGroups.acknowledge(s.level, deskBe, 2) == 1 && AlarmHorns.sounding(s.level, key), "group 2 acknowledged, group 8 still sounds");
                helper.assertTrue(AnnunciatorGroups.acknowledge(s.level, deskBe, 8) == 1 && !AlarmHorns.sounding(s.level, key),
                        "the last acknowledge stops the horn");
                for (int i = 0; i < windows.length; i++) {
                    helper.assertTrue(logic(windows[i], 0).state() == ACKED && logic(windows[i], 0).tested(), "group " + groups[i] + " is steady, the simulated trip still in");
                }
                // a steady window under test is not rung back by a false condition either
                stripBe.setInput(windows[0], 0, 0.0);
                helper.assertTrue(logic(windows[0], 0).state() == ACKED && !AlarmHorns.ringing(s.level, key), "a false reading does not ring a tested window back");
                // RESET: group 1 first
                press(s, module, RESET);
                helper.assertTrue(logic(windows[0], 0).state() == NORMAL && !logic(windows[0], 0).tested() && logic(windows[0], 0).display() == AnnunciatorLogic.Display.OFF
                        && logic(windows[1], 0).state() == ACKED, "RESET of group 1 puts its window out at once");
                helper.assertTrue(AnnunciatorGroups.reset(s.level, deskBe, 2) == 1 && AnnunciatorGroups.reset(s.level, deskBe, 8) == 1, "groups 2 and 8 reset");
                for (int i = 0; i < windows.length; i++) {
                    helper.assertTrue(logic(windows[i], 0).state() == NORMAL && !logic(windows[i], 0).tested(), "group " + groups[i] + " is dark again");
                }
                helper.assertTrue(!AlarmHorns.sounding(s.level, key) && !AlarmHorns.ringing(s.level, key), "no horn and no bell afterwards");
                // a second test works the same way
                int starts = hornStarts(sent);
                press(s, module, TEST);
                helper.assertTrue(logic(windows[1], 0).state() == ALARM && AlarmHorns.sounding(s.level, key) && hornStarts(sent) == starts + 1, "a second press trips them again");
            });
        });
    }

    /** A module linked with the Networking Wrench trips the annunciator panel it is linked to, whatever its size and group, and no other board. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void aLinkedAnnunciatorPanelIsTrippedAndAnUnlinkedOneIsNot(GameTestHelper helper) {
        HardwareStage.run(helper, ORIGIN_X + 64, ORIGIN_Z, "att-link", s -> {
            BlockPos linked = s.origin.east(3);
            BlockPos apart = s.origin.west(3);
            s.level.setBlock(s.origin, BwrBlocks.CONTROL_PANEL_DESK.get().defaultBlockState().setValue(PanelBlock.FACING, HardwareStage.FACING), 3);
            s.level.setBlock(linked, BwrBlocks.CONTROL_PANEL_VERTICAL.get().defaultBlockState().setValue(PanelBlock.FACING, HardwareStage.FACING), 3);
            s.level.setBlock(apart, BwrBlocks.CONTROL_PANEL_VERTICAL.get().defaultBlockState().setValue(PanelBlock.FACING, HardwareStage.FACING), 3);
            PanelBlockEntity deskBe = (PanelBlockEntity) s.level.getBlockEntity(s.origin);
            PanelBlockEntity linkedBe = (PanelBlockEntity) s.level.getBlockEntity(linked);
            PanelBlockEntity apartBe = (PanelBlockEntity) s.level.getBlockEntity(apart);
            PanelComponent module = PanelOps.placeDirect(s.level, s.origin, 0, 0, ComponentTypes.ANNUNCIATOR_CONTROL, Footprint.of(16, 4));
            PanelComponent big = PanelOps.placeDirect(s.level, linked, 0, 0, ComponentTypes.ANNUNCIATOR, Footprint.of(8, 6));
            PanelComponent small = PanelOps.placeDirect(s.level, linked, 8, 0, ComponentTypes.ANNUNCIATOR, Footprint.of(2, 2));
            PanelComponent far = PanelOps.placeDirect(s.level, apart, 0, 0, ComponentTypes.ANNUNCIATOR, Footprint.of(8, 6));
            helper.assertTrue(module != null && big != null && small != null && far != null, "a module, a linked panel with two windows, another panel");
            data(small).group = 5;
            linkedBe.setInput(big, 0, 0.0);
            linkedBe.setInput(small, 0, 0.0);
            apartBe.setInput(far, 0, 0.0);
            press(s, module, TEST);
            helper.assertTrue(logic(big, 0).state() == NORMAL && logic(small, 0).state() == NORMAL, "not linked yet: a panel that does not touch is not tripped");
            helper.assertTrue(((dev.bwr.mod.panel.component.AnnunciatorControlData) module.data()).boardLinks().add(linked),
                    "the module is linked to the panel");
            AnnunciatorGroups.linksChanged(deskBe);
            BlockPos key = AnnunciatorGroups.hornKey(deskBe);
            List<AlarmHornPayload> sent = new ArrayList<>();
            withHornLog(key, sent, () -> {
                press(s, module, TEST);
                helper.assertTrue(logic(big, 0).state() == ALARM && logic(small, 0).state() == ALARM && logic(big, 0).tested() && logic(small, 0).tested(),
                        "linked: both windows of the linked panel are tripped, whatever their size and group number");
                helper.assertTrue(logic(far, 0).state() == NORMAL && !logic(far, 0).tested(), "a panel that is not linked is not tripped");
                helper.assertTrue(AlarmHorns.sounding(s.level, key) && hornStarts(sent) == 1, "one horn for the set");
                AnnunciatorGroups.acknowledge(s.level, deskBe, 1);
                AnnunciatorGroups.acknowledge(s.level, deskBe, 5);
                helper.assertTrue(logic(big, 0).state() == ACKED && logic(small, 0).state() == ACKED && !AlarmHorns.sounding(s.level, key), "ACK reaches the linked panel and stops the horn");
                AnnunciatorGroups.reset(s.level, deskBe, 1);
                AnnunciatorGroups.reset(s.level, deskBe, 5);
                helper.assertTrue(logic(big, 0).state() == NORMAL && logic(small, 0).state() == NORMAL, "and so does RESET");
            });
        });
    }

    /**
     * On a tile box: a set-up window trips, ACK steadies it, RESET puts it out (also a manual-reset window, the same way); a plain indicator, a tile
     * with no wording and no signal are left alone; a SILENT window follows the sequence without a horn; a tile with a signal but no wording trips.
     */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void aTileBoxTripsSetUpWindowsOnlyAndASilentWindowMakesNoHorn(GameTestHelper helper) {
        HardwareStage.run(helper, ORIGIN_X + 128, ORIGIN_Z, "att-box", s -> {
            wall(s);
            PanelComponent module = s.place(ComponentTypes.ANNUNCIATOR_CONTROL, 0, 14, Footprint.of(4, 2));
            PanelComponent c = s.place(ComponentTypes.ANNUNCIATOR_GRID, 0, 0, Footprint.of(6, 4));
            setUp(c, 0, "LOUD", 1, AnnunciatorData.MODE_ALARM);
            setUp(c, 1, "QUIET", 1, AnnunciatorData.MODE_SILENT);
            setUp(c, 2, "LAMP", 1, AnnunciatorData.MODE_INDICATOR);
            // tile 3 is blank with no signal; tile 4 has no wording but a signal
            data(c).tile(4).group = 1;
            setUp(c, 5, "MANUAL", 1, AnnunciatorData.MODE_ALARM);
            data(c).tile(5).resetMode = AnnunciatorData.RESET_MANUAL;
            data(c).tile(5).logic.setManualReset(true);
            c.setSource(4, dev.bwr.mod.panel.component.InputSources.constant(0.0)); // a signal, no wording
            s.be().resample(c, true);
            BlockPos key = AnnunciatorGroups.hornKey(s.be());
            s.be().setInput(c, 2, 1.0); // the indicator is lit by its real condition
            helper.assertTrue(AnnunciatorGroups.windowCount(List.of(s.be())) == 5, "five windows are set up: " + AnnunciatorGroups.windowCount(List.of(s.be())));
            List<AlarmHornPayload> sent = new ArrayList<>();
            withHornLog(key, sent, () -> {
                press(s, module, TEST);
                helper.assertTrue(logic(c, 0).state() == ALARM && logic(c, 0).tested() && AlarmHorns.sounding(s.level, key) && hornStarts(sent) == 1,
                        "the ALARM window trips and sounds the horn");
                helper.assertTrue(logic(c, 1).state() == ALARM && logic(c, 1).tested(), "the SILENT window trips too");
                helper.assertTrue(logic(c, 4).state() == ALARM && logic(c, 4).tested(), "a tile with a signal and no wording trips");
                helper.assertTrue(logic(c, 5).state() == ALARM && logic(c, 5).tested(), "the manual-reset window trips");
                helper.assertTrue(logic(c, 2).state() == NORMAL && !logic(c, 2).tested() && logic(c, 2).display() == AnnunciatorLogic.Display.STEADY,
                        "the indicator latches nothing and is still lit by its real condition only");
                helper.assertTrue(logic(c, 3).state() == NORMAL && !logic(c, 3).tested(), "a tile with no wording and no signal is left alone");
                for (int i = 6; i < 24; i++) {
                    helper.assertTrue(logic(c, i).state() == NORMAL && !logic(c, i).tested(), "blank tile " + i + " is left alone");
                }
                helper.assertTrue(data(c).tile(3).toTag().getBoolean("AlarmTest") == false, "nothing is written for a window that is not under test");
                // ACK, then RESET: ACK steadies all of them, a manual-reset window goes out at RESET as well
                press(s, module, ACK);
                helper.assertTrue(logic(c, 0).state() == ACKED && logic(c, 1).state() == ACKED && logic(c, 4).state() == ACKED
                        && logic(c, 5).state() == ACKED && !AlarmHorns.sounding(s.level, key), "ACK: steady, horn stops");
                press(s, module, RESET);
                for (int i : new int[] {0, 1, 4, 5}) {
                    helper.assertTrue(logic(c, i).state() == NORMAL && !logic(c, i).tested(), "RESET puts tile " + i + " out");
                }
                helper.assertTrue(logic(c, 2).display() == AnnunciatorLogic.Display.STEADY, "the indicator is untouched by ACK and RESET");
            });
            // a board of SILENT windows only: they flash, and there is no horn at all
            for (int i : new int[] {0, 4, 5}) {
                data(c).tile(i).setMode(AnnunciatorData.MODE_SILENT);
            }
            List<AlarmHornPayload> quiet = new ArrayList<>();
            withHornLog(key, quiet, () -> {
                press(s, module, TEST);
                helper.assertTrue(logic(c, 0).state() == ALARM && logic(c, 1).state() == ALARM && logic(c, 5).state() == ALARM, "silent windows flash");
                helper.assertTrue(!AlarmHorns.sounding(s.level, key) && hornStarts(quiet) == 0, "and start no horn");
            });
        });
    }

    /** A window already in alarm, acknowledged or ringing back for a real reason is left exactly as it is, and stays that way through ACK and RESET. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void aWindowAlreadyInRealAlarmIsLeftAsItIsByTestAckAndReset(GameTestHelper helper) {
        HardwareStage.run(helper, ORIGIN_X + 192, ORIGIN_Z, "att-real", s -> {
            wall(s);
            PanelComponent module = s.place(ComponentTypes.ANNUNCIATOR_CONTROL, 0, 14, Footprint.of(4, 2));
            PanelComponent c = s.place(ComponentTypes.ANNUNCIATOR_GRID, 0, 0, Footprint.of(6, 4));
            for (int i = 0; i < 5; i++) {
                setUp(c, i, "W" + i, 2, AnnunciatorData.MODE_ALARM);
            }
            data(c).tile(0).group = 1; // the module's group, the one RESET and ACK of group 1 reach
            for (int i = 0; i < 4; i++) {
                s.be().setInput(c, i, 0.0);
            }
            s.be().setInput(c, 0, 1.0); // tile 0: real ALARM
            s.be().setInput(c, 1, 1.0);
            AnnunciatorGroups.acknowledge(s.level, s.be(), 2); // tile 1: real ACKED
            s.be().setInput(c, 2, 1.0);
            s.be().setInput(c, 2, 0.0); // tile 2: real RINGBACK
            helper.assertTrue(logic(c, 0).state() == ALARM && logic(c, 1).state() == ACKED && logic(c, 2).state() == RINGBACK && logic(c, 3).state() == NORMAL,
                    "set up: alarm, acknowledged, ringing back, normal");
            press(s, module, TEST);
            helper.assertTrue(logic(c, 0).state() == ALARM && !logic(c, 0).tested() && logic(c, 1).state() == ACKED && !logic(c, 1).tested()
                    && logic(c, 2).state() == RINGBACK && !logic(c, 2).tested(), "TEST leaves the three real states as they are and marks none of them");
            helper.assertTrue(logic(c, 3).state() == ALARM && logic(c, 3).tested(), "the window at rest trips");
            AnnunciatorGroups.acknowledge(s.level, s.be(), 2);
            AnnunciatorGroups.acknowledge(s.level, s.be(), 1);
            AnnunciatorGroups.reset(s.level, s.be(), 1);
            AnnunciatorGroups.reset(s.level, s.be(), 2);
            helper.assertTrue(logic(c, 0).state() == ACKED && logic(c, 0).condition() && !logic(c, 0).tested(),
                    "the real alarm, once acknowledged, stays steady through RESET");
            helper.assertTrue(logic(c, 1).state() == ACKED, "the real acknowledged alarm is still steady");
            helper.assertTrue(logic(c, 2).state() == NORMAL, "the ring-back window was acknowledged out as always");
            helper.assertTrue(logic(c, 3).state() == NORMAL, "and the tested window is dark");
        });
    }

    /** A real alarm that comes in during a test is never hidden: it flashes again with the horn, and it survives RESET as a real acknowledged alarm. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void aRealAlarmArrivingDuringATestFlashesAgainAndSurvivesReset(GameTestHelper helper) {
        HardwareStage.run(helper, ORIGIN_X + 256, ORIGIN_Z, "att-arrive", s -> {
            wall(s);
            PanelComponent module = s.place(ComponentTypes.ANNUNCIATOR_CONTROL, 0, 14, Footprint.of(4, 2));
            PanelComponent c = s.place(ComponentTypes.ANNUNCIATOR_GRID, 0, 0, Footprint.of(6, 4));
            for (int i = 0; i < 3; i++) {
                setUp(c, i, "A" + i, 1, AnnunciatorData.MODE_ALARM);
                s.be().setInput(c, i, 0.0);
            }
            BlockPos key = AnnunciatorGroups.hornKey(s.be());
            List<AlarmHornPayload> sent = new ArrayList<>();
            withHornLog(key, sent, () -> {
                press(s, module, TEST);
                press(s, module, ACK);
                helper.assertTrue(logic(c, 0).state() == ACKED && !AlarmHorns.sounding(s.level, key), "tested and acknowledged: steady, quiet");
                int before = hornStarts(sent);
                s.be().setInput(c, 0, 1.0); // the real condition comes in
                helper.assertTrue(logic(c, 0).state() == ALARM && logic(c, 0).display() == AnnunciatorLogic.Display.FLASH && logic(c, 0).condition()
                        && AlarmHorns.sounding(s.level, key) && hornStarts(sent) == before + 1,
                        "a real alarm under the test is a new alarm: fast flash and the horn");
                helper.assertTrue(logic(c, 1).state() == ACKED, "the other windows stay steady");
                press(s, module, ACK);
                helper.assertTrue(logic(c, 0).state() == ACKED && !AlarmHorns.sounding(s.level, key), "acknowledged again");
                press(s, module, RESET);
                helper.assertTrue(logic(c, 0).state() == ACKED && !logic(c, 0).tested() && logic(c, 0).condition(),
                        "RESET takes the test away but the real alarm is still in: it stays steady");
                helper.assertTrue(logic(c, 1).state() == NORMAL && logic(c, 2).state() == NORMAL, "the windows with no real alarm go dark");
                s.be().setInput(c, 0, 0.0);
                helper.assertTrue(logic(c, 0).state() == RINGBACK && AlarmHorns.ringing(s.level, key), "when the real alarm clears it rings back as any real alarm does");
            });
            // arriving before the test is acknowledged: it is flashing already and stays flashing; RESET after ACK leaves it steady
            press(s, module, ACK);
            press(s, module, TEST);
            helper.assertTrue(logic(c, 2).state() == ALARM && logic(c, 2).tested(), "tripped again");
            s.be().setInput(c, 2, 1.0);
            helper.assertTrue(logic(c, 2).state() == ALARM && logic(c, 2).condition(), "a real alarm over an unacknowledged test keeps flashing");
            press(s, module, ACK);
            press(s, module, RESET);
            helper.assertTrue(logic(c, 2).state() == ACKED && !logic(c, 2).tested(), "ACK and RESET leave the real alarm steady");
            // the real alarm clears during a test: the test stays in until RESET
            s.be().setInput(c, 1, 0.0);
            press(s, module, TEST);
            s.be().setInput(c, 1, 1.0);
            s.be().setInput(c, 1, 0.0);
            helper.assertTrue(logic(c, 1).state() == ALARM && logic(c, 1).tested() && !logic(c, 1).condition(), "a real alarm that comes and goes during a test leaves the test in");
            press(s, module, ACK);
            press(s, module, RESET);
            helper.assertTrue(logic(c, 1).state() == NORMAL, "RESET clears it");
        });
    }

    /** The simulated trip is saved and loaded with the window's latched state, and nothing extra is written for a window that is not under test. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void aTestInProgressIsSavedAndComesBackInProgress(GameTestHelper helper) {
        HardwareStage.run(helper, ORIGIN_X + 320, ORIGIN_Z, "att-save", s -> {
            wall(s);
            PanelComponent module = s.place(ComponentTypes.ANNUNCIATOR_CONTROL, 0, 14, Footprint.of(4, 2));
            PanelComponent c = s.place(ComponentTypes.ANNUNCIATOR_GRID, 0, 0, Footprint.of(6, 4));
            setUp(c, 0, "ONE", 1, AnnunciatorData.MODE_ALARM);
            setUp(c, 1, "TWO", 1, AnnunciatorData.MODE_ALARM);
            setUp(c, 2, "LAMP", 1, AnnunciatorData.MODE_INDICATOR);
            s.be().setInput(c, 1, 1.0); // a real alarm already, not tested
            PanelComponent old = s.place(ComponentTypes.ANNUNCIATOR, 0, 8, Footprint.of(8, 6));
            data(old).line1 = "OLD";
            helper.assertTrue(!data(c).toTag().toString().contains("AlarmTest") && !data(old).toTag().contains("AlarmTest"), "nothing written before any test");
            press(s, module, TEST);
            CompoundTag saved = data(c).toTag();
            ListTag tiles = saved.getList("Tiles", 10);
            int tested = 0;
            for (int i = 0; i < tiles.size(); i++) {
                CompoundTag t = tiles.getCompound(i);
                if (t.getBoolean("AlarmTest")) {
                    tested++;
                    helper.assertTrue(t.getInt("I") == 0, "only tile 0 is written as under test");
                }
            }
            helper.assertTrue(tested == 1, "one tile written as under test: " + tested);
            helper.assertTrue(data(old).toTag().getBoolean("AlarmTest"), "the old window is written as under test");
            PanelComponent reloaded = PanelComponent.load(c.save());
            helper.assertTrue(logic(reloaded, 0).state() == ALARM && logic(reloaded, 0).tested() && !logic(reloaded, 1).tested()
                    && logic(reloaded, 1).state() == ALARM && !logic(reloaded, 2).tested() && logic(reloaded, 2).state() == NORMAL,
                    "a world saved mid-test comes back mid-test, and only on that window");
            helper.assertTrue(logic(reloaded, 0).update(false) == false && logic(reloaded, 0).state() == ALARM, "and a false reading after the load does not clear it");
            PanelComponent reloadedOld = PanelComponent.load(old.save());
            helper.assertTrue(logic(reloadedOld, 0).state() == ALARM && logic(reloadedOld, 0).tested(), "the old window too");
            // acknowledged mid-test, saved, loaded: RESET still puts it out
            AnnunciatorGroups.acknowledge(s.level, s.be(), 1);
            PanelComponent ackedAgain = PanelComponent.load(c.save());
            helper.assertTrue(logic(ackedAgain, 0).state() == ACKED && logic(ackedAgain, 0).tested(), "acknowledged mid-test comes back acknowledged and still under test");
            helper.assertTrue(logic(ackedAgain, 0).reset(true) && logic(ackedAgain, 0).state() == NORMAL, "RESET still clears it");
            AnnunciatorGroups.reset(s.level, s.be(), 1);
            helper.assertTrue(!data(c).toTag().toString().contains("AlarmTest") && !data(old).toTag().contains("AlarmTest"), "after RESET nothing is written for it");
        });
    }
}
