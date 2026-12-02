package dev.bwr.mod.gui.client;

import dev.bwr.core.display.DisplayUnits.Quantity;
import dev.bwr.mod.client.DisplayUnitReadouts;
import dev.bwr.mod.gui.TerryTurbineMenu;
import dev.bwr.mod.gui.client.style.BwrButton;
import dev.bwr.mod.gui.client.style.BwrSelector;
import dev.bwr.mod.gui.client.style.BwrEditBox;
import dev.bwr.mod.gui.client.style.BwrStyle;
import dev.bwr.mod.gui.client.style.BwrStyle.Status;
import dev.bwr.mod.gui.client.style.BwrStyle.Type;
import dev.bwr.mod.gui.client.style.Layout;
import dev.bwr.mod.gui.client.style.Ui;
import dev.bwr.mod.gui.client.style.UiElement;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

import java.util.List;
import java.util.Locale;

/**
 * Terry RCIC/HPCI panel, in the pattern of the pump panel. OPERATE: left, the machine as instruments (a RUNNING /
 * STOPPED window, the actual and the target shaft speed as displays, one edgewise meter with the actual speed on its red
 * pointer and the target on its blue bug, a mimic of the steam side and one of the water side, and the readings); right,
 * the controls (the speed demand and a selector switch for run, who controls, and where the water comes from). PORTS:
 * the flange map, one lamp a flange (where each pipe connects, in world coordinates, and whether it is linked).
 */
public final class TerryTurbineScreen extends BwrScreen<TerryTurbineMenu> {
    private static final String[] PORT_NAMES = {"Steam admission", "Steam exhaust", "Water suction", "Water discharge"};
    private static final String[] PORT_PIPES = {"High-pressure steam pipe", "High-pressure steam pipe",
            "Water pipe or Mekanism mechanical pipe", "High-pressure water pipe"};
    private static final String LOCKED = "This is locked because a computer is controlling the turbine. ";
    private static final String TAKE_BACK = "Use the control selector to take control back.";
    private static final int CONTROLS_COLUMN = 176;
    private static final int SELECTOR_HEIGHT = 18;

    private BwrEditBox speed;
    private BwrButton apply;
    private BwrSelector run;
    private BwrSelector control;
    private BwrSelector suction;
    private double displayedTarget = Double.NaN;
    private int tab;

