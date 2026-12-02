package dev.bwr.mod.devtest;

import dev.bwr.mod.gui.ReactorPanelMenu;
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
 * The reactor panel's manual scram: two pushbuttons, one for each trip channel. A press trips its channel on the
 * controller (the server), where it seals in; the reactor scrams when both are tripped; the panel's Reset clears both.
 * The commands are sent as the screen sends them, through {@link ReactorPanelMenu#handleCommand}.
 */
@GameTestHolder("bwrgui")
@PrefixGameTestTemplate(false)
public final class ManualScramChannelTests {
    private ManualScramChannelTests() {
    }

    private static final int A = ReactorControllerBlockEntity.SCRAM_CHANNEL_A, B = ReactorControllerBlockEntity.SCRAM_CHANNEL_B;

    /** A formed 5 x 5 reactor at its own origin, with no scram and no channel tripped. */
    private static ReactorControllerBlockEntity reactor(GameTestHelper helper, int index) throws Exception {
        var be = CompactCoreRegressionTests.build(helper.getLevel(), new BlockPos(53700 + 64 * index, 190, 53700), 5, 5, 8, false);
        helper.assertTrue(be.isFormed() && be.core() != null, "the fixture reactor did not form");
        be.resetScram();
        helper.assertTrue(!be.core().isScramActive() && !be.manualScramChannelTripped(A) && !be.manualScramChannelTripped(B),
                "the fixture starts with no scram and no channel tripped");
        return be;
    }

    /** A panel menu for the reactor, as one player has it open. */
    private static ReactorPanelMenu panel(ReactorControllerBlockEntity be) {
        var player = FakePlayerFactory.getMinecraft((net.minecraft.server.level.ServerLevel) be.getLevel());
        return new ReactorPanelMenu(1, player.getInventory(), be.getBlockPos());
    }

    private static void press(ReactorPanelMenu menu, ReactorControllerBlockEntity be, int command, int a) {
        menu.handleCommand(FakePlayerFactory.getMinecraft((net.minecraft.server.level.ServerLevel) be.getLevel()), command, a, 0);
    }

    /** What the client reads from the server's snapshot of the panel. */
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

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void oneScramButtonAloneTripsItsChannelAndDoesNotScram(GameTestHelper helper) throws Exception {
        var be = reactor(helper, 0);
        int notch = be.rods() == null ? -1 : be.rods().getNotchLabel(0);
        press(panel(be), be, ReactorPanelMenu.CMD_SCRAM_CHANNEL, A);
        helper.assertTrue(be.manualScramChannelTripped(A), "SCRAM A trips channel A");
        helper.assertTrue(!be.manualScramChannelTripped(B), "and leaves channel B alone");
        helper.assertTrue(!be.core().isScramActive(), "a half scram does not scram the reactor");
        // pressing the same button again changes nothing: it is still only one channel
        press(panel(be), be, ReactorPanelMenu.CMD_SCRAM_CHANNEL, A);
        helper.assertTrue(!be.core().isScramActive() && !be.manualScramChannelTripped(B), "SCRAM A twice is still a half scram");
        helper.assertTrue(be.rods() == null || be.rods().getNotchLabel(0) == notch, "and no rod is told to move");
        // the panel shows it: the server's snapshot carries the tripped channel
        var seen = synced(be);
        helper.assertTrue(seen.scramChannelA && !seen.scramChannelB && !seen.scramActive, "the panel shows channel A tripped, B not, and no scram");
        // a channel that does not exist is ignored
        press(panel(be), be, ReactorPanelMenu.CMD_SCRAM_CHANNEL, 7);
        helper.assertTrue(!be.core().isScramActive() && !be.manualScramChannelTripped(B), "a channel number off the wire that is neither A nor B does nothing");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void bothScramButtonsScramWhicheverIsPressedFirstAndWhoeverPressesThem(GameTestHelper helper) throws Exception {
        var be = reactor(helper, 1);
        // two players, each with the panel open, press one button each
        var first = panel(be);
        var second = panel(be);
        press(first, be, ReactorPanelMenu.CMD_SCRAM_CHANNEL, B);
        helper.assertTrue(!be.core().isScramActive(), "B alone does not scram");
        press(second, be, ReactorPanelMenu.CMD_SCRAM_CHANNEL, A);
        helper.assertTrue(be.manualScramChannelTripped(A) && be.manualScramChannelTripped(B), "both channels are tripped");
        helper.assertTrue(be.core().isScramActive(), "both channels tripped scram the reactor");
        var seen = synced(be);
        helper.assertTrue(seen.scramChannelA && seen.scramChannelB && seen.scramActive, "the panel shows both channels and the scram");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void resetClearsAHalfScramAndAFullOne(GameTestHelper helper) throws Exception {
        var be = reactor(helper, 2);
        var menu = panel(be);
        press(menu, be, ReactorPanelMenu.CMD_SCRAM_CHANNEL, A);
        press(menu, be, ReactorPanelMenu.CMD_RESET_SCRAM, 0);
        helper.assertTrue(!be.manualScramChannelTripped(A) && !be.manualScramChannelTripped(B), "Reset clears the half scram");
        // so the other button alone is again only a half scram
        press(menu, be, ReactorPanelMenu.CMD_SCRAM_CHANNEL, B);
        helper.assertTrue(!be.core().isScramActive(), "after a reset, B alone does not scram: A did not stay tripped");
        press(menu, be, ReactorPanelMenu.CMD_SCRAM_CHANNEL, A);
        helper.assertTrue(be.core().isScramActive(), "A and B scram");
        press(menu, be, ReactorPanelMenu.CMD_RESET_SCRAM, 0);
        helper.assertTrue(!be.manualScramChannelTripped(A) && !be.manualScramChannelTripped(B), "Reset clears both channels after a scram");
        helper.assertTrue(!be.core().isScramActive(), "and resets the scram signal, as it always did");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void aHalfScramSurvivesSaveAndLoadAndTheOldScramCommandIsWhatItWas(GameTestHelper helper) throws Exception {
        var be = reactor(helper, 3);
        var level = helper.getLevel();
        var pos = be.getBlockPos();
        var block = level.getBlockState(pos);
        var clean = be.saveWithFullMetadata(level.registryAccess());
        helper.assertTrue(!clean.contains("ManualScramA") && !clean.contains("ManualScramB"), "a reactor with no channel tripped saves no new key");

        press(panel(be), be, ReactorPanelMenu.CMD_SCRAM_CHANNEL, B);
        var saved = be.saveWithFullMetadata(level.registryAccess());
        helper.assertTrue(saved.getBoolean("ManualScramB") && !saved.contains("ManualScramA"), "the tripped channel is saved, the other is not written");
        level.removeBlockEntity(pos);
        be = (ReactorControllerBlockEntity) BlockEntity.loadStatic(pos, block, saved, level.registryAccess());
        level.setBlockEntity(be);
        var revalidate = ReactorControllerBlockEntity.class.getDeclaredMethod("revalidate", Level.class);
        revalidate.setAccessible(true);
        revalidate.invoke(be, level);
        helper.assertTrue(be.isFormed(), "the reactor did not form again after the reload");
        helper.assertTrue(be.manualScramChannelTripped(B) && !be.manualScramChannelTripped(A), "the half scram is still there after a reload");
        helper.assertTrue(!be.core().isScramActive(), "and it is still only a half scram");
        press(panel(be), be, ReactorPanelMenu.CMD_SCRAM_CHANNEL, A);
        helper.assertTrue(be.core().isScramActive(), "the other button, pressed after the reload, scrams");

        // the single scram command (what a panel binding, redstone or a computer reaches) scrams at once and trips no channel
        press(panel(be), be, ReactorPanelMenu.CMD_RESET_SCRAM, 0);
        press(panel(be), be, ReactorPanelMenu.CMD_SCRAM, 0);
        helper.assertTrue(be.core().isScramActive(), "the old scram command still scrams by itself");
        helper.assertTrue(!be.manualScramChannelTripped(A) && !be.manualScramChannelTripped(B), "and trips neither manual channel");
        press(panel(be), be, ReactorPanelMenu.CMD_RESET_SCRAM, 0);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void everyScramResetClearsTheManualChannelsNotOnlyThePanelButton(GameTestHelper helper) throws Exception {
        var be = reactor(helper, 4);
        var level = helper.getLevel();
        // the reset_scram command: what a panel binding and a redstone input send
        press(panel(be), be, ReactorPanelMenu.CMD_SCRAM_CHANNEL, A);
        helper.assertTrue(be.manualScramChannelTripped(A), "channel A is tripped");
        var provider = dev.bwr.mod.signal.SignalProviders.at(level, be.getBlockPos());
        helper.assertTrue(provider != null && provider.command("reset_scram", 1), "the reactor takes the reset_scram command");
        helper.assertTrue(!be.manualScramChannelTripped(A) && !be.manualScramChannelTripped(B), "the reset_scram command clears the half scram");
        press(panel(be), be, ReactorPanelMenu.CMD_SCRAM_CHANNEL, B);
        helper.assertTrue(!be.core().isScramActive(), "so B alone, afterwards, is only a half scram");

        // the call a computer's resetScram() makes
        helper.assertTrue(dev.bwr.mod.signal.DeviceCommands.reactorResetScram(be), "the computer's reset is accepted on a formed reactor");
        helper.assertTrue(!be.manualScramChannelTripped(B), "a computer's resetScram() clears the half scram");

        // both tripped (a scram), reset from a computer: the channels and the scram signal are both cleared
        press(panel(be), be, ReactorPanelMenu.CMD_SCRAM_CHANNEL, A);
        press(panel(be), be, ReactorPanelMenu.CMD_SCRAM_CHANNEL, B);
        helper.assertTrue(be.core().isScramActive(), "A and B scram");
        dev.bwr.mod.signal.DeviceCommands.reactorResetScram(be);
        helper.assertTrue(!be.core().isScramActive() && !be.manualScramChannelTripped(A) && !be.manualScramChannelTripped(B),
                "one reset: the scram signal and both channels");
        // and the panel no longer shows a lit button
        var seen = synced(be);
        helper.assertTrue(!seen.scramChannelA && !seen.scramChannelB, "the panel shows neither channel tripped");
        helper.succeed();
    }

    // ---------------------------------------------------------------
    // The PERIOD annunciator window
    // ---------------------------------------------------------------

    @GameTest(template = "empty")
    public static void thePeriodWindowIsAmberUnderThirtySecondsRedUnderTenOrPromptCriticalAndDarkOtherwise(GameTestHelper helper) {
        PeriodWindow.run(helper);
    }

    /**
     * Kept in its own class: the test touches client-package types (its lambda's synthetic method returns
     * {@code BwrStyle.Status}), and a dedicated server that registers this holder must not load them. A nested class is
     * only loaded when the test runs (see ServerBootCheck).
     */
    private static final class PeriodWindow {
        private PeriodWindow() {
        }

        static void run(GameTestHelper helper) {
            var none = dev.bwr.mod.gui.client.style.BwrStyle.Status.NONE;
            var caution = dev.bwr.mod.gui.client.style.BwrStyle.Status.CAUTION;
            var alarm = dev.bwr.mod.gui.client.style.BwrStyle.Status.ALARM;
            double inf = Double.POSITIVE_INFINITY;
            helper.assertTrue(dev.bwr.mod.gui.client.ReactorPeriodAlarm.CAUTION_SECONDS == 30.0 && dev.bwr.mod.gui.client.ReactorPeriodAlarm.ALARM_SECONDS == 10.0,
                    "the limits are 30 s and 10 s");
            java.util.function.Function<double[], dev.bwr.mod.gui.client.style.BwrStyle.Status> lit =
                    v -> dev.bwr.mod.gui.client.ReactorPeriodAlarm.status(v[0], v[1], v[2]);
            helper.assertTrue(lit.apply(new double[]{inf, 94.7, 0.0}) == none, "a 94.7 s period is dark");
            helper.assertTrue(lit.apply(new double[]{inf, inf, 0.0}) == none, "a steady flux is dark");
            helper.assertTrue(lit.apply(new double[]{inf, 30.0, 0.0}) == none, "exactly 30 s is not shorter than 30 s");
            helper.assertTrue(lit.apply(new double[]{inf, 29.9, 0.0}) == caution, "under 30 s is amber");
            helper.assertTrue(lit.apply(new double[]{inf, 10.0, 0.0}) == caution, "exactly 10 s is still amber");
            helper.assertTrue(lit.apply(new double[]{inf, 9.9, 0.0}) == alarm, "under 10 s is red");
            helper.assertTrue(lit.apply(new double[]{22.0, inf, 0.0}) == caution, "the source range channel lights it too");
            helper.assertTrue(lit.apply(new double[]{-15.0, 8.0, 0.0}) == alarm, "a saturated channel's negative period does not hide the other's short one");
            helper.assertTrue(lit.apply(new double[]{-38.2, -38.2, -8.0}) == none, "the negative period after a scram is dark");
            helper.assertTrue(lit.apply(new double[]{Double.NaN, Double.NaN, 0.0}) == none, "no reading is dark");
            helper.assertTrue(lit.apply(new double[]{inf, 94.7, 1.0}) == alarm, "prompt critical (1.00 $) is red whatever the channels show");
            helper.assertTrue(lit.apply(new double[]{inf, 94.7, 0.99}) == none, "0.99 $ with a long period is dark");
            String amber = dev.bwr.mod.gui.client.ReactorPeriodAlarm.meaning(inf, 22.04, 0.2);
            helper.assertTrue(amber.contains("22.0 s") && amber.contains("30 s") && amber.contains("IRM"), "the tooltip gives the period and the limit it is past: " + amber);
            String red = dev.bwr.mod.gui.client.ReactorPeriodAlarm.meaning(6.5, inf, 0.2);
            helper.assertTrue(red.contains("6.5 s") && red.contains("10 s") && red.contains("SRM"), "and for the short-period limit: " + red);
            String prompt = dev.bwr.mod.gui.client.ReactorPeriodAlarm.meaning(inf, -38.2, 1.04);
            helper.assertTrue(prompt.contains("1.04 $") && prompt.contains("prompt critical"), "and says when it is prompt critical: " + prompt);
            helper.succeed();
        }
    }
}
