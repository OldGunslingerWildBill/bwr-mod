package dev.bwr.core.feedwater;

import dev.bwr.core.Check;
import dev.bwr.core.feedwater.FeedwaterHeaterString.Kind;
import dev.bwr.core.feedwater.FeedwaterHeaterString.Result;
import dev.bwr.core.feedwater.FeedwaterHeaterString.Spec;
import dev.bwr.core.thermal.Saturation;

import java.util.ArrayList;
import java.util.List;

/**
 * The heater cascade with the moisture separator reheater's two outlets in it (a66), as mass and enthalpy: the separator outlet and the reheater outlet enter
 * the high-pressure heaters, the drain runs down the string from the hottest heater to the coldest and from there to the condenser, and
 * every heater it passes draws less extraction steam for the heat it brings. Mass and energy are conserved for every routing a player
 * can pipe.
 */
public final class HeaterDrainCascadeTest {
    private HeaterDrainCascadeTest() {
    }

    private static final double RATED = FeedwaterDesign.RATED_FEEDWATER_FLOW_KG_PER_S;
    private static final double COND = FeedwaterHeaterString.CONDENSATE_DESIGN_C;
    /** HP exhaust: 1015 psia saturated steam less the HP work, at the HP exhaust pressure. */
    private static final double EXHAUST_KJ_PER_KG = Saturation.vapourEnthalpyKJPerKg(1015.0) - ExtractionSteam.HP_WORK_KJ_PER_KG;
    private static final double EXHAUST_PSIA = ExtractionSteam.HP_EXHAUST_PSIA;

