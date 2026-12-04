package dev.bwr.mod.devtest;

import dev.bwr.mod.gui.AlarmSequence;
import dev.bwr.mod.gui.AlarmSequence.Look;
import dev.bwr.mod.gui.ReactorAlarmWindows;
import dev.bwr.mod.gui.ReactorPanelMenu;
import dev.bwr.mod.gui.TurbineAlarmWindows;
import dev.bwr.mod.reactor.ReactorControllerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Alarm windows that flash until acknowledged ({@link AlarmSequence}): the sequence as a pure function, what lights each
 * window ({@link ReactorAlarmWindows}, {@link TurbineAlarmWindows}), and the reactor panel end to end: the controller
 * keeps the state on the server, the panel's snapshot carries it, and one player's Acknowledge steadies the windows for
 * all of them. (The turbine sections' half is in {@link TurbineAuxTests}.)
 */
@GameTestHolder("bwrgui")
@PrefixGameTestTemplate(false)
public final class AlarmSequenceTests {
    private AlarmSequenceTests() {
    }

    private static final int DARK = AlarmSequence.DARK, CAUTION = AlarmSequence.CAUTION, ALARM = AlarmSequence.ALARM;

    @GameTest(template = "empty")
    public static void aNewAlarmFlashesAnAcknowledgedOneIsSteadyAndAClearedOneIsDark(GameTestHelper helper) {
        int w = 4;
        long s = 0L;
        helper.assertTrue(AlarmSequence.look(s, w, DARK) == Look.DARK, "a window whose condition is not in is dark");
        helper.assertTrue(!AlarmSequence.anyUnacknowledged(s), "with nothing in there is nothing to acknowledge");
        helper.assertTrue(AlarmSequence.acknowledge(s) == 0L, "acknowledging a dark board changes nothing");

        // the condition comes in: the window flashes, and keeps flashing for as long as nobody acknowledges
        s = AlarmSequence.step(s, w, ALARM);
        helper.assertTrue(AlarmSequence.look(s, w, ALARM) == Look.FLASHING, "a new alarm flashes");
        helper.assertTrue(AlarmSequence.anyUnacknowledged(s), "and can be acknowledged");
        for (int i = 0; i < 100; i++) {
            s = AlarmSequence.step(s, w, ALARM);
        }
        helper.assertTrue(AlarmSequence.look(s, w, ALARM) == Look.FLASHING, "it does not go steady by itself");

        // acknowledge: steady while the condition stays in
        s = AlarmSequence.acknowledge(s);
        helper.assertTrue(AlarmSequence.look(s, w, ALARM) == Look.STEADY, "acknowledged, it is steadily lit");
        helper.assertTrue(!AlarmSequence.anyUnacknowledged(s), "and nothing is left to acknowledge");
        for (int i = 0; i < 100; i++) {
            s = AlarmSequence.step(s, w, ALARM);
        }
        helper.assertTrue(AlarmSequence.look(s, w, ALARM) == Look.STEADY, "it stays steady while the condition is in");

        // the condition clears: dark, and the state is the empty one again (nothing to save)
        s = AlarmSequence.step(s, w, DARK);
        helper.assertTrue(AlarmSequence.look(s, w, DARK) == Look.RINGBACK, "cleared, it rings back (acknowledged or not)");
        s = AlarmSequence.acknowledge(s);
        helper.assertTrue(s == 0L, "Acknowledge takes the ring-back window dark: a board with nothing in is the zero state: " + s);

        // it comes in again: new, so it flashes again
        s = AlarmSequence.step(s, w, ALARM);
        helper.assertTrue(AlarmSequence.look(s, w, ALARM) == Look.FLASHING, "the acknowledgement does not outlive the alarm: in again, it flashes again");

        // cleared without ever being acknowledged: dark all the same (sequence A without lock-in)
        s = AlarmSequence.step(s, w, DARK);
        helper.assertTrue(AlarmSequence.look(s, w, DARK) == Look.RINGBACK && s != 0L, "an alarm that clears unacknowledged rings back");
        helper.assertTrue(AlarmSequence.acknowledge(s) == 0L, "and Acknowledge takes it dark");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aWindowThatRisesFromCautionToAlarmIsNewAgainAndOneThatFallsBackStaysAcknowledged(GameTestHelper helper) {
        int w = 0;
        long s = AlarmSequence.acknowledge(AlarmSequence.step(0L, w, CAUTION));
        helper.assertTrue(AlarmSequence.look(s, w, CAUTION) == Look.STEADY, "amber and acknowledged: steady");
        s = AlarmSequence.step(s, w, ALARM);
        helper.assertTrue(AlarmSequence.look(s, w, ALARM) == Look.FLASHING, "amber to red is a new alarm: it flashes");
        s = AlarmSequence.acknowledge(s);
        s = AlarmSequence.step(s, w, CAUTION);
        helper.assertTrue(AlarmSequence.look(s, w, CAUTION) == Look.STEADY, "red to amber after an acknowledge stays steady");
        s = AlarmSequence.step(s, w, ALARM);
        helper.assertTrue(AlarmSequence.look(s, w, ALARM) == Look.FLASHING, "and red again flashes again");
        // the screen is ahead of the machine by a snapshot: a level the machine has not seen acknowledged flashes
        long amber = AlarmSequence.acknowledge(AlarmSequence.step(0L, w, CAUTION));
        helper.assertTrue(AlarmSequence.look(amber, w, ALARM) == Look.FLASHING, "a window shown red that was only acknowledged amber flashes");
        helper.assertTrue(AlarmSequence.look(0L, w, CAUTION) == Look.FLASHING, "a lit window the machine knows nothing of flashes, it never starts steady");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theWindowsOfARowAreIndependentAndAcknowledgeTakesOnlyThoseThatAreIn(GameTestHelper helper) {
        long s = AlarmSequence.step(0L, new int[]{ALARM, DARK, CAUTION});
        helper.assertTrue(AlarmSequence.look(s, 0, ALARM) == Look.FLASHING && AlarmSequence.look(s, 1, DARK) == Look.DARK
                && AlarmSequence.look(s, 2, CAUTION) == Look.FLASHING, "two in and flashing, one dark");
        s = AlarmSequence.acknowledge(s);
        // window 1 comes in after the acknowledge: it flashes, the other two stay steady
        s = AlarmSequence.step(s, new int[]{ALARM, CAUTION, CAUTION});
        helper.assertTrue(AlarmSequence.look(s, 0, ALARM) == Look.STEADY && AlarmSequence.look(s, 1, CAUTION) == Look.FLASHING
                && AlarmSequence.look(s, 2, CAUTION) == Look.STEADY, "an acknowledge does not cover an alarm that comes in after it");
        // window 0 clears: only it rings back
        s = AlarmSequence.step(s, new int[]{DARK, CAUTION, CAUTION});
        helper.assertTrue(AlarmSequence.look(s, 0, DARK) == Look.RINGBACK && AlarmSequence.look(s, 1, CAUTION) == Look.FLASHING
                && AlarmSequence.look(s, 2, CAUTION) == Look.STEADY, "a window clearing leaves the others as they were");
        // the last window a state holds works like the first, and numbers outside it are ignored
        int last = AlarmSequence.MAX_WINDOWS - 1;
        long t = AlarmSequence.step(0L, last, ALARM);
        helper.assertTrue(AlarmSequence.look(t, last, ALARM) == Look.FLASHING && AlarmSequence.look(AlarmSequence.acknowledge(t), last, ALARM) == Look.STEADY,
                "the last window flashes and is acknowledged like any other");
        helper.assertTrue(AlarmSequence.step(t, AlarmSequence.MAX_WINDOWS, ALARM) == t && AlarmSequence.step(t, -1, ALARM) == t,
                "a window number outside the row changes nothing");
        helper.assertTrue(AlarmSequence.level(t, 99) == DARK && !AlarmSequence.acknowledged(t, -3), "and reads as dark");
        // a level off the wire is clamped
        helper.assertTrue(AlarmSequence.level(AlarmSequence.step(0L, 2, 77), 2) == ALARM && AlarmSequence.step(0L, 2, -5) == 0L, "levels are clamped to dark..alarm");
        // the state a screen with no machine behind it uses: everything shown is steady
        for (int w = 0; w < AlarmSequence.MAX_WINDOWS; w++) {
            helper.assertTrue(AlarmSequence.look(AlarmSequence.ALL_ACKNOWLEDGED, w, ALARM) == Look.STEADY, "ALL_ACKNOWLEDGED shows window " + w + " steady");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theReactorAndTurbineWindowsLightFromTheFiguresTheirReadingsUse(GameTestHelper helper) {
        double inf = Double.POSITIVE_INFINITY;
        int[] quiet = ReactorAlarmWindows.levels(false, false, false, 0.874, 1008, 0, inf, 94.7, 0.002, 318, 137, 137);
        for (int w = 0; w < ReactorAlarmWindows.COUNT; w++) {
            helper.assertTrue(quiet[w] == DARK, "a healthy plant lights no window (" + w + ")");
        }
        int[] bad = ReactorAlarmWindows.levels(true, true, true, 1.12, 1301, 0.08, inf, -38.2, 1.04, 1214, 118, 137);
        helper.assertTrue(bad[ReactorAlarmWindows.SCRAM] == ALARM && bad[ReactorAlarmWindows.POWER] == CAUTION && bad[ReactorAlarmWindows.PRESS] == CAUTION
                        && bad[ReactorAlarmWindows.LEVEL] == ALARM && bad[ReactorAlarmWindows.PERIOD] == ALARM && bad[ReactorAlarmWindows.CLAD] == ALARM
                        && bad[ReactorAlarmWindows.ACCUM] == CAUTION, "the alarm state of the screen check lights all seven as the panel shows them");
        helper.assertTrue(ReactorAlarmWindows.scram(false, true, false) == CAUTION && ReactorAlarmWindows.scram(false, false, true) == CAUTION
                && ReactorAlarmWindows.scram(false, true, true) == DARK && ReactorAlarmWindows.scram(true, false, false) == ALARM,
                "SCRAM: amber for one channel, red for the scram signal");
        helper.assertTrue(ReactorAlarmWindows.power(1.0499) == DARK && ReactorAlarmWindows.power(1.05) == CAUTION && ReactorAlarmWindows.power(1.20) == ALARM, "POWER: 105 % and 120 %");
        helper.assertTrue(ReactorAlarmWindows.pressure(1249.9) == DARK && ReactorAlarmWindows.pressure(1250) == CAUTION && ReactorAlarmWindows.pressure(1375) == ALARM, "PRESS: 1250 and 1375 psig");
        helper.assertTrue(ReactorAlarmWindows.clad(999.9) == DARK && ReactorAlarmWindows.clad(1000) == CAUTION && ReactorAlarmWindows.clad(1200) == ALARM, "CLAD T: 1000 and 1200 C");
        helper.assertTrue(ReactorAlarmWindows.period(inf, 29.9, 0) == CAUTION && ReactorAlarmWindows.period(inf, 9.9, 0) == ALARM && ReactorAlarmWindows.period(inf, 30, 0) == DARK
                && ReactorAlarmWindows.period(-15, 94.7, 1.0) == ALARM, "PERIOD: 30 s, 10 s and 1.00 $");

        var T = TurbineAlarmWindows.class;
        helper.assertTrue(T != null && TurbineAlarmWindows.levels(0)[TurbineAlarmWindows.OIL_PRESS] == DARK, "no alarm bit, no window");
        int[] t = TurbineAlarmWindows.levels(1 | 4 | 256 | 64);
        helper.assertTrue(t[TurbineAlarmWindows.OIL_PRESS] == ALARM && t[TurbineAlarmWindows.OIL_LEVEL] == DARK && t[TurbineAlarmWindows.OIL_TEMP] == CAUTION
                && t[TurbineAlarmWindows.OIL_FLOW] == CAUTION && t[TurbineAlarmWindows.H2_PRESS] == CAUTION && t[TurbineAlarmWindows.BRG_TEMP] == DARK,
                "oil pressure red, oil temperature, low flow and hydrogen amber");
        helper.assertTrue(TurbineAlarmWindows.level(TurbineAlarmWindows.OIL_FLOW, 256 | 512) == ALARM, "very low oil flow is red");
        // the bits that are readings, not alarms (flow restricted, flow good), light nothing
        int[] none = TurbineAlarmWindows.levels(1024 | 2048);
        for (int w = 0; w < TurbineAlarmWindows.COUNT; w++) {
            helper.assertTrue(none[w] == DARK, "the restricted and good flow bits light no window (" + w + ")");
        }
        helper.succeed();
    }

    // ---------------------------------------------------------------
    // The reactor panel, end to end
    // ---------------------------------------------------------------

    private static final int SCRAM = ReactorAlarmWindows.SCRAM;

    private static ReactorControllerBlockEntity reactor(GameTestHelper helper, int index) throws Exception {
        var be = CompactCoreRegressionTests.build(helper.getLevel(), new BlockPos(53700 + 64 * index, 190, 53900), 5, 5, 8, false);
        helper.assertTrue(be.isFormed() && be.core() != null, "the fixture reactor did not form");
        be.resetScram();
        be.stepAlarmWindows();
        helper.assertTrue(!be.core().isScramActive() && be.alarmWindowLevels()[SCRAM] == DARK, "the fixture starts with the SCRAM window dark");
        return be;
    }

    private static ReactorPanelMenu panel(ReactorControllerBlockEntity be) {
        var player = FakePlayerFactory.getMinecraft((net.minecraft.server.level.ServerLevel) be.getLevel());
        return new ReactorPanelMenu(1, player.getInventory(), be.getBlockPos());
    }

    private static void press(ReactorPanelMenu menu, ReactorControllerBlockEntity be, int command, int a) {
        menu.handleCommand(FakePlayerFactory.getMinecraft((net.minecraft.server.level.ServerLevel) be.getLevel()), command, a, 0);
    }

    /** What a client reads from the server's snapshot of the panel. */
    private static ReactorPanelMenu synced(ReactorControllerBlockEntity be) throws Exception {
        var menu = panel(be);
        var writer = ReactorPanelMenu.class.getDeclaredMethod("writeSnapshot", FriendlyByteBuf.class);
        var reader = ReactorPanelMenu.class.getDeclaredMethod("readSnapshot", FriendlyByteBuf.class);
        writer.setAccessible(true);
        reader.setAccessible(true);
        var buf = new FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        try {
            writer.invoke(menu, buf);
            reader.invoke(menu, buf);
            if (buf.readableBytes() != 0) {
                throw new IllegalStateException("the panel snapshot was not read to its end: " + buf.readableBytes() + " bytes left");
            }
        } finally {
            buf.release();
        }
        return menu;
    }

    /** How the SCRAM window looks on a panel that has just had a snapshot: lit from the snapshot's readings, sequenced by its state. */
    private static Look scramWindow(ReactorPanelMenu seen) {
        return AlarmSequence.look(seen.alarmState, SCRAM, ReactorAlarmWindows.scram(seen.scramActive, seen.scramChannelA, seen.scramChannelB));
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void onePlayersAcknowledgeSteadiesTheWindowForEveryPlayerAndAClearedAlarmGoesDark(GameTestHelper helper) throws Exception {
        var be = reactor(helper, 0);
        var first = panel(be);
        var second = panel(be);
        helper.assertTrue(scramWindow(synced(be)) == Look.DARK, "no scram: the SCRAM window is dark");

        // a half scram: SCRAM comes in amber, and the very next snapshot shows it flashing (no server tick in between)
        press(first, be, ReactorPanelMenu.CMD_SCRAM_CHANNEL, ReactorControllerBlockEntity.SCRAM_CHANNEL_A);
        helper.assertTrue(scramWindow(synced(be)) == Look.FLASHING, "a new alarm flashes on a panel that has just opened");
        be.stepAlarmWindows();
        helper.assertTrue(AlarmSequence.level(be.alarmWindowState(), SCRAM) == CAUTION && !AlarmSequence.acknowledged(be.alarmWindowState(), SCRAM),
                "the controller holds SCRAM in at caution, not acknowledged");

        // the second player acknowledges: both panels read the same state from the controller, steady
        press(second, be, ReactorPanelMenu.CMD_ACKNOWLEDGE_ALARMS, 0);
        helper.assertTrue(AlarmSequence.acknowledged(be.alarmWindowState(), SCRAM), "Acknowledge is kept on the controller");
        helper.assertTrue(scramWindow(synced(be)) == Look.STEADY, "acknowledged by one player, the window is steady on every panel");

        // the other channel: a full scram, amber to red, is a new alarm
        press(first, be, ReactorPanelMenu.CMD_SCRAM_CHANNEL, ReactorControllerBlockEntity.SCRAM_CHANNEL_B);
        helper.assertTrue(be.core().isScramActive(), "both channels scram");
        helper.assertTrue(scramWindow(synced(be)) == Look.FLASHING, "the scram itself flashes although the half scram was acknowledged");
        press(first, be, ReactorPanelMenu.CMD_ACKNOWLEDGE_ALARMS, 0);
        helper.assertTrue(scramWindow(synced(be)) == Look.STEADY, "and is steady once acknowledged");
        helper.assertTrue(be.core().isScramActive() && be.manualScramChannelTripped(ReactorControllerBlockEntity.SCRAM_CHANNEL_A)
                && be.manualScramChannelTripped(ReactorControllerBlockEntity.SCRAM_CHANNEL_B), "Acknowledge changes lamps only: the scram and both channels are as they were");

        // reset: the condition clears, the window goes dark, and a later scram is new again
        press(first, be, ReactorPanelMenu.CMD_RESET_SCRAM, 0);
        helper.assertTrue(scramWindow(synced(be)) == Look.RINGBACK, "reset: the SCRAM window rings back");
        helper.assertTrue(AlarmSequence.level(be.alarmWindowState(), SCRAM) == DARK, "and the controller forgets the acknowledgement");
        press(first, be, ReactorPanelMenu.CMD_SCRAM, 0);
        helper.assertTrue(scramWindow(synced(be)) == Look.FLASHING, "the next scram flashes again");
        press(first, be, ReactorPanelMenu.CMD_RESET_SCRAM, 0);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void theControllerFollowsItsWindowsWithNoPanelOpenAndKeepsAnAcknowledgeOverSaveAndLoad(GameTestHelper helper) throws Exception {
        var be = reactor(helper, 1);
        var level = helper.getLevel();
        var pos = be.getBlockPos();
        var block = level.getBlockState(pos);
        // the saved form: the key is there exactly while a window is in
        var before = be.saveWithFullMetadata(level.registryAccess());
        helper.assertTrue(before.contains("AlarmWindows") == (be.alarmWindowState() != 0L), "AlarmWindows is saved only while a window is in");

        // acknowledged, then cleared and in again while nobody has the panel open: the controller's own tick sees both
        be.tripManualScramChannel(ReactorControllerBlockEntity.SCRAM_CHANNEL_A);
        be.acknowledgeAlarmWindows();
        helper.assertTrue(AlarmSequence.acknowledged(be.alarmWindowState(), SCRAM), "the half scram is acknowledged");
        var tick = ReactorControllerBlockEntity.class.getDeclaredMethod("tick", Level.class);
        tick.setAccessible(true);
        be.resetScram();
        tick.invoke(be, level);
        helper.assertTrue(AlarmSequence.level(be.alarmWindowState(), SCRAM) == DARK, "the controller's tick sees the alarm clear with no panel open");
        be.tripManualScramChannel(ReactorControllerBlockEntity.SCRAM_CHANNEL_A);
        tick.invoke(be, level);
        helper.assertTrue(AlarmSequence.level(be.alarmWindowState(), SCRAM) == CAUTION && !AlarmSequence.acknowledged(be.alarmWindowState(), SCRAM),
                "and sees it come in again, as a new alarm");
        helper.assertTrue(scramWindow(synced(be)) == Look.FLASHING, "so a panel opened afterwards shows it flashing, not steady from the old acknowledge");

        // an acknowledged window is still acknowledged after a save and a load
        be.acknowledgeAlarmWindows();
        long kept = be.alarmWindowState();
        var saved = be.saveWithFullMetadata(level.registryAccess());
        helper.assertTrue(saved.getLong("AlarmWindows") == kept && kept != 0L, "the state is saved while a window is in");
        level.removeBlockEntity(pos);
        be = (ReactorControllerBlockEntity) BlockEntity.loadStatic(pos, block, saved, level.registryAccess());
        level.setBlockEntity(be);
        var revalidate = ReactorControllerBlockEntity.class.getDeclaredMethod("revalidate", Level.class);
        revalidate.setAccessible(true);
        revalidate.invoke(be, level);
        helper.assertTrue(be.isFormed(), "the reactor did not form again after the reload");
        helper.assertTrue(AlarmSequence.acknowledged(be.alarmWindowState(), SCRAM), "the acknowledgement is still there after a reload");
        helper.assertTrue(scramWindow(synced(be)) == Look.STEADY, "and the panel shows the window steady");
        be.resetScram();
        helper.succeed();
    }
}
