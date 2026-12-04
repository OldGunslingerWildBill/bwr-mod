package dev.bwr.core.feedwater;

import dev.bwr.core.Check;
import dev.bwr.core.PhysicalConstants;
import dev.bwr.core.ReactorCore;
import dev.bwr.core.feedwater.FeedwaterHeaterString.Kind;
import dev.bwr.core.feedwater.FeedwaterHeaterString.Spec;
import dev.bwr.core.harness.TransientHarness;
import dev.bwr.core.thermal.Saturation;

import java.util.ArrayList;
import java.util.List;

/**
 * Real feedwater heaters and the moisture separator reheater (a65). Rated feedwater temperature from a built string, the
 * terminal temperature difference and drain cooler approach of each heater, extraction a few percent per stage, the drain
 * cascade, a heater out of service and what it does to a reactor, and the MSR's dry-out and reheat.
 */
public final class FeedwaterHeaterStringTest {
    private FeedwaterHeaterStringTest() {
    }

    private static final double RATED = FeedwaterDesign.RATED_FEEDWATER_FLOW_KG_PER_S;
    private static final double COND = FeedwaterHeaterString.CONDENSATE_DESIGN_C;

    private static List<Spec> specs(Kind kind, int n) {
        List<Spec> list = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            list.add(new Spec(kind, true));
        }
        return list;
    }

    private static Spec[] full() {
        return FeedwaterHeaterString.slots(specs(Kind.LP, 3), specs(Kind.HP, 2));
    }

    private static Spec[] with(Spec[] base, int stage, Spec replacement) {
        Spec[] copy = base.clone();
        copy[stage] = replacement;
        return copy;
    }

    public static void test01_aFullStringDeliversRatedFeedwaterTemperature() {
        var r = FeedwaterHeaterString.solve(COND, RATED, 1.0, full());
        Check.relative(PhysicalConstants.RATED_FEEDWATER_TEMPERATURE_C, r.finalC(), 0.002, "rated feedwater temperature");
        Check.isTrue(r.heaters().size() == 5, "five heaters");
        double previous = COND;
        for (var h : r.heaters()) {
            Check.inRange(2.0, 3.0, h.ttdC(), "terminal temperature difference of stage " + h.stage());
            Check.inRange(5.0, 6.0, h.dcaC(), "drain cooler approach of stage " + h.stage());
            Check.greaterThan(previous - 1e-9, h.outletC(), "temperature rises along the string at stage " + h.stage());
            Check.isTrue(Math.abs(h.inletC() - previous) < 1e-9, "the outlet of one heater is the inlet of the next");
            previous = h.outletC();
            Check.inRange(0.025, 0.09, h.extractionKgPerS() / RATED, "extraction of stage " + h.stage() + " as a share of throttle flow");
            Check.relative(h.extractionKgPerS(), h.idealExtractionKgPerS(), 1e-9, "a fully supplied heater draws its ideal steam");
        }
        Check.inRange(0.22, 0.36, r.extractionKgPerS() / RATED, "the whole string's extraction, share of feedwater flow");
        Check.note("full string: final %.2f C, extraction %.1f kg/s (%.1f %%), shell psia %s", r.finalC(), r.extractionKgPerS(),
                100.0 * r.extractionKgPerS() / RATED, r.heaters().stream().map(h -> String.format("%.1f", h.shellPsia())).toList());
        Check.note("per-stage extraction %% of flow: %s", r.heaters().stream().map(h -> String.format("%.1f", 100.0 * h.extractionKgPerS() / RATED)).toList());
    }

    public static void test02_everyDrainEndsAtTheCondenserAndTheMassBalances() {
        var r = FeedwaterHeaterString.solve(COND, RATED, 1.0, full());
        Check.relative(r.extractionKgPerS(), r.condenserDrainKgPerS(), 1e-9, "all extraction steam comes back as drain water");
        Check.inRange(35.0, 60.0, r.condenserDrainC(), "the drain leaves the lowest heater a few degrees over the condensate");
    }

    public static void test03_drainsCascadeToTheNextLowerHeaterAndSaveSteam() {
        var cascade = FeedwaterHeaterString.solve(COND, RATED, 1.0, full());
        Spec[] direct = full();
        for (int i = 0; i < direct.length; i++) {
            direct[i] = new Spec(direct[i].kind(), true, 1.0, true);
        }
        var separate = FeedwaterHeaterString.solve(COND, RATED, 1.0, direct);
        // Drain brings heat down the string, so the cascade string needs less steam for the same temperatures.
        Check.lessThan(separate.extractionKgPerS() - 1.0, cascade.extractionKgPerS(), "cascaded drains save extraction steam");
        Check.relative(cascade.finalC(), separate.finalC(), 1e-9, "drain routing does not change feedwater temperature");
        var hot = cascade.heaters().get(4);
        var below = cascade.heaters().get(3);
        Check.exactly(0.0, hot.drainInKgPerS(), "the hottest heater has no drain coming in");
        Check.relative(hot.drainOutKgPerS(), below.drainInKgPerS(), 1e-9, "a heater's drain is the next lower one's drain in");
        Check.isFalse(hot.drainToCondenser(), "the top heater cascades");
        Check.isTrue(cascade.heaters().get(0).drainToCondenser(), "the lowest heater drains to the condenser");
        for (var h : separate.heaters()) {
            Check.exactly(0.0, h.drainInKgPerS(), "separate drains bring nothing down the string");
        }
    }

    public static void test04_aHeaterOutOfServiceLowersFeedwaterTemperature() {
        double rated = FeedwaterHeaterString.solve(COND, RATED, 1.0, full()).finalC();
        Spec top = full()[4];
        double topOut = FeedwaterHeaterString.solve(COND, RATED, 1.0, with(full(), 4, new Spec(top.kind(), false))).finalC();
        double lowOut = FeedwaterHeaterString.solve(COND, RATED, 1.0, with(full(), 1, new Spec(Kind.LP, false))).finalC();
        double bothHp = FeedwaterHeaterString.solve(COND, RATED, 1.0,
                with(with(full(), 4, new Spec(Kind.HP, false)), 3, new Spec(Kind.HP, false))).finalC();
        Check.inRange(25.0, 45.0, rated - topOut, "losing the top HP heater costs about one stage of rise");
        Check.inRange(2.0, 12.0, rated - lowOut, "a low heater out costs little: the ones above work harder");
        var lowRun = FeedwaterHeaterString.solve(COND, RATED, 1.0, with(full(), 1, new Spec(Kind.LP, false)));
        var fullRun = FeedwaterHeaterString.solve(COND, RATED, 1.0, full());
        Check.greaterThan(fullRun.heaters().get(2).extractionKgPerS(), lowRun.heaters().get(2).extractionKgPerS(),
                "the heater above a lost one draws more steam");
        Check.greaterThan(rated - topOut, rated - bothHp, "both HP heaters out costs more");
        Check.note("final temperature: rated %.1f, top HP out %.1f, LP2 out %.1f, both HP out %.1f", rated, topOut, lowOut, bothHp);
        var out = FeedwaterHeaterString.solve(COND, RATED, 1.0, with(full(), 4, new Spec(Kind.HP, false)));
        var h = out.heaters().get(4);
        Check.exactly(0.0, h.extractionKgPerS(), "an isolated heater draws no steam");
        Check.relative(h.inletC(), h.outletC(), 1e-9, "an isolated heater passes the water through");
    }

    public static void test05_aStarvedHeaterLosesEffectivenessButAsksForTheSameSteam() {
        Spec[] half = with(full(), 4, new Spec(Kind.HP, true, 0.5, false));
        var starved = FeedwaterHeaterString.solve(COND, RATED, 1.0, half);
        var rated = FeedwaterHeaterString.solve(COND, RATED, 1.0, full());
        Check.lessThan(rated.finalC() - 5.0, starved.finalC(), "half the steam, colder feedwater");
        Check.relative(rated.heaters().get(4).extractionKgPerS(), starved.heaters().get(4).idealExtractionKgPerS(), 1e-9,
                "the demand a starved heater reports is what it would draw fully supplied");
        Check.lessThan(starved.heaters().get(4).idealExtractionKgPerS(), starved.heaters().get(4).extractionKgPerS(),
                "it actually draws less than that");
    }

    public static void test06_loadAndFlowMoveTheTemperatureTheWayAPlantDoes() {
        double last = -1.0;
        for (double load : new double[]{0.0, 0.25, 0.5, 0.75, 1.0}) {
            double t = FeedwaterHeaterString.solve(COND, RATED * load, load, full()).finalC();
            Check.greaterThan(last, t, "feedwater is hotter at higher load: " + load);
            last = t;
        }
        Check.lessThan(COND + 5.0, FeedwaterHeaterString.solve(COND, RATED * 0.05, 0.0, full()).finalC(), "no turbine steam, no heating");
        Check.finite(FeedwaterHeaterString.solve(Double.NaN, Double.NaN, Double.NaN, full()).finalC(), "nonsense in, finite out");
        Check.exactly(COND, FeedwaterHeaterString.solve(COND, RATED, 1.0, new Spec[FeedwaterHeaterString.STAGES]).finalC(), "no heaters built passes the condensate");
    }

    public static void test07_aPartialStringIsPartialAndExtraHeatersAreIgnored() {
        var one = FeedwaterHeaterString.solve(COND, RATED, 1.0, FeedwaterHeaterString.slots(specs(Kind.LP, 1), specs(Kind.HP, 1))).finalC();
        var two = FeedwaterHeaterString.solve(COND, RATED, 1.0, FeedwaterHeaterString.slots(specs(Kind.LP, 2), specs(Kind.HP, 1))).finalC();
        Check.inRange(COND + 40.0, PhysicalConstants.RATED_FEEDWATER_TEMPERATURE_C - 40.0, one, "one LP and one HP heater");
        Check.greaterThan(one, two, "another LP heater adds temperature");
        var extra = FeedwaterHeaterString.slots(specs(Kind.LP, 7), specs(Kind.HP, 4));
        int built = 0;
        for (Spec s : extra) {
            if (s != null) {
                built++;
            }
        }
        Check.exactly(5, built, "a string has five stages, the rest are ignored");
    }

    public static void test08_extractionCostsTheTurbineAFewToTenPercentOfItsWork() {
        var r = FeedwaterHeaterString.solve(COND, RATED, 1.0, full());
        double lost = 0.0;
        for (var h : r.heaters()) {
            lost += h.extractionKgPerS() * (ExtractionSteam.remainingWorkKJPerKg(h.shellPsia()));
        }
        double share = lost / (RATED * (ExtractionSteam.HP_WORK_KJ_PER_KG + ExtractionSteam.LP_WORK_KJ_PER_KG));
        Check.inRange(0.12, 0.24, share, "work the extracted steam does not do, share of the train's work");
        Check.note("extraction costs %.1f %% of the train's work", 100.0 * share);
        Check.greaterThan(0.0, ExtractionSteam.workAdjustmentKJPerKg(5.0), "a low LP tap credits the bookkeeping");
        Check.lessThan(0.0, ExtractionSteam.workAdjustmentKJPerKg(320.0), "an HP tap debits it");
        Check.exactly(0.0, ExtractionSteam.workAdjustmentKJPerKg(ExtractionSteam.HP_EXHAUST_PSIA), "at the HP exhaust the bookkeeping is right");
        Check.exactly(0.0, ExtractionSteam.remainingWorkKJPerKg(0.5), "below condenser pressure nothing is left to do");
    }

    public static void test09_theHpExhaustIsAboutEightyEightPercentQualityAndTheMsrDriesIt() {
        double psia = ExtractionSteam.HP_EXHAUST_PSIA;
        double h = 2770.0 - ExtractionSteam.HP_WORK_KJ_PER_KG;
        double wet = MoistureSeparatorReheater.wetness(h, psia);
        Check.inRange(0.10, 0.16, wet, "HP exhaust moisture fraction (quality 84-90 %)");
        double liveH = Saturation.vapourEnthalpyKJPerKg(1015.0);
        var t = MoistureSeparatorReheater.separateAndReheat(100.0, h, psia, 100.0, liveH, 1015.0);
        Check.relative(MoistureSeparatorReheater.SEPARATOR_EXIT_QUALITY, t.qualityAfterSeparator(), 1e-6, "separator exit quality");
        Check.exactly(0.0, t.moistureOut(), "reheated steam is dry");
        Check.greaterThan(Saturation.vapourEnthalpyKJPerKg(psia), t.enthalpyOut(), "and superheated");
        Check.inRange(8.0, 14.0, t.separatedKg(), "water taken out of each 100 kg");
        Check.relative(100.0, t.massOutKg() + t.separatedKg(), 1e-9, "mass balance");
        Check.inRange(0.025, 0.07, t.reheatSteamKg() / 100.0, "live reheat steam, share of the flow");
        double in = 100.0 * h + t.reheatDutyKJ();
        double outE = t.massOutKg() * t.enthalpyOut() + t.separatedKg() * t.separatedEnthalpy();
        Check.relative(in, outE, 1e-9, "energy balance of the MSR shell side");
        Check.greaterThan(0.0, t.workCreditKJ(), "drier, hotter steam gives the LP more work per kg");
        double lpWork = t.massOutKg() * ExtractionSteam.LP_WORK_KJ_PER_KG + t.workCreditKJ();
        double wetWork = 100.0 * ExtractionSteam.LP_WORK_KJ_PER_KG * dev.bwr.core.turbine.PowerTurbine.moistureWorkFactor(wet);
        Check.inRange(0.96, 1.0, lpWork / (100.0 * ExtractionSteam.LP_WORK_KJ_PER_KG), "an MSR in service does about what dry steam did, less the water it took out of the count");
        Check.inRange(1.06, 1.20, lpWork / wetWork, "and a tenth more than the wet steam would have");
        Check.note("LP work: dry-steam model %.0f, MSR %.0f, wet %.0f kJ per 100 kg", 100.0 * ExtractionSteam.LP_WORK_KJ_PER_KG, lpWork, wetWork);
        Check.note("MSR: wetness in %.3f, separated %.2f kg, reheat steam %.2f kg, h %.0f -> %.0f", wet, t.separatedKg(), t.reheatSteamKg(), h, t.enthalpyOut());
    }

    public static void test10_withoutHeatingSteamTheMsrOnlySeparatesAndBypassedItLeavesTheSteamWet() {
        double psia = ExtractionSteam.HP_EXHAUST_PSIA;
        double h = 2770.0 - ExtractionSteam.HP_WORK_KJ_PER_KG;
        var cold = MoistureSeparatorReheater.separateAndReheat(100.0, h, psia, 0.0, 2770.0, 1015.0);
        Check.exactly(0.0, cold.reheatSteamKg(), "no steam, no reheat");
        Check.inRange(0.003, 0.007, cold.moistureOut(), "separator alone leaves about 0.5 % moisture");
        var bypass = MoistureSeparatorReheater.bypassed(100.0, h, psia);
        Check.exactly(100.0, bypass.massOutKg(), "bypass passes everything");
        Check.inRange(0.10, 0.16, bypass.moistureOut(), "bypass leaves the HP exhaust as wet as it is");
        var dry = MoistureSeparatorReheater.separateAndReheat(100.0, Saturation.vapourEnthalpyKJPerKg(psia) + 40.0, psia, 5.0, 2770.0, 1015.0);
        Check.exactly(0.0, dry.separatedKg(), "dry steam has nothing to separate");
        var empty = MoistureSeparatorReheater.separateAndReheat(0.0, h, psia, 5.0, 2770.0, 1015.0);
        Check.exactly(0.0, empty.massOutKg(), "no steam in, none out");
    }

    public static void test11_loseTheTopHeaterAndTheReactorPowerGoesUp() {
        double rated = FeedwaterHeaterString.solve(COND, RATED, 1.0, full()).finalC();
        double lost = FeedwaterHeaterString.solve(COND, RATED, 1.0, with(full(), 4, new Spec(Kind.HP, false))).finalC();
        double[] power = new double[2];
        double[] fwTemp = new double[2];
        for (int run = 0; run < 2; run++) {
            ReactorCore core = TransientHarness.ratedCore();
            var operator = new TransientHarness.PlantOperator(core);
            TransientHarness.runSeconds(core, operator, 30.0, null);
            double temperature = run == 0 ? rated : lost;
            core.setFeedwaterTemperatureC(temperature);
            TransientHarness.runSeconds(core, operator, 120.0, () -> core.setFeedwaterTemperatureC(temperature));
            power[run] = core.getTotalPowerFractionOfRated();
            fwTemp[run] = core.getFeedwaterTemperatureC();
        }
        Check.note("loss of feedwater heating: %.1f C -> %.1f C, power %.4f -> %.4f of rated", fwTemp[0], fwTemp[1], power[0], power[1]);
        Check.lessThan(fwTemp[0], fwTemp[1], "the core was given the colder water");
        Check.greaterThan(power[0], power[1], "colder feedwater adds reactivity: power rises with nothing else touched");
    }

    /** Cold feedwater at rated flow (a plant with no heater, REALISTIC): the reactor cannot hold rated power, it runs away and collapses. */
    public static void test12_coldFeedwaterAtRatedFlowCannotHoldRatedPower() {
        ReactorCore core = TransientHarness.ratedCore();
        var operator = new TransientHarness.PlantOperator(core);
        TransientHarness.runSeconds(core, operator, 20.0, null);
        TransientHarness.runSeconds(core, operator, 60.0, () -> core.setFeedwaterTemperatureC(COND));
        double power = core.getTotalPowerFractionOfRated();
        Check.note("feedwater at %.0f C for 60 s: power %.2f of rated, %.0f psig", COND, power, core.getPressurePsig());
        Check.greaterThan(1.2, power, "a plant with no feedwater heating does not sit at rated power");
    }
}
