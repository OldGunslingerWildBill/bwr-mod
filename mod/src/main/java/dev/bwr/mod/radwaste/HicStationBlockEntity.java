package dev.bwr.mod.radwaste;

import dev.bwr.core.radwaste.WasteNuclides;
import dev.bwr.core.radwaste.WastePackage;
import dev.bwr.mod.fuel.BwrDataComponents;
import dev.bwr.mod.registry.BwrBlockEntities;
import dev.bwr.mod.registry.BwrItems;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * The HIC fill and dewatering station. An empty high-integrity container is put in the bay by hand. FILL draws resin slurry from a spent resin
 * tank on the resin flange (20 L/s), DEWATER pumps the free water out through the decant flange into a collector tank (10 kW, 600 s; 1 % of the
 * activity goes with it), TAKE gives the container back as an item carrying its load. Every step is an order.
 */
public class HicStationBlockEntity extends RadwasteBlockEntity {
    public enum Job { IDLE, FILL, DEWATER }

    private boolean present;
    private WastePackage hic = new WastePackage();
    private Job job = Job.IDLE;
    private double progressTicks;
    private String status = "No container";

    public HicStationBlockEntity(BlockPos p, BlockState s) { super(BwrBlockEntities.RW_HIC_STATION.get(), p, s, WastePackage.DEWATER_POWER_W); }

    public boolean present() { return present; }
    public WastePackage hic() { return hic; }
    public Job job() { return job; }
    public String statusText() { return status; }
    public double progressFraction() { return Math.min(1, progressTicks / (WastePackage.DEWATER_SECONDS * 20)); }
    @Override public boolean ticks() { return job != Job.IDLE; }

    /** Puts an empty container in the bay. */
    public boolean load() {
        if (present) return false;
        present = true; hic = new WastePackage(); job = Job.IDLE; progressTicks = 0; status = "Container loaded";
        setChanged();
        sync();
        return true;
    }

    public ItemStack take() {
        if (!present) return ItemStack.EMPTY;
        catchUp(now());
        hic.advance(now());
        ItemStack out = new ItemStack(BwrItems.HIGH_INTEGRITY_CONTAINER.get());
        if (!hic.isEmpty()) out.set(BwrDataComponents.WASTE_LOAD.get(), WasteLoadData.of(hic));
        present = false; hic = new WastePackage(); job = Job.IDLE; progressTicks = 0; status = "No container";
        setChanged();
        sync();
        return out;
    }

    @Override protected void saveSync(CompoundTag tag) { tag.putBoolean("Present", present); }

    @Override public List<ItemStack> removalDrops() { return present ? List.of(take()) : List.of(); }

    private ItemStack preview() {
        if (!present) return ItemStack.EMPTY;
        ItemStack out = new ItemStack(BwrItems.HIGH_INTEGRITY_CONTAINER.get());
        if (!hic.isEmpty()) out.set(BwrDataComponents.WASTE_LOAD.get(), WasteLoadData.of(hic));
        return out;
    }

    /** The bay opening: an empty container goes in, the container in the bay comes out (not while a job runs). */
    public net.neoforged.neoforge.items.IItemHandler hatch() {
        return hatch(s -> s.is(BwrItems.HIGH_INTEGRITY_CONTAINER.get()) && !s.has(BwrDataComponents.WASTE_LOAD.get()) && !present,
                s -> load(), () -> job == Job.IDLE ? preview() : ItemStack.EMPTY, this::take);
    }

    public boolean startFill() {
        if (!present) { status = "Load an empty HIC first"; return false; }
        if (hic.hicRoomLitres() <= 0.01) { status = "The HIC is full"; return false; }
        job = Job.FILL; status = "Filling"; setChanged();
        return true;
    }

    public boolean startDewater() {
        if (!present || hic.litres <= 0) { status = "Nothing to dewater"; return false; }
        if (hic.dewatered) { status = "Already dewatered"; return false; }
        job = Job.DEWATER; status = "Dewatering"; setChanged();
        return true;
    }

    public void stop() { job = Job.IDLE; setChanged(); }

    @Override public void serverTick(Level l) {
        tickCounter++;
        if (job == Job.IDLE) return;
        double frac = drawPower(WastePackage.DEWATER_POWER_W);
        if (frac <= 0) { status = "No power"; return; }
        if (job == Job.FILL) fill(WastePackage.FILL_LITRES_PER_S * 0.05 * frac);
        else stepDewater(frac);
    }

    /** Draws up to {@code litres} of resin from the spent resin tank into the container (the tick's work, and the tests' hook). Returns litres moved. */
    public double fill(double litres) {
        var source = RadwasteLines.reach(this, "SLURRY_IN", SpentResinTankBlockEntity.class, "SLURRY_OUT");
        if (source == null) { status = "No resin line from a spent resin tank"; return 0; }
        long t = now();
        catchUp(t);
        double want = Math.min(litres, hic.hicRoomLitres());
        if (want <= 1e-9) { job = Job.IDLE; status = "The HIC is full"; setChanged(); return 0; }
        var got = source.drawResin(want);
        if (got.litres() <= 1e-9) { job = Job.IDLE; status = "The spent resin tank is empty"; setChanged(); return 0; }
        hic.advance(t);
        hic.bank.add(got.bank());
        hic.litres += got.litres();
        hic.freeWaterKg += got.litres() * WastePackage.WATER_KG_PER_RESIN_LITRE;
        hic.dewatered = false;
        if (hic.fillTick < 0) hic.fillTick = t;
        status = "Filling";
        setChanged();
        return got.litres();
    }

