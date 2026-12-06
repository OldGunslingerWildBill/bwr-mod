package dev.bwr.mod.cask;

import dev.bwr.core.cask.CaskThermal;
import dev.bwr.core.radiation.DoseModel;
import dev.bwr.core.refuelling.BridgeMotion;
import dev.bwr.mod.fuel.SpentFuelHeat;
import dev.bwr.mod.radiation.RadiationSources;
import dev.bwr.mod.registry.BwrBlockEntities;
import dev.bwr.mod.registry.BwrItems;
import dev.bwr.mod.spentfuel.SpentFuelPoolBlockEntity;
import dev.bwr.mod.spentfuel.SpentFuelPoolRegistry;
import dev.bwr.mod.text.BwrText;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * The controller of a dry storage cask: the assemblies by basket cell, whether the canister is sealed, and the heat balance
 * ({@link CaskThermal}).
 *
 * <p><b>No ticker.</b> The temperatures are kept with the game time they were true at and caught up when something looks at them or changes
 * the cask's surroundings (a block beside a vent, the cask lifted, set down, sealed, loaded): the integration then runs over the gap with the
 * conditions the cask had, and the new conditions are read. A cask in a chunk nobody has loaded keeps cooling or warming by the game clock, as an
 * assembly in a chest keeps decaying.
 *
 * <p>Fuel goes in and out only through the refuelling bridge ({@link #insert}, {@link #extract}), and only while the cask is open (not sealed) and
 * standing in the pool's water.
 */
public class CaskBlockEntity extends BlockEntity {
    public static final ResourceLocation RADIATION_ID = ResourceLocation.fromNamespaceAndPath("bwr", "dry_casks");
    /** Gamma that gets through a sealed cask's steel and concrete (about 0.5 m, 8 half-value layers). */
    public static final double SEALED_TRANSMISSION = 0.004;
    /** Water over an assembly's top the bridge needs, m. */
    public static final double MIN_COVER_M = 1.5;
    private static final Map<Level, Set<BlockPos>> CASKS = new WeakHashMap<>();
    private static final long CHUNK_TICKS = 24000L;

    private final ItemStack[] cells = new ItemStack[CaskLayout.CAPACITY];
    private boolean sealed;
    private final CaskThermal.State thermal = new CaskThermal.State(CaskThermal.AMBIENT_C);
    private long lastTick = Long.MIN_VALUE;
    private CaskThermal.Boundary boundary = CaskThermal.Boundary.openAir(CaskThermal.AMBIENT_C);
    private double heatW;
    private long heatAt = Long.MIN_VALUE;

    public CaskBlockEntity(BlockPos pos, BlockState state) {
        super(BwrBlockEntities.CASK.get(), pos, state);
        Arrays.fill(cells, ItemStack.EMPTY);
    }

    public static void registerRadiation() {
        RadiationSources.register(RADIATION_ID, CaskBlockEntity::doseRate);
    }

    /** The casks standing in a formed pool's interior, nearest the pool's west-north corner first (server). */
    public static List<CaskBlockEntity> inPool(Level level, SpentFuelPoolBlockEntity pool) {
        List<CaskBlockEntity> out = new ArrayList<>();
        if (!pool.isFormed() || pool.layout() == null) {
            return out;
        }
        var l = pool.layout();
        for (BlockPos p : casks(level)) {
            if (p.getX() > l.min().getX() && p.getX() < l.max().getX() && p.getZ() > l.min().getZ() && p.getZ() < l.max().getZ()
                    && p.getY() > l.min().getY() && level.getBlockEntity(p) instanceof CaskBlockEntity c) {
                out.add(c);
            }
        }
        out.sort(java.util.Comparator.comparingLong((CaskBlockEntity c) -> c.getBlockPos().asLong()));
        return out;
    }

    /** Decay heat, W, of the casks standing under the pool's water: it goes into the pool's heat balance (the pool's own covered-rack rule). */
    public static double heatInPoolW(Level level, SpentFuelPoolBlockEntity pool) {
        double w = 0.0;
        for (CaskBlockEntity c : inPool(level, pool)) {
            if (c.inWater()) {
                w += c.heatW();
            }
        }
        return w;
    }

    /** Every cask of a loaded chunk in the level (server). */
    public static synchronized Set<BlockPos> casks(Level level) {
        Set<BlockPos> set = CASKS.get(level);
        return set == null ? Set.of() : Set.copyOf(set);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        remember();
    }

    @Override
    public void setLevel(Level level) {
        super.setLevel(level);
        remember();
    }

    private void remember() {
        if (level != null && !level.isClientSide() && !isRemoved()) {
            synchronized (CaskBlockEntity.class) {
                CASKS.computeIfAbsent(level, k -> new HashSet<>()).add(worldPosition.immutable());
            }
        }
    }

    @Override
    public void setRemoved() {
        forget();
        super.setRemoved();
    }

    @Override
    public void onChunkUnloaded() {
        forget();
        super.onChunkUnloaded();
    }

    private void forget() {
        if (level != null && !level.isClientSide()) {
            synchronized (CaskBlockEntity.class) {
                Set<BlockPos> set = CASKS.get(level);
                if (set != null) set.remove(worldPosition);
            }
        }
    }

    // ------------------------------------------------------------------ contents

    public ItemStack stackAt(int cell) {
        return cell < 0 || cell >= cells.length ? ItemStack.EMPTY : cells[cell];
    }

    public int count() {
        int n = 0;
        for (ItemStack s : cells) {
            if (!s.isEmpty()) n++;
        }
        return n;
    }

    public int freeCells() {
        return CaskLayout.CAPACITY - count();
    }

    /** First empty cell, or -1. */
    public int firstFree() {
        for (int i = 0; i < cells.length; i++) {
            if (cells[i].isEmpty()) return i;
        }
        return -1;
    }

    /** Last loaded cell, or -1. */
    public int lastLoaded() {
        for (int i = cells.length - 1; i >= 0; i--) {
            if (!cells[i].isEmpty()) return i;
        }
        return -1;
    }

    public boolean sealed() {
        return sealed;
    }

    public BlockPos padPos() {
        return worldPosition.below();
    }

    /** Where the cask's axis is (x, z) and its floor (y). */
    public Vec3 base() {
        return new Vec3(worldPosition.getX() + .5, worldPosition.getY(), worldPosition.getZ() + .5);
    }

    public AABB bounds() {
        return new AABB(worldPosition.getX() - 1, worldPosition.getY(), worldPosition.getZ() - 1, worldPosition.getX() + 2, worldPosition.getY() + CaskLayout.HEIGHT,
                worldPosition.getZ() + 2);
    }

    /** Why fuel cannot be moved into or out of the cask now, or null. The bridge asks this before queueing and at the moment it lets go or latches. */
    @Nullable
    public net.minecraft.network.chat.Component loadingProblem() {
        if (sealed) {
            return BwrText.tr("status.bwr.cask.sealed", "The canister is sealed. Fuel is loaded and unloaded only through the open canister, underwater.");
        }
        if (coverOverFuelM() < MIN_COVER_M - 1e-9) {
            return BwrText.tr("status.bwr.cask.not_underwater",
                    "The cask must stand in the spent fuel pool with %s m of water over the fuel: loading is done underwater only (it has %s m).",
                    String.format(java.util.Locale.ROOT, "%.1f", MIN_COVER_M), String.format(java.util.Locale.ROOT, "%.1f", Math.max(0.0, coverOverFuelM())));
        }
        return null;
    }

    /** Puts an assembly in a cell. Returns false (nothing changed) when the cell is taken, the item is not an assembly or the cask cannot be loaded now. */
    public boolean insert(int cell, ItemStack one) {
        if (cell < 0 || cell >= cells.length || !cells[cell].isEmpty() || one.isEmpty() || !one.is(BwrItems.FUEL_ASSEMBLY.get()) || loadingProblem() != null) {
            return false;
        }
        catchUp();
        cells[cell] = one.copyWithCount(1);
        contentsChanged();
        return true;
    }

    /** Takes the assembly out of a cell (the stack), or empty if none or the cask cannot be unloaded now. */
    public ItemStack extract(int cell) {
        if (cell < 0 || cell >= cells.length || cells[cell].isEmpty() || loadingProblem() != null) {
            return ItemStack.EMPTY;
        }
        catchUp();
        ItemStack out = cells[cell];
        cells[cell] = ItemStack.EMPTY;
        contentsChanged();
        return out;
    }

    private void contentsChanged() {
        heatAt = Long.MIN_VALUE;
        changed();
    }

    /** Seals or unseals the canister. Sealing needs fuel in it and the cask out of the water. Returns the reason it did not, or null. */
    @Nullable
    public net.minecraft.network.chat.Component setSealed(boolean seal) {
        if (seal == sealed) {
            return null;
        }
        catchUp();
        if (seal) {
            if (count() == 0) {
                return BwrText.tr("status.bwr.cask.seal_empty", "There is no fuel in the canister: nothing to seal.");
            }
            if (inWater()) {
                return BwrText.tr("status.bwr.cask.seal_wet", "The canister cannot be sealed under water: lift the cask out of the pool with the crane (it is drained, dried and welded dry out of the water).");
            }
        } else if (inWater() == false) {
            return BwrText.tr("status.bwr.cask.unseal_dry", "Unsealing is done in the pool: set the cask back under water first.");
        }
        sealed = seal;
        changed();
        return null;
    }

    // ------------------------------------------------------------------ water and vents

    @Nullable
    private SpentFuelPoolBlockEntity pool() {
        if (level == null) return null;
        for (SpentFuelPoolBlockEntity p : SpentFuelPoolRegistry.controllers(level)) {
            if (p.isFormed() && p.layout() != null) {
                var l = p.layout();
                BlockPos at = worldPosition;
                if (at.getX() > l.min().getX() && at.getX() < l.max().getX() && at.getZ() > l.min().getZ() && at.getZ() < l.max().getZ()
                        && at.getY() > l.min().getY() && at.getY() <= l.max().getY()) {
                    return p;
                }
            }
        }
        return null;
    }

    /** Y of the top of the lid. */
    public double topY() {
        return worldPosition.getY() + CaskLayout.HEIGHT;
    }

    /** Metres of water over the top of the assemblies' handles (negative if the water is below them). In a formed pool the pool's own water; elsewhere vanilla water. */
    public double coverOverFuelM() {
        if (level == null) return 0.0;
        double fuelTop = worldPosition.getY() + CaskLayout.SEAT_ABOVE_BASE;
        SpentFuelPoolBlockEntity p = pool();
        if (p != null) {
            return p.surfaceY() - fuelTop;
        }
        BlockPos at = worldPosition.offset(0, CaskLayout.CELLS_HIGH, 0);
        int n = 0;
        while (n < 48 && level.isLoaded(at) && level.getFluidState(at).is(FluidTags.WATER)) {
            n++;
            at = at.above();
        }
        return n == 0 ? -1.0 : worldPosition.getY() + CaskLayout.CELLS_HIGH + n - fuelTop;
    }

    /** True when the whole cask is under water (the pool's or vanilla). */
    public boolean inWater() {
        if (level == null) return false;
        SpentFuelPoolBlockEntity p = pool();
        if (p != null) {
            return p.inWater(worldPosition.getX() + .5, topY() - 0.05, worldPosition.getZ() + .5);
        }
        return level.getFluidState(worldPosition.offset(0, CaskLayout.CELLS_HIGH, 0)).is(FluidTags.WATER);
    }

    private double waterC() {
        SpentFuelPoolBlockEntity p = pool();
        return p != null ? p.pool().temperatureC() : CaskThermal.AMBIENT_C;
    }

    /** The cell outside the middle of a side at layer {@code py}. */
    private BlockPos ventCell(Direction side, int py) {
        return worldPosition.relative(side, 2).above(py);
    }

    /** Inlet vents: the four low ones (layer 0, one on each side). */
    public static final int INLET_LAYER = 0;
    /** Outlet vents: the four high ones (the layer under the lid). */
    public static final int OUTLET_LAYER = CaskLayout.CELLS_HIGH - 2;

    /** How many of the four vents of a row are open: nothing solid against them. */
    public int openVents(boolean inlet) {
        if (level == null) return 4;
        int open = 0;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos p = ventCell(d, inlet ? INLET_LAYER : OUTLET_LAYER);
            BlockState s = level.getBlockState(p);
            if (!level.isLoaded(p) || !s.isFaceSturdy(level, p, d.getOpposite())) open++;
        }
        return open;
    }

    private CaskThermal.Boundary currentBoundary() {
        boolean wet = inWater();
        return new CaskThermal.Boundary(CaskThermal.AMBIENT_C, wet, waterC(), sealed, openVents(true) / 4.0, openVents(false) / 4.0);
    }

    /** A neighbour of a cell changed: bring the temperatures up to date with the old surroundings, then read the new ones. */
    public void surroundingsChanged() {
        if (level == null || level.isClientSide()) return;
        catchUp();
    }

    // ------------------------------------------------------------------ heat

    /** Decay power of all the assemblies now, W. Cached for one game tick. */
    public double heatW() {
        if (level == null) return 0.0;
        long now = level.getGameTime();
        if (heatAt != now) {
            double w = 0.0;
            for (ItemStack s : cells) {
                if (!s.isEmpty()) w += SpentFuelHeat.decayWatts(s, now);
            }
            heatW = w;
            heatAt = now;
        }
        return heatW;
    }

    /** Runs the heat balance up to the game time now. Server only. */
    public void catchUp() {
        if (level == null || level.isClientSide()) return;
        long now = level.getGameTime();
        if (lastTick == Long.MIN_VALUE) {
            // a new cask starts at the temperature of its surroundings (the pool water, or the air) and warms from there
            lastTick = now;
            boundary = currentBoundary();
            CaskThermal.State s = new CaskThermal.State(boundary.inWater() ? boundary.waterC() : boundary.ambientC());
            copyInto(s);
            return;
        }
        long remaining = now - lastTick;
        if (remaining > 0) {
            // a gap is cut into days, the decay power worked out afresh for each, so a gap of years follows the cooling of the fuel
            int guard = 0;
            long at = lastTick;
            while (remaining > 0 && guard++ < 800) {
                long chunk = Math.min(remaining, CHUNK_TICKS);
                at += chunk;
                remaining -= chunk;
                double w = decayAt(at);
                CaskThermal.advance(thermal, w, boundary, chunk / 20.0);
            }
            if (remaining > 0) {
                CaskThermal.advance(thermal, heatW(), boundary, remaining / 20.0);
            }
            lastTick = now;
        }
        boundary = currentBoundary();
    }

    private double decayAt(long tick) {
        double w = 0.0;
        for (ItemStack s : cells) {
            if (!s.isEmpty()) w += SpentFuelHeat.decayWatts(s, tick);
        }
        return w;
    }

    private void copyInto(CaskThermal.State s) {
        thermal.fuelC = s.fuelC;
        thermal.shellC = s.shellC;
        thermal.surfaceC = s.surfaceC;
        thermal.outletC = s.outletC;
        thermal.airKgPerS = s.airKgPerS;
        thermal.airW = s.airW;
    }

    /** For tests and tools: runs {@code seconds} of the heat balance at the present heat and surroundings; the game clock is not moved. */
    public void simulateSeconds(double seconds) {
        if (level == null) return;
        catchUp();
        CaskThermal.advance(thermal, heatW(), boundary, seconds);
        boundary = currentBoundary();
    }

    /** The temperatures now (a catch-up first on the server). */
    public CaskThermal.State thermal() {
        catchUp();
        return thermal;
    }

    /** What the screen and the computers read. */
    public record Status(int assemblies, int capacity, boolean sealed, boolean inWater, double heatKw, double claddingC, double limitC, double shellC, double surfaceC,
                         double airInC, double airOutC, double airKgPerS, int inletsOpen, int outletsOpen, double waterCoverM, double secondsToLimit) {
    }

    public Status status() {
        CaskThermal.State s = thermal();
        CaskThermal.Boundary b = boundary;
        double eta = CaskThermal.secondsToLimit(s, heatW(), currentBoundary());
        return new Status(count(), CaskLayout.CAPACITY, sealed, b.inWater(), heatW() / 1000.0, s.fuelC, CaskThermal.CLADDING_LIMIT_C, s.shellC, s.surfaceC,
                b.inWater() ? b.waterC() : b.ambientC(), s.outletC, s.airKgPerS, openVents(true), openVents(false), coverOverFuelM(), eta);
    }

    /** What a player right-clicking the cask is told (and the screen, once it is open). */
    public static void openOrReport(CaskBlockEntity cask, Player player) {
        dev.bwr.mod.gui.CaskMenu.open((net.minecraft.server.level.ServerPlayer) player, cask);
    }

    // ------------------------------------------------------------------ item and radiation

    /** The load as it travels: the contents, the seal and the temperatures now. */
    public CaskPayload payload() {
        catchUp();
        List<ItemStack> list = new ArrayList<>(Arrays.asList(cells));
        int top = list.size();
        while (top > 0 && list.get(top - 1).isEmpty()) top--;
        return new CaskPayload(new ArrayList<>(list.subList(0, top)), sealed, thermal.fuelC, thermal.shellC, thermal.surfaceC,
                level == null ? 0L : level.getGameTime());
    }

    public ItemStack toItem() {
        ItemStack out = new ItemStack(BwrItems.CASK.get());
        CaskPayload p = payload();
        if (p.count() > 0 || p.sealed()) {
            out.set(dev.bwr.mod.fuel.BwrDataComponents.CASK_PAYLOAD.get(), p);
        }
        return out;
    }

    /** Takes a load (a new cask from an item, a crane or a transporter). */
    public void install(CaskPayload load) {
        Arrays.fill(cells, ItemStack.EMPTY);
        for (int i = 0; i < load.cells().size() && i < cells.length; i++) {
            cells[i] = load.cells().get(i);
        }
        sealed = load.sealed();
        heatAt = Long.MIN_VALUE;
        lastTick = Long.MIN_VALUE;
        if (level != null && !level.isClientSide()) {
            boundary = currentBoundary();
            if (load.hasTemperatures()) {
                thermal.fuelC = load.fuelC();
                thermal.shellC = load.shellC();
                thermal.surfaceC = load.surfaceC();
                thermal.outletC = CaskThermal.AMBIENT_C;
                thermal.airKgPerS = 0;
                thermal.airW = 0;
                // The temperatures it had when it was lifted, true at load.atTick(); it was never cooled or warmed on the hook beyond that (the hook
                // time is short, and a gap since then is caught up now in the conditions it has here).
                lastTick = Math.min(level.getGameTime(), Math.max(0L, load.atTick()));
                catchUp();
            } else {
                catchUp();
            }
        }
        changed();
    }

    private void changed() {
        setChanged();
        if (level != null && !level.isClientSide()) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
    }

    static double doseRate(Level level, Vec3 at) {
        if (level.isClientSide()) return 0;
        double total = 0;
        for (BlockPos p : casks(level)) {
            if (!level.isLoaded(p) || !(level.getBlockEntity(p) instanceof CaskBlockEntity cask) || cask.count() == 0) continue;
            Vec3 middle = new Vec3(p.getX() + .5, p.getY() + CaskLayout.HEIGHT / 2, p.getZ() + .5);
            double distance = at.distanceTo(middle);
            if (distance > DoseModel.MAX_RANGE_M) continue;
            double gamma = BridgeMotion.gammaWatts(cask.heatW());
            double transmission = cask.sealed ? SEALED_TRANSMISSION : BridgeMotion.transmission(Math.max(0.0, cask.coverOverFuelM()));
            total += dev.bwr.mod.radiation.BlockShielding.pointSource(level, middle, at, gamma, transmission, true);
        }
        return total;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        CaskPayload p = new CaskPayload(Arrays.asList(cells), sealed, thermal.fuelC, thermal.shellC, thermal.surfaceC,
                lastTick == Long.MIN_VALUE ? 0L : lastTick);
        if (p.count() > 0 || sealed || lastTick != Long.MIN_VALUE) {
            tag.put("Cask", p.toTag(registries));
            if (lastTick != Long.MIN_VALUE) tag.putLong("Last", lastTick);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        Arrays.fill(cells, ItemStack.EMPTY);
        sealed = false;
        lastTick = Long.MIN_VALUE;
        heatAt = Long.MIN_VALUE;
        if (tag.contains("Cask")) {
            CaskPayload p = CaskPayload.fromTag(tag.getCompound("Cask"), registries);
            for (int i = 0; i < p.cells().size() && i < cells.length; i++) cells[i] = p.cells().get(i);
            sealed = p.sealed();
            if (p.hasTemperatures()) {
                thermal.fuelC = p.fuelC();
                thermal.shellC = p.shellC();
                thermal.surfaceC = p.surfaceC();
            }
            if (tag.contains("Last")) lastTick = tag.getLong("Last");
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
