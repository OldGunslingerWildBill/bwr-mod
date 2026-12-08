package dev.bwr.mod.panel.component;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.List;

/**
 * Annunciator window configuration (engraved text, tile colour, alarm
 * condition, group, reset mode, alarm behaviour {@link #mode}) and its latched {@link AnnunciatorLogic} state,
 * which is saved so an unacknowledged alarm survives a restart (and, with it, the simulated trip of the TEST button, {@code AlarmTest}).
 *
 * <p>Two shapes share this class. An <em>old window</em> (type {@code bwr:annunciator}, still loaded and working but no longer
 * made) is one window: the fields of this object are its settings and its input is port 0. A <em>tile box</em> (type
 * {@code bwr:annunciator_box}) is {@code cols x rows} tiles (each 3 x 2 cells of the panel when placed), each a full window with its own input port
 * (tile {@code row * cols + col}). Tile 0 is this object itself; the others are plain objects held in {@link #more}, so
 * everything written for one window (the fields, {@link #logic}, the edges) is a tile's too. A tile box saves only the tiles
 * that differ from a blank one.
 */
public final class AnnunciatorData extends ComponentData {
    public static final int MAX_TEXT = 12;
    public static final int MIN_GROUP = 1;
    public static final int MAX_GROUP = 8;
    public static final String RESET_AUTO = "auto";
    public static final String RESET_MANUAL = "manual";
    public static final List<String> RESET_MODES = List.of(RESET_AUTO, RESET_MANUAL);
    /** The full sequence: fast flash and horn, steady at ACK, ring-back with the bell. The default, and what every window was before the setting. */
    public static final String MODE_ALARM = "alarm";
    /** The same flashing sequence, ACK and RESET, but this window never starts the horn or the ring-back bell. */
    public static final String MODE_SILENT = "silent";
    /** A plain ON/OFF indicator: steady while the condition is true, dark while it is false; no flash, no sound, nothing to acknowledge. */
    public static final String MODE_INDICATOR = "indicator";
    public static final List<String> MODES = List.of(MODE_ALARM, MODE_SILENT, MODE_INDICATOR);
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
    /**
     * The window's alarm behaviour, one of {@link #MODES}; saved only when it is not {@link #MODE_ALARM}, so an old save loads as ALARM.
     * Change it with {@link #setMode}, which keeps {@link #logic} in step.
     */
    public String mode = MODE_ALARM;
    public final AnnunciatorLogic logic = new AnnunciatorLogic();
    /** Not saved: set when an input has just put this window into alarm; {@link AnnunciatorType#inputsChanged} takes it and sounds the group's horn. */
    public boolean alarmEdge;
    /** Not saved: set when an input has just put this window into ring-back or taken it out of it; {@link AnnunciatorType#inputsChanged} takes it and starts or stops the group's bell. */
    public boolean ringEdge;
    /** Not saved, kept on the root object of a box: some tile has an unconsumed {@link #alarmEdge} or {@link #ringEdge}. */
    public boolean edgesPending;

    /** Not saved: whether the input was wired at the last re-read, so that unlinking it (not a machine that is merely unloaded) can be told. */
    private boolean wasLinked;

    private static final AnnunciatorData[] NO_TILES = new AnnunciatorData[0];
    private final boolean grid;
    private int cols = 1;
    private int rows = 1;
    /** Tiles 1 .. n-1 of a tile box (tile 0 is this object). */
    private AnnunciatorData[] more = NO_TILES;
    private List<PortSpec> ports;

    public AnnunciatorData() {
        this(false);
    }

    private AnnunciatorData(boolean grid) {
        this.grid = grid;
    }

    /** A tile box of {@code cols x rows} blank tiles. */
    public static AnnunciatorData grid(int cols, int rows) {
        AnnunciatorData data = new AnnunciatorData(true);
        data.resize(cols, rows);
        return data;
    }

