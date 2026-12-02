package dev.bwr.mod.gui.client;

import dev.bwr.core.display.DisplayUnits;
import dev.bwr.core.display.DisplayUnits.Quantity;
import dev.bwr.mod.client.DisplayUnitReadouts;
import dev.bwr.mod.gui.CoreMapSnapshot;
import dev.bwr.mod.gui.ReactorPanelMenu;
import dev.bwr.mod.gui.client.style.BwrButton;
import dev.bwr.mod.gui.client.style.BwrStyle;
import dev.bwr.mod.gui.client.style.BwrStyle.Status;
import dev.bwr.mod.gui.client.style.BwrStyle.Type;
import dev.bwr.mod.gui.client.style.Layout;
import dev.bwr.mod.gui.client.style.UiElement;
import dev.bwr.mod.reactor.VesselState;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The control room. A row of annunciator windows over the core map with its two
 * overlays on the left and the plant readouts in the middle (power and pressure
 * as headline displays, the water level on an edgewise meter, the rest in
 * window rows), and the actuators down the right, grouped: scram and reset, the
 * rods, the vessel.
 *
 * <h2>The annunciator windows</h2>
 * Each is lit from the same condition that colours the reading it belongs to
 * (SCRAM from the scram signal and the manual channels, PERIOD from the two
 * period indications and the reactivity: {@link ReactorPeriodAlarm}): they add
 * no data and decide nothing. With
 * the plant healthy the row is dark.
 *
 * <h2>The two overlays</h2>
 * <b>Flux</b> paints each bundle by its share of core power, which is the
 * output of the nodal diffusion solve and therefore shows rod shadowing, the
 * burnup gradient and the hot spot around a stuck rod. <b>Rods</b> paints the
 * rod lattice by insertion, 00 fully in to 48 fully out. They are the same
 * widget on different lattices. <b>Info</b> replaces the map with the planning
 * estimates and the core's condition.
 *
 * <h2>The buttons</h2>
 * Scram is two pushbuttons, one for each trip channel (A and B), as on a real
 * BWR: a press trips its channel, which seals in on the server until Reset, and
 * when both are tripped the scram fires immediately and unconditionally; it is
 * a switch that de-energises the drives, not a request that gets evaluated. Rod motion commands a notch
 * demand and the drives index toward it at their own speed, on their own
 * accumulators, if they have power and water. The head buttons ask the vessel
 * to change state and print the physical reason when it cannot. Nothing on this
 * screen watches a number and acts on it.
 */
public class ReactorPanelScreen extends BwrScreen<ReactorPanelMenu> {

    private enum Overlay {
        FLUX, RODS, INFO
    }

    private static final int READOUT_COLUMN = 128;
    private static final int ACTION_COLUMN = 64;
    /** The panel width from which the level meter has room under its reading (the annunciator row is one line from there). */
    private static final int LEVEL_METER_FROM = 360;
    /** Height of the buttons that have no guard frame: nine of them and the Ack button fit the column. */
    private static final int PLAIN_BUTTON = 16;
    /** Height of the annunciator row, and so of the Ack button that ends it at the top of the button column. */
    private static final int WINDOW_ROW = 12;
    private static final String SCRAM_HELP = "Manual scram, one button for each trip channel. A press trips this channel and it stays tripped (lamp lit) until Reset. "
            + "One channel alone is a half scram and moves nothing; when both are tripped the reactor scrams: power to the drives is cut and every rod goes in at once. Nothing is checked first.";

    /** One manual scram channel tripped, the other not. */
    private boolean halfScram() {
        return menu.scramChannelA != menu.scramChannelB;
    }

    private Overlay overlay = Overlay.FLUX;

    private LatticeGridWidget grid;
    private BwrButton scramA;
    private BwrButton scramB;
    private BwrButton resetScram;
    private BwrButton head;
    private BwrButton refuel;
    private BwrButton rodIn;
    private BwrButton rodOut;
    private BwrButton allIn;
    private BwrButton allOut;

    /** Rod the player last clicked on the rod overlay, or -1 for "all rods". */
    private int selectedRod = -1;

