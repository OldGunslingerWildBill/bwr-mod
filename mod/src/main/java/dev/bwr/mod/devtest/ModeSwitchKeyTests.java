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
 * Review finding 9 for the Reactor Mode Switch: a key left inside when "Requires key" is turned off comes back exactly once, and the switch
 * then operates as an ordinary selector.
 */
@GameTestHolder("bwr")
@PrefixGameTestTemplate(false)
public final class ModeSwitchKeyTests {
    private ModeSwitchKeyTests() {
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

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void turningKeyModeOffGivesTheKeyInsideBackOnce(GameTestHelper helper) {
        ModeSwitchTests.Stage.run(helper, 40, s -> {
            s.panel();
            PanelComponent sw = s.put(helper, BwrItems.REACTOR_MODE_SWITCH.get());
            ModeSwitchData data = (ModeSwitchData) sw.data();
            s.hands(PanelKeyItem.cutKey(CODE_A, ""), ItemStack.EMPTY);
            check(helper, s.operate(sw, OperateAction.PRESS, 1) && data.keyIn, "key in at SHUTDOWN");
            CompoundTag off = new CompoundTag();
            off.putBoolean("RequireKey", false);
            check(helper, s.configure(sw, off) && !data.requireKey, "the wrench turns key mode off");
            check(helper, !data.keyIn && keysHeld(s) == 1, "the key came back to the player when key mode went off (held " + keysHeld(s) + ", keyIn " + data.keyIn + ")");
            s.hands(ItemStack.EMPTY, ItemStack.EMPTY);
            s.sneak(true);
            check(helper, s.operate(sw, OperateAction.PRESS, 1) && sw.output(0) == 1.0, "sneak-click then simply turns the selector");
            s.sneak(false);
            check(helper, keysHeld(s) == 1, "and no second key appears");
            // the saved slot is clear too
            check(helper, !data.toTag().getBoolean("KeyIn"), "the cleared slot is what gets saved");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void aSavedDisabledSwitchHoldingAKeyGivesItBackOnceThenOperatesWithoutOne(GameTestHelper helper) {
        ModeSwitchTests.Stage.run(helper, 41, s -> {
            s.panel();
            PanelComponent sw = s.put(helper, BwrItems.REACTOR_MODE_SWITCH.get());
            ModeSwitchData data = (ModeSwitchData) sw.data();
            CompoundTag old = new CompoundTag();
            old.putBoolean("RequireKey", false);
            old.putLong("LockCode", CODE_A);
            old.putBoolean("KeyIn", true);
            old.putLong("KeyBitting", CODE_A);
            old.putString("KeyTag", "");
            old.putString("KeyName", "");
            data.load(old);
            check(helper, !data.requireKey && data.keyIn, "fixture: key mode off with a key inside");
            s.hands(ItemStack.EMPTY, ItemStack.EMPTY);
            check(helper, s.operate(sw, OperateAction.PRESS, 1) && sw.output(0) == 1.0, "the selector operates without a key");
            check(helper, !data.keyIn && keysHeld(s) == 1, "the key was recovered (held " + keysHeld(s) + ")");
            s.operate(sw, OperateAction.PRESS, 1);
            s.operate(sw, OperateAction.PRESS, -1);
            check(helper, keysHeld(s) == 1 && sw.output(0) == 1.0, "recovered once only (held " + keysHeld(s) + ")");
        });
    }
}
