package dev.bwr.mod.panel.component;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.List;

/**
 * Interlock relay configuration and its latched {@link RelayLogic} state.
 *
 * <p>Every number is a player's setting; there is no default setpoint that means anything (a new relay has one channel,
 * "above 0", and nothing wired, so it never trips). The seal-in and the first-out lamps are saved (only while tripped), so
 * a relay that tripped is still tripped after a restart; the delays that were running are not (they start again when the
 * relay is next evaluated). Config keys are always written, so the wrench screen reads real values; state keys only when
 * not their default.
 */
public final class RelayData extends ComponentData {
    public static final int MAX_LEGEND = 12;
    public static final int MAX_NAME = 6;
    public static final double LIMIT = 1.0e9;
    public static final double MAX_DELAY = 3600.0;
    public static final List<String> MODES = List.of(RelayLogic.ABOVE, RelayLogic.BELOW, RelayLogic.TRUE, RelayLogic.FALSE);

    /** The channel configuration keys, by channel (0-based): {@code C1Name} ... {@code C4Delay}. */
    public static String key(int channel, String field) {
        return "C" + (channel + 1) + field;
    }

    public String legend = "";
    public final String[] names = {"", "", "", ""};
    public final RelayLogic logic = new RelayLogic();
    /** Server only, never saved: whether a delay timer is armed for this relay in {@code PanelTimers}. */
    public boolean timerArmed;

    // ---- live status for the face and the relay screen (synced in the network tag as "Live" / "LiveDue"; refreshed by RelayType)
    private static final int CONDITION = 1, TIMING = 2, BLOCKED = 4, ACTIVE = 8, CH_BITS = 4;
    private static final int RESET_READY = 1 << 16, OUTSIDE_SHIFT = 20;
    private int live;
    private final long[] liveDue = {-1L, -1L, -1L, -1L};
    /** Server only, never saved: the wired inputs the last re-read saw, to tell a channel that has just been wired. */
    public final dev.bwr.mod.panel.component.InputSource[] seenSources = new dev.bwr.mod.panel.component.InputSource[RelayLogic.CHANNELS];
    public boolean sourcesKnown;

    /** Channel {@code i}'s condition holds now (before its delay). */
    public boolean conditionPresent(int i) {
        return bit(i, CONDITION);
    }

    /** Channel {@code i} is counting down its delay. */
    public boolean timing(int i) {
        return bit(i, TIMING);
    }

    /** Seconds left of channel {@code i}'s delay (0 when not timing), by the synced game clock. */
    public double timingRemainingSeconds(int i) {
        if (!timing(i) || host() == null) {
            return 0.0;
        }
        return Math.max(0.0, (liveDue[i] - host().gameTime()) / 20.0);
    }

    /** Channel {@code i}'s condition is already there but blocked: it must clear once before it counts. */
    public boolean blocked(int i) {
        return bit(i, BLOCKED);
    }

    /** Channel {@code i} has held its condition for its whole delay and counts toward K. */
    public boolean active(int i) {
        return bit(i, ACTIVE);
    }

    /** The relay is tripped and a reset would be accepted now. */
    public boolean resetReady() {
        return (live & RESET_READY) != 0;
    }

    /** The relay is tripped by the TEST button, not by a real condition. */
    public boolean byTest() {
        return logic.isTripped() && logic.isByTest();
    }

    /** Channel {@code i} has an input wired but lies outside "Channels in use", so it is ignored. */
    public boolean wiredOutsideCount(int i) {
        return i >= 0 && i < RelayLogic.CHANNELS && (live >> (OUTSIDE_SHIFT + i) & 1) != 0;
    }

    public boolean anyWiredOutsideCount() {
        return (live >> OUTSIDE_SHIFT & 0xF) != 0;
    }

    private boolean bit(int i, int flag) {
        return i >= 0 && i < RelayLogic.CHANNELS && (live >> (i * CH_BITS) & flag) != 0;
    }

    /** Server: recomputes the live status; returns whether it changed (the caller then re-sends the block). */
    public boolean refreshLive(long now, int outsideMask) {
        int next = 0;
        long[] due = {-1L, -1L, -1L, -1L};
        for (int i = 0; i < RelayLogic.CHANNELS; i++) {
            int bits = 0;
            if (i < Math.min(logic.channels, RelayLogic.CHANNELS)) {
                bits |= logic.condition(i) ? CONDITION : 0;
                bits |= logic.blocked(i) ? BLOCKED : 0;
                bits |= logic.isActive(i, now) ? ACTIVE : 0;
                due[i] = logic.dueTick(i, now);
                bits |= due[i] >= 0 ? TIMING : 0;
            }
            next |= bits << (i * CH_BITS);
        }
        next |= logic.isTripped() && !logic.resetBlocked() ? RESET_READY : 0;
        next |= (outsideMask & 0xF) << OUTSIDE_SHIFT;
        boolean changed = next != live || !java.util.Arrays.equals(due, liveDue);
        live = next;
        System.arraycopy(due, 0, liveDue, 0, RelayLogic.CHANNELS);
        return changed;
    }