    private void resize(int newCols, int newRows) {
        cols = Math.max(1, Math.min(16, newCols));
        rows = Math.max(1, Math.min(16, newRows));
        more = new AnnunciatorData[cols * rows - 1];
        for (int i = 0; i < more.length; i++) {
            more[i] = new AnnunciatorData(false);
        }
        ports = null;
    }

    @Override
    public boolean sparseInputs() {
        return grid;
    }

    /** Whether this is a tile box (false: an old single window). */
    public boolean isGrid() {
        return grid;
    }

    public int cols() {
        return cols;
    }

    public int rows() {
        return rows;
    }

    /** How many tiles: {@code cols * rows} for a box, 1 for an old window. */
    public int tileCount() {
        return more.length + 1;
    }

    /** Tile {@code index} (row major), or null off the box. */
    public AnnunciatorData tile(int index) {
        return index == 0 ? this : index > 0 && index <= more.length ? more[index - 1] : null;
    }

    public AnnunciatorData tile(int col, int row) {
        return col < 0 || row < 0 || col >= cols || row >= rows ? null : tile(row * cols + col);
    }

    /** The input ports: one for an old window, one per tile (named {@code r<row>c<col>}, from 1) for a box. */
    public List<PortSpec> portList() {
        if (!grid) {
            return List.of(PortSpec.of("input"));
        }
        if (ports == null) {
            java.util.ArrayList<PortSpec> list = new java.util.ArrayList<>(tileCount());
            for (int row = 0; row < rows; row++) {
                for (int col = 0; col < cols; col++) {
                    list.add(PortSpec.tile("r" + (row + 1) + "c" + (col + 1), row + 1, col + 1));
                }
            }
            ports = List.copyOf(list);
        }
        return ports;
    }

    /** Sets {@link #mode} (anything unknown is {@link #MODE_ALARM}); returns whether it changed. A window made an indicator drops its latched state. */
    public boolean setMode(String next) {
        String clean = MODES.contains(next) ? next : MODE_ALARM;
        boolean changed = !clean.equals(mode);
        mode = clean;
        logic.setIndicator(MODE_INDICATOR.equals(clean));
        return changed;
    }

    /** Whether this window may sound the horn and the ring-back bell and counts as unacknowledged for them: only in {@link #MODE_ALARM}. */
    public boolean sounds() {
        return MODE_ALARM.equals(mode);
    }

    /** Whether the tile has no text, so it draws as an empty window (a tile with a signal but no text still alarms). */
    public boolean blank() {
        return line1.isEmpty() && line2.isEmpty() && line3.isEmpty() && line4.isEmpty();
    }

    /** Whether every setting of this tile is the blank default and it is at rest: it need not be saved. */
    private boolean isDefaultTile() {
        return blank() && color == DEFAULT_COLOR && condition.equals(AnnunciatorLogic.ABOVE) && setpoint == 0.5 && group == MIN_GROUP
                && deadband == 0.0 && resetMode.equals(RESET_AUTO) && mode.equals(MODE_ALARM) && logic.stateId() == 0 && !logic.condition() && !logic.tested();
    }

    /** The settings of tile {@code index} as a full tag (every key), for a config edit to merge into. */
    public CompoundTag tileTag(int index) {
        AnnunciatorData tile = tile(index);
        CompoundTag tag = new CompoundTag();
        if (tile != null) {
            tile.saveWindow(tag, false);
        }
        return tag;
    }

    /** Server: replaces the settings of tile {@code index} with a merged config tag; returns whether the tile exists. */
    public boolean loadTile(int index, CompoundTag merged) {
        AnnunciatorData tile = tile(index);
        if (tile == null) {
            return false;
        }
        tile.loadWindow(merged);
        latchedChanged();
        return true;
    }

