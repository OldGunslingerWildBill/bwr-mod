package dev.bwr.mod.panel.client;

import dev.bwr.mod.panel.PanelBlockEntity;
import dev.bwr.mod.panel.PanelGeometry;
import dev.bwr.mod.panel.PanelGroup;
import dev.bwr.mod.panel.component.AnnunciatorData;
import dev.bwr.mod.panel.component.AnnunciatorLogic;
import dev.bwr.mod.panel.component.AnnunciatorType;
import dev.bwr.mod.panel.component.PanelComponent;
import dev.bwr.mod.panel.model.AnnunciatorBox;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The client's view of the annunciator boxes of each panel group: which windows touch (so they draw as one grouped box,
 * see {@link AnnunciatorBox}) and whether a TEST button is held on any panel block connected to the group (the lamp
 * test: every window of the connected set flashes, whatever its annunciator group number; the set is the one the server's
 * ACK and RESET walk, {@link dev.bwr.mod.panel.component.AnnunciatorGroups#connected}). Both come from what the client
 * already has, the components of the group's loaded blocks, and nothing is sent.
 *
 * <p>Once a frame per group (the first block of the group to draw asks) the group's annunciators are folded into a
 * signature without allocating; only when it changed, a window was added, moved, resized or replaced, are the edge
 * words worked out again and written into each window's {@link RenderCache#boxEdges}. The lamp test is read on every
 * scan.
 */
public final class AnnunciatorBoxes {
    private AnnunciatorBoxes() {
    }

    /** What is known about one panel group; hung on each window's render cache so the model reads it without a lookup. */
    static final class State {
        float stamp = Float.NaN;
        long signature;
        /** Whether a TEST button of an annunciator control module (of any group number) is held on the connected set. */
        boolean testing;
        /** The panel blocks connected to the group, walked at most twice a second (the walk is up to 512 blocks). */
        List<PanelBlockEntity> connected = List.of();
        float connectedAt = Float.NaN;
    }

    private static final Map<PanelGroup, State> STATES = new WeakHashMap<>();

    /** Folds a value into a signature (the same mixing as the block buffers use, kept here so no render class loads). */
    private static long mix(long h, long value) {
        h ^= value + 0x9E3779B97F4A7C15L + (h << 6) + (h >>> 2);
        return h * 0xFF51AFD7ED558CCDL;
    }

    /** Brings the edge words of the annunciators in {@code be}'s group up to date for this frame's {@code time}; cheap when current. */
    public static void refresh(PanelBlockEntity be, float time) {
        boolean any = false;
        List<PanelComponent> own = be.owned();
        for (int i = 0; i < own.size(); i++) {
            if (own.get(i).type() instanceof AnnunciatorType) {
                any = true;
                break;
            }
        }
        if (!any) {
            return;
        }
        PanelGroup group = be.group();
        Level level = be.getLevel();
        if (group == null || level == null) {
            return;
        }
        State state = STATES.computeIfAbsent(group, key -> new State());
        if (state.stamp == time) {
            return;
        }
        state.stamp = time;
        List<BlockPos> members = group.members();
        long signature = 0x4A11C0DEL;
        int windows = 0;
        for (int m = 0; m < members.size(); m++) {
            BlockPos pos = members.get(m);
            if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof PanelBlockEntity block)) {
                continue;
            }
            List<PanelComponent> components = block.owned();
            for (int i = 0; i < components.size(); i++) {
                PanelComponent c = components.get(i);
                if (c.type() instanceof AnnunciatorType) {
                    windows++;
                    signature = mix(signature, System.identityHashCode(c));
                    signature = mix(signature, ((long) group.columnOf(pos) << 48) ^ ((long) group.rowOf(pos) << 40)
                            ^ ((long) c.x() << 24) ^ ((long) c.y() << 16) ^ ((long) c.w() << 8) ^ c.h());
                }
            }
        }
        // The lamp test reaches every panel block connected to this one, of any type and facing (a control module on the
        // desk tests the windows of the header strip above it), the annunciator panels linked to it with the Networking
        // Wrench, and every window there, whatever its group number.
        if (!(Math.abs(time - state.connectedAt) < 10.0f)) {
            state.connected = dev.bwr.mod.panel.component.AnnunciatorGroups.linkedSet(level, be.getBlockPos());
            state.connectedAt = time;
        }
        state.testing = dev.bwr.mod.panel.component.AnnunciatorGroups.testHeld(state.connected);
        if (signature == state.signature && windows > 0) {
            return;
        }
        state.signature = signature;
        rebuild(group, level, state, windows);
    }

    /** Works out the edge word of every window of the group (rare: only when the set of windows changed). */
    private static void rebuild(PanelGroup group, Level level, State state, int windows) {
        List<PanelComponent> found = new ArrayList<>(windows);
        List<AnnunciatorBox.Rect> rects = new ArrayList<>(windows);
        for (BlockPos pos : group.members()) {
            if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof PanelBlockEntity block)) {
                continue;
            }
            for (PanelComponent c : block.owned()) {
                if (c.type() instanceof AnnunciatorType type && !type.isGrid()) {
                    found.add(c);
                    rects.add(new AnnunciatorBox.Rect(group.columnOf(pos) * PanelGeometry.GRID + c.x(),
                            group.rowOf(pos) * PanelGeometry.GRID + c.y(), c.w(), c.h()));
                }
            }
        }
        int[] edges = AnnunciatorBox.edges(rects.toArray(new AnnunciatorBox.Rect[0]));
        for (int i = 0; i < found.size(); i++) {
            RenderCache cache = RenderCache.of(found.get(i));
            cache.boxEdges = edges[i];
            cache.boxState = state;
        }
        // A tile box is one box of its own: it takes no frame from neighbours but still reads the lamp test of its group.
        for (BlockPos pos : group.members()) {
            if (level.isLoaded(pos) && level.getBlockEntity(pos) instanceof PanelBlockEntity block) {
                for (PanelComponent c : block.owned()) {
                    if (c.type() instanceof AnnunciatorType type && type.isGrid()) {
                        RenderCache cache = RenderCache.of(c);
                        cache.boxEdges = 0;
                        cache.boxState = state;
                    }
                }
            }
        }
    }

    /** The lamp test's flash: 2 Hz (lit a quarter second, dark a quarter second). */
    public static final float TEST_FLASH_HZ = 2.0f;

    /**
     * Whether a box tile is drawn lit in this frame: never when it has no wording (all four lines empty; it is just empty, in every state, even
     * wired and alarming, or under TEST), otherwise the lamp test's flash while testing, else its own display state at the frame's flash phases.
     * An indicator ({@link AnnunciatorData#MODE_INDICATOR}) only ever shows steady or off, so it never flashes outside a lamp test.
     */
    public static boolean tileLit(AnnunciatorData tile, boolean testing, boolean testOn, boolean fast, boolean slow) {
        if (tile.blank()) {
            return false;
        }
        if (testing) {
            return testOn;
        }
        return shown(tile.logic.display(), fast, slow);
    }

    /** Whether a window whose logic shows {@code display} is lit at the frame's flash phases: what an old window, which lights with or without wording, uses outside a lamp test. */
    public static boolean shown(AnnunciatorLogic.Display display, boolean fast, boolean slow) {
        return display == AnnunciatorLogic.Display.STEADY || display == AnnunciatorLogic.Display.FLASH && fast
                || display == AnnunciatorLogic.Display.RINGBACK && slow;
    }

    /** Whether a lamp test is on for the window, as of the last scan of its panel group: a TEST button is held on its connected set. */
    public static boolean testing(RenderCache cache) {
        return cache.boxState != null && cache.boxState.testing;
    }

    /**
     * {@link #testing(RenderCache)}. {@code number} is the window's annunciator group number and makes no difference since alpha.66:
     * a lamp test reaches the windows of every group.
     */
    public static boolean testing(RenderCache cache, int number) {
        return testing(cache);
    }
}
