package dev.bwr.core.radwaste;

/**
 * The radwaste filter/demineralizer skid's media: a prefilter cartridge (catches particulate) in front of a bed of ion exchange resin charges.
 * What it removes is kept as activity on the cartridge and on the resin. Game-scaled capacities, see the design note. Pure Java.
 */
public final class ResinBed {
    public static final double LITERS_PER_CHARGE = 100;
    public static final int MAX_CHARGES = 8;
    public static final double ION_CAPACITY_G_PER_CHARGE = 400;
    public static final double ION_REMOVAL = 0.99;
    public static final double FADE = 0.20;
    public static final double CARTRIDGE_LIFE_KG = 20_000;
    public static final double CARTRIDGE_CATCH = 0.50;
    public static final double FLOW_KG_PER_S = 20.0;
    public static final double POWER_W = 20_000;

    /** What one step passed on and took out. */
    public record Result(LiquidWaste.Portion out, double removedBq, double ionRemovedG) {}

    private int charges;
    private double ionLoadG;
    private final ActivityBank resin = new ActivityBank();
    private boolean cartridge;
    private double cartridgeKg;
    private final ActivityBank cartridgeBank = new ActivityBank();
    private double lastEfficiency;

    public int charges() { return charges; }
    public double ionLoadG() { return ionLoadG; }
    public double ionCapacityG() { return charges * ION_CAPACITY_G_PER_CHARGE; }
    public double litres() { return charges * LITERS_PER_CHARGE; }
    public ActivityBank resinBank() { return resin; }
    public boolean cartridge() { return cartridge; }
    public double cartridgeKg() { return cartridgeKg; }
    public ActivityBank cartridgeBank() { return cartridgeBank; }
    public double lastEfficiency() { return lastEfficiency; }
    public double exhaustion() { return charges == 0 ? 1 : Math.min(1, ionLoadG / ionCapacityG()); }

    public boolean addCharge() {
        if (charges >= MAX_CHARGES) return false;
        charges++;
        return true;
    }

    public void fitCartridge() { cartridge = true; cartridgeKg = 0; cartridgeBank.clear(); }

    /** Takes the used cartridge out: its activity bank, or null if none was fitted. */
    public ActivityBank removeCartridge() {
        if (!cartridge) return null;
        var b = cartridgeBank.copy();
        cartridge = false; cartridgeKg = 0; cartridgeBank.clear();
        return b;
    }

    /** What a sluice carried away. */
    public record Sluiced(double litres, ActivityBank bank, double ionG) {}

    /** Takes all the resin out (a sluice): litres and activity. */
    public Sluiced sluice() {
        var out = new Sluiced(litres(), resin.copy(), ionLoadG);
        charges = 0; ionLoadG = 0; resin.clear();
        return out;
    }

    /** Water through the skid for one step. */
    public Result process(LiquidWaste.Portion in) {
        lastEfficiency = 0;
        double kg = in.kg();
        var bank = in.bank().copy();
        double before = bank.totalBq();
        if (cartridge && kg > 0) {
            double fade = Math.max(0, 1 - cartridgeKg / CARTRIDGE_LIFE_KG);
            for (int i = 0; i < WasteNuclides.COUNT; i++) {
                double caught = bank.get(i) * WasteNuclides.PARTICULATE[i] * CARTRIDGE_CATCH * fade;
                bank.set(i, bank.get(i) - caught);
                cartridgeBank.set(i, cartridgeBank.get(i) + caught);
            }
            cartridgeKg += kg;
        }
        double ions = in.ionG(), ionRemoved = 0;
        if (charges > 0 && kg > 0) {
            double left = Math.max(0, ionCapacityG() - ionLoadG);
            double f = Math.min(1.0, (left / ionCapacityG()) / FADE);
            lastEfficiency = f;
            ionRemoved = Math.min(left, ions * ION_REMOVAL * f);
            ions -= ionRemoved;
            ionLoadG += ionRemoved;
            for (int i = 0; i < WasteNuclides.COUNT; i++) {
                double got = bank.get(i) * WasteNuclides.RESIN_REMOVAL[i] * f;
                bank.set(i, bank.get(i) - got);
                resin.set(i, resin.get(i) + got);
            }
        }
        return new Result(new LiquidWaste.Portion(kg, ions, bank), before - bank.totalBq(), ionRemoved);
    }

    public void decay(double seconds) { resin.decay(seconds); cartridgeBank.decay(seconds); }

    public double[] toArray() {
        double[] a = new double[5 + 2 * WasteNuclides.COUNT];
        a[0] = charges; a[1] = ionLoadG; a[2] = cartridge ? 1 : 0; a[3] = cartridgeKg; a[4] = 0;
        System.arraycopy(resin.toArray(), 0, a, 5, WasteNuclides.COUNT);
        System.arraycopy(cartridgeBank.toArray(), 0, a, 5 + WasteNuclides.COUNT, WasteNuclides.COUNT);
        return a;
    }

    public void fromArray(double[] a) {
        if (a == null || a.length < 5 + 2 * WasteNuclides.COUNT) return;
        charges = (int) Math.max(0, Math.min(MAX_CHARGES, a[0]));
        ionLoadG = Math.max(0, a[1]); cartridge = a[2] > 0.5; cartridgeKg = Math.max(0, a[3]);
        double[] r = new double[WasteNuclides.COUNT], c = new double[WasteNuclides.COUNT];
        System.arraycopy(a, 5, r, 0, r.length);
        System.arraycopy(a, 5 + r.length, c, 0, c.length);
        resin.fromArray(r); cartridgeBank.fromArray(c);
    }
}
