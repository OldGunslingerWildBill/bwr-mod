package dev.bwr.mod.radwaste;

import dev.bwr.core.radwaste.ResinBed;
import dev.bwr.core.radwaste.WasteNuclides;
import dev.bwr.core.radwaste.WastePackage;
import dev.bwr.mod.fuel.BwrDataComponents;
import dev.bwr.mod.registry.BwrBlockEntities;
import dev.bwr.mod.registry.BwrItems;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * The radwaste filter/demineralizer skid. When the player starts it, it draws from the collector tank on its feed flange (20 kg/s, 20 kW),
 * passes the water through a prefilter cartridge and a bed of ion exchange resin, and puts the cleaned water into the sample tank on its clean
 * flange. What it takes out stays on the media. SLUICE sends the whole resin bed down the resin flange to the spent resin tank; the used
 * cartridge comes out as a spent cartridge item (dry active waste). It never starts, stops or changes media by itself.
 */
public class FilterSkidBlockEntity extends RadwasteBlockEntity {
    private final ResinBed bed = new ResinBed();
    private boolean running;
    private String status = "Stopped";
    private double flowKgPerS, dropFactor;
    private CollectorTankBlockEntity collector;
    private SampleTankBlockEntity sample;
    private long treatedKg;

    public FilterSkidBlockEntity(BlockPos p, BlockState s) { super(BwrBlockEntities.RW_SKID.get(), p, s, ResinBed.POWER_W); }

    public ResinBed bed() { return bed; }
    public boolean running() { return running; }
    public double flowKgPerS() { return running ? flowKgPerS : 0; }
    public String statusText() { return status; }
    public long treatedKg() { return treatedKg; }
    @Override public boolean ticks() { return running; }

    public void setRunning(boolean on) { running = on; if (!on) { flowKgPerS = 0; status = "Stopped"; } setChanged(); }

    private void resolve() {
        collector = RadwasteLines.reach(this, "INLET", CollectorTankBlockEntity.class, "OUTLET");
        sample = RadwasteLines.reach(this, "OUTLET", SampleTankBlockEntity.class, "INLET");
    }

    @Override public void serverTick(Level l) {
        tickCounter++;
        if (!running) return;
        if (collector == null || sample == null || collector.isRemoved() || sample.isRemoved() || tickCounter % 20 == 0) resolve();
        if (collector == null) { status = "No line from a collector tank"; flowKgPerS = 0; return; }
        if (sample == null) { status = "No line to a sample tank"; flowKgPerS = 0; return; }
        double frac = drawPower(ResinBed.POWER_W);
        if (frac <= 0) { status = "No power"; flowKgPerS = 0; return; }
        step(ResinBed.FLOW_KG_PER_S * 0.05 * frac);
    }

    /** Treats up to {@code kg} of water now (the tick's work, and the tests' hook). Returns the kg treated. */
    public double step(double wantKg) {
        if (collector == null || sample == null) resolve();
        if (collector == null || sample == null) return 0;
        long t = now();
        catchUp(t); collector.catchUp(t); sample.catchUp(t);
        double kg = Math.min(wantKg, Math.min(collector.tank().kg(), sample.tank().room()));
        if (kg <= 1e-9) { status = collector.tank().kg() <= 1e-9 ? "Collector tank empty" : "Sample tank full"; flowKgPerS = 0; return 0; }
        var r = bed.process(collector.tank().draw(kg));
        sample.accept(r.out());
        collector.setChanged();
        flowKgPerS = kg / 0.05;
        treatedKg += (long) Math.round(kg);
        status = bed.charges() == 0 ? "Running with no resin: nothing is removed" : bed.exhaustion() >= 1 ? "Resin exhausted: it removes nothing" : "Filtering";
        setChanged();
        return kg;
    }

