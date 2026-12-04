package dev.bwr.mod.devtest;

import dev.bwr.mod.alarm.AlarmHornPayload;
import dev.bwr.mod.alarm.AlarmHorns;
import dev.bwr.mod.alarm.AlarmSounds;
import dev.bwr.mod.gui.AlarmSequence;
import dev.bwr.mod.reactor.ReactorControllerBlockEntity;
import dev.bwr.mod.registry.BwrSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * The annunciator horn, the acknowledge sound and the scram buzzer of a reactor controller (docs/ALARM-SOUNDS.md): the horn starts on a
 * new alarm window and on nothing else, stops on Acknowledge and when the alarm clears, there is one per machine, and a saved alarm
 * makes no sound on load. (The panel half is in {@link PanelInputTests}, the turbine half in {@link TurbineAuxTests}.) Server logic only:
 * the packets are captured, no sound is played.
 */
@GameTestHolder("bwrgui")
@PrefixGameTestTemplate(false)
public final class AlarmHornTests {
    private AlarmHornTests() {
    }

    /**
     * Captures what the horns send and what the one-shot sounds play at {@code watched} (other tests in the level may sound horns of their
     * own, so only this block's are kept), and puts everything back afterwards. Each test is in a batch of its own: the sender is global.
     */
    private static final class Capture implements AutoCloseable {
        final List<AlarmHornPayload> sent = new ArrayList<>();
        final List<String> played = new ArrayList<>();
        private final AlarmHorns.Sender old;

        Capture(BlockPos watched) {
            AlarmHorns.clearAll();
            old = AlarmHorns.setSender((level, payload, range) -> {
                if (payload.key() == watched.asLong()) {
                    sent.add(payload);
                }
            });
            AlarmSounds.setObserver((sound, pos) -> {
                if (pos.equals(watched)) {
                    played.add(sound.getLocation().getPath());
                }
            });
        }

        long count(String sound) {
            return played.stream().filter(sound::equals).count();
        }

        @Override
        public void close() {
            AlarmSounds.setObserver(null);
            AlarmHorns.setSender(old);
            AlarmHorns.clearAll();
        }
    }

    private static ReactorControllerBlockEntity reactor(GameTestHelper helper, int index) throws Exception {
        var be = CompactCoreRegressionTests.build(helper.getLevel(), new BlockPos(57700 + 64 * index, 190, 57900), 5, 5, 8, false);
        helper.assertTrue(be.isFormed() && be.core() != null, "the fixture reactor did not form");
        be.resetScram();
        be.stepAlarmWindows();
        return be;
    }

