package dev.bwr.mod.gui.client;

import dev.bwr.core.turbine.TurbineAux;
import dev.bwr.mod.gui.TurbineAuxMenu;
import dev.bwr.mod.gui.client.style.BwrButton;
import dev.bwr.mod.gui.client.style.BwrStyle;
import dev.bwr.mod.gui.client.style.BwrStyle.Status;
import dev.bwr.mod.gui.client.style.Layout;
import dev.bwr.mod.gui.client.style.UiElement;
import dev.bwr.mod.power.TurbineAuxTrain;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** A turbine auxiliary skid: the Main Oil Tank (kind 0), the Shaft-Driven Main Oil Pump (1) or the Generator Cooling Skid (2). */
public class TurbineAuxScreen extends BwrScreen<TurbineAuxMenu> {
    private BwrButton acPump, dcPump, statorPumps, conditioner, rftPump;

    public TurbineAuxScreen(TurbineAuxMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 400, 150);
    }

    private boolean tank() { return menu.kind == 0; }
    private boolean shaftPump() { return menu.kind == 1; }
    private boolean cooling() { return menu.kind == 2; }
    private boolean conditionerKind() { return menu.kind == 4; }
    private boolean rftPumpKind() { return menu.kind == 5; }

    private static String pump(boolean running, boolean on, double fe) {
        return (running ? "running" : on ? "no power" : "off") + ", " + big(fe) + " FE";
    }

    /** The word of the chip on the title rail. */
    private String attachedWord() {
        return menu.attached ? (conditionerKind() || rftPumpKind() ? "On a tank" : "Attached") : "Not attached";
    }

    @Override
    protected UiElement buildUi() {
        if (acPump == null) {
            acPump = BwrButton.secondary("AC pump", "Start or stop the AC auxiliary oil pump. It needs FE on the side or bottom faces and carries the shaft until the shaft-driven pump takes over near rated speed.",
                    b -> menu.sendCommand(TurbineAuxMenu.CMD_AC_PUMP, menu.acOn ? 0 : 1)).lamp(() -> menu.acOn ? Status.NORMAL : Status.OFF);
            dcPump = BwrButton.secondary("DC pump", "Start or stop the emergency DC oil pump. It draws FE from the top face, where you wire a battery. Nothing starts it for you.",
                    b -> menu.sendCommand(TurbineAuxMenu.CMD_DC_PUMP, menu.dcOn ? 0 : 1)).lamp(() -> menu.dcOn ? Status.NORMAL : Status.OFF);
            conditioner = BwrButton.secondary("Conditioner", "Start or stop the oil conditioner's centrifuge and vacuum dehydrator. It draws FE on any face but its two oil flanges; with a clean filter cartridge in service too it keeps the oil about a refuelling cycle. Nothing starts it for you.",
                    b -> menu.sendCommand(TurbineAuxMenu.CMD_CONDITIONER, menu.condOn ? 0 : 1)).lamp(() -> menu.condOn ? Status.NORMAL : Status.OFF);
            statorPumps = BwrButton.secondary("Stator water pumps", "Start or stop the stator cooling water pumps. They draw FE; without them the winding runs hotter with load.",
                    b -> menu.sendCommand(TurbineAuxMenu.CMD_STATOR_PUMPS, menu.statorOn ? 0 : 1)).lamp(() -> menu.statorOn ? Status.NORMAL : Status.OFF);
        }
        var oil = Layout.card("Lube oil",
                Layout.row("Oil pressure", () -> num(menu.psig, 1), "psig"),
                Layout.row("Oil film", () -> pct(menu.film), "%"),
                Layout.meter("Oil level", () -> menu.oilFraction, () -> menu.oilFraction < TurbineAuxTrain.ALARM_OIL_LEVEL ? Status.CAUTION : Status.NORMAL,
                        () -> grouped(menu.oilFraction * TurbineAux.OIL_TANK_L, 0) + " L"),
                Layout.row("Oil temperature", () -> num(menu.oilC, 1), "\u00B0C"),
                Layout.row("Bearing oil flow", () -> Double.isNaN(menu.oilFlow) ? "-" : pct(menu.oilFlow) + " %" + (menu.flowVeryLow ? " very low" : menu.flowLow ? " low" : menu.flowLimited ? " held back" : ""))
                        .status(() -> menu.flowVeryLow ? Status.ALARM : menu.flowLow || menu.flowLimited ? Status.CAUTION : Status.NONE)
                        .tip("The oil the pumps get to the bearings over what the speed needs: 100 % and over is good, under 90 % a low-flow alarm, 70 % or under a very-low one. A fine cartridge on the return line passes only 30 percent of a train's rated flow; it takes four side by side."),
                Layout.row("Oil cleanliness", () -> pct(menu.cleanliness), "%")
                        .status(() -> menu.cleanliness > 0.4 ? Status.CAUTION : Status.NONE)
                        .tip("The particles in the oil; 20 % is the oil the plant has always run. A fine cartridge (or a conditioner) cleans it, a coarse cartridge alone lets it get dirty, and dirty oil wears the bearings and degrades faster."),
                Layout.row("Oil filter", () -> !menu.filterHousing ? "none fitted" : (menu.filterGrade >= 0 ? TurbineAux.GRADE_NAMES[menu.filterGrade] + ", " : "") + (menu.filterBypass ? "bypass open" : pct(menu.filterLife) + " % left, " + num(menu.filterDp, 1) + " psid"))
                        .status(() -> menu.filterHousing && (menu.filterBypass || menu.filterDp >= TurbineAux.FILTER_DP_CHANGE_PSI) ? Status.CAUTION : Status.NONE)
                        .tip("The Oil Filter Housing bolted on this tank. A clean cartridge cuts the oil's loss to a tenth; with the slot empty or the cartridge full the oil goes round it."),
                Layout.row("Oil conditioner", () -> !menu.condFitted ? "none fitted" : menu.condRun ? "running: 30 % of the degradation" : menu.condOn ? "no power or no flow" : "stopped")
                        .status(() -> menu.condFitted && menu.condOn && !menu.condRun ? Status.CAUTION : Status.NONE)
                        .tip("The Lube Oil Conditioner serving this tank. Running, it leaves 30 % of what degrades the oil; short of power or flow, or stopped, the oil is back on the filter-only rate."),
                Layout.row("AC pump", () -> pump(menu.acRun, menu.acOn, menu.acFe)),
                Layout.row("DC pump", () -> pump(menu.dcRun, menu.dcOn, menu.dcFe)),
                Layout.row("Cooler duty", () -> num(menu.coolerKw, 0), "kW")).showIf(this::tank);
        var cond = Layout.card("Lube oil conditioner",
                Layout.row("State", () -> menu.condRun ? "running" : menu.condOn ? (menu.acFe <= 0 ? "no power" : "no oil flow") : "stopped")
                        .status(() -> menu.condOn && !menu.condRun ? Status.CAUTION : Status.NONE),
                Layout.row("Power", () -> big(menu.acFe) + " FE")
                        .tip("It draws " + (int) TurbineAux.CONDITIONER_W / 1000 + " kW (FE on any face but the two oil flanges) while it runs."),
                Layout.row("Oil degradation", () -> menu.condRun ? pct(TurbineAux.CONDITIONER_FACTOR) : "100", "%")
                        .tip("The share of the oil's degradation that remains: 30 % with the conditioner running, all of it when it is stopped, short of power or cut off. The filter cartridge is separate: both together keep a 20,000 L tank about 8.5 days at rated speed."),
                Layout.row("Oil in the tank", () -> grouped(menu.oilFraction * TurbineAux.OIL_TANK_L, 0) + " L"),
                Layout.controls(BwrStyle.SP1).add(conditioner, 1),
                Layout.note("Oil in on the back flange from the tank's suction outlet, cleaned oil out on the front flange to the tank's fill connection; or bolted straight on the tank.")).showIf(this::conditionerKind);
        if (rftPump == null) rftPump = BwrButton.secondary("Oil pump", "Start or stop the feed pump turbine's AC auxiliary oil pump. It draws FE on any face but its two oil flanges. It carries the bearings through a start; stop it once the turbine's own shaft-driven pump has taken over (about 86 % speed and up). Nothing starts or stops it for you.",
                b -> menu.sendCommand(TurbineAuxMenu.CMD_CONDITIONER, menu.condOn ? 0 : 1)).lamp(() -> menu.condOn ? Status.NORMAL : Status.OFF);
        var rft = Layout.card("Feed pump turbine auxiliary oil pump",
                Layout.row("State", () -> menu.condRun ? "running" : menu.condOn ? (menu.acFe < dev.bwr.mod.power.TurbineAuxBlockEntity.RFT_PUMP_FE_PER_TICK ? "no power" : "no oil at the suction, or no turbine on its discharge") : "stopped")
                        .status(() -> menu.condOn && !menu.condRun ? Status.CAUTION : Status.NONE),
                Layout.row("Power", () -> big(menu.acFe) + " FE")
                        .tip("It draws " + (int) dev.bwr.core.feedwater.RftLube.AUX_PUMP_W / 1000 + " kW (FE on any face but the two oil flanges) while it runs."),
                Layout.controls(BwrStyle.SP1).add(rftPump, 1),
                Layout.note("Oil in on the back flange from a Main Oil Tank's suction outlet, out on the front flange to the feed pump turbine's oil supply connection (blue). The turbine's drain (brown) goes to the main turbine's return line, upstream of the filters.")).showIf(this::rftPumpKind);
        var gen = Layout.card("Generator cooling",
                Layout.row("Winding temperature", () -> num(menu.windingC, 1), "\u00B0C"),
                Layout.meter("Winding against its 130 C limit", () -> menu.windingC / TurbineAux.WINDING_LIMIT_C,
                        () -> menu.windingC > TurbineAux.WINDING_LIMIT_C ? Status.ALARM : menu.windingC > TurbineAuxTrain.ALARM_WINDING_C ? Status.CAUTION : Status.NORMAL, () -> ""),
                Layout.row("Stator water flow", () -> pct(menu.statorFlow), "%"),
                Layout.row("Stator pumps", () -> pump(menu.statorRun, menu.statorOn, menu.acFe)),
                Layout.row("Hydrogen", () -> num(menu.h2Psig, 1) + " psig, " + num(menu.h2Kg, 1) + " kg"),
                Layout.row("Coolant temperature", () -> num(menu.coolantC, 1), "\u00B0C")).showIf(this::cooling);
        var shaftCard = Layout.card("Shaft-driven pump",
                Layout.row("Shaft speed", () -> num(menu.rpm, 0), "rpm"),
                Layout.row("Delivery", () -> pct(menu.shaftFlow), "%").tip("The shaft-driven pump delivers nothing at standstill and its full flow near 90% of rated speed."),
                Layout.note("Bolted on the free shaft end of the generator and driven by the shaft. Its oil comes from the Main Oil Tank on the same train, or from one its suction is piped to.").body(),
                Layout.note("The AC pump carries the shaft below about 90% of rated speed; this pump carries it above.")).showIf(this::shaftPump);
        var right = Layout.card("Cooling and pumps",
                Layout.row("Cold side", () -> grouped(menu.coldKg, 0) + " kg, " + num(menu.coldC, 1) + " \u00B0C"),
                Layout.row("Warm side", () -> grouped(menu.hotKg, 0) + " kg, " + num(menu.hotC, 1) + " \u00B0C"),
                Layout.controls(BwrStyle.SP1).add(acPump, 1).add(dcPump, 1).showIf(this::tank),
                Layout.controls(BwrStyle.SP1).add(statorPumps, 1).showIf(this::cooling),
                Layout.note("Cold water in on the left flange, warm out on the right, seen from the front.")).showIf(() -> !shaftPump() && !conditionerKind() && !rftPumpKind());
        return Layout.column(BwrStyle.SP2,
                Layout.split(BwrStyle.SP2).add(oil, 3).add(gen, 3).add(shaftCard, 3).add(cond, 3).add(rft, 3).add(right, 2).stackBelow(360),
                // the status line, unless it only repeats the chip on the title rail
                Layout.note(() -> menu.status).body().showIf(() -> !menu.status.equalsIgnoreCase(attachedWord())));
    }

    @Override
    protected UiElement buildTitleItems() {
        return Layout.titleItems(Layout.chip(() -> menu.attached ? Status.NORMAL : Status.OFF, this::attachedWord));
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (acPump == null) return;
        if (rftPump != null) rftPump.active = menu.present;
        acPump.active = dcPump.active = statorPumps.active = conditioner.active = menu.present;
    }
}