    /** Sends the resin bed to the spent resin tank on the resin line. Returns false with a reason in {@link #statusText()}. */
    public boolean sluice(Player who) {
        var tankBe = RadwasteLines.reach(this, "RESIN_OUT", SpentResinTankBlockEntity.class, "RESIN_IN");
        if (tankBe == null) { if (who != null) say(who, "No resin line to a spent resin tank"); return false; }
        if (bed.charges() == 0) { if (who != null) say(who, "There is no resin in the bed"); return false; }
        catchUp(now());
        if (tankBe.room() < bed.litres()) { if (who != null) say(who, "The spent resin tank has no room for the whole bed"); return false; }
        var s = bed.sluice();
        tankBe.acceptResin(s.litres(), s.bank());
        setChanged();
        if (who != null) say(who, "Resin sluiced to the spent resin tank");
        return true;
    }

    /** Takes the used prefilter cartridge out as an item (null when none is fitted). */
    public ItemStack removeCartridge() {
        catchUp(now());
        var b = bed.removeCartridge();
        if (b == null) return ItemStack.EMPTY;
        var p = new WastePackage();
        p.packs = 1; p.litres = 5; p.stampTick = now(); p.fillTick = now();
        p.bank.add(b);
        ItemStack out = new ItemStack(BwrItems.RADWASTE_PREFILTER_CARTRIDGE.get());
        out.set(BwrDataComponents.WASTE_LOAD.get(), WasteLoadData.of(p));
        setChanged();
        return out;
    }

    /** The resin bed (fresh charges, or spent elements carrying the bed's activity) and the prefilter cartridge. */
    @Override public List<ItemStack> removalDrops() {
        List<ItemStack> out = new java.util.ArrayList<>();
        catchUp(now());
        if (bed.charges() > 0) {
            var s = bed.sluice();
            double bq = s.bank().totalBq();
            if (bq > 0 || s.ionG() > 0) {
                int n = Math.max(1, (int) Math.round(s.litres() / SpentResinTankBlockEntity.LITRES_PER_ELEMENT));
                out.add(dev.bwr.mod.rwcu.SpentResinItem.make(bq / n, s.ionG() / n, 0, n));
            } else {
                out.add(new ItemStack(BwrItems.ION_EXCHANGE_RESIN.get(), (int) Math.round(s.litres() / ResinBed.LITERS_PER_CHARGE)));
            }
        }
        ItemStack cartridge = removeCartridge();
        if (!cartridge.isEmpty()) out.add(cartridge);
        return out;
    }

    @Override public boolean useItem(Player player, ItemStack held, InteractionHand hand) {
        if (level == null || level.isClientSide()) return held.is(BwrItems.ION_EXCHANGE_RESIN.get()) || held.is(BwrItems.RADWASTE_PREFILTER_CARTRIDGE.get());
        if (held.is(BwrItems.ION_EXCHANGE_RESIN.get())) {
            int added = 0;
            while (held.getCount() > added && bed.addCharge()) added++;
            if (!player.getAbilities().instabuild) held.shrink(added);
            setChanged();
            say(player, added > 0 ? "Resin charged: " + bed.charges() + " of " + ResinBed.MAX_CHARGES : "The bed is full");
            return true;
        }
        if (held.is(BwrItems.RADWASTE_PREFILTER_CARTRIDGE.get())) {
            if (PrefilterCartridgeItem.used(held)) { say(player, "That cartridge is used"); return true; }
            if (bed.cartridge()) { say(player, "A cartridge is already fitted: remove it first"); return true; }
            bed.fitCartridge();
            if (!player.getAbilities().instabuild) held.shrink(1);
            setChanged();
            say(player, "Prefilter cartridge fitted");
            return true;
        }
        return false;
    }

