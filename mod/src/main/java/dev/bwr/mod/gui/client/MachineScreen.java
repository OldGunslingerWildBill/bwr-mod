package dev.bwr.mod.gui.client;

import dev.bwr.core.offgas.OffGasSystem;
import dev.bwr.core.radiation.DoseModel;
import dev.bwr.mod.containment.ContainmentEquipmentBlockEntity;
import dev.bwr.mod.gui.MachineMenu;
import dev.bwr.mod.gui.MachineMenu.Panel;
import dev.bwr.mod.gui.client.style.BwrButton;
import dev.bwr.mod.gui.client.style.BwrEditBox;
import dev.bwr.mod.gui.client.style.BwrSelector;
import dev.bwr.mod.gui.client.style.BwrStyle;
import dev.bwr.mod.gui.client.style.BwrStyle.Status;
import dev.bwr.mod.gui.client.style.Layout;
import dev.bwr.mod.gui.client.style.UiElement;
import dev.bwr.mod.offgas.CarPumpBlockEntity;
import dev.bwr.mod.power.LubeOilValveBlock;
import dev.bwr.mod.radiation.AreaRadiationMonitorBlockEntity;
import dev.bwr.mod.recovery.FissionGasStationBlockEntity;
import dev.bwr.mod.rods.RodWorthMinimizerBlockEntity;
import dev.bwr.mod.water.MotorOperatedWaterValveBlockEntity;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * The screen of every machine of {@link MachineMenu}: its readings in cards and its switches, laid out per kind of machine
 * ({@link Panel}). It shows what the menu's snapshot says and sends the switch the player turned; it decides nothing, and no
 * control here acts unless the player turns it.
 */
public class MachineScreen extends BwrScreen<MachineMenu> {
    private static final Predicate<String> NUMBER = s -> s.matches("[0-9]{0,7}(\\.[0-9]{0,3})?");

    /** Every control of the screen: all are dead until the machine has reported. */
    private final List<AbstractWidget> controls = new ArrayList<>();
    private UiElement body;
    private FractionSlider slider;
    private BwrEditBox setpoint;
    private BwrButton apply, take;
    private double shownSetpoint = Double.NaN;

