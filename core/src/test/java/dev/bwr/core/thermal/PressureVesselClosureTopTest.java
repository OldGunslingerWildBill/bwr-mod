package dev.bwr.core.thermal;

import dev.bwr.core.Check;
import dev.bwr.core.CoreConfig;

/**
 * The closed vessel's top: the real flange (+225 in on Columbia), the head and its vent above it, flood-up with the head on,
 * the shutdown range following it to the top tap, the narrow, wide and upset ranges pegging, the head-off well at the real
 * flange, and a vessel with no top modelled being exactly what it was.
 */
public final class PressureVesselClosureTopTest {

    private static final double TOL = 1.0e-6;

    private PressureVesselClosureTopTest() {
    }

    private static PressureVessel cold() {
        PressureVessel v = new PressureVessel(new CoreConfig());
        v.initialiseCold();
        v.setClosureTop(PressureVessel.COLUMBIA_FLANGE_LEVEL_IN);
        return v;
    }

    private static PressureVessel.Well well() {
        return new PressureVessel.Well(4.0, new double[] {1.0, 1.0, 0.5}, new double[] {80.0, 80.0, 60.0});
    }

    public static void test01_belowTheFlangeATopChangesNothing() {
        PressureVessel plain = new PressureVessel(new CoreConfig());
        plain.initialiseCold();
        PressureVessel topped = cold();
        for (double level : new double[] {-400, -167, 8, 60, 61, 120, 224.9, 225}) {
            plain.setCollapsedLevelIn(level);
            topped.setCollapsedLevelIn(level);
            Check.exactly(plain.getLiquidMassKg(), topped.getLiquidMassKg(), "inventory at " + level);
            Check.exactly(plain.getCollapsedLevelIn(), topped.getCollapsedLevelIn(), "level at " + level);
        }
        Check.exactly(225.0, topped.getFlangeLevelIn(), "the real flange");
        Check.exactly(60.0, plain.getFlangeLevelIn(), "a bare vessel keeps +60");
    }

    public static void test02_withTheHeadOnItFloodsUpThroughTheDomeAndTheLevelReadsBack() {
        PressureVessel v = cold();
        double previousMass = 0.0;
        for (double level : new double[] {226, 250, 300, 340, 350, 360, 399}) {
            v.setCollapsedLevelIn(level);
            Check.absolute(level, v.getCollapsedLevelIn(), 1.0e-5, "reads back at " + level);
            Check.greaterThan(previousMass, v.getLiquidMassKg(), "more water the higher it stands");
            previousMass = v.getLiquidMassKg();
        }
        // a dome gets narrower going up: the same rise takes less water near the top
        PressureVessel a = cold();
        a.setCollapsedLevelIn(235);
        PressureVessel b = cold();
        b.setCollapsedLevelIn(225);
        double low = a.getLiquidMassKg() - b.getLiquidMassKg();
        a.setCollapsedLevelIn(345);
        b.setCollapsedLevelIn(335);
        double high = a.getLiquidMassKg() - b.getLiquidMassKg();
        Check.greaterThan(high, low, "ten inches low in the head take more water than ten inches near the crown");
    }

    public static void test03_theVesselIsSolidAtTheTopTapAndNoHigher() {
        PressureVessel v = cold();
        double top = v.getHeadTopLevelIn();
        Check.exactly(400.0, top, "Columbia's head top is the +400 in tap");
        v.setCollapsedLevelIn(top);
        double full = v.getLiquidMassKg();
        v.setCollapsedLevelIn(top + 100.0);
        Check.exactly(full, v.getLiquidMassKg(), "asking for more than a full vessel holds gives a full vessel");
        Check.absolute(top, v.getCollapsedLevelIn(), TOL, "the level stays at the top tap");
        Check.absolute(v.getClosedVesselCapacityM3() * 998.0 / 998.0, v.getClosedVesselCapacityM3(), 1.0, "capacity is finite");
        v.restoreLiquidMassKg(full * 1.05);
        Check.absolute(top, v.getCollapsedLevelIn(), TOL, "over-full still reads the top");
    }

