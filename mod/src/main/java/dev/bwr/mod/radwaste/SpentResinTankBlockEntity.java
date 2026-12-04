package dev.bwr.mod.radwaste;

import dev.bwr.core.radwaste.ActivityBank;
import dev.bwr.core.radwaste.WasteNuclides;
import dev.bwr.mod.registry.BwrBlockEntities;
import dev.bwr.mod.rwcu.SpentResinItem;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/** Spent resin storage tank, 12 m3 of slurry: takes the filter skid's sluice line and spent RWCU elements by hand (20 L each). Never ticks. */
public class SpentResinTankBlockEntity extends RadwasteBlockEntity {
    public static final double CAPACITY_L = 38_000, LITRES_PER_ELEMENT = 20;
    public record Resin(double litres, ActivityBank bank) {}

    private double litres;
    private final ActivityBank bank = new ActivityBank();

    public SpentResinTankBlockEntity(BlockPos p, BlockState s) { super(BwrBlockEntities.RW_RESIN_TANK.get(), p, s, 0); }

    @Override public boolean ticks() { return false; }
    public double litres() { return litres; }
    public ActivityBank bank() { return bank; }
    public double room() { return Math.max(0, CAPACITY_L - litres); }

    /** Takes resin (and its activity, in proportion if only part fits); returns the litres taken. */
    public double acceptResin(double l, ActivityBank b) {
        catchUp(now());
        double take = Math.max(0, Math.min(l, room()));
        if (!(take > 0)) return 0;
        var in = b.copy();
        bank.add(in.take(take / l));
        litres += take;
        setChanged();
        return take;
    }

    public Resin drawResin(double l) {
        catchUp(now());
        double take = Math.max(0, Math.min(l, litres));
        if (!(take > 0)) return new Resin(0, new ActivityBank());
        var out = bank.take(take / litres);
        litres -= take;
        if (litres < 1e-9) { litres = 0; bank.clear(); }
        setChanged();
        return new Resin(take, out);
    }

    @Override public boolean useItem(Player player, ItemStack held, InteractionHand hand) {
        if (!held.is(dev.bwr.mod.registry.BwrItems.SPENT_RESIN.get())) return false;
        if (level == null || level.isClientSide()) return true;
        int taken = (int) Math.min(held.getCount(), Math.floor(room() / LITRES_PER_ELEMENT));
        double bq = SpentResinItem.activityBq(held);
        for (int i = 0; i < taken; i++) acceptResin(LITRES_PER_ELEMENT, ActivityBank.crud(bq));
        if (!player.getAbilities().instabuild) held.shrink(taken);
        say(player, taken > 0 ? "Spent elements emptied into the tank" : "The tank has no room");
        return true;
    }

    @Override protected void decayAll(long ticks) { bank.decay(ticks * WasteNuclides.DECAY_SECONDS_PER_TICK); }
    @Override protected double bankGammaWatts() { return bank.gammaWatts(); }
    @Override protected double shield() { return 0.02; }

    @Override public Readout readout() {
        catchUp(now());
        return new Readout(litres <= 0 ? "Empty" : "Holding spent resin", litres <= 0 ? 0 : room() < 1000 ? 2 : 1, List.of(
                line("Resin held", n(litres, 0), "L of " + (int) CAPACITY_L, room() < 1000 ? 2 : 0),
                line("Activity", e(bank.totalBq()), "Bq", bank.totalBq() > 0 ? 2 : 0),
                line("Activity", WasteText.curies(bank.totalBq()), "", 0),
                line("Gamma power", n(bank.gammaWatts(), 4), "W", 0),
                line("Cobalt-60 share", n(bank.totalBq() > 0 ? 100 * bank.get(6) / bank.totalBq() : 0, 0), "%", 0)));
    }

    @Override protected void saveState(CompoundTag tag) {
        if (litres > 0) {
            double[] a = new double[1 + WasteNuclides.COUNT];
            a[0] = litres;
            System.arraycopy(bank.toArray(), 0, a, 1, WasteNuclides.COUNT);
            putArray(tag, "Resin", a);
        }
    }

    @Override protected void loadState(CompoundTag tag) {
        double[] a = getArray(tag, "Resin");
        if (a.length >= 1 + WasteNuclides.COUNT) { litres = a[0]; bank.fromArray(java.util.Arrays.copyOfRange(a, 1, a.length)); } else { litres = 0; bank.clear(); }
    }
}
