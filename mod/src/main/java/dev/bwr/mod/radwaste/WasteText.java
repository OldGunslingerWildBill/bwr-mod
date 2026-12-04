package dev.bwr.mod.radwaste;

import dev.bwr.core.radwaste.ActivityBank;
import dev.bwr.core.radwaste.WastePackage;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/** Number and line formats shared by the tooltips, readouts and peripherals. */
public final class WasteText {
    private WasteText() {}

    public static String bq(double bq) { return String.format(Locale.ROOT, "%.3e", bq); }

    public static String curies(double bq) {
        double ci = bq / 3.7e10;
        if (ci >= 1) return String.format(Locale.ROOT, "%.2f Ci", ci);
        if (ci >= 1e-3) return String.format(Locale.ROOT, "%.2f mCi", ci * 1e3);
        return String.format(Locale.ROOT, "%.2f uCi", ci * 1e6);
    }

    public static String day(long tick) { return tick < 0 ? "not filled" : "Day " + (tick / 24000L + 1); }

    /** Tooltip lines for a package at {@code now}. */
    public static java.util.List<Component> lines(WastePackage p, long now, boolean hic) {
        ActivityBank b = p.bankAt(now);
        var out = new java.util.ArrayList<Component>();
        if (p.isEmpty()) { out.add(Component.literal("Empty")); return out; }
        double bq = b.totalBq();
        out.add(Component.literal("Activity: " + curies(bq) + " (" + bq(bq) + " Bq)"));
        if (hic) out.add(Component.literal(String.format(Locale.ROOT, "Contents: %.0f L of spent resin%s", p.litres, p.dewatered ? ", dewatered" : ", NOT dewatered (" + String.format(Locale.ROOT, "%.0f", p.freeWaterKg) + " kg free water)")));
        else out.add(Component.literal(p.packs + " of " + WastePackage.DRUM_PACKS + " packs of compacted dry active waste"));
        out.add(Component.literal("Filled: " + day(p.fillTick)));
        out.add(Component.literal(String.format(Locale.ROOT, "Gamma power %.4f W (unshielded dose rate at 1 m about %.0f mSv/h)", b.gammaWatts(), b.gammaWatts() * 888.0)));
        return out;
    }
}
