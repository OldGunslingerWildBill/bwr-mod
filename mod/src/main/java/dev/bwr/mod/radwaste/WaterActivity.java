package dev.bwr.mod.radwaste;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** Contamination on a water FluidStack (data component {@code bwr:water_activity}): crud-mix Bq and dissolved ions per kilogram. Water without it is drain water. */
public record WaterActivity(double bqPerKg, double ionGPerKg) {
    public static final Codec<WaterActivity> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.doubleRange(0, 1e18).fieldOf("bq_per_kg").forGetter(WaterActivity::bqPerKg),
            Codec.doubleRange(0, 1e6).optionalFieldOf("ion_g_per_kg", 0.0).forGetter(WaterActivity::ionGPerKg)).apply(i, WaterActivity::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, WaterActivity> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.DOUBLE, WaterActivity::bqPerKg, ByteBufCodecs.DOUBLE, WaterActivity::ionGPerKg, WaterActivity::new);
}
