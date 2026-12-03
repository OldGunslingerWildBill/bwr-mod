package dev.bwr.core;

import dev.bwr.core.cask.CaskThermal;
import dev.bwr.core.cask.CaskThermal.Boundary;
import dev.bwr.core.cask.CaskThermal.State;

public final class A64CaskThermalTest {
    private static void check(boolean b, String m) { if (!b) throw new AssertionError(m); }
    private static final double Q = CaskThermal.DESIGN_HEAT_W;

    public static void test01_designLoadMatchesTheFsarFigures() {
        State s = CaskThermal.steady(Q, Boundary.openAir(25));
        check(s.fuelC > 330 && s.fuelC < 380, "peak cladding about 350 C: " + s.fuelC);
        check(s.fuelC < CaskThermal.CLADDING_LIMIT_C, "inside the licence limit");
        check(s.shellC > 170 && s.shellC < 215, "shell about 190 C: " + s.shellC);
        check(s.outletC > 80 && s.outletC < 115, "outlet air about 95 C: " + s.outletC);
        check(s.surfaceC > 55 && s.surfaceC < 85, "surface about 70 C: " + s.surfaceC);
        check(s.airKgPerS > 0.3 && s.airKgPerS < 0.8, "air flow " + s.airKgPerS);
        Check.note("design load: clad %.0f shell %.0f outlet %.0f surface %.0f air %.2f kg/s", s.fuelC, s.shellC, s.outletC, s.surfaceC, s.airKgPerS);
    }

    public static void test02_hotterWithMoreHeat() {
        double last = 0;
        for (double q : new double[]{2000, 10000, 20000, 36900, 50000}) {
            double t = CaskThermal.steady(q, Boundary.openAir(25)).fuelC;
            check(t > last, "monotonic in heat " + q + " " + t);
            last = t;
        }
        check(CaskThermal.steady(0, Boundary.openAir(25)).fuelC < 25.01, "no heat, ambient");
        check(CaskThermal.steady(2000, Boundary.openAir(25)).fuelC < 80, "2 kW is lukewarm");
    }

    public static void test03_blockedVentsHeatItUp() {
        double[] open = {1.0, 0.75, 0.5, 0.25, 0.0};
        double last = 0;
        for (double f : open) {
            double t = CaskThermal.steady(Q, new Boundary(25, false, 25, true, f, 1.0)).fuelC;
            check(t > last, "less open, hotter: " + f + " " + t);
            last = t;
        }
        // A blocked outlet row alone is as bad as a blocked inlet row.
        double a = CaskThermal.steady(Q, new Boundary(25, false, 25, true, 0.5, 1.0)).fuelC;
        double b = CaskThermal.steady(Q, new Boundary(25, false, 25, true, 1.0, 0.5)).fuelC;
        check(Math.abs(a - b) < 1e-6, "inlet and outlet rows count alike");
        check(CaskThermal.steady(Q, new Boundary(25, false, 25, true, 0, 1)).fuelC > CaskThermal.CLADDING_LIMIT_C, "all blocked passes the limit");
        Check.note("clad when 100/75/50/25/0 percent open: %s", last);
    }

    public static void test04_totalBlockageReachesTheLimitInADayOrTwoNotInMinutes() {
        Boundary open = Boundary.openAir(25);
        State s = CaskThermal.steady(Q, open);
        Boundary blocked = new Boundary(25, false, 25, true, 0, 1);
        double secs = CaskThermal.secondsToLimit(s, Q, blocked);
        check(secs > 6 * 3600 && secs < 4 * 86400, "limit after hours to days: " + secs / 3600 + " h");
        State after = s.copy();
        CaskThermal.advance(after, Q, blocked, 3600);
        check(after.fuelC > s.fuelC && after.fuelC < CaskThermal.CLADDING_LIMIT_C, "an hour warms it but not past the limit " + after.fuelC);
        check(after.airKgPerS == 0.0 && after.airW == 0.0, "no flow with the vents shut");
        CaskThermal.advance(after, Q, new Boundary(25, false, 25, true, 1, 1), 30 * 86400.0);
        check(Math.abs(after.fuelC - s.fuelC) < 2.0, "clearing the vents brings it back: " + after.fuelC);
        Check.note("all vents blocked from the design state: limit in %.1f h", secs / 3600);
    }