    public TerryTurbineScreen(TerryTurbineMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 392, 224);
    }

    private boolean manual() {
        return menu.present && menu.control != 2;
    }

    @Override
    protected UiElement buildUi() {
        if (speed == null) {
            speed = new BwrEditBox(font, Component.literal("Shaft speed demand in percent"),
                    Component.literal("Type the shaft speed you want as a percentage from 0 to 100, with at most one decimal, then press Enter or Apply."),
                    5, PercentInput.FILTER, this::applySpeed);
            apply = BwrButton.primary("Apply", "Send the typed shaft speed to the turbine.", b -> applySpeed());
            run = new BwrSelector("Turbine", new String[]{"Stop", "Start"},
                    new String[]{"Stop the turbine.", "Start the turbine."},
                    () -> menu.running ? 1 : 0, p -> menu.sendCommand(TerryTurbineMenu.RUN, p));
            control = new BwrSelector("Control", new String[]{"Panel", "Redstone", "Computer"},
                    new String[]{"Control this turbine from this panel.", "Let a redstone signal start and stop this turbine.", "Hand control of this turbine to a computer."},
                    () -> menu.control, p -> menu.sendCommand(TerryTurbineMenu.CONTROL, p));
            suction = new BwrSelector("Water from", new String[]{"Tank / pipe", "Pool"},
                    new String[]{"Take water from the condensate tank or piped supply.", "Take water from the suppression pool."},
                    () -> menu.poolSuction ? 1 : 0, p -> menu.sendCommand(TerryTurbineMenu.SUCTION, p));
        }
        var speeds = Layout.split(BwrStyle.SP1);
        speeds.fixed(Layout.display("State", () -> menu.running ? "Running" : "Stopped", () -> "")
                .lit(() -> menu.running ? Status.NORMAL : Status.OFF), 56);
        speeds.add(Layout.display("Actual", () -> pct(menu.actual), () -> "%").segments(), 1);
        speeds.add(Layout.display("Target", () -> pct(menu.target), () -> "%").segments(), 1);
        // 164 px of instruments, which is what the smallest 16:9 window (427 x 240) leaves a card with the compact padding;
        // while the turbine has not reported, the waiting note takes the place of the last row
        var machine = Layout.card("Turbine and pump",
                Layout.note("Waiting for the turbine to report").status(() -> Status.CAUTION).showIf(() -> !menu.present),
                speeds,
                Layout.gap(1),
                Layout.edgewise("terry-speed", PumpControlScreen.SPEED_SCALE, () -> menu.actual * 100.0, 18, "Shaft speed meter",
                                () -> pct(menu.actual) + " percent, target " + pct(menu.target) + " percent")
                        .demand(() -> menu.target * 100.0).aspect(12)
                        .tip("The shaft speed in percent. The red pointer is the actual speed; the blue marker is the target it is running up or down to."),
                Layout.gap(1),
                // the steam side: from the reactor's steam, through the turbine, to its exhaust
                Layout.mimic(() -> "Steam", () -> "Exhaust", () -> menu.steamFlow > 0.0, BwrStyle.STEAM).turbine()
                        .running(() -> menu.running)
                        .tip(() -> List.of(Component.literal("The steam side: steam comes in at the admission flange, drives the turbine and leaves at the exhaust flange. The pipe is lit while steam flows, the turbine while it runs."))),
                Layout.gap(1),
                // the water side: from the tank or the pool, through the pump the turbine drives, to the discharge
                Layout.mimic(() -> menu.poolSuction ? "Pool" : "Tank / pipe", () -> "Reactor", () -> menu.flow > 0.0, BwrStyle.WATER)
                        .running(() -> menu.running)
                        .tip(() -> List.of(Component.literal("The water side: where the pump takes its water and where it sends it. The pipe is lit while water flows, the pump symbol while the turbine runs."))),
                Layout.gap(1),
                Layout.row("Steam inlet", () -> DisplayUnitReadouts.pressure(Quantity.PRESSURE_GAUGE, menu.inletPressure, 1, false),
                        () -> DisplayUnitReadouts.pressureUnit(Quantity.PRESSURE_GAUGE, menu.inletPressure)).dense()
                        .tip("The steam pressure at the admission flange."),
                Layout.row("Steam exhaust", () -> DisplayUnitReadouts.pressure(Quantity.PRESSURE_GAUGE, menu.exhaustPressure, 1, false),
                        () -> DisplayUnitReadouts.pressureUnit(Quantity.PRESSURE_GAUGE, menu.exhaustPressure)).dense()
                        .tip("The steam pressure at the exhaust flange."),
                Layout.row("Steam used", () -> num(DisplayUnitReadouts.value(Quantity.MASS_FLOW, menu.steamFlow), 2), () -> DisplayUnitReadouts.unit(Quantity.MASS_FLOW)).dense()
                        .tip("How much steam the turbine is drawing."),
                Layout.row("Water flow", () -> num(DisplayUnitReadouts.waterFlow(menu.flow, menu.temperature), 1),
                        () -> DisplayUnitReadouts.unit(Quantity.WATER_FLOW)).dense()
                        .tip("How much water the pump is delivering."),
                Layout.row("Pressure rise", () -> DisplayUnitReadouts.pressure(Quantity.PRESSURE_DIFF, menu.pressure, 1, false),
                        () -> DisplayUnitReadouts.pressureUnit(Quantity.PRESSURE_DIFF, menu.pressure)).dense()
                        .tip("How much pressure the pump adds between its suction and its discharge."),
                Layout.row("Water temperature",
                        () -> Double.isFinite(menu.temperature) ? num(DisplayUnitReadouts.value(Quantity.TEMPERATURE, menu.temperature), 1) : "Unavailable",
                        () -> Double.isFinite(menu.temperature) ? DisplayUnitReadouts.unit(Quantity.TEMPERATURE) : "").dense()
                        .tip("The temperature of the water at the suction.").showIf(() -> menu.present)).compact().liveIf(() -> menu.present);
        var controls = Layout.card("Controls",
                Layout.line(() -> "Speed demand (%)", Type.CAPTION),
                Layout.controls(BwrStyle.SP1).add(speed, 1).fixed(apply, 52),
                Layout.gap(2),
                Layout.note("Turbine"),
                Layout.controls(0).height(SELECTOR_HEIGHT).add(run, 1),
                Layout.gap(2),
                Layout.note("Control from"),
                Layout.controls(0).height(SELECTOR_HEIGHT).add(control, 1),
                Layout.gap(2),
                Layout.note("Water from"),
                Layout.controls(0).height(SELECTOR_HEIGHT).add(suction, 1),
                Layout.gap(2),
                Layout.statusLine(() -> !menu.present ? Status.OFF : readyPorts() == 4 ? Status.NORMAL : Status.CAUTION,
                        () -> readyPorts() + " of 4 ports linked", () -> "")
                        .tip("How many of the four flanges have their pipe. The PORTS tab says which, and where each one is.")).compact();
        var split = Layout.split(BwrStyle.SP2).stackBelow(360);
        split.add(machine, 1);
        split.fixed(controls, CONTROLS_COLUMN);
        var operate = Layout.column(0, split).showIf(() -> tab == 0);
        var ports = Layout.column(BwrStyle.SP2,
                Layout.card("Pipe connections and where they are",
                        new PortRow(0), new PortRow(1), new PortRow(2), new PortRow(3)),
                Layout.note("Each flange takes the pipe named in its tooltip. A port is linked when a route of the right pipe reaches it. "
                        + "The water suction port says it has water when it holds some, and dry or shut when it does not."))
                .showIf(() -> tab == 1);
        return Layout.column(0, operate, ports);
    }

    @Override
    protected UiElement buildTitleItems() {
        return Layout.titleItems(
                Layout.chip(() -> Status.INFO, () -> "Computer in control").showIf(() -> menu.present && menu.control == 2),
                Layout.tabs(new String[]{"OPERATE", "PORTS"},
                        new String[]{"The readings and the controls.", "Where each pipe connects, in world coordinates, and whether it is linked."},
                        () -> tab, i -> tab = i));
    }

    private int readyPorts() {
        int n = 0;
        for (boolean ready : menu.portReady) {
            if (ready) {
                n++;
            }
        }
        return n;
    }

    private Integer percent() {
        return PercentInput.perMille(speed.getValue());
    }

    private void applySpeed() {
        Integer p = percent();
        if (p != null) {
            menu.sendCommand(TerryTurbineMenu.SPEED, p);
        }
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (!speed.isFocused() && Double.compare(displayedTarget, menu.target) != 0) {
            speed.setValue(String.format(Locale.ROOT, "%.1f", menu.target * 100));
            displayedTarget = menu.target;
        }
        boolean manual = manual();
        boolean locked = menu.control == 2;
        String why = !menu.present ? "The turbine has not reported yet, so there is nothing to control. " : locked ? LOCKED : "";
        String back = locked ? TAKE_BACK : "";
        speed.setEditable(manual);
        speed.setInvalid(!speed.getValue().isEmpty() && manual && percent() == null);
        apply.active = manual && percent() != null;
        apply.setTooltipText(!why.isEmpty() ? why + back : percent() == null
                ? "The speed has to be a number from 0 to 100, with at most one decimal." : "Send the typed shaft speed to the turbine.");
        run.active = manual;
        run.setLockedReason(why + back);
        control.active = menu.present;
        control.setLockedReason(why);
        suction.active = manual;
        suction.setLockedReason(why + back);
    }

    /** One flange: its name, its world position (cut with a tooltip if it does not fit) and whether it is linked. */
    private final class PortRow extends UiElement {
        private final int index;
        private boolean cut;

        PortRow(int index) {
            this.index = index;
        }

        @Override
        protected int measure(int width) {
            return BwrStyle.ROW + BwrStyle.SP1;
        }

        private String stateWord() {
            boolean ready = menu.portReady[index];
            return ready ? (index == 2 ? "Has water" : "Linked") : (index == 2 ? "Dry or shut" : "No pipe route");
        }

        @Override
        public void render(GuiGraphics g, int mx, int my) {
            int ty = y + (BwrStyle.ROW - 8) / 2;
            boolean ready = menu.portReady[index];
            Status st = ready ? Status.NORMAL : Status.OFF;
            String word = stateWord();
            int wordW = Ui.width(word, Type.BODY);
            Ui.text(g, PORT_NAMES[index], x, ty, Type.BODY, BwrStyle.TEXT_PRIMARY);
            int stateRight = x + w;
            Ui.textRight(g, word, stateRight, ty, Type.BODY, st.colour);
            Ui.statusIcon(g, stateRight - wordW - BwrStyle.SP1 - BwrStyle.ICON, y + (BwrStyle.ROW - BwrStyle.ICON) / 2, st);
            int coordX = x + 104;
            int coordMax = stateRight - wordW - BwrStyle.SP1 - BwrStyle.ICON - BwrStyle.SP2 - coordX;
            String location = menu.portLocations[index];
            String shown = Ui.fit(location, Type.CAPTION, coordMax);
            cut = !shown.equals(location);
            Ui.text(g, shown, coordX, ty, Type.CAPTION);
        }

        @Override
        public List<Component> tooltipAt(int mx, int my) {
            if (!contains(mx, my)) {
                return List.of();
            }
            return List.of(Component.literal(PORT_NAMES[index] + ": " + menu.portLocations[index]),
                    Component.literal(PORT_PIPES[index]), Component.literal(stateWord()));
        }

        @Override
        public void narrate(List<String> out) {
            out.add(PORT_NAMES[index] + ", " + menu.portLocations[index] + ", " + stateWord());
        }
    }
}
