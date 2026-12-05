package dev.bwr.mod.panel;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

/**
 * The machine list of an annunciator panel block: the machines a player has added to it with the Networking Wrench (select the
 * machine, click the panel). The panel editor lists every output signal of every machine here, so a window can be wired from a list
 * instead of one machine at a time. A list only says which machines to offer: it reads nothing and commands nothing by itself.
 *
 * <p>The list is kept on the panel block that was clicked, and a board's list is the union over its connected blocks
 * ({@link PanelEditorOps#boardMachines}). Saved (and sent to clients with the panel's state) under {@link #KEY} only when it is
 * not empty, so a block without one saves what it always saved. A machine that is gone stays listed, and shows as broken, until
 * it is removed from the Networking screen or from the editor.
 */
public final class PanelMachines {
    /** The NBT key inside the panel's own compound: a long array of machine block positions. */
    public static final String KEY = "Machines";
    /** Most machines one block lists. */
    public static final int MAX = 8;

    /** Replaced, never changed in place: the render thread and the other side may be reading it. */
    private volatile List<BlockPos> machines = List.of();

    public List<BlockPos> machines() {
        return machines;
    }

    public boolean isEmpty() {
        return machines.isEmpty();
    }

    /** Adds a machine; false when it is there already or the list is full. */
    public boolean add(BlockPos machine) {
        if (machines.contains(machine) || machines.size() >= MAX) {
            return false;
        }
        List<BlockPos> next = new ArrayList<>(machines);
        next.add(machine.immutable());
        machines = List.copyOf(next);
        return true;
    }

    public boolean remove(BlockPos machine) {
        if (!machines.contains(machine)) {
            return false;
        }
        List<BlockPos> next = new ArrayList<>(machines);
        next.remove(machine);
        machines = List.copyOf(next);
        return true;
    }

    /** Writes the list, only when there is one. */
    public void save(CompoundTag tag) {
        List<BlockPos> now = machines;
        if (!now.isEmpty()) {
            long[] packed = new long[now.size()];
            for (int i = 0; i < packed.length; i++) {
                packed[i] = now.get(i).asLong();
            }
            tag.putLongArray(KEY, packed);
        }
    }

    /** Reads what {@link #save} wrote; a missing key is no machines. Duplicates and anything past {@link #MAX} are dropped. */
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
        machines = List.copyOf(next);
    }
}
