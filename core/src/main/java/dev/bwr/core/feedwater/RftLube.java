package dev.bwr.core.feedwater;

import dev.bwr.core.turbine.ShaftDynamics;
import dev.bwr.core.turbine.TurbineAux;

/**
 * The lube oil of a reactor feed pump turbine (TURBINE-DRIVEN-PUMPS.md, "Lube oil"): an AC auxiliary oil pump that draws from the main
 * turbine's oil tank, the turbine's own shaft-driven oil pump, and the bearings they feed. Pure functions of numbers; the bearing laws
 * are the main turbine's ({@link TurbineAux}: oil film, bearing temperature, babbitt damage), applied to the feed pump turbine's speed
 * as a fraction of its rated speed. Game calibration, not a manufacturer's curves.
 *
 * <p>Nothing here decides anything: the auxiliary pump runs while the player has it switched on, the shaft-driven pump delivers what the
 * shaft's speed gives, and the changeover from one to the other is the player stopping the auxiliary pump.
 */
public final class RftLube {
    private RftLube() {}

    /** The auxiliary oil pump's delivery, as a fraction of the flow the bearings need at rated speed: all of it (it carries a start alone). */
    public static final double AUX_PUMP_FLOW = 1.0;
    /** The auxiliary oil pump's motor, W. */
    public static final double AUX_PUMP_W = 15_000;
    /** The shaft-driven pump reaches its full delivery at this fraction of rated speed, as the main turbine's does. */
    public static final double SHAFT_PUMP_FULL_SPEED = TurbineAux.SHAFT_PUMP_FULL_SPEED;
    /** The shaft-driven pump counts as carrying the bearings ("running") from this delivery up. */
    public static final double SHAFT_PUMP_RUNNING_FLOW = 0.05;
    /** Bearing damage at which the journals have wiped and the shaft seizes (1 = 100 %). */
    public static final double SEIZED = 1.0;

    private static double unit(double x) { return Double.isFinite(x) ? Math.max(0, Math.min(1, x)) : 0; }

    /** The speed the main turbine's bearing laws are asked about: the feed pump turbine's speed fraction of the main shaft's rated speed. */
    public static double equivalentRpm(double speedFraction) {
        return unit(speedFraction) * ShaftDynamics.RATED_RPM;
    }

    /** The shaft-driven oil pump's delivery: none at standstill, rising with the square of speed, full from 90 % of rated speed. */
    public static double shaftPumpFlow(double speedFraction) {
        double s = unit(speedFraction) / SHAFT_PUMP_FULL_SPEED;
        return Math.min(1, s * s);
    }

    /**
     * The oil reaching the bearings, as a fraction of their rated need: the auxiliary pump while it runs plus the shaft-driven pump, both
     * through the same supply line and from the same tank ({@code suction}, 0 to 1: {@link TurbineAux#suction} of the tank's level, 0 when
     * the line is cut or a valve in it is shut), and nothing when the oil has no way back to the tank.
     */
    public static double flow(boolean auxRunning, double speedFraction, double suction, boolean returns) {
        if (!returns) return 0;
        return ((auxRunning ? AUX_PUMP_FLOW : 0) + shaftPumpFlow(speedFraction)) * unit(suction);
    }

    public static double psig(double flow) { return TurbineAux.oilPsig(flow); }

    public static double film(double flow, double speedFraction) { return TurbineAux.film(flow, equivalentRpm(speedFraction)); }

    /** One step of the bearing metal temperature, C. */
    public static double bearingStepC(double bearingC, double film, double oilC, double speedFraction, double dt) {
        return TurbineAux.bearingStepC(bearingC, TurbineAux.bearingTargetC(film, oilC, equivalentRpm(speedFraction)), dt);
    }

    /** Damage the bearings add in dt seconds at this metal temperature (the main turbine's law: nothing under 115 C). */
    public static double damage(double bearingC, double dt) { return TurbineAux.bearingDamage(bearingC, dt); }

    /** The lowest speed fraction at which the shaft-driven pump alone gives a full oil film. */
    public static double shaftPumpAloneSpeed() {
        double lo = 0, hi = 1;
        for (int i = 0; i < 50; i++) {
            double mid = (lo + hi) / 2;
            if (film(shaftPumpFlow(mid), mid) >= 1) hi = mid; else lo = mid;
        }
        return hi;
    }
}
