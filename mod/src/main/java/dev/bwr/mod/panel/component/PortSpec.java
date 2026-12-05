package dev.bwr.mod.panel.component;

import java.util.List;

/**
 * Names one input or output of a component for the wiring screens and CC.
 * Ports are positional: the Nth {@code PortSpec} is input/output index N.
 *
 * @param key       stable machine name ("state", "value", ...), used by CC
 * @param labelKey  translation key for the screen
 * @param labelArgs arguments of the translation (an annunciator tile's row and column); empty for every other port
 */
public record PortSpec(String key, String labelKey, List<Object> labelArgs) {
    public PortSpec(String key, String labelKey) {
        this(key, labelKey, List.of());
    }

    public static PortSpec of(String key) {
        return new PortSpec(key, "component.bwr.port." + key);
    }

    /** The input of one tile of an annunciator box: "Tile row 3, column 5". */
    public static PortSpec tile(String key, int row, int col) {
        return new PortSpec(key, "component.bwr.port.tile", List.of(row, col));
    }

    /** The name shown on a screen. */
    public net.minecraft.network.chat.Component label() {
        return net.minecraft.network.chat.Component.translatable(labelKey, labelArgs.toArray());
    }
}
