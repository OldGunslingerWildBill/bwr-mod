package dev.bwr.mod.panel.wiring;

import dev.bwr.mod.fuel.BwrDataComponents;
import dev.bwr.mod.panel.LinkTools;
import dev.bwr.mod.panel.PanelBlockEntity;
import dev.bwr.mod.panel.PanelConfig;
import dev.bwr.mod.panel.PanelMessages;
import dev.bwr.mod.panel.PanelOps;
import dev.bwr.mod.panel.component.AnnunciatorGroups;
import dev.bwr.mod.panel.component.BoardLinks;
import dev.bwr.mod.panel.component.PanelComponent;
import dev.bwr.mod.text.BwrText;
import dev.bwr.mod.world.AssemblyAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Linking an annunciator control module, or a pushbutton with the ACK or RESET role, to an annunciator panel with the Networking
 * Wrench: the validated server side, used by the packets and the GameTests alike.
 *
 * <ol>
 *   <li>Sneak-right-click a panel block with the wrench ({@link #select}): that block is the selected annunciator panel, kept on the
 *       wrench where a selected machine is kept. Anywhere on the block counts, on a window or on the bare face.</li>
 *   <li>Right-click the module or button ({@link #link}): the block is added to its {@link BoardLinks}. From then on the block's whole
 *       connected set of touching panel blocks is one alarm set with the module's own ({@link AnnunciatorGroups#linkedSet}).</li>
 *   <li>A link is taken away from the module's list of annunciator panels ({@link #unlink}).</li>
 * </ol>
 * Same dimension only, within {@link PanelConfig#linkRange()} of the module's panel block. Nothing here loads a chunk, and nothing
 * here reads or commands the plant: a link only widens what ACK, RESET, SILENCE, TEST and the horn reach.
 */
public final class AlarmLinkOps {
    private AlarmLinkOps() {
    }

    public enum Result {
        OK, NOT_ALLOWED, NOT_LINKABLE, MISSING, OUT_OF_RANGE, ALREADY, TOO_MANY, NOT_LINKED
    }

    /** The annunciator panel selected on the player's wiring tool: a loaded panel block of the player's dimension, or null. */
    public static BlockPos selectedPanel(ServerPlayer player) {
        ItemStack tool = LinkTools.held(player);
        GlobalPos link = tool.isEmpty() ? null : LinkTools.linked(tool);
        ServerLevel level = player.serverLevel();
        if (link == null || !link.dimension().equals(level.dimension()) || !level.isLoaded(link.pos())
                || !(level.getBlockEntity(link.pos()) instanceof PanelBlockEntity)) {
            return null;
        }
        return link.pos();
    }

    private static void say(ServerPlayer player, Component text) {
        player.displayClientMessage(text, true);
    }

    /**
     * Sneak-right-click on the panel block at {@code pos} with the Networking Wrench: selects it as the annunciator panel to link, or
     * deselects it when it is the one selected. Returns whether it is selected now.
     */
    public static boolean select(ServerPlayer player, BlockPos pos) {
        ServerLevel level = player.serverLevel();
        ItemStack wrench = LinkTools.heldWrench(player);
        if (wrench.isEmpty() || !AssemblyAccess.mayEdit(player) || !PanelOps.inReach(player, pos) || !level.isLoaded(pos)
                || !(level.getBlockEntity(pos) instanceof PanelBlockEntity)) {
            return false;
        }
        GlobalPos current = LinkTools.linked(wrench);
        if (current != null && current.dimension().equals(level.dimension()) && current.pos().equals(pos)) {
            wrench.remove(BwrDataComponents.LINKED_DEVICE.get());
            say(player, BwrText.tr("message.bwr.alarm_link.deselected", "Annunciator panel deselected"));
            return false;
        }
        wrench.set(BwrDataComponents.LINKED_DEVICE.get(), GlobalPos.of(level.dimension(), pos.immutable()));
        say(player, BwrText.tr("message.bwr.alarm_link.selected",
                "Selected: annunciator panel (%s alarm windows). Now right-click a control module or an ACK / RESET button",
                AnnunciatorGroups.windowCount(AnnunciatorGroups.connected(level, pos))));
        return true;
    }

    /**
     * Right-click on component {@code id} of the panel block at {@code ownerPos} with an annunciator panel selected: links the
     * component to it and tells the player, or says why not.
     */
    public static Result link(ServerPlayer player, BlockPos ownerPos, int id) {
        ServerLevel level = player.serverLevel();
        BlockPos anchor = selectedPanel(player);
        if (anchor == null) {
            say(player, BwrText.tr("message.bwr.alarm_link.missing", "The selected annunciator panel is gone. Select it again"));
            return Result.MISSING;
        }
        if (!AssemblyAccess.mayEdit(player) || !PanelOps.inReach(player, ownerPos) || !level.isLoaded(ownerPos)
                || !AssemblyAccess.permitted(level, player, ownerPos) || !AssemblyAccess.permitted(level, player, anchor)
                || !(level.getBlockEntity(ownerPos) instanceof PanelBlockEntity owner)) {
            Component why = PanelMessages.whyNotAllowed(player, ownerPos, false);
            say(player, why != null ? why : PanelMessages.wiringRefused(WiringOps.Result.NOT_PERMITTED));
            return Result.NOT_ALLOWED;
        }
        PanelComponent component = owner.component(id);
        BoardLinks links = BoardLinks.of(component);
        if (links == null) {
            say(player, BwrText.tr("message.bwr.alarm_link.not_linkable",
                    "An annunciator panel is selected. Right-click a control module or an ACK / RESET button to link it, or sneak-right-click the air to clear"));
            return Result.NOT_LINKABLE;
        }
        long range = PanelConfig.linkRange();
        if (ownerPos.distSqr(anchor) > range * range) {
            say(player, BwrText.tr("message.bwr.alarm_link.out_of_range",
                    "The annunciator panel is %s blocks from this panel; the limit is %s", Math.round(Math.sqrt(ownerPos.distSqr(anchor))), (int) range));
            return Result.OUT_OF_RANGE;
        }
        for (PanelBlockEntity be : AnnunciatorGroups.linkedSet(level, ownerPos)) {
            if (be.getBlockPos().equals(anchor)) {
                say(player, BwrText.tr("message.bwr.alarm_link.already", "%s already reaches that annunciator panel", component.label()));
                return Result.ALREADY;
            }
        }
        // Links whose block is gone are dropped now, so a new link can take the place of a broken one.
        for (BlockPos old : List.copyOf(links.anchors())) {
            if (level.isLoaded(old) && !(level.getBlockEntity(old) instanceof PanelBlockEntity)) {
                links.remove(old);
            }
        }
        if (links.anchors().size() >= BoardLinks.MAX) {
            say(player, BwrText.tr("message.bwr.alarm_link.too_many",
                    "%s is linked to %s annunciator panels already. Remove one first", component.label(), BoardLinks.MAX));
            return Result.TOO_MANY;
        }
        List<BlockPos> before = AnnunciatorGroups.beforeLinkChange(level, owner, anchor);
        links.add(anchor);
        changed(level, owner, anchor, before);
        say(player, BwrText.tr("message.bwr.alarm_link.connected", "Connected: %s → annunciator panel (%s alarm windows)",
                component.label(), AnnunciatorGroups.windowCount(AnnunciatorGroups.connected(level, anchor))));
        return Result.OK;
    }

    /** Takes the link to {@code anchor} off component {@code id}. The caller ({@link WiringOps#bind}) has checked the tool, reach and permission. */
    static Result unlink(ServerLevel level, PanelBlockEntity owner, PanelComponent component, BlockPos anchor) {
        if (!(component.data() instanceof BoardLinks.Holder holder) || !holder.boardLinks().anchors().contains(anchor)) {
            return Result.NOT_LINKED;
        }
        List<BlockPos> before = AnnunciatorGroups.beforeLinkChange(level, owner, anchor);
        holder.boardLinks().remove(anchor);
        changed(level, owner, anchor, before);
        return Result.OK;
    }

    private static void changed(ServerLevel level, PanelBlockEntity owner, BlockPos anchor, List<BlockPos> before) {
        AnnunciatorGroups.linksChanged(owner);
        AnnunciatorGroups.afterLinkChange(level, owner, anchor, before);
        owner.syncFull();
    }
}
