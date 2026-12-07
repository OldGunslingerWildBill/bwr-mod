package dev.bwr.mod.panel.component;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * A component that can be keyed: the Key Switch and the Reactor Mode Switch. Its lock is either an old text code
 * (the name an anvil-named key must carry, {@link #keyCode}) or, once keyed with a cut key, a bitting code
 * ({@link #lockCode}, 0 while none). See {@link PanelKeyItem}.
 */
public interface KeyLockData {
    boolean requireKey();

    String keyCode();

    void setKeyCode(String code);

    long lockCode();

    void setLockCode(long code);

    /** Whether no key has been cut for this lock: no bitting and no old text code. */
    default boolean unkeyed() {
        return lockCode() == 0L && keyCode().isEmpty();
    }

    enum Keyed {
        NONE, KEYED, REKEYED
    }

    /**
     * The sneak gestures that change a lock, shared by both types. With an unkeyed lock, a cut key in either hand
     * keys it. With a keyed one, a key that fits in one hand and a different cut key in the other re-keys it to the
     * cut key: the current key is the proof, so nobody can re-key a lock they cannot already operate.
     * Anything else changes nothing and returns {@link Keyed#NONE}.
     */
    static Keyed sneakKey(ServerPlayer player, KeyLockData lock) {
        if (player == null || !player.isShiftKeyDown()) {
            return Keyed.NONE;
        }
        ItemStack main = player.getMainHandItem();
        ItemStack off = player.getOffhandItem();
        if (lock.unkeyed()) {
            ItemStack cut = PanelKeyItem.heldCut(player);
            if (cut.isEmpty()) {
                return Keyed.NONE;
            }
            lock.setLockCode(PanelKeyItem.bitting(cut));
            return Keyed.KEYED;
        }
        ItemStack[][] pairs = {{main, off}, {off, main}};
        for (ItemStack[] pair : pairs) {
            ItemStack fresh = pair[0];
            ItemStack old = pair[1];
            if (PanelKeyItem.isCut(fresh) && PanelKeyItem.bitting(fresh) != lock.lockCode()
                    && PanelKeyItem.fits(old, lock.lockCode(), lock.keyCode())) {
                lock.setLockCode(PanelKeyItem.bitting(fresh));
                lock.setKeyCode("");
                return Keyed.REKEYED;
            }
        }
        return Keyed.NONE;
    }

    static void tell(ServerPlayer player, Keyed result, long lockCode) {
        if (player == null || result == Keyed.NONE) {
            return;
        }
        player.displayClientMessage(Component.translatable(result == Keyed.KEYED ? "message.bwr.panel.lock_keyed"
                : "message.bwr.panel.lock_rekeyed", KeyCut.number(lockCode)), true);
    }
}
