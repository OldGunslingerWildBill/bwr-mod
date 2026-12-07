package dev.bwr.mod.gui.client;

import dev.bwr.mod.gui.RhrHeatExchangerMenu;
import dev.bwr.mod.gui.client.style.BwrStyle;
import dev.bwr.mod.gui.client.style.BwrStyle.Status;
import dev.bwr.mod.gui.client.style.Layout;
import dev.bwr.mod.gui.client.style.UiElement;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * Read-only instrumentation of the shell-and-tube RHR heat exchanger: the tube side (RHR pool or reactor water), the shell side
 * (river cooling water from the intake, returned through the outlet chute) and the heat moved between them.
 */
public class RhrHeatExchangerScreen extends BwrScreen<RhrHeatExchangerMenu> {

    /** The colours of the port collars on the block, as the tags of the two cards. */
    private static final int TUBE_IN = 0xFFD04038, TUBE_OUT = 0xFFE0A030, SHELL_IN = 0xFF3F7FD8, SHELL_OUT = 0xFF38B8C8;

    public RhrHeatExchangerScreen(RhrHeatExchangerMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 400, 176);
    }

    /** True when the heated cooling water has nowhere to go: the hot buffer is nearly full, so cooling is about to stop. */
    private boolean outletBackedUp() {
        return menu.hot >= 0.95 * dev.bwr.core.pool.RhrHeatExchanger.CAPACITY_KG;
    }

    @Override
    protected UiElement buildUi() {
        var tube = Layout.card("Tube side: RHR water",
                Layout.legend(() -> "Ports", () -> "red, amber", t -> t < 0.5 ? TUBE_IN : TUBE_OUT)
                        .tip("The tube-side ports on the block are the red one and the amber one."),
                Layout.row("Inlet temperature", () -> menu.primaryFlow > 0 ? num(menu.primaryIn, 1) : "No flow", () -> menu.primaryFlow > 0 ? "\u00B0C" : ""),
                Layout.row("Outlet temperature", () -> menu.primaryFlow > 0 ? num(menu.primaryOut, 1) : "No flow", () -> menu.primaryFlow > 0 ? "\u00B0C" : ""),
                Layout.row("Flow", () -> num(menu.primaryFlow, 1) + " kg/s", () -> "= " + grouped(menu.primaryFlow / dev.bwr.core.pool.RhrHeatExchanger.GPM_KG_S, 0) + " gpm")
                        .tip("Design 10,000 gpm through the tubes. Less flow on either side moves less heat."));
        var shell = Layout.card("Shell side: river water",
                Layout.legend(() -> "Ports", () -> "blue, cyan", t -> t < 0.5 ? SHELL_IN : SHELL_OUT)
                        .tip("The shell-side ports on the block are the blue one and the cyan one, from the intake pump to the outlet chute."),
                Layout.row("Inlet temperature", () -> num(menu.coldTemperature, 1), "\u00B0C"),
                Layout.row("Outlet temperature", () -> menu.secondaryFlow > 0 ? num(menu.hotTemperature, 1) : "No flow", () -> menu.secondaryFlow > 0 ? "\u00B0C" : ""),
                Layout.row("Flow", () -> num(menu.secondaryFlow, 1) + " kg/s", () -> "= " + grouped(menu.secondaryFlow / dev.bwr.core.pool.RhrHeatExchanger.GPM_KG_S, 0) + " gpm")
                        .tip("Design 4,000 gpm through the shell, 10,000 gpm at most. The heat moved follows this flow."));
        var duty = Layout.card("Duty",
                Layout.row("Heat transferred", () -> num(menu.heat, 2), "MW"),
                Layout.row("Water held, cold / heated", () -> big(menu.cold) + " / " + big(menu.hot), "kg"));
        return Layout.column(BwrStyle.SP2,
                Layout.statusLine(() -> !(menu.present && menu.connected) || outletBackedUp() ? Status.CAUTION : Status.NORMAL,
                        () -> !(menu.present && menu.connected) ? "Connect the tube-side outlet to the pool return"
                                : outletBackedUp() ? "The heated cooling water is backed up: check the outlet chute or line"
                                : "The pool return is connected and the cooling-water outlet is draining", null),
                Layout.split(BwrStyle.SP2, tube, shell).stackBelow(360),
                duty);
    }
}
