package dev.bwr.mod.peripheral;

import dan200.computercraft.api.ComputerCraftAPI;
import dan200.computercraft.api.network.wired.WiredElement;
import dan200.computercraft.api.network.wired.WiredElementCapability;
import dan200.computercraft.api.network.wired.WiredNetworkChange;
import dan200.computercraft.api.network.wired.WiredNode;
import dan200.computercraft.api.peripheral.IPeripheral;
import dev.bwr.mod.panel.MachinePorts;
import dev.bwr.mod.panel.PanelBlockEntity;
import dev.bwr.mod.panel.wiring.CcPortBridge;
import dev.bwr.mod.registry.BwrBlockEntities;
import dev.bwr.mod.signal.DeviceResolver;
import dev.bwr.mod.signal.SignalProviders;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * CC port bindings (part 7), CC side. A panel block exposes a {@link WiredElement} through CC's own
 * {@link WiredElementCapability}, so a wired modem or network cable next to the panel joins the panel to its network
 * with CC's public API ({@link ComputerCraftAPI#createWiredNodeForElement}); nothing of CC is reached into. CC tells the
 * element which peripherals appear and disappear on that network ({@link WiredElement#networkChanged}), and from those
 * this class keeps the machines of the network and, per port, the machines that answer on it. That map is rebuilt only
 * after CC reports a change or a machine's port changes ({@link MachinePorts#generation}), never per sample.
 *
 * <p>Two machines on one port are a conflict: the panel reads nothing from that port. Nothing is guessed, nothing is
 * assigned, and nothing here ever loads a chunk.
 */
public final class CcPortNetwork implements CcPortBridge.Network {
    private static final CcPortNetwork INSTANCE = new CcPortNetwork();
    private static final Map<PanelBlockEntity, PanelElement> ELEMENTS = Collections.synchronizedMap(new WeakHashMap<>());

    private CcPortNetwork() {
    }

    /** Sets the CC side up: the panel's wired element capability and the bridge the CC-less code asks through. */
    public static void install(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(WiredElementCapability.get(), BwrBlockEntities.PANEL.get(),
                (panel, side) -> elementFor(panel));
        CcPortBridge.install(INSTANCE);
        // The map's values hold their panels, so it never lets go of them by itself: a world session ends by dropping them all.
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.event.server.ServerStoppedEvent.class, e -> {
            List<PanelElement> elements;
            synchronized (ELEMENTS) {
                elements = new ArrayList<>(ELEMENTS.values());
                ELEMENTS.clear();
            }
            for (PanelElement element : elements) {
                element.detach();
            }
        });
    }

    /** How many panels the network still holds (tests). */
    public static int heldPanels() {
        synchronized (ELEMENTS) {
            return ELEMENTS.size();
        }
    }

    private static PanelElement elementFor(PanelBlockEntity panel) {
        synchronized (ELEMENTS) {
            return ELEMENTS.computeIfAbsent(panel, PanelElement::new);
        }
    }

    // ---- the panel's element

    /** One panel as a node of a CC wired network: it listens to which peripherals the network has. */
    private static final class PanelElement implements WiredElement {
        private final PanelBlockEntity panel;
        private WiredNode node;
        private final Map<String, IPeripheral> remote = new LinkedHashMap<>();
        private int version;
        private int cachedVersion = -1;
        private int cachedPorts = -1;
        private Map<Integer, List<BlockEntity>> byPort = Map.of();
        private List<BlockEntity> machines = List.of();

        PanelElement(PanelBlockEntity panel) {
            this.panel = panel;
        }

        @Override
        public synchronized WiredNode getNode() {
            if (node == null) {
                node = ComputerCraftAPI.createWiredNodeForElement(this);
            }
            return node;
        }

        @Override
        public Level getLevel() {
            return panel.getLevel();
        }

        @Override
        public Vec3 getPosition() {
            BlockPos pos = panel.getBlockPos();
            return new Vec3(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        }

        @Override
        public String getSenderID() {
            return "bwr_panel_" + panel.getBlockPos().asLong();
        }

        @Override
        public synchronized void networkChanged(WiredNetworkChange change) {
            remote.keySet().removeAll(change.peripheralsRemoved().keySet());
            remote.putAll(change.peripheralsAdded());
            version++;
        }

        /** The panel is gone (removed or its chunk unloaded): leave the network. */
        synchronized void detach() {
            if (node != null) {
                node.remove();
                node = null;
            }
            remote.clear();
            version++;
        }

        /** The machines of this network, each once, however many faces or modems expose it. */
        synchronized List<BlockEntity> machines() {
            refresh();
            return machines;
        }

        synchronized List<BlockEntity> onPort(int port) {
            refresh();
            return byPort.getOrDefault(port, List.of());
        }

        /** A machine in the cached answer whose block entity was removed (its chunk reloaded, or it was rebuilt) is not the machine now there. */
        private boolean anyMachineRemoved() {
            for (BlockEntity machine : machines) {
                if (machine.isRemoved()) {
                    return true;
                }
            }
            return false;
        }

        /** The game tick of the last pass that came out incomplete (a part with no owner yet): such a pass is repeated at most once a tick. */
        private long incompleteAt = Long.MIN_VALUE;
        private int incompleteVersion;

        private long gameTime() {
            for (IPeripheral peripheral : remote.values()) {
                if (peripheral instanceof LivePeripheral live && live.level() != null) {
                    return live.level().getGameTime();
                }
            }
            return Long.MIN_VALUE;
        }

        private void refresh() {
            int ports = MachinePorts.generation();
            if (cachedVersion == version && cachedPorts == ports && !anyMachineRemoved()) {
                return;
            }
            long now = gameTime();
            if (cachedVersion == -1 && now != Long.MIN_VALUE && now == incompleteAt && cachedPorts == ports && version == incompleteVersion) {
                return; // an unfinished answer was worked out this tick already
            }
            boolean complete = true;
            Map<BlockEntity, Boolean> seen = new IdentityHashMap<>();
            List<BlockEntity> all = new ArrayList<>();
            Map<Integer, List<BlockEntity>> grouped = new HashMap<>();
            for (IPeripheral peripheral : remote.values()) {
                if (!(peripheral instanceof LivePeripheral live) || !live.isMachine()) {
                    continue;
                }
                Level level = live.level();
                if (level == null || !level.isLoaded(live.anchor())) {
                    complete = false; // its chunk is not loaded yet: it may be in a moment, and nothing tells us then
                    continue;
                }
                BlockEntity owner = DeviceResolver.resolve(level, live.anchor());
                if (owner == null) {
                    complete = false; // a multiblock part that has no owner yet
                    continue;
                }
                if (SignalProviders.of(owner) == null || seen.put(owner, Boolean.TRUE) != null) {
                    continue;
                }
                all.add(owner);
                int port = MachinePorts.get(owner);
                if (port != MachinePorts.NONE) {
                    grouped.computeIfAbsent(port, p -> new ArrayList<>()).add(owner);
                }
            }
            machines = List.copyOf(all);
            byPort = grouped;
            if (complete) {
                cachedVersion = version;
                cachedPorts = ports;
            } else {
                // An answer that left a machine out because it could not be reached yet is not kept: ask again next time,
                // so the machine appears as soon as its chunk or owner does.
                cachedVersion = -1;
                incompleteAt = now;
                incompleteVersion = version;
                cachedPorts = ports;
            }
        }
    }

    // ---- CcPortBridge.Network

    @Override
    public List<BlockEntity> machinesOnPort(PanelBlockEntity panel, int port) {
        if (!MachinePorts.valid(port)) {
            return List.of();
        }
        // Any block of a joined panel wall can use the port: the machines of every loaded block of the group's networks,
        // each machine once. A panel that is not joined to this one sees only its own network.
        List<PanelBlockEntity> blocks = new ArrayList<>();
        blocks.add(panel);
        var group = panel.group();
        if (group != null && panel.getLevel() != null) {
            for (BlockPos pos : group.members()) {
                if (!pos.equals(panel.getBlockPos()) && panel.getLevel().isLoaded(pos)
                        && panel.getLevel().getBlockEntity(pos) instanceof PanelBlockEntity other && !other.isRemoved()) {
                    blocks.add(other);
                }
            }
        }
        List<BlockEntity> found = new ArrayList<>();
        for (PanelBlockEntity block : blocks) {
            PanelElement element = ELEMENTS.get(block);
            if (element != null) {
                for (BlockEntity machine : element.onPort(port)) {
                    if (!found.contains(machine)) {
                        found.add(machine);
                    }
                }
            }
        }
        return found;
    }

    @Override
    public int machinesSharingPort(BlockEntity machine) {
        int port = MachinePorts.get(machine);
        if (port == MachinePorts.NONE) {
            return 0;
        }
        int most = 0;
        List<PanelElement> elements;
        synchronized (ELEMENTS) {
            elements = new ArrayList<>(ELEMENTS.values());
        }
        for (PanelElement element : elements) {
            if (element.machines().contains(machine)) {
                most = Math.max(most, element.onPort(port).size());
            }
        }
        return most;
    }

    @Override
    public void panelRemoved(PanelBlockEntity panel) {
        PanelElement element;
        synchronized (ELEMENTS) {
            element = ELEMENTS.remove(panel);
        }
        if (element != null) {
            element.detach();
        }
    }
}