    public static void test04_feedwaterFloodsAClosedVesselUpToTheHeadWithNoSpill() {
        PressureVessel v = cold();
        v.setCollapsedLevelIn(200.0);
        v.setFeedwaterFlowKgPerS(1500.0);
        double previous = v.getCollapsedLevelIn();
        for (int i = 0; i < 60000 && v.getCollapsedLevelIn() < v.getHeadTopLevelIn() - 0.01; i++) {
            v.step(0.0, 0.0, 0.0, 0.0, 0.0, 0.05);
            Check.isTrue(v.getCollapsedLevelIn() >= previous - 1.0e-9, "monotone rise");
            previous = v.getCollapsedLevelIn();
            Check.finite(v.getPressurePsig(), "pressure");
            Check.greaterThan(0.0, v.getSteamDomeVolumeM3(), "the steam volume stays positive");
        }
        Check.absolute(400.0, v.getCollapsedLevelIn(), 0.02, "it floods to the top of the head");
        Check.exactly(0.0, v.getWellSpillKgPerS(), "nothing spills with the head on");
        for (int i = 0; i < 400; i++) {
            v.step(0.0, 0.0, 0.0, 0.0, 0.0, 0.05);
        }
        Check.finite(v.getPressurePsig(), "a solid vessel keeps a finite pressure");
        Check.absolute(400.0, v.getCollapsedLevelIn(), 0.02, "and stays at the top");
    }

    public static void test05_theShutdownRangeFollowsTheWholeFloodUp() {
        PressureVessel v = cold();
        double previous = -1.0;
        for (double level : new double[] {1, 30, 59, 100, 224, 225, 226, 260, 300, 349, 351, 380, 399}) {
            v.setCollapsedLevelIn(level);
            double reading = v.getIndicatedLevelIn(PressureVessel.SHUTDOWN_RANGE);
            Check.absolute(level, reading, 1.0e-5, "shutdown range at " + level);
            Check.greaterThan(previous, reading, "rising");
            previous = reading;
        }
        v.setCollapsedLevelIn(450);
        Check.exactly(400.0, v.getIndicatedLevelIn(PressureVessel.SHUTDOWN_RANGE), "pegged at the top of the head");
        Check.exactly(400.0, v.getShutdownRangeLevelIn(), "and the plain reading agrees");
    }

    public static void test06_narrowWideAndUpsetPegHighWhileTheShutdownRangeKeepsReading() {
                PressureVessel v = new PressureVessel(new CoreConfig());
        v.initialiseToNormalLevel();
        v.setClosureTop(PressureVessel.COLUMBIA_FLANGE_LEVEL_IN);
        v.setCollapsedLevelIn(300.0);
        Check.absolute(60.0, v.getIndicatedLevelIn(), TOL, "the narrow and wide range cell pegs at +60 when hot");
        Check.exactly(180.0, v.getIndicatedLevelIn(PressureVessel.UPSET_RANGE), "upset pegs at +180");
        Check.isTrue(v.getIndicatedLevelIn(PressureVessel.SHUTDOWN_RANGE) > 200.0 && v.getIndicatedLevelIn(PressureVessel.SHUTDOWN_RANGE) < 300.0,
                "the cold-calibrated shutdown range reads low when hot but keeps reading: %s", v.getIndicatedLevelIn(PressureVessel.SHUTDOWN_RANGE));
        PressureVessel c = cold();
        c.setCollapsedLevelIn(300.0);
        Check.absolute(300.0, c.getIndicatedLevelIn(PressureVessel.SHUTDOWN_RANGE), TOL, "cold, the shutdown range reads 300");
        Check.exactly(-110.0, c.getIndicatedLevelIn(PressureVessel.FUEL_ZONE_RANGE), "cold, the fuel zone pegs at -110");
    }

    public static void test07_normalOperationIsUntouchedByTheTop() {
        PressureVessel a = new PressureVessel(new CoreConfig());
        a.initialiseToNormalLevel();
        PressureVessel b = new PressureVessel(new CoreConfig());
        b.initialiseToNormalLevel();
        b.setClosureTop(225.0);
        for (int i = 0; i < 200; i++) {
            a.step(3000.0, 0.37, 1500.0, 0.0, 0.0, 0.05);
            b.step(3000.0, 0.37, 1500.0, 0.0, 0.0, 0.05);
        }
        Check.exactly(a.getIndicatedLevelIn(), b.getIndicatedLevelIn(), "wide range");
        Check.exactly(a.getCollapsedLevelIn(), b.getCollapsedLevelIn(), "collapsed level");
        Check.exactly(a.getPressurePsig(), b.getPressurePsig(), "pressure");
        Check.exactly(a.getShutdownRangeLevelIn(), b.getShutdownRangeLevelIn(), "shutdown range");
    }

