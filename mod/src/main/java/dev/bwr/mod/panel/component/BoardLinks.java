package dev.bwr.mod.panel.component;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

/**
 * The annunciator panels an annunciator control module, or a pushbutton with the ACK or RESET role, is linked to with the Networking
 * Wrench: a list of anchor positions, each a panel block of the linked board. A link joins the anchor's connected set of touching panel
 * blocks to the component's own for ACK, RESET, SILENCE, TEST and the horn ({@link AnnunciatorGroups#linkedSet}). It is display and
 * alarm sequence only: nothing here reads or commands the plant.
 *
 * <p>Saved (and sent to clients, with the component's data) under {@link #KEY} only when the list is not empty, so a component without
 * links saves what it always saved. An anchor whose block is gone or not loaded is simply skipped when the set is walked.
 */
public final class BoardLinks {
    /** The NBT key: a long array of block positions. */
    public static final String KEY = "AnnPanels";
    /** Most annunciator panels one component may be linked to. */
    public static final int MAX = 8;

    /** A component data that can carry links. */
    public interface Holder {
        BoardLinks boardLinks();
    }

    /** Replaced, never changed in place: the render thread and the other side may be reading it. */
    private volatile List<BlockPos> anchors = List.of();

    public List<BlockPos> anchors() {
        return anchors;
    }

    public boolean isEmpty() {
        return anchors.isEmpty();
    }

    /** Adds an anchor; false when it is there already or the list is full. */
    public boolean add(BlockPos anchor) {
        if (anchors.contains(anchor) || anchors.size() >= MAX) {
            return false;
        }
        List<BlockPos> next = new ArrayList<>(anchors);
        next.add(anchor.immutable());
        anchors = List.copyOf(next);
        return true;
    }

    public boolean remove(BlockPos anchor) {
        if (!anchors.contains(anchor)) {
            return false;
        }
        List<BlockPos> next = new ArrayList<>(anchors);
        next.remove(anchor);
        anchors = List.copyOf(next);
        return true;
    }

    /** Writes the list, only when there is one. */
    public void save(CompoundTag tag) {
        List<BlockPos> now = anchors;
        if (!now.isEmpty()) {
            long[] packed = new long[now.size()];
            for (int i = 0; i < packed.length; i++) {
                packed[i] = now.get(i).asLong();
            }
            tag.putLongArray(KEY, packed);
        }
    }

    /** Reads what {@link #save} wrote; a missing key is no links. Duplicates and anything past {@link #MAX} are dropped. */
    public void load(CompoundTag tag) {
        List<BlockPos> next = new ArrayList<>();
        if (tag.contains(KEY, Tag.TAG_LONG_ARRAY)) {
            for (long packed : tag.getLongArray(KEY)) {
                BlockPos pos = BlockPos.of(packed);
                if (next.size() < MAX && !next.contains(pos)) {
                    next.add(pos);
                }
            }
        }
        anchors = List.copyOf(next);
    }

    /** Whether the component is one that can be linked to an annunciator panel now: a control module, or a pushbutton with the ACK or RESET role. */
    public static boolean linkable(PanelComponent component) {
        if (component == null || component.type() == null) {
            return false;
        }
        if (component.data() instanceof AnnunciatorControlData) {
            return true;
        }
        return component.data() instanceof PushbuttonData button
                && (PushbuttonData.ROLE_ACK.equals(button.role) || PushbuttonData.ROLE_RESET.equals(button.role));
    }

    /** The links of a linkable component, or null. */
    public static BoardLinks of(PanelComponent component) {
        return linkable(component) && component.data() instanceof Holder holder ? holder.boardLinks() : null;
    }
}