    /** The resin fill hopper on top: fresh Ion Exchange Resin Charges go in, up to eight in the bed. */
    public net.neoforged.neoforge.items.IItemHandler resinHatch() {
        return new net.neoforged.neoforge.items.IItemHandler() {
            @Override public int getSlots() { return 1; }
            @Override public ItemStack getStackInSlot(int slot) { return ItemStack.EMPTY; }
            @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
                if (!stack.is(BwrItems.ION_EXCHANGE_RESIN.get())) return stack;
                int n = Math.min(stack.getCount(), ResinBed.MAX_CHARGES - bed.charges());
                if (n <= 0) return stack;
                if (!simulate) { for (int i = 0; i < n; i++) bed.addCharge(); setChanged(); }
                return n >= stack.getCount() ? ItemStack.EMPTY : stack.copyWithCount(stack.getCount() - n);
            }
            @Override public ItemStack extractItem(int slot, int amount, boolean simulate) { return ItemStack.EMPTY; }
            @Override public int getSlotLimit(int slot) { return 16; }
            @Override public boolean isItemValid(int slot, ItemStack stack) { return stack.is(BwrItems.ION_EXCHANGE_RESIN.get()); }
        };
    }

    @Override public List<Button> buttons() {
        return List.of(new Button(running ? "Stop" : "Start", "Start or stop the skid. 20 kg/s, 20 kW (FE on any block). It draws from the collector tank and fills the sample tank; nothing starts it for you.", running),
                new Button("Sluice resin", "Send the whole resin bed down the resin flange to a spent resin tank. Empties the bed.", false),
                new Button("Remove cartridge", "Take the prefilter cartridge out as a spent cartridge item (dry active waste).", false));
    }

    @Override public void command(int i, ServerPlayer p) {
        if (i == 0) setRunning(!running);
        else if (i == 1) sluice(p);
        else if (i == 2) {
            var out = removeCartridge();
            if (out.isEmpty()) say(p, "No cartridge is fitted"); else { give(p, out); say(p, "Cartridge removed"); }
        }
    }

    @Override protected void decayAll(long ticks) { bed.decay(ticks * WasteNuclides.DECAY_SECONDS_PER_TICK); }
    @Override protected double bankGammaWatts() { return bed.resinBank().gammaWatts() + bed.cartridgeBank().gammaWatts(); }
    @Override protected double shield() { return 0.05; }

    @Override public Readout readout() {
        catchUp(now());
        String head = running ? status : bed.charges() == 0 ? "Stopped: no resin in the bed" : "Stopped";
        int hs = running ? (bed.charges() == 0 || bed.exhaustion() >= 1 ? 2 : 1) : 0;
        return new Readout(head, hs, List.of(
                line("Resin", bed.charges() + " of " + ResinBed.MAX_CHARGES, "charges (" + (int) bed.litres() + " L)", bed.charges() == 0 ? 2 : 0),
                line("Resin used", n(100 * bed.exhaustion(), 1), "%", bed.exhaustion() > 0.8 ? 2 : 0),
                line("Prefilter cartridge", bed.cartridge() ? n(100 * Math.min(1, bed.cartridgeKg() / ResinBed.CARTRIDGE_LIFE_KG), 0) + " % loaded" : "none", "", bed.cartridge() ? 0 : 2),
                line("Water through the skid", n(flowKgPerS(), 1), "kg/s", 0),
                line("Activity on the resin", e(bed.resinBank().totalBq()), "Bq", bed.resinBank().totalBq() > 0 ? 2 : 0),
                line("Activity on the cartridge", e(bed.cartridgeBank().totalBq()), "Bq", 0),
                line("Gamma power", n(bankGammaWatts(), 4), "W", 0)));
    }

    @Override protected void saveState(CompoundTag tag) {
        double[] a = bed.toArray();
        boolean any = false;
        for (double d : a) if (d != 0) any = true;
        if (any) putArray(tag, "Bed", a);
        if (running) tag.putBoolean("Running", true);
        if (treatedKg > 0) tag.putLong("Treated", treatedKg);
    }

    @Override protected void loadState(CompoundTag tag) {
        bed.fromArray(getArray(tag, "Bed"));
        running = tag.getBoolean("Running");
        treatedKg = tag.getLong("Treated");
    }
}
