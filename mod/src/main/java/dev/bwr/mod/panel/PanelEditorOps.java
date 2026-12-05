package dev.bwr.mod.panel;

import dev.bwr.mod.panel.component.AnnunciatorType;
import dev.bwr.mod.panel.component.PanelComponent;
import dev.bwr.mod.panel.net.EditorPayloads;
import dev.bwr.mod.panel.net.PanelPayloads;
import dev.bwr.mod.signal.DeviceResolver;
import dev.bwr.mod.signal.Kind;
import dev.bwr.mod.signal.SignalProvider;
import dev.bwr.mod.signal.SignalProviders;
import dev.bwr.mod.signal.SignalSpec;
import dev.bwr.mod.text.BwrText;
import dev.bwr.mod.world.AssemblyAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The annunciator panel editor, server side: what a click on an annunciator panel does, the panel's machine list, and the
 * short session that lets the zoomed view work at the networking range. The packets and the GameTests both come through here,
 * so there is one set of rules.
 *
 * <p>An <em>annunciator panel</em> is a joined panel ({@link PanelGroup}) that holds at least one annunciator window. The
 * editor is for those windows only: every other panel part keeps its own screen.
 *
 * <p>Nothing here acts on the plant. The machine list only says which machines the editor offers; a signal picked in the editor
 * is bound by {@link dev.bwr.mod.panel.wiring.WiringOps#bind}, with the same range and permission checks as the binding screen.
 */
public final class PanelEditorOps {
    private PanelEditorOps() {
    }

    /** What a click on an annunciator panel does. */
    public enum Gesture {
        NONE, OPEN, ADD
    }

    public enum Result {
        OK, NOT_ALLOWED, NOT_AN_ANNUNCIATOR_PANEL, NO_MACHINE, MISSING, WRONG_DIMENSION, OUT_OF_RANGE, NOT_PERMITTED, ALREADY,
        TOO_MANY, NOT_LISTED
    }

    // ---- the board

    /** The loaded panel blocks of the joined panel that {@code pos} is part of (a flat board), or none. Works on either side. */
    public static List<PanelBlockEntity> board(Level level, BlockPos pos) {
        if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof PanelBlockEntity first)) {
            return List.of();
        }
        PanelGroup group = first.group();
        if (group == null) {
            return List.of(first);
        }
        List<PanelBlockEntity> found = new ArrayList<>();
        for (BlockPos member : group.members()) {
            if (level.isLoaded(member) && level.getBlockEntity(member) instanceof PanelBlockEntity be && !be.isRemoved()) {
                found.add(be);
            }
        }
        if (!found.contains(first)) {
            found.add(first);
        }
        return found;
    }

    /** Whether the joined panel at {@code pos} holds an annunciator window. Works on either side. */
    public static boolean isAnnunciatorPanel(Level level, BlockPos pos) {
        for (PanelBlockEntity be : board(level, pos)) {
            for (PanelComponent component : be.owned()) {
                if (component.type() instanceof AnnunciatorType) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Every machine on the lists of the panel's blocks, in the order they were added, without repeats. Works on either side. */
    public static List<BlockPos> boardMachines(Level level, BlockPos pos) {
        List<BlockPos> all = new ArrayList<>();
        for (PanelBlockEntity be : board(level, pos)) {
            for (BlockPos machine : be.machineList().machines()) {
                if (!all.contains(machine)) {
                    all.add(machine);
                }
            }
        }
        return all;
    }

    /** Whether {@code device} is on the machine list of the panel that holds {@code panel}. */
    public static boolean listed(Level level, BlockPos panel, BlockPos device) {
        for (PanelBlockEntity be : board(level, panel)) {
            if (be.machineList().machines().contains(device)) {
                return true;
            }
        }
        return false;
    }

    // ---- gestures

    /** The tool a click uses: the Networking Wrench or the Panel Wrench in either hand (the main hand first), or empty. */
    private static ItemStack tool(Player player) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (stack.getItem() instanceof NetworkingWrenchItem || stack.getItem() instanceof PanelWrenchItem) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

    /** Whether the machine on a tool is a machine and not a panel block (a panel selected on the wrench is for linking a control module). */
    private static boolean machineSelected(Level level, ItemStack wrench) {
        GlobalPos selected = NetworkingWrenchItem.selected(wrench);
        return selected != null && selected.dimension().equals(level.dimension())
                && !(level.isLoaded(selected.pos()) && level.getBlockEntity(selected.pos()) instanceof PanelBlockEntity);
    }

    /**
     * What a plain click on the panel block {@code be} does for {@code player}, claim {@code claim} being what lies under the
     * cursor (null for a bare spot). Client and server both ask this, so the click the player sees is the click the server runs.
     * <ul>
     *   <li>A sneak-click is never the editor's: it keeps its old jobs (select the panel for a control module, remove a part, list a module's links).</li>
     *   <li>Only an annunciator window or a bare spot of an annunciator panel counts; any other part keeps its own screen.</li>
     *   <li>The Panel Wrench opens the editor. The Networking Wrench adds the selected machine to the panel's list, or, with no machine
     *       selected (or a panel selected), opens the editor.</li>
     * </ul>
     */
    public static Gesture gesture(Level level, Player player, PanelBlockEntity be, PanelBlockEntity.Claim claim) {
        if (player.isShiftKeyDown()) {
            return Gesture.NONE;
        }
        ItemStack tool = tool(player);
        if (tool.isEmpty()) {
            return Gesture.NONE;
        }
        if (claim != null) {
            PanelComponent part = level.getBlockEntity(claim.owner()) instanceof PanelBlockEntity owner ? owner.component(claim.id()) : null;
            if (part == null || !(part.type() instanceof AnnunciatorType)) {
                return Gesture.NONE;
            }
        }
        if (!isAnnunciatorPanel(level, be.getBlockPos())) {
            return Gesture.NONE;
        }
        if (tool.getItem() instanceof NetworkingWrenchItem && machineSelected(level, tool)) {
            return Gesture.ADD;
        }
        return Gesture.OPEN;
    }

    /**
     * The server's side of a click: validates, then opens the editor or adds the machine. Returns whether the click was the editor's
     * (so the caller does not run its old behaviour).
     */
    public static boolean click(ServerPlayer player, BlockPos pos, int cx, int cy) {
        ServerLevel level = player.serverLevel();
        if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof PanelBlockEntity be)
                || cx < 0 || cy < 0 || cx >= PanelGeometry.GRID || cy >= PanelGeometry.GRID) {
            return false;
        }
        Gesture gesture = gesture(level, player, be, be.claimAt(cx, cy));
        switch (gesture) {
            case OPEN -> open(player, pos);
            case ADD -> addMachine(player, pos);
            default -> {
                return false;
            }
        }
        return true;
    }

    // ---- sessions

    private record Session(ResourceKey<Level> dimension, BlockPos anchor) {
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();

    /** The editor is open for the player on the panel at {@code anchor} (until the player closes it, goes away or puts the wrench down). */
    private static Session session(ServerPlayer player) {
        Session session = SESSIONS.get(player.getUUID());
        if (session == null || !session.dimension().equals(player.serverLevel().dimension()) || tool(player).isEmpty()
                || player.distanceToSqr(Vec3.atCenterOf(session.anchor())) > range() * range()) {
            return null;
        }
        return session;
    }

    private static double range() {
        return PanelConfig.linkRange();
    }

    public static void close(ServerPlayer player) {
        SESSIONS.remove(player.getUUID());
    }

    /** Drops a player's session (they left). */
    public static void forget(UUID player) {
        SESSIONS.remove(player);
    }

    /**
     * Whether the player has the editor open on the board that holds {@code ownerPos} and may change the annunciator window {@code id}
     * there from where they stand: within the networking range of the panel, not only within arm's reach. Only an annunciator window
     * of the open board counts; every other part still needs arm's reach.
     */
    public static boolean sessionCovers(ServerPlayer player, BlockPos ownerPos, int id) {
        Session session = session(player);
        if (session == null || id < 0) {
            return false;
        }
        ServerLevel level = player.serverLevel();
        if (!level.isLoaded(ownerPos) || !(level.getBlockEntity(ownerPos) instanceof PanelBlockEntity owner)
                || !(owner.component(id) != null && owner.component(id).type() instanceof AnnunciatorType)) {
            return false;
        }
        for (PanelBlockEntity be : board(level, session.anchor())) {
            if (be.getBlockPos().equals(ownerPos)) {
                return true;
            }
        }
        return false;
    }

    /** Arm's reach, or the editor's networking range for an annunciator window of the board the editor is open on. */
    public static boolean reaches(ServerPlayer player, BlockPos ownerPos, int id) {
        return PanelOps.inReach(player, ownerPos) || sessionCovers(player, ownerPos, id);
    }

    private static void say(ServerPlayer player, Component text) {
        player.displayClientMessage(text, true);
    }

    // ---- open

    /** Opens the editor: the tool, reach (arm's reach, to click it) and permission are checked, then the client is told. */
    public static boolean open(ServerPlayer player, BlockPos pos) {
        ServerLevel level = player.serverLevel();
        if (tool(player).isEmpty() || !AssemblyAccess.mayEdit(player) || !PanelOps.inReach(player, pos) || !level.isLoaded(pos)
                || !(level.getBlockEntity(pos) instanceof PanelBlockEntity) || !isAnnunciatorPanel(level, pos)) {
            return false;
        }
        if (!AssemblyAccess.permitted(level, player, pos)) {
            Component why = PanelMessages.whyNotAllowed(player, pos, false);
            say(player, why != null ? why : PanelMessages.wiringRefused(dev.bwr.mod.panel.wiring.WiringOps.Result.NOT_PERMITTED));
            return false;
        }
        SESSIONS.put(player.getUUID(), new Session(level.dimension(), pos.immutable()));
        PacketDistributor.sendToPlayer(player, new EditorPayloads.Open(pos));
        return true;
    }

    // ---- the machine list

    /**
     * Adds the machine selected on the player's Networking Wrench to the list of the annunciator panel at {@code panelPos}. Same
     * dimension, within {@link PanelConfig#linkRange()} of the panel, permitted, loaded and a machine that reports signals; a machine
     * already on the board's list is not added twice. Nothing is wired and nothing is commanded.
     */
    public static Result addMachine(ServerPlayer player, BlockPos panelPos) {
        ServerLevel level = player.serverLevel();
        ItemStack wrench = LinkTools.heldWrench(player);
        if (wrench.isEmpty() || !AssemblyAccess.mayEdit(player) || !PanelOps.inReach(player, panelPos) || !level.isLoaded(panelPos)
                || !(level.getBlockEntity(panelPos) instanceof PanelBlockEntity panel)) {
            return Result.NOT_ALLOWED;
        }
        if (!isAnnunciatorPanel(level, panelPos)) {
            say(player, BwrText.tr("message.bwr.editor.not_annunciator", "That is not an annunciator panel"));
            return Result.NOT_AN_ANNUNCIATOR_PANEL;
        }
        if (!AssemblyAccess.permitted(level, player, panelPos)) {
            Component why = PanelMessages.whyNotAllowed(player, panelPos, false);
            say(player, why != null ? why : PanelMessages.wiringRefused(dev.bwr.mod.panel.wiring.WiringOps.Result.NOT_PERMITTED));
            return Result.NOT_PERMITTED;
        }
        GlobalPos selected = NetworkingWrenchItem.selected(wrench);
        if (selected == null || level.isLoaded(selected.pos()) && level.getBlockEntity(selected.pos()) instanceof PanelBlockEntity) {
            say(player, BwrText.tr("message.bwr.editor.no_machine", "Select a machine with the Networking Wrench first, then click the annunciator panel"));
            return Result.NO_MACHINE;
        }
        if (!selected.dimension().equals(level.dimension())) {
            say(player, PanelMessages.wiringRefused(dev.bwr.mod.panel.wiring.WiringOps.Result.WRONG_DIMENSION));
            return Result.WRONG_DIMENSION;
        }
        BlockPos machine = selected.pos();
        if (!level.isLoaded(machine) || SignalProviders.at(level, machine) == null) {
            say(player, BwrText.tr("message.bwr.editor.machine_missing", "The selected machine is gone or not loaded. Select it again"));
            return Result.MISSING;
        }
        long range = PanelConfig.linkRange();
        if (panelPos.distSqr(machine) > range * range) {
            say(player, PanelMessages.outOfRange(Math.sqrt(panelPos.distSqr(machine)), (int) range));
            return Result.OUT_OF_RANGE;
        }
        if (!AssemblyAccess.permitted(level, player, machine)) {
            say(player, PanelMessages.wiringRefused(dev.bwr.mod.panel.wiring.WiringOps.Result.NOT_PERMITTED));
            return Result.NOT_PERMITTED;
        }
        for (BlockPos listed : boardMachines(level, panelPos)) {
            if (NetworkingWrenchItem.sameDevice(level, listed, machine)) {
                say(player, BwrText.tr("message.bwr.editor.already", "%s is on this annunciator panel's list already", MachineNames.display(level, machine)));
                return Result.ALREADY;
            }
        }
        if (panel.machineList().machines().size() >= PanelMachines.MAX) {
            // Machines that are gone are dropped now, so a new machine can take the place of a broken entry.
            for (BlockPos old : List.copyOf(panel.machineList().machines())) {
                if (level.isLoaded(old) && SignalProviders.at(level, old) == null) {
                    panel.machineList().remove(old);
                }
            }
        }
        if (!panel.machineList().add(machine)) {
            say(player, BwrText.tr("message.bwr.editor.too_many", "This annunciator panel block lists %s machines already. Remove one first", PanelMachines.MAX));
            return Result.TOO_MANY;
        }
        panel.syncFull();
        say(player, BwrText.tr("message.bwr.editor.added", "Added %s to this annunciator panel's machines (%s listed). Click the panel with the wrench, no machine selected, to open the editor",
                MachineNames.display(level, machine), boardMachines(level, panelPos).size()));
        return Result.OK;
    }

    /**
     * Takes {@code machine} off the list of the annunciator panel at {@code panelPos}: from the Networking screen, or from the editor for
     * a machine that is gone. The player must hold a wrench, be permitted on the panel and be within the networking range of it.
     */
    public static Result removeMachine(ServerPlayer player, BlockPos panelPos, BlockPos machine) {
        ServerLevel level = player.serverLevel();
        if ((LinkTools.heldWrench(player).isEmpty() && PanelOps.heldWrench(player).isEmpty()) || !AssemblyAccess.mayEdit(player)
                || !level.isLoaded(panelPos) || !(level.getBlockEntity(panelPos) instanceof PanelBlockEntity)) {
            return Result.NOT_ALLOWED;
        }
        double range = PanelConfig.linkRange();
        if (player.distanceToSqr(Vec3.atCenterOf(panelPos)) > range * range) {
            Component why = PanelMessages.outOfReach(player, panelPos, false);
            if (why != null) {
                say(player, why);
            }
            return Result.OUT_OF_RANGE;
        }
        if (!AssemblyAccess.permitted(level, player, panelPos)) {
            Component why = PanelMessages.whyNotAllowed(player, panelPos, false);
            say(player, why != null ? why : PanelMessages.wiringRefused(dev.bwr.mod.panel.wiring.WiringOps.Result.NOT_PERMITTED));
            return Result.NOT_PERMITTED;
        }
        BlockEntity target = level.isLoaded(machine) ? DeviceResolver.resolve(level, machine) : null;
        boolean removed = false;
        for (PanelBlockEntity be : board(level, panelPos)) {
            for (BlockPos listed : List.copyOf(be.machineList().machines())) {
                boolean same = listed.equals(machine) || target != null && level.isLoaded(listed) && DeviceResolver.resolve(level, listed) == target;
                if (same && be.machineList().remove(listed)) {
                    removed = true;
                    be.syncFull();
                }
            }
        }
        if (!removed) {
            return Result.NOT_LISTED;
        }
        say(player, BwrText.tr("message.bwr.editor.removed", "Removed %s from this annunciator panel's machines", MachineNames.display(level, machine)));
        return Result.OK;
    }

    /** The annunciator panels, among the loaded ones near {@code owner}, whose list holds the machine {@code owner}. */
    public static List<BlockPos> panelsListing(ServerLevel level, BlockEntity owner, Iterable<PanelBlockEntity> panels) {
        List<BlockPos> found = new ArrayList<>();
        for (PanelBlockEntity panel : panels) {
            for (BlockPos listed : panel.machineList().machines()) {
                if (level.isLoaded(listed) && DeviceResolver.resolve(level, listed) == owner) {
                    found.add(panel.getBlockPos());
                    break;
                }
            }
        }
        return found;
    }

    // ---- the machine signals

    /**
     * Sends the editor the output signals of every machine on the panel's list, one packet per machine (each with at most
     * {@link PanelPayloads#MAX_LISTED} signals, the binding screen's own cap). A machine that is gone, not loaded, too far or not
     * permitted is sent with no signals and its reason, so the editor can show it broken.
     */
    public static boolean sendMachines(ServerPlayer player, BlockPos panelPos) {
        ServerLevel level = player.serverLevel();
        if (session(player) == null || !level.isLoaded(panelPos) || !(level.getBlockEntity(panelPos) instanceof PanelBlockEntity)
                || !AssemblyAccess.permitted(level, player, panelPos)) {
            return false;
        }
        for (EditorPayloads.Machine entry : machines(player, panelPos)) {
            PacketDistributor.sendToPlayer(player, entry);
        }
        return true;
    }

    /** What {@link #sendMachines} sends, for the tests. */
    public static List<EditorPayloads.Machine> machines(ServerPlayer player, BlockPos panelPos) {
        ServerLevel level = player.serverLevel();
        List<EditorPayloads.Machine> out = new ArrayList<>();
        long range = PanelConfig.linkRange();
        for (BlockPos machine : boardMachines(level, panelPos)) {
            int status = EditorPayloads.STATUS_OK;
            String name = machine.getX() + " " + machine.getY() + " " + machine.getZ();
            List<PanelPayloads.SignalEntry> signals = new ArrayList<>();
            if (!level.isLoaded(machine)) {
                status = EditorPayloads.STATUS_UNLOADED;
            } else {
                SignalProvider provider = SignalProviders.at(level, machine);
                if (provider == null) {
                    status = EditorPayloads.STATUS_MISSING;
                } else if (panelPos.distSqr(machine) > range * range) {
                    status = EditorPayloads.STATUS_OUT_OF_RANGE;
                } else if (!AssemblyAccess.permitted(level, player, machine)) {
                    status = EditorPayloads.STATUS_NOT_PERMITTED;
                } else {
                    name = MachineNames.display(level, machine).getString();
                    for (SignalSpec spec : provider.signals()) {
                        if (spec.kind() != Kind.TEXT && signals.size() < PanelPayloads.MAX_LISTED) {
                            signals.add(new PanelPayloads.SignalEntry(clip(spec.key(), PanelPayloads.MAX_KEY),
                                    clip(spec.label(), PanelPayloads.MAX_LABEL), clip(spec.unit(), PanelPayloads.MAX_KEY),
                                    dev.bwr.mod.signal.Quantity.of(spec).ordinal()));
                        }
                    }
                }
            }
            out.add(new EditorPayloads.Machine(panelPos, machine, status, clip(name, PanelPayloads.MAX_LABEL), signals));
        }
        return out;
    }

    private static String clip(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max);
    }
}
