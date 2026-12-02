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
        be.resetManualScram();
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
}
