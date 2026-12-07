package dev.bwr.mod.panel.component;

import dev.bwr.mod.fuel.BwrDataComponents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * A panel key. Two kinds share the item:
 * <ul>
 *   <li>an <b>old key</b>, whose code is its custom name (rename it in an anvil; an unnamed key has the empty code). This is
 *       how Key Switches saved before the Key Machine are keyed, and it keeps working unchanged;</li>
 *   <li>a <b>cut key</b>, made on a Key Machine, which carries a hidden bitting code in the {@code bwr:key_cut} data component
 *       ({@link KeyCut}). A lock keyed to a bitting ({@link KeyLockData#lockCode}) is operated only by a key with that bitting.</li>
 * </ul>
 * A lock without a bitting behaves as before: it needs a key whose name is the lock's text code, held in either hand.
 */
public final class PanelKeyItem extends Item {
    public PanelKeyItem(Properties properties) {
        super(properties);
    }

    /** The code of a key stack: its custom name, or "" when it has none. */
    public static String code(ItemStack stack) {
        net.minecraft.network.chat.Component name = stack.get(DataComponents.CUSTOM_NAME);
        return name == null ? "" : name.getString();
    }

    /** The cut of a key stack, or null for an old key, a blank or anything else. */
    public static KeyCut cut(ItemStack stack) {
        return stack.getItem() instanceof PanelKeyItem ? stack.get(BwrDataComponents.KEY_CUT.get()) : null;
    }

    /** The bitting code of a key stack, 0 when it is not a cut key. */
    public static long bitting(ItemStack stack) {
        KeyCut cut = cut(stack);
        return cut == null ? 0L : cut.bitting();
    }

    public static boolean isCut(ItemStack stack) {
        return bitting(stack) != 0L;
    }

    /** A new cut key with this bitting code and tag. */
    public static ItemStack cutKey(long bitting, String tag) {
        ItemStack stack = new ItemStack(dev.bwr.mod.registry.BwrItems.PANEL_KEY.get());
        stack.set(BwrDataComponents.KEY_CUT.get(), new KeyCut(bitting, tag));
        stack.set(DataComponents.CUSTOM_MODEL_DATA, new net.minecraft.world.item.component.CustomModelData(1)); // the cut key's icon (models/item/panel_key.json)
        return stack;
    }

    /** Whether this stack operates a lock: by bitting when the lock has one, else by the old name rule. */
    public static boolean fits(ItemStack stack, long lockCode, String text) {
        if (!(stack.getItem() instanceof PanelKeyItem)) {
            return false;
        }
        return lockCode != 0L ? bitting(stack) == lockCode : code(stack).equals(text);
    }

    /** The key in either hand that operates this lock (main hand first), or empty. The stack is the player's own, not a copy. */
    public static ItemStack findKey(ServerPlayer player, long lockCode, String text) {
        if (player == null) {
            return ItemStack.EMPTY;
        }
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (fits(stack, lockCode, text)) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

    /** The first cut key in either hand (main hand first), or empty. */
    public static ItemStack heldCut(ServerPlayer player) {
        if (player == null) {
            return ItemStack.EMPTY;
        }
        for (InteractionHand hand : InteractionHand.values()) {
            if (isCut(player.getItemInHand(hand))) {
                return player.getItemInHand(hand);
            }
        }
        return ItemStack.EMPTY;
    }

    /** Whether {@code player} holds a key with this (old, text) code in either hand. */
    public static boolean holdsKey(ServerPlayer player, String code) {
        return !findKey(player, 0L, code).isEmpty();
    }

    /** Whether {@code player} holds a key that operates a lock with this bitting (or, with none, this text code). */
    public static boolean holdsKey(ServerPlayer player, long lockCode, String text) {
        return !findKey(player, lockCode, text).isEmpty();
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        KeyCut cut = cut(stack);
        if (cut != null) {
            lines.add(Component.translatable("item.bwr.panel_key.number", cut.number())
                    .withStyle(net.minecraft.ChatFormatting.GRAY));
            if (!cut.tag().isEmpty()) {
                lines.add(Component.translatable("item.bwr.panel_key.tag", cut.tag()).withStyle(net.minecraft.ChatFormatting.GRAY));
            }
            lines.add(Component.translatable("item.bwr.panel_key.cut").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        } else {
            lines.add(Component.translatable("item.bwr.panel_key.old").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        }
    }
}
