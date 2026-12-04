package dev.bwr.core.feedwater;

import dev.bwr.core.turbine.PowerTurbine;

/**
 * Steam the turbine gives up to the feedwater heaters and the moisture separator reheater, and what it costs the shaft.
 *
 * <h2>Why extraction is not free</h2>
 * A kilogram taken from the turbine at a tap does the work the turbine did upstream of the tap and none of the work it would
 * still have done downstream: it goes to a heater, gives up its latent heat to the feedwater and drains away as water. The work
 * left downstream of a tap is the whole LP work for a tap at or above the HP exhaust, plus the part of the HP work still to
 * come for a tap inside the HP. The model's turbine does the HP expansion in one step and holds the exhaust in a buffer, so
 * steam drawn from that buffer has already been credited its full HP work and has lost exactly the LP work. The
 * {@link #workAdjustmentKJPerKg} is the difference between that bookkeeping and what the tap really costs: a debit for a tap
 * inside the HP (the steam would have done more work), a credit for a tap low in the LP (the steam had nearly finished its
 * work, and the bookkeeping would otherwise charge it a full LP expansion).
 *
 * <p>The expansion law is the one {@link PowerTurbine#specificWork} uses: work proportional to the logarithm of the
 * pressure ratio, HP 280 kJ/kg between throttle and the HP exhaust, LP 570 kJ/kg between the HP exhaust and the condenser.
 *
 * <p>Pure Java, no Minecraft imports.
 */
public final class ExtractionSteam {
    private ExtractionSteam() {
    }

    /** Throttle pressure the work law is referenced to, psia (the rated dome pressure, as {@link PowerTurbine} uses). */
    public static final double THROTTLE_PSIA = 1015.0;
    /** HP work between throttle and HP exhaust, kJ/kg ({@link PowerTurbine}'s nominal). */
    public static final double HP_WORK_KJ_PER_KG = 280.0;
    /** LP work between HP exhaust and condenser, kJ/kg ({@link PowerTurbine}'s nominal). */
    public static final double LP_WORK_KJ_PER_KG = 570.0;
    /** HP exhaust pressure at rated throttle, psia. */
    public static final double HP_EXHAUST_PSIA = PowerTurbine.outletPressure(PowerTurbine.Stage.HP, THROTTLE_PSIA);
    /** The condenser pressure the LP work is referenced to, psia. */
    public static final double CONDENSER_PSIA = PowerTurbine.outletPressure(PowerTurbine.Stage.LP, 145.0);

    /** Shaft work, kJ per kg, that steam drawn at {@code tapPsia} would still have done between the tap and the condenser. */
    public static double remainingWorkKJPerKg(double tapPsia) {
        if (!Double.isFinite(tapPsia) || tapPsia <= CONDENSER_PSIA) {
            return 0.0;
        }
        if (tapPsia >= HP_EXHAUST_PSIA) {
            double hpShare = Math.min(1.0, Math.log(tapPsia / HP_EXHAUST_PSIA)
                    / Math.log(THROTTLE_PSIA / HP_EXHAUST_PSIA));
            return HP_WORK_KJ_PER_KG * hpShare + LP_WORK_KJ_PER_KG;
        }
        return LP_WORK_KJ_PER_KG * Math.log(tapPsia / CONDENSER_PSIA) / Math.log(HP_EXHAUST_PSIA / CONDENSER_PSIA);
    }

    /**
     * What to add to the train's work for each kg drawn at {@code tapPsia} from the HP exhaust buffer, kJ per kg: positive
     * below the HP exhaust pressure, negative above it. See the class comment.
     */
    public static double workAdjustmentKJPerKg(double tapPsia) {
        return LP_WORK_KJ_PER_KG - remainingWorkKJPerKg(tapPsia);
    }
}
