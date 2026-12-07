package dev.bwr.core;

import dev.bwr.core.fuel.*;
import dev.bwr.core.kinetics.*;
import dev.bwr.core.nodal.NodalFluxSolver;

public final class FuelVarietyTest {
    private static void check(boolean b, String why) { if (!b) throw new AssertionError(why); }
    private static void near(double a, double b) { check(Math.abs(a-b) < 1e-10, a + " != " + b); }
    private static FuelType type(String name) { return FuelType.presets().stream().filter(t -> t.name().equals(name)).findFirst().orElseThrow(); }
    public static void test01_catalogAndUraniumCurve() {
        check(FuelType.presets().size() == 20, "Missing fuel grades");
        check(FuelType.presets().stream().map(FuelType::name).distinct().count() == 20, "Duplicate grade");
        double previous = 0;
        for (String name : new String[]{"natural_uranium", "uranium_12", "uranium_14", "uranium_27", "leu", "uranium_495", "uranium_8"}) {
            var fuel = new FuelAssembly(type(name)); check(fuel.baseKInf() > previous, "Enrichment curve regressed: " + name); previous = fuel.baseKInf();
        }
        check(new FuelAssembly(type("natural_uranium")).kInf() < 1, "Natural uranium mislabeled as self-sustaining BWR fuel");
        check(new FuelAssembly(type("gadolinia_uranium")).kInf() < new FuelAssembly(FuelType.LEU).kInf(), "Gadolinia does not absorb");
        near(FuelType.LEU.kInfBase(), 1.22); near(FuelType.HEU.kInfBase(), 1.45);
    }
    public static void test02_insertsDoNotBecomeFuelAndShuffleKeepsExposure() {
        var loading = new CoreLoading(3); loading.load(0, new FuelAssembly(FuelType.LEU));
        var insert = new CoreInsert(CoreInsert.Kind.COBALT_TARGET, 333); loading.loadInsert(4, insert);
        check(loading.isOccupied(4) && loading.assemblyAt(4) == null, "Non-fuel occupancy lost");
        near(loading.loadedAssemblyCount(), 1); near(loading.totalHeavyMetalTonnes(), .18); near(loading.powerWeight(4), 0);
        try { loading.load(4, new FuelAssembly(FuelType.LEU)); throw new AssertionError("Overwrote target"); } catch (IllegalStateException expected) { }
        loading.swap(0, 4); check(loading.insertAt(0) == insert && loading.assemblyAt(4) != null, "Shuffle lost inventory");
        near(loading.insertAt(0).exposureSeconds(), 333); loading.unloadAll(); near(loading.insertCount(), 0);
    }
    public static void test03_absorbersReduceMultiplicationAndMakeNoHeat() {
        var config = new CoreConfig(); var loading = new CoreLoading(5);
        for (int i=0; i<25; i++) if (i != 12) loading.load(i, new FuelAssembly(FuelType.LEU));
        double clean = loading.kEffAllRodsOut();
        loading.loadInsert(12, new CoreInsert(CoreInsert.Kind.BORON_ABSORBER, 0));
        check(loading.kEffAllRodsOut() < clean, "Fixed absorber missing from bulk balance");
        var solver = new NodalFluxSolver(config, loading); loading.setPowerWeightSource(solver); loading.powerWeights();
        near(loading.powerWeight(12), 0); near(loading.assemblyThermalMW(3000)[12], 0);
        check(solver.lastSolution().assemblyFlux(12) > 0, "Target has no incident flux");
    }
    public static void test04_sourcesAreAdditiveAndSecondaryNeedsActivation() {
        var source = new CoreInsert(CoreInsert.Kind.ANTIMONY_BERYLLIUM_SOURCE, 0); near(source.sourcePerSecond(), 0);
        source.irradiate(1,24 * 3600); near(source.progress(), .5); check(source.sourcePerSecond() > 0, "Secondary source not activated");
        var config = new CoreConfig(); var base = new PointKinetics(config, DelayedNeutronData.U235);
        var added = new PointKinetics(config, DelayedNeutronData.U235);
        added.setInstalledSourcePerSecond(.02); double before = added.getSourceStrengthPerSecond();
        for(int i=0;i<100;i++) { base.step(-.1,.05); added.step(-.1,.05); }
        check(added.getNeutronPowerFraction() > base.getNeutronPowerFraction(), "Source missing from kinetics");
        near(added.getSourceStrengthPerSecond(), before); added.setInstalledSourcePerSecond(0);
    }
    public static void test05_targetProgressIsFiniteAndBounded() {
        var target = new CoreInsert(CoreInsert.Kind.TRITIUM_TARGET, 0);
        for(double v:new double[]{0, -1, Double.NaN, Double.POSITIVE_INFINITY}) target.irradiate(v,1800);
        double duration = CoreInsert.Kind.TRITIUM_TARGET.exposureSeconds;
        near(target.progress(),0); target.irradiate(.5,duration); near(target.progress(),.5);
        var restored = new CoreInsert(target.kind(),target.exposureSeconds()); restored.irradiate(1,duration);
        check(restored.complete(),"Target did not complete"); near(restored.progress(),1);
        restored.irradiate(100,1e9); near(restored.progress(),1);
        var empty = new CoreLoading(3);empty.loadInsert(4,restored);near(empty.loadedAssemblyCount(),0);near(empty.kEffAllRodsOut(),0);
    }
    public static void test06_irradiationRequiresRunningDaysAndKeepsOldExposure() {
        CoreInsert.Kind[] kinds = {CoreInsert.Kind.ANTIMONY_BERYLLIUM_SOURCE, CoreInsert.Kind.COBALT_TARGET,
                CoreInsert.Kind.TRITIUM_TARGET, CoreInsert.Kind.SILICON_TARGET};
        double[] hours = {48, 72, 168, 24};
        double[] oldSeconds = {600, 1200, 1800, 900};
        for (int i=0; i<kinds.length; i++) {
            var insert = new CoreInsert(kinds[i], oldSeconds[i]);
            near(insert.exposureSeconds(), oldSeconds[i]);
            check(insert.progress() < .02 && !insert.complete(), "Old short batch became a full multi-day batch");
            var fresh = new CoreInsert(kinds[i], 0);
            fresh.irradiate(.5, hours[i] * 3600); near(fresh.progress(), .5);
            fresh = new CoreInsert(fresh.kind(),fresh.exposureSeconds());
            fresh.irradiate(0, 30 * 24 * 3600); near(fresh.progress(), .5);
            fresh.irradiate(.5, hours[i] * 3600); near(fresh.progress(), 1);
        }
    }
    /** Reference average burnup, written out here so the loading's remembered answer is checked against a fresh sum. */
    private static double freshAverageBurnup(CoreLoading loading) {
        double mass = 0, exposure = 0;
        for (var a : loading.positions()) if (a != null) { mass += a.heavyMetalMassTonnes(); exposure += a.heavyMetalMassTonnes() * a.burnupMwdPerTonne(); }
        return mass > 0 ? exposure / mass : 0;
    }
    private static void sameAsFresh(CoreLoading loading, String when) {
        powerWeightsWarm(loading);
        // Read twice: the second read is the remembered one.
        for (int i = 0; i < 2; i++) {
            check(loading.isEndOfCycle() == (loading.kEffAllRodsOut() <= 1.0), "end of cycle stale " + when);
            check(Double.doubleToRawLongBits(loading.averageBurnupMwdPerTonne()) == Double.doubleToRawLongBits(freshAverageBurnup(loading)), "average burnup stale " + when);
        }
    }
    private static void powerWeightsWarm(CoreLoading loading) { loading.powerWeight(0); }
    /** The remembered end-of-cycle flag and average burnup follow every kind of change to the loading, never one read late. */
    public static void test07_endOfCycleAndAverageBurnupMemoFollowTheLoading() {
        var loading = new CoreLoading(4);
        String[] fuels = {"leu", "uranium_8", "gadolinia_uranium", "leu", "uranium_495", "leu", "natural_uranium", "leu"};
        for (int i = 0; i < fuels.length; i++) loading.load(i + 3, new FuelAssembly(type(fuels[i])));
        sameAsFresh(loading, "fresh load");
        boolean sawFresh = loading.isEndOfCycle(), sawFlip = false;
        for (int step = 0; step < 14; step++) {
            for (var a : loading.positions()) if (a != null) a.accumulateBurnupMwdPerTonne(4000);
            sameAsFresh(loading, "after accumulate " + step);
            if (loading.isEndOfCycle() != sawFresh) sawFlip = true;
        }
        check(sawFlip, "the test never reached end of cycle, so it did not exercise the flip");
        loading.assemblyAt(4).setBurnupMwdPerTonne(0); sameAsFresh(loading, "set burnup");
        loading.assemblyAt(5).setGadoliniaRemainingFraction(0); sameAsFresh(loading, "set gadolinia");
        loading.swap(3, 10); sameAsFresh(loading, "swap");
        loading.unload(5); sameAsFresh(loading, "unload");
        loading.load(5, new FuelAssembly(FuelType.LEU)); sameAsFresh(loading, "load");
        loading.setNonLeakageProbability(0.5); sameAsFresh(loading, "non-leakage");
        loading.setNonLeakageProbability(0.97);
        loading.loadInsert(0, new CoreInsert(CoreInsert.Kind.COBALT_TARGET, 1)); sameAsFresh(loading, "insert");
        loading.invalidateWeights(); sameAsFresh(loading, "invalidate");
        double[] raw = new double[16]; for (int i = 0; i < raw.length; i++) raw[i] = 1 + (i * 7 % 5);
        loading.installWeights(raw); sameAsFresh(loading, "installed weights");
        loading.unloadAll(); sameAsFresh(loading, "empty");
    }
}
