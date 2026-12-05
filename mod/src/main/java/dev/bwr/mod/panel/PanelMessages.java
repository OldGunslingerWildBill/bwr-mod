package dev.bwr.mod.panel;

import dev.bwr.mod.panel.wiring.WiringOps;
import dev.bwr.mod.text.BwrText;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;

/** Common-side feedback for wiring operations; the receiving player selects the language. */
public final class PanelMessages {
    private PanelMessages() { }

    public static Component wiringResult(WiringOps.Result result) {
        return switch (result) {
            case OK -> BwrText.tr("message.bwr.panel_bind.result.ok", "Connected");
            case NOT_HOLDING_LINKER -> BwrText.tr("message.bwr.panel_bind.result.not_holding_linker", "Hold the Networking Wrench or the Panel Linker");
            case OUT_OF_REACH -> BwrText.tr("message.bwr.panel_bind.result.out_of_reach", "The panel is out of reach");
            case NOT_PERMITTED -> BwrText.tr("message.bwr.panel_bind.result.not_permitted", "You cannot modify this device");
            case NO_SUCH_COMPONENT -> BwrText.tr("message.bwr.panel_bind.result.no_such_component", "The component is no longer present");
            case BAD_PORT -> BwrText.tr("message.bwr.panel_bind.result.bad_port", "This port is not available");
            case BAD_VALUE -> BwrText.tr("message.bwr.panel_bind.result.bad_value", "That number won't work: the scale can't be 0, and a fixed value must be inside the command's allowed range");
            case NO_LINK -> BwrText.tr("message.bwr.panel_bind.result.no_link", "Select a machine first: right-click it with the Networking Wrench");
            case WRONG_DIMENSION -> BwrText.tr("message.bwr.panel_bind.result.wrong_dimension", "The linked device is in another dimension");
            case OUT_OF_RANGE -> BwrText.tr("message.bwr.panel_bind.result.out_of_range", "The linked device is out of range");
            case DEVICE_MISMATCH -> BwrText.tr("message.bwr.panel_bind.result.device_mismatch", "The linked device has changed; select it again");
            case NO_DEVICE -> BwrText.tr("message.bwr.panel_bind.result.no_device", "The linked device is not loaded or no longer there");
            case NO_SUCH_KEY -> BwrText.tr("message.bwr.panel_bind.result.no_such_key", "The device no longer provides this signal or command");
            case NOT_IN_GROUP -> BwrText.tr("message.bwr.panel_bind.result.not_in_group", "Choose a component in the same panel group");
            case TOO_MANY -> BwrText.tr("message.bwr.panel_bind.result.too_many", "This output already drives 8 things. Remove one first");
            case REFUSED -> BwrText.tr("message.bwr.panel_bind.result.refused", "This component cannot take that device");
            case MEASURES_MISMATCH -> BwrText.tr("message.bwr.panel_bind.result.measures_mismatch", "This part is set to show a different quantity. Pick a matching signal, or set Measures to Anything with the Panel Wrench");
            case NO_CC -> BwrText.tr("message.bwr.panel_bind.result.no_cc", "CC:Tweaked is not installed");
            case PORT_EMPTY -> BwrText.tr("message.bwr.panel_bind.result.port_empty", "No machine answers on that port of this CC network");
            case LINK_CHANGED -> BwrText.tr("message.bwr.panel_bind.result.link_changed", "That link has changed. Open the screen again.");
            case PORT_CONFLICT -> BwrText.tr("message.bwr.panel_bind.result.port_conflict", "Two machines share that port");
        };
    }

    public static Component wiringRefused(WiringOps.Result result) {
        return BwrText.tr("message.bwr.panel_bind.refused", "Not wired: %s", wiringResult(result));
    }

    /** "The machine is 87 blocks from this panel; the limit is 64." */
    public static Component outOfRange(double distance, int limit) {
        return BwrText.tr("message.bwr.panel_bind.out_of_range_by",
                "The machine is %s blocks from this panel; the limit is %s", Math.round(distance), limit);
    }

    /** How far {@code pos} is from the player's eyes, to the nearest point of the block, in blocks. */
    public static double reachDistance(ServerPlayer player, BlockPos pos) {
        return Math.sqrt(new AABB(pos).distanceToSqr(player.getEyePosition()));
    }

    /** "The panel is 9.3 blocks away; you can reach 6.5." */
    public static Component outOfReach(ServerPlayer player, BlockPos pos, boolean machine) {
        String distance = String.format(java.util.Locale.ROOT, "%.1f", reachDistance(player, pos));
        String limit = String.format(java.util.Locale.ROOT, "%.1f", player.blockInteractionRange() + PanelOps.REACH_SLACK);
        return machine
                ? BwrText.tr("message.bwr.panel_bind.machine_out_of_reach",
                        "The machine is %s blocks away; you can reach %s", distance, limit)
                : BwrText.tr("message.bwr.panel_bind.panel_out_of_reach",
                        "The panel is %s blocks away; you can reach %s", distance, limit);
    }

    /**
     * Why {@code player} may not open a screen on the block at {@code pos}: adventure or spectator mode, too far away,
     * or a protected area. Null when none of those applies (the caller then has another reason, such as nothing to
     * show). {@code machine} says whether the block is a plant machine rather than a panel.
     */
    public static Component whyNotAllowed(ServerPlayer player, BlockPos pos, boolean machine) {
        var level = player.serverLevel();
        if (!dev.bwr.mod.world.AssemblyAccess.mayEdit(player)) {
            return BwrText.tr("message.bwr.panel_bind.refused_mode",
                    "You can't change wiring in adventure or spectator mode");
        }
        if (!level.isLoaded(pos) || !PanelOps.inReach(player, pos)) {
            return outOfReach(player, pos, machine);
        }
        if (!dev.bwr.mod.world.AssemblyAccess.permitted(level, player, pos)) {
            return BwrText.tr("message.bwr.panel_bind.refused_protected",
                    "This area is protected; you can't change it here");
        }
        return null;
    }
}
