package dev.bwr.mod.gui.client;

import dev.bwr.core.display.DisplayUnits.Quantity;
import dev.bwr.mod.client.DisplayUnitReadouts;
import dev.bwr.mod.gui.PumpControlMenu;
import dev.bwr.mod.gui.client.style.BwrButton;
import dev.bwr.mod.gui.client.style.BwrEditBox;
import dev.bwr.mod.gui.client.style.BwrSelector;
import dev.bwr.mod.gui.client.style.BwrStyle;
import dev.bwr.mod.gui.client.style.BwrStyle.Status;
import dev.bwr.mod.gui.client.style.BwrStyle.Type;
import dev.bwr.mod.gui.client.style.GaugeArt;
import dev.bwr.mod.gui.client.style.Layout;
import dev.bwr.mod.gui.client.style.UiElement;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

import java.util.Locale;

/**
 * Manual controls for the powered pumps (RHR, LPCS, HPCS, SLC, feed, recirculation and cleanup). Readouts come from the
 * server's pump, not client estimates. Controls lock while a computer holds the pump, and say so.
 *
 * <p>Left, the pump as instruments: a RUNNING / STOPPED window, the actual and the target speed as displays, one
 * edgewise meter with the actual speed on its red pointer and the target on its blue bug, a mimic of where the water
 * comes from and goes, and the readings. Right, the controls: the speed demand, and a selector switch for each thing
 * that has positions (run, who controls, suction, mode). A selector shows every position and raises the one the pump is
 * in; a click on a position asks for that one with the command the old cycle buttons sent.
 */
public class PumpControlScreen extends BwrScreen<PumpControlMenu> {
    private static final String LOCKED = "This is locked because a computer is controlling the pump. ";
    private static final String TAKE_BACK = "Use the control selector to take control back.";
    private static final String NOT_REPORTED = "The pump has not reported yet, so there is nothing to control. ";

    /** 0 to 100 % in 2 % graduations, numbered every 20. */
    static final GaugeArt.Scale SPEED_SCALE = new GaugeArt.Scale(0, 100, 20, 10, 2, 1, Double.NaN, java.util.List.of(), "", "%", "");
    private static final int CONTROLS_COLUMN = 176;
    private static final int SELECTOR_HEIGHT = 18;

    private BwrEditBox speed;
    private BwrButton apply;
    private BwrSelector run;
    private BwrSelector control;
    private BwrSelector controlRecirculation;
    private BwrSelector suction;
    private BwrSelector mode;
    private double displayedTarget = Double.NaN;

