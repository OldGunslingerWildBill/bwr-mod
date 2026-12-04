package dev.bwr.mod.radwaste;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.bwr.core.radwaste.WastePackage;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

import java.util.ArrayList;
import java.util.List;

/** What a waste drum, a HIC or a spent prefilter cartridge carries (data component {@code bwr:waste_load}); the pure form is {@link WastePackage}. */
public record WasteLoadData(double litres, double freeWaterKg, int packs, boolean dewatered, long stamp, long fillTick, List<Double> bank) {
    public static final Codec<WasteLoadData> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.DOUBLE.fieldOf("litres").forGetter(WasteLoadData::litres),
            Codec.DOUBLE.optionalFieldOf("free_water_kg", 0.0).forGetter(WasteLoadData::freeWaterKg),
            Codec.INT.optionalFieldOf("packs", 0).forGetter(WasteLoadData::packs),
            Codec.BOOL.optionalFieldOf("dewatered", false).forGetter(WasteLoadData::dewatered),
            Codec.LONG.optionalFieldOf("stamp", 0L).forGetter(WasteLoadData::stamp),
            Codec.LONG.optionalFieldOf("fill_tick", -1L).forGetter(WasteLoadData::fillTick),
            Codec.DOUBLE.listOf().fieldOf("bank").forGetter(WasteLoadData::bank)).apply(i, WasteLoadData::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, WasteLoadData> STREAM_CODEC = StreamCodec.of(
            (buf, d) -> {
                buf.writeDouble(d.litres); buf.writeDouble(d.freeWaterKg); buf.writeVarInt(d.packs); buf.writeBoolean(d.dewatered);
                buf.writeVarLong(d.stamp); buf.writeVarLong(d.fillTick + 1);
                buf.writeVarInt(d.bank.size());
                for (double v : d.bank) buf.writeDouble(v);
            },
            buf -> {
                double litres = buf.readDouble(), free = buf.readDouble();
                int packs = buf.readVarInt();
                boolean dew = buf.readBoolean();
                long stamp = buf.readVarLong(), fill = buf.readVarLong() - 1;
                int n = buf.readVarInt();
                List<Double> bank = new ArrayList<>(n);
                for (int i = 0; i < n; i++) bank.add(buf.readDouble());
                return new WasteLoadData(litres, free, packs, dew, stamp, fill, bank);
            });

    public static WasteLoadData of(WastePackage p) {
        List<Double> b = new ArrayList<>();
        for (double d : p.bank.toArray()) b.add(d);
        return new WasteLoadData(p.litres, p.freeWaterKg, p.packs, p.dewatered, p.stampTick, p.fillTick, b);
    }

    public WastePackage toPackage() {
        var p = new WastePackage();
        p.litres = litres; p.freeWaterKg = freeWaterKg; p.packs = packs; p.dewatered = dewatered; p.stampTick = stamp; p.fillTick = fillTick;
        double[] a = new double[bank.size()];
        for (int i = 0; i < a.length; i++) a[i] = bank.get(i);
        p.bank.fromArray(a);
        return p;
    }
}
