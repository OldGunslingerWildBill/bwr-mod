package dev.bwr.mod.alarm;

import dev.bwr.mod.BwrMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** The alarm-cleared ding, from the server, to the players within the horn's hearing distance: where it sounds. The client plays it at the volume of its {@code alarmHornVolume} option. */
public record AlarmClearPayload(double x, double y, double z) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<AlarmClearPayload> TYPE = new CustomPacketPayload.Type<>(BwrMod.id("alarm_clear"));
    public static final StreamCodec<RegistryFriendlyByteBuf, AlarmClearPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.DOUBLE, AlarmClearPayload::x,
            ByteBufCodecs.DOUBLE, AlarmClearPayload::y,
            ByteBufCodecs.DOUBLE, AlarmClearPayload::z,
            AlarmClearPayload::new);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() { return TYPE; }
}
