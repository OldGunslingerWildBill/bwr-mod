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

    /** The core's response to a feedwater temperature drop, rods fixed, level and pressure held by the harness operator: [power at 120 s, peak pressure]. */
    private static double[] drop(double kelvin, double seconds) {
        ReactorCore core = TransientHarness.ratedCore();
        var operator = new TransientHarness.PlantOperator(core);
        TransientHarness.runSeconds(core, operator, 20.0, null);
        double temperature = PhysicalConstants.RATED_FEEDWATER_TEMPERATURE_C - kelvin;
        double[] peakPsig = {0};
        TransientHarness.runSeconds(core, operator, seconds, () -> {
            core.setFeedwaterTemperatureC(temperature);
            peakPsig[0] = Math.max(peakPsig[0], core.getPressurePsig());
        });
        return new double[] {core.getTotalPowerFractionOfRated(), peakPsig[0], core.getSteamGenerationKgPerS()};
    }

    /**
     * Loss of feedwater heating (rods fixed, level and pressure held by the harness operator): the core gives about +4 %, +7 %, +13 % and +20 % of rated power
     * for 10, 20, 36.7 (one heater: the top HP heater out) and 55 K (the FSAR design case, 100 F), the order of the safety analyses (+15 to +25 % for the design
     * case; see {@code VoidModel.FEEDWATER_DEPARTURE_EFFECTIVENESS}, which sets how much of a feedwater temperature departure reaches the core inlet). It was +6.6, +13,
     * +24 and +37 % before that term. Pressure is held, and stays held to 100 K.
     */
    public static void test13_feedwaterDropResponseMatchesTheSafetyAnalysisRange() {
        double[] expected = {1.03, 1.06, 1.10, 1.15};
        double[] limit = {1.05, 1.09, 1.16, 1.25};
        double last = 1.0;
        int i = 0;
        for (double k : new double[] {10, 20, 36.7, 55}) {
            double[] r = drop(k, 100.0);
            Check.note("feedwater -%.1f K: power %.3f of rated at 120 s, peak %.0f psig, steam %.0f kg/s", k, r[0], r[1], r[2]);
            Check.greaterThan(last, r[0], "more subcooling, more power at " + k + " K");
            Check.greaterThan(expected[i], r[0], "at least this much power at " + k + " K");
            Check.lessThan(limit[i], r[0], "no more than this at " + k + " K (the safety analyses' range)");
            Check.lessThan(1100.0, r[1], "pressure is held at " + k + " K");
            last = r[0];
            i++;
        }
        double[] hundred = drop(100.0, 100.0);
        Check.note("feedwater -100 K: power %.3f of rated, peak %.0f psig", hundred[0], hundred[1]);
        Check.lessThan(1.5, hundred[0], "a 100 K loss stays bounded");
        Check.lessThan(1100.0, hundred[1], "and pressure is held");
    }

    /**
     * Feedwater at the condensate temperature at rated flow (a plant with no heater, REALISTIC): 183 K of lost heating, three times the design case. The core
     * runs up to about 1.6 to 1.7 of rated power with pressure held by the fixture's steam sink (steam flow stays under its 2435 kg/s cap); no protection acts
     * in the fixture. Such a plant cannot be run at rated power. (Before {@code VoidModel.FEEDWATER_DEPARTURE_EFFECTIVENESS} this case escaped to 3.65 of rated
     * and 1787 psig in 60 s.)
     */
    public static void test12_coldFeedwaterAtRatedFlowIsAnOverpowerNotRatedPower() {
        double[] at60 = drop(PhysicalConstants.RATED_FEEDWATER_TEMPERATURE_C - COND, 60.0);
        Check.note("feedwater at %.0f C for 60 s: power %.2f of rated, %.0f psig peak, steam %.0f kg/s (the sink in the fixture takes 2435 kg/s)", COND, at60[0], at60[1], at60[2]);
        Check.greaterThan(1.4, at60[0], "a plant with no feedwater heating does not sit at rated power");
        Check.lessThan(1100.0, at60[1], "and with the fixture's sink the pressure is held");
    }

    /**
     * A startup ramp with the full string built, from 5 % to rated, rods and recirculation raising power as in the startup procedure, feedwater temperature taken
     * from the string at the load the steam flow gives (with a 10 s lag for the heaters' thermal inertia): the heaters come in with turbine load and the
     * reactor follows, no excursion.
     */
    public static void test14_aSlowStartupRampWithTheStringBuiltHasNoExcursion() {
        double rated = FeedwaterDesign.RATED_FEEDWATER_FLOW_KG_PER_S;
        Spec[] slots = full();
        ReactorCore core = new ReactorCore(new dev.bwr.core.CoreConfig());
        core.setNeutronSourceStrengthPerSecond(TransientHarness.CALIBRATED_SOURCE_PER_SECOND);
        core.initialiseAtTotalPowerFraction(0.05);
        var operator = new TransientHarness.PlantOperator(core);
        operator.setRodControlEnabled(true);
        operator.setFlowControlEnabled(true);
        operator.setTargetTotalPowerFraction(1.0);
        double[] lag = {FeedwaterHeaterString.solve(COND, 0.05 * rated, 0.05, slots).finalC()};
        double[] peak = {0, 0, 1e9};
        int[] ticks = {0};
        while (core.getElapsedSeconds() < 3000.0) {
            operator.tick();
            double load = Math.min(1.2, core.getSteamGenerationKgPerS() / rated);
            double target = FeedwaterHeaterString.solve(COND, Math.max(0.0, core.getFeedwaterFlowKgPerS()), load, slots).finalC();
            lag[0] += (target - lag[0]) * (0.05 / 10.0);
            core.setFeedwaterTemperatureC(lag[0]);
            core.step();
            peak[0] = Math.max(peak[0], core.getTotalPowerFractionOfRated());
            peak[1] = Math.max(peak[1], core.getPressurePsig());
            peak[2] = Math.min(peak[2], core.getIndicatedLevelIn());
            if (core.getTotalPowerFractionOfRated() > 0.995 && operator.isPowerSettled()) {
                break;
            }
        }
        Check.note("ramp 5 %% to rated with the string: peak power %.3f, peak %.0f psig, feedwater %.1f C at the end, %.0f s", peak[0], peak[1], lag[0], core.getElapsedSeconds());
        Check.lessThan(1.03, peak[0], "no power excursion on the way up");
        Check.lessThan(1060.0, peak[1], "pressure held on the way up");
        Check.greaterThan(0.99, core.getTotalPowerFractionOfRated(), "the ramp reached rated power");
        Check.relative(PhysicalConstants.RATED_FEEDWATER_TEMPERATURE_C, lag[0], 0.01, "and the feedwater is rated by then");
    }
}
