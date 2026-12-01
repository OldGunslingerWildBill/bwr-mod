package dev.bwr.core.poison;

import dev.bwr.core.Check;
import dev.bwr.core.CoreConfig;
import dev.bwr.core.ReactorCore;
import dev.bwr.core.harness.TransientHarness;
import dev.bwr.core.nodal.FluxSolution;

/**
 * Spatial xenon, samarium-149, and what they do to the balance and to the flux shape. The long transients are
 * integrated through {@link NodalPoisons#step} in one minute steps on a real core's flux solution, which is the same
 * arithmetic the tick runs, so hours cost milliseconds.
 */
public final class NodalPoisonsTest {

    private NodalPoisonsTest() {
    }

    private static ReactorCore ratedCore() {
        ReactorCore core = TransientHarness.ratedCore();
        core.setBurnupEnabled(false);
        return core;
    }

    /** Runs {@code hours} at a fission power in one minute steps; returns {peak xenon fraction, hours of the peak}. */
    private static double[] runHours(NodalPoisons poisons, FluxSolution shape, double power, double hours) {
        double peak = 0.0;
        double peakHours = 0.0;
        int steps = (int) Math.round(hours * 60.0);
        for (int i = 1; i <= steps; i++) {
            poisons.step(power, 60.0, shape);
            double f = poisons.xenonFractionForBalance();
            if (f > peak) {
                peak = f;
                peakHours = i / 60.0;
            }
        }
        return new double[]{peak, peakHours};
    }

    public static void test01_ratedEquilibriumKeepsTheLumpedNumbers() {
        ReactorCore core = ratedCore();
        core.getPoisons().setToEquilibrium(1.0);
        FluxSolution shape = core.getFluxSolution();
        // The first step creates the cells at their own local power.
        core.getPoisons().step(1.0, 1.0, shape);
        Check.relative(1.0, core.getPoisons().xenonFractionForBalance(), 1e-3,
                "xenon at rated equilibrium reads one rated equilibrium, as the lumped model did");
        double peaking = core.getPoisons().xenonPeakingFactor();
        Check.greaterThan(1.05, peaking, "cell xenon is not uniform: it follows the flux");
        Check.lessThan(2.0, peaking, "xenon is flatter than the flux because it saturates");
        Check.note("rated equilibrium: xenon fraction %.5f, cell peaking %.3f, cells %d",
                core.getPoisons().xenonFractionForBalance(), peaking, core.getPoisons().cellCount());
    }

    public static void test02_postTripXenonPeakTimingAndSize() {
        ReactorCore core = ratedCore();
        NodalPoisons p = core.getPoisons();
        p.setToEquilibrium(1.0);
        FluxSolution shape = core.getFluxSolution();
        p.step(1.0, 60.0, shape);
        double before = p.xenonFractionForBalance();
        double[] peak = runHours(p, shape, 0.0, 48.0);
        Check.inRange(6.5, 11.0, peak[1], "hours from trip to the xenon peak");
        Check.inRange(1.8, 2.6, peak[0] / before, "peak xenon over the full-power value");
        double worth = -0.028 * peak[0];
        Check.lessThan(-0.045, worth, "the post-trip peak is worth well over 4 percent");
        double after48 = p.xenonFractionForBalance();
        Check.lessThan(0.45, after48 / before, "two days after the trip the xenon is mostly gone");
        Check.note("post-trip xenon: peak %.3f x full power at %.2f h, worth %.4f dk/k; 48 h: %.3f x", peak[0] / before, peak[1],
                worth, after48 / before);
    }

    public static void test03_burnoutOnRestartAtPower() {
        ReactorCore core = ratedCore();
        NodalPoisons p = core.getPoisons();
        p.setToEquilibrium(1.0);
        FluxSolution shape = core.getFluxSolution();
        p.step(1.0, 60.0, shape);
        runHours(p, shape, 0.0, 9.0);
        double peak = p.xenonFractionForBalance();
        // Restart at power: the flux burns the xenon off in a few hours, far faster than decay alone.
        runHours(p, shape, 1.0, 4.0);
        double afterFour = p.xenonFractionForBalance();
        Check.lessThan(peak, afterFour, "burnout: xenon falls once the reactor is back at power");
        runHours(p, shape, 1.0, 40.0);
        Check.relative(1.0, p.xenonFractionForBalance(), 0.02, "and settles at the full-power equilibrium again");
        Check.note("burnout: peak %.3f, 4 h after restart %.3f, 44 h after %.3f x equilibrium", peak, afterFour,
                p.xenonFractionForBalance());
    }

