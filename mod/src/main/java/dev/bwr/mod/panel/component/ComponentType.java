package dev.bwr.mod.panel.component;

import dev.bwr.mod.panel.PanelBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.Set;

/**
 * A kind of panel component: the single object that defines everything common
 * (non-client) about, say, a lamp. There is exactly one instance per kind,
 * registered in {@link ComponentTypes}; instances of the kind on a panel are
 * {@link PanelComponent}s carrying a {@link ComponentData} made by
 * {@link #createData()}.
 *
 * <h2>How to add a component type</h2>
 * <ol>
 *   <li>Write a {@link ComponentData} subclass: config fields + latched state,
 *       {@code save}/{@code load} (see {@code LampData}).</li>
 *   <li>Subclass this: id, {@link #footprints()}, {@link #createData()},
 *       {@link #configSchema()}, port lists, and the interaction hooks you
 *       need. Input components override {@link #operate} and/or {@link #use}
 *       and call {@code ctx.setOutput(i, v)}; output components read
 *       {@code component.input(i)} when drawing.</li>
 *   <li>Register it in {@link ComponentTypes} (one line).</li>
 *   <li>Register its item in {@code BwrItems} (one line, a
 *       {@link ComponentItem} with the same id), then add the item model, lang
 *       keys {@code item.bwr.<id>} / {@code component.bwr.<id>}, and a recipe.
 *       {@code tools-audit-assets.py} and the {@code ComponentRegistryTests}
 *       GameTest fail if any of these is missing.</li>
 *   <li>Client: write a {@code ComponentModel} and register it in
 *       {@code ComponentModels} under the same id. Until then the type draws a
 *       generic grey slab. A baked Blender model replaces the procedural body
 *       by registering a different {@code ComponentModel} for the id; nothing
 *       here changes.</li>
 *   <li>Add the type to the save/reload GameTest.</li>
 * </ol>
 *
 * <h2>Rules</h2>
 * <ul>
 *   <li>Types are stateless singletons. All per-instance state is in
 *       {@link ComponentData} (saved) or {@link PanelComponent} live values.</li>
 *   <li>Never act on the plant automatically. A type may only change outputs in
 *       response to a player ({@link #operate}, {@link #use}); sinks are wired
 *       later by the binding layer.</li>
 *   <li>Everything here runs on the server unless marked; the client only
 *       draws. Do not store client-only objects in {@link ComponentData}.</li>
 * </ul>
 */
public abstract class ComponentType {
    private final ResourceLocation id;

    protected ComponentType(ResourceLocation id) {
        this.id = id;
    }

    public final ResourceLocation id() {
        return id;
    }

    /** {@code component.bwr.<path>}: display name of the type. */
    public String translationKey() {
        return "component." + id.getNamespace() + "." + id.getPath();
    }

    /**
     * Sizes the item can be placed at, in cells. Index 0 is the fallback default;
     * a new stack starts at the real size if the type has one ({@link #realSizes}), else at its baked variant's
     * preferred index. The
     * item remembers an index; right-clicking air with it cycles. A footprint
     * may never exceed {@link Footprint#MAX_CELLS} either way.
     *
     * <p>Sizes are in cells (1/16 block), chosen so a component reads from a few
     * blocks away: about 6 x 6 for a pushbutton, 12 x 12 for a dial. A list may
     * change between versions: a saved component keeps the width and height it
     * was placed with even when that footprint is no longer listed, and its item
     * then drops at the default size.
     */
    public abstract List<Footprint> footprints();

    /**
     * How many of the LAST footprints in {@link #footprints()} are real sizes (what the part measures on a real
     * board, rounded to whole cells; see CONTROL-PANELS.md). The first of them is where a new, unconfigured item
     * starts; the rest are the other real sizes. 0 for a type that has no real size (recorders, displays, mimic
     * pieces), which then starts at index 0 or its model's preferred size. They are appended so that the indices
     * stored in item stacks never move.
     */
    public int realSizes() {
        return 0;
    }

    /**
     * How many sizes were appended to the list after the real sizes (sizes added later, for example the alpha.60 size
     * table). The real sizes are then the {@link #realSizes()} entries before them rather than the very last ones. 0 for
     * a type whose list still ends with its real sizes.
     */
    public int appendedSizes() {
        return 0;
    }

    /** The index of the first real size on the list: the real sizes are the {@link #realSizes()} entries before the appended ones. */
    public final int firstRealIndex() {
        return footprints().size() - appendedSizes() - realSizes();
    }

    /**
     * The footprint indices that are retired: still on the list (so a stack holding the index still places that size and a
     * placed component keeps it) but no longer offered by the size picker or by cycling, see {@link Footprints}. None by default.
     */
    public Set<Integer> retiredFootprints() {
        return Set.of();
    }

    /**
     * The size a new item of this type starts at when it has real sizes, else null: twice the real size of the part in
     * each dimension (the real sizes themselves stay on the list, to cycle to or pick). A type with real sizes overrides
     * this with its doubled size, which is on its list; the default is the first of the real sizes.
     */
    public Footprint realDefaultFootprint() {
        int real = realSizes();
        return real <= 0 ? null : footprints().get(firstRealIndex());
    }