    public PumpControlScreen(PumpControlMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 392, 224);
    }

    private boolean cleanup() {
        return menu.drive.contains("RWCU");
    }

    /** Where the water comes from, for the mimic: from the fields the menu already has. */
    private String source() {
        if (menu.recirculation) {
            return "Downcomer";
        }
        if (cleanup()) {
            return "Reactor";
        }
        if (menu.slc) {
            return "Boron tank";
        }
        if (menu.eccs) {
            return menu.poolSuction ? "Pool" : "Tank / pipe";
        }
        return "Condensate";
    }

    /** Where the water goes. */
    private String destination() {
        if (menu.recirculation) {
            return "Core";
        }
        if (cleanup()) {
            return "Cleanup";
        }
        if (menu.rhr) {
            return menu.shutdownCooling ? "RHR HX" : menu.poolCooling ? "Pool" : "Reactor";
        }
        return "Reactor";
    }

    @Override
    protected UiElement buildUi() {
        if (speed == null) {
            speed = new BwrEditBox(font, Component.literal("Speed demand in percent"),
                    Component.literal("Type the speed you want as a percentage from 0 to 100, with at most one decimal, then press Enter or Apply."),
                    6, PercentInput.FILTER, this::applySpeed);
            apply = BwrButton.primary("Apply", "Send the typed speed to the pump.", b -> applySpeed());
            run = new BwrSelector("Pump", new String[]{"Stop", "Start"},
                    new String[]{"Stop the pump.", "Start the pump."},
                    () -> menu.running ? 1 : 0, p -> menu.sendCommand(PumpControlMenu.RUN, p));
            control = new BwrSelector("Control", new String[]{"Panel", "Redstone", "Computer"},
                    new String[]{"Control this pump from this panel.", "Let a redstone signal start and stop this pump.", "Hand control of this pump to a computer."},
                    () -> menu.control, p -> menu.sendCommand(PumpControlMenu.CONTROL, p));
            // a recirculation pump takes no redstone: panel or computer
            controlRecirculation = new BwrSelector("Control", new String[]{"Panel", "Computer"},
                    new String[]{"Control this pump from this panel.", "Hand control of this pump to a computer."},
                    () -> menu.control == 2 ? 1 : 0, p -> menu.sendCommand(PumpControlMenu.CONTROL, p == 1 ? 2 : 0));
            suction = new BwrSelector("Suction", new String[]{"Tank / pipe", "Pool"},
                    new String[]{"Take water from the condensate tank or piped water.", "Take water from the suppression pool."},
                    () -> menu.poolSuction ? 1 : 0, p -> menu.sendCommand(PumpControlMenu.SUCTION, p));
            mode = new BwrSelector("Mode", new String[]{"Inject", "Pool", "Shutdown"},
                    new String[]{"Injection: put water into the reactor.", "Pool cooling: cool the suppression pool through the heat exchangers.",
                            "Shutdown cooling: cool the shut-down reactor through the heat exchanger."},
                    () -> menu.shutdownCooling ? 2 : menu.poolCooling ? 1 : 0, p -> menu.sendCommand(PumpControlMenu.MODE, p));
        }
        var speeds = Layout.split(BwrStyle.SP1);
        speeds.fixed(Layout.display("State", () -> menu.running ? "Running" : "Stopped", () -> "")
                .lit(() -> menu.running ? Status.NORMAL : Status.OFF), 56);
        speeds.add(Layout.display("Actual", () -> pct(menu.actual), () -> "%").segments(), 1);
        speeds.add(Layout.display("Target", () -> pct(menu.target), () -> "%").segments(), 1);
        var status = Layout.card(() -> menu.drive.isEmpty() ? "Pump" : "Pump: " + menu.drive,
                Layout.note("Waiting for the pump to report").status(() -> Status.CAUTION).showIf(() -> !menu.present),
                speeds,
                Layout.gap(2),
                Layout.edgewise("pump-speed", SPEED_SCALE, () -> menu.actual * 100.0, 18, "Speed meter",
                                () -> pct(menu.actual) + " percent, target " + pct(menu.target) + " percent")
                        .demand(() -> menu.target * 100.0).aspect(12)
                        .tip("The pump's speed in percent. The red pointer is the actual speed; the blue marker is the target it is running up or down to."),
                Layout.gap(2),
                Layout.mimic(this::source, this::destination, () -> menu.flow > 0.0, BwrStyle.WATER)
                        .running(() -> menu.running).captions("Suction", "Disch.")
                        .tip(() -> java.util.List.of(Component.literal("Where the water comes from and where it goes. The pipes are lit while water flows, the pump symbol while the pump runs."))),
                Layout.gap(2),
                Layout.row(() -> menu.recirculation ? "Share of core flow" : "Water flow",
                        () -> num(DisplayUnitReadouts.waterFlow(menu.flow, menu.temperature), 1),
                        () -> DisplayUnitReadouts.unit(Quantity.WATER_FLOW)).dense()
                        .tip(() -> java.util.List.of(Component.literal(menu.recirculation
                                ? "How much of the core's circulation this pump supplies."
                                : "How much water the pump is delivering."))),
                Layout.row(() -> menu.recirculation ? "Vessel pressure" : "Pressure rise",
                        () -> DisplayUnitReadouts.pressure(menu.recirculation ? Quantity.PRESSURE_VESSEL : Quantity.PRESSURE_DIFF, menu.pressure, 1, false),
                        () -> DisplayUnitReadouts.pressureUnit(menu.recirculation ? Quantity.PRESSURE_VESSEL : Quantity.PRESSURE_DIFF, menu.pressure)).dense()
                        .tip(() -> java.util.List.of(Component.literal(menu.recirculation
                                ? "The pressure in the reactor vessel."
                                : "How much pressure the pump adds between its suction and its discharge."))),
                Layout.row("Water temperature",
                        () -> Double.isFinite(menu.temperature) ? num(DisplayUnitReadouts.value(Quantity.TEMPERATURE, menu.temperature), 1) : "Unavailable",
                        () -> Double.isFinite(menu.temperature) ? DisplayUnitReadouts.unit(Quantity.TEMPERATURE) : "").dense(),
                Layout.row("Stored energy", () -> big(menu.energy), "FE").dense().showIf(() -> !menu.turbine),
                Layout.row("Inlet buffer",
                        () -> big(DisplayUnitReadouts.value(Quantity.MASS, menu.buffer)) + " / " + big(DisplayUnitReadouts.value(Quantity.MASS, 2000.0)),
                        () -> DisplayUnitReadouts.unit(Quantity.MASS)).dense().showIf(() -> !menu.rhr && !menu.slc && !menu.recirculation && !cleanup()),
                Layout.row("Lube oil", () -> !menu.oilPiped ? "own console" : num(menu.oilPsig, 1) + " psig, " + switch (menu.oilPump) {
                            case "aux" -> "auxiliary pump"; case "shaft" -> "shaft pump"; case "both" -> "both pumps"; default -> "NO PUMP"; }).dense()
                        .status(() -> menu.oilPiped && menu.actual > 0.01 && menu.oilPsig < 15 ? Status.ALARM : Status.NONE)
                        .tip("Piped (Lube Oil Pipe on the blue supply and brown drain connections of the console): oil from the Main Oil Tank through the AC auxiliary oil pump, back to the main turbine's return line. The turbine's own shaft-driven pump carries the bearings from about 86 % speed; below that keep the auxiliary pump running. Nothing changes over for you.")
                        .showIf(() -> menu.rft),
                Layout.row("Bearings", () -> (menu.oilPiped ? num(menu.bearingC, 0) + " \u00B0C, " : "") + (menu.seized ? "SEIZED" : "damage " + num(menu.bearingDamage * 100, 1) + " %")).dense()
                        .status(() -> menu.seized || menu.oilPiped && menu.bearingC > 115 ? Status.ALARM : menu.oilPiped && menu.bearingC > 100 ? Status.CAUTION : Status.NONE)
                        .tip("Bearing metal over 115 C wears; at 100 % damage the shaft seizes. Renew the bearings with a Turbine Rebuild Kit on the stopped turbine.")
                        .showIf(() -> menu.rft && (menu.oilPiped || menu.bearingDamage > 0)),
                Layout.row("Steam", () -> "LP " + num(menu.lpSteam, 1) + ", main " + num(menu.hpSteam, 1) + " kg/s").dense()
                        .tip("Low-pressure steam from the hot reheat line (second inlet flange) is taken first; main steam makes up the rest. The valves in each line are yours.")
                        .showIf(() -> menu.rft && menu.lpPiped),
                Layout.gap(2).showIf(() -> menu.present),
                Layout.note(() -> Words.sentence(menu.connection)).maxLines(2).showIf(() -> menu.present)).liveIf(() -> menu.present);
        var controls = Layout.card("Controls",
                Layout.line(() -> "Speed demand (%)", Type.CAPTION),
                Layout.controls(BwrStyle.SP1).add(speed, 1).fixed(apply, 52),
                Layout.gap(2),
                Layout.note("Pump"),
                Layout.controls(0).height(SELECTOR_HEIGHT).add(run, 1),
                Layout.gap(2),
                Layout.note("Control from"),
                Layout.controls(0).height(SELECTOR_HEIGHT).add(control, 1, () -> !menu.recirculation).add(controlRecirculation, 1, () -> menu.recirculation),
                Layout.gap(2).showIf(() -> menu.eccs && !menu.slc),
                Layout.note("Suction from").showIf(() -> menu.eccs && !menu.slc),
                Layout.controls(0).height(SELECTOR_HEIGHT).add(suction, 1).showIf(() -> menu.eccs && !menu.slc),
                Layout.gap(2).showIf(() -> menu.rhr),
                Layout.note("Mode").showIf(() -> menu.rhr),
                Layout.controls(0).height(SELECTOR_HEIGHT).add(mode, 1).showIf(() -> menu.rhr),
                Layout.gap(2).showIf(() -> menu.slc || !menu.eccs),
                Layout.note("Water comes from the finite boron tank.").showIf(() -> menu.slc),
                Layout.note(() -> menu.recirculation ? "The speed sets how much water the pump circulates."
                        : cleanup() ? "Draws reactor water through the cleanup skid and back."
                        : "Water comes from the tank or the piped supply.")
                        .showIf(() -> !menu.eccs));
        var split = Layout.split(BwrStyle.SP2).stackBelow(360);
        split.add(status, 1);
        split.fixed(controls, CONTROLS_COLUMN);
        return split;
    }

    @Override
    protected UiElement buildTitleItems() {
        return Layout.titleItems(Layout.chip(() -> Status.INFO, () -> "Computer in control").showIf(() -> menu.present && menu.control == 2));
    }

    private Integer percent() {
        return PercentInput.perMille(speed.getValue());
    }

    private void applySpeed() {
        Integer value = percent();
        if (value != null) {
            menu.sendCommand(PumpControlMenu.SPEED, value);
        }
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (!speed.isFocused() && Double.compare(displayedTarget, menu.target) != 0) {
            speed.setValue(String.format(Locale.ROOT, "%.1f", menu.target * 100));
            displayedTarget = menu.target;
        }
        boolean locked = menu.control == 2;
        String why = !menu.present ? NOT_REPORTED : locked ? LOCKED + TAKE_BACK : "";
        speed.setEditable(menu.present && !locked);
        speed.setInvalid(!speed.getValue().isEmpty() && !locked && percent() == null);
        apply.active = menu.present && !locked && percent() != null;
        apply.setTooltipText(!why.isEmpty() ? why
                : percent() == null ? "The speed has to be a number from 0 to 100, with at most one decimal."
                : "Send the typed speed to the pump.");
        run.active = menu.present && !locked;
        run.setLockedReason(why);
        // whoever controls can always be changed: that is how control is taken back from a computer
        control.active = menu.present;
        control.setLockedReason(NOT_REPORTED);
        controlRecirculation.active = menu.present;
        controlRecirculation.setLockedReason(NOT_REPORTED);
        suction.active = menu.present && !locked;
        suction.setLockedReason(why);
        mode.active = menu.present && !locked;
        mode.setLockedReason(why);
    }
}
