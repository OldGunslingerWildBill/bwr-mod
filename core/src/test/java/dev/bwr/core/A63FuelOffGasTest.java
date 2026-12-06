package dev.bwr.core;

import dev.bwr.core.fuel.*;
import dev.bwr.core.offgas.*;
import dev.bwr.core.turbine.*;

public final class A63FuelOffGasTest {
    private static void check(boolean b, String m) { if (!b) throw new AssertionError(m); }
    private static void near(double a, double b, double rel, String m) { if (Math.abs(a - b) > rel * Math.max(1e-30, Math.abs(b))) throw new AssertionError(m + ": " + a + " vs " + b); }

    // ---- fuel wear
    public static void test01_gasReleaseRisesWithBurnupAndTemperature() {
        double lowB = FuelWear.fissionGasReleaseFraction(20000, 700), highB = FuelWear.fissionGasReleaseFraction(60000, 700);
        double hot = FuelWear.fissionGasReleaseFraction(60000, 1200);
        check(lowB < 0.01 && highB > lowB && hot > highB, "FGR trend " + lowB + " " + highB + " " + hot);
        check(FuelWear.fissionGasReleaseFraction(1e9, 3000) <= 0.4, "FGR clamp");
        Check.note("FGR %.4f at 20 GWd, %.4f at 60 GWd, %.4f at 60 GWd hot", lowB, highB, hot);
    }
    public static void test02_rodPressureIsFillPlusReleasedGas() {
        near(FuelWear.rodPressurePa(0, 180, 700), FuelWear.FILL_PRESSURE_PA, 1e-9, "fresh rod is at fill pressure");
        double p = FuelWear.rodPressurePa(60000, 180, 900);
        check(p > 0.5e6 && p < 5e6, "rod pressure order " + p);
        check(FuelWear.rodPressurePa(60000, 180, 1200) > p, "hotter fuel, higher pressure");
        double mol = FuelWear.gasProducedMol(50000, 180);
        check(mol > 10 && mol < 14, "about 12 mol of gas at 50 GWd/tU: " + mol);
        check(FuelWear.ballooningBurst(8e6, 1e5, 900) && !FuelWear.ballooningBurst(8e6, 1e5, 400) && !FuelWear.ballooningBurst(1e6, 7e6, 900), "burst test");
    }
    public static void test03_leakHazardGrowsPastLicensedBurnupAndWithCladdingWear() {
        double base = FuelWear.hazardPerS(5000, 0), lic = FuelWear.hazardPerS(60000, 0), over = FuelWear.hazardPerS(80000, 0);
        check(base < 1.1 * FuelWear.BASE_HAZARD_PER_S, "young fuel is at the base hazard");
        check(lic > 1000 * base && over > 5 * lic, "past licence the hazard climbs: " + lic + " " + over);
        check(FuelWear.hazardPerS(5000, 1) > 1000 * base, "cladding wear raises the hazard");
        check(FuelWear.leakProbability(60000, 0, 0) == 0 && FuelWear.leakProbability(60000, 0, 1e8) > 0.5, "probability");
    }
    private static CoreLoading loading(int n, double burnup) {
        var l = new CoreLoading(5);
        for (int i = 0; i < n; i++) { var a = new FuelAssembly(FuelType.LEU); a.setBurnupMwdPerTonne(burnup); l.load(i, a); }
        return l;
    }
    public static void test04_seededDrawIsRepeatableAndLeakersStay() {
        double[] g1 = new double[NobleGas.COUNT], g2 = new double[NobleGas.COUNT];
        var a = loading(12, 75000); var b = loading(12, 75000);
        int na = 0, nb = 0;
        for (int i = 0; i < 40; i++) {
            na += a.advanceWear(new java.util.Random(7 + i), 3000, 200000, 0, 800, g1);
            nb += b.advanceWear(new java.util.Random(7 + i), 3000, 200000, 0, 800, g2);
        }
        check(na == nb && na > 0 && na <= 12, "same seed, same leakers: " + na + " " + nb);
        check(a.leakingCount() == na, "count");
        int before = a.leakingCount();
        a.advanceWear(new java.util.Random(1), 3000, 10, 0, 800, g1);
        check(a.leakingCount() >= before, "leakers do not heal");
        var young = loading(12, 5000);
        int ny = 0;
        for (int i = 0; i < 40; i++) ny += young.advanceWear(new java.util.Random(7 + i), 3000, 200000, 0, 800, g1);
        check(ny == 0, "young fuel does not leak in the same time: " + ny);
    }
    public static void test05_leakingBundleReleasesGasOrderOfOneLeaker() {
        var l = loading(1, 30000);
        l.assemblyAt(0).setLeaking(true);
        double[] g = new double[NobleGas.COUNT];
        l.advanceWear(new java.util.Random(1), 4.4, 10, 0, 800, g);
        double xe133 = g[NobleGas.XE133.ordinal()];
        check(xe133 > 0, "a leaker releases");
        // a one-assembly loading carries all of 4.4 MW; scale to a 4.4 MW bundle of a 3300 MW core: order 1e9..1e11 Bq/s
        check(xe133 > 1e8 && xe133 < 1e12, "Xe-133 " + xe133);
        check(g[NobleGas.XE133.ordinal()] > g[NobleGas.KR87.ordinal()], "long-lived isotopes dominate the leaker signature");
        check(g[NobleGas.I131.ordinal()] < g[NobleGas.XE133.ordinal()] * 0.1, "little iodine goes with steam");
        var sound = loading(1, 30000);
        double[] none = new double[NobleGas.COUNT];
        sound.advanceWear(new java.util.Random(1), 4.4, 10, 0, 800, none);
        check(none[NobleGas.XE133.ordinal()] == 0, "sound fuel releases nothing");
        Check.note("One leaking bundle: %.2e Bq/s Xe-133 (%.0f uCi/s)", xe133, xe133 / 3.7e4);
    }
    public static void test06_assemblyCopyKeepsLeaking() {
        var a = new FuelAssembly(FuelType.LEU); a.setLeaking(true);
        check(a.copy().leaking(), "copy keeps leaking"); check(!new FuelAssembly(FuelType.LEU).leaking(), "fresh bundle is sound");
    }

