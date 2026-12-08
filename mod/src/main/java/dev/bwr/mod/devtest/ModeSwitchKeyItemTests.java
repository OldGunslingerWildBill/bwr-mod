package dev.bwr.mod.devtest;

import dev.bwr.mod.panel.PanelOps;
import dev.bwr.mod.panel.component.ModeSwitchData;
import dev.bwr.mod.panel.component.OperateAction;
import dev.bwr.mod.panel.component.PanelComponent;
import dev.bwr.mod.panel.component.PanelKeyItem;
import dev.bwr.mod.registry.BwrItems;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * Review finding 10 for the Reactor Mode Switch: the key that comes back is the key that went in, whole (a long name, lore, custom data), through removal, save and reload, and dismantling.
 */
@GameTestHolder("bwr")
@PrefixGameTestTemplate(false)
public final class ModeSwitchKeyItemTests {
    private ModeSwitchKeyItemTests() {
    }

    private static final long CODE_A = 0x4F2A_1111_2222_3333L;

    private static void check(GameTestHelper helper, boolean condition, String message) {
        helper.assertTrue(condition, message);
    }

    private static int keysHeld(ModeSwitchTests.Stage s) {
        int n = 0;
        var inv = s.player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (PanelKeyItem.bitting(inv.getItem(i)) == CODE_A) {
                n += inv.getItem(i).getCount();
            }
        }
        return n;
    }

    private static ItemStack fancyKey() {
        ItemStack key = PanelKeyItem.cutKey(CODE_A, "OPS");
        key.set(DataComponents.CUSTOM_NAME, Component.literal("The Shift Supervisor's Own Reactor Key Number Seven"));
        key.set(DataComponents.LORE, new ItemLore(List.of(Component.literal("Do not lend"))));
        CompoundTag extra = new CompoundTag();
        extra.putString("owner", "night shift");
        key.set(DataComponents.CUSTOM_DATA, CustomData.of(extra));
        return key;
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void theKeyThatComesBackIsTheKeyThatWentInWholeAfterRemovalSaveAndDismantling(GameTestHelper helper) {
        ModeSwitchTests.Stage.run(helper, 42, s -> {
            s.panel();
            PanelComponent sw = s.put(helper, BwrItems.REACTOR_MODE_SWITCH.get());
            ModeSwitchData data = (ModeSwitchData) sw.data();
            ItemStack original = fancyKey();
            s.hands(original.copy(), ItemStack.EMPTY);
            check(helper, s.operate(sw, OperateAction.PRESS, 1) && data.keyIn, "key in");
            // immediate removal
            s.hands(ItemStack.EMPTY, ItemStack.EMPTY);
            s.sneak(true);
            check(helper, s.operate(sw, OperateAction.PRESS, 1) && !data.keyIn, "key out at SHUTDOWN");
            s.sneak(false);
            ItemStack back = s.player.getMainHandItem();
            check(helper, back.getCount() == 1 && ItemStack.isSameItemSameComponents(original, back), "immediate removal returns the same key: " + back);

            // save and reload of the panel block entity
            s.hands(back.copy(), ItemStack.EMPTY);
            s.operate(sw, OperateAction.PRESS, 1);
            check(helper, data.keyIn, "key in again");
            var registries = s.level.registryAccess();
            CompoundTag saved = s.be().saveWithFullMetadata(registries);
            s.be().loadWithComponents(saved, registries);
            PanelComponent reloaded = s.be().owned().get(0);
            ModeSwitchData after = (ModeSwitchData) reloaded.data();
            check(helper, after != data && after.keyIn, "the switch was rebuilt from the save with the key inside");
            ItemStack fromSave = after.keyStack();
            check(helper, fromSave.getCount() == 1 && ItemStack.isSameItemSameComponents(original, fromSave), "save and reload keep the key whole: " + fromSave);

            // dismantling the panel
            s.level.setBlock(s.origin, Blocks.AIR.defaultBlockState(), 3);
            List<ItemEntity> items = s.level.getEntitiesOfClass(ItemEntity.class, new AABB(s.origin).inflate(4));
            long whole = items.stream().filter(e -> ItemStack.isSameItemSameComponents(original, e.getItem()) && e.getItem().getCount() == 1).count();
            check(helper, whole == 1, "a dismantled panel drops the key whole, once (found " + whole + " of " + items.size() + " items)");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void aKeySavedByAnOlderVersionStillOperatesItsLock(GameTestHelper helper) {
        ModeSwitchTests.Stage.run(helper, 43, s -> {
            s.panel();
            PanelComponent sw = s.put(helper, BwrItems.REACTOR_MODE_SWITCH.get());
            ModeSwitchData data = (ModeSwitchData) sw.data();
            CompoundTag old = new CompoundTag();   // bitting, tag and name only: no "KeyItem"
            old.putBoolean("RequireKey", true);
            old.putLong("LockCode", CODE_A);
            old.putBoolean("KeyIn", true);
            old.putLong("KeyBitting", CODE_A);
            old.putString("KeyTag", "OPS");
            old.putString("KeyName", "Boss");
            data.load(old);
            s.hands(ItemStack.EMPTY, ItemStack.EMPTY);
            check(helper, s.operate(sw, OperateAction.PRESS, 1) && sw.output(0) == 1.0, "the key left in turns the switch");
            s.operate(sw, OperateAction.SET, 0);
            s.sneak(true);
            check(helper, s.operate(sw, OperateAction.PRESS, 1) && !data.keyIn, "and comes out");
            s.sneak(false);
            ItemStack key = s.player.getMainHandItem();
            check(helper, PanelKeyItem.bitting(key) == CODE_A && PanelKeyItem.cut(key).tag().equals("OPS")
                    && key.get(DataComponents.CUSTOM_NAME) != null && key.get(DataComponents.CUSTOM_NAME).getString().equals("Boss"),
                    "the rebuilt key: " + key);
            s.hands(ItemStack.EMPTY, key.copy());
            check(helper, s.operate(sw, OperateAction.TURN, 1) && sw.output(0) == 1.0, "the recovered key operates the lock from the off hand");
        });
    }
}