    /** A channel just wired above "Channels in use" raises the count to cover it (a linking default; it commands nothing). */
    @Override
    public void sampleContent(net.minecraft.world.level.Level level, dev.bwr.mod.panel.PanelBlockEntity owner, PanelComponent component) {
        boolean raised = false;
        for (int i = 0; i < RelayLogic.CHANNELS && i < component.inputCount(); i++) {
            dev.bwr.mod.panel.component.InputSource now = component.source(i);
            if (sourcesKnown && now != seenSources[i] && now != InputSources.NONE && i >= logic.channels) {
                logic.channels = i + 1;
                raised = true;
            }
            seenSources[i] = now;
        }
        sourcesKnown = true;
        if (raised) {
            component.touch();
            owner.setChanged();
            if (level instanceof net.minecraft.server.level.ServerLevel server) {
                component.type().inputsChanged(server, owner, component, true); // judged again under the new count, quietly
                owner.syncFull();
            }
        }
    }

    /** What a channel's lamp is called on the face: its name, or its number. */
    public String lampName(int channel) {
        return names[channel].isEmpty() ? Integer.toString(channel + 1) : names[channel];
    }

    @Override
    public void save(CompoundTag tag) {
        tag.putString("Legend", legend);
        tag.putInt("Channels", logic.channels);
        tag.putInt("Required", logic.required);
        tag.putBoolean("AutoReset", logic.autoReset);
        for (int i = 0; i < RelayLogic.CHANNELS; i++) {
            tag.putString(key(i, "Name"), names[i]);
            tag.putString(key(i, "Mode"), logic.mode[i]);
            tag.putDouble(key(i, "Setpoint"), logic.setpoint[i]);
            tag.putDouble(key(i, "Deadband"), logic.deadband[i]);
            tag.putDouble(key(i, "Delay"), logic.delaySeconds[i]);
        }
        if (live != 0) {
            tag.putInt("Live", live);
            long[] due = liveDue.clone();
            tag.putLongArray("LiveDue", due);
        }
        if (logic.isTripped()) {
            tag.putBoolean("Tripped", true);
            if (logic.isByTest()) {
                tag.putBoolean("ByTest", true);
            }
            if (logic.firstOutMask() != 0) {
                tag.putInt("FirstOut", logic.firstOutMask());
            }
        }
    }

    @Override
    public void load(CompoundTag tag) {
        legend = ConfigSchema.cleanText(tag.getString("Legend"), MAX_LEGEND);
        logic.channels = tag.contains("Channels", Tag.TAG_ANY_NUMERIC)
                ? Math.max(1, Math.min(RelayLogic.CHANNELS, tag.getInt("Channels"))) : 1;
        logic.required = tag.contains("Required", Tag.TAG_ANY_NUMERIC)
                ? Math.max(1, Math.min(RelayLogic.CHANNELS, tag.getInt("Required"))) : 1;
        logic.autoReset = tag.getBoolean("AutoReset");
        for (int i = 0; i < RelayLogic.CHANNELS; i++) {
            names[i] = ConfigSchema.cleanText(tag.getString(key(i, "Name")), MAX_NAME);
            String mode = tag.getString(key(i, "Mode"));
            logic.mode[i] = MODES.contains(mode) ? mode : RelayLogic.ABOVE;
            logic.setpoint[i] = finite(tag, key(i, "Setpoint"), -LIMIT, LIMIT, 0.0);
            logic.deadband[i] = finite(tag, key(i, "Deadband"), 0.0, LIMIT, 0.0);
            logic.delaySeconds[i] = finite(tag, key(i, "Delay"), 0.0, MAX_DELAY, 0.0);
        }
        live = tag.getInt("Live");
        java.util.Arrays.fill(liveDue, -1L);
        long[] due = tag.getLongArray("LiveDue");
        System.arraycopy(due, 0, liveDue, 0, Math.min(due.length, RelayLogic.CHANNELS));
        logic.restore(tag.getBoolean("Tripped"), tag.getBoolean("ByTest"), tag.getInt("FirstOut"));
    }

    private static double finite(CompoundTag tag, String key, double min, double max, double fallback) {
        if (!tag.contains(key, Tag.TAG_ANY_NUMERIC)) {
            return fallback;
        }
        double value = tag.getDouble(key);
        return Double.isFinite(value) ? Math.max(min, Math.min(max, value)) : fallback;
    }
}
