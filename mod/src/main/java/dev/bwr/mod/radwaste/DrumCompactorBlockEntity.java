package dev.bwr.mod.radwaste;

import dev.bwr.core.radwaste.ActivityBank;
import dev.bwr.core.radwaste.WastePackage;
import dev.bwr.mod.fuel.BwrDataComponents;
import dev.bwr.mod.registry.BwrBlockEntities;
import dev.bwr.mod.registry.BwrItems;
import dev.bwr.mod.rwcu.SpentResinItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.util.List;

/**
 * The drum compactor. Dry active waste goes into its nine slots by hand or hopper; an empty waste drum is put in the bay by hand. While the player
 * has it switched on and it has power (22 kW) it packs one item every 40 ticks into the drum (20 L loose to 5 L, 32 to a drum), adding the item's
 * activity to the drum's. A full drum simply takes no more. TAKE DRUM gives the drum back as an item with its load.
 */
public class DrumCompactorBlockEntity extends RadwasteBlockEntity {
    public static final TagKey<Item> DRY_ACTIVE_WASTE = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("bwr", "dry_active_waste"));

    private final ItemStackHandler inputs = new ItemStackHandler(9) {
        @Override public boolean isItemValid(int slot, ItemStack stack) { return isWaste(stack); }
        @Override protected void onContentsChanged(int slot) { setChanged(); }
    };
    private boolean hasDrum, running;
    private WastePackage drum = new WastePackage();
    private double progress;
    private String status = "No drum";

    public DrumCompactorBlockEntity(BlockPos p, BlockState s) { super(BwrBlockEntities.RW_COMPACTOR.get(), p, s, WastePackage.COMPACT_POWER_W); }

    public IItemHandler inputs() { return inputs; }
    public boolean hasDrum() { return hasDrum; }
    public WastePackage drum() { return drum; }
    public boolean running() { return running; }
    public String statusText() { return status; }
    @Override public boolean ticks() { return running; }

    public static boolean isWaste(ItemStack s) {
        if (s.isEmpty() || s.getItem() == BwrItems.SPENT_RESIN.get() || s.getItem() instanceof WasteContainerItem || s.getItem() instanceof HicItem) return false;
        if (s.has(BwrDataComponents.WASTE_LOAD.get()) || s.is(DRY_ACTIVE_WASTE)) return true;
        return SpentResinItem.activityBq(s) > 0 || customBq(s) > 0;
    }

    private static double customBq(ItemStack s) {
        CustomData d = s.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
        return d == null ? 0 : d.copyTag().getDouble(SpentResinItem.ACTIVITY_KEY);
    }

    /** The activity of one waste item at {@code now}: its own load, its stated Bq, or the nominal figure for a tagged item. */
    public static ActivityBank itemBank(ItemStack s, long now) {
        var data = s.get(BwrDataComponents.WASTE_LOAD.get());
        if (data != null) return data.toPackage().bankAt(now);
        double bq = customBq(s);
        return ActivityBank.crud(bq > 0 ? bq : WastePackage.DEFAULT_PACK_BQ);
    }

    public boolean loadDrum() {
        if (hasDrum) return false;
        hasDrum = true; drum = new WastePackage(); progress = 0; status = "Drum loaded";
        setChanged();
        sync();
        return true;
    }

    public ItemStack takeDrum() {
        if (!hasDrum) return ItemStack.EMPTY;
        drum.advance(now());
        ItemStack out = new ItemStack(BwrItems.WASTE_DRUM.get());
        if (!drum.isEmpty()) out.set(BwrDataComponents.WASTE_LOAD.get(), WasteLoadData.of(drum));
        hasDrum = false; drum = new WastePackage(); status = "No drum";
        setChanged();
        sync();
        return out;
    }

    @Override protected void saveSync(CompoundTag tag) { tag.putBoolean("HasDrum", hasDrum); }

    @Override public List<ItemStack> removalDrops() {
        List<ItemStack> out = new java.util.ArrayList<>();
        if (hasDrum) out.add(takeDrum());
        for (int i = 0; i < inputs.getSlots(); i++) {
            ItemStack s = inputs.getStackInSlot(i);
            if (!s.isEmpty()) { out.add(s.copy()); inputs.setStackInSlot(i, ItemStack.EMPTY); }
        }
        return out;
    }

    private ItemStack previewDrum() {
        if (!hasDrum || running) return ItemStack.EMPTY;
        ItemStack out = new ItemStack(BwrItems.WASTE_DRUM.get());
        if (!drum.isEmpty()) out.set(BwrDataComponents.WASTE_LOAD.get(), WasteLoadData.of(drum));
        return out;
    }

    /** The door and roller infeed: an empty drum goes in, the drum in the press comes out (not while it runs). */
    public IItemHandler drumHatch() {
        return hatch(s -> s.is(BwrItems.WASTE_DRUM.get()) && !s.has(BwrDataComponents.WASTE_LOAD.get()) && !hasDrum, s -> loadDrum(), this::previewDrum, this::takeDrum);
    }

    public void setRunning(boolean on) { running = on; setChanged(); }

    @Override public void serverTick(Level l) {
        tickCounter++;
        if (!running) return;
        double frac = drawPower(WastePackage.COMPACT_POWER_W);
        if (frac <= 0) { status = "No power"; return; }
        step(1, frac);
    }

    /** Advances the press by {@code ticks} at power share {@code frac}; packs an item per 40 ticks of progress (the tick's work, and the tests' hook). Returns the packs made. */
    public int step(double ticks, double frac) {
        int made = 0;
        progress += ticks * frac;
        while (progress >= WastePackage.COMPACT_TICKS) {
            if (!hasDrum) { status = "No drum in the bay"; progress = WastePackage.COMPACT_TICKS; return made; }
            if (drum.packs >= WastePackage.DRUM_PACKS) { status = "Drum full"; progress = WastePackage.COMPACT_TICKS; return made; }
            int slot = -1;
            for (int i = 0; i < inputs.getSlots(); i++) if (!inputs.getStackInSlot(i).isEmpty()) { slot = i; break; }
            if (slot < 0) { status = "No waste to compact"; progress = WastePackage.COMPACT_TICKS; return made; }
            long t = now();
            ItemStack in = inputs.getStackInSlot(slot);
            var bank = itemBank(in, t);
            inputs.extractItem(slot, 1, false);
            drum.advance(t);
            drum.bank.add(bank);
            drum.packs++;
            drum.litres += WastePackage.PACK_LOOSE_LITRES / WastePackage.COMPACTION;
            if (drum.fillTick < 0) drum.fillTick = t;
            progress -= WastePackage.COMPACT_TICKS;
            made++;
            status = "Compacting";
        }
        if (made > 0) setChanged();
        return made;
    }

    @Override public boolean useItem(Player player, ItemStack held, InteractionHand hand) {
        boolean drumItem = held.is(BwrItems.WASTE_DRUM.get());
        if (!drumItem && !isWaste(held)) return false;
        if (level == null || level.isClientSide()) return true;
        if (drumItem) {
            if (held.has(BwrDataComponents.WASTE_LOAD.get())) { say(player, "Only an empty drum goes in the bay"); return true; }
            if (!load2()) { say(player, "A drum is already in the bay"); return true; }
            if (!player.getAbilities().instabuild) held.shrink(1);
            say(player, "Empty drum loaded");
            return true;
        }
        int before = held.getCount();
        ItemStack rest = held.copy();
        for (int i = 0; i < inputs.getSlots() && !rest.isEmpty(); i++) rest = inputs.insertItem(i, rest, false);
        if (!player.getAbilities().instabuild) held.setCount(rest.getCount());
        say(player, rest.getCount() < before ? "Waste loaded" : "The waste slots are full");
        return true;
    }

    private boolean load2() { return loadDrum(); }

    @Override public List<Button> buttons() {
        return List.of(new Button(running ? "Stop" : "Start", "Switch the press on or off. 22 kW (FE on any block); one item every 40 ticks into the drum in the bay. Nothing starts it for you.", running),
                new Button("Take drum", "Take the drum out of the bay as an item carrying its waste and activity.", false));
    }

    @Override public void command(int i, ServerPlayer p) {
        if (i == 0) setRunning(!running);
        else if (i == 1) { var out = takeDrum(); if (out.isEmpty()) say(p, "No drum in the bay"); else give(p, out); }
    }

    @Override protected void decayAll(long ticks) { if (hasDrum) drum.advance(now()); }
    @Override protected double bankGammaWatts() { return hasDrum ? drum.bankAt(now()).gammaWatts() : 0; }
    @Override protected double shield() { return WastePackage.DRUM_TRANSMISSION; }

    @Override public Readout readout() {
        catchUp(now());
        var b = drum.bankAt(now());
        int waiting = 0;
        for (int i = 0; i < inputs.getSlots(); i++) waiting += inputs.getStackInSlot(i).getCount();
        return new Readout(running ? status : hasDrum ? "Stopped" : "No drum in the bay", running ? 1 : 0, List.of(
                line("Drum", hasDrum ? "in the bay" : "none", "", 0),
                line("Packs in the drum", drum.packs + " of " + WastePackage.DRUM_PACKS, "", drum.packs >= WastePackage.DRUM_PACKS ? 2 : 0),
                line("Waste items waiting", String.valueOf(waiting), "", 0),
                line("Activity in the drum", e(b.totalBq()), "Bq, " + WasteText.curies(b.totalBq()), b.totalBq() > 0 ? 2 : 0),
                line("Gamma power", n(b.gammaWatts(), 5), "W", 0),
                line("Filled", WasteText.day(drum.fillTick), "", 0),
                line("Power stored", String.valueOf(energy.getEnergyStored()), "FE", 0)));
    }

    @Override protected void saveState(CompoundTag tag) {
        boolean any = false;
        for (int i = 0; i < inputs.getSlots(); i++) if (!inputs.getStackInSlot(i).isEmpty()) any = true;
        if (any && level != null) tag.put("Inputs", inputs.serializeNBT(level.registryAccess()));
        if (hasDrum) {
            tag.putBoolean("HasDrum", true);
            WasteLoadData.CODEC.encodeStart(NbtOps.INSTANCE, WasteLoadData.of(drum)).result().ifPresent(t -> tag.put("Drum", t));
        }
        if (running) tag.putBoolean("Running", true);
    }

    @Override protected void loadState(CompoundTag tag) {
        // inputs are read in loadAdditional below, where the registries are known
        hasDrum = tag.getBoolean("HasDrum");
        drum = hasDrum && tag.contains("Drum") ? WasteLoadData.CODEC.parse(NbtOps.INSTANCE, tag.get("Drum")).result().map(WasteLoadData::toPackage).orElseGet(WastePackage::new) : new WastePackage();
        running = tag.getBoolean("Running");
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.loadAdditional(tag, r);
        if (tag.contains("Inputs")) inputs.deserializeNBT(r, tag.getCompound("Inputs"));
    }
}
