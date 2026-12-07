package dev.bwr.mod.devtest;

import com.mojang.authlib.GameProfile;
import dev.bwr.mod.BwrMod;
import dev.bwr.mod.alarm.AlarmSounds;
import dev.bwr.mod.panel.KeyMachineMenu;
import dev.bwr.mod.panel.PanelBlock;
import dev.bwr.mod.panel.PanelBlockEntity;
import dev.bwr.mod.panel.PanelGroup;
import dev.bwr.mod.panel.PanelOps;
import dev.bwr.mod.fuel.BwrDataComponents;
import dev.bwr.mod.panel.component.ComponentItem;
import dev.bwr.mod.panel.component.ComponentType;
import dev.bwr.mod.panel.component.ComponentTypes;
import dev.bwr.mod.panel.component.Footprint;
import dev.bwr.mod.panel.component.Footprints;
import dev.bwr.mod.panel.component.KeySwitchData;
import dev.bwr.mod.panel.component.ModeSwitchData;
import dev.bwr.mod.panel.component.OperateAction;
import dev.bwr.mod.panel.component.PanelComponent;
import dev.bwr.mod.panel.component.PanelKeyItem;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.registry.BwrItems;
import dev.bwr.mod.registry.BwrSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The Reactor Mode Switch, cut keys and the Key Machine (alpha.67): the switch refuses without the key and turns with it, the key
 * can be left in it and taken out only where the switch allows it, its outputs, save and drop; a lock keyed to a bitting accepts
 * that bitting only while the old text locks work as before; the machine cuts new keys and duplicates; a computer sees the switch
 * and cannot turn it.
 */
@GameTestHolder("bwr")
@PrefixGameTestTemplate(false)
public final class ModeSwitchTests {
    private ModeSwitchTests() {
    }

    private static final long CODE_A = 0x4F2A_1111_2222_3333L;
    private static final long CODE_B = 0x7B10_9999_8888_7777L;

    /** A cleared, force-loaded stage with a survival fake player in front of one panel block. */
    static final class Stage {
        final ServerLevel level;
        final BlockPos origin;
        final FakePlayer player;

        private Stage(GameTestHelper helper, int slot) {
            level = helper.getLevel();
            origin = new BlockPos(52_000 + slot * 64, 110, 47_300);
            hold(true);
            player = FakePlayerFactory.get(level, new GameProfile(
                    UUID.nameUUIDFromBytes(("mode-switch-test-" + slot).getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                    "mode-switch-test-" + slot));
        }

        static void run(GameTestHelper helper, int slot, java.util.function.Consumer<Stage> body) {
            Stage s = new Stage(helper, slot);
            helper.runAfterDelay(2, () -> {
                try {
                    s.clear();
                    s.player.setGameMode(GameType.SURVIVAL);
                    s.player.getInventory().clearContent();
                    s.player.setShiftKeyDown(false);
                    s.player.setPos(s.origin.getX() - 1.5, s.origin.getY() - 1.0, s.origin.getZ() - 2.5);
                    body.accept(s);
                } finally {
                    s.release();
                }
                helper.succeed();
            });
        }

        private void hold(boolean force) {
            for (int x = (origin.getX() - 40) >> 4; x <= (origin.getX() + 40) >> 4; x++) {
                for (int z = (origin.getZ() - 16) >> 4; z <= (origin.getZ() + 16) >> 4; z++) {
                    FixtureChunks.force(level, origin, x, z, force);
                    if (force) {
                        level.getChunk(x, z);
                    }
                }
            }
        }

        private void clear() {
            for (int x = -6; x <= 6; x++) {
                for (int y = -6; y <= 6; y++) {
                    for (int z = -6; z <= 6; z++) {
                        BlockPos pos = origin.offset(x, y, z);
                        if (!level.getBlockState(pos).isAir()) {
                            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
                        }
                    }
                }
            }
            for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, new AABB(origin).inflate(12))) {
                item.discard();
            }
        }

        void release() {
            clear();
            hold(false);
        }

        void panel() {
            level.setBlock(origin, BwrBlocks.CONTROL_PANEL_VERTICAL.get().defaultBlockState().setValue(PanelBlock.FACING, Direction.NORTH), 3);
        }

        PanelBlockEntity be() {
            return (PanelBlockEntity) level.getBlockEntity(origin);
        }

        PanelComponent put(GameTestHelper helper, Item item) {
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
            var result = PanelOps.place(player, InteractionHand.MAIN_HAND, origin, 0, 0);
            helper.assertTrue(result == PanelGroup.Result.OK, item + " placed: " + result);
            List<PanelComponent> owned = be().owned();
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            return owned.get(owned.size() - 1);
        }

