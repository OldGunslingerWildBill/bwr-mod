package dev.bwr.mod.devtest;

import dev.bwr.core.turbine.ShaftDynamics;
import dev.bwr.core.turbine.TurbineBlades;
import dev.bwr.mod.gui.client.ShaftSpeedScale;
import dev.bwr.mod.gui.client.style.BwrStyle;
import dev.bwr.mod.gui.client.style.GaugeArt;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The turbine speed indicator of the shaft module screens, checked without a client: its scale carries the turbine's
 * own figures (rated speed, the synchronising window, the overspeed limit), and the dial and the edgewise meter that
 * {@link GaugeArt} draws from it have a black bezel, a cream card and a red pointer that points at the speed.
 *
 * <p>Pure: {@code GaugeArt}, {@code ShaftSpeedScale} and {@code BwrStyle} import nothing from Minecraft.
 */
@GameTestHolder("bwrgui")
@PrefixGameTestTemplate(false)
public final class GaugeScaleTests {
    private GaugeScaleTests() {
    }

    private static final GaugeArt.Scale S = ShaftSpeedScale.SCALE;
    private static final int SIZE = 240;

    private static boolean red(int argb) {
        return (argb >>> 24) > 200 && (argb >> 16 & 255) > 150 && (argb >> 8 & 255) < 110 && (argb & 255) < 90;
    }

    private static boolean cream(int argb) {
        return Math.abs((argb >> 16 & 255) - (BwrStyle.FACE >> 16 & 255)) < 30 && Math.abs((argb >> 8 & 255) - (BwrStyle.FACE >> 8 & 255)) < 30
                && Math.abs((argb & 255) - (BwrStyle.FACE & 255)) < 30;
    }

    /** The pixel of a dial at {@code share} of its radius along the direction of {@code rpm}. */
    private static int at(GaugeArt.Canvas c, double rpm, double share) {
        double a = Math.toRadians(GaugeArt.dialAngle(S, rpm));
        double m = c.w / 2.0;
        int x = (int) Math.floor(m + Math.cos(a) * m * share);
        int y = (int) Math.floor(m - Math.sin(a) * m * share);
        return c.argb[y * c.w + x];
    }

    @GameTest(template = "empty")
    public static void theSpeedScaleCarriesTheTurbinesOwnFigures(GameTestHelper helper) {
        helper.assertTrue(S.min() == 0.0, "the scale starts at standstill");
        helper.assertTrue(S.max() > ShaftDynamics.OVERSPEED_RPM, "the scale runs past the overspeed limit, got " + S.max());
        helper.assertTrue(S.index() == ShaftDynamics.RATED_RPM, "the index is at the rated speed, got " + S.index());
        helper.assertTrue(S.bands().size() == 2, "two bands: the synchronising window and the overspeed range");
        GaugeArt.Band window = S.bands().get(0);
        helper.assertTrue(window.from() == ShaftDynamics.RATED_RPM - TurbineBlades.SYNC_HOLD_RPM && window.to() == ShaftDynamics.RATED_RPM + TurbineBlades.SYNC_HOLD_RPM,
                "the green band is the window in which the grid holds the generator in step, got " + window.from() + " to " + window.to());
        helper.assertTrue(window.colour() == BwrStyle.ZONE_NORMAL, "the window is the operating band");
        GaugeArt.Band over = S.bands().get(1);
        helper.assertTrue(over.from() == ShaftDynamics.OVERSPEED_RPM && over.to() == S.max(), "the red band starts at the overspeed limit, got " + over.from());
        helper.assertTrue(over.colour() == BwrStyle.ZONE_LIMIT, "the overspeed range is the limit band");
        helper.assertTrue(ShaftDynamics.RATED_RPM % S.minor() == 0.0, "the rated speed falls on a graduation");
        helper.assertTrue(ShaftSpeedScale.MARKS.contains("1,500") && ShaftSpeedScale.MARKS.contains("1,650") && ShaftSpeedScale.MARKS.contains("30 rpm"),
                "the tooltip names the figures: " + ShaftSpeedScale.MARKS);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theDialHasABlackBezelACreamCardAndTransparentCorners(GameTestHelper helper) {
        GaugeArt.Canvas face = GaugeArt.dialFace(S, SIZE);
        helper.assertTrue((face.argb[0] >>> 24) == 0, "outside the round bezel the picture is transparent");
        int bezel = at(face, 1000, 0.95);
        // black, lit from the upper left: even its brightest side stays under a tenth of the card's luminance
        helper.assertTrue((bezel >>> 24) == 255 && BwrStyle.luminance(bezel) < 0.08, "the bezel is black, got " + Integer.toHexString(bezel));
        helper.assertTrue(cream(at(face, 1000, 0.30)), "the card is cream, got " + Integer.toHexString(at(face, 1000, 0.30)));
        helper.assertTrue(!red(at(face, 1000, 0.45)), "a face has no pointer until one is drawn");
        // the red band lies just outside the base line of the scale, from the overspeed limit on and not below it
        int band = at(face, 1800, 0.755);
        helper.assertTrue((band >> 16 & 255) > 150 && (band >> 8 & 255) < 90, "the overspeed range is banded in red, got " + Integer.toHexString(band));
        helper.assertTrue(cream(at(face, 1000, 0.755)), "there is no band at 1,000 rpm, got " + Integer.toHexString(at(face, 1000, 0.755)));
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void thePointerOfTheDialPointsAtTheSpeed(GameTestHelper helper) {
        GaugeArt.Canvas face = GaugeArt.dialFace(S, SIZE);
        for (double rpm : new double[]{0, 3, 640, 1500, 1650, 2000}) {
            GaugeArt.Canvas c = face.copy();
            GaugeArt.dialPointer(c, S, rpm);
            helper.assertTrue(red(at(c, rpm, 0.45)), "at " + rpm + " rpm the pointer lies along that graduation, got " + Integer.toHexString(at(c, rpm, 0.45)));
            double elsewhere = rpm < 1000 ? rpm + 700 : rpm - 700;
            helper.assertTrue(!red(at(c, elsewhere, 0.45)), "at " + rpm + " rpm the pointer is not at " + elsewhere);
        }
        // off the end of the scale the pointer rests on the last graduation
        GaugeArt.Canvas pegged = face.copy();
        GaugeArt.dialPointer(pegged, S, TurbineBlades.BURST_RPM);
        helper.assertTrue(red(at(pegged, S.max(), 0.45)), "past full scale the pointer rests at full scale");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theEdgewiseMeterShowsTheSameScale(GameTestHelper helper) {
        int w = 450, h = 84;
        GaugeArt.Canvas face = GaugeArt.edgewiseFace(S, w, h);
        double[] span = GaugeArt.edgewiseSpan(w, h);
        helper.assertTrue((face.argb[0] >>> 24) < 255, "the corners of the bezel are rounded");
        helper.assertTrue(cream(face.argb[(h * 3 / 5) * w + (int) (span[0] + (span[1] - span[0]) * 0.31)]), "the card is cream");
        for (double rpm : new double[]{0, 640, 1500, 2000}) {
            GaugeArt.Canvas c = face.copy();
            GaugeArt.edgewisePointer(c, S, rpm);
            int x = (int) Math.floor(span[0] + (span[1] - span[0]) * S.fraction(rpm));
            helper.assertTrue(red(c.argb[(h * 3 / 5) * w + x]), "at " + rpm + " rpm the pointer crosses the card at that graduation, got "
                    + Integer.toHexString(c.argb[(h * 3 / 5) * w + x]));
        }
        helper.succeed();
    }
}