    // ---- condenser vacuum
    private static SurfaceCondenser running() {
        var c = new SurfaceCondenser(); c.fillCold(500000, false);
        c.steam.offer(new SteamInventory.Packet(200, 2770, 1015)); return c;
    }
    public static void test07_unmodelledCondenserIsUnchanged() {
        var c = running(); double bp = c.backpressurePsia();
        for (int i = 0; i < 2000; i++) c.tick(.05);
        check(!c.airModelled() && c.nonCondensablePsia() == 0 && c.gas.mass() == 0, "legacy condenser keeps no gas");
        c.addSteamBorneGas(1000, new GasMix()); check(c.gas.mass() == 0, "legacy condenser discards gas");
        check(c.removeGas(10, 1).mass() == 0, "legacy removal is nothing");
        check(bp > 0, "bp");
    }
    public static void test08_withoutRemovalAirBuildsAndVacuumFalls() {
        var c = new SurfaceCondenser(); c.enableAirModel();
        near(c.gas.airKg, SurfaceCondenser.TYPICAL_AIR_KG, 1e-9, "starts at typical air");
        double v0 = c.vacuumInHg(); double p0 = c.backpressurePsia();
        for (int i = 0; i < 20 * 3600 * 2; i++) c.tick(.05 * 20); // two hours at dt 1 s
        check(c.gas.airKg > SurfaceCondenser.TYPICAL_AIR_KG + 30, "air accumulates: " + c.gas.airKg);
        check(c.backpressurePsia() > p0 && c.vacuumInHg() < v0, "vacuum falls");
        Check.note("No removal: vacuum %.2f -> %.2f inHg in 2 h (air %.1f kg)", v0, c.vacuumInHg(), c.gas.airKg);
        for (int i = 0; i < 20 * 3600 * 60; i++) c.tick(1);
        check(c.backpressurePsia() <= SurfaceCondenser.ATMOSPHERE_PSIA + 0.5, "in-leakage stops at atmosphere: " + c.backpressurePsia());
    }
    public static void test09_sjaeNeedsMotiveSteamAndHoldsVacuum() {
        var c = new SurfaceCondenser(); c.enableAirModel(); c.gas.airKg = 400;
        double bad = c.backpressurePsia();
        c.removeGas(AirRemoval.sjaeSpeed(0, c.backpressurePsia()), 100);
        near(c.gas.airKg, 400, 1e-12, "no steam, no ejection");
        double s = AirRemoval.sjaeSpeed(900, 1.0);
        near(s, AirRemoval.SJAE_SPEED_M3_PER_S, 1e-12, "full speed at full steam, good vacuum");
        check(AirRemoval.sjaeSpeed(900, 14.7) == 0, "the ejector cannot pull a condenser at atmosphere");
        check(AirRemoval.sjaeSpeed(100, 1) < s && AirRemoval.sjaeSpeed(100, 1) > 0, "weak steam, weak ejector");
        c.gas.airKg = 30;
        for (int i = 0; i < 14000; i++) { c.tick(1); c.removeGas(AirRemoval.sjaeSpeed(900, c.backpressurePsia()), 1); }
        check(c.gas.airKg < 30, "SJAE with steam pulls the air down: " + c.gas.airKg);
        double eq = SurfaceCondenser.AIR_INLEAK_KG_PER_S * SurfaceCondenser.EXHAUST_VOLUME_M3 / AirRemoval.SJAE_SPEED_M3_PER_S;
        near(c.gas.airKg, eq, 0.1, "settles at in-leakage x V / S");
        check(bad > c.backpressurePsia(), "bp");
    }
    public static void test10_carPumpHogsFromAtmosphere() {
        var c = new SurfaceCondenser(); c.enableAirModel(); c.gas.airKg = 4500;
        check(c.backpressurePsia() > 14, "starts near atmospheric: " + c.backpressurePsia());
        int seconds = 0;
        while (c.backpressurePsia() > 3 && seconds < 7200) { c.tick(1); c.removeGas(AirRemoval.carSpeed(1), 1); seconds++; }
        check(seconds > 300 && seconds < 3000, "hogging takes minutes: " + seconds + " s");
        check(c.backpressurePsia() <= 3, "hogged");
        Check.note("CAR pump hogs a flooded condenser to under 3 psia in %d s", seconds);
        var d = new SurfaceCondenser(); d.enableAirModel(); d.gas.airKg = 4500;
        d.removeGas(AirRemoval.carSpeed(0), 100); near(d.gas.airKg, 4500, 1e-12, "stopped pump pumps nothing");
    }
    public static void test11_removalConservesMassAndActivityDecays() {
        var c = new SurfaceCondenser(); c.enableAirModel();
        var borne = new GasMix(); borne.bq[NobleGas.XE133.ordinal()] = 1e12; borne.bq[NobleGas.XE138.ordinal()] = 1e12;
        c.addSteamBorneGas(1900, borne);
        near(c.gas.h2Kg, 1900 * SurfaceCondenser.H2_PER_KG_STEAM, 1e-9, "radiolytic hydrogen");
        double airBefore = c.gas.airKg, h2 = c.gas.h2Kg, bq = c.gas.bq[NobleGas.XE133.ordinal()];
        var out = c.removeGas(3, 100);
        near(out.airKg + c.gas.airKg, airBefore, 1e-12, "air conserved"); near(out.h2Kg + c.gas.h2Kg, h2, 1e-12, "hydrogen conserved");
        near(out.bq[NobleGas.XE133.ordinal()] + c.gas.bq[NobleGas.XE133.ordinal()], bq, 1e-12, "activity conserved by removal");
        c.gas.decay(3600);
        check(c.gas.bq[NobleGas.XE138.ordinal()] < 0.1e12 && c.gas.bq[NobleGas.XE133.ordinal()] > 0.45e12, "Xe-138 (14 min) gone in an hour, Xe-133 stays");
    }

