package dev.bwr.core.feedwater;

import dev.bwr.core.PhysicalConstants;
import dev.bwr.core.thermal.Saturation;

import java.util.ArrayList;
import java.util.List;

/**
 * The feedwater heater string that was built, as opposed to {@link FeedwaterHeating}'s interpolation: a train of closed
 * shell-and-tube heaters, each heated by steam the turbine extracted, each draining to the next lower heater or to the condenser.
 *
 * <h2>The string</h2>
 * Five stages, coldest first: three low-pressure heaters (stages 0..2, on the condensate side of the feed pumps) and two
 * high-pressure heaters (stages 3..4, downstream of them). They split the 32 to
 * {@value dev.bwr.core.PhysicalConstants#RATED_FEEDWATER_TEMPERATURE_C} degC rise into five equal steps, which is the
 * textbook optimum and what real plants approximate. Each stage has a shell pressure at rated load (the saturation pressure
 * of its outlet plus its terminal temperature difference): roughly 5, 20, 57, 150 and 320 psia.
 *
 * <h2>The heater</h2>
 * A closed heater has a desuperheating zone, a condensing zone and a drain cooler; at this level of modelling they are one
 * heat exchanger with a fixed area. Its terminal temperature difference (TTD, shell saturation minus feedwater out, 2.8 degC
 * for the LP heaters and 2.2 degC for the HP, within the 2-3 degC of real heaters) holds only at the design duty: the design
 * area is fixed from it, and off design the outlet follows the effectiveness of that area,
 * {@code T_out = T_in + (1 - exp(-NTU)) (T_sat - T_in)}, with NTU rising as flow falls (the film coefficient goes with the
 * 0.8 power of flow). The drain leaves the drain cooler at the feedwater <i>inlet</i> temperature plus the drain cooler
 * approach (DCA, 5.6 degC LP, 5.0 degC HP; real heaters 5-6 degC). The steam each heater draws is the energy balance:
 * {@code m_ext (h_ext - h_drain) + m_drain_in (h_drain_in - h_drain) = m_fw (h_out - h_in)}. The cascade is what the
 * drain-in term is: a hotter heater's drain brings heat to a colder one, which then needs less steam.
 *
 * <h2>Where the drains go</h2>
 * By default a heater's drain goes to the next lower heater in service, and the lowest one's to the condenser. A heater can also be
 * told where its drain is piped ({@link Spec#drainTo}: any lower stage, or the condenser), and it can be given drain water from
 * outside the string ({@link Spec#externalDrainKgPerS}: the moisture separator reheater's separator drain and reheater drain, which
 * a real plant sends to the high-pressure heaters). That water enters the same balance with its own enthalpy: hotter than the
 * heater's drain it saves extraction steam, colder it costs a little. A heater that is out of service passes on, unchanged, whatever
 * drain water reaches it. Mass and energy are conserved through every stage: if the water coming in brings more heat than the
 * feedwater takes, the heater draws no steam and its drain leaves that much hotter.
 *
 * <h2>Real, not nominal</h2>
 * Feedwater temperature comes out as the string actually built and supplied. A heater that is out of service (extraction
 * isolated, feedwater bypassed) passes the water through; the heaters after it find colder water and work harder, but a
 * heater's area is fixed (effectiveness about 0.93), so only part of the lost rise is made up. A heater starved of
 * steam ({@code steamSupply} below 1) loses effectiveness in proportion. A shell pressure follows turbine load
 * (extraction pressure is proportional to flow), so a plant at low load has cold feedwater, the same way a real one does.
 *
 * <p>Nothing here decides anything. It reports temperatures and flows for the hardware it was given.
 *
 * <p>Pure Java, no Minecraft imports.
 */
public final class FeedwaterHeaterString {
    private FeedwaterHeaterString() {
    }

    public enum Kind { LP, HP }

    public static final int LP_STAGES = 3;
    public static final int HP_STAGES = 2;
    public static final int STAGES = LP_STAGES + HP_STAGES;

