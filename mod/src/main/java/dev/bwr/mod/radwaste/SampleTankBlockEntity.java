package dev.bwr.mod.radwaste;

import dev.bwr.core.radwaste.ActivityBank;
import dev.bwr.core.radwaste.LiquidWaste;
import dev.bwr.core.radwaste.ReleaseLedger;
import dev.bwr.core.radwaste.WasteNuclides;
import dev.bwr.mod.registry.BwrBlockEntities;
import dev.bwr.mod.water.ThermalWater;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

import java.util.List;

/**
 * The sample (monitor) tank, 25 m3. Cleaned water waits here. The player takes a grab sample (concentration, share of the discharge limit,
 * conductivity; stale once the contents change) and then orders one of two things: RECYCLE pumps it through the recycle flange to a Condensate
 * Storage Tank or condenser, DISCHARGE pumps it to the discharge canal, and every kilogram and becquerel of that is entered on the release
 * ledger (whether or not it was over the limit: the ledger counts, it never stops a discharge). 10 kg/s, 5 kW. Nothing here is automatic.
 */
public class SampleTankBlockEntity extends RadwasteBlockEntity {
    public static final double CAPACITY_KG = 18_000, PUMP_KG_PER_S = 10, PUMP_WATTS = 5_000, RECYCLE_C = 30;
    private final LiquidWaste tank = new LiquidWaste(CAPACITY_KG);
    private final ReleaseLedger ledger = new ReleaseLedger();
    private boolean recycling, discharging;
    private double budget, pendingKg, recycledBq, recycledKg;
    private ActivityBank pending = new ActivityBank();
    private int version, sampleVersion = -1;
    private long sampleTick = -1;
    private double sampleBqPerKg, sampleFraction, sampleConductivity;
    private String status = "";

    public SampleTankBlockEntity(BlockPos p, BlockState s) { super(BwrBlockEntities.RW_SAMPLE.get(), p, s, PUMP_WATTS); }

    public LiquidWaste tank() { return tank; }
    public ReleaseLedger ledger() { return ledger; }
    /** What has gone to the canal since the last ledger entry, read without closing the batch (a panel reading must not change the record). */
    public double pendingBq() { return pending.totalBq(); }
    public double pendingKg() { return pendingKg; }
    public boolean recycling() { return recycling; }
    public boolean discharging() { return discharging; }
    public double recycledBq() { return recycledBq; }
    public double recycledKg() { return recycledKg; }
    @Override public boolean ticks() { return recycling || discharging; }
    public boolean sampled() { return sampleTick >= 0; }
    public boolean sampleStale() { return sampleTick >= 0 && sampleVersion != version; }
    public double sampleBqPerKg() { return sampleBqPerKg; }
    public double sampleFraction() { return sampleFraction; }
    public double sampleConductivity() { return sampleConductivity; }
    public long sampleTick() { return sampleTick; }
    public String statusText() { return status; }

    /** Water arriving from the skid. */
    public double accept(LiquidWaste.Portion p) {
        catchUp(now());
        double took = tank.fill(p.kg(), p.ionG(), p.bank());
        if (took > 0) { version++; setChanged(); }
        return took;
    }

    /** Takes a grab sample: what the tank holds now. */
    public void takeSample() {
        catchUp(now());
        sampleTick = now();
        sampleVersion = version;
        sampleBqPerKg = tank.bqPerKg();
        sampleFraction = tank.limitFraction();
        sampleConductivity = tank.conductivityUsPerCm();
        setChanged();
    }

    public void setRecycling(boolean on) {
        if (on) { flush(); discharging = false; }
        if (recycling && !on) flush();
        recycling = on;
        setChanged();
    }

    public void setDischarging(boolean on) {
        if (on) { flush(); recycling = false; }
        if (discharging && !on) flush();
        discharging = on;
        setChanged();
    }

    /** Enters what has gone out to the canal since the last entry on the ledger. */
    private void flush() {
        if (pendingKg > 0) { ledger.record(pendingKg, pending); pendingKg = 0; pending = new ActivityBank(); }
    }

    public void flushLedger() { flush(); }

    @Override public void serverTick(Level l) {
        tickCounter++;
        if (!recycling && !discharging) return;
        double frac = drawPower(PUMP_WATTS);
        if (frac <= 0) { status = "No power"; return; }
        catchUp(l.getGameTime());
        budget += PUMP_KG_PER_S * 0.05 * frac;
        int whole = (int) Math.floor(budget);
        if (whole >= 1) {
            budget -= whole;
            step(whole);
        }
        if (discharging && tickCounter % 20 == 0) flush();
    }

