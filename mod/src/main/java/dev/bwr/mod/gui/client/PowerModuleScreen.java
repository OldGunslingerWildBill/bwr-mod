package dev.bwr.mod.gui.client;

import dev.bwr.core.display.DisplayUnits.Quantity;
import dev.bwr.mod.client.DisplayUnitReadouts;
import dev.bwr.mod.eccs.EccsPower;
import dev.bwr.mod.gui.PowerModuleMenu;
import dev.bwr.mod.gui.client.style.BwrStyle;
import dev.bwr.mod.gui.client.style.BwrStyle.Status;
import dev.bwr.mod.gui.client.style.Layout;
import dev.bwr.mod.gui.client.style.UiElement;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * Readouts for any part of a large shaft module: an HP turbine, an LP turbine or the generator.
 *
 * <p>READINGS: the shaft speed on a round switchboard dial ({@link ShaftSpeedGauge}; an edgewise meter where the window
 * is too narrow for the dial), the train's and this module's power as headline displays, and the steam or electrical
 * readings in readout windows. AUXILIARIES: a row of annunciator windows (lube oil, bearings, vibration, winding,
 * hydrogen), dark until the train's auxiliaries raise that alarm, over the readings themselves. BLADES: the blade
 * sections, the casing and the grid. The "?" on the title rail shows where the steam and the power connect.
 */
public class PowerModuleScreen extends BwrScreen<PowerModuleMenu> {

    /** The tab that is not on the rail: the connection notes, shown by the "?" button. */
    private static final int HELP = 3;
    /** The diameter of the speed dial, and the width below which the cards stack and the dial gives way to the edgewise meter. */
    private static final int DIAL = 104;
    private static final int STACK_BELOW = 360;

    private dev.bwr.mod.gui.client.style.BwrButton gear;
    private dev.bwr.mod.gui.client.style.BwrButton help;
    private int tab;
    private int tabBeforeHelp;

