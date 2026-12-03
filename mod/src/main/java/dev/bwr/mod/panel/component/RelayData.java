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
