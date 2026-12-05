package dev.bwr.mod.converter;

import dev.bwr.mod.signal.Schema;

/**
 * What the Redstone Converter shows panels and the Networking Wrench: whether it is on or off, and the commands a linked switch or
 * button sends. Nothing here is a judgement: the converter does exactly what a player's switch or button (or a program the player
 * wrote) tells it, and nothing else.
 */
public final class ConverterSignals {
    private ConverterSignals() {}

    public static final String TURN_ON = "turn_on";
    public static final String TURN_OFF = "turn_off";
    public static final String TOGGLE = "toggle";
    public static final String FOLLOW = "follow";
    public static final String ON = "on";
    public static final String OFF = "off";

    public static final Schema<RedstoneConverterBlockEntity> CONVERTER = new Schema<RedstoneConverterBlockEntity>()
            .bool(ON, "On (redstone out)", RedstoneConverterBlockEntity::isOn)
            .bool(OFF, "Off", be -> !be.isOn())
            .pulse(TURN_ON, "Turn on", (be, value) -> {
                be.setOn(true);
                return true;
            })
            .pulse(TURN_OFF, "Turn off", (be, value) -> {
                be.setOn(false);
                return true;
            })
            .pulse(TOGGLE, "Switch on / off each press", (be, value) -> {
                be.toggle();
                return true;
            })
            .toggle(FOLLOW, "Follow a switch (on while it is on)", (be, value) -> {
                be.setOn(value >= 0.5);
                return true;
            });
}