    /** The index a new item of this type starts at when it has real sizes, else -1. */
    public final int realDefaultIndex() {
        Footprint start = realDefaultFootprint();
        return start == null ? -1 : footprints().indexOf(start);
    }

    /**
     * The smaller side, in cells, of the smallest size that is not a real size: below it a part is a real size one,
     * and what is printed around it (the caption) is scaled down with it ({@code GaugeScale.captionFactor}).
     */
    public final int designSide() {
        List<Footprint> list = footprints();
        int side = Integer.MAX_VALUE;
        for (int i = 0; i < firstRealIndex(); i++) {
            side = Math.min(side, Math.min(list.get(i).w(), list.get(i).h()));
        }
        return side == Integer.MAX_VALUE ? 1 : side;
    }

    /**
     * The footprint indices from the smallest size to the biggest (by area, then width, then list position): the
     * order the item cycles through and the size picker lists. The list itself keeps its order, because saved item
     * stacks hold indices into it.
     */
    public final int[] sizeOrder() {
        List<Footprint> list = footprints();
        return java.util.stream.IntStream.range(0, list.size()).boxed()
                .sorted(java.util.Comparator.<Integer>comparingInt(i -> list.get(i).w() * list.get(i).h())
                        .thenComparingInt(i -> list.get(i).w()).thenComparingInt(i -> i))
                .mapToInt(Integer::intValue).toArray();
    }

    /**
     * How many blocks this type may span either way. Most types stay within 4 (64 cells); the core displays need up
     * to 8 for a full size core. The footprints it lists may not exceed it.
     */
    public int maxSpanBlocks() {
        return dev.bwr.mod.panel.PanelGeometry.MAX_SPAN_BLOCKS;
    }

    /**
     * A plant binding of input {@code inputIndex} to {@code device} is about to be made (server, after the usual
     * checks): a reason to refuse it, shown to the player, or null to allow it.
     */
    public Component refuseBinding(ServerLevel level, PanelComponent component, int inputIndex, BlockPos device) {
        return null;
    }

    /** A config edit would produce {@code proposed} (the edit merged into the current data): a reason to refuse it, or null. */
    public Component refuseConfig(ServerLevel level, PanelComponent component, CompoundTag proposed) {
        return null;
    }

    /**
     * The cells of the mounting grid a part of size {@code size} (one of {@link #footprints()}) covers. For nearly every type
     * the size is the cells; an annunciator box's size counts its tiles, and a tile is more than one cell.
     */
    public Footprint cells(Footprint size) {
        return size;
    }

    /** Whether a size of this type counts tiles and not cells ({@link #cells} then says how many cells that is): the texts that name a size say so. */
    public boolean sizedInTiles() {
        return false;
    }

    /** The size (as in {@link #footprints()}) a placed part has: the inverse of {@link #cells}. */
    public Footprint sizeOf(PanelComponent component) {
        return new Footprint(component.w(), component.h());
    }

    /** A fresh {@link ComponentData} holding the defaults. */
    public abstract ComponentData createData();

    /** A fresh {@link ComponentData} for a component about to be placed with {@code footprint}: defaults that depend on its size. */
    public ComponentData createData(Footprint footprint) {
        return createData();
    }

    /**
     * A config edit is about to be checked and applied: {@code proposed} is the edit merged into the current data and
     * may be adjusted in place (a setting that follows another one the player changed, such as a default that depends
     * on the look). Called before {@link #refuseConfig}.
     */
    public void adjustConfig(PanelComponent component, CompoundTag proposed) {
    }

    /** Editable settings; the wrench screen is generated from this and the server validates against it. */
    public List<ConfigField> configSchema() {
        return List.of();
    }

    /**
     * Inputs (values this component displays), by index. May depend on the
     * config; the framework calls {@link PanelComponent#syncPorts()} after every
     * config change.
     */
    public List<PortSpec> inputPorts(ComponentData data) {
        return List.of();
    }

    /** Outputs (values this component produces), by index. */
    public List<PortSpec> outputPorts(ComponentData data) {
        return List.of();
    }

    /** Prefix of auto-assigned labels, producing PB-1, PB-2 ... unique within the group. */
    public String labelPrefix() {
        return id.getPath().toUpperCase(java.util.Locale.ROOT).substring(0, Math.min(3, id.getPath().length()));
    }

    /**
     * A player is operating the component with a press / release / turn / set.
     * Server only, already validated (distance, permission, finite value); clamp
     * {@code value} to your own range. Return whether anything was handled.
     */
    public boolean operate(OperateContext context, OperateAction action, double value) {
        return false;
    }

    /**
     * Whether the panel sampler must keep calling {@link ComponentData#sampleContent} for this component even though
     * none of its inputs is a live source (a recorder whose channels are wired to constants or to CC still has a
     * clock to keep). Defaults to no.
     */
    public boolean keepsSampling(PanelComponent component) {
        return false;
    }