    public ReactorPanelScreen(ReactorPanelMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 384, 224);
    }

    // ---------------------------------------------------------------
    // Widgets and layout
    // ---------------------------------------------------------------

    @Override
    protected UiElement buildUi() {
        if (grid == null) {
            grid = new LatticeGridWidget(0, 0, 100, 84, this::onCellClicked);
            // one pushbutton for each RPS trip channel, as on a real benchboard: a press trips its channel, which seals in on
            // the server (lamp lit), and the reactor scrams when both are tripped. The lamp shows the channel, not the press.
            scramA = BwrButton.danger("Scram A", SCRAM_HELP,
                    b -> menu.sendCommand(ReactorPanelMenu.CMD_SCRAM_CHANNEL, 0)).guarded().lamp(() -> menu.scramChannelA ? Status.ALARM : Status.OFF);
            scramB = BwrButton.danger("Scram B", SCRAM_HELP,
                    b -> menu.sendCommand(ReactorPanelMenu.CMD_SCRAM_CHANNEL, 1)).guarded().lamp(() -> menu.scramChannelB ? Status.ALARM : Status.OFF);
            resetScram = BwrButton.secondary("Reset", "Reset both scram channels and the scram signal, so the rods can be driven out again.",
                    b -> menu.sendCommand(ReactorPanelMenu.CMD_RESET_SCRAM));
            head = BwrButton.secondary("Lift head", "Ask the vessel to take its head off. Unless the server turns on instantHeadRemoval this explains the procedure: stud tensioner, then the reactor building crane.",
                    b -> toggleHead());
            refuel = BwrButton.secondary("Refuel", "Open the refuelling floor. This only works with the vessel head off.",
                    b -> menu.sendCommand(ReactorPanelMenu.CMD_OPEN_REFUELLING));
            rodIn = BwrButton.secondary("Insert rod", "Push the selected rod in by one notch, or every rod if none is selected.",
                    b -> menu.sendCommand(ReactorPanelMenu.CMD_ROD_STEP, selectedRod, -1));
            rodOut = BwrButton.secondary("Pull rod", "Pull the selected rod out by one notch, or every rod if none is selected.",
                    b -> menu.sendCommand(ReactorPanelMenu.CMD_ROD_STEP, selectedRod, 1));
            allIn = BwrButton.secondary("All in", "Tell every rod to go all the way in (notch 00).",
                    b -> menu.sendCommand(ReactorPanelMenu.CMD_ROD_NOTCH, -1, 0));
            allOut = BwrButton.secondary("All out", "Tell every rod to go all the way out (notch 48).",
                    b -> menu.sendCommand(ReactorPanelMenu.CMD_ROD_NOTCH, -1, 48));
        }

        UiElement[] unformed = new UiElement[12];
        for (int i = 0; i < unformed.length; i++) {
            final int index = i;
            unformed[i] = Layout.note(() -> index < menu.statusLines.size() ? menu.statusLines.get(index).getString() : "")
                    .body().showIf(() -> index < menu.statusLines.size());
        }
        var notFormed = Layout.card("Reactor",
                Layout.note(() -> Component.translatable("status.bwr.reactor_controller.reactor_not_formed").getString())
                        .body().status(() -> Status.ALARM));
        var notFormedLines = Layout.column(BwrStyle.SP1, unformed);

        var flux = Layout.split(BwrStyle.SP1);
        flux.add(mapColumn(), 1);
        flux.fixed(readouts(), READOUT_COLUMN);

        Layout.Tiles windows = annunciators();
        var main = Layout.column(2,
                Layout.column(BwrStyle.SP2, notFormed, notFormedLines).showIf(() -> !menu.formed),
                windows.showIf(() -> menu.formed),
                flux.showIf(() -> menu.formed && overlay != Overlay.INFO),
                info().showIf(() -> menu.formed && overlay == Overlay.INFO));

        // Ack ends the annunciator row (the row has no width to give up, so the button heads the column beside it); then
        // three groups, with a demarcation line between them: scram and reset, the rods, the vessel.
        // The two scram buttons keep the full control height for their guard frames; the rest are 16 px so all fit the column.
        var actions = Layout.column(0,
                Layout.controls(0).height(WINDOW_ROW).add(windows.ackButton(), 1, () -> menu.formed),
                Layout.gap(2),
                Layout.controls(0).add(scramA, 1),
                Layout.gap(1),
                Layout.controls(0).add(scramB, 1),
                Layout.gap(1),
                Layout.controls(0).height(PLAIN_BUTTON).add(resetScram, 1),
                Layout.gap(2), Layout.rule(), Layout.gap(2),
                Layout.controls(0).height(PLAIN_BUTTON).add(rodIn, 1),
                Layout.gap(1),
                Layout.controls(0).height(PLAIN_BUTTON).add(rodOut, 1),
                Layout.gap(1),
                Layout.controls(0).height(PLAIN_BUTTON).add(allIn, 1),
                Layout.gap(1),
                Layout.controls(0).height(PLAIN_BUTTON).add(allOut, 1),
                Layout.gap(2), Layout.rule(), Layout.gap(2),
                Layout.controls(0).height(PLAIN_BUTTON).add(head, 1),
                Layout.gap(1),
                Layout.controls(0).height(PLAIN_BUTTON).add(refuel, 1));

        var root = Layout.split(BwrStyle.SP1);
        root.add(main, 1);
        root.fixed(actions, ACTION_COLUMN);
        return root;
    }

    @Override
    protected UiElement buildTitleItems() {
        return Layout.titleItems(
                // the vessel's state: lit while refuelling, dark otherwise
                Layout.chip(() -> menu.vesselState == VesselState.REFUELING ? Status.INFO : Status.NONE, () -> menu.vesselState.getSerializedName())
                        .keepLegend().spoken(() -> "The vessel is in the " + menu.vesselState.getSerializedName() + " state.").showIf(() -> menu.formed),
                Layout.tabs(new String[]{"FLUX", "RODS", "INFO"},
                new String[]{"Colour each fuel bundle by its share of the core's power.",
                        "Show every control rod by how far in it is, from 00 fully in to 48 fully out. Click a rod to select it for the Insert rod and Pull rod buttons.",
                        "Planning estimates, recirculation sizing and the condition of the core."},
                () -> overlay.ordinal(), i -> setOverlay(Overlay.values()[i])));
    }

    private UiElement mapColumn() {
        return Layout.column(BwrStyle.SP1,
                Layout.fill(grid, 60),
                Layout.legend(() -> overlay == Overlay.FLUX ? "Power 0" : "Rod 00 in",
                        () -> overlay == Overlay.FLUX ? "100 %" : "48 out",
                        f -> overlay == Overlay.FLUX ? heatColour(f) : LatticeColours.rod(f))
                        .tip(() -> List.of(Component.literal(overlay == Overlay.FLUX
                                ? "Each bundle's power as a share of the hottest bundle's, from 0 to 100%."
                                : "Dark means the rod is fully in (00). Bright green means it is fully out (48). Amber means it is moving to a new position."))),
                Layout.line(() -> selectedRod < 0 ? "The rod buttons move all rods" : "The rod buttons move rod " + (selectedRod + 1),
                        Type.CAPTION).showIf(() -> overlay == Overlay.RODS));
    }

    /** The annunciator row: dark until a condition holds, then lit in the colour the reading it belongs to takes. */
    private Layout.Tiles annunciators() {
        return Layout.tiles().compact()
                // a window that comes in flashes until Ack is pressed; the controller keeps which are acknowledged, for every player
                .acknowledge(() -> menu.alarmState, () -> menu.sendCommand(ReactorPanelMenu.CMD_ACKNOWLEDGE_ALARMS))
                // red for a scram, amber for a half scram (one manual channel tripped and sealed in, nothing moved yet)
                .add("Scram", () -> alarmStatus(dev.bwr.mod.gui.ReactorAlarmWindows.scram(menu.scramActive, menu.scramChannelA, menu.scramChannelB)),
                        () -> menu.scramActive ? "Scram: a scram is active, so the drives have no power"
                                : halfScram() ? "Half scram: manual scram channel " + (menu.scramChannelA ? "A" : "B") + " is tripped. Nothing has moved; the other button scrams, Reset clears it"
                                : "Scram: no scram is active and neither manual channel is tripped").window(dev.bwr.mod.gui.ReactorAlarmWindows.SCRAM)
                .add("Power", () -> alarmStatus(dev.bwr.mod.gui.ReactorAlarmWindows.power(menu.powerFractionOfRated)), "Power: at or over 105% of rated (red from 120%)").window(dev.bwr.mod.gui.ReactorAlarmWindows.POWER)
                .add("Press", () -> pressureStatus(menu.pressurePsig), "Pressure: the dome is at or over its design limit (red from the code limit)").window(dev.bwr.mod.gui.ReactorAlarmWindows.PRESS)
                .add("Level", () -> alarmStatus(dev.bwr.mod.gui.ReactorAlarmWindows.level(menu.uncoveredFuelFraction)), "Level: some of the fuel is uncovered").window(dev.bwr.mod.gui.ReactorAlarmWindows.LEVEL)
                // lit by a short positive period on either channel, or by prompt criticality: see ReactorPeriodAlarm
                .add("Period", () -> ReactorPeriodAlarm.status(menu.srmPeriodSeconds, menu.irmPeriodSeconds, menu.reactivityDollars),
                        () -> ReactorPeriodAlarm.meaning(menu.srmPeriodSeconds, menu.irmPeriodSeconds, menu.reactivityDollars)).window(dev.bwr.mod.gui.ReactorAlarmWindows.PERIOD)
                .add("Clad T", () -> cladStatus(menu.peakCladTemperatureC), "Cladding temperature: the hottest cladding is past its caution or alarm figure").window(dev.bwr.mod.gui.ReactorAlarmWindows.CLAD)
                .add("Accum", () -> alarmStatus(dev.bwr.mod.gui.ReactorAlarmWindows.accumulators(menu.chargedAccumulators, menu.rodCount)), "Accumulators: not every control rod drive accumulator is charged").window(dev.bwr.mod.gui.ReactorAlarmWindows.ACCUM);
    }

    private UiElement readouts() {
        return Layout.column(0,
                // the two numbers that matter most, as headline displays
                Layout.split(BwrStyle.SP1,
                        Layout.display("Power", () -> pct(menu.powerFractionOfRated), () -> "%").segments()
                                .status(() -> alarmStatus(dev.bwr.mod.gui.ReactorAlarmWindows.power(menu.powerFractionOfRated)))
                                .tip("The reactor's total power as a share of its rated power. It turns amber from 105% and red from 120%. That is only a colour and a shape; nothing trips."),
                        Layout.display("Press.", () -> DisplayUnitReadouts.pressure(Quantity.PRESSURE_GAUGE, menu.pressurePsig, 0, true),
                                        () -> DisplayUnitReadouts.pressureUnit(Quantity.PRESSURE_GAUGE, menu.pressurePsig)).segments()
                                .status(() -> pressureStatus(menu.pressurePsig))
                                .tip(() -> List.of(Component.literal("The pressure in the steam dome. It turns amber from the " + DisplayUnitReadouts.withPressure(Quantity.PRESSURE_GAUGE, 1250.0)
                                        + " design limit and red from the " + DisplayUnitReadouts.withPressure(Quantity.PRESSURE_GAUGE, 1375.0) + " code limit. That is only a colour and a shape.")))),
                Layout.gap(1),
                // the level: its number in a window, and under it the same reading on an edgewise meter (left out where the window is narrow)
                Layout.row("Level", () -> num(DisplayUnitReadouts.value(Quantity.LEVEL, menu.indicatedLevelIn), 1), () -> DisplayUnitReadouts.unit(Quantity.LEVEL)).dense()
                        .status(() -> menu.uncoveredFuelFraction > 0.0 ? Status.ALARM : Status.NONE)
                        .tip("The water level the instruments show. It is red while any fuel is uncovered."),
                Layout.edgewiseSlim("reactor-level", ReactorLevelScale.SCALE, () -> menu.indicatedLevelIn, 12, "Water level meter",
                                () -> num(menu.indicatedLevelIn, 1) + " inches")
                        .tip(ReactorLevelScale.MARKS).showIf(() -> imageWidth >= LEVEL_METER_FROM),
                Layout.gap(1).showIf(() -> imageWidth >= LEVEL_METER_FROM),
                Layout.row("Heat output", () -> big(menu.thermalMW), () -> DisplayUnitReadouts.unit(Quantity.POWER_THERMAL)).dense()
                        .tip("The heat the core is producing, in megawatts thermal."),
                Layout.row("dP/dt", () -> DisplayUnitReadouts.pressureRate(menu.pressureRatePsiPerS, 1), () -> DisplayUnitReadouts.unit(Quantity.PRESSURE_RATE)).dense()
                        .tip(() -> List.of(Component.literal(DisplayUnitReadouts.mode() == DisplayUnits.Mode.SI
                                ? "How fast the dome pressure is rising or falling, in kilopascals per second."
                                : "How fast the dome pressure is rising or falling, in psi per second."))),
                Layout.row("Core flow", () -> pct(menu.coreFlowFraction), "%").dense().tip("The flow of water through the core as a share of its rated flow."),
                Layout.row("Steam flow", () -> DisplayUnitReadouts.massFlow(menu.steamKgPerS), () -> DisplayUnitReadouts.unit(Quantity.MASS_FLOW)).dense().tip("How much steam the reactor is making."),
                // neutronics: the instrument ladder. The count rate is what reads anything at all on a shutdown core, and the
                // two period indications are what the player cross-checks. Neither is coloured: deciding which channel to
                // believe is the job this panel exists to hand them.
                Layout.row("Reactivity", () -> num(menu.reactivityDollars, 2), "$").dense()
                        .status(() -> menu.reactivityDollars >= 1.0 ? Status.ALARM : Status.NONE)
                        .tip("The reactivity in dollars. It is red at or above 1.00, which is prompt critical."),
                Layout.row("SRM rate", () -> sci(menu.srmCountsPerSecond), "cps").dense().tip("The count rate on the source range monitor (SRM), in counts per second."),
                Layout.row("SRM period", () -> periodValue(menu.srmPeriodSeconds), () -> periodUnit(menu.srmPeriodSeconds)).dense()
                        .tip("The period on the source range monitor (SRM). A saturated channel can read a negative period while the core is climbing."),
                Layout.row("IRM period", () -> periodValue(menu.irmPeriodSeconds), () -> periodUnit(menu.irmPeriodSeconds)).dense()
                        .tip("The period on the intermediate range monitor (IRM). Check it against the source range channel."),
                // fuel
                Layout.row("Fuel temp", () -> big(DisplayUnitReadouts.value(Quantity.TEMPERATURE, menu.fuelTemperatureC)), () -> DisplayUnitReadouts.unit(Quantity.TEMPERATURE)).dense().tip("The average temperature of the fuel."),
                Layout.row("Peak clad", () -> big(DisplayUnitReadouts.value(Quantity.TEMPERATURE, menu.peakCladTemperatureC)), () -> DisplayUnitReadouts.unit(Quantity.TEMPERATURE)).dense().status(() -> cladStatus(menu.peakCladTemperatureC))
                        .tip(() -> List.of(Component.literal("The hottest fuel cladding temperature. It turns amber from " + DisplayUnitReadouts.withUnit(Quantity.TEMPERATURE, 1000.0) + " and red from " + DisplayUnitReadouts.withUnit(Quantity.TEMPERATURE, 1200.0) + ", where the zirconium-water reaction starts."))),
                Layout.row("Void", () -> pct(menu.voidFraction), "%").dense().tip("The share of the core's volume that is steam rather than water."),
                Layout.row("Accum.", () -> menu.chargedAccumulators + "/" + menu.rodCount).dense()
                        .status(() -> menu.chargedAccumulators < menu.rodCount ? Status.CAUTION : Status.NORMAL)
                        .tip("How many control rod drive accumulators are charged, out of all the rods. It shows a caution while any is not."));
    }

    /** The planning estimates and the core's condition: what used to be spread over hover regions, as rows with tips. */
    private UiElement info() {
        var c = (java.util.function.Supplier<dev.bwr.mod.gui.ReactorConfigurationInfo>) () -> menu.configuration;
        List<Component> planning = List.of(
                Component.literal("Fuel rating is the reference power times the share of fuel slots that are loaded."),
                Component.literal("Power estimate is the reference power times the smaller of the fuel share and the flow ceiling."),
                Component.literal("The steam equivalent uses the current pressure and feedwater temperature."),
                Component.literal("These are planning estimates, not operating limits."),
                Component.literal("What the reactor really makes depends on the rods, the fuel condition and the water supply."));
        var content = Layout.column(BwrStyle.SP1,
                Layout.section("Fuel and configuration"),
                Layout.row("Fuel bundles", () -> menu.loadedAssemblies + " / " + menu.assemblyCount)
                        .tip(this::fuelTypeTooltip),
                Layout.row("Fuel-loaded rating*", () -> big(c.get().fuelLoadedRatingMW()), () -> DisplayUnitReadouts.unit(Quantity.POWER_THERMAL)).tip(() -> planning),
                Layout.row("Flow-supported power*", () -> big(c.get().flowSupportedMW()), () -> DisplayUnitReadouts.unit(Quantity.POWER_THERMAL)).tip(() -> planning),
                Layout.row("Steam equivalent*", () -> DisplayUnitReadouts.massFlow(c.get().steamEquivalentKgPerS()), () -> DisplayUnitReadouts.unit(Quantity.MASS_FLOW)).tip(() -> planning),
                Layout.row("k-inf", () -> num(menu.aggregateKInf, 4)),
                Layout.row("Decay heat", () -> pct(menu.decayHeatFraction), "%"),
                Layout.section("Recirculation"),
                Layout.row("Jets matched / needed", () -> c.get().matchedJetAssemblies() + " / " + c.get().requiredJets()).tip(this::jetTooltip),
                Layout.row("External / internal pumps installed", () -> c.get().externalPumps() + " / " + c.get().internalPumps()).tip(this::jetTooltip),
                Layout.row("Flow ceiling", () -> pct(c.get().flowCeilingFraction()), "%").tip(this::jetTooltip),
                Layout.row("Flow ceiling mass flow", () -> DisplayUnitReadouts.massFlow(c.get().flowCeilingKgPerS()), () -> DisplayUnitReadouts.unit(Quantity.MASS_FLOW)).tip(this::jetTooltip),
                Layout.row("Vessel interior volume", () -> String.valueOf(c.get().interiorVolume()), "blocks^3").tip(this::volumeTooltip),
                Layout.section("Steam quality and vessel height"),
                Layout.row("Steam moisture", () -> num(100.0 * c.get().steamMoisture(), 2), "%")
                        .status(() -> c.get().steamMoisture() > 0.05 ? Status.ALARM : c.get().steamMoisture() > 0.01 ? Status.CAUTION : Status.NONE).tip(this::separationTooltip),
                Layout.row("Carryunder", () -> num(100.0 * c.get().carryunder(), 2), "%")
                        .status(() -> c.get().carryunder() > 0.03 ? Status.ALARM : c.get().carryunder() > 0.01 ? Status.CAUTION : Status.NONE).tip(this::separationTooltip),
                Layout.row("Separator height", () -> num(100.0 * c.get().separatorRatio(), 0), "% of true").tip(this::separationTooltip),
                Layout.row("Chimney factor", () -> num(c.get().chimneyFactor(), 2), "x").tip(this::separationTooltip),
                Layout.row("Level in band", () -> bandText(c.get().levelBandPosition()))
                        .status(() -> c.get().levelBandPosition() < 0.0 || c.get().levelBandPosition() > 1.0 ? Status.CAUTION : Status.NONE).tip(this::separationTooltip),
                Layout.row("Core foot sat. rise", () -> num(c.get().coreInletSaturationRiseK(), 2), "K").tip(this::separationTooltip),
                Layout.section("Head, studs, dryer and separators"),
                Layout.note(() -> menu.internalsSummary.getString()).body()
                        .status(() -> menu.internalsOut == 0 ? Status.NORMAL : Status.CAUTION),
                Layout.section("Cavity seal and well"),
                Layout.note(() -> menu.cavity.known() ? menu.cavity.seal().getString() : "The seal has not been surveyed yet.")
                        .body().status(() -> !menu.cavity.known() ? Status.NONE : menu.cavity.present() ? Status.NORMAL : Status.CAUTION),
                Layout.row("Water over the flange", () -> num(DisplayUnitReadouts.value(Quantity.VOLUME, menu.cavity.wellWaterM3()), 1), () -> DisplayUnitReadouts.unit(Quantity.VOLUME)).tip(() -> cavityTooltip()),
                Layout.row("Level over the flange", () -> num(DisplayUnitReadouts.value(Quantity.LENGTH, menu.cavity.riseM()), 2), () -> DisplayUnitReadouts.unit(Quantity.LENGTH)).tip(() -> cavityTooltip()),
                Layout.row("Well capacity", () -> num(DisplayUnitReadouts.value(Quantity.VOLUME, menu.cavity.wellCapacityM3()), 1), () -> DisplayUnitReadouts.unit(Quantity.VOLUME)).tip(() -> cavityTooltip()),
                Layout.row(() -> menu.cavity.spillsToDrywell() ? "Leak to the drywell" : "Overflow onto the floor", () -> DisplayUnitReadouts.massFlow(menu.cavity.spillKgPerS()), () -> DisplayUnitReadouts.unit(Quantity.MASS_FLOW))
                        .status(() -> menu.cavity.spillKgPerS() > 0 ? Status.CAUTION : Status.NONE).tip(() -> cavityTooltip()),
                Layout.row("Cavity drain flow", () -> DisplayUnitReadouts.massFlow(menu.cavity.drainFlowKgPerS()), () -> DisplayUnitReadouts.unit(Quantity.MASS_FLOW))
                        .status(() -> menu.cavity.drainFlowKgPerS() > 0 ? Status.NORMAL : Status.NONE).tip(() -> cavityTooltip())
                        .showIf(() -> !menu.cavity.drains().isEmpty()),
                drainLine(0), drainLine(1), drainLine(2), drainLine(3),
                Layout.section("Flooding the well"),
                Layout.note(() -> menu.cavity.known() ? floodHeadline() : "The seal has not been surveyed yet.").body()
                        .status(() -> !menu.cavity.known() ? Status.NONE : floodReady() ? Status.NORMAL : Status.CAUTION).tip(() -> floodTooltip()),
                floodLine(0), floodLine(1), floodLine(2), floodLine(3), floodLine(4), floodLine(5), floodLine(6),
                floodLine(7), floodLine(8), floodLine(9), floodLine(10), floodLine(11), floodLine(12), floodLine(13),
                fillLine(0), fillLine(1), fillLine(2), fillLine(3),
                Layout.section("Drives and pumps"),
                Layout.row("Drives powered", () -> String.valueOf(menu.poweredDrives)),
                Layout.row("Drives with water", () -> String.valueOf(menu.waterSuppliedDrives)),
                Layout.row("Pumps", () -> String.valueOf(menu.pumpCount)),
                Layout.section("Core condition"),
                Layout.row("Average burnup", () -> big(menu.averageBurnup), "MWd/t"),
                Layout.row("Effective beta", () -> num(menu.betaEffective, 5)),
                Layout.row("Xenon", () -> pct(menu.xenonFraction), "%"),
                Layout.row("Xenon worth", () -> num(menu.xenonWorthDkK * 100.0, 2), "% dk/k"),
                Layout.row("Xenon, hottest cell", () -> num(menu.xenonCellPeaking, 2), "x the average"),
                Layout.row("Samarium worth", () -> num(menu.samariumWorthDkK * 100.0, 2), "% dk/k"),
                Layout.row("Samarium inventory", () -> pct(menu.samariumFraction), "% of equilibrium"),
                Layout.row("APRM average power", () -> num(menu.aprmPercent, 1), "%"),
                Layout.row("Oxidation", () -> pct(menu.oxidationFraction), "%")
                        .status(() -> menu.oxidationFraction > 0 ? Status.CAUTION : Status.NONE),
                Layout.row("Hydrogen", () -> num(DisplayUnitReadouts.value(Quantity.MASS, menu.hydrogenKg), 1), () -> DisplayUnitReadouts.unit(Quantity.MASS)),
                Layout.row("Uncovered fuel", () -> pct(menu.uncoveredFuelFraction), "%")
                        .status(() -> menu.uncoveredFuelFraction > 0 ? Status.CAUTION : Status.NONE),
                Layout.row("Spray ring complete", () -> pct(menu.sprayRingCompleteness), "%"),
                Layout.section("Water chemistry"),
                Layout.row("Conductivity", () -> num(menu.conductivity, 3), "uS/cm")
                        .status(() -> menu.conductivity > 10 ? Status.ALARM : menu.conductivity > 1 ? Status.CAUTION : Status.NONE).tip(this::chemistryTooltip),
                Layout.row("Crud in the coolant", () -> num(menu.crudG, 2), "g").tip(this::chemistryTooltip),
                Layout.row("Crud activity", () -> String.format(java.util.Locale.ROOT, "%.2e", menu.crudBq), "Bq")
                        .status(() -> menu.crudGammaW > 5 ? Status.CAUTION : Status.NONE).tip(this::chemistryTooltip),
                Layout.row("Crud gamma power", () -> num(menu.crudGammaW, 3), "W").tip(this::chemistryTooltip),
                Layout.row("Structural corrosion wear", () -> num(100 * menu.structuralWear, 3), "% of life")
                        .status(() -> menu.structuralWear > 0 ? Status.CAUTION : Status.NONE).tip(this::chemistryTooltip),
                Layout.row("Cladding corrosion wear", () -> num(100 * menu.claddingWear, 3), "% of life")
                        .status(() -> menu.claddingWear > 0 ? Status.CAUTION : Status.NONE).tip(this::chemistryTooltip),
                Layout.row("Cleanup heat loss", () -> num(menu.cleanupHeatMW, 2), "MW").tip(this::chemistryTooltip),
                Layout.row("Cleanup blowdown", () -> num(DisplayUnitReadouts.value(Quantity.MASS_FLOW, menu.cleanupBlowdown), 1), () -> DisplayUnitReadouts.unit(Quantity.MASS_FLOW)).tip(this::chemistryTooltip),
                Layout.section("Pressure boundary"),
                Layout.note("No pipe breaks.").body().showIf(() -> menu.boundaryLines.isEmpty()),
                boundaryLine(0), boundaryLine(1), boundaryLine(2), boundaryLine(3),
                boundaryLine(4), boundaryLine(5), boundaryLine(6), boundaryLine(7),
                Layout.section("Live output"),
                Layout.row("Heat output / steam flow", () -> big(menu.thermalMW) + " / " + DisplayUnitReadouts.massFlow(menu.steamKgPerS)
                        + (DisplayUnitReadouts.mode() == DisplayUnits.Mode.METRIC ? "" : " " + DisplayUnitReadouts.unit(Quantity.MASS_FLOW))),
                Layout.note("* These are planning estimates. Hover over a row to see how it is worked out."));
        return Layout.card("", Layout.scrollArea(60, content));
    }

    private List<Component> chemistryTooltip() {
        return List.of(
                Component.literal("Conductivity rises slowly with feedwater impurity, condenser in-leakage and corrosion, and falls only as the reactor water cleanup system removes impurity through its stainless steel nanofilter."),
                Component.literal("Above 1 uS/cm (the action level) it adds slow structural and fuel-cladding corrosion wear; above 10 uS/cm is the usual shutdown limit. Nothing here trips or isolates anything."),
                Component.literal("Crud is corrosion product circulating with the water. In the core it picks up activity, and that activity is a radiation source around the coolant lines."),
                Component.literal("Cleanup removes crud and dissolved ions with the nanofilter and (if the loop has exchangers) takes heat from the vessel net of its regenerative exchanger; blowdown takes water out of the vessel to a tank or condenser."));
    }

    private boolean floodReady() {
        for (var c : menu.cavity.flood()) {
            if (c.markEnum() == dev.bwr.mod.reactor.FloodReadiness.Mark.FAIL) return false;
        }
        return !menu.cavity.flood().isEmpty();
    }

    private String floodHeadline() {
        int fails = 0;
        for (var c : menu.cavity.flood()) {
            if (c.markEnum() == dev.bwr.mod.reactor.FloodReadiness.Mark.FAIL) fails++;
        }
        return fails == 0 ? "Every check passes: the well floods as you put water in."
                : fails + (fails == 1 ? " check fails" : " checks fail") + ": the lines marked FAIL say why and where.";
    }

    /** One line of the flood checklist: PASS, FAIL or INFO, and the reason in the player's words. */
    private UiElement floodLine(int index) {
        return Layout.note(() -> {
                    if (index >= menu.cavity.flood().size()) return "";
                    var c = menu.cavity.flood().get(index);
                    return c.markEnum().name() + "  " + c.text().getString();
                })
                .body()
                .status(() -> index >= menu.cavity.flood().size() ? Status.NONE
                        : switch (menu.cavity.flood().get(index).markEnum()) {
                            case PASS -> Status.NORMAL;
                            case FAIL -> Status.CAUTION;
                            case INFO -> Status.INFO;
                        })
                .tip(() -> floodTooltip())
                .showIf(() -> index < menu.cavity.flood().size());
    }

    /** One cavity fill port: where it is and what its line is doing. */
    private UiElement fillLine(int index) {
        return Layout.note(() -> {
                    if (index >= menu.cavity.fills().size()) return "";
                    var f = menu.cavity.fills().get(index);
                    String head = "Fill port at " + f.x() + ", " + f.y() + ", " + f.z() + ": " + f.stateText().getString();
                    return f.flowKgPerS() > 0 || f.headM() > 0
                            ? head + " " + num(DisplayUnitReadouts.value(Quantity.MASS_FLOW, f.flowKgPerS()), 0) + " " + DisplayUnitReadouts.unit(Quantity.MASS_FLOW) + ", head " + num(DisplayUnitReadouts.value(Quantity.LENGTH, f.headM()), 2) + " " + DisplayUnitReadouts.unit(Quantity.LENGTH) + ", valve " + num(f.opening() * 100.0, 0) + "% open."
                            : head;
                })
                .body()
                .status(() -> index >= menu.cavity.fills().size() ? Status.NONE
                        : menu.cavity.fills().get(index).flowKgPerS() > 0 ? Status.NORMAL : Status.INFO)
                .showIf(() -> index < menu.cavity.fills().size());
    }

    private List<Component> floodTooltip() {
        return List.of(
                Component.literal("What flooding the well needs, checked now: the head off, the studs bare, a cavity seal round the vessel and a well whose wall is closed up to the flange."),
                Component.literal("Then water going in faster than it leaves: your feed, condensate or RHR (LPCI) pumps, or a Cavity Fill Port in the well wall fed by a pump or by gravity from a higher Condensate Storage Tank through a Motor-Operated Water Valve."),
                Component.literal("Water leaving into the drywell means there is no usable well; over the top means the well is full. Nothing here acts: it only says what is so."));
    }

    /** One cavity drain port: where it is, what its line is doing now, and what it passes. */
    private UiElement drainLine(int index) {
        return Layout.note(() -> {
                    if (index >= menu.cavity.drains().size()) return "";
                    var d = menu.cavity.drains().get(index);
                    String head = "Drain port at " + d.x() + ", " + d.y() + ", " + d.z() + ": " + d.stateText().getString();
                    return d.flowKgPerS() > 0 || d.headM() > 0
                            ? head + " " + num(DisplayUnitReadouts.value(Quantity.MASS_FLOW, d.flowKgPerS()), 0) + " " + DisplayUnitReadouts.unit(Quantity.MASS_FLOW) + ", " + num(DisplayUnitReadouts.value(Quantity.LENGTH, d.depthM()), 2) + " " + DisplayUnitReadouts.unit(Quantity.LENGTH) + " over the sill, valve " + num(d.opening() * 100.0, 0) + "% open."
                            : head;
                })
                .body()
                .status(() -> index >= menu.cavity.drains().size() ? Status.NONE
                        : menu.cavity.drains().get(index).flowKgPerS() > 0 ? Status.NORMAL : Status.CAUTION)
                .showIf(() -> index < menu.cavity.drains().size());
    }

    private List<Component> cavityTooltip() {
        return List.of(
                Component.literal("The cavity seal bridges the open vessel's flange to the wall of the reactor well, so water raised over the flange stays above the drywell."),
                Component.literal("It forms where a wall is touching or one block away all round the vessel, at the highest such row from the flange down to a third of the vessel's height."),
                Component.literal("Water over the flange fills the annulus down to the seal, then the well. Without a seal it leaks into the drywell and the level holds at the flange."),
                Component.literal("Nothing floods by itself: the feed, condensate and residual heat removal pumps you run are what raise the water."),
                Component.literal("A cavity drain port in the well wall or floor lowers it by gravity, through a motor-operated water valve and a pipe to a Condensate Storage Tank, down to the port's sill."));
    }

    /** One pressure-boundary break or seal: alarm while it is open to the vessel, caution while it is isolated. */
    private UiElement boundaryLine(int index) {
        return Layout.note(() -> index < menu.boundaryLines.size() ? menu.boundaryLines.get(index).getString() : "")
                .body()
                .status(() -> index >= menu.boundaryLineStates.length ? Status.NONE
                        : switch (menu.boundaryLineStates[index]) { case 2 -> Status.ALARM; case 1 -> Status.CAUTION; default -> Status.NONE; })
                .showIf(() -> index < menu.boundaryLines.size());
    }

    private List<Component> fuelTypeTooltip() {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal("The fuel loaded; the Flux tab shows each bundle."));
        if (menu.map != null) {
            var counts = new java.util.LinkedHashMap<String, Integer>();
            for (int i = 0; i < menu.map.coreSlotCount; i++) {
                if (menu.map.isOccupied(i)) {
                    counts.merge(menu.map.fuelTypeName(i), 1, Integer::sum);
                }
            }
            counts.forEach((name, count) -> lines.add(Component.literal(count + " x " + name)));
        }
        return lines;
    }

    private List<Component> jetTooltip() {
        var c = menu.configuration;
        return List.of(
                Component.literal("Each jet needs a matching jet assembly on the opposite side of the vessel."),
                Component.literal("Place the bases 1 or 2 blocks above the bottom shell, facing each other."),
                Component.literal("Each external recirculation pump (RCP) supports up to " + dev.bwr.core.flow.RecirculationSizing.JETS_PER_EXTERNAL_PUMP + " normal jet assemblies."),
                Component.literal("The targets assume normal jets and external pumps at full speed."),
                Component.literal("For full flow you need about " + c.requiredExternalPumps() + " external pumps with jets, or "
                        + (int) Math.ceil(c.requiredJets() / dev.bwr.core.flow.RecirculationSizing.INTERNAL_PUMP_UNITS) + " internal pumps (RIPs)."),
                Component.literal("Internal pumps need valid floor mounts and FE; hold one to see where it can be mounted."),
                Component.literal("Jets without a match: " + c.unmatchedJetAssemblies() + ". Internal pumps: " + c.internalPumps() + "."),
                Component.literal("Core flow needed: " + big(c.requiredFlowKgPerS()) + " kg/s"),
                Component.literal("Core flow now: " + big(menu.coreFlowKgPerS) + " kg/s"));
    }

    /** Where the water stands between the low level scram (L3) and the high level trip (L8) that bound the separators' band. */
    private static String bandText(double position) {
        if (position < 0.0) return "Low, " + num(-100.0 * position, 0) + "% under";
        if (position > 1.0) return "High, " + num(100.0 * (position - 1.0), 0) + "% over";
        return num(100.0 * position, 0) + "% of band";
    }

    private List<Component> separationTooltip() {
        var c = menu.configuration;
        return List.of(
                Component.literal("Steam moisture is the water the steam carries to the turbine (carryover). A true-scale vessel in its band gives 0.1%."),
                Component.literal("Carryunder is the steam the separators send down with the water. It thins the downcomer and cuts the core inlet subcooling."),
                Component.literal("A shorter vessel squashes its separators and dryer, so both rise. Separator height is the drawn height over Columbia's proportions."),
                Component.literal("The band runs from L3 (540.5 in) to L8 (582 in). Above it water is carried over; below it steam is carried under."),
                Component.literal("The chimney factor is natural circulation against the 17x17x28 reference: taller is stronger, up to a cap."),
                Component.literal("The saturation rise is how much hotter the water boils at the foot of the core, from the water standing over it."),
                Component.literal("Wet steam lowers the turbine's output and wears its blades. Nothing trips; these are readings."));
    }

    private List<Component> volumeTooltip() {
        var c = menu.configuration;
        return List.of(
                Component.literal("This is the whole inside of the vessel (width times height times depth), not counting the shell."),
                Component.literal("The jets needed are 12 times the cube root of (volume divided by 200), rounded up to pairs."),
                Component.literal("It is sized by geometry, so lowering the water level does not lower the target."),
                Component.literal("Water: " + big(menu.coolantTemperatureC) + " C. Inlet subcooling: " + big(c.inletSubcoolingKJPerKg()) + " kJ/kg."));
    }

    private void setOverlay(Overlay next) {
        overlay = next;
        grid.setSelected(-1);
        selectedRod = -1;
    }

    private void onCellClicked(int cell) {
        selectedRod = overlay == Overlay.RODS ? cell : -1;
    }

    private void toggleHead() {
        VesselState next = menu.vesselState == VesselState.REFUELING
                ? VesselState.SHUTDOWN
                : VesselState.REFUELING;
        menu.sendCommand(ReactorPanelMenu.CMD_SET_VESSEL_STATE, next.ordinal());
    }

    // ---------------------------------------------------------------

    @Override
    protected void containerTick() {
        super.containerTick();
        head.setMessage(Component.literal(menu.vesselState == VesselState.REFUELING ? "Seat head" : "Lift head"));
        head.setTooltipText(menu.vesselState == VesselState.REFUELING
                ? "The head is off. Unless the server turns on instantHeadRemoval this explains how it goes back on: the crane sets it, then the stud tensioner brings the studs to load."
                : "The head is on. Unless the server turns on instantHeadRemoval this explains how it comes off: depressurise, detension the studs, lift it with the crane.");
        grid.setCells(overlay == Overlay.FLUX ? fluxCells() : rodCells());
    }

    @Override
    protected boolean batchedDrawing() {
        return true;
    }

    @Override
    protected List<Component> hoverTooltip() {
        return menu.formed && overlay != Overlay.INFO ? grid.hoverTooltip() : List.of();
    }

    private static String capitalised(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String periodValue(double seconds) {
        // Steady flux is a legitimately infinite period, so "inf" is a reading and not an error.
        if (Double.isNaN(seconds) || Double.isInfinite(seconds) || Math.abs(seconds) > 9999.0) {
            return "inf";
        }
        return num(seconds, 1);
    }

    private static String periodUnit(double seconds) {
        return periodValue(seconds).equals("inf") ? "" : "s";
    }

    // -----------------------------------------------------------------
    // Overlays
    // -----------------------------------------------------------------

    private LatticeGridWidget.Cells fluxCells() {
        CoreMapSnapshot map = menu.map;
        if (map == null) {
            return null;
        }
        // The snapshot never changes once it is read, and these cells are rebuilt every client tick, so each cell's
        // colour is worked out once here rather than on every frame.
        final int[] colours = new int[map.coreSlotCount];
        for (int cell = 0; cell < colours.length; cell++) {
            colours[cell] = map.isInsert(cell) ? LatticeColours.INSERT
                    : !map.isOccupied(cell) ? LatticeColours.EMPTY : heatColour(map.relativeFlux[cell]);
        }
        return new LatticeGridWidget.Cells() {
            @Override
            public int count() {
                return map.coreSlotCount;
            }

            @Override
            public int latticeWidth() {
                return map.latticeWidth;
            }

            @Override
            public int latticeIndex(int cell) {
                return map.latticeIndex[cell];
            }

            @Override
            public int colour(int cell) {
                return colours[cell];
            }

            @Override
            public List<Component> tooltip(int cell) {
                List<Component> out = new ArrayList<>();
                if (map.isInsert(cell)) {
                    return map.insertTooltip(cell);
                }
                if (!map.isOccupied(cell)) {
                    out.add(Component.literal("Position " + cell + ": empty"));
                    return out;
                }
                out.add(Component.literal(String.format(Locale.ROOT,
                        "Position %d - %s", cell, map.fuelTypeName(cell))));
                out.add(Component.literal(String.format(Locale.ROOT,
                        "%.2f MW  (%.0f%% of the hottest bundle)",
                        map.assemblyThermalMW(cell), map.relativeFlux[cell] * 100.0)));
                out.add(Component.literal(String.format(Locale.ROOT,
                        "burnup %,.0f MWd/t   k-inf %.4f",
                        map.burnupMwdPerTonne[cell], map.kInf[cell])));
                return out;
            }
        };
    }

    /** Sparse physical CRD positions supplied by the server, with stable blade IDs. */
    private LatticeGridWidget.Cells rodCells() {
        // Capture the arrays, not the menu fields. readSnapshot reallocates
        // both on every snapshot, this closure is rebuilt only once per client
        // tick, and LatticeGridWidget iterates count() every frame — so reading
        // menu.rodNotchLabels[cell] live meant that a vessel rebuilt smaller by
        // another player threw ArrayIndexOutOfBoundsException out of the render
        // loop, where nothing catches it, and took the client down. The flux
        // overlay captures its CoreMapSnapshot for the same reason.
        final int[] notch = menu.rodNotchLabels;
        final int[] demand = menu.rodDemandLabels;
        final int count = Math.min(notch.length, demand.length);
        if (count == 0) {
            return null;
        }

        final int columns = Math.max(1, menu.rodsPerX);
        final int[] indices = menu.rodLatticeIndices;
        if (indices.length != count) {
            return null;
        }

        final int[] colours = new int[count];
        for (int cell = 0; cell < count; cell++) {
            colours[cell] = demand[cell] != notch[cell] ? LatticeColours.MOVING : LatticeColours.rod(notch[cell] / 48.0);
        }
        return new LatticeGridWidget.Cells() {
            @Override
            public int count() {
                return count;
            }

            @Override
            public int latticeWidth() {
                return columns;
            }

            @Override
            public int latticeIndex(int cell) {
                // Explicit floor position: compact layouts have empty corner cells.
                return indices[cell];
            }

            @Override
            public int colour(int cell) {
                return colours[cell];
            }

            @Override
            public List<Component> tooltip(int cell) {
                return List.of(
                        Component.literal(String.format(Locale.ROOT, "Rod %d at notch %02d",
                                cell + 1, notch[cell])),
                        Component.literal(String.format(Locale.ROOT,
                                "demanded %02d   (00 fully inserted, 48 fully withdrawn)",
                                demand[cell])));
            }
        };
    }
}
