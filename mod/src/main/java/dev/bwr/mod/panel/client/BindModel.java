package dev.bwr.mod.panel.client;

import dev.bwr.mod.panel.PanelBlockEntity;
import dev.bwr.mod.panel.PanelGroup;
import dev.bwr.mod.panel.component.InputSource;
import dev.bwr.mod.panel.component.InputSources;
import dev.bwr.mod.panel.component.OutputSink;
import dev.bwr.mod.panel.component.PanelComponent;
import dev.bwr.mod.panel.component.PortSpec;
import dev.bwr.mod.panel.net.PanelPayloads;
import dev.bwr.mod.panel.wiring.CcPortSource;
import dev.bwr.mod.panel.wiring.PlantSink;
import dev.bwr.mod.panel.wiring.PlantSource;
import dev.bwr.mod.panel.wiring.WiringOps;
import dev.bwr.mod.signal.Kind;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The state behind the linker's binding screen: which port is being wired, to what, and the packet that
 * results. No widgets and no layout, so a later GUI overhaul can replace {@link BindScreen} and
 * {@link BindLayout} without touching this. Everything it sends is re-validated by the server
 * ({@code WiringOps}); this class only builds sensible requests.
 */
public final class BindModel {
    /** What to wire a port to. Outputs offer PLANT and REDSTONE; inputs offer all four. */
    public enum Mode {
        PLANT, COMPONENT, REDSTONE, CC,
        /** A signal of the machine on a CC port of the panel's CC network (offered only when CC:Tweaked is installed). */
        CCNET;

        public String translationKey() {
            return "screen.bwr.panel_bind.mode." + name().toLowerCase(Locale.ROOT);
        }
    }

    /** One selectable port: an input or an output of the component. */
    public record PortChoice(boolean output, int index, PortSpec spec) {
        public Component text() {
            return Component.translatable(output ? "screen.bwr.panel_bind.outputs" : "screen.bwr.panel_bind.inputs")
                    .append(": ").append(spec.label());
        }
    }

    /** One line of the selection list. */
    public record Entry(String key, Component label, BlockPos refOwner, int refId, int refOutput) {
    }

    public final BlockPos owner;
    public final int componentId;
    public final String componentLabel;
    public final PanelPayloads.LinkerScreen device;
    public final List<PortChoice> choices = new ArrayList<>();
    private final PanelBlockEntity block;
    /** The component as the last full state gave it; {@link #sync} swaps it when the panel's state is replaced. */
    private PanelComponent component;
    /** The wiring of the selected port as last seen, to notice a change (ours or another player's). */
    private String seen = "";
    /** Ticks left to wait for the answer to the last Apply, Clear or Remove; 0 when none is awaited. */
    private int awaiting;
    private Component awaitedText;
    /** The line under the machine line: what the last Apply did ("Connected: ..."), or null. */
    public Component result;
    public boolean resultGood;
    /** An annunciator window's alarm direction and setpoint, edited here so a second tool is not needed. */
    public String conditionText = "";
    public String setpointText = "";
    private String conditionWas = "";
    private String setpointWas = "";

    public PortChoice port;
    public Mode mode;
    public String filter = "";
    public String scaleText = "1";
    /** Plant input transform: displayed = raw x scale + offset. */
    public String offsetText = "0";
    public Entry selected;
    /** Plant output sink mode: false follows the output (value x scale), true sends {@link #fixedText} on a rise. */
    public boolean momentary;
    public String fixedText = "1";
    /** Whether changing port or mode preselects the best fitting entry again (set by {@link #preselect}). */
    private boolean autoSelect;
    /** The port typed in the CC network mode (up to four digits). */
    public String portText = "";
    /** Where a CC port lookup came from, so the screen the answer opens is on the same component and port. */
    private static BlockPos lookupOwner;
    private static int lookupComponent;
    private static int lookupPortChoice;

    public BindModel(PanelBlockEntity block, PanelComponent component, PanelPayloads.LinkerScreen device) {
        this.block = block;
        this.component = component;
        this.owner = block.getBlockPos();
        this.componentId = component.id();
        this.componentLabel = component.label();
        this.device = device;
        List<PortSpec> inputs = component.type().inputPorts(component.data());
        for (int i = 0; i < inputs.size(); i++) {
            choices.add(new PortChoice(false, i, inputs.get(i)));
        }
        List<PortSpec> outputs = component.type().outputPorts(component.data());
        for (int i = 0; i < outputs.size(); i++) {
            choices.add(new PortChoice(true, i, outputs.get(i)));
        }
        choose(choices.isEmpty() ? null : choices.get(0));
        loadAnnunciator();
        seen = signature();
        if (device.ccPort() >= 0 && modes().contains(Mode.CCNET)) {
            // The answer to a CC port lookup: back on the port the player was editing, in the CC network mode.
            if (owner.equals(lookupOwner) && componentId == lookupComponent && lookupPortChoice < choices.size()) {
                choose(choices.get(lookupPortChoice));
            }
            setMode(Mode.CCNET);
            portText = dev.bwr.mod.panel.MachinePorts.format(device.ccPort());
        }
    }

