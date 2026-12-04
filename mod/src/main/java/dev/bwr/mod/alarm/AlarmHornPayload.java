package dev.bwr.mod.alarm;

import dev.bwr.mod.BwrMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * One annunciator horn, or one ring-back bell ({@code ringback}: the repeating clear ding of windows that cleared and are not acknowledged yet), from the server: {@code key} (the position of the machine or panel block that owns it) says which, {@code on}
 * starts or keeps it going, off stops it, and {@code x, y, z} is where it sounds. The server repeats an "on" every second while the
 * horn sounds, and the client lets a horn lapse after a few seconds without one, so a lost "off" cannot leave it ringing.
 */
public record AlarmHornPayload(long key, boolean on, double x, double y, double z, boolean ringback) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<AlarmHornPayload> TYPE = new CustomPacketPayload.Type<>(BwrMod.id("alarm_horn"));
    public static final StreamCodec<RegistryFriendlyByteBuf, AlarmHornPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_LONG, AlarmHornPayload::key,
            ByteBufCodecs.BOOL, AlarmHornPayload::on,
            ByteBufCodecs.DOUBLE, AlarmHornPayload::x,
            ByteBufCodecs.DOUBLE, AlarmHornPayload::y,
            ByteBufCodecs.DOUBLE, AlarmHornPayload::z,
            ByteBufCodecs.BOOL, AlarmHornPayload::ringback,
            AlarmHornPayload::new);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() { return TYPE; }
}
