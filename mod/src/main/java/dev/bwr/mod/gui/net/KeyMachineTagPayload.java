package dev.bwr.mod.gui.net;

import dev.bwr.mod.BwrMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** The tag name typed on the key machine's screen, for the open menu {@code containerId} (client to server). */
public record KeyMachineTagPayload(int containerId, String tag) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<KeyMachineTagPayload> TYPE =
            new CustomPacketPayload.Type<>(BwrMod.id("key_machine_tag"));

    public static final StreamCodec<RegistryFriendlyByteBuf, KeyMachineTagPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, KeyMachineTagPayload::containerId,
            ByteBufCodecs.stringUtf8(64), KeyMachineTagPayload::tag,
            KeyMachineTagPayload::new);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
