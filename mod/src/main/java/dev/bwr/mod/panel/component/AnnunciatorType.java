package dev.bwr.mod.panel.component;

import dev.bwr.mod.BwrMod;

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
    private static final List<PortSpec> INPUTS = List.of(PortSpec.of("input"));

    AnnunciatorType() {
        super(BwrMod.id("annunciator"));
    }

    @Override
    public int realSizes() {
        return 2;
    }

    /** A new item starts at 16x12 (alpha.66; it was 8x6 since the alpha.60 size table). */
    @Override
    public Footprint realDefaultFootprint() {
        return Footprint.of(16, 12);
    }

    /** Sizes added after the real sizes (two in the alpha.60 size table, three in alpha.66); see {@link ComponentType#appendedSizes()}. */
    @Override
    public int appendedSizes() {
        return 5;
    }

    /** Retired sizes, by index into {@link #FOOTPRINTS}: still placeable from an old stack or a saved part, no longer offered ({@link Footprints}). */
    @Override
    public java.util.Set<Integer> retiredFootprints() {
        return RETIRED;
    }

    @Override
    public List<Footprint> footprints() {
        return FOOTPRINTS;
    }

    @Override
    public ComponentData createData() {
        return new AnnunciatorData();
    }

    @Override
    public List<ConfigField> configSchema() {
        return SCHEMA;
    }

    @Override
    public List<PortSpec> inputPorts(ComponentData data) {
        return INPUTS;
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
        ((AnnunciatorData) component.data()).alarmEdge = false;
        ((AnnunciatorData) component.data()).ringEdge = false;
    }

    /** An input just stored (server): a window that went into alarm because of it starts the group's horn, unless this is a re-read (a load, a rebind). */
    @Override
    public void inputsChanged(net.minecraft.server.level.ServerLevel level, dev.bwr.mod.panel.PanelBlockEntity owner, PanelComponent component, boolean quiet) {
        AnnunciatorData data = (AnnunciatorData) component.data();
        boolean edge = data.alarmEdge;
        data.alarmEdge = false;
        boolean ring = data.ringEdge;
        data.ringEdge = false;
        if (ring && !quiet) {
            AnnunciatorGroups.syncRingback(level, owner, data.logic.state() == AnnunciatorLogic.State.RINGBACK);
        }
        if (edge && !quiet) {
            AnnunciatorGroups.newAlarm(level, owner);
        }
    }

    private static void evaluate(PanelComponent component) {
        double input = component.input(0);
        if (Double.isNaN(input)) {
            return; // no signal holds the state
        }
        AnnunciatorData data = (AnnunciatorData) component.data();
        AnnunciatorLogic.State before = data.logic.state();
        if (data.logic.update(data.alarming(input))) {
            data.latchedChanged();
            AnnunciatorLogic.State after = data.logic.state();
            data.alarmEdge = after == AnnunciatorLogic.State.ALARM;
            // into ring-back (the bell starts) or out of it by the condition coming back (the bell may stop)
            data.ringEdge = after == AnnunciatorLogic.State.RINGBACK || before == AnnunciatorLogic.State.RINGBACK;
        }
    }
}
