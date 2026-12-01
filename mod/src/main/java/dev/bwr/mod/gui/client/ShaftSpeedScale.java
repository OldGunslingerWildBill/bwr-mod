package dev.bwr.mod.gui.client;

import dev.bwr.core.turbine.ShaftDynamics;
import dev.bwr.core.turbine.TurbineBlades;
import dev.bwr.mod.gui.client.style.BwrStyle;
import dev.bwr.mod.gui.client.style.GaugeArt;

import java.util.List;
import java.util.Locale;

/**
 * The scale of the turbine speed indicator ({@link ShaftSpeedGauge}): 0 to 2,000 rpm in 20 rpm graduations, numbered
 * every 200 (in hundreds), carrying the mod's own figures: a black index at the rated speed
 * ({@link ShaftDynamics#RATED_RPM}), a green band over the window in which the grid holds a closed generator in step
 * ({@link TurbineBlades#SYNC_HOLD_RPM} either side of rated), and a red band from the overspeed limit
 * ({@link ShaftDynamics#OVERSPEED_RPM}) to the end of the scale. They are marks on a card: nothing in the plant reads
 * them, and nothing trips the turbine.
 *
 * <p>Pure (no Minecraft class), so a test on the dedicated server can check the marks against the turbine's constants.
 */
public final class ShaftSpeedScale {
    private ShaftSpeedScale() {
    }

    /** The end of the scale, rpm: past the overspeed limit, short of the speed at which a disc bursts. */
    public static final double FULL_SCALE_RPM = 2000;

    public static final GaugeArt.Scale SCALE = new GaugeArt.Scale(0, FULL_SCALE_RPM, 200, 100, 20, 100, ShaftDynamics.RATED_RPM,
            List.of(new GaugeArt.Band(ShaftDynamics.RATED_RPM - TurbineBlades.SYNC_HOLD_RPM, ShaftDynamics.RATED_RPM + TurbineBlades.SYNC_HOLD_RPM, BwrStyle.ZONE_NORMAL, false),
                    new GaugeArt.Band(ShaftDynamics.OVERSPEED_RPM, FULL_SCALE_RPM, BwrStyle.ZONE_LIMIT, false)),
            "SHAFT SPEED", "RPM", "X 100");

    /** What the marks on the card mean, for the tooltip. */
    public static final String MARKS = String.format(Locale.ROOT,
            "Shaft speed, in hundreds of rpm. Black index: rated speed, %,.0f rpm. Green band: within %.0f rpm of rated, where the grid holds a closed generator in step. "
                    + "Red band: over %,.0f rpm (%.0f %% of rated) the blades and the shaft wear; a last-stage disc bursts at %,.0f rpm, past the end of the scale. "
                    + "Nothing trips the turbine for you.",
            ShaftDynamics.RATED_RPM, TurbineBlades.SYNC_HOLD_RPM, ShaftDynamics.OVERSPEED_RPM,
            100.0 * ShaftDynamics.OVERSPEED_RPM / ShaftDynamics.RATED_RPM, TurbineBlades.BURST_RPM);
}
