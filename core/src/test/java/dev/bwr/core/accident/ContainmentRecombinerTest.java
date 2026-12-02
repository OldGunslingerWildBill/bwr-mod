package dev.bwr.core.accident;

import dev.bwr.core.Check;

/** Passive autocatalytic hydrogen recombiners in the containment atmosphere. No venting is involved anywhere. */
public final class ContainmentRecombinerTest {
    private ContainmentRecombinerTest() {
    }

    private static final double KG_PER_H = 1.0 / 3600.0;

    public static void test01_unitRateFollowsConcentrationPressureAndOxygen() {
        double atm = ContainmentAtmosphere.ATMOSPHERIC_PA;
        double two = ContainmentAtmosphere.recombinerUnitRateKgPerH(0.02, 0.21, atm);
        double eight = ContainmentAtmosphere.recombinerUnitRateKgPerH(0.08, 0.21, atm);
        Check.relative(1.0, two, 1e-9, "one unit at 2 vol% H2, air, 1 atm, kg/h");
        Check.inRange(1.0, 5.0, eight, "one unit stays within 1-5 kg/h across 2-8 vol%");
        Check.greaterThan(two, eight, "more hydrogen, more removal");
        Check.greaterThan(two * 1.9, ContainmentAtmosphere.recombinerUnitRateKgPerH(0.02, 0.21, 2.0 * atm),
                "doubling absolute pressure doubles the rate");
        Check.exactly(ContainmentAtmosphere.RECOMBINER_MAX_KG_PER_H,
                ContainmentAtmosphere.recombinerUnitRateKgPerH(0.30, 0.21, 3.0 * atm), "capped at the unit capacity");
        Check.lessThan(two * 0.2, ContainmentAtmosphere.recombinerUnitRateKgPerH(0.02, 0.02, atm),
                "an inerted atmosphere (2% O2) starves the catalyst");
        Check.exactly(0.0, ContainmentAtmosphere.recombinerUnitRateKgPerH(0.05, 0.005, atm), "no oxygen, no reaction");
        Check.exactly(0.0, ContainmentAtmosphere.recombinerUnitRateKgPerH(0.0, 0.21, atm), "no hydrogen, no reaction");
    }

    public static void test02_nothingHappensBelowTheStartThreshold() {
        ContainmentAtmosphere ct = new ContainmentAtmosphere();
        ct.setRecombinerCount(4);
        // About 0.7 vol% hydrogen.
        ContainmentHydrogenTest.run(ct, 0.01, 0, 300, 1.0);
        double before = ct.getHydrogenKg();
        Check.lessThan(100.0 * ContainmentAtmosphere.RECOMBINER_START_FRACTION, ct.getDrywellHydrogenPercent(), "below 2%");
        ContainmentHydrogenTest.run(ct, 0, 0, 600, 1.0);
        Check.exactly(0.0, ct.getRecombinerRateKgPerH(), "recombiners idle below 2 vol%");
        Check.exactly(0.0, ct.getRecombinedKg(), "nothing recombined below 2 vol%");
        Check.relative(before, ct.getHydrogenKg(), 1e-3, "hydrogen unchanged below the threshold");
    }

    public static void test03_recombinersKeepAHydrogenSourceBelowFlammability() {
        // 8 kg/h of hydrogen into an air-filled containment.
        double sourceKgPerS = 8.0 * KG_PER_H;
        ContainmentAtmosphere bare = new ContainmentAtmosphere();
        ContainmentAtmosphere equipped = new ContainmentAtmosphere();
        equipped.setRecombinerCount(6);
        double peak = 0;
        for (int i = 0; i < 6 * 3600 / 5; i++) {
            bare.step(sourceKgPerS, 0, 0, 5.0);
            equipped.step(sourceKgPerS, 0, 0, 5.0);
            peak = Math.max(peak, equipped.getDrywellHydrogenPercent());
        }
        Check.greaterThan(0, bare.getBurnCount(), "without recombiners the hydrogen reaches ignition");
        Check.exactly(0, equipped.getBurnCount(), "six recombiners prevent any burn");
        Check.lessThan(100.0 * ContainmentAtmosphere.FLAMMABILITY_FRACTION, peak, "never flammable");
        Check.greaterThan(10.0, equipped.getRecombinedKg(), "recombiners took most of the hydrogen");
        Check.isFalse(equipped.isFailed(), "containment intact");
        Check.note("6 PARs vs 8 kg/h: peak %.2f%% H2, %.1f kg recombined; bare burned %d time(s)",
                peak, equipped.getRecombinedKg(), bare.getBurnCount());
    }

