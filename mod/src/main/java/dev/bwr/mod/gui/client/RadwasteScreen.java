package dev.bwr.mod.gui.client;

import dev.bwr.mod.gui.RadwasteMenu;
import dev.bwr.mod.gui.client.style.BwrButton;
import dev.bwr.mod.gui.client.style.BwrStyle;
import dev.bwr.mod.gui.client.style.BwrStyle.Status;
import dev.bwr.mod.gui.client.style.Layout;
import dev.bwr.mod.gui.client.style.UiElement;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

import java.util.ArrayList;
import java.util.List;

/** The radwaste machines' readout: a headline, the readings and the buttons the machine names (labels come from the machine). */
public class RadwasteScreen extends BwrScreen<RadwasteMenu> {
    private static final int ROWS = 12;
    private final BwrButton[] buttons = new BwrButton[RadwasteMenu.MAX_BUTTONS];

    public RadwasteScreen(RadwasteMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 380, 252);
    }

    private static Status status(int s) {
        return switch (s) { case 3 -> Status.ALARM; case 2 -> Status.CAUTION; case 1 -> Status.NORMAL; default -> Status.NONE; };
    }

    private BwrButton button(int i) {
        if (buttons[i] == null) {
            buttons[i] = BwrButton.secondary("Action", "The machine's action.", b -> menu.sendCommand(i)).lamp(() -> i < menu.buttons.size() && menu.buttons.get(i).lit() ? Status.NORMAL : Status.OFF);
        }
        return buttons[i];
    }

    @Override
    protected UiElement buildUi() {
        List<UiElement> rows = new ArrayList<>();
        for (int i = 0; i < ROWS; i++) {
            final int index = i;
            rows.add(Layout.row(() -> index < menu.lines.size() ? menu.lines.get(index).label() : "",
                    () -> index < menu.lines.size() ? menu.lines.get(index).value() : "",
                    () -> index < menu.lines.size() ? menu.lines.get(index).unit() : "")
                    .status(() -> index < menu.lines.size() ? status(menu.lines.get(index).status()) : Status.NONE)
                    .showIf(() -> index < menu.lines.size()));
        }
        var controls = Layout.controls(BwrStyle.SP1);
        for (int i = 0; i < RadwasteMenu.MAX_BUTTONS; i++) {
            final int index = i;
            controls.add(button(i), 1, () -> index < menu.buttons.size());
        }
        return Layout.column(BwrStyle.SP2,
                Layout.statusLine(() -> status(menu.headlineStatus), () -> menu.headline.isEmpty() ? "Waiting for the machine to report" : menu.headline, null),
                Layout.card("Readings", rows.toArray(new UiElement[0])),
                controls.showIf(() -> !menu.buttons.isEmpty()),
                Layout.note("Water lines join the flanges. Nothing here acts on its own."));
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        for (int i = 0; i < buttons.length; i++) {
            if (buttons[i] != null && i < menu.buttons.size()) {
                buttons[i].setMessage(Component.literal(menu.buttons.get(i).label()));
                buttons[i].setTooltipText(menu.buttons.get(i).tip());
            }
        }
    }
}
