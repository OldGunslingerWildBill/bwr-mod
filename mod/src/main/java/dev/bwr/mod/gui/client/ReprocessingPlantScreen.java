package dev.bwr.mod.gui.client;

import dev.bwr.core.fuel.SpentFuel;
import dev.bwr.mod.fuel.FuelAssemblies;
import dev.bwr.mod.fuel.FuelAssemblyData;
import dev.bwr.mod.fuel.Reprocessing;
import dev.bwr.mod.gui.ReprocessingPlantMenu;
import dev.bwr.mod.gui.client.style.BwrStyle;
import dev.bwr.mod.gui.client.style.BwrStyle.Status;
import dev.bwr.mod.gui.client.style.BwrStyle.Type;
import dev.bwr.mod.gui.client.style.Layout;
import dev.bwr.mod.gui.client.style.Ui;
import dev.bwr.mod.gui.client.style.UiElement;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Locale;

/**
 * The reprocessing plant: the spent assembly slot and the three product slots on the left, and on the right what the
 * assembly in the slot will yield, what the plant holds in fractions, progress and the stored energy.
 *
 * <p>Layout, the item-machine template of the fabricator: the left column holds the card whose slot wells are the menu's
 * own slots (the captions are laid out to sit over them, and a progress arrow runs from the spent assembly's slot to the
 * first product slot) and, below it, the inventory tray; the right column is two cards, and beside them the stored
 * energy as a full-height column. Where the window is too narrow for the column (the smallest GUI size) the energy is a
 * bar in the second card, as it was. The panel is as tall as the menu's slot positions make it, 224 px, which fits 320 x 240.
 */
public class ReprocessingPlantScreen extends BwrScreen<ReprocessingPlantMenu> {

    private static final int LEFT_COLUMN = 164;
    /** Width of the energy column's sub-panel, and the panel width from which there is room for it. */
    private static final int ENERGY_COLUMN = 36;
    private static final int WIDE_FROM = 360;

    public ReprocessingPlantScreen(ReprocessingPlantMenu menu, Inventory inventory, Component title) {
        // 40 px wider than the first version: the room the energy column takes
        super(menu, inventory, title, 376, 224);
    }

    private boolean wide() {
        return imageWidth >= WIDE_FROM;
    }

    @Override
    protected boolean trayLimitsBody() {
        return false;
    }

    private static String number(long grains, long unit) {
        return String.format(Locale.ROOT, "%.2f", grains / (double) unit);
    }

    private static String held(long grains, long unit) {
        return String.format(Locale.ROOT, "%.3f", grains / (double) unit);
    }

    /** One line about what is in the input slot. */
    private String inputLine() {
        ItemStack held = menu.assembly();
        if (held.isEmpty()) {
            return "Put a spent assembly in the first slot";
        }
        FuelAssemblyData data = FuelAssemblies.dataOf(held);
        if (!Reprocessing.accepts(held)) {
            return "This assembly is refused";
        }
        if (menu.assemblyTooHot()) {
            return String.format(Locale.ROOT, "Too hot: %.0f kW (limit %.0f)", menu.assemblyDecayWatts() / 1000.0,
                    dev.bwr.mod.fuel.SpentFuelHeat.reprocessingLimitWatts() / 1000.0);
        }
        return String.format(Locale.ROOT, "%s, burnup %.1f GWd/t", data.fuelTypeName(), data.burnupMwdPerTonne() / 1000.0);
    }

    /** The tags under the machine's slots: blue where it takes items, amber where it gives them. */
    @Override
    protected int slotTag(net.minecraft.world.inventory.Slot slot) {
        return isTraySlot(slot) ? 0 : slot.index == 0 ? BwrStyle.SLOT_IN : BwrStyle.SLOT_OUT;
    }

