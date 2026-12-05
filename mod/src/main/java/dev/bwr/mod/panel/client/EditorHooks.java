package dev.bwr.mod.panel.client;

import dev.bwr.mod.panel.PanelBlockEntity;
import dev.bwr.mod.panel.net.EditorPayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

/** Entry points the common network code calls into the annunciator editor through. */
public final class EditorHooks {
    private EditorHooks() {
    }

    /** Opens the editor on the panel block at {@code pos}, which the server has just checked. */
    public static void open(BlockPos pos) {
        Minecraft minecraft = Minecraft.getInstance();
        com.mojang.logging.LogUtils.getLogger().info("EDITOR open {} level {} loaded {}", pos, minecraft.level != null, minecraft.level != null && minecraft.level.isLoaded(pos));
        if (minecraft.level != null && minecraft.level.isLoaded(pos) && minecraft.level.getBlockEntity(pos) instanceof PanelBlockEntity) {
            minecraft.setScreen(new EditorScreen(pos));
        }
    }

    /** One machine's signals arrived for the open editor. */
    public static void machine(EditorPayloads.Machine payload) {
        if (Minecraft.getInstance().screen instanceof EditorScreen screen && screen.anchor().equals(payload.panel())) {
            screen.model().receive(payload);
        }
    }

    /** Whether the zoomed view is open (the camera events ask). */
    public static boolean active() {
        return Minecraft.getInstance().screen instanceof EditorScreen;
    }
}