    /** Condensate temperature the design is drawn for, degC (the condensate tank's, 32 degC). */
    public static final double CONDENSATE_DESIGN_C = 32.0;
    public static final double TTD_LP_C = 2.8;
    public static final double TTD_HP_C = 2.2;
    public static final double DCA_LP_C = 5.6;
    public static final double DCA_HP_C = 5.0;
    /** Moisture the extraction steam carries out of the turbine (it is wet steam), mass fraction. */
    public static final double LP_TAP_MOISTURE = 0.05;
    public static final double HP_TAP_MOISTURE = 0.03;
    /** NTU scales with flow to this power: UA goes with flow^0.8, so NTU = UA/(m cp) with flow^-0.2. */
    public static final double FLOW_EXPONENT = 0.2;
    /**
     * A heater's extraction line and shell are sized for its design duty plus a margin: the most it can add to the feedwater is
     * this multiple of the rise it makes at the design duty (scaled for flow). It is what keeps one heater from doing the work
     * of a missing string.
     */
    public static final double MAXIMUM_DUTY_OVER_DESIGN = 1.25;
    /** Flow below this fraction of rated is treated as this fraction (a stopped plant would read 0/0). */
    public static final double MINIMUM_FLOW_FRACTION = 0.05;

    /** {@link Spec#drainTo}: the drain is not piped to a heater, it follows the string order (the next lower heater in service). */
    public static final int DRAIN_BY_ORDER = -1;

    /**
     * One heater as the plant has it. {@code steamSupply} is the share of the steam it asked for that it got, 0..1.
     *
     * @param drainsToCondenser      its drain is piped to the condenser
     * @param drainTo                the stage its drain is piped to, or {@link #DRAIN_BY_ORDER}. Only a lower stage that is built counts
     *                               (water does not run up the pressure gradient); anything else is treated as not piped.
     * @param externalDrainKgPerS    drain water arriving from outside the string (the MSR's drains), kg/s
     * @param externalDrainKJPerKg   its enthalpy, kJ/kg
     * @param cascadeFraction        the share (0..1) of its drain that goes on to {@code drainTo} or the next lower heater; the rest goes
     *                               to the condenser at once (a throttling steam valve in the line). 1 when there is none.
     */
    public record Spec(Kind kind, boolean inService, double steamSupply, boolean drainsToCondenser,
                       int drainTo, double externalDrainKgPerS, double externalDrainKJPerKg, double cascadeFraction) {
        public Spec(Kind kind, boolean inService) {
            this(kind, inService, 1.0, false);
        }

        public Spec(Kind kind, boolean inService, double steamSupply, boolean drainsToCondenser) {
            this(kind, inService, steamSupply, drainsToCondenser, DRAIN_BY_ORDER, 0.0, 0.0);
        }

        public Spec(Kind kind, boolean inService, double steamSupply, boolean drainsToCondenser,
                    int drainTo, double externalDrainKgPerS, double externalDrainKJPerKg) {
            this(kind, inService, steamSupply, drainsToCondenser, drainTo, externalDrainKgPerS, externalDrainKJPerKg, 1.0);
        }

        /** This heater with its drain piped to {@code stage}. */
        public Spec withDrainTo(int stage) {
            return new Spec(kind, inService, steamSupply, drainsToCondenser, stage, externalDrainKgPerS, externalDrainKJPerKg, cascadeFraction);
        }

        /** This heater with {@code kgPerS} of drain water at {@code kJPerKg} arriving from outside the string. */
        public Spec withExternalDrain(double kgPerS, double kJPerKg) {
            return new Spec(kind, inService, steamSupply, drainsToCondenser, drainTo, kgPerS, kJPerKg, cascadeFraction);
        }

        /**
         * This heater with only {@code fraction} (0..1) of its drain passing on down the cascade, as a steam valve in its drain line lets it:
         * the rest is not lost, it goes straight to the condenser (with the enthalpy it has), so the heaters below get no heat from it.
         */
        public Spec withCascadeFraction(double fraction) {
            return new Spec(kind, inService, steamSupply, drainsToCondenser, drainTo, externalDrainKgPerS, externalDrainKJPerKg, fraction);
        }
    }

    /** The fixed design of one stage, from the rated string. */
    public record Stage(int index, Kind kind, double designInletC, double designOutletC, double designSatC,
                        double designShellPsia, double ttdC, double dcaC, double designNtu, double tapMoisture) {
    }

    public static Stage stage(int index) {
        if (index < 0 || index >= STAGES) {
            throw new IllegalArgumentException("stage " + index);
        }
        Kind kind = index < LP_STAGES ? Kind.LP : Kind.HP;
        double ttd = kind == Kind.LP ? TTD_LP_C : TTD_HP_C;
        double step = (PhysicalConstants.RATED_FEEDWATER_TEMPERATURE_C - CONDENSATE_DESIGN_C) / STAGES;
        double in = CONDENSATE_DESIGN_C + step * index;
        double out = in + step;
        double sat = out + ttd;
        double effectiveness = (out - in) / (sat - in);
        return new Stage(index, kind, in, out, sat, Saturation.pressurePsiaFromTemperatureCelsius(sat), ttd,
                kind == Kind.LP ? DCA_LP_C : DCA_HP_C, -Math.log(1.0 - effectiveness),
                kind == Kind.LP ? LP_TAP_MOISTURE : HP_TAP_MOISTURE);
    }