    public static void test08_headOffTheWellStartsAtTheRealFlange() {
        PressureVessel v = cold();
        v.setWell(well());
        v.setWellSpilling(true);
        v.setCollapsedLevelIn(225.0);
        double atLip = v.getLiquidMassKg();
        double rho = atLip / v.volumeAtFlangeM3();
        v.restoreLiquidMassKg(atLip + 4.0 * rho);
        Check.absolute(225.0, v.getCollapsedLevelIn(), 1.0e-9, "the annulus fills with the level at the real flange");
        v.restoreLiquidMassKg(atLip + 4.0 * rho + 40.0 * rho);
        Check.absolute(225.0 + 0.5 / PressureVessel.METRES_PER_INCH, v.getCollapsedLevelIn(), 1.0e-9, "half a metre up the well");
        Check.absolute(44.0, v.getWellWaterM3(), 1.0e-6, "the water over the flange");
        v.setCollapsedLevelIn(150.0);
        Check.exactly(0.0, v.getWellWaterM3(), "water under the flange is not well water");
        Check.exactly(225.0, v.getFlangeLevelIn(), "flange");
    }

    public static void test09_headOffTheWellFillsAndSpillsAtTheTopOfTheWellNotTheHead() {
        PressureVessel v = cold();
        v.setWell(well());
        v.setWellSpilling(true);
        v.setCollapsedLevelIn(225.0);
        v.setFeedwaterFlowKgPerS(1500.0);
        double top = 225.0 + 2.5 / PressureVessel.METRES_PER_INCH;
        for (int i = 0; i < 20000; i++) {
            v.step(0.0, 0.0, 0.0, 0.0, 0.0, 0.05);
        }
        Check.absolute(top, v.getCollapsedLevelIn(), 0.05, "the well fills to its top");
        Check.greaterThan(1400.0, v.getWellSpillKgPerS(), "and spills over the edge");
    }

    public static void test10_oldSavedWellWaterLoadsIntoAVesselThatNowHoldsItBelowTheFlange() {
        // A mass that stood 3 m up the old +60 well, loaded into a vessel whose flange is now +225.
        PressureVessel old = new PressureVessel(new CoreConfig());
        old.initialiseCold();
        old.setWell(well());
        old.setCollapsedLevelIn(60.0 + 0.5 / PressureVessel.METRES_PER_INCH);
        double mass = old.getLiquidMassKg();
        PressureVessel now = new PressureVessel(new CoreConfig());
        now.initialiseCold();
        now.setClosureTop(225.0);
        now.setWell(well());
        now.setWellSpilling(true);
        now.restoreLiquidMassKg(mass);
        Check.exactly(mass, now.getLiquidMassKg(), "no water made or lost");
        Check.isTrue(now.getCollapsedLevelIn() < 225.0 && now.getCollapsedLevelIn() > 60.0, "it stands in the vessel body: %s", now.getCollapsedLevelIn());
        Check.exactly(0.0, now.getWellWaterM3(), "nothing over the flange");
        now.step(0.0, 0.0, 0.0, 0.0, 0.0, 0.05);
        Check.exactly(0.0, now.getWellSpillKgPerS(), "nothing spills");
                // the same saved water with the head on: still the same place, still no water made
        double level = now.getCollapsedLevelIn();
        now.setWellSpilling(false);
        Check.absolute(level, now.getCollapsedLevelIn(), TOL, "the head on does not move water that is under the flange");
    }

    public static void test11_aShortBuildKeepsTheFlangeClearOfTheNarrowRange() {
        PressureVessel v = new PressureVessel(new CoreConfig());
        v.initialiseCold();
        v.setClosureTop(10.0);
        Check.exactly(75.0, v.getFlangeLevelIn(), "never under +75");
        v.setClosureTop(Double.NaN);
        Check.exactly(225.0, v.getFlangeLevelIn(), "a bad number gives the real flange");
        v.setClosureTop(425.0);
        Check.exactly(600.0, v.getHeadTopLevelIn(), "a taller build's head top follows its flange");
    }

