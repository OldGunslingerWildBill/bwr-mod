package dev.bwr.mod.panel.client;

import dev.bwr.mod.panel.component.PanelComponent;
import dev.bwr.mod.panel.component.RelayData;
import dev.bwr.mod.panel.component.RelayLogic;
import dev.bwr.mod.panel.component.RelayType;

/**
 * What the relay's face and its settings screen show of each channel, behind small accessors so the drawing does not
 * care where the data comes from.
 *
 * <p>STUB: the per-channel live state (condition present, timing, blocked, reset ready) is being added to
 * {@code RelayData} / {@code RelayLogic} and their network tag on the alarms branch. Until those names are here, only
 * what already reaches the client is real: the trip, the first-out lamps, the bypass input and whether the trip came from
 * the TEST button. Everything else reads {@link #known()} false and is not drawn. Swap the bodies marked STUB for the
 * real accessors; nothing else changes.
 */
public final class RelayStatusView {
    private final PanelComponent component;
    private final RelayLogic logic;

    private RelayStatusView(PanelComponent component, RelayLogic logic) {
        this.component = component;
        this.logic = logic;
    }

    public static RelayStatusView of(PanelComponent component) {
        return new RelayStatusView(component, ((RelayData) component.data()).logic);
    }

    /** Whether the per-channel live state reaches this client at all. STUB: false until the alarms branch syncs it. */
    public boolean known() {
        return false;
    }

    public boolean tripped() {
        return component.output(RelayType.STATE_OUTPUT) > 0.5;
    }

    public boolean bypassed() {
        double bypass = component.input(RelayType.BYPASS_INPUT);
        return !Double.isNaN(bypass) && bypass >= 0.5;
    }

    /** The trip came from the TEST button, not from the channels. Real today: saved with the trip. */
    public boolean byTest() {
        return tripped() && logic.isByTest();
    }

    /** The channel's first-out lamp is lit. */
    public boolean firstOut(int channel) {
        return component.output(1 + channel) > 0.5;
    }

    /** The channel's condition holds now (before its delay). STUB. */
    public boolean conditionPresent(int channel) {
        return known() && logic.condition(channel);
    }

    /** The condition holds and the channel's delay is still running. STUB. */
    public boolean timing(int channel) {
        return false;
    }

    /** Seconds left of the channel's delay, or -1 when not known. STUB. */
    public double timingSecondsLeft(int channel) {
        return -1.0;
    }

    /** The channel cannot trip until its condition has cleared once (it was already there on a load, a wiring or an edit). STUB. */
    public boolean blocked(int channel) {
        return known() && logic.blocked(channel);
    }

    /** The channel counts toward the trip: its condition has held for its delay. STUB. */
    public boolean active(int channel) {
        return false;
    }

    /** A tripped relay would accept RESET now. STUB. */
    public boolean resetReady() {
        return known() && tripped() && !logic.demand();
    }
}
