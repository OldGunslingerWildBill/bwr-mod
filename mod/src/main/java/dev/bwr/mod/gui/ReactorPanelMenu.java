package dev.bwr.mod.gui;

import dev.bwr.mod.text.BwrText;

import dev.bwr.core.ReactorCore;
import dev.bwr.core.kinetics.RodWorth;
import dev.bwr.mod.reactor.ReactorControllerBlockEntity;
import dev.bwr.mod.reactor.ReactorStructure;
import dev.bwr.mod.reactor.VesselState;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.registry.BwrMenus;
import dev.bwr.mod.rods.ControlRodDriveNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;

import java.util.ArrayList;
import java.util.List;

/**
 * The control room panel — the operating half of {@code SPEC.md} section 10.
 *
 * <p>Carries the core map (flux by default, rod positions on the other
 * overlay), the plant readouts an operator works from, and a small set of
 * actuators: scram, rod motion, and the vessel head.
 *
 * <h2>No protection system</h2>
 * Every command here is unconditional. {@link #CMD_SCRAM} scrams — it does not
 * look at power, pressure, period or level first, and there is deliberately no
 * command that would. Colouring a pressure readout red is a display decision
 * made on the client and nothing in the plant reads it. If a player wants the
 * reactor to trip on 1250 psig, they write that in Lua against the peripheral,
 * which is the same actuator this button uses.
 *
 * <h2>Instruments, not ground truth</h2>
 * Everything in this snapshot that an operator would read off a meter comes
 * from the instrument that measures it, never from the model behind it. In
 * particular the period readouts are {@code PeriodMeter} indications derived
 * from a detector's own signal — {@code ReactorCore.getTruePeriodSeconds()} is
 * the analytic n/(dn/dt) of the point kinetics and its javadoc, and
 * {@code PointKinetics.getPeriodSeconds()}'s, and {@code PeriodMeter}'s all say
 * in as many words that it must never be wired to a panel. A saturated source
 * range channel reads a plausible count rate on the way back down and its
 * period meter faithfully reports a <i>negative</i> period on a core that is
 * climbing; that is the central instrument hazard of a BWR startup, and a panel
 * fed from the model would hide it. Both channels are sent so the player can do
 * the cross-check themselves — picking one for them would be a judgement.
 */
public class ReactorPanelMenu extends BwrMenu {

    /** Scram. Unconditional, immediate, no interlock, no conditions examined. */
    public static final int CMD_SCRAM = 0;
    /** Reset the scram signal so the drives can be driven out again. */
    public static final int CMD_RESET_SCRAM = 1;
    /** a = {@link VesselState} ordinal. Refused, with a reason, if physically impossible. */
    public static final int CMD_SET_VESSEL_STATE = 2;
    /** Swap this screen for the refuelling screen, if the head is off. */
    public static final int CMD_OPEN_REFUELLING = 3;
    /** a = rod index or -1 for every rod, b = notch label 00..48. */
    public static final int CMD_ROD_NOTCH = 4;
    /** a = rod index or -1 for every rod, b = signed notch count to move. */
    public static final int CMD_ROD_STEP = 5;
    /**
     * a = manual scram channel (0 = A, 1 = B). Trips that channel, which seals in on the controller; when both are tripped
     * the reactor scrams, through the same call as {@link #CMD_SCRAM}. One alone is a half scram: nothing moves.
     */
    public static final int CMD_SCRAM_CHANNEL = 6;
    /**
     * Acknowledge the annunciator windows: those that are in stop flashing and stay lit, on every player's panel. It
     * changes lamps and nothing else.
     */
    public static final int CMD_ACKNOWLEDGE_ALARMS = 7;

    /** The map is re-solved at 1 Hz, so there is nothing to gain from sending it faster. */
    private static final int MAP_EVERY_N_SYNCS = 4;

    private int syncCount;

    // --- client-visible snapshot -------------------------------------

    public boolean formed;
    public VesselState vesselState = VesselState.SHUTDOWN;
    public List<Component> statusLines = new ArrayList<>();

