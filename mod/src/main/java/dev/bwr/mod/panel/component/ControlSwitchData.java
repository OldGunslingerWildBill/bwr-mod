package dev.bwr.mod.panel.component;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/**
 * GE style pistol-grip control switch: handle labels, lamp captions, whether it
 * springs back to NORMAL, and the latched position (only meaningful without
 * the spring; a spring-return switch always loads at NORMAL).
 *
 * <p>US plant practice, the same in every drawing of the switch: position +1 is the turn to the RIGHT and the
 * "on" action (start a pump, open a valve, close a breaker); its legend is {@link #openText} and it raises the
 * "open" output. Position -1 is the turn to the LEFT and the "off" action (stop, trip, close a valve); its legend
 * is {@link #closeText} and it raises the "close" output. The red lamp is the on lamp (running, open, breaker
 * closed), the green lamp the off lamp. The names CLOSE and OPEN are the valve reading and are kept because the
 * saved keys and the output ports carry them; on a breaker switch the RIGHT legend ({@code OpenText}) reads CLOSE
 * and the left one TRIP.
 */
public final class ControlSwitchData extends ComponentData {
    public static final String TYPE = "control_switch";
    public static final int MAX_TEXT = 8;
    /** The left position: the off action. */
    public static final int CLOSE = -1;
    public static final int NORMAL = 0;
    /** The right position: the on action. */
    public static final int OPEN = 1;

    public boolean spring = true;
    /** Legend of the LEFT position (-1, off): CLOSE on a valve, STOP on a pump, TRIP on a breaker. */
    public String closeText = "CLOSE";
    public String normalText = "NORMAL";
    /** Legend of the RIGHT position (+1, on): OPEN on a valve, START on a pump, CLOSE on a breaker. */
    public String openText = "OPEN";
    /** Caption of the red lamp, the on lamp (open / running / breaker closed, US convention). */
    public String redText = "OPEN";
    /** Caption of the green lamp, the off lamp (closed / stopped / breaker open). */
    public String greenText = "CLOSED";
    /** -1 left (off, CLOSE), 0 NORMAL, +1 right (on, OPEN). */
    public int position;
    /**
     * Latched: the last position the handle was moved to that was not NORMAL (-1 CLOSE, +1 OPEN, 0 never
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
        PanelStyles.save(tag, style, variant);
    }

    @Override
    public void load(CompoundTag tag) {
        spring = !tag.contains("Spring") || tag.getBoolean("Spring");
        closeText = text(tag, "CloseText", "CLOSE");
        normalText = text(tag, "NormalText", "NORMAL");
        openText = text(tag, "OpenText", "OPEN");
        redText = text(tag, "RedText", "OPEN");
        greenText = text(tag, "GreenText", "CLOSED");
        position = spring ? NORMAL : Math.max(CLOSE, Math.min(OPEN, tag.getInt("Position")));
        lastOperated = Math.max(CLOSE, Math.min(OPEN, tag.getInt("LastOperated")));
        style = PanelStyles.loadStyle(TYPE, tag);
        variant = PanelStyles.loadVariant(TYPE, tag, style);
    }

    private static String text(CompoundTag tag, String key, String fallback) {
        return tag.contains(key, Tag.TAG_STRING) ? ConfigSchema.cleanText(tag.getString(key), MAX_TEXT) : fallback;
    }
}
