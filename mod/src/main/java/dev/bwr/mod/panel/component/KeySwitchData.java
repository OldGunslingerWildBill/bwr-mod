package dev.bwr.mod.panel.component;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** Key switch: whether a key is needed, which key code it takes, and the latched position. */
public final class KeySwitchData extends ComponentData implements KeyLockData {
    public static final String TYPE = "key_switch";
    public static final int MAX_CODE = 24;

    public boolean requireKey = true;
    /** The custom name a {@link PanelKeyItem} must carry; empty matches an unnamed key. */
    public String keyCode = "";
    /**
     * The bitting code of the key this lock was keyed to with a Key Machine key, 0 while it has none. With a code, only cut keys
     * with that bitting operate the switch and {@link #keyCode} is not used; without one the old rule applies, unchanged.
     * Saved as {@code LockCode} only when set, so a world saved before the Key Machine reads the same.
     */
    public long lockCode;
    public boolean on;
    /** Look: {@link PanelStyles} style and handle variant. */
    public String style = PanelStyles.newStyle(TYPE);
    public String variant = PanelStyles.defaultVariant(TYPE, style);

    @Override
    public void save(CompoundTag tag) {
        tag.putBoolean("RequireKey", requireKey);
        tag.putString("KeyCode", keyCode);
        if (lockCode != 0L) {
            tag.putLong("LockCode", lockCode);
        }
        tag.putBoolean("On", on);
        PanelStyles.save(tag, style, variant);
    }

    @Override
    public void load(CompoundTag tag) {
        requireKey = !tag.contains("RequireKey") || tag.getBoolean("RequireKey");
        keyCode = ConfigSchema.cleanText(tag.getString("KeyCode"), MAX_CODE);
        // the wrench's "forget the key" box (ResetLock) is a config edit only: it is read here and never saved
        lockCode = tag.contains("LockCode", Tag.TAG_LONG) && !tag.getBoolean("ResetLock") ? tag.getLong("LockCode") : 0L;
        on = tag.getBoolean("On");
        style = PanelStyles.loadStyle(TYPE, tag);
        variant = PanelStyles.loadVariant(TYPE, tag, style);
    }

    @Override
    public boolean requireKey() {
        return requireKey;
    }

    @Override
    public String keyCode() {
        return keyCode;
    }

    @Override
    public void setKeyCode(String code) {
        keyCode = code;
    }

    @Override
    public long lockCode() {
        return lockCode;
    }

    @Override
    public void setLockCode(long code) {
        lockCode = code;
    }
}
