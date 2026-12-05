package dev.bwr.mod.panel.client;

import dev.bwr.mod.panel.net.EditorPayloads;
import dev.bwr.mod.panel.net.PanelPayloads;
import dev.bwr.mod.panel.wiring.PlantSink;
import dev.bwr.mod.panel.wiring.WiringOps;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What the annunciator editor's signal list shows, with no widgets and no client types: the output signals of every machine on the panel's
 * list, grouped by machine, narrowed by the search text, and the bind request a picked signal makes (the very request the binding screen
 * makes for the same window, so the server checks it the same way).
 */
public final class EditorModel {
    /** One machine of the panel's list and what the server said about it. */
    public static final class Group {
        public final BlockPos machine;
        public int status = -1;
        public String name;
        public List<PanelPayloads.SignalEntry> signals = List.of();

        Group(BlockPos machine) {
            this.machine = machine;
            this.name = machine.getX() + " " + machine.getY() + " " + machine.getZ();
        }

        /** Whether the server has answered for this machine yet. */
        public boolean known() {
            return status >= 0;
        }

        /** Whether the machine is gone from its place (shown pink). */
        public boolean broken() {
            return status == EditorPayloads.STATUS_MISSING;
        }

        public boolean readable() {
            return status == EditorPayloads.STATUS_OK;
        }
    }

    /** One line of the list: a machine heading ({@code signal} null) or one of its signals. */
    public record Row(Group group, PanelPayloads.SignalEntry signal) {
        public boolean heading() {
            return signal == null;
        }
    }

    private final Map<BlockPos, Group> groups = new LinkedHashMap<>();
    /** The search text: every word must match the machine's name or the signal's name or key. */
    public String search = "";

    /** Keeps the groups in step with the machines the panel lists (in that order); a machine no longer listed is dropped. */
    public void sync(List<BlockPos> listed) {
        groups.keySet().retainAll(listed);
        Map<BlockPos, Group> ordered = new LinkedHashMap<>();
        for (BlockPos machine : listed) {
            ordered.put(machine, groups.getOrDefault(machine, new Group(machine)));
        }
        groups.clear();
        groups.putAll(ordered);
    }

    /** The server sent one machine's signals. */
    public void receive(EditorPayloads.Machine machine) {
        Group group = groups.computeIfAbsent(machine.machine(), Group::new);
        group.status = machine.status();
        group.name = machine.name();
        group.signals = machine.signals();
    }

    public List<Group> groups() {
        return new ArrayList<>(groups.values());
    }

    /** How many signals every machine offers, before the search. */
    public int signalCount() {
        int n = 0;
        for (Group group : groups.values()) {
            n += group.signals.size();
        }
        return n;
    }

    /** The lines of the list for the search: a machine whose name matches shows all its signals; otherwise only the signals that match. */
    public List<Row> rows() {
        String[] words = search.toLowerCase(Locale.ROOT).strip().isEmpty() ? new String[0] : search.toLowerCase(Locale.ROOT).strip().split("\\s+");
        List<Row> rows = new ArrayList<>();
        for (Group group : groups.values()) {
            String machine = group.name.toLowerCase(Locale.ROOT);
            List<Row> matching = new ArrayList<>();
            boolean all = true;
            for (String word : words) {
                all &= machine.contains(word);
            }
            for (PanelPayloads.SignalEntry signal : group.signals) {
                String text = (signal.label() + " " + signal.key() + " " + signal.unit()).toLowerCase(Locale.ROOT);
                boolean hit = true;
                for (String word : words) {
                    hit &= machine.contains(word) || text.contains(word);
                }
                if (all || hit) {
                    matching.add(new Row(group, signal));
                }
            }
            // A machine that cannot be read, or is still being asked, always shows (it says why); a readable one shows when something in it matches.
            if (!group.readable() || !matching.isEmpty() || words.length == 0) {
                rows.add(new Row(group, null));
                rows.addAll(matching);
            }
        }
        return rows;
    }

    /**
     * The bind request for picking {@code key} of {@code machine} as the input of window {@code id} of the block at {@code owner}: the same
     * request, field for field, the binding screen makes for an annunciator window's input (a plain follow of the signal: scale 1, offset 0).
     */
    public static PanelPayloads.Bind bind(BlockPos owner, int id, BlockPos machine, String key) {
        return bind(owner, id, 0, machine, key);
    }

    /** The same for input {@code port} of the part: the tile number of a tile box (0 for an old window). */
    public static PanelPayloads.Bind bind(BlockPos owner, int id, int port, BlockPos machine, String key) {
        return new PanelPayloads.Bind(owner, id, false, port, WiringOps.BindKind.PLANT.ordinal(), machine, key, BlockPos.ZERO, 0, 0, 1.0,
                PlantSink.Mode.FOLLOW.ordinal(), 0.0, 0.0);
    }
}
