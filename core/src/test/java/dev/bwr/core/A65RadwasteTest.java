package dev.bwr.core;

import dev.bwr.core.chemistry.CoolantChemistry;
import dev.bwr.core.radwaste.*;

public final class A65RadwasteTest {
    private static void check(boolean b, String m) { if (!b) throw new AssertionError(m); }

    public static void test01_freshCrudReadsLikeTheModsExistingGammaFigure() {
        var b = ActivityBank.crud(1.0e9);
        check(Math.abs(b.gammaWatts() - 1.0e9 * CoolantChemistry.GAMMA_WATTS_PER_BQ) < 1e-12, "fresh mix gamma " + b.gammaWatts());
        double sum = 0;
        for (double s : WasteNuclides.CRUD_MIX) sum += s;
        check(Math.abs(sum - 1) < 1e-9, "mix sums to one");
    }

    public static void test02_mixedHalfLifeDecay() {
        var b = ActivityBank.crud(1.0e12);
        b.decayTicks(24000L * 30);
        check(b.get(0) < 0.1 * 0.02e12, "iodine is down by a factor of 10 after 30 days: " + b.get(0));
        check(b.get(6) > 0.98 * 0.38e12, "cobalt-60 hardly moved: " + b.get(6));
        double fraction = b.totalBq() / 1.0e12;
        check(fraction > 0.80 && fraction < 0.95, "total after a month " + fraction);
        var old = ActivityBank.crud(1.0e12);
        old.decayTicks(24000L * 365 * 5);
        check(old.get(6) / old.totalBq() > 0.6, "after five years it is mostly Co-60 and Cs-137");
        check(old.gammaWatts() / old.totalBq() < CoolantChemistry.GAMMA_WATTS_PER_BQ * 1.3, "gamma per Bq stays bounded");
        Check.note("30 d: %.3f of the Bq left; 5 y: %.4f", fraction, old.totalBq() / 1e12);
    }

    public static void test03_liquidDrawKeepsEverythingInProportion() {
        var t = new LiquidWaste(1000);
        check(t.fillDrain(400) == 400, "filled");
        double bq = t.bank().totalBq();
        var p = t.draw(100);
        check(Math.abs(p.bank().totalBq() - bq / 4) < 1e-6 * bq, "a quarter of the water takes a quarter of the Bq");
        check(Math.abs(t.bank().totalBq() + p.bank().totalBq() - bq) < 1e-6 * bq, "Bq conserved");
        check(t.fill(10_000, 0, null) == t.room() + 0 || t.kg() <= 1000, "no overfill");
        check(t.kg() <= 1000 + 1e-9, "capacity");
    }

    public static void test04_filterMovesActivityOntoResinAndCartridge() {
        var bed = new ResinBed();
        for (int i = 0; i < 4; i++) bed.addCharge();
        bed.fitCartridge();
        var t = new LiquidWaste(100_000);
        t.fillDrain(10_000);
        double bqIn = t.bank().totalBq();
        var r = bed.process(t.draw(10_000));
        double out = r.out().bank().totalBq();
        double held = bed.resinBank().totalBq() + bed.cartridgeBank().totalBq();
        check(Math.abs(out + held - bqIn) < 1e-6 * bqIn, "Bq conserved through the skid");
        check(out < bqIn * 0.03, "decontamination factor over 30: out " + out + " in " + bqIn);
        check(held > bqIn * 0.96, "activity is on the media");
        check(bed.cartridgeBank().totalBq() > 0 && bed.resinBank().totalBq() > 0, "both media hold some");
        check(r.out().ionG() < 10_000 * LiquidWaste.DRAIN_ION_G_PER_KG * 0.05, "ions removed");
        Check.note("DF %.0f", bqIn / out);
    }

    public static void test05_spentBedRemovesNothingAndNoBedPasses() {
        var bare = new ResinBed();
        var t = new LiquidWaste(1000);
        t.fillDrain(100);
        double bq = t.bank().totalBq();
        var r = bare.process(t.draw(100));
        check(Math.abs(r.out().bank().totalBq() - bq) < 1e-9, "no bed, nothing removed");
        var bed = new ResinBed();
        bed.addCharge();
        var big = new LiquidWaste(1e7);
        big.fillDrain(1e6);
        for (int i = 0; i < 100; i++) bed.process(big.draw(10_000));
        check(bed.exhaustion() >= 0.99, "bed is exhausted: " + bed.exhaustion());
        var last = bed.process(new LiquidWaste.Portion(100, 2, ActivityBank.crud(1e6)));
        check(last.out().bank().totalBq() > 0.9e6, "an exhausted bed lets the activity through");
    }

    public static void test06_releaseLedgerCountsAndFlagsOverLimit() {
        var l = new ReleaseLedger();
        var clean = ActivityBank.crud(1.0);
        check(!l.record(1000, clean), "tiny batch under the limit");
        var hot = ActivityBank.crud(1.0e6 * 1000);
        check(l.record(1000, hot), "1e6 Bq/kg is far over the limit");
        check(l.batches() == 2 && l.overLimitBatches() == 1, "counts");
        check(Math.abs(l.totalBq() - (1.0 + 1.0e9)) < 1, "total Bq");
        check(l.worstFraction() > 1000, "worst fraction " + l.worstFraction());
        var r = new ReleaseLedger();
        r.fromArray(l.toArray());
        check(r.batches() == 2 && r.overLimitBatches() == 1 && Math.abs(r.totalBq() - l.totalBq()) < 1e-6, "round trip");
    }

    public static void test07_packageDecaysFromItsStampAndRoundTrips() {
        var p = new WastePackage();
        p.bank.addCrud(1e10);
        p.stampTick = 1000;
        var later = p.bankAt(1000 + 24000L * 100);
        check(later.totalBq() < p.bank.totalBq() * 0.95, "100 days later it is weaker");
        check(p.bank.totalBq() == 1e10, "the stored bank is untouched");
        p.advance(1000 + 24000L * 100);
        check(Math.abs(p.bank.totalBq() - later.totalBq()) < 1e-3, "advance equals bankAt");
        var q = new ActivityBank();
        q.fromArray(p.bank.toArray());
        check(Math.abs(q.totalBq() - p.bank.totalBq()) < 1e-6, "array round trip");
        check(p.hicRoomLitres() == WastePackage.HIC_LITRES * WastePackage.HIC_FILL, "HIC room");
    }
}