    public double powerFractionOfRated;
    public double thermalMW;
    public double decayHeatFraction;
    public double pressurePsig;
    public double pressureRatePsiPerS;
    public double indicatedLevelIn;
    public double coreFlowFraction;
    public double coreFlowKgPerS;
    public double steamKgPerS;
    public double feedwaterKgPerS;
    public double reactivityDollars;
    public double reactivityDkOverK;
    /** Indicated period from source range channel 0, seconds. Meter, not model. */
    public double srmPeriodSeconds;
    /** Indicated period from intermediate range channel 0, seconds. Meter, not model. */
    public double irmPeriodSeconds;
    public double betaEffective;
    public double fuelTemperatureC;
    public double cladTemperatureC;
    public double peakCladTemperatureC;
    public double coolantTemperatureC;
    public double voidFraction;
    public double exitVoidFraction;
    public double xenonFraction;
    public double averageBurnup;
    public double aggregateKInf;
    public double oxidationFraction;
    public double hydrogenKg;
    public double uncoveredFuelFraction;
    public double sprayRingCompleteness;
    public double aprmPercent;
    public double srmCountsPerSecond;

    public int chargedAccumulators;
    public int rodCount;
    public int scrammableRods;
    public int operableDrives;
    public int poweredDrives;
    public int waterSuppliedDrives;
    public int loadedAssemblies;
    public int assemblyCount;
    public int pumpCount;
    public boolean scramActive;
    /** The manual scram channels that are tripped (sealed in until Reset). One of the two is a half scram. */
    public boolean scramChannelA, scramChannelB;
    /** The annunciator windows as the controller keeps them: which are in and which of those are acknowledged ({@link AlarmSequence}). */
    public long alarmState;

    /** Full core display labels, 00..48, one per rod. */
    public int[] rodNotchLabels = new int[0];
    /** What each drive has been told to go to, same units. */
    public int[] rodDemandLabels = new int[0];

    /** Interior floor dimensions; sparse drive coordinates follow in the packet. */
    public int rodsPerX;
    public int rodsPerZ;
    public int[] rodLatticeIndices = new int[0];

    /** Null until the first map arrives. */
    public CoreMapSnapshot map;
    public ReactorConfigurationInfo configuration=ReactorConfigurationInfo.EMPTY;
    /** The cavity seal survey and the water over the flange. */
    public CavityInfo cavity=CavityInfo.EMPTY;
    /** The steam dryer (bit 0) and separator assembly (bit 1) out of the vessel, and what the INFO tab says about them. */
    public int internalsOut;
    public net.minecraft.network.chat.Component internalsSummary=net.minecraft.network.chat.Component.empty();
    /** Pressure-boundary breaks and recent seals, one line each, with 2 for an open break and 1 for an isolated one. */
    public List<Component> boundaryLines = List.of();
    public int[] boundaryLineStates = new int[0];
    public static final int MAX_BOUNDARY_LINES = 8;
    /** Coolant chemistry (the reactor water cleanup system): conductivity uS/cm, crud g, its activity Bq and gamma W, wear 0..1, cleanup heat MW and blowdown kg/s. */
    public double conductivity, crudG, crudBq, crudGammaW, structuralWear, claddingWear, cleanupHeatMW, cleanupBlowdown;
    /**
     * Poisons: xenon and samarium worth in dk/k (negative), the highest cell xenon over the core average, and samarium as a fraction of
     * its power-equilibrium inventory (1.0 is the equilibrium worth; above it is the post-shutdown rise).
     */
    public double xenonWorthDkK, xenonCellPeaking = 1.0, samariumWorthDkK, samariumFraction;

    // -----------------------------------------------------------------

    /** Client constructor. */
    public ReactorPanelMenu(int containerId, Inventory inventory, RegistryFriendlyByteBuf extra) {
        this(containerId, inventory, extra.readBlockPos());
    }

    public ReactorPanelMenu(int containerId, Inventory inventory, BlockPos pos) {
        super(BwrMenus.REACTOR_PANEL.get(), containerId, inventory, pos,
                BwrBlocks.REACTOR_CONTROLLER.get());
    }

    public static void open(ServerPlayer player, ReactorControllerBlockEntity be) {
        player.openMenu(new SimpleMenuProvider(
                        (id, inventory, who) -> new ReactorPanelMenu(id, inventory, be.getBlockPos()),
                        Component.translatable("menu.bwr.reactor_panel")),
                be.getBlockPos());
    }

