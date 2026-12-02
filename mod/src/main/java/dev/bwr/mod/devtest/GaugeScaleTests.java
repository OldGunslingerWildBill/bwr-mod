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

    // The tests only delegate. Everything that names a client-package type lives in Impl, which the JVM loads only when a
    // test runs: a dedicated server that registers this holder reflects over its methods and fields, and must not load
    // client classes (see ServerBootCheck).

    @GameTest(template = "empty")
    public static void theSpeedScaleCarriesTheTurbinesOwnFigures(GameTestHelper helper) {
        Impl.theSpeedScaleCarriesTheTurbinesOwnFigures(helper);
    }

    @GameTest(template = "empty")
    public static void theDialHasABlackBezelACreamCardAndTransparentCorners(GameTestHelper helper) {
        Impl.theDialHasABlackBezelACreamCardAndTransparentCorners(helper);
    }

    @GameTest(template = "empty")
    public static void thePointerOfTheDialPointsAtTheSpeed(GameTestHelper helper) {
        Impl.thePointerOfTheDialPointsAtTheSpeed(helper);
    }

    @GameTest(template = "empty")
    public static void theEdgewiseMeterShowsTheSameScale(GameTestHelper helper) {
        Impl.theEdgewiseMeterShowsTheSameScale(helper);
    }

    @GameTest(template = "empty")
    public static void theLevelScaleCarriesTheCoresOwnFigures(GameTestHelper helper) {
        Impl.theLevelScaleCarriesTheCoresOwnFigures(helper);
    }

    @GameTest(template = "empty")
    public static void theVerticalMeterRunsFromTheBottomUp(GameTestHelper helper) {
        Impl.theVerticalMeterRunsFromTheBottomUp(helper);
    }

    @GameTest(template = "empty")
    public static void theDemandBugIsBlueAndStandsAtTheTargetNotAtTheReading(GameTestHelper helper) {
        Impl.theDemandBugIsBlueAndStandsAtTheTargetNotAtTheReading(helper);
    }

    @GameTest(template = "empty")
    public static void theHorizontalMeterOfPhaseOneIsUnchanged(GameTestHelper helper) {
        Impl.theHorizontalMeterOfPhaseOneIsUnchanged(helper);
    }

    private static final class Impl {
        private Impl() {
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

        static void theSpeedScaleCarriesTheTurbinesOwnFigures(GameTestHelper helper) {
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

        static void theDialHasABlackBezelACreamCardAndTransparentCorners(GameTestHelper helper) {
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

        static void thePointerOfTheDialPointsAtTheSpeed(GameTestHelper helper) {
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

        static void theEdgewiseMeterShowsTheSameScale(GameTestHelper helper) {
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

        // ---------------------------------------------------------------
        // GUI makeover phase 2: the edgewise meter's other forms, the demand bug, and the reactor's level scale
        // ---------------------------------------------------------------

        private static boolean blue(int argb) {
            return (argb >>> 24) > 200 && (argb & 255) > 170 && (argb >> 16 & 255) < 90;
        }

        private static final GaugeArt.Scale PERCENT = new GaugeArt.Scale(0, 100, 20, 10, 2, 1, Double.NaN, java.util.List.of(), "", "%", "");

        static void theLevelScaleCarriesTheCoresOwnFigures(GameTestHelper helper) {
            GaugeArt.Scale level = dev.bwr.mod.gui.client.ReactorLevelScale.SCALE;
            double zero = dev.bwr.core.PhysicalConstants.INSTRUMENT_ZERO_ABOVE_VESSEL_ZERO_IN;
            helper.assertTrue(level.bands().size() == 2, "two bands: the operating band and the uncovered range");
            GaugeArt.Band band = level.bands().get(0);
            helper.assertTrue(band.from() == dev.bwr.core.thermal.SteamSeparation.L3_VESSEL_IN - zero && band.to() == dev.bwr.core.thermal.SteamSeparation.L8_VESSEL_IN - zero,
                    "the green band runs from L3 to L8 on the instrument scale, got " + band.from() + " to " + band.to());
            helper.assertTrue(band.colour() == BwrStyle.ZONE_NORMAL, "the operating band is the normal zone");
            GaugeArt.Band low = level.bands().get(1);
            helper.assertTrue(low.from() == level.min() && low.to() == dev.bwr.core.PhysicalConstants.TAF_ON_INSTRUMENT_SCALE_IN,
                    "the red band ends at the top of the active fuel, got " + low.to());
            helper.assertTrue(low.colour() == BwrStyle.ZONE_LIMIT, "below the top of the fuel is the limit zone");
            helper.assertTrue(level.min() < dev.bwr.core.PhysicalConstants.TAF_ON_INSTRUMENT_SCALE_IN && level.max() >= dev.bwr.core.thermal.PressureVessel.FLANGE_LEVEL_IN,
                    "the scale reaches from below the top of the fuel to the flange, got " + level.min() + " to " + level.max());
            helper.assertTrue(dev.bwr.mod.gui.client.ReactorLevelScale.MARKS.contains("L3") && dev.bwr.mod.gui.client.ReactorLevelScale.MARKS.contains("-167"),
                    "the tooltip names the figures: " + dev.bwr.mod.gui.client.ReactorLevelScale.MARKS);
            helper.succeed();
        }

        static void theVerticalMeterRunsFromTheBottomUp(GameTestHelper helper) {
            int w = 84, h = 420;
            GaugeArt.Canvas face = GaugeArt.edgewiseFace(GaugeArt.Edge.VERTICAL, PERCENT, w, h);
            double[] span = GaugeArt.edgewiseSpan(GaugeArt.Edge.VERTICAL, w, h);
            helper.assertTrue(span[0] > span[1], "the minimum of a vertical scale is at the bottom, got " + span[0] + " and " + span[1]);
            helper.assertTrue(cream(face.argb[(int) ((span[0] + span[1]) / 2 + 7) * w + w * 2 / 3]) || cream(face.argb[(int) ((span[0] + span[1]) / 2 + 9) * w + w * 2 / 3]),
                    "the card is cream");
            for (double value : new double[]{0, 35, 100}) {
                GaugeArt.Canvas c = face.copy();
                GaugeArt.edgewisePointer(GaugeArt.Edge.VERTICAL, c, PERCENT, value);
                int y = (int) Math.floor(span[0] + (span[1] - span[0]) * PERCENT.fraction(value));
                helper.assertTrue(red(c.argb[y * w + w * 3 / 5]), "at " + value + " % the pointer crosses the card at that graduation, got " + Integer.toHexString(c.argb[y * w + w * 3 / 5]));
                int other = (int) Math.floor(span[0] + (span[1] - span[0]) * PERCENT.fraction(value < 50 ? value + 43 : value - 43));
                helper.assertTrue(!red(c.argb[other * w + w * 3 / 5]), "at " + value + " % the pointer is not 43 % away");
            }
            helper.succeed();
        }

        static void theDemandBugIsBlueAndStandsAtTheTargetNotAtTheReading(GameTestHelper helper) {
            for (GaugeArt.Edge edge : new GaugeArt.Edge[]{GaugeArt.Edge.HORIZONTAL, GaugeArt.Edge.SLIM}) {
                int w = 528, h = edge == GaugeArt.Edge.SLIM ? 36 : 54;
                GaugeArt.Canvas c = GaugeArt.edgewiseFace(edge, PERCENT, w, h);
                double[] span = GaugeArt.edgewiseSpan(edge, w, h);
                int target = (int) Math.floor(span[0] + (span[1] - span[0]) * 0.65);
                int reading = (int) Math.floor(span[0] + (span[1] - span[0]) * 0.20);
                // the bug rides on the band side of the scale: just under the top of the card
                int row = (int) Math.round(h * 0.11) + 2;
                helper.assertTrue(!blue(c.argb[row * w + target]), edge + ": a face has no bug until one is drawn");
                GaugeArt.edgewiseBug(edge, c, PERCENT, 65);
                GaugeArt.edgewisePointer(edge, c, PERCENT, 20);
                helper.assertTrue(blue(c.argb[row * w + target]), edge + ": the bug is blue at the target, got " + Integer.toHexString(c.argb[row * w + target]));
                helper.assertTrue(red(c.argb[(h / 2) * w + reading]), edge + ": the pointer is red at the reading, got " + Integer.toHexString(c.argb[(h / 2) * w + reading]));
                helper.assertTrue(!blue(c.argb[row * w + reading]) && !red(c.argb[(h / 2) * w + target + 6]), edge + ": neither is drawn at the other's place");
            }
            helper.succeed();
        }

        static void theHorizontalMeterOfPhaseOneIsUnchanged(GameTestHelper helper) {
            // the form given explicitly draws the very pixels the two-argument call of phase 1 draws
            GaugeArt.Canvas a = GaugeArt.edgewiseFace(S, 450, 84);
            GaugeArt.Canvas b = GaugeArt.edgewiseFace(GaugeArt.Edge.HORIZONTAL, S, 450, 84);
            GaugeArt.edgewisePointer(a, S, 1500);
            GaugeArt.edgewisePointer(GaugeArt.Edge.HORIZONTAL, b, S, 1500);
            helper.assertTrue(java.util.Arrays.equals(a.argb, b.argb), "the horizontal form is the phase 1 meter");
            helper.succeed();
        }
    }
}