        boolean operate(PanelComponent component, OperateAction action, double value) {
            return PanelOps.operate(player, origin, component.id(), action, value);
        }

        boolean configure(PanelComponent component, CompoundTag config) {
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(BwrItems.PANEL_WRENCH.get()));
            CompoundTag edit = new CompoundTag();
            edit.put("Config", config);
            boolean ok = PanelOps.configure(player, origin, component.id(), edit);
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            return ok;
        }

        void hands(ItemStack main, ItemStack off) {
            player.setItemInHand(InteractionHand.MAIN_HAND, main);
            player.setItemInHand(InteractionHand.OFF_HAND, off);
        }

        void sneak(boolean on) {
            player.setShiftKeyDown(on);
        }
    }

    private static void check(GameTestHelper helper, boolean condition, String message) {
        helper.assertTrue(condition, message);
    }

    private static ItemStack cut(long code) {
        return PanelKeyItem.cutKey(code, "");
    }

    private static CompoundTag config(String key, boolean value) {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean(key, value);
        return tag;
    }

    private static String outputs(PanelComponent c) {
        return (int) c.output(0) + ":" + (int) c.output(1) + (int) c.output(2) + (int) c.output(3) + (int) c.output(4);
    }

    // ---- the switch

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void modeSwitchRefusesWithoutTheKeyAndTurnsWithIt(GameTestHelper helper) {
        Stage.run(helper, 0, s -> {
            s.panel();
            PanelComponent sw = s.put(helper, BwrItems.REACTOR_MODE_SWITCH.get());
            ModeSwitchData data = (ModeSwitchData) sw.data();
            check(helper, sw.type() == ComponentTypes.REACTOR_MODE_SWITCH && data.requireKey && data.lockCode == 0 && sw.output(0) == 0.0,
                    "a new switch is at SHUTDOWN, key required, not keyed");
            check(helper, data.nameAt(0).equals("S/D") && data.nameAt(1).equals("REFUEL") && data.nameAt(2).equals("START &|HOT STBY")
                    && data.nameAt(3).equals("RUN"), "default legends");
            s.hands(ItemStack.EMPTY, ItemStack.EMPTY);
            check(helper, !s.operate(sw, OperateAction.PRESS, 1) && !s.operate(sw, OperateAction.TURN, 1)
                    && !s.operate(sw, OperateAction.SET, 3) && sw.output(0) == 0.0, "bare-handed: nothing turns it");
            s.hands(new ItemStack(BwrItems.PANEL_KEY.get()), ItemStack.EMPTY);
            check(helper, !s.operate(sw, OperateAction.PRESS, 1) && !data.keyIn && data.lockCode == 0, "an old, uncut key does not key it");
            s.hands(new ItemStack(BwrItems.KEY_BLANK.get()), ItemStack.EMPTY);
            check(helper, !s.operate(sw, OperateAction.PRESS, 1), "a blank is not a key");

            s.hands(cut(CODE_A), ItemStack.EMPTY);
            check(helper, s.operate(sw, OperateAction.PRESS, 1) && data.lockCode == CODE_A && data.keyIn && data.keyBitting == CODE_A,
                    "a cut key keys an unkeyed switch and goes in");
            check(helper, s.player.getMainHandItem().isEmpty() && sw.output(0) == 0.0, "the key left the hand; keying does not turn it");
            s.hands(ItemStack.EMPTY, ItemStack.EMPTY);
            check(helper, s.operate(sw, OperateAction.PRESS, 1) && sw.output(0) == 1.0, "with the key in, a bare-handed click turns it up");
            check(helper, s.operate(sw, OperateAction.TURN, 1) && sw.output(0) == 2.0 && s.operate(sw, OperateAction.TURN, -1)
                    && sw.output(0) == 1.0, "scrolling steps it");
            check(helper, s.operate(sw, OperateAction.PRESS, -1) && sw.output(0) == 0.0, "the left half turns it down");

            s.operate(sw, OperateAction.SET, 1);
            s.sneak(true);
            check(helper, s.operate(sw, OperateAction.PRESS, 1) && !data.keyIn && PanelKeyItem.bitting(s.player.getMainHandItem()) == CODE_A,
                    "sneak-click at REFUEL takes the key out into the hand");
            s.sneak(false);
            s.hands(ItemStack.EMPTY, ItemStack.EMPTY);
            check(helper, !s.operate(sw, OperateAction.PRESS, 1) && sw.output(0) == 1.0, "key out: refused again");
            s.hands(cut(CODE_B), ItemStack.EMPTY);
            check(helper, !s.operate(sw, OperateAction.PRESS, 1) && !s.operate(sw, OperateAction.TURN, 1) && !data.keyIn
                    && sw.output(0) == 1.0, "a key with another cut does not fit");
            s.hands(ItemStack.EMPTY, cut(CODE_A));
            check(helper, s.operate(sw, OperateAction.TURN, 1) && sw.output(0) == 2.0 && !data.keyIn
                    && PanelKeyItem.bitting(s.player.getOffhandItem()) == CODE_A, "a scroll with the right key in the off hand turns it; the key stays in hand");
            check(helper, s.operate(sw, OperateAction.PRESS, 1) && data.keyIn, "a click with the key in hand puts it in");
            s.hands(ItemStack.EMPTY, ItemStack.EMPTY);
            check(helper, s.operate(sw, OperateAction.PRESS, 1) && sw.output(0) == 3.0, "anyone turns it with the key left in");
            s.operate(sw, OperateAction.PRESS, 1);
            check(helper, sw.output(0) == 3.0, "it stops at RUN");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void keyComesOutOnlyWhereTheSwitchAllowsIt(GameTestHelper helper) {
        Stage.run(helper, 1, s -> {
            s.panel();
            PanelComponent sw = s.put(helper, BwrItems.REACTOR_MODE_SWITCH.get());
            ModeSwitchData data = (ModeSwitchData) sw.data();
            check(helper, data.removableAt(0) && data.removableAt(1) && !data.removableAt(2) && !data.removableAt(3),
                    "by default the key comes out at SHUTDOWN and REFUEL only");
            s.hands(cut(CODE_A), ItemStack.EMPTY);
            check(helper, s.operate(sw, OperateAction.PRESS, 1) && data.keyIn, "key in");
            s.hands(ItemStack.EMPTY, ItemStack.EMPTY);
            s.sneak(true);
            check(helper, s.operate(sw, OperateAction.PRESS, 1) && !data.keyIn, "out at SHUTDOWN");
            s.sneak(false);
            check(helper, s.player.getMainHandItem().is(BwrItems.PANEL_KEY.get()), "the key is in the hand");
            s.operate(sw, OperateAction.PRESS, 1);
            check(helper, data.keyIn && s.player.getMainHandItem().isEmpty(), "and in again");
            s.operate(sw, OperateAction.SET, 2);
            s.sneak(true);
            check(helper, !s.operate(sw, OperateAction.PRESS, 1) && data.keyIn && s.player.getMainHandItem().isEmpty(),
                    "at STARTUP the key will not come out");
            s.operate(sw, OperateAction.SET, 3);
            check(helper, !s.operate(sw, OperateAction.PRESS, 1) && data.keyIn, "nor at RUN");
            s.sneak(false);
            check(helper, s.configure(sw, config("KeyOut3", true)) && data.removableAt(3), "the wrench can allow RUN");
            s.sneak(true);
            check(helper, s.operate(sw, OperateAction.PRESS, 1) && !data.keyIn, "now the key comes out at RUN");
            s.sneak(false);
            check(helper, s.configure(sw, config("KeyOut0", false)) && !data.removableAt(0), "and the wrench can forbid SHUTDOWN");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void modeSwitchOutputsFollowThePosition(GameTestHelper helper) {
        Stage.run(helper, 2, s -> {
            s.panel();
            PanelComponent sw = s.put(helper, BwrItems.REACTOR_MODE_SWITCH.get());
            var ports = sw.type().outputPorts(sw.data());
            check(helper, sw.outputCount() == 5 && ports.stream().map(p -> p.key()).toList()
                    .equals(List.of("position", "shutdown", "refuel", "startup", "run")), "port names: " + ports);
            check(helper, outputs(sw).equals("0:1000"), "starts at SHUTDOWN: " + outputs(sw));
            ((ModeSwitchData) sw.data()).requireKey = false;
            s.hands(ItemStack.EMPTY, ItemStack.EMPTY);
            String[] want = {"0:1000", "1:0100", "2:0010", "3:0001"};
            for (int p = 0; p < 4; p++) {
                check(helper, s.operate(sw, OperateAction.SET, p) && outputs(sw).equals(want[p]), "SET " + p + ": " + outputs(sw));
            }
            check(helper, s.operate(sw, OperateAction.SET, 99) && outputs(sw).equals("3:0001"), "set is clamped at RUN");
            check(helper, s.operate(sw, OperateAction.SET, -9) && outputs(sw).equals("0:1000"), "and at SHUTDOWN");
            check(helper, !s.operate(sw, OperateAction.RELEASE, 0), "release does nothing");
            CompoundTag names = new CompoundTag();
            names.putString("Names", "OFF,FUEL,START,GO");
            check(helper, s.configure(sw, names) && ((ModeSwitchData) sw.data()).nameAt(3).equals("GO"), "legends are editable");
            check(helper, ModeSwitchData.DETENT_DEGREES[0] == -67.5f && ModeSwitchData.DETENT_DEGREES[1] == -22.5f
                    && ModeSwitchData.DETENT_DEGREES[2] == 22.5f && ModeSwitchData.DETENT_DEGREES[3] == 67.5f, "detent angles");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void modeSwitchSavesPositionLockAndStoredKey(GameTestHelper helper) {
        Stage.run(helper, 3, s -> {
            s.panel();
            PanelComponent sw = s.put(helper, BwrItems.REACTOR_MODE_SWITCH.get());
            ModeSwitchData data = (ModeSwitchData) sw.data();
            s.hands(PanelKeyItem.cutKey(CODE_A, "OPS"), ItemStack.EMPTY);
            s.operate(sw, OperateAction.PRESS, 1);
            s.hands(ItemStack.EMPTY, ItemStack.EMPTY);
            s.operate(sw, OperateAction.SET, 2);
            s.configure(sw, config("KeyOut2", true));
            PanelComponent back = PanelComponent.load(sw.save());
            back.type().onLoaded(back); // what the block entity does for every component it loads
            ModeSwitchData loaded = (ModeSwitchData) back.data();
            check(helper, loaded.position == 2 && loaded.lockCode == CODE_A && loaded.keyIn && loaded.keyBitting == CODE_A
                    && loaded.keyTag.equals("OPS") && loaded.removableAt(2) && loaded.requireKey, "the data round trips");
            check(helper, outputs(back).equals("2:0010"), "the outputs follow after a load: " + outputs(back));
            check(helper, loaded.toTag().equals(data.toTag()), "and saves the same again");
            ModeSwitchData fresh = new ModeSwitchData();
            fresh.load(new CompoundTag());
            check(helper, fresh.position == 0 && !fresh.keyIn && fresh.lockCode == 0 && fresh.requireKey && fresh.removableAt(1)
                    && fresh.nameAt(2).equals("START &|HOT STBY"), "an empty tag loads the defaults");
            ItemStack key = loaded.keyStack();
            check(helper, PanelKeyItem.bitting(key) == CODE_A && PanelKeyItem.cut(key).tag().equals("OPS"), "the stored key is rebuilt whole");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void aKeyLeftInTheSwitchDropsWhenItIsRemoved(GameTestHelper helper) {
        Stage.run(helper, 4, s -> {
            s.panel();
            PanelComponent sw = s.put(helper, BwrItems.REACTOR_MODE_SWITCH.get());
            s.hands(cut(CODE_A), ItemStack.EMPTY);
            s.operate(sw, OperateAction.PRESS, 1);
            s.player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(BwrItems.PANEL_WRENCH.get()));
            check(helper, PanelOps.remove(s.player, s.origin, sw.id()), "the wrench takes the switch off");
            AABB area = new AABB(s.origin).inflate(4);
            List<ItemEntity> items = s.level.getEntitiesOfClass(ItemEntity.class, area);
            check(helper, items.stream().anyMatch(e -> e.getItem().is(BwrItems.REACTOR_MODE_SWITCH.get())), "the switch itself drops");
            check(helper, items.stream().anyMatch(e -> PanelKeyItem.bitting(e.getItem()) == CODE_A), "and so does the key left in it");
            items.forEach(ItemEntity::discard);

            PanelComponent second = s.put(helper, BwrItems.REACTOR_MODE_SWITCH.get());
            s.hands(cut(CODE_B), ItemStack.EMPTY);
            s.operate(second, OperateAction.PRESS, 1);
            s.level.setBlock(s.origin, Blocks.AIR.defaultBlockState(), 3);
            items = s.level.getEntitiesOfClass(ItemEntity.class, area);
            check(helper, items.stream().anyMatch(e -> PanelKeyItem.bitting(e.getItem()) == CODE_B), "a broken panel block drops the key too");
        });
    }

    // ---- locks

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void oldTextLockedKeySwitchStillWorksAndSavesNoLockCode(GameTestHelper helper) {
        Stage.run(helper, 5, s -> {
            s.panel();
            PanelComponent ks = s.put(helper, BwrItems.KEY_SWITCH.get());
            KeySwitchData data = (KeySwitchData) ks.data();
            CompoundTag edit = new CompoundTag();
            edit.putString("KeyCode", "RX-1");
            s.configure(ks, edit);
            check(helper, data.keyCode.equals("RX-1") && data.lockCode == 0 && !data.toTag().contains("LockCode"),
                    "an old style text code saves no LockCode: the tag reads as before");
            ItemStack named = new ItemStack(BwrItems.PANEL_KEY.get());
            named.set(DataComponents.CUSTOM_NAME, Component.literal("RX-1"));
            s.hands(named, ItemStack.EMPTY);
            check(helper, s.operate(ks, OperateAction.PRESS, 0) && ks.output(0) == 1.0, "an anvil-named key still turns it");
            s.hands(cut(CODE_A), ItemStack.EMPTY);
            check(helper, !s.operate(ks, OperateAction.PRESS, 0) && ks.output(0) == 1.0, "a cut key with no name does not");
            CompoundTag saved = ks.save();
            saved.getCompound("Data").remove("LockCode");
            check(helper, ((KeySwitchData) PanelComponent.load(saved).data()).lockCode == 0, "a save without LockCode loads unkeyed");
            ItemStack namedCut = cut(CODE_A);
            namedCut.set(DataComponents.CUSTOM_NAME, Component.literal("RX-1"));
            s.hands(namedCut, ItemStack.EMPTY);
            check(helper, s.operate(ks, OperateAction.PRESS, 0) && ks.output(0) == 0.0, "the old name rule goes by the name alone");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void aBittingLockTakesOnlyItsOwnKeyAndAMachineCopy(GameTestHelper helper) {
        Stage.run(helper, 6, s -> {
            s.panel();
            PanelComponent ks = s.put(helper, BwrItems.KEY_SWITCH.get());
            KeySwitchData data = (KeySwitchData) ks.data();
            s.hands(cut(CODE_A), ItemStack.EMPTY);
            check(helper, s.operate(ks, OperateAction.PRESS, 0) && ks.output(0) == 1.0 && data.lockCode == 0,
                    "without sneaking a cut key just turns an unkeyed lock");
            s.operate(ks, OperateAction.PRESS, 0);
            s.sneak(true);
            check(helper, s.operate(ks, OperateAction.PRESS, 0) && data.lockCode == CODE_A && ks.output(0) == 0.0, "sneak with a cut key keys the lock");
            s.sneak(false);
            check(helper, PanelComponent.load(ks.save()).data() instanceof KeySwitchData k && k.lockCode == CODE_A, "the lock code is saved");
            s.hands(new ItemStack(BwrItems.PANEL_KEY.get()), ItemStack.EMPTY);
            check(helper, !s.operate(ks, OperateAction.PRESS, 0), "an unnamed old key is refused");
            ItemStack named = new ItemStack(BwrItems.PANEL_KEY.get());
            named.set(DataComponents.CUSTOM_NAME, Component.literal("KS-1"));
            s.hands(named, ItemStack.EMPTY);
            check(helper, !s.operate(ks, OperateAction.PRESS, 0), "an anvil-named key is refused");
            s.hands(cut(CODE_B), ItemStack.EMPTY);
            check(helper, !s.operate(ks, OperateAction.PRESS, 0) && ks.output(0) == 0.0, "a key with another bitting is refused");
            s.hands(ItemStack.EMPTY, cut(CODE_A));
            check(helper, s.operate(ks, OperateAction.PRESS, 0) && ks.output(0) == 1.0, "the cut key works from the off hand");
            s.hands(cut(CODE_B), ItemStack.EMPTY);
            s.sneak(true);
            check(helper, !s.operate(ks, OperateAction.PRESS, 0) && data.lockCode == CODE_A, "a stranger's key cannot re-key it");
            s.hands(cut(CODE_B), cut(CODE_A));
            check(helper, s.operate(ks, OperateAction.PRESS, 0) && data.lockCode == CODE_B, "the current key in one hand re-keys it to the other");
            s.sneak(false);
            s.hands(cut(CODE_A), ItemStack.EMPTY);
            check(helper, !s.operate(ks, OperateAction.PRESS, 0), "the old key is dead now");
            check(helper, s.configure(ks, config("ResetLock", true)) && data.lockCode == 0 && !data.toTag().contains("ResetLock"),
                    "the wrench can forget the key, and the flag is not kept");
        });
    }

    // ---- the key machine

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void keyMachineCutsNewKeysAndDuplicates(GameTestHelper helper) {
        Stage.run(helper, 7, s -> {
            var inv = s.player.getInventory();
            KeyMachineMenu menu = new KeyMachineMenu(7, inv, s.origin);
            check(helper, menu.getSlot(KeyMachineMenu.SLOT_OUTPUT).getItem().isEmpty(), "nothing in, nothing out");
            check(helper, !menu.getSlot(KeyMachineMenu.SLOT_BLANK).mayPlace(new ItemStack(BwrItems.PANEL_KEY.get()))
                    && menu.getSlot(KeyMachineMenu.SLOT_BLANK).mayPlace(new ItemStack(BwrItems.KEY_BLANK.get())), "the blank slot takes blanks only");
            check(helper, !menu.getSlot(KeyMachineMenu.SLOT_PATTERN).mayPlace(new ItemStack(BwrItems.PANEL_KEY.get()))
                    && menu.getSlot(KeyMachineMenu.SLOT_PATTERN).mayPlace(cut(CODE_A)), "the original slot takes cut keys only");
            menu.getSlot(KeyMachineMenu.SLOT_BLANK).set(new ItemStack(BwrItems.KEY_BLANK.get(), 3));
            ItemStack shown = menu.getSlot(KeyMachineMenu.SLOT_OUTPUT).getItem();
            long first = PanelKeyItem.bitting(shown);
            check(helper, first != 0 && shown.is(BwrItems.PANEL_KEY.get()), "a blank alone offers a new cut key");
            menu.setTag("OPS");
            check(helper, PanelKeyItem.bitting(menu.getSlot(KeyMachineMenu.SLOT_OUTPUT).getItem()) == first
                    && PanelKeyItem.cut(menu.getSlot(KeyMachineMenu.SLOT_OUTPUT).getItem()).tag().equals("OPS"),
                    "the tag name is stamped and the code stays until the key is taken");
            menu.clicked(KeyMachineMenu.SLOT_OUTPUT, 0, ClickType.PICKUP, s.player);
            ItemStack taken = menu.getCarried();
            check(helper, PanelKeyItem.bitting(taken) == first && PanelKeyItem.cut(taken).tag().equals("OPS"), "the key taken is the one shown");
            check(helper, menu.getSlot(KeyMachineMenu.SLOT_BLANK).getItem().getCount() == 2, "one blank was used");
            long second = PanelKeyItem.bitting(menu.getSlot(KeyMachineMenu.SLOT_OUTPUT).getItem());
            check(helper, second != 0 && second != first, "the next key has a code of its own");
            menu.setCarried(ItemStack.EMPTY);

            menu.getSlot(KeyMachineMenu.SLOT_PATTERN).set(PanelKeyItem.cutKey(CODE_A, "MAIN"));
            menu.setTag("");
            ItemStack copy = menu.getSlot(KeyMachineMenu.SLOT_OUTPUT).getItem();
            check(helper, PanelKeyItem.bitting(copy) == CODE_A && PanelKeyItem.cut(copy).tag().equals("MAIN"),
                    "with an original the output has its code, and its tag when none is typed");
            menu.setTag("SPARE");
            menu.clicked(KeyMachineMenu.SLOT_OUTPUT, 0, ClickType.PICKUP, s.player);
            ItemStack dup = menu.getCarried();
            check(helper, PanelKeyItem.bitting(dup) == CODE_A && PanelKeyItem.cut(dup).tag().equals("SPARE"), "the duplicate has the same code and the new tag");
            check(helper, PanelKeyItem.bitting(menu.getSlot(KeyMachineMenu.SLOT_PATTERN).getItem()) == CODE_A, "the original is kept");
            check(helper, menu.getSlot(KeyMachineMenu.SLOT_BLANK).getItem().getCount() == 1, "the blank is used up");
            menu.setCarried(ItemStack.EMPTY);
            menu.clicked(KeyMachineMenu.SLOT_OUTPUT, 0, ClickType.PICKUP, s.player);
            menu.setCarried(ItemStack.EMPTY);
            check(helper, menu.getSlot(KeyMachineMenu.SLOT_BLANK).getItem().isEmpty()
                    && menu.getSlot(KeyMachineMenu.SLOT_OUTPUT).getItem().isEmpty(), "no blank, no key");
            menu.removed(s.player);
            boolean back = false;
            for (int i = 0; i < inv.getContainerSize(); i++) {
                back |= PanelKeyItem.bitting(inv.getItem(i)) == CODE_A;
            }
            check(helper, back && menu.getSlot(KeyMachineMenu.SLOT_PATTERN).getItem().isEmpty(), "closing the screen returns what is left in it");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void aMachineDuplicateOperatesTheSameLocks(GameTestHelper helper) {
        Stage.run(helper, 8, s -> {
            s.panel();
            PanelComponent sw = s.put(helper, BwrItems.REACTOR_MODE_SWITCH.get());
            ModeSwitchData data = (ModeSwitchData) sw.data();
            KeyMachineMenu menu = new KeyMachineMenu(8, s.player.getInventory(), s.origin);
            menu.getSlot(KeyMachineMenu.SLOT_BLANK).set(new ItemStack(BwrItems.KEY_BLANK.get(), 2));
            menu.clicked(KeyMachineMenu.SLOT_OUTPUT, 0, ClickType.PICKUP, s.player);
            ItemStack original = menu.getCarried();
            menu.setCarried(ItemStack.EMPTY);
            s.hands(original.copy(), ItemStack.EMPTY);
            check(helper, s.operate(sw, OperateAction.PRESS, 1) && data.keyIn && data.lockCode == PanelKeyItem.bitting(original),
                    "a machine-cut key keys the switch");
            s.hands(ItemStack.EMPTY, ItemStack.EMPTY);
            s.sneak(true);
            s.operate(sw, OperateAction.PRESS, 1);
            s.sneak(false);
            check(helper, !data.keyIn && PanelKeyItem.bitting(s.player.getMainHandItem()) == PanelKeyItem.bitting(original), "it gives the same key back");
            s.hands(ItemStack.EMPTY, ItemStack.EMPTY);
            menu.getSlot(KeyMachineMenu.SLOT_PATTERN).set(original.copy());
            menu.clicked(KeyMachineMenu.SLOT_OUTPUT, 0, ClickType.PICKUP, s.player);
            ItemStack duplicate = menu.getCarried();
            menu.setCarried(ItemStack.EMPTY);
            check(helper, PanelKeyItem.bitting(duplicate) == PanelKeyItem.bitting(original), "the duplicate has the original's code");
            s.hands(duplicate, ItemStack.EMPTY);
            check(helper, s.operate(sw, OperateAction.PRESS, 1) && data.keyIn, "the duplicate operates the lock");
        });
    }

    // ---- sounds

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void aTurnClockwisePlaysTheTurnSoundAndATurnBackTheReturnSound(GameTestHelper helper) {
        Stage.run(helper, 10, s -> {
            s.panel();
            PanelComponent sw = s.put(helper, BwrItems.REACTOR_MODE_SWITCH.get());
            ModeSwitchData data = (ModeSwitchData) sw.data();
            SoundEvent turn = BwrSounds.MODE_SWITCH_TURN.get();
            SoundEvent back = BwrSounds.MODE_SWITCH_RETURN.get();
            List<SoundEvent> heard = new ArrayList<>();
            AlarmSounds.setObserver((sound, pos) -> {
                if (pos.equals(s.origin)) {
                    heard.add(sound);
                }
            });
            try {
                s.hands(ItemStack.EMPTY, ItemStack.EMPTY);
                check(helper, !s.operate(sw, OperateAction.PRESS, 1) && !s.operate(sw, OperateAction.TURN, 1) && heard.isEmpty(),
                        "refused without the key: silent: " + heard);
                s.hands(cut(CODE_A), ItemStack.EMPTY);
                check(helper, s.operate(sw, OperateAction.PRESS, 1) && data.keyIn && sw.output(0) == 0.0 && heard.isEmpty(),
                        "putting the key in is silent: " + heard);
                s.hands(ItemStack.EMPTY, ItemStack.EMPTY);
                check(helper, s.operate(sw, OperateAction.PRESS, 1) && sw.output(0) == 1.0 && heard.equals(List.of(turn)),
                        "a click clockwise: the turn sound, once: " + heard);
                check(helper, s.operate(sw, OperateAction.TURN, 1) && sw.output(0) == 2.0 && heard.equals(List.of(turn, turn)),
                        "a scroll clockwise: the turn sound again: " + heard);
                check(helper, s.operate(sw, OperateAction.TURN, -1) && sw.output(0) == 1.0 && heard.equals(List.of(turn, turn, back)),
                        "a scroll counter-clockwise: the return sound: " + heard);
                check(helper, s.operate(sw, OperateAction.PRESS, -1) && sw.output(0) == 0.0 && heard.equals(List.of(turn, turn, back, back)),
                        "a click on the left half: the return sound: " + heard);
                s.operate(sw, OperateAction.PRESS, -1);
                s.operate(sw, OperateAction.TURN, -1);
                s.operate(sw, OperateAction.SET, 0);
                check(helper, sw.output(0) == 0.0 && heard.size() == 4, "against the S/D stop nothing moves and nothing sounds: " + heard);

                heard.clear();
                check(helper, s.operate(sw, OperateAction.SET, 3) && sw.output(0) == 3.0 && heard.equals(List.of(turn)),
                        "set straight to RUN: one turn sound for the one operation: " + heard);
                s.operate(sw, OperateAction.PRESS, 1);
                s.operate(sw, OperateAction.TURN, 1);
                check(helper, sw.output(0) == 3.0 && heard.size() == 1, "against the RUN stop nothing sounds: " + heard);
                check(helper, s.operate(sw, OperateAction.SET, 1) && sw.output(0) == 1.0 && heard.equals(List.of(turn, back)),
                        "set back to REFUEL: one return sound: " + heard);

                heard.clear();
                s.sneak(true);
                check(helper, s.operate(sw, OperateAction.PRESS, 1) && !data.keyIn && sw.output(0) == 1.0 && heard.isEmpty(),
                        "taking the key out is silent: " + heard);
                s.sneak(false);
                s.hands(ItemStack.EMPTY, ItemStack.EMPTY);
                check(helper, !s.operate(sw, OperateAction.PRESS, 1) && sw.output(0) == 1.0 && heard.isEmpty(), "refused again with the key out: silent: " + heard);
                s.hands(ItemStack.EMPTY, cut(CODE_A));
                check(helper, s.operate(sw, OperateAction.TURN, 1) && sw.output(0) == 2.0 && !data.keyIn && heard.equals(List.of(turn)),
                        "a scroll with the key in hand turns it and sounds: " + heard);
            } finally {
                AlarmSounds.setObserver(null);
            }
        });
    }

    // ---- CC

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void ccSeesTheModeSwitchAndCannotTurnIt(GameTestHelper helper) {
        if (!BwrMod.isComputerCraftPresent()) {
            helper.succeed();
            return;
        }
        Stage.run(helper, 9, s -> {
            s.panel();
            PanelComponent sw = s.put(helper, BwrItems.REACTOR_MODE_SWITCH.get());
            ModeSwitchCcChecks.run(helper, s.level, s.be(), sw, () -> {
                s.hands(cut(CODE_A), ItemStack.EMPTY);
                s.operate(sw, OperateAction.PRESS, 1);
                s.hands(ItemStack.EMPTY, ItemStack.EMPTY);
                return s.operate(sw, OperateAction.PRESS, 1);
            });
        });
    }

    // ---- sizes

    private static Footprint sq(int side) {
        return Footprint.of(side, side);
    }

    /** The plate is square, so the sizes on offer are squares; the taller sizes of the first list still place from an old stack. */
    @GameTest(template = "empty")
    public static void modeSwitchOffersSquareSizesAndKeepsTheOldOnes(GameTestHelper helper) {
        ComponentType type = ComponentTypes.REACTOR_MODE_SWITCH;
        List<Footprint> list = type.footprints();
        List<Footprint> first = List.of(Footprint.of(8, 10), Footprint.of(12, 14), Footprint.of(2, 3), Footprint.of(3, 4),
                Footprint.of(4, 6), Footprint.of(6, 8), sq(11), sq(12));
        check(helper, list.subList(0, first.size()).equals(first), "the first sizes kept their indices: " + list);
        List<Footprint> offered = java.util.Arrays.stream(Footprints.offered(type)).mapToObj(list::get).toList();
        check(helper, offered.equals(List.of(sq(4), sq(6), sq(8), sq(10), sq(11), sq(12), sq(14), sq(16))), "offered sizes: " + offered);
        ItemStack bare = new ItemStack(BwrItems.REACTOR_MODE_SWITCH.get());
        check(helper, ComponentItem.footprint(bare).equals(sq(11)), "a new item starts at 11 x 11, not " + ComponentItem.footprint(bare));
        FakePlayer player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.nameUUIDFromBytes("mode-sizes".getBytes()), "mode-sizes"));
        java.util.Set<Footprint> seen = new java.util.HashSet<>();
        for (int i = 0; i < offered.size(); i++) {
            ComponentItem.cycle(bare, player);
            seen.add(ComponentItem.footprint(bare));
        }
        check(helper, seen.equals(java.util.Set.copyOf(offered)), "cycling reaches exactly the offered sizes: " + seen);
        for (int i = 0; i < first.size(); i++) {
            ItemStack old = new ItemStack(BwrItems.REACTOR_MODE_SWITCH.get());
            old.set(BwrDataComponents.COMPONENT_VARIANT.get(), i);
            check(helper, ComponentItem.footprint(old).equals(first.get(i)), "a stack holding index " + i + " still places " + first.get(i));
            PanelComponent loaded = PanelComponent.load(new PanelComponent(1, type, 0, 0, first.get(i), "OLD").save());
            check(helper, loaded.w() == first.get(i).w() && loaded.h() == first.get(i).h(), "a placed " + first.get(i) + " switch keeps its size");
        }
        helper.succeed();
    }
}