    private ReactorControllerBlockEntity controller() {
        return blockEntity(ReactorControllerBlockEntity.class);
    }

    // -----------------------------------------------------------------
    // Snapshot
    // -----------------------------------------------------------------

    @Override
    protected void writeSnapshot(FriendlyByteBuf buf) {
        ReactorControllerBlockEntity be = controller();
        boolean isFormed = be != null && be.isFormed();
        boolean withMap = isFormed && (syncCount++ % MAP_EVERY_N_SYNCS == 0);

        buf.writeBoolean(isFormed);
        buf.writeByte(be == null ? VesselState.SHUTDOWN.ordinal() : be.vesselState().ordinal());
        buf.writeBoolean(be != null && be.manualScramChannelTripped(ReactorControllerBlockEntity.SCRAM_CHANNEL_A));
        buf.writeBoolean(be != null && be.manualScramChannelTripped(ReactorControllerBlockEntity.SCRAM_CHANNEL_B));

        if (!isFormed) {
            List<Component> lines = be == null ? List.of(BwrText.tr("status.bwr.reactor_panel_menu.no_reactor_controller_here", "No reactor controller here.")) : be.statusComponents();
            buf.writeVarInt(Math.min(lines.size(), 12));
            for (int i = 0; i < Math.min(lines.size(), 12); i++) {
                buf.writeUtf(Component.Serializer.toJson(lines.get(i), level().registryAccess()), 8192);
            }
            return;
        }

        ReactorCore core = be.core();
        ControlRodDriveNetwork rods = be.rods();

        buf.writeDouble(core.getTotalPowerFractionOfRated());
        buf.writeDouble(core.getThermalPowerMW());
        buf.writeDouble(core.getDecayHeatFraction());
        buf.writeDouble(core.getPressurePsig());
        buf.writeDouble(core.getPressureRateOfChangePsiPerSecond());
        buf.writeDouble(core.getIndicatedLevelIn());
        buf.writeDouble(core.getCoreFlowFraction());
        buf.writeDouble(core.getCoreFlowKgPerS());
        buf.writeDouble(core.getSteamGenerationKgPerS());
        buf.writeDouble(core.getFeedwaterFlowKgPerS());
        buf.writeDouble(core.getReactivityDollars());
        buf.writeDouble(core.getReactivityDkOverK());
        // Indicated period from the instruments, one channel of each range.
        // Never core.getTruePeriodSeconds(): see the class comment. Two
        // channels rather than one because the whole point is that they can
        // disagree, and choosing between them is the player's call.
        buf.writeDouble(core.getSourceRangePeriodSeconds(0));
        buf.writeDouble(core.getIntermediateRangePeriodSeconds(0));
        buf.writeDouble(core.getBetaEffective());
        buf.writeDouble(core.getFuelTemperatureC());
        buf.writeDouble(core.getCladTemperatureC());
        buf.writeDouble(core.getPeakCladTemperatureC());
        buf.writeDouble(core.getCoolantTemperatureC());
        buf.writeDouble(core.getVoidFraction());
        buf.writeDouble(core.getExitVoidFraction());
        buf.writeDouble(core.getXenonFractionOfRatedEquilibrium());
        buf.writeDouble(core.getAverageBurnupMwdPerTonne());
        buf.writeDouble(core.getAggregateKInfinity());
        buf.writeDouble(core.getOxidationFraction());
        buf.writeDouble(core.getHydrogenGeneratedKg());
        buf.writeDouble(core.getUncoveredFuelFraction());
        buf.writeDouble(be.sprayRingCompleteness());
        buf.writeDouble(core.getAveragePowerRangePercent(0));
        buf.writeDouble(core.getSourceRangeCountsPerSecond(0));

        buf.writeVarInt(core.getChargedAccumulatorCount());
        buf.writeVarInt(core.getControlRodCount());
        buf.writeVarInt(rods == null ? 0 : rods.getScrammableRodCount());
        buf.writeVarInt(rods == null ? 0 : rods.getOperableDriveCount());
        buf.writeVarInt(rods == null ? 0 : rods.getPoweredDriveCount());
        buf.writeVarInt(rods == null ? 0 : rods.getWaterSuppliedDriveCount());
        buf.writeVarInt(core.getCoreLoading().loadedAssemblyCount());
        buf.writeVarInt(be.assemblyCount());
        buf.writeVarInt(be.pumpCount());
        buf.writeBoolean(core.isScramActive());
        // the windows see the same readings this snapshot carries, so a window never arrives lit and unknown to the sequence
        be.stepAlarmWindows();
        buf.writeLong(be.alarmWindowState());

        int n = core.getControlRodCount();
        buf.writeVarInt(n);
        // Actual floor geometry, including gaps and legacy drive spacing.
        ReactorStructure structure = be.structure();
        buf.writeVarInt(structure == null ? 0
                : (structure.interiorMax().getX() - structure.interiorMin().getX() + 1));
        buf.writeVarInt(structure == null ? 0
                : (structure.interiorMax().getZ() - structure.interiorMin().getZ() + 1));
        for (int r = 0; r < n; r++) {
            var position = structure.crdPositions().get(r);
            int width = structure.interiorMax().getX()-structure.interiorMin().getX()+1;
            buf.writeVarInt((position.getZ()-structure.interiorMin().getZ())*width
                    + position.getX()-structure.interiorMin().getX());
            buf.writeByte(core.getRodNotchLabel(r));
            buf.writeByte(rods == null ? core.getRodNotchLabel(r) : rods.getCommandedNotchLabel(r));
        }

        buf.writeBoolean(withMap);
        if (withMap) {
            CoreMapSnapshot.write(buf, core, be.corePositions());
        }
        ReactorConfigurationInfo.capture(be).write(buf);
        CavityInfo.capture(be).write(buf, level().registryAccess());
        buf.writeVarInt(be.isFormed()?be.internalsOutMask():0);
        buf.writeUtf(net.minecraft.network.chat.Component.Serializer.toJson(be.isFormed()?be.internalsSummary():net.minecraft.network.chat.Component.empty(),level().registryAccess()));
        var breaks = be.boundaryEffects().breaks();
        var lines = dev.bwr.mod.damage.BoundaryDamageReadout.breakComponents(be.boundaryEffects(), level().getGameTime());
        int count = Math.min(lines.size(), MAX_BOUNDARY_LINES);
        buf.writeVarInt(count);
        for (int i = 0; i < count; i++) {
            buf.writeUtf(Component.Serializer.toJson(lines.get(i), level().registryAccess()), 8192);
            buf.writeByte(i < breaks.size() ? (breaks.get(i).open() ? 2 : 1) : 0);
        }
        var chemistry = core.getChemistry();
        buf.writeDouble(core.getConductivityUsPerCm());
        buf.writeDouble(chemistry.getCrudG());
        buf.writeDouble(chemistry.getActivityBq());
        buf.writeDouble(chemistry.crudGammaWatts());
        buf.writeDouble(chemistry.getStructuralWear());
        buf.writeDouble(chemistry.getCladdingWear());
        buf.writeDouble(core.getCleanupHeatLossMW());
        buf.writeDouble(core.getCleanupBlowdownKgPerS());
        buf.writeDouble(core.getReactivityBalance().getXenonDkOverK());
        buf.writeDouble(core.getPoisons().xenonPeakingFactor());
        buf.writeDouble(core.getReactivityBalance().getSamariumDkOverK());
        buf.writeDouble(core.getPoisons().samariumFractionOfEquilibrium());
    }

