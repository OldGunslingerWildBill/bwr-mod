package dev.bwr.mod.panel.component;

import dev.bwr.mod.BwrMod;

import java.util.List;

/**
 * Annunciator control module: the ACK, RESET, SILENCE and TEST pushbuttons of an annunciator box in one part (real
 * size 2 x 1 cells). Each is momentary like a pushbutton: its output is 1 while held and 0 otherwise, and only one
 * is held at a time (all four act once, on the press). Which button a click operates is the quarter of the face it lands on ({@link #clickValue}).
 *
 * <ul>
 *   <li>ACK and RESET do what a pushbutton with that role does today ({@link AnnunciatorGroups}) for the module's
 *       group, once per press: they are the ISA-18.1 sequence's own acknowledge and reset, nothing more.</li>
 *   <li>SILENCE stops the group's annunciator horn ({@link dev.bwr.mod.alarm.AlarmHorns}) without acknowledging anything: the windows keep
 *       flashing and the next new alarm sounds the horn again. It is also an output, for a program or a sink to use.</li>
 *   <li>TEST puts a simulated trip on every annunciator window of the module's set, of every group number
 *       ({@link AnnunciatorGroups#test}), once per press: nothing needs to be held. Every window at rest goes into alarm (fast flash) and
 *       the set's horn sounds, as if its alarm had come in; ACK and RESET then clear it like a real trip (ACK makes it steady and stops the horn,
 *       RESET puts it out, unless its real condition is in). A window already in alarm, acknowledged or ringing back is left as it is, and plain
 *       indicators and blank tiles are left alone. The simulated trip is the window's own memory ({@link AnnunciatorLogic#test}); it sends
 *       nothing to the plant and is not an output. The module's {@code test} output is still 1 while the button is held down and 0
 *       otherwise, and the client draws every window flashing while it is ({@code AnnunciatorBoxes}), so an indicator or an unlit lamp
 *       is seen to light for as long as the button is physically down.</li>
 * </ul>
 * The boards a module reaches are the panel blocks that touch its own and, since alpha.66, the annunciator panels it was
 * linked to with the Networking Wrench ({@link BoardLinks}, {@link AnnunciatorGroups#linkedSet}): one set for ACK, RESET,
 * SILENCE, TEST and the horn.
 * Nothing here acts without a press.
 */
public final class AnnunciatorControlType extends PanelInputType {
    public static final int ACK = 0;
    public static final int RESET = 1;
    public static final int SILENCE = 2;
    public static final int TEST = 3;
    public static final int BUTTONS = 4;
    public static final List<Footprint> FOOTPRINTS = List.of(Footprint.of(24, 6),
            // real sizes: four 12 mm buttons in a row, and a double size one (both retired)
            Footprint.of(2, 1), Footprint.of(4, 2),
            // alpha.60 size table: 16x4, and 32x8 where a new item starts
            Footprint.of(16, 4), Footprint.of(32, 8));
    /** Retired: 2x1 and 4x2. */
    private static final java.util.Set<Integer> RETIRED = java.util.Set.of(1, 2);
    private static final List<ConfigField> SCHEMA = List.of(
            ConfigField.integer("AnnGroup", "component.bwr.field.ann_group", AnnunciatorData.MIN_GROUP, AnnunciatorData.MAX_GROUP));
    private static final List<PortSpec> OUTPUTS = List.of(PortSpec.of("ack"), PortSpec.of("reset"), PortSpec.of("silence"),
            PortSpec.of("test"));

    AnnunciatorControlType() {
        super(BwrMod.id("annunciator_control"));
    }

    @Override
    public int realSizes() {
        return 2;
    }

    /** A new item starts at 32x8 (alpha.60 size table). */
    @Override
    public Footprint realDefaultFootprint() {
        return Footprint.of(32, 8);
    }

    /** Sizes added after the real sizes (the alpha.60 size table); see {@link ComponentType#appendedSizes()}. */
    @Override
    public int appendedSizes() {
        return 2;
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
        return new AnnunciatorControlData();
    }

    @Override
    public List<ConfigField> configSchema() {
        return SCHEMA;
    }

    @Override
    public List<PortSpec> outputPorts(ComponentData data) {
        return OUTPUTS;
    }

    @Override
    public String labelPrefix() {
        return "ACM";
    }

    @Override
    public boolean holdable() {
        return true;
    }

    /** The button under a click: the quarter of the face it is in, left to right ACK, RESET, SILENCE, TEST. */
    public static int buttonAt(double width, double cellX) {
        return (int) Math.max(0, Math.min(BUTTONS - 1, Math.floor(cellX / (width / BUTTONS))));
    }

    @Override
    public double clickValue(PanelComponent component, double cellX, double cellY) {
        return buttonAt(component.w(), cellX);
    }

    @Override
    public boolean operate(OperateContext context, OperateAction action, double value) {
        PanelComponent component = context.component();
        switch (action) {
            case PRESS -> {
                if (!Double.isFinite(value)) {
                    return false;
                }
                int button = Math.max(0, Math.min(BUTTONS - 1, (int) Math.round(value)));
                boolean edge = component.output(button) == 0.0;
                for (int i = 0; i < BUTTONS; i++) {
                    if (i != button && component.output(i) != 0.0) {
                        context.setOutput(i, 0.0); // only one button is under the finger
                    }
                }
                context.setOutput(button, 1.0);
                armFailsafe(context);
                if (edge) {
                    int group = ((AnnunciatorControlData) component.data()).group;
                    int acknowledged = 0;
                    switch (button) {
                        case ACK -> acknowledged = AnnunciatorGroups.acknowledge(context.level(), context.owner(), group);
                        case RESET -> AnnunciatorGroups.reset(context.level(), context.owner(), group);
                        case SILENCE -> AnnunciatorGroups.silence(context.level(), context.owner());
                        case TEST -> AnnunciatorGroups.test(context.level(), context.owner());
                        default -> {
                        }
                    }
                    if (acknowledged == 0) { // ACK, RESET, SILENCE and TEST all click; the acknowledge sound starts with this same click: never both
                        dev.bwr.mod.alarm.AlarmSounds.buttonClick(context.level(), context.owner().getBlockPos());
                    }
                }
                return true;
            }
            case RELEASE -> {
                disarm(context);
                for (int i = 0; i < BUTTONS; i++) {
                    if (component.output(i) != 0.0) {
                        context.setOutput(i, 0.0);
                    }
                }
                return true;
            }
            default -> {
                return false;
            }
        }
    }
}
