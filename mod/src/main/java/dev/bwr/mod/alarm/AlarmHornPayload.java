package dev.bwr.mod.alarm;

import dev.bwr.mod.BwrMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * One looping alarm sound from the server: an annunciator horn, a ring-back bell (the repeating clear ding of windows that cleared and are
 * not acknowledged yet) or an annunciator TEST tone, told apart by {@code kind} ({@link AlarmHorns#HORN}, {@link AlarmHorns#RINGBACK},
 * {@link AlarmHorns#TEST_TONE}). {@code key} (the position of the machine or panel block that owns it) says which, {@code on}
 * starts or keeps it going, off stops it, and {@code x, y, z} is where it sounds. The server repeats an "on" every second while the
 * loop sounds, and the client lets it lapse after a few seconds without one, so a lost "off" cannot leave it ringing.
 */
public record AlarmHornPayload(long key, boolean on, double x, double y, double z, int kind) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<AlarmHornPayload> TYPE = new CustomPacketPayload.Type<>(BwrMod.id("alarm_horn"));
    public static final StreamCodec<RegistryFriendlyByteBuf, AlarmHornPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_LONG, AlarmHornPayload::key,
            ByteBufCodecs.BOOL, AlarmHornPayload::on,
            ByteBufCodecs.DOUBLE, AlarmHornPayload::x,
            ByteBufCodecs.DOUBLE, AlarmHornPayload::y,
            ByteBufCodecs.DOUBLE, AlarmHornPayload::z,
            ByteBufCodecs.VAR_INT, AlarmHornPayload::kind,
            AlarmHornPayload::new);

    /** A horn ({@code ringback} false) or a ring-back bell. */
    public AlarmHornPayload(long key, boolean on, double x, double y, double z, boolean ringback) {
        this(key, on, x, y, z, ringback ? AlarmHorns.RINGBACK : AlarmHorns.HORN);
    }

    /** Whether this is a ring-back bell. */
    public boolean ringback() {
        return kind == AlarmHorns.RINGBACK;
    }

    /** Whether this is an annunciator TEST tone. */
    public boolean testTone() {
        return kind == AlarmHorns.TEST_TONE;
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() { return TYPE; }
}
