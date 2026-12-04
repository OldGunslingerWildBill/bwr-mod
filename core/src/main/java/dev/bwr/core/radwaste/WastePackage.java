package dev.bwr.core.radwaste;

/**
 * What a waste drum or a high-integrity container carries: litres or packs, free water, its activity at the stamp tick, and when it was
 * filled. The activity decays from the stamp without anything ticking ({@link #bankAt}).
 */
public final class WastePackage {
    public static final double DRUM_LITRES = 208.0;
    public static final int DRUM_PACKS = 32;
    public static final double PACK_LOOSE_LITRES = 20.0, COMPACTION = 4.0;
    public static final double HIC_LITRES = 3400.0, HIC_FILL = 0.90;
    public static final double WATER_KG_PER_RESIN_LITRE = 2.0;
    public static final double DEWATER_SECONDS = 600, DEWATER_POWER_W = 10_000;
    public static final double DEWATER_ACTIVITY_SHARE = 0.01;
    public static final double FILL_LITRES_PER_S = 20.0;
    public static final double DEFAULT_PACK_BQ = 3.7e7;
    public static final double COMPACT_POWER_W = 22_000;
    public static final int COMPACT_TICKS = 40;
    public static final double DRUM_TRANSMISSION = 0.25, HIC_TRANSMISSION = 0.15;

    public double litres, freeWaterKg;
    public int packs;
    public boolean dewatered;
    public long stampTick, fillTick = -1;
    public final ActivityBank bank = new ActivityBank();

    public boolean isEmpty() { return litres <= 0 && packs <= 0 && bank.isEmpty(); }

    /** The activity now, given the game time: the stored bank decayed from the stamp. */
    public ActivityBank bankAt(long now) {
        var b = bank.copy();
        b.decayTicks(Math.max(0, now - stampTick));
        return b;
    }

    /** Brings the stored bank up to {@code now} (before adding to it). */
    public void advance(long now) {
        if (now > stampTick) { bank.decayTicks(now - stampTick); stampTick = now; }
    }

    public double hicRoomLitres() { return Math.max(0, HIC_LITRES * HIC_FILL - litres); }

    public WastePackage copy() {
        var p = new WastePackage();
        p.litres = litres; p.freeWaterKg = freeWaterKg; p.packs = packs; p.dewatered = dewatered; p.stampTick = stampTick; p.fillTick = fillTick;
        p.bank.add(bank);
        return p;
    }
}