    /** Whether a bare-handed click does anything (makes the client swing the arm). Override with {@link #use}. */
    public boolean isInteractive() {
        return false;
    }

    // ---- operating hints for input components (read by the client input hook; defaults suit indicators)

    /**
     * Client: the value sent with a PRESS when the player clicks at {@code (cellX, cellY)}, measured in cells from
     * the component's top-left corner. Types use it to tell which half or which digit was clicked.
     */
    public double clickValue(PanelComponent component, double cellX, double cellY) {
        return 0.0;
    }

    /** Whether scrolling over the component sends TURN (the hotbar does not scroll while pointing at one). */
    public boolean scrollable() {
        return false;
    }

    /** Client: the value sent with a TURN for {@code notches} of scroll (positive is up) at the given cell position. */
    public double scrollValue(PanelComponent component, double cellX, double cellY, int notches) {
        return notches;
    }

    /**
     * Whether holding the use key keeps the input operated: the client repeats PRESS while the key is down and sends
     * RELEASE when it is let go (a momentary pushbutton, a spring-return switch).
     */
    public boolean holdable() {
        return false;
    }

    /** A bare-handed right-click landed on the component. Server only. */
    public InteractionResult use(UseContext context) {
        return InteractionResult.PASS;
    }

    /**
     * An input value or output value changed (both sides). Recompute derived
     * data here, never schedule ticks. Keep it cheap: it runs for every delta.
     */
    public void valuesChanged(PanelComponent component) {
    }

    /**
     * Input {@code index} just changed (both sides). Defaults to {@link #valuesChanged}; a type with many independent inputs (the
     * annunciator box) overrides it to look at that input alone.
     */
    public void inputChanged(PanelComponent component, int index) {
        valuesChanged(component);
    }

    /**
     * Server only: the panel just stored a new value in an input of {@code component} (or, with {@code quiet}, re-read its
     * inputs because the world loaded, a binding or a setting changed, or a wired component came back: a
     * {@code PanelBlockEntity.resample}). Most types ignore it and react in {@link #valuesChanged}, which has no level and no
     * owner; a type that has to act on the plant or on other components from an input (the interlock relay, which fires its
     * sinks through {@code owner.setOutput}) overrides this. With {@code quiet} it may only follow what it reads, never act.
     */
    public void inputsChanged(ServerLevel level, PanelBlockEntity owner, PanelComponent component, boolean quiet) {
    }

    /**
     * The component was just loaded from NBT or received over the network
     * (both sides). Restore {@code storeOutput} values from latched data here.
     */
    public void onLoaded(PanelComponent component) {
    }

    /**
     * A config edit from a player was just applied to {@code context.component()} (server): its data was loaded and
     * {@link #onLoaded} ran, which stores latched outputs silently. {@code outputsBefore} are the outputs from before the
     * edit. A type whose edit can move an output by itself (a latched control re-centred because Spring was switched on)
     * announces the move to the plant here, through the same output path a player's move takes. Nothing by default.
     */
    public void configured(OperateContext context, double[] outputsBefore) {
    }

    /**
     * The component was just placed on a panel (server, once, before its first sample): put any output that is not
     * zero by default in place ({@link #onLoaded} does the same for a saved one). Nothing by default.
     */
    public void onPlaced(PanelComponent component) {
    }

    /** The registered item that places this type. */
    public final Item item() {
        Item item = BuiltInRegistries.ITEM.get(id);
        return item == null ? Items.AIR : item;
    }

    /**
     * The item a removed {@code component} drops: the type's own item, unless a type has more than one (the paperless
     * recorder drops the DX1000 or the DX2000 item, by its make).
     */
    public Item itemFor(PanelComponent component) {
        return item();
    }

    /**
     * Items besides {@link #itemFor} that a removed {@code component} drops: what it was holding (the key left in a Reactor Mode
     * Switch). None by default.
     */
    public List<net.minecraft.world.item.ItemStack> extraDrops(PanelComponent component) {
        return List.of();
    }

    /** Server-side handle for {@link #operate}. */
    public record OperateContext(ServerLevel level, ServerPlayer player, PanelBlockEntity owner,
                                 PanelComponent component) {
        /** Sets an output, syncs it and notifies {@link dev.bwr.mod.panel.PanelBus} listeners. */
        public void setOutput(int index, double value) {
            owner.setOutput(component, index, value);
        }

        /** Re-sends the whole owner state to watchers; use after changing latched {@link ComponentData}. */
        public void syncFull() {
            owner.syncFull();
        }
    }

    /** Server-side handle for {@link #use}: where on the component the click landed. */
    public record UseContext(ServerLevel level, ServerPlayer player, PanelBlockEntity owner,
                             PanelComponent component, double cellX, double cellY) {
        public void setOutput(int index, double value) {
            owner.setOutput(component, index, value);
        }

        public void syncFull() {
            owner.syncFull();
        }
    }
}
