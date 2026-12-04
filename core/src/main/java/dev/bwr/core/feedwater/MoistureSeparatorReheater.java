package dev.bwr.core.feedwater;

import dev.bwr.core.thermal.Saturation;

/**
 * The moisture separator reheater (MSR): a horizontal vessel between the HP and LP turbines that dries the HP exhaust and
 * superheats it before the LP.
 *
 * <h2>Why it is there</h2>
 * Steam leaves a BWR's HP turbine at 87-90 % quality, thermodynamically: with 280 kJ/kg of work taken out of 2768 kJ/kg
 * saturated steam at 1015 psia, what is left at 145 psia is about 14 % water. Sent into the LP turbine that water does no
 * work (the model's {@link dev.bwr.core.turbine.PowerTurbine#moistureWorkFactor}, Baumann's rule of about 1 % efficiency for
 * each 1 % moisture) and it erodes the blades ({@code PowerTurbine.erosionIncrement}). The MSR's chevron separator takes
 * the water out (to 99.5 % quality) and the reheater bundle, heated by live steam or HP extraction steam condensing on
 * the tubes, boils off the rest and superheats the steam.
 *
 * <h2>What the model does</h2>
 * <ul>
 *   <li><b>In service</b>: the separator leaves {@value #SEPARATOR_EXIT_QUALITY} quality, the separated water drains away
 *       (it is returned to the condensate), and the reheater adds enough heat to leave the steam
 *       {@value #TARGET_SUPERHEAT_C} K superheated. The heating steam is a real draw: it condenses and drains. If the heating
 *       steam is short the reheat is short in proportion and the LP sees whatever moisture is left. The LP's work scales with the
 *       enthalpy each kg brings above the condensate's (the turbine model's {@code specificWork} cap does the same): the MSR's drier,
 *       hotter steam gives more work per kg, and the water it took out gives none, so a plant with an MSR in service does about what it did with dry steam, less
 *       the reheat steam it drew, and about a tenth more than with the MSR out.</li>
 *   <li><b>Out of service</b> (isolated, steam goes round it): the LP gets the HP exhaust as it is, with the moisture that
 *       its enthalpy says it has. The wet-steam work loss and blade erosion of the turbine model then apply.</li>
 * </ul>
 *
 * <p>Pure Java, no Minecraft imports.
 */
public final class MoistureSeparatorReheater {
    private MoistureSeparatorReheater() {
    }

    /** Steam quality leaving the chevron separator. */
    public static final double SEPARATOR_EXIT_QUALITY = 0.995;
    /** Superheat the reheater leaves the steam at, K. A single-stage reheater: modest. */
    public static final double TARGET_SUPERHEAT_C = 25.0;
    /** Specific heat of the superheated steam, kJ/kg/K. */
    public static final double STEAM_CP_KJ_PER_KG_K = 2.3;

    /** Liquid mass fraction of steam of this enthalpy at this pressure (0 for dry or superheated). */
    public static double wetness(double enthalpyKJPerKg, double psia) {
        if (!Double.isFinite(enthalpyKJPerKg) || !Double.isFinite(psia) || psia <= 0.0) {
            return 0.0;
        }
        double hf = Saturation.liquidEnthalpyKJPerKg(psia);
        double hfg = Saturation.latentHeatKJPerKg(psia);
        return Math.min(1.0, Math.max(0.0, 1.0 - (enthalpyKJPerKg - hf) / hfg));
    }

