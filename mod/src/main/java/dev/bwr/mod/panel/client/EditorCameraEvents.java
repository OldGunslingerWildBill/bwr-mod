package dev.bwr.mod.panel.client;

import dev.bwr.mod.panel.EditorView;
import dev.bwr.mod.BwrMod;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * While the zoomed annunciator view is open the game draws the world from the detached camera, so the player's own model, the hand in
 * front of the screen, the block outline and the crosshair (all of the player's view, not the camera's) are not drawn, and the field of
 * view is the one the framing was worked out for.
 */
@EventBusSubscriber(modid = BwrMod.MOD_ID, value = Dist.CLIENT)
public final class EditorCameraEvents {
    private EditorCameraEvents() {
    }

    @SubscribeEvent
    public static void hand(RenderHandEvent event) {
        if (EditorHooks.active()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void player(RenderPlayerEvent.Pre event) {
        if (EditorHooks.active() && event.getEntity() == Minecraft.getInstance().player) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void outline(RenderHighlightEvent.Block event) {
        if (EditorHooks.active()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void crosshair(RenderGuiLayerEvent.Pre event) {
        if (EditorHooks.active() && event.getName().equals(VanillaGuiLayers.CROSSHAIR)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void fov(ViewportEvent.ComputeFov event) {
        if (EditorHooks.active()) {
            event.setFOV(EditorView.FOV_DEGREES);
        }
    }
}