    public PowerModuleScreen(PowerModuleMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 400, 216);
    }

    /** Whether the cards sit side by side (and the dial is shown) or are stacked in a narrow window. */
    private boolean wide() {
        return imageWidth - 2 * BwrStyle.SP2 >= STACK_BELOW;
    }

    private Status lit(int bits, Status status) {
        return (menu.alarms & bits) != 0 ? status : Status.NONE;
    }

    /** The status an alarm window is lit in, from the menu's alarm bits ({@link dev.bwr.mod.gui.TurbineAlarmWindows}). */
    private Status window(int window) {
        return alarmStatus(dev.bwr.mod.gui.TurbineAlarmWindows.level(window, menu.alarms));
    }

    private String gearState() {
        return menu.gearRolling ? "rolling" : menu.gearOn ? (menu.gearFed ? "engaged" : "no power") : "off";
    }

    private boolean aux() { return menu.lubeGov || menu.bowGov || menu.genGov; }
    private String section(int flow) {
        if ((menu.sectionsIn & (1 << flow)) == 0) return "lifted out";
        String worn = pct(flow == 0 ? menu.bladeA : menu.bladeB) + "% worn";
        return (menu.thrown & (1 << flow)) != 0 ? "blade thrown" : worn;
    }
    private Status sectionStatus(int flow) {
        if ((menu.sectionsIn & (1 << flow)) == 0) return Status.INFO;
        double d = flow == 0 ? menu.bladeA : menu.bladeB;
        return d >= 1 || (menu.thrown & (1 << flow)) != 0 ? Status.ALARM : d > 0.5 ? Status.CAUTION : Status.NONE;
    }
    private static Status alarm(boolean on) { return on ? Status.ALARM : Status.NORMAL; }
    private String casing() {
        return switch (menu.wreck) {
            case 1 -> "holed";
            case 2 -> "BURST";
            case 3 -> "SHAFT OUT";
            default -> "sound";
        };
    }
    private String fire() {
        if (menu.fire == 0) return "none";
        return (menu.fire == 2 ? "HYDROGEN FIRE " : "OIL FIRE ") + num(menu.fireFuel, menu.fire == 2 ? 1 : 0);
    }

    @Override
    protected UiElement buildUi() {
        var speed = Layout.card("",
                ShaftSpeedGauge.dial(() -> menu.rpm, DIAL).showIf(this::wide),
                ShaftSpeedGauge.edgewise(() -> menu.rpm, 28).showIf(() -> !wide()),
                Layout.gap(BwrStyle.SP1),
                Layout.row("Speed", () -> big(menu.rpm), "rpm")
                        .status(() -> menu.rpm > dev.bwr.core.turbine.ShaftDynamics.OVERSPEED_RPM ? Status.ALARM : Status.NONE)
                        .tip(ShaftSpeedGauge.MARKS)).compact();
        var readouts = Layout.card("Readings",
                Layout.split(BwrStyle.SP2,
                        Layout.display("Train shaft power", () -> grouped(menu.trainMW, 2), () -> "MW").segments(),
                        Layout.display("Electrical output", () -> grouped(menu.electricMW, 2), () -> DisplayUnitReadouts.unit(Quantity.POWER_ELECTRIC)).segments()
                                .showIf(() -> menu.generator),
                        Layout.display("This section", () -> grouped(menu.shaftMW, 2), () -> "MW").segments().showIf(() -> !menu.generator)),
                Layout.gap(BwrStyle.SP1),
                Layout.row("Train", () -> menu.hpCount + " HP / " + menu.lpCount + " LP / " + menu.generatorCount + " gen")
                        .tip(() -> java.util.List.of(Component.literal(menu.hpCount + " high-pressure (HP) sections, " + menu.lpCount + " low-pressure (LP) sections and "
                                + menu.generatorCount + " generator(s) in this shaft train."))),
                // generator
                Layout.meter("Electrical output against the 1,500 MW rating", () -> menu.electricMW / 1500.0, null,
                        () -> "of 1,500 " + DisplayUnitReadouts.unit(Quantity.POWER_ELECTRIC)).label("Output")
                        .showIf(() -> menu.generator),
                Layout.row("Power generated", () -> big(menu.electricMW * 1e6 / EccsPower.WATTS_PER_FE_PER_TICK), "FE/t").showIf(() -> menu.generator),
                Layout.row("Stored energy", () -> big(menu.energy), "FE").showIf(() -> menu.generator),
                Layout.meter("Stored energy", () -> menu.energy / 2e9, null, () -> pct(menu.energy / 2e9) + "%").label("Stored").showIf(() -> menu.generator),
                // turbine section
                Layout.row("Section steam flow", () -> grouped(DisplayUnitReadouts.value(Quantity.MASS_FLOW, menu.flow), 1),
                        () -> DisplayUnitReadouts.unit(Quantity.MASS_FLOW)).showIf(() -> !menu.generator),
                Layout.row("Steam pressure in", () -> DisplayUnitReadouts.pressure(Quantity.PRESSURE_ABS, menu.inletP, 1, false), () -> DisplayUnitReadouts.pressureUnit(Quantity.PRESSURE_ABS, menu.inletP)).showIf(() -> !menu.generator),
                Layout.row("Steam pressure out", () -> DisplayUnitReadouts.pressure(Quantity.PRESSURE_ABS, menu.outletP, 1, false), () -> DisplayUnitReadouts.pressureUnit(Quantity.PRESSURE_ABS, menu.outletP)).showIf(() -> !menu.generator),
                Layout.row("Inlet temperature", () -> num(DisplayUnitReadouts.value(Quantity.TEMPERATURE, menu.inletC), 1),
                        () -> DisplayUnitReadouts.unit(Quantity.TEMPERATURE)).showIf(() -> !menu.generator),
                Layout.row("Exhaust temperature", () -> num(DisplayUnitReadouts.value(Quantity.TEMPERATURE, menu.outletC), 1),
                        () -> DisplayUnitReadouts.unit(Quantity.TEMPERATURE)).showIf(() -> !menu.generator),
                Layout.row("Legacy water", () -> big(DisplayUnitReadouts.value(Quantity.MASS, menu.water)),
                        () -> DisplayUnitReadouts.unit(Quantity.MASS)).tip("Old-style water that is waiting to be transferred.")
                        .showIf(() -> !menu.generator && !menu.hp && menu.water > 0)).compact();
        var connections = Layout.card("Connections",
                Layout.note("The FE output is the copper terminal on the right side.").body().showIf(() -> menu.generator),
                Layout.note("Join the end shafts at the same height.").showIf(() -> menu.generator),
                Layout.note("1 FE/t is 13.4 W, at 98.5% conversion.").showIf(() -> menu.generator),
                Layout.note(() -> menu.hp ? "Steam comes in at the top. The high-pressure exhaust leaves at the left." : "Steam comes in at the top and leaves at the bottom, to the condenser.").body().showIf(() -> !menu.generator),
                Layout.note("The valve upstream controls the steam.").showIf(() -> !menu.generator),
                Layout.note("The high-pressure exhaust feeds the low-pressure sections.").showIf(() -> !menu.generator),
                Layout.note(() -> menu.hp ? "Pipe the high-pressure exhaust to the low-pressure inlets." : "The condenser goes six blocks below, facing the same way.")
                        .showIf(() -> !menu.generator),
                Layout.gap(BwrStyle.SP1),
                Layout.note("The turning gear rolls the shaft at 3 rpm below 10 rpm, on the oil tank's AC bus. It and the winding are on the generator's screen.")
                        .showIf(this::aux));
        if (gear == null) {
            gear = dev.bwr.mod.gui.client.style.BwrButton.secondary("Turning gear",
                    "Engage or release the turning gear. It rolls the shaft at 3 rpm to keep a hot rotor straight, draws FE from the Main Oil Tank's AC bus, and cannot be engaged above 10 rpm. Nothing engages it for you.",
                    b -> menu.sendCommand(PowerModuleMenu.CMD_TURNING_GEAR, menu.gearOn ? 0 : 1))
                    .lamp(() -> menu.gearRolling ? Status.NORMAL : menu.gearOn ? Status.INFO : Status.OFF);
        }
        if (help == null) {
            help = dev.bwr.mod.gui.client.style.BwrButton.secondary("?",
                    "Connections: where the steam and the power go in and out of this module. Press again to go back to the readings.",
                    b -> {
                        if (tab == HELP) {
                            tab = tabBeforeHelp;
                        } else {
                            tabBeforeHelp = tab;
                            tab = HELP;
                        }
                    });
        }
        var windows = Layout.tiles()
                // a window that comes in flashes until Ack is pressed; the section keeps which are acknowledged, for every player
                .acknowledge(() -> menu.alarmState, () -> menu.sendCommand(PowerModuleMenu.CMD_ACKNOWLEDGE_ALARMS))
                .add("Oil\npress", () -> window(dev.bwr.mod.gui.TurbineAlarmWindows.OIL_PRESS), "Lube oil pressure low", () -> menu.lubeGov).window(dev.bwr.mod.gui.TurbineAlarmWindows.OIL_PRESS)
                .add("Oil\nlevel", () -> window(dev.bwr.mod.gui.TurbineAlarmWindows.OIL_LEVEL), "Oil tank level low", () -> menu.lubeGov).window(dev.bwr.mod.gui.TurbineAlarmWindows.OIL_LEVEL)
                .add("Oil\ntemp", () -> window(dev.bwr.mod.gui.TurbineAlarmWindows.OIL_TEMP), "Lube oil temperature high", () -> menu.lubeGov).window(dev.bwr.mod.gui.TurbineAlarmWindows.OIL_TEMP)
                .add("Oil\nflow", () -> window(dev.bwr.mod.gui.TurbineAlarmWindows.OIL_FLOW), "Bearing oil flow low (red: very low)", () -> menu.lubeGov).window(dev.bwr.mod.gui.TurbineAlarmWindows.OIL_FLOW)
                .add("Oil\nfilter", () -> window(dev.bwr.mod.gui.TurbineAlarmWindows.OIL_FILTER), "Oil filter cartridge due, or its bypass open", () -> menu.lubeGov && menu.filterHousing).window(dev.bwr.mod.gui.TurbineAlarmWindows.OIL_FILTER)
                .add("Brg\ntemp", () -> window(dev.bwr.mod.gui.TurbineAlarmWindows.BRG_TEMP), "Bearing temperature high", () -> menu.lubeGov).window(dev.bwr.mod.gui.TurbineAlarmWindows.BRG_TEMP)
                .add("Shaft\nvibr", () -> window(dev.bwr.mod.gui.TurbineAlarmWindows.SHAFT_VIBR), "Shaft vibration high", () -> menu.bowGov).window(dev.bwr.mod.gui.TurbineAlarmWindows.SHAFT_VIBR)
                .add("Stator\ntemp", () -> window(dev.bwr.mod.gui.TurbineAlarmWindows.STATOR_TEMP), "Generator winding temperature high", () -> menu.generator && menu.genGov).window(dev.bwr.mod.gui.TurbineAlarmWindows.STATOR_TEMP)
                .add("H2\npress", () -> window(dev.bwr.mod.gui.TurbineAlarmWindows.H2_PRESS), "Generator hydrogen pressure low", () -> menu.generator && menu.genGov).window(dev.bwr.mod.gui.TurbineAlarmWindows.H2_PRESS)
                .add("Turning\ngear", () -> menu.gearRolling ? Status.NORMAL : menu.gearOn ? Status.INFO : Status.NONE,
                        "Turning gear (green: rolling the shaft; blue: engaged but not rolling)", () -> menu.generator)
                .<Layout.Tiles>tip("Alarm windows are readings. Nothing trips the turbine.");
        var left = Layout.card("Lube oil",
                Layout.row("Oil pressure", () -> menu.oilTank ? DisplayUnitReadouts.pressure(Quantity.PRESSURE_GAUGE, menu.oilPsig, 1, false) : "no tank",
                        () -> menu.oilTank ? DisplayUnitReadouts.pressureUnit(Quantity.PRESSURE_GAUGE, menu.oilPsig) : "").dense()
                        .status(() -> (menu.alarms & 3) != 0 ? Status.ALARM : Status.NONE).dimIf(() -> !menu.oilTank)
                        .tip("The lube oil header pressure. Without an oil tank on this train there is none."),
                Layout.row("Oil temperature", () -> Double.isNaN(menu.oilC) ? "---" : num(DisplayUnitReadouts.value(Quantity.TEMPERATURE, menu.oilC), 1),
                        () -> DisplayUnitReadouts.unit(Quantity.TEMPERATURE)).dense().dimIf(() -> Double.isNaN(menu.oilC)),
                Layout.row("Oil level", () -> Double.isNaN(menu.oilLevel) ? "---" : pct(menu.oilLevel), "%").dense().dimIf(() -> Double.isNaN(menu.oilLevel)),
                Layout.row("Oil film", () -> pct(menu.oilFilm), "%").dense(),
                Layout.row("Oil flow", () -> Double.isNaN(menu.oilFlow) ? "---" : pct(menu.oilFlow), "%").dense().dimIf(() -> Double.isNaN(menu.oilFlow))
                        .status(() -> (menu.alarms & 512) != 0 ? Status.ALARM : (menu.alarms & 256) != 0 ? Status.CAUTION : Status.NONE)
                        .tip("The oil delivered to the bearings over what the speed needs: 100 % and over is good, under 90 % is a low-flow alarm and 70 % or under a very-low one. The pumps, the tank level, the cartridges in the filter housings (a fine one passes only part of a train's oil) and the valves set it."),
                Layout.line(() -> "The filter or a valve is holding the flow back", BwrStyle.Type.CAPTION).status(() -> Status.CAUTION)
                        .showIf(() -> (menu.alarms & 1024) != 0 && (menu.alarms & 768) == 0),
                Layout.row("Oil cleanliness", () -> Double.isNaN(menu.oilCleanliness) ? "---" : pct(menu.oilCleanliness), "%").dense()
                        .status(() -> !Double.isNaN(menu.oilCleanliness) && menu.oilCleanliness > 0.4 ? Status.CAUTION : Status.NONE)
                        .showIf(() -> !Double.isNaN(menu.oilCleanliness) && menu.filterHousing)
                        .tip("The particles in the oil, 20 % being the oil the plant always ran. Dirty oil wears the bearings, shakes the shaft and degrades faster; a fine cartridge cleans it, a coarse one alone lets it get dirty."),
                Layout.row("Filter life left", () -> menu.filterBypass ? "bypass" : pct(menu.filterLife), () -> menu.filterBypass ? "" : "%").dense()
                        .status(() -> (menu.alarms & 128) != 0 ? Status.CAUTION : Status.NONE).showIf(() -> menu.filterHousing)
                        .tip("The Oil Filter Housing on the Main Oil Tank: what is left in its cartridge. With the slot empty or the cartridge full the oil goes round it (bypass) and the tank loses oil at the unfiltered rate."),
                Layout.row("Filter pressure drop", () -> num(menu.filterDp, 1), "psid").dense().showIf(() -> menu.filterHousing && !menu.filterBypass))
                .compact().showIf(() -> menu.lubeGov);
        var right = Layout.card(() -> menu.generator ? "Bearings and generator" : "Bearings and rotor",
                Layout.row("Bearing temperature", () -> num(DisplayUnitReadouts.value(Quantity.TEMPERATURE, menu.bearingC), 1),
                        () -> DisplayUnitReadouts.unit(Quantity.TEMPERATURE)).dense().status(() -> lit(8, Status.CAUTION)).showIf(() -> menu.lubeGov),
                Layout.row("Shaft vibration", () -> num(menu.vibration, 1), "mm/s").dense().status(() -> lit(16, Status.CAUTION)).showIf(() -> menu.bowGov),
                Layout.row("Rotor temperature", () -> num(DisplayUnitReadouts.value(Quantity.TEMPERATURE, menu.rotorC), 0),
                        () -> DisplayUnitReadouts.unit(Quantity.TEMPERATURE)).dense().showIf(() -> menu.bowGov && !menu.generator),
                Layout.row("Rotor bow", () -> pct(menu.bow), "%").dense().showIf(() -> menu.bowGov && !menu.generator),
                Layout.row("Winding", () -> num(DisplayUnitReadouts.value(Quantity.TEMPERATURE, menu.windingC), 1),
                        () -> DisplayUnitReadouts.unit(Quantity.TEMPERATURE)).dense().status(() -> lit(32, Status.CAUTION)).showIf(() -> menu.generator && menu.genGov),
                Layout.row("Stator flow", () -> pct(menu.statorFlow), "%").dense().showIf(() -> menu.generator && menu.genGov),
                Layout.row("Hydrogen", () -> Double.isNaN(menu.h2Psig) ? "---" : DisplayUnitReadouts.pressure(Quantity.PRESSURE_GAUGE, menu.h2Psig, 1, false),
                        () -> DisplayUnitReadouts.pressureUnit(Quantity.PRESSURE_GAUGE, menu.h2Psig)).dense().status(() -> lit(64, Status.CAUTION))
                        .dimIf(() -> Double.isNaN(menu.h2Psig)).showIf(() -> menu.generator && menu.genGov),
                Layout.row("Turning gear", this::gearState).dense().showIf(() -> menu.generator)
                        .tip("The turning gear rolls the shaft at 3 rpm to keep a hot rotor straight. It draws FE from the Main Oil Tank's AC bus (engaged without it: no power) and does not roll the shaft above 10 rpm (engaged, waiting)."),
                Layout.gap(BwrStyle.SP1).showIf(() -> menu.generator),
                Layout.controls(BwrStyle.SP1).add(gear, 1).showIf(() -> menu.generator)).compact().showIf(this::aux);
        var nothing = Layout.card("Auxiliaries", Layout.note("No lube oil system, turning gear or generator cooling is fitted to this train.").body())
                .showIf(() -> !aux());
        var bladeCard = Layout.card("Blades and casing",
                Layout.row("Section A", () -> section(0), "").status(() -> sectionStatus(0)).showIf(() -> menu.lp)
                        .tip("One flow's bladed rotor section. Wet steam, a bad breaker close, motoring and overspeed wear it; at 100 % it fails, and a failed section turning over half speed throws a blade."),
                Layout.row("Section B", () -> section(1), "").status(() -> sectionStatus(1)).showIf(() -> menu.lp),
                Layout.row("Cover", () -> menu.coverOff ? "OFF" : "on").status(() -> menu.coverOff ? Status.CAUTION : Status.NONE).showIf(() -> menu.lp)
                        .tip("The turbine hall crane lifts the hood (the upper casing half) off with COVER OFF. Steam admitted to an open casing vents into the hall."),
                Layout.row("Exhaust hood", () -> num(DisplayUnitReadouts.value(Quantity.TEMPERATURE, menu.hoodC), 0),
                        () -> DisplayUnitReadouts.unit(Quantity.TEMPERATURE)).status(() -> menu.hoodC > 120 ? Status.ALARM : menu.hoodC > 80 ? Status.CAUTION : Status.NONE).showIf(() -> menu.lp)
                        .tip("Windage heats the last stages when the grid drives a turbine with no steam doing the work. Over 120 C the blades are damaged."),
                Layout.row("Casing", this::casing, "").status(() -> menu.wreck >= 2 ? Status.ALARM : menu.wreck == 1 ? Status.CAUTION : Status.NONE)
                        .showIf(() -> !menu.generator)
                        .tip("A thrown blade tears a hole; a burst disc bursts the casing open and it holds no steam; past 180 % speed a burst rotor breaks loose. Rebuild with a Turbine Rebuild Kit."),
                Layout.row("Fire", this::fire, () -> menu.fire == 0 ? "" : menu.fire == 2 ? "kg H2" : "L oil")
                        .status(() -> menu.fire != 0 ? Status.ALARM : Status.NONE)
                        .tip("Lube oil on a wiped bearing or from a cut line, or the generator's hydrogen. Water on the fire puts it out; running oil pumps feed it."),
                Layout.row("Shaft condition", () -> pct(menu.shaftDamage), "% worn").showIf(() -> true),
                Layout.row("Section condition", () -> pct(menu.damage), "% worn").showIf(() -> !menu.lp));
        var gridCard = Layout.card("Grid",
                Layout.row("Reverse power", () -> menu.motoring ? num(menu.reverseMW, 1) : "none", () -> menu.motoring ? "MW" : "")
                        .status(() -> menu.motoring ? Status.ALARM : Status.NONE)
                        .tip("Power the grid drives the train with when the steam does less work than its windage, or when the breaker was closed on a stalled shaft and the grid is motoring it up (it shakes itself apart at some speed on the way): the generator is motoring. Nothing opens the breaker for you."),
                Layout.row("Close angle", () -> menu.hasClose ? num(menu.closeAngle, 1) : "---", () -> menu.hasClose ? "deg" : "").dimIf(() -> !menu.hasClose)
                        .tip("The phase angle (or the slip's equivalent) at the last close of the generator breaker, and the torque it put through the shaft train."),
                Layout.row("Closing torque", () -> menu.hasClose ? num(menu.closePu, 2) : "---", () -> menu.hasClose ? "x rated" : "").dimIf(() -> !menu.hasClose)
                        .status(() -> menu.hasClose && menu.closePu > 2 ? Status.CAUTION : Status.NONE),
                Layout.note("Readings only. Nothing trips the turbine or opens the breaker.").body());
        var main = Layout.split(BwrStyle.SP2).fixed(speed, DIAL + 2 * BwrStyle.SP1).add(readouts, 1).stackBelow(STACK_BELOW).showIf(() -> tab == 0);
        var auxTab = Layout.column(BwrStyle.SP1, windows.showIf(this::aux),
                Layout.split(BwrStyle.SP2).add(left, 1).add(right, 1).stackBelow(STACK_BELOW), nothing).showIf(() -> tab == 1);
        var bladeTab = Layout.split(BwrStyle.SP2).add(bladeCard, 1).add(gridCard, 1).stackBelow(STACK_BELOW).showIf(() -> tab == 2);
        return Layout.column(BwrStyle.SP2, main, auxTab, bladeTab, connections.showIf(() -> tab == HELP), Layout.note(() -> Words.sentence(menu.status)).body());
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (gear != null) {
            // the label is what a press does; the state is the row above it and the lamp in the cap
            gear.setMessage(Component.literal(menu.gearOn ? "Release turning gear" : "Engage turning gear"));
            gear.active = menu.present && menu.generator;
        }
    }

    @Override
    protected UiElement buildTitleItems() {
        return Layout.titleItems(Layout.chip(() -> menu.running ? Status.NORMAL : Status.OFF, () -> menu.running ? "Running" : "Stopped"),
                Layout.tabs(new String[]{"READINGS", "AUXILIARIES", "BLADES"},
                        new String[]{"The shaft speed, the power and the steam or electrical readings.",
                                "The alarm windows, lube oil, bearings, rotor bow, the turning gear and the generator's cooling.",
                                "The LP blade sections, the casing cover, the exhaust hood, reverse power and the last breaker close."},
                        () -> tab, i -> tab = i),
                Layout.controls(0).fixed(help, 16));
    }
}
