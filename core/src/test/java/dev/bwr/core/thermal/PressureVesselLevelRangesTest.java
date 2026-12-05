package dev.bwr.core.thermal;

import dev.bwr.core.Check;
import dev.bwr.core.CoreConfig;
import dev.bwr.core.PhysicalConstants;

/**
 * The shutdown, upset and fuel zone level ranges [Columbia FSAR Am. 67 7.5.1.1.1]: each reads true at the condition it is
 * calibrated at, pegs at both ends, the shutdown range follows a flood-up over the flange and up the well, and the existing
 * wide-range level is untouched.
 */
public final class PressureVesselLevelRangesTest {

    private static final double TOLERANCE = 1.0e-6;

    private PressureVesselLevelRangesTest() {
    }

    private static PressureVessel cold() {
        PressureVessel v = new PressureVessel(new CoreConfig());
        v.initialiseCold();
        return v;
    }

    private static PressureVessel hot() {
        PressureVessel v = new PressureVessel(new CoreConfig());
        v.initialiseToNormalLevel();
        return v;
    }

    /** A deep well, 11 m of 80 m2 layers, so the shutdown range can be driven past +400 in. */
    private static PressureVessel.Well deepWell() {
        return new PressureVessel.Well(4.0, new double[] {5.0, 6.0}, new double[] {80.0, 80.0});
    }

    public static void test01_eachRangeReadsTrueAtItsCalibrationCondition() {
        PressureVessel c = cold();
        for (double level : new double[] {1, 10, 59, 120, 300, 399}) {
            c.setCollapsedLevelIn(level);
            Check.absolute(level, c.getIndicatedLevelIn(PressureVessel.SHUTDOWN_RANGE), TOLERANCE, "shutdown range, cold, true " + level);
        }
        for (double level : new double[] {-309, -250, -150, -111}) {
            c.setCollapsedLevelIn(level);
            Check.absolute(level, c.getIndicatedLevelIn(PressureVessel.FUEL_ZONE_RANGE), TOLERANCE, "fuel zone, cold, true " + level);
        }
        PressureVessel h = hot();
        for (double level : new double[] {1, 20, 54.5, 100, 179}) {
            h.setCollapsedLevelIn(level);
            Check.absolute(h.getTwoPhaseLevelIn(), h.getIndicatedLevelIn(PressureVessel.UPSET_RANGE), TOLERANCE,
                    "upset range, hot, true " + level);
        }
    }

    public static void test02_eachRangePegsAtBothEnds() {
        PressureVessel c = cold();
        c.setCollapsedLevelIn(-100);
        Check.exactly(0.0, c.getIndicatedLevelIn(PressureVessel.SHUTDOWN_RANGE), "shutdown range bottoms out at 0");
        c.setCollapsedLevelIn(450);
        Check.exactly(400.0, c.getIndicatedLevelIn(PressureVessel.SHUTDOWN_RANGE), "shutdown range pegs at +400");
        c.setCollapsedLevelIn(-400);
        Check.exactly(-310.0, c.getIndicatedLevelIn(PressureVessel.FUEL_ZONE_RANGE), "fuel zone bottoms out at -310");
        c.setCollapsedLevelIn(-50);
        Check.exactly(-110.0, c.getIndicatedLevelIn(PressureVessel.FUEL_ZONE_RANGE), "fuel zone pegs at -110");
        PressureVessel h = hot();
        h.setCollapsedLevelIn(-20);
        Check.exactly(0.0, h.getIndicatedLevelIn(PressureVessel.UPSET_RANGE), "upset range bottoms out at 0");
        h.setCollapsedLevelIn(300);
        Check.exactly(180.0, h.getIndicatedLevelIn(PressureVessel.UPSET_RANGE), "upset range pegs at +180");
        // The upset cell is hot-calibrated: fed cold water it would read past its scale, and stops at the end of it.
        c.setCollapsedLevelIn(300);
        Check.exactly(180.0, c.getIndicatedLevelIn(PressureVessel.UPSET_RANGE), "a cold upset range cannot read past +180");
    }

