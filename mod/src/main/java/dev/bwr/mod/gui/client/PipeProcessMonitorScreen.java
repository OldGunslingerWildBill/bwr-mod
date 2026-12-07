package dev.bwr.mod.gui.client;

import dev.bwr.core.radiation.DoseModel;
import dev.bwr.mod.gui.PipeProcessMonitorMenu;
import dev.bwr.mod.gui.client.style.BwrButton;
import dev.bwr.mod.gui.client.style.BwrEditBox;
import dev.bwr.mod.gui.client.style.BwrStyle;
import dev.bwr.mod.gui.client.style.BwrStyle.Status;
import dev.bwr.mod.gui.client.style.Layout;
import dev.bwr.mod.gui.client.style.UiElement;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

import java.util.Locale;

/**
 * The Pipe Process Monitor: what its detector and thermometer read on the line, the two setpoints and the two flags. Only the
 * setpoints can be changed here; they raise a flag and do nothing else.
 */
public class PipeProcessMonitorScreen extends BwrScreen<PipeProcessMonitorMenu> {
    private static final java.util.function.Predicate<String> NUMBER = s -> s.matches("[0-9]{0,7}(\\.[0-9]{0,3})?");
    private BwrEditBox radiation, temperature;
    private BwrButton applyRadiation, applyTemperature;
    private double shownRadiation = Double.NaN, shownTemperature = Double.NaN;

    public PipeProcessMonitorScreen(PipeProcessMonitorMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 392, 200);
    }

    private static Double parse(String text, double min, double max) {
        try {
            double v = Double.parseDouble(text);
            return Double.isFinite(v) && v >= min && v <= max ? (Double) v : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static int bits(double v) { return Float.floatToIntBits((float) v); }

    private String temperatureText() {
        if (!menu.present || !menu.hasWater || !Double.isFinite(menu.temperatureC)) return "No water";
        return num(menu.temperatureC, 1) + "°C " + num(menu.temperatureC * 9.0 / 5.0 + 32.0, 0) + "°F";
    }

    @Override
    protected UiElement buildUi() {
        if (radiation == null) {
            radiation = new BwrEditBox(font, Component.literal("High radiation setpoint in millisievert per hour"),
                    Component.literal("Type the dose rate in mSv/h (0.001 to 1000000) that raises the high radiation flag, then press Enter or Apply."),
                    11, NUMBER, this::applyRadiation);
            applyRadiation = BwrButton.primary("Apply", "Set the high radiation setpoint.", b -> applyRadiation());
            temperature = new BwrEditBox(font, Component.literal("High temperature setpoint in degrees Celsius"),
                    Component.literal("Type the water temperature in °C (0 to 400) that raises the high temperature flag, then press Enter or Apply."),
                    7, NUMBER, this::applyTemperature);
            applyTemperature = BwrButton.primary("Apply", "Set the high temperature setpoint.", b -> applyTemperature());
        }
        var water = Layout.card("Water in the line",
                Layout.note("Waiting for the monitor to report").status(() -> Status.CAUTION).showIf(() -> !menu.present),
                Layout.row("Temperature", this::temperatureText, "")
                        .status(() -> menu.highTemperature ? Status.ALARM : Status.NONE)
                        .tip("The temperature of the water passing the monitor, from its enthalpy. With no flow it is the water held in the machines on both sides of the line, and is stagnant."),
                Layout.row("Flow", () -> menu.flowing ? num(menu.flowKgPerS, 1) + " kg/s  /  " + num(menu.flowKgPerS * 15.850323, 0) + " gpm" : "No flow", "")
                        .tip("Inferred from water leaving the machines on one side of the line and arriving on the other."),
                Layout.row("Direction", () -> menu.flowing && !menu.towards.isEmpty() ? "towards " + menu.towards : "-", "").dense());
        var rad = Layout.card("Radiation at the pipe",
                Layout.row("Water in the line", () -> menu.reactorLine ? DoseModel.formatRate(menu.lineDose) : "Clean line", "")
                        .status(() -> menu.highRadiation ? Status.ALARM : Status.NONE)
                        .tip("The gamma of the activated crud in reactor coolant, where this line is joined to the reactor and the water is not flowing into it. Other water carries no activity in this plant."),
                Layout.row("Local field", () -> DoseModel.formatRate(menu.fieldDose), "")
                        .tip("The dose rate at the monitor from everything else: steam lines, the vessel, spills, nearby sources, through the blocks between."),
                Layout.row("Total at the detector", () -> DoseModel.formatRate(menu.lineDose + menu.fieldDose), ""));
        var flags = Layout.card("Alarm flags",
                Layout.statusLine(() -> menu.highRadiation ? Status.ALARM : Status.NORMAL, () -> menu.highRadiation ? "HIGH RADIATION (water in line)" : "Water in line: radiation normal", null),
                Layout.statusLine(() -> menu.highTemperature ? Status.ALARM : Status.NORMAL, () -> menu.highTemperature ? "HIGH TEMPERATURE" : "Temperature normal", null),
                Layout.note("The radiation flag trips on the water in the line only, not the local field. Flags are signals; the monitor never acts on the plant."));
        var setpoints = Layout.card("Setpoints",
                Layout.line(() -> "High radiation, water in line (mSv/h)", BwrStyle.Type.CAPTION),
                Layout.controls(BwrStyle.SP1).add(radiation, 1).fixed(applyRadiation, 52),
                Layout.gap(2),
                Layout.line(() -> "High temperature (°C)", BwrStyle.Type.CAPTION),
                Layout.controls(BwrStyle.SP1).add(temperature, 1).fixed(applyTemperature, 52),
                Layout.note(() -> "= " + num(menu.highTemperatureSetpointC * 9.0 / 5.0 + 32.0, 0) + " °F"));
        var left = Layout.column(BwrStyle.SP2, water, rad);
        var right = Layout.column(BwrStyle.SP2, flags, setpoints);
        return Layout.split(BwrStyle.SP2, left, right).stackBelow(360);
    }

    private void applyRadiation() {
        Double v = parse(radiation.getValue(), 0.001, 1.0e6);
        if (v != null) menu.sendCommand(PipeProcessMonitorMenu.SET_RADIATION, bits(v));
    }

    private void applyTemperature() {
        Double v = parse(temperature.getValue(), 0, 400);
        if (v != null) menu.sendCommand(PipeProcessMonitorMenu.SET_TEMPERATURE_C, bits(v));
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (!radiation.isFocused() && Double.compare(shownRadiation, menu.highRadiationSetpoint) != 0) {
            radiation.setValue(String.format(Locale.ROOT, "%s", trim(menu.highRadiationSetpoint)));
            shownRadiation = menu.highRadiationSetpoint;
        }
        if (!temperature.isFocused() && Double.compare(shownTemperature, menu.highTemperatureSetpointC) != 0) {
            temperature.setValue(trim(menu.highTemperatureSetpointC));
            shownTemperature = menu.highTemperatureSetpointC;
        }
        applyRadiation.active = menu.present && parse(radiation.getValue(), 0.001, 1.0e6) != null;
        applyTemperature.active = menu.present && parse(temperature.getValue(), 0, 400) != null;
        radiation.setInvalid(!radiation.getValue().isEmpty() && parse(radiation.getValue(), 0.001, 1.0e6) == null);
        temperature.setInvalid(!temperature.getValue().isEmpty() && parse(temperature.getValue(), 0, 400) == null);
    }

    private static String trim(double v) {
        String s = String.format(Locale.ROOT, "%.3f", v);
        return s.contains(".") ? s.replaceAll("0+$", "").replaceAll("\\.$", "") : s;
    }
}
