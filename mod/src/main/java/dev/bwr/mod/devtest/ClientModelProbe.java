package dev.bwr.mod.devtest;

import dev.bwr.mod.panel.client.ConfigModel;
import dev.bwr.mod.panel.component.PanelComponent;

/**
 * Reads the editor's settings column ({@link ConfigModel}, a client class) for the GameTests. It is its own class so that
 * {@code ConfigModel.FieldRow} appears in no signature of a test class: a dedicated server scans the test classes, and that
 * would load a client class there (the server boot check fails on it).
 */
final class ClientModelProbe {
    private ClientModelProbe() {}

    /** The text the column shows for the setting {@code key} of tile {@code tile}, or null when the column has no such setting. */
    static String fieldText(PanelComponent component, int tile, String key) {
        for (ConfigModel.FieldRow row : new ConfigModel(component, tile).fields) {
            if (row.field.key().equals(key)) return row.text;
        }
        return null;
    }

    /** The Mode the column would send as its edit for tile {@code tile}. */
    static String editedMode(PanelComponent component, int tile) {
        return new ConfigModel(component, tile).toEdit().getCompound("Config").getString("Mode");
    }
}