    /** Remembers which port the CC lookup is for (the screen that answers it opens on the same one). */
    public void rememberLookup() {
        lookupOwner = owner;
        lookupComponent = componentId;
        lookupPortChoice = Math.max(0, choices.indexOf(port));
    }

    /** The typed port as a number, or -1 when it is not 0 to 9999. */
    public int portNumber() {
        try {
            int value = Integer.parseInt(portText.trim());
            return dev.bwr.mod.panel.MachinePorts.valid(value) ? value : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** Whether the machine of the last CC port lookup can be bound to. */
    public boolean ccUsable() {
        return device.ccPort() >= 0 && device.status() == PanelPayloads.LINK_OK;
    }

    public boolean hasPorts() {
        return port != null;
    }

    public boolean deviceUsable() {
        return device.status() == PanelPayloads.LINK_OK && device.ccPort() < 0;
    }

    public void choose(PortChoice choice) {
        this.port = choice;
        this.selected = null;
        loadAnnunciator(); // an annunciator box: the alarm row is that of the tile the port belongs to
        resetMomentary();
        List<Mode> modes = modes();
        if (mode == null || !modes.contains(mode)) {
            mode = modes.get(0);
        }
        scaleText = defaultScale();
        resetTransform();
        if (autoSelect) {
            preselect();
        }
    }

    public List<Mode> modes() {
        if (port != null && port.output()) {
            return List.of(Mode.PLANT, Mode.REDSTONE);
        }
        if (dev.bwr.mod.BwrMod.isComputerCraftPresent()) {
            return List.of(Mode.PLANT, Mode.COMPONENT, Mode.REDSTONE, Mode.CC, Mode.CCNET);
        }
        // Without CC:Tweaked there is no computer to set an input, so the mode is not offered.
        return List.of(Mode.PLANT, Mode.COMPONENT, Mode.REDSTONE);
    }

    public void setMode(Mode mode) {
        this.mode = mode;
        this.selected = null;
        resetMomentary();
        scaleText = defaultScale();
        resetTransform();
        if (autoSelect) {
            preselect();
        }
    }

    /** An input's transform starts at the current plant binding's (so editing keeps it) or at identity. */
    private void resetTransform() {
        offsetText = "0";
        if (port != null && !port.output() && mode == Mode.PLANT && component.source(port.index()) instanceof PlantSource plant) {
            scaleText = trim(plant.scale());
            offsetText = trim(plant.offset());
        }
        if (port != null && !port.output() && mode == Mode.CCNET && component.source(port.index()) instanceof CcPortSource cc) {
            scaleText = trim(cc.scale());
            offsetText = trim(cc.offset());
        }
    }

    /** Preset: the raw signal unchanged. */
    public void presetRaw() {
        scaleText = "1";
        offsetText = "0";
    }

    /** Preset: a 0 to 1 fraction shown as 0 to 100 percent. */
    public void presetFractionToPercent() {
        scaleText = "100";
        offsetText = "0";
    }

    private void resetMomentary() {
        momentary = false;
        fixedText = "1";
    }

    /** Selects a list entry; the momentary default applies here, and the player may change it afterwards. */
    public void select(Entry entry) {
        selected = entry;
        resetMomentary();
        if (mode == Mode.PLANT && port != null && port.output() && entry != null) {
            PanelPayloads.CommandEntry command = command(entry.key());
            String type = component.type().id().getPath();
            String output = port.spec().key();
            boolean switchPort = type.equals("control_switch") && (output.equals("open") || output.equals("close"));
            boolean button = type.equals("pushbutton");
            // A relay's outputs go to 1 on the trip and back to 0 on the reset. Following that would send the command's
            // "off" value when the relay is reset (a trip that shuts a valve would open it again), so a relay sends once,
            // on the trip, like a pushbutton. A pulse command included, so the screen says the same for every command.
            boolean relay = isRelay();
            if (command != null && relay && !isHeldControl(command.key()) && command.kind() != Kind.TEXT.ordinal()
                    && command.kind() != Kind.NUMBER.ordinal()) {
                momentary = true;
                fixedText = command.min() <= 1.0 && command.max() >= 1.0 ? "1" : trim(command.max());
            }
            if (command != null && (switchPort || button) && !isHeldControl(command.key())
                    && (command.kind() == Kind.BOOLEAN.ordinal() || command.kind() == Kind.LEVEL.ordinal())) {
                momentary = true;
                // A pushbutton sends "on". A control switch keeps the physical meaning (the owner's rule, 2026-12-06): its "open"
                // output (the left turn) opens and its "close" output (the right turn) closes. On a valve's open command that is 1 and 0;
                // on any other command the right turn is the on action (close a breaker = start), so "close" sends 1 and "open" 0.
                boolean openCommand = command.key().toLowerCase(java.util.Locale.ROOT).contains("open");
                fixedText = !switchPort ? "1" : output.equals("open") == openCommand ? "1" : "0";
            }
            // A controller station's demand is 0 to 100 percent: a 0 to N command wants N / 100 per percent, or the plant
            // refuses everything above 1 percent and the station seems not to drive it. The player may still change it.
            scaleText = defaultOutputScale(type, output, command, scaleText);
        }
    }

    /** The outputs that are 0 to 100 percent: the controller station's demand. */
    static boolean percentOutput(String type, String output) {
        return type.equals("controller_station") && output.equals("demand");
    }

    /**
     * The scale a new plant binding of an output starts with. A controller station's demand is 0 to 100 percent, so a
     * command that runs from 0 to N wants N / 100 per percent; left at 1, the plant refuses everything above 1 percent and
     * the station seems not to drive the machine. Any other output, and any other kind of command (a boolean, a pulse, a
     * level), keeps {@code current}. The player may type another scale.
     */
    public static String defaultOutputScale(String componentType, String output, PanelPayloads.CommandEntry command, String current) {
        if (!percentOutput(componentType, output)) {
            return current;
        }
        return command != null && command.kind() == Kind.NUMBER.ordinal() && !command.pulse() && command.min() == 0.0
                && Double.isFinite(command.max()) && command.max() > 0.0 ? trim(command.max() / 100.0) : "1";
    }

    /**
     * Commands that start on 1 and stop on 0 (the continuous rod motion controls): they need the follow mode, which
     * sends the release, so the momentary default is not offered for them.
     */
    static boolean isHeldControl(String key) {
        return key.endsWith("_continuous");
    }

    private PanelPayloads.CommandEntry command(String key) {
        for (PanelPayloads.CommandEntry command : device.commands()) {
            if (command.key().equals(key)) {
                return command;
            }
        }
        return null;
    }

    /** Whether the follow / momentary choice is offered: a plant command on an output. */
    public boolean usesSinkMode() {
        return port != null && port.output() && mode == Mode.PLANT;
    }

    public boolean usesFixed() {
        return usesSinkMode() && momentary;
    }

    /** The fixed value, or null when it is not a finite number inside the selected command's range. */
    public Double fixed() {
        try {
            double value = Double.parseDouble(fixedText.trim());
            if (!Double.isFinite(value)) {
                return null;
            }
            PanelPayloads.CommandEntry command = selected == null ? null : command(selected.key());
            return command == null || value >= command.min() && value <= command.max() ? value : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** A redstone sink usually wants a full-strength signal from a 0/1 switch; plant commands default to 1:1. */
    private String defaultScale() {
        return port != null && port.output() && mode == Mode.REDSTONE ? "15" : "1";
    }

    /** Whether the list of choices is shown for the current mode. */
    public boolean listed() {
        return mode == Mode.PLANT && deviceUsable() || mode == Mode.COMPONENT || mode == Mode.CCNET;
    }

    /** Whether the Scale and Offset fields of a plant input (displayed = raw x scale + offset) are shown. */
    public boolean usesTransform() {
        return port != null && !port.output() && (mode == Mode.PLANT || mode == Mode.CCNET);
    }

    public boolean usesScale() {
        return port != null && port.output() && (mode == Mode.PLANT && !momentary || mode == Mode.REDSTONE);
    }

    /** The entries of the selection list for the current port and mode, narrowed by the filter. */
    public List<Entry> entries() {
        List<Entry> all = new ArrayList<>();
        if (port == null) {
            return all;
        }
        String needle = filter.toLowerCase(Locale.ROOT).strip();
        if (mode == Mode.PLANT && deviceUsable() || mode == Mode.CCNET && ccUsable() && !port.output()) {
            if (port.output()) {
                for (PanelPayloads.CommandEntry command : device.commands()) {
                    all.add(new Entry(command.key(), Component.literal(command.label()).append(commandNote(command))
                            .append(keyNote(command.key())), BlockPos.ZERO, 0, 0));
                }
            } else {
                dev.bwr.mod.signal.Quantity wanted = measures();
                for (PanelPayloads.SignalEntry signal : device.signals()) {
                    if (wanted != null && signal.quantity() != wanted.ordinal()) {
                        continue; // a gauge that measures one quantity is offered only the signals of that quantity
                    }
                    all.add(new Entry(signal.key(), Component.literal(signal.label()
                            + (signal.unit().isEmpty() ? "" : " (" + signal.unit() + ")")).append(keyNote(signal.key())),
                            BlockPos.ZERO, 0, 0));
                }
            }
        } else if (mode == Mode.COMPONENT && !port.output()) {
            PanelGroup group = block.group();
            if (group != null && block.getLevel() != null) {
                for (BlockPos pos : group.members()) {
                    if (block.getLevel().isLoaded(pos) && block.getLevel().getBlockEntity(pos) instanceof PanelBlockEntity be) {
                        for (PanelComponent other : be.owned()) {
                            if (other == component || other.type() == null) {
                                continue;
                            }
                            List<PortSpec> outputs = other.type().outputPorts(other.data());
                            for (int i = 0; i < outputs.size(); i++) {
                                all.add(new Entry(other.label() + "." + outputs.get(i).key(),
                                        Component.literal(other.label() + ": ").append(Component.translatable(outputs.get(i).labelKey())),
                                        pos, other.id(), i));
                            }
                        }
                    }
                }
            }
        }
        if (needle.isEmpty()) {
            return all;
        }
        List<Entry> matching = new ArrayList<>();
        for (Entry entry : all) {
            if (entry.label().getString().toLowerCase(Locale.ROOT).contains(needle)) {
                matching.add(entry);
            }
        }
        return matching;
    }

    /** What the selected input is set to measure (the gauge setting {@code Measures}), or null for ANY. */
    public dev.bwr.mod.signal.Quantity measures() {
        return port != null && !port.output() ? component.data().measures(port.index()) : null;
    }

    /**
     * Preselects a fitting entry of the current port and mode when there is an obvious one, so the player only has to
     * read the highlighted line and press Apply (the Networking Wrench does this; the Panel Linker does not). Nothing is
     * bound until Apply, and where no entry is clearly meant (a relay, an alarm window on a machine with no alarm
     * signal, a button on a machine that only takes numbers) nothing is preselected: a wrong guess that one click
     * confirms is worse than an empty selection.
     */
    public void preselect() {
        autoSelect = true;
        if (port == null || mode != Mode.PLANT || !deviceUsable()) {
            return;
        }
        List<Entry> all = entries();
        if (all.isEmpty()) {
            return;
        }
        String type = component.type().id().getPath();
        if (port.output()) {
            Entry best = bestCommand(type, port.spec().key(), all);
            if (best != null) {
                select(best);
            }
            return;
        }
        if (component.source(port.index()) instanceof PlantSource bound && bound.device().equals(device.device())) {
            for (Entry entry : all) {
                if (entry.key().equals(bound.key())) {
                    select(entry); // editing a binding to this device keeps its signal
                    return;
                }
            }
        }
        if (isRelay()) {
            return; // a trip channel can be anything: the player picks
        }
        boolean annunciator = type.equals("annunciator") || type.equals("annunciator_box");
        boolean wantsBoolean = type.equals("lamp") || annunciator;
        int boolQuantity = dev.bwr.mod.signal.Quantity.BOOLEAN.ordinal();
        Entry best = null;
        for (Entry entry : all) {
            int quantity = -1;
            for (PanelPayloads.SignalEntry signal : device.signals()) {
                if (signal.key().equals(entry.key())) {
                    quantity = signal.quantity();
                }
            }
            if (annunciator) {
                // An alarm window wants an alarm: "formed" or "running" would light it whenever the machine exists.
                if (quantity == boolQuantity && alarmLike(entry.key())) {
                    best = entry;
                    break;
                }
            } else if (wantsBoolean == (quantity == boolQuantity)) {
                best = entry;
                break;
            }
        }
        if (best != null) {
            select(best);
        } else if (!annunciator) {
            select(all.get(0));
        }
    }

    /** Whether an on/off signal reads as an alarm by its key: a trip, an alarm, a fault, a high or a low. */
    static boolean alarmLike(String key) {
        for (String token : key.split("_")) {
            if (token.equals("high") || token.equals("low") || token.equals("hi") || token.equals("lo")) {
                return true;
            }
            for (String stem : new String[] {"alarm", "trip", "fault", "fail", "trouble", "leak", "block", "scram", "overspeed",
                    "overheat", "isolat"}) {
                if (token.startsWith(stem)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * The command a wrench click preselects for an output, or null for none.
     * <ul>
     *   <li>A relay: none. Its trip can mean a half scram, a breaker trip or a valve; a guess is dangerous.</li>
     *   <li>An RPS trip unit's outputs a and b: the scram channel of that letter, where the machine has one.</li>
     *   <li>A pushbutton: a button-press command first (on a Grid Tie the breaker, not the demand mode), then an on/off
     *       one. Never a number.</li>
     *   <li>A switch: an on/off or position command first, then a button press. Never a number.</li>
     *   <li>A knob, thumbwheel or controller station: a number first.</li>
     * </ul>
     */
    private Entry bestCommand(String type, String output, List<Entry> all) {
        if (isRelay()) {
            return null;
        }
        if (type.equals("rps_trip")) {
            for (Entry entry : all) {
                if (entry.key().equals("scram_channel_" + output)) {
                    return entry;
                }
            }
        }
        boolean analog = type.equals("setpoint_knob") || type.equals("thumbwheel") || percentOutput(type, output);
        boolean button = type.equals("pushbutton") || type.equals("rps_trip");
        int[] order = analog ? new int[] {Kind.NUMBER.ordinal(), Kind.LEVEL.ordinal()}
                : button ? new int[] {Kind.PULSE.ordinal(), Kind.BOOLEAN.ordinal(), Kind.LEVEL.ordinal()}
                : new int[] {Kind.BOOLEAN.ordinal(), Kind.LEVEL.ordinal(), Kind.PULSE.ordinal()};
        for (int kind : order) {
            Entry first = null;
            for (Entry entry : all) {
                PanelPayloads.CommandEntry command = command(entry.key());
                if (command == null || command.kind() != kind) {
                    continue;
                }
                if (button && kind == Kind.PULSE.ordinal() && entry.key().contains("breaker")) {
                    return entry; // the Grid Tie's breaker is what a button there is for
                }
                if (first == null) {
                    first = entry;
                }
            }
            if (first != null) {
                return first;
            }
        }
        return null;
    }

    public boolean isRelay() {
        return component.type().id().getPath().equals("interlock_relay");
    }

    // ---- list notes

    /** What a command takes, after its name: a button press, on/off, or its range. */
    private static Component commandNote(PanelPayloads.CommandEntry command) {
        if (command.pulse() || command.kind() == Kind.PULSE.ordinal()) {
            return Component.literal(" ").append(Component.translatable("screen.bwr.panel_bind.takes_press"));
        }
        if (command.kind() == Kind.BOOLEAN.ordinal()) {
            return Component.literal(" ").append(Component.translatable("screen.bwr.panel_bind.takes_on_off"));
        }
        if (command.kind() == Kind.TEXT.ordinal() || !Double.isFinite(command.min()) || !Double.isFinite(command.max())) {
            return Component.empty();
        }
        return Component.literal(" ").append(Component.translatable("screen.bwr.panel_bind.takes_range", trim(command.min()),
                trim(command.max())));
    }

    /** The key a computer program uses, dim, after the name (it also lets the filter find it). */
    private static Component keyNote(String key) {
        return Component.literal("  " + key).withStyle(net.minecraft.ChatFormatting.DARK_GRAY);
    }

    // ---- staying open: follow the panel's state

    /** Everything about the selected port's wiring that the screen shows, as one string to compare. */
    private String signature() {
        if (port == null) {
            return "";
        }
        StringBuilder text = new StringBuilder();
        if (port.output()) {
            for (OutputSink sink : component.sinks(port.index())) {
                text.append(dev.bwr.mod.panel.component.OutputSinks.save(sink)).append('|');
            }
        } else {
            text.append(InputSources.save(component.source(port.index())));
        }
        if (!port.output()) {
            text.append('#').append(component.boundUnit(port.index()));
        }
        if (annunciatorTile() != null) {
            text.append('#').append(annunciatorTile().condition).append(annunciatorTile().setpoint);
        }
        return text.toString();
    }

    /**
     * Follows the panel: picks up the component again after a full state replaced it, and reports whether what the
     * screen shows of the port has changed (our own Apply arriving, or another player's edit), so the screen redraws.
     * Returns null when the component is gone and the screen should close.
     */
    public Boolean sync() {
        PanelComponent now = block.isRemoved() ? null : block.component(componentId);
        if (now == null || now.type() == null || now.type() != component.type()) {
            return null;
        }
        component = now;
        String signature = signature();
        boolean changed = !signature.equals(seen);
        if (changed) {
            seen = signature;
            if (awaiting > 0) {
                awaiting = 0;
                result = awaitedText;
                resultGood = true;
            }
            if (!annunciatorDirty()) {
                loadAnnunciator();
            }
        } else if (awaiting > 0 && --awaiting == 0) {
            // Nothing changed: the server refused it (its reason is on the action bar) or it was already wired so.
            result = Component.translatable("screen.bwr.panel_bind.nothing_changed");
            resultGood = false;
            return true;
        }
        return changed;
    }

    /** Starts waiting for the answer to a request; {@code text} is shown once the panel's state shows it took. */
    private void await(Component text) {
        awaiting = 40;
        awaitedText = text;
        result = null;
    }

    /** Call when Apply is sent: what the "Connected" line will say once the server has made the link. */
    public void applied() {
        Component what;
        if (selected != null && (mode == Mode.PLANT || mode == Mode.CCNET)) {
            String label = selected.label().getString();
            for (PanelPayloads.SignalEntry signal : device.signals()) {
                if (!port.output() && signal.key().equals(selected.key())) {
                    label = signal.label();
                }
            }
            PanelPayloads.CommandEntry command = port.output() ? command(selected.key()) : null;
            if (command != null) {
                label = command.label();
            }
            what = Component.translatable("screen.bwr.panel_bind.connected", machineText(), label);
        } else if (selected != null) {
            what = Component.translatable("screen.bwr.panel_bind.connected_other", selected.label());
        } else {
            what = Component.translatable("screen.bwr.panel_bind.connected_other", Component.translatable(mode.translationKey()));
        }
        await(what);
    }

    /** The alarm direction or setpoint alone was sent: the line says so once the window shows it. */
    public void awaitAlarm() {
        await(Component.translatable("screen.bwr.panel_bind.alarm_set"));
    }

    /** Whether the selected input reads nothing (so there is nothing for Clear to do). */
    public boolean unwired() {
        return port != null && !port.output() && InputSources.KIND_NONE.equals(component.source(port.index()).kind());
    }

    /** Why Apply is greyed out, as a translation key, for its tooltip. */
    public String whyNot() {
        if ((usesScale() || usesTransform()) && scale() == null) {
            return "screen.bwr.panel_bind.why.scale";
        }
        if (usesTransform() && offset() == null) {
            return "screen.bwr.panel_bind.why.offset";
        }
        if (usesFixed() && fixed() == null) {
            return "screen.bwr.panel_bind.why.fixed";
        }
        if (usesAlarm() && setpoint() == null) {
            return "screen.bwr.panel_bind.why.setpoint";
        }
        if (mode == Mode.CCNET && !(ccUsable() && portNumber() == device.ccPort())) {
            return "screen.bwr.panel_bind.why.port";
        }
        if (mode == Mode.PLANT && !deviceUsable()) {
            return "screen.bwr.panel_bind.why.machine";
        }
        return "screen.bwr.panel_bind.why.pick";
    }

    /** Why the list is empty, as a translation key. */
    public String emptyReason() {
        if (!filter.isBlank()) {
            return "screen.bwr.panel_bind.empty.filter";
        }
        if (mode == Mode.COMPONENT) {
            return "screen.bwr.panel_bind.empty.component";
        }
        if (port != null && !port.output() && measures() != null) {
            return "screen.bwr.panel_bind.empty.measures";
        }
        return port != null && port.output() ? "screen.bwr.panel_bind.empty.commands" : "screen.bwr.panel_bind.empty.signals";
    }

    public void cleared() {
        await(Component.translatable("screen.bwr.panel_bind.disconnected"));
    }

    /** The selected machine by its own name, else its block name. */
    public Component machineText() {
        return device.machineName().isEmpty() ? Component.translatable(device.deviceName()) : Component.literal(device.machineName());
    }

    // ---- live value

    /** The unit of what the selected input reads now ("" when it has none or is not wired to a machine). */
    public String boundUnit() {
        return port == null || port.output() ? "" : component.boundUnit(port.index());
    }

    /**
     * "Reading now: 1012 psig" for a wired input (the value the component itself shows, after scale and offset), "Now: on"
     * for an output, or null when there is nothing to show.
     */
    public Component live() {
        if (port == null) {
            return null;
        }
        if (port.output()) {
            double value = component.output(port.index());
            return Double.isNaN(value) ? null : Component.translatable("screen.bwr.panel_bind.output_now", LinkText.trim(value));
        }
        InputSource source = component.source(port.index());
        if (InputSources.KIND_NONE.equals(source.kind())) {
            return null;
        }
        boolean onOff = component.boundQuantity(port.index()) == dev.bwr.mod.signal.Quantity.BOOLEAN.ordinal();
        return Component.translatable("screen.bwr.panel_bind.reading_now", LinkText.value(component.input(port.index()), boundUnit(), onOff));
    }

    // ---- an annunciator window's alarm test, on this screen

    public boolean isAnnunciator() {
        return component.data() instanceof dev.bwr.mod.panel.component.AnnunciatorData;
    }

    /** Whether the alarm direction and setpoint are shown: an annunciator window's input. */
    public boolean usesAlarm() {
        return isAnnunciator() && port != null && !port.output();
    }

    /** The window the port stands for: the tile of an annunciator box that the input port belongs to, or the old window itself. */
    private dev.bwr.mod.panel.component.AnnunciatorData annunciatorTile() {
        if (!(component.data() instanceof dev.bwr.mod.panel.component.AnnunciatorData data)) {
            return null;
        }
        if (data.isGrid() && port != null && !port.output()) {
            return data.tile(port.index());
        }
        return data;
    }

    private void loadAnnunciator() {
        dev.bwr.mod.panel.component.AnnunciatorData data = annunciatorTile();
        if (data != null) {
            conditionWas = conditionText = data.condition;
            setpointWas = setpointText = trimPlain(data.setpoint);
        }
    }

    public List<String> conditions() {
        return dev.bwr.mod.panel.component.AnnunciatorData.CONDITIONS;
    }

    public boolean annunciatorDirty() {
        return isAnnunciator() && (!conditionText.equals(conditionWas) || !setpointText.strip().equals(setpointWas));
    }

    public Double setpoint() {
        try {
            double value = Double.parseDouble(setpointText.trim());
            return Double.isFinite(value) && Math.abs(value) <= dev.bwr.mod.panel.component.AnnunciatorData.LIMIT ? value : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** The unit the setpoint is in: that of the signal picked in the list, else of the signal wired now. */
    public String setpointUnit() {
        if (selected != null && mode == Mode.PLANT) {
            for (PanelPayloads.SignalEntry signal : device.signals()) {
                if (signal.key().equals(selected.key())) {
                    return signal.unit();
                }
            }
        }
        return boundUnit();
    }

    /** The configure edit that sets only the alarm direction and setpoint; call when {@link #annunciatorDirty()}. */
    public net.minecraft.nbt.CompoundTag toAlarmEdit() {
        net.minecraft.nbt.CompoundTag config = new net.minecraft.nbt.CompoundTag();
        config.putString("Condition", conditionText);
        config.putDouble("Setpoint", setpoint());
        net.minecraft.nbt.CompoundTag edit = new net.minecraft.nbt.CompoundTag();
        if (component.data() instanceof dev.bwr.mod.panel.component.AnnunciatorData data && data.isGrid() && port != null) {
            edit.putInt("Tile", port.index());
        }
        edit.put("Config", config);
        conditionWas = conditionText;
        setpointWas = setpointText.strip();
        return edit;
    }

    // ---- a gauge's first link fits its range

    /**
     * Whether this Apply is the first machine link of a gauge or bar whose range is still the 0 to 100 it was placed
     * with: the screen then asks the server to fit Min and Max to the signal's own range, so a 1000 psig reading does not
     * sit pinned at the top of a 0 to 100 dial. Display only; the player can still type a range or press Fit range.
     */
    public boolean firstGaugeLink() {
        if (port == null || port.output() || mode != Mode.PLANT || selected == null) {
            return false;
        }
        double min;
        double max;
        if (component.data() instanceof dev.bwr.mod.panel.component.GaugeData gauge) {
            min = gauge.min;
            max = gauge.max;
        } else if (component.data() instanceof dev.bwr.mod.panel.component.BarGraphData) {
            net.minecraft.nbt.CompoundTag tag = component.data().toTag();
            min = tag.getDouble("Min");
            max = tag.getDouble("Max");
        } else {
            return false;
        }
        if (min != 0.0 || max != 100.0) {
            return false;
        }
        for (int i = 0; i < component.inputCount(); i++) {
            if (component.source(i) instanceof PlantSource) {
                return false;
            }
        }
        return true;
    }

    public static net.minecraft.nbt.CompoundTag fitRangeEdit() {
        net.minecraft.nbt.CompoundTag edit = new net.minecraft.nbt.CompoundTag();
        edit.putBoolean("FitRange", true);
        return edit;
    }

    // ---- what a command link will do

    /** One line under the send controls: what the link sends and when, in plain words. Null when no command is picked. */
    public Component preview() {
        if (!usesSinkMode() || selected == null) {
            return null;
        }
        PanelPayloads.CommandEntry command = command(selected.key());
        if (command == null) {
            return null;
        }
        boolean relay = isRelay();
        if (momentary) {
            Double value = fixed();
            return Component.translatable(relay ? "screen.bwr.panel_bind.preview_once_trip" : "screen.bwr.panel_bind.preview_once",
                    command.label(), value == null ? "?" : trim(value));
        }
        if (command.pulse() || command.kind() == Kind.PULSE.ordinal()) {
            return Component.translatable(relay ? "screen.bwr.panel_bind.preview_press_trip" : "screen.bwr.panel_bind.preview_press",
                    command.label());
        }
        return Component.translatable(relay ? "screen.bwr.panel_bind.preview_follow_trip" : "screen.bwr.panel_bind.preview_follow",
                command.label());
    }

    private static String trimPlain(double value) {
        return value == Math.rint(value) && Math.abs(value) < 1.0e9 ? Long.toString((long) value) : Double.toString(value);
    }

    /** Whether Apply has everything it needs. */
    public boolean canApply() {
        if (port == null) {
            return false;
        }
        if ((usesScale() || usesTransform()) && scale() == null || usesTransform() && offset() == null
                || usesFixed() && fixed() == null) {
            return false;
        }
        if (usesAlarm() && setpoint() == null) {
            return false;
        }
        if (usesAlarm() && annunciatorDirty() && selected == null && (mode == Mode.PLANT || mode == Mode.COMPONENT || mode == Mode.CCNET)) {
            return true; // only the alarm direction or setpoint changed: Apply sends just that
        }
        return switch (mode) {
            case PLANT, COMPONENT -> selected != null;
            case CCNET -> selected != null && ccUsable() && portNumber() == device.ccPort();
            case REDSTONE, CC -> true;
        };
    }

    public Double scale() {
        try {
            double value = Double.parseDouble(scaleText.trim());
            return Double.isFinite(value) && value != 0.0 && Math.abs(value) <= 1.0e6 ? value : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public Double offset() {
        try {
            double value = Double.parseDouble(offsetText.trim());
            return Double.isFinite(value) && Math.abs(value) <= 1.0e6 ? value : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Whether Apply makes a link (false when it only sends an annunciator's changed alarm direction or setpoint). */
    public boolean bindsOnApply() {
        return selected != null || mode == Mode.REDSTONE || mode == Mode.CC;
    }

    /** The bind packet for the current selection; only call when {@link #canApply()} and {@link #bindsOnApply()}. */
    public PanelPayloads.Bind toBind() {
        WiringOps.BindKind kind = switch (mode) {
            case PLANT -> WiringOps.BindKind.PLANT;
            case COMPONENT -> WiringOps.BindKind.COMPONENT;
            case REDSTONE -> WiringOps.BindKind.REDSTONE;
            case CC -> WiringOps.BindKind.CC;
            case CCNET -> WiringOps.BindKind.CC_PORT;
        };
        Entry entry = selected;
        boolean plant = mode == Mode.PLANT && entry != null;
        boolean keyed = (plant || mode == Mode.CCNET && entry != null);
        return new PanelPayloads.Bind(owner, componentId, port.output(), port.index(), kind.ordinal(),
                plant ? device.device() : BlockPos.ZERO, keyed ? entry.key() : "",
                mode == Mode.COMPONENT && entry != null ? entry.refOwner() : BlockPos.ZERO,
                mode == Mode.COMPONENT && entry != null ? entry.refId() : 0,
                mode == Mode.COMPONENT && entry != null ? entry.refOutput() : mode == Mode.CCNET ? device.ccPort() : 0,
                (usesScale() || usesTransform()) && scale() != null ? scale() : 1.0,
                usesFixed() ? PlantSink.Mode.MOMENTARY.ordinal() : PlantSink.Mode.FOLLOW.ordinal(),
                usesFixed() && fixed() != null ? fixed() : 0.0,
                usesTransform() && offset() != null ? offset() : 0.0);
    }

    /** Clears the current port (input to no signal, output to no sinks). */
    public PanelPayloads.Bind toClear() {
        return new PanelPayloads.Bind(owner, componentId, port.output(), port.index(), WiringOps.BindKind.NONE.ordinal(),
                BlockPos.ZERO, "", BlockPos.ZERO, 0, 0, 1.0);
    }

    /** Removes the sink at {@code position} of the list as shown, named by what it is (device, key, mode), not by place. */
    public PanelPayloads.Bind toRemoveSink(int position) {
        OutputSink sink = component.sinks(port.index()).get(position);
        if (sink instanceof PlantSink plant) {
            return new PanelPayloads.Bind(owner, componentId, true, port.index(), WiringOps.BindKind.REMOVE_SINK.ordinal(),
                    plant.device(), plant.key(), BlockPos.ZERO, 0, 0, 1.0, plant.mode().ordinal(), 0.0);
        }
        return new PanelPayloads.Bind(owner, componentId, true, port.index(), WiringOps.BindKind.REMOVE_SINK.ordinal(),
                BlockPos.ZERO, "", BlockPos.ZERO, 0, position, 1.0);
    }

    /** How the current port is wired now, in plain words: the source of an input, or one line per link of an output. */
    public List<Component> current() {
        List<Component> lines = new ArrayList<>();
        if (port == null) {
            return lines;
        }
        if (port.output()) {
            for (OutputSink sink : component.sinks(port.index())) {
                lines.add(LinkText.sink(sink, isRelay()));
            }
        } else {
            lines.add(LinkText.source(component.source(port.index())));
        }
        return lines;
    }

    /** The note under an output's links: nothing connected yet, and (with CC:Tweaked) that a computer hears it anyway. */
    public Component outputNote() {
        boolean none = sinkCount() == 0;
        if (dev.bwr.mod.BwrMod.isComputerCraftPresent()) {
            return Component.translatable(none ? "screen.bwr.panel_bind.output_none_cc" : "screen.bwr.panel_bind.output_cc");
        }
        return none ? Component.translatable("screen.bwr.panel_bind.output_none") : Component.empty();
    }

    public int sinkCount() {
        return port != null && port.output() ? component.sinks(port.index()).size() : 0;
    }

    public Component sinkText(int position) {
        return LinkText.sink(component.sinks(port.index()).get(position), isRelay());
    }

    // ---- descriptions (also used by the wrench screen)

    public static Component describeSource(InputSource source) {
        return LinkText.source(source);
    }

    public static Component describeSink(OutputSink sink) {
        return LinkText.sink(sink, false);
    }

    private static String trim(double value) {
        return value == Math.rint(value) ? Long.toString((long) value) : String.format(Locale.ROOT, "%.3g", value);
    }
}
