package dev.bwr.mod.panel.client;

import dev.bwr.mod.panel.component.PanelComponent;
import dev.bwr.mod.panel.component.RelayData;
import dev.bwr.mod.panel.component.RelayLogic;
import dev.bwr.mod.panel.component.RelayType;

/**
 * What the relay's face and its settings screen show of each channel, behind small accessors so the drawing does not
 * care where the data comes from. The trip, the first-out lamps and the bypass are the relay's synced outputs and input;
 * the per-channel live state (condition present, timing, blocked, active), reset-ready and the "wired outside Channels in
 * use" warning are the {@link RelayData} accessors that travel in its data tag.
 */
public final class RelayStatusView {
    private final PanelComponent component;
    private final RelayData data;

    private RelayStatusView(PanelComponent component, RelayData data) {
        this.component = component;
        this.data = data;
    }

    public static RelayStatusView of(PanelComponent component) {
        return new RelayStatusView(component, (RelayData) component.data());
    }

    public boolean tripped() {
        return component.output(RelayType.STATE_OUTPUT) > 0.5;
    }

    public boolean bypassed() {
        double bypass = component.input(RelayType.BYPASS_INPUT);
        return !Double.isNaN(bypass) && bypass >= 0.5;
    }

    /** The trip came from the TEST button, not from the channels. */
    public boolean byTest() {
        return tripped() && data.byTest();
    }

    /** The channel's first-out lamp is lit. */
    public boolean firstOut(int channel) {
        return component.output(1 + channel) > 0.5;
    }

    /** The channel's condition holds now (before its delay). */
    public boolean conditionPresent(int channel) {
        return data.conditionPresent(channel);
    }

    /** The condition holds and the channel's delay is still running. */
    public boolean timing(int channel) {
        return data.timing(channel);
    }

    /** Seconds left of the channel's delay (0 when it is not timing). */
    public double timingSecondsLeft(int channel) {
        return data.timingRemainingSeconds(channel);
    }

    /** The channel cannot trip until its condition has cleared once (it was already there on a load, a wiring or an edit). */
    public boolean blocked(int channel) {
        return data.blocked(channel);
    }

    /** The channel counts toward the trip: its condition has held for its delay. */
    public boolean active(int channel) {
        return data.active(channel);
    }

    /** A tripped relay would accept RESET now. */
    public boolean resetReady() {
        return tripped() && data.resetReady();
    }

    /** The channel has an input wired but lies above "Channels in use", so the relay ignores it. */
    public boolean wiredOutside(int channel) {
        return channel >= 0 && channel < RelayLogic.CHANNELS && data.wiredOutsideCount(channel);
    }

    public boolean anyWiredOutside() {
        return data.anyWiredOutsideCount();
    }
}