    public static void test05_coolsAsTheHeatFalls() {
        State s = CaskThermal.steady(Q, Boundary.openAir(25));
        double prev = s.fuelC;
        for (int d = 0; d < 5; d++) {
            CaskThermal.advance(s, 10000, Boundary.openAir(25), 86400);
            check(s.fuelC < prev, "falling with a smaller load");
            prev = s.fuelC;
        }
        check(s.fuelC > 25, "not instantly");
    }

    public static void test06_underWaterItSitsNearThePoolAndFlooded_fuelIsCooler() {
        Boundary wet = new Boundary(25, true, 35, false, 1, 1);
        State s = CaskThermal.steady(Q, wet);
        check(s.shellC > 35 && s.shellC < 70, "shell near the pool water: " + s.shellC);
        check(s.fuelC < 90, "flooded canister fuel stays cool: " + s.fuelC);
        State sealedWet = CaskThermal.steady(Q, new Boundary(25, true, 35, true, 1, 1));
        check(sealedWet.fuelC > s.fuelC + 50, "a sealed (helium) canister in water is hotter inside: " + sealedWet.fuelC);
        check(CaskThermal.steady(Q, new Boundary(25, true, 60, false, 1, 1)).surfaceC > s.surfaceC + 20, "warmer pool, warmer cask");
        Check.note("in water: clad %.0f shell %.0f; sealed in water: clad %.0f", s.fuelC, s.shellC, sealedWet.fuelC);
    }

    public static void test07_hotDayAndLongGapsAreStable() {
        State hotDay = CaskThermal.steady(Q, Boundary.openAir(40));
        check(hotDay.fuelC > CaskThermal.steady(Q, Boundary.openAir(25)).fuelC + 10, "a hot day adds to the cladding");
        State s = new State(25);
        CaskThermal.advance(s, Q, Boundary.openAir(25), 3.0e8);
        State rest = CaskThermal.steady(Q, Boundary.openAir(25));
        check(Math.abs(s.fuelC - rest.fuelC) < 0.5, "ten years lands on steady state: " + s.fuelC + " vs " + rest.fuelC);
        check(!Double.isNaN(s.fuelC) && !Double.isInfinite(s.fuelC), "finite");
    }

    public static void test08_heatOfFuelStandingInThePoolWarmsThePoolLikeCoveredRacks() {
        dev.bwr.core.pool.SpentFuelPool.Slot[] none = new dev.bwr.core.pool.SpentFuelPool.Slot[0];
        var a = new dev.bwr.core.pool.SpentFuelPool();
        var b = new dev.bwr.core.pool.SpentFuelPool();
        a.configure(49, 10);
        b.configure(49, 10);
        a.restore(9 * 49_000.0, 30.0);
        b.restore(9 * 49_000.0, 30.0);
        for (int i = 0; i < 3600; i++) {
            a.step(1.0, none);
            b.step(1.0, none, 30_000.0);
        }
        double dT = b.temperatureC() - a.temperatureC();
        double expected = 30_000.0 * 3600.0 / (9 * 49_000.0 * dev.bwr.core.pool.SpentFuelPool.CP_KJ_PER_KG_K * 1000.0);
        check(dT > 0.8 * expected && dT < 1.05 * expected, "30 kW for an hour warms 441 t of water by about " + expected + " K: " + dT);
        check(Math.abs(b.coveredDecayW() - 30_000.0) < 1.0 && a.coveredDecayW() == 0.0, "the covered decay power includes it: " + b.coveredDecayW());
        Check.note("30 kW of cask heat for an hour: pool +%.3f K (expected %.3f)", dT, expected);
    }
}
