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
    public static final float ACKNOWLEDGE_VOLUME = 0.9f, RELAY_VOLUME = 0.6f, SWITCH_VOLUME = 0.5f, BREAKER_VOLUME = 1.0f;

    private static volatile BiConsumer<SoundEvent, BlockPos> observer;
    /** The game time at which each place last dinged: one ding per place per tick, however many windows cleared. */
    private static final java.util.Map<Long, Long> LAST_CLEAR = new java.util.HashMap<>();

    /**
     * An alarm cleared at {@code pos} (the key block of the machine or panel group, where its horn sounds): one ding to the players within the
     * horn's hearing distance, at most once per place per game tick. The client plays it ({@link AlarmClearPayload}) at its horn volume option.
     * Plain effect: nothing is read back.
     */
    public static void clear(ServerLevel level, BlockPos pos) {
        long now = level.getGameTime();
        long key = level.dimension().location().hashCode() * 31L ^ pos.asLong();
        Long last = LAST_CLEAR.put(key, now);
        if (last != null && last == now) {
            return;
        }
        if (LAST_CLEAR.size() > 256) {
            LAST_CLEAR.values().removeIf(t -> now - t > 100);
        }
        var seen = observer;
        if (seen != null) {
            seen.accept(BwrSounds.ALARM_CLEAR.get(), pos.immutable());
        }
        var payload = new AlarmClearPayload(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        double limit = AlarmHorns.HEAR_BLOCKS * AlarmHorns.HEAR_BLOCKS;
        for (var player : level.players()) {
            if (!player.isRemoved() && player.distanceToSqr(payload.x(), payload.y(), payload.z()) <= limit) {
                net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player, payload);
            }
        }
    }

    /** Tests: forget when each place last dinged (a GameTest body runs inside one tick). */
    public static void resetClearMemory() {
        LAST_CLEAR.clear();
    }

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
        var seen = observer;
        if (seen != null) {
            seen.accept(sound.get(), pos.immutable());
        }
        level.playSeededSound(null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, sound, SoundSource.BLOCKS, volume, 1.0f, pos.asLong());
    }

    /** Someone pressed Acknowledge and it silenced or steadied something. */
    public static void acknowledge(ServerLevel level, BlockPos pos) {
        play(level, pos, BwrSounds.ALARM_ACKNOWLEDGE, ACKNOWLEDGE_VOLUME);
    }

    /** The reactor scrammed. */
    public static void scram(ServerLevel level, BlockPos pos) {
        play(level, pos, BwrSounds.SCRAM_BUZZER, SCRAM_VOLUME);
    }

    /** A protective relay tripped or was reset. */
    public static void relay(ServerLevel level, BlockPos pos) {
        play(level, pos, BwrSounds.RELAY_CLICK, RELAY_VOLUME);
    }

    /** A control switch handle moved to a new position. */
    public static void switchDetent(ServerLevel level, BlockPos pos) {
        play(level, pos, BwrSounds.CONTROL_SWITCH_DETENT, SWITCH_VOLUME);
    }

    public static void breakerClose(ServerLevel level, BlockPos pos) {
        play(level, pos, BwrSounds.BREAKER_CLOSE, BREAKER_VOLUME);
    }

    public static void breakerTrip(ServerLevel level, BlockPos pos) {
        play(level, pos, BwrSounds.BREAKER_TRIP, BREAKER_VOLUME);
    }
}
