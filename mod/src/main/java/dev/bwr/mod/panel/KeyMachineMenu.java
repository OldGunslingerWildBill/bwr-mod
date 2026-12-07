package dev.bwr.mod.panel;

import dev.bwr.mod.panel.component.ConfigSchema;
import dev.bwr.mod.panel.component.KeyCut;
import dev.bwr.mod.panel.component.PanelKeyItem;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.registry.BwrItems;
import dev.bwr.mod.registry.BwrMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * The key machine's screen. Slot 0 takes a blank ({@code bwr:key_blank}), slot 1 an optional original, a cut key to copy, and
 * slot 2 shows what taking would give:
 * <ul>
 *   <li>a blank alone: a new key with a fresh random bitting code (chosen when the blank is put in and kept until the key is
 *       taken, so what is shown is what comes out);</li>
 *   <li>a blank and an original: a duplicate with the same bitting code. The original stays in its slot; the blank is used up.</li>
 * </ul>
 * The tag name typed on the screen ({@link #setTag}) is stamped on the key; a duplicate made with an empty tag keeps the
 * original's. The slots are not stored in the block: what is left in them goes back to the player when the screen closes.
 */
public final class KeyMachineMenu extends AbstractContainerMenu {
    public static final int SLOT_BLANK = 0;
    public static final int SLOT_PATTERN = 1;
    public static final int SLOT_OUTPUT = 2;
    private static final int INV_START = 3;
    private static final int INV_END = 39;

    private final ContainerLevelAccess access;
    private final Player player;
    private final BlockPos pos;
    private final Container inputs = new SimpleContainer(2) {
        @Override
        public void setChanged() {
            super.setChanged();
            slotsChanged(this);
        }
    };
    private final ResultContainer result = new ResultContainer();
    private String tag = "";
    /** The bitting code of the key the machine would cut now with no original, 0 until one is chosen. */
    private long pending;

    public KeyMachineMenu(int id, Inventory inventory, RegistryFriendlyByteBuf data) {
        this(id, inventory, data.readBlockPos());
    }

    public KeyMachineMenu(int id, Inventory inventory, BlockPos pos) {
        super(BwrMenus.KEY_MACHINE.get(), id);
        this.player = inventory.player;
        this.pos = pos;
        this.access = ContainerLevelAccess.create(inventory.player.level(), pos);
        addSlot(new Slot(inputs, SLOT_BLANK, 27, 35) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return stack.is(BwrItems.KEY_BLANK.get());
            }
        });
        addSlot(new Slot(inputs, SLOT_PATTERN, 76, 35) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return PanelKeyItem.isCut(stack);
            }
        });
        addSlot(new Slot(result, 0, 134, 35) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return false;
            }

            @Override
            public void onTake(Player taker, ItemStack stack) {
                consumeBlank();
            }
        });
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inventory, col + row * 9 + 9, 8 + col * 18, 84 + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inventory, col, 8 + col * 18, 142));
        }
    }

    public BlockPos pos() {
        return pos;
    }

    public String tag() {
        return tag;
    }

    /** Server: the tag name to stamp on the key (at most {@link KeyCut#MAX_TAG} printable characters). */
    public void setTag(String text) {
        String clean = ConfigSchema.cleanText(text == null ? "" : text, KeyCut.MAX_TAG).strip();
        if (!clean.equals(tag)) {
            tag = clean;
            updateResult();
        }
    }

    private void consumeBlank() {
        ItemStack blank = inputs.getItem(SLOT_BLANK);
        if (!blank.isEmpty()) {
            blank.shrink(1);
            inputs.setItem(SLOT_BLANK, blank.isEmpty() ? ItemStack.EMPTY : blank);
        }
        pending = 0L; // the next key is cut with a new code
        updateResult();
    }

    @Override
    public void slotsChanged(Container container) {
        super.slotsChanged(container);
        if (container == inputs) {
            updateResult();
        }
    }

    private void updateResult() {
        if (player.level().isClientSide()) {
            return;
        }
        ItemStack out = ItemStack.EMPTY;
        ItemStack blank = inputs.getItem(SLOT_BLANK);
        ItemStack pattern = inputs.getItem(SLOT_PATTERN);
        if (blank.is(BwrItems.KEY_BLANK.get())) {
            KeyCut original = pattern.isEmpty() ? null : PanelKeyItem.cut(pattern);
            if (original != null) {
                out = PanelKeyItem.cutKey(original.bitting(), tag.isEmpty() ? original.tag() : tag);
            } else if (pattern.isEmpty()) {
                if (pending == 0L) {
                    pending = newCode();
                }
                out = PanelKeyItem.cutKey(pending, tag);
            }
        }
        result.setItem(0, out);
        if (player instanceof ServerPlayer sp && sp.connection != null) {
            sp.connection.send(new ClientboundContainerSetSlotPacket(containerId, incrementStateId(), SLOT_OUTPUT, out));
        }
    }

    private long newCode() {
        long code;
        do {
            code = player.level().random.nextLong();
        } while (code == 0L);
        return code;
    }

    @Override
    public ItemStack quickMoveStack(Player who, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        if (index == SLOT_OUTPUT) {
            if (!moveItemStackTo(stack, INV_START, INV_END, true)) {
                return ItemStack.EMPTY;
            }
            slot.onQuickCraft(stack, copy);
        } else if (index >= INV_START) {
            if (stack.is(BwrItems.KEY_BLANK.get())) {
                if (!moveItemStackTo(stack, SLOT_BLANK, SLOT_BLANK + 1, false)) {
                    return ItemStack.EMPTY;
                }
            } else if (PanelKeyItem.isCut(stack)) {
                if (!moveItemStackTo(stack, SLOT_PATTERN, SLOT_PATTERN + 1, false)) {
                    return ItemStack.EMPTY;
                }
            } else if (index < 30 ? !moveItemStackTo(stack, 30, INV_END, false) : !moveItemStackTo(stack, INV_START, 30, false)) {
                return ItemStack.EMPTY;
            }
        } else if (!moveItemStackTo(stack, INV_START, INV_END, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        if (stack.getCount() == copy.getCount()) {
            return ItemStack.EMPTY;
        }
        slot.onTake(who, stack);
        return copy;
    }

    @Override
    public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        return slot.container != result && super.canTakeItemForPickAll(stack, slot);
    }

    @Override
    public void removed(Player who) {
        super.removed(who);
        access.execute((level, at) -> clearContainer(who, inputs));
    }

    @Override
    public boolean stillValid(Player who) {
        return AbstractContainerMenu.stillValid(access, who, BwrBlocks.KEY_MACHINE.get());
    }
}