    /**
     * What the MSR did to a batch of HP exhaust.
     *
     * @param massOutKg     steam passed on to the LP
     * @param enthalpyOut   its enthalpy, kJ/kg
     * @param moistureOut   its liquid mass fraction
     * @param separatedKg   water taken out
     * @param separatedEnthalpy enthalpy of that water, kJ/kg
     * @param reheatDutyKJ  heat added
     * @param reheatSteamKg heating steam condensed
     * @param drainEnthalpy enthalpy of the heating steam's condensate, kJ/kg
     * @param workCreditKJ  shaft work to add to the LP's, for the drier, hotter steam ({@link #lpWorkCreditKJ})
     * @param qualityIn     steam quality entering
     * @param qualityAfterSeparator quality leaving the separator
     */
    public record Treatment(double massOutKg, double enthalpyOut, double moistureOut, double separatedKg,
                            double separatedEnthalpy, double reheatDutyKJ, double reheatSteamKg, double drainEnthalpy,
                            double workCreditKJ, double qualityIn, double qualityAfterSeparator) {
    }

    /**
     * Shaft work, kJ, to add to what the LP's model does with {@code massOut} kg that leave the MSR at {@code hOut} instead of arriving at
     * {@code hIn}: the LP's nominal work per kg scaled by the enthalpy each kg now has above the condensate's.
     */
    public static double lpWorkCreditKJ(double massOut, double hOut, double hIn) {
        double condensate = dev.bwr.core.turbine.PowerTurbine.CONDENSATE_ENTHALPY;
        return massOut * ExtractionSteam.LP_WORK_KJ_PER_KG * ((hOut - condensate) / Math.max(1.0, hIn - condensate) - 1.0);
    }

    /** Out of service: the steam goes on as it is, wet. */
    public static Treatment bypassed(double massKg, double enthalpy, double psia) {
        double wet = wetness(enthalpy, psia);
        return new Treatment(massKg, enthalpy, wet, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 1.0 - wet, 1.0 - wet);
    }

    /**
     * In service.
     *
     * @param massKg             HP exhaust mass, kg
     * @param enthalpy           its enthalpy, kJ/kg
     * @param psia               its pressure
     * @param heatingSteamAvailableKg heating steam on hand, kg (0: no reheat, separator only)
     * @param heatingEnthalpy    enthalpy of the heating steam, kJ/kg
     * @param heatingPsia        its pressure, psia (sets what its condensate leaves at)
     */
    public static Treatment separateAndReheat(double massKg, double enthalpy, double psia,
                                              double heatingSteamAvailableKg, double heatingEnthalpy, double heatingPsia) {
        if (!(massKg > 0.0) || !Double.isFinite(enthalpy) || !(psia > 0.0)) {
            return new Treatment(Math.max(0.0, massKg), enthalpy, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 1.0, 1.0);
        }
        double hf = Saturation.liquidEnthalpyKJPerKg(psia);
        double hg = Saturation.vapourEnthalpyKJPerKg(psia);
        double wet = wetness(enthalpy, psia);
        double vapour = (1.0 - wet) * massKg;
        double liquid = wet * massKg;
        // The separator leaves the exit quality; it cannot dry steam that is already drier.
        double liquidLeft = Math.min(liquid, vapour * (1.0 - SEPARATOR_EXIT_QUALITY) / SEPARATOR_EXIT_QUALITY);
        double separated = liquid - liquidLeft;
        double massOut = massKg - separated;
        double afterSeparator = vapour * hg + liquidLeft * hf;
        double target = hg + STEAM_CP_KJ_PER_KG_K * TARGET_SUPERHEAT_C;
        double fullDuty = Math.max(0.0, massOut * target - afterSeparator);
        double heatingDrain = Saturation.liquidEnthalpyKJPerKg(heatingPsia);
        double perKg = Math.max(1.0, heatingEnthalpy - heatingDrain);
        double fullSteam = fullDuty / perKg;
        double fraction = fullSteam > 0.0 ? Math.min(1.0, Math.max(0.0, heatingSteamAvailableKg) / fullSteam) : 0.0;
        double duty = fullDuty * fraction;
        double hOut = (afterSeparator + duty) / massOut;
        return new Treatment(massOut, hOut, wetness(hOut, psia), separated, hf, duty, fullSteam * fraction, heatingDrain,
                lpWorkCreditKJ(massOut, hOut, enthalpy), 1.0 - wet, vapour / (vapour + liquidLeft));
    }
}