    public static void test12_aSquatBuildHasASquatHeadAndTheTopTapStillFills() {
        PressureVessel v = new PressureVessel(new CoreConfig());
        v.initialiseCold();
        v.setClosureTop(225.0, 300.0);
        Check.exactly(300.0, v.getHeadTopLevelIn(), "the top tap is where the build put it");
        v.setCollapsedLevelIn(280.0);
        Check.absolute(280.0, v.getCollapsedLevelIn(), 1.0e-5, "reads back in the squat head");
        Check.absolute(280.0, v.getIndicatedLevelIn(PressureVessel.SHUTDOWN_RANGE), 1.0e-5, "and the shutdown range follows");
        v.setCollapsedLevelIn(1000.0);
        Check.absolute(300.0, v.getCollapsedLevelIn(), TOL, "full at the squat head's top");
        v.setClosureTop(225.0, 900.0);
        Check.exactly(400.0, v.getHeadTopLevelIn(), "a head is never taller than the real one");
        v.setClosureTop(225.0, 230.0);
        Check.exactly(250.0, v.getHeadTopLevelIn(), "nor lower than a dome's worth");
    }

    public static void test13_liftingTheHeadWithWaterOverTheFlangeMovesItToTheWellAtOnce() {
        PressureVessel v = cold();
        v.setWell(well());
        v.setCollapsedLevelIn(300.0); // head on: the water stands in the dome
        Check.isTrue(v.isWaterInHead(), "water over the flange with the head on is in the head");
        double mass = v.getLiquidMassKg();
        v.setWellSpilling(true); // the head comes off
        Check.isTrue(!v.isWaterInHead(), "with the head off it is in the well");
        Check.exactly(mass, v.getLiquidMassKg(), "no water made or lost");
        // the same water, put into a vessel that never had a head on: the same level
        PressureVessel reference = cold();
        reference.setWell(well());
        reference.setWellSpilling(true);
        reference.restoreLiquidMassKg(mass);
        Check.absolute(reference.getCollapsedLevelIn(), v.getCollapsedLevelIn(), TOL, "the well mapping at once");
        Check.isTrue(v.getCollapsedLevelIn() < 300.0 - 1.0, "a well is wider than the dome, so it stands lower: %s", v.getCollapsedLevelIn());
        // more water follows the well, not the dome (which would peg at the head top)
        v.step(0.0, 0.0, 0.0, 0.0, 0.0, 0.05);
        v.restoreLiquidMassKg(mass * 1.2);
        reference.restoreLiquidMassKg(mass * 1.2);
        Check.absolute(reference.getCollapsedLevelIn(), v.getCollapsedLevelIn(), TOL, "and keeps following it");
        // a reload takes the mapping from the head: the same level before and after
        v.restoreLiquidMassKg(mass);
        double before = v.getCollapsedLevelIn();
        v.adoptHeadMapping();
        Check.absolute(before, v.getCollapsedLevelIn(), TOL, "a reload with the head off reads the same");
    }

    public static void test14_headOnWaterInTheDomeSurvivesAReload() {
        PressureVessel v = cold();
        v.setWell(well());
        v.setCollapsedLevelIn(300.0);
        double mass = v.getLiquidMassKg();
        double level = v.getCollapsedLevelIn();
        PressureVessel loaded = cold();
        loaded.setWell(well());
        loaded.restoreLiquidMassKg(mass);
        loaded.adoptHeadMapping();
        Check.absolute(level, loaded.getCollapsedLevelIn(), TOL, "a reload with the head on reads the same");
    }

    public static void test15_aHeadSeatedOverAFloodedWellKeepsReadingTheWellAfterAReload() {
        PressureVessel v = cold();
        v.setWell(well());
        v.setWellSpilling(true); // head off
        v.setCollapsedLevelIn(225.0);
        v.restoreLiquidMassKg(v.getLiquidMassKg() + 12.0 * v.getLiquidMassKg() / v.volumeAtFlangeM3());
        double level = v.getCollapsedLevelIn();
        double mass = v.getLiquidMassKg();
        v.setWellSpilling(false); // the head goes on over the water
        Check.isTrue(!v.isWaterInHead(), "the water stays where it is: in the well");
        Check.absolute(level, v.getCollapsedLevelIn(), TOL, "and reads the same");
        PressureVessel loaded = cold();
        loaded.setWell(well());
        loaded.restoreLiquidMassKg(mass);
        loaded.adoptHeadMapping(false);
        Check.absolute(level, loaded.getCollapsedLevelIn(), TOL, "a reload that is told the mapping reads the same level");
    }
}