    @Override
    protected UiElement buildUi() {
        var input = Layout.line(this::inputLine, Type.CAPTION)
                .tip("A fresh assembly (no burnup) is refused, and so is a thorium one: this plant makes plutonium and uranium. "
                        + "An assembly whose decay heat is above the plant's limit waits until it has cooled: keep it in a spent fuel pool.");
        var slots = Layout.card("Spent fuel",
                input,
                Layout.gap(20),
                new SlotCaptions(),
                Layout.gap(2),
                Layout.gap(18));
        var left = Layout.column(BwrStyle.SP2, slots, Layout.flex());

        var expected = Layout.card("This assembly yields",
                Layout.row("Plutonium", () -> menu.expectedSplit() == null ? "-" : number(menu.expectedSplit().plutonium(), Reprocessing.GRAINS_PER_NUGGET), "nuggets")
                        .tip("Plutonium nuggets (nine to an ingot). The plant keeps the fractions and releases a nugget when it holds one."),
                Layout.row("Depleted U", () -> menu.expectedSplit() == null ? "-" : number(menu.expectedSplit().uranium(), Reprocessing.GRAINS_PER_INGOT), "ingots")
                        .tip("The uranium that is left, returned as depleted uranium ingots."),
                Layout.row("Waste", () -> menu.expectedSplit() == null ? "-" : number(menu.expectedSplit().fissionProducts(), Reprocessing.GRAINS_PER_NUGGET), "items")
                        .tip("The fissioned mass, as fission-product waste. Nothing uses it."),
                Layout.row("Heavy metal", () -> menu.expectedSplit() == null ? "-" : "4.00", "ingots")
                        .tip("The three add up to the four ingots of heavy metal in an assembly; nothing is made or lost.")).compact();

        var holding = Layout.card("Held in the plant",
                Layout.row("Plutonium", () -> held(menu.plutoniumGrains, Reprocessing.GRAINS_PER_NUGGET), "nuggets")
                        .tip("Fractions are kept from one assembly to the next; a whole nugget moves to its slot."),
                Layout.row("Depleted U", () -> held(menu.uraniumGrains, Reprocessing.GRAINS_PER_INGOT), "ingots"),
                Layout.row("Waste", () -> held(menu.wasteGrains, Reprocessing.GRAINS_PER_NUGGET), "items"),
                Layout.meter("Progress", menu::progress, null, () -> String.format(Locale.ROOT, "%.1f%%", 100.0 * menu.progress())).label("Progress"),
                Layout.meter("Stored energy", () -> menu.energyCapacity > 0 ? (double) menu.energyStored / menu.energyCapacity : 0.0,
                        () -> menu.energyStored > 0 ? Status.NONE : Status.CAUTION,
                        () -> String.format(Locale.ROOT, "%,d FE", menu.energyStored)).label("Energy").showIf(() -> !wide())).compact();
        var energyColumn = Layout.card("",
                Layout.tank("Stored energy", "FE", () -> menu.energyCapacity > 0 ? (double) menu.energyStored / menu.energyCapacity : 0.0,
                                BwrStyle.ENERGY, () -> FuelFabricatorScreen.shortEnergy(menu.energyStored))
                        .status(() -> menu.energyStored > 0 ? Status.NONE : Status.CAUTION)
                        .tip(() -> List.of(Component.literal(String.format(Locale.ROOT, "Stored energy: %,d of %,d FE", menu.energyStored, menu.energyCapacity))))).compact();

        var split = Layout.split(BwrStyle.SP1);
        split.fixed(left, LEFT_COLUMN);
        split.add(Layout.column(BwrStyle.SP1, expected, holding), 1);
        split.fixed(energyColumn.showIf(this::wide), ENERGY_COLUMN);
        return Layout.column(BwrStyle.SP2,
                Layout.note("There is no reprocessing plant here.").body().status(() -> Status.ALARM).showIf(() -> !menu.present),
                split.showIf(() -> menu.present));
    }

    /** The four captions over the slot wells, each centred on its slot: where the menu put them, so they cannot drift. */
    private final class SlotCaptions extends UiElement {
        private static final String[] NAMES = {"Spent", "Pu", "Dep. U", "Waste"};
        private static final String[] HELP = {
                "A spent fuel assembly, from the reactor or taken out of it: one with burnup. Hoppers and pipes may fill this slot; a fresh assembly is refused.",
                "Plutonium nuggets, nine to an ingot. The fabricator's MOX route takes them.",
                "Depleted uranium ingots: the uranium that is left, whatever its enrichment. Blankets and the MOX matrix are made from it.",
                "Fission-product waste. Nothing uses it and it cannot be crafted."};
        private static final int[] SLOT = {ReprocessingPlantMenu.SLOT_INPUT, ReprocessingPlantMenu.SLOT_PLUTONIUM,
                ReprocessingPlantMenu.SLOT_URANIUM, ReprocessingPlantMenu.SLOT_WASTE};

        @Override
        protected int measure(int width) {
            return 10;
        }

        private int centre(int i) {
            return leftPos + menu.getSlot(SLOT[i]).x + 8;
        }

        @Override
        public void render(GuiGraphics g, int mouseX, int mouseY) {
            for (int i = 0; i < NAMES.length; i++) {
                Ui.textCentred(g, NAMES[i], centre(i), y + 1, Type.CAPTION, BwrStyle.TEXT_SECONDARY);
            }
            // the progress arrow, between the well of the spent assembly's slot and the well of the first product slot
            int from = leftPos + menu.getSlot(ReprocessingPlantMenu.SLOT_INPUT).x + 19;
            int to = leftPos + menu.getSlot(ReprocessingPlantMenu.SLOT_PLUTONIUM).x - 3;
            Ui.progressArrow(g, from, topPos + menu.getSlot(ReprocessingPlantMenu.SLOT_INPUT).y + 4, to - from, menu.progress(), Status.NORMAL.colour);
        }

        @Override
        public List<Component> tooltipAt(int mouseX, int mouseY) {
            if (!contains(mouseX, mouseY)) {
                return List.of();
            }
            for (int i = 0; i < NAMES.length; i++) {
                if (Math.abs(mouseX - centre(i)) <= 18) {
                    return List.of(Component.literal(HELP[i]));
                }
            }
            return List.of();
        }

        @Override
        public void narrate(List<String> out) {
            out.add("Slots: spent assembly in, plutonium out, depleted uranium out, waste out. Progress "
                    + String.format(Locale.ROOT, "%.0f", 100.0 * menu.progress()) + " percent");
        }
    }
}