    /**
     * One heater's answer. Cold-to-hot order in {@link Result#heaters()}.
     *
     * @param drainC              temperature of the drain leaving, degC (an out-of-service heater: of the water it passes on, 0 when none)
     * @param drainInKgPerS       drain water coming in, from the heaters above and from outside the string together, kg/s
     * @param drainOutKgPerS      drain water leaving: what came in plus the steam condensed, kg/s
     * @param drainInC            temperature the water coming in would have as liquid, degC (0 when none)
     * @param externalDrainKgPerS the part of {@code drainInKgPerS} that came from outside the string, kg/s
     * @param drainToStage        the stage the drain goes to, or -1: the condenser
     */
    public record Heater(int stage, Kind kind, boolean inService, double steamSupply,
                         double inletC, double outletC, double shellPsia, double shellSatC, double ttdC, double dcaC,
                         double drainC, double extractionKgPerS, double idealExtractionKgPerS,
                         double drainInKgPerS, double drainOutKgPerS, boolean drainToCondenser,
                         double tapEnthalpyKJPerKg, double workAdjustmentKJPerKg,
                         double drainInC, double externalDrainKgPerS, int drainToStage) {
    }

    /**
     * @param finalC               feedwater temperature leaving the string, degC
     * @param heaters              the heaters built, coldest first
     * @param extractionKgPerS     steam the string draws from the turbine, kg/s
     * @param condenserDrainKgPerS drain water reaching the condenser, kg/s
     * @param condenserDrainC      its temperature, degC (0 when none)
     * @param externalDrainKgPerS  drain water that came into the string from outside (the MSR), kg/s
     * @param condenserDrainKJPerKg enthalpy of the drain water reaching the condenser, kJ/kg (0 when none)
     */
    public record Result(double finalC, List<Heater> heaters, double extractionKgPerS,
                         double condenserDrainKgPerS, double condenserDrainC,
                         double externalDrainKgPerS, double condenserDrainKJPerKg) {
    }

    /**
     * Arrange built heaters into stage slots: the LP heaters (coldest first) fill the hottest LP slots, the HP heaters the hottest
     * HP slots, and a heater beyond the stages the string has is left out.
     */
    public static Spec[] slots(List<Spec> lpColdToHot, List<Spec> hpColdToHot) {
        Spec[] slots = new Spec[STAGES];
        fill(slots, lpColdToHot, LP_STAGES, 0);
        fill(slots, hpColdToHot, HP_STAGES, LP_STAGES);
        return slots;
    }

    private static void fill(Spec[] slots, List<Spec> built, int capacity, int offset) {
        Kind kind = offset == 0 ? Kind.LP : Kind.HP;
        for (int i = 0; i < built.size(); i++) {
            int slot = slotOf(kind, i, built.size());
            if (slot >= 0) {
                slots[slot] = built.get(i);
            }
        }
    }

    /**
     * The stage slot of the {@code index}th (coldest first) of {@code built} heaters of a kind: the hottest {@code capacity} of them take the
     * top slots of the kind, and a heater beyond the stages the string has gets -1.
     */
    public static int slotOf(Kind kind, int index, int built) {
        int capacity = kind == Kind.LP ? LP_STAGES : HP_STAGES;
        int offset = kind == Kind.LP ? 0 : LP_STAGES;
        int n = Math.min(capacity, built);
        int first = built - n;
        return index < first ? -1 : offset + capacity - n + (index - first);
    }