    /** A re-read of the inputs (server): a tile whose input was just unlinked goes back to normal and its sounds stop if nothing else alarms. */
    @Override
    public void sampleContent(net.minecraft.world.level.Level level, dev.bwr.mod.panel.PanelBlockEntity owner, PanelComponent component) {
        for (int i = 0; i < tileCount(); i++) {
            AnnunciatorData tile = tile(i);
            if (component.source(i) != InputSources.NONE) {
                tile.wasLinked = true;
            } else if (tile.wasLinked) {
                tile.wasLinked = false;
                if (tile.logic.clear()) {
                    latchedChanged();
                    tile.alarmEdge = false;
                    tile.ringEdge = false;
                    component.touch();
                    owner.setChanged();
                    if (level instanceof net.minecraft.server.level.ServerLevel server) {
                        AnnunciatorGroups.afterCleared(server, owner);
                    }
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
        if (!grid) {
            saveWindow(tag, false);
            return;
        }
        tag.putInt("Cols", cols);
        tag.putInt("Rows", rows);
        net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
        for (int i = 0; i < tileCount(); i++) {
            AnnunciatorData tile = tile(i);
            if (!tile.isDefaultTile()) {
                CompoundTag entry = new CompoundTag();
                entry.putInt("I", i);
                tile.saveWindow(entry, true);
                list.add(entry);
            }
        }
        if (!list.isEmpty()) {
            tag.put("Tiles", list);
        }
    }

    /** One window's settings and state; {@code sparse} writes only what is not the default (a tile of a box). */
    private void saveWindow(CompoundTag tag, boolean sparse) {
        if (!sparse || !line1.isEmpty()) {
            tag.putString("Line1", line1);
        }
        if (!sparse || !line2.isEmpty()) {
            tag.putString("Line2", line2);
        }
        if (!line3.isEmpty()) {
            tag.putString("Line3", line3);
        }
        if (!line4.isEmpty()) {
            tag.putString("Line4", line4);
        }
        if (!sparse || color != DEFAULT_COLOR) {
            tag.putInt("Color", color);
        }
        if (!sparse || !condition.equals(AnnunciatorLogic.ABOVE)) {
            tag.putString("Condition", condition);
        }
        if (!sparse || setpoint != 0.5) {
            tag.putDouble("Setpoint", setpoint);
        }
        if (!sparse || group != MIN_GROUP) {
            tag.putInt("AnnGroup", group);
        }
        if (!sparse || !resetMode.equals(RESET_AUTO)) {
            tag.putString("Reset", resetMode);
        }
        if (deadband > 0.0) {
            tag.putDouble("Deadband", deadband);
        }
        if (!mode.equals(MODE_ALARM)) {
            tag.putString("Mode", mode); // never written for ALARM: a save from before the setting is unchanged
        }
        if (!sparse || logic.stateId() != 0) {
            tag.putInt("AlarmState", logic.stateId());
        }
        if (!sparse || logic.condition()) {
            tag.putBoolean("AlarmCondition", logic.condition());
        }
        if (logic.tested()) {
            tag.putBoolean("AlarmTest", true); // the simulated trip of the TEST button; never written for a window that is not under test
        }
    }

    @Override
    public void load(CompoundTag tag) {
        if (!grid) {
            loadWindow(tag);
            return;
        }
        resize(tag.contains("Cols", Tag.TAG_ANY_NUMERIC) ? tag.getInt("Cols") : 1, tag.contains("Rows", Tag.TAG_ANY_NUMERIC) ? tag.getInt("Rows") : 1);
        loadWindow(new CompoundTag()); // tile 0 starts blank; a saved entry replaces it
        net.minecraft.nbt.ListTag list = tag.getList("Tiles", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            AnnunciatorData tile = tile(entry.getInt("I"));
            if (tile != null) {
                tile.loadWindow(entry);
            }
        }
    }

    /** Reads what {@link #saveWindow} wrote (a missing key is the default). */
    private void loadWindow(CompoundTag tag) {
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
        setMode(tag.getString("Mode")); // before the state is restored: an indicator has none
        logic.restore(tag.getInt("AlarmState"), tag.getBoolean("AlarmCondition"), tag.getBoolean("AlarmTest"));
    }
}