    private static Spec[] full() {
        List<Spec> lp = new ArrayList<>(), hp = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            lp.add(new Spec(Kind.LP, true));
        }
        for (int i = 0; i < 2; i++) {
            hp.add(new Spec(Kind.HP, true));
        }
        return FeedwaterHeaterString.slots(lp, hp);
    }

    /** Turbine work the string's extraction steam does not do, kJ/s: what the extraction costs. */
    private static double workCost(Result r) {
        double cost = 0.0;
        for (var heater : r.heaters()) {
            cost += heater.extractionKgPerS() * ExtractionSteam.remainingWorkKJPerKg(heater.shellPsia());
        }
        return cost;
    }

    private static double h(double temperatureC) {
        return Saturation.subcooledLiquidEnthalpyKJPerKg(temperatureC);
    }

    /** Heat and water into the shells against heat and water out, both as a share of what went in. */
    private static void balances(Result r, double inletC, double flow, Spec[] slots, String what) {
        double steamKg = 0.0, steamKJ = 0.0, externalKg = 0.0, externalKJ = 0.0;
        for (var heater : r.heaters()) {
            steamKg += heater.extractionKgPerS();
            steamKJ += heater.extractionKgPerS() * heater.tapEnthalpyKJPerKg();
        }
        for (Spec s : slots) {
            if (s != null && s.externalDrainKgPerS() > 0.0) {
                externalKg += s.externalDrainKgPerS();
                externalKJ += s.externalDrainKgPerS() * s.externalDrainKJPerKg();
            }
        }
        double toFeedwater = flow * (h(r.finalC()) - h(inletC));
        double toCondenser = r.condenserDrainKgPerS() * r.condenserDrainKJPerKg();
        Check.relative(steamKg + externalKg, r.condenserDrainKgPerS(), 1e-9, what + ": every kg of steam and drain water reaches the condenser");
        Check.relative(steamKJ + externalKJ, toFeedwater + toCondenser, 1e-9, what + ": heat in is heat to the feedwater plus heat to the condenser");
        Check.relative(externalKg, r.externalDrainKgPerS(), 1e-12, what + ": the result reports the outside drain water");
    }

    /** What the MSR sends down its two drains for {@code exhaustKgPerS} of HP exhaust, heated with live steam or with HP extraction. */
    private static MoistureSeparatorReheater.Treatment msr(double exhaustKgPerS, boolean live) {
        double heatingPsia = live ? 1015.0 : 400.0;
        double heatingH = Saturation.vapourEnthalpyKJPerKg(heatingPsia)
                - (live ? 0.0 : FeedwaterHeaterString.HP_TAP_MOISTURE * Saturation.latentHeatKJPerKg(heatingPsia));
        return MoistureSeparatorReheater.separateAndReheat(exhaustKgPerS, EXHAUST_KJ_PER_KG, EXHAUST_PSIA, Double.MAX_VALUE, heatingH, heatingPsia);
    }

    /** The string with both MSR drains piped into {@code stage}; the exhaust the MSR treats is what the heaters leave of the rated flow. */
    private static Result withMsrDrains(int stage, boolean live, Spec[][] slotsOut) {
        Spec[] slots = full();
        Result r = FeedwaterHeaterString.solve(COND, RATED, 1.0, slots);
        for (int pass = 0; pass < 30; pass++) {
            var t = msr(RATED - r.extractionKgPerS(), live);
            double kg = t.separatedKg() + t.reheatSteamKg();
            double kJ = t.separatedKg() * t.separatedEnthalpy() + t.reheatSteamKg() * t.drainEnthalpy();
            slots = full();
            slots[stage] = slots[stage].withExternalDrain(kg, kJ / kg);
            r = FeedwaterHeaterString.solve(COND, RATED, 1.0, slots);
        }
        if (slotsOut != null) {
            slotsOut[0] = slots;
        }
        return r;
    }

    public static void test01_theMsrDrainsEnterAtTheSaturationOfTheSteamTheyCameFrom() {
        var live = msr(1300.0, true);
        var extraction = msr(1300.0, false);
        // Each drain is saturated water at the pressure of the steam it was: its enthalpy is that, and its temperature the saturation temperature.
        double separatorC = Saturation.temperatureCelsiusFromPsia(EXHAUST_PSIA);
        double liveC = Saturation.temperatureCelsiusFromPsia(1015.0);
        double extractionC = Saturation.temperatureCelsiusFromPsia(400.0);
        Check.exactly(Saturation.liquidEnthalpyKJPerKg(EXHAUST_PSIA), live.separatedEnthalpy(), "separator drain: saturated water at the HP exhaust pressure");
        Check.exactly(Saturation.liquidEnthalpyKJPerKg(1015.0), live.drainEnthalpy(), "reheater drain with live steam: saturated water at the dome pressure");
        Check.exactly(Saturation.liquidEnthalpyKJPerKg(400.0), extraction.drainEnthalpy(), "reheater drain with HP extraction steam: saturated water at the tap");
        Check.inRange(175.0, 185.0, separatorC, "separator drain, degC");
        Check.inRange(280.0, 290.0, liveC, "reheater drain with live steam, degC");
        Check.inRange(224.0, 234.0, extractionC, "reheater drain with HP extraction steam, degC");
        Check.greaterThan(live.separatedEnthalpy() + 400.0, live.drainEnthalpy(), "the reheater drain is much the hotter of the two");
        Check.inRange(0.10, 0.16, live.separatedKg() / 1300.0, "water separated, share of the HP exhaust");
        Check.inRange(0.02, 0.07, live.reheatSteamKg() / 1300.0, "heating steam condensed, share of the HP exhaust");
        Check.note("MSR drains per 1300 kg/s of exhaust: separator %.0f kg/s at %.0f C, reheater %.0f kg/s at %.0f C live (%.0f C on extraction steam)",
                live.separatedKg(), separatorC, live.reheatSteamKg(), liveC, extractionC);
        Check.note("enthalpy kJ/kg: separator outlet %.0f (%.0f psia), reheater outlet %.0f on live steam (1015 psia), %.0f on extraction steam (400 psia)",
                live.separatedEnthalpy(), EXHAUST_PSIA, live.drainEnthalpy(), extraction.drainEnthalpy());
        // The inverse used for the readouts is the inverse.
        for (double t : new double[]{0.0, 32.0, 100.0, 183.9, 285.0}) {
            Check.absolute(t, FeedwaterHeaterString.liquidTemperatureC(h(t)), 1e-6, "liquid temperature of the enthalpy of " + t + " degC");
        }
    }

    public static void test02_msrDrainsIntoTheTopHeaterSaveExtractionAtEveryStage() {
        Result without = FeedwaterHeaterString.solve(COND, RATED, 1.0, full());
        Spec[][] slots = new Spec[1][];
        Result with = withMsrDrains(4, true, slots);
        balances(without, COND, RATED, full(), "no MSR drains");
        balances(with, COND, RATED, slots[0], "MSR drains into HP heater 1");
        Check.relative(without.finalC(), with.finalC(), 1e-12, "drains do not change the feedwater temperature");
        Check.lessThan(without.extractionKgPerS() - 40.0, with.extractionKgPerS(), "the string draws clearly less extraction steam with the MSR drains recovered");
        for (int i = 0; i < FeedwaterHeaterString.STAGES; i++) {
            Check.lessThan(without.heaters().get(i).extractionKgPerS(), with.heaters().get(i).extractionKgPerS(),
                    "stage " + i + " draws less steam: the drain brings heat all the way down");
        }
        // The cascade: hottest heater first, colder at each step, the condenser after the coldest.
        double previous = Double.MAX_VALUE;
        double previousKg = 0.0;
        for (int i = FeedwaterHeaterString.STAGES - 1; i >= 0; i--) {
            var heater = with.heaters().get(i);
            Check.lessThan(previous, heater.drainC(), "the drain is colder leaving stage " + i + " than leaving the one above");
            Check.exactly(i - 1, heater.drainToStage(), "stage " + i + " drains to the next lower one (or, the last, to the condenser)");
            Check.greaterThan(previousKg, heater.drainOutKgPerS(), "the drain grows by each heater's own steam");
            if (i < FeedwaterHeaterString.STAGES - 1) {
                Check.relative(previousKg, heater.drainInKgPerS(), 1e-12, "a heater's drain in is the drain out of the one above");
            }
            previous = heater.drainC();
            previousKg = heater.drainOutKgPerS();
        }
        var top = with.heaters().get(4);
        Check.relative(top.externalDrainKgPerS(), top.drainInKgPerS(), 1e-12, "the top heater's drain in is the MSR's water");
        Check.inRange(185.0, 215.0, top.drainInC(), "the two MSR drains mixed, as liquid, degC");
        Check.relative(with.condenserDrainC(), with.heaters().get(0).drainC(), 1e-12, "the condenser gets the coldest heater's drain");
        Check.inRange(35.0, 45.0, with.condenserDrainC(), "and that is a few degrees over the condensate");
        Check.note("rated string, MSR drains to HP heater 1 (live steam reheat): MSR water %.0f kg/s at %.0f C mixed", top.externalDrainKgPerS(), top.drainInC());
        Check.note("MSR outlets mixed %.0f kJ/kg; leaving each heater, hottest first, kJ/kg: %s, kg/s: %s; to the condenser at %.0f kJ/kg",
                slots[0][4].externalDrainKJPerKg(), with.heaters().reversed().stream().map(x -> String.format("%.0f", Saturation.subcooledLiquidEnthalpyKJPerKg(x.drainC()))).toList(),
                with.heaters().reversed().stream().map(x -> String.format("%.0f", x.drainOutKgPerS())).toList(), with.condenserDrainKJPerKg());
        Check.note("drain leaving each heater, hottest first, C: %s; to the condenser %.0f kg/s at %.1f C",
                with.heaters().reversed().stream().map(x -> String.format("%.1f", x.drainC())).toList(), with.condenserDrainKgPerS(), with.condenserDrainC());
        Check.note("extraction kg/s per stage, coldest first: without %s = %.0f (%.1f %% of feedwater), with %s = %.0f (%.1f %%), saved %.0f kg/s (%.1f %% of the extraction)",
                without.heaters().stream().map(x -> String.format("%.0f", x.extractionKgPerS())).toList(), without.extractionKgPerS(), 100 * without.extractionKgPerS() / RATED,
                with.heaters().stream().map(x -> String.format("%.0f", x.extractionKgPerS())).toList(), with.extractionKgPerS(), 100 * with.extractionKgPerS() / RATED,
                without.extractionKgPerS() - with.extractionKgPerS(), 100 * (1 - with.extractionKgPerS() / without.extractionKgPerS()));
        // What the steam saved is worth: it expands through the rest of the turbine instead of going to a heater.
        double workSaved = 0.0;
        for (int i = 0; i < FeedwaterHeaterString.STAGES; i++) {
            workSaved += (without.heaters().get(i).extractionKgPerS() - with.heaters().get(i).extractionKgPerS())
                    * ExtractionSteam.remainingWorkKJPerKg(with.heaters().get(i).shellPsia());
        }
        Check.greaterThan(0.0, workSaved, "the steam saved does turbine work");
        Check.note("turbine work the saved steam does: %.0f MW", workSaved / 1000.0);
    }

    public static void test03_extractionSteamReheatBringsACoolerDrainAndSavesLess() {
        Result live = withMsrDrains(4, true, null);
        Result extraction = withMsrDrains(4, false, null);
        Result none = FeedwaterHeaterString.solve(COND, RATED, 1.0, full());
        Check.lessThan(extraction.extractionKgPerS(), live.extractionKgPerS(), "a 285 C reheater drain saves more than a 229 C one");
        Check.lessThan(none.extractionKgPerS(), extraction.extractionKgPerS(), "but either saves steam");
    }

    public static void test04_theHeatGoesWhereTheWaterIsPiped() {
        // The same MSR water piped to each stage in turn: the stages above it gain nothing, it and those below do.
        Result none = FeedwaterHeaterString.solve(COND, RATED, 1.0, full());
        var t = msr(1300.0, true);
        double kg = t.separatedKg() + t.reheatSteamKg();
        double hMix = (t.separatedKg() * t.separatedEnthalpy() + t.reheatSteamKg() * t.drainEnthalpy()) / kg;
        double last = 0.0;
        for (int stage = 0; stage < FeedwaterHeaterString.STAGES; stage++) {
            Spec[] slots = full();
            slots[stage] = slots[stage].withExternalDrain(kg, hMix);
            Result r = FeedwaterHeaterString.solve(COND, RATED, 1.0, slots);
            balances(r, COND, RATED, slots, "MSR drains into stage " + stage);
            for (int above = stage + 1; above < FeedwaterHeaterString.STAGES; above++) {
                Check.exactly(none.heaters().get(above).extractionKgPerS(), r.heaters().get(above).extractionKgPerS(),
                        "a heater above the one the drain enters is not helped (stage " + above + ")");
            }
            Check.lessThan(none.heaters().get(stage).extractionKgPerS(), r.heaters().get(stage).extractionKgPerS(), "the heater the drain enters draws less");
            // The same heat saves about the same mass of steam wherever it enters, but steam saved at a higher tap had more work left in it.
            double saved = workCost(none) - workCost(r);
            Check.greaterThan(last, saved, "the higher the drain enters, the more turbine work the saved steam is worth (stage " + stage + ")");
            last = saved;
        }
        // Colder than the heater's own drain, water costs steam instead: the separator drain alone (180 C) in the top heater (drain 184 C).
        Spec[] cold = full();
        cold[4] = cold[4].withExternalDrain(t.separatedKg(), t.separatedEnthalpy());
        Result r = FeedwaterHeaterString.solve(COND, RATED, 1.0, cold);
        balances(r, COND, RATED, cold, "separator drain alone into HP heater 1");
        Check.greaterThan(none.heaters().get(4).extractionKgPerS(), r.heaters().get(4).extractionKgPerS(),
                "water colder than the heater's drain has to be warmed: the top heater draws a little more");
        Check.lessThan(none.extractionKgPerS(), r.extractionKgPerS(), "and the string still gains: the heaters below get it as hot drain");
    }

    public static void test05_aPipedDrainSkipsTheHeatersItIsNotPipedTo() {
        Result byOrder = FeedwaterHeaterString.solve(COND, RATED, 1.0, full());
        Spec[] explicit = full();
        for (int i = 1; i < explicit.length; i++) {
            explicit[i] = explicit[i].withDrainTo(i - 1);
        }
        Result piped = FeedwaterHeaterString.solve(COND, RATED, 1.0, explicit);
        for (int i = 0; i < FeedwaterHeaterString.STAGES; i++) {
            Check.exactly(byOrder.heaters().get(i).extractionKgPerS(), piped.heaters().get(i).extractionKgPerS(),
                    "piping each drain to the next lower heater is the string order (stage " + i + ")");
        }
        // HP heater 1 piped straight to LP heater 1: the three between get nothing from it.
        Spec[] skip = full();
        skip[4] = skip[4].withDrainTo(0);
        Result r = FeedwaterHeaterString.solve(COND, RATED, 1.0, skip);
        balances(r, COND, RATED, skip, "top heater piped to the coldest");
        Check.exactly(0, r.heaters().get(4).drainToStage(), "the top heater's drain goes where it is piped");
        Check.exactly(0.0, r.heaters().get(3).drainInKgPerS(), "the heater below it gets none of it");
        Check.greaterThan(byOrder.heaters().get(3).extractionKgPerS(), r.heaters().get(3).extractionKgPerS(), "and draws more steam for that");
        Check.relative(r.heaters().get(4).drainOutKgPerS() + r.heaters().get(1).drainOutKgPerS(), r.heaters().get(0).drainInKgPerS(), 1e-12,
                "the coldest heater takes both drains");
        Check.greaterThan(workCost(byOrder), workCost(r), "skipping heaters spends the drain's heat on low-pressure steam: the extraction costs the turbine more work");
        // Water does not run up the pressure gradient: a pipe to a hotter heater, to itself or to a stage that is not built is no route.
        for (int wrong : new int[]{4, 3, 2, 7, -5}) {
            Spec[] up = full();
            up[2] = up[2].withDrainTo(wrong);
            Result u = FeedwaterHeaterString.solve(COND, RATED, 1.0, up);
            Check.exactly(1, u.heaters().get(2).drainToStage(), "a drain piped to stage " + wrong + " follows the string order");
            Check.exactly(byOrder.extractionKgPerS(), u.extractionKgPerS(), "and changes nothing");
        }
        // Piped to the condenser beats piped to a heater.
        Spec[] both = full();
        both[4] = new Spec(Kind.HP, true, 1.0, true).withDrainTo(3);
        Check.exactly(-1, FeedwaterHeaterString.solve(COND, RATED, 1.0, both).heaters().get(4).drainToStage(), "a drain piped to the condenser goes there");
    }

    public static void test06_anOutOfServiceHeaterPassesTheDrainOn() {
        var t = msr(1300.0, true);
        double kg = t.separatedKg() + t.reheatSteamKg();
        double hMix = (t.separatedKg() * t.separatedEnthalpy() + t.reheatSteamKg() * t.drainEnthalpy()) / kg;
        // The top heater isolated, the MSR still piped into it, and it piped to the next: the water goes through with all its heat.
        Spec[] slots = full();
        slots[4] = new Spec(Kind.HP, false).withExternalDrain(kg, hMix).withDrainTo(3);
        Result r = FeedwaterHeaterString.solve(COND, RATED, 1.0, slots);
        balances(r, COND, RATED, slots, "MSR drains through an isolated top heater");
        var top = r.heaters().get(4);
        Check.exactly(0.0, top.extractionKgPerS(), "an isolated heater draws no steam");
        Check.relative(kg, top.drainOutKgPerS(), 1e-12, "it passes the water on");
        Check.absolute(FeedwaterHeaterString.liquidTemperatureC(hMix), top.drainC(), 1e-9, "as hot as it came");
        Check.exactly(3, top.drainToStage(), "to the heater it is piped to");
        Check.relative(kg, r.heaters().get(3).drainInKgPerS(), 1e-12, "which receives all of it");
        Spec[] bare = full();
        bare[4] = new Spec(Kind.HP, false);
        Result without = FeedwaterHeaterString.solve(COND, RATED, 1.0, bare);
        Check.lessThan(without.heaters().get(3).extractionKgPerS(), r.heaters().get(3).extractionKgPerS(), "and draws less steam for it");
        // A heater piped into an isolated one in the middle: the isolated one forwards it by the string order.
        Spec[] middle = full();
        middle[2] = new Spec(Kind.LP, false);
        middle[3] = middle[3].withDrainTo(2);
        Result m = FeedwaterHeaterString.solve(COND, RATED, 1.0, middle);
        balances(m, COND, RATED, middle, "cascade through an isolated middle heater");
        Check.exactly(2, m.heaters().get(3).drainToStage(), "piped to the isolated heater");
        Check.exactly(1, m.heaters().get(2).drainToStage(), "which sends it to the next one in service");
        Check.relative(m.heaters().get(3).drainOutKgPerS(), m.heaters().get(1).drainInKgPerS(), 1e-12, "where it arrives whole");
        // Nothing built in service below: straight to the condenser.
        Spec[] alone = new Spec[FeedwaterHeaterString.STAGES];
        alone[4] = new Spec(Kind.HP, false).withExternalDrain(kg, hMix);
        Result a = FeedwaterHeaterString.solve(COND, RATED, 1.0, alone);
        balances(a, COND, RATED, alone, "an isolated heater alone");
        Check.relative(kg, a.condenserDrainKgPerS(), 1e-12, "the water reaches the condenser");
        Check.relative(hMix, a.condenserDrainKJPerKg(), 1e-12, "with the heat it had");
    }

    public static void test07_moreHeatThanTheFeedwaterTakesLeavesInAHotterDrain() {
        // The whole MSR drain piped into the coldest LP heater at a tenth of the feedwater flow: it cannot take that heat.
        var t = msr(1300.0, true);
        double kg = t.separatedKg() + t.reheatSteamKg();
        double hMix = (t.separatedKg() * t.separatedEnthalpy() + t.reheatSteamKg() * t.drainEnthalpy()) / kg;
        Spec[] slots = full();
        slots[0] = slots[0].withExternalDrain(kg, hMix);
        double flow = 0.1 * RATED;
        Result r = FeedwaterHeaterString.solve(COND, flow, 1.0, slots);
        balances(r, COND, flow, slots, "drain heat beyond the heater's duty");
        var low = r.heaters().get(0);
        Check.exactly(0.0, low.extractionKgPerS(), "the heater needs no steam");
        Check.greaterThan(low.inletC() + FeedwaterHeaterString.DCA_LP_C + 10.0, low.drainC(), "its drain leaves hot, not at the drain cooler approach");
        Check.lessThan(low.drainInC(), low.drainC(), "but cooler than it came: the feedwater took its share");
        Check.relative(low.drainC(), r.condenserDrainC(), 1e-9, "and that is what the condenser gets");
        // Nonsense in, nothing in.
        Spec[] bad = full();
        bad[4] = bad[4].withExternalDrain(Double.NaN, 900.0);
        bad[3] = bad[3].withExternalDrain(-5.0, 900.0);
        bad[2] = bad[2].withExternalDrain(50.0, Double.POSITIVE_INFINITY);
        Result clean = FeedwaterHeaterString.solve(COND, RATED, 1.0, full());
        Result b = FeedwaterHeaterString.solve(COND, RATED, 1.0, bad);
        Check.exactly(clean.extractionKgPerS(), b.extractionKgPerS(), "a drain flow that is not a number is no drain");
        Check.exactly(0.0, b.externalDrainKgPerS(), "and is not counted");
    }

    public static void test08_theBalanceHoldsAtEveryLoadAndForStarvedAndPartialStrings() {
        var t = msr(1300.0, true);
        for (double load : new double[]{0.05, 0.25, 0.5, 0.75, 1.0, 1.2}) {
            double kg = load * (t.separatedKg() + t.reheatSteamKg());
            Spec[] slots = full();
            slots[4] = slots[4].withExternalDrain(load * t.reheatSteamKg(), t.drainEnthalpy());
            slots[3] = slots[3].withExternalDrain(load * t.separatedKg(), t.separatedEnthalpy());
            Result r = FeedwaterHeaterString.solve(COND, RATED * load, load, slots);
            balances(r, COND, RATED * load, slots, "load " + load);
            Check.inRange(kg * 0.999999, kg * 1.000001, r.externalDrainKgPerS(), "outside drain water at load " + load);
        }
        Spec[] starved = full();
        starved[4] = new Spec(Kind.HP, true, 0.4, false).withExternalDrain(300.0, t.separatedEnthalpy());
        starved[1] = new Spec(Kind.LP, true, 0.0, false);
        balances(FeedwaterHeaterString.solve(COND, RATED, 1.0, starved), COND, RATED, starved, "starved heaters");
        Spec[] partial = new Spec[FeedwaterHeaterString.STAGES];
        partial[4] = new Spec(Kind.HP, true).withExternalDrain(300.0, t.drainEnthalpy());
        partial[1] = new Spec(Kind.LP, true);
        Result p = FeedwaterHeaterString.solve(COND, RATED, 1.0, partial);
        balances(p, COND, RATED, partial, "two heaters");
        Check.exactly(1, p.heaters().get(1).drainToStage(), "the upper of two drains to the lower");
    }

    /**
     * A steam valve in a cascade line (a66) passes its opening of the drain and the rest goes straight to the condenser, with its heat.
     * Here the valve is in HP heater 2's line to LP heater 3: closed, half open and open. Nothing vanishes at any opening, and the heaters
     * below HP 2 get only the part that passes, so what the valve holds back is steam they must draw from the turbine instead.
     */
    public static void test09_aValveInTheLineThrottlesTheCascadeAndTheRestGoesToTheCondenser() {
        var t = msr(1300.0, true);
        double previousExtraction = -1.0;
        for (double opening : new double[]{1.0, 0.5, 0.0}) {
            Spec[] slots = full();
            slots[4] = slots[4].withExternalDrain(t.reheatSteamKg(), t.drainEnthalpy());
            slots[3] = slots[3].withCascadeFraction(opening);
            Result r = FeedwaterHeaterString.solve(COND, RATED, 1.0, slots);
            String what = "HP 2 valve " + opening;
            balances(r, COND, RATED, slots, what);
            var hp2 = r.heaters().stream().filter(x -> x.stage() == 3).findFirst().orElseThrow();
            var lp3 = r.heaters().stream().filter(x -> x.stage() == 2).findFirst().orElseThrow();
            Check.relative(hp2.drainOutKgPerS() * opening, lp3.drainInKgPerS(), 1e-9, what + ": LP 3 receives the opening's share of HP 2's drain");
            Check.isTrue(r.extractionKgPerS() > previousExtraction - 1e-9, what + ": less heat down the cascade means no less extraction steam");
            previousExtraction = r.extractionKgPerS();
            // The held-back share is in the condenser flow: with the valve shut the condenser gets HP 2's whole drain at HP 2's enthalpy, and the rest of the string's.
            double heldKg = hp2.drainOutKgPerS() * (1.0 - opening);
            Check.isTrue(r.condenserDrainKgPerS() >= heldKg - 1e-9, what + ": the held-back drain is in the condenser flow");
        }
        Spec[] none = full();
        none[3] = none[3].withCascadeFraction(1.0);
        Spec[] plain = full();
        Check.exactly(FeedwaterHeaterString.solve(COND, RATED, 1.0, plain).extractionKgPerS(), FeedwaterHeaterString.solve(COND, RATED, 1.0, none).extractionKgPerS(),
                "a fully open line is no change");
        Spec[] junk = full();
        junk[3] = junk[3].withCascadeFraction(Double.NaN);
        Check.exactly(0.0, FeedwaterHeaterString.solve(COND, RATED, 1.0, junk).heaters().stream().filter(x -> x.stage() == 2).findFirst().orElseThrow().drainInKgPerS(),
                "a fraction that is not a number passes nothing (and loses nothing: the balance still holds)");
        balances(FeedwaterHeaterString.solve(COND, RATED, 1.0, junk), COND, RATED, junk, "NaN opening");
    }
}