    public static void test04_recombinersMakeSteamAndHeatAndConsumeOxygen() {
        ContainmentAtmosphere ct = new ContainmentAtmosphere();
        ContainmentAtmosphere control = new ContainmentAtmosphere();
        ct.setRecombinerCount(3);
        ContainmentHydrogenTest.run(ct, 0.02, 0, 900, 1.0);   // ~3.6%, recombiners now running
        ContainmentHydrogenTest.run(control, 0.02, 0, 900, 1.0);
        double steam0 = ct.getSteamKg(), o2 = ct.getOxygenPercent();
        double h2 = ct.getHydrogenKg(), recombined0 = ct.getRecombinedKg();
        ContainmentHydrogenTest.run(ct, 0, 0, 1200, 1.0);
        ContainmentHydrogenTest.run(control, 0, 0, 1200, 1.0);
        double removed = ct.getRecombinedKg() - recombined0;
        Check.greaterThan(0.5, removed, "hydrogen removed in twenty minutes");
        Check.relative(removed, h2 - ct.getHydrogenKg(), 0.02, "hydrogen balance");
        Check.lessThan(ct.getSteamKg() + 1e-9, steam0, "steam produced");
        Check.lessThan(o2, ct.getOxygenPercent(), "oxygen consumed");
        Check.greaterThan(0.0, ct.getRecombinerRateKgPerH(), "rate readout");
        Check.lessThan(5.0 * 3, ct.getRecombinerRateKgPerH() + 1e-9, "never above three units' capacity");
        Check.greaterThan(control.getDrywellGasTemperatureC() + 0.01, ct.getDrywellGasTemperatureC(),
                "reaction heat shows in the gas against a control with no recombiners");
    }

    public static void test05_aStarvedInertedContainmentDoesLittle() {
        ContainmentAtmosphere air = new ContainmentAtmosphere();
        ContainmentAtmosphere inert = new ContainmentAtmosphere();
        inert.initialiseInerted();
        air.setRecombinerCount(4);
        inert.setRecombinerCount(4);
        ContainmentHydrogenTest.run(air, 0.02, 0, 900, 1.0);
        ContainmentHydrogenTest.run(inert, 0.02, 0, 900, 1.0);
        ContainmentHydrogenTest.run(air, 0, 0, 600, 1.0);
        ContainmentHydrogenTest.run(inert, 0, 0, 600, 1.0);
        Check.greaterThan(0.0, air.getRecombinedKg(), "air containment recombines");
        Check.lessThan(air.getRecombinedKg() * 0.25, inert.getRecombinedKg(), "inerted containment recombines far less");
        Check.exactly(0, inert.getBurnCount(), "no burn while inerted");
    }

    public static void test06_zeroRecombinersChangeNothingAndStateStaysFinite() {
        ContainmentAtmosphere a = new ContainmentAtmosphere();
        ContainmentAtmosphere b = new ContainmentAtmosphere();
        b.setRecombinerCount(5);
        b.setRecombinerCount(0);
        ContainmentHydrogenTest.run(a, 0.03, 0, 1500, 1.0);
        ContainmentHydrogenTest.run(b, 0.03, 0, 1500, 1.0);
        Check.arraysExactly(a.toArray(), b.toArray(), "zero recombiners leave the physics untouched");
        Check.exactly(0.0, b.getRecombinedKg(), "no recombination");
        Check.allFiniteAndNonNegative(new double[] { b.getHydrogenKg(), b.getSteamKg() }, "inventories");
        Check.exactly(ContainmentAtmosphere.SNAPSHOT_LENGTH, b.toArray().length, "snapshot layout unchanged");
    }
}
