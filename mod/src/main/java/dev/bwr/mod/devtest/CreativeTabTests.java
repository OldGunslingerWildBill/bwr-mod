package dev.bwr.mod.devtest;

import dev.bwr.mod.registry.BwrItems;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The creative tabs of the mod (main, machinery, panels, fuel): every registered item is offered in exactly one of them,
 * so a tab can be reorganised or a new item added without one being lost or listed twice.
 */
@GameTestHolder("bwr")
@PrefixGameTestTemplate(false)
public final class CreativeTabTests {

    /**
     * Registered but offered in no tab, as before the tabs were split (alpha.62): blocks and items kept only so old saves
     * load, things that exist only as the product or the wreck of something else, and the two turbine pump blocks that are
     * placed through their turbine. An item is added here on purpose or it is in a tab.
     */
    private static final Set<String> NOT_OFFERED = Set.of("safety_relief_valve", "suppression_pool_quencher", "annunciator",
            "hpci_turbine_pump", "rcic_turbine_pump", "turbine_shaft_wreck", "cobalt_sample",
            "strontium_90_capsule", "caesium_137_capsule", "americium_241_capsule");

    private static Map<String, CreativeModeTab> tabs() {
        Map<String, CreativeModeTab> tabs = new java.util.LinkedHashMap<>();
        for (var entry : BuiltInRegistries.CREATIVE_MODE_TAB.entrySet()) {
            if (entry.getKey().location().getNamespace().equals("bwr")) tabs.put(entry.getKey().location().getPath(), entry.getValue());
        }
        return tabs;
    }

    @GameTest(template = "empty")
    public static void everyItemIsInExactlyOneCreativeTab(GameTestHelper h) {
        // The tab's display list is filled only when it is built; build it here so the check does not depend on test order.
        CreativeModeTabs.tryRebuildTabContents(h.getLevel().enabledFeatures(), true, h.getLevel().registryAccess());
        Map<Item, List<String>> where = new HashMap<>();
        for (var tab : tabs().entrySet()) {
            Set<Item> items = new java.util.HashSet<>();
            for (var stack : tab.getValue().getDisplayItems()) items.add(stack.getItem());
            h.assertTrue(!items.isEmpty(), "the " + tab.getKey() + " tab is empty");
            for (Item item : items) where.computeIfAbsent(item, i -> new ArrayList<>()).add(tab.getKey());
        }
        Set<String> wrong = new TreeSet<>();
        int offered = 0;
        for (Item item : BuiltInRegistries.ITEM) {
            var id = BuiltInRegistries.ITEM.getKey(item);
            if (!id.getNamespace().equals("bwr")) continue;
            List<String> in = where.getOrDefault(item, List.of());
            boolean hidden = NOT_OFFERED.contains(id.getPath());
            if (in.size() > 1) wrong.add(id.getPath() + " is in " + in);
            else if (in.isEmpty() && !hidden) wrong.add(id.getPath() + " is in no tab");
            else if (!in.isEmpty() && hidden) wrong.add(id.getPath() + " is listed as not offered but is in " + in);
            offered += in.size();
        }
        for (Item item : where.keySet()) {
            if (!BuiltInRegistries.ITEM.getKey(item).getNamespace().equals("bwr")) wrong.add(BuiltInRegistries.ITEM.getKey(item) + " is not this mod's item");
        }
        h.assertTrue(wrong.isEmpty(), "creative tabs: " + wrong);
        h.assertTrue(offered > 250, "only " + offered + " items offered");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theFourTabsHoldWhatTheirNamesSay(GameTestHelper h) {
        CreativeModeTabs.tryRebuildTabContents(h.getLevel().enabledFeatures(), true, h.getLevel().registryAccess());
        h.assertTrue(tabs().keySet().equals(Set.of("main", "machinery", "panels", "fuel")), "tabs: " + tabs().keySet());
        expect(h, BwrItems.TAB.get(), "main", BwrItems.REACTOR_CONTROLLER.get(), BwrItems.REACTOR_VESSEL.get(),
                BwrItems.CONTAINMENT_AIRLOCK.get(), BwrItems.SUPPRESSION_POOL_WALL.get(), BwrItems.SPENT_FUEL_POOL_WALL.get(), BwrItems.GUIDE_BOOK.get());
        expect(h, BwrItems.MACHINERY_TAB.get(), "machinery", BwrItems.HP_TURBINE.get(), BwrItems.MSIV.get(), BwrItems.RHR_PUMP.get(),
                BwrItems.HIGH_PRESSURE_WATER_PIPE.get(), BwrItems.ARABELLE_CONDENSER.get(), BwrItems.NATURAL_DRAFT_TOWER.get(),
                BwrItems.LP_FEEDWATER_HEATER.get(), BwrItems.RADWASTE_COLLECTOR_TANK.get(), BwrItems.OFF_GAS_HOLDUP_BED.get(),
                BwrItems.RTG.get(), BwrItems.BUILDING_CRANE_CONSOLE.get(), BwrItems.RWCU_PUMP.get());
        expect(h, BwrItems.PANELS_TAB.get(), "panels", BwrItems.CONTROL_PANEL_VERTICAL.get(), BwrItems.CONTROL_PANEL_BENCHBOARD.get(),
                BwrItems.PUSHBUTTON.get(), BwrItems.ANNUNCIATOR_BOX.get(), BwrItems.PANEL_WRENCH.get(), BwrItems.PANEL_LINKER.get(),
                BwrItems.PANEL_KEY.get(), BwrItems.KEY_BLANK.get(), BwrItems.KEY_MACHINE.get(), BwrItems.REDSTONE_CONVERTER.get(),
                BwrItems.BOARD_BLUEPRINT.get());
        expect(h, BwrItems.FUEL_TAB.get(), "fuel", BwrItems.FUEL_ASSEMBLY.get(), BwrItems.URANIUM_INGOT.get());
        h.succeed();
    }

    private static void expect(GameTestHelper h, CreativeModeTab tab, String name, Item... items) {
        for (Item item : items) {
            h.assertTrue(tab.getDisplayItems().stream().anyMatch(stack -> stack.is(item)),
                    BuiltInRegistries.ITEM.getKey(item).getPath() + " is not in the " + name + " tab");
        }
    }
}