    // ---- off-gas
    public static void test12_recombinerMakesWaterAndBedsHoldKryptonBackLongerThanXenonDecay() {
        var og = new OffGasSystem();
        var in = new GasMix(); in.h2Kg = 1; in.o2Kg = 8; in.airKg = 5;
        in.bq[NobleGas.XE133.ordinal()] = 1e12; in.bq[NobleGas.KR87.ordinal()] = 1e12; in.bq[NobleGas.I131.ordinal()] = 1e12;
        og.accept(in); og.step(1);
        check(og.inletBqPerS() == 3e12, "inlet reading is the activity that arrived: " + og.inletBqPerS());
        check(og.hydrogenKg() < 0.02 && og.waterKg() > 0.9, "recombiner turns hydrogen and oxygen into water");
        og.step(3600);
        check(og.held(NobleGas.KR87) < 0.1e12, "Kr-87 decays in the bed");
        check(og.bufferMb(NobleGas.Family.XENON) > 0, "xenon reaches the outlet");
        double mb = og.bufferMb(NobleGas.Family.XENON);
        double drawn = og.drawNoble(NobleGas.Family.XENON, mb / 2);
        near(drawn, mb / 2, 1e-9, "draw"); near(og.bufferMb(NobleGas.Family.XENON), mb / 2, 1e-9, "buffer");
        check(og.drawHydrogen(1e9) > 0 || og.hydrogenKg() == 0, "hydrogen draw");
    }
    public static void test13_recombinerOffKeepsHydrogenAndBufferOverflowGoesToStack() {
        var og = new OffGasSystem(); og.setRecombiner(false);
        var in = new GasMix(); in.h2Kg = 1; in.o2Kg = 8;
        og.accept(in); near(og.hydrogenKg(), 1, 1e-12, "hydrogen kept"); near(og.oxygenKg(), 8, 1e-12, "oxygen kept");
        var big = new GasMix(); big.bq[NobleGas.XE133.ordinal()] = 1e19; og.accept(big);
        for (int i = 0; i < 200; i++) og.step(600);
        check(og.bufferMb(NobleGas.Family.XENON) <= OffGasSystem.NOBLE_BUFFER_MB * 1.0001, "buffer is bounded");
        check(og.totalStackBq() > 0, "excess goes to the stack and is counted");
        var copy = new OffGasSystem(); copy.fromArray(og.toArray());
        near(copy.hydrogenKg(), og.hydrogenKg(), 1e-12, "persists"); check(!copy.recombiner(), "recombiner state persists");
    }
    public static void test14_leakingCoreActivityReachesCondenserThroughSteam() {
        var core = new ReactorCore(new CoreConfig());
        check(core.getFuelGasInVesselBq() == 0, "clean core has no fission gas");
        core.addFuelGasBq(NobleGas.XE133.ordinal(), 1e12);
        var g = core.drawSteamBorneGas(5000);
        check(g.bq[NobleGas.XE133.ordinal()] > 0 && g.bq[NobleGas.XE133.ordinal()] < 1e12, "steam sweeps a share out");
        near(g.bq[NobleGas.XE133.ordinal()] + core.getFuelGasInVesselBq(), 1e12, 1e-12, "conserved");
    }
    public static void test15_gasInVesselRestoresAndWearSeedIsSettable() {
        var core = new ReactorCore(new CoreConfig());
        core.addFuelGasBq(NobleGas.XE133.ordinal(), 3e12);
        core.addFuelGasBq(NobleGas.KR87.ordinal(), 1e12);
        var saved = core.getFuelGasInVesselArray();
        var other = new ReactorCore(new CoreConfig());
        check(other.getFuelGasInVesselBq() == 0, "fresh core is clean");
        other.restoreFuelGas(saved);
        near(other.getFuelGasInVesselBq(), 4e12, 1e-12, "restored gas");
        other.restoreFuelGas(new double[]{-1, 0, 0, 0, 0, 0, 0});
        near(other.getFuelGasInVesselBq(), 4e12, 1e-12, "a bad record is ignored");
        other.seedFuelWear(5L); core.seedFuelWear(5L); // settable, never throws
    }

