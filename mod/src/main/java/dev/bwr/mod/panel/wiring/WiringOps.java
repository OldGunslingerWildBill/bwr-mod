package dev.bwr.mod.panel.wiring;

import dev.bwr.mod.panel.PanelBlockEntity;
import dev.bwr.mod.panel.PanelConfig;
import dev.bwr.mod.panel.PanelEditorOps;
import dev.bwr.mod.panel.PanelGroup;
import dev.bwr.mod.panel.PanelMessages;
import dev.bwr.mod.panel.LinkTools;
import dev.bwr.mod.panel.PanelLinkerItem;
import dev.bwr.mod.panel.PanelOps;
import dev.bwr.mod.panel.component.InputSource;
import dev.bwr.mod.panel.component.InputSources;
import dev.bwr.mod.panel.component.OutputSink;
import dev.bwr.mod.panel.component.PanelComponent;
import dev.bwr.mod.panel.net.PanelPayloads;
import dev.bwr.mod.signal.CommandSpec;
import dev.bwr.mod.signal.Kind;
import dev.bwr.mod.signal.SignalProvider;
import dev.bwr.mod.signal.SignalProviders;
import dev.bwr.mod.signal.SignalSpec;
import dev.bwr.mod.world.AssemblyAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/**
 * The validated server side of the panel linker and the Networking Wrench: opening the binding screen and binding or unbinding one
 * port. The C2S packets and the GameTests both come through here, so there is one set of rules:
 * <ul>
 *   <li>the player holds a linker or a Networking Wrench ({@link LinkTools#held}), is in reach of the panel block and is permitted on it;</li>
 *   <li>a plant binding needs the device the tool stores (never one the client names), in the player's own
 *       dimension, within {@link PanelConfig#linkRange()} of the panel block, permitted for the player, loaded,
 *       with a signal (input) or command (output) of that key;</li>
 *   <li>a component binding needs a component of the same group, with that output, other than the target;</li>
 *   <li>every number from the client is range-checked.</li>
 * </ul>
 * Nothing here ever loads a chunk.
 */
public final class WiringOps {
    private WiringOps() {
    }

    /** What to bind. The ordinal travels in {@link PanelPayloads.Bind}. */
    public enum BindKind {
        /** Clears an input to "no signal", or removes every sink of an output. */
        NONE,
        PLANT,
        COMPONENT,
        REDSTONE,
        CC,
        /**
         * Removes one sink of an output: the plant command named by {@code device}, {@code key} and {@code sinkMode}; with
         * an empty key (a redstone sink) the sink at position {@code refOutput}.
         */
        REMOVE_SINK,
        /**
         * A signal of the machine that answers on a CC port: the port travels in {@code refOutput} and the signal in
         * {@code key}. Not line linking: no device position is involved.
         */
        CC_PORT,
        /** Takes one annunciator panel link off a control module or an ACK / RESET button: the panel block is {@code device}. No port is involved. */
        REMOVE_PANEL;

        public static BindKind byId(int id) {
            BindKind[] all = values();
            return id >= 0 && id < all.length ? all[id] : null;
        }
    }

    public enum Result {
        OK, NOT_HOLDING_LINKER, OUT_OF_REACH, NOT_PERMITTED, NO_SUCH_COMPONENT, BAD_PORT, BAD_VALUE, NO_LINK,
        WRONG_DIMENSION, OUT_OF_RANGE, DEVICE_MISMATCH, NO_DEVICE, NO_SUCH_KEY, NOT_IN_GROUP, TOO_MANY,
        /** The component type refused the device (a core display bound to a non-reactor, or too small for the core). */
        REFUSED,
        /** The gauge is set to measure one quantity and the signal is another (a level gauge offered a kW signal). */
        MEASURES_MISMATCH,
        /** CC port bindings are unavailable (CC:Tweaked is not installed). */
        NO_CC,
        /** No machine answers on that port of the panel's CC network. */
        PORT_EMPTY,
        /** Two or more machines answer on that port of the panel's CC network; nothing is guessed. */
        PORT_CONFLICT,
        /** A remove named a command that is no longer on the output (the wiring changed since the screen was built). */
        LINK_CHANGED
    }

    /** A bind result with, for {@link Result#REFUSED}, the reason the component type gave. */
    public record Outcome(Result result, net.minecraft.network.chat.Component detail) {
    }

    /** The reason of the most recent {@link Result#REFUSED}; read right after {@link #bind} on the same thread. */
    private static net.minecraft.network.chat.Component lastRefusal;

