package dev.bwr.mod.panel.component;

import dev.bwr.mod.panel.PanelBlockEntity;
import dev.bwr.mod.panel.PanelGroup;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;

/**
 * Group-level ACK and RESET: every annunciator window of one number in the
 * panel group that contains {@code from}. Only loaded blocks are visited (a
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

    /** The block that keys the horn of {@code from}'s panel group: the group's first block (or the block itself if it has no group). One key, one horn. */
    public static BlockPos hornKey(PanelBlockEntity from) {
        PanelGroup group = from.group();
        return group == null || group.members().isEmpty() ? from.getBlockPos() : group.members().get(0);
    }

    /** Whether any loaded block of the panel group of the block at {@code anchor} has an annunciator window in unacknowledged alarm: what keeps the group's horn going. */
    public static boolean anyAlarming(ServerLevel level, BlockPos anchor) {
        if (!level.isLoaded(anchor) || !(level.getBlockEntity(anchor) instanceof PanelBlockEntity from)) {
            return false;
        }
        PanelGroup group = from.group();
        for (BlockPos pos : group == null ? List.of(anchor) : group.members()) {
            if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof PanelBlockEntity be)) {
                continue;
            }
            for (PanelComponent component : be.owned()) {
                if (component.type() instanceof AnnunciatorType && component.data() instanceof AnnunciatorData data
                        && data.logic.state() == AnnunciatorLogic.State.ALARM) {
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

    /** A window's condition has just cleared while the world runs: one ding for the group, where its horn sounds (once per tick however many windows clear). */
    public static void alarmCleared(ServerLevel level, PanelBlockEntity owner) {
        dev.bwr.mod.alarm.AlarmSounds.clear(level, hornKey(owner));
    }

    /** SILENCE: the group's horn stops without acknowledging anything; the windows keep flashing and the next new alarm sounds it again. */
    public static void silence(ServerLevel level, PanelBlockEntity owner) {
        dev.bwr.mod.alarm.AlarmHorns.stop(level, hornKey(owner));
    }

    private static int apply(ServerLevel level, PanelBlockEntity from, int number, boolean acknowledge) {
        PanelGroup group = from.group();
        List<BlockPos> members = group == null ? List.of(from.getBlockPos()) : group.members();
        int changed = 0;
        List<PanelBlockEntity> touched = new ArrayList<>();
        for (BlockPos pos : members) {
            if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof PanelBlockEntity be)) {
                continue;
            }
            boolean any = false;
            for (PanelComponent component : be.owned()) {
                if (acknowledge && component.data() instanceof PaperlessRecorderData recorder && recorder.ackGroup == number
                        && recorder.acknowledgeAll() > 0) {
                    changed++; // the recorder's own patch carries the change; no full resend
                }
                if (component.type() instanceof AnnunciatorType && component.data() instanceof AnnunciatorData data
                        && data.group == number && (acknowledge ? data.logic.acknowledge() : data.logic.reset())) {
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
        }
        return changed;
    }
}
