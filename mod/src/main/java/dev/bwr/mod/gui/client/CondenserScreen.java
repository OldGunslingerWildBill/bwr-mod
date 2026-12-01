package dev.bwr.mod.gui.client;

import dev.bwr.mod.gui.CondenserMenu;
import dev.bwr.mod.gui.client.style.BwrStyle;
import dev.bwr.mod.gui.client.style.BwrStyle.Status;
import dev.bwr.mod.gui.client.style.Layout;
import dev.bwr.mod.gui.client.style.UiElement;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** Read-only instrumentation of the surface condenser: its water and steam inventories and what it is doing with them. */
public class CondenserScreen extends BwrScreen<CondenserMenu> {

    public CondenserScreen(CondenserMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 400, 168);
    }

    private boolean running() {
        return menu.present && menu.ready;
    }

    @Override
    protected UiElement buildUi() {
        var inventory = Layout.card("Water and steam",
                Layout.row("Cold cooling water", () -> big(menu.cold), "kg").tip("Cooling water that is waiting to be pumped through the tubes."),
                Layout.row("Hot cooling water", () -> big(menu.hot), "kg").tip("Cooling water that has already passed through the tubes."),
                Layout.row("Hotwell water", () -> big(menu.condensate), "kg").tip("The hotwell collects the condensed steam, which is called condensate."),
                Layout.row("Buffered steam", () -> num(menu.steam, 1), "kg"),
                Layout.row("Cooling water inlet", () -> num(menu.coldC, 1), "\u00B0C"),
                Layout.row("Cooling water outlet", () -> num(menu.hotC, 1), "\u00B0C"),
                Layout.row("Hotwell temperature", () -> num(menu.condensateC, 1), "\u00B0C"));
        var performance = Layout.card("Performance",
                Layout.row("Steam condensed", () -> num(menu.steamRate, 1), "kg/s"),
                Layout.row("Cooling-water flow", () -> big(menu.coolingRate), "kg/s"),
                Layout.row("Heat rejected", () -> num(menu.rejectedMW, 1), "MW"),
                Layout.row("Condenser pressure", () -> num(menu.pressure, 2), "psia"),
                Layout.row("Vacuum", () -> num(menu.vacuum, 1), "inHg"));
        return Layout.column(BwrStyle.SP2,
                Layout.statusLine(() -> running() ? Status.NORMAL : Status.CAUTION,
                        () -> running() ? "The condenser is working" : "Waiting for a complete condenser with its chunks loaded", null),
                Layout.split(BwrStyle.SP2, inventory.liveIf(() -> menu.present), performance.liveIf(() -> menu.present)).stackBelow(360),
                Layout.note("The round side ports take makeup water into the hotwell."));
    }
}
