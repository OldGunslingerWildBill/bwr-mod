package dev.bwr.mod.alarm;

import dev.bwr.mod.registry.BwrSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.neoforged.neoforge.registries.DeferredHolder;

import java.util.function.BiConsumer;

/**
 * The one-shot control-room sounds (docs/ALARM-SOUNDS.md): the acknowledge sound, the scram buzzer and the clicks of panel controls.
 * They are plain positional sounds played from the server where the thing happened ({@link ServerLevel#playSound}: players within
 * {@code 16 x volume} blocks hear them). An effect only: nothing reads anything back and no state is kept.
 */
public final class AlarmSounds {
    private AlarmSounds() { }

    /** The scram buzzer fills a control hall: a volume of 2 reaches 32 blocks. */
    public static final float SCRAM_VOLUME = 2.0f;
    public static final float ACKNOWLEDGE_VOLUME = 0.9f, BUTTON_VOLUME = 0.9f, RELAY_VOLUME = 0.6f, SWITCH_VOLUME = 0.5f, BREAKER_VOLUME = 1.0f;

    private static volatile BiConsumer<SoundEvent, BlockPos> observer;
    /** Tests: told of every sound this class plays (or {@code null}). */
    public static void setObserver(BiConsumer<SoundEvent, BlockPos> next) {
        observer = next;
    }

    /**
     * Plays {@code sound} at the block with a seed of its own: {@link ServerLevel#playSound} would draw one number from the level's random
     * for the seed, and a click must never change the dice the plant's physics throws (a breaker closing on a stalled shaft draws its destruct
     * speed from that random).
     */
    private static void play(ServerLevel level, BlockPos pos, DeferredHolder<SoundEvent, SoundEvent> sound, float volume) {
        play(level, pos, sound, volume, 1.0f);
    }

    private static void play(ServerLevel level, BlockPos pos, DeferredHolder<SoundEvent, SoundEvent> sound, float volume, float pitch) {
        var seen = observer;
        if (seen != null) {
            seen.accept(sound.get(), pos.immutable());
        }
        level.playSeededSound(null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, sound, SoundSource.BLOCKS, volume, pitch, pos.asLong());
    }

    /** Someone pressed Acknowledge and it silenced or steadied something. */
    public static void acknowledge(ServerLevel level, BlockPos pos) {
        play(level, pos, BwrSounds.ALARM_ACKNOWLEDGE, ACKNOWLEDGE_VOLUME);
    }

    /** An annunciator button was pressed: ACK, RESET, SILENCE or TEST on the control module, or a pushbutton with the ACK or RESET role (and it was not an Acknowledge that changed something: that sound starts with the same click). */
    public static void buttonClick(ServerLevel level, BlockPos pos) {
        play(level, pos, BwrSounds.PANEL_BUTTON_CLICK, BUTTON_VOLUME);
    }

    /** The reactor scrammed. */
    public static void scram(ServerLevel level, BlockPos pos) {
        play(level, pos, BwrSounds.SCRAM_BUZZER, SCRAM_VOLUME);
    }

    /** A protective relay tripped or was reset. */
    public static void relay(ServerLevel level, BlockPos pos) {
        play(level, pos, BwrSounds.RELAY_CLICK, RELAY_VOLUME);
    }

    /** A relay refused a reset (its trip condition is still there): the same click, low and short. */
    public static void refused(ServerLevel level, BlockPos pos) {
        play(level, pos, BwrSounds.RELAY_CLICK, RELAY_VOLUME, 0.6f);
    }

    /** A control switch handle was turned into its left or right position. */
    public static void switchDetent(ServerLevel level, BlockPos pos) {
        play(level, pos, BwrSounds.CONTROL_SWITCH_DETENT, SWITCH_VOLUME);
    }

    /** A control switch handle went back to the middle (the spring return, or a turn back by hand). */
    public static void switchReturn(ServerLevel level, BlockPos pos) {
        play(level, pos, BwrSounds.CONTROL_SWITCH_RETURN, SWITCH_VOLUME);
    }

    /** The Reactor Mode Switch handle was turned clockwise (toward RUN): the heavy clunk of a big cam switch. */
    public static void modeSwitchTurn(ServerLevel level, BlockPos pos) {
        play(level, pos, BwrSounds.MODE_SWITCH_TURN, SWITCH_VOLUME);
    }

    /** The Reactor Mode Switch handle was turned back counter-clockwise (toward SHUTDOWN): its lighter click. */
    public static void modeSwitchReturn(ServerLevel level, BlockPos pos) {
        play(level, pos, BwrSounds.MODE_SWITCH_RETURN, SWITCH_VOLUME);
    }

    public static void breakerClose(ServerLevel level, BlockPos pos) {
        play(level, pos, BwrSounds.BREAKER_CLOSE, BREAKER_VOLUME);
    }

    public static void breakerTrip(ServerLevel level, BlockPos pos) {
        play(level, pos, BwrSounds.BREAKER_TRIP, BREAKER_VOLUME);
    }
}
