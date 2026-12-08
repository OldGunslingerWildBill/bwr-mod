package dev.bwr.mod.panel.component;

import dev.bwr.mod.BwrMod;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Reactor Mode Switch (a four position keyed selector in the style of a GE SB-1 with a key-removable handle): SHUTDOWN, REFUEL,
 * STARTUP, RUN. It is a maintained switch (it stays where it was put, across a restart) and it only reports its position:
 * outputs "position" (0 to 3) and one 0 / 1 output per position, "shutdown", "refuel", "startup" and "run", which the player
 * wires into their own logic. Nothing in the mod acts on the plant because of it.
 *
 * <p>The key. The handle turns only while a key is in the switch, or (a single click or a scroll) while the player holds a key
 * that fits in either hand. A click with a fitting key in hand puts the key into the switch: it leaves the hand, and from then on
 * the switch turns for anyone, as a real one does with its key left in. Sneak-click takes the key out again, but only at the
 * positions marked "key removable" (SHUTDOWN and REFUEL by default). While the switch is unkeyed, a cut key from a Key Machine
 * keys it (and goes in); re-keying works as for the Key Switch ({@link KeyLockData#sneakKey}) with the key out of the switch.
 * A key left in drops when the component or its panel block is removed ({@link #extraDrops}). Nothing writes the handle
 * except an operating player, so a computer cannot turn it (CC's {@code set} writes inputs; this switch has none).
 */
public final class ModeSwitchType extends PanelInputType {
    public static final List<Footprint> FOOTPRINTS = List.of(Footprint.of(8, 10), Footprint.of(12, 14),
            // real size: a four position selector escutcheon, about 7.5 x 11 cm, and twice that
            Footprint.of(2, 3), Footprint.of(3, 4), Footprint.of(4, 6),
            // an intermediate size, then the 4.8 x 4.8 in lever plate at the scale of the standard selectors (11 x 11, the default) and a 12 x 12
            Footprint.of(6, 8), Footprint.of(11, 11), Footprint.of(12, 12),
            // the square sizes: the lever plate is square, so it fills these
            Footprint.of(4, 4), Footprint.of(6, 6), Footprint.of(8, 8), Footprint.of(10, 10), Footprint.of(14, 14), Footprint.of(16, 16));
    /** The sizes on offer, the owner's choice (2026-12-07) from all the square sizes side by side: 8 x 8, 10 x 10 and 14 x 14. */
    private static final List<Footprint> OFFERED = List.of(Footprint.of(8, 8), Footprint.of(10, 10), Footprint.of(14, 14));
    /**
     * Every other size is retired: it still places from a stack that holds it and a placed switch keeps it. The sizes taller
     * than wide drew the switch of the square size of their width with empty panel above and below it.
     */
    private static final java.util.Set<Integer> RETIRED = Footprints.indices(FOOTPRINTS,
            FOOTPRINTS.stream().filter(size -> !OFFERED.contains(size)).toArray(Footprint[]::new));
    private static final List<ConfigField> SCHEMA = List.of(
            ConfigField.text("Names", "component.bwr.field.names", ModeSwitchData.MAX_NAMES),
            ConfigField.bool("RequireKey", "component.bwr.field.require_key"),
            ConfigField.bool("KeyOut0", "component.bwr.field.key_out_0"),
            ConfigField.bool("KeyOut1", "component.bwr.field.key_out_1"),
            ConfigField.bool("KeyOut2", "component.bwr.field.key_out_2"),
            ConfigField.bool("KeyOut3", "component.bwr.field.key_out_3"),
            ConfigField.bool("ResetLock", "component.bwr.field.reset_lock"));
    private static final List<PortSpec> OUTPUTS = List.of(PortSpec.of("position"), PortSpec.of("shutdown"), PortSpec.of("refuel"),
            PortSpec.of("startup"), PortSpec.of("run"));

    ModeSwitchType() {
        super(BwrMod.id(ModeSwitchData.TYPE));
    }

    @Override
    public int realSizes() {
        return 3;
    }

    /** A new item starts at 10 x 10, the middle one of the three sizes on offer. */
    @Override
    public Footprint realDefaultFootprint() {
        return Footprint.of(10, 10);
    }

    @Override
    public List<Footprint> footprints() {
        return FOOTPRINTS;
    }

    @Override
    public int appendedSizes() {
        return 9;
    }

    /** Retired sizes stay on the list (stored indices and saved panels keep their size) but are not offered: {@link Footprints}. */
    @Override
    public java.util.Set<Integer> retiredFootprints() {
        return RETIRED;
    }

    @Override
    public ComponentData createData() {
        return new ModeSwitchData();
    }

    @Override
    public List<ConfigField> configSchema() {
        return SCHEMA;
    }

    @Override
    public List<PortSpec> outputPorts(ComponentData data) {
        return OUTPUTS;
    }

    @Override
    public String labelPrefix() {
        return "RM";
    }

    /** The right half turns one position up (toward RUN), the left half one down, as the rotary selector does. */
    @Override
    public double clickValue(PanelComponent component, double cellX, double cellY) {
        return cellX < component.w() / 2.0 ? -1.0 : 1.0;
    }

    @Override
    public boolean scrollable() {
        return true;
    }

    @Override
    public void onLoaded(PanelComponent component) {
        ModeSwitchData data = (ModeSwitchData) component.data();
        storeAll(component, data.position);
    }

    /** SHUTDOWN is on from the start: its output is 1 where every other type's outputs start at 0. */
    @Override
    public void onPlaced(PanelComponent component) {
        onLoaded(component);
    }

    private static void storeAll(PanelComponent component, int position) {
        component.storeOutput(0, position);
        for (int i = 0; i < ModeSwitchData.POSITIONS; i++) {
            component.storeOutput(1 + i, i == position ? 1.0 : 0.0);
        }
    }

    /** A key left in the switch comes back out with it. */
    @Override
    public List<ItemStack> extraDrops(PanelComponent component) {
        ModeSwitchData data = (ModeSwitchData) component.data();
        ItemStack key = data.keyStack();
        return key.isEmpty() ? List.of() : List.of(key);
    }

    /**
     * A wrench edit that forgot the lock while a key of the old lock was in the switch gives that key back; so does one that turned
     * "Requires key" off (a switch without key mode is an ordinary selector and holds no key).
     */
    @Override
    public void configured(OperateContext context, double[] outputsBefore) {
        ModeSwitchData data = (ModeSwitchData) context.component().data();
        if (data.keyIn && (data.keyBitting != data.lockCode || !data.requireKey)) {
            give(context.player(), context, data.take());
            markSaved(context);
            context.syncFull();
        }
    }

    /**
     * A switch with key mode off that still holds a key (saved by an earlier version, before {@link #configured} gave it back) gives it back once, on its next operation; the slot is cleared and saved, so it cannot come back twice.
     */
    private static void recoverStrayKey(OperateContext context, ModeSwitchData data) {
        if (!data.requireKey && data.keyIn) {
            give(context.player(), context, data.take());
            markSaved(context);
            context.syncFull();
        }
    }

    @Override
    public boolean operate(OperateContext context, OperateAction action, double value) {
        ModeSwitchData data = (ModeSwitchData) context.component().data();
        if (action == OperateAction.RELEASE) {
            return false;
        }
        ServerPlayer player = context.player();
        recoverStrayKey(context, data);
        if (data.requireKey && !data.keyIn) {
            if (action == OperateAction.PRESS) {
                KeyLockData.Keyed keyed = KeyLockData.sneakKey(player, data);
                if (keyed != KeyLockData.Keyed.NONE) {
                    markSaved(context);
                    context.syncFull();
                    KeyLockData.tell(player, keyed, data.lockCode);
                    return true;
                }
                // Not keyed yet: the first cut key in hand keys the switch and goes in.
                ItemStack key = data.unkeyed() ? PanelKeyItem.heldCut(player) : ItemStack.EMPTY;
                if (!key.isEmpty()) {
                    data.lockCode = PanelKeyItem.bitting(key);
                    KeyLockData.tell(player, KeyLockData.Keyed.KEYED, data.lockCode);
                } else {
                    // an unkeyed switch takes no old key: only a bitting fits it
                    key = data.lockCode == 0L ? ItemStack.EMPTY : PanelKeyItem.findKey(player, data.lockCode, "");
                }
                if (key.isEmpty()) {
                    refuse(player);
                    return false;
                }
                data.insert(key);
                key.shrink(1);
                markSaved(context);
                context.syncFull();
                if (player != null) {
                    player.displayClientMessage(Component.translatable("message.bwr.panel.key_inserted"), true);
                }
                return true;
            }
            // A turn or a set with the key in hand, not in the switch.
            if (data.lockCode == 0L || !PanelKeyItem.holdsKey(player, data.lockCode, "")) {
                refuse(player);
                return false;
            }
        } else if (data.requireKey && action == OperateAction.PRESS && player != null && player.isShiftKeyDown()) {
            return takeOut(context, data, player);
        }
        int next;
        switch (action) {
            case PRESS, TURN -> next = data.position + (value == 0.0 ? 1 : step(value));
            case SET -> next = (int) Math.round(clamp(value, 0, ModeSwitchData.POSITIONS - 1));
            default -> {
                return false;
            }
        }
        next = Math.max(0, Math.min(ModeSwitchData.POSITIONS - 1, next));
        int before = data.position;
        data.position = next;
        markSaved(context);
        if (next != before) {
            // one sound for an accepted turn: clockwise (toward RUN) the turn sound, counter-clockwise (toward SHUTDOWN) the return sound
            if (next > before) {
                dev.bwr.mod.alarm.AlarmSounds.modeSwitchTurn(context.level(), context.owner().getBlockPos());
            } else {
                dev.bwr.mod.alarm.AlarmSounds.modeSwitchReturn(context.level(), context.owner().getBlockPos());
            }
            context.setOutput(0, next);
            for (int i = 0; i < ModeSwitchData.POSITIONS; i++) {
                context.setOutput(1 + i, i == next ? 1.0 : 0.0);
            }
        }
        context.syncFull();
        return true;
    }

    private static boolean takeOut(OperateContext context, ModeSwitchData data, ServerPlayer player) {
        if (!data.removableAt(data.position)) {
            player.displayClientMessage(Component.translatable("message.bwr.panel.key_stuck", data.nameAt(data.position)), true);
            return false;
        }
        give(player, context, data.take());
        markSaved(context);
        context.syncFull();
        player.displayClientMessage(Component.translatable("message.bwr.panel.key_removed"), true);
        return true;
    }

    /** Puts a key in the player's hand if it is empty, else in the inventory, else drops it at their feet. */
    private static void give(ServerPlayer player, OperateContext context, ItemStack key) {
        if (key.isEmpty()) {
            return;
        }
        if (player == null) {
            net.minecraft.world.Containers.dropItemStack(context.level(), context.owner().getBlockPos().getX() + 0.5,
                    context.owner().getBlockPos().getY() + 0.5, context.owner().getBlockPos().getZ() + 0.5, key);
        } else if (player.getMainHandItem().isEmpty()) {
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, key);
        } else if (!player.getInventory().add(key)) {
            player.drop(key, false);
        }
    }

    private static void refuse(ServerPlayer player) {
        if (player != null) {
            player.displayClientMessage(Component.translatable("message.bwr.panel.key_required"), true);
        }
    }
}