    public MachineScreen(MachineMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, width(menu.panel), height(menu.panel));
    }

    private static int width(Panel panel) {
        // Two cards side by side need the 400 px a 427 px wide window still gives; one card needs less.
        return switch (panel) {
            case CONTAINMENT_VENT, LUBE_OIL_VALVE -> 320;
            default -> 400;
        };
    }

    private static int height(Panel panel) {
        return switch (panel) {
            case FEEDWATER_HEATER, MSR, WATER_VALVE -> 216;
            default -> 184;
        };
    }

    private static String t(String key, Object... args) {
        return I18n.get(key, args);
    }

    private String yes(boolean value) {
        return t(value ? "gui.bwr.machine.yes" : "gui.bwr.machine.no");
    }

    private double v(String key) {
        double n = menu.v(key);
        return Double.isNaN(n) ? 0.0 : n;
    }

    private boolean on(String key) {
        return menu.on(key);
    }

    private <W extends AbstractWidget> W control(W widget) {
        controls.add(widget);
        return widget;
    }

    /** A two-position switch for an on/off order: off on the left, on on the right. */
    private BwrSelector onOff(String name, String off, String on, String offTip, String onTip, String signal, String command) {
        return control(new BwrSelector(name, new String[] {off, on}, new String[] {offTip, onTip},
                () -> on(signal) ? 1 : 0, p -> menu.send(command, p)));
    }

    @Override
    protected UiElement buildUi() {
        if (body == null) {
            body = switch (menu.panel) {
                case CAR_PUMP -> carPump();
                case SJAE -> sjae();
                case OFF_GAS -> offGas();
                case FEEDWATER_HEATER -> heater();
                case MSR -> msr();
                case FISSION_GAS -> gasStation();
                case HYDROGEN_RECOMBINER -> recombiner();
                case NITROGEN_SUPPLY -> nitrogen();
                case CONTAINMENT_VENT -> vent();
                case WATER_VALVE -> waterValve();
                case LUBE_OIL_VALVE -> oilValve();
                case ROD_WORTH_MINIMIZER -> minimizer();
                case AREA_RADIATION_MONITOR -> monitor();
            };
        }
        return Layout.column(BwrStyle.SP2,
                Layout.note(t("gui.bwr.machine.waiting")).body().status(() -> Status.CAUTION).showIf(() -> !menu.present),
                body);
    }

    // ---------------------------------------------------------------
    // Condenser air removal and off-gas
    // ---------------------------------------------------------------

    private String dischargeTo(String flow) {
        return !(v(flow) > 0) ? "-" : t(on("to_off_gas") ? "gui.bwr.machine.air.to_bed" : "gui.bwr.machine.air.to_atmosphere");
    }

    private UiElement carPump() {
        var run = onOff(t("gui.bwr.machine.car.switch"), t("gui.bwr.machine.stop"), t("gui.bwr.machine.start"),
                t("gui.bwr.machine.car.stop_tip"), t("gui.bwr.machine.car.start_tip"), "running", "run");
        var pump = Layout.card(t("gui.bwr.machine.car.pump"),
                Layout.row(t("gui.bwr.machine.switch"), () -> t(on("running") ? "gui.bwr.machine.on" : "gui.bwr.machine.off"))
                        .status(() -> on("running") ? Status.NORMAL : Status.OFF),
                Layout.meter(t("gui.bwr.machine.car.speed"), () -> v("speed"), () -> on("running") && v("speed") < 0.999 ? Status.CAUTION : Status.NONE,
                        () -> pct(v("speed")) + " %").label(t("gui.bwr.machine.car.speed"))
                        .tip(t("gui.bwr.machine.car.speed_tip", big(CarPumpBlockEntity.FE_PER_TICK))),
                Layout.row(t("gui.bwr.machine.air.removed"), () -> num(v("pulled_air"), 2), "g/s"),
                Layout.row(t("gui.bwr.machine.energy"), () -> big(v("energy_fe")), "FE"));
        var discharge = Layout.card(t("gui.bwr.machine.air.discharge"),
                Layout.row(t("gui.bwr.machine.air.goes_to"), () -> dischargeTo("pulled_air"))
                        .tip(t("gui.bwr.machine.air.goes_to_tip")),
                Layout.row(t("gui.bwr.machine.air.vented"), () -> sci(v("vented_bq")), "Bq")
                        .tip(t("gui.bwr.machine.air.vented_tip")),
                Layout.controls(BwrStyle.SP1).add(run, 1));
        return Layout.column(BwrStyle.SP2,
                Layout.statusLine(() -> !on("running") ? Status.OFF : !on("connected") || !(v("speed") > 0) ? Status.CAUTION : Status.NORMAL,
                        () -> t(!on("running") ? "gui.bwr.machine.car.stopped" : !on("connected") ? "gui.bwr.machine.air.not_connected"
                                : !(v("speed") > 0) ? "gui.bwr.machine.car.no_power" : "gui.bwr.machine.car.running"), null),
                Layout.split(BwrStyle.SP2, pump, discharge).stackBelow(300));
    }

    private UiElement sjae() {
        var steam = Layout.card(t("gui.bwr.machine.sjae.steam"),
                Layout.row(t("gui.bwr.machine.sjae.pressure"), () -> num(v("motive_pressure"), 0), "psig"),
                Layout.row(t("gui.bwr.machine.sjae.flow"), () -> num(v("motive_flow"), 2), "kg/s")
                        .tip(t("gui.bwr.machine.sjae.flow_tip")));
        var air = Layout.card(t("gui.bwr.machine.air.discharge"),
                Layout.row(t("gui.bwr.machine.air.removed"), () -> num(v("ejected_air"), 2), "g/s"),
                Layout.row(t("gui.bwr.machine.air.goes_to"), () -> dischargeTo("ejected_air"))
                        .tip(t("gui.bwr.machine.air.goes_to_tip")),
                Layout.row(t("gui.bwr.machine.air.vented"), () -> sci(v("vented_bq")), "Bq")
                        .tip(t("gui.bwr.machine.air.vented_tip")));
        return Layout.column(BwrStyle.SP2,
                Layout.statusLine(() -> on("connected") && v("motive_flow") > 0 ? Status.NORMAL : Status.CAUTION,
                        () -> t(!on("connected") ? "gui.bwr.machine.air.not_connected"
                                : v("motive_flow") > 0 ? "gui.bwr.machine.sjae.ejecting" : "gui.bwr.machine.sjae.no_steam"), null),
                Layout.split(BwrStyle.SP2, steam, air).stackBelow(300),
                Layout.note(t("gui.bwr.machine.sjae.note")));
    }

    private UiElement offGas() {
        var recombiner = onOff(t("gui.bwr.machine.off_gas.recombiner"), t("gui.bwr.machine.off"), t("gui.bwr.machine.on"),
                t("gui.bwr.machine.off_gas.recombiner_off_tip"), t("gui.bwr.machine.off_gas.recombiner_on_tip"), "recombiner", "recombiner");
        var activity = Layout.card(t("gui.bwr.machine.off_gas.activity"),
                Layout.row(t("gui.bwr.machine.off_gas.inlet"), () -> sci(v("inlet_rate")), "Bq/s")
                        .tip(t("gui.bwr.machine.off_gas.inlet_tip")),
                Layout.row(t("gui.bwr.machine.off_gas.inlet_uci"), () -> grouped(v("inlet_uci"), 0), "µCi/s"),
                Layout.row(t("gui.bwr.machine.off_gas.held"), () -> sci(v("held")), "Bq"),
                Layout.row(t("gui.bwr.machine.off_gas.stack"), () -> sci(v("stack_rate")), "Bq/s")
                        .tip(t("gui.bwr.machine.off_gas.stack_tip")),
                Layout.row(t("gui.bwr.machine.off_gas.stack_total"), () -> sci(v("stack_total")), "Bq"));
        var gases = Layout.card(t("gui.bwr.machine.off_gas.gases"),
                Layout.meter(t("gui.bwr.machine.off_gas.hydrogen"), () -> v("hydrogen") / OffGasSystem.PERMANENT_BUFFER_KG, null,
                        () -> num(v("hydrogen"), 2) + " kg").label(t("gui.bwr.machine.off_gas.hydrogen")),
                Layout.meter(t("gui.bwr.machine.off_gas.oxygen"), () -> v("oxygen") / OffGasSystem.PERMANENT_BUFFER_KG, null,
                        () -> num(v("oxygen"), 2) + " kg").label(t("gui.bwr.machine.off_gas.oxygen")),
                Layout.meter(t("gui.bwr.machine.krypton"), () -> v("krypton") / OffGasSystem.NOBLE_BUFFER_MB, null,
                        () -> big(v("krypton")) + " mB").label(t("gui.bwr.machine.krypton")),
                Layout.meter(t("gui.bwr.machine.xenon"), () -> v("xenon") / OffGasSystem.NOBLE_BUFFER_MB, null,
                        () -> big(v("xenon")) + " mB").label(t("gui.bwr.machine.xenon")),
                Layout.controls(BwrStyle.SP1).add(recombiner, 1));
        return Layout.column(BwrStyle.SP2,
                Layout.split(BwrStyle.SP2, activity, gases).stackBelow(360),
                Layout.note(t("gui.bwr.machine.off_gas.note")));
    }

    // ---------------------------------------------------------------
    // Feedwater heating
    // ---------------------------------------------------------------

    private UiElement service() {
        var service = onOff(t("gui.bwr.machine.heating.service"), t("gui.bwr.machine.heating.out"), t("gui.bwr.machine.heating.in"),
                t("gui.bwr.machine.heating.out_tip"), t("gui.bwr.machine.heating.in_tip"), "in_service", "in_service");
        return Layout.controls(BwrStyle.SP1).add(service, 1);
    }

    private UiElement piped(String label, String signal) {
        return Layout.row(label, () -> t(on(signal) ? "gui.bwr.machine.piped" : "gui.bwr.machine.not_piped"))
                .status(() -> on(signal) ? Status.NORMAL : Status.CAUTION)
                .tip(t("gui.bwr.machine.heating.drain_piped_tip"));
    }

    /** A steam valve in the outlet line, shown only while there is one that is not wide open. */
    private boolean valveInLine() {
        return menu.has("valve_opening") && (v("valve_opening") < 1.0 || v("valve_bypass_flow") > 0);
    }

    private UiElement valveRow() {
        return Layout.row(t("gui.bwr.machine.heating.valve"), () -> num(100 * v("valve_opening"), 0), "%")
                .tip(t("gui.bwr.machine.heating.valve_tip"))
                .showIf(this::valveInLine);
    }

    private UiElement heldBackRow() {
        return Layout.row(t("gui.bwr.machine.heating.held_back"), () -> num(v("valve_bypass_flow"), 1), "kg/s")
                .status(() -> v("valve_bypass_flow") > 0 ? Status.CAUTION : Status.NONE)
                .tip(t("gui.bwr.machine.heating.held_back_tip"))
                .showIf(this::valveInLine);
    }

    /** The machine's own line about its outlets and where they go: one line, the whole of it in the tooltip. */
    private UiElement drainLine() {
        return Layout.note(() -> menu.text(0)).maxLines(1).showIf(() -> !menu.text(0).isEmpty());
    }

    private String heaterStatus() {
        return switch ((int) v("problem")) {
            case 1 -> t("gui.bwr.machine.heater.unformed");
            case 2 -> t("gui.bwr.machine.heater.no_reactor");
            case 3 -> t("gui.bwr.machine.heater.no_stage");
            case 4 -> t("gui.bwr.machine.heater.out_of_service");
            case 5 -> t("gui.bwr.machine.heater.no_steam");
            default -> v("stage") >= 0 ? t("gui.bwr.machine.heater.in_service_stage", (int) v("stage") + 1) : t("gui.bwr.machine.heater.in_service");
        };
    }

    private UiElement heater() {
        var water = Layout.card(t("gui.bwr.machine.heater.feedwater"),
                Layout.row(t("gui.bwr.machine.heater.inlet"), () -> num(v("inlet_temperature"), 1), "\u00B0C"),
                Layout.row(t("gui.bwr.machine.heater.outlet"), () -> num(v("outlet_temperature"), 1), "\u00B0C"),
                Layout.row(t("gui.bwr.machine.heater.ttd"), () -> num(v("ttd"), 1), "\u00B0C")
                        .tip(t("gui.bwr.machine.heater.ttd_tip")),
                Layout.row(t("gui.bwr.machine.heater.dca"), () -> num(v("dca"), 1), "\u00B0C")
                        .tip(t("gui.bwr.machine.heater.dca_tip")),
                Layout.row(t("gui.bwr.machine.heater.shell_pressure"), () -> num(v("shell_pressure"), 0), "psia"),
                Layout.meter(t("gui.bwr.machine.heater.level"), () -> v("shell_level"), null,
                        () -> num(100 * v("shell_level"), 0) + " %").label(t("gui.bwr.machine.heater.level"))
                        .tip(t("gui.bwr.machine.heater.level_tip")));
        var steam = Layout.card(t("gui.bwr.machine.heater.steam"),
                Layout.row(t("gui.bwr.machine.heater.extraction"), () -> num(v("extraction_flow"), 1), "kg/s"),
                Layout.row(t("gui.bwr.machine.heater.supply"), () -> num(100 * v("steam_supply"), 0), "%")
                        .tip(t("gui.bwr.machine.heater.supply_tip")),
                Layout.row(t("gui.bwr.machine.heating.cascade_in"), () -> num(v("drain_in_flow"), 1), "kg/s")
                        .tip(t("gui.bwr.machine.heating.cascade_in_tip")),
                Layout.row(t("gui.bwr.machine.heating.cascade_out"), () -> num(v("drain_flow"), 1), "kg/s")
                        .tip(t("gui.bwr.machine.heating.cascade_out_tip")),
                valveRow(),
                heldBackRow(),
                piped(t("gui.bwr.machine.heating.drain_piped"), "drain_piped"));
        return Layout.column(BwrStyle.SP2,
                Layout.statusLine(() -> v("problem") == 0 ? Status.NORMAL : v("problem") == 4 ? Status.OFF : Status.CAUTION, this::heaterStatus, null),
                Layout.split(BwrStyle.SP2, water, steam).stackBelow(360),
                service(),
                drainLine());
    }

    private UiElement msr() {
        var steam = Layout.card(t("gui.bwr.machine.msr.steam"),
                Layout.row(t("gui.bwr.machine.msr.quality_in"), () -> num(v("inlet_quality"), 1), "%"),
                Layout.row(t("gui.bwr.machine.msr.quality_out"), () -> num(v("outlet_quality"), 2), "%")
                        .tip(t("gui.bwr.machine.msr.quality_tip")),
                Layout.row(t("gui.bwr.machine.msr.temperature_in"), () -> num(v("inlet_temperature"), 0), "\u00B0C"),
                Layout.row(t("gui.bwr.machine.msr.temperature_out"), () -> num(v("outlet_temperature"), 0), "\u00B0C"),
                Layout.row(t("gui.bwr.machine.msr.separated"), () -> num(v("separated_flow"), 1), "kg/s"));
        var reheater = Layout.card(t("gui.bwr.machine.msr.reheater"),
                Layout.row(t("gui.bwr.machine.msr.heating_source"), () -> t(!on("heating_steam_piped") ? "gui.bwr.machine.msr.source_none"
                                : on("live_steam") ? "gui.bwr.machine.msr.source_live" : "gui.bwr.machine.msr.source_extraction"))
                        .status(() -> on("heating_steam_piped") ? Status.NONE : Status.CAUTION)
                        .tip(t("gui.bwr.machine.msr.heating_source_tip")),
                Layout.row(t("gui.bwr.machine.msr.heating_flow"), () -> num(v("reheat_steam_flow"), 1), "kg/s"),
                Layout.row(t("gui.bwr.machine.msr.duty"), () -> num(v("reheat_power"), 1), "MW"),
                Layout.row(t("gui.bwr.machine.msr.reheater_outlet"), () -> num(v("reheater_outlet_flow"), 1), "kg/s")
                        .tip(t("gui.bwr.machine.msr.reheater_outlet_tip")),
                valveRow(),
                heldBackRow(),
                piped(t("gui.bwr.machine.heating.drain_piped"), "drain_piped"));
        return Layout.column(BwrStyle.SP2,
                Layout.statusLine(() -> !on("in_service") ? Status.OFF : on("working") ? Status.NORMAL : Status.INFO,
                        () -> t(!on("in_service") ? "gui.bwr.machine.msr.out_of_service" : on("working") ? "gui.bwr.machine.msr.working" : "gui.bwr.machine.msr.idle"), null),
                Layout.split(BwrStyle.SP2, steam, reheater).stackBelow(360),
                service(),
                drainLine());
    }

    // ---------------------------------------------------------------
    // Fission gas, containment atmosphere
    // ---------------------------------------------------------------

    private UiElement gasStation() {
        take = control(BwrButton.secondary(t("gui.bwr.machine.gas.take"), t("gui.bwr.machine.gas.take_tip"), b -> menu.send("take", 1)));
        var draw = Layout.card(t("gui.bwr.machine.gas.draw"),
                Layout.meter(t("gui.bwr.machine.gas.progress"), () -> v("progress"), null, () -> num(100 * v("progress"), 0) + " %")
                        .label(t("gui.bwr.machine.gas.progress")),
                Layout.row(t("gui.bwr.machine.energy"), () -> big(v("energy_fe")), "FE")
                        .tip(t("gui.bwr.machine.gas.energy_tip", big(FissionGasStationBlockEntity.FE_PER_TICK))),
                Layout.controls(BwrStyle.SP1).add(take, 1));
        var held = Layout.card(t("gui.bwr.machine.gas.held"),
                Layout.meter(t("gui.bwr.machine.krypton"), () -> v("krypton") / FissionGasStationBlockEntity.BUFFER_MB, null,
                        () -> big(v("krypton")) + " mB").label(t("gui.bwr.machine.krypton")),
                Layout.meter(t("gui.bwr.machine.xenon"), () -> v("xenon") / FissionGasStationBlockEntity.BUFFER_MB, null,
                        () -> big(v("xenon")) + " mB").label(t("gui.bwr.machine.xenon")),
                Layout.note(t("gui.bwr.machine.gas.held_note")));
        return Layout.column(BwrStyle.SP2,
                Layout.statusLine(() -> menu.present && !on("mekanism") ? Status.CAUTION : switch ((int) v("state")) {
                            case 1 -> on("working") ? Status.NORMAL : Status.CAUTION;
                            case 2 -> Status.INFO;
                            case 3 -> Status.CAUTION;
                            default -> Status.OFF;
                        },
                        () -> t(menu.present && !on("mekanism") ? "gui.bwr.machine.gas.no_mekanism" : switch ((int) v("state")) {
                            case 1 -> on("working") ? "gui.bwr.machine.gas.drawing" : "gui.bwr.machine.gas.no_power";
                            case 2 -> "gui.bwr.machine.gas.degassed";
                            case 3 -> "gui.bwr.machine.gas.refused";
                            default -> "gui.bwr.machine.gas.empty";
                        }), null),
                Layout.split(BwrStyle.SP2, draw, held).stackBelow(300));
    }

    private UiElement recombiner() {
        var unit = Layout.card(t("gui.bwr.machine.recombiner.unit"),
                Layout.row(t("gui.bwr.machine.in_room"), () -> yes(on("in_room")))
                        .status(() -> on("in_room") ? Status.NORMAL : Status.CAUTION),
                Layout.row(t("gui.bwr.machine.recombiner.chimney"), () -> yes(on("chimney_clear")))
                        .status(() -> on("chimney_clear") ? Status.NORMAL : Status.CAUTION),
                Layout.row(t("gui.bwr.machine.recombiner.starts_at"), () -> num(v("start_percent"), 1), "%")
                        .tip(t("gui.bwr.machine.recombiner.starts_at_tip")));
        var room = Layout.card(t("gui.bwr.machine.recombiner.room"),
                Layout.row(t("gui.bwr.machine.recombiner.count"), () -> menu.has("recombiners") ? num(v("recombiners"), 0) : "-"),
                Layout.row(t("gui.bwr.machine.recombiner.rate"), () -> menu.has("removal_rate") ? num(v("removal_rate"), 2) : "-", "kg/h"),
                Layout.row(t("gui.bwr.machine.recombiner.hydrogen"), () -> menu.has("hydrogen") ? num(v("hydrogen"), 2) : "-", "%")
                        .status(() -> menu.has("hydrogen") && v("hydrogen") >= v("start_percent") ? Status.CAUTION : Status.NONE),
                Layout.row(t("gui.bwr.machine.recombiner.oxygen"), () -> menu.has("oxygen") ? num(v("oxygen"), 2) : "-", "%"));
        return Layout.column(BwrStyle.SP2,
                Layout.statusLine(() -> on("working") ? Status.NORMAL : Status.CAUTION,
                        () -> t(on("working") ? "gui.bwr.machine.recombiner.working" : !on("in_room") ? "gui.bwr.machine.not_in_room"
                                : "gui.bwr.machine.recombiner.blocked"), null),
                Layout.split(BwrStyle.SP2, unit, room).stackBelow(300),
                Layout.note(t("gui.bwr.machine.recombiner.note")));
    }

    private UiElement nitrogen() {
        var run = onOff(t("gui.bwr.machine.nitrogen.switch"), t("gui.bwr.machine.stop"), t("gui.bwr.machine.start"),
                t("gui.bwr.machine.nitrogen.stop_tip"), t("gui.bwr.machine.nitrogen.start_tip"), "demand", "active");
        var supply = Layout.card(t("gui.bwr.machine.nitrogen.supply"),
                Layout.row(t("gui.bwr.machine.switch"), () -> t(on("demand") ? "gui.bwr.machine.on" : "gui.bwr.machine.off"))
                        .status(() -> on("demand") ? Status.NORMAL : Status.OFF),
                Layout.row(t("gui.bwr.machine.nitrogen.supplied"), () -> yes(on("supplied")))
                        .status(() -> on("supplied") ? Status.NORMAL : Status.CAUTION)
                        .tip(t("gui.bwr.machine.nitrogen.supplied_tip")),
                Layout.row(t("gui.bwr.machine.in_room"), () -> yes(on("in_room")))
                        .status(() -> on("in_room") ? Status.NORMAL : Status.CAUTION),
                Layout.row(t("gui.bwr.machine.energy"), () -> big(v("energy_fe")), "FE"));
        var gas = Layout.card(t("gui.bwr.machine.nitrogen.gas"),
                Layout.meter(t("gui.bwr.machine.nitrogen.canister"), () -> v("nitrogen_canister") / 100.0,
                        () -> v("nitrogen_canister") <= 0 && v("nitrogen_gas_mb") <= 0 ? Status.CAUTION : Status.NONE,
                        () -> num(v("nitrogen_canister"), 0) + " %").label(t("gui.bwr.machine.nitrogen.canister"))
                        .tip(t("gui.bwr.machine.nitrogen.canister_tip")),
                Layout.meter(t("gui.bwr.machine.nitrogen.piped_gas"), () -> v("nitrogen_gas_mb") / ContainmentEquipmentBlockEntity.GAS_CAPACITY_MB, null,
                        () -> big(v("nitrogen_gas_mb")) + " mB").label(t("gui.bwr.machine.nitrogen.piped_gas"))
                        .tip(t("gui.bwr.machine.nitrogen.piped_gas_tip")),
                Layout.controls(BwrStyle.SP1).add(run, 1));
        return Layout.column(BwrStyle.SP2,
                Layout.statusLine(() -> on("active") ? Status.NORMAL : on("demand") || !on("in_room") ? Status.CAUTION : Status.OFF,
                        () -> t(on("active") ? "gui.bwr.machine.nitrogen.running" : !on("in_room") ? "gui.bwr.machine.not_in_room"
                                : on("demand") ? "gui.bwr.machine.nitrogen.starved" : "gui.bwr.machine.nitrogen.stopped"), null),
                Layout.split(BwrStyle.SP2, supply, gas).stackBelow(300));
    }

    private UiElement vent() {
        var open = onOff(t("gui.bwr.machine.vent.switch"), t("gui.bwr.machine.close"), t("gui.bwr.machine.open"),
                t("gui.bwr.machine.vent.close_tip"), t("gui.bwr.machine.vent.open_tip"), "demand", "active");
        var valve = Layout.card(t("gui.bwr.machine.vent.valve"),
                Layout.row(t("gui.bwr.machine.vent.demand"), () -> t(on("demand") ? "gui.bwr.machine.open" : "gui.bwr.machine.close"))
                        .status(() -> on("demand") ? Status.INFO : Status.OFF),
                Layout.row(t("gui.bwr.machine.vent.venting"), () -> yes(on("active")))
                        .status(() -> on("active") ? Status.CAUTION : Status.NONE)
                        .tip(t("gui.bwr.machine.vent.venting_tip")),
                Layout.row(t("gui.bwr.machine.vent.powered"), () -> yes(on("supplied")))
                        .status(() -> on("supplied") ? Status.NORMAL : Status.CAUTION),
                Layout.row(t("gui.bwr.machine.energy"), () -> big(v("energy_fe")), "FE"),
                Layout.row(t("gui.bwr.machine.in_room"), () -> yes(on("in_room")))
                        .status(() -> on("in_room") ? Status.NORMAL : Status.CAUTION),
                Layout.row(t("gui.bwr.machine.vent.ready"), () -> yes(on("ready")))
                        .status(() -> on("ready") ? Status.NORMAL : Status.CAUTION)
                        .tip(t("gui.bwr.machine.vent.ready_tip")),
                Layout.controls(BwrStyle.SP1).add(open, 1));
        return Layout.column(BwrStyle.SP2,
                Layout.statusLine(() -> on("active") ? Status.CAUTION : on("demand") ? Status.CAUTION : Status.OFF,
                        () -> t(on("active") ? "gui.bwr.machine.vent.open_now" : on("demand") ? "gui.bwr.machine.vent.not_ready" : "gui.bwr.machine.vent.closed"), null),
                valve);
    }

    // ---------------------------------------------------------------
    // Valves
    // ---------------------------------------------------------------

    private UiElement waterValve() {
        slider = control(new FractionSlider(t("gui.bwr.machine.water_valve.demand"), t("gui.bwr.machine.water_valve.demand_tip"),
                v("target"), f -> menu.send("position", f)));
        var close = control(BwrButton.secondary(t("gui.bwr.machine.close"), t("gui.bwr.machine.water_valve.close_tip"), b -> menu.send("open", 0)));
        var open = control(BwrButton.secondary(t("gui.bwr.machine.open"), t("gui.bwr.machine.water_valve.open_tip"), b -> menu.send("open", 1)));
        var fail = control(new BwrSelector(t("gui.bwr.machine.water_valve.fail"),
                new String[] {t("gui.bwr.machine.water_valve.fail_as_is"), t("gui.bwr.machine.water_valve.fail_open"), t("gui.bwr.machine.water_valve.fail_closed")},
                new String[] {t("gui.bwr.machine.water_valve.fail_as_is_tip"), t("gui.bwr.machine.water_valve.fail_open_tip"), t("gui.bwr.machine.water_valve.fail_closed_tip")},
                () -> Math.max(0, Math.min(2, (int) v("fail_mode"))), p -> menu.send("fail_mode", p)));
        var valve = Layout.card(t("gui.bwr.machine.water_valve.valve"),
                Layout.meter(t("gui.bwr.machine.position"), () -> v("position"), null, () -> pct(v("position")) + " %").label(t("gui.bwr.machine.position")),
                Layout.row(t("gui.bwr.machine.water_valve.demand"), () -> pct(v("target")), "%"),
                Layout.row(t("gui.bwr.machine.water_valve.flow"), () -> num(v("flow"), 1), "kg/s"),
                Layout.row(t("gui.bwr.machine.water_valve.motor"), () -> t(on("powered") ? "gui.bwr.machine.water_valve.powered" : "gui.bwr.machine.water_valve.unpowered"))
                        .status(() -> on("powered") ? Status.NORMAL : Status.CAUTION)
                        .tip(t("gui.bwr.machine.water_valve.motor_tip", MotorOperatedWaterValveBlockEntity.STROKE_FE_PER_TICK,
                                MotorOperatedWaterValveBlockEntity.STROKE_TICKS / 20)),
                Layout.row(t("gui.bwr.machine.energy"), () -> big(v("energy_fe")), "FE"),
                Layout.row(t("gui.bwr.machine.water_valve.rating"), () -> big(v("rating_psi")), "psi")
                        .tip(t("gui.bwr.machine.water_valve.rating_tip", big(v("wear_above_psig")))));
        var orders = Layout.card(t("gui.bwr.machine.water_valve.orders"),
                Layout.controls(BwrStyle.SP1).add(slider, 1),
                Layout.controls(BwrStyle.SP1).add(close, 1).add(open, 1),
                Layout.gap(BwrStyle.SP1),
                Layout.line(() -> t("gui.bwr.machine.water_valve.fail"), BwrStyle.Type.CAPTION),
                Layout.controls(BwrStyle.SP1).add(fail, 1));
        return Layout.column(BwrStyle.SP2,
                Layout.statusLine(() -> !on("powered") ? Status.CAUTION : on("moving") ? Status.INFO : on("open") ? Status.NORMAL : on("closed") ? Status.OFF : Status.INFO,
                        () -> t(!on("powered") ? "gui.bwr.machine.water_valve.no_power" : on("moving") ? "gui.bwr.machine.water_valve.moving"
                                : on("open") ? "gui.bwr.machine.water_valve.is_open" : on("closed") ? "gui.bwr.machine.water_valve.is_closed"
                                : "gui.bwr.machine.water_valve.part_open"), null),
                Layout.split(BwrStyle.SP2, valve, orders).stackBelow(360),
                Layout.note(t("gui.bwr.machine.water_valve.note")));
    }

    private UiElement oilValve() {
        int max = LubeOilValveBlock.MAX_STEP;
        var shut = control(BwrButton.secondary(t("gui.bwr.machine.oil_valve.shut"), t("gui.bwr.machine.oil_valve.shut_tip"), b -> menu.send("open", 0)));
        var less = control(BwrButton.secondary(t("gui.bwr.machine.oil_valve.less"), t("gui.bwr.machine.oil_valve.less_tip"),
                b -> menu.send("step", Math.max(0, (int) v("step") - 1))));
        var more = control(BwrButton.secondary(t("gui.bwr.machine.oil_valve.more"), t("gui.bwr.machine.oil_valve.more_tip"),
                b -> menu.send("step", Math.min(max, (int) v("step") + 1))));
        var open = control(BwrButton.secondary(t("gui.bwr.machine.oil_valve.wide"), t("gui.bwr.machine.oil_valve.wide_tip"), b -> menu.send("open", 1)));
        var valve = Layout.card(t("gui.bwr.machine.oil_valve.valve"),
                Layout.meter(t("gui.bwr.machine.position"), () -> v("position"), null,
                        () -> t("gui.bwr.machine.oil_valve.step", (int) v("step"), max, num(100 * v("position"), 0))).label(t("gui.bwr.machine.position")),
                Layout.row(t("gui.bwr.machine.oil_valve.limit_open"), () -> t(on("open") ? "gui.bwr.machine.oil_valve.made" : "gui.bwr.machine.oil_valve.not_made"))
                        .status(() -> on("open") ? Status.NORMAL : Status.OFF),
                Layout.row(t("gui.bwr.machine.oil_valve.limit_closed"), () -> t(on("closed") ? "gui.bwr.machine.oil_valve.made" : "gui.bwr.machine.oil_valve.not_made"))
                        .status(() -> on("closed") ? Status.CAUTION : Status.OFF),
                Layout.controls(BwrStyle.SP1).add(shut, 1).add(less, 1).add(more, 1).add(open, 1));
        return Layout.column(BwrStyle.SP2,
                Layout.statusLine(() -> on("closed") ? Status.CAUTION : on("open") ? Status.NORMAL : Status.INFO,
                        () -> t(on("closed") ? "gui.bwr.machine.oil_valve.is_shut" : on("open") ? "gui.bwr.machine.oil_valve.is_open" : "gui.bwr.machine.oil_valve.is_part"), null),
                valve,
                Layout.note(t("gui.bwr.machine.oil_valve.note")));
    }

    // ---------------------------------------------------------------
    // Rod worth minimizer, area radiation monitor
    // ---------------------------------------------------------------

    private static Double parse(String text, double min, double max) {
        try {
            double value = Double.parseDouble(text);
            return Double.isFinite(value) && value >= min && value <= max ? (Double) value : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String trim(double value) {
        String s = String.format(Locale.ROOT, "%.3f", value);
        return s.replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    private double setpointMin() {
        return menu.panel == Panel.ROD_WORTH_MINIMIZER ? 100 * RodWorthMinimizerBlockEntity.MIN_LPSP : AreaRadiationMonitorBlockEntity.MIN_HIGH_MSV_PER_H;
    }

    private double setpointMax() {
        return menu.panel == Panel.ROD_WORTH_MINIMIZER ? 100 * RodWorthMinimizerBlockEntity.MAX_LPSP : AreaRadiationMonitorBlockEntity.MAX_HIGH_MSV_PER_H;
    }

    private String setpointKey() {
        return menu.panel == Panel.ROD_WORTH_MINIMIZER ? "low_power_setpoint" : "alarm_setpoint";
    }

    private void applySetpoint() {
        Double value = parse(setpoint.getValue(), setpointMin(), setpointMax());
        if (value != null) menu.send(setpointKey(), value);
    }

    private UiElement setpointRow(String name, String tip, String applyTip) {
        setpoint = control(new BwrEditBox(font, Component.literal(name), Component.literal(tip), 11, NUMBER, this::applySetpoint));
        apply = control(BwrButton.primary(t("gui.bwr.machine.apply"), applyTip, b -> applySetpoint()));
        return Layout.controls(BwrStyle.SP1).add(setpoint, 1).fixed(apply, 52);
    }

    private UiElement minimizer() {
        var enabled = onOff(t("gui.bwr.machine.rwm.switch"), t("gui.bwr.machine.off"), t("gui.bwr.machine.on"),
                t("gui.bwr.machine.rwm.off_tip"), t("gui.bwr.machine.rwm.on_tip"), "enabled", "enabled");
        var state = Layout.card(t("gui.bwr.machine.rwm.state"),
                Layout.row(t("gui.bwr.machine.rwm.power"), () -> num(v("power"), 1), "%")
                        .tip(t("gui.bwr.machine.rwm.power_tip")),
                Layout.row(t("gui.bwr.machine.rwm.setpoint"), () -> num(v("low_power_setpoint"), 1), "%"),
                Layout.row(t("gui.bwr.machine.rwm.enforcing"), () -> yes(on("enforcing")))
                        .status(() -> on("enforcing") ? Status.NORMAL : Status.NONE),
                Layout.row(t("gui.bwr.machine.rwm.bypass"), () -> t(on("bypassed") ? "gui.bwr.machine.on" : "gui.bwr.machine.off"))
                        .status(() -> on("bypassed") ? Status.CAUTION : Status.NONE)
                        .tip(t("gui.bwr.machine.rwm.bypass_tip")),
                Layout.row(t("gui.bwr.machine.rwm.refusals"), () -> big(v("refusals"))));
        var orders = Layout.card(t("gui.bwr.machine.rwm.orders"),
                Layout.controls(BwrStyle.SP1).add(enabled, 1),
                Layout.gap(BwrStyle.SP1),
                Layout.line(() -> t("gui.bwr.machine.rwm.setpoint_caption"), BwrStyle.Type.CAPTION),
                setpointRow(t("gui.bwr.machine.rwm.setpoint_name"), t("gui.bwr.machine.rwm.setpoint_tip"), t("gui.bwr.machine.rwm.apply_tip")));
        return Layout.column(BwrStyle.SP2,
                Layout.statusLine(() -> !on("enabled") ? Status.OFF : on("bypassed") ? Status.CAUTION : on("rod_block") ? Status.ALARM
                                : on("enforcing") ? Status.NORMAL : Status.INFO,
                        () -> !on("enabled") ? t("gui.bwr.machine.rwm.is_off") : on("bypassed") ? t("gui.bwr.machine.rwm.is_bypassed")
                                : on("rod_block") ? t("gui.bwr.machine.rwm.rod_block", menu.text(0))
                                : t(on("enforcing") ? "gui.bwr.machine.rwm.is_enforcing" : "gui.bwr.machine.rwm.is_idle"), null),
                Layout.split(BwrStyle.SP2, state, orders).stackBelow(300),
                Layout.note(t("gui.bwr.machine.rwm.note")));
    }

    private UiElement monitor() {
        var reading = Layout.card(t("gui.bwr.machine.arm.reading"),
                Layout.display(t("gui.bwr.machine.arm.dose"), () -> DoseModel.formatRate(v("dose_rate")), () -> "")
                        .status(() -> on("high_radiation") ? Status.ALARM : on("radiation_alert") ? Status.CAUTION : Status.NONE),
                Layout.row(t("gui.bwr.machine.arm.alert_at"), () -> DoseModel.formatRate(v("alert_setpoint")))
                        .status(() -> on("radiation_alert") ? Status.CAUTION : Status.NONE)
                        .tip(t("gui.bwr.machine.arm.alert_tip")),
                Layout.row(t("gui.bwr.machine.arm.alarm_at"), () -> DoseModel.formatRate(v("alarm_setpoint")))
                        .status(() -> on("high_radiation") ? Status.ALARM : Status.NONE));
        var orders = Layout.card(t("gui.bwr.machine.arm.setpoint"),
                Layout.line(() -> t("gui.bwr.machine.arm.setpoint_caption"), BwrStyle.Type.CAPTION),
                setpointRow(t("gui.bwr.machine.arm.setpoint_name"), t("gui.bwr.machine.arm.setpoint_tip"), t("gui.bwr.machine.arm.apply_tip")));
        return Layout.column(BwrStyle.SP2,
                Layout.statusLine(() -> on("high_radiation") ? Status.ALARM : on("radiation_alert") ? Status.CAUTION : Status.NORMAL,
                        () -> t(on("high_radiation") ? "gui.bwr.machine.arm.high" : on("radiation_alert") ? "gui.bwr.machine.arm.alert" : "gui.bwr.machine.arm.normal"), null),
                Layout.split(BwrStyle.SP2, reading, orders).stackBelow(300),
                Layout.note(t("gui.bwr.machine.arm.note")));
    }

    // ---------------------------------------------------------------

    @Override
    protected void containerTick() {
        super.containerTick();
        for (AbstractWidget widget : controls) {
            widget.active = menu.present;
        }
        if (slider != null && !slider.isFocused()) {
            // Until the player takes the slider it follows the demand, so a click on it never sends a stale 0 %.
            slider.follow(v("target"));
        }
        if (take != null) {
            take.active = menu.present && on("bundle_present") && !on("working");
        }
        if (setpoint != null) {
            double now = menu.v(setpointKey());
            if (!setpoint.isFocused() && !Double.isNaN(now) && Double.compare(shownSetpoint, now) != 0) {
                setpoint.setValue(trim(now));
                shownSetpoint = now;
            }
            boolean valid = parse(setpoint.getValue(), setpointMin(), setpointMax()) != null;
            apply.active = menu.present && valid;
            setpoint.setInvalid(!setpoint.getValue().isEmpty() && !valid);
        }
    }
}
