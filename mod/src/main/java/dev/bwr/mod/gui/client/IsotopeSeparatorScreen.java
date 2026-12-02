package dev.bwr.mod.gui.client;

import dev.bwr.core.isotope.IsotopeExtraction;
import dev.bwr.core.fuel.SpentFuel;
import dev.bwr.mod.gui.IsotopeSeparatorMenu;
import dev.bwr.mod.gui.client.style.BwrStyle;
import dev.bwr.mod.gui.client.style.BwrStyle.Status;
import dev.bwr.mod.gui.client.style.BwrStyle.Type;
import dev.bwr.mod.gui.client.style.Layout;
import dev.bwr.mod.gui.client.style.Ui;
import dev.bwr.mod.gui.client.style.UiElement;
import dev.bwr.mod.isotope.Isotopes;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

import java.util.List;
import java.util.Locale;

/**
 * The isotope separator: the waste slot and the four product slots on the left (captions over the slots the menu placed),
 * and on the right what one waste item yields, what the machine holds in fractions and its progress. The item-machine
 * template of the fabricator: a progress arrow runs from the waste slot to the first capsule slot, and the stored energy
 * is a full-height column beside the cards (a bar in the second card where the window is too narrow for it).
 */
public class IsotopeSeparatorScreen extends BwrScreen<IsotopeSeparatorMenu> {

    private static final int LEFT_COLUMN = 164;
    private static final IsotopeExtraction.Split PER_ITEM = IsotopeExtraction.split(SpentFuel.GRAINS_PER_NINTH);

    /** Width of the energy column's sub-panel, and the panel width from which there is room for it. */
    private static final int ENERGY_COLUMN = 36;
    private static final int WIDE_FROM = 360;

    public IsotopeSeparatorScreen(IsotopeSeparatorMenu menu, Inventory inventory, Component title) {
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

    private static String grams(long grains) {
        return String.format(Locale.ROOT, "%.1f", IsotopeExtraction.grams(grains));
    }

    /** The tags under the machine's slots: blue where it takes items, amber where it gives them. */
    @Override
    protected int slotTag(net.minecraft.world.inventory.Slot slot) {
        return isTraySlot(slot) ? 0 : slot.index == 0 ? BwrStyle.SLOT_IN : BwrStyle.SLOT_OUT;
    }

    @Override
    protected UiElement buildUi() {
        var line = Layout.line(() -> "Waste in, capsules out", Type.CAPTION)
                .tip("Takes fission-product waste from the reprocessing plant. Stripped waste cannot be put back in: its isotopes are gone.");
        var slots = Layout.card("Waste", line, Layout.gap(20), new SlotCaptions(), Layout.gap(2), Layout.gap(18));
        var left = Layout.column(BwrStyle.SP2, slots, Layout.flex());

        var perItem = Layout.card("One waste item yields",
                Layout.row("Sr-90", () -> grams(PER_ITEM.strontium()), "g")
                        .tip("Strontium-90 with its yttrium-90: 0.92 W per gram. A capsule is 250 g."),
                Layout.row("Cs-137", () -> grams(PER_ITEM.caesium()), "g")
                        .tip("Caesium-137 with barium-137m: strong gamma, 0.42 W per gram when the gamma is absorbed. A capsule is 250 g."),
                Layout.row("Am-241", () -> grams(PER_ITEM.americium()), "g")
                        .tip("Americium-241, grown in from plutonium-241: 0.115 W per gram, a half-life of 432 years. A capsule is 250 g."),
                Layout.row("Stripped", () -> grams(PER_ITEM.stripped()), "g")
                        .tip("What is left of the 5 kg item: the same mass, minus the three isotopes.")).compact();

        var holding = Layout.card("Held in the machine",
                Layout.row("Sr-90", () -> grams(menu.strontiumGrains), "g"),
                Layout.row("Cs-137", () -> grams(menu.caesiumGrains), "g"),
                Layout.row("Am-241", () -> grams(menu.americiumGrains), "g"),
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
        split.add(Layout.column(BwrStyle.SP1, perItem, holding), 1);
        split.fixed(energyColumn.showIf(this::wide), ENERGY_COLUMN);
        return Layout.column(BwrStyle.SP2,
                Layout.note("There is no isotope separator here.").body().status(() -> Status.ALARM).showIf(() -> !menu.present),
                split.showIf(() -> menu.present));
    }

    private final class SlotCaptions extends UiElement {
        private static final String[] NAMES = {"Waste", "Sr", "Cs", "Am", "Strip"};
        private static final String[] HELP = {
                "Fission-product waste, from the reprocessing plant. Hoppers and pipes may fill this slot.",
                "Strontium-90 capsules, 250 g each: the best RTG fuel here, 0.92 W/g and a 28.9 year half-life.",
                "Caesium-137 capsules: dangerous to carry, 0.42 W/g in an RTG that absorbs the gamma.",
                "Americium-241 capsules: weak, long-lived heat, and the Am-Be startup source's isotope.",
                "Stripped waste: the mass the isotopes were taken from. It cannot be separated again."};

        @Override
        protected int measure(int width) {
            return 10;
        }

        private int centre(int i) {
            return leftPos + menu.getSlot(i).x + 8;
        }

        @Override
        public void render(GuiGraphics g, int mouseX, int mouseY) {
            for (int i = 0; i < NAMES.length; i++) {
                Ui.textCentred(g, NAMES[i], centre(i), y + 1, Type.CAPTION, BwrStyle.TEXT_SECONDARY);
            }
            // the progress arrow, between the well of the waste slot and the well of the first capsule slot
            int from = leftPos + menu.getSlot(IsotopeSeparatorMenu.SLOT_INPUT).x + 19;
            int to = leftPos + menu.getSlot(IsotopeSeparatorMenu.SLOT_STRONTIUM).x - 3;
            Ui.progressArrow(g, from, topPos + menu.getSlot(IsotopeSeparatorMenu.SLOT_INPUT).y + 4, to - from, menu.progress(), Status.NORMAL.colour);
        }

        @Override
        public List<Component> tooltipAt(int mouseX, int mouseY) {
            if (!contains(mouseX, mouseY)) {
                return List.of();
            }
            for (int i = 0; i < NAMES.length; i++) {
                if (Math.abs(mouseX - centre(i)) <= 14) {
                    return List.of(Component.literal(HELP[i]));
                }
            }
            return List.of();
        }

        @Override
        public void narrate(List<String> out) {
            out.add("Slots: waste in; strontium, caesium, americium capsules and stripped waste out. Progress "
                    + String.format(Locale.ROOT, "%.0f", 100.0 * menu.progress()) + " percent");
        }
    }
}
