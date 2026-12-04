package dev.bwr.mod.panel.component;

import dev.bwr.mod.BwrMod;
import dev.bwr.mod.panel.PanelBlockEntity;
import dev.bwr.mod.panel.PanelTimers;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;

/**
 * Interlock relay ({@code bwr:interlock_relay}): "if A happens, B happens", built by the player without Lua. Up to four
 * trip channels, each any input source with a comparison, a setpoint, a deadband and a delay, combined K of N; a trip
 * seals in until reset; a bypass input holds it off; a TEST button trips it to check the wiring. Its outputs (the relay's
 * state and one first-out output per channel) drive the existing sinks, so a trip can send a plant command (the
 * momentary value on a rise is the natural fit: MSIV open 0, scram channel A 1, breaker trip 1), a redstone signal or a
 * CC event, and they can feed other relays.
 *
 * <p>This is the one place a panel component acts on its own: the relay's own trip fires its sinks once, where every other
 * sink fires only when a player operates a control. It still decides nothing: it has no built-in setpoint, channel or
 * plant knowledge, every condition, number and action is the player's setting and wiring, and what a relay is not wired to
 * it cannot do. Loading a world, re-reading inputs, binding or editing a setting never trips it (see {@link RelayLogic}).
 *
 * <p>It runs from panel sampling and from a pushed component input only: there is no ticker, and a relay with no plant or
 * redstone input costs nothing. A running delay is one entry in {@link PanelTimers}, which holds nothing otherwise.
 */
public final class RelayType extends PanelInputType {
    public static final String ID_PATH = "interlock_relay";
    public static final int TRIP_INPUTS = RelayLogic.CHANNELS;
    public static final int RESET_INPUT = RelayLogic.CHANNELS;
    public static final int BYPASS_INPUT = RelayLogic.CHANNELS + 1;
    /** Output 0 is the relay's state (1 tripped); output 1 + n is channel n's first-out lamp. */
    public static final int STATE_OUTPUT = 0;
    /** A chain of relays feeding relays is cut off at this depth (a loop of them cannot run away). */
    private static final int MAX_DEPTH = 8;

    public static final List<Footprint> FOOTPRINTS = List.of(Footprint.of(16, 12), Footprint.of(8, 6), Footprint.of(12, 9),
            Footprint.of(24, 18));
    private static final List<ConfigField> SCHEMA = schema();
    private static final List<PortSpec> INPUTS = List.of(PortSpec.of("trip1"), PortSpec.of("trip2"), PortSpec.of("trip3"),
            PortSpec.of("trip4"), PortSpec.of("reset"), PortSpec.of("bypass"));
    private static final List<PortSpec> OUTPUTS = List.of(PortSpec.of("state"), PortSpec.of("tripped1"), PortSpec.of("tripped2"),
            PortSpec.of("tripped3"), PortSpec.of("tripped4"));

    private static int depth;

    RelayType() {
        super(BwrMod.id(ID_PATH));
    }

    private static List<ConfigField> schema() {
        List<ConfigField> fields = new ArrayList<>();
        fields.add(ConfigField.text("Legend", "component.bwr.field.relay_legend", RelayData.MAX_LEGEND));
        fields.add(ConfigField.integer("Channels", "component.bwr.field.relay_channels", 1, RelayLogic.CHANNELS));
        fields.add(ConfigField.integer("Required", "component.bwr.field.relay_required", 1, RelayLogic.CHANNELS));
        fields.add(ConfigField.bool("AutoReset", "component.bwr.field.relay_auto_reset"));
        for (int i = 0; i < RelayLogic.CHANNELS; i++) {
            fields.add(ConfigField.text(RelayData.key(i, "Name"), "component.bwr.field.relay_c" + (i + 1) + "_name", RelayData.MAX_NAME));
            fields.add(ConfigField.choice(RelayData.key(i, "Mode"), "component.bwr.field.relay_c" + (i + 1) + "_mode", RelayData.MODES));
            fields.add(ConfigField.decimal(RelayData.key(i, "Setpoint"), "component.bwr.field.relay_c" + (i + 1) + "_setpoint",
                    -RelayData.LIMIT, RelayData.LIMIT));
            fields.add(ConfigField.decimal(RelayData.key(i, "Deadband"), "component.bwr.field.relay_c" + (i + 1) + "_deadband",
                    0.0, RelayData.LIMIT));
            fields.add(ConfigField.decimal(RelayData.key(i, "Delay"), "component.bwr.field.relay_c" + (i + 1) + "_delay",
                    0.0, RelayData.MAX_DELAY));
        }
        return List.copyOf(fields);
    }