    /** {@link #bind} that also returns the reason for a refusal by the component type. */
    public static Outcome bindDetailed(ServerPlayer player, PanelPayloads.Bind request) {
        lastRefusal = null;
        Result result = bind(player, request);
        net.minecraft.network.chat.Component detail = result == Result.OK ? null : lastRefusal;
        lastRefusal = null;
        return new Outcome(result, detail);
    }

    /** Most sinks one output may fan out to. */
    public static final int MAX_SINKS = 8;
    private static final double MAX_SCALE = 1.0e6;

    // ---- binding

    public static Result bind(ServerPlayer player, PanelPayloads.Bind request) {
        ServerLevel level = player.serverLevel();
        BindKind kind = BindKind.byId(request.kind());
        if (kind == null) {
            return Result.BAD_VALUE;
        }
        ItemStack linker = LinkTools.held(player);
        BlockPos ownerPos = request.pos();
        if (linker.isEmpty() && kind == BindKind.PLANT && !request.output() && PanelEditorOps.sessionCovers(player, ownerPos, request.id())) {
            // The annunciator editor can be open with the Panel Wrench: it binds a machine from the panel's list, which needs no selected machine.
            linker = PanelOps.heldWrench(player);
        }
        if (linker.isEmpty()) {
            return Result.NOT_HOLDING_LINKER;
        }
        if (!AssemblyAccess.mayEdit(player)) {
            lastRefusal = PanelMessages.whyNotAllowed(player, ownerPos, false);
            return Result.NOT_PERMITTED;
        }
        // Taking a link away may be done from the Networking screen, which lists panels well beyond arm's reach.
        boolean unlink = kind == BindKind.NONE || kind == BindKind.REMOVE_SINK;
        boolean near = PanelOps.inReach(player, ownerPos)
                || !request.output() && (kind == BindKind.PLANT || kind == BindKind.NONE) && PanelEditorOps.sessionCovers(player, ownerPos, request.id());
        if (!level.isLoaded(ownerPos) || !near && (!unlink || request.id() < 0)) {
            lastRefusal = PanelMessages.outOfReach(player, ownerPos, false);
            return Result.OUT_OF_REACH;
        }
        if (!AssemblyAccess.permitted(level, player, ownerPos)) {
            lastRefusal = PanelMessages.whyNotAllowed(player, ownerPos, false);
            return Result.NOT_PERMITTED;
        }
        if (!(level.getBlockEntity(ownerPos) instanceof PanelBlockEntity owner)) {
            return Result.NO_SUCH_COMPONENT;
        }
        if (request.id() < 0) {
            // A negative id addresses a mimic path on the block (-localId), which has a single plant input.
            return dev.bwr.mod.panel.mimic.MimicOps.bind(player, level, linker, owner, request);
        }
        PanelComponent component = owner.component(request.id());
        if (component == null || component.type() == null) {
            return Result.NO_SUCH_COMPONENT;
        }
        if (kind == BindKind.REMOVE_PANEL) {
            return AlarmLinkOps.unlink(level, owner, component, request.device()) == AlarmLinkOps.Result.OK ? Result.OK : Result.LINK_CHANGED;
        }
        int ports = request.output() ? component.outputCount() : component.inputCount();
        if (request.port() < 0 || request.port() >= ports) {
            return Result.BAD_PORT;
        }
        if (!near && !remoteUnlinkAllowed(player, level, owner, component, request)) {
            lastRefusal = PanelMessages.outOfReach(player, ownerPos, false);
            return Result.OUT_OF_REACH;
        }
        Result result = request.output() ? bindOutput(player, level, linker, owner, component, kind, request)
                : bindInput(player, level, linker, owner, component, kind, request);
        if (result == Result.OK) {
            owner.updateRedstoneOutput();
            owner.syncFull();
            if (request.output()) dev.bwr.mod.advancement.PlantMilestones.panelChanged(owner);
        }
        return result;
    }

