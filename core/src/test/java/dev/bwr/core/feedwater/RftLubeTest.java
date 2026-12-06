package dev.bwr.core.feedwater;

import dev.bwr.core.Check;
import dev.bwr.core.eccs.SteamTurbineDrive;
import dev.bwr.core.turbine.TurbineAux;

/** The feed pump turbine's lube oil and bearings, and its dual steam admission (TURBINE-DRIVEN-PUMPS.md). */
public final class RftLubeTest {
    private RftLubeTest() {}

    private static final double DT = 0.05;

    /** {bearing C, damage} after running {@code seconds} at a speed with the auxiliary pump on or off, from a bearing at 50 C. */
    private static double[] run(double speed, boolean aux, double suction, boolean returns, double seconds) {
        double b = 50, damage = 0;
        for (int i = 0; i < (int) Math.round(seconds / DT); i++) {
            double flow = RftLube.flow(aux, speed, suction, returns);
            b = RftLube.bearingStepC(b, RftLube.film(flow, speed), 50, speed, DT);
            damage += RftLube.damage(b, DT);
        }
        return new double[] {b, damage};
    }

    public static void test01_theAuxiliaryPumpCarriesAStartAndTheShaftPumpTakesOverNearSpeed() {
        Check.exactly(0.0, RftLube.shaftPumpFlow(0), "no oil from the shaft pump at standstill");
        Check.exactly(1.0, RftLube.shaftPumpFlow(0.9), "full delivery at 90 % speed");
        Check.exactly(1.0, RftLube.shaftPumpFlow(1.0), "and no more above it");
        for (double s : new double[] {0, 0.1, 0.3, 0.6, 1.0})
            Check.exactly(1.0, RftLube.film(RftLube.flow(true, s, 1, true), s), "the auxiliary pump alone holds a full film at speed " + s);
        Check.isTrue(RftLube.film(RftLube.flow(false, 0.3, 1, true), 0.3) < 0.25, "the shaft pump alone at 30 %% speed leaves a poor film: %.2f", RftLube.film(RftLube.flow(false, 0.3, 1, true), 0.3));
        Check.exactly(1.0, RftLube.film(RftLube.flow(false, 1.0, 1, true), 1.0), "at rated speed the shaft pump carries the bearings alone");
        double alone = RftLube.shaftPumpAloneSpeed();
        Check.inRange(0.80, 0.90, alone, "the speed from which the shaft pump alone gives a full film");
        Check.exactly(RftLube.psig(1.0), TurbineAux.OIL_PSIG_NOMINAL, "one pump at speed: the nominal header pressure");
        Check.exactly(RftLube.psig(RftLube.flow(true, 1.0, 1, true)), 1.2 * TurbineAux.OIL_PSIG_NOMINAL, "both pumps: the header tops out at 120 %");
        Check.note("shaft pump alone gives a full film from %.1f %% speed; film at 30/60/80 %% speed %.2f / %.2f / %.2f", 100 * alone,
                RftLube.film(RftLube.shaftPumpFlow(0.3), 0.3), RftLube.film(RftLube.shaftPumpFlow(0.6), 0.6), RftLube.film(RftLube.shaftPumpFlow(0.8), 0.8));
    }

    public static void test02_noOilHeatsAndDamagesTheBearingsAndOilDoesNot() {
        double[] good = run(1.0, false, 1, true, 600);
        Check.inRange(70, 85, good[0], "bearing metal at rated speed on the shaft pump, 50 C oil");
        Check.exactly(0.0, good[1], "no damage with a full film");
        double[] aux = run(1.0, true, 1, true, 600);
        Check.exactly(good[0], aux[0], "the auxiliary pump as well changes nothing the bearings feel");
        double[] dry = run(1.0, false, 0, true, 60);
        Check.isTrue(dry[0] > 300 && dry[1] > 0.2, "a minute at speed with an empty tank: %.0f C, %.0f %% damage", dry[0], 100 * dry[1]);
        double[] cut = run(1.0, true, 1, false, 60);
        Check.exactly(dry[0], cut[0], "oil with no way back to the tank is no oil");
        double[] slow = run(0.6, false, 1, true, 600);
        Check.isTrue(slow[0] > TurbineAux.BEARING_DAMAGE_C && slow[1] > 0, "60 %% speed on the shaft pump alone wears the bearings: %.0f C, %.1f %% in ten minutes", slow[0], 100 * slow[1]);
        Check.exactly(0.0, run(0.6, true, 1, true, 600)[1], "and not with the auxiliary pump running");
        Check.exactly(0.0, run(0, false, 0, false, 600)[1], "a standing turbine with no oil is not hurt");
        // The time a player has: seconds to the damage temperature from a warm bearing with the oil lost at rated speed.
        double b = good[0];
        int ticks = 0;
        while (b <= TurbineAux.BEARING_DAMAGE_C && ticks < 100_000) { b = RftLube.bearingStepC(b, 0, 50, 1.0, DT); ticks++; }
        Check.inRange(1, 30, ticks * DT, "seconds from losing the oil at rated speed to bearing damage");
        Check.note("rated speed: %.1f C with oil; oil lost: 115 C after %.1f s, %.0f C and %.0f %% damage after a minute", good[0], ticks * DT, dry[0], 100 * dry[1]);
    }

