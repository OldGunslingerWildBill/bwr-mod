package dev.bwr.mod.gui.client;

import dev.bwr.core.PhysicalConstants;
import dev.bwr.core.thermal.SteamSeparation;
import dev.bwr.mod.gui.client.style.BwrStyle;
import dev.bwr.mod.gui.client.style.GaugeArt;

import java.util.List;
import java.util.Locale;

/**
 * The scale of the reactor panel's water level meter, in inches on the instrument scale (zero is
 * {@link PhysicalConstants#INSTRUMENT_ZERO_ABOVE_VESSEL_ZERO_IN} above vessel zero): -180 to +60 in, graduated every
 * 10 in. It carries the mod's own figures: a green band over the separators' operating band, from the low level L3 to
 * the high level L8 ({@link SteamSeparation#L3_VESSEL_IN}, {@link SteamSeparation#L8_VESSEL_IN}), and a red band from
 * the bottom of the scale up to the top of the active fuel ({@link PhysicalConstants#TAF_ON_INSTRUMENT_SCALE_IN}). They
 * are marks on a card: nothing in the plant reads them, and nothing trips on them.
 *
 * <p>Pure (no Minecraft class), so a test on the dedicated server can check the marks against the core's constants.
 */
public final class ReactorLevelScale {
    private ReactorLevelScale() {
    }

    public static final double MIN_IN = -180.0;
    public static final double MAX_IN = 60.0;
    /** L3 and L8 on the instrument scale. */
    public static final double L3_IN = SteamSeparation.L3_VESSEL_IN - PhysicalConstants.INSTRUMENT_ZERO_ABOVE_VESSEL_ZERO_IN;
    public static final double L8_IN = SteamSeparation.L8_VESSEL_IN - PhysicalConstants.INSTRUMENT_ZERO_ABOVE_VESSEL_ZERO_IN;

    public static final GaugeArt.Scale SCALE = new GaugeArt.Scale(MIN_IN, MAX_IN, 60, 20, 10, 1, Double.NaN,
            List.of(new GaugeArt.Band(L3_IN, L8_IN, BwrStyle.ZONE_NORMAL, false),
                    new GaugeArt.Band(MIN_IN, PhysicalConstants.TAF_ON_INSTRUMENT_SCALE_IN, BwrStyle.ZONE_LIMIT, true)),
            "", "IN", "");

    /** What the marks on the card mean, for the tooltip. */
    public static final String MARKS = String.format(Locale.ROOT,
            "The water level the instruments show, on a scale from %.0f to +%.0f in with a graduation every 10 in. Green band: the separators' operating band, "
                    + "from L3 (%+.1f in) to L8 (%+.1f in). Red band: below the top of the active fuel (%.0f in). The reading is red while any fuel is uncovered. "
                    + "They are marks on a card: nothing trips.",
            MIN_IN, MAX_IN, L3_IN, L8_IN, PhysicalConstants.TAF_ON_INSTRUMENT_SCALE_IN);
}