    public static void test04_samariumEquilibriumWorthDoesNotDependOnPower() {
        ReactorCore full = ratedCore();
        full.getPoisons().setToEquilibrium(1.0);
        full.getPoisons().step(1.0, 60.0, full.getFluxSolution());
        double w = full.getPoisons().samariumDkOverK();
        Check.inRange(-0.0080, -0.0060, w, "equilibrium samarium worth, dk/k");
        Check.relative(-0.0070, full.getReactivityBreakdown().samariumDkOverK(), 1e-3, "the balance carries it");

        // Three weeks at 40 % power from the same start reaches the same worth: samarium is flux independent.
        ReactorCore part = ratedCore();
        NodalPoisons p = part.getPoisons();
        p.setToEquilibrium(1.0);
        FluxSolution shape = part.getFluxSolution();
        p.step(0.4, 60.0, shape);
        runHours(p, shape, 0.4, 100.0 * 24.0);
        Check.relative(w, p.samariumDkOverK(), 0.01, "samarium worth after 100 days at 40 % power");
        Check.note("samarium equilibrium worth %.5f dk/k, same at 40 %% power: %.5f", w, p.samariumDkOverK());
    }

    public static void test05_samariumRisesAfterShutdownAndNeverDecays() {
        ReactorCore core = ratedCore();
        NodalPoisons p = core.getPoisons();
        p.setToEquilibrium(1.0);
        FluxSolution shape = core.getFluxSolution();
        p.step(1.0, 60.0, shape);
        double atPower = p.samariumDkOverK();
        double previous = atPower;
        boolean monotonic = true;
        for (int h = 1; h <= 400; h++) {
            runHours(p, shape, 0.0, 1.0);
            double now = p.samariumDkOverK();
            monotonic &= now <= previous + 1e-15;
            previous = now;
        }
        double rise = previous - atPower;
        Check.isTrue(monotonic, "samarium worth only ever gets more negative after shutdown: it is stable");
        Check.inRange(-0.0045, -0.0020, rise, "promethium decay adds this much worth, dk/k");
        // The rise has a 53 hour half-life: half of it in 53 hours.
        ReactorCore again = ratedCore();
        NodalPoisons q = again.getPoisons();
        q.setToEquilibrium(1.0);
        FluxSolution shapeAgain = again.getFluxSolution();
        q.step(1.0, 60.0, shapeAgain);
        runHours(q, shapeAgain, 0.0, 53.1);
        double half = (q.samariumDkOverK() - atPower) / rise;
        Check.inRange(0.45, 0.55, half, "fraction of the rise reached after one promethium half-life");
        // Burnout: back at power it returns to the equilibrium worth.
        runHours(p, shape, 1.0, 21.0 * 24.0);
        Check.relative(atPower, p.samariumDkOverK(), 0.02, "three weeks at power burns the extra samarium off");
        Check.note("samarium: %.5f dk/k at power, rises by %.5f after shutdown (fraction after one half-life %.2f), burned out to %.5f",
                atPower, rise, half, p.samariumDkOverK());
    }

    public static void test06_aCleanCoreHasNoSamariumAndItBuildsOverDays() {
        ReactorCore core = new ReactorCore(new CoreConfig());
        Check.exactly(0.0, core.getPoisons().samariumDkOverK(), "a fresh core has none");
        core.initialiseAtTotalPowerFraction(1e-8);
        Check.greaterThan(-1e-6, core.getPoisons().samariumDkOverK(), "a source-range hot start has almost none");
        // Building up from nothing takes days, at a rate set by the flux.
        ReactorCore run = ratedCore();
        NodalPoisons p = run.getPoisons();
        FluxSolution shape = run.getFluxSolution();
        p.step(1.0, 60.0, shape);
        p.clear();
        p.step(1.0, 60.0, shape);
        runHours(p, shape, 1.0, 24.0);
        double day = p.samariumDkOverK();
        runHours(p, shape, 1.0, 24.0 * 20.0);
        double eq = NodalPoisons.EQUILIBRIUM_SAMARIUM_WORTH_DK_K;
        Check.inRange(0.005, 0.3, day / eq, "a day at power builds a small part of the equilibrium samarium");
        Check.inRange(0.7, 1.05, p.samariumDkOverK() / eq, "three weeks get most of the way there");
        Check.note("samarium from clean: %.1f %% of equilibrium after 1 day, %.1f %% after three weeks", 100 * day / eq,
                100 * p.samariumDkOverK() / eq);
    }

