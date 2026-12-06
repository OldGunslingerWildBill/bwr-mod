package dev.bwr.core.feedwater;

import dev.bwr.core.eccs.SteamTurbineDrive;

/**
 * Dual steam admission of a reactor feed pump turbine (TURBINE-DRIVEN-PUMPS.md, "Steam sources"): low-pressure steam from the hot reheat
 * line (the crossover between the HP and LP turbines, about 145 psia at power) and high-pressure main steam. A real feed pump turbine has
 * a chest for each and takes the low-pressure steam first, the high-pressure steam making up what the low-pressure steam cannot give.
 *
 * <p>The turbine model works on one inlet pressure, so the two supplies are put on one footing: a kilogram of steam is worth the work it
 * does expanding to the exhaust, and each supply is counted as the mass of <i>reference</i> steam that does the same work. The reference
 * is the high-pressure supply when there is one (so a turbine on main steam alone is exactly the turbine it always was) and the rated
 * main steam pressure when there is not. Pure functions; nothing is chosen for the player (what each line supplies is his valves').
 */
public final class RftSteam {
    private RftSteam() {}

    /** The reference admission pressure of a turbine with no high-pressure line: rated main steam, psia. */
    public static final double RATED_MAIN_STEAM_PSIA = 1015;
    /** Rated hot reheat (crossover) pressure, psia; it falls with turbine load. */
    public static final double RATED_REHEAT_PSIA = 145;

    /**
     * The most the low-pressure chest passes, kg/s: about twice the main steam chest's 24 kg/s, because a kilogram of reheat steam does about
     * half the work (a real low-pressure chest is the bigger of the two for the same reason).
     */
    public static final double LP_ADMISSION_MAX_KG_PER_S = 50;

    /** What a kilogram of steam at {@code psia} is worth against a kilogram at {@code referencePsia}, expanding to {@code exhaustPsia}: 0 to (rarely) over 1. */
    public static double worth(double psia, double referencePsia, double exhaustPsia) {
        double ref = SteamTurbineDrive.specificWorkKJPerKg(referencePsia, exhaustPsia);
        if (!(ref > 0)) return 0;
        return SteamTurbineDrive.specificWorkKJPerKg(psia, exhaustPsia) / ref;
    }

    /** The reference pressure: the high-pressure line's when it has steam at more than the low-pressure line's pressure, else rated main steam. */
    public static double referencePsia(boolean hpAvailable, double hpPsia, double lpPsia) {
        return hpAvailable && hpPsia > lpPsia && hpPsia > 0 ? hpPsia : RATED_MAIN_STEAM_PSIA;
    }

    /** The two supplies as one supply of reference steam, kg/s. */
    public static double equivalentSupply(double lpKgPerS, double lpWorth, double hpKgPerS, double hpWorth) {
        return Math.max(0, lpKgPerS) * Math.max(0, lpWorth) + Math.max(0, hpKgPerS) * Math.max(0, hpWorth);
    }

    /** A demand of reference steam split over the two lines: {low-pressure kg/s, high-pressure kg/s}. Low-pressure steam first, high-pressure steam for the rest. */
    public static double[] split(double demandEquivalentKgPerS, double lpKgPerS, double lpWorth, double hpKgPerS, double hpWorth) {
        double want = Math.max(0, demandEquivalentKgPerS);
        double lp = lpWorth > 0 ? Math.min(Math.max(0, lpKgPerS), want / lpWorth) : 0;
        double rest = Math.max(0, want - lp * Math.max(0, lpWorth));
        double hp = hpWorth > 0 ? Math.min(Math.max(0, hpKgPerS), rest / hpWorth) : 0;
        return new double[] {lp, hp};
    }

    /**
     * The enthalpy of the exhaust, kJ/kg: what each kilogram came in with (dry saturated steam at its line's pressure) less the shaft work
     * it did ({@code efficiency} of its expansion work; the turbine's losses stay in the steam). Mass-weighted over the two lines; 0 with no flow.
     */
    public static double exhaustEnthalpyKJPerKg(double lpKgPerS, double lpPsia, double hpKgPerS, double hpPsia, double exhaustPsia, double efficiency) {
        double lp = Math.max(0, lpKgPerS), hp = Math.max(0, hpKgPerS);
        if (!(lp + hp > 0)) return 0;
        double eta = Math.max(0, Math.min(1, efficiency));
        double hl = lp > 0 ? dev.bwr.core.thermal.Saturation.vapourEnthalpyKJPerKg(lpPsia) - eta * SteamTurbineDrive.specificWorkKJPerKg(lpPsia, exhaustPsia) : 0;
        double hh = hp > 0 ? dev.bwr.core.thermal.Saturation.vapourEnthalpyKJPerKg(hpPsia) - eta * SteamTurbineDrive.specificWorkKJPerKg(hpPsia, exhaustPsia) : 0;
        return (lp * hl + hp * hh) / (lp + hp);
    }
}