    public static void test03_theShutdownRangeFollowsAFloodUpOverTheFlangeAndPegs() {
        PressureVessel v = cold();
        v.setWell(deepWell());
        v.setCollapsedLevelIn(59.0);
        Check.absolute(59.0, v.getIndicatedLevelIn(PressureVessel.SHUTDOWN_RANGE), TOLERANCE, "just under the flange");
        double previous = v.getIndicatedLevelIn(PressureVessel.SHUTDOWN_RANGE);
        for (double metres : new double[] {0.5, 1.0, 2.0, 4.0, 6.0, 8.0}) {
            double level = PressureVessel.FLANGE_LEVEL_IN + metres / PressureVessel.METRES_PER_INCH;
            v.setCollapsedLevelIn(level);
            double reading = v.getIndicatedLevelIn(PressureVessel.SHUTDOWN_RANGE);
            Check.absolute(level, reading, TOLERANCE, "the flange plus " + metres + " m of water in the well");
            Check.isTrue(reading > previous, "it keeps rising: %s after %s", reading, previous);
            previous = reading;
        }
        v.setCollapsedLevelIn(PressureVessel.FLANGE_LEVEL_IN + 10.5 / PressureVessel.METRES_PER_INCH);
        Check.exactly(400.0, v.getIndicatedLevelIn(PressureVessel.SHUTDOWN_RANGE), "the well nearly full is past +400 and it pegs");
    }

    public static void test04_withTheHeadOnAndNoWellItFollowsTheClosedVesselLevel() {
        PressureVessel v = cold();
        v.setCollapsedLevelIn(150);
        Check.absolute(150.0, v.getCollapsedLevelIn(), TOLERANCE, "the closed vessel holds water over +60");
        Check.absolute(150.0, v.getIndicatedLevelIn(PressureVessel.SHUTDOWN_RANGE), TOLERANCE, "and the shutdown range reads it");
    }

    public static void test05_theShutdownRangeReadsLowWhenHotAndPressurised() {
        PressureVessel h = hot();
        h.setCollapsedLevelIn(50);
        double hotDensity = Saturation.liquidDensityKgPerM3(h.getPressurePsia());
        double coldDensity = Saturation.liquidDensityKgPerM3(Saturation.psiaFromPsig(PressureVessel.COLD_SHUTDOWN_PRESSURE_PSIG));
        double expected = h.getTwoPhaseLevelIn() * hotDensity / coldDensity;
        Check.absolute(expected, h.getIndicatedLevelIn(PressureVessel.SHUTDOWN_RANGE), TOLERANCE, "hot water is lighter than the cell was told");
        Check.isTrue(h.getIndicatedLevelIn(PressureVessel.SHUTDOWN_RANGE) < 40.0,
                "50 in of hot water reads well under 50 in on the cold cell: %s", h.getIndicatedLevelIn(PressureVessel.SHUTDOWN_RANGE));
        PressureVessel f = hot();
        f.setCollapsedLevelIn(-150);
        Check.isTrue(f.getIndicatedLevelIn(PressureVessel.FUEL_ZONE_RANGE) < -150.0, "the cold fuel zone cell reads low hot too");
    }

    public static void test06_theExistingWideRangeLevelIsUnchanged() {
        // The original maths, written out again with the default taps (-320 in, 380 in apart) and the hot calibration.
        for (int state = 0; state < 4; state++) {
            PressureVessel v = state < 2 ? cold() : hot();
            double level = new double[] {-100, 40, 8, 100}[state];
            v.setCollapsedLevelIn(level);
            double psia = v.getPressurePsia();
            double calPsia = Saturation.psiaFromPsig(PressureVessel.CALIBRATION_PRESSURE_PSIG);
            double legM = 380.0 * PressureVessel.METRES_PER_INCH;
            double variableCal = Saturation.liquidDensityKgPerM3(calPsia);
            double refCal = Saturation.liquidDensityFromTemperatureKgPerM3(PressureVessel.CALIBRATION_DRYWELL_TEMPERATURE_C);
            double ref = Saturation.liquidDensityFromTemperatureKgPerM3(v.getDrywellTemperatureC());
            double above = Math.min(Math.max((v.getTwoPhaseLevelIn() + 320.0) * PressureVessel.METRES_PER_INCH, 0.0), legM);
            double expected = -320.0 + (legM * (refCal - ref) / variableCal
                    + above * Saturation.liquidDensityKgPerM3(psia) / variableCal) / PressureVessel.METRES_PER_INCH;
            Check.absolute(expected, v.getIndicatedLevelIn(), 1.0e-9, "wide range, state " + state);
        }
        PressureVessel h = hot();
        h.setCollapsedLevelIn(8);
        Check.absolute(h.getTwoPhaseLevelIn(), h.getIndicatedLevelIn(), TOLERANCE, "reads true at its hot calibration");
        h.setCollapsedLevelIn(200);
        Check.absolute(60.0, h.getIndicatedLevelIn(), TOLERANCE, "still pegs at +60");
        Check.isTrue(PhysicalConstants.INSTRUMENT_ZERO_ABOVE_VESSEL_ZERO_IN > 0, "scale unchanged");
    }

