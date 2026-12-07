package dev.bwr.mod.gui.client;

import dev.bwr.mod.gui.LubeOilPipeMonitorMenu;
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
 * The Lube Oil Pipe Monitor: what the oil line it sits in reads (inferred from the oil equipment the line reaches), the two setpoints and the
 * two flags. Only the setpoints can be changed here; they raise a flag and do nothing else.
 */
public class LubeOilPipeMonitorScreen extends BwrScreen<LubeOilPipeMonitorMenu> {
    private static final java.util.function.Predicate<String> NUMBER = s -> s.matches("[0-9]{0,4}(\\.[0-9]{0,3})?");
    private BwrEditBox temperature, pressure;
    private BwrButton applyTemperature, applyPressure;
    private double shownTemperature = Double.NaN, shownPressure = Double.NaN;

    public LubeOilPipeMonitorScreen(LubeOilPipeMonitorMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 392, 190);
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
        if (!menu.present || !menu.hasOil || !Double.isFinite(menu.temperatureC)) return "No oil";
        return num(menu.temperatureC, 1) + "°C " + num(menu.temperatureC * 9.0 / 5.0 + 32.0, 0) + "°F";
    }

    private String pressureText() {
        if (!menu.present || !menu.pressureKnown || !Double.isFinite(menu.psig)) return "No supply";
        return num(menu.psig, 1) + " psig";
    }

    private String flowText() {
        if (!menu.present || !menu.pressureKnown || !Double.isFinite(menu.flow)) return "-";
        return num(menu.flow * 100.0, 0) + " % of rated";
    }

    @Override
    protected UiElement buildUi() {
        if (temperature == null) {
            temperature = new BwrEditBox(font, Component.literal("High oil temperature setpoint in degrees Celsius"),
                    Component.literal("Type the oil temperature in °C (0 to 150) that raises the high temperature flag, then press Enter or Apply."),
                    7, NUMBER, this::applyTemperature);
            applyTemperature = BwrButton.primary("Apply", "Set the high oil temperature setpoint.", b -> applyTemperature());
            pressure = new BwrEditBox(font, Component.literal("Low oil pressure setpoint in psig"),
                    Component.literal("Type the oil pressure in psig (0 to 50) under which the low pressure flag is raised, then press Enter or Apply."),
                    7, NUMBER, this::applyPressure);
            applyPressure = BwrButton.primary("Apply", "Set the low oil pressure setpoint.", b -> applyPressure());
        }
        var oil = Layout.card("Oil in the line",
                Layout.note("Waiting for the monitor to report").status(() -> Status.CAUTION).showIf(() -> !menu.present),
                Layout.row("Temperature", this::temperatureText, "")
                        .status(() -> menu.highTemperature ? Status.ALARM : Status.NONE)
                        .tip("Inferred, not measured in the pipe: the oil temperature of the Main Oil Tanks this line reaches (else of the sections it feeds). The plant keeps one oil temperature per tank."),
                Layout.row("Pressure", this::pressureText, "")
                        .status(() -> menu.lowPressure ? Status.ALARM : Status.NONE)
                        .tip("Inferred, not measured in the pipe: the bearing supply header pressure of the sections and tank discharges this line reaches, the highest of them. A pipe has no pressure drop in this plant. A return, suction or fill line has no pressure reading."),
                Layout.row("Flow", this::flowText, "")
                        .tip("Inferred: the oil the pumps deliver to the supply this line reaches, as a share of the flow the bearings need at rated speed (the highest of the supplies reached)."),
                Layout.row("Reaches", () -> menu.present ? menu.tanks + " oil tank(s), " + menu.sections + " section(s) with oil" : "-", "").dense());
        var flags = Layout.card("Alarm flags",
                Layout.statusLine(() -> menu.highTemperature ? Status.ALARM : Status.NORMAL, () -> menu.highTemperature ? "HIGH OIL TEMPERATURE" : "Oil temperature normal", null),
                Layout.statusLine(() -> menu.lowPressure ? Status.ALARM : Status.NORMAL,
                        () -> menu.lowPressure ? "LOW OIL PRESSURE" : menu.pressureKnown ? "Oil pressure normal" : "Oil pressure: no reading on this line", null),
                Layout.note("A stopped plant has no oil pressure, so the low pressure flag is up while the pumps are off. Flags are signals; the monitor never acts on the plant."));
        var setpoints = Layout.card("Setpoints",
                Layout.line(() -> "High oil temperature (°C)", BwrStyle.Type.CAPTION),
                Layout.controls(BwrStyle.SP1).add(temperature, 1).fixed(applyTemperature, 52),
                Layout.note(() -> "= " + num(menu.highTemperatureSetpointC * 9.0 / 5.0 + 32.0, 0) + " °F"),
                Layout.gap(2),
                Layout.line(() -> "Low oil pressure (psig)", BwrStyle.Type.CAPTION),
                Layout.controls(BwrStyle.SP1).add(pressure, 1).fixed(applyPressure, 52));
        var left = Layout.column(BwrStyle.SP2, oil);
        var right = Layout.column(BwrStyle.SP2, flags, setpoints);
        return Layout.split(BwrStyle.SP2, left, right).stackBelow(360);
    }

    private void applyTemperature() {
        Double v = parse(temperature.getValue(), 0, 150);
        if (v != null) menu.sendCommand(LubeOilPipeMonitorMenu.SET_TEMPERATURE_C, bits(v));
    }

    private void applyPressure() {
        Double v = parse(pressure.getValue(), 0, 50);
        if (v != null) menu.sendCommand(LubeOilPipeMonitorMenu.SET_PRESSURE, bits(v));
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (!temperature.isFocused() && Double.compare(shownTemperature, menu.highTemperatureSetpointC) != 0) {
            temperature.setValue(trim(menu.highTemperatureSetpointC));
            shownTemperature = menu.highTemperatureSetpointC;
        }
        if (!pressure.isFocused() && Double.compare(shownPressure, menu.lowPressureSetpointPsig) != 0) {
            pressure.setValue(trim(menu.lowPressureSetpointPsig));
            shownPressure = menu.lowPressureSetpointPsig;
        }
        applyTemperature.active = menu.present && parse(temperature.getValue(), 0, 150) != null;
        applyPressure.active = menu.present && parse(pressure.getValue(), 0, 50) != null;
        temperature.setInvalid(!temperature.getValue().isEmpty() && parse(temperature.getValue(), 0, 150) == null);
        pressure.setInvalid(!pressure.getValue().isEmpty() && parse(pressure.getValue(), 0, 50) == null);
    }

    private static String trim(double v) {
        String s = String.format(Locale.ROOT, "%.3f", v);
        return s.contains(".") ? s.replaceAll("0+$", "").replaceAll("\\.$", "") : s;
    }
}
