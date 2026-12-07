package dev.bwr.mod.gui.net;

import dev.bwr.mod.gui.BwrMenu;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * Shared menu snapshots and commands, plus bounded refuelling batches.
 * Registered from {@code BwrMod}.
 *
 * <p>Both handlers are dist-agnostic on purpose. They only ever touch
 * {@link Player#containerMenu}, which is a common type, so nothing here has to
 * be guarded against loading on a dedicated server and there is no client-only
 * class in the call path.
 */
public final class BwrGuiNetwork {

    /** Bumped when required menu payloads or their wire formats change. */
    private static final String VERSION = "30";

    private BwrGuiNetwork() {
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(VERSION);

        // Control panel packets share this registrar, so they ride this version.
        dev.bwr.mod.panel.net.PanelNetwork.register(registrar);
        // The rumble state of the player (RUMBLE.md): server to client only.
        registrar.playToClient(dev.bwr.mod.rumble.RumblePayload.TYPE, dev.bwr.mod.rumble.RumblePayload.STREAM_CODEC,
                (payload, context) -> dev.bwr.mod.rumble.client.RumbleClient.accept(payload));
        // An annunciator horn that this player is near (docs/ALARM-SOUNDS.md): server to client only.
        registrar.playToClient(dev.bwr.mod.alarm.AlarmHornPayload.TYPE, dev.bwr.mod.alarm.AlarmHornPayload.STREAM_CODEC,
                (payload, context) -> dev.bwr.mod.alarm.client.AlarmHornClient.accept(payload));
        // A turbine blast heard by this player (TURBINE-MAINTENANCE.md, "Sounds"): server to client only.
        registrar.playToClient(dev.bwr.mod.power.BlastSoundPayload.TYPE, dev.bwr.mod.power.BlastSoundPayload.STREAM_CODEC,
                (payload, context) -> dev.bwr.mod.power.client.BlastSoundClient.accept(payload));

        registrar.playToClient(MenuSyncPayload.TYPE, MenuSyncPayload.STREAM_CODEC,
                BwrGuiNetwork::handleSync);
        registrar.playToServer(MenuCommandPayload.TYPE, MenuCommandPayload.STREAM_CODEC,
                BwrGuiNetwork::handleCommand);
        registrar.playToServer(KeyMachineTagPayload.TYPE, KeyMachineTagPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer sender
                            && sender.containerMenu instanceof dev.bwr.mod.panel.KeyMachineMenu menu
                            && menu.containerId == payload.containerId() && menu.stillValid(sender)) {
                        menu.setTag(payload.tag());
                    }
                });
        registrar.playToServer(RefuellingBatchPayload.TYPE, RefuellingBatchPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer sender
                            && sender.containerMenu instanceof dev.bwr.mod.gui.RefuellingMenu menu
                            && menu.containerId == payload.containerId() && menu.stillValid(sender)) {
                        menu.handleBatch(sender, payload.load(), payload.slots());
                    }
                });
    }

    private static void handleSync(MenuSyncPayload payload, IPayloadContext context) {
        Player player = context.player();
        if (player.containerMenu instanceof BwrMenu menu
                && menu.containerId == payload.containerId()) {
            menu.acceptSnapshot(payload.data());
        }
    }

    private static void handleCommand(MenuCommandPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer sender)) {
            return;
        }
        // Three gates, all of them ownership rather than judgement: the player
        // must have this menu open, the command must be for that menu, and the
        // block must still be there and in reach. Whether the command is a good
        // idea is not checked, here or anywhere.
        if (sender.containerMenu instanceof BwrMenu menu
                && menu.containerId == payload.containerId()
                && menu.stillValid(sender)) {
            menu.handleCommand(sender, payload.command(), payload.a(), payload.b());
        }
    }
}