    @Override
    protected void readSnapshot(FriendlyByteBuf buf) {
        formed = buf.readBoolean();
        vesselState = VesselState.values()[buf.readByte() % VesselState.values().length];
        scramChannelA = buf.readBoolean();
        scramChannelB = buf.readBoolean();

        if (!formed) {
            int lines = buf.readVarInt();
            List<Component> out = new ArrayList<>(lines);
            for (int i = 0; i < lines; i++) {
                out.add(Component.Serializer.fromJson(buf.readUtf(8192), level().registryAccess()));
            }
            statusLines = out;
            return;
        }
        statusLines = List.of();

        powerFractionOfRated = buf.readDouble();
        thermalMW = buf.readDouble();
        decayHeatFraction = buf.readDouble();
        pressurePsig = buf.readDouble();
        pressureRatePsiPerS = buf.readDouble();
        indicatedLevelIn = buf.readDouble();
        coreFlowFraction = buf.readDouble();
        coreFlowKgPerS = buf.readDouble();
        steamKgPerS = buf.readDouble();
        feedwaterKgPerS = buf.readDouble();
        reactivityDollars = buf.readDouble();
        reactivityDkOverK = buf.readDouble();
        srmPeriodSeconds = buf.readDouble();
        irmPeriodSeconds = buf.readDouble();
        betaEffective = buf.readDouble();
        fuelTemperatureC = buf.readDouble();
        cladTemperatureC = buf.readDouble();
        peakCladTemperatureC = buf.readDouble();
        coolantTemperatureC = buf.readDouble();
        voidFraction = buf.readDouble();
        exitVoidFraction = buf.readDouble();
        xenonFraction = buf.readDouble();
        averageBurnup = buf.readDouble();
        aggregateKInf = buf.readDouble();
        oxidationFraction = buf.readDouble();
        hydrogenKg = buf.readDouble();
        uncoveredFuelFraction = buf.readDouble();
        sprayRingCompleteness = buf.readDouble();
        aprmPercent = buf.readDouble();
        srmCountsPerSecond = buf.readDouble();

        chargedAccumulators = buf.readVarInt();
        rodCount = buf.readVarInt();
        scrammableRods = buf.readVarInt();
        operableDrives = buf.readVarInt();
        poweredDrives = buf.readVarInt();
        waterSuppliedDrives = buf.readVarInt();
        loadedAssemblies = buf.readVarInt();
        assemblyCount = buf.readVarInt();
        pumpCount = buf.readVarInt();
        scramActive = buf.readBoolean();
        alarmState = buf.readLong();

        int n = buf.readVarInt();
        rodsPerX = buf.readVarInt();
        rodsPerZ = buf.readVarInt();
        rodLatticeIndices = new int[n];
        rodNotchLabels = new int[n];
        rodDemandLabels = new int[n];
        for (int r = 0; r < n; r++) {
            rodLatticeIndices[r] = buf.readVarInt();
            rodNotchLabels[r] = buf.readByte();
            rodDemandLabels[r] = buf.readByte();
        }

        if (buf.readBoolean()) {
            map = CoreMapSnapshot.read(buf);
        }
        configuration=ReactorConfigurationInfo.read(buf);
        cavity=CavityInfo.read(buf, level().registryAccess());
        internalsOut=buf.readVarInt();
        var summary=net.minecraft.network.chat.Component.Serializer.fromJson(buf.readUtf(),level().registryAccess());
        internalsSummary=summary==null?net.minecraft.network.chat.Component.empty():summary;
        int count = Math.min(buf.readVarInt(), MAX_BOUNDARY_LINES);
        List<Component> lines = new ArrayList<>(count);
        int[] states = new int[count];
        for (int i = 0; i < count; i++) {
            lines.add(Component.Serializer.fromJson(buf.readUtf(8192), level().registryAccess()));
            states[i] = buf.readByte();
        }
        boundaryLines = lines;
        boundaryLineStates = states;
        conductivity = buf.readDouble();
        crudG = buf.readDouble();
        crudBq = buf.readDouble();
        crudGammaW = buf.readDouble();
        structuralWear = buf.readDouble();
        claddingWear = buf.readDouble();
        cleanupHeatMW = buf.readDouble();
        cleanupBlowdown = buf.readDouble();
        xenonWorthDkK = buf.readDouble();
        xenonCellPeaking = buf.readDouble();
        samariumWorthDkK = buf.readDouble();
        samariumFraction = buf.readDouble();
    }

