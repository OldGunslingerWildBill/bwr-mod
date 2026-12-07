package dev.bwr.core.thermal;

/**
 * Heat moved by a counterflow shell-and-tube exchanger, from the water actually flowing through both sides (effectiveness-NTU): no fixed
 * rating, so less water on either side moves less heat, and the cold water can never leave warmer than the hot water came in. Each side's film
 * resistance follows its flow to the 0.8 power, half the design resistance each. Pure Java.
 */
public final class CounterflowHx {
    public static final double CP = 4.184;
    /** One gallon per minute of water, kg/s. */
    public static final double GPM_KG_S = 0.0630902;
    private final double ua0, hot0, cold0;

    /** @param designUa kW/K at the two design flows (kg/s) */
    public CounterflowHx(double designUa, double hotDesignKgS, double coldDesignKgS) {
        ua0 = designUa; hot0 = hotDesignKgS; cold0 = coldDesignKgS;
    }

    public double uaKwPerK(double hotKgS, double coldKgS) {
        if (!(hotKgS > 0) || !(coldKgS > 0)) return 0;
        return ua0 / (0.5 * Math.pow(hot0 / hotKgS, .8) + 0.5 * Math.pow(cold0 / coldKgS, .8));
    }

    /** Heat moved per K of inlet difference at these flows, kW/K (the "K value" of containment analyses). */
    public double kKwPerK(double hotKgS, double coldKgS) {
        if (!(hotKgS > 0) || !(coldKgS > 0)) return 0;
        double ch = hotKgS * CP, cc = coldKgS * CP, cmin = Math.min(ch, cc), cr = cmin / Math.max(ch, cc);
        double ntu = uaKwPerK(hotKgS, coldKgS) / cmin, e;
        if (Math.abs(1 - cr) < 1e-9) e = ntu / (1 + ntu);
        else { double x = Math.exp(-ntu * (1 - cr)); e = (1 - x) / (1 - cr * x); }
        return e * cmin;
    }

    /** Heat moved, MW. Zero with no flow on a side or no temperature difference. */
    public double dutyMW(double hotC, double coldC, double hotKgS, double coldKgS) {
        return hotC > coldC ? kKwPerK(hotKgS, coldKgS) * (hotC - coldC) / 1000.0 : 0.0;
    }
}