    /** Pumps {@code kg} out the way the mode says (also the tests' hook). Returns the kg that left. */
    public double step(int kg) {
        if (tank.kg() <= 0) { status = "Tank empty"; return 0; }
        var out = tank.draw(Math.min(kg, tank.kg()));
        version++;
        if (discharging && loopBack() != null) {
            // the discharge flange is piped to a collector tank: another pass, not a release
            var collector = loopBack();
            double took = collector.accept(out.kg(), out.ionG(), out.bank());
            if (took < out.kg()) {
                double back = out.kg() - took;
                var share = out.bank().take(back / out.kg());
                tank.fill(back, out.ionG() * back / out.kg(), share);
            }
            status = "Returning the water to the collector tank";
            setChanged();
            return took;
        }
        if (discharging) {
            pendingKg += out.kg();
            pending.add(out.bank());
            status = "Discharging to the canal";
            setChanged();
            return out.kg();
        }
        var block = (RadwasteBlock) getBlockState().getBlock();
        double accepted = deliver(block, out.kg());
        if (accepted < out.kg()) {
            // what the receiver would not take goes back in the tank, with its share of the activity
            double back = out.kg() - accepted;
            var share = out.bank().take(back / out.kg());
            tank.fill(back, out.ionG() * back / out.kg(), share);
            status = accepted <= 0 ? "No recycle line, or the receiver is full" : "Recycling";
        } else status = "Recycling";
        recycledKg += accepted;
        recycledBq += out.bank().totalBq();
        setChanged();
        return accepted;
    }

    private CollectorTankBlockEntity loop;
    private long loopAt = -1000;

    /** The collector tank the discharge flange is piped to, or null (then a discharge goes to the canal and is counted). */
    private CollectorTankBlockEntity loopBack() {
        long t = now();
        if (t - loopAt >= 20 || t < loopAt || (loop != null && loop.isRemoved())) {
            loop = RadwasteLines.reach(this, "DISCHARGE_OUT", CollectorTankBlockEntity.class, "INLET");
            loopAt = t;
        }
        return loop;
    }

    private double deliver(RadwasteBlock block, double kg) {
        BlockPos at = block.portPos(getBlockPos(), getBlockState(), "RECYCLE_OUT");
        var face = block.portFace(getBlockState(), "RECYCLE_OUT");
        if (at == null || level == null) return 0;
        var graph = dev.bwr.mod.piping.PipeTopology.get(level, at, face, false, false);
        if (graph.truncated()) return 0;
        int amount = (int) Math.floor(kg);
        for (var route : dev.bwr.mod.piping.PipeTopology.routes(level, graph)) {
            var node = route.node();
            if (node.kind() != dev.bwr.mod.piping.PipeTopology.Kind.END || node.state() == null || route.opening() <= 0) continue;
            if (!(node.state().getBlock() instanceof dev.bwr.mod.eccs.CondensateStorageTankBlock || node.state().getBlock() instanceof dev.bwr.mod.condenser.CondenserBlock)) continue;
            if (!dev.bwr.mod.world.LoadedWorld.available(level, node.pos())) continue;
            IFluidHandler sink = level.getCapability(Capabilities.FluidHandler.BLOCK, node.pos(), node.face());
            if (sink == null) continue;
            int filled = sink.fill(ThermalWater.atTemperature(amount, RECYCLE_C), IFluidHandler.FluidAction.EXECUTE);
            if (filled > 0) return filled;
        }
        return 0;
    }

    @Override public List<Button> buttons() {
        return List.of(new Button("Sample", "Take a grab sample of the tank: concentration, share of the discharge limit and conductivity. It goes stale as soon as water is added or taken.", false),
                new Button(recycling ? "Stop recycle" : "Recycle", "Pump the tank through the recycle flange to a Condensate Storage Tank or the condenser. 10 kg/s, 5 kW. The residual activity is only tallied: the condensate system keeps none.", recycling),
                new Button(discharging ? "Stop discharge" : "Discharge", "Pump the tank to the discharge canal, off site. Everything that goes is counted on the release ledger, over the limit or not. Nothing stops it.", discharging));
    }

