package dev.bwr.mod.panel.component;

import dev.bwr.mod.BwrMod;
import dev.bwr.mod.panel.model.AnnunciatorBox;

import java.util.List;

/**
 * Annunciator window, 4x3 (spec 2.1): a backlit tile with up to four engraved lines; windows that touch draw as one
 * grouped box (the client's {@code AnnunciatorBoxes}).
 * The alarm condition (input above / below / equal to a setpoint) is display
 * behaviour only; the sequence is ISA-18.1 A, see {@link AnnunciatorLogic}.
 * Acknowledge and reset come from a pushbutton configured with that role for the
 * same group number ({@link AnnunciatorGroups}).
 *
 * <p>The state machine runs on both sides from the same input deltas, so the
 * flashing needs no packets of its own; the latched state is part of the
 * full-state sync and the save.
 */
public final class AnnunciatorType extends ComponentType {
    /**
     * The tile box (alpha.66): a box of {@code W x H} tiles ({@link #cells}: 3 x 2 cells a tile), each a full window with its own input. Only these
     * seven sizes are made (the 16x12 starts a new item); the old window type above keeps its own list and is no longer made.
     */
    public static final List<Footprint> GRID_FOOTPRINTS = List.of(Footprint.of(16, 12), Footprint.of(12, 8), Footprint.of(8, 8),
            Footprint.of(8, 6), Footprint.of(6, 4), Footprint.of(4, 6), Footprint.of(3, 6));
    public static final List<Footprint> FOOTPRINTS = List.of(Footprint.of(12, 8), Footprint.of(16, 12),
            // real sizes: one window tile, 2.8125 x 2.625 in, and a double size one (both retired)
            Footprint.of(1, 1), Footprint.of(2, 2),
            // alpha.60 size table: 8x6 and 8x8
            Footprint.of(8, 6), Footprint.of(8, 8),
            // alpha.66: three smaller windows, 6x4 and the two upright ones 3x6 and 4x6
            Footprint.of(6, 4), Footprint.of(3, 6), Footprint.of(4, 6));
    /** Retired: 1x1 and 2x2. */
    private static final java.util.Set<Integer> RETIRED = java.util.Set.of(2, 3);
    private static final List<ConfigField> SCHEMA = List.of(
            ConfigField.text("Line1", "component.bwr.field.line1", AnnunciatorData.MAX_TEXT),
            ConfigField.text("Line2", "component.bwr.field.line2", AnnunciatorData.MAX_TEXT),
            ConfigField.text("Line3", "component.bwr.field.line3", AnnunciatorData.MAX_TEXT),
            ConfigField.text("Line4", "component.bwr.field.line4", AnnunciatorData.MAX_TEXT),
            ConfigField.color("Color", "component.bwr.field.tile_color"),
            ConfigField.choice("Condition", "component.bwr.field.condition", AnnunciatorData.CONDITIONS),
            ConfigField.decimal("Setpoint", "component.bwr.field.setpoint", -AnnunciatorData.LIMIT, AnnunciatorData.LIMIT),
            ConfigField.decimal("Deadband", "component.bwr.field.ann_deadband", 0.0, AnnunciatorData.LIMIT),
            ConfigField.integer("AnnGroup", "component.bwr.field.ann_group", AnnunciatorData.MIN_GROUP, AnnunciatorData.MAX_GROUP),
            ConfigField.choice("Reset", "component.bwr.field.reset_mode", AnnunciatorData.RESET_MODES));
    /** The alarm behaviour of a window ({@link AnnunciatorData#mode}): the last setting of a tile. */
    public static final ConfigField MODE_FIELD = ConfigField.choice("Mode", "component.bwr.field.ann_mode", AnnunciatorData.MODES);
    private static final List<ConfigField> TILE_SCHEMA = java.util.stream.Stream.concat(SCHEMA.stream(), java.util.stream.Stream.of(MODE_FIELD)).toList();
    private static final List<PortSpec> INPUTS = List.of(PortSpec.of("input"));
    private final boolean grid;

    /** The old single window ({@code bwr:annunciator}) or, with {@code grid}, the tile box ({@code bwr:annunciator_box}). */
    AnnunciatorType(boolean grid) {
        super(BwrMod.id(grid ? "annunciator_box" : "annunciator"));
        this.grid = grid;
    }

    /** Whether this is the tile box type. */
    public boolean isGrid() {
        return grid;
    }

    /**
     * The settings of one tile (and of an old window, which is its own tile 0): what the editor's settings column sends with the tile's
     * number. The old window's own list ({@link #configSchema}) plus the alarm behaviour ({@link #MODE_FIELD}).
     */
    public static List<ConfigField> tileSchema() {
        return TILE_SCHEMA;
    }

    @Override
    public int realSizes() {
        return grid ? 0 : 2;
    }

    /** A new item starts at 16x12 (alpha.66; it was 8x6 since the alpha.60 size table). */
    @Override
    public Footprint realDefaultFootprint() {
        return grid ? null : Footprint.of(16, 12);
    }

    /** Sizes added after the real sizes (two in the alpha.60 size table, three in alpha.66); see {@link ComponentType#appendedSizes()}. */
    @Override
    public int appendedSizes() {
        return grid ? 0 : 5;
    }