    public static void test03_dualAdmissionTakesLowPressureSteamFirst() {
        double exhaust = FeedwaterDesign.DRIVE_EXHAUST_PSIA;
        double hp = 1015, lp = 145;
        double ref = RftSteam.referencePsia(true, hp, lp);
        Check.exactly(hp, ref, "with main steam piped the reference is the main steam");
        Check.exactly(1.0, RftSteam.worth(hp, ref, exhaust), "main steam is worth itself");
        double wl = RftSteam.worth(lp, ref, exhaust);
        Check.inRange(0.4, 0.6, wl, "a kilogram of reheat steam against a kilogram of main steam");
        // 10 kg/s of main steam wanted: with 30 kg/s of reheat steam on offer the turbine takes reheat steam only.
        double[] onlyLp = RftSteam.split(10, 30, wl, 24, 1);
        Check.relative(10 / wl, onlyLp[0], 1e-12, "all of it as low-pressure steam");
        Check.exactly(0.0, onlyLp[1], "and no main steam");
        // With 8 kg/s of reheat steam on offer the main steam makes up the rest.
        double[] both = RftSteam.split(10, 8, wl, 24, 1);
        Check.exactly(8.0, both[0], "the low-pressure line gives what it has");
        Check.relative(10 - 8 * wl, both[1], 1e-12, "the high-pressure line the rest");
        Check.relative(10, both[0] * wl + both[1], 1e-12, "the work is the work asked for");
        // Main steam alone: exactly the demand, as it always was.
        double[] onlyHp = RftSteam.split(10, 0, 0, 24, 1);
        Check.exactly(0.0, onlyHp[0], "no low-pressure steam");
        Check.exactly(10.0, onlyHp[1], "main steam alone is the demand to the bit");
        // No main steam line: the reference is rated main steam and low load reheat steam is worth little.
        Check.exactly(RftSteam.RATED_MAIN_STEAM_PSIA, RftSteam.referencePsia(false, 0, lp), "no main steam line: the rated reference");
        Check.isTrue(RftSteam.worth(40, RftSteam.RATED_MAIN_STEAM_PSIA, exhaust) < 0.3, "reheat steam at low turbine load is worth little: %.2f", RftSteam.worth(40, 1015, exhaust));
        Check.exactly(0.0, RftSteam.worth(exhaust, 1015, exhaust), "steam at the exhaust pressure does no work");
        Check.relative(10, RftSteam.equivalentSupply(8, wl, 10 - 8 * wl, 1), 1e-12, "the two supplies as one");
        Check.note("specific work to the exhaust: main steam %.0f kJ/kg, reheat steam %.0f kJ/kg (worth %.3f); 10 kg/s of main steam is %.1f kg/s of reheat steam",
                SteamTurbineDrive.specificWorkKJPerKg(hp, exhaust), SteamTurbineDrive.specificWorkKJPerKg(lp, exhaust), wl, 10 / wl);
    }

    public static void test04_theExhaustKeepsTheEnergyTheShaftDidNotTake() {
        double exhaust = FeedwaterDesign.DRIVE_EXHAUST_PSIA, eta = FeedwaterDesign.TURBINE_FEED_PUMP.turbineEfficiency();
        double hp = RftSteam.exhaustEnthalpyKJPerKg(0, 0, 10, 1015, exhaust, eta);
        double lp = RftSteam.exhaustEnthalpyKJPerKg(20, 145, 0, 0, exhaust, eta);
        Check.relative(dev.bwr.core.thermal.Saturation.vapourEnthalpyKJPerKg(1015) - eta * SteamTurbineDrive.specificWorkKJPerKg(1015, exhaust), hp, 1e-12, "main steam exhaust: inlet enthalpy less the shaft work");
        Check.inRange(2000, 2300, hp, "main steam exhaust enthalpy, kJ/kg");
        Check.inRange(2350, 2600, lp, "reheat steam exhaust enthalpy, kJ/kg");
        double mix = RftSteam.exhaustEnthalpyKJPerKg(20, 145, 10, 1015, exhaust, eta);
        Check.relative((20 * lp + 10 * hp) / 30, mix, 1e-12, "two lines: the mass-weighted mean");
        Check.exactly(0.0, RftSteam.exhaustEnthalpyKJPerKg(0, 145, 0, 1015, exhaust, eta), "no flow, no enthalpy");
        // The energy balance of the turbine: steam in = shaft work + exhaust.
        double in = 20 * dev.bwr.core.thermal.Saturation.vapourEnthalpyKJPerKg(145) + 10 * dev.bwr.core.thermal.Saturation.vapourEnthalpyKJPerKg(1015);
        double work = eta * (20 * SteamTurbineDrive.specificWorkKJPerKg(145, exhaust) + 10 * SteamTurbineDrive.specificWorkKJPerKg(1015, exhaust));
        Check.relative(in, work + 30 * mix, 1e-12, "energy in is shaft work plus exhaust");
        Check.note("exhaust enthalpy: main steam %.0f kJ/kg, reheat steam %.0f kJ/kg; exhaust at %.1f C (saturation at %.1f psia)", hp, lp,
                dev.bwr.core.thermal.Saturation.temperatureCelsiusFromPsia(exhaust), exhaust);
    }
}
