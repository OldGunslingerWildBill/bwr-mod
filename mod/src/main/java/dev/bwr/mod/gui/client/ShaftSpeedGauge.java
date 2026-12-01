package dev.bwr.mod.gui.client;

import dev.bwr.mod.gui.client.style.GaugeArt;
import dev.bwr.mod.gui.client.style.Layout;

import java.util.Locale;
import java.util.function.DoubleSupplier;

/**
 * The turbine speed indicator of the shaft module screens: a large round switchboard dial (black bezel, cream card,
 * fine black graduations, red pointer) and the same scale as an edgewise meter for where the dial does not fit.
 *
 * <p>The scale and its marks are {@link ShaftSpeedScale}.
 */
public final class ShaftSpeedGauge {
    private ShaftSpeedGauge() {
    }

    public static final GaugeArt.Scale SCALE = ShaftSpeedScale.SCALE;

    /** What the marks on the card mean, for the tooltip. */
    public static final String MARKS = ShaftSpeedScale.MARKS;

    private static String spoken(double rpm) {
        return String.format(Locale.ROOT, "%,.0f rpm", rpm);
    }

    /** The round dial, {@code diameter} px across. */
    public static Layout.Gauge dial(DoubleSupplier rpm, int diameter) {
        return Layout.dial("shaft-speed", SCALE, rpm, diameter, "Shaft speed dial", () -> spoken(rpm.getAsDouble())).tip(MARKS);
    }

    /** The edgewise meter, {@code height} px high. */
    public static Layout.Gauge edgewise(DoubleSupplier rpm, int height) {
        return Layout.edgewise("shaft-speed", SCALE, rpm, height, "Shaft speed meter", () -> spoken(rpm.getAsDouble())).tip(MARKS);
    }
}
