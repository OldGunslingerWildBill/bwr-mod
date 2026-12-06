package dev.bwr.mod.radwaste;

import dev.bwr.mod.eccs.EccsPower;
import dev.bwr.mod.eccs.MachineEnergy;
import dev.bwr.mod.reactor.ReactorStateNbt;
import dev.bwr.mod.rwcu.RwcuUnit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Locale;

/**
 * The controller block entity of a radwaste machine. Activity decays lazily: {@link #catchUp} brings every bank up to a game time from its
 * stamp whenever anything reads or changes it, so nothing needs a ticker to age. A machine ticks only while it has a job (the skid running,
 * a pump moving water, a fill, a compaction): {@link #ticks()}. Everything is the player's order; nothing starts by itself.
 */
public abstract class RadwasteBlockEntity extends BlockEntity implements RwcuUnit, WasteSources.Emitter {
    /** A button on the machine's screen: its label, what it does, and whether it is lit (a job running). */
    public record Button(String label, String tip, boolean lit) {}

    private long stamp = Long.MIN_VALUE;
    protected final MachineEnergy energy;
    protected final double powerWatts;
    protected int tickCounter;

    protected RadwasteBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, double powerWatts) {
        super(type, pos, state);
        this.powerWatts = powerWatts;
        this.energy = powerWatts > 0 ? new MachineEnergy(EccsPower.fePerTickFromWatts(powerWatts)) : null;
    }

    public MachineEnergy energy() { return energy; }
    public boolean ticks() { return true; }
    public void serverTick(Level l) {}
    public List<Button> buttons() { return List.of(); }
    public void command(int index, ServerPlayer player) {}
    public boolean useItem(Player player, ItemStack held, InteractionHand hand) { return false; }

    /** Everything the machine holds as items (inputs, a container with its waste load, resin, a cartridge), taken out of it: dropped when the machine is broken. */
    public List<ItemStack> removalDrops() { return List.of(); }

    /** The keys a client needs (a bay's "loaded" flag). The update tag is these keys only, and never empty. */
    protected void saveSync(CompoundTag tag) {}

    /** Tells the client copy that the synced keys changed. */
    protected void sync() {
        if (level != null && !level.isClientSide()) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) {
        CompoundTag t = new CompoundTag();
        saveSync(t);
        return t;
    }

    @Override public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public void onDataPacket(net.minecraft.network.Connection c, net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider r) {
        handleUpdateTag(pkt.getTag(), r);
    }

    protected abstract void decayAll(long ticks);
    protected abstract double bankGammaWatts();
    protected abstract double shield();
    protected void saveState(CompoundTag tag) {}
    protected void loadState(CompoundTag tag) {}

    protected long now() { return level == null ? 0 : level.getGameTime(); }

    /** Ages every activity bank to {@code now}. */
    public final void catchUp(long now) {
        if (stamp == Long.MIN_VALUE) { stamp = now; return; }
        long dt = now - stamp;
        if (dt > 0) { decayAll(dt); stamp = now; }
    }

    /** Draws the machine's power for one tick; returns the share of full speed it got, 0..1. */
    protected double drawPower(double watts) {
        if (energy == null || !(watts > 0)) return 1.0;
        int need = Math.max(1, EccsPower.fePerTickFromWatts(watts));
        int have = energy.getEnergyStored();
        energy.drain(Math.min(have, need));
        return Math.min(1.0, have / (double) need);
    }

    protected void give(Player player, ItemStack out) {
        if (!player.getInventory().add(out)) player.drop(out, false);
    }

    protected void say(Player player, String text) { player.displayClientMessage(net.minecraft.network.chat.Component.literal(text), true); }


    /** One-slot hatch handler: what goes in is the machine's business, nothing comes out unless {@code takeOut} says so. */
    static net.neoforged.neoforge.items.IItemHandler hatch(java.util.function.Predicate<ItemStack> valid, java.util.function.Function<ItemStack, Boolean> accept,
                                                           java.util.function.Supplier<ItemStack> preview, java.util.function.Supplier<ItemStack> take) {
        return new net.neoforged.neoforge.items.IItemHandler() {
            @Override public int getSlots() { return 1; }
            @Override public ItemStack getStackInSlot(int slot) { return preview.get(); }
            @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
                if (stack.isEmpty() || !valid.test(stack)) return stack;
                if (simulate) return stack.copyWithCount(stack.getCount() - 1);
                return accept.apply(stack) ? stack.copyWithCount(stack.getCount() - 1) : stack;
            }
            @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
                var p = preview.get();
                if (p.isEmpty() || amount < 1) return ItemStack.EMPTY;
                return simulate ? p : take.get();
            }
            @Override public int getSlotLimit(int slot) { return 1; }
            @Override public boolean isItemValid(int slot, ItemStack stack) { return valid.test(stack); }
        };
    }

    // ---- gamma emitter
    @Override public Vec3 center() {
        var s = getBlockState();
        if (s.getBlock() instanceof dev.bwr.mod.offgas.BigMachineBlock b && s.getValue(dev.bwr.mod.offgas.BigMachineBlock.FORMED))
            return b.layoutOf().bounds(worldPosition, s.getValue(dev.bwr.mod.offgas.BigMachineBlock.FACING)).getCenter();
        return Vec3.atCenterOf(worldPosition);
    }
    @Override public double gammaWattsNow(long t) { catchUp(t); return bankGammaWatts(); }
    @Override public double transmission() { return shield(); }
    @Override public void onLoad() { super.onLoad(); WasteSources.add(level, this); }
    @Override public void setLevel(net.minecraft.world.level.Level l) { super.setLevel(l); if (!isRemoved()) WasteSources.add(l, this); }
    @Override public void setRemoved() { WasteSources.remove(level, this); super.setRemoved(); }
    @Override public void onChunkUnloaded() { WasteSources.remove(level, this); super.onChunkUnloaded(); }

    // ---- formats
    protected static String n(double v, int d) { return String.format(Locale.ROOT, "%." + d + "f", v); }
    protected static String e(double v) { return String.format(Locale.ROOT, "%.2e", v); }
    protected static Line line(String label, String value, String unit, int status) { return new Line(label, value, unit, status); }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.saveAdditional(tag, r);
        if (level != null) catchUp(level.getGameTime());
        if (stamp != Long.MIN_VALUE) tag.putLong("Stamp", stamp);
        if (energy != null && energy.getEnergyStored() > 0) tag.putInt("Energy", energy.getEnergyStored());
        saveState(tag);
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.loadAdditional(tag, r);
        stamp = tag.contains("Stamp") ? tag.getLong("Stamp") : Long.MIN_VALUE;
        if (energy != null) energy.setStored(tag.getInt("Energy"));
        loadState(tag);
    }

    protected static void putArray(CompoundTag t, String key, double[] a) { ReactorStateNbt.putDoubles(t, key, a); }
    protected static double[] getArray(CompoundTag t, String key) { return t.contains(key) ? ReactorStateNbt.getDoubles(t, key) : new double[0]; }
}