    /** Retired sizes, by index into {@link #FOOTPRINTS}: still placeable from an old stack or a saved part, no longer offered ({@link Footprints}). */
    @Override
    public java.util.Set<Integer> retiredFootprints() {
        return grid ? java.util.Set.of() : RETIRED;
    }

    @Override
    public List<Footprint> footprints() {
        return grid ? GRID_FOOTPRINTS : FOOTPRINTS;
    }

    @Override
    public ComponentData createData() {
        return grid ? AnnunciatorData.grid(1, 1) : new AnnunciatorData();
    }

    /**
     * A box's size counts its tiles (16x12 is 16 columns by 12 rows); a tile takes {@link AnnunciatorBox#TILE_CELLS_W} x
     * {@link AnnunciatorBox#TILE_CELLS_H} cells, so it is 1.5 times as wide as tall and a 6x4 box covers 18 x 8 cells.
     */
    @Override
    public Footprint cells(Footprint size) {
        return grid ? Footprint.of(size.w() * AnnunciatorBox.TILE_CELLS_W, size.h() * AnnunciatorBox.TILE_CELLS_H) : size;
    }

    @Override
    public boolean sizedInTiles() {
        return grid;
    }

    @Override
    public Footprint sizeOf(PanelComponent component) {
        return grid && component.data() instanceof AnnunciatorData data ? Footprint.of(data.cols(), data.rows()) : super.sizeOf(component);
    }

    /** A box is made with one tile per column and row of its size. */
    @Override
    public ComponentData createData(Footprint footprint) {
        return grid ? AnnunciatorData.grid(footprint.w(), footprint.h()) : new AnnunciatorData();
    }

    /** A box has no settings of its own: its tiles are set one at a time ({@code Tile} in a configure edit, {@link #tileSchema}). */
    @Override
    public List<ConfigField> configSchema() {
        return grid ? List.of() : SCHEMA;
    }

    @Override
    public List<PortSpec> inputPorts(ComponentData data) {
        return data instanceof AnnunciatorData ann && ann.isGrid() ? ann.portList() : INPUTS;
    }

    @Override
    public String labelPrefix() {
        return "AN";
    }

    @Override
    public void valuesChanged(PanelComponent component) {
        evaluate(component);
    }

    /** A config edit may have moved the setpoint: judge the current input again. A load never sounds the horn. */
    @Override
    public void onLoaded(PanelComponent component) {
        evaluate(component);
        AnnunciatorData data = (AnnunciatorData) component.data();
        for (int i = 0; i < data.tileCount(); i++) {
            data.tile(i).alarmEdge = false;
            data.tile(i).ringEdge = false;
        }
        data.edgesPending = false;
    }

    /**
     * An input just stored (server): a tile that went into alarm because of it starts the group's horn, unless this is a re-read (a
     * load, a rebind). However many tiles changed, the horn and the bell are asked for once.
     */
    @Override
    public void inputsChanged(net.minecraft.server.level.ServerLevel level, dev.bwr.mod.panel.PanelBlockEntity owner, PanelComponent component, boolean quiet) {
        AnnunciatorData root = (AnnunciatorData) component.data();
        if (!root.edgesPending) {
            return; // nothing went into or out of alarm or ring-back since the last call
        }
        root.edgesPending = false;
        boolean edge = false;
        boolean ring = false;
        boolean ringIn = false;
        for (int i = 0; i < root.tileCount(); i++) {
            AnnunciatorData data = root.tile(i);
            edge |= data.alarmEdge;
            data.alarmEdge = false;
            if (data.ringEdge) {
                ring = true;
                // only a tile that went INTO ring-back starts the bell; one that left it (back in alarm) must not restart a silenced bell
                ringIn |= data.logic.state() == AnnunciatorLogic.State.RINGBACK;
                data.ringEdge = false;
            }
        }
        if (ring && !quiet) {
            AnnunciatorGroups.syncRingback(level, owner, ringIn);
        }
        if (edge && !quiet) {
            AnnunciatorGroups.newAlarm(level, owner);
        }
    }

    @Override
    public void inputChanged(PanelComponent component, int index) {
        AnnunciatorData root = (AnnunciatorData) component.data();
        if (index >= 0 && index < root.tileCount()) {
            evaluateTile(component, root, index); // only the tile whose input changed is judged again
        }
    }

    private static void evaluate(PanelComponent component) {
        AnnunciatorData root = (AnnunciatorData) component.data();
        for (int i = 0; i < root.tileCount(); i++) {
            evaluateTile(component, root, i);
        }
    }

    private static void evaluateTile(PanelComponent component, AnnunciatorData root, int i) {
        double input = component.input(i);
        if (Double.isNaN(input)) {
            return; // no signal holds the state
        }
        AnnunciatorData data = root.tile(i);
        AnnunciatorLogic.State before = data.logic.state();
        if (data.logic.update(data.alarming(input))) {
            root.latchedChanged();
            AnnunciatorLogic.State after = data.logic.state();
            // A SILENT window or an indicator raises no edge at all: it never starts, holds or restarts the horn or the bell.
            data.alarmEdge = data.sounds() && after == AnnunciatorLogic.State.ALARM;
            // into ring-back (the bell starts) or out of it by the condition coming back (the bell may stop)
            data.ringEdge = data.sounds() && (after == AnnunciatorLogic.State.RINGBACK || before == AnnunciatorLogic.State.RINGBACK);
            root.edgesPending |= data.alarmEdge || data.ringEdge;
        }
    }
}
