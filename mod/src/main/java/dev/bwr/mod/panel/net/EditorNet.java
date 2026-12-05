package dev.bwr.mod.panel.net;

import dev.bwr.mod.panel.PanelEditorOps;
import dev.bwr.mod.panel.PanelRateLimit;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * Registers the annunciator panel editor packets on the mod's shared registrar (called from {@link PanelNetwork}) and handles
 * them. Server handlers only call {@link PanelEditorOps}, which validates; the client handlers reach the client package only
 * from inside the handler body, so a dedicated server never loads it.
 */
public final class EditorNet {
    private EditorNet() {
    }

    public static void register(PayloadRegistrar registrar) {
        registrar.playToServer(EditorPayloads.Click.TYPE, EditorPayloads.Click.STREAM_CODEC, EditorNet::handleClick);
        registrar.playToServer(EditorPayloads.Request.TYPE, EditorPayloads.Request.STREAM_CODEC, EditorNet::handleRequest);
        registrar.playToServer(EditorPayloads.Close.TYPE, EditorPayloads.Close.STREAM_CODEC, EditorNet::handleClose);
        registrar.playToServer(EditorPayloads.Remove.TYPE, EditorPayloads.Remove.STREAM_CODEC, EditorNet::handleRemove);
        registrar.playToClient(EditorPayloads.Open.TYPE, EditorPayloads.Open.STREAM_CODEC, EditorNet::handleOpen);
        registrar.playToClient(EditorPayloads.Machine.TYPE, EditorPayloads.Machine.STREAM_CODEC, EditorNet::handleMachine);
    }

    /** Public so the GameTests can drive the real handler with a decoded payload. */
    public static void handleClick(EditorPayloads.Click payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer sender && PanelRateLimit.tryAcquire(sender, PanelRateLimit.Kind.OPEN_SCREEN)) {
            PanelEditorOps.click(sender, payload.pos(), payload.cx(), payload.cy());
        }
    }

    public static void handleRequest(EditorPayloads.Request payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer sender && PanelRateLimit.tryAcquire(sender, PanelRateLimit.Kind.OPEN_SCREEN)) {
            PanelEditorOps.sendMachines(sender, payload.panel());
        }
    }

    public static void handleClose(EditorPayloads.Close payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer sender) {
            PanelEditorOps.close(sender);
        }
    }

    public static void handleRemove(EditorPayloads.Remove payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer sender && PanelRateLimit.tryAcquire(sender, PanelRateLimit.Kind.OPEN_SCREEN)) {
            PanelEditorOps.removeMachine(sender, payload.panel(), payload.machine());
        }
    }

    private static void handleOpen(EditorPayloads.Open payload, IPayloadContext context) {
        dev.bwr.mod.panel.client.EditorHooks.open(payload.pos());
    }

    private static void handleMachine(EditorPayloads.Machine payload, IPayloadContext context) {
        dev.bwr.mod.panel.client.EditorHooks.machine(payload);
    }
}
