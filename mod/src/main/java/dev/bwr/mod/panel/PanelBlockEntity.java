package dev.bwr.mod.panel;

import com.mojang.logging.LogUtils;
import dev.bwr.mod.fuel.BwrDataComponents;
import dev.bwr.mod.panel.component.ComponentData;
import dev.bwr.mod.panel.component.ComponentType;
import dev.bwr.mod.panel.component.Footprint;
import dev.bwr.mod.panel.component.InputSource;
import dev.bwr.mod.panel.component.PanelComponent;
import dev.bwr.mod.panel.mimic.MimicPath;
import dev.bwr.mod.panel.mimic.MimicStyle;
import dev.bwr.mod.panel.wiring.PanelSampler;
import dev.bwr.mod.panel.wiring.PanelWiring;
import dev.bwr.mod.panel.wiring.RedstoneSink;
import dev.bwr.mod.panel.wiring.RedstoneSource;
import dev.bwr.mod.registry.BwrBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The state of one panel block: the components whose anchor cell is in this
 * block ("owned"), plus {@link Claim}s for cells of this block that a
 * straddling component owned by another block covers. No ticker: everything
 * happens in response to a player, a load, or a pushed signal value.
 *
 * <h3>Saves</h3>
 * One versioned compound under {@code bwr_panel} ({@link #SAVE_VERSION}):
 * {@code NextId}, {@code Components} (see {@link PanelComponent#save}) and
 * {@code Claims} (absolute owner position, component id, covered rectangle).
 * Claims on the owner's own block are derived from the components and not saved.
 * Live values are not saved; the network form ({@link #savePanel(boolean)} with
 * {@code true}) adds them.
 *
 * <h3>Sync</h3>
 * Server to client: a full-state payload on chunk watch and after any
 * structural or config change ({@link #syncFull()}), and batched value deltas
 * ({@link PanelSync}). The vanilla chunk update tag also carries a full state,
 * covering initial chunk delivery when a custom packet arrives too early.
 */
public final class PanelBlockEntity extends BlockEntity {
    public static final int SAVE_VERSION = 1;
    private static final String KEY = "bwr_panel";
    private static final Logger LOGGER = LogUtils.getLogger();

    /** A reservation of cells {@code [x0,x1) x [y0,y1)} of one block for a component owned at {@code owner}. */
    public record Claim(BlockPos owner, int id, int x0, int y0, int x1, int y1) {
    }

    /** One changed live value, queued for the next batched packet. */
    public record ValueDelta(int id, boolean output, int index, double value) {
    }

    /** Bulk content changes of one component (display pixels, text), queued for the next batched packet. */
    public record ContentPatch(int id, byte[] bytes) {
    }

    private final List<PanelComponent> owned = new ArrayList<>();
    private final List<PanelComponent> ownedView = Collections.unmodifiableList(owned);
    private final List<Claim> foreign = new ArrayList<>();
    private final List<ValueDelta> pending = new ArrayList<>();
    private final List<PanelComponent> contentDirty = new ArrayList<>();
    /** Above 0 while {@link #resample} runs: inputs stored then are re-reads, not live changes ({@link ComponentType#inputsChanged}). */
    private int quiet;
    private Claim[] grid;
    /** Chunks (packed) whose loading a deferred {@link #verifyConsistency()} waits for; see {@link PanelConsistency}. */
    private final Set<Long> awaitedChunks = new HashSet<>();
    private int nextId = 1;
    private PanelGroup group;
    private AABB renderBounds;
    /** Redstone strength emitted from the back face (strongest redstone sink); -1 until first computed. */
    private int redstoneOut = -1;
    /**
     * The mimic layer (spec 3): flow lines drawn on this block's face with the mimic tape. Not components: they hold no
     * cells. A path that crosses blocks has a copy here in this block's cell space, sharing a path id with the others.
     */
    private final List<MimicPath> mimic = new ArrayList<>();
    private final List<MimicPath> mimicView = Collections.unmodifiableList(mimic);
    private int nextMimicId = 1;
    /** The machines added to this annunciator panel block with the Networking Wrench (see {@link PanelMachines}). */
    private final PanelMachines machineList = new PanelMachines();
    /** Bumped when the paths change in a way that changes how they draw (client mesh signature). */
    private int mimicRevision;
    /** What the last load or change left in the paths' saved form, to tell a real change from a repeat of the same state. */
    private ListTag mimicSaved = new ListTag();
    /** Client only: the baked mesh of the mimic layer, owned by the renderer. */
    public Object mimicClientCache;

    public PanelBlockEntity(BlockPos pos, BlockState state) {
        super(BwrBlockEntities.PANEL.get(), pos, state);
    }

    /** The machine list of this block (the editor's list of machines to offer); empty unless a player added some. */
    public PanelMachines machineList() {
        return machineList;
    }

    public PanelType panelType() {
        BlockState state = getBlockState();
        return ((PanelBlock) state.getBlock()).panelType(state);
    }

    public Direction facing() {
        return getBlockState().getValue(PanelBlock.FACING);
    }

    // ---- group

    /** The shared group this block belongs to, recomputed if anything changed. Null before the block is in a level. */
    public PanelGroup group() {
        if (level == null) {
            return null;
        }
        if (group == null || !group.isValid()) {
            group = PanelGroup.compute(level, worldPosition, panelType(), facing(), null);
            for (BlockPos pos : group.members()) {
                if (!pos.equals(worldPosition) && level.isLoaded(pos) && level.getBlockEntity(pos) instanceof PanelBlockEntity other) {
                    other.group = group;
                }
            }
            // A merge can join two equal labels; make them unique (first holder by position keeps its label).
            group.resolveDuplicateLabels(level);
            dev.bwr.mod.advancement.PlantMilestones.panelGroupFormed(this, group);
        }
        return group;
    }

    /** Drops this block's group and those of its neighbours so they recompute. */
    void invalidateGroups() {
        dropGroup();
        if (level == null) {
            return;
        }
        BlockState state = getBlockState();
        if (state.getBlock() instanceof PanelBlock) {
            invalidateAround(level, worldPosition, state);
        }
    }

    /**
     * Drops the cached group of every loaded panel block that could be a group neighbour of {@code pos}. Never
     * touches {@code pos} itself: asking a level for a block entity that is still being attached would create a
     * second one.
     */
    static void invalidateAround(Level level, BlockPos pos, BlockState state) {
        if (!(state.getBlock() instanceof PanelBlock block)) {
            return;
        }
        Direction facing = state.getValue(PanelBlock.FACING);
        PanelType type = block.panelType(state);
        if (type == null) {
            return; // a duplex column's body cell: no face, no group
        }
        BlockPos[] around = {PanelType.nextColumn(pos, facing), PanelType.previousColumn(pos, facing),
                type.nextRow(pos, facing), type.previousRow(pos, facing)};
        for (BlockPos neighbour : around) {
            // Looking up a block entity here may instantiate a pending neighbour. During chunk
            // reload, its setLevel then looks back at this pending entity and recurses forever.
            // Only invalidate neighbours already registered in the chunk's live BE map.
            if (neighbour != null
                    && level.getChunkSource().getChunkNow(neighbour.getX() >> 4, neighbour.getZ() >> 4)
                    instanceof net.minecraft.world.level.chunk.LevelChunk loaded
                    && loaded.getBlockEntities().get(neighbour) instanceof PanelBlockEntity other) {
                other.dropGroup();
            }
        }
    }

    private void dropGroup() {
        if (group != null) {
            group.invalidate();
            group = null;
        }
    }

    // ---- components and claims

    public List<PanelComponent> owned() {
        return ownedView;
    }

    public int ownedCount() {
        return owned.size();
    }

    public PanelComponent component(int id) {
        for (PanelComponent component : owned) {
            if (component.id() == id) {
                return component;
            }
        }
        return null;
    }

    public void collectLabels(Set<String> labels) {
        for (PanelComponent component : owned) {
            labels.add(component.label());
        }
    }

    private Claim[] grid() {
        if (grid == null) {
            grid = new Claim[PanelGeometry.GRID * PanelGeometry.GRID];
            for (PanelComponent component : owned) {
                fill(grid, new Claim(worldPosition, component.id(), component.x(), component.y(),
                        Math.min(PanelGeometry.GRID, component.x() + component.w()),
                        Math.min(PanelGeometry.GRID, component.y() + component.h())));
            }
            for (Claim claim : foreign) {
                fill(grid, claim);
            }
        }
        return grid;
    }

    private static void fill(Claim[] cells, Claim claim) {
        for (int y = claim.y0(); y < claim.y1(); y++) {
            for (int x = claim.x0(); x < claim.x1(); x++) {
                cells[y * PanelGeometry.GRID + x] = claim;
            }
        }
    }

    /** Who reserves cell (cx, cy) of this block, or null. */
    public Claim claimAt(int cx, int cy) {
        if (cx < 0 || cy < 0 || cx >= PanelGeometry.GRID || cy >= PanelGeometry.GRID) {
            return null;
        }
        return grid()[cy * PanelGeometry.GRID + cx];
    }

    public boolean isFree(int x0, int y0, int x1, int y1) {
        Claim[] cells = grid();
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                if (cells[y * PanelGeometry.GRID + x] != null) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Whether every cell of {@code [x0,x1) x [y0,y1)} lies on this block's mounting surface: all of them on a board,
     * bench or console, fewer on the angled trim blocks ({@link PanelGeometry#cellUsable}, and a canopy's hood takes
     * the top row).
     */
    public boolean cellsUsable(int x0, int y0, int x1, int y1) {
        BlockState state = getBlockState();
        PanelBlock block = (PanelBlock) state.getBlock();
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                if (!block.cellUsable(state, x, y)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** All claims by other blocks on this one. */
    public List<Claim> foreignClaims() {
        return Collections.unmodifiableList(foreign);
    }

    private void structureChanged() {
        grid = null;
        renderBounds = null;
        setChanged();
        updateRedstoneOutput();
    }

    /**
     * Adds a component and reserves its cells. The caller has already verified
     * the placement ({@link PanelGroup#checkPlacement}); {@code rects} are the
     * per-block rectangles it returned.
     */
    PanelComponent addComponent(ComponentType type, int x, int y, Footprint footprint, String label,
                                List<PanelGroup.Rect> rects) {
        dev.bwr.mod.advancement.PlantMilestones.beginPanelEdit();
        try {
            PanelComponent component = new PanelComponent(nextId++, type, x, y, footprint, label);
            owned.add(component);
            attachData(component);
            type.onPlaced(component);
            structureChanged();
            for (PanelGroup.Rect rect : rects) {
                if (rect.pos().equals(worldPosition)) {
                    continue;
                }
                if (level.getBlockEntity(rect.pos()) instanceof PanelBlockEntity other) {
                    other.foreign.add(new Claim(worldPosition, component.id(), rect.x0(), rect.y0(), rect.x1(), rect.y1()));
                    other.structureChanged();
                }
            }
            resample(component, false);
            dev.bwr.mod.advancement.PlantMilestones.panelChanged(this);
            return component;
        } finally {
            dev.bwr.mod.advancement.PlantMilestones.endPanelEdit();
        }
    }

    /** Removes a component and releases every cell it reserved, here and in neighbouring blocks. */
    PanelComponent removeComponent(int id) {
        PanelComponent component = component(id);
        if (component == null) {
            return null;
        }
        dev.bwr.mod.advancement.PlantMilestones.beginPanelEdit();
        try {
            // A control somebody is holding must be let go BEFORE it leaves `owned` (and before its sinks are lost with it):
            // the command it holds lives in the plant device and would otherwise never be released.
            releaseHeld(component);
            owned.remove(component);
            dev.bwr.mod.panel.component.AnnunciatorGroups.linksChanged(this);
            structureChanged();
            for (BlockPos pos : coverage(component)) {
                if (!pos.equals(worldPosition) && level.isLoaded(pos) && level.getBlockEntity(pos) instanceof PanelBlockEntity other) {
                    other.releaseClaims(worldPosition, id);
                }
            }
            if (!level.isClientSide() && component.outputCount() > 0) {
                // Anything reading this component's outputs now reads "no signal".
                PanelWiring.dropReaders(this, worldPosition, id);
            }
            dev.bwr.mod.advancement.PlantMilestones.panelChanged(this);
            return component;
        } finally {
            dev.bwr.mod.advancement.PlantMilestones.endPanelEdit();
        }
    }

    /**
     * Every block position a component owned here covers, anchor first. Derived
     * from the footprint and the panel style alone (not from the cached group),
     * so it is still right while a neighbouring block is being removed.
     */
    public List<BlockPos> coverage(PanelComponent component) {
        int spanX = (component.x() + component.w() + PanelGeometry.GRID - 1) / PanelGeometry.GRID;
        int spanY = (component.y() + component.h() + PanelGeometry.GRID - 1) / PanelGeometry.GRID;
        PanelType type = panelType();
        Direction facing = facing();
        List<BlockPos> covered = new ArrayList<>(spanX * spanY);
        BlockPos rowStart = worldPosition;
        for (int j = 0; j < spanY && rowStart != null; j++) {
            BlockPos pos = rowStart;
            for (int i = 0; i < spanX; i++) {
                covered.add(pos);
                pos = PanelType.nextColumn(pos, facing);
            }
            rowStart = type.nextRow(rowStart, facing);
        }
        return covered;
    }

    /** Drops claims held by {@code (owner, id)} on this block. */
    void releaseClaims(BlockPos owner, int id) {
        if (foreign.removeIf(claim -> claim.owner().equals(owner) && claim.id() == id)) {
            structureChanged();
        }
    }

    // ---- mimic layer

    public List<MimicPath> mimicPaths() {
        return mimicView;
    }

    public int mimicCount() {
        return mimic.size();
    }

    public int mimicRevision() {
        return mimicRevision;
    }

    /** This block's copy with that local id, or null. */
    public MimicPath mimicPath(int localId) {
        for (MimicPath path : mimic) {
            if (path.localId() == localId) {
                return path;
            }
        }
        return null;
    }

    /** This block's copy of the path with that shared id, or null. */
    public MimicPath mimicByPathId(long pathId) {
        for (MimicPath path : mimic) {
            if (path.pathId() == pathId) {
                return path;
            }
        }
        return null;
    }

    /** Adds a copy of a path (points in this block's cell space). The caller checked the limits and syncs. */
    public MimicPath addMimicPath(long pathId, int[] points, MimicStyle style) {
        MimicPath path = new MimicPath(pathId, nextMimicId++, points, style);
        mimic.add(path);
        mimicChanged();
        PanelSampler.track(this);
        return path;
    }

    /** Removes this block's copy of the path; returns whether there was one. */
    public boolean removeMimicPath(long pathId) {
        boolean removed = mimic.removeIf(path -> path.pathId() == pathId);
        if (removed) {
            mimicChanged();
            PanelSampler.track(this);
        }
        return removed;
    }

    /** Removes every path in this block; returns how many there were. */
    public int clearMimicPaths() {
        int count = mimic.size();
        if (count > 0) {
            mimic.clear();
            mimicChanged();
            PanelSampler.track(this);
        }
        return count;
    }

    /** A path was added, removed, restyled or rebound: the saved form and the client mesh are stale. */
    public void mimicChanged() {
        mimicRevision++;
        setChanged();
    }

    /** Server: reads the path's input now and stores it; changes go out as an ordinary value delta. */
    public void resampleMimic(MimicPath path) {
        if (level == null || level.isClientSide()) {
            return;
        }
        setMimicValue(path, path.bound()
                ? path.source().sample(new InputSource.SampleContext(level, this, null, 0)) : Double.NaN);
        PanelSampler.track(this);
    }

    private void setMimicValue(MimicPath path, double value) {
        if (path.storeValue(value)) {
            queue(new ValueDelta(-path.localId(), false, 0, value));
        }
    }

    private boolean hasLiveMimic() {
        for (MimicPath path : mimic) {
            if (path.source().isLive()) {
                return true;
            }
        }
        return false;
    }

    // ---- ownership consistency (see PanelConsistency)

    Set<Long> awaitedChunks() {
        return awaitedChunks;
    }

    /**
     * The per-block rectangles an owned component should occupy, anchor block first, derived from the footprint
     * alone; null when the panel style has no block where part of the footprint would have to go.
     */
    List<PanelGroup.Rect> footprintRects(PanelComponent component) {
        int spanX = (component.x() + component.w() + PanelGeometry.GRID - 1) / PanelGeometry.GRID;
        int spanY = (component.y() + component.h() + PanelGeometry.GRID - 1) / PanelGeometry.GRID;
        List<BlockPos> covered = coverage(component);
        if (covered.size() < spanX * spanY) {
            return null;
        }
        List<PanelGroup.Rect> rects = new ArrayList<>(covered.size());
        for (int index = 0; index < covered.size(); index++) {
            int i = index % spanX;
            int j = index / spanX;
            rects.add(new PanelGroup.Rect(covered.get(index),
                    Math.max(component.x() - i * PanelGeometry.GRID, 0),
                    Math.max(component.y() - j * PanelGeometry.GRID, 0),
                    Math.min(component.x() + component.w() - i * PanelGeometry.GRID, PanelGeometry.GRID),
                    Math.min(component.y() + component.h() - j * PanelGeometry.GRID, PanelGeometry.GRID)));
        }
        return rects;
    }

    /**
     * Server: repairs claim/ownership mismatches left by a block removed while the other half's chunk was not
     * loaded. Never loads a chunk; a position in an unloaded chunk defers the decision until it loads.
     * Idempotent: a second run over a consistent state changes and drops nothing.
     *
     * <p>Owner side: a straddling component whose covered block is loaded but is not a panel block of the same
     * type and facing (so not in the same group), or does not hold the matching {@link Claim}, is removed and
     * its item dropped, as the wrench would. Covered side: a foreign claim whose owner is loaded but does not
     * own that component covering this cell is dropped silently (the owner already dealt with the item).
     *
     * @return whether anything was repaired
     */
    public boolean verifyConsistency() {
        if (!(level instanceof ServerLevel server) || isRemoved()) {
            return false;
        }
        PanelConsistency.forget(this);
        boolean repaired = false;
        for (PanelComponent component : new ArrayList<>(owned)) {
            List<PanelGroup.Rect> rects = footprintRects(component);
            boolean invalid = rects == null;
            for (int i = 1; !invalid && i < rects.size(); i++) {
                PanelGroup.Rect rect = rects.get(i);
                if (!server.isLoaded(rect.pos())) {
                    PanelConsistency.await(this, server, ChunkPos.asLong(rect.pos()));
                    continue;
                }
                BlockState state = server.getBlockState(rect.pos());
                invalid = !(state.getBlock() instanceof PanelBlock block)
                        || block.panelType(state) != panelType()
                        || state.getValue(PanelBlock.FACING) != facing()
                        || !(server.getBlockEntity(rect.pos()) instanceof PanelBlockEntity other)
                        || !other.foreign.contains(new Claim(worldPosition, component.id(),
                                rect.x0(), rect.y0(), rect.x1(), rect.y1()));
            }
            if (invalid) {
                PanelComponent removed = removeComponent(component.id());
                if (removed != null) {
                    dropItem(removed);
                    syncCoverage(removed, null);
                    repaired = true;
                }
            }
        }
        boolean claimsChanged = false;
        for (Claim claim : new ArrayList<>(foreign)) {
            if (!server.isLoaded(claim.owner())) {
                PanelConsistency.await(this, server, ChunkPos.asLong(claim.owner()));
                continue;
            }
            boolean valid = false;
            if (server.getBlockEntity(claim.owner()) instanceof PanelBlockEntity ownerBe && !ownerBe.isRemoved()) {
                PanelComponent component = ownerBe.component(claim.id());
                List<PanelGroup.Rect> rects = component == null ? null : ownerBe.footprintRects(component);
                if (rects != null) {
                    for (PanelGroup.Rect rect : rects) {
                        if (rect.pos().equals(worldPosition) && rect.x0() == claim.x0() && rect.y0() == claim.y0()
                                && rect.x1() == claim.x1() && rect.y1() == claim.y1()) {
                            valid = true;
                            break;
                        }
                    }
                }
            }
            if (!valid) {
                foreign.remove(claim);
                claimsChanged = true;
            }
        }
        if (claimsChanged) {
            structureChanged();
            syncFull();
            repaired = true;
        }
        return repaired;
    }

    // ---- server-side item drops

    /** The item that places {@code component} again, set to the same footprint; empty if the type is unknown. */
    public static ItemStack stackFor(PanelComponent component) {
        ComponentType type = component.type();
        if (type == null || type.itemFor(component) == net.minecraft.world.item.Items.AIR) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = new ItemStack(type.itemFor(component));
        int variant = type.footprints().indexOf(type.sizeOf(component));
        if (variant >= 0) {
            // Always stored, also for index 0: a bare stack starts at the real size, not at the first entry.
            stack.set(BwrDataComponents.COMPONENT_VARIANT.get(), variant);
        }
        return stack;
    }

    /** Spawns the component's item just in front of its face. */
    void dropItem(PanelComponent component) {
        if (!(level instanceof ServerLevel server)) {
            return;
        }
        ItemStack stack = stackFor(component);
        if (stack.isEmpty()) {
            LOGGER.warn("Panel component {} at {} has an unknown type; nothing to drop", component.id(), worldPosition);
            return;
        }
        PanelGeometry.Frame frame = PanelGeometry.frame(this);
        double cu = component.x() + component.w() / 2.0;
        double cv = component.y() + component.h() / 2.0;
        double x = worldPosition.getX() + frame.x(cu, cv, 4.0);
        double y = worldPosition.getY() + frame.y(cu, cv, 4.0);
        double z = worldPosition.getZ() + frame.z(cu, cv, 4.0);
        ItemEntity entity = new ItemEntity(server, x, y, z, stack);
        entity.setDefaultPickUpDelay();
        server.addFreshEntity(entity);
        for (ItemStack extra : component.type().extraDrops(component)) {
            ItemEntity more = new ItemEntity(server, x, y, z, extra);
            more.setDefaultPickUpDelay();
            server.addFreshEntity(more);
        }
    }

    /**
     * Removes this block's components and every claim on it, dropping the items
     * of everything lost. Called while the block is being removed, before its
     * group is torn down.
     */
    void releaseEverything() {
        if (!(level instanceof ServerLevel server)) {
            return;
        }
        for (PanelComponent component : new ArrayList<>(owned)) {
            PanelComponent removed = removeComponent(component.id());
            if (removed != null) {
                dropItem(removed);
                syncCoverage(removed, worldPosition);
            }
        }
        for (Claim claim : new ArrayList<>(foreign)) {
            if (server.isLoaded(claim.owner()) && server.getBlockEntity(claim.owner()) instanceof PanelBlockEntity owner) {
                PanelComponent removed = owner.removeComponent(claim.id());
                if (removed != null) {
                    owner.dropItem(removed);
                    owner.syncCoverage(removed, worldPosition);
                }
            }
        }
        foreign.clear();
        structureChanged();
    }

    // ---- live values

    /**
     * Pushes a value into an input (server). The only supported way for the
     * wiring layer to set inputs: stores it, queues a delta for watching
     * clients and lets the type react.
     */
    public boolean setInput(PanelComponent component, int index, double value) {
        if (!component.storeInput(index, value)) {
            return false;
        }
        if (component.type() != null) {
            component.type().inputChanged(component, index);
            if (component.data().consumeLatchedChange()) {
                setChanged(); // a type latched something because of this input (an annunciator going into alarm)
            }
        }
        queue(new ValueDelta(component.id(), false, index, value));
        if (component.type() != null && level instanceof ServerLevel server) {
            component.type().inputsChanged(server, this, component, quiet > 0);
        }
        return true;
    }

    /**
     * Sets an output like {@link #setOutput} and tells the listeners even when the value did not change: a button that
     * selects, whose every press is a command (pressing the rod that is already the output's value again).
     */
    public void pressOutput(PanelComponent component, int index, double value) {
        if (!setOutput(component, index, value) && level instanceof ServerLevel server) {
            PanelBus.fireOutput(server, this, component, index, value);
        }
    }

    /** Sets an output of an input component (server) and tells {@link PanelBus} listeners. */
    public boolean setOutput(PanelComponent component, int index, double value) {
        if (!component.storeOutput(index, value)) {
            return false;
        }
        if (component.type() != null) {
            component.type().valuesChanged(component);
        }
        queue(new ValueDelta(component.id(), true, index, value));
        if (level instanceof ServerLevel server) {
            PanelBus.fireOutput(server, this, component, index, value);
        }
        return true;
    }

    private void queue(ValueDelta delta) {
        if (level == null || level.isClientSide()) {
            return;
        }
        pending.add(delta);
        PanelSync.markDirty(this);
    }

    List<ValueDelta> drainDeltas() {
        List<ValueDelta> drained = new ArrayList<>(pending);
        pending.clear();
        return drained;
    }

    // ---- bulk content (displays): see ComponentData#drainPatch

    /** Links a component's data to this block entity: clock, size, and the way to report content changes. */
    private void attachData(PanelComponent component) {
        if (component.data() == null) {
            return;
        }
        component.data().attach(new ComponentData.Host() {
            @Override
            public long gameTime() {
                return level == null ? 0L : level.getGameTime();
            }

            @Override
            public int cellsWide() {
                return component.w();
            }

            @Override
            public int cellsHigh() {
                return component.h();
            }

            @Override
            public void touch() {
                component.touch();
            }

            @Override
            public void contentChanged() {
                if (level == null || level.isClientSide()) {
                    return;
                }
                if (!contentDirty.contains(component)) {
                    contentDirty.add(component);
                }
                setChanged();
                PanelSync.markDirty(PanelBlockEntity.this);
            }
        });
    }

    /** Server: whether a content patch is queued for this block (read-only, for tests). */
    public boolean contentPending() {
        return !contentDirty.isEmpty();
    }

    /** Server: takes the content patches queued since the last call. */
    List<ContentPatch> drainContent() {
        if (contentDirty.isEmpty()) {
            return List.of();
        }
        List<ContentPatch> patches = new ArrayList<>(contentDirty.size());
        for (PanelComponent component : contentDirty) {
            byte[] bytes = component.data().drainPatch();
            if (bytes != null && bytes.length <= ComponentData.MAX_PATCH) {
                patches.add(new ContentPatch(component.id(), bytes));
            }
        }
        contentDirty.clear();
        return patches;
    }

    /** Client: applies a received content patch. */
    public void applyContent(int id, byte[] bytes) {
        PanelComponent component = component(id);
        if (component != null && component.data() != null) {
            component.data().applyPatch(bytes);
        }
    }

    /** Client: applies a received delta. */
    public void applyDelta(ValueDelta delta) {
        if (delta.id() < 0) {
            // A negative id addresses a mimic path (-localId); its value only changes how the dynamic pass draws it.
            MimicPath path = mimicPath(-delta.id());
            if (path != null) {
                path.storeValue(delta.value());
            }
            return;
        }
        PanelComponent component = component(delta.id());
        if (component == null) {
            return;
        }
        boolean changed = delta.output() ? component.storeOutput(delta.index(), delta.value())
                : component.storeInput(delta.index(), delta.value());
        if (changed && component.type() != null) {
            if (delta.output()) {
                component.type().valuesChanged(component);
            } else {
                component.type().inputChanged(component, delta.index());
            }
        }
    }

    /** Whether any input of any owned component is re-sampled by the group sampler (plant signal, redstone). */
    public boolean hasLiveInputs() {
        for (PanelComponent component : owned) {
            for (int i = 0; i < component.inputCount(); i++) {
                if (component.source(i).isLive()) {
                    return true;
                }
            }
            if (component.type() != null && component.type().keepsSampling(component)) {
                return true;
            }
        }
        return hasLiveMimic();
    }

    /** Server: re-reads every live input and stores changes (queued as deltas). Called by {@link PanelSampler}. */
    public void sampleLive() {
        sampleLive(false);
    }

    /** A neighbouring block changed: re-read only the redstone inputs. */
    public void redstoneNeighbourChanged() {
        sampleLive(true);
    }

    private void sampleLive(boolean redstoneOnly) {
        if (level == null || level.isClientSide()) {
            return;
        }
        // The horn and bell edges of every tile that changed in this sample are acted on once at the end, not once per input.
        dev.bwr.mod.panel.component.AnnunciatorGroups.batch(() -> sampleLiveNow(redstoneOnly));
    }

    private void sampleLiveNow(boolean redstoneOnly) {
        for (PanelComponent component : owned) {
            for (int i = 0; i < component.inputCount(); i++) {
                InputSource source = component.source(i);
                if (source.isLive() && (!redstoneOnly || source instanceof RedstoneSource)) {
                    setInput(component, i, source.sample(new InputSource.SampleContext(level, this, component, i)));
                }
            }
            if (!redstoneOnly && component.data() != null) {
                component.data().sampleContent(level, this, component);
            }
        }
        if (!redstoneOnly) {
            for (MimicPath path : mimic) {
                if (path.source().isLive()) {
                    setMimicValue(path, path.source().sample(new InputSource.SampleContext(level, this, null, 0)));
                }
            }
        }
    }

    // ---- redstone output

    /** Strength (0..15) emitted from the back face: the strongest redstone sink among the owned outputs. */
    public int redstonePower() {
        if (redstoneOut < 0) {
            redstoneOut = computeRedstone();
        }
        return redstoneOut;
    }

    private int computeRedstone() {
        int best = 0;
        for (PanelComponent component : owned) {
            for (int output = 0; output < component.outputCount(); output++) {
                for (var sink : component.sinks(output)) {
                    if (sink instanceof RedstoneSink redstone) {
                        best = Math.max(best, redstone.strength(component.output(output)));
                    }
                }
            }
        }
        return best;
    }

    /** Server: recomputes the emitted strength and, if it changed, updates the block behind (like a repeater). */
    public void updateRedstoneOutput() {
        if (level == null || level.isClientSide()) {
            return;
        }
        int before = redstoneOut;
        redstoneOut = computeRedstone();
        if (before >= 0 && before != redstoneOut && !goingAway && getBlockState().getBlock() instanceof PanelBlock block
                && dev.bwr.mod.world.LoadedWorld.available(level, worldPosition.relative(facing().getOpposite()))) {
            // Never while this panel is being removed or unloaded, and never into a chunk that is not there: a neighbour update reads
            // the block behind and its neighbours, and a read of an unloaded chunk loads it again from inside the chunk unload.
            PanelBlock.notifyBack(level, worldPosition, block, facing());
        }
    }

    /**
     * Re-reads every source of {@code component} and stores the results. With
     * {@code notify} the changes are queued as deltas (a config edit); without,
     * not (initial load, where clients get the values in the full state).
     */
    public void resample(PanelComponent component, boolean notify) {
        resample(component, notify, null);
    }

    /**
     * Like {@link #resample(PanelComponent, boolean)}, but with {@code quietPorts} only the inputs it accepts are re-read "quietly"
     * (a rebind: no horn); every other input is stored as a live change, so a real alarm on another tile of an annunciator box that
     * happens in that moment still sounds. {@code null} means every input is quiet.
     */
    public void resample(PanelComponent component, boolean notify, java.util.function.IntPredicate quietPorts) {
        if (level == null || level.isClientSide()) {
            return;
        }
        if (notify) dev.bwr.mod.advancement.PlantMilestones.beginPanelEdit();
        quiet++; // a re-read (rebind, config edit, a wired component back) is not a live change: see ComponentType#inputsChanged
        try {
            for (int i = 0; i < component.inputCount(); i++) {
                InputSource source = component.source(i);
                double value = source.sample(new InputSource.SampleContext(level, this, component, i));
                if (notify) {
                    if (quietPorts != null && !quietPorts.test(i)) {
                        int held = quiet;
                        quiet = 0;
                        try {
                            setInput(component, i, value);
                        } finally {
                            quiet = held;
                        }
                    } else {
                        setInput(component, i, value);
                    }
                } else {
                    component.storeInput(i, value);
                }
            }
            if (component.data() != null) {
                component.data().sampleContent(level, this, component);
            }
            PanelSampler.track(this);
            if (notify) dev.bwr.mod.advancement.PlantMilestones.panelChanged(this);
        } finally {
            quiet--;
            if (notify) dev.bwr.mod.advancement.PlantMilestones.endPanelEdit();
        }
    }

    /** Re-sends the state of every block a removed component covered, except {@code skip} (a block going away). */
    void syncCoverage(PanelComponent component, BlockPos skip) {
        for (BlockPos pos : coverage(component)) {
            if (!pos.equals(skip) && level.isLoaded(pos) && level.getBlockEntity(pos) instanceof PanelBlockEntity be) {
                be.syncFull();
            }
        }
    }

    /**
     * Server: a component's content (text, pixels) changed outside the normal input/output paths, e.g. from
     * CC. Marks it for redraw and queues one coalesced full-state sync for the end of the tick.
     */
    public void displayChanged(PanelComponent component) {
        component.touch();
        setChanged();
        // Displays that patch their content already queued one through contentChanged(); a full resend
        // of a graphic display's framebuffer every tick a program draws would be wasted traffic.
        if (component.data().syncsByPatch()) {
            return;
        }
        if (level != null && !level.isClientSide()) {
            PanelSync.markDisplayDirty(this);
        }
    }

    /** Re-sends this block's whole state to everyone watching it. */
    public void syncFull() {
        setChanged();
        renderBounds = null;
        if (level instanceof ServerLevel server) {
            PanelSync.sendFull(server, this);
        }
    }

    // ---- persistence

    /** The versioned save form; {@code network} adds live values for the client. */
    public CompoundTag savePanel(boolean network) {
        return savePanel(network, null);
    }

    /** {@link #savePanel(boolean)}; with a registry lookup a component also saves what needs one (a key left in a Mode Switch, whole). */
    public CompoundTag savePanel(boolean network, HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Version", SAVE_VERSION);
        tag.putInt("NextId", nextId);
        ListTag components = new ListTag();
        for (PanelComponent component : owned) {
            CompoundTag entry = network ? component.saveWithValues() : component.save(registries);
            if (network) {
                dev.bwr.mod.panel.wiring.MeasuresCheck.annotate(level, this, component, entry);
            }
            components.add(entry);
        }
        tag.put("Components", components);
        ListTag claims = new ListTag();
        for (Claim claim : foreign) {
            CompoundTag entry = new CompoundTag();
            entry.putInt("Ox", claim.owner().getX());
            entry.putInt("Oy", claim.owner().getY());
            entry.putInt("Oz", claim.owner().getZ());
            entry.putInt("Id", claim.id());
            entry.putInt("X0", claim.x0());
            entry.putInt("Y0", claim.y0());
            entry.putInt("X1", claim.x1());
            entry.putInt("Y1", claim.y1());
            claims.add(entry);
        }
        tag.put("Claims", claims);
        if (!mimic.isEmpty()) {
            // Written only when there are paths, so a panel without any saves exactly as before.
            ListTag paths = new ListTag();
            for (MimicPath path : mimic) {
                paths.add(path.save(network));
            }
            tag.put("MimicPaths", paths);
            tag.putInt("NextMimicId", nextMimicId);
        } else if (nextMimicId > 1) {
            // The counter never goes back: an emptied layer must not hand out an id a stale request may still name.
            tag.putInt("NextMimicId", nextMimicId);
        }
        machineList.save(tag);
        return tag;
    }

    /** Replaces this block's panel state with {@code tag}. Never throws on bad data. */
    public void loadPanel(CompoundTag tag) {
        loadPanel(tag, null);
    }

    /**
     * How many times this block's panel has been read from a tag (a load, or a full state packet on the client). Every such
     * read makes new component objects whose revisions start again, so a client cache keyed on ids and revisions alone would
     * take the block after an edit for the block before it: the renderer mixes this number into its cache signatures.
     */
    public int loadSerial() {
        return loadSerial;
    }

    private int loadSerial;

    /** {@link #loadPanel(CompoundTag)}, reading what needs a registry lookup too when one is given. */
    public void loadPanel(CompoundTag tag, HolderLookup.Provider registries) {
        loadSerial++;
        owned.clear();
        foreign.clear();
        contentDirty.clear();
        int version = tag.getInt("Version");
        if (version > SAVE_VERSION) {
            LOGGER.warn("Panel at {} was saved by a newer version ({} > {}); loading what is understood",
                    worldPosition, version, SAVE_VERSION);
        }
        int highest = 0;
        ListTag components = tag.getList("Components", Tag.TAG_COMPOUND);
        for (int i = 0; i < components.size(); i++) {
            PanelComponent component = PanelComponent.load(components.getCompound(i), registries);
            owned.add(component);
            attachData(component);
            highest = Math.max(highest, component.id());
        }
        ListTag claims = tag.getList("Claims", Tag.TAG_COMPOUND);
        for (int i = 0; i < claims.size(); i++) {
            CompoundTag entry = claims.getCompound(i);
            int x0 = Math.max(0, Math.min(PanelGeometry.GRID, entry.getInt("X0")));
            int y0 = Math.max(0, Math.min(PanelGeometry.GRID, entry.getInt("Y0")));
            int x1 = Math.max(x0, Math.min(PanelGeometry.GRID, entry.getInt("X1")));
            int y1 = Math.max(y0, Math.min(PanelGeometry.GRID, entry.getInt("Y1")));
            foreign.add(new Claim(new BlockPos(entry.getInt("Ox"), entry.getInt("Oy"), entry.getInt("Oz")),
                    entry.getInt("Id"), x0, y0, x1, y1));
        }
        nextId = Math.max(tag.getInt("NextId"), highest + 1);
        loadMimic(tag);
        machineList.load(tag);
        grid = null;
        renderBounds = null;
        for (PanelComponent component : owned) {
            if (component.type() != null) {
                component.type().onLoaded(component);
            }
        }
        dev.bwr.mod.panel.wiring.PanelNetworkIndex.invalidate(); // the wrench's client side reverse index follows state packets
        dev.bwr.mod.panel.component.AnnunciatorGroups.linksChanged(this); // and so does the list of blocks with an annunciator panel link
    }

    /** Reads the mimic layer of a saved or network form; a panel saved without one has none. */
    private void loadMimic(CompoundTag tag) {
        mimic.clear();
        int highest = 0;
        ListTag paths = tag.getList("MimicPaths", Tag.TAG_COMPOUND);
        for (int i = 0; i < paths.size() && mimic.size() < dev.bwr.mod.panel.mimic.MimicOps.MAX_PATHS_PER_BLOCK; i++) {
            MimicPath path = MimicPath.load(paths.getCompound(i), highest + 1);
            if (path != null) {
                mimic.add(path);
                highest = Math.max(highest, path.localId());
            }
        }
        nextMimicId = Math.max(Math.max(1, tag.getInt("NextMimicId")), highest + 1);
        ListTag saved = new ListTag();
        for (MimicPath path : mimic) {
            saved.add(path.save(false));
        }
        if (!saved.equals(mimicSaved)) {
            mimicSaved = saved;
            mimicRevision++;
        }
    }

    /** Client: a full-state packet arrived. */
    public void applyNetworkState(CompoundTag tag) {
        loadPanel(tag);
        for (PanelComponent component : owned) {
            component.touch();
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        // An emptied block still saves its id counters, so a part placed later never gets an id an old link names.
        if (!owned.isEmpty() || !foreign.isEmpty() || !mimic.isEmpty() || nextId > 1 || nextMimicId > 1 || !machineList.isEmpty()) {
            tag.put(KEY, savePanel(false, registries));
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains(KEY, Tag.TAG_COMPOUND)) {
            loadPanel(tag.getCompound(KEY), registries);
        } else {
            loadPanel(new CompoundTag());
        }
    }

    /**
     * A newly watched chunk creates its block entities from this vanilla update tag before custom play packets
     * are handled. The separate full-state packet sent by PanelSync on ChunkWatchEvent.Sent can arrive first;
     * without the tag, its handler drops the state because this block entity does not yet exist on the client.
     * Include live values here so a player approaching an already built control room sees working instruments
     * immediately, even if the extra packet wins that race.
     */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = saveWithoutMetadata(registries);
        tag.put(KEY, savePanel(true));
        return tag;
    }

    /**
     * Called when the block entity is attached to a level, on both sides, for
     * placement as well as chunk load (onLoad is not reliable for placement), so
     * this is where neighbouring groups learn about a new member.
     */
    @Override
    public void setLevel(Level level) {
        super.setLevel(level);
        invalidateGroups();
        if (level != null && level.isClientSide()) {
            dev.bwr.mod.panel.wiring.PanelNetworkIndex.attached(this);
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        dev.bwr.mod.advancement.PlantMilestones.loaded(this);
        dev.bwr.mod.panel.component.AnnunciatorGroups.linksChanged(this);
        invalidateGroups();
        if (level != null && !level.isClientSide()) {
            dev.bwr.mod.advancement.PlantMilestones.beginPanelEdit();
            try {
                if (!owned.isEmpty() || !foreign.isEmpty()) {
                    PanelConsistency.request(this);
                }
                for (PanelComponent component : owned) {
                    resample(component, false);
                    if (component.type() != null) {
                        component.type().valuesChanged(component); // derived state (annunciators) sees the sampled inputs
                        if (component.data().consumeLatchedChange()) {
                            setChanged();
                        }
                        if (level instanceof ServerLevel server) {
                            component.type().inputsChanged(server, this, component, true); // a load only follows, never acts
                        }
                    }
                }
                redstoneOut = computeRedstone();
                for (MimicPath path : mimic) {
                    if (path.bound()) {
                        path.storeValue(path.source().sample(new InputSource.SampleContext(level, this, null, 0)));
                    }
                }
                PanelSampler.track(this);
                for (PanelComponent component : owned) {
                    if (component.outputCount() > 0) {
                        PanelWiring.refreshReaders(this, worldPosition, component.id());
                    }
                }
                dev.bwr.mod.advancement.PlantMilestones.panelChanged(this);
            } finally {
                dev.bwr.mod.advancement.PlantMilestones.endPanelEdit();
            }
        }
    }

    /**
     * A control somebody is holding down (a pushbutton on {@code selected_rod_withdraw_continuous}, a spring return switch
     * on a handle position) is let go by {@code PanelTimers} a moment after the last press; but that timer is dropped for a
     * panel whose chunk is no longer loaded, and what the control commanded lives in the plant device, which may be in a
     * chunk that stays loaded. So when the panel goes (its chunk unloads, or the block is removed) it lets go of whatever is
     * still held, the way the timer would have, and the release reaches the plant. Server only; never loads a chunk.
     */
    private void releaseHeldControls() {
        goingAway = true; // the releases below must not send neighbour updates (see updateRedstoneOutput)
        if (!(level instanceof ServerLevel) || owned.isEmpty()) {
            return;
        }
        for (PanelComponent component : new ArrayList<>(owned)) {
            releaseHeld(component);
        }
    }

    /** Not saved: set when this block entity is being removed or its chunk unloaded; it sends no neighbour updates from then on. */
    private boolean goingAway;

    /**
     * Lets go of one component if it is a held control with a non-zero output: cancels its fail-safe timer and sends it
     * RELEASE, so what it commanded (through its sinks) is released too. Call it before the component leaves the panel
     * or loses its sinks, since a RELEASE sent afterwards reaches nothing. Server only; a no-op for anything else.
     */
    public void releaseHeld(PanelComponent component) {
        if (!(level instanceof ServerLevel server)) {
            return;
        }
        ComponentType type = component.type();
        if (type == null || !type.holdable()) {
            return;
        }
        boolean held = false;
        for (int i = 0; i < component.outputCount(); i++) {
            held |= component.output(i) != 0.0;
        }
        if (held) {
            PanelTimers.cancel(server, worldPosition, component.id());
            type.operate(new ComponentType.OperateContext(server, null, this, component),
                    dev.bwr.mod.panel.component.OperateAction.RELEASE, 0.0);
        }
    }

    @Override
    public void setRemoved() {
        releaseHeldControls();
        dev.bwr.mod.advancement.PlantMilestones.unloaded(this);
        super.setRemoved();
        PanelSampler.untrack(this);
        PanelConsistency.forget(this);
        invalidateGroups();
        dev.bwr.mod.panel.wiring.CcPortBridge.panelRemoved(this);
        dev.bwr.mod.panel.component.AnnunciatorGroups.forget(this);
        if (level != null && level.isClientSide()) {
            dev.bwr.mod.panel.wiring.PanelNetworkIndex.detached(this);
        }
    }

    @Override
    public void onChunkUnloaded() {
        releaseHeldControls();
        dev.bwr.mod.advancement.PlantMilestones.unloaded(this);
        super.onChunkUnloaded();
        dev.bwr.mod.panel.component.AnnunciatorGroups.forget(this);
        dev.bwr.mod.panel.wiring.CcPortBridge.panelRemoved(this);
        if (level != null && level.isClientSide()) {
            dev.bwr.mod.panel.wiring.PanelNetworkIndex.detached(this);
        }
    }

    // ---- rendering support (common code, no client classes)

    /** World-space box containing the block and every component it owns, including parts straddling into neighbours. */
    public AABB renderBounds() {
        if (renderBounds == null) {
            AABB bounds = new AABB(worldPosition);
            PanelGeometry.Frame frame = PanelGeometry.frame(this);
            for (PanelComponent component : owned) {
                for (int corner = 0; corner < 8; corner++) {
                    double cu = component.x() + ((corner & 1) == 0 ? 0 : component.w());
                    double cv = component.y() + ((corner & 2) == 0 ? 0 : component.h());
                    double cz = (corner & 4) == 0 ? 0 : 16;
                    bounds = bounds.minmax(new AABB(worldPosition.getX() + frame.x(cu, cv, cz),
                            worldPosition.getY() + frame.y(cu, cv, cz),
                            worldPosition.getZ() + frame.z(cu, cv, cz),
                            worldPosition.getX() + frame.x(cu, cv, cz),
                            worldPosition.getY() + frame.y(cu, cv, cz),
                            worldPosition.getZ() + frame.z(cu, cv, cz)));
                }
            }
            renderBounds = bounds.inflate(0.05);
        }
        return renderBounds;
    }

    /** Debug aid for tests: a copy of the owned component ids. */
    int[] ownedIds() {
        return owned.stream().mapToInt(PanelComponent::id).toArray();
    }

    @Override
    public String toString() {
        return "PanelBlockEntity" + worldPosition + Arrays.toString(ownedIds());
    }

    /** Level accessor kept for package neighbours that cannot see the protected field. */
    Level world() {
        return level;
    }
}
