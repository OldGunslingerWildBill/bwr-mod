package dev.bwr.mod.gui.client;

import dev.bwr.mod.gui.CaskMenu;
import dev.bwr.mod.gui.client.style.BwrButton;
import dev.bwr.mod.gui.client.style.BwrStyle;
import dev.bwr.mod.gui.client.style.BwrStyle.Status;
import dev.bwr.mod.gui.client.style.GaugeArt;
import dev.bwr.mod.gui.client.style.Layout;
import dev.bwr.mod.gui.client.style.UiElement;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

import java.util.List;
import java.util.Locale;

/**
 * The dry storage cask's screen. The big readouts are the peak cladding temperature (a seven-segment window and an edgewise meter with the
 * 400 C licence limit marked) and the heat load; under them the canister shell, the outer surface, the air at the vents and what the vents are
 * doing. SEAL / UNSEAL is the one command.
 */
public class CaskScreen extends BwrScreen<CaskMenu> {
    /** 0 to 600 C in 20 degree graduations, numbered every 100, the limit at 400 and the short-term limit at 570 marked red. */
    static final GaugeArt.Scale CLAD_SCALE = new GaugeArt.Scale(0, 600, 100, 50, 20, 1, 400,
            List.of(new GaugeArt.Band(0, 350, BwrStyle.ZONE_NORMAL, false), new GaugeArt.Band(400, 600, BwrStyle.ZONE_LIMIT, true)),
            "", "C", "");

    private BwrButton seal;

    public CaskScreen(CaskMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 360, 236);
    }

    private Status cladStatus() {
        return menu.claddingC >= menu.limitC ? Status.ALARM : menu.claddingC >= menu.limitC - 40.0 ? Status.CAUTION : Status.NORMAL;
    }

    private String state() {
        String vents = menu.inWater ? "water" : menu.inletsOpen == 4 && menu.outletsOpen == 4 ? "air" : "BLOCKED";
        return (menu.sealed ? "sealed, " : menu.assemblies > 0 ? "open, " : "empty, ") + vents;
    }

    private static String time(double s) {
        if (Double.isInfinite(s) || Double.isNaN(s)) return "never";
        if (s <= 0) return "over the limit";
        return s < 7200 ? num(s / 60, 0) + " min" : s < 172800 ? num(s / 3600, 1) + " h" : num(s / 86400, 1) + " days";
    }

    @Override
    protected UiElement buildUi() {
        if (seal == null) {
            seal = BwrButton.secondary("SEAL / UNSEAL", "Seal the canister (drained, dried and welded, out of the water: lift the loaded cask out of the pool with the crane onto a dry pad first) or open it again (in the pool). The crane lifts a loaded cask out of the pool open or sealed, but only a sealed one goes onto a transporter.",
                    b -> menu.sendCommand(CaskMenu.CMD_SEAL));
        }
        var top = Layout.split(BwrStyle.SP1);
        top.add(Layout.display("Cladding", () -> num(menu.claddingC, 0), () -> "C").segments()
                .lit(() -> menu.present ? cladStatus() : Status.OFF), 1);
        top.add(Layout.display("Heat load", () -> num(menu.heatKw, 1), () -> "kW").segments(), 1);
        var temps = Layout.card("Temperatures",
                top,
                Layout.gap(2),
                Layout.edgewise("cask-cladding", CLAD_SCALE, () -> menu.claddingC, 18, "Cladding temperature meter",
                                () -> num(menu.claddingC, 0) + " degrees C, limit " + num(menu.limitC, 0))
                        .aspect(12)
                        .tip("Peak fuel cladding temperature in degrees C. The index triangle is the 400 C limit for normal storage; red above it."),
                Layout.gap(2),
                Layout.row("Assemblies loaded", () -> menu.assemblies + " of " + menu.capacity, ""),
                Layout.row("Cladding limit", () -> num(menu.limitC, 0), "C").status(this::cladStatus)
                        .tip("The licence limit for dry storage under normal conditions (570 C for a short-term event)."),
                Layout.row("Canister shell", () -> num(menu.shellC, 0), "C"),
                Layout.row("Outer surface", () -> num(menu.surfaceC, 0), "C")
                        .tip("The concrete overpack's outside: what a player touches."),
                Layout.row("Time to the limit", () -> time(menu.secondsToLimit), "")
                        .status(() -> menu.secondsToLimit < 86400 ? Status.ALARM : menu.secondsToLimit < 7 * 86400 ? Status.CAUTION : Status.NONE)
                        .tip("How long the cladding takes to reach the limit if the cask keeps its present cooling and heat. Never: it settles below.")).compact();
        var air = Layout.card("Cooling",
                Layout.row("State", this::state, "").status(() -> !menu.inWater && (menu.inletsOpen < 4 || menu.outletsOpen < 4) ? Status.ALARM : Status.NONE),
                Layout.row("Inlet vents open", () -> menu.inletsOpen + " of 4", "").status(() -> menu.inletsOpen < 4 && !menu.inWater ? Status.ALARM : Status.NONE)
                        .tip("The four low vents. A block placed against one shuts it."),
                Layout.row("Outlet vents open", () -> menu.outletsOpen + " of 4", "").status(() -> menu.outletsOpen < 4 && !menu.inWater ? Status.ALARM : Status.NONE)
                        .tip("The four high vents. A block placed against one shuts it."),
                Layout.row("Air in", () -> num(menu.airInC, 0), "C"),
                Layout.row("Air out", () -> menu.inWater ? "-" : num(menu.airOutC, 0), "C"),
                Layout.row("Air flow", () -> menu.inWater ? "-" : num(menu.airKgPerS, 2), "kg/s")
                        .tip("Air drawn up between the canister and the overpack by its own warmth: no fan, no power."),
                Layout.row("Water over the fuel", () -> menu.inWater || menu.waterCoverM > 0 ? num(Math.max(0, menu.waterCoverM), 1) : "-", "m")
                        .tip("Loading fuel needs 1.5 m of water over the assemblies' handles.")).compact();
        return Layout.column(BwrStyle.SP2,
                Layout.note("This cask has gone.").body().status(() -> Status.ALARM).showIf(() -> !menu.present),
                Layout.column(BwrStyle.SP2,
                        Layout.split(BwrStyle.SP2, temps, air),
                        Layout.note(() -> menu.lastMessage.isEmpty() ? "" : menu.lastMessage).maxLines(3).status(() -> Status.CAUTION)
                                .showIf(() -> !menu.lastMessage.isEmpty()),
                        Layout.controls(BwrStyle.SP2).add(seal, 1)).showIf(() -> menu.present));
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        seal.active = menu.present && (menu.sealed || menu.assemblies > 0);
    }
}