    public static void test07_cellsFollowTheLocalFluxAndTheShapeFeedbackActs() {
        ReactorCore core = ratedCore();
        NodalPoisons p = core.getPoisons();
        p.setToEquilibrium(1.0);
        FluxSolution shape = core.getFluxSolution();
        p.step(1.0, 60.0, shape);
        double[] axialAtPower = p.axialXenonProfile();
        Check.isTrue(axialAtPower.length == NodalPoisons.AXIAL_ZONES, "one axial entry per zone");
        double max = 0;
        double min = 1e9;
        for (double v : axialAtPower) {
            max = Math.max(max, v);
            min = Math.min(min, v);
        }
        Check.greaterThan(1.02, max / min, "the axial xenon profile is not flat in a bottom-peaked core");

        double radialBefore = shape.radialPeakingFactor();
        // Nine hours after a trip the xenon is at its peak and distributed like the iodine, which was made where the flux was.
        runHours(p, shape, 0.0, 9.0);
        core.refreshFuelDefinitions();
        FluxSolution later = core.getFluxSolution();
        double radialAfter = later.radialPeakingFactor();
        Check.lessThan(radialBefore, radialAfter, "xenon flattens the radial power shape (the centre is poisoned most)");
        Check.note("radial peaking %.5f at power, %.5f with the post-trip xenon distribution; axial xenon max/min %.3f",
                radialBefore, radialAfter, max / min);
    }

    public static void test08_nothingChangesWhenNoShapeIsAvailable() {
        // No flux solution: the model is the lumped one, bit for bit.
        Xenon lumped = Xenon.atEquilibrium(1.0);
        Xenon mirror = Xenon.atEquilibrium(1.0);
        NodalPoisons p = new NodalPoisons(mirror);
        for (int i = 0; i < 600; i++) {
            lumped.step(0.0, 60.0);
            p.step(0.0, 60.0, null);
        }
        Check.exactly(lumped.xenonAtomsPerCm3(), mirror.xenonAtomsPerCm3(), "lumped xenon with no shape");
        Check.exactly(lumped.iodineAtomsPerCm3(), mirror.iodineAtomsPerCm3(), "lumped iodine with no shape");
    }

    public static void test09_saveRoundTripIsExactAndOldSavesGetDefaults() {
        ReactorCore core = ratedCore();
        NodalPoisons p = core.getPoisons();
        p.setToEquilibrium(1.0);
        FluxSolution shape = core.getFluxSolution();
        runHours(p, shape, 0.0, 5.0);
        runHours(p, shape, 0.6, 7.0);
        double[] saved = p.toArray(0.0);
        Check.isTrue(saved.length > 1000 && saved.length < 20_000, "cells are saved, coarsely: " + saved.length);

        Xenon mirror = new Xenon();
        NodalPoisons q = new NodalPoisons(mirror);
        mirror.setInventoriesAtomsPerCm3(core.getXenon().iodineAtomsPerCm3(), core.getXenon().xenonAtomsPerCm3());
        Check.isTrue(q.restoreArray(saved), "the array restores");
        double[] again = q.toArray(0.0);
        Check.isTrue(java.util.Arrays.equals(saved, again), "restore then save gives the same array, every double");
        Check.exactly(p.samariumDkOverK(), q.samariumDkOverK(), "samarium worth after the round trip");

        // A damaged array is refused.
        double[] bad = java.util.Arrays.copyOf(saved, saved.length - 1);
        Check.isTrue(!new NodalPoisons(new Xenon()).restoreArray(bad), "a truncated array is refused");
        Check.isTrue(!new NodalPoisons(new Xenon()).restoreArray(new double[]{1, 2}), "short array refused");

        // An old save has averages only: a core with burnup gets the full equilibrium samarium, a clean one none.
        NodalPoisons old = new NodalPoisons(new Xenon());
        old.restoreLegacy(Xenon.equilibriumIodine(1.0), Xenon.equilibriumXenon(1.0), true);
        Check.relative(-0.0070, old.samariumDkOverK(), 1e-9, "old save of a burned core: equilibrium samarium");
        NodalPoisons clean = new NodalPoisons(new Xenon());
        clean.restoreLegacy(0.0, 0.0, false);
        Check.exactly(0.0, clean.samariumDkOverK(), "old save of a clean core: no samarium");
        Check.note("save round trip: %d doubles, identical after restore", saved.length);
    }

    public static void test10_theBalanceCarriesBothAndASnapshotReproducesIt() {
        ReactorCore core = ratedCore();
        var b = core.getReactivityBreakdown();
        Check.exactly(b.rodsDkOverK() + b.voidDkOverK() + b.dopplerDkOverK() + b.xenonDkOverK()
                        + b.pressureDkOverK() + b.fuelDkOverK() + b.boronDkOverK() + b.samariumDkOverK(),
                b.totalDkOverK(), "the total is the sum of all eight components");
        Check.lessThan(0.0, b.samariumDkOverK(), "samarium is a negative term");
        ReactorCore restored = new ReactorCore(new CoreConfig());
        restored.fromState(core.toState());
        Check.exactly(core.getReactivityBreakdown().samariumDkOverK(), restored.getReactivityBreakdown().samariumDkOverK(),
                "samarium term after restore");
        Check.exactly(core.getReactivityBreakdown().xenonDkOverK(), restored.getReactivityBreakdown().xenonDkOverK(),
                "xenon term after restore");
    }
}