    @Override public void command(int i, ServerPlayer p) {
        if (i == 0) { takeSample(); say(p, "Sample taken"); }
        else if (i == 1) setRecycling(!recycling);
        else if (i == 2) setDischarging(!discharging);
    }

    @Override protected void decayAll(long ticks) {
        tank.decay(ticks * WasteNuclides.DECAY_SECONDS_PER_TICK);
        pending.decay(ticks * WasteNuclides.DECAY_SECONDS_PER_TICK);
    }
    @Override protected double bankGammaWatts() { return tank.bank().gammaWatts(); }
    @Override protected double shield() { return 0.30; }

    @Override public Readout readout() {
        catchUp(now());
        flush();
        String head = discharging ? "Discharging to the canal" : recycling ? "Recycling to condensate" : tank.kg() <= 0 ? "Empty" : sampled() ? (sampleStale() ? "Sample is stale: contents changed" : "Sampled") : "Not sampled";
        int hs = discharging ? 2 : sampleStale() || (!sampled() && tank.kg() > 0) ? 2 : 1;
        double fraction = sampleFraction;
        return new Readout(head, hs, List.of(
                line("Water held", n(tank.kg(), 0), "kg of " + (int) CAPACITY_KG, 0),
                line("Last sample", !sampled() ? "none" : WasteText.day(sampleTick), "", sampleStale() ? 2 : 0),
                line("Sample concentration", !sampled() ? "-" : e(sampleBqPerKg), "Bq/kg", 0),
                line("Sample against the limit", !sampled() ? "-" : n(fraction, 2), "x limit", fraction > 1 ? 3 : 0),
                line("Sample conductivity", !sampled() ? "-" : n(sampleConductivity, 2), "uS/cm", 0),
                line("Released off site", e(ledger.totalBq()), "Bq in " + n(ledger.totalKg(), 0) + " kg", ledger.totalBq() > 0 ? 2 : 0),
                line("Batches over the limit", ledger.overLimitBatches() + " of " + ledger.batches(), e(ledger.overLimitBq()) + " Bq", ledger.overLimitBatches() > 0 ? 3 : 0)));
    }

    @Override protected void saveState(CompoundTag tag) {
        flush(); // what has gone out and is not yet entered is entered now: a save must not drop up to a second of discharge from the ledger
        if (tank.kg() > 0 || !tank.bank().isEmpty()) {
            double[] a = new double[2 + WasteNuclides.COUNT];
            a[0] = tank.kg(); a[1] = tank.ionG();
            System.arraycopy(tank.bank().toArray(), 0, a, 2, WasteNuclides.COUNT);
            putArray(tag, "Tank", a);
        }
        if (ledger.any()) putArray(tag, "Ledger", ledger.toArray());
        if (recycledBq > 0 || recycledKg > 0) putArray(tag, "Recycled", new double[]{recycledBq, recycledKg});
        if (sampleTick >= 0) {
            tag.putLong("SampleTick", sampleTick);
            tag.putInt("SampleVersion", sampleVersion);
            putArray(tag, "Sample", new double[]{sampleBqPerKg, sampleFraction, sampleConductivity});
        }
        if (version != 0) tag.putInt("Version", version);
        if (recycling) tag.putBoolean("Recycling", true);
        if (discharging) tag.putBoolean("Discharging", true);
    }

    @Override protected void loadState(CompoundTag tag) {
        double[] a = getArray(tag, "Tank");
        if (a.length >= 2 + WasteNuclides.COUNT) tank.set(a[0], a[1], java.util.Arrays.copyOfRange(a, 2, a.length)); else tank.set(0, 0, null);
        ledger.fromArray(getArray(tag, "Ledger"));
        double[] r = getArray(tag, "Recycled");
        recycledBq = r.length >= 2 ? r[0] : 0; recycledKg = r.length >= 2 ? r[1] : 0;
        version = tag.getInt("Version");
        sampleTick = tag.contains("SampleTick") ? tag.getLong("SampleTick") : -1;
        sampleVersion = tag.contains("SampleVersion") ? tag.getInt("SampleVersion") : -1;
        double[] s = getArray(tag, "Sample");
        if (s.length >= 3) { sampleBqPerKg = s[0]; sampleFraction = s[1]; sampleConductivity = s[2]; }
        recycling = tag.getBoolean("Recycling");
        discharging = tag.getBoolean("Discharging");
    }
}