    /**
     * @param condensateC temperature of the water entering the coldest heater, degC
     * @param flowKgPerS  feedwater flow, kg/s
     * @param load        turbine steam flow as a fraction of rated; shell pressure follows it
     * @param slots       the {@value #STAGES} stage slots, coldest first, null where nothing is built
     */
    public static Result solve(double condensateC, double flowKgPerS, double load, Spec[] slots) {
        double inlet = Double.isFinite(condensateC) ? condensateC : CONDENSATE_DESIGN_C;
        double rated = FeedwaterDesign.RATED_FEEDWATER_FLOW_KG_PER_S;
        double flow = Math.max(MINIMUM_FLOW_FRACTION * rated, Double.isFinite(flowKgPerS) ? flowKgPerS : 0.0);
        double lo = Double.isFinite(load) ? Math.min(1.2, Math.max(0.0, load)) : 0.0;
        double ntuScale = Math.pow(rated / flow, FLOW_EXPONENT);

        Pass ideal = pass(inlet, flow, lo, ntuScale, slots, true);
        Pass actual = pass(inlet, flow, lo, ntuScale, slots, false);

        List<Heater> heaters = new ArrayList<>();
        double totalExtraction = 0.0;
        double totalExternal = 0.0;
        for (int i = 0; i < STAGES; i++) {
            if (slots[i] == null) {
                continue;
            }
            Spec s = slots[i];
            Stage st = stage(i);
            boolean active = s.inService() && actual.duty[i];
            double ttd = active || s.inService() ? Math.max(0.0, actual.sat[i] - actual.out[i]) : 0.0;
            double dca = s.inService() ? actual.drainC[i] - actual.in[i] : 0.0;
            heaters.add(new Heater(i, st.kind(), s.inService(), clamp01(s.steamSupply()),
                    actual.in[i], actual.out[i], actual.shellPsia[i], actual.sat[i], ttd, dca,
                    s.inService() || actual.drainOut[i] > 0.0 ? actual.drainC[i] : 0.0, actual.ext[i], ideal.ext[i], actual.drainIn[i],
                    actual.drainOut[i], s.inService() && actual.toCondenser[i], actual.hExt[i],
                    ExtractionSteam.workAdjustmentKJPerKg(actual.shellPsia[i]),
                    actual.drainInC[i], actual.external[i], actual.drainTo[i]));
            totalExtraction += actual.ext[i];
            totalExternal += actual.external[i];
        }
        return new Result(actual.finalC, List.copyOf(heaters), totalExtraction, actual.condenserKg, actual.condenserC,
                totalExternal, actual.condenserKg > 0.0 ? actual.condenserKJ / actual.condenserKg : 0.0);
    }

    /**
     * Temperature of liquid water of this enthalpy, degC: the inverse of {@link Saturation#subcooledLiquidEnthalpyKJPerKg}. Water hotter
     * than a shell's saturation flashes there; this is the temperature it would have as liquid, which is what a readout of "how hot is
     * the drain coming in" wants.
     */
    public static double liquidTemperatureC(double enthalpyKJPerKg) {
        if (!(enthalpyKJPerKg > 0.0)) {
            return 0.0;
        }
        double lo = 0.0;
        double hi = 374.0;
        for (int i = 0; i < 60; i++) {
            double mid = 0.5 * (lo + hi);
            if (Saturation.subcooledLiquidEnthalpyKJPerKg(mid) < enthalpyKJPerKg) {
                lo = mid;
            } else {
                hi = mid;
            }
        }
        return 0.5 * (lo + hi);
    }

    /**
     * Where the drain of stage {@code i} goes: the condenser (-1) if it is piped there; the lower stage it is piped to, in service or
     * not (an out-of-service heater passes it on); otherwise the next lower heater in service; the condenser when there is none.
     */
    public static int drainDestination(Spec[] slots, int i) {
        Spec s = slots[i];
        if (s.drainsToCondenser()) {
            return -1;
        }
        int piped = s.drainTo();
        if (piped >= 0 && piped < i && slots[piped] != null) {
            return piped;
        }
        for (int j = i - 1; j >= 0; j--) {
            if (slots[j] != null && slots[j].inService()) {
                return j;
            }
        }
        return -1;
    }

    private static double clamp01(double v) {
        return Double.isFinite(v) ? Math.min(1.0, Math.max(0.0, v)) : 0.0;
    }

    private static final class Pass {
        final double[] in = new double[STAGES], out = new double[STAGES], sat = new double[STAGES],
                shellPsia = new double[STAGES], drainC = new double[STAGES], ext = new double[STAGES],
                drainIn = new double[STAGES], drainOut = new double[STAGES], hExt = new double[STAGES],
                drainInC = new double[STAGES], external = new double[STAGES];
        final boolean[] duty = new boolean[STAGES], toCondenser = new boolean[STAGES];
        final int[] drainTo = new int[STAGES];
        double finalC, condenserKg, condenserC, condenserKJ;
    }