    public static void test16_damageLeavesLeakingBundlesHottestFirst() {
        var l = loading(10, 30000);
        l.assemblyAt(0).setBurnupMwdPerTonne(30000);
        check(l.markFailedCladding(0) == 0 && l.leakingCount() == 0, "no damage, no leakers");
        check(l.markFailedCladding(0.3) == 3 && l.leakingCount() == 3, "30 percent failed cladding leaves 3 of 10 bundles leaking");
        check(l.markFailedCladding(0.3) == 0, "marking again changes nothing");
        check(l.markFailedCladding(1.0) == 7 && l.leakingCount() == 10, "total damage leaves every bundle leaking");
    }

    public static void test17_recoveredGasScaleIsRareButMeaningful() {
        var a = new FuelAssembly(FuelType.LEU);
        a.setBurnupMwdPerTonne(60000);
        a.noteGasRelease(800);
        double mb = a.recoverableGasMol() * OffGasSystem.MB_PER_MOL_NOBLE;
        check(mb > 3000 && mb < 12000, "a 60 GWd/tU bundle gives a few to ten buckets: " + mb);
        a.setLeaking(true);
        double leaker = a.recoverableGasMol() * OffGasSystem.MB_PER_MOL_NOBLE;
        near(leaker, mb * FuelWear.LEAKER_RETENTION, 1e-9, "a leaker keeps only a little of its plenum gas");
        a.setLeaking(false);
        a.setDegassed(true);
        check(a.recoverableGasMol() == 0, "a degassed bundle has nothing left");
        check(a.copy().degassed(), "copy keeps degassed");
        var young = new FuelAssembly(FuelType.LEU);
        young.setBurnupMwdPerTonne(15000);
        young.noteGasRelease(800);
        check(young.recoverableGasMol() * OffGasSystem.MB_PER_MOL_NOBLE < 800, "low burnup gives little");
        double perHour = 1.4e10 / NobleGas.XE133.lambda() / NobleGas.AVOGADRO * OffGasSystem.MB_PER_MOL_NOBLE * 3600;
        check(perHour < 5, "one leaker's off-gas is a trickle at the bed (about a millibucket an hour at most): " + perHour + " mB/h");
        Check.note("60 GWd/tU bundle: %.0f mB; its leaker: %.0f mB; a leaker's off-gas %.2f mB/h", mb, leaker, perHour);
    }

    public static void test99_withNoTankHookTheOutletGasIsReleasedToTheStackAndCounted() {
        var og = new OffGasSystem();
        var big = new GasMix(); big.bq[NobleGas.XE133.ordinal()] = 1e14; og.accept(big);
        og.step(36000);
        check(og.bufferMb(NobleGas.Family.XENON) > 0 && og.totalStackBq() == 0, "with a hook the gas waits at the outlet and nothing is counted");
        og.releaseOutletToStack();
        check(og.bufferMb(NobleGas.Family.XENON) == 0, "the outlet is emptied");
        og.step(1);
        check(og.totalStackBq() > 1e10 && og.stackBqPerS() > 1e10, "the released gas is counted on the stack: " + og.totalStackBq() + " " + og.stackBqPerS());
    }
}
