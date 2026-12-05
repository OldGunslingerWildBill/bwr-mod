package dev.bwr.mod.panel.component;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.List;

/**
 * Annunciator window configuration (engraved text, tile colour, alarm
 * condition, group, reset mode) and its latched {@link AnnunciatorLogic} state,
 * which is saved so an unacknowledged alarm survives a restart.
 */
public final class AnnunciatorData extends ComponentData {
    public static final int MAX_TEXT = 12;
    public static final int MIN_GROUP = 1;
    public static final int MAX_GROUP = 8;
    public static final String RESET_AUTO = "auto";
    public static final String RESET_MANUAL = "manual";
    public static final List<String> RESET_MODES = List.of(RESET_AUTO, RESET_MANUAL);
    public static final List<String> CONDITIONS = List.of(AnnunciatorLogic.ABOVE, AnnunciatorLogic.BELOW, AnnunciatorLogic.EQUALS);
    public static final int DEFAULT_COLOR = 0xFFB000;
    public static final double LIMIT = 1.0e9;

    public String line1 = "";
    public String line2 = "";
    /** Lines 3 and 4 of the legend (a window prints up to four); saved only when not empty, so an old save is unchanged. */
    public String line3 = "";
    public String line4 = "";
    public int color = DEFAULT_COLOR;
    public String condition = AnnunciatorLogic.ABOVE;
    public double setpoint = 0.5;
    public int group = MIN_GROUP;
    /** How far past the setpoint the input must come back before the alarm clears (0, the default, is none); stops a noisy signal re-alarming. */
    public double deadband;
    public String resetMode = RESET_AUTO;
    public final AnnunciatorLogic logic = new AnnunciatorLogic();
    /** Not saved: set when an input has just put this window into alarm; {@link AnnunciatorType#inputsChanged} takes it and sounds the group's horn. */
    public boolean alarmEdge;
    /** Not saved: set when an input has just put this window into ring-back or taken it out of it; {@link AnnunciatorType#inputsChanged} takes it and starts or stops the group's bell. */
    public boolean ringEdge;

    /** Not saved: whether the input was wired at the last re-read, so that unlinking it (not a machine that is merely unloaded) can be told. */
    private boolean wasLinked;

    /** A re-read of the window's input (server): a window whose input was just unlinked goes back to normal and its sounds stop if nothing else alarms. */
    @Override
    public void sampleContent(net.minecraft.world.level.Level level, dev.bwr.mod.panel.PanelBlockEntity owner, PanelComponent component) {
        if (component.source(0) != InputSources.NONE) {
            wasLinked = true;
        } else if (wasLinked) {
            wasLinked = false;
            if (logic.clear()) {
                latchedChanged();
                alarmEdge = false;
                ringEdge = false;
                component.touch();
                owner.setChanged();
                if (level instanceof net.minecraft.server.level.ServerLevel server) {
                    AnnunciatorGroups.afterCleared(server, owner);
                }
            }
        }
    }

    /** The legend's non-empty lines, top to bottom (at most four); allocates, so call it once per revision. */
    public String[] legend() {
        return java.util.stream.Stream.of(line1, line2, line3, line4).filter(line -> !line.isEmpty()).toArray(String[]::new);
    }

    /** Whether the alarm condition holds for this input value. */
    public boolean alarming(double input) {
        if (AnnunciatorLogic.evaluate(condition, input, setpoint)) {
            return true;
        }
        if (deadband > 0.0 && logic.condition() && !Double.isNaN(input)) {
            return switch (condition) { // still in alarm until it is back past the deadband
                case AnnunciatorLogic.ABOVE -> input > setpoint - deadband;
                case AnnunciatorLogic.BELOW -> input < setpoint + deadband;
                default -> false;
            };
        }
        return false;
    }

    @Override
    public void save(CompoundTag tag) {
        tag.putString("Line1", line1);
        tag.putString("Line2", line2);
        if (!line3.isEmpty()) {
            tag.putString("Line3", line3);
        }
        if (!line4.isEmpty()) {
            tag.putString("Line4", line4);
        }
        tag.putInt("Color", color);
        tag.putString("Condition", condition);
        tag.putDouble("Setpoint", setpoint);
        tag.putInt("AnnGroup", group);
        tag.putString("Reset", resetMode);
        if (deadband > 0.0) {
            tag.putDouble("Deadband", deadband);
        }
        tag.putInt("AlarmState", logic.stateId());
        tag.putBoolean("AlarmCondition", logic.condition());
    }

    @Override
    public void load(CompoundTag tag) {
        line1 = ConfigSchema.cleanText(tag.getString("Line1"), MAX_TEXT);
        line2 = ConfigSchema.cleanText(tag.getString("Line2"), MAX_TEXT);
        line3 = ConfigSchema.cleanText(tag.getString("Line3"), MAX_TEXT);
        line4 = ConfigSchema.cleanText(tag.getString("Line4"), MAX_TEXT);
        color = tag.contains("Color", Tag.TAG_ANY_NUMERIC) ? tag.getInt("Color") & 0xFFFFFF : DEFAULT_COLOR;
        String savedCondition = tag.getString("Condition");
        condition = CONDITIONS.contains(savedCondition) ? savedCondition : AnnunciatorLogic.ABOVE;
        double savedSetpoint = tag.getDouble("Setpoint");
        setpoint = tag.contains("Setpoint", Tag.TAG_ANY_NUMERIC) && Double.isFinite(savedSetpoint)
                ? Math.max(-LIMIT, Math.min(LIMIT, savedSetpoint)) : 0.5;
        group = tag.contains("AnnGroup", Tag.TAG_ANY_NUMERIC) ? Math.max(MIN_GROUP, Math.min(MAX_GROUP, tag.getInt("AnnGroup"))) : MIN_GROUP;
        double savedBand = tag.getDouble("Deadband");
        deadband = tag.contains("Deadband", Tag.TAG_ANY_NUMERIC) && Double.isFinite(savedBand) ? Math.max(0.0, Math.min(LIMIT, savedBand)) : 0.0;
        String savedReset = tag.getString("Reset");
        resetMode = RESET_MODES.contains(savedReset) ? savedReset : RESET_AUTO;
        logic.setManualReset(RESET_MANUAL.equals(resetMode));
        logic.restore(tag.getInt("AlarmState"), tag.getBoolean("AlarmCondition"));
    }
}
