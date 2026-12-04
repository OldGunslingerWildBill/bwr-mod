package dev.bwr.mod.panel.component;

import dev.bwr.mod.panel.PanelBlockEntity;
import dev.bwr.mod.panel.PanelGroup;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;

/**
 * Group-level ACK and RESET: every annunciator window of one number in the
 * connected set of panel blocks (any type and facing, touching) that contains {@code from}. Only loaded blocks are visited (a
 * chunk is never loaded for this), and every block whose windows changed is
 * saved and re-sent to watchers once.
 */
public final class AnnunciatorGroups {
    private AnnunciatorGroups() {
    }

    /** Acknowledges every alarming window of {@code number}; returns how many changed. */
    public static int acknowledge(ServerLevel level, PanelBlockEntity from, int number) {
        return apply(level, from, number, true);
    }

    /** Resets every acknowledged, cleared window of {@code number}; returns how many changed. */
    public static int reset(ServerLevel level, PanelBlockEntity from, int number) {
        return apply(level, from, number, false);
    }

    /** Most panel blocks one connected set may hold; the walk stops there, so a runaway wall cannot stall the server. */
    public static final int MAX_CONNECTED = 512;

    /**
     * Every loaded panel block connected to the one at {@code anchor} by touching (faces, edges or corners), of any panel type and facing:
     * a header strip over a desk, a duplex column's three surfaces, the units of a 45 degree run. Bounded by {@link #MAX_CONNECTED}, and
     * never loads a chunk. Empty when {@code anchor} is not a loaded panel block. Works on either side.
     */
    public static List<PanelBlockEntity> connected(Level level, BlockPos anchor) {
        if (!level.isLoaded(anchor) || !(level.getBlockEntity(anchor) instanceof PanelBlockEntity first) || first.isRemoved()) {
            return List.of();
        }
        List<PanelBlockEntity> found = new ArrayList<>();
        java.util.Set<BlockPos> seen = new java.util.HashSet<>();
        java.util.ArrayDeque<PanelBlockEntity> queue = new java.util.ArrayDeque<>();
        seen.add(anchor.immutable());
        queue.add(first);
        while (!queue.isEmpty()) {
            PanelBlockEntity be = queue.poll();
            found.add(be);
            BlockPos at = be.getBlockPos();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if ((dx | dy | dz) == 0 || found.size() + queue.size() >= MAX_CONNECTED) {
                            continue;
                        }
                        BlockPos next = at.offset(dx, dy, dz);
                        if (level.isOutsideBuildHeight(next) || seen.contains(next) || !level.isLoaded(next)) {
                            continue;
                        }
                        if (level.getBlockEntity(next) instanceof PanelBlockEntity other && !other.isRemoved()) {
                            seen.add(next.immutable());
                            queue.add(other);
                        }
                    }
                }
            }
        }
        return found;
    }

    private static BlockPos firstOfGroup(PanelBlockEntity be) {
        PanelGroup group = be.group();
        return group == null || group.members().isEmpty() ? be.getBlockPos() : group.members().get(0);
    }

    /**
     * The block that keys the horn of {@code from}'s connected set: the lowest of the first blocks of its panel groups (for a single panel
     * group, as before, the group's first block). The same from any block of the set, so one connected set is one horn.
     */
    public static BlockPos hornKey(PanelBlockEntity from) {
        Level level = from.getLevel();
        List<PanelBlockEntity> set = level == null ? List.of() : connected(level, from.getBlockPos());
        BlockPos best = firstOfGroup(from);
        for (PanelBlockEntity be : set) {
            BlockPos candidate = firstOfGroup(be);
            if (candidate.asLong() < best.asLong()) {
                best = candidate;
            }
        }
        return best;
    }

    /** Whether any loaded block of the connected set of the block at {@code anchor} has an annunciator window in unacknowledged alarm: what keeps the horn going. */
    public static boolean anyAlarming(ServerLevel level, BlockPos anchor) {
        return anyWindow(level, anchor, AnnunciatorLogic.State.ALARM);
    }

    private static boolean anyWindow(ServerLevel level, BlockPos anchor, AnnunciatorLogic.State wanted) {
        for (PanelBlockEntity be : connected(level, anchor)) {
            for (PanelComponent component : be.owned()) {
                if (component.type() instanceof AnnunciatorType && component.data() instanceof AnnunciatorData data
                        && data.logic.state() == wanted) {
                    return true;
                }
            }
        }
        return false;
    }

    /** A window of {@code owner}'s group has just gone into alarm while the world runs: the group's horn starts (once, however many windows alarm). */
    public static void newAlarm(ServerLevel level, PanelBlockEntity owner) {
        BlockPos key = hornKey(owner);
        dev.bwr.mod.alarm.AlarmHorns.start(level, key, () -> anyAlarming(level, key));
    }

    /** Whether any loaded block of the connected set of the block at {@code anchor} has a window ringing back: what keeps the bell going. */
    public static boolean anyRingingBack(ServerLevel level, BlockPos anchor) {
        return anyWindow(level, anchor, AnnunciatorLogic.State.RINGBACK);
    }

    /**
     * A window of {@code owner}'s group has just changed to or from ring-back while the world runs: {@code ringingNow} (it went into
     * ring-back) starts the group's bell, once however many windows ring back; otherwise the bell stops if no window is left ringing back.
     */
    public static void syncRingback(ServerLevel level, PanelBlockEntity owner, boolean ringingNow) {
        BlockPos key = hornKey(owner);
        if (!anyAlarming(level, key)) {
            dev.bwr.mod.alarm.AlarmHorns.stop(level, key); // the window that was sounding the horn cleared: it rings back instead
        }
        if (ringingNow) {
            dev.bwr.mod.alarm.AlarmHorns.startRingback(level, key, () -> anyRingingBack(level, key));
        } else if (!anyRingingBack(level, key)) {
            dev.bwr.mod.alarm.AlarmHorns.stopRingback(level, key);
        }
    }

    /** SILENCE: the group's horn and ring-back bell stop without acknowledging anything; the windows keep flashing and the next new alarm sounds it again. */
    public static void silence(ServerLevel level, PanelBlockEntity owner) {
        dev.bwr.mod.alarm.AlarmHorns.stop(level, hornKey(owner));
        dev.bwr.mod.alarm.AlarmHorns.stopRingback(level, hornKey(owner));
    }

    /** The windows of a connected set that a press from {@code from} reaches (at least {@code from} itself). */
    private static List<PanelBlockEntity> reach(ServerLevel level, PanelBlockEntity from) {
        List<PanelBlockEntity> set = connected(level, from.getBlockPos());
        return set.isEmpty() ? List.of(from) : set;
    }

    private static int apply(ServerLevel level, PanelBlockEntity from, int number, boolean acknowledge) {
        int changed = 0;
        List<PanelBlockEntity> touched = new ArrayList<>();
        for (PanelBlockEntity be : reach(level, from)) {
            boolean any = false;
            for (PanelComponent component : be.owned()) {
                if (acknowledge && component.data() instanceof PaperlessRecorderData recorder && recorder.ackGroup == number
                        && recorder.acknowledgeAll() > 0) {
                    changed++; // the recorder's own patch carries the change; no full resend
                }
                if (component.type() instanceof AnnunciatorType && component.data() instanceof AnnunciatorData data
                        && data.group == number && (acknowledge ? data.logic.acknowledge() : data.logic.reset(Double.isNaN(component.input(0))))) {
                    component.touch();
                    changed++;
                    any = true;
                }
            }
            if (any) {
                touched.add(be);
            }
        }
        for (PanelBlockEntity be : touched) {
            be.syncFull();
        }
        if (acknowledge && changed > 0) {
            dev.bwr.mod.alarm.AlarmSounds.acknowledge(level, from.getBlockPos());
            BlockPos key = hornKey(from);
            if (!anyAlarming(level, key)) {
                dev.bwr.mod.alarm.AlarmHorns.stop(level, key); // the last unacknowledged window of the group: the horn stops
            }
            if (!anyRingingBack(level, key)) {
                dev.bwr.mod.alarm.AlarmHorns.stopRingback(level, key); // and the bell, when no window is left ringing back
            }
        }
        return changed;
    }

    /** A window was put back to normal because its input was unlinked: the horn and bell stop if nothing else sounds them. */
    public static void afterCleared(ServerLevel level, PanelBlockEntity owner) {
        BlockPos key = hornKey(owner);
        if (!anyAlarming(level, key)) {
            dev.bwr.mod.alarm.AlarmHorns.stop(level, key);
        }
        if (!anyRingingBack(level, key)) {
            dev.bwr.mod.alarm.AlarmHorns.stopRingback(level, key);
        }
    }
}