    // -----------------------------------------------------------------
    // Commands
    // -----------------------------------------------------------------

    @Override
    public void handleCommand(ServerPlayer sender, int command, int a, int b) {
        ReactorControllerBlockEntity be = controller();
        if (be == null) {
            return;
        }

        switch (command) {
            case CMD_SCRAM -> {
                // Unconditional. Nothing is checked; that is the whole point.
                if (be.rods() != null) {
                    be.rods().scram();
                } else if (be.core() != null) {
                    be.core().scram();
                }
            }
            // The reset also clears the two manual scram channels (the reset of the scram signal itself is what it was).
            case CMD_RESET_SCRAM -> be.resetScram();
            case CMD_SCRAM_CHANNEL -> be.tripManualScramChannel(a);
            case CMD_ACKNOWLEDGE_ALARMS -> be.acknowledgeAlarmWindows();
            case CMD_SET_VESSEL_STATE -> {
                VesselState[] states = VesselState.values();
                if (a >= 0 && a < states.length) {
                    // The head does not come off with a button unless the server says so (instantHeadRemoval): the button explains the procedure.
                    Component refusal = dev.bwr.mod.config.GameplayConfig.instantHeadRemoval() ? be.setVesselStateMessage(states[a])
                            : headProcedure(states[a].canHoldPressure());
                    if (refusal != null) {
                        refuse(sender, refusal);
                    }
                }
            }
            case CMD_OPEN_REFUELLING -> {
                Component blocked = be.refuellingBlockedMessage();
                if (blocked != null) {
                    refuse(sender, BwrText.tr("status.bwr.reactor_panel_menu.refuelling_is_not_possible", "Refuelling is not possible: %s." , blocked));
                    return;
                }
                RefuellingMenu.open(sender, be);
                return;
            }
            case CMD_ROD_NOTCH -> commandRods(be, a, b, false);
            case CMD_ROD_STEP -> commandRods(be, a, b, true);
            default -> {
                return;
            }
        }
        markSnapshotDirty();
    }