    @GameTest(template = "empty", batch = "alarm_horn_a")
    public static void theHornStartsOnANewAlarmWindowAndNothingElse(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1)); // a loaded chunk: the repeat drops a horn whose block is not loaded
        try (var capture = new Capture(pos)) {
            long dark = 0L;
            long amber = AlarmSequence.step(dark, 3, AlarmSequence.CAUTION);
            long acknowledged = AlarmSequence.acknowledge(amber);
            AlarmHorns.windows(level, pos, dark, dark, () -> true);
            helper.assertTrue(!AlarmHorns.sounding(level, pos), "a state that did not change starts nothing, whatever it holds");
            AlarmHorns.windows(level, pos, amber, amber, () -> true);
            helper.assertTrue(!AlarmHorns.sounding(level, pos), "a saved alarm that is already in starts nothing on load");
            AlarmHorns.windows(level, pos, dark, amber, () -> true);
            helper.assertTrue(AlarmHorns.sounding(level, pos) && capture.sent.size() == 1 && capture.sent.get(0).on(), "a new window starts the horn and tells the clients");
            long second = AlarmSequence.step(amber, 5, AlarmSequence.ALARM);
            AlarmHorns.windows(level, pos, amber, second, () -> true);
            helper.assertTrue(AlarmHorns.sounding(level, pos) && capture.sent.size() == 1, "a second window while it sounds is the same horn, not another");
            AlarmHorns.windows(level, pos, second, AlarmSequence.acknowledge(second), () -> true);
            helper.assertTrue(!AlarmHorns.sounding(level, pos) && !capture.sent.get(capture.sent.size() - 1).on(), "when none is unacknowledged the horn stops and the clients are told");
            AlarmHorns.windows(level, pos, amber, acknowledged, () -> true);
            helper.assertTrue(!AlarmHorns.sounding(level, pos), "acknowledging again changes nothing");
            AlarmHorns.windows(level, pos, dark, amber, () -> false);
            helper.assertTrue(AlarmHorns.sounding(level, pos), "a horn started");
            AlarmHorns.step();
            helper.assertTrue(!AlarmHorns.sounding(level, pos), "a horn whose owner no longer wants it (a broken block) stops at the next repeat");
            AlarmHorns.windows(level, pos, dark, amber, () -> true);
            int before = capture.sent.size();
            AlarmHorns.step();
            helper.assertTrue(capture.sent.size() == before + 1 && capture.sent.get(before).on(), "a sounding horn repeats its on once per pass, so a client that joined late hears it");
            AlarmHorns.windows(level, pos, amber, dark, () -> true);
            helper.assertTrue(!AlarmHorns.sounding(level, pos), "a window that clears with nothing unacknowledged left stops the horn");
            helper.succeed();
        }
    }

    @GameTest(template = "empty", batch = "alarm_horn_b", timeoutTicks = 400)
    public static void aReactorHornSoundsOnANewAlarmStopsOnAcknowledgeAndOnClearAndSoundsNothingOnLoad(GameTestHelper helper) throws Exception {
        var be = reactor(helper, 0);
        var level = helper.getLevel();
        var pos = be.getBlockPos();
        try (var capture = new Capture(pos)) {
            be.stepAlarmWindows();
            helper.assertTrue(!AlarmHorns.sounding(level, pos) && capture.sent.isEmpty() && capture.played.isEmpty(), "a quiet plant sounds nothing");

            be.tripManualScramChannel(ReactorControllerBlockEntity.SCRAM_CHANNEL_A);
            be.stepAlarmWindows();
            helper.assertTrue(AlarmHorns.sounding(level, pos), "a new alarm window sounds the controller's horn");
            helper.assertTrue(capture.sent.size() == 1 && capture.sent.get(0).key() == pos.asLong() && capture.sent.get(0).on(), "once, keyed by the controller");
            for (int i = 0; i < 40; i++) {
                be.stepAlarmWindows();
            }
            helper.assertTrue(capture.sent.size() == 1, "the controller's every-tick step does not start it again");

            be.acknowledgeAlarmWindows();
            helper.assertTrue(!AlarmHorns.sounding(level, pos) && !capture.sent.get(capture.sent.size() - 1).on(), "Acknowledge stops the horn");
            helper.assertTrue(capture.count("alarm_acknowledge") == 1, "and plays the acknowledge sound once");
            be.acknowledgeAlarmWindows();
            helper.assertTrue(capture.count("alarm_acknowledge") == 1, "Acknowledge with nothing to acknowledge makes no sound");

            // an alarm that clears before anyone acknowledges it: the window goes dark and the horn stops
            be.resetScram();
            be.stepAlarmWindows();
            be.tripManualScramChannel(ReactorControllerBlockEntity.SCRAM_CHANNEL_A);
            be.stepAlarmWindows();
            helper.assertTrue(AlarmHorns.sounding(level, pos), "in again it is new: the horn sounds again");
            be.resetScram();
            be.stepAlarmWindows();
            helper.assertTrue(!AlarmHorns.sounding(level, pos), "cleared unacknowledged, the window is dark and the horn stops");

            // a saved, unacknowledged alarm makes no sound when the world loads
            be.tripManualScramChannel(ReactorControllerBlockEntity.SCRAM_CHANNEL_A);
            be.stepAlarmWindows();
            helper.assertTrue(AlarmHorns.sounding(level, pos), "a horn sounds for the alarm about to be saved");
            AlarmHorns.clearAll(); // the server restarts: horns are not saved
            capture.sent.clear();
            capture.played.clear();
            var block = level.getBlockState(pos);
            var saved = be.saveWithFullMetadata(level.registryAccess());
            helper.assertTrue(AlarmSequence.anyUnacknowledged(saved.getLong("AlarmWindows")), "the saved state has an unacknowledged alarm in it");
            level.removeBlockEntity(pos);
            var loaded = (ReactorControllerBlockEntity) BlockEntity.loadStatic(pos, block, saved, level.registryAccess());
            level.setBlockEntity(loaded);
            var revalidate = ReactorControllerBlockEntity.class.getDeclaredMethod("revalidate", Level.class);
            revalidate.setAccessible(true);
            revalidate.invoke(loaded, level);
            for (int i = 0; i < 5; i++) {
                loaded.stepAlarmWindows();
            }
            helper.assertTrue(AlarmSequence.anyUnacknowledged(loaded.alarmWindowState()), "the loaded controller still has the alarm unacknowledged");
            helper.assertTrue(!AlarmHorns.sounding(level, pos) && capture.sent.isEmpty() && capture.played.isEmpty(), "and loading it sounds no horn and plays no sound");
            loaded.resetScram();
            helper.succeed();
        }
    }

    @GameTest(template = "empty", batch = "alarm_horn_c", timeoutTicks = 400)
    public static void theScramBuzzerPlaysOnceWhenTheScramComesInAndNotOnLoad(GameTestHelper helper) throws Exception {
        var be = reactor(helper, 1);
        try (var capture = new Capture(be.getBlockPos())) {
            be.stepAlarmWindows();
            helper.assertTrue(capture.count("scram_buzzer") == 0, "no scram, no buzzer");
            be.tripManualScramChannel(ReactorControllerBlockEntity.SCRAM_CHANNEL_A);
            be.stepAlarmWindows();
            helper.assertTrue(capture.count("scram_buzzer") == 0, "a half scram (one channel) is not a scram: no buzzer");
            be.tripManualScramChannel(ReactorControllerBlockEntity.SCRAM_CHANNEL_B);
            be.stepAlarmWindows();
            helper.assertTrue(be.core().isScramActive(), "both channels scram the reactor");
            helper.assertTrue(capture.count("scram_buzzer") == 1, "the scram sounds the buzzer once");
            for (int i = 0; i < 40; i++) {
                be.stepAlarmWindows();
            }
            helper.assertTrue(capture.count("scram_buzzer") == 1, "and not again while it lasts");
            be.resetScram();
            be.stepAlarmWindows();
            be.tripManualScramChannel(ReactorControllerBlockEntity.SCRAM_CHANNEL_A);
            be.tripManualScramChannel(ReactorControllerBlockEntity.SCRAM_CHANNEL_B);
            be.stepAlarmWindows();
            helper.assertTrue(capture.count("scram_buzzer") == 2, "the next scram sounds it again");
            helper.assertTrue(BwrSounds.SCRAM_BUZZER.get().getLocation().getPath().equals("scram_buzzer"), "it is the registered scram buzzer");
            be.resetScram();
            helper.succeed();
        }
    }
    private static AlarmHornPayload last(java.util.List<AlarmHornPayload> sent, boolean ringback) {
        for (int i = sent.size() - 1; i >= 0; i--) {
            if (sent.get(i).ringback() == ringback) {
                return sent.get(i);
            }
        }
        return null;
    }

    @GameTest(template = "empty", batch = "alarm_horn_f", timeoutTicks = 400)
    public static void aClearedWindowRingsBackUntilAcknowledgedAndComesBackAsANewAlarm(GameTestHelper helper) throws Exception {
        var be = reactor(helper, 2);
        var level = helper.getLevel();
        var pos = be.getBlockPos();
        int scram = dev.bwr.mod.gui.ReactorAlarmWindows.SCRAM;
        try (var capture = new Capture(pos)) {
            be.stepAlarmWindows();
            be.tripManualScramChannel(ReactorControllerBlockEntity.SCRAM_CHANNEL_A);
            be.stepAlarmWindows();
            helper.assertTrue(AlarmHorns.sounding(level, pos) && !AlarmHorns.ringing(level, pos), "a new alarm sounds the horn, not the ring-back bell");
            be.acknowledgeAlarmWindows();
            helper.assertTrue(!AlarmHorns.sounding(level, pos) && !AlarmHorns.ringing(level, pos), "acknowledged: quiet, and no bell: the alarm is still in");

            // the condition clears: ring-back, slow flash, the bell rings (repeats every second) until Acknowledge
            be.resetScram();
            be.stepAlarmWindows();
            helper.assertTrue(AlarmSequence.ringback(be.alarmWindowState(), scram)
                    && AlarmSequence.look(be.alarmWindowState(), scram, AlarmSequence.DARK) == AlarmSequence.Look.RINGBACK, "the cleared window rings back");
            helper.assertTrue(AlarmHorns.ringing(level, pos) && !AlarmHorns.sounding(level, pos), "and the bell rings, not the horn");
            var on = last(capture.sent, true);
            helper.assertTrue(on != null && on.on() && on.key() == pos.asLong(), "the clients are told, once, as a ring-back loop");
            int told = capture.sent.size();
            for (int i = 0; i < 40; i++) {
                be.stepAlarmWindows();
            }
            helper.assertTrue(capture.sent.size() == told && AlarmHorns.ringing(level, pos), "the every-tick step does not start it again");
            AlarmHorns.step();
            helper.assertTrue(capture.sent.size() == told + 1 && last(capture.sent, true).on(), "each repeat tells the clients again, so a client that joined late hears it");
            helper.assertTrue(capture.count("alarm_acknowledge") == 1, "ringing back is not an acknowledge");

            // Acknowledge: dark and silent
            be.acknowledgeAlarmWindows();
            helper.assertTrue(be.alarmWindowState() == 0L && !AlarmHorns.ringing(level, pos) && !last(capture.sent, true).on(), "Acknowledge takes the ring-back window dark and stops the bell");
            helper.assertTrue(capture.count("alarm_acknowledge") == 2, "and plays the acknowledge sound");

            // a window that clears unacknowledged rings back too, and the horn stops
            be.tripManualScramChannel(ReactorControllerBlockEntity.SCRAM_CHANNEL_A);
            be.stepAlarmWindows();
            helper.assertTrue(AlarmHorns.sounding(level, pos), "in again: the horn");
            be.resetScram();
            be.stepAlarmWindows();
            helper.assertTrue(!AlarmHorns.sounding(level, pos) && AlarmHorns.ringing(level, pos), "cleared unacknowledged: the horn stops and the bell rings");

            // the condition comes back while ringing back: a new alarm (horn, fast flash), no bell
            be.tripManualScramChannel(ReactorControllerBlockEntity.SCRAM_CHANNEL_A);
            be.stepAlarmWindows();
            helper.assertTrue(AlarmSequence.level(be.alarmWindowState(), scram) == AlarmSequence.CAUTION && !AlarmSequence.ringback(be.alarmWindowState(), scram)
                    && AlarmSequence.look(be.alarmWindowState(), scram, AlarmSequence.CAUTION) == AlarmSequence.Look.FLASHING, "in again while ringing back is a new alarm: it flashes");
            helper.assertTrue(AlarmHorns.sounding(level, pos) && !AlarmHorns.ringing(level, pos), "the horn sounds and the bell stops");
            be.resetScram();
            be.stepAlarmWindows();
            be.acknowledgeAlarmWindows();
            helper.succeed();
        }
    }

    @GameTest(template = "empty", batch = "alarm_horn_h", timeoutTicks = 400)
    public static void aWindowRingingBackSurvivesSaveAndLoadSilently(GameTestHelper helper) throws Exception {
        var be = reactor(helper, 3);
        var level = helper.getLevel();
        var pos = be.getBlockPos();
        int scram = dev.bwr.mod.gui.ReactorAlarmWindows.SCRAM;
        try (var capture = new Capture(pos)) {
            be.tripManualScramChannel(ReactorControllerBlockEntity.SCRAM_CHANNEL_A);
            be.stepAlarmWindows();
            be.resetScram();
            be.stepAlarmWindows();
            helper.assertTrue(AlarmHorns.ringing(level, pos), "ringing back before the save");
            long state = be.alarmWindowState();
            var block = level.getBlockState(pos);
            var saved = be.saveWithFullMetadata(level.registryAccess());
            helper.assertTrue(saved.getLong("AlarmWindows") == state && AlarmSequence.ringback(state, scram), "ring-back is saved with the window state");
            AlarmHorns.clearAll(); // the server restarts
            capture.sent.clear();
            level.removeBlockEntity(pos);
            var loaded = (ReactorControllerBlockEntity) BlockEntity.loadStatic(pos, block, saved, level.registryAccess());
            level.setBlockEntity(loaded);
            var revalidate = ReactorControllerBlockEntity.class.getDeclaredMethod("revalidate", Level.class);
            revalidate.setAccessible(true);
            revalidate.invoke(loaded, level);
            for (int i = 0; i < 5; i++) {
                loaded.stepAlarmWindows();
            }
            helper.assertTrue(loaded.alarmWindowState() == state, "the loaded controller is still ringing back");
            helper.assertTrue(!AlarmHorns.ringing(level, pos) && !AlarmHorns.sounding(level, pos) && capture.sent.isEmpty(), "and the load starts no bell and no horn");
            loaded.acknowledgeAlarmWindows();
            helper.assertTrue(loaded.alarmWindowState() == 0L, "Acknowledge takes it dark");
            helper.succeed();
        }
    }
}
