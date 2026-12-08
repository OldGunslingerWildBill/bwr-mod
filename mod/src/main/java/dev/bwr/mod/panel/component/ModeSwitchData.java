package dev.bwr.mod.panel.component;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * Reactor Mode Switch: four labelled positions (legends S/D, REFUEL, START & HOT STBY, RUN; outputs shutdown, refuel, startup, run), the lock, and the key that may be left in it.
 * The lock is a {@link KeyLockData}: a bitting code once a cut key has keyed it. Unlike the Key Switch it has no old
 * text code, so while it is unkeyed only a cut key does anything (it keys the switch).
 */
public final class ModeSwitchData extends ComponentData implements KeyLockData {
    public static final String TYPE = "reactor_mode_switch";
    public static final int POSITIONS = 4;
    public static final String DEFAULT_NAMES = "S/D,REFUEL,START &|HOT STBY,RUN";
    public static final int MAX_NAMES = 60;
    /** Which positions the key may be taken out in by default: SHUTDOWN and REFUEL (bit 0 and bit 1). */
    public static final int DEFAULT_REMOVABLE = 0b0011;
    /**
     * The handle angle of each position, degrees clockwise from vertical as the operator sees it: SHUTDOWN, REFUEL, STARTUP, RUN.
     * The one place to change them; the models' own pivot is the vertical pose.
     */
    public static final float[] DETENT_DEGREES = {-67.5f, -22.5f, 22.5f, 67.5f};

    public boolean requireKey = true;
    public long lockCode;
    /** Comma separated legends, one per position; a blank one reads as the default name. A bar in a legend breaks it into two rows. */
    public String names = DEFAULT_NAMES;
    /** Bit i set: the key can be taken out while the handle is at position i. */
    public int removable = DEFAULT_REMOVABLE;
    public int position;

    /** Whether a key is in the switch, and what it is (enough to give it back). */
    public boolean keyIn;
    public long keyBitting;
    public String keyTag = "";
    public String keyName = "";
    /**
     * The inserted key exactly as it went in (one item, every component: a long anvil name, lore, custom data). The live copy; it is
     * saved as "KeyItem" where a registry lookup is at hand ({@link #saveRegistryData}). Empty for a key stored by an older version, which
     * {@link #keyStack} rebuilds from the three fields above. The bitting, tag and name stay saved as before so older readers still work.
     */
    private ItemStack keyItem = ItemStack.EMPTY;

    public String nameAt(int index) {
        String[] parts = names.split(",", -1);
        if (index >= 0 && index < parts.length && !parts[index].isBlank()) {
            return parts[index].strip();
        }
        String[] defaults = DEFAULT_NAMES.split(",");
        return index >= 0 && index < defaults.length ? defaults[index] : Integer.toString(index + 1);
    }

    public boolean removableAt(int index) {
        return (removable >> index & 1) != 0;
    }

    /** Takes {@code key} into the switch (the caller shrinks the player's stack). */
    public void insert(ItemStack key) {
        KeyCut cut = PanelKeyItem.cut(key);
        keyIn = true;
        keyBitting = cut == null ? 0L : cut.bitting();
        keyTag = cut == null ? "" : cut.tag();
        Component name = key.get(DataComponents.CUSTOM_NAME);
        keyName = name == null ? "" : ConfigSchema.cleanText(name.getString(), KeySwitchData.MAX_CODE);
        keyItem = key.copyWithCount(1);
    }

    /** The key that is in the switch, as an item (empty when none), without taking it out. */
    public ItemStack keyStack() {
        if (!keyIn) {
            return ItemStack.EMPTY;
        }
        if (!keyItem.isEmpty()) {
            return keyItem.copy();
        }
        ItemStack key = keyBitting != 0L ? PanelKeyItem.cutKey(keyBitting, keyTag)
                : new ItemStack(dev.bwr.mod.registry.BwrItems.PANEL_KEY.get());
        if (!keyName.isEmpty()) {
            key.set(DataComponents.CUSTOM_NAME, Component.literal(keyName));
        }
        return key;
    }

    /** The key that is in the switch, as an item (empty when none); the switch is left empty. */
    public ItemStack take() {
        ItemStack key = keyStack();
        keyIn = false;
        keyBitting = 0L;
        keyTag = "";
        keyName = "";
        keyItem = ItemStack.EMPTY;
        return key;
    }

    @Override
    public void save(CompoundTag tag) {
        tag.putBoolean("RequireKey", requireKey);
        if (lockCode != 0L) {
            tag.putLong("LockCode", lockCode);
        }
        tag.putString("Names", names);
        for (int i = 0; i < POSITIONS; i++) {
            tag.putBoolean("KeyOut" + i, removableAt(i));
        }
        tag.putInt("Position", position);
        if (keyIn) {
            tag.putBoolean("KeyIn", true);
            tag.putLong("KeyBitting", keyBitting);
            tag.putString("KeyTag", keyTag);
            tag.putString("KeyName", keyName);
        }
    }

    @Override
    public void load(CompoundTag tag) {
        requireKey = !tag.contains("RequireKey") || tag.getBoolean("RequireKey");
        lockCode = tag.contains("LockCode", Tag.TAG_LONG) && !tag.getBoolean("ResetLock") ? tag.getLong("LockCode") : 0L;
        names = tag.contains("Names", Tag.TAG_STRING) ? ConfigSchema.cleanText(tag.getString("Names"), MAX_NAMES) : DEFAULT_NAMES;
        int mask = 0;
        for (int i = 0; i < POSITIONS; i++) {
            String key = "KeyOut" + i;
            if (tag.contains(key) ? tag.getBoolean(key) : (DEFAULT_REMOVABLE >> i & 1) != 0) {
                mask |= 1 << i;
            }
        }
        removable = mask;
        position = Math.max(0, Math.min(POSITIONS - 1, tag.getInt("Position")));
        keyIn = tag.getBoolean("KeyIn");
        keyBitting = keyIn ? tag.getLong("KeyBitting") : 0L;
        keyTag = keyIn ? ConfigSchema.cleanText(tag.getString("KeyTag"), KeyCut.MAX_TAG) : "";
        keyName = keyIn ? ConfigSchema.cleanText(tag.getString("KeyName"), KeySwitchData.MAX_CODE) : "";
        // Without a registry lookup the full stack cannot be read: keep the live one while it is still the key this tag describes
        // (a wrench edit loads the tag it just saved); {@link #loadRegistryData} then replaces it with the saved one.
        if (!keyIn || keyItem.isEmpty() || !(keyItem.getItem() instanceof PanelKeyItem) || PanelKeyItem.bitting(keyItem) != keyBitting) {
            keyItem = ItemStack.EMPTY;
        }
    }

    @Override
    public void saveRegistryData(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        if (keyIn && !keyItem.isEmpty()) {
            tag.put("KeyItem", keyItem.save(registries));
        }
    }

    @Override
    public void loadRegistryData(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        if (keyIn && tag.contains("KeyItem", Tag.TAG_COMPOUND)) {
            ItemStack saved = ItemStack.parseOptional(registries, tag.getCompound("KeyItem"));
            // only a key of the saved bitting counts; anything else is ignored and the key is rebuilt from the old fields
            if (!saved.isEmpty() && saved.getItem() instanceof PanelKeyItem && PanelKeyItem.bitting(saved) == keyBitting) {
                keyItem = saved.copyWithCount(1);
            }
        }
    }

    @Override
    public boolean requireKey() {
        return requireKey;
    }

    /** The mode switch has no old text code. */
    @Override
    public String keyCode() {
        return "";
    }

    @Override
    public void setKeyCode(String code) {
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
