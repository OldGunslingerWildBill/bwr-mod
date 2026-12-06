package dev.bwr.mod.panel.component;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.List;

/**
 * GE style pistol-grip control switch: handle labels, lamp captions, whether it
 * springs back to NORMAL, and the latched position (only meaningful without
 * the spring; a spring-return switch always loads at NORMAL).
 *
 * <p>The owner's rule (2026-12-06), the same in every drawing of the switch: CLOCKWISE (right, position +1) CLOSES and
 * COUNTERCLOCKWISE (left, -1) OPENS. The right turn is the on action (close a breaker = start a pump, or close a valve);
 * it raises the "close" output, its legend is {@link #openText} (CLOSE on a new switch) and it goes with the red lamp (on /
 * closed). The left turn is the off action (open a breaker = stop, or open a valve); it raises the "open" output, its legend
 * is {@link #closeText} (OPEN on a new switch) and it goes with the green lamp (off / open). The legend fields keep their
 * saved keys ({@code OpenText} is the right legend, {@code CloseText} the left one), which are older than the rule; on a pump
 * switch the right legend reads START and the left STOP.
 */
public final class ControlSwitchData extends ComponentData {
    public static final String TYPE = "control_switch";
    public static final int MAX_TEXT = 8;
    /** The LEFT position (-1), counterclockwise: it OPENS (the off action) and raises the "open" output. */
    public static final int LEFT = -1;
    public static final int NORMAL = 0;
    /** The RIGHT position (+1), clockwise: it CLOSES (the on action) and raises the "close" output. */
    public static final int RIGHT = 1;
    /** The left position, {@link #LEFT}. Its old name: the left turn OPENS (it raises the "open" output). */
    @Deprecated
    public static final int CLOSE = LEFT;
    /** The right position, {@link #RIGHT}. Its old name: the right turn CLOSES (it raises the "close" output). */
    @Deprecated
    public static final int OPEN = RIGHT;

    /** What the switch commands (the owner's rule, 2026-12-06): a breaker or pump, the default. */
    public static final String DEVICE_BREAKER = "breaker";
    /** A valve: red is OPEN (valve open), green CLOSED, NSSS and water practice. */
    public static final String DEVICE_VALVE = "valve";
    public static final List<String> DEVICES = List.of(DEVICE_BREAKER, DEVICE_VALVE);

    /** The default legends and captions of a new switch for a device: {right (OpenText), left (CloseText), red, green}. */
    public static String[] defaultTexts(String device) {
        return DEVICE_VALVE.equals(device) ? new String[] {"CLOSE", "OPEN", "OPEN", "CLOSED"} : new String[] {"CLOSE", "OPEN", "CLOSE", "OPEN"};
    }

    /** The fixed white engraving of the red lamp / red flag for {@code device}: CLOSE on a breaker (closed = on), OPEN on a valve. */
    public static String redEngraving(String device) {
        return DEVICE_VALVE.equals(device) ? "OPEN" : "CLOSE";
    }

    /** The fixed white engraving of the green lamp / green flag: OPEN on a breaker, CLOSED on a valve. */
    public static String greenEngraving(String device) {
        return DEVICE_VALVE.equals(device) ? "CLOSED" : "OPEN";
    }

    public boolean spring = true;
    /**
     * What the switch commands, one of {@link #DEVICES}: it sets the fixed engraving of the lamps and the target flag and the
     * default captions; the outputs are the same for both (clockwise raises "close", counterclockwise "open"). Saved as
     * {@code Device} only when it is a valve, so a save from before loads as a breaker.
     */
    public String device = DEVICE_BREAKER;
    /**
     * Legend of the LEFT position (-1, off): OPEN on a new switch (the owner's rule, 2026-12-06: left reads OPEN and lights the
     * green OPEN lamp); STOP on a pump, TRIP on a breaker. A save from before keeps its own legend.
     */
    public String closeText = "OPEN";
    public String normalText = "NORMAL";
    /** Legend of the RIGHT position (+1, on): CLOSE on a new switch (it lights the red CLOSE lamp); START on a pump. */
    public String openText = "CLOSE";
    /**
     * Caption of the red lamp, the on lamp. A new switch reads CLOSE, like the white engraving on the red lens and target flag
     * (the owner's rule, 2026-12-06: red is always on / closed); a save from before keeps its own caption.
     */
    public String redText = "CLOSE";
    /** Caption of the green lamp, the off lamp: OPEN on a new switch (green is always off / open). */
    public String greenText = "OPEN";
    /** -1 left (OPEN, off), 0 NORMAL, +1 right (CLOSE, on). */
    public int position;
    /**
     * Latched: the last position the handle was moved to that was not NORMAL (-1 left, OPEN; +1 right, CLOSE; 0 never
     * operated). A baked model's target flag shows it when the lamp inputs say nothing (red after the right, on turn,
     * green after the left, off turn: not a setting; the {@code FlagRed} key of older saves is ignored); saved, and kept in step
     * on clients because every output change runs {@link ControlSwitchType#valuesChanged}.
     */
    public int lastOperated;
    /** Look: {@link PanelStyles} style and handle variant. */
    public String style = PanelStyles.newStyle(TYPE);
    public String variant = PanelStyles.defaultVariant(TYPE, style);

    @Override
    public void save(CompoundTag tag) {
        tag.putBoolean("Spring", spring);
        tag.putString("CloseText", closeText);
        tag.putString("NormalText", normalText);
        tag.putString("OpenText", openText);
        tag.putString("RedText", redText);
        tag.putString("GreenText", greenText);
        tag.putInt("Position", position);
        tag.putInt("LastOperated", lastOperated);
        if (DEVICE_VALVE.equals(device)) {
            tag.putString("Device", device);
        }
        PanelStyles.save(tag, style, variant);
    }

    @Override
    public void load(CompoundTag tag) {
        spring = !tag.contains("Spring") || tag.getBoolean("Spring");
        // A save always carries its legends; one that does not (hand-made data) reads as the legends every switch had before.
        closeText = text(tag, "CloseText", "CLOSE");
        normalText = text(tag, "NormalText", "NORMAL");
        openText = text(tag, "OpenText", "OPEN");
        // A save always carries both captions; one that does not (hand-made data) reads as the captions every switch had before.
        redText = text(tag, "RedText", "OPEN");
        greenText = text(tag, "GreenText", "CLOSED");
        position = spring ? NORMAL : Math.max(CLOSE, Math.min(OPEN, tag.getInt("Position")));
        lastOperated = Math.max(CLOSE, Math.min(OPEN, tag.getInt("LastOperated")));
        device = DEVICE_VALVE.equals(tag.getString("Device")) ? DEVICE_VALVE : DEVICE_BREAKER;
        style = PanelStyles.loadStyle(TYPE, tag);
        variant = PanelStyles.loadVariant(TYPE, tag, style);
    }

    private static String text(CompoundTag tag, String key, String fallback) {
        return tag.contains(key, Tag.TAG_STRING) ? ConfigSchema.cleanText(tag.getString(key), MAX_TEXT) : fallback;
    }
}
