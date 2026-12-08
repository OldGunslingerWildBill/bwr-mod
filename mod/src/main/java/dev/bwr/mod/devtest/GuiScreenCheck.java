package dev.bwr.mod.devtest;

import com.mojang.logging.LogUtils;
import dev.bwr.core.turbine.CoolingWaterUnit.Design;
import dev.bwr.mod.BwrMod;
import dev.bwr.mod.fuel.FuelItemRoute;
import dev.bwr.mod.gui.*;
import dev.bwr.mod.gui.client.*;
import dev.bwr.mod.gui.client.style.BwrButton;
import dev.bwr.mod.gui.client.style.BwrEditBox;
import dev.bwr.mod.gui.client.style.BwrTab;
import dev.bwr.mod.gui.client.style.Ui;
import dev.bwr.mod.guide.GuideBook;
import dev.bwr.mod.guide.client.GuideClient;
import dev.bwr.mod.guide.client.GuideProgress;
import dev.bwr.mod.guide.client.GuideScreen;
import dev.bwr.mod.reactor.VesselState;
import dev.bwr.mod.registry.BwrItems;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.narration.NarrationThunk;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Opens every machine screen of the mod with fabricated client-side menu data (no machine, no server round trip: the
 * layout of a screen is a function of the menu's public fields), at GUI scale 2, 3 and 4 in a 1920 x 1080 window, saves a
 * shot of each and checks that nothing a screen puts on the screen lies outside it.
 *
 * <p>Run it with {@code :mod:runTurbineModelCheck -PbwrGuiScreenCheck}. {@code -Dbwr.guiCheckLenient=true} (Gradle:
 * {@code -PbwrGuiCheckLenient}) only logs the violations instead of failing, which is how the audit of the old
 * screens was taken. The pictures land in {@code gui-check/scaleN/} of the run directory.
 *
 * <p>Besides the two real scales the screens are also laid out once at 320 x 240 and 427 x 240, the smallest GUI
 * size the game ever gives a screen (it picks the largest scale that leaves at least 320 x 240), by resizing the
 * screen directly; that run is checked, not photographed.
 *
 * <p>What is asserted, per screen and size:
 * <ul>
 *   <li>no visible widget, panel or slot lies outside the window, no widget outside its panel, no two widgets overlap
 *       and no widget covers a slot;</li>
 *   <li>every string the style draws lies inside the panel (horizontally always, vertically unless it is scrolled
 *       content, which is clipped by design) - text is cut with an ellipsis and a tooltip, never left to run over;</li>
 *   <li>(once per screen) every enabled control can be reached with Tab, has a tooltip and a narration title, and a
 *       focused tab is activated by Space.</li>
 * </ul>
 */
@EventBusSubscriber(modid = BwrMod.MOD_ID, value = Dist.CLIENT)
public final class GuiScreenCheck {
    private static final org.slf4j.Logger LOG = LogUtils.getLogger();
    private static final int[] SCALES = {2, 3, 4};
    private static final int[][] SMALL = {{320, 240}, {427, 240}};

    /** One screen in one state. {@code setup} may click a tab or move the mouse once the screen is open. */
    private record Scenario(String name, Function<Inventory, Screen> make, Consumer<Screen> setup, Consumer<Screen> late, boolean interactive) {
        Scenario(String name, Function<Inventory, Screen> make) {
            this(name, make, s -> {
            }, s -> {
            }, false);
        }

        Scenario(String name, Function<Inventory, Screen> make, Consumer<Screen> setup) {
            this(name, make, setup, s -> {
            }, false);
        }
    }

    /** Screens also photographed at the smallest GUI sizes (laid out for 320 x 240 or 427 x 240, drawn at scale 2 in the corner). */
    private static final Set<String> FLOOR_PICTURES = Set.of("reactor-flux", "reactor-info", "reactor-info-steam", "pump-rhr", "terry", "condenser", "power-hp", "power-generator-aux-alarms", "refuelling-burnup", "fabricator", "fabricator-mox", "reprocessor", "pool-spray", "guide-contents", "guide-page-long", "guide-page-icons", "guide-page-image-last", "guide-page-book-end", "fabrication-desk-gauges", "fabrication-desk-panels");

    private static boolean started, built, finished;
    private static int age, joined, stage, scaleIndex, wait;
    private static boolean opened;
    private static boolean resized;
    /** Where the pointer is for the pictures, in GUI coordinates: off the screen unless a scenario puts it on a control. */
    private static int pointerX = -1000, pointerY = -1000;
    private static List<Scenario> scenarios;
    private static final List<String> violations = new ArrayList<>();
    /** Where each machine panel is in its picture ("scaleN/NN-name.png left top width height", in picture pixels). */
    private static final List<String> panels = new ArrayList<>();
    private static Path directory;

    private GuiScreenCheck() {
    }

    /** Draws the open screen with the fake pointer, so a picture never shows whatever the real pointer happens to hover. */
    @SubscribeEvent
    public static void render(ScreenEvent.Render.Pre event) {
        if (Boolean.getBoolean("bwr.guiScreenCheck") && built && event.getScreen() == Minecraft.getInstance().screen) {
            event.setCanceled(true);
            event.getScreen().renderWithTooltip(event.getGuiGraphics(), pointerX, pointerY, event.getPartialTick());
        }
    }

    // -----------------------------------------------------------------
    // Fabricated data
    // -----------------------------------------------------------------

    private static final BlockPos P = BlockPos.ZERO;

    /** The crane's pendant in a phase: head on or off, a load on the hook, the halt message when halted. */
    private static CraneMenu crane(String phase, boolean halted, boolean headOff, int internalsOut) {
        var m = new CraneMenu(99, Minecraft.getInstance().player.getInventory(), P);
        m.present = true;
        m.ready = true;
        m.reactorFound = true;
        m.phase = phase;
        m.busy = !phase.equals("IDLE") && !halted;
        m.halted = halted;
        m.progress = 0.42;
        m.secondsLeft = 37;
        m.queued = halted ? 0 : 1;
        m.headOff = headOff;
        m.studTotal = 74;
        m.studsOff = headOff ? 74 : 0;
        m.headWhere = headOff ? "on the hook" : "";
        m.carried = m.busy && headOff ? "the vessel head" : halted ? "the steam dryer" : "";
        m.internalsOut = internalsOut;
        m.hookHeightM = m.busy ? -3.4 : 0.0;
        m.spanBlocks = 23;
        m.runwayBlocks = 26;
        m.railY = 214;
        m.message = halted ? "Stopped: the load cannot be set down at the equipment pad at 206,201,205 (occupied, or the reactor is no longer ready). It stays on the hook." : "";
        m.move = m.busy ? "the head's seat on the vessel flange to the head stand at 202,208,191" : "";
        return m;
    }

    /** The stud tensioner's screen: idle or working a pass, with or without a reactor flange in reach. */
    private static StudTensionerMenu tensioner(int mode, boolean reactor) {
        var m = new StudTensionerMenu(99, Minecraft.getInstance().player.getInventory(), P);
        m.present = true;
        m.reactorFound = reactor;
        m.studTotal = reactor ? 74 : 0;
        m.studsOff = reactor && mode == 1 ? 31 : 0;
        m.mode = mode;
        m.studProgress = 0.37;
        m.energyFe = 14_500;
        m.capacityFe = 24_000;
        m.secondsLeft = reactor ? 43 * 4 : 0;
        m.feLeft = 43L * 3000;
        m.psig = 3.0;
        return m;
    }

    /** The new fuel elevator on a formed pool: idle, lowering, refused for low water, or with a hot assembly at the hatch. */
    private static dev.bwr.mod.gui.NewFuelElevatorMenu elevator(String state, boolean lowWater, boolean landing, int free) {
        var m = new dev.bwr.mod.gui.NewFuelElevatorMenu(99, Minecraft.getInstance().player.getInventory(), P);
        m.present = true;
        m.linked = true;
        m.state = state;
        m.leg = state.equals("lowering") ? "slide" : state.equals("raising") ? "ascend" : "";
        m.progress = state.equals("idle") ? 0.0 : 0.46;
        m.secondsLeft = state.equals("idle") ? 0.0 : 11.0;
        m.queued = state.equals("idle") ? 0 : 3;
        m.landing = landing;
        m.landingKw = landing ? 52.0 : 0.0;
        m.freeCells = free;
        m.cells = 40;
        m.levelM = lowWater ? 6.0 : 7.0;
        m.waterOverM = m.levelM - 5.0;
        m.minCoverM = 1.5;
        m.coolestKw = 22.8;
        m.lastRefusal = lowWater ? "The water is too low: 1.0 m of water over an assembly at the transfer height, 1.5 m needed (the pool level is 6.00 m, the racks are 4 m tall)." : "";
        return m;
    }

    /** A dry storage cask: air cooled at its design load, with a blocked vent row, open in the pool, or empty. */
    private static dev.bwr.mod.gui.CaskMenu cask(String kind) {
        var m = new dev.bwr.mod.gui.CaskMenu(99, Minecraft.getInstance().player.getInventory(), P);
        m.present = true;
        switch (kind) {
            case "normal" -> {
                m.assemblies = 68; m.sealed = true; m.heatKw = 36.9; m.claddingC = 350; m.shellC = 189; m.surfaceC = 70;
                m.airInC = 25; m.airOutC = 94; m.airKgPerS = 0.5; m.secondsToLimit = Double.POSITIVE_INFINITY;
            }
            case "blocked" -> {
                m.assemblies = 68; m.sealed = true; m.heatKw = 36.9; m.claddingC = 391; m.shellC = 240; m.surfaceC = 90;
                m.airInC = 25; m.airOutC = 25; m.airKgPerS = 0.0; m.inletsOpen = 0; m.secondsToLimit = 3 * 3600.0;
                m.lastMessage = "";
            }
            case "pool" -> {
                m.assemblies = 31; m.sealed = false; m.inWater = true; m.heatKw = 17.2; m.claddingC = 61; m.shellC = 41; m.surfaceC = 38;
                m.airInC = 33; m.airOutC = 33; m.waterCoverM = 3.2; m.secondsToLimit = Double.POSITIVE_INFINITY;
            }
            default -> {
                m.assemblies = 0; m.sealed = false; m.heatKw = 0; m.claddingC = 25; m.shellC = 25; m.surfaceC = 25;
                m.secondsToLimit = Double.POSITIVE_INFINITY;
                m.lastMessage = "There is no fuel in the canister: nothing to seal.";
            }
        }
        return m;
    }

    /** A formed pool of {@code racks} racks; {@code uncovered} lowers the water under the fuel and lights the alarms. */
    private static SpentFuelPoolMenu pool(boolean uncovered, int racks) {
        var m = new SpentFuelPoolMenu(99, Minecraft.getInstance().player.getInventory(), P);
        m.present = true;
        m.formed = true;
        m.footprint = 49;
        m.depth = 7;
        m.capacityKg = 343_000;
        m.massKg = uncovered ? 28_000 : 269_500;
        m.levelM = m.massKg / 49_000.0;
        m.temperatureC = uncovered ? 100.0 : 41.3;
        m.highestTopM = 4.0;
        m.waterAboveFuelM = m.levelM - m.highestTopM;
        m.assemblies = Math.min(racks * 4, 4 * racks - 3);
        m.cells = racks * 4;
        m.decayW = 1_480_000;
        m.coveredDecayW = uncovered ? 0 : 1_480_000;
        m.uncoveredDecayW = uncovered ? 1_480_000 : 0;
        m.evaporationKgPerS = uncovered ? 0 : 0.011;
        m.boilKgPerS = uncovered ? 0.58 : 0;
        m.passiveLossW = 61_000;
        m.coolingW = uncovered ? 0 : 1_320_000;
        m.secondsToBoil = uncovered ? 0 : Double.POSITIVE_INFINITY;
        m.secondsToUncover = uncovered ? 0 : Double.POSITIVE_INFINITY;
        m.coolingEnabled = !uncovered;
        m.coolingRunning = !uncovered;
        m.energyFE = uncovered ? 0 : 61_000;
        m.coldKg = 9_300;
        m.hotKg = 640;
        m.coldC = 13;
        m.hotC = 24;
        m.damagedAssemblies = uncovered ? 3 : 0;
        m.burningAssemblies = uncovered ? 1 : 0;
        var list = new ArrayList<SpentFuelPoolMenu.Rack>();
        for (int r = 0; r < racks; r++) {
            int n = r == racks - 1 ? 1 : 4;
            list.add(new SpentFuelPoolMenu.Rack(new BlockPos(141 + r % 7, 211, 146 - (r / 7) % 4), 4.0,
                    n, n * (r < 4 ? 41_000.0 : 12_500.0 - 100.0 * r), uncovered ? 640 + 60 * (r % 3) : 45.0, uncovered ? n : 0, uncovered && r < 2 ? 1 : 0,
                    uncovered && r == 0 ? 1 : 0));
        }
        m.racks = list;
        return m;
    }

    /** The wrench's config screen for an interlock relay with all four channels in use and two inputs wired. */
    private static Screen relayWrench() {
        var owner = new dev.bwr.mod.panel.PanelBlockEntity(P,
                dev.bwr.mod.registry.BwrBlocks.CONTROL_PANEL_VERTICAL.get().defaultBlockState());
        var component = new dev.bwr.mod.panel.component.PanelComponent(1, dev.bwr.mod.panel.component.ComponentTypes.INTERLOCK_RELAY,
                0, 0, dev.bwr.mod.panel.component.Footprint.of(16, 12), "RLY-1");
        ((dev.bwr.mod.panel.component.RelayData) component.data()).logic.channels = 4;
        component.setSource(0, new dev.bwr.mod.panel.wiring.CcSource());
        component.setSource(5, new dev.bwr.mod.panel.wiring.CcSource());
        return new dev.bwr.mod.panel.client.ConfigScreen(owner, component);
    }

    /**
     * The relay's own settings screen ({@code RelaySetupScreen}), which the Panel Wrench opens now: {@code channels} in use,
     * channel 1 wired to a computer and the rest not wired, the reset input wired.
     */
    private static Screen relaySetup(int channels) {
        var owner = new dev.bwr.mod.panel.PanelBlockEntity(P,
                dev.bwr.mod.registry.BwrBlocks.CONTROL_PANEL_VERTICAL.get().defaultBlockState());
        var component = new dev.bwr.mod.panel.component.PanelComponent(1, dev.bwr.mod.panel.component.ComponentTypes.INTERLOCK_RELAY,
                0, 0, dev.bwr.mod.panel.component.Footprint.of(16, 12), "RLY-1");
        var data = (dev.bwr.mod.panel.component.RelayData) component.data();
        data.logic.channels = channels;
        data.logic.required = Math.min(2, channels);
        data.logic.mode[0] = dev.bwr.mod.panel.component.RelayLogic.BELOW;
        data.logic.setpoint[0] = 57.5;
        data.logic.delaySeconds[0] = 5.0;
        if (channels > 1) {
            data.logic.mode[1] = dev.bwr.mod.panel.component.RelayLogic.TRUE;
        }
        component.setSource(0, new dev.bwr.mod.panel.wiring.CcSource());
        component.setSource(4, new dev.bwr.mod.panel.wiring.CcSource());
        return new dev.bwr.mod.panel.client.RelaySetupScreen(owner, component);
    }

    private static Component t(String s) {
        return Component.literal(s);
    }

    private static CoreMapSnapshot map(int lattice, int radius, boolean worn) {
        CoreMapSnapshot m = new CoreMapSnapshot();
        List<Integer> idx = new ArrayList<>();
        int c = lattice / 2;
        for (int r = 0; r < lattice; r++) {
            for (int q = 0; q < lattice; q++) {
                double d = Math.hypot(q - c, r - c);
                if (d <= radius) {
                    idx.add(r * lattice + q);
                }
            }
        }
        int n = idx.size();
        m.latticeWidth = lattice;
        m.coreSlotCount = n;
        m.fuelTypeNames = new String[]{"GE14 10x10", "Compact 8x8"};
        m.latticeIndex = new int[n];
        m.fuelTypeIndex = new int[n];
        m.burnupMwdPerTonne = new double[n];
        m.enrichmentWeightFraction = new double[n];
        m.kInf = new double[n];
        m.relativeFlux = new double[n];
        m.insertProgress = new double[n];
        for (int i = 0; i < n; i++) {
            int v = idx.get(i);
            m.latticeIndex[i] = v;
            double d = Math.hypot(v % lattice - c, v / lattice - c) / radius;
            boolean empty = worn && i % 11 == 3;
            m.fuelTypeIndex[i] = empty ? -1 : (i % 7 == 0 ? 1 : 0);
            m.burnupMwdPerTonne[i] = worn ? 42000 * (1 - d * 0.8) : 0;
            m.enrichmentWeightFraction[i] = 0.035 + (i % 5) * 0.002;
            m.kInf[i] = 1.28 - 0.30 * (worn ? 1 - d : 0.2);
            m.relativeFlux[i] = Math.max(0.05, 1.0 - 0.7 * d * d);
        }
        m.peakWeight = 0.011;
        m.coreThermalMW = 3300;
        return m;
    }

    /**
     * The alarm windows of a fabricated menu. There is no machine to keep their sequence, so they are shown acknowledged
     * (steady), as every picture before the sequence existed; a scenario named "...-unacknowledged" shows them as new alarms
     * in the lit half of their flash, and "...-unacknowledged-dark" in the dark half.
     */
    private static void alarmSequence(Screen screen, String name) {
        boolean fresh = name.contains("-unacknowledged");
        boolean ring = name.contains("-ringback");
        Ui.flashOverride = !name.endsWith("-dark");
        long state = ring ? ringingBack() : fresh ? 0L : AlarmSequence.ALL_ACKNOWLEDGED;
        if (screen instanceof AbstractContainerScreen<?> s) {
            if (s.getMenu() instanceof ReactorPanelMenu m) {
                m.alarmState = state;
            } else if (s.getMenu() instanceof PowerModuleMenu m) {
                m.alarmState = state;
            }
        }
    }

    /** Every window ringing back in red: each was in at alarm and its condition has cleared (a scenario named "...-ringback" shows them on a healthy plant, in the lit half of the slow flash; "...-ringback-dark" in the dark half). */
    private static long ringingBack() {
        int[] in = new int[AlarmSequence.MAX_WINDOWS];
        java.util.Arrays.fill(in, AlarmSequence.ALARM);
        return AlarmSequence.step(AlarmSequence.step(0L, in), new int[0]);
    }

    private static void reactorLive(ReactorPanelMenu m, boolean alarms) {
        m.formed = true;
        m.vesselState = VesselState.SHUTDOWN;
        m.powerFractionOfRated = alarms ? 1.12 : 0.874;
        m.thermalMW = alarms ? 3714.2 : 2905.3;
        m.decayHeatFraction = 0.0231;
        m.pressurePsig = alarms ? 1301 : 1008;
        m.pressureRatePsiPerS = alarms ? 4.8 : 0.1;
        m.indicatedLevelIn = alarms ? -12.4 : 33.2;
        m.coreFlowFraction = 0.82;
        m.coreFlowKgPerS = 11210;
        m.steamKgPerS = 1612;
        m.feedwaterKgPerS = 1604;
        m.reactivityDollars = alarms ? 1.04 : 0.002;
        m.srmPeriodSeconds = Double.POSITIVE_INFINITY;
        m.irmPeriodSeconds = alarms ? -38.2 : 94.7;
        m.betaEffective = 0.00552;
        m.fuelTemperatureC = 702;
        m.peakCladTemperatureC = alarms ? 1214 : 318;
        m.coolantTemperatureC = 286;
        m.voidFraction = 0.412;
        m.xenonFraction = 0.12;
        m.xenonWorthDkK = -0.0034;
        m.xenonCellPeaking = 1.31;
        m.samariumWorthDkK = -0.0068;
        m.samariumFraction = 0.97;
        m.averageBurnup = 21500;
        m.aggregateKInf = 1.1032;
        m.oxidationFraction = alarms ? 0.03 : 0;
        m.hydrogenKg = alarms ? 4.4 : 0;
        m.uncoveredFuelFraction = alarms ? 0.08 : 0;
        m.sprayRingCompleteness = 1;
        m.aprmPercent = alarms ? 112 : 87.4;
        m.srmCountsPerSecond = 3.4e4;
        m.chargedAccumulators = alarms ? 118 : 137;
        m.rodCount = 137;
        m.poweredDrives = 137;
        m.waterSuppliedDrives = 137;
        m.loadedAssemblies = 764;
        m.assemblyCount = 764;
        m.pumpCount = 4;
        m.scramActive = alarms;
        m.scramChannelA = alarms;
        m.scramChannelB = alarms;
        m.map = map(31, 14, true);
        int rods = 45;
        m.rodNotchLabels = new int[rods];
        m.rodDemandLabels = new int[rods];
        m.rodLatticeIndices = new int[rods];
        m.rodsPerX = 9;
        m.rodsPerZ = 5;
        for (int i = 0; i < rods; i++) {
            m.rodNotchLabels[i] = (i * 5) % 49;
            m.rodDemandLabels[i] = i % 9 == 0 ? 48 : m.rodNotchLabels[i];
            m.rodLatticeIndices[i] = i;
        }
        m.configuration = new ReactorConfigurationInfo(3293, 3300, 1612, 0.85, 12100, 51.7, 20, 0, 4, 0, 14000, 20, 4, 14000);
    }

    private static PumpControlMenu pump(Inventory inv, boolean computer, String variant) {
        PumpControlMenu m = new PumpControlMenu(99, inv, P, P);
        m.present = true;
        m.running = true;
        m.control = computer ? 2 : 0;
        m.target = 0.65;
        m.actual = 0.612;
        m.flow = 1480.3;
        m.pressure = 412.7;
        m.temperature = 38.4;
        m.energy = 8_400_000;
        m.capacity = 10_000_000;
        m.buffer = 1450;
        m.drive = "Electric motor";
        m.connection = "Suction piped, discharge connected to the reactor";
        switch (variant) {
            case "rhr" -> {
                m.eccs = true;
                m.rhr = true;
                m.poolSuction = true;
                m.shutdownCooling = true;
            }
            case "slc" -> {
                m.eccs = true;
                m.slc = true;
            }
            case "recirc" -> {
                m.recirculation = true;
                m.drive = "Electric recirculation";
                m.connection = "Recirculation loop connected";
                m.pressure = 1008;
                m.temperature = 286;
            }
            case "feed" -> {
                m.drive = "Steam turbine";
                m.turbine = true;
            }
            default -> m.eccs = true;
        }
        return m;
    }

    private static TerryTurbineMenu terry(Inventory inv, boolean computer) {
        TerryTurbineMenu m = new TerryTurbineMenu(99, inv, P, P);
        m.present = true;
        m.running = true;
        m.eccs = true;
        m.turbine = true;
        m.control = computer ? 2 : 0;
        m.target = 0.65;
        m.actual = 0.64;
        m.flow = 38.4;
        m.pressure = 1088.2;
        m.temperature = 31.0;
        m.steamFlow = 5.82;
        m.inletPressure = 1008.4;
        m.exhaustPressure = 18.6;
        m.portLocations[0] = "north  -1203, 64, 4417";
        m.portLocations[1] = "south  -1203, 64, 4423";
        m.portLocations[2] = "east  -1199, 62, 4420";
        m.portLocations[3] = "west  -1207, 62, 4420";
        m.portReady[0] = true;
        m.portReady[1] = true;
        m.portReady[2] = false;
        m.portReady[3] = true;
        return m;
    }

    private static List<Scenario> build() {
        List<Scenario> s = new ArrayList<>();
        s.add(new Scenario("reactor-flux", i -> {
            var m = new ReactorPanelMenu(99, i, P);
            reactorLive(m, false);
            return new ReactorPanelScreen(m, i, t("Reactor Control Panel"));
        }));
        s.add(new Scenario("reactor-rods", i -> {
            var m = new ReactorPanelMenu(99, i, P);
            reactorLive(m, true);
            m.vesselState = VesselState.REFUELING;
            return new ReactorPanelScreen(m, i, t("Reactor Control Panel"));
        }, screen -> click(screen, "RODS")));
        s.add(new Scenario("reactor-info", i -> {
            var m = new ReactorPanelMenu(99, i, P);
            reactorLive(m, false);
            return new ReactorPanelScreen(m, i, t("Reactor Control Panel"));
        }, screen -> click(screen, "INFO")));
        s.add(new Scenario("reactor-info-breaks", i -> {
            var m = new ReactorPanelMenu(99, i, P);
            reactorLive(m, false);
            m.boundaryLines = List.of(
                    t("Recirculation loop B discharge: open break at -29999984 190 -29999984"),
                    t("Feedwater line C: break at -29999984 190 -29999984, isolated from the vessel"),
                    t("Main steam line A: open break at the vessel nozzle"),
                    t("Recirculation loop A suction: break sealed"));
            m.boundaryLineStates = new int[]{2, 1, 2, 0};
            return new ReactorPanelScreen(m, i, t("Reactor Control Panel"));
        }, screen -> {
            click(screen, "INFO");
        }, screen -> screen.mouseScrolled(screen.width / 2.0, screen.height / 2.0, 0, -40), true));
        // The "Flooding the well" checklist with failures named (no seal, the feed leaking into the drywell), scrolled into view.
        s.add(new Scenario("reactor-info-flood-checklist", i -> {
            var m = new ReactorPanelMenu(99, i, P);
            reactorLive(m, false);
            var F = dev.bwr.mod.reactor.FloodReadiness.Mark.FAIL.ordinal();
            var OK = dev.bwr.mod.reactor.FloodReadiness.Mark.PASS.ordinal();
            var INFO = dev.bwr.mod.reactor.FloodReadiness.Mark.INFO.ordinal();
            m.cavity = new dev.bwr.mod.gui.CavityInfo(true, false,
                    t("Absent: no row from y 212 down to y 207 (deepest allowed: 5 blocks below the top, a third of H = 16) has a wall within one block all round. Closest row y 212: the west side is 2 blocks from the vessel at x 197, z 204 (13 columns open)."),
                    false, 0, 0, 0, 1500, true, List.of(), List.of(
                    new dev.bwr.mod.gui.CavityInfo.Check(OK, t("Head off the vessel (at 202, 208, 191).")),
                    new dev.bwr.mod.gui.CavityInfo.Check(OK, t("All 74 closure studs detensioned.")),
                    new dev.bwr.mod.gui.CavityInfo.Check(F, t("No cavity seal: the wall must touch the vessel or stand one block off all round, at some row from the flange (y 212) down to y 207. Closest is row y 212: on the west side the wall is 2 blocks from the vessel at x 197, z 204 (13 columns open). The water would run into the drywell.")),
                    new dev.bwr.mod.gui.CavityInfo.Check(F, t("No well without a cavity seal.")),
                    new dev.bwr.mod.gui.CavityInfo.Check(OK, t("Water going in: 1,500 kg/s (feedwater 1,500).")),
                    new dev.bwr.mod.gui.CavityInfo.Check(INFO, t("Fill port at 197, 215, 204: The reactor has no usable well (no cavity seal, or the wall opens below the flange).")),
                    new dev.bwr.mod.gui.CavityInfo.Check(F, t("Water leaving: 1,500 kg/s (into the drywell 1,500 (no usable well)).")),
                    new dev.bwr.mod.gui.CavityInfo.Check(OK, t("Flooded: 0.00 m over the flange, 0 m3 in the well and its annulus; the well's top is 0.00 m over the flange.")),
                    new dev.bwr.mod.gui.CavityInfo.Check(INFO, t("4.24 m of water over the top of the fuel, 0.00 m over the flange."))),
                    List.of(new dev.bwr.mod.gui.CavityInfo.Fill(197, 215, 204, dev.bwr.mod.reactor.CavityFillPortBlockEntity.State.NO_WELL.ordinal(), 0, 0, 0)));
            return new ReactorPanelScreen(m, i, t("Reactor Control Panel"));
        }, screen -> {
            click(screen, "INFO");
        }, screen -> screen.mouseScrolled(screen.width / 2.0, screen.height / 2.0, 0, -12), true));
        s.add(new Scenario("reactor-unformed", i -> {
            var m = new ReactorPanelMenu(99, i, P);
            m.formed = false;
            m.statusLines = new ArrayList<>(List.of(t("Vessel shell incomplete: 3 blocks missing at the upper ring."),
                    t("Fuel pool not found. Place the controller against the vessel."), t("Control rod drives: 0 of 137 connected.")));
            return new ReactorPanelScreen(m, i, t("Reactor Control Panel"));
        }));
        s.add(new Scenario("refuelling-burnup", i -> {
            var m = new RefuellingMenu(99, i, P);
            refuel(m);
            return new RefuellingScreen(m, i, t("Refuelling Floor"));
        }));
        s.add(new Scenario("refuelling-kinf", i -> {
            var m = new RefuellingMenu(99, i, P);
            refuel(m);
            return new RefuellingScreen(m, i, t("Refuelling Floor"));
        }, screen -> click(screen, "K-INF")));
        s.add(new Scenario("refuelling-waiting", i -> {
            var m = new RefuellingMenu(99, i, P);
            m.open = false;
            return new RefuellingScreen(m, i, t("Refuelling Floor"));
        }));
        s.add(new Scenario("refuelling-instant-off", i -> {
            var m = new RefuellingMenu(99, i, P);
            refuel(m);
            m.instant = false;
            return new RefuellingScreen(m, i, t("Refuelling Floor"));
        }));
        s.add(new Scenario("refuelling-bridge-idle", i -> {
            var m = new RefuellingMenu(99, i, P, P);
            refuel(m);
            bridge(m, "IDLE", false, "");
            return new RefuellingScreen(m, i, t("Refuelling Bridge"));
        }));
        s.add(new Scenario("refuelling-bridge-carrying", i -> {
            var m = new RefuellingMenu(99, i, P, P);
            refuel(m);
            bridge(m, "TRANSIT", true, "");
            return new RefuellingScreen(m, i, t("Refuelling Bridge"));
        }, screen -> {
        }, screen -> focusGrid(screen, 4), true));
        s.add(new Scenario("refuelling-bridge-halted", i -> {
            var m = new RefuellingMenu(99, i, P, P);
            refuel(m);
            bridge(m, "HALTED", false, "Hoist limit: lifting would leave only 0.8 m of water over the assembly (minimum 1.5 m). Add water, or override the interlock.");
            m.bridgeOverride = true;
            m.bridgeChute = "CLOSED";
            return new RefuellingScreen(m, i, t("Refuelling Bridge"));
        }));
        s.add(new Scenario("pump-rhr", i -> new PumpControlScreen(pump(i, false, "rhr"), i, t("RHR / LPCI Pump"))));
        s.add(new Scenario("pump-rhr-computer", i -> new PumpControlScreen(pump(i, true, "rhr"), i, t("RHR / LPCI Pump"))));
        s.add(new Scenario("pump-hpcs", i -> new PumpControlScreen(pump(i, false, "eccs"), i, t("HPCS Pump"))));
        s.add(new Scenario("pump-slc", i -> new PumpControlScreen(pump(i, false, "slc"), i, t("SLC Injection Pump"))));
        s.add(new Scenario("pump-recirc", i -> new PumpControlScreen(pump(i, false, "recirc"), i, t("DVSS Recirculation Pump"))));
        s.add(new Scenario("pump-feed", i -> new PumpControlScreen(pump(i, false, "feed"), i, t("Turbine-Driven Reactor Feed Pump"))));
        s.add(new Scenario("pump-absent", i -> {
            var m = new PumpControlMenu(99, i, P, P);
            return new PumpControlScreen(m, i, t("RHR / LPCI Pump"));
        }));
        s.add(new Scenario("terry", i -> new TerryTurbineScreen(terry(i, false), i, t("HPCI Terry Turbine Pump"))));
        s.add(new Scenario("terry-computer", i -> new TerryTurbineScreen(terry(i, true), i, t("HPCI Terry Turbine Pump"))));
        s.add(new Scenario("recirc-legacy", i -> {
            var m = new RecirculationPumpMenu(99, i, P);
            m.present = true;
            m.targetSpeedFraction = 0.8;
            m.actualSpeedFraction = 0.5;
            m.maxAchievableSpeedFraction = 0.5;
            m.powerLimited = true;
            m.attachedToReactor = true;
            m.energyStoredFe = 640000;
            m.energyCapacityFe = 2_000_000;
            return new RecirculationPumpScreen(m, i, t("Recirculation Pump"));
        }));
        s.add(new Scenario("recirc-legacy-computer", i -> {
            var m = new RecirculationPumpMenu(99, i, P);
            m.present = true;
            m.targetSpeedFraction = 0.4;
            m.actualSpeedFraction = 0.4;
            m.maxAchievableSpeedFraction = 1;
            m.computerControlled = true;
            m.energyStoredFe = 1_900_000;
            m.energyCapacityFe = 2_000_000;
            return new RecirculationPumpScreen(m, i, t("Recirculation Pump"));
        }));
        s.add(new Scenario("condenser", i -> {
            var m = new CondenserMenu(99, i, P, P);
            m.present = true;
            m.ready = true;
            m.cold = 640000;
            m.hot = 212000;
            m.condensate = 88000;
            m.steam = 41.2;
            m.steamRate = 1612.4;
            m.coolingRate = 28000;
            m.rejectedMW = 2204.6;
            m.coldC = 18.2;
            m.hotC = 31.9;
            m.condensateC = 38.4;
            m.pressure = 1.62;
            m.vacuum = 27.8;
            return new CondenserScreen(m, i, t("Arabelle-style 1700 MW Condenser"));
        }));
        s.add(new Scenario("condenser-waiting", i -> new CondenserScreen(new CondenserMenu(99, i, P, P), i, t("Arabelle-style 1700 MW Condenser"))));
        s.add(new Scenario("cooling-tower", i -> new CoolingScreen(cooling(i, Design.MECHANICAL), i, t("Mechanical-Draft Cooling Tower"))));
        s.add(new Scenario("cooling-natural", i -> new CoolingScreen(cooling(i, Design.NATURAL), i, t("Natural-Draft Cooling Tower"))));
        s.add(new Scenario("cooling-pump", i -> new CoolingScreen(cooling(i, Design.CIRCULATING), i, t("Circulating Water Pump"))));
        s.add(new Scenario("cooling-intake", i -> new CoolingScreen(cooling(i, Design.INTAKE), i, t("Screened Water Intake"))));
        s.add(new Scenario("tank-assembled", i -> {
            var m = new CondensateTankMenu(99, i, P);
            m.present = true;
            m.assembled = true;
            m.ready = true;
            m.stored = 812000;
            m.capacity = 1_480_000;
            m.temperature = 38;
            m.diameter = 11;
            m.height = 14;
            m.blocks = 1230;
            return new CondensateTankScreen(m, i, t("Condensate Storage Tank"));
        }));
        s.add(new Scenario("tank-unbuilt", i -> {
            var m = new CondensateTankMenu(99, i, P);
            m.present = true;
            m.capacity = 0;
            return new CondensateTankScreen(m, i, t("Condensate Storage Tank"));
        }));
        s.add(new Scenario("power-hp", i -> new PowerModuleScreen(power(i, 0), i, t("TX-10 Style HP Turbine"))));
        s.add(new Scenario("power-lp", i -> new PowerModuleScreen(power(i, 1), i, t("TX-10 Style LP Turbine"))));
        s.add(new Scenario("power-generator", i -> new PowerModuleScreen(power(i, 2), i, t("Turbine Generator"))));
        s.add(new Scenario("power-generator-legacy-aux-tab", i -> new PowerModuleScreen(power(i, 2), i, t("Turbine Generator")), screen -> click(screen, "AUXILIARIES")));
        s.add(new Scenario("power-generator-aux", i -> new PowerModuleScreen(powerAux(i, 2, false), i, t("Turbine Generator")), screen -> click(screen, "AUXILIARIES")));
        s.add(new Scenario("power-generator-aux-alarms", i -> new PowerModuleScreen(powerAux(i, 2, true), i, t("Turbine Generator")), screen -> click(screen, "AUXILIARIES")));
        s.add(new Scenario("power-hp-aux", i -> new PowerModuleScreen(powerAux(i, 0, false), i, t("TX-10 Style HP Turbine")), screen -> click(screen, "AUXILIARIES")));
        // the turbine hall (TURBINE-MAINTENANCE.md): an LP's BLADES tab, open with a section out and the grid motoring it, and a generator after a bad close
        s.add(new Scenario("power-lp-blades", i -> {
            var m = power(i, 1);
            m.lp = true;
            m.coverOff = true;
            m.sectionsIn = 2;
            m.bladeB = 0.31;
            m.hoodC = 41;
            m.shaftDamage = 0.02;
            m.damage = 0.31;
            return new PowerModuleScreen(m, i, t("TX-10 Style LP Turbine"));
        }, screen -> click(screen, "BLADES")));
        s.add(new Scenario("power-lp-blades-motoring", i -> {
            var m = power(i, 1);
            m.lp = true;
            m.sectionsIn = 3;
            m.thrown = 1;
            m.bladeA = 1.0;
            m.bladeB = 0.64;
            m.hoodC = 168;
            m.motoring = true;
            m.reverseMW = 7.5;
            m.hasClose = true;
            m.closeAngle = 118.4;
            m.closePu = 4.91;
            m.shaftDamage = 0.18;
            m.damage = 1.0;
            return new PowerModuleScreen(m, i, t("TX-10 Style LP Turbine"));
        }, screen -> click(screen, "BLADES")));
        s.add(new Scenario("aux-oil-tank", i -> new TurbineAuxScreen(auxMenu(i, 0, false), i, t("Turbine Main Oil Tank"))));
        s.add(new Scenario("aux-oil-tank-unpowered", i -> new TurbineAuxScreen(auxMenu(i, 0, true), i, t("Turbine Main Oil Tank"))));
        s.add(new Scenario("aux-oil-filter", i -> oilFilter(i, 0.38)));
        s.add(new Scenario("aux-oil-filter-due", i -> oilFilter(i, 0.8)));
        s.add(new Scenario("aux-oil-filter-spent", i -> oilFilter(i, 1.0)));
        s.add(new Scenario("aux-oil-filter-empty", i -> oilFilter(i, -1)));
        // the duplex filter (TURBINE-AUX.md): B in service with A open for a change, and A in service with B holding a used cartridge
        s.add(new Scenario("aux-oil-filter-b-in-service", i -> oilFilterDuplex(i, true, -1, 0.3)));
        s.add(new Scenario("aux-oil-filter-a-in-service-b-used", i -> oilFilterDuplex(i, false, 0.38, 0.9)));
        // the lube oil conditioner (TURBINE-AUX.md): its own screen, running and without power
        // Cartridge grades and the bearing oil flow (TURBINE-AUX.md): a fine element holding the pumps back (very low flow), a coarse one with dirty oil, the tank's flow alarm.
        s.add(new Scenario("aux-oil-filter-fine-restricted", i -> oilFilterGraded(i, dev.bwr.core.turbine.TurbineAux.GRADE_FINE, dev.bwr.core.turbine.TurbineAux.GRADE_COARSE, 0.3, 0.012, 0.3)));
        s.add(new Scenario("aux-oil-filter-coarse-dirty-oil", i -> oilFilterGraded(i, dev.bwr.core.turbine.TurbineAux.GRADE_COARSE, dev.bwr.core.turbine.TurbineAux.GRADE_FINE, 1.15, 0.575, 3.0)));
        s.add(new Scenario("aux-oil-tank-flow-low", i -> {
            var m = auxMenu(i, 0, false);
            m.oilFlow = 0.85;
            m.flowLow = true;
            m.cleanliness = 0.575;
            m.filterGrade = dev.bwr.core.turbine.TurbineAux.GRADE_COARSE;
            return new TurbineAuxScreen(m, i, t("Turbine Main Oil Tank"));
        }));
        s.add(new Scenario("aux-oil-tank-flow-very-low-held-back", i -> {
            var m = auxMenu(i, 0, false);
            m.oilFlow = 0.3;
            m.flowLow = true;
            m.flowVeryLow = true;
            m.flowLimited = true;
            m.filterCap = 0.3;
            m.cleanliness = 0.012;
            m.filterGrade = dev.bwr.core.turbine.TurbineAux.GRADE_FINE;
            return new TurbineAuxScreen(m, i, t("Turbine Main Oil Tank"));
        }));
        s.add(new Scenario("aux-oil-conditioner", i -> new TurbineAuxScreen(conditionerMenu(i, true), i, t("Lube Oil Conditioner"))));
        s.add(new Scenario("aux-oil-conditioner-no-power", i -> new TurbineAuxScreen(conditionerMenu(i, false), i, t("Lube Oil Conditioner"))));
        s.add(new Scenario("aux-shaft-pump", i -> new TurbineAuxScreen(auxMenu(i, 1, false), i, t("Turbine Shaft-Driven Main Oil Pump"))));
        s.add(new Scenario("aux-cooling-skid", i -> new TurbineAuxScreen(auxMenu(i, 2, false), i, t("Generator Cooling Skid"))));
        s.add(new Scenario("aux-cooling-skid-unpowered", i -> new TurbineAuxScreen(auxMenu(i, 2, true), i, t("Generator Cooling Skid"))));
        s.add(new Scenario("rwcu-nanofilter", i -> new RwcuUnitScreen(nanofilterMenu(i, false), i, t("RWCU Stainless Steel Nanofilter"))));
        s.add(new Scenario("rwcu-nanofilter-spent", i -> new RwcuUnitScreen(nanofilterMenu(i, true), i, t("RWCU Stainless Steel Nanofilter"))));
        s.add(new Scenario("radwaste-sample-tank", i -> new dev.bwr.mod.gui.client.RadwasteScreen(radwasteMenu(i, 0), i, t("Radwaste Sample Tank"))));
        s.add(new Scenario("radwaste-sample-tank-discharging", i -> new dev.bwr.mod.gui.client.RadwasteScreen(radwasteMenu(i, 1), i, t("Radwaste Sample Tank"))));
        s.add(new Scenario("radwaste-filter-skid", i -> new dev.bwr.mod.gui.client.RadwasteScreen(radwasteMenu(i, 2), i, t("Radwaste Filter / Demineralizer"))));
        s.add(new Scenario("radwaste-compactor", i -> new dev.bwr.mod.gui.client.RadwasteScreen(radwasteMenu(i, 3), i, t("Waste Drum Compactor"))));
        // The fabrication desk (FABRICATION-DESK.md): a gauge with some of its materials, a switch with all of them and the answer to a
        // craft, and the longest tab (a scrolled list, a long name, nothing held, "not enough materials").
        s.add(new Scenario("fabrication-desk-gauges", i -> new FabricationDeskScreen(new FabricationDeskMenu(99, i, P), i, t("Fabrication Desk")),
                screen -> deskState(screen, dev.bwr.mod.fabrication.FabricationCategory.GAUGES, "dial_gauge", 0.5, null, 0)));
        s.add(new Scenario("fabrication-desk-ready", i -> new FabricationDeskScreen(new FabricationDeskMenu(99, i, P), i, t("Fabrication Desk")),
                screen -> deskState(screen, dev.bwr.mod.fabrication.FabricationCategory.SWITCHES, "toggle_switch", 1.5,
                        dev.bwr.mod.fabrication.FabricationCrafting.Outcome.CRAFTED, 2)));
        s.add(new Scenario("fabrication-desk-panels", i -> new FabricationDeskScreen(new FabricationDeskMenu(99, i, P), i, t("Fabrication Desk")),
                screen -> deskState(screen, dev.bwr.mod.fabrication.FabricationCategory.PANELS, "control_panel_plinth_apron", 0.0,
                        dev.bwr.mod.fabrication.FabricationCrafting.Outcome.SHORT, 0)));
        s.add(new Scenario("valve-control", i -> new TurbineValveScreen(valve(i, false), i, t("Turbine Control Valve"))));
        s.add(new Scenario("valve-stop", i -> new TurbineValveScreen(valve(i, true), i, t("Turbine Stop Valve"))));
        s.add(new Scenario("floodlight-aim", i -> new FloodlightAimScreen(floodlight(i, 0, 0, 32, 41, true), i, t("Xenon Floodlight"))));
        s.add(new Scenario("floodlight-aim-far", i -> new FloodlightAimScreen(floodlight(i, 237, -12, 128, 183, true), i, t("Xenon Floodlight"))));
        s.add(new Scenario("floodlight-aim-limits", i -> new FloodlightAimScreen(floodlight(i, 359, -75, 8, 0, false), i, t("Xenon Floodlight"))));
        s.add(new Scenario("floodlight-aim-waiting", i -> new FloodlightAimScreen(new FloodlightAimMenu(99, i, P), i, t("Xenon Floodlight"))));
        s.add(new Scenario("fabricator", i -> {
            var m = new FuelFabricatorMenu(99, i, P);
            m.present = true;
            m.batchHeavyMetalKg = 61.3;
            m.batchTargetKg = 180;
            m.batchEnrichmentWeightFraction = 0.0412;
            m.energyStored = 740000;
            m.energyCapacity = 1_000_000;
            m.wouldFabricate = "LEU 4.1% UO2 assembly";
            m.feedLines = new ArrayList<>(List.of("Uranium oxide feed: 0.82 kg/s from Mekanism pipe"));
            m.getSlot(FuelFabricatorMenu.SLOT_ASSEMBLY).set(new ItemStack(BwrItems.FUEL_ASSEMBLY.get()));
            // the item route: 3.5 % selected (29 uranium, 4 steel, 24 depleted uranium back), part way through
            m.targetIndex = 2;
            m.hasCost = true;
            m.costIngots = 29;
            m.costSteel = 4;
            m.costTails = 24;
            m.costWorkTicks = 187;
            m.uraniumHeldUnits = 58;
            m.workTicks = 92;
            m.tailsHeld = 24;
            var uranium = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse("mekanism:ingot_uranium"));
            var steel = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse("mekanism:ingot_steel"));
            m.getSlot(FuelFabricatorMenu.SLOT_URANIUM).set(new ItemStack(uranium == net.minecraft.world.item.Items.AIR ? net.minecraft.world.item.Items.GOLD_INGOT : uranium, 41));
            m.getSlot(FuelFabricatorMenu.SLOT_STEEL).set(new ItemStack(steel == net.minecraft.world.item.Items.AIR ? net.minecraft.world.item.Items.IRON_INGOT : steel, 6));
            m.getSlot(FuelFabricatorMenu.SLOT_TAILS).set(new ItemStack(BwrItems.DEPLETED_URANIUM.get(), 24));
            return new FuelFabricatorScreen(m, i, t("Fuel Fabricator"));
        }));
        s.add(new Scenario("fabricator-hot", i -> {
            // the top of the ladder: 20 % (172 uranium, more than a stack), nothing in the output
            var m = new FuelFabricatorMenu(99, i, P);
            m.present = true;
            m.energyStored = 0;
            m.energyCapacity = 100_000;
            m.targetIndex = FuelItemRoute.TARGETS.size() - 1;
            m.hasCost = true;
            m.costIngots = 172;
            m.costSteel = 4;
            m.costTails = 167;
            m.costWorkTicks = 616;
            m.uraniumHeldUnits = 344;
            m.workTicks = 0;
            m.tailsHeld = 167;
            m.getSlot(FuelFabricatorMenu.SLOT_TAILS).set(new ItemStack(BwrItems.DEPLETED_URANIUM.get(), 64));
            return new FuelFabricatorScreen(m, i, t("Fuel Fabricator"));
        }));
        s.add(new Scenario("fabricator-feed", i -> {
            // what a real Mekanism feed writes (FuelFabricatorBlockEntity.statusLines): the longest feed line, the 20 % grade, a type id
            var m = new FuelFabricatorMenu(99, i, P);
            m.present = true;
            m.batchHeavyMetalKg = 142.5;
            m.batchTargetKg = 180;
            m.batchEnrichmentWeightFraction = 0.2;
            m.energyStored = 99_999;
            m.energyCapacity = 100_000;
            m.wouldFabricate = "plutonium_rich";
            m.feedLines = new ArrayList<>(List.of("Matrix tank: 10,000 / 10,000 mB of uranium_oxide (12.3 kg HM)", "Fissile tank empty"));
            m.targetIndex = FuelItemRoute.TARGETS.size() - 1;
            m.hasCost = true;
            m.costIngots = 172;
            m.costSteel = 4;
            m.costTails = 167;
            m.costWorkTicks = 616;
            m.uraniumHeldUnits = 344;
            m.workTicks = 300;
            m.tailsHeld = 167;
            return new FuelFabricatorScreen(m, i, t("Fuel Fabricator"));
        }));
        s.add(new Scenario("fabricator-absent", i -> new FuelFabricatorScreen(new FuelFabricatorMenu(99, i, P), i, t("Fuel Fabricator"))));
        s.add(new Scenario("fabricator-mox", i -> {
            // a MOX grade (standard, 7 %): 3 plutonium nuggets, 4 depleted uranium and 4 steel, part way through
            var m = new FuelFabricatorMenu(99, i, P);
            m.present = true;
            m.energyStored = 74_000;
            m.energyCapacity = 100_000;
            m.targetIndex = FuelItemRoute.LADDER.indexOf("mox_standard");
            m.hasCost = true;
            m.costIngots = 0;
            m.costSteel = 4;
            m.costTails = 0;
            m.costWorkTicks = 112;
            m.moxTarget = true;
            m.moxPlutonium = 3;
            m.moxMatrix = 4;
            m.moxPlutoniumHeld = 3;
            m.moxMatrixHeld = 2;
            m.workTicks = 40;
            m.getSlot(FuelFabricatorMenu.SLOT_URANIUM).set(new ItemStack(BwrItems.PLUTONIUM_NUGGET.get(), 5));
            m.getSlot(FuelFabricatorMenu.SLOT_STEEL).set(new ItemStack(net.minecraft.world.item.Items.IRON_INGOT, 6));
            m.getSlot(FuelFabricatorMenu.SLOT_TAILS).set(new ItemStack(BwrItems.DEPLETED_URANIUM.get(), 12));
            return new FuelFabricatorScreen(m, i, t("Fuel Fabricator"));
        }));
        s.add(new Scenario("fabricator-thorium", i -> {
            // a thorium grade (standard, 3 % driver): 4 thorium, 26 uranium (enriched to the driver inside) and 4 steel, part way through
            var m = new FuelFabricatorMenu(99, i, P);
            m.present = true;
            m.energyStored = 74_000;
            m.energyCapacity = 100_000;
            m.targetIndex = FuelItemRoute.SELECTOR.indexOf("thorium_standard");
            m.hasCost = true;
            m.costIngots = 26;
            m.costSteel = 4;
            m.costTails = 25;
            m.costWorkTicks = 178;
            m.thoriumTarget = true;
            m.thoriumCost = 4;
            m.thoriumHeld = 4;
            m.uraniumHeldUnits = 38;
            m.workTicks = 60;
            m.tailsHeld = 25;
            m.getSlot(FuelFabricatorMenu.SLOT_URANIUM).set(new ItemStack(BwrItems.THORIUM_INGOT.get(), 3));
            m.getSlot(FuelFabricatorMenu.SLOT_STEEL).set(new ItemStack(net.minecraft.world.item.Items.IRON_INGOT, 6));
            m.getSlot(FuelFabricatorMenu.SLOT_TAILS).set(new ItemStack(BwrItems.DEPLETED_URANIUM.get(), 25));
            return new FuelFabricatorScreen(m, i, t("Fuel Fabricator"));
        }));
        s.add(new Scenario("reprocessor", i -> {
            // spent LEU at 45 GWd/t in the slot, part way through, with some of each product held
            var m = new ReprocessingPlantMenu(99, i, P);
            m.present = true;
            m.energyStored = 62_000;
            m.energyCapacity = 100_000;
            m.workTicks = 120;
            m.plutoniumGrains = 265_255;
            m.uraniumGrains = 24_930_000;
            m.wasteGrains = 1_200_000;
            m.getSlot(ReprocessingPlantMenu.SLOT_INPUT).set(dev.bwr.mod.fuel.FuelAssemblyItem.stackOf(BwrItems.FUEL_ASSEMBLY.get(),
                    new dev.bwr.mod.fuel.FuelAssemblyData("leu", 0.035, 180.0, 45000.0, 1.0)));
            m.getSlot(ReprocessingPlantMenu.SLOT_PLUTONIUM).set(new ItemStack(BwrItems.PLUTONIUM_NUGGET.get(), 12));
            m.getSlot(ReprocessingPlantMenu.SLOT_URANIUM).set(new ItemStack(BwrItems.DEPLETED_URANIUM.get(), 41));
            m.getSlot(ReprocessingPlantMenu.SLOT_WASTE).set(new ItemStack(BwrItems.FISSION_PRODUCT_WASTE.get(), 18));
            return new ReprocessingPlantScreen(m, i, t("Reprocessing Plant"));
        }));
        s.add(new Scenario("reprocessor-fresh", i -> {
            // a fresh assembly sits in the slot (it cannot be put there by hand): the screen says it is refused
            var m = new ReprocessingPlantMenu(99, i, P);
            m.present = true;
            m.energyStored = 0;
            m.energyCapacity = 100_000;
            m.getSlot(ReprocessingPlantMenu.SLOT_INPUT).set(new ItemStack(BwrItems.FUEL_ASSEMBLY.get()));
            return new ReprocessingPlantScreen(m, i, t("Reprocessing Plant"));
        }));
        s.add(new Scenario("reprocessor-hot", i -> {
            // a spent assembly that has just come out of a core sits in the slot: the plant waits for it to cool
            var m = new ReprocessingPlantMenu(99, i, P);
            m.present = true;
            m.energyStored = 62_000;
            m.energyCapacity = 100_000;
            var hot = dev.bwr.mod.fuel.FuelAssemblyItem.stackOf(BwrItems.FUEL_ASSEMBLY.get(),
                    new dev.bwr.mod.fuel.FuelAssemblyData("leu", 0.035, 180.0, 45000.0, 1.0));
            dev.bwr.mod.fuel.SpentFuelHeat.stamp(hot, Minecraft.getInstance().level.getGameTime());
            m.getSlot(ReprocessingPlantMenu.SLOT_INPUT).set(hot);
            return new ReprocessingPlantScreen(m, i, t("Reprocessing Plant"));
        }));
        s.add(new Scenario("isotope-separator", i -> {
            // part way through a waste item, with fractions of each isotope held and capsules waiting
            var m = new dev.bwr.mod.gui.IsotopeSeparatorMenu(99, i, P);
            m.present = true;
            m.energyStored = 26_000;
            m.energyCapacity = 40_000;
            m.workTicks = 45;
            m.strontiumGrains = 31_000;
            m.caesiumGrains = 12_500;
            m.americiumGrains = 44_000;
            m.strippedGrains = 640_000;
            m.getSlot(dev.bwr.mod.gui.IsotopeSeparatorMenu.SLOT_INPUT).set(new ItemStack(BwrItems.FISSION_PRODUCT_WASTE.get(), 9));
            m.getSlot(dev.bwr.mod.gui.IsotopeSeparatorMenu.SLOT_STRONTIUM).set(new ItemStack(BwrItems.STRONTIUM_90_CAPSULE.get(), 3));
            m.getSlot(dev.bwr.mod.gui.IsotopeSeparatorMenu.SLOT_CAESIUM).set(new ItemStack(BwrItems.CAESIUM_137_CAPSULE.get(), 5));
            m.getSlot(dev.bwr.mod.gui.IsotopeSeparatorMenu.SLOT_AMERICIUM).set(new ItemStack(BwrItems.AMERICIUM_241_CAPSULE.get(), 2));
            m.getSlot(dev.bwr.mod.gui.IsotopeSeparatorMenu.SLOT_STRIPPED).set(new ItemStack(BwrItems.STRIPPED_WASTE.get(), 22));
            return new dev.bwr.mod.gui.client.IsotopeSeparatorScreen(m, i, t("Isotope Separator"));
        }));
        s.add(new Scenario("isotope-separator-absent", i -> new dev.bwr.mod.gui.client.IsotopeSeparatorScreen(
                new dev.bwr.mod.gui.IsotopeSeparatorMenu(99, i, P), i, t("Isotope Separator"))));
        s.add(new Scenario("rtg", i -> {
            // six strontium-90 capsules: 1,380 W of heat, 69 W of electricity, 5.15 FE/t
            var m = new dev.bwr.mod.gui.RtgMenu(99, i, P);
            m.present = true;
            m.capsules = 6;
            m.thermalWatts = 1380.0;
            m.electricWatts = 69.0;
            m.fePerTick = 69.0 / 13.4;
            m.doseMsvPerH = 0.754;
            m.shortestHalfLifeYears = 28.9;
            m.bufferFe = 412.0;
            for (int k = 0; k < 6; k++) {
                m.getSlot(k).set(new ItemStack(BwrItems.STRONTIUM_90_CAPSULE.get()));
            }
            return new dev.bwr.mod.gui.client.RtgScreen(m, i, t("Radioisotope Thermoelectric Generator"));
        }));
        s.add(new Scenario("rtg-mixed", i -> {
            var m = new dev.bwr.mod.gui.RtgMenu(99, i, P);
            m.present = true;
            m.capsules = 3;
            m.thermalWatts = 438.0;
            m.electricWatts = 21.9;
            m.fePerTick = 21.9 / 13.4;
            m.doseMsvPerH = 6.1;
            m.shortestHalfLifeYears = 28.9;
            m.bufferFe = 12.0;
            m.getSlot(0).set(new ItemStack(BwrItems.STRONTIUM_90_CAPSULE.get()));
            m.getSlot(2).set(new ItemStack(BwrItems.CAESIUM_137_CAPSULE.get()));
            m.getSlot(4).set(new ItemStack(BwrItems.AMERICIUM_241_CAPSULE.get()));
            return new dev.bwr.mod.gui.client.RtgScreen(m, i, t("Radioisotope Thermoelectric Generator"));
        }));
        s.add(new Scenario("rtg-empty", i -> {
            var m = new dev.bwr.mod.gui.RtgMenu(99, i, P);
            m.present = true;
            return new dev.bwr.mod.gui.client.RtgScreen(m, i, t("Radioisotope Thermoelectric Generator"));
        }));
        s.add(new Scenario("large-rtg", i -> {
            // a mixed 1,000 kg: the figures the Large RTG tests assert
            var m = new dev.bwr.mod.gui.LargeRtgMenu(99, i, P);
            m.present = true;
            m.massGrams = 999_540.0;
            m.items = 3_184;
            m.thermalWatts = 2_406_940.0;
            m.electricWatts = 120_347.0;
            m.fePerTick = 8_981.1;
            m.doseMsvPerH = 0.1231;
            m.bareDoseMsvPerH = 1.33e9;
            m.shortestHalfLifeYears = 5.27;
            m.bufferFe = 640_000.0;
            m.kinds = java.util.List.of(new dev.bwr.mod.gui.LargeRtgMenu.Kind("Sr-90 with Y-90", 400_000.0, 368_000.0),
                    new dev.bwr.mod.gui.LargeRtgMenu.Kind("Cs-137 with Ba-137m", 300_000.0, 126_000.0),
                    new dev.bwr.mod.gui.LargeRtgMenu.Kind("Am-241", 200_000.0, 22_940.0),
                    new dev.bwr.mod.gui.LargeRtgMenu.Kind("Co-60", 100_000.0, 1_890_000.0));
            return new dev.bwr.mod.gui.client.LargeRtgScreen(m, i, t("Large Radioisotope Thermoelectric Generator"));
        }));
        s.add(new Scenario("large-rtg-heat-only", i -> {
            var m = new dev.bwr.mod.gui.LargeRtgMenu(99, i, P);
            m.present = true;
            m.heatOnly = true;
            m.items = 2_109;
            m.massGrams = 999_666.0;
            m.thermalWatts = 18_893_700.0;
            m.doseMsvPerH = 1.231;
            m.bareDoseMsvPerH = 1.33e10;
            m.shortestHalfLifeYears = 5.2714;
            m.kinds = java.util.List.of(new dev.bwr.mod.gui.LargeRtgMenu.Kind("Co-60", 999_666.0, 18_893_700.0));
            return new dev.bwr.mod.gui.client.LargeRtgScreen(m, i, t("Large Radioisotope Thermoelectric Generator"));
        }));
        s.add(new Scenario("large-rtg-empty", i -> {
            var m = new dev.bwr.mod.gui.LargeRtgMenu(99, i, P);
            m.present = true;
            return new dev.bwr.mod.gui.client.LargeRtgScreen(m, i, t("Large Radioisotope Thermoelectric Generator"));
        }));
        s.add(new Scenario("large-rtg-absent", i -> new dev.bwr.mod.gui.client.LargeRtgScreen(
                new dev.bwr.mod.gui.LargeRtgMenu(99, i, P), i, t("Large Radioisotope Thermoelectric Generator"))));
        s.add(new Scenario("rtg-absent", i -> new dev.bwr.mod.gui.client.RtgScreen(new dev.bwr.mod.gui.RtgMenu(99, i, P), i, t("Radioisotope Thermoelectric Generator"))));
        s.add(new Scenario("spent-fuel-pool", i -> new SpentFuelPoolScreen(pool(false, 8), i, t("Spent Fuel Pool"))));
        s.add(new Scenario("spent-fuel-pool-many", i -> new SpentFuelPoolScreen(pool(false, 40), i, t("Spent Fuel Pool"))));
        s.add(new Scenario("spent-fuel-pool-uncovered", i -> new SpentFuelPoolScreen(pool(true, 8), i, t("Spent Fuel Pool"))));
        s.add(new Scenario("spent-fuel-pool-2048-racks", i -> {
            // the largest pool: 2,048 racks, a page of them from the middle, the pager's buttons both ways active
            var m = pool(false, SpentFuelPoolMenu.PAGE_RACKS);
            m.footprint = 3844;
            m.depth = 23;
            m.capacityKg = 88_412_000;
            m.massKg = 80_000_000;
            m.levelM = m.massKg / 3_844_000.0;
            m.waterAboveFuelM = m.levelM - m.highestTopM;
            m.rackCount = 2048;
            m.rackFirst = 1016;
            m.cells = 8192;
            m.assemblies = 8191;
            m.decayW = 61_400_000;
            m.coveredDecayW = m.decayW;
            return new SpentFuelPoolScreen(m, i, t("Spent Fuel Pool"));
        }));
        s.add(new Scenario("spent-fuel-pool-unformed", i -> {
            var m = new SpentFuelPoolMenu(99, i, P);
            m.present = true;
            m.formed = false;
            m.problem = "Complete the floor and the four walls up to the rim; missing at 3, 70, 12";
            return new SpentFuelPoolScreen(m, i, t("Spent Fuel Pool"));
        }));
        s.add(new Scenario("new-fuel-elevator-idle", i -> new dev.bwr.mod.gui.client.NewFuelElevatorScreen(elevator("idle", false, false, 31), i, t("New Fuel Elevator"))));
        s.add(new Scenario("new-fuel-elevator-lowering", i -> new dev.bwr.mod.gui.client.NewFuelElevatorScreen(elevator("lowering", false, false, 31), i, t("New Fuel Elevator"))));
        s.add(new Scenario("new-fuel-elevator-water-low", i -> new dev.bwr.mod.gui.client.NewFuelElevatorScreen(elevator("waiting", true, false, 31), i, t("New Fuel Elevator"))));
        s.add(new Scenario("new-fuel-elevator-landing", i -> new dev.bwr.mod.gui.client.NewFuelElevatorScreen(elevator("idle", false, true, 0), i, t("New Fuel Elevator"))));
        s.add(new Scenario("new-fuel-elevator-unlinked", i -> {
            var m = new dev.bwr.mod.gui.NewFuelElevatorMenu(99, i, P);
            m.present = true;
            m.linked = false;
            m.state = "unlinked";
            m.problem = "Not on a pool: stand the elevator on top of the rim of a formed spent fuel pool wall, on a straight run, not a corner.";
            return new dev.bwr.mod.gui.client.NewFuelElevatorScreen(m, i, t("New Fuel Elevator"));
        }));
        s.add(new Scenario("new-fuel-elevator-absent", i -> new dev.bwr.mod.gui.client.NewFuelElevatorScreen(new dev.bwr.mod.gui.NewFuelElevatorMenu(99, i, P), i, t("New Fuel Elevator"))));
        s.add(new Scenario("cask-air-cooled", i -> new dev.bwr.mod.gui.client.CaskScreen(cask("normal"), i, t("Dry Storage Cask"))));
        s.add(new Scenario("cask-vents-blocked", i -> new dev.bwr.mod.gui.client.CaskScreen(cask("blocked"), i, t("Dry Storage Cask"))));
        s.add(new Scenario("cask-in-pool", i -> new dev.bwr.mod.gui.client.CaskScreen(cask("pool"), i, t("Dry Storage Cask"))));
        s.add(new Scenario("cask-empty", i -> new dev.bwr.mod.gui.client.CaskScreen(cask("empty"), i, t("Dry Storage Cask"))));
        s.add(new Scenario("cask-absent", i -> new dev.bwr.mod.gui.client.CaskScreen(new dev.bwr.mod.gui.CaskMenu(99, i, P), i, t("Dry Storage Cask"))));
        s.add(new Scenario("spent-fuel-pool-absent", i -> new SpentFuelPoolScreen(new SpentFuelPoolMenu(99, i, P), i, t("Spent Fuel Pool"))));
        s.add(new Scenario("reprocessor-absent", i -> new ReprocessingPlantScreen(new ReprocessingPlantMenu(99, i, P), i, t("Reprocessing Plant"))));
        s.add(new Scenario("crane-lifting-head", i -> new CraneScreen(crane("TRANSIT", false, true, 0), i, t("Reactor Building Crane"))));
        s.add(new Scenario("crane-halted", i -> new CraneScreen(crane("HALTED", true, false, 3), i, t("Reactor Building Crane"))));
        s.add(new Scenario("crane-idle-head-on", i -> new CraneScreen(crane("IDLE", false, false, 0), i, t("Reactor Building Crane"))));
        s.add(new Scenario("crane-gate-on-hook", i -> {
            var m = crane("TRANSIT", false, true, 3);
            m.carried = "a canal gate (2 blocks, 1.2 t)";
            m.gateHeld = true;
            m.gateNext = "2 blocks, 1.2 t, hooked";
            m.move = "the canal gate at 410,104,404 to the canal gate at 409,107,399";
            return new CraneScreen(m, i, t("Reactor Building Crane"));
        }));
        s.add(new Scenario("crane-gate-laid", i -> {
            var m = crane("IDLE", false, true, 3);
            m.gatesLaid = 1;
            m.gateNext = "";
            m.plugNext = "28 blocks, 112.2 t of 125 t, 4 anchors";
            return new CraneScreen(m, i, t("Reactor Building Crane"));
        }));
        s.add(new Scenario("crane-plug-laid-down", i -> {
            var m = crane("IDLE", false, false, 0);
            m.plugsLaid = 2;
            return new CraneScreen(m, i, t("Reactor Building Crane"));
        }));
        s.add(new Scenario("crane-lifting-plug", i -> {
            var m = crane("TRANSIT", false, false, 0);
            m.carried = "a shield plug section (28 blocks, 110.7 t)";
            m.plugHeld = true;
            m.plugsLaid = 1;
            m.move = "the shield plug section at 199,209,199 to the shield plug section at 207,209,191";
            return new CraneScreen(m, i, t("Reactor Building Crane"));
        }));
        s.add(new Scenario("crane-turbine-hall-hood-on-hook", i -> {
            var m = crane("TRANSIT", false, false, 0);
            m.reactorFound = false;
            m.turbineFound = true;
            m.turbineLine = "LP 200,100,200: cover off, A 72%, B 31%";
            m.nearestCoverOff = true;
            m.nearestSectionsIn = 3;
            m.turbineLoad = 1;
            m.carried = "an LP turbine hood (110 t)";
            m.move = "the casing of the LP turbine at 200,100,200 to the casing laydown stand at 200,100,208";
            return new CraneScreen(m, i, t("Reactor Building Crane"));
        }));
        s.add(new Scenario("crane-no-runway", i -> {
            var m = new CraneMenu(99, i, P);
            m.present = true;
            m.ready = false;
            m.problem = "The crane needs a second run of runway rails parallel to this one, within 40 blocks, overlapping it by two blocks or more.";
            return new CraneScreen(m, i, t("Reactor Building Crane"));
        }));
        s.add(new Scenario("crane-absent", i -> new CraneScreen(new CraneMenu(99, i, P), i, t("Reactor Building Crane"))));
        s.add(new Scenario("tensioner-detensioning", i -> new StudTensionerScreen(tensioner(1, true), i, t("Stud Tensioner"))));
        s.add(new Scenario("tensioner-idle-tight", i -> new StudTensionerScreen(tensioner(0, true), i, t("Stud Tensioner"))));
        s.add(new Scenario("tensioner-out-of-power", i -> {
            var m = tensioner(0, true);
            m.studsOff = 31;
            m.energyFe = 120;
            m.message = "Stopped: out of power. The next stud needs 3000 FE and the pack holds 120. Supply power and start it again.";
            return new StudTensionerScreen(m, i, t("Stud Tensioner"));
        }));
        s.add(new Scenario("tensioner-no-reactor", i -> {
            var m = tensioner(0, false);
            return new StudTensionerScreen(m, i, t("Stud Tensioner"));
        }));
        s.add(new Scenario("tensioner-absent", i -> new StudTensionerScreen(new StudTensionerMenu(99, i, P), i, t("Stud Tensioner"))));
        s.add(new Scenario("rhr-hx", i -> {
            var m = new RhrHeatExchangerMenu(99, i, P);
            m.present = true;
            m.connected = true;
            m.cold = 40000;
            m.hot = 22000;
            m.primaryFlow = 612.4;
            m.secondaryFlow = 801.2;
            m.heat = 18.34;
            m.hotTemperature = 63.2;
            m.primaryOut = 54.1;
            m.coldTemperature = 22.5;
            return new RhrHeatExchangerScreen(m, i, t("RHR Heat Exchanger"));
        }));
        s.add(new Scenario("rhr-hx-idle", i -> new RhrHeatExchangerScreen(new RhrHeatExchangerMenu(99, i, P), i, t("RHR Heat Exchanger"))));
        s.add(new Scenario("rhr-hx-river", i -> {
            var m = new RhrHeatExchangerMenu(99, i, P);
            m.present = true;
            m.connected = true;
            m.cold = 120;
            m.hot = 300;
            m.primaryFlow = 2000;
            m.secondaryFlow = 1500;
            m.heat = 27.1;
            m.primaryIn = 80;
            m.primaryOut = 76.76;
            m.coldTemperature = 13;
            m.hotTemperature = 17.3;
            return new RhrHeatExchangerScreen(m, i, t("RHR Heat Exchanger"));
        }));
        s.add(new Scenario("rhr-hx-outlet-backed-up", i -> {
            var m = new RhrHeatExchangerMenu(99, i, P);
            m.present = true;
            m.connected = true;
            m.cold = 800;
            m.hot = 11990;
            m.coldTemperature = 13;
            m.hotTemperature = 17.3;
            return new RhrHeatExchangerScreen(m, i, t("RHR Heat Exchanger"));
        }));
        s.add(new Scenario("service-outlet-chute", i -> service(i, 4, 0, true, "Chute faces open water", "Water returned: 86,400.00 kg",
                "Flow: 1,500.00 / 60,000 kg/s", "Discharge temperature: 17.30 C", "Rise over river: 4.30 C", "Heat to river: 27.10 MW",
                "Water goes back into the river or lake; no source blocks are made or removed.",
                "Without open water in front, the chute refuses water and the line backs up.")));
        s.add(new Scenario("service-outlet-chute-blocked", i -> service(i, 4, 0, true, "Chute blocked: No water in front of the mouth",
                "Water returned: 0.00 kg", "Flow: 0.00 / 60,000 kg/s", "Discharge temperature: 13.00 C", "Rise over river: 0.00 C",
                "Heat to river: 0.00 MW", "Water goes back into the river or lake; no source blocks are made or removed.",
                "Without open water in front, the chute refuses water and the line backs up.")));
        s.add(new Scenario("pool-spray", i -> new SuppressionPoolScreen(pool(i, true, true), i, t("Suppression Tank"))));
        s.add(new Scenario("pool-legacy", i -> new SuppressionPoolScreen(pool(i, false, false), i, t("Suppression Tank"))));
        s.add(new Scenario("pool-unformed", i -> {
            var m = new SuppressionPoolMenu(99, i, P);
            m.present = true;
            return new SuppressionPoolScreen(m, i, t("Suppression Tank"));
        }));
        // the keyboard, pointer and alarm states of the style
        s.add(new Scenario("reactor-flux-alarms", i -> {
            var m = new ReactorPanelMenu(99, i, P);
            reactorLive(m, true);
            return new ReactorPanelScreen(m, i, t("Reactor Control Panel"));
        }));
        s.add(new Scenario("reactor-map-focus", i -> {
            var m = new ReactorPanelMenu(99, i, P);
            reactorLive(m, false);
            return new ReactorPanelScreen(m, i, t("Reactor Control Panel"));
        }, screen -> {
        }, screen -> focusGrid(screen, 3), true));
        s.add(new Scenario("pump-hover-and-focus", i -> new PumpControlScreen(pump(i, false, "rhr"), i, t("RHR / LPCI Pump")),
                screen -> focusButton(screen, "Apply"), screen -> hoverSelector(screen, "Control", 1), true));
        s.add(new Scenario("pump-invalid-entry", i -> new PumpControlScreen(pump(i, false, "rhr"), i, t("RHR / LPCI Pump")),
                screen -> typeInto(screen, "140"), screen -> {
        }, true));
        s.add(new Scenario("terry-ports", i -> new TerryTurbineScreen(terry(i, false), i, t("HPCI Terry Turbine Pump")),
                screen -> click(screen, "PORTS")));
        s.add(new Scenario("reactor-info-scrolled", i -> {
            var m = new ReactorPanelMenu(99, i, P);
            reactorLive(m, true);
            return new ReactorPanelScreen(m, i, t("Reactor Control Panel"));
        }, screen -> {
            click(screen, "INFO");
        }, screen -> screen.mouseScrolled(screen.width / 2.0, screen.height / 2.0, 0, -6), true));
        // The "Steam quality and vessel height" section of the INFO tab, scrolled into view, with the 17 x 17 x 28 reference's numbers.
        s.add(new Scenario("reactor-info-steam", i -> {
            var m = new ReactorPanelMenu(99, i, P);
            reactorLive(m, false);
            m.configuration = new ReactorConfigurationInfo(3293, 3300, 1612, 0.85, 12100, 51.7, 20, 0, 4, 0, 14000, 20, 4, 14000,
                    0.0086, 0.0044, 0.544, 1.0, 0.54, 0.44);
            return new ReactorPanelScreen(m, i, t("Reactor Control Panel"));
        }, screen -> {
            click(screen, "INFO");
        }, screen -> screen.mouseScrolled(screen.width / 2.0, screen.height / 2.0, 0, -6.5), true));
        s.add(new Scenario("refuelling-selection", i -> {
            var m = new RefuellingMenu(99, i, P);
            refuel(m);
            return new RefuellingScreen(m, i, t("Refuelling Floor"));
        }, screen -> {
        }, screen -> focusGrid(screen, 6), true));
        s.add(new Scenario("refuelling-drag", i -> {
            var m = new RefuellingMenu(99, i, P);
            refuel(m);
            return new RefuellingScreen(m, i, t("Refuelling Floor"));
        }, screen -> {
        }, GuiScreenCheck::dragSelect, true));
        s.add(new Scenario("service-slc-tank", i -> service(i, 1, 0, false, "Boron tank assembled", "Solution: 12,400.00 / 15,000 kg",
                "Dissolved borate: 1,340.25 kg", "Elemental boron: 21,300.00 ppm", "Water temperature: 31.20 C", "Fill water through the top flange.",
                "Use borate charges on the tank to dissolve them.", "Bottom front flange feeds the SLC pump.")));
        s.add(new Scenario("service-ads", i -> service(i, 2, 2, true, "Division: 2 | OPEN command", "Valves: 4 open / 8 connected",
                "Nitrogen charge: 82.50%", "Commands: Panel / computer", "Only matching division valves are commanded.", "Actuation is manual or player-programmed.")));
        s.add(new Scenario("service-srv", i -> service(i, 3, 1, false, "Division: 1 | Closed", "Commands: Redstone",
                "Relief outlet: downward to suppression pool", "Steam inlet: left-side flange")));
        s.add(new Scenario("service-discharge", i -> service(i, 4, 0, true, "Outfall mouth clear", "Water discharged: 1,204,500.00 kg",
                "Flow: 22,310.00 / 60,000 kg/s", "Outlet temperature: 41.20 C", "Water leaves the plant into the environment.")));
        // The in-game guide: the chapter list (with and without a bookmark) and pages of the real book, the longest one among them.
        s.add(new Scenario("guide-contents", i -> {
            GuideProgress.forget();
            return new GuideScreen(GuideClient.loadBook(), i, -1, 0);
        }));
        s.add(new Scenario("guide-contents-continue", i -> {
            GuideProgress.rememberOnly("fuel", 3);
            return new GuideScreen(GuideClient.loadBook(), i, -1, 0);
        }));
        s.add(new Scenario("guide-page-long", i -> guideLongest(i)));
        s.add(new Scenario("guide-page-icons", i -> guideAt(i, "first-plant", 1)));
        s.add(new Scenario("guide-page-image-last", i -> guideAt(i, "when-things-go-wrong", 6)));
        s.add(new Scenario("guide-page-options", i -> guideAt(i, "server-options", 4)));
        s.add(new Scenario("guide-page-first", i -> guideAt(i, "what-this-is", 0)));
        s.add(new Scenario("guide-page-book-end", i -> guideLast(i)));
        // The panel wrench screen of the interlock relay: label, caption, 19 settings and 6 inputs in the scrolling rows.
        s.add(new Scenario("relay-wrench", i -> relayWrench()));
        // The relay's own settings screen: one channel (no scrolling at scale 2), and all four (it scrolls).
        s.add(new Scenario("relay-setup-1", i -> relaySetup(1)));
        s.add(new Scenario("relay-setup-4", i -> relaySetup(4)));
        // The Breeding and decay chapter (BREEDING-TARGETS.md): its first page, a route with icons and arrows, and a decay series page.
        s.add(new Scenario("guide-breeding-first", i -> guideAt(i, "breeding-and-decay", 0)));
        s.add(new Scenario("guide-breeding-route", i -> guideAt(i, "breeding-and-decay", 5)));
        s.add(new Scenario("guide-breeding-series", i -> guideAt(i, "breeding-and-decay", 9)));
        // The shaft speed dial at other speeds than rated (new scenarios go at the end, so the numbers of the pictures above stay the same).
        s.add(new Scenario("power-hp-overspeed", i -> {
            var m = power(i, 0);
            m.rpm = 2050;
            m.status = "Overspeed: the shaft is past 1,980 rpm";
            return new PowerModuleScreen(m, i, t("TX-10 Style HP Turbine"));
        }));
        s.add(new Scenario("power-lp-running-up", i -> {
            var m = power(i, 1);
            m.rpm = 640;
            m.shaftMW = 38.2;
            m.trainMW = 151.7;
            m.status = "Running up on steam; the generator breaker is open";
            return new PowerModuleScreen(m, i, t("TX-10 Style LP Turbine"));
        }));
        s.add(new Scenario("power-generator-turning-gear", i -> {
            var m = powerAux(i, 2, false);
            m.running = false;
            m.rpm = 3;
            m.gearOn = true;
            m.gearRolling = true;
            m.electricMW = 0;
            m.trainMW = 0;
            m.status = "On the turning gear";
            return new PowerModuleScreen(m, i, t("Turbine Generator"));
        }));
        s.add(new Scenario("power-generator-turning-gear-aux", i -> {
            var m = powerAux(i, 2, false);
            m.running = false;
            m.rpm = 3;
            m.gearOn = true;
            m.gearRolling = true;
            m.electricMW = 0;
            m.trainMW = 0;
            m.status = "On the turning gear";
            return new PowerModuleScreen(m, i, t("Turbine Generator"));
        }, screen -> click(screen, "AUXILIARIES")));
        s.add(new Scenario("power-hp-connections", i -> new PowerModuleScreen(power(i, 0), i, t("TX-10 Style HP Turbine")), screen -> click(screen, "?")));
        // GUI makeover phase 2: the states its instruments have that the scenarios above do not show
        s.add(new Scenario("pump-stopped", i -> {
            var m = pump(i, false, "eccs");
            m.running = false;
            m.target = 0.65;
            m.actual = 0;
            m.flow = 0;
            m.pressure = 0;
            return new PumpControlScreen(m, i, t("LPCS Pump"));
        }));
        s.add(new Scenario("pump-rwcu", i -> {
            var m = pump(i, false, "feed");
            m.turbine = false;
            m.drive = "Electric motor (RWCU)";
            m.connection = "Cleanup loop connected";
            m.control = 1;
            m.buffer = 0;
            return new PumpControlScreen(m, i, t("RWCU Pump"));
        }));
        s.add(new Scenario("pump-rhr-pool-cooling", i -> {
            var m = pump(i, false, "rhr");
            m.shutdownCooling = false;
            m.poolCooling = true;
            m.connection = "Pool connected";
            return new PumpControlScreen(m, i, t("RHR / LPCI Pump"));
        }, screen -> focusSelector(screen, "Mode"), screen -> hoverSelector(screen, "Mode", 2), true));
        s.add(new Scenario("fabricator-no-energy", i -> {
            var m = new FuelFabricatorMenu(99, i, P);
            m.present = true;
            m.batchTargetKg = 180;
            m.energyStored = 0;
            m.energyCapacity = 1_000_000;
            m.targetIndex = 2;
            m.hasCost = true;
            m.costIngots = 29;
            m.costSteel = 4;
            m.costTails = 24;
            m.costWorkTicks = 187;
            return new FuelFabricatorScreen(m, i, t("Fuel Fabricator"));
        }));
        s.add(new Scenario("fabricator-full-energy", i -> {
            var m = new FuelFabricatorMenu(99, i, P);
            m.present = true;
            m.batchHeavyMetalKg = 171.0;
            m.batchTargetKg = 180;
            m.batchEnrichmentWeightFraction = 0.0495;
            m.energyStored = 1_000_000;
            m.energyCapacity = 1_000_000;
            m.wouldFabricate = "LEU 4.9% UO2 assembly";
            m.targetIndex = 2;
            m.hasCost = true;
            m.costIngots = 29;
            m.costSteel = 4;
            m.costTails = 24;
            m.costWorkTicks = 187;
            m.uraniumHeldUnits = 58;
            m.workTicks = 180;
            m.getSlot(FuelFabricatorMenu.SLOT_STEEL).set(new ItemStack(net.minecraft.world.item.Items.IRON_INGOT, 4));
            return new FuelFabricatorScreen(m, i, t("Fuel Fabricator"));
        }));
        s.add(new Scenario("reactor-refuelling", i -> {
            var m = new ReactorPanelMenu(99, i, P);
            reactorLive(m, false);
            m.vesselState = VesselState.REFUELING;
            m.powerFractionOfRated = 0.0;
            m.thermalMW = 21.4;
            m.pressurePsig = 0;
            m.pressureRatePsiPerS = 0;
            m.indicatedLevelIn = 58.0;
            m.steamKgPerS = 0;
            m.coreFlowFraction = 0.05;
            m.fuelTemperatureC = 48;
            m.peakCladTemperatureC = 46;
            m.voidFraction = 0;
            m.reactivityDollars = -8.4;
            m.irmPeriodSeconds = Double.POSITIVE_INFINITY;
            m.scramActive = true;
            return new ReactorPanelScreen(m, i, t("Reactor Control Panel"));
        }));
        s.add(new Scenario("reactor-half-scram", i -> {
            // one manual scram channel tripped and sealed in: SCRAM A's lamp lit, the SCRAM window amber, nothing moved
            var m = new ReactorPanelMenu(99, i, P);
            reactorLive(m, false);
            m.scramChannelA = true;
            return new ReactorPanelScreen(m, i, t("Reactor Control Panel"));
        }));
        s.add(new Scenario("reactor-short-period", i -> {
            // a startup with the flux rising on a 22 s period: the PERIOD window amber, nothing else lit
            var m = new ReactorPanelMenu(99, i, P);
            reactorLive(m, false);
            m.powerFractionOfRated = 0.031;
            m.thermalMW = 103.2;
            m.aprmPercent = 3.1;
            m.reactivityDollars = 0.21;
            m.srmPeriodSeconds = -15.0;
            m.irmPeriodSeconds = 22.0;
            m.srmCountsPerSecond = 9.9e5;
            return new ReactorPanelScreen(m, i, t("Reactor Control Panel"));
        }));
        // alarm windows that flash until acknowledged: the same alarm states as new alarms, in each half of the flash
        s.add(new Scenario("reactor-alarms-unacknowledged", i -> {
            var m = new ReactorPanelMenu(99, i, P);
            reactorLive(m, true);
            return new ReactorPanelScreen(m, i, t("Reactor Control Panel"));
        }));
        s.add(new Scenario("reactor-alarms-unacknowledged-dark", i -> {
            var m = new ReactorPanelMenu(99, i, P);
            reactorLive(m, true);
            return new ReactorPanelScreen(m, i, t("Reactor Control Panel"));
        }));
        s.add(new Scenario("power-generator-aux-alarms-unacknowledged", i -> new PowerModuleScreen(powerAux(i, 2, true), i, t("Turbine Generator")), screen -> click(screen, "AUXILIARIES")));
        s.add(new Scenario("power-generator-aux-alarms-unacknowledged-dark", i -> new PowerModuleScreen(powerAux(i, 2, true), i, t("Turbine Generator")), screen -> click(screen, "AUXILIARIES")));
        // ring-back: windows whose condition has cleared flash slowly until acknowledged (a healthy plant, every window ringing back), in each half of the slow flash
        s.add(new Scenario("reactor-alarms-ringback", i -> {
            var m = new ReactorPanelMenu(99, i, P);
            reactorLive(m, false);
            return new ReactorPanelScreen(m, i, t("Reactor Control Panel"));
        }));
        s.add(new Scenario("reactor-alarms-ringback-dark", i -> {
            var m = new ReactorPanelMenu(99, i, P);
            reactorLive(m, false);
            return new ReactorPanelScreen(m, i, t("Reactor Control Panel"));
        }));
        s.add(new Scenario("power-generator-aux-alarms-ringback", i -> new PowerModuleScreen(powerAux(i, 2, false), i, t("Turbine Generator")), screen -> click(screen, "AUXILIARIES")));
        s.add(new Scenario("power-generator-aux-alarms-ringback-dark", i -> new PowerModuleScreen(powerAux(i, 2, false), i, t("Turbine Generator")), screen -> click(screen, "AUXILIARIES")));
        // GUI makeover phase 3: a Terry turbine that has not reported (its instruments without readings, the controls locked)
        s.add(new Scenario("terry-waiting", i -> new TerryTurbineScreen(new TerryTurbineMenu(99, i, P, P), i, t("HPCI Terry Turbine Pump"))));
        // The machines that had no screen (MachineMenu): each at work, and in the states that ask something of the player
        s.add(machine("machine-car-pump", "Condenser Air Removal Pump (CAR)", MachineMenu.Panel.CAR_PUMP,
                "running", 1, "connected", 1, "speed", 1.0, "pulled_air", 182.46, "to_off_gas", 1, "energy_fe", 44_800, "vented_bq", 3.2e9));
        s.add(machine("machine-car-pump-no-power", "Condenser Air Removal Pump (CAR)", MachineMenu.Panel.CAR_PUMP,
                "running", 1, "connected", 1, "vented_bq", 3.2e9));
        s.add(machine("machine-car-pump-stopped", "Condenser Air Removal Pump (CAR)", MachineMenu.Panel.CAR_PUMP, "energy_fe", 44_800));
        s.add(new Scenario("machine-waiting", i -> new MachineScreen(new MachineMenu(99, i, MachineMenu.Panel.CAR_PUMP, P, P), i, t("Condenser Air Removal Pump (CAR)"))));
        s.add(machine("machine-sjae", "Steam Jet Air Ejector (SJAE)", MachineMenu.Panel.SJAE,
                "connected", 1, "motive_pressure", 1005, "motive_flow", 0.5, "ejected_air", 12.75, "to_off_gas", 1, "vented_bq", 0));
        s.add(machine("machine-sjae-no-steam", "Steam Jet Air Ejector (SJAE)", MachineMenu.Panel.SJAE, "connected", 1, "vented_bq", 8.4e11));
        s.add(machine("machine-off-gas", "Off-Gas Holdup Bed", MachineMenu.Panel.OFF_GAS,
                "inlet_rate", 3.7e6, "inlet_uci", 100, "held", 4.81e10, "stack_rate", 2.2e4, "stack_total", 6.05e9, "recombiner", 1,
                "hydrogen", 3.2, "oxygen", 25.6, "krypton", 5120, "xenon", 18_400));
        s.add(machine("machine-lp-heater", "Low-Pressure Feedwater Heater", MachineMenu.Panel.FEEDWATER_HEATER,
                "inlet_temperature", 88.4, "outlet_temperature", 121.7, "ttd", 2.8, "dca", 5.6, "shell_pressure", 32, "shell_level", 0.5,
                "extraction_flow", 41.3, "steam_supply", 1.0, "drain_flow", 126.9, "drain_temperature", 94, "drain_in_flow", 85.6, "valve_opening", 1.0,
                "in_service", 1, "water_piped", 1, "steam_piped", 1, "drain_piped", 1, "stage", 1,
                "text0", "LP heater 2 cascade: in 85.6 kg/s at 512 kJ/kg, out 126.9 kg/s at 394 kJ/kg (94 C), to LP heater 1"));
        s.add(machine("machine-hp-heater-valve", "High-Pressure Feedwater Heater", MachineMenu.Panel.FEEDWATER_HEATER,
                "inlet_temperature", 181.2, "outlet_temperature", 215.9, "ttd", 3.1, "dca", 6.0, "shell_pressure", 318, "shell_level", 0.62,
                "extraction_flow", 96.4, "steam_supply", 0.83, "drain_flow", 181.6, "drain_temperature", 187, "drain_in_flow", 85.2, "valve_opening", 0.6,
                "valve_passed_flow", 109.0, "valve_bypass_flow", 72.6, "in_service", 1, "water_piped", 1, "steam_piped", 1, "drain_piped", 1, "hp", 1, "stage", 4,
                "text0", "HP heater 1 cascade: in 85.2 kg/s at 780 kJ/kg, out 181.6 kg/s at 795 kJ/kg (187 C), to the next heater Steam valve in the line 60 % open: 109.0 kg/s passed on, 72.6 kg/s held back and sent to the condenser."));
        s.add(machine("machine-hp-heater-no-steam", "High-Pressure Feedwater Heater", MachineMenu.Panel.FEEDWATER_HEATER,
                "inlet_temperature", 181.2, "outlet_temperature", 181.2, "shell_level", 0.5, "valve_opening", 1.0, "in_service", 1, "water_piped", 1, "hp", 1, "stage", 3, "problem", 5,
                "text0", "HP heater 2 cascade: in 0.0 kg/s at 0 kJ/kg, out 0.0 kg/s at 0 kJ/kg (0 C), to NOT CONNECTED: run a steam line from this outlet, the mass is lost"));
        s.add(machine("machine-heater-out-of-service", "Low-Pressure Feedwater Heater", MachineMenu.Panel.FEEDWATER_HEATER,
                "inlet_temperature", 88.4, "outlet_temperature", 88.4, "shell_level", 0.5, "valve_opening", 1.0, "water_piped", 1, "steam_piped", 1, "drain_piped", 1, "stage", 1, "problem", 4));
        s.add(machine("machine-msr", "Moisture Separator Reheater (MSR)", MachineMenu.Panel.MSR,
                "inlet_quality", 87.4, "outlet_quality", 100.0, "inlet_temperature", 186, "outlet_temperature", 268, "reheat_steam_flow", 62.5,
                "separated_flow", 148.3, "reheat_power", 181.4, "valve_opening", 1.0, "in_service", 1, "heating_steam_piped", 1, "live_steam", 1,
                "reheater_outlet_flow", 62.5, "reheater_outlet_pressure", 1005, "drain_piped", 1, "working", 1,
                "text0", "MSR separator outlet: 148.3 kg/s at 790 kJ/kg, to HP heater 1. Reheater outlet: 62.5 kg/s at 1255 kJ/kg (heating steam at 1005 psia), to HP heater 1"));
        s.add(machine("machine-msr-idle", "Moisture Separator Reheater (MSR)", MachineMenu.Panel.MSR, "valve_opening", 1.0, "in_service", 1));
        s.add(machine("machine-gas-station", "Fission Gas Recovery Station", MachineMenu.Panel.FISSION_GAS,
                "bundle_present", 1, "working", 1, "progress", 0.42, "energy_fe", 61_500, "krypton", 1840, "xenon", 14_250, "state", 1, "mekanism", 1));
        s.add(machine("machine-gas-station-degassed", "Fission Gas Recovery Station", MachineMenu.Panel.FISSION_GAS,
                "bundle_present", 1, "energy_fe", 74_000, "krypton", 2630, "xenon", 20_000, "state", 2, "mekanism", 1));
        s.add(machine("machine-gas-station-no-mekanism", "Fission Gas Recovery Station", MachineMenu.Panel.FISSION_GAS));
        s.add(machine("machine-recombiner", "Passive Hydrogen Recombiner", MachineMenu.Panel.HYDROGEN_RECOMBINER,
                "in_room", 1, "chimney_clear", 1, "working", 1, "start_percent", 2.0, "recombiners", 4, "removal_rate", 6.4, "hydrogen", 3.2, "oxygen", 18.6));
        s.add(machine("machine-recombiner-outside", "Passive Hydrogen Recombiner", MachineMenu.Panel.HYDROGEN_RECOMBINER,
                "chimney_clear", 1, "start_percent", 2.0, "recombiners", Double.NaN, "removal_rate", Double.NaN, "hydrogen", Double.NaN, "oxygen", Double.NaN));
        s.add(machine("machine-nitrogen-supply", "Containment Nitrogen Supply", MachineMenu.Panel.NITROGEN_SUPPLY,
                "demand", 1, "supplied", 1, "energy_fe", 18_400, "nitrogen_canister", 64, "nitrogen_gas_mb", 2500, "in_room", 1, "active", 1));
        s.add(machine("machine-nitrogen-supply-empty", "Containment Nitrogen Supply", MachineMenu.Panel.NITROGEN_SUPPLY, "demand", 1, "energy_fe", 18_400, "in_room", 1));
        s.add(machine("machine-vent", "Wetwell Vent Valve", MachineMenu.Panel.CONTAINMENT_VENT,
                "demand", 1, "supplied", 1, "energy_fe", 12_000, "in_room", 1, "ready", 1, "active", 1));
        s.add(machine("machine-vent-not-ready", "Wetwell Vent Valve", MachineMenu.Panel.CONTAINMENT_VENT, "demand", 1, "supplied", 1, "energy_fe", 12_000, "in_room", 1));
        s.add(machine("machine-water-valve", "Motor-Operated Water Valve", MachineMenu.Panel.WATER_VALVE,
                "target", 0.75, "position", 0.412, "flow", 318.4, "powered", 1, "energy_fe", 16_250, "fail_mode", 2, "rating_psi", 2500, "wear_above_psig", 1250, "moving", 1));
        s.add(machine("machine-water-valve-no-power", "Motor-Operated Water Valve", MachineMenu.Panel.WATER_VALVE,
                "target", 1.0, "position", 0.2, "flow", 96.0, "fail_mode", 0, "rating_psi", 2500, "wear_above_psig", 1250));
        s.add(machine("machine-oil-valve", "Lube Oil Valve", MachineMenu.Panel.LUBE_OIL_VALVE, "position", 7 / 11.0, "step", 7));
        s.add(machine("machine-oil-valve-shut", "Lube Oil Valve", MachineMenu.Panel.LUBE_OIL_VALVE, "closed", 1));
        s.add(machine("machine-rwm", "Rod Worth Minimizer", MachineMenu.Panel.ROD_WORTH_MINIMIZER,
                "enabled", 1, "enforcing", 1, "power", 4.2, "low_power_setpoint", 10, "refusals", 3));
        s.add(machine("machine-rwm-rod-block", "Rod Worth Minimizer", MachineMenu.Panel.ROD_WORTH_MINIMIZER,
                "enabled", 1, "enforcing", 1, "rod_block", 1, "power", 4.2, "low_power_setpoint", 10, "refusals", 4,
                "text0", "Rod 22-31 is out of sequence: withdraw group 2 to notch 12 first"));
        s.add(machine("machine-rwm-bypassed", "Rod Worth Minimizer", MachineMenu.Panel.ROD_WORTH_MINIMIZER, "enabled", 1, "bypassed", 1, "power", 4.2, "low_power_setpoint", 10));
        s.add(machine("machine-area-monitor", "Area Radiation Monitor", MachineMenu.Panel.AREA_RADIATION_MONITOR,
                "dose_rate", 0.0042, "alarm_setpoint", 1.0, "alert_setpoint", 0.1));
        s.add(machine("machine-area-monitor-high", "Area Radiation Monitor", MachineMenu.Panel.AREA_RADIATION_MONITOR,
                "dose_rate", 3480.0, "high_radiation", 1, "radiation_alert", 1, "alarm_setpoint", 100.0, "alert_setpoint", 10.0));
        return s;
    }

    /**
     * A machine panel ({@link MachineMenu}) that has reported: every reading zero but those given as {@code key, value} pairs;
     * {@code "text0", line} gives the machine's first line of text.
     */
    private static Scenario machine(String name, String title, MachineMenu.Panel panel, Object... readings) {
        return new Scenario(name, i -> {
            var m = new MachineMenu(99, i, panel, P, P);
            m.present = true;
            for (MachineMenu.Value value : panel.values) {
                m.put(value.key(), 0.0);
            }
            for (int n = 0; n < readings.length; n += 2) {
                if (readings[n].equals("text0")) {
                    m.putText(0, (String) readings[n + 1]);
                } else {
                    m.put((String) readings[n], ((Number) readings[n + 1]).doubleValue());
                }
            }
            return new MachineScreen(m, i, t(title));
        });
    }

    /** The guide open at {@code page} (zero based) of the chapter {@code id}. */
    private static Screen guideAt(Inventory i, String id, int page) {
        GuideBook.Book book = GuideClient.loadBook();
        int chapter = book.indexOf(id);
        if (chapter < 0) {
            violations.add("guide: no chapter '" + id + "'");
            chapter = 0;
        }
        return new GuideScreen(book, i, chapter, page);
    }

    /** The guide open at the very last page of the book (no Next arrow, and the chapter's "More:" line). */
    private static Screen guideLast(Inventory i) {
        GuideBook.Book book = GuideClient.loadBook();
        int chapter = book.chapters().size() - 1;
        return new GuideScreen(book, i, chapter, book.chapters().get(chapter).pages().size() - 1);
    }

    /** The guide open at the page with the most text of the whole book: the hardest page to fit. */
    private static Screen guideLongest(Inventory i) {
        GuideBook.Book book = GuideClient.loadBook();
        int bestChapter = 0, bestPage = 0, best = -1;
        for (int c = 0; c < book.chapters().size(); c++) {
            var pages = book.chapters().get(c).pages();
            for (int p = 0; p < pages.size(); p++) {
                // the last page of a chapter also carries the "More:" line
                int length = pages.get(p).text().length() + (p == pages.size() - 1 ? 60 : 0) + 20 * pages.get(p).icons().size();
                if (length > best) {
                    best = length;
                    bestChapter = c;
                    bestPage = p;
                }
            }
        }
        return new GuideScreen(book, i, bestChapter, bestPage);
    }

    private static void bridge(RefuellingMenu m, String phase, boolean busy, String message) {
        m.bridgePhase = phase;
        m.bridgeBusy = busy;
        m.bridgeHalted = phase.equals("HALTED");
        m.bridgeProgress = busy ? 0.42 : 0.0;
        m.bridgeSecondsLeft = busy ? 17 : 0;
        m.bridgeQueued = busy ? 2 : 0;
        m.bridgeHolding = busy;
        m.bridgeCarried = "leu, burnup 21,400 MWd/t";
        m.bridgeMessage = message;
        m.bridgeChute = "OPEN";
        m.bridgeCavityWaterM = 2.8;
        m.bridgePool = true;
        m.bridgePoolCoverM = 3.0;
        m.bridgeRacks = new ArrayList<>();
        for (int r = 0; r < 12; r++) {
            m.bridgeRacks.add(new RefuellingMenu.BridgeRack(new net.minecraft.core.BlockPos(100 + r, 64, 100), r % 3 == 0 ? 0b0111 : 0b0001, new float[]{12.5f, 3.2f, 0.9f, 0f}));
        }
    }

    private static void refuel(RefuellingMenu m) {
        m.instant = true;
        m.open = true;
        m.assemblyCount = 764;
        m.loadedAssemblies = 722;
        m.aggregateKInf = 1.0731;
        m.kEffAllRodsOut = 1.0412;
        m.averageBurnup = 21500;
        m.peakBurnup = 41800;
        m.effectiveBeta = 0.00552;
        m.endOfCycle = true;
        m.bundlesInInventory = 8;
        m.map = map(31, 14, true);
    }

    private static CoolingMenu cooling(Inventory i, Design d) {
        var m = new CoolingMenu(99, i, P, P);
        m.present = true;
        m.ready = true;
        m.design = d;
        m.submerged = true;
        m.input = 120000;
        m.output = 340000;
        m.flow = 8600.5;
        m.loss = 41.7;
        m.heat = 1720.4;
        m.target = 0.8;
        m.actual = 0.78;
        m.inputC = 38.4;
        m.outputC = 24.1;
        m.energy = 800000;
        m.draw = 6200;
        m.connectedSources = 3;
        return m;
    }

    private static PowerModuleMenu power(Inventory i, int kind) {
        var m = new PowerModuleMenu(99, i, P, P);
        m.present = true;
        m.running = true;
        m.generator = kind == 2;
        m.hp = kind == 0;
        m.rpm = dev.bwr.core.turbine.ShaftDynamics.RATED_RPM;
        m.flow = 1612.3;
        m.shaftMW = 412.55;
        m.trainMW = 1788.2;
        m.electricMW = 1760.44;
        m.inletP = 962.1;
        m.outletP = 188.4;
        m.inletC = 278.4;
        m.outletC = 118.2;
        m.water = 120;
        m.energy = 1_250_000_000;
        m.hpCount = 2;
        m.lpCount = 4;
        m.generatorCount = 1;
        m.status = "Train coupled; steam admission steady; no cross-tie faults reported";
        return m;
    }

    /** A power module of a train governed by the auxiliaries: running normally, or with the alarms reading. */
    private static PowerModuleMenu powerAux(Inventory i, int kind, boolean alarms) {
        var m = power(i, kind);
        m.lubeGov = m.bowGov = m.genGov = true;
        m.oilTank = true;
        m.shaftPump = true;
        m.gearOn = alarms;
        m.gearFed = true;
        m.oilPsig = alarms ? 9.5 : 25.0;
        m.oilC = alarms ? 71.0 : 49.5;
        m.oilLevel = alarms ? 0.22 : 0.68;
        m.oilFilm = alarms ? 0.61 : 1.0;
        m.bearingC = alarms ? 104.2 : 76.3;
        m.vibration = alarms ? 9.4 : 2.1;
        m.bow = alarms ? 0.35 : 0.0;
        m.rotorC = alarms ? 212 : 268;
        m.windingC = alarms ? 134.5 : 101.8;
        m.statorFlow = alarms ? 0.0 : 1.0;
        m.h2Psig = alarms ? 17.5 : 30.0;
        m.coolantC = alarms ? 83 : 46;
        m.alarms = alarms ? 1 | 2 | 4 | 8 | 16 | 32 | 64 : 0;
        return m;
    }

    /** A radwaste machine's screen: 0 the sample tank with a sample, 1 the sample tank discharging over the limit, 2 the filter skid, 3 the compactor. */
    private static dev.bwr.mod.gui.RadwasteMenu radwasteMenu(Inventory i, int kind) {
        var m = new dev.bwr.mod.gui.RadwasteMenu(99, i, P);
        java.util.List<dev.bwr.mod.rwcu.RwcuUnit.Line> lines = switch (kind) {
            case 0, 1 -> java.util.List.of(
                    new dev.bwr.mod.rwcu.RwcuUnit.Line("Water held", "18250", "kg of 25000", 0),
                    new dev.bwr.mod.rwcu.RwcuUnit.Line("Last sample", "Day 12", "", kind == 1 ? 2 : 0),
                    new dev.bwr.mod.rwcu.RwcuUnit.Line("Sample concentration", "5.00e+02", "Bq/kg", 0),
                    new dev.bwr.mod.rwcu.RwcuUnit.Line("Sample against the limit", kind == 1 ? "4.80" : "0.42", "x limit", kind == 1 ? 3 : 0),
                    new dev.bwr.mod.rwcu.RwcuUnit.Line("Sample conductivity", "0.46", "uS/cm", 0),
                    new dev.bwr.mod.rwcu.RwcuUnit.Line("Released off site", kind == 1 ? "3.20e+09" : "0.00e+00", "Bq in 6400 kg", kind == 1 ? 2 : 0),
                    new dev.bwr.mod.rwcu.RwcuUnit.Line("Batches over the limit", kind == 1 ? "320 of 320" : "0 of 0", "", kind == 1 ? 3 : 0));
            case 2 -> java.util.List.of(
                    new dev.bwr.mod.rwcu.RwcuUnit.Line("Resin", "4 of 8", "charges (400 L)", 0),
                    new dev.bwr.mod.rwcu.RwcuUnit.Line("Resin used", "37.5", "%", 0),
                    new dev.bwr.mod.rwcu.RwcuUnit.Line("Prefilter cartridge", "64 % loaded", "", 0),
                    new dev.bwr.mod.rwcu.RwcuUnit.Line("Water through the skid", "20.0", "kg/s", 0),
                    new dev.bwr.mod.rwcu.RwcuUnit.Line("Activity on the resin", "2.10e+12", "Bq", 2),
                    new dev.bwr.mod.rwcu.RwcuUnit.Line("Activity on the cartridge", "8.00e+10", "Bq", 0),
                    new dev.bwr.mod.rwcu.RwcuUnit.Line("Gamma power", "0.8900", "W", 0));
            default -> java.util.List.of(
                    new dev.bwr.mod.rwcu.RwcuUnit.Line("Drum", "in the bay", "", 0),
                    new dev.bwr.mod.rwcu.RwcuUnit.Line("Packs in the drum", "21 of 32", "", 0),
                    new dev.bwr.mod.rwcu.RwcuUnit.Line("Waste items waiting", "40", "", 0),
                    new dev.bwr.mod.rwcu.RwcuUnit.Line("Activity in the drum", "7.8e+08", "Bq", 2),
                    new dev.bwr.mod.rwcu.RwcuUnit.Line("Gamma power", "0.00031", "W", 0),
                    new dev.bwr.mod.rwcu.RwcuUnit.Line("Filled", "Day 12", "", 0),
                    new dev.bwr.mod.rwcu.RwcuUnit.Line("Power stored", "9000", "FE", 0));
        };
        m.headline = switch (kind) { case 0 -> "Sampled"; case 1 -> "Discharging to the canal"; case 2 -> "Filtering"; default -> "Compacting"; };
        m.headlineStatus = kind == 1 ? 2 : 1;
        m.lines = lines;
        m.buttons = switch (kind) {
            case 0, 1 -> java.util.List.of(new dev.bwr.mod.radwaste.RadwasteBlockEntity.Button("Sample", "Take a grab sample.", false),
                    new dev.bwr.mod.radwaste.RadwasteBlockEntity.Button("Recycle", "Pump to condensate.", false),
                    new dev.bwr.mod.radwaste.RadwasteBlockEntity.Button(kind == 1 ? "Stop discharge" : "Discharge", "Pump to the canal.", kind == 1));
            case 2 -> java.util.List.of(new dev.bwr.mod.radwaste.RadwasteBlockEntity.Button("Stop", "Start or stop the skid.", true),
                    new dev.bwr.mod.radwaste.RadwasteBlockEntity.Button("Sluice resin", "Send the resin to a spent resin tank.", false),
                    new dev.bwr.mod.radwaste.RadwasteBlockEntity.Button("Remove cartridge", "Take the cartridge out.", false));
            default -> java.util.List.of(new dev.bwr.mod.radwaste.RadwasteBlockEntity.Button("Stop", "Switch the press off.", true),
                    new dev.bwr.mod.radwaste.RadwasteBlockEntity.Button("Take drum", "Take the drum out.", false));
        };
        return m;
    }

    /** The RWCU stainless steel nanofilter's readout, as the block entity builds it (a working element, or a spent one). */
    private static RwcuUnitMenu nanofilterMenu(Inventory i, boolean spent) {
        var m = new RwcuUnitMenu(99, i, P);
        m.headline = spent ? "Element spent: replace it" : "Filtering";
        m.headlineStatus = spent ? 3 : 1;
        m.lines = java.util.List.of(
                new dev.bwr.mod.rwcu.RwcuUnit.Line("Element used", spent ? "100.0" : "62.5", "%", spent ? 2 : 0),
                new dev.bwr.mod.rwcu.RwcuUnit.Line("Crud held", spent ? "200.00" : "91.00", "g of 200", 0),
                new dev.bwr.mod.rwcu.RwcuUnit.Line("Ionic impurity held", spent ? "99.80" : "62.50", "g of 100", 0),
                new dev.bwr.mod.rwcu.RwcuUnit.Line("Pressure drop", spent ? "100.0" : "46.3", "psid", 2),
                new dev.bwr.mod.rwcu.RwcuUnit.Line("Water through the element", "49.0", "kg/s", 0),
                new dev.bwr.mod.rwcu.RwcuUnit.Line("Water temperature", "285.0", "C", 0),
                new dev.bwr.mod.rwcu.RwcuUnit.Line("Removal efficiency", spent ? "0" : "95", "%", 0),
                new dev.bwr.mod.rwcu.RwcuUnit.Line("Radioactivity held", "2.50e+13", "Bq", 2),
                new dev.bwr.mod.rwcu.RwcuUnit.Line("Gamma power", "10.000", "W", 0));
        return m;
    }

    /** A turbine auxiliary skid screen: 0 the oil tank, 1 the shaft-driven pump, 2 the generator cooling skid. */
    /** The Oil Filter Housing's screen with a cartridge that is {@code load} full in the slot (below 0: an empty slot). */
    private static OilFilterScreen oilFilter(Inventory i, double load) {
        var m = new OilFilterMenu(99, i, P);
        m.present = true;
        m.attached = true;
        m.cartridge = load >= 0;
        m.bypass = load >= 1 || load < 0;
        m.changeDue = m.bypass || dev.bwr.core.turbine.TurbineAux.filterDpPsi(load) >= dev.bwr.core.turbine.TurbineAux.FILTER_DP_CHANGE_PSI;
        m.life = load < 0 ? 0 : 1 - load;
        m.dpPsi = load < 0 ? 0 : dev.bwr.core.turbine.TurbineAux.filterDpPsi(load);
        m.hoursLeft = load < 0 ? -1 : dev.bwr.core.turbine.TurbineAux.filterSecondsLeft(load, 25, 49.6) / 3600;
        m.factor = dev.bwr.core.turbine.TurbineAux.filterFactor(load >= 0, load);
        m.oilC = 49.6;
        m.psig = 25;
        if (load >= 0) {
            var stack = new ItemStack(BwrItems.OIL_FILTER_CARTRIDGE.get());
            dev.bwr.mod.power.OilFilterCartridgeItem.setLoad(stack, load);
            m.getSlot(OilFilterMenu.SLOT_CARTRIDGE).set(stack);
        }
        return new OilFilterScreen(m, i, t("Oil Filter Housing"));
    }

    /** The duplex housing's screen: which side is in service, the load of the side in service (below 0: empty) and of the other side (below 0: empty). */
    private static OilFilterScreen oilFilterDuplex(Inventory i, boolean sideB, double inService, double other) {
        var m = new OilFilterMenu(99, i, P);
        m.present = true;
        m.attached = true;
        m.sideB = sideB;
        m.cartridge = inService >= 0;
        m.bypass = inService >= 1 || inService < 0;
        m.changeDue = m.bypass || dev.bwr.core.turbine.TurbineAux.filterDpPsi(inService) >= dev.bwr.core.turbine.TurbineAux.FILTER_DP_CHANGE_PSI;
        m.life = inService < 0 ? 0 : 1 - inService;
        m.dpPsi = inService < 0 ? 0 : dev.bwr.core.turbine.TurbineAux.filterDpPsi(inService);
        m.hoursLeft = inService < 0 ? -1 : dev.bwr.core.turbine.TurbineAux.filterSecondsLeft(inService, 25, 49.6) / 3600;
        m.factor = dev.bwr.core.turbine.TurbineAux.filterFactor(inService >= 0, inService);
        m.otherCartridge = other >= 0;
        m.otherBypass = other >= 1 || other < 0;
        m.otherLife = other < 0 ? 0 : 1 - other;
        m.otherDpPsi = other < 0 ? 0 : dev.bwr.core.turbine.TurbineAux.filterDpPsi(other);
        m.oilC = 49.6;
        m.psig = 25;
        for (int side = 0; side < 2; side++) {
            double load = (side == 1) == sideB ? inService : other;
            if (load < 0) continue;
            var stack = new ItemStack(BwrItems.OIL_FILTER_CARTRIDGE.get());
            dev.bwr.mod.power.OilFilterCartridgeItem.setLoad(stack, load);
            m.getSlot(side).set(stack);
        }
        return new OilFilterScreen(m, i, t("Oil Filter Housing"));
    }

    /** The housing's screen with a cartridge of {@code grade} in service (a third full) and one of {@code other} in standby; the bearing flow, the oil's cleanliness and what the element passes. */
    private static OilFilterScreen oilFilterGraded(Inventory i, int grade, int other, double bearingFlow, double cleanliness, double cap) {
        var m = new OilFilterMenu(99, i, P);
        m.present = true;
        m.attached = true;
        m.cartridge = true;
        m.otherCartridge = true;
        m.life = 0.66;
        m.dpPsi = dev.bwr.core.turbine.TurbineAux.filterDpPsi(0.34, grade);
        m.hoursLeft = 3.2;
        m.factor = dev.bwr.core.turbine.TurbineAux.OIL_FILTER_FACTORS[grade];
        m.otherLife = 0.9;
        m.otherDpPsi = dev.bwr.core.turbine.TurbineAux.filterDpPsi(0.1, other);
        m.grade = grade;
        m.otherGrade = other;
        m.flowCap = cap >= 3 ? -1 : cap;
        m.bearingFlow = bearingFlow;
        m.cleanliness = cleanliness;
        m.flowLimited = cap < bearingFlow || cap <= 0.3;
        m.flowLow = bearingFlow < 0.9;
        m.flowVeryLow = bearingFlow <= 0.7;
        m.oilC = 49.6;
        m.psig = 25 * Math.min(1.2, bearingFlow);
        for (int side = 0; side < 2; side++) {
            var stack = new ItemStack(side == 0 ? (grade == dev.bwr.core.turbine.TurbineAux.GRADE_FINE ? BwrItems.OIL_FILTER_CARTRIDGE_FINE.get() : BwrItems.OIL_FILTER_CARTRIDGE_COARSE.get())
                    : (other == dev.bwr.core.turbine.TurbineAux.GRADE_FINE ? BwrItems.OIL_FILTER_CARTRIDGE_FINE.get() : BwrItems.OIL_FILTER_CARTRIDGE_COARSE.get()));
            dev.bwr.mod.power.OilFilterCartridgeItem.setLoad(stack, side == 0 ? 0.34 : 0.1);
            m.getSlot(side).set(stack);
        }
        return new OilFilterScreen(m, i, t("Oil Filter Housing"));
    }

    /** The Lube Oil Conditioner's screen (kind 4): running, or switched on with no FE. */
    private static TurbineAuxMenu conditionerMenu(Inventory i, boolean running) {
        var m = new TurbineAuxMenu(99, i, P);
        m.present = true;
        m.attached = true;
        m.kind = 4;
        m.oilFraction = 0.64;
        m.condFitted = true;
        m.condOn = true;
        m.condRun = running;
        m.acFe = running ? 82_000 : 0;
        m.status = "Serves a Main Oil Tank";
        return m;
    }

    private static TurbineAuxMenu auxMenu(Inventory i, int kind, boolean unpowered) {
        var m = new TurbineAuxMenu(99, i, P);
        m.present = true;
        m.attached = true;
        m.kind = kind;
        m.rpm = dev.bwr.core.turbine.ShaftDynamics.RATED_RPM;
        m.psig = unpowered ? 12.5 : 25;
        m.film = unpowered ? 0.82 : 1;
        m.oilC = 49.6;
        m.oilFraction = 0.64;
        // the oil filter housing on the tank (TURBINE-AUX.md): a cartridge two thirds full in service, or with the pumps down a full one
        m.filterHousing = kind == 0;
        m.condFitted = kind == 0;
        m.condOn = kind == 0;
        m.condRun = kind == 0 && !unpowered;
        m.filterBypass = unpowered;
        m.filterLife = unpowered ? 0 : 0.62;
        m.filterDp = unpowered ? 20 : dev.bwr.core.turbine.TurbineAux.filterDpPsi(0.38);
        m.coolerKw = kind == 0 ? 2850 : 21_400;
        m.coldKg = 4200;
        m.hotKg = 380;
        m.coldC = 13;
        m.hotC = kind == 0 ? 33.8 : 55.2;
        m.acOn = true;
        m.acRun = !unpowered;
        m.dcOn = unpowered;
        m.dcRun = unpowered;
        m.acFe = unpowered ? 0 : 82_000;
        m.dcFe = 640_000;
        m.statorOn = true;
        m.statorRun = !unpowered;
        m.statorFlow = unpowered ? 0.03 : 1;
        m.h2Psig = 30;
        m.h2Kg = 20;
        m.coolantC = unpowered ? 88 : 46;
        m.windingC = unpowered ? 134.8 : 101.7;
        m.bearingC = 76.3;
        m.electricMW = 1500;
        m.shaftFlow = 1;
        m.status = kind == 1 ? "On the generator shaft end" : "Attached";
        return m;
    }

    private static FloodlightAimMenu floodlight(Inventory i, int yaw, int pitch, int reach, int lights, boolean lit) {
        var m = new FloodlightAimMenu(99, i, P);
        m.present = true;
        m.lit = lit;
        m.yaw = yaw;
        m.pitch = pitch;
        m.reach = reach;
        m.lights = lights;
        return m;
    }

    private static TurbineValveMenu valve(Inventory i, boolean stop) {
        var m = new TurbineValveMenu(99, i, P);
        m.present = true;
        m.stop = stop;
        m.target = stop ? 1.0 : 0.65;
        m.position = stop ? 1.0 : 0.62;
        m.flow = 1522.4;
        return m;
    }

    private static SuppressionPoolMenu pool(Inventory i, boolean concrete, boolean spray) {
        var m = new SuppressionPoolMenu(99, i, P);
        m.present = true;
        m.formed = true;
        m.concrete = concrete;
        m.sprayMode = spray;
        m.massKg = 2_400_000;
        m.capacityKg = 3_100_000;
        m.temperatureC = 71.45;
        m.subcoolingC = 28.6;
        m.condensationEffectiveness = 0.94;
        m.uncondensedSteamKgPerS = 0.8;
        m.physicalCoolingMW = 14.2;
        m.rhrDuty = 0.6;
        m.rhrCapacityMW = 22;
        m.sprayHeaderKg = 5200;
        m.sprayFlow = 340.2;
        m.sprayCondensed = 255.1;
        m.passiveCoolingMW = 0.0141;
        m.steamIn = 41.62;
        m.steamBuffer = 84.5;
        m.boiling = false;
        return m;
    }

    private static Screen service(Inventory i, int kind, int division, boolean active, String... lines) {
        var m = new ServiceMenu(99, i, P);
        m.kind = kind;
        m.division = division;
        m.active = active;
        m.lines = List.of(lines);
        return new ServiceScreen(m, i, t(switch (kind) {
            case 1 -> "SLC Boron Solution Tank";
            case 2 -> "Division 2 ADS Controller";
            case 3 -> "Safety/Relief Valve";
            default -> "Water Discharge Port";
        }));
    }

    /**
     * Opens a fabrication desk screen on a tab and a part and fills the menu with {@code fraction} of each material (alternate
     * materials get half of that, so a picture shows green and red together) and, if given, the answer to a craft.
     */
    private static void deskState(Screen screen, dev.bwr.mod.fabrication.FabricationCategory tab, String part, double fraction,
                                  dev.bwr.mod.fabrication.FabricationCrafting.Outcome answer, int crafts) {
        var desk = (FabricationDeskScreen) screen;
        desk.select(tab, 0);
        desk.select(tab, Math.max(0, desk.indexOf(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("bwr", part))));
        List<ItemStack> held = new ArrayList<>();
        var recipe = desk.selectedPart().recipe();
        for (int n = 0; n < recipe.inputs().size(); n++) {
            double share = fraction >= 1.0 || n % 2 == 0 ? fraction : fraction / 2.0;
            int have = (int) Math.floor(recipe.inputs().get(n).count() * share);
            if (have > 0) {
                held.add(recipe.inputs().get(n).ingredient().getItems()[0].copyWithCount(have));
            }
        }
        desk.getMenu().held = held;
        if (answer != null) {
            desk.getMenu().answered = true;
            desk.getMenu().lastOutcome = answer;
            desk.getMenu().lastCrafts = crafts;
        }
    }

    private static void click(Screen screen, String label) {
        for (GuiEventListener c : screen.children()) {
            if (c instanceof net.minecraft.client.gui.components.Button b && b.getMessage().getString().equals(label)) {
                b.onPress();
                return;
            }
        }
        LOG.warn("GUI SCREEN CHECK: no button '{}' on {}", label, screen.getClass().getSimpleName());
    }

    /**
     * A left drag across three neighbouring positions selects all three in drag order, through the screen's own mouse
     * handlers; a drag that starts on a selected position deselects what it passes over.
     */
    private static void dragSelect(Screen screen) {
        for (GuiEventListener c : screen.children()) {
            if (c instanceof LatticeGridWidget grid && grid.visible) {
                grid.clearSelection();
                int start = -1;
                double[] at = null;
                for (int cell = 0; cell < 2000 && start < 0; cell++) {
                    try {
                        double[] centre = grid.cellCentre(cell);
                        int b = grid.cellAtPoint(centre[0] + centre[2], centre[1]);
                        int d = grid.cellAtPoint(centre[0] + 2 * centre[2], centre[1]);
                        if (grid.cellAtPoint(centre[0], centre[1]) == cell && b >= 0 && d >= 0 && b != cell && d != b) {
                            start = cell;
                            at = centre;
                        }
                    } catch (IndexOutOfBoundsException e) {
                        break;
                    }
                }
                if (start < 0) {
                    violations.add("refuelling-drag: no three neighbouring positions to drag over");
                    return;
                }
                int second = grid.cellAtPoint(at[0] + at[2], at[1]);
                int third = grid.cellAtPoint(at[0] + 2 * at[2], at[1]);
                drag(screen, at[0], at[1], at[2]);
                int[] picked = grid.selectedCells();
                if (!java.util.Arrays.equals(picked, new int[] {start, second, third})) {
                    violations.add("refuelling-drag: dragging over " + start + "," + second + "," + third + " selected "
                            + java.util.Arrays.toString(picked));
                }
                drag(screen, at[0], at[1], at[2]); // starts on a selected position: removes as it goes
                if (grid.selectedCells().length != 0) {
                    violations.add("refuelling-drag: a drag from a selected position left " + java.util.Arrays.toString(grid.selectedCells()));
                }
                drag(screen, at[0], at[1], at[2]); // select them again for the picture
                return;
            }
        }
        violations.add("refuelling-drag: no core map on the screen");
    }

    private static void drag(Screen screen, double x, double y, double cell) {
        screen.mouseClicked(x, y, 0);
        for (double step = 1; step <= 2 * cell; step++) {
            screen.mouseDragged(x + step, y, 0, 1, 0);
        }
        screen.mouseReleased(x + 2 * cell, y, 0);
    }

    private static void focusGrid(Screen screen, int steps) {
        for (GuiEventListener c : screen.children()) {
            if (c instanceof LatticeGridWidget grid && grid.visible) {
                screen.setFocused(grid);
                for (int i = 0; i < steps; i++) {
                    grid.keyPressed(i % 3 == 2 ? 264 : 262, 0, 0);
                }
                grid.keyPressed(257, 0, 0);
                return;
            }
        }
    }

    private static void focusButton(Screen screen, String label) {
        for (GuiEventListener c : screen.children()) {
            if (c instanceof BwrButton b && b.getMessage().getString().equals(label)) {
                screen.setFocused(b);
                return;
            }
        }
    }

    private static void hoverButton(Screen screen, String label) {
        for (GuiEventListener c : screen.children()) {
            if (c instanceof BwrButton b && b.getMessage().getString().equals(label)) {
                pointerX = b.getX() + b.getWidth() / 2;
                pointerY = b.getY() + b.getHeight() / 2;
                return;
            }
        }
    }

    private static void focusSelector(Screen screen, String name) {
        for (GuiEventListener c : screen.children()) {
            if (c instanceof dev.bwr.mod.gui.client.style.BwrSelector b && b.visible && b.getMessage().getString().startsWith(name + ":")) {
                screen.setFocused(b);
                return;
            }
        }
    }

    /** Puts the pointer on position {@code position} of the selector switch called {@code name}. */
    private static void hoverSelector(Screen screen, String name, int position) {
        for (GuiEventListener c : screen.children()) {
            if (c instanceof dev.bwr.mod.gui.client.style.BwrSelector b && b.visible && b.getMessage().getString().startsWith(name + ":")) {
                pointerX = b.positionCentre(position);
                pointerY = b.getY() + b.getHeight() / 2;
                return;
            }
        }
    }

    private static void typeInto(Screen screen, String text) {
        for (GuiEventListener c : screen.children()) {
            if (c instanceof BwrEditBox box) {
                box.setValue(text);
                screen.setFocused(box);
                return;
            }
        }
    }

    // -----------------------------------------------------------------
    // Checks
    // -----------------------------------------------------------------

    /** Everything the screen draws that has a rectangle must lie inside the window, and widgets and slots must not collide. */
    static List<String> bounds(String name, Screen screen, int w, int h) {
        List<String> out = new ArrayList<>();
        List<AbstractWidget> widgets = new ArrayList<>();
        for (GuiEventListener c : screen.children()) {
            if (c instanceof AbstractWidget a && a.visible) {
                widgets.add(a);
                if (a.getX() < 0 || a.getY() < 0 || a.getX() + a.getWidth() > w || a.getY() + a.getHeight() > h) {
                    out.add(name + ": widget '" + a.getMessage().getString() + "' " + a.getX() + "," + a.getY() + " "
                            + a.getWidth() + "x" + a.getHeight() + " outside " + w + "x" + h);
                }
            }
        }
        for (int i = 0; i < widgets.size(); i++) {
            for (int j = i + 1; j < widgets.size(); j++) {
                AbstractWidget p = widgets.get(i);
                AbstractWidget q = widgets.get(j);
                if (p.getX() < q.getX() + q.getWidth() && q.getX() < p.getX() + p.getWidth()
                        && p.getY() < q.getY() + q.getHeight() && q.getY() < p.getY() + p.getHeight()) {
                    out.add(name + ": widgets '" + p.getMessage().getString() + "' and '" + q.getMessage().getString() + "' overlap");
                }
            }
        }
        if (screen instanceof AbstractContainerScreen<?> a) {
            int x = a.getGuiLeft(), y = a.getGuiTop(), pw = a.getXSize(), ph = a.getYSize();
            if (x < 0 || y < 0 || x + pw > w || y + ph > h) {
                out.add(name + ": panel " + x + "," + y + " " + pw + "x" + ph + " outside " + w + "x" + h);
            }
            for (AbstractWidget wd : widgets) {
                if (wd.getX() < x || wd.getY() < y || wd.getX() + wd.getWidth() > x + pw || wd.getY() + wd.getHeight() > y + ph) {
                    out.add(name + ": widget '" + wd.getMessage().getString() + "' is outside its panel");
                }
            }
            for (var slot : a.getMenu().slots) {
                if (slot.x < 0 || slot.y < 0 || slot.x + 16 > pw || slot.y + 16 > ph) {
                    out.add(name + ": slot " + slot.index + " at " + slot.x + "," + slot.y + " outside its panel " + pw + "x" + ph);
                }
                for (AbstractWidget wd : widgets) {
                    int sx = x + slot.x, sy = y + slot.y;
                    if (wd.getX() < sx + 16 && sx < wd.getX() + wd.getWidth() && wd.getY() < sy + 16 && sy < wd.getY() + wd.getHeight()) {
                        out.add(name + ": widget '" + wd.getMessage().getString() + "' covers slot " + slot.index);
                    }
                }
            }
        }
        return out;
    }

    /** Every string the style drew lies inside the panel: across always, down unless it was clipped scrolled content. */
    static List<String> textInsidePanel(String name, Screen screen, List<Ui.DrawnText> drawn) {
        List<String> out = new ArrayList<>();
        if (!(screen instanceof AbstractContainerScreen<?> a)) {
            return out;
        }
        int left = a.getGuiLeft(), top = a.getGuiTop(), right = left + a.getXSize(), bottom = top + a.getYSize();
        for (Ui.DrawnText t : drawn) {
            boolean across = t.x() >= left && t.x() + t.width() <= right;
            boolean down = t.clipped() || (t.y() >= top && t.y() + t.height() <= bottom);
            if (!across || !down) {
                out.add(name + ": text '" + t.text() + "' at " + t.x() + "," + t.y() + " " + t.width() + "x" + t.height()
                        + " leaves its panel " + left + "," + top + " " + a.getXSize() + "x" + a.getYSize());
            }
        }
        return out;
    }

    /**
     * A body that needs scrolling is a fallback for a window too small for the screen. The screens fit the smallest 16:9
     * GUI size (427 x 240) and every real scale of a 1080p window without it; at 320 x 240 (4:3 monitors) they may scroll.
     */
    static List<String> noBodyScroll(String name, Screen screen, boolean required) {
        List<String> out = new ArrayList<>();
        if (required && screen instanceof BwrScreen<?> b && b.bodyScrolls()) {
            out.add(name + ": the body does not fit and scrolls");
        }
        return out;
    }

    /**
     * A guide page whose text is longer than the room for it scrolls inside its own area. The pages are written to fit
     * the smallest 16:9 GUI size (427 x 240) and every real scale of a 1080p window without that, so it is a fault there.
     */
    static List<String> guideTextFits(String name, Screen screen, boolean required) {
        List<String> out = new ArrayList<>();
        if (required && screen instanceof GuideScreen g && g.textOverflows()) {
            out.add(name + ": the guide page (chapter " + g.chapter() + ", page " + g.page() + ") does not fit and scrolls");
        }
        return out;
    }

    /** Collects what a widget says to a screen reader. */
    private static final class Say implements NarrationElementOutput {
        final List<String> titles = new ArrayList<>();
        boolean any;

        @Override
        public void add(NarratedElementType type, NarrationThunk<?> thunk) {
            thunk.getText(text -> {
                any = true;
                if (type == NarratedElementType.TITLE) {
                    titles.add(text);
                }
            });
        }

        @Override
        public NarrationElementOutput nest() {
            return this;
        }
    }

    /** Keyboard and narration: every enabled control is reachable with Tab, has a tooltip and says its name. */
    static List<String> accessibility(String name, Screen screen) {
        List<String> out = new ArrayList<>();
        List<AbstractWidget> controls = new ArrayList<>();
        for (GuiEventListener c : screen.children()) {
            if (c instanceof AbstractWidget a && a.visible && a.active) {
                controls.add(a);
            }
        }
        for (AbstractWidget control : controls) {
            Say say = new Say();
            control.updateNarration(say);
            if (say.titles.stream().allMatch(String::isBlank)) {
                out.add(name + ": control " + control.getClass().getSimpleName() + " at " + control.getX() + "," + control.getY() + " has no narration title");
            }
            boolean map = control instanceof LatticeGridWidget;
            if (!map && control.getTooltip() == null) {
                out.add(name + ": control '" + control.getMessage().getString() + "' has no tooltip");
            }
        }
        Set<GuiEventListener> reached = new HashSet<>();
        screen.clearFocus();
        for (int i = 0; i < controls.size() + 2; i++) {
            screen.keyPressed(258, 0, 0);
            reached.add(screen.getFocused());
        }
        for (AbstractWidget control : controls) {
            if (!reached.contains(control)) {
                out.add(name + ": control '" + control.getMessage().getString() + "' cannot be reached with Tab");
            }
        }
        screen.clearFocus();
        // a focused tab is activated by Space
        for (AbstractWidget control : controls) {
            if (control instanceof BwrTab tab && !tab.isSelected()) {
                screen.setFocused(tab);
                screen.keyPressed(32, 0, 0);
                if (!tab.isSelected()) {
                    out.add(name + ": Space did not select tab '" + tab.getMessage().getString() + "'");
                }
                screen.clearFocus();
                break;
            }
        }
        return out;
    }

    private static void fill(Inventory inv) {
        inv.clearContent();
        for (int i = 0; i < 9; i += 2) {
            inv.setItem(i, new ItemStack(BwrItems.FUEL_ASSEMBLY.get(), 1 + i));
        }
        inv.setItem(12, new ItemStack(net.minecraft.world.item.Items.IRON_INGOT, 32));
        inv.setItem(20, new ItemStack(net.minecraft.world.item.Items.COBBLESTONE, 64));
    }

    // -----------------------------------------------------------------
    // Driver
    // -----------------------------------------------------------------

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("bwr.guiScreenCheck")) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (finished) {
            // finish() can take longer than a tick, and the game then runs the ticks it owes before it notices the stop
            return;
        }
        if (++age > 12000) {
            throw new IllegalStateException("GUI screen check timed out at stage " + stage);
        }
        if (!started && mc.screen != null && mc.getOverlay() == null) {
            started = true;
            mc.options.pauseOnLostFocus = false;
            mc.options.cloudStatus().set(CloudStatus.OFF);
            mc.createWorldOpenFlows().createFreshLevel("bwr-gui-check-" + System.currentTimeMillis(),
                    new LevelSettings("GUI check", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                    new WorldOptions(0, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).createWorldDimensions(), mc.screen);
            return;
        }
        if (mc.player == null || mc.level == null || ++joined < 60) {
            return;
        }
        if (!built) {
            built = true;
            GuideProgress.suspended = true;
            scenarios = build();
            directory = mc.gameDirectory.toPath().resolve("gui-check");
            clearPictures();
            fill(mc.player.getInventory());
            mc.options.hideGui = true;
            applyScale(mc, SCALES[0]);
        }
        boolean small = scaleIndex >= SCALES.length;
        if (stage >= scenarios.size()) {
            stage = 0;
            opened = false;
            scaleIndex++;
            if (scaleIndex >= SCALES.length + SMALL.length) {
                finish(mc);
            } else if (scaleIndex < SCALES.length) {
                applyScale(mc, SCALES[scaleIndex]);
            } else if (scaleIndex == SCALES.length) {
                applyScale(mc, 2);
            }
            return;
        }
        Scenario sc = scenarios.get(stage);
        if (!wanted(sc.name())) {
            next();
            return;
        }
        if (!opened) {
            opened = true;
            wait = 0;
            mc.setScreen(sc.make().apply(mc.player.getInventory()));
            alarmSequence(mc.screen, sc.name());
            pointerX = -1000;
            pointerY = -1000;
            resized = false;
            sc.setup().accept(mc.screen);
            Ui.startProbe();
            return;
        }
        if (small) {
            int[] size = SMALL[scaleIndex - SCALES.length];
            Ui.endProbe();
            if (sc.interactive()) {
                next();
                return;
            }
            String at = sc.name() + " @" + size[0] + "x" + size[1];
            if (!resized) {
                resized = true;
                wait = 0;
                mc.screen.resize(mc, size[0], size[1]);
                Ui.startProbe();
                violations.addAll(bounds(at, mc.screen, size[0], size[1]));
                violations.addAll(noBodyScroll(at, mc.screen, size[0] >= 400));
                violations.addAll(guideTextFits(at, mc.screen, size[0] >= 400));
                if (!FLOOR_PICTURES.contains(sc.name())) {
                    Ui.endProbe();
                    next();
                }
                return;
            }
            if (++wait < 4) {
                return;
            }
            violations.addAll(textInsidePanel(at, mc.screen, Ui.endProbe()));
            try {
                Path folder = directory.resolve("floor");
                Files.createDirectories(folder);
                CheckShots.save(mc, folder.resolve(String.format("%dx%d-%s.png", size[0], size[1], sc.name())));
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            next();
            return;
        }
        if (++wait == 5) {
            sc.late().accept(mc.screen);
        }
        if (wait < 9) {
            return;
        }
        int w = mc.getWindow().getGuiScaledWidth(), h = mc.getWindow().getGuiScaledHeight();
        String label = sc.name() + " @scale" + SCALES[scaleIndex];
        violations.addAll(bounds(label, mc.screen, w, h));
        violations.addAll(noBodyScroll(label, mc.screen, true));
        violations.addAll(guideTextFits(label, mc.screen, true));
        violations.addAll(textInsidePanel(label, mc.screen, Ui.endProbe()));
        try {
            Path folder = directory.resolve("scale" + SCALES[scaleIndex]);
            Files.createDirectories(folder);
            CheckShots.save(mc, folder.resolve(String.format("%02d-%s.png", stage, sc.name())));
            if (mc.screen instanceof AbstractContainerScreen<?> a) {
                // for cropping the pictures into before / after sheets
                int k = SCALES[scaleIndex];
                panels.add(String.format("scale%d/%02d-%s.png %d %d %d %d", k, stage, sc.name(), a.getGuiLeft() * k, a.getGuiTop() * k, a.getXSize() * k, a.getYSize() * k));
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        if (scaleIndex == 0 && !sc.interactive()) {
            violations.addAll(accessibility(label, mc.screen));
        }
        next();
    }

    /**
     * For looking at a few screens while working on them: {@code -PbwrGuiScreenOnly=pump,fabricator} runs only the
     * scenarios whose name contains one of the words. The pictures keep the numbers of the whole list. Unset (the
     * check as the gates run it): every scenario.
     */
    private static boolean wanted(String name) {
        String only = System.getProperty("bwr.guiScreenOnly", "");
        if (only.isEmpty()) {
            return true;
        }
        for (String word : only.split(",")) {
            if (name.contains(word.trim())) {
                return true;
            }
        }
        return false;
    }

    /** Removes the pictures of an earlier run, so a folder never mixes two runs. */
    private static void clearPictures() {
        for (int scale : SCALES) {
            Path folder = directory.resolve("scale" + scale);
            if (Files.isDirectory(folder)) {
                try (var files = Files.list(folder)) {
                    for (Path file : (Iterable<Path>) files::iterator) {
                        Files.deleteIfExists(file);
                    }
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            }
        }
    }

    private static void next() {
        stage++;
        opened = false;
    }

    private static void applyScale(Minecraft mc, int scale) {
        mc.options.guiScale().set(scale);
        mc.resizeDisplay();
        LOG.info("GUI SCREEN CHECK: GUI scale {} -> {}x{} scaled", scale, mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
        wait = 0;
    }

    /** Escape closes a machine screen, with an edit box focused or not. */
    private static void escapeCloses(Minecraft mc) {
        Inventory inventory = mc.player.getInventory();
        for (boolean typing : new boolean[]{false, true}) {
            Screen screen = new PumpControlScreen(pump(inventory, false, "rhr"), inventory, t("RHR / LPCI Pump"));
            mc.setScreen(screen);
            if (typing) {
                typeInto(screen, "50");
            }
            screen.keyPressed(256, 0, 0);
            if (mc.screen == screen) {
                violations.add("pump panel: Escape did not close the screen" + (typing ? " while the speed field was focused" : ""));
                mc.setScreen(null);
            }
        }
    }

    /**
     * The book itself: every page of the real book fits its two columns (the layout is the same at every scale, so one
     * pass proves all of them); the arrow keys, the arrows, the ribbon and the contents links turn pages, Next goes on
     * across a chapter's end, Back from the first page goes to the contents, and neither goes past the ends.
     */
    private static void guideTurns(Minecraft mc) {
        Inventory inventory = mc.player.getInventory();
        GuideBook.Book book = GuideClient.loadBook();
        int total = 0;
        for (int c = 0; c < book.chapters().size(); c++) {
            for (int p = 0; p < book.chapters().get(c).pages().size(); p++) {
                total++;
                GuideScreen fit = new GuideScreen(book, inventory, c, p);
                mc.setScreen(fit);
                if (fit.textOverflows()) {
                    violations.add("guide-fit: chapter " + c + " page " + p + " (" + book.chapters().get(c).id() + ") has more text than the two columns hold: " + fit.layoutNote());
                }
            }
        }
        LOG.info("GUI SCREEN CHECK: {} guide pages fit the book", total);

        GuideProgress.forget();
        GuideScreen g = new GuideScreen(book, inventory, -1, 0);
        mc.setScreen(g);
        expectGuide(g, -1, 0, "the contents open at the contents");
        g.keyPressed(263, 0, 0);
        expectGuide(g, -1, 0, "Left on the contents stays on the contents");
        click(g, book.chapters().get(2).title());
        expectGuide(g, 2, 0, "a chapter link on the contents opens that chapter");
        click(g, "Contents");
        expectGuide(g, -1, 0, "the ribbon goes back to the contents");
        g.keyPressed(262, 0, 0);
        expectGuide(g, 0, 0, "Right on the contents opens the first page");
        g.keyPressed(263, 0, 0);
        expectGuide(g, -1, 0, "Left on the first page goes to the contents");
        g.keyPressed(262, 0, 0);
        int pages = book.chapters().get(0).pages().size();
        for (int i = 1; i < pages; i++) {
            g.keyPressed(262, 0, 0);
            expectGuide(g, 0, i, "Right turns to the next page");
        }
        click(g, "Next");
        expectGuide(g, 1, 0, "Next on the last page of a chapter goes on to the next chapter");
        click(g, "Back");
        expectGuide(g, 0, pages - 1, "Back on the first page of a chapter goes to the last page of the one before");
        g.keyPressed(269, 0, 0);
        int lastChapter = book.chapters().size() - 1;
        int lastPage = book.chapters().get(lastChapter).pages().size() - 1;
        expectGuide(g, lastChapter, lastPage, "End opens the last page");
        g.keyPressed(262, 0, 0);
        expectGuide(g, lastChapter, lastPage, "Right on the last page stays there");
        for (GuiEventListener c : g.children()) {
            if (c instanceof net.minecraft.client.gui.components.Button b && b.getMessage().getString().equals("Next")) {
                violations.add("guide-turns: the last page still has a Next arrow");
            }
        }
        g.keyPressed(268, 0, 0);
        expectGuide(g, -1, 0, "Home opens the contents");
        mc.setScreen(null);
    }

    private static void expectGuide(GuideScreen g, int chapter, int page, String what) {
        if (g.chapter() != chapter || g.page() != page) {
            violations.add("guide-turns: " + what + " (wanted chapter " + chapter + " page " + page + ", got " + g.chapter() + " page " + g.page() + ")");
        }
    }

    private static void finish(Minecraft mc) {
        finished = true;
        escapeCloses(mc);
        guideTurns(mc);
        try {
            Files.createDirectories(directory);
            Files.writeString(directory.resolve("violations.txt"), String.join("\n", violations) + "\n");
            Files.writeString(directory.resolve("panels.txt"), String.join("\n", panels) + "\n");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        for (String v : violations) {
            LOG.warn("GUI SCREEN CHECK VIOLATION {}", v);
        }
        boolean lenient = Boolean.getBoolean("bwr.guiCheckLenient");
        if (!violations.isEmpty() && !lenient) {
            BatchCheck.stop(mc);
            throw new AssertionError("GUI SCREEN CHECK FAIL: " + violations.size() + " violations, first: " + violations.get(0));
        }
        mc.setScreen(null);
        LOG.info("GUI SCREEN CHECK {}: {} screens x 3 scales + 2 minimum sizes, {} violations", violations.isEmpty() ? "PASS" : "DONE (lenient)",
                scenarios.size(), violations.size());
        BatchCheck.stop(mc);
    }
}