    public static void test07_aTallerBuildMovesOnlyTheShutdownRangeTop() {
        PressureVessel shortBuild = cold();
        shortBuild.setShutdownRangeTopIn(300.0);
        PressureVessel tallBuild = cold();
        tallBuild.setShutdownRangeTopIn(600.0);
        Check.exactly(400.0, cold().getShutdownRangeTopIn(), "the default is Columbia's +400");
        for (double level : new double[] {-250, -167, -120, 20, 100, 250}) {
            shortBuild.setCollapsedLevelIn(level);
            tallBuild.setCollapsedLevelIn(level);
            Check.exactly(shortBuild.getIndicatedLevelIn(PressureVessel.FUEL_ZONE_RANGE), tallBuild.getIndicatedLevelIn(PressureVessel.FUEL_ZONE_RANGE),
                    "fuel zone, same water height " + level);
            Check.exactly(shortBuild.getIndicatedLevelIn(PressureVessel.UPSET_RANGE), tallBuild.getIndicatedLevelIn(PressureVessel.UPSET_RANGE),
                    "upset range, same water height " + level);
            Check.exactly(shortBuild.getIndicatedLevelIn(), tallBuild.getIndicatedLevelIn(), "wide range, same water height " + level);
        }
        shortBuild.setCollapsedLevelIn(450);
        tallBuild.setCollapsedLevelIn(450);
        Check.exactly(300.0, shortBuild.getShutdownRangeLevelIn(), "the short vessel pegs at its own top");
        Check.absolute(450.0, tallBuild.getShutdownRangeLevelIn(), TOLERANCE, "the same water reads on up the tall vessel's scale");
        tallBuild.setCollapsedLevelIn(700);
        Check.exactly(600.0, tallBuild.getShutdownRangeLevelIn(), "and it pegs at 600");
        shortBuild.setCollapsedLevelIn(120);
        tallBuild.setCollapsedLevelIn(120);
        Check.absolute(shortBuild.getShutdownRangeLevelIn(), tallBuild.getShutdownRangeLevelIn(), TOLERANCE, "below both tops they read alike");
    }

    public static void test08_theCompensatedFuelZoneReadsTrueWhenHotAndTheRawOneDoesNot() {
        PressureVessel h = hot();
        for (double level : new double[] {-300, -200, -150, -120}) {
            h.setCollapsedLevelIn(level);
            Check.absolute(h.getTwoPhaseLevelIn(), h.getCompensatedLevelIn(PressureVessel.FUEL_ZONE_RANGE), TOLERANCE,
                    "compensated reads true at " + level);
            Check.isTrue(h.getIndicatedLevelIn(PressureVessel.FUEL_ZONE_RANGE) < level - 1.0, "raw reads low hot at %s: %s", level,
                    h.getIndicatedLevelIn(PressureVessel.FUEL_ZONE_RANGE));
        }
        h.setCollapsedLevelIn(-50);
        Check.exactly(-110.0, h.getCompensatedLevelIn(PressureVessel.FUEL_ZONE_RANGE), "compensated pegs at -110");
        h.setCollapsedLevelIn(-400);
        Check.exactly(-310.0, h.getCompensatedLevelIn(PressureVessel.FUEL_ZONE_RANGE), "and at -310");
        PressureVessel c = cold();
        c.setCollapsedLevelIn(-200);
        Check.absolute(c.getIndicatedLevelIn(PressureVessel.FUEL_ZONE_RANGE), c.getCompensatedLevelIn(PressureVessel.FUEL_ZONE_RANGE), TOLERANCE,
                "cold, the two agree");
    }
}