    /** Advances the dewatering by {@code ticks} at power share {@code frac} (the tick's work, and the tests' hook). */
    public void stepDewater(double frac) { stepDewater(1, frac); }

    public void stepDewater(double ticks, double frac) {
        if (job != Job.DEWATER) return;
        progressTicks = Math.min(WastePackage.DEWATER_SECONDS * 20, progressTicks + ticks * frac);
        if (progressTicks < WastePackage.DEWATER_SECONDS * 20) { status = "Dewatering " + (int) (100 * progressFraction()) + " %"; return; }
        var collector = RadwasteLines.reach(this, "DEWATER_OUT", CollectorTankBlockEntity.class, "INLET");
        if (collector == null) { status = "No decant line to a collector tank"; return; }
        long t = now();
        catchUp(t);
        collector.catchUp(t);
        if (collector.tank().room() < hic.freeWaterKg) { status = "The collector tank has no room for the decant water"; return; }
        hic.advance(t);
        var decant = hic.bank.take(WastePackage.DEWATER_ACTIVITY_SHARE);
        collector.accept(hic.freeWaterKg, 0, decant);
        hic.freeWaterKg = 0;
        hic.dewatered = true;
        job = Job.IDLE;
        progressTicks = 0;
        status = "Dewatered";
        setChanged();
    }

    @Override public boolean useItem(Player player, ItemStack held, InteractionHand hand) {
        if (!held.is(BwrItems.HIGH_INTEGRITY_CONTAINER.get())) return false;
        if (level == null || level.isClientSide()) return true;
        if (held.has(BwrDataComponents.WASTE_LOAD.get())) { say(player, "Only an empty HIC goes in the bay"); return true; }
        if (!load()) { say(player, "A container is already in the bay"); return true; }
        if (!player.getAbilities().instabuild) held.shrink(1);
        say(player, "Empty HIC loaded");
        return true;
    }

    @Override public List<Button> buttons() {
        return List.of(new Button(job == Job.FILL ? "Stop fill" : "Fill", "Draw resin slurry from the spent resin tank on the resin flange into the container: 20 L/s, 10 kW (FE on any block).", job == Job.FILL),
                new Button(job == Job.DEWATER ? "Stop dewater" : "Dewater", "Pump the free water out of the container through the decant flange into a collector tank: 600 s at full power. A HIC that has not been dewatered is marked so.", job == Job.DEWATER),
                new Button("Take HIC", "Take the container out as an item carrying its resin, activity and fill day.", false));
    }

    @Override public void command(int i, ServerPlayer p) {
        if (i == 0) { if (job == Job.FILL) stop(); else if (!startFill()) say(p, status); }
        else if (i == 1) { if (job == Job.DEWATER) stop(); else if (!startDewater()) say(p, status); }
        else if (i == 2) { var out = take(); if (out.isEmpty()) say(p, "No container in the bay"); else give(p, out); }
    }

    @Override protected void decayAll(long ticks) { hic.bank.decayTicks(0); if (present) hic.advance(now()); }
    @Override protected double bankGammaWatts() { return present ? hic.bankAt(now()).gammaWatts() : 0; }
    @Override protected double shield() { return WastePackage.HIC_TRANSMISSION * 0.1; }

    @Override public Readout readout() {
        catchUp(now());
        var b = hic.bankAt(now());
        String head = !present ? "No container in the bay" : status;
        return new Readout(head, !present ? 0 : job != Job.IDLE ? 1 : hic.litres > 0 && !hic.dewatered ? 2 : 1, List.of(
                line("Container", present ? "in the bay" : "none", "", 0),
                line("Resin in it", n(hic.litres, 0), "L of " + (int) (WastePackage.HIC_LITRES * WastePackage.HIC_FILL), 0),
                line("Free water", n(hic.freeWaterKg, 0), "kg", hic.freeWaterKg > 0 && job == Job.IDLE ? 2 : 0),
                line("Dewatered", hic.dewatered ? "yes" : job == Job.DEWATER ? n(100 * progressFraction(), 0) + " % done" : "no", "", present && hic.litres > 0 && !hic.dewatered ? 2 : 0),
                line("Activity", e(b.totalBq()), "Bq, " + WasteText.curies(b.totalBq()), b.totalBq() > 0 ? 2 : 0),
                line("Gamma power", n(b.gammaWatts(), 4), "W", 0),
                line("Filled", WasteText.day(hic.fillTick), "", 0)));
    }

    @Override protected void saveState(CompoundTag tag) {
        if (present) {
            tag.putBoolean("Present", true);
            WasteLoadData.CODEC.encodeStart(NbtOps.INSTANCE, WasteLoadData.of(hic)).result().ifPresent(t -> tag.put("Hic", t));
        }
        if (job != Job.IDLE) { tag.putString("Job", job.name()); tag.putDouble("Progress", progressTicks); }
    }

    @Override protected void loadState(CompoundTag tag) {
        present = tag.getBoolean("Present");
        hic = present && tag.contains("Hic") ? WasteLoadData.CODEC.parse(NbtOps.INSTANCE, tag.get("Hic")).result().map(WasteLoadData::toPackage).orElseGet(WastePackage::new) : new WastePackage();
        job = tag.contains("Job") ? Job.valueOf(tag.getString("Job")) : Job.IDLE;
        progressTicks = tag.getDouble("Progress");
    }
}