    /** What the head button says when the head is not moved by a button: the real procedure. */
    public static Component headProcedure(boolean seating) {
        return seating
                ? BwrText.tr("status.bwr.reactor_panel_menu.head_procedure_on",
                "The head is not set on with a button. Lift it from its head stand with the reactor building crane, then bring the closure studs to load with a Stud Tensioner. (The server option instantHeadRemoval brings this button back.)")
                : BwrText.tr("status.bwr.reactor_panel_menu.head_procedure_off",
                "The head does not come off with a button. Depressurise to 25 psig or less, detension the closure studs with a Stud Tensioner beside the reactor, then lift the head onto a Head Stand with the reactor building crane. (The server option instantHeadRemoval brings this button back.)");
    }

    /**
     * Move rods. A rod index of -1 means every rod, which is a convenience for
     * the player's fingers and not a bank: the drives remain individual and each
     * one still has to find its own way there on its own accumulator.
     *
     * <p><b>Both arguments arrive off the wire and neither is trusted.</b> The
     * index is range-checked against the rod count; the step count is clamped to
     * plus or minus a full stroke before it goes anywhere near the drive
     * network. That clamp is not cosmetic: {@code withdraw} adds before it
     * clamps, so a client sending {@code Integer.MAX_VALUE} used to overflow the
     * sum to a large negative notch index, which {@code Math.min(target, 24)}
     * then happily kept and stored. The next tick fed it to
     * {@code ReactorCore.setRodNotchDemand} inside the block entity ticker,
     * which throws for a negative index, and a throw there is a
     * ReportedException — the server goes down. Clamping first is one line and
     * makes the overflow unreachable; the drive network clamps defensively too,
     * so neither layer is the only thing standing between a hostile packet and
     * a crash.
     */
    private void commandRods(ReactorControllerBlockEntity be, int rodIndex, int value,
                             boolean relative) {
        ControlRodDriveNetwork rods = be.rods();
        if (rods == null) {
            return;
        }
        int count = rods.getControlRodCount();
        int from = rodIndex < 0 ? 0 : rodIndex;
        int to = rodIndex < 0 ? count - 1 : rodIndex;
        if (from < 0 || to >= count) {
            return;
        }
        // A full stroke is 24 notches, so anything beyond that is already
        // saturated. Clamping to the symmetric range also keeps the negation
        // below safe: -Integer.MIN_VALUE is Integer.MIN_VALUE, and negating a
        // clamped value cannot overflow.
        int step = Math.max(-RodWorth.NOTCH_INDEX_FULLY_WITHDRAWN,
                Math.min(RodWorth.NOTCH_INDEX_FULLY_WITHDRAWN, value));
        for (int r = from; r <= to; r++) {
            if (relative) {
                if (step >= 0) {
                    rods.withdraw(r, step);
                } else {
                    rods.insert(r, -step);
                }
            } else {
                int label = Math.max(0, Math.min(48, value));
                rods.setNotchLabelDemand(r, label - (label % 2));
            }
        }
    }
}