    @Override
    public List<Footprint> footprints() {
        return FOOTPRINTS;
    }

    @Override
    public ComponentData createData() {
        return new RelayData();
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
    public List<PortSpec> outputPorts(ComponentData data) {
        return OUTPUTS;
    }

    @Override
    public String labelPrefix() {
        return "RLY";
    }

    /** Which button a click at {@code (cellX, cellY)} lands on: 0 RESET, 1 TEST, -1 none. */
    @Override
    public double clickValue(PanelComponent component, double cellX, double cellY) {
        return RelayFace.buttonAt(component.w(), component.h(), cellX, cellY);
    }

    @Override
    public boolean operate(OperateContext context, OperateAction action, double value) {
        if (action != OperateAction.PRESS || !Double.isFinite(value) || value < 0.0) {
            return false;
        }
        int button = (int) Math.round(value);
        if (button != RelayFace.RESET && button != RelayFace.TEST) {
            return false;
        }
        PanelComponent component = context.component();
        RelayLogic logic = ((RelayData) component.data()).logic;
        if (button == RelayFace.RESET) {
            if (!resetFromFace(context.level(), context.owner(), component) && context.player() != null) {
                context.player().displayClientMessage(Component.translatable(
                        logic.isTripped() ? "message.bwr.relay.reset_refused" : "message.bwr.relay.not_tripped"), true);
            }
        } else if (logic.test()) {
            publish(context.owner(), component);
        } else if (context.player() != null) {
            context.player().displayClientMessage(Component.translatable(
                    logic.isBypassed() ? "message.bwr.relay.test_bypassed" : "message.bwr.relay.test_tripped"), true);
        }
        return true;
    }

    /**
     * The RESET button of the face, and CC's {@code relayReset}: resets a tripped relay once its demand has cleared.
     * Returns whether it reset.
     */
    public static boolean resetFromFace(ServerLevel level, PanelBlockEntity owner, PanelComponent component) {
        RelayData data = (RelayData) component.data();
        if (!data.logic.resetPressed()) {
            return false;
        }
        publish(owner, component);
        schedule(level, owner, component, data, -1L);
        return true;
    }

    /** The relay's outputs follow its latched state, through {@code setOutput} so the sinks and wired inputs see the change. */
    private static void publish(PanelBlockEntity owner, PanelComponent component) {
        RelayLogic logic = ((RelayData) component.data()).logic;
        refreshStatus(owner, component);
        if (owner.getLevel() instanceof ServerLevel server) {
            dev.bwr.mod.alarm.AlarmSounds.relay(server, owner.getBlockPos()); // the relay's armature: it tripped, or it was reset
        }
        if (logic.isTripped()) {
            for (int i = 0; i < RelayLogic.CHANNELS; i++) {
                owner.setOutput(component, 1 + i, logic.isFirstOut(i) ? 1.0 : 0.0);
            }
            owner.setOutput(component, STATE_OUTPUT, 1.0);
        } else {
            owner.setOutput(component, STATE_OUTPUT, 0.0);
            for (int i = 0; i < RelayLogic.CHANNELS; i++) {
                owner.setOutput(component, 1 + i, 0.0);
            }
        }
        owner.setChanged();
    }

    /** Recomputes what the face shows (timing, blocked, condition, reset ready, wired outside the count) and re-sends the block when it changed. */
    private static void refreshStatus(PanelBlockEntity owner, PanelComponent component) {
        if (!(owner.getLevel() instanceof ServerLevel server)) {
            return;
        }
        RelayData data = (RelayData) component.data();
        int outside = 0;
        for (int i = data.logic.channels; i < TRIP_INPUTS && i < component.inputCount(); i++) {
            outside |= component.source(i) != InputSources.NONE ? 1 << i : 0;
        }
        if (data.refreshLive(server.getGameTime(), outside)) {
            owner.syncFull();
        }
    }

    /** A wired reset was refused: a low click at the relay and the reason on the action bar of anyone at the panel. */
    private static void refusedReset(ServerLevel level, PanelBlockEntity owner) {
        dev.bwr.mod.alarm.AlarmSounds.refused(level, owner.getBlockPos());
        for (net.minecraft.server.level.ServerPlayer player : level.players()) {
            if (player.distanceToSqr(owner.getBlockPos().getCenter()) <= 36.0) {
                player.displayClientMessage(Component.translatable("message.bwr.relay.reset_refused_wired"), true);
            }
        }
    }

    private static void run(ServerLevel level, PanelBlockEntity owner, PanelComponent component, boolean quiet) {
        if (depth >= MAX_DEPTH || component.inputCount() <= BYPASS_INPUT) {
            return;
        }
        depth++;
        try {
            RelayData data = (RelayData) component.data();
            double[] channels = new double[TRIP_INPUTS];
            boolean[] machine = new boolean[TRIP_INPUTS];
            for (int i = 0; i < TRIP_INPUTS; i++) {
                channels[i] = component.input(i);
                machine[i] = component.source(i).isLive() && !(component.source(i) instanceof dev.bwr.mod.panel.wiring.RedstoneSource);
            }
            long now = level.getGameTime();
            RelayLogic.Result result = data.logic.evaluate(channels, machine, component.input(RESET_INPUT), component.input(BYPASS_INPUT),
                    now, quiet);
            if (result.resetRefused && !quiet) {
                refusedReset(level, owner);
            }
            if (result.changed()) {
                publish(owner, component);
            } else {
                refreshStatus(owner, component);
            }
            schedule(level, owner, component, data, result.due < 0 ? -1L : Math.max(1L, result.due - now));
        } finally {
            depth--;
        }
    }

    private static void schedule(ServerLevel level, PanelBlockEntity owner, PanelComponent component, RelayData data, long ticks) {
        if (ticks >= 0) {
            PanelTimers.schedule(level, owner.getBlockPos(), component.id(), (int) Math.min(Integer.MAX_VALUE, ticks));
            data.timerArmed = true;
        } else if (data.timerArmed) {
            PanelTimers.cancel(level, owner.getBlockPos(), component.id());
            data.timerArmed = false;
        }
    }

    @Override
    public void inputsChanged(ServerLevel level, PanelBlockEntity owner, PanelComponent component, boolean quiet) {
        run(level, owner, component, quiet);
    }

    /** A running delay ran out. A relay whose chunk has gone does nothing (the panel timer also fires as a chunk unloads). */
    @Override
    public void timerFired(ServerLevel level, PanelBlockEntity owner, PanelComponent component) {
        ((RelayData) component.data()).timerArmed = false;
        if (owner.isRemoved() || !level.isLoaded(owner.getBlockPos())) {
            return;
        }
        run(level, owner, component, false);
    }

    /** The saved latch becomes the outputs, silently: a load or a setting edit never fires a sink. */
    @Override
    public void onLoaded(PanelComponent component) {
        RelayLogic logic = ((RelayData) component.data()).logic;
        component.storeOutput(STATE_OUTPUT, logic.isTripped() ? 1.0 : 0.0);
        for (int i = 0; i < RelayLogic.CHANNELS; i++) {
            component.storeOutput(1 + i, logic.isFirstOut(i) ? 1.0 : 0.0);
        }
    }

    /** A setting was edited: the relay follows what it reads under the new settings and never acts on the edit. */
    @Override
    public void configured(OperateContext context, double[] outputsBefore) {
        run(context.level(), context.owner(), context.component(), true);
    }
}