    private static Pass pass(double inlet, double flow, double load, double ntuScale, Spec[] slots, boolean ideal) {
        double rated = FeedwaterDesign.RATED_FEEDWATER_FLOW_KG_PER_S;
        Pass p = new Pass();
        double t = inlet;
        // Feedwater runs cold to hot.
        for (int i = 0; i < STAGES; i++) {
            Stage st = stage(i);
            p.in[i] = t;
            p.shellPsia[i] = Math.max(Saturation.MINIMUM_PRESSURE_PSIA, st.designShellPsia() * load);
            p.sat[i] = Saturation.temperatureCelsiusFromPsia(p.shellPsia[i]);
            Spec s = slots[i];
            if (s != null && s.inService() && p.sat[i] > t + 0.01) {
                double effectiveness = 1.0 - Math.exp(-st.designNtu() * ntuScale);
                if (!ideal) {
                    effectiveness *= clamp01(s.steamSupply());
                }
                double designRise = st.designOutletC() - st.designInletC();
                double limit = MAXIMUM_DUTY_OVER_DESIGN * designRise * Math.min(20.0, rated / flow);
                t = t + Math.min(limit, effectiveness * (p.sat[i] - t));
                p.duty[i] = effectiveness > 0.0;
            }
            p.out[i] = t;
            p.drainC[i] = Math.min(p.sat[i], p.in[i] + st.dcaC());
        }
        p.finalC = t;

        // Drains run hot to cold; steam follows from the energy balance, heater by heater. A drain only ever goes to a lower stage, so
        // by the time a stage is reached everything that drains into it is known.
        double[] cascadeKg = new double[STAGES];
        double[] cascadeKJ = new double[STAGES];
        for (int i = STAGES - 1; i >= 0; i--) {
            Spec s = slots[i];
            if (s == null) {
                continue;
            }
            double externalKg = Double.isFinite(s.externalDrainKgPerS()) && Double.isFinite(s.externalDrainKJPerKg())
                    ? Math.max(0.0, s.externalDrainKgPerS()) : 0.0;
            double externalKJ = externalKg > 0.0 ? externalKg * Math.max(0.0, s.externalDrainKJPerKg()) : 0.0;
            double inKg = cascadeKg[i] + externalKg;
            double inKJ = cascadeKJ[i] + externalKJ;
            p.external[i] = externalKg;
            p.drainIn[i] = inKg;
            p.drainInC[i] = inKg > 0.0 ? liquidTemperatureC(inKJ / inKg) : 0.0;
            int to = drainDestination(slots, i);
            p.drainTo[i] = to;
            double outKg;
            double outH;
            double outC;
            if (!s.inService()) {
                // Out of service: no steam, no heat taken; the water that reaches it goes on as it came.
                if (!(inKg > 0.0)) {
                    continue;
                }
                outKg = inKg;
                outH = inKJ / inKg;
                outC = p.drainInC[i];
                p.drainC[i] = outC;
            } else {
                Stage st = stage(i);
                double hIn = Saturation.subcooledLiquidEnthalpyKJPerKg(p.in[i]);
                double hOut = Saturation.subcooledLiquidEnthalpyKJPerKg(p.out[i]);
                double hDrain = Saturation.subcooledLiquidEnthalpyKJPerKg(p.drainC[i]);
                double hTap = Saturation.vapourEnthalpyKJPerKg(p.shellPsia[i])
                        - st.tapMoisture() * Saturation.latentHeatKJPerKg(p.shellPsia[i]);
                p.hExt[i] = hTap;
                double duty = flow * (hOut - hIn);
                // Heat the water coming in gives up (or, colder than this heater's drain, takes) on its way to the drain temperature.
                double brought = inKg > 0.0 ? inKJ - inKg * hDrain : 0.0;
                double steam = (duty - brought) / Math.max(1.0, hTap - hDrain);
                outH = hDrain;
                if (steam < 0.0) {
                    // More heat came in with the drains than the feedwater takes: no steam is drawn and the drain leaves hotter.
                    steam = 0.0;
                    outH = (inKJ - duty) / inKg;
                    p.drainC[i] = liquidTemperatureC(outH);
                }
                p.ext[i] = steam;
                outKg = steam + inKg;
                outC = p.drainC[i];
            }
            p.drainOut[i] = outKg;
            // A throttled line passes its fraction down the cascade; what it holds back goes to the condenser, mass and heat kept.
            double passed = to < 0 ? 0.0 : outKg * clamp01(s.cascadeFraction());
            double toCondenserKg = outKg - passed;
            if (to < 0) {
                p.toCondenser[i] = true;
            }
            if (toCondenserKg > 0.0) {
                p.condenserKg += toCondenserKg;
                p.condenserKJ += toCondenserKg * outH;
                p.condenserC = p.condenserKg > 0.0
                        ? (p.condenserC * (p.condenserKg - toCondenserKg) + outC * toCondenserKg) / p.condenserKg : 0.0;
            }
            if (passed > 0.0) {
                cascadeKg[to] += passed;
                cascadeKJ[to] += passed * outH;
            }
        }
        return p;
    }
}
