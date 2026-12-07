package dev.bwr.mod.panel.component;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.Locale;

/**
 * What a key cut on a Key Machine carries: its bitting code (a random non-zero 64-bit value, never shown in full) and
 * an optional tag name the player stamped on it. A key without this component is an old panel key whose code is its
 * anvil name ({@link PanelKeyItem#code}); a blank has no component.
 */
public record KeyCut(long bitting, String tag) {
    public static final int MAX_TAG = 24;

    public static final Codec<KeyCut> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.LONG.fieldOf("bitting").forGetter(KeyCut::bitting),
            Codec.STRING.optionalFieldOf("tag", "").forGetter(KeyCut::tag)
    ).apply(i, KeyCut::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, KeyCut> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_LONG, KeyCut::bitting, ByteBufCodecs.STRING_UTF8, KeyCut::tag, KeyCut::new);

    public KeyCut {
        tag = ConfigSchema.cleanText(tag == null ? "" : tag, MAX_TAG).strip();
    }

    /** The short number printed on the key: the low 16 bits of the bitting in hex, such as {@code 4F2A}. It is not the code. */
    public String number() {
        return number(bitting);
    }

    public static String number(long bitting) {
        return String.format(Locale.ROOT, "%04X", bitting & 0xFFFFL);
    }
}
