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
 * connected set of panel blocks (any type and facing, touching) that contains {@code from}, together with the annunciator panels
 * linked to it with the Networking Wrench ({@link #linkedSet}, {@link BoardLinks}). Only loaded blocks are visited (a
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

    // ---- annunciator panels linked with the Networking Wrench

    /**
     * The panel block entities, of either side, that own a component with a link to an annunciator panel. Kept so that a board can be
     * asked which modules link to it without looking at every panel: a handful of entries at most. An entry is only a hint, checked
     * again when it is used (still in its level, still the block entity at its position, loaded).
     */
    private static final java.util.Set<PanelBlockEntity> LINKERS = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** The components of {@code be} were loaded, received or changed: remember it while one of them carries a link, forget it otherwise. */
    public static void linksChanged(PanelBlockEntity be) {
        for (PanelComponent component : be.owned()) {
            if (component.data() instanceof BoardLinks.Holder holder && !holder.boardLinks().isEmpty()) {
                LINKERS.add(be);
                return;
            }
        }
        LINKERS.remove(be);
    }

    /** {@code be} left its level (removed, or its chunk unloaded). */
    public static void forget(PanelBlockEntity be) {
        LINKERS.remove(be);
    }

    /** A world was left: forget its panels ({@code client}: the client's own copies; otherwise the server's). */
    public static void forgetSide(boolean client) {
        LINKERS.removeIf(be -> be.getLevel() == null ? !client : be.getLevel().isClientSide() == client);
    }

    private static boolean live(Level level, PanelBlockEntity be) {
        return be.getLevel() == level && !be.isRemoved() && level.isLoaded(be.getBlockPos()) && level.getBlockEntity(be.getBlockPos()) == be;
    }

    private static boolean addBoard(Level level, BlockPos anchor, List<PanelBlockEntity> all, java.util.Set<BlockPos> seen) {
        boolean added = false;
        for (PanelBlockEntity be : connected(level, anchor)) {
            if (all.size() >= MAX_CONNECTED) {
                break;
            }
            if (seen.add(be.getBlockPos())) {
                all.add(be);
                added = true;
            }
        }
        return added;
    }

    /**
     * The alarm set of the block at {@code anchor}: its {@link #connected} set, and every annunciator panel joined to it by a
     * Networking Wrench link, in either direction (the boards a module or ACK / RESET button of the set is linked to, and the boards
     * of modules linked to a block of the set), and so on until nothing is added. This is what ACK, RESET, SILENCE, TEST and the horn
     * treat as one board. With no link anywhere it is exactly {@link #connected}. Bounded by {@link #MAX_CONNECTED} in all, never
     * loads a chunk, and a link whose anchor block is gone or not loaded adds nothing. Works on either side.
     */
    public static List<PanelBlockEntity> linkedSet(Level level, BlockPos anchor) {
        List<PanelBlockEntity> own = connected(level, anchor);
        if (own.isEmpty() || LINKERS.isEmpty()) {
            return own;
        }
        List<PanelBlockEntity> linkers = new ArrayList<>();
        for (PanelBlockEntity be : LINKERS) {
            if (live(level, be)) {
                linkers.add(be);
            }
        }
        if (linkers.isEmpty()) {
            return own;
        }
        List<PanelBlockEntity> all = new ArrayList<>(own);
        java.util.Set<BlockPos> seen = new java.util.HashSet<>();
        for (PanelBlockEntity be : own) {
            seen.add(be.getBlockPos());
        }
        boolean grew = true;
        while (grew && all.size() < MAX_CONNECTED) {
            grew = false;
            for (PanelBlockEntity linker : linkers) {
                for (PanelComponent component : linker.owned()) {
                    BoardLinks links = BoardLinks.of(component);
                    if (links == null) {
                        continue;
                    }
                    for (BlockPos target : links.anchors()) {
                        boolean from = seen.contains(linker.getBlockPos());
                        boolean to = seen.contains(target);
                        if (from && !to) {
                            grew |= addBoard(level, target, all, seen);
                        } else if (to && !from) {
                            grew |= addBoard(level, linker.getBlockPos(), all, seen);
                        }
                    }
                }
            }
        }
        return all;
    }

    /** How many annunciator windows the blocks hold. */
    public static int windowCount(List<PanelBlockEntity> blocks) {
        int n = 0;
        for (PanelBlockEntity be : blocks) {
            for (PanelComponent component : be.owned()) {
                if (component.type() instanceof AnnunciatorType && component.data() instanceof AnnunciatorData data) {
                    if (!data.isGrid()) {
                        n++;
                    } else {
                        for (int i = 0; i < data.tileCount(); i++) {
                            if (!data.tile(i).blank() || component.source(i) != InputSources.NONE) {
                                n++; // a tile that is set up (text or a signal)
                            }
                        }
                    }
                }
            }
        }
        return n;
    }

    private static BlockPos firstOfGroup(PanelBlockEntity be) {
        PanelGroup group = be.group();
        return group == null || group.members().isEmpty() ? be.getBlockPos() : group.members().get(0);
    }

    /**
     * The block that keys the horn of {@code from}'s alarm set ({@link #linkedSet}): the lowest of the first blocks of its panel groups (for a single panel
     * group, as before, the group's first block). The same from any block of the set, so one set, linked boards included, is one horn.
     */
    public static BlockPos hornKey(PanelBlockEntity from) {
        Level level = from.getLevel();
        List<PanelBlockEntity> set = level == null ? List.of() : linkedSet(level, from.getBlockPos());
        BlockPos best = firstOfGroup(from);
        for (PanelBlockEntity be : set) {
            BlockPos candidate = firstOfGroup(be);
            if (candidate.asLong() < best.asLong()) {
                best = candidate;
            }
        }
        return best;
    }

    /**
     * Whether any loaded block of the connected set of the block at {@code anchor} has an annunciator window in unacknowledged alarm: what
     * keeps the horn going. Windows whose mode is SILENT or INDICATOR are left out ({@link AnnunciatorData#sounds}).
     */
    public static boolean anyAlarming(ServerLevel level, BlockPos anchor) {
        return anyWindow(level, anchor, AnnunciatorLogic.State.ALARM);
    }

    /**
     * {@link #linkedSet} of {@code anchor}, or, when the block there is no longer a panel block (the key block of a sounding horn was
     * broken), the set of a panel block touching it, so the horn, bell and TEST tone follow the board instead of ending with that block.
     */
    private static List<PanelBlockEntity> setNear(Level level, BlockPos anchor) {
        List<PanelBlockEntity> set = linkedSet(level, anchor);
        if (!set.isEmpty()) {
            return set;
        }
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos next = anchor.offset(dx, dy, dz);
                    if ((dx | dy | dz) != 0 && !level.isOutsideBuildHeight(next) && level.isLoaded(next)
                            && level.getBlockEntity(next) instanceof PanelBlockEntity) {
                        return linkedSet(level, next);
                    }
                }
            }
        }
        return set;
    }

    private static boolean anyWindow(ServerLevel level, BlockPos anchor, AnnunciatorLogic.State wanted) {
        for (PanelBlockEntity be : setNear(level, anchor)) {
            for (PanelComponent component : be.owned()) {
                if (component.type() instanceof AnnunciatorType && component.data() instanceof AnnunciatorData data) {
                    for (int i = 0; i < data.tileCount(); i++) {
                        // only a window in ALARM mode counts: a SILENT one or an indicator never holds the horn or the bell
                        if (data.tile(i).sounds() && data.tile(i).logic.state() == wanted) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    private static final class Pending {
        final ServerLevel level;
        boolean alarm;
        boolean ring;
        boolean ringingNow;

        Pending(ServerLevel level) {
            this.level = level;
        }
    }

    /** Server thread only. While above 0 the horn and bell requests are collected in {@link #pending} and acted on once by {@link #batch}. */
    private static int batchDepth;
    private static final java.util.Map<PanelBlockEntity, Pending> pending = new java.util.LinkedHashMap<>();

    /**
     * Runs {@code work}; the horn and bell requests it makes ({@link #newAlarm}, {@link #syncRingback}) are collected and made once
     * per block at the end, so a sample that changes many tiles walks the connected board once, not once per tile.
     */
    public static void batch(Runnable work) {
        batchDepth++;
        try {
            work.run();
        } finally {
            batchDepth--;
            if (batchDepth == 0 && !pending.isEmpty()) {
                List<java.util.Map.Entry<PanelBlockEntity, Pending>> todo = new ArrayList<>(pending.entrySet());
                pending.clear();
                for (java.util.Map.Entry<PanelBlockEntity, Pending> e : todo) {
                    Pending p = e.getValue();
                    if (p.ring) {
                        syncRingback(p.level, e.getKey(), p.ringingNow);
                    }
                    if (p.alarm) {
                        newAlarm(p.level, e.getKey());
                    }
                }
            }
        }
    }

    /** A window of {@code owner}'s group has just gone into alarm while the world runs: the group's horn starts (once, however many windows alarm). */
    public static void newAlarm(ServerLevel level, PanelBlockEntity owner) {
        if (batchDepth > 0) {
            Pending p = pending.computeIfAbsent(owner, o -> new Pending(level));
            p.alarm = true;
            return;
        }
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
        if (batchDepth > 0) {
            Pending p = pending.computeIfAbsent(owner, o -> new Pending(level));
            p.ring = true;
            p.ringingNow |= ringingNow;
            return;
        }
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

    /** Whether a TEST button of an annunciator control module is held in any of {@code blocks}. Works on either side. */
    public static boolean testHeld(List<PanelBlockEntity> blocks) {
        for (int m = 0; m < blocks.size(); m++) {
            PanelBlockEntity be = blocks.get(m);
            if (be.isRemoved()) {
                continue;
            }
            List<PanelComponent> components = be.owned();
            for (int i = 0; i < components.size(); i++) {
                PanelComponent c = components.get(i);
                if (c.type() == ComponentTypes.ANNUNCIATOR_CONTROL && c.output(AnnunciatorControlType.TEST) > 0.5) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * TEST pressed (once, on the press): a simulated trip is put on every annunciator window of the alarm set ({@link #linkedSet}), of every
     * group number, that is at rest ({@link AnnunciatorLogic#test}). Each goes into alarm like a window whose condition came in: it flashes
     * and, unless its mode is SILENT, the set's horn starts (once, however many windows). Plain indicators, windows already in alarm,
     * acknowledged or ringing back, and blank tiles with no signal are left alone. Nothing here reads or writes anything outside the
     * annunciator windows, the horn and the bell. Returns how many windows went into alarm.
     */
    public static int test(ServerLevel level, PanelBlockEntity from) {
        int[] changed = {0};
        List<PanelBlockEntity> touched = new ArrayList<>();
        batch(() -> {
            for (PanelBlockEntity be : reach(level, from)) {
                boolean any = false;
                boolean sounds = false;
                for (PanelComponent component : be.owned()) {
                    if (component.type() instanceof AnnunciatorType && component.data() instanceof AnnunciatorData root) {
                        boolean touchedHere = false;
                        for (int i = 0; i < root.tileCount(); i++) {
                            AnnunciatorData tile = root.tile(i);
                            boolean setUp = !root.isGrid() || !tile.blank() || component.source(i) != InputSources.NONE;
                            if (setUp && tile.logic.test()) {
                                changed[0]++;
                                touchedHere = true;
                                sounds |= tile.sounds();
                            }
                        }
                        if (touchedHere) {
                            root.latchedChanged(); // the block is saved
                            component.touch();
                            any = true;
                        }
                    }
                }
                if (any) {
                    touched.add(be);
                    if (sounds) {
                        newAlarm(level, be); // collected by the batch: one horn request per block
                    }
                }
            }
        });
        for (PanelBlockEntity be : touched) {
            be.syncFull();
        }
        return changed[0];
    }

    /**
     * No longer used by the TEST button (TEST now trips the windows and the horn sounds, {@link #test}); kept with
     * {@code AlarmHorns.startTestTone}. A TEST button of {@code owner}'s connected set was pressed or let go: the set's TEST tone sounds while any TEST button of the set
     * is held (one tone however many are held) and stops with the last. A sound only: no window's alarm state is read or changed.
     */
    public static void syncTestTone(ServerLevel level, PanelBlockEntity owner) {
        BlockPos key = hornKey(owner);
        if (testHeld(linkedSet(level, key))) {
            dev.bwr.mod.alarm.AlarmHorns.startTestTone(level, key, () -> testHeld(setNear(level, key)));
        } else {
            dev.bwr.mod.alarm.AlarmHorns.stopTestTone(level, key);
        }
    }

    /**
     * The alarm set of {@code owner} is about to change (a link made or taken away): returns what {@link #afterLinkChange} needs to
     * move the sounds, the keys of the sets involved.
     */
    public static List<BlockPos> beforeLinkChange(ServerLevel level, PanelBlockEntity owner, BlockPos anchor) {
        List<BlockPos> keys = new ArrayList<>();
        keys.add(hornKey(owner));
        if (level.isLoaded(anchor) && level.getBlockEntity(anchor) instanceof PanelBlockEntity other) {
            keys.add(hornKey(other));
        }
        return keys;
    }

    /**
     * The alarm sets changed: a horn or bell that sounds under a key that is no longer a set's key is stopped, and each set that still
     * has an unacknowledged alarm (or a window ringing back) sounds under its own key, so a set has one horn and one bell.
     */
    public static void afterLinkChange(ServerLevel level, PanelBlockEntity owner, BlockPos anchor, List<BlockPos> before) {
        List<BlockPos> now = beforeLinkChange(level, owner, anchor);
        boolean horn = false;
        boolean bell = false;
        for (BlockPos old : before) {
            if (!now.contains(old)) {
                horn |= dev.bwr.mod.alarm.AlarmHorns.stop(level, old);
                bell |= dev.bwr.mod.alarm.AlarmHorns.stopRingback(level, old);
                dev.bwr.mod.alarm.AlarmHorns.stopTestTone(level, old);
            }
        }
        for (BlockPos key : now) {
            if (horn && anyAlarming(level, key)) {
                dev.bwr.mod.alarm.AlarmHorns.start(level, key, () -> anyAlarming(level, key));
            }
            if (bell && anyRingingBack(level, key)) {
                dev.bwr.mod.alarm.AlarmHorns.startRingback(level, key, () -> anyRingingBack(level, key));
            }
        }
    }

    /** SILENCE: the group's horn and ring-back bell stop without acknowledging anything; the windows keep flashing and the next new alarm sounds it again. */
    public static void silence(ServerLevel level, PanelBlockEntity owner) {
        BlockPos key = hornKey(owner);
        dev.bwr.mod.alarm.AlarmHorns.stop(level, key);
        dev.bwr.mod.alarm.AlarmHorns.stopRingback(level, key);
        // a horn that started under another key of the same set (a panel block was added or broken since) is silenced too
        for (PanelBlockEntity be : linkedSet(level, owner.getBlockPos())) {
            BlockPos other = firstOfGroup(be);
            if (!other.equals(key)) {
                dev.bwr.mod.alarm.AlarmHorns.stop(level, other);
                dev.bwr.mod.alarm.AlarmHorns.stopRingback(level, other);
            }
        }
    }

    /** The windows of a connected set that a press from {@code from} reaches (at least {@code from} itself). */
    private static List<PanelBlockEntity> reach(ServerLevel level, PanelBlockEntity from) {
        List<PanelBlockEntity> set = linkedSet(level, from.getBlockPos());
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
                if (component.type() instanceof AnnunciatorType && component.data() instanceof AnnunciatorData root) {
                    boolean touchedHere = false;
                    for (int i = 0; i < root.tileCount(); i++) {
                        AnnunciatorData data = root.tile(i);
                        if (data.group == number && (acknowledge ? data.logic.acknowledge() : data.logic.reset(Double.isNaN(component.input(i))))) {
                            changed++;
                            touchedHere = true;
                        }
                    }
                    if (touchedHere) {
                        root.latchedChanged(); // the block is saved
                        component.touch();
                        any = true;
                    }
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