    /**
     * Whether a player out of reach of the panel may still take one link off it: the Networking screen lists every panel
     * within the link range of the machine, so its Unlink must work for any of them. Only the removal of a line link to
     * a machine counts (an input read from it, or the one command named by device, key and mode), the panel must lie
     * within {@link PanelConfig#linkRange()} of that machine (the screen's own listing range), the player must be within
     * the same range of it, and the player must be permitted on the machine. The caller has already checked the tool,
     * the mode and the permission on the panel. Nothing here acts on the plant.
     */
    private static boolean remoteUnlinkAllowed(ServerPlayer player, ServerLevel level, PanelBlockEntity owner,
                                               PanelComponent component, PanelPayloads.Bind request) {
        BlockPos device = null;
        if (request.output()) {
            if (request.kind() == BindKind.REMOVE_SINK.ordinal() && !request.key().isEmpty()) {
                device = request.device();
            }
        } else if (request.kind() == BindKind.NONE.ordinal() && component.source(request.port()) instanceof PlantSource plant) {
            device = plant.device();
        }
        if (device == null) {
            return false;
        }
        double range = PanelConfig.linkRange();
        return owner.getBlockPos().distSqr(device) <= range * range
                && player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(device)) <= range * range
                && AssemblyAccess.permitted(level, player, device);
    }

    private static Result bindInput(ServerPlayer player, ServerLevel level, ItemStack linker, PanelBlockEntity owner,
                                    PanelComponent component, BindKind kind, PanelPayloads.Bind request) {
        InputSource source;
        switch (kind) {
            case NONE -> {
                source = InputSources.NONE;
                if (component.source(request.port()) instanceof PlantSource old && old.auto()) {
                    // A lamp wire a converter link filled in: unlinking it takes the whole converter link with it.
                    dev.bwr.mod.converter.ConverterLinkOps.removeLink(component, old.device());
                }
            }
            case REDSTONE -> source = RedstoneSource.INSTANCE;
            case CC -> source = component.source(request.port()) instanceof CcSource existing ? existing : new CcSource();
            case PLANT -> {
                // displayed = raw * scale + offset; the same bounds as an output scale, and a finite offset.
                if (!validScale(request.scale()) || !Double.isFinite(request.offset())
                        || Math.abs(request.offset()) > MAX_SCALE) {
                    return Result.BAD_VALUE;
                }
                Result checked = checkDevice(player, level, linker, owner.getBlockPos(), request, false);
                if (checked != Result.OK) {
                    return checked;
                }
                SignalSpec bound = specOf(level, request.device(), request.key());
                if (bound != null && measuresMismatch(component, request.port(), bound)) {
                    return Result.MEASURES_MISMATCH;
                }
                net.minecraft.network.chat.Component refusal = component.type().refuseBinding(level, component,
                        request.port(), request.device());
                if (refusal != null) {
                    lastRefusal = refusal;
                    return Result.REFUSED;
                }
                double scale = bound == null ? request.scale()
                        : PowerUnitsOps.scaleForBind(component, bound, request.scale(), request.offset());
                source = new PlantSource(request.device(), request.key(), scale, request.offset());
            }
            case CC_PORT -> {
                if (!validScale(request.scale()) || !Double.isFinite(request.offset())
                        || Math.abs(request.offset()) > MAX_SCALE) {
                    return Result.BAD_VALUE;
                }
                int port = request.refOutput();
                if (!dev.bwr.mod.panel.MachinePorts.valid(port)) {
                    return Result.BAD_VALUE;
                }
                if (!CcPortBridge.available()) {
                    return Result.NO_CC;
                }
                CcPortBridge.Lookup found = CcPortBridge.lookup(owner, port);
                if (found.machine() == null) {
                    if (found.claimants() == 0) {
                        return Result.PORT_EMPTY;
                    }
                    lastRefusal = dev.bwr.mod.text.BwrText.tr("message.bwr.panel_bind.port_conflict",
                            "Port %s is used by %s machines", dev.bwr.mod.panel.MachinePorts.format(port), found.claimants());
                    return Result.PORT_CONFLICT;
                }
                net.minecraft.world.level.block.entity.BlockEntity machine = found.machine();
                if (machine.getLevel() != level) {
                    return Result.WRONG_DIMENSION;
                }
                long range = PanelConfig.linkRange();
                if (owner.getBlockPos().distSqr(machine.getBlockPos()) > range * range) {
                    lastRefusal = PanelMessages.outOfRange(Math.sqrt(owner.getBlockPos().distSqr(machine.getBlockPos())), (int) range);
                    return Result.OUT_OF_RANGE;
                }
                if (!AssemblyAccess.permitted(level, player, machine.getBlockPos())) {
                    return Result.NOT_PERMITTED;
                }
                SignalProvider provider = SignalProviders.of(machine);
                SignalSpec spec = null;
                if (provider != null) {
                    for (SignalSpec candidate : provider.signals()) {
                        if (candidate.key().equals(request.key()) && candidate.kind() != Kind.TEXT) {
                            spec = candidate;
                        }
                    }
                }
                if (spec == null) {
                    return Result.NO_SUCH_KEY;
                }
                if (measuresMismatch(component, request.port(), spec)) {
                    return Result.MEASURES_MISMATCH;
                }
                net.minecraft.network.chat.Component refusal = component.type().refuseBinding(level, component,
                        request.port(), machine.getBlockPos());
                if (refusal != null) {
                    lastRefusal = refusal;
                    return Result.REFUSED;
                }
                double scale = PowerUnitsOps.scaleForBind(component, spec, request.scale(), request.offset());
                source = new CcPortSource(port, request.key(), scale, request.offset());
            }
            case COMPONENT -> {
                BlockPos refOwner = request.refOwner();
                PanelGroup group = owner.group();
                if (group == null || !group.contains(refOwner)) {
                    return Result.NOT_IN_GROUP;
                }
                if (!level.isLoaded(refOwner) || !(level.getBlockEntity(refOwner) instanceof PanelBlockEntity refBlock)) {
                    return Result.NOT_IN_GROUP;
                }
                PanelComponent referenced = refBlock.component(request.refId());
                if (referenced == null || referenced.type() == null || referenced == component) {
                    return Result.NO_SUCH_COMPONENT;
                }
                if (request.refOutput() < 0 || request.refOutput() >= referenced.outputCount()) {
                    return Result.BAD_PORT;
                }
                source = new ComponentSource(refOwner, request.refId(), request.refOutput());
            }
            default -> {
                return Result.BAD_VALUE;
            }
        }
        component.setSource(request.port(), source);
        int boundPort = request.port();
        owner.resample(component, true, port -> port == boundPort);
        return Result.OK;
    }

    private static Result bindOutput(ServerPlayer player, ServerLevel level, ItemStack linker, PanelBlockEntity owner,
                                     PanelComponent component, BindKind kind, PanelPayloads.Bind request) {
        int port = request.port();
        switch (kind) {
            case NONE -> {
                owner.releaseHeld(component); // a held control lets go before its sinks vanish, or the RELEASE reaches nothing
                component.clearSinks(port);
            }
            case REMOVE_SINK -> {
                int position = request.refOutput();
                if (!request.key().isEmpty()) {
                    // By contents (device, key, mode), never by list position: a list that changed since the screen
                    // was built (a double click, another player) must not make this remove some other link.
                    position = -1;
                    List<OutputSink> have = component.sinks(port);
                    for (int i = 0; i < have.size(); i++) {
                        if (have.get(i) instanceof PlantSink old && old.device().equals(request.device())
                                && old.key().equals(request.key()) && old.mode().ordinal() == request.sinkMode()) {
                            position = i;
                            break;
                        }
                    }
                    if (position < 0) {
                        return Result.LINK_CHANGED;
                    }
                }
                if (position >= 0 && position < component.sinks(port).size()) {
                    owner.releaseHeld(component);
                }
                OutputSink removing = position >= 0 && position < component.sinks(port).size() ? component.sinks(port).get(position) : null;
                if (!component.removeSink(port, position)) {
                    return Result.BAD_PORT;
                }
                if (removing instanceof PlantSink gone && dev.bwr.mod.converter.ConverterLinkOps.isConverterSink(removing, level)) {
                    // Unlinking from a converter's screen takes the whole link: the other command and the lamp wires it filled in.
                    dev.bwr.mod.converter.ConverterLinkOps.afterUnlink(owner, component, gone.device());
                }
            }
            case CC -> {
                // CC events are not a stored sink: every operated output raises bwr_panel_input.
            }
            case REDSTONE -> {
                if (!validScale(request.scale())) {
                    return Result.BAD_VALUE;
                }
                List<OutputSink> existing = new ArrayList<>(component.sinks(port));
                for (int i = existing.size() - 1; i >= 0; i--) {
                    if (existing.get(i) instanceof RedstoneSink) {
                        component.removeSink(port, i);
                    }
                }
                component.addSink(port, new RedstoneSink(request.scale()));
            }
            case PLANT -> {
                PlantSink.Mode mode = PlantSink.Mode.byId(request.sinkMode());
                if (mode == null) {
                    return Result.BAD_VALUE;
                }
                // A momentary sink ignores the scale, so only a following one needs a usable scale.
                if (mode == PlantSink.Mode.FOLLOW && !validScale(request.scale()) || !Double.isFinite(request.fixed())) {
                    return Result.BAD_VALUE;
                }
                // The same device and command already on this output is replaced, never added twice: one press
                // must send one command (a rod notch, a breaker trip), however often Apply is pressed.
                List<OutputSink> have = component.sinks(port);
                int duplicate = -1;
                for (int i = 0; i < have.size(); i++) {
                    if (have.get(i) instanceof PlantSink old && old.device().equals(request.device())
                            && old.key().equals(request.key())) {
                        duplicate = i;
                        break;
                    }
                }
                if (duplicate < 0 && have.size() >= MAX_SINKS) {
                    return Result.TOO_MANY;
                }
                Result checked = checkDevice(player, level, linker, owner.getBlockPos(), request, true);
                if (checked != Result.OK) {
                    return checked;
                }
                if (mode == PlantSink.Mode.MOMENTARY && !fixedInRange(level, request)) {
                    return Result.BAD_VALUE;
                }
                PlantSink made = mode == PlantSink.Mode.MOMENTARY
                        ? new PlantSink(request.device(), request.key(), 1.0, mode, request.fixed())
                        : new PlantSink(request.device(), request.key(), request.scale());
                if (duplicate < 0) {
                    component.addSink(port, made);
                } else if (!sameSink((PlantSink) have.get(duplicate), made)) {
                    owner.releaseHeld(component);
                    component.replaceSink(port, duplicate, made);
                }
            }
            default -> {
                return Result.BAD_VALUE;
            }
        }
        return Result.OK;
    }

    /** Whether two command sinks do exactly the same thing: device, key, mode and value. */
    private static boolean sameSink(PlantSink a, PlantSink b) {
        if (!a.device().equals(b.device()) || !a.key().equals(b.key()) || a.mode() != b.mode()) {
            return false;
        }
        return a.mode() == PlantSink.Mode.MOMENTARY ? Double.compare(a.fixed(), b.fixed()) == 0
                : Double.compare(a.scale(), b.scale()) == 0;
    }

    /**
     * The signal an input source reads: the signal of a line link ({@link PlantSource}) or of the machine on a CC
     * port ({@link CcPortSource}), or null for any other source or when it cannot be found now (unloaded, no machine,
     * a port conflict). Never loads a chunk.
     */
    public static SignalSpec boundSpec(ServerLevel level, PanelBlockEntity panel, dev.bwr.mod.panel.component.InputSource source) {
        if (source instanceof PlantSource plant) {
            return specOf(level, plant.device(), plant.key());
        }
        if (source instanceof CcPortSource cc && CcPortBridge.available()) {
            net.minecraft.world.level.block.entity.BlockEntity machine = CcPortBridge.lookup(panel, cc.port()).machine();
            if (machine != null && !machine.isRemoved() && machine.getLevel() == level && level.isLoaded(machine.getBlockPos())) {
                SignalProvider provider = SignalProviders.of(machine);
                if (provider != null) {
                    for (SignalSpec spec : provider.signals()) {
                        if (spec.key().equals(cc.key())) {
                            return spec;
                        }
                    }
                }
            }
        }
        return null;
    }

    /** The scale of a plant or CC port source (1 for anything else). */
    public static double scaleOf(dev.bwr.mod.panel.component.InputSource source) {
        return source instanceof PlantSource plant ? plant.scale() : source instanceof CcPortSource cc ? cc.scale() : 1.0;
    }

    /** The offset of a plant or CC port source (0 for anything else). */
    public static double offsetOf(dev.bwr.mod.panel.component.InputSource source) {
        return source instanceof PlantSource plant ? plant.offset() : source instanceof CcPortSource cc ? cc.offset() : 0.0;
    }

    /** A copy of a plant or CC port source with another scale; any other source as it was. */
    public static dev.bwr.mod.panel.component.InputSource rescaled(dev.bwr.mod.panel.component.InputSource source, double scale) {
        if (source instanceof PlantSource plant) {
            return new PlantSource(plant.device(), plant.key(), scale, plant.offset());
        }
        if (source instanceof CcPortSource cc) {
            return new CcPortSource(cc.port(), cc.key(), scale, cc.offset());
        }
        return source;
    }

    /** The signal {@code key} of the device at {@code device}, or null. */
    public static SignalSpec specOf(ServerLevel level, BlockPos device, String key) {
        SignalProvider provider = SignalProviders.at(level, device);
        if (provider != null) {
            for (SignalSpec spec : provider.signals()) {
                if (spec.key().equals(key)) {
                    return spec;
                }
            }
        }
        return null;
    }

    /**
     * Whether binding {@code signal} to input {@code port} of {@code component} breaks its {@code Measures} setting (a
     * gauge set to LEVEL offered a POWER signal); sets the reason the player is shown. A component that measures ANY
     * (the default) never mismatches.
     */
    private static boolean measuresMismatch(PanelComponent component, int port, SignalSpec signal) {
        dev.bwr.mod.signal.Quantity wanted = component.data().measures(port);
        dev.bwr.mod.signal.Quantity actual = dev.bwr.mod.signal.Quantity.of(signal);
        if (wanted == null || wanted == actual) {
            return false;
        }
        lastRefusal = dev.bwr.mod.text.BwrText.tr("message.bwr.panel_bind.measures_mismatch",
                "This part is set to show %s, but %s is a %s signal. Pick a matching signal, or set Measures to Anything with the Panel Wrench", quantityName(wanted), signal.label(), quantityName(actual));
        return true;
    }

    /** A quantity's player name: the same text as its Measures option ("Level", "Dose rate"). */
    private static net.minecraft.network.chat.Component quantityName(dev.bwr.mod.signal.Quantity quantity) {
        String name = quantity.name().replace('_', ' ').toLowerCase(java.util.Locale.ROOT);
        return net.minecraft.network.chat.Component.translatableWithFallback("component.bwr.option.Measures." + quantity.name(),
                Character.toUpperCase(name.charAt(0)) + name.substring(1));
    }

    private static boolean validScale(double scale) {
        return Double.isFinite(scale) && scale != 0.0 && Math.abs(scale) <= MAX_SCALE;
    }

    /** Whether a momentary sink's fixed value lies in the range of the (already checked) command. */
    private static boolean fixedInRange(ServerLevel level, PanelPayloads.Bind request) {
        SignalProvider provider = SignalProviders.at(level, request.device());
        if (provider == null) {
            return false;
        }
        for (CommandSpec spec : provider.commands()) {
            if (spec.key().equals(request.key())) {
                return request.fixed() >= spec.min() && request.fixed() <= spec.max();
            }
        }
        return false;
    }

    /** Shared checks for a plant binding: the linker's device, dimension, range, permission, and the key. */
    public static Result checkDevice(ServerPlayer player, ServerLevel level, ItemStack linker, BlockPos panel,
                                      PanelPayloads.Bind request, boolean command) {
        BlockPos device;
        if (!command && PanelEditorOps.listed(level, panel, request.device())) {
            // A machine on the annunciator panel's own list (the editor's list, built with the Networking Wrench): an input may read it
            // without it being selected on the tool. Range and permission are checked below exactly as for a selected machine.
            device = request.device();
        } else {
            GlobalPos link = PanelLinkerItem.linked(linker);
            if (link == null) {
                return Result.NO_LINK;
            }
            if (!link.dimension().equals(level.dimension())) {
                return Result.WRONG_DIMENSION;
            }
            if (!link.pos().equals(request.device())) {
                return Result.DEVICE_MISMATCH;
            }
            device = link.pos();
        }
        long range = PanelConfig.linkRange();
        if (panel.distSqr(device) > range * range) {
            lastRefusal = PanelMessages.outOfRange(Math.sqrt(panel.distSqr(device)), (int) range);
            return Result.OUT_OF_RANGE;
        }
        if (!AssemblyAccess.permitted(level, player, device)) {
            return Result.NOT_PERMITTED;
        }
        SignalProvider provider = SignalProviders.at(level, device);
        if (provider == null) {
            return Result.NO_DEVICE;
        }
        if (command) {
            for (CommandSpec spec : provider.commands()) {
                if (spec.key().equals(request.key()) && spec.kind() != Kind.TEXT) {
                    return Result.OK;
                }
            }
        } else {
            for (SignalSpec spec : provider.signals()) {
                if (spec.key().equals(request.key()) && spec.kind() != Kind.TEXT) {
                    return Result.OK;
                }
            }
        }
        return Result.NO_SUCH_KEY;
    }

    // ---- binding screen

    /**
     * Opens the binding screen for a component: sends the linked device's signals and commands (when the
     * linker's device is bindable) or the reason it is not.
     */
    public static boolean openScreen(ServerPlayer player, BlockPos ownerPos, int id) {
        if (AlarmLinkOps.selectedPanel(player) != null && linkableAt(player, ownerPos, id)) {
            // An annunciator panel is selected, not a machine: this click links a control module or an ACK / RESET button to it.
            // Any other part still opens its binding screen (which says no machine is selected), so a selected panel never hides it.
            AlarmLinkOps.link(player, ownerPos, id);
            return false;
        }
        if (id >= 0) {
            dev.bwr.mod.converter.ConverterLinkOps.Result linked = dev.bwr.mod.converter.ConverterLinkOps.link(player, ownerPos, id);
            if (linked != dev.bwr.mod.converter.ConverterLinkOps.Result.NOT_CONVERTER
                    && linked != dev.bwr.mod.converter.ConverterLinkOps.Result.NOT_A_DRIVER) {
                // A Redstone Converter is selected: this click links a switch or button to it (no binding screen).
                // Any other part (a lamp, a relay, a gauge) still opens its binding screen, so the converter's on / off signals can be wired by hand.
                return false;
            }
        }
        PanelPayloads.LinkerScreen screen = screenFor(player, ownerPos, id);
        if (screen == null) {
            net.minecraft.network.chat.Component why = PanelMessages.whyNotAllowed(player, ownerPos, false);
            player.displayClientMessage(why != null ? why : PanelMessages.wiringResult(Result.NO_SUCH_COMPONENT), true);
            return false;
        }
        PacketDistributor.sendToPlayer(player, screen);
        return true;
    }

    /** Whether component {@code id} of the panel block at {@code ownerPos} can be linked to an annunciator panel (a control module, an ACK or RESET button). */
    private static boolean linkableAt(ServerPlayer player, BlockPos ownerPos, int id) {
        ServerLevel level = player.serverLevel();
        return id >= 0 && level.isLoaded(ownerPos) && level.getBlockEntity(ownerPos) instanceof PanelBlockEntity owner
                && dev.bwr.mod.panel.component.BoardLinks.linkable(owner.component(id));
    }

    /** The screen contents {@link #openScreen} would send, or null when the player may not open it. */
    public static PanelPayloads.LinkerScreen screenFor(ServerPlayer player, BlockPos ownerPos, int id) {
        ServerLevel level = player.serverLevel();
        if (!AssemblyAccess.mayEdit(player) || LinkTools.held(player).isEmpty() || !PanelOps.inReach(player, ownerPos)
                || !level.isLoaded(ownerPos) || !AssemblyAccess.permitted(level, player, ownerPos)
                || !(level.getBlockEntity(ownerPos) instanceof PanelBlockEntity owner)) {
            return null;
        }
        if (id < 0) {
            if (owner.mimicPath(-id) == null) {
                return null;
            }
        } else {
            PanelComponent component = owner.component(id);
            if (component == null || component.type() == null) {
                return null;
            }
        }
        GlobalPos link = PanelLinkerItem.linked(LinkTools.held(player));
        if (link != null && level.isLoaded(link.pos()) && level.getBlockEntity(link.pos()) instanceof PanelBlockEntity) {
            link = null; // an annunciator panel is selected on the tool, not a machine: there is no machine to list
        }
        int status = PanelPayloads.LINK_OK;
        BlockPos device = BlockPos.ZERO;
        String name = "";
        List<PanelPayloads.SignalEntry> signals = new ArrayList<>();
        List<PanelPayloads.CommandEntry> commands = new ArrayList<>();
        if (link == null) {
            status = PanelPayloads.LINK_NONE;
        } else {
            device = link.pos();
            long range = PanelConfig.linkRange();
            SignalProvider provider = null;
            if (!link.dimension().equals(level.dimension())) {
                status = PanelPayloads.LINK_WRONG_DIMENSION;
            } else if (ownerPos.distSqr(device) > range * range) {
                status = PanelPayloads.LINK_OUT_OF_RANGE;
            } else if ((provider = SignalProviders.at(level, device)) == null) {
                status = PanelPayloads.LINK_MISSING;
            }
            if (status == PanelPayloads.LINK_OK) {
                name = level.getBlockState(device).getBlock().getDescriptionId();
                for (SignalSpec spec : provider.signals()) {
                    if (spec.kind() != Kind.TEXT && signals.size() < PanelPayloads.MAX_LISTED) {
                        signals.add(new PanelPayloads.SignalEntry(clip(spec.key(), PanelPayloads.MAX_KEY),
                                clip(spec.label(), PanelPayloads.MAX_LABEL), clip(spec.unit(), PanelPayloads.MAX_KEY),
                                dev.bwr.mod.signal.Quantity.of(spec).ordinal()));
                    }
                }
                var deviceEntity = dev.bwr.mod.signal.DeviceResolver.resolve(level, device);
                for (CommandSpec spec : provider.commands()) {
                    if (spec.kind() != Kind.TEXT && commands.size() < PanelPayloads.MAX_LISTED) {
                        commands.add(new PanelPayloads.CommandEntry(clip(spec.key(), PanelPayloads.MAX_KEY),
                                clip(spec.label(), PanelPayloads.MAX_LABEL), spec.kind() == Kind.PULSE,
                                spec.kind().ordinal(), spec.min(), shownMax(deviceEntity, spec)));
                    }
                }
            }
        }
        String machineName = "";
        if (status == PanelPayloads.LINK_OK) {
            machineName = dev.bwr.mod.panel.MachineNames.name(dev.bwr.mod.signal.DeviceResolver.resolve(level, device));
        }
        return new PanelPayloads.LinkerScreen(ownerPos, id, status, device, name, signals, commands, machineName);
    }

    /**
     * The top of a command's range as the binding screen shows it: the declared one, narrowed to what the device accepts
     * right now. A grid tie declares its demand commands up to 48,000 MW (the engineering bound) but refuses anything over
     * the server's {@code gridTieMaxMW} (1,500 by default), so a screen that offered 48,000 would start a 0 to 100 percent
     * station at 480 MW a percent and the tie would refuse everything above 3 percent.
     */
    public static double shownMax(net.minecraft.world.level.block.entity.BlockEntity device, CommandSpec spec) {
        if (device instanceof dev.bwr.mod.grid.GridTieBlockEntity && spec.kind() == Kind.NUMBER && switch (spec.key()) {
            case "fixed_mw", "remote_mw", "curve_min_mw", "curve_max_mw" -> true;
            default -> false;
        }) {
            return Math.min(spec.max(), dev.bwr.mod.grid.GridConfig.maximumMW());
        }
        return spec.max();
    }

    /**
     * The binding screen contents for the CC network mode: the signals of the machine that answers on {@code port} of
     * the CC network of the panel (status {@link PanelPayloads#LINK_OK}), or why there is none: no machine on the port
     * ({@link PanelPayloads#LINK_PORT_EMPTY}) or two or more ({@link PanelPayloads#LINK_PORT_CONFLICT}, with their number
     * in {@code machineName}). The same checks as {@link #screenFor}: a wiring tool in hand, in reach, permitted. Null
     * when the player may not open it.
     */
    public static PanelPayloads.LinkerScreen ccPortScreenFor(ServerPlayer player, BlockPos ownerPos, int id, int port) {
        ServerLevel level = player.serverLevel();
        if (!AssemblyAccess.mayEdit(player) || LinkTools.held(player).isEmpty() || !PanelOps.inReach(player, ownerPos)
                || !level.isLoaded(ownerPos) || !AssemblyAccess.permitted(level, player, ownerPos)
                || !(level.getBlockEntity(ownerPos) instanceof PanelBlockEntity owner)) {
            return null;
        }
        PanelComponent component = id < 0 ? null : owner.component(id);
        if (id < 0 || component == null || component.type() == null) {
            return null;
        }
        List<PanelPayloads.SignalEntry> signals = new ArrayList<>();
        int status = PanelPayloads.LINK_PORT_EMPTY;
        BlockPos device = BlockPos.ZERO;
        String name = "";
        String machineName = "";
        if (dev.bwr.mod.panel.MachinePorts.valid(port) && CcPortBridge.available()) {
            CcPortBridge.Lookup found = CcPortBridge.lookup(owner, port);
            if (found.machine() == null) {
                if (found.claimants() > 0) {
                    status = PanelPayloads.LINK_PORT_CONFLICT;
                    machineName = Integer.toString(found.claimants());
                }
            } else {
                net.minecraft.world.level.block.entity.BlockEntity machine = found.machine();
                long range = PanelConfig.linkRange();
                device = machine.getBlockPos();
                SignalProvider provider = SignalProviders.of(machine);
                if (machine.getLevel() != level) {
                    status = PanelPayloads.LINK_WRONG_DIMENSION;
                } else if (ownerPos.distSqr(device) > range * range) {
                    status = PanelPayloads.LINK_OUT_OF_RANGE;
                } else if (provider == null) {
                    status = PanelPayloads.LINK_MISSING;
                } else {
                    status = PanelPayloads.LINK_OK;
                    name = machine.getBlockState().getBlock().getDescriptionId();
                    machineName = dev.bwr.mod.panel.MachineNames.name(machine);
                    for (SignalSpec spec : provider.signals()) {
                        if (spec.kind() != Kind.TEXT && signals.size() < PanelPayloads.MAX_LISTED) {
                            signals.add(new PanelPayloads.SignalEntry(clip(spec.key(), PanelPayloads.MAX_KEY),
                                    clip(spec.label(), PanelPayloads.MAX_LABEL), clip(spec.unit(), PanelPayloads.MAX_KEY),
                                    dev.bwr.mod.signal.Quantity.of(spec).ordinal()));
                        }
                    }
                }
            }
        }
        return new PanelPayloads.LinkerScreen(ownerPos, id, status, device, name, signals, List.of(), machineName, port);
    }

    private static String clip(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max);
    }
}
